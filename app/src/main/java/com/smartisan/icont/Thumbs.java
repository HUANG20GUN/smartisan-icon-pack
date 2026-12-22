package com.smartisan.icont;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 壁纸缩略图的公共设施：
 * - 固定 3 个线程排队解码，快速滑动时由调用方暂停提交，不会同时开十几个线程；
 * - 内存缓存：离开壁纸页再回来，缩略图直接复用，不再重新解码；
 * - 每张本地壁纸在 tiny_sheet.png 里有一枚 12×22 的微型图，先用它顶着（模糊），加载完再换成清晰的。
 */
final class Thumbs {

    static final ExecutorService POOL = Executors.newFixedThreadPool(3, new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "thumb");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        }
    });

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(Math.max(8, (int) (Runtime.getRuntime().maxMemory() / 1024 / 8))) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b == null ? 1 : Math.max(1, b.getByteCount() / 1024);
        }
    };

    private static final Map<String, Bitmap> TINY = new HashMap<String, Bitmap>();
    private static final Map<String, Bitmap> SCALED = new HashMap<String, Bitmap>();
    private static boolean tinyLoaded;

    private Thumbs() { }

    /** 一次性读入微型图拼版；很快，在主线程调用即可 */
    static void loadTiny(AssetManager am, List<String> keys) {
        if (tinyLoaded) return;
        tinyLoaded = true;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap sheet = BitmapFactory.decodeStream(am.open("wallpapers/tiny_sheet.png"), null, o);
            if (sheet == null) return;
            int cols = sheet.getWidth() / 12;
            for (int i = 0; i < keys.size(); i++) {
                int x = (i % cols) * 12, y = (i / cols) * 22;
                if (x + 12 > sheet.getWidth() || y + 22 > sheet.getHeight()) break;
                TINY.put(keys.get(i), Bitmap.createBitmap(sheet, x, y, 12, 22));
            }
        } catch (IOException ignored) {
        }
    }

    /** 按目标尺寸放大好的模糊占位图（同一尺寸只做一次） */
    static Bitmap placeholder(String key, int w, int h) {
        Bitmap tiny = TINY.get(key);
        if (tiny == null || w <= 0 || h <= 0) return null;
        String k = key + "@" + w + "x" + h;
        Bitmap b = SCALED.get(k);
        if (b == null) {
            b = Bitmap.createScaledBitmap(tiny, w, h, true);
            SCALED.put(k, b);
        }
        return b;
    }

    /** 给页面切换动画用的小图：放进 Intent 里的位图不能太大（Binder 单次上限约 1MB） */
    static Bitmap small(Bitmap b, int w) {
        if (b == null) return null;
        if (b.getWidth() <= w) return b;
        int h = Math.max(1, Math.round((float) b.getHeight() * w / b.getWidth()));
        return Bitmap.createScaledBitmap(b, w, h, true);
    }

    static Bitmap cached(String key) {
        Bitmap b = CACHE.get(key);
        return b;
    }

    static void keep(String key, Bitmap b) {
        if (b != null) CACHE.put(key, b);
    }

    /** 按最短边采样解码：比 target 大一倍以上就缩一半 */
    static Bitmap decode(byte[] data, int target) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / sample > target * 2) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    }

    /** 内存缩略图缓存目前占了多少字节，「我的」页显示用 */
    static long usedBytes() {
        return (long) CACHE.size() * 1024L;
    }

    /** 一键清空内存里的缩略图与放大过的模糊图，小图拼版标记复位，下次进壁纸页会重建 */
    static void clearAll() {
        CACHE.evictAll();
        SCALED.clear();
        TINY.clear();
        tinyLoaded = false;
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }
}
