package com.smartisan.icont;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * 壁纸预览页的缩放滑杆，自己画：浅灰细轨、橙色已走过的一段、白色圆钮。
 * 手指按到轨道任何位置都直接跳过去，圆钮按住时会稍微变大一点。
 */
public class ZoomSlider extends View {

    public interface OnChange {
        void onChange(int progress, boolean fromUser);
    }

    private static final int MAX = 100;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private OnChange listener;
    private int progress;
    private float knobR, knobRTarget;
    private ValueAnimator knobAnim;
    private boolean pressed;

    public ZoomSlider(Context c) { super(c); init(); }
    public ZoomSlider(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        int d = Ui.dp(getContext(), 1);
        track.setColor(0xFFDBDEE6);
        fill.setColor(0xFFFC7732);
        knob.setColor(0xFFFFFFFF);
        knob.setShadowLayer(4 * d, 0, 1 * d, 0x26000000);
        knobLine.setColor(0xFFD8DCE4);
        knobLine.setStyle(Paint.Style.STROKE);
        knobLine.setStrokeWidth(d);
        knobR = knobRTarget = 9 * d;
        // 阴影在软件绘制下才稳定，这个小控件用软件绘制没有负担
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setOnChangeListener(OnChange l) { listener = l; }

    public void setProgress(int p) {
        progress = Math.max(0, Math.min(MAX, p));
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 32));
    }

    @Override protected void onDraw(Canvas c) {
        int d = Ui.dp(getContext(), 1);
        float left = knobR + d, right = getWidth() - knobR - d;
        if (right <= left) return;
        float cy = getHeight() / 2f, half = 1.5f * d;
        float t = progress / (float) MAX;
        r.set(left, cy - half, right, cy + half);
        c.drawRoundRect(r, half, half, track);
        float px = left + (right - left) * t;
        r.set(left, cy - half, px, cy + half);
        if (px > left) c.drawRoundRect(r, half, half, fill);
        c.drawCircle(px, cy, knobR, knob);
        c.drawCircle(px, cy, knobR, knobLine);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int d = Ui.dp(getContext(), 1);
        float left = knobR + d, right = getWidth() - knobR - d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = true;
                grow();
                update(e.getX(), left, right, true);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed) update(e.getX(), left, right, true);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                grow();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return false;
        }
    }

    private void update(float x, float left, float right, boolean fromUser) {
        if (right <= left) return;
        float t = Math.max(0f, Math.min(1f, (x - left) / (right - left)));
        progress = Math.round(t * MAX);
        invalidate();
        if (listener != null) listener.onChange(progress, fromUser);
    }

    /** 圆钮按住时从 9dp 长到 11dp，松手缩回 */
    private void grow() {
        int d = Ui.dp(getContext(), 1);
        knobRTarget = (pressed ? 11 : 9) * d;
        if (knobAnim != null) knobAnim.cancel();
        knobAnim = ValueAnimator.ofFloat(knobR, knobRTarget);
        knobAnim.setDuration(160);
        knobAnim.setInterpolator(Fx.EASE);
        knobAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                knobR = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        knobAnim.start();
    }
}
