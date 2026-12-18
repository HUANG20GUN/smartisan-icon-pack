package com.smartisan.icont;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.AbsListView;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * 全 App 共用的动效参数。思路是「按下立刻有反应，松开慢慢回弹」：
 * 按下去几乎不花时间就到位，松开后带一点弹性回到原位，幅度都很小，不抢戏。
 */
final class Fx {

    /** 快进慢出：进场、滑动结束用 */
    static final Interpolator EASE;
    /** 轻微回弹：松手、出现时用 */
    static final Interpolator SPRING;

    static {
        Interpolator ease, spring;
        try {
            ease = new PathInterpolator(0.2f, 0f, 0f, 1f);
        } catch (Exception e) {
            ease = new DecelerateInterpolator(1.6f);
        }
        try {
            spring = new PathInterpolator(0.2f, 1.3f, 0.4f, 1f);
        } catch (Exception e) {
            spring = new DecelerateInterpolator(1.6f);
        }
        EASE = ease;
        SPRING = spring;
    }

    private Fx() { }

    /** 按下：60ms 内缩小到 scale（透明度默认不变，卡片按下去不该「变灰」） */
    static void pressIn(View v, float scale, float alpha) {
        v.animate().cancel();
        v.animate().scaleX(scale).scaleY(scale).alpha(alpha)
                .setDuration(60).setInterpolator(EASE).start();
    }

    /** 松开：带回弹地回到原样 */
    static void pressOut(View v) {
        v.animate().cancel();
        v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(340).setInterpolator(SPRING).start();
    }

    /** 图标颜色从 from 平滑过渡到 to */
    static void tint(final ImageView iv, int from, int to, long dur) {
        if (from == to) { iv.setColorFilter(to); return; }
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setEvaluator(new ArgbEvaluator());
        a.setDuration(dur);
        a.setInterpolator(EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                iv.setColorFilter((Integer) an.getAnimatedValue());
            }
        });
        a.start();
    }

    /** 文字颜色从 from 平滑过渡到 to */
    static void color(final TextView tv, int from, int to, long dur) {
        if (from == to) { tv.setTextColor(to); return; }
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setEvaluator(new ArgbEvaluator());
        a.setDuration(dur);
        a.setInterpolator(EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                tv.setTextColor((Integer) an.getAnimatedValue());
            }
        });
        a.start();
    }

    /** 一个 0→1 的过渡，回调里自己决定怎么改 */
    static void tween(float from, float to, long dur, final Tween cb) {
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(dur);
        a.setInterpolator(EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                cb.on((Float) an.getAnimatedValue());
            }
        });
        a.start();
    }

    interface Tween {
        void on(float t);
    }

    /**
     * 给整张列表加按压反馈。按下的是哪一项就缩哪一项，手指一开始滑动就复原。
     * 这里不拦截触摸事件，列表照常滚动、照常响应点击。
     */
    static void listPress(final AbsListView list) {
        list.setOnTouchListener(new View.OnTouchListener() {
            View pressed;
            float x, y;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getX();
                        y = e.getY();
                        pressed = null;
                        int pos = list.pointToPosition((int) x, (int) y);
                        if (pos >= 0 && pos < list.getCount()) {
                            View child = list.getChildAt(pos - list.getFirstVisiblePosition());
                            if (child != null && child.getVisibility() == View.VISIBLE) {
                                pressed = child;
                                pressIn(child, 0.97f, 1f);
                            }
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (pressed != null) {
                            float slop = 10f * v.getResources().getDisplayMetrics().density;
                            float dx = e.getX() - x, dy = e.getY() - y;
                            if (dx * dx + dy * dy > slop * slop) {
                                pressOut(pressed);
                                pressed = null;
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (pressed != null) {
                            pressOut(pressed);
                            pressed = null;
                        }
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }
}
