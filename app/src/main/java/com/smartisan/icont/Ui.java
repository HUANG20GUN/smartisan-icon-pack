package com.smartisan.icont;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 界面公用件：字体、底部导航、分类胶囊、底部说明卡。
 * 风格是冷灰底、纯白卡、橙色渐变，橙色只落在选中的地方。
 */
final class Ui {

    /** 底栏四项：首页 0 / 壁纸 1 / 铃声 2 / 我的 3。图标页不占底栏，入口在「我的 › 素材」 */
    private static final int[] TAB_ROOT = {R.id.tab0, R.id.tab1, R.id.tab2, R.id.tab3};
    private static final int[] TAB_ICON = {R.id.tabIcon0, R.id.tabIcon1, R.id.tabIcon2, R.id.tabIcon3};
    private static final int[] TAB_LABEL = {R.id.tabLabel0, R.id.tabLabel1, R.id.tabLabel2, R.id.tabLabel3};
    private static final Class<?>[] TAB_TARGET = {
            MainActivity.class, WallpaperActivity.class, SoundActivity.class, MineActivity.class};
    // ---------------- 动画：全应用统一的一组时长，各处引用，不再各写各的数字 ----------------
    /** 图片解码完成后的淡入 */
    static final int FADE_MS = 200;
    /** 底部卡片滑上来 / 滑下去 */
    static final int CARD_IN_MS = 340;
    static final int CARD_OUT_MS = 220;
    /** 遮罩淡入淡出 */
    static final int SCRIM_MS = 220;
    /** 页面切换（预览页放大进入 / 缩回退出） */
    static final int PAGE_IN_MS = 300;
    static final int PAGE_OUT_MS = 260;

    /** 底栏选中项长出来的时长 */
    static final int TAB_MS = 180;
    /** 底栏未选中图标灰 */
    private static final int OFF_COLOR = Color.parseColor("#8A8F99");
    /** 底栏未选中文字灰（与图标同色） */
    private static final int ON_COLOR = Color.parseColor("#8A8F99");
    /** 底栏选中文字橙 */
    private static final int TAB_ON_TEXT = Color.parseColor("#EA7D45");

    /** 界面字体：0 HarmonyOS Sans，1 阿里巴巴普惠体，2 系统默认 */
    static final String PREFS = "ui";
    static final String KEY_FONT = "font";
    /** 字体文件放在 assets/fonts/ 下，用 createFromAsset 读取 */
    private static final String[][] FONT_FILES = {
            {"fonts/harmony_regular.ttf", "fonts/harmony_medium.ttf"},
            {"fonts/puhui_regular.ttf", "fonts/puhui_medium.ttf"},
    };
    private static Typeface[][] fontCache;

    private Ui() { }

    // ---------------- 字体 ----------------

    static int fontIndex(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_FONT, 0);
    }

    static String fontName(Context c, int index) {
        switch (index) {
            case 1: return "阿里巴巴普惠体";
            case 2: return "系统默认";
            default: return "HarmonyOS Sans";
        }
    }

    static void setFont(Context c, int index) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_FONT, index).apply();
    }

    /** 当前设置下，正文 / 标题各用哪一个 Typeface；选「系统默认」或读取失败时返回 null */
    private static Typeface face(Context c, boolean bold) {
        int index = fontIndex(c);
        if (index < 0 || index >= FONT_FILES.length) return null;
        if (fontCache == null) fontCache = new Typeface[FONT_FILES.length][];
        int slot = bold ? 1 : 0;
        if (fontCache[index] == null) fontCache[index] = new Typeface[2];
        if (fontCache[index][slot] == null) {
            try {
                fontCache[index][slot] = Typeface.createFromAsset(c.getAssets(), FONT_FILES[index][slot]);
            } catch (Exception e) {
                // 字体文件读不出来就退回系统字体，不能让页面打不开
                fontCache[index][slot] = null;
            }
        }
        return fontCache[index][slot];
    }

    /**
     * 给一棵视图树换上当前字体：原本要加粗的文字用 Medium，其余用 Regular。
     * 可以重复调用，已经换过的视图不会被降回 Regular。
     */
    static void applyFont(Context c, View v) {
        if (v == null || fontIndex(c) == 2) return;
        Typeface reg = face(c, false);
        Typeface med = face(c, true);
        if (reg == null || med == null) return;
        style(c, v, reg, med);
    }

    private static void style(Context c, View v, Typeface reg, Typeface med) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface cur = t.getTypeface();
            boolean bold = cur == med || (cur != null && cur.isBold()) || t.getPaint().isFakeBoldText();
            t.getPaint().setFakeBoldText(false);
            t.setTypeface(bold ? med : reg);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) style(c, g.getChildAt(i), reg, med);
        }
    }

    /** 运行中切换某段文字的粗细（代替以前的伪粗体） */
    static void bold(TextView t, boolean on) {
        Typeface tf = face(t.getContext(), on);
        if (tf == null) {
            t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            return;
        }
        t.getPaint().setFakeBoldText(false);
        t.setTypeface(tf);
    }

    // ---------------- 窗口 ----------------

    /** 浅色状态栏与导航栏图标 */
    static void bars(Activity a) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            a.getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------- 底部导航 ----------------

    /** 上一页已经把选中圆过渡播完了，这一页进来时不再重播出现动画 */
    private static boolean skipTabAnim = false;
    /** 正在切页，忽略连点 */
    private static boolean switching;

    /** 绑定底部导航；current 为当前页序号，其余三项点击后切换页面 */
    static void tabs(final Activity a, int current) {
        for (int i = 0; i < TAB_ROOT.length; i++) {
            final int index = i;
            View root = a.findViewById(TAB_ROOT[i]);
            if (root == null) continue;
            boolean on = (i == current);
            ImageView icon = (ImageView) a.findViewById(TAB_ICON[i]);
            icon.animate().cancel();
            icon.setBackgroundResource(on ? R.drawable.bg_tab_on : R.drawable.bg_tab_off);
            icon.getBackground().setAlpha(255);
            icon.setColorFilter(on ? Color.WHITE : OFF_COLOR);
            TextView label = (TextView) a.findViewById(TAB_LABEL[i]);
            label.setTextColor(on ? TAB_ON_TEXT : ON_COLOR);
            bold(label, on);
            if (on && !skipTabAnim) {
                // 选中项：180ms 从 0.94 长到 1.0，轻缩放一下
                icon.setAlpha(1f);
                icon.setScaleX(0.94f);
                icon.setScaleY(0.94f);
                icon.animate().scaleX(1f).scaleY(1f)
                        .setDuration(TAB_MS).setInterpolator(Fx.EASE).start();
            } else {
                icon.setAlpha(1f);
                icon.setScaleX(1f);
                icon.setScaleY(1f);
            }
            if (!on) {
                root.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        switchTab(a, current, index);
                    }
                });
            }
        }
        skipTabAnim = false;
    }

    /**
     * 点底部导航：先在当前页把「旧的圆收起、新的圆展开、颜色渐变」播完，
     * 再切到新页面；新页面的导航直接是结束状态，看起来就是选中的圆在同一根导航栏里换了位置。
     */
    private static void switchTab(final Activity a, int from, final int to) {
        if (switching || from == to) return;
        switching = true;

        final ImageView oldIcon = (ImageView) a.findViewById(TAB_ICON[from]);
        final ImageView newIcon = (ImageView) a.findViewById(TAB_ICON[to]);
        final TextView oldLabel = (TextView) a.findViewById(TAB_LABEL[from]);
        final TextView newLabel = (TextView) a.findViewById(TAB_LABEL[to]);
        final int brick = TAB_ON_TEXT;

        // 旧的橙圆淡出，露出下面的灰圆：灰圆做底，上面叠一个橙色圆做淡出
        oldIcon.setBackgroundResource(R.drawable.bg_tab_off);
        final Drawable fade = a.getResources().getDrawable(R.drawable.bg_tab_on).mutate();
        android.graphics.drawable.LayerDrawable ld =
                new android.graphics.drawable.LayerDrawable(new Drawable[]{oldIcon.getBackground(), fade});
        oldIcon.setBackground(ld);
        fade.setAlpha(255);
        Fx.tween(1f, 0f, 200, new Fx.Tween() {
            @Override public void on(float t) { fade.setAlpha((int) (t * 255)); }
        });
        Fx.tint(oldIcon, Color.WHITE, OFF_COLOR, 200);
        Fx.color(oldLabel, brick, ON_COLOR, 200);
        bold(oldLabel, false);

        // 新的橙圆从图标中心展开，图标灰→白，文字灰→橙
        newIcon.setBackgroundResource(R.drawable.bg_tab_on);
        final Drawable newBg = newIcon.getBackground();
        newBg.setAlpha(0);
        Fx.tween(0f, 1f, 220, new Fx.Tween() {
            @Override public void on(float t) { newBg.setAlpha((int) (t * 255)); }
        });
        Fx.tint(newIcon, OFF_COLOR, Color.WHITE, 200);
        Fx.color(newLabel, ON_COLOR, brick, 200);
        bold(newLabel, true);
        newIcon.setScaleX(0.94f);
        newIcon.setScaleY(0.94f);
        newIcon.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(Fx.EASE).start();

        newIcon.postDelayed(new Runnable() {
            @Override public void run() {
                skipTabAnim = true;
                a.startActivity(new Intent(a, TAB_TARGET[to]));
                a.finish();
                // 旧页留在原位不动，新页柔和淡入；两页的导航已经是同一个样子，看不出换了页
                a.overridePendingTransition(R.anim.fx_fade_in, R.anim.fx_hold);
                newIcon.postDelayed(new Runnable() {
                    @Override public void run() { switching = false; }
                }, 400);
            }
        }, 170);
    }

    // ---------------- 分类胶囊 ----------------

    /** 造一枚分类项；选中样式由 chipStyle 切换 */
    /** 分类胶囊：默认就是带底的药丸（未选中浅灰、选中橙），壁纸页和铃声页共用同一套 drawable */
    static TextView chip(Context c, String text) {
        return chip(c, text, true);
    }

    /**
     * pill = true 时是「药丸」样式：没选中也是白底圆角，彼此之间留 8dp，
     * 用在名字长短不一、容易挤成一串的在线图源上；默认样式没选中时只有文字。
     */
    static TextView chip(Context c, String text, boolean pill) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(15f);
        tv.setSingleLine();
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ChipAnim ca = new ChipAnim();
        ca.pill = pill;
        tv.setTag(ca);
        chipStyle(tv, false);
        return tv;
    }

    /** 记着每枚胶囊当前展开到哪一步（0 收起，1 展开）以及正在跑的动画 */
    private static final class ChipAnim {
        ValueAnimator a;
        float t;
        boolean pill;
    }

    /** 选中：橙色渐变胶囊 + 白色中黑；未选中：只有一行灰字。边距跟着一起动画，邻居平滑让位 */
    static void chipStyle(TextView tv, boolean on) {
        Context c = tv.getContext();
        tv.setMinHeight(dp(c, CHIP_H_DP));
        bold(tv, false);
        ViewGroup.LayoutParams lp0 = tv.getLayoutParams();
        if (!(lp0 instanceof LinearLayout.LayoutParams)) return;
        final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) lp0;
        lp.height = dp(c, CHIP_H_DP);

        ChipAnim ca = (ChipAnim) tv.getTag();
        if (ca == null) { ca = new ChipAnim(); tv.setTag(ca); }
        final boolean pill = ca.pill;
        // 选中 = #EFF0F4 胶囊 + 深字；未选中 = 灰字无底（pill 参数只为兼容旧调用保留）
        tv.setBackgroundResource(on ? R.drawable.bg_chip_on : R.drawable.bg_chip_off);
        tv.setTextColor(Color.parseColor(on ? "#2B2D31" : "#8A8F99"));
        if (ca.a != null) ca.a.cancel();
        final ChipAnim fin = ca;
        final TextView ftv = tv;
        final float target = on ? 1f : 0f;
        if (Math.abs(fin.t - target) < 0.001f) {
            applyChip(fin.t, ftv, lp);
        } else {
            fin.a = ValueAnimator.ofFloat(fin.t, target);
            fin.a.setDuration(180);
            fin.a.setInterpolator(Fx.EASE);
            fin.a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator an) {
                    fin.t = (Float) an.getAnimatedValue();
                    applyChip(fin.t, ftv, lp);
                }
            });
            fin.a.start();
        }
        if (on) {
            // 新选中的胶囊轻轻展开一点，再回到原尺寸
            tv.animate().cancel();
            tv.setScaleX(0.98f);
            tv.setScaleY(0.98f);
            tv.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(Fx.EASE).start();
        } else {
            tv.animate().cancel();
            tv.setScaleX(1f);
            tv.setScaleY(1f);
        }
    }

    /** 分类胶囊高度 */
    private static final int CHIP_H_DP = 32;

    /** t = 0 收起：左右 10dp 内边距、无外边距；t = 1 展开：左右 16dp、左右各 -6dp 外边距（文字边缘间距恒为 20dp） */
    private static void applyChip(float t, TextView tv, LinearLayout.LayoutParams lp) {
        Context c = tv.getContext();
        int side = dp(c, Math.round(10 + 6 * t));
        tv.setPadding(side, 0, side, 0);
        // 不再用负外边距抵消展开量：滚动容器已 clipToPadding=false，胶囊展开完整显示
        if (lp.leftMargin != 0 || lp.rightMargin != 0) {
            lp.leftMargin = 0;
            lp.rightMargin = 0;
            tv.setLayoutParams(lp);
        }
    }

    // ---------------- 弹层 ----------------

    /** 底部说明卡：白底圆角，一段正文，一个橙色按钮 */
    static void sheet(final Activity a, String title, String body) {
        buildSheet(a, title, body, null, -1, null);
    }

    /**
     * 底部单选 / 操作列表：标题 + 若干行，点一行回调。
     * checked >= 0 时在对应行右侧画一个橙色对勾（单选）；checked < 0 时是纯操作列表。
     */
    static void menu(final Activity a, String title, String[] options, int checked, final OnPick onPick) {
        buildSheet(a, title, null, options, checked, onPick);
    }

    interface OnPick {
        void pick(int index);
    }

    private static void buildSheet(final Activity a, String title, String body, String[] options,
                                   int checked, final OnPick onPick) {
        final Dialog dlg = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(false);

        final FrameLayout root = new FrameLayout(a);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);

        final LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 22), dp(a, 22), dp(a, 22), dp(a, 20));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(a, 12));
        card.setBackground(bg);

        TextView t = new TextView(a);
        t.setText(title);
        t.setTextSize(17f);
        t.setTextColor(a.getResources().getColor(R.color.ink));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(t);

        if (body != null) {
            TextView b = new TextView(a);
            b.setText(body);
            b.setTextSize(14f);
            b.setTextColor(a.getResources().getColor(R.color.body));
            b.setLineSpacing(0f, 1.5f);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = dp(a, 12);
            card.addView(b, bp);

            TextView ok = new TextView(a);
            ok.setText(a.getString(R.string.done));
            ok.setTextSize(16f);
            ok.setTextColor(Color.WHITE);
            ok.setGravity(Gravity.CENTER);
            ok.setBackgroundResource(R.drawable.bg_btn_primary);
            ok.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dismissCard(dlg, root, card); }
            });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44));
            op.topMargin = dp(a, 20);
            card.addView(ok, op);
            PressFx.attach(ok, 0.98f, 1f);
        }

        if (options != null) {
            for (int i = 0; i < options.length; i++) {
                final int index = i;
                if (i > 0) {
                    View line = new View(a);
                    line.setBackgroundColor(a.getResources().getColor(R.color.line));
                    LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    card.addView(line, ll);
                }
                PressLinear row = new PressLinear(a);
                row.setHighlight(true);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, 0, 0, 0);
                TextView name = new TextView(a);
                name.setText(options[i]);
                name.setTextSize(15f);
                name.setTextColor(a.getResources().getColor(R.color.ink));
                name.setSingleLine();
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (checked >= 0) {
                    TextView mark = new TextView(a);
                    mark.setText(i == checked ? "✓" : "");
                    mark.setTextSize(16f);
                    mark.setTextColor(a.getResources().getColor(R.color.brick));
                    row.addView(mark, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dismissCard(dlg, root, card);
                        if (onPick != null) onPick.pick(index);
                    }
                });
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 52));
                rp.topMargin = i == 0 ? dp(a, 8) : 0;
                card.addView(row, rp);
            }

            TextView cancel = new TextView(a);
            cancel.setText("取消");
            cancel.setTextSize(16f);
            cancel.setTextColor(a.getResources().getColor(R.color.body));
            cancel.setGravity(Gravity.CENTER);
            cancel.setBackgroundResource(R.drawable.bg_btn_ghost);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dismissCard(dlg, root, card); }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44));
            cp.topMargin = dp(a, 14);
            card.addView(cancel, cp);
            PressFx.attach(cancel, 0.98f, 1f);
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = dp(a, 12);
        lp.rightMargin = dp(a, 12);
        lp.bottomMargin = dp(a, 12);
        root.addView(card, lp);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissCard(dlg, root, card); }
        });
        dlg.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() {
            @Override public boolean onKey(android.content.DialogInterface d, int code, KeyEvent e) {
                if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    dismissCard(dlg, root, card);
                    return true;
                }
                return false;
            }
        });

        dlg.setContentView(root);
        present(a, dlg, root, card);
    }

    /**
     * 显示一张底部卡片：窗口本身不做动画，由这里画——遮罩淡入、卡片从下方浮上来。
     * 关闭时用 dismissCard，卡片滑下去、遮罩淡出，再真正关掉窗口。
     */
    static void present(Activity a, final Dialog dlg, final FrameLayout root, final View card) {
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            // 开与关都由下面的代码自己画，不用系统自带的淡入淡出
            w.setWindowAnimations(0);
        }
        applyFont(a, root);
        dlg.show();
        // 遮罩淡入（ColorDrawable 的 alpha 是相对值，255 为完整的那一层黑）
        final Drawable bg = root.getBackground();
        ValueAnimator d = ValueAnimator.ofInt(0, 255);
        d.setDuration(SCRIM_MS);
        d.setInterpolator(Fx.EASE);
        d.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) { bg.setAlpha((Integer) an.getAnimatedValue()); }
        });
        d.start();
        card.setTranslationY(dp(root.getContext(), 40));
        card.setAlpha(0f);
        card.animate().translationY(0).alpha(1f).setDuration(CARD_IN_MS).setInterpolator(Fx.SPRING).start();
    }

    /** 关闭底部卡片：卡片滑下去、遮罩淡出，再真正关掉 */
    static void dismissCard(final Dialog dlg, final View root, final View card) {
        if (!dlg.isShowing()) return;
        root.setEnabled(false);
        root.setClickable(false);
        Drawable bg = root.getBackground();
        if (bg != null) {
            ValueAnimator d = ValueAnimator.ofInt(bg.getAlpha(), 0);
            d.setDuration(SCRIM_MS);
            d.setInterpolator(Fx.EASE);
            d.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator an) { bg.setAlpha((Integer) an.getAnimatedValue()); }
            });
            d.start();
        }
        card.animate().cancel();
        card.animate().translationY(dp(root.getContext(), 40)).alpha(0f)
                .setDuration(CARD_OUT_MS).setInterpolator(Fx.EASE)
                .withEndAction(new Runnable() {
                    @Override public void run() { dlg.dismiss(); }
                }).start();
        // 万一动画被系统打断，也要保证关得掉
        card.postDelayed(new Runnable() {
            @Override public void run() { if (dlg.isShowing()) dlg.dismiss(); }
        }, 400);
    }

    // ---------------- 图片淡入与轻震动 ----------------

    /** 图片解码完之后的统一淡入：先透明贴上再淡到不透明，避免硬切。所有列表图都走这里 */
    static void fadeIn(final ImageView iv, Bitmap b) {
        if (iv == null || b == null) return;
        iv.animate().cancel();
        iv.setAlpha(0f);
        iv.setImageBitmap(b);
        iv.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(Fx.EASE).start();
    }

    /** 轻震一下的时长与振幅：12ms、80，比按键反馈稍重，远不到来电那种强度 */
    private static final long TAP_MS = 12;
    private static final int TAP_AMP = 80;

    /** 关键操作成功的轻震动。API 26 起用 VibrationEffect，API 24/25 只能走旧的 vibrate(long) */
    static void tap(Activity a) {
        if (a == null) return;
        try {
            android.os.Vibrator v = (android.os.Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(android.os.VibrationEffect.createOneShot(TAP_MS, TAP_AMP));
            } else {
                // minSdk 24/25：createOneShot 不存在，旧接口没有振幅参数，用默认强度
                v.vibrate(TAP_MS);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 通用确认卡：白卡 + 一行标题 + 一段说明 + 「取消 / 确认」。
     * 弹出、遮罩、关闭动画全部复用 present / dismissCard，页面里不要再各写一套。
     */
    static void confirm(final Activity a, String title, String body,
                        String okText, final Runnable onOk) {
        if (a == null || a.isFinishing()) return;

        final Dialog dlg = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(true);

        final FrameLayout root = new FrameLayout(a);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);

        final LinearLayout card = new LinearLayout(a);
        card.setTag("card");
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);   // 卡片自己吃掉点击，只有点空白才算取消
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(a, 12));
        card.setBackground(bg);
        int pad = dp(a, 22);
        card.setPadding(pad, dp(a, 20), pad, dp(a, 14));

        TextView head = new TextView(a);
        head.setText(title);
        head.setTextSize(17f);
        head.setTextColor(a.getResources().getColor(R.color.ink));
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setIncludeFontPadding(false);
        card.addView(head);

        TextView text = new TextView(a);
        text.setText(body);
        text.setTextSize(14f);
        text.setTextColor(a.getResources().getColor(R.color.body));
        text.setLineSpacing(dp(a, 4), 1f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(a, 10);
        card.addView(text, tp);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(a, 16);
        card.addView(row, rp);

        TextView cancel = new TextView(a);
        cancel.setText("取消");
        cancel.setTextSize(16f);
        cancel.setTextColor(a.getResources().getColor(R.color.body));
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(a, 18), 0, dp(a, 18), 0);
        cancel.setBackgroundResource(R.drawable.bg_btn_ghost);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissCard(dlg, root, card); }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 44));
        row.addView(cancel, clp);

        TextView ok = new TextView(a);
        ok.setText(okText);
        ok.setTextSize(16f);
        ok.setTextColor(Color.WHITE);
        ok.setGravity(Gravity.CENTER);
        ok.setBackgroundResource(R.drawable.bg_btn_primary);
        ok.setPadding(dp(a, 18), 0, dp(a, 18), 0);
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 44));
        okp.leftMargin = dp(a, 10);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dismissCard(dlg, root, card);
                if (onOk != null) onOk.run();
            }
        });
        row.addView(ok, okp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        lp.leftMargin = dp(a, 30);
        lp.rightMargin = dp(a, 30);
        root.addView(card, lp);

        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissCard(dlg, root, card); }
        });

        dlg.setContentView(root);
        present(a, dlg, root, card);
    }

    // ---------------- 轻提示 ----------------

    /** 自己画的轻提示：底部浮起一条深色小条，淡入、停一下、淡出。代替系统 Toast，样式和整套界面一致 */
    static void toast(final Activity a, String text) {
        if (a == null || a.isFinishing()) return;
        final ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
        if (content == null) return;
        // 上一条还没走就先撤掉，新的接上
        for (int i = 0; i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            if ("toast".equals(v.getTag())) { v.animate().cancel(); content.removeView(v); i--; }
        }
        final TextView tv = new TextView(a);
        tv.setTag("toast");
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(Color.WHITE);
        tv.setMaxLines(3);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(dp(a, 3), 1f);
        tv.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE622252B);
        bg.setCornerRadius(dp(a, 12));
        tv.setBackground(bg);
        tv.setElevation(dp(a, 4));
        applyFont(a, tv);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.leftMargin = dp(a, 32);
        lp.rightMargin = dp(a, 32);
        lp.bottomMargin = dp(a, 96);
        content.addView(tv, lp);
        tv.setAlpha(0f);
        tv.setTranslationY(dp(a, 14));
        tv.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(Fx.SPRING).start();
        tv.postDelayed(new Runnable() {
            @Override public void run() {
                tv.animate().alpha(0f).translationY(dp(a, 8)).setDuration(220).setInterpolator(Fx.EASE)
                        .withEndAction(new Runnable() {
                            @Override public void run() { content.removeView(tv); }
                        }).start();
            }
        }, 1700);
    }

    /** 给弹层里的文字换字体（保留给还需要系统对话框的地方） */
    static void fontDialog(final Activity a, Dialog dlg) {
        if (dlg == null || dlg.getWindow() == null) return;
        final View decor = dlg.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override public void onGlobalLayout() {
                        decor.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        applyFont(a, decor);
                    }
                });
    }
}
