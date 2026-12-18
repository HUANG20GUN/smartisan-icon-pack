package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

/** 「我的」：应用信息、启用方法、素材来源、更新记录 */
public class MineActivity extends Activity implements View.OnClickListener {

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
        // 白卡里的文字行：按下浮出一层浅灰，不用缩放
        ((PressLinear) findViewById(R.id.rowFont)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowGuide)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowSource)).setHighlight(true);
        ((PressLinear) findViewById(R.id.rowChangelog)).setHighlight(true);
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

    private void openDoc(String asset, String title) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra("doc", asset);
        i.putExtra("title", title);
        startActivity(i);
    }
}
