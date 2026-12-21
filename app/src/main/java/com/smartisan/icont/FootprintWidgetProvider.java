package com.smartisan.icont;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;

/**
 * 「今日足迹」桌面小组件：一张图 + 底部一条半透明黑色带写标题和日期，点整块打开 App。
 * 解码放在后台线程，解完再 updateAppWidget，不在 onReceive 里干重活。
 */
public class FootprintWidgetProvider extends AppWidgetProvider {

    /**
     * 小组件图尺寸：带进 RemoteViews 的 Bitmap 要过 Binder，上限约 1MB。
     * 足迹是 1080×2340 的竖图，只限宽 800 的话高还有 1733，RGB 约占 5.5MB，必抛 TransactionTooLargeException。
     * 所以先按 16:9 居中裁成横图，再缩到 720×405（约 1.1MB 原始像素，parcel 时还会压）。
     */
    private static final int WIDGET_W = 720;
    private static final int WIDGET_H = 405;
    /** 解码时先按宽度取到这个值再裁，避免整张竖图都读进内存 */
    private static final int DECODE_WIDTH = 800;

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        // push 是异步的，用 goAsync 拖住进程，画完再 finish，否则进程可能在解码途中被回收
        final PendingResult pr = goAsync();
        if (ids == null || ids.length == 0) {
            pr.finish();
            return;
        }
        push(context.getApplicationContext(), mgr, ids, new Runnable() {
            @Override public void run() { pr.finish(); }
        });
    }

    /** 闹钟响过、设完壁纸后刷新所有实例（组件不会自己知道内容变了） */
    static void refreshAll(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            ComponentName cn = new ComponentName(c, FootprintWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids != null && ids.length > 0) push(c.getApplicationContext(), mgr, ids, null);
        } catch (Exception e) {
            App.mark(c, "小组件刷新失败：" + e.getClass().getSimpleName());
        }
    }

    private static void push(final Context c, final AppWidgetManager mgr, final int[] ids,
                             final Runnable done) {
        if (ids == null || ids.length == 0) {
            finishOnMain(done);
            return;
        }
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                try {
                    String[] row = FootprintAuto.todayRow(c);
                    Bitmap bmp = row == null ? null
                            : FootprintAuto.decode(c, "wallpapers/" + row[0], DECODE_WIDTH);
                    // 竖图先裁成横图再缩，既过得了 Binder，也不会被 centerCrop 裁掉中间以外的地方
                    bmp = cropCenter(bmp, WIDGET_W, WIDGET_H);
                    for (int id : ids) {
                        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_footprint);
                        if (bmp != null) rv.setImageViewBitmap(R.id.widgetImage, bmp);
                        else rv.setImageViewResource(R.id.widgetImage, R.mipmap.ic_launcher);
                        rv.setTextViewText(R.id.widgetTitle,
                                row == null ? c.getString(R.string.widget_desc) : row[2]);
                        rv.setTextViewText(R.id.widgetDate,
                                row == null ? "" : "足迹 · " + cnDate(row[1]));

                        Intent it = new Intent(c, MainActivity.class);
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        PendingIntent pi = PendingIntent.getActivity(c, id, it,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                        rv.setOnClickPendingIntent(R.id.widgetRoot, pi);
                        mgr.updateAppWidget(id, rv);
                    }
                } catch (Exception e) {
                    App.mark(c, "小组件绘制失败：" + e.getClass().getSimpleName());
                } finally {
                    finishOnMain(done);
                }
            }
        });
    }

    private static void finishOnMain(final Runnable done) {
        if (done == null) return;
        new Handler(Looper.getMainLooper()).post(done);
    }

    /**
     * 按目标比例居中裁剪再缩放。竖图 1080×2340 取中间 16:9 那条横带，
     * 相当于「以画面中心为准的横构图」，比直接 centerCrop 更可控，也不会把整张图缩成一条。
     */
    private static Bitmap cropCenter(Bitmap src, int outW, int outH) {
        if (src == null) return null;
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            if (w <= 0 || h <= 0) return null;
            float want = outW / (float) outH;
            float have = w / (float) h;
            int cw;
            int ch;
            if (have > want) {
                ch = h;
                cw = Math.round(h * want);
            } else {
                cw = w;
                ch = Math.round(w / want);
            }
            int x = (w - cw) / 2;
            int y = (h - ch) / 2;
            Bitmap crop = (x == 0 && y == 0 && cw == w && ch == h)
                    ? src : Bitmap.createBitmap(src, x, y, cw, ch);
            Bitmap out = Bitmap.createScaledBitmap(crop, outW, outH, true);
            if (crop != out && crop != src) crop.recycle();
            if (src != out) src.recycle();
            return out;
        } catch (Exception e) {
            return src;
        }
    }

    /** 2020-10-26 → 2020年10月26日；解析不了就原样返回 */
    private static String cnDate(String d) {
        if (d == null || d.length() != 10 || d.charAt(4) != '-' || d.charAt(7) != '-') return d;
        try {
            return Integer.parseInt(d.substring(0, 4)) + "年"
                    + Integer.parseInt(d.substring(5, 7)) + "月"
                    + Integer.parseInt(d.substring(8, 10)) + "日";
        } catch (Exception e) {
            return d;
        }
    }
}
