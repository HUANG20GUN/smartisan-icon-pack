package com.smartisan.icont;

import android.view.MotionEvent;
import android.view.View;

/**
 * 统一的按压反馈：按下微缩 + 降透明度，松手复位并触发点击。
 * 用来代替系统默认水波纹，全局手感一致。
 */
public final class PressFx {

    private PressFx() { }

    public static void attach(View v) {
        attach(v, 0.97f, 1f);
    }

    public static void attach(View v, float scale, float alpha) {
        final float s = scale;
        final float a = alpha;
        final float slop = v.getResources().getDisplayMetrics().density * 10f;
        v.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            boolean moved;

            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        moved = false;
                        downX = e.getX();
                        downY = e.getY();
                        Fx.pressIn(view, s, a);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getX() - downX) > slop
                                || Math.abs(e.getY() - downY) > slop) {
                            moved = true;
                            reset(view);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        reset(view);
                        if (!moved) view.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        reset(view);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private static void reset(View v) {
        Fx.pressOut(v);
    }
}
