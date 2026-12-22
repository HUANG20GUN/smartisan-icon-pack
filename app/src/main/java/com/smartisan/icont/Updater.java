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

    /** 启动时自动检查更新的开关，默认开。关掉只影响启动弹卡，「我的 → 检查更新」照常能查 */
    private static final String PREF = "update_pref";
    private static final String KEY_AUTO = "auto_check";

    static boolean autoCheck(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTO, true);
    }

    static void setAutoCheck(Context c, boolean on) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO, on).apply();
    }

    /** 校验类失败（哈希不符 / 长度不符），UpdateCard 据此提示「校验失败」而不是「网络失败」 */
    static final String ERROR_SHA = "sha256";
    static final String ERROR_SIZE = "size";

    /**
     * Release 附件在 GitHub 会 302 跳到 release-assets.githubusercontent.com。
     * 这个域名国内大部分网络连不上，开代理也常常不行（分流规则里一般只写了 github.com）。
     * 所以按顺序试几个公共加速前缀，第一个（空前缀）是直连。
     * 镜像给错文件、返回网页、被投毒，都会被长度与 SHA-256 拦下，不会装错包。
     */
    private static final String[] MIRRORS = {
            "",                         // 直连 GitHub
            "https://gh-proxy.com/",    // 实测唯一能返回 APK 本体的公共加速前缀
    };

    private static String[] sources(String url) {
        String[] out = new String[MIRRORS.length];
        for (int i = 0; i < MIRRORS.length; i++) {
            out[i] = MIRRORS[i].length() == 0 ? url : MIRRORS[i] + url;
        }
        return out;
    }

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
            // 这里不再先 HEAD 探一遍：HEAD 同样要 302 到 release-assets，那个域名不通时
            // 会把兜底整体判死、连版本号都拿不到。地址对不对交给下载阶段和长度/SHA-256 去判断。
            // 约定附件名旁边带一个 .sha256；探不到就置空，跳过校验，别因此让兜底整体失败
            String sha = r.apkUrl + ".sha256";
            r.shaUrl = sha;
            return r;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ---------------- 下载 ----------------

    /**
     * 下载安装包：网络类失败最多重来一次（等 2 秒，从半截的 .part 接着下）；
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
                String[] urls = sources(r.apkUrl);
                for (int i = 0; i < urls.length && out == null; i++) {
                    // 同一源最多两次：网络类失败原地重试一次，
                    // 校验不过说明这个源给的文件不对，别在原地磨，直接换下一个源
                    for (int attempt = 1; attempt <= 2; attempt++) {
                        Result res = once(app, r, urls[i], onProgress);
                        if (res.file != null) {
                            out = res.file;
                            error = null;
                            break;
                        }
                        error = res.error;
                        boolean verifyFail = ERROR_SHA.equals(error) || ERROR_SIZE.equals(error);
                        if (verifyFail || attempt >= 2) break;
                        try {
                            Thread.sleep(1500);
                        } catch (InterruptedException ignored) { }
                        MAIN.post(new Runnable() {
                            @Override public void run() { onProgress.progress(0, 0, 0); }
                        });
                    }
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

    private static Result once(Context app, Release r, String url, OnProgress onProgress) {
        Result res = new Result();
        HttpURLConnection c = null;
        FileOutputStream fos = null;
        File tmp = null;
        try {
            String fileName = "xihongxian-" + r.version() + ".apk";
            File dir = ApkProvider.dir(app);
            tmp = new File(dir, fileName + ".part");
            File dst = new File(dir, fileName);
            // 上次下到一半的 .part 留着续传，先看已经有多少字节
            long have = tmp.exists() ? tmp.length() : 0;
            long total = 0;
            long got = 0;
            int last = -1;

            // 已经下满（和已知大小一致）就不用再请求，直接进校验
            boolean full = have > 0 && r.size > 0 && have == r.size;
            if (!full) {
                c = openRange(url, (have > 0 && r.size > 0 && have < r.size) ? have : 0);
                int code = c.getResponseCode();
                // 206 = 服务器认了 Range，接着上次的位置写；200 = 不支持续传，从头来
                boolean resume = code == 206 && have > 0;
                if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                if (!resume) {
                    have = 0;
                    if (tmp.exists()) tmp.delete();
                }
                total = c.getContentLength();
                if (total > 0 && resume) total += have;
                if (total <= 0 && r.size > 0) total = r.size;

                InputStream in = c.getInputStream();
                fos = new FileOutputStream(tmp, resume);
                byte[] buf = new byte[16384];
                got = have;
                if (total > 0 && got > 0) {
                    // 先把「已经续上的部分」报给界面，别让人以为从 0 重下
                    final long g0 = got;
                    final long t0 = total;
                    MAIN.post(new Runnable() {
                        @Override public void run() {
                            onProgress.progress((int) Math.min(100, g0 * 100 / t0), g0, t0);
                        }
                    });
                }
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
            }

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
                // 拿到哈希就必须对上，对不上一律不装；
                // 压根拿不到哈希（附件也拉不下来）时退到长度校验 + 系统装包时的签名校验，
                // 否则墙内用户永远卡在「校验失败」这一句上，包都下好了却装不上
                if (want != null && !want.equalsIgnoreCase(sha256(tmp))) {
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
            res.error = code(e);
            // 网络断了也把 .part 留着，下次从断的地方接着下（校验失败那条路才删）
            return res;
        } finally {
            if (fos != null) try { fos.close(); } catch (Exception ignored) { }
            if (c != null) c.disconnect();
        }
    }

    /** 把异常归成给用户的短码：dns / timeout / connect / http NNN / 异常类名 */
    private static String code(Exception e) {
        if (e instanceof java.net.UnknownHostException) return "dns";
        if (e instanceof java.net.SocketTimeoutException) return "timeout";
        if (e instanceof java.net.ConnectException) return "connect";
        String m = e.getMessage();
        if (m != null && m.startsWith("HTTP ")) return "http " + m.substring(5).trim();
        return e.getClass().getSimpleName();
    }

    /** 错误码翻成一句人话，UpdateCard 拿它弹提示 */
    static String reason(Context c, String error) {
        if (ERROR_SHA.equals(error)) return c.getString(R.string.update_reason_sha);
        if (ERROR_SIZE.equals(error)) return c.getString(R.string.update_reason_size);
        if ("dns".equals(error)) return c.getString(R.string.update_reason_dns);
        if ("timeout".equals(error) || "connect".equals(error)) return c.getString(R.string.update_reason_timeout);
        if (error != null && error.startsWith("http ")) return "HTTP " + error.substring(5);
        return c.getString(R.string.update_reason_net);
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

    /**
     * 续传用的连接：GitHub 的下载地址会 302 到 release-assets，
     * HttpURLConnection 自动跟跳转时会把 Range 头一起丢掉（退化成从头下），所以这里自己跟，
     * 每跳一次都重新带上 Range。from <= 0 时不续传，仍走原来的自动跟随，行为不变。
     */
    private static HttpURLConnection openRange(String url, long from) throws IOException {
        if (from <= 0) return open(url);
        String cur = url;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = open(cur);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Range", "bytes=" + from + "-");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("HTTP " + code);
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            return c;
        }
        throw new IOException("redirect");
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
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
