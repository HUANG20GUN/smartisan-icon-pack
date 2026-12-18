package com.smartisan.icont;

import android.view.View;
import android.widget.AbsListView;

/**
 * 统一滚动手感：关掉边缘拉伸光效、渐隐边与滚动条，并把惯性速度压到 0.62。
 * 目标是 Smartisan OS 那种「滑得动但不发飘、松手自然减速」的沉稳感。
 */
public final class ScrollTune {

    private ScrollTune() { }

    /** GridView / ListView 等 AbsListView */
    public static void tune(AbsListView v) {
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
        v.setFadingEdgeLength(0);
        v.setSmoothScrollbarEnabled(false);
        try {
            java.lang.reflect.Method m = AbsListView.class
                    .getDeclaredMethod("setVelocityScale", float.class);
            m.setAccessible(true);
            m.invoke(v, Float.valueOf(0.62f));
        } catch (Throwable ignore) {
            // 部分 ROM 没有这个隐藏方法，忽略即可，不影响其余手感设置
        }
    }

    /** 横向的图源标签条 */
    public static void tuneH(View v) {
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
    }
}
