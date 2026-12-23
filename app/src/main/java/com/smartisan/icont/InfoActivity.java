package com.smartisan.icont;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.View;
import android.view.Window;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** 说明页：把 README 渲染成 App 内的说明文档 */
public class InfoActivity extends Activity {

    private int cBrick;
    private int cInk;
    private int cInk2;
    private int cInk3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_info);

        cBrick = getResources().getColor(R.color.brick);
        cInk = getResources().getColor(R.color.ink);
        cInk2 = getResources().getColor(R.color.ink_2);
        cInk3 = getResources().getColor(R.color.ink_3);

        Ui.bars(this);

        // 从「我的」进来时带文档名和标题；旧入口不带参数时默认打开更新记录
        String doc = getIntent().getStringExtra("doc");
        String title = getIntent().getStringExtra("title");
        ((TextView) findViewById(R.id.infoTitle)).setText(
                title == null ? getString(R.string.info_title) : title);

        TextView body = (TextView) findViewById(R.id.infoText);
        // 带 text 的直接显示这段文字（设计说明），否则读 assets 里的 md
        String text = getIntent().getStringExtra("text");
        body.setText(text != null ? text : render(readAsset(doc == null ? "readme.md" : doc)));
        Ui.applyFont(this, findViewById(R.id.root));

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private String readAsset(String name) {
        StringBuilder sb = new StringBuilder();
        try {
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(getAssets().open(name), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line).append('\n');
            }
            r.close();
        } catch (Exception e) {
            sb.append("说明文件缺失。");
        }
        return sb.toString();
    }

    private CharSequence render(String md) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean inCode = false;
        for (String raw : md.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("```")) {
                inCode = !inCode;
                continue;
            }
            if (inCode) {
                if (line.isEmpty()) continue;
                add(out, clean(line), 0.90f, false, cInk3, true, "    ");
                continue;
            }
            if (line.isEmpty()) {
                out.append('\n');
                continue;
            }
            if (line.matches("^\\|?[-: ]+\\|.*")) {
                continue; // 表格分隔行
            }
            if (line.startsWith("|")) {
                String[] cells = line.split("\\|");
                StringBuilder row = new StringBuilder();
                for (String c : cells) {
                    String v = c.trim();
                    if (v.isEmpty()) continue;
                    if (v.startsWith(":")) v = v.substring(1).trim();
                    if (v.isEmpty()) continue;
                    if (row.length() > 0) row.append("  ·  ");
                    row.append(v);
                }
                if (row.length() == 0) continue;
                add(out, clean(row.toString()), 0.95f, false, cInk2, false, "    ");
                continue;
            }
            if (line.startsWith("# ")) {
                out.append('\n');
                add(out, clean(line.substring(2)), 1.38f, true, cBrick, false, "");
                out.append('\n');
            } else if (line.startsWith("## ")) {
                out.append('\n');
                add(out, clean(line.substring(3)), 1.16f, true, cBrick, false, "");
                out.append('\n');
            } else if (line.startsWith("### ")) {
                add(out, clean(line.substring(4)), 1.04f, true, cInk, false, "");
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                add(out, clean(line.substring(2)), 1f, false, cInk, false, "   ·  ");
            } else if (line.matches("^\\d+\\. .*")) {
                add(out, clean(line), 1f, false, cInk, false, "   ");
            } else if (line.equals("---")) {
                add(out, "⋯", 0.85f, false, cInk3, false, "   ");
            } else {
                add(out, clean(line), 1f, false, cInk, false, "");
            }
            out.append('\n');
        }
        return out;
    }

    /** 去掉 markdown 标记，保留文字；链接只留标题 */
    private String clean(String s) {
        String t = s;
        t = t.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        t = t.replace("**", "").replace("`", "");
        return t;
    }

    private void add(SpannableStringBuilder out, String text, float scale,
                     boolean bold, int color, boolean mono, String prefix) {
        int start = out.length();
        if (prefix != null && !prefix.isEmpty()) out.append(prefix);
        out.append(text);
        int s = start + (prefix == null ? 0 : prefix.length());
        int e = out.length();
        if (e > s) {
            out.setSpan(new ForegroundColorSpan(color), s, e, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (bold) out.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), s, e, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (scale != 1f) out.setSpan(new RelativeSizeSpan(scale), s, e, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (mono) out.setSpan(new TypefaceSpan("monospace"), s, e, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
