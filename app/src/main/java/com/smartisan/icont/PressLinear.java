package com.smartisan.icont;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/**
 * 列表行容器。两种按压方式：
 * - 默认：按下轻微缩小、松开回弹（整块卡片）；
 * - 高亮模式（setHighlight(true)）：按下时行底色平滑浮出一层浅灰，松开淡出，用于白卡里的文字行。
 */
public class PressLinear extends LinearLayout {
    private ColorDrawable hl;
    private ObjectAnimator hlAnim;

    public PressLinear(Context c) { super(c); }
    public PressLinear(Context c, AttributeSet a) { super(c, a); }

    /** 切换为「浅灰高亮」按压方式 */
    public void setHighlight(boolean on) {
        if (!on) { hl = null; return; }
        hl = new ColorDrawable(0x0D000000);
        hl.setAlpha(0);
        setBackground(hl);
    }

    @Override public void setPressed(boolean p) {
        super.setPressed(p);
        if (hl == null) {
            if (p) Fx.pressIn(this, 0.975f, 1f);
            else Fx.pressOut(this);
            return;
        }
        if (hlAnim != null) hlAnim.cancel();
        hlAnim = ObjectAnimator.ofInt(hl, "alpha", hl.getAlpha(), p ? 255 : 0);
        hlAnim.setDuration(p ? 90 : 320);
        // 淡出不用回弹曲线：回弹会把透明度推过 255，颜色会算错
        hlAnim.setInterpolator(Fx.EASE);
        hlAnim.start();
    }
}
