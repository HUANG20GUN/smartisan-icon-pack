package com.smartisan.icont;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Process;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 记录打开过程中每一步走到哪里，出错时把原因存下来，下次打开显示在屏幕上。
 * 这台机器上没法直接复现手机上的闪退，只能靠这一屏截图来定位。
 */
public class App extends Application {

    private static final String DIR = "crash";
    private static final String LAST = "last.txt";
    private static final String STEPS = "steps.txt";

    /** 崩溃记录：files/crash.log，只留最近 5 次，总长不超过 48KB */
    private static final String CRASH_LOG = "crash.log";
    private static final int MAX_ENTRIES = 5;
    private static final int MAX_LOG = 48 * 1024;

    private static File dir(Context c) {
        return new File(c.getFilesDir(), DIR);
    }

    private static File file(Context c, String name) {
        return new File(dir(c), name);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        final Context app = this;
        // 先把系统原来那个处理者留一份：记完日志要交回去，该弹系统崩溃框就弹、该退就退，不能吞
        final Thread.UncaughtExceptionHandler system =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                Writer w = null;
                try {
                    dir(app).mkdirs();
                    w = new OutputStreamWriter(new FileOutputStream(file(app, LAST)), "UTF-8");
                    w.write("== 界面代码出错 ==\n\n");
                    w.write(Log.getStackTraceString(e));
                    w.write("\n\n== 出错前走到 ==\n");
                    w.write(read(file(app, STEPS), 4000));
                    w.close();
                } catch (Exception ignored) {
                }
                // 再存一份到 files/crash.log，给「我的 → 崩溃日志」查看与导出
                appendCrash(app, crashEntry(t, e));
                if (system != null) {
                    system.uncaughtException(t, e);
                } else {
                    Process.killProcess(Process.myPid());
                    System.exit(2);
                }
            }
        });
    }

    private static String read(File f, int max) {
        if (f == null || !f.isFile()) return "";
        StringBuilder sb = new StringBuilder();
        try {
            Reader r = new InputStreamReader(new FileInputStream(f), "UTF-8");
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > max) break;
            }
            r.close();
        } catch (Exception e) {
            return "(读取失败)";
        }
        return sb.length() > max ? sb.substring(0, max) + "\n……" : sb.toString();
    }

    /** 记一步。每次打开的记录从第一步开始重新写 */
    static void mark(Context c, String step) {
        Writer w = null;
        try {
            dir(c).mkdirs();
            boolean first = "打开".equals(step);
            w = new OutputStreamWriter(new FileOutputStream(file(c, STEPS), !first), "UTF-8");
            w.write(new SimpleDateFormat("mm:ss.SSS", Locale.US).format(new Date()) + "  " + step + "\n");
            w.close();
        } catch (Exception ignored) {
        }
    }

    /**
     * 上次如果没有正常打开，就先显示原因，暂不进入正常界面。
     *
     * @return 是否显示了出错信息
     */
    static boolean showReport(final Activity a) {
        File last = file(a, LAST);
        File steps = file(a, STEPS);
        String text;
        boolean fromLast = last.isFile() && last.length() > 0;
        if (fromLast) {
            text = read(last, 9000);
        } else {
            String s = read(steps, 4000);
            // 判定只能看「有没有走到首页已显示」，不能看最后一行：
            // 后台线程（足迹壁纸）在首页显示之后还会再记一步，用 endsWith 会把正常退出误判成故障
            if (s.length() == 0 || s.contains("首页已显示") || !s.contains("开始排首页")) {
                steps.delete();
                return false;
            }
            // 被系统清理内存、被桌面强停、覆盖安装，都不是 App 的问题，不弹这页吓人。
            // 这里用数值，编译用的 android.jar 里缺 REASON_PACKAGE_UPDATED 等常量：
            // 3 LOW_MEMORY / 9 EXCESSIVE_RESOURCE_USAGE / 10 USER_REQUESTED / 11 USER_STOPPED
            // 13 OTHER / 15 PACKAGE_STATE_CHANGE / 16 PACKAGE_UPDATED
            int reason = lastExitReason(a);
            if (reason == 3 || reason == 9 || reason == 10 || reason == 11
                    || reason == 13 || reason == 15 || reason == 16) {
                steps.delete();
                return false;
            }
            text = "== 上次没有打开成功，但不是界面代码的错，可能是更底层的原因 ==\n\n"
                    + "== 上次走到 ==\n" + s + "\n" + exitInfo(a);
        }

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 60, 28, 40);

        TextView title = new TextView(a);
        title.setText("上次打开时出了错\n请把这一屏截图发我");
        title.setTextSize(19f);
        title.setTextColor(Color.parseColor("#1A1B1D"));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView go = new TextView(a);
        go.setText("继续打开");
        go.setTextSize(15f);
        go.setTextColor(Color.WHITE);
        go.setGravity(Gravity.CENTER);
        go.setPadding(0, 22, 0, 22);
        go.setBackgroundColor(Color.parseColor("#FC7732"));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = 24;
        root.addView(go, gp);
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                file(a, LAST).delete();
                file(a, STEPS).delete();
                a.recreate();
            }
        });

        TextView body = new TextView(a);
        body.setText(text);
        body.setTextSize(11f);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(Color.parseColor("#44474D"));
        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0);
        sp.weight = 1;
        sp.topMargin = 20;
        root.addView(scroll, sp);

        a.setContentView(root);
        return true;
    }

    /** 上次进程退出的原因编号；查不到（或低于 Android 11）返回 -1 */
    private static int lastExitReason(Activity a) {
        if (Build.VERSION.SDK_INT < 30) return -1;
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(ACTIVITY_SERVICE);
            List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(null, 0, 1);
            if (list != null && !list.isEmpty()) return list.get(0).getReason();
        } catch (Exception ignored) { }
        return -1;
    }

    /** Android 11 起可以查到上次进程退出的原因；底层崩溃会带一段记录 */
    private static String exitInfo(Activity a) {
        if (Build.VERSION.SDK_INT < 30) return "";
        StringBuilder sb = new StringBuilder("\n== 系统记录的退出原因 ==\n");
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(ACTIVITY_SERVICE);
            List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(null, 0, 3);
            for (int i = 0; i < list.size(); i++) {
                ApplicationExitInfo info = list.get(i);
                sb.append("原因编号 ").append(info.getReason()).append("：")
                        .append(info.getDescription()).append("\n");
                if (info.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    sb.append(readStream(info.getTraceInputStream(), 5000)).append("\n");
                }
            }
        } catch (Exception e) {
            sb.append("（读取失败：").append(e).append("）\n");
        }
        return sb.toString();
    }

    // ---------------- 崩溃日志（files/crash.log） ----------------

    private static File crashLog(Context c) {
        return new File(c.getFilesDir(), CRASH_LOG);
    }

    /** 有没有记录（「我的」页据此显示「查看」还是「暂无」） */
    static boolean hasCrash(Context c) {
        File f = crashLog(c);
        return f.isFile() && f.length() > 0;
    }

    /** 全部内容，最多 MAX_LOG 字 */
    static String crashText(Context c) {
        return readRaw(crashLog(c), MAX_LOG);
    }

    /** 一键清掉 */
    static void clearCrash(Context c) {
        File f = crashLog(c);
        if (f.isFile()) f.delete();
    }

    /** 一条记录的正文：时间、机型、版本、线程、堆栈 */
    private static String crashEntry(Thread t, Throwable e) {
        StringBuilder sb = new StringBuilder();
        sb.append("===== ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()))
                .append(" =====\n");
        sb.append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE)
                .append("（SDK ").append(Build.VERSION.SDK_INT).append("）\n");
        sb.append("线程 ").append(t == null ? "?" : t.getName()).append("\n");
        sb.append(Log.getStackTraceString(e)).append("\n");
        return sb.toString();
    }

    /**
     * 追加一条：新的放最上面，只留最近 MAX_ENTRIES 条，总长不超过 MAX_LOG。
     * 加锁是因为可能不止一个线程同时崩，别把文件写花。
     */
    private static synchronized void appendCrash(Context c, String entry) {
        try {
            String all = entry + readRaw(crashLog(c), MAX_LOG);
            // 数到第 MAX_ENTRIES+1 个分隔行就从那里截掉，等于只留最近 MAX_ENTRIES 条
            int cut = -1, from = 0, count = 0;
            while (true) {
                int i = all.indexOf("===== ", from);
                if (i < 0) break;
                count++;
                if (count == MAX_ENTRIES + 1) { cut = i; break; }
                from = i + 6;
            }
            if (cut > 0) all = all.substring(0, cut);
            if (all.length() > MAX_LOG) {
                all = all.substring(0, MAX_LOG) + "\n……（更早的记录已丢弃）\n";
            }
            File f = crashLog(c);
            File dir = f.getParentFile();
            if (dir != null) dir.mkdirs();
            Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            w.write(all);
            w.close();
        } catch (Exception ignored) {
        }
    }

    /** 原样读，不加省略号，写回时直接用 */
    private static String readRaw(File f, int max) {
        if (f == null || !f.isFile()) return "";
        StringBuilder sb = new StringBuilder();
        try {
            Reader r = new InputStreamReader(new FileInputStream(f), "UTF-8");
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > max) break;
            }
            r.close();
        } catch (Exception ignored) {
        }
        return sb.toString();
    }

    private static String readStream(InputStream in, int max) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            Reader r = new InputStreamReader(in, "UTF-8");
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > max) break;
            }
            r.close();
        } catch (Exception ignored) {
        }
        return sb.length() > max ? sb.substring(0, max) + "\n……" : sb.toString();
    }
}
