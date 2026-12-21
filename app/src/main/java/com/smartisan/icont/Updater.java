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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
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

    interface OnProgress {
        void progress(int percent);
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
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String n = a.optString("name", "");
                            if (n.toLowerCase().endsWith(".apk")) {
                                rel.apkUrl = a.optString("browser_download_url", "");
                                rel.size = a.optLong("size", 0);
                                break;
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

    static void download(final Context ctx, final String url, final String fileName,
                         final OnProgress onProgress, final OnDownload cb) {
        final Context app = ctx.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override public void run() {
                File out = null;
                String error = null;
                HttpURLConnection c = null;
                FileOutputStream fos = null;
                try {
                    c = open(url);
                    int code = c.getResponseCode();
                    if (code != 200) throw new IOException("HTTP " + code);
                    long total = c.getContentLength();
                    File dir = ApkProvider.dir(app);
                    File tmp = new File(dir, fileName + ".part");
                    File dst = new File(dir, fileName);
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
                            if (p != last) {
                                last = p;
                                MAIN.post(new Runnable() {
                                    @Override public void run() { onProgress.progress(p); }
                                });
                            }
                        }
                    }
                    fos.flush();
                    fos.close();
                    fos = null;
                    if (tmp.length() < 1024) throw new IOException("empty");
                    if (dst.exists()) dst.delete();
                    if (!tmp.renameTo(dst)) throw new IOException("rename");
                    out = dst;
                } catch (Exception e) {
                    error = e.getClass().getSimpleName();
                } finally {
                    if (fos != null) try { fos.close(); } catch (Exception ignored) { }
                    if (c != null) c.disconnect();
                }
                final File fo = out;
                final String fe = error;
                MAIN.post(new Runnable() {
                    @Override public void run() { cb.done(fo, fe); }
                });
            }
        });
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
