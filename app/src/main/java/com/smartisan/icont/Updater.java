package com.smartisan.icont;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 应用内更新：向 GitHub 查本仓库最新的 Release、下载 APK、交给系统安装器。
 * 只用 HttpURLConnection + org.json，不引第三方库；网络全在后台线程，回调回主线程。
 */
final class Updater {

    private Updater() {}

    /** 仓库最新发布（改了仓库名这里也要跟着改） */
    private static final String REPO =
            "https://github.com/HUANG20GUN/smartisan-icon-pack";

    static final String API =
            "https://api.github.com/repos/HUANG20GUN/smartisan-icon-pack/releases/latest";

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface OnCheck {
        /** r 为 null 表示失败，error 里是简短原因 */
        void done(Release r, String error);
    }

    /** 校验类失败（哈希不符 / 长度不符），UpdateCard 据此提示「校验失败」而不是「网络失败」 */
    static final String ERROR_SHA = "sha256";
    static final String ERROR_SIZE = "size";

    interface OnProgress {
        /** percent 0-100；done / total 为字节数，total 未知时为 0 */
        void progress(int percent, long done, long total);
    }

    interface OnDownload {
        /** apk 为 null 表示失败 */
        void done(File apk, String error);
    }

    static final class Release {
        String tag = "";
        String name = "";
        String notes = "";
        String apkUrl = "";
        /** .sha256 附件地址；没有这个附件时为空串，下载就跳过哈希校验 */
        String shaUrl = "";
        long size;

        String version() {
            return tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        }
    }

    static String currentVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** a 比 b 新则为 true，按点分段比数字 */
    static boolean newer(String a, String b) {
        int[] x = nums(a);
        int[] y = nums(b);
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static int[] nums(String s) {
        if (s == null) return new int[0];
        String[] parts = s.trim().split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (Exception e) {
                out[i] = 0;
            }
        }
        return out;
    }

    // ---------------- 查最新版 ----------------

    static void check(final OnCheck cb) {
        POOL.execute(new Runnable() {
            @Override public void run() {
                Release r = null;
                String error = null;
                HttpURLConnection c = null;
                try {
                    c = open(API);
                    int code = c.getResponseCode();
                    if (code != 200) throw new IOException("HTTP " + code);
                    JSONObject o = new JSONObject(read(c.getInputStream()));
                    Release rel = new Release();
                    rel.tag = o.optString("tag_name", "");
                    rel.name = o.optString("name", "");
                    rel.notes = o.optString("body", "");
                    JSONArray assets = o.optJSONArray("assets");
                    if (assets != null) {
                        // 两个附件都要看：.apk 本体和可选的 .apk.sha256，顺序不定所以不 break
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String n = a.optString("name", "").toLowerCase();
                            if (n.endsWith(".apk.sha256")) {
                                rel.shaUrl = a.optString("browser_download_url", "");
                            } else if (n.endsWith(".apk")) {
                                rel.apkUrl = a.optString("browser_download_url", "");
                                rel.size = a.optLong("size", 0);
                            }
                        }
                    }
                    if (rel.apkUrl.length() == 0) throw new IOException("no apk");
                    r = rel;
                } catch (Exception e) {
                    error = e.getClass().getSimpleName();
                } finally {
                    if (c != null) c.disconnect();
                }
                // API 被限流（未登录 60 次/小时、共用出口 IP 很容易撞到）时走网页跳转拿版本号
                if (r == null) {
                    Release f = fallback();
                    if (f != null) { r = f; error = null; }
                }
                final Release fr = r;
                final String fe = error;
                MAIN.post(new Runnable() {
                    @Override public void run() { cb.done(fr, fe); }
                });
            }
        });
    }

    /**
     * 兜底：不请求 API，直接看 releases/latest 的跳转地址拿到 tag，
     * 再按约定的附件名 xihongxian-v<版本>.apk 拼下载地址。
     * 代价是没有更新说明，只有版本号与下载按钮。
     */
    private static Release fallback() {
        HttpURLConnection c = null;
        try {
            c = open(REPO + "/releases/latest");
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept", "text/html");
            int code = c.getResponseCode();
            String loc = c.getHeaderField("Location");
            if (loc == null || loc.length() == 0) return null;
            int i = loc.indexOf("/releases/tag/");
            if (i < 0) return null;
            String tag = loc.substring(i + "/releases/tag/".length());
            int q = tag.indexOf('?');
            if (q > 0) tag = tag.substring(0, q);
            if (tag.length() == 0) return null;
            Release r = new Release();
            r.tag = tag;
            r.name = tag;
            String file = "xihongxian-" + (tag.startsWith("v") ? tag : "v" + tag) + ".apk";
            r.apkUrl = REPO + "/releases/download/" + tag + "/" + file;
            if (!exists(r.apkUrl)) return null;
            // 约定附件名旁边带一个 .sha256；探不到就置空，跳过校验，别因此让兜底整体失败
            String sha = r.apkUrl + ".sha256";
            r.shaUrl = exists(sha) ? sha : "";
            return r;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** 只读响应头，确认兜底拼出来的地址真的能下 */
    private static boolean exists(String url) {
        HttpURLConnection c = null;
        try {
            c = open(url);
            c.setRequestMethod("HEAD");
            int code = c.getResponseCode();
            return code / 100 == 2;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ---------------- 下载 ----------------

    /**
     * 下载安装包：网络类失败最多重来一次（等 2 秒、删半截文件）；
     * 校验类失败（长度或 SHA-256 不符）不重试，直接报错——文件本身不对，重下大概率还是错的。
     * 只有长度与哈希都过关才把 .part 改名成正式文件，改名失败也算失败，绝不把可疑文件交出去。
     */
    static void download(final Context ctx, final Release r,
                         final OnProgress onProgress, final OnDownload cb) {
        final Context app = ctx.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override public void run() {
                File out = null;
                String error = null;
                int attempt = 0;
                while (true) {
                    attempt++;
                    Result res = once(app, r, onProgress);
                    if (res.file != null) {
                        out = res.file;
                        error = null;
                        break;
                    }
                    error = res.error;
                    boolean verifyFail = ERROR_SHA.equals(error) || ERROR_SIZE.equals(error);
                    if (verifyFail || attempt >= 2) break;
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ignored) { }
                    MAIN.post(new Runnable() {
                        @Override public void run() { onProgress.progress(0, 0, 0); }
                    });
                }
                final File fo = out;
                final String fe = error;
                MAIN.post(new Runnable() {
                    @Override public void run() { cb.done(fo, fe); }
                });
            }
        });
    }

    /** 单次下载的结果：要么拿到校验通过的文件，要么带一个错误标记 */
    private static final class Result {
        File file;
        String error;
    }

    private static Result once(Context app, Release r, OnProgress onProgress) {
        Result res = new Result();
        HttpURLConnection c = null;
        FileOutputStream fos = null;
        File tmp = null;
        try {
            String fileName = "xihongxian-" + r.version() + ".apk";
            File dir = ApkProvider.dir(app);
            tmp = new File(dir, fileName + ".part");
            File dst = new File(dir, fileName);
            if (tmp.exists()) tmp.delete();

            c = open(r.apkUrl);
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = c.getContentLength();
            if (total <= 0 && r.size > 0) total = r.size;

            InputStream in = c.getInputStream();
            fos = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            long got = 0;
            int last = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                got += n;
                if (total > 0) {
                    final int p = (int) Math.min(100, got * 100 / total);
                    final long g = got;
                    final long t = total;
                    if (p != last) {
                        last = p;
                        MAIN.post(new Runnable() {
                            @Override public void run() { onProgress.progress(p, g, t); }
                        });
                    }
                }
            }
            fos.flush();
            fos.close();
            fos = null;

            long len = tmp.length();
            if (len < 1024) throw new IOException("empty");
            // 长度对不上说明下漏了，先拦住
            if (r.size > 0 && len != r.size) {
                tmp.delete();
                res.error = ERROR_SIZE;
                return res;
            }
            if (r.shaUrl != null && r.shaUrl.length() > 0) {
                String want = fetchSha(r.shaUrl);
                if (want == null || !want.equalsIgnoreCase(sha256(tmp))) {
                    // 说好要校验却拿不到 / 对不上，一律当校验失败，不装
                    tmp.delete();
                    res.error = ERROR_SHA;
                    return res;
                }
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("rename");
            res.file = dst;
            return res;
        } catch (Exception e) {
            res.error = e.getClass().getSimpleName();
            if (tmp != null && tmp.exists()) tmp.delete();
            return res;
        } finally {
            if (fos != null) try { fos.close(); } catch (Exception ignored) { }
            if (c != null) c.disconnect();
        }
    }

    /** 取 .sha256 文本里的第一个 token（GitHub 附件就是 "<hash>" 或 "<hash>  <文件名>"） */
    private static String fetchSha(String url) {
        HttpURLConnection c = null;
        try {
            c = open(url);
            if (c.getResponseCode() != 200) return null;
            String text = read(c.getInputStream()).trim();
            if (text.length() == 0) return null;
            int i = 0;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) i++;
            String hash = text.substring(0, i).trim().toLowerCase();
            return hash.length() == 64 ? hash : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** 流式算 SHA-256，8KB 缓冲，不把整包读进内存 */
    private static String sha256(File f) {
        FileInputStream in = null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) {
                String h = Integer.toHexString(b & 0xff);
                if (h.length() == 1) sb.append('0');
                sb.append(h);
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    // ---------------- 安装 ----------------

    static void install(Activity a, File apk) {
        if (apk == null || !apk.exists()) {
            Ui.toast(a, a.getString(R.string.update_dl_fail));
            return;
        }
        if (Build.VERSION.SDK_INT >= 26
                && !a.getPackageManager().canRequestPackageInstalls()) {
            Ui.toast(a, a.getString(R.string.update_need_perm));
            try {
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName()));
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(s);
            } catch (Exception ignored) { }
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ApkProvider.uriOf(apk.getName()),
                "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
        } catch (Exception e) {
            Ui.toast(a, a.getString(R.string.update_no_installer));
        }
    }

    // ---------------- 工具 ----------------

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "xihongxian-updater");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        return c;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
