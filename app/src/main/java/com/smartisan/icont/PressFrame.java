package com.smartisan.icont;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** 按下时轻微缩小、松开回弹的叠放容器，用在大卡片上 */
public class PressFrame extends FrameLayout {
    public PressFrame(Context c) { super(c); }
    public PressFrame(Context c, AttributeSet a) { super(c, a); }

    @Override public void setPressed(boolean p) {
        super.setPressed(p);
        if (p) Fx.pressIn(this, 0.98f, 1f);
        else Fx.pressOut(this);
    }
}
