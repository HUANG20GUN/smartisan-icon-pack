package com.smartisan.icont;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 在线壁纸的磁盘缓存：cache/wm 下每张一个 .s（320 宽缩略图）。
 * 上限 200MB，超了按最后修改时间从旧到新删，直到回到上限以内。
 * 「我的」页的缓存数字与一键清理也走这里，壁纸页每次进入顺手 trim 一次。
 */
final class WmCache {

    /** 上限 200MB */
    private static final long MAX = 200L * 1024 * 1024;

    private WmCache() { }

    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "wm");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 缓存目录里所有文件加起来多少字节 */
    static long size(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) {
            for (File f : fs) n += f.length();
        }
        return n;
    }

    /** 超过上限就按最久没用过（lastModified 最早的）开始删，删到不超为止 */
    static void trim(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs == null || fs.length == 0) return;
        long total = 0;
        for (File f : fs) total += f.length();
        if (total <= MAX) return;
        List<File> list = new ArrayList<File>();
        Collections.addAll(list, fs);
        Collections.sort(list, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                long x = a.lastModified(), y = b.lastModified();
                return x < y ? -1 : (x == y ? 0 : 1);
            }
        });
        for (File f : list) {
            if (total <= MAX) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    /** 一键清空，返回删掉多少字节 */
    static long clear(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) {
            for (File f : fs) {
                n += f.length();
                f.delete();
            }
        }
        return n;
    }
}
