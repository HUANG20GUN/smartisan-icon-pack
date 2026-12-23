package com.smartisan.icont;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 「我的」：应用信息、启用方法、素材来源、更新记录 */
public class MineActivity extends Activity implements View.OnClickListener {

    /** 后台悄悄查到的可用更新，点「检查更新」时直接弹卡，不必再等网络 */
    private Updater.Release pending;
    private Toggle footToggle;
    private Toggle autoToggle;
    private boolean checking;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_mine);

        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 3);

        try {
            ((TextView) findViewById(R.id.mineVersion)).setText(
                    "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName
                            + " · " + getString(R.string.mine_version_tail));
        } catch (Exception e) {
            ((TextView) findViewById(R.id.mineVersion)).setText(R.string.mine_version_tail);
        }

        ((TextView) findViewById(R.id.mineFontValue)).setText(Ui.fontName(this, Ui.fontIndex(this)));
        findViewById(R.id.rowFont).setOnClickListener(this);
        findViewById(R.id.rowGuide).setOnClickListener(this);
        findViewById(R.id.rowSource).setOnClickListener(this);
        findViewById(R.id.rowChangelog).setOnClickListener(this);
        findViewById(R.id.rowUpdate).setOnClickListener(this);
        findViewById(R.id.rowFootprintAuto).setOnClickListener(this);
        findViewById(R.id.rowCache).setOnClickListener(this);
        findViewById(R.id.rowAutoCheck).setOnClickListener(this);
        findViewById(R.id.rowCrash).setOnClickListener(this);
        findViewById(R.id.rowIcons).setOnClickListener(this);
        findViewById(R.id.rowDesign).setOnClickListener(this);
        // 图标库右侧值：数 R.drawable 里 icon_* 的个数（和图标页清单同源），数不到就只留箭头
        int iconCount = 0;
        for (java.lang.reflect.Field f : R.drawable.class.getFields()) {
            if (f.getName().startsWith("icon_")) iconCount++;
        }
        TextView iconsValue = (TextView) findViewById(R.id.iconsValue);
        if (iconCount > 0) {
            iconsValue.setText(getString(R.string.icon_total, iconCount));
        } else {
            iconsValue.setVisibility(View.GONE);
        }
        // 白卡里的文字行：按下浮出一层浅灰，不用缩放
        ((PressLinear) findViewById(R.id.rowFont)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowGuide)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowSource)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowChangelog)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowUpdate)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowFootprintAuto)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowCache)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowAutoCheck)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowCrash)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowIcons)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowDesign)).setHighlight(true);

        ((TextView) findViewById(R.id.updateValue)).setText(
                getString(R.string.update_current, Updater.currentVersion(this)));
        footToggle = (Toggle) findViewById(R.id.footprintAutoToggle);
        footToggle.setChecked(FootprintAuto.enabled(this), false);
        footToggle.setOnChange(new Toggle.OnChange() {
            @Override public void onChanged(Toggle t, boolean on) { applyFootprintAuto(on); }
        });
        autoToggle = (Toggle) findViewById(R.id.autoCheckToggle);
        autoToggle.setChecked(Updater.autoCheck(this), false);
        autoToggle.setOnChange(new Toggle.OnChange() {
            @Override public void onChanged(Toggle t, boolean on) { applyAutoCheck(on); }
        });
        refreshCrashValue();
        refreshCache();
        silentCheck();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从壁纸页回来缓存会变，回到这一页重新算一次
        refreshCache();
        refreshCrashValue();
        if (footToggle != null) footToggle.setChecked(FootprintAuto.enabled(this), false);
        if (autoToggle != null) autoToggle.setChecked(Updater.autoCheck(this), false);
    }

    /** 「缓存」行的数字：只报在线壁纸的磁盘实际占用。缩略图全在内存里、没有磁盘占用，混进来容易被当成占地方 */
    private void refreshCache() {
        TextView t = (TextView) findViewById(R.id.cacheValue);
        if (t == null) return;
        t.setText(sizeText(WmCache.size(this)));
    }

    /** 「崩溃日志」行的右侧：有记录显示「查看」，没有显示「暂无」 */
    private void refreshCrashValue() {
        TextView t = (TextView) findViewById(R.id.crashValue);
        if (t == null) return;
        t.setText(App.hasCrash(this) ? "查看" : "暂无");
    }

    private static String sizeText(long bytes) {
        if (bytes >= 1048576L) return String.format(java.util.Locale.US, "%.1fMB", bytes / 1048576f);
        if (bytes >= 1024L) return (bytes / 1024L) + "KB";
        return bytes + "B";
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.rowIcons) {
            startActivity(new Intent(this, IconActivity.class));
        } else if (id == R.id.rowDesign) {
            // 设计说明：进说明页；正文先复用现有「图标包怎么用 + 注意事项」两段文案
            Intent i = new Intent(this, InfoActivity.class);
            i.putExtra("text", getString(R.string.guide_body) + "\n\n" + getString(R.string.note_body));
            i.putExtra("title", getString(R.string.mine_design));
            startActivity(i);
        } else if (id == R.id.rowFont) {
            pickFont();
        } else if (id == R.id.rowGuide) {
            Ui.sheet(this, getString(R.string.home_guide_title),
                    getString(R.string.guide_body) + "\n\n" + getString(R.string.note_body));
        } else if (id == R.id.rowSource) {
            openDoc("about.md", getString(R.string.mine_source));
        } else if (id == R.id.rowChangelog) {
            openDoc("readme.md", getString(R.string.mine_changelog));
        } else if (id == R.id.rowUpdate) {
            checkUpdate(true);
        } else if (id == R.id.rowCache) {
            Ui.confirm(this, "清理缓存",
                    "清掉在线壁纸的图片和缩略图缓存，下次看这些图要重新联网下载。本地壁纸、铃声、图标都不受影响。",
                    "清理", new Runnable() {
                        @Override public void run() {
                            long disk = WmCache.clear(MineActivity.this);
                            Thumbs.clearAll();
                            Ui.tap(MineActivity.this);
                            Ui.toast(MineActivity.this, "已清理 " + sizeText(disk) + " 在线图缓存");
                            refreshCache();
                        }
                    });
        } else if (id == R.id.rowAutoCheck) {
            // 点行和点开关等价：都交给开关自己翻状态、回调、给一次震动
            autoToggle.toggle();
        } else if (id == R.id.rowCrash) {
            showCrash();
        } else if (id == R.id.rowFootprintAuto) {
            footToggle.toggle();
        }
    }

    /** 足迹每日壁纸：开的时候会立刻设一次今天的，这里如实说结果口径 */
    private void applyFootprintAuto(boolean on) {
        FootprintAuto.setEnabled(this, on);
        Ui.toast(this, getString(on ? R.string.footprint_auto_on : R.string.footprint_auto_off));
    }

    /** 启动时自动检查更新：只影响启动弹不弹卡，手动「检查更新」不受影响 */
    private void applyAutoCheck(boolean on) {
        Updater.setAutoCheck(this, on);
        Ui.toast(this, on ? "启动时会自动检查更新" : "启动时不再自动检查更新");
    }

    /** 界面字体：两款免费可商用字体 + 系统默认，选完重绘本页，其余页面下次进入生效 */
    private void pickFont() {
        final int now = Ui.fontIndex(this);
        Ui.menu(this, getString(R.string.mine_font),
                new String[]{Ui.fontName(this, 0), Ui.fontName(this, 1), Ui.fontName(this, 2)},
                now, new Ui.OnPick() {
                    @Override public void pick(int index) {
                        if (index == now) return;
                        Ui.setFont(MineActivity.this, index);
                        recreate();
                    }
                });
    }

    /** 进页面时悄悄查一次：有新版只改右侧文字，不打扰 */
    private void silentCheck() {
        Updater.check(new Updater.OnCheck() {
            @Override public void done(Updater.Release r, String error) {
                if (isFinishing()) return;
                if (r != null && Updater.newer(r.version(), Updater.currentVersion(MineActivity.this))) {
                    pending = r;
                    value().setText(getString(R.string.update_available, r.tag));
                }
            }
        });
    }

    /** 主动检查：有新版弹卡，没有就提示一下；已经查到的直接弹，不再请求 */
    private void checkUpdate(boolean manual) {
        if (checking) return;
        if (pending != null) {
            UpdateCard.show(this, pending);
            return;
        }
        checking = true;
        final TextView v = value();
        if (manual) v.setText(R.string.update_checking);
        Updater.check(new Updater.OnCheck() {
            @Override public void done(Updater.Release r, String error) {
                checking = false;
                if (isFinishing()) return;
                if (r == null) {
                    v.setText(R.string.update_fail);
                    Ui.toast(MineActivity.this, getString(R.string.update_fail) + "：" + error);
                    return;
                }
                if (Updater.newer(r.version(), Updater.currentVersion(MineActivity.this))) {
                    pending = r;
                    v.setText(getString(R.string.update_available, r.tag));
                    UpdateCard.show(MineActivity.this, r);
                } else {
                    pending = null;
                    v.setText(R.string.update_latest);
                    Ui.toast(MineActivity.this, getString(R.string.update_latest)
                            + " · v" + Updater.currentVersion(MineActivity.this));
                }
            }
        });
    }

    private TextView value() {
        return (TextView) findViewById(R.id.updateValue);
    }

    /**
     * 崩溃日志卡：上面能滚着看，下面「分享」「复制」。
     * 卡片弹出/关闭复用 Ui.present / dismissCard，样式与「启用方法」卡一致。
     */
    private void showCrash() {
        if (!App.hasCrash(this)) {
            Ui.toast(this, "暂无崩溃日志");
            return;
        }
        final String text = App.crashText(this);

        final Dialog dlg = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(true);

        final FrameLayout root = new FrameLayout(this);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);

        final LinearLayout card = new LinearLayout(this);
        card.setTag("card");
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(Ui.dp(this, 20));
        card.setBackground(bg);
        int pad = Ui.dp(this, 20);
        card.setPadding(pad, pad, pad, Ui.dp(this, 14));

        TextView head = new TextView(this);
        head.setText("崩溃日志");
        head.setTextSize(16f);
        head.setTextColor(getResources().getColor(R.color.ink));
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setIncludeFontPadding(false);
        card.addView(head);

        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(10.5f);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(getResources().getColor(R.color.ink_2));
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        ScrollView sv = new ScrollView(this);
        sv.addView(body, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h);
        sp.topMargin = Ui.dp(this, 10);
        card.addView(sv, sp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(this, 12);
        card.addView(row, rp);

        TextView share = new TextView(this);
        share.setText("分享");
        share.setTextSize(13.5f);
        share.setTextColor(getResources().getColor(R.color.ink_3));
        share.setGravity(Gravity.CENTER);
        share.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, "细红线 崩溃日志");
                    i.putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(i, "导出崩溃日志"));
                } catch (Exception e) {
                    Ui.toast(MineActivity.this, "没有可用的分享方式");
                }
            }
        });
        row.addView(share);

        TextView copy = new TextView(this);
        copy.setText("复制");
        copy.setTextSize(13.5f);
        copy.setTextColor(Color.WHITE);
        copy.setGravity(Gravity.CENTER);
        copy.setBackgroundResource(R.drawable.bg_orange_pill);
        copy.setPadding(Ui.dp(this, 18), Ui.dp(this, 9), Ui.dp(this, 18), Ui.dp(this, 9));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = Ui.dp(this, 8);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("细红线崩溃日志", text));
                    Ui.tap(MineActivity.this);
                    Ui.toast(MineActivity.this, "已复制到剪贴板");
                } catch (Exception e) {
                    Ui.toast(MineActivity.this, "复制失败");
                }
            }
        });
        row.addView(copy, cp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        lp.leftMargin = Ui.dp(this, 22);
        lp.rightMargin = Ui.dp(this, 22);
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
        Ui.present(this, dlg, root, card);
    }

    private void openDoc(String asset, String title) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra("doc", asset);
        i.putExtra("title", title);
        startActivity(i);
    }
}
