package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

/** 「我的」：应用信息、启用方法、素材来源、更新记录 */
public class MineActivity extends Activity implements View.OnClickListener {

    /** 后台悄悄查到的可用更新，点「检查更新」时直接弹卡，不必再等网络 */
    private Updater.Release pending;
    private boolean checking;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_mine);

        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 4);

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
        // 白卡里的文字行：按下浮出一层浅灰，不用缩放
        ((PressLinear) findViewById(R.id.rowFont)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowGuide)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowSource)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowChangelog)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowUpdate)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowFootprintAuto)).setHighlight(true);

        ((TextView) findViewById(R.id.updateValue)).setText(
                getString(R.string.update_current, Updater.currentVersion(this)));
        ((TextView) findViewById(R.id.footprintAutoValue)).setText(FootprintAuto.enabled(this)
                ? R.string.footprint_auto_value_on : R.string.footprint_auto_value_off);
        silentCheck();
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.rowFont) {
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
        } else if (id == R.id.rowFootprintAuto) {
            // 开关：开的时候会立刻设一次今天的，所以这里不用再等，直接如实说结果口径
            boolean on = !FootprintAuto.enabled(this);
            FootprintAuto.setEnabled(this, on);
            ((TextView) findViewById(R.id.footprintAutoValue)).setText(on
                    ? R.string.footprint_auto_value_on : R.string.footprint_auto_value_off);
            Ui.toast(this, getString(on ? R.string.footprint_auto_on : R.string.footprint_auto_off));
        }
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

    private void openDoc(String asset, String title) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra("doc", asset);
        i.putExtra("title", title);
        startActivity(i);
    }
}
