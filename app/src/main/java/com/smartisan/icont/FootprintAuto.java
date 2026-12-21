package com.smartisan.icont;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 「足迹每日壁纸」：每天凌晨 00:05 把当天的足迹换成桌面壁纸（只设桌面，不动锁屏）。
 * 开关默认关；开的时候先立刻设一次，再排明天的闹钟。
 * 所有解码/设壁纸都在后台线程，出错只留痕，不 toast、不崩。
 */
final class FootprintAuto {

    private FootprintAuto() { }

    static final String PREFS = "footprint_auto";
    static final String KEY_ENABLED = "enabled";
    static final String KEY_LAST_DATE = "last_date";
    static final String KEY_LAST_FILE = "last_file";
    static final int ALARM_REQUEST = 7101;
    static final String ACTION_DAILY = "com.smartisan.icont.FOOTPRINT_DAILY";

    private static final String INDEX = "wallpapers/index.txt";

    static boolean enabled(Context c) {
        return prefs(c).getBoolean(KEY_ENABLED, false);
    }

    /** 打开时立刻设一次今天的，并排明天的闹钟；关掉时撤闹钟，已经设上的壁纸保持不动 */
    static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ENABLED, on).apply();
        if (on) {
            scheduleNext(c);
            applyToday(c, true);
        } else {
            cancelAlarm(c);
        }
    }

    /** 排明天 00:05 的闹钟。用 setAndAllowWhileIdle，深度休眠也会在这个点附近醒一次 */
    static void scheduleNext(Context c) {
        try {
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, 0);
            t.set(Calendar.MINUTE, 0);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            t.add(Calendar.DAY_OF_MONTH, 1);
            t.add(Calendar.MINUTE, 5);

            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi(c));
        } catch (Exception e) {
            App.mark(c, "足迹闹钟排期失败：" + e.getClass().getSimpleName());
        }
    }

    static void cancelAlarm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi(c));
        } catch (Exception ignored) { }
    }

    /** targetSdk 33 下必须显式给 FLAG_IMMUTABLE，否则发 PendingIntent 直接崩 */
    private static PendingIntent pi(Context c) {
        Intent i = new Intent(c, FootprintReceiver.class).setAction(ACTION_DAILY);
        return PendingIntent.getBroadcast(c, ALARM_REQUEST, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void applyToday(Context c, boolean force) {
        applyToday(c, force, null);
    }

    /**
     * 把今天的足迹设成桌面。
     *
     * @param force 忽略「今天已经设过同一张」的记录
     * @param done  做完（成功或失败）回主线程回调，广播里用它结束 goAsync
     */
    static void applyToday(final Context ctx, final boolean force, final Runnable done) {
        final Context c = ctx.getApplicationContext();
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                try {
                    List<String[]> rs = rows(c);
                    if (rs.isEmpty()) return;
                    Calendar now = Calendar.getInstance();
                    String[] dates = new String[rs.size()];
                    for (int i = 0; i < rs.size(); i++) dates[i] = rs.get(i)[1];
                    int idx = TodayFootprint.pick(dates,
                            now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
                    if (idx < 0) return;
                    String[] row = rs.get(idx);

                    String today = date(now);
                    SharedPreferences sp = prefs(c);
                    if (!force
                            && today.equals(sp.getString(KEY_LAST_DATE, ""))
                            && row[0].equals(sp.getString(KEY_LAST_FILE, ""))) {
                        // today 已经设过这同一张，重装/重启后不重复折腾
                        return;
                    }

                    Bitmap bmp = decode(c, "wallpapers/" + row[0], screenWidth(c));
                    if (bmp == null) return;
                    WallpaperManager wm = WallpaperManager.getInstance(c);
                    if (Build.VERSION.SDK_INT >= 24) {
                        wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM);
                    } else {
                        wm.setBitmap(bmp);
                    }
                    // setBitmap 是同步拷贝，设完就能回收，2171 张图的世界里省一点内存
                    bmp.recycle();

                    sp.edit().putString(KEY_LAST_DATE, today)
                            .putString(KEY_LAST_FILE, row[0]).apply();
                    App.mark(c, "足迹壁纸已更新");
                } catch (Exception e) {
                    App.mark(c, "足迹壁纸更新失败：" + e.getClass().getSimpleName());
                } finally {
                    if (done != null) new Handler(Looper.getMainLooper()).post(done);
                }
            }
        });
    }

    /** 给小组件用：今天该显示哪一张，挑不到返回 null */
    static String[] todayRow(Context c) {
        try {
            List<String[]> rs = rows(c);
            if (rs.isEmpty()) return null;
            Calendar now = Calendar.getInstance();
            String[] dates = new String[rs.size()];
            for (int i = 0; i < rs.size(); i++) dates[i] = rs.get(i)[1];
            int idx = TodayFootprint.pick(dates,
                    now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
            return idx < 0 ? null : rs.get(idx);
        } catch (Exception e) {
            return null;
        }
    }

    /** 索引只在这里解析一次，设壁纸和小组件共用，别复制三份 */
    static List<String[]> rows(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(c.getAssets().open(INDEX), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 1 || p[0].trim().isEmpty()) continue;
                out.add(new String[]{p[0].trim(),
                        p.length > 1 ? p[1].trim() : "",
                        p.length > 2 ? p[2].trim() : p[0].trim()});
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
        return out;
    }

    /** 采样解码到 target 宽以内，写法和 MainActivity.decode 一致 */
    static Bitmap decode(Context c, String asset, int target) {
        try {
            byte[] data = readAll(c.getAssets().open(asset));
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / sample > target) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    /** 桌面宽度，封顶 1080：原图 1080×2340 一档，再大只是浪费内存 */
    private static int screenWidth(Context c) {
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                DisplayMetrics m = new DisplayMetrics();
                wm.getDefaultDisplay().getRealMetrics(m);
                return Math.min(1080, m.widthPixels);
            }
        } catch (Exception ignored) { }
        return 720;
    }

    static String date(Calendar c) {
        return c.get(Calendar.YEAR) + "-" + two(c.get(Calendar.MONTH) + 1) + "-" + two(c.get(Calendar.DAY_OF_MONTH));
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
