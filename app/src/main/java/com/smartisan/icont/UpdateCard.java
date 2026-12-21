package com.smartisan.icont;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/**
 * 「发现新版本」卡片：版本号、更新说明、一个橙色按钮（下载 → 点击安装）。
 * 复用 Ui 的 present / dismissCard，动画与其它底部卡片一致，不新增布局文件。
 */
final class UpdateCard {

    private UpdateCard() {}

    static void show(final Activity a, final Updater.Release r) {
        show(a, r, null);
    }

    /**
     * onLater：用户选「稍后」时回调，启动弹窗用它记住本次忽略的版本；
     * 从「我的 → 检查更新」主动打开时传 null。
     */
    static void show(final Activity a, final Updater.Release r, final Runnable onLater) {
        final Dialog dlg = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(false);

        final FrameLayout root = new FrameLayout(a);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);

        final LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 22), Ui.dp(a, 22), Ui.dp(a, 22), Ui.dp(a, 20));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(Ui.dp(a, 20));
        card.setBackground(bg);
        card.setClickable(true);

        TextView title = new TextView(a);
        title.setText(a.getString(R.string.update_title,
                r.tag.length() > 0 ? r.tag : r.version()));
        title.setTextSize(17f);
        title.setTextColor(a.getResources().getColor(R.color.ink));
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        card.addView(title);

        TextView sub = new TextView(a);
        sub.setText(a.getString(R.string.update_current, Updater.currentVersion(a))
                + (r.size > 0 ? " · " + sizeText(r.size) : ""));
        sub.setTextSize(12f);
        sub.setTextColor(a.getResources().getColor(R.color.ink_3));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Ui.dp(a, 6);
        card.addView(sub, sp);

        String notes = clean(r.notes);
        if (notes.length() > 0) {
            final TextView body = new TextView(a);
            body.setText(notes);
            body.setTextSize(13.5f);
            body.setTextColor(a.getResources().getColor(R.color.ink_2));
            body.setLineSpacing(Ui.dp(a, 5), 1f);
            // 说明可能很长（一版写了一堆细节），塞进限高 180dp 的滚动区；
            // 短的时候按内容自适应，滚动区自己也是可点的，点在正文上不会被当成点空白关卡片
            final ScrollView sc = new ScrollView(a);
            sc.setFillViewport(true);
            sc.setVerticalScrollBarEnabled(false);
            sc.setClickable(true);
            sc.addView(body, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = Ui.dp(a, 12);
            card.addView(sc, bp);
            sc.post(new Runnable() {
                @Override public void run() {
                    int max = Ui.dp(a, 180);
                    int full = body.getMeasuredHeight() + sc.getPaddingTop() + sc.getPaddingBottom();
                    if (full > max) {
                        ViewGroup.LayoutParams lp = sc.getLayoutParams();
                        lp.height = max;
                        sc.setLayoutParams(lp);
                    }
                }
            });
        }

        final TextView go = new TextView(a);
        go.setText(a.getString(R.string.update_download));
        go.setTextSize(14f);
        go.setTextColor(Color.WHITE);
        go.setGravity(Gravity.CENTER);
        go.setBackgroundResource(R.drawable.bg_orange_pill);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 44));
        gp.topMargin = Ui.dp(a, 18);
        card.addView(go, gp);
        PressFx.attach(go, 0.97f, 1f);

        TextView later = new TextView(a);
        later.setText(a.getString(R.string.update_later));
        later.setTextSize(14f);
        later.setTextColor(a.getResources().getColor(R.color.ink_2));
        later.setGravity(Gravity.CENTER);
        later.setBackgroundResource(R.drawable.bg_btn_ghost);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 44));
        lp2.topMargin = Ui.dp(a, 10);
        card.addView(later, lp2);
        PressFx.attach(later, 0.97f, 1f);
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.dismissCard(dlg, root, card);
                if (onLater != null) onLater.run();
            }
        });

        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (downloading) return;
                // 只有「这个文件就是当前卡片要的那个版本」才直接装，
                // 否则上次下完没装的旧包会把这次的新版顶掉
                if (apk != null && apk.exists() && r.version().equals(apkVersion)) {
                    Ui.dismissCard(dlg, root, card);
                    Updater.install(a, apk);
                    return;
                }
                downloading = true;
                go.setText(a.getString(R.string.update_downloading, 0));
                go.setAlpha(0.6f);
                Updater.download(a, r,
                        new Updater.OnProgress() {
                            @Override public void progress(int percent, long done, long total) {
                                if (!dlg.isShowing()) return;
                                if (total > 0) {
                                    go.setText(a.getString(R.string.update_downloading_mb,
                                            percent, sizeText(done), sizeText(total)));
                                } else {
                                    go.setText(a.getString(R.string.update_downloading, percent));
                                }
                            }
                        },
                        new Updater.OnDownload() {
                            @Override public void done(File file, String error) {
                                downloading = false;
                                go.setAlpha(1f);
                                if (!dlg.isShowing()) return;
                                if (file == null) {
                                    go.setText(a.getString(R.string.update_download));
                                    // 校验失败（哈希/长度）和网络失败分开说：前者要用户重新下，后者是网的问题
                                    boolean verify = Updater.ERROR_SHA.equals(error)
                                            || Updater.ERROR_SIZE.equals(error);
                                    Ui.toast(a, verify
                                            ? a.getString(R.string.update_verify_fail)
                                            : a.getString(R.string.update_dl_fail_reason,
                                                    Updater.reason(a, error)));
                                    return;
                                }
                                apk = file;
                                apkVersion = r.version();
                                go.setText(a.getString(R.string.update_install));
                            }
                        });
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = Ui.dp(a, 12);
        lp.rightMargin = Ui.dp(a, 12);
        lp.bottomMargin = Ui.dp(a, 12);
        root.addView(card, lp);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Ui.dismissCard(dlg, root, card); }
        });
        dlg.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface d, int code, KeyEvent e) {
                if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    Ui.dismissCard(dlg, root, card);
                    return true;
                }
                return false;
            }
        });

        dlg.setContentView(root);
        Ui.present(a, dlg, root, card);
        // downloading 不在关闭时清：关掉卡片下载还在后台跑，
        // 清了再开一张卡就能对同一个 .part 并发下第二遍
    }

    private static boolean downloading;
    private static File apk;
    /** apk 是哪个版本下的；版本对不上就当没有，重新下 */
    private static String apkVersion = "";

    private static String sizeText(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0);
        }
        return (bytes / 1024L) + " KB";
    }

    /** 更新说明去掉 Markdown 记号，全文保留——长了由外层 ScrollView 滚动查看 */
    private static String clean(String notes) {
        if (notes == null) return "";
        StringBuilder sb = new StringBuilder();
        String[] lines = notes.replace("\r", "").split("\n");
        for (String line : lines) {
            String s = line.trim();
            if (s.length() == 0) continue;
            s = s.replaceAll("^#+\\s*", "").replaceAll("^[-*]\\s*", "· ");
            s = s.replace("**", "").replace("`", "");
            if (sb.length() > 0) sb.append("\n");
            sb.append(s);
        }
        return sb.toString();
    }
}
