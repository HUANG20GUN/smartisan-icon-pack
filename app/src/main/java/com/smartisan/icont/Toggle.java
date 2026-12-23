package com.smartisan.icont;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * 自绘胶囊开关（48×28dp）：开是砖橙、关是浅灰，白点跟手滑过去。
 * 不用系统 Switch，是因为各家 ROM 的 thumb/track 尺寸和内边距都不一样，
 * 48×28 的尺寸在真机上保证不了；自绘在哪台机器上都一样，也不引 AndroidX。
 */
public class Toggle extends View {

    /** 用户点击、状态真的变了之后回调；代码里 setChecked 同步状态不回调，避免死循环 */
    public interface OnChange {
        void onChanged(Toggle t, boolean on);
    }

    private static final int TRACK_ON = 0xFFEA7D45;   // 橙色强调
    private static final int TRACK_OFF = 0xFFD9DCE3;  // 关掉：与描边同灰
    private static final int THUMB = 0xFFFFFFFF;
    private static final int ANIM_MS = 150;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final RectF dot = new RectF();

    private boolean on;
    private float t;          // 0 = 关，1 = 开，动画中的中间值
    private OnChange change;
    private ValueAnimator anim;

    public Toggle(Context c) {
        super(c);
        init();
    }

    public Toggle(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    private void init() {
        setClickable(true);
        paint.setStyle(Paint.Style.FILL);
    }

    public void setOnChange(OnChange l) {
        change = l;
    }

    public boolean isChecked() {
        return on;
    }

    /** 只改状态，不回调。初始化、外部同步都用这个 */
    public void setChecked(boolean value, boolean animate) {
        if (on == value) {
            t = value ? 1f : 0f;
            invalidate();
            return;
        }
        on = value;
        if (animate) {
            slide(value ? 1f : 0f);
        } else {
            stop();
            t = value ? 1f : 0f;
            invalidate();
        }
    }

    /** 用户点了一下：翻状态、回调、给一次短震动。点行和点开关都走这里 */
    public void toggle() {
        boolean value = !on;
        setChecked(value, true);
        if (change != null) change.onChanged(this, value);
        if (getContext() instanceof Activity) Ui.tap((Activity) getContext());
        announceForAccessibility(value ? getContext().getString(R.string.switch_on)
                : getContext().getString(R.string.switch_off));
    }

    @Override public boolean performClick() {
        toggle();
        return true;
    }

    private void slide(float target) {
        stop();
        anim = ValueAnimator.ofFloat(t, target);
        anim.setDuration(ANIM_MS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    private void stop() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;

        paint.setColor(blend(TRACK_OFF, TRACK_ON, t));
        track.set(0f, 0f, w, h);
        cv.drawRoundRect(track, r, r, paint);

        float pad = Math.max(2f, h * 0.107f);   // 28dp 高时约 3dp
        float dr = r - pad;
        float left = dr + pad;
        float right = w - dr - pad;
        float cx = left + (right - left) * t;

        paint.setColor(THUMB);
        dot.set(cx - dr, r - dr, cx + dr, r + dr);
        cv.drawOval(dot, paint);
    }

    private static int blend(int from, int to, float t) {
        float f = t < 0f ? 0f : (t > 1f ? 1f : t);
        return Color.argb(
                Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * f),
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * f),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * f),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f));
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
