package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.InputStream;
import java.net.URLEncoder;

/**
 * 足迹详情：图 + 这一天发生了什么 + 上网取回的历史介绍。
 *
 * 正文来源与降级顺序在 {@link Wiki} 里：维基摘要 → 维基搜索 → 必应 RSS。
 * 取不到就明确说没取到，并留「在浏览器里看」的出口，绝不编内容。
 */
public class FootprintActivity extends Activity implements View.OnClickListener {

    private String key = "";
    private String date = "";
    private String title = "";
    private String sub = "";
    private int cat = -1;

    private TextView body;
    private TextView source;
    private TextView btnBrowser;
    private String sourceUrl = "";
    /** 正文没取到：主按钮改成「在浏览器里看百科」 */
    private boolean baike = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_footprint);

        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));

        Intent i = getIntent();
        key = i.getStringExtra("key") == null ? "" : i.getStringExtra("key");
        date = i.getStringExtra("date") == null ? "" : i.getStringExtra("date");
        title = i.getStringExtra("title") == null ? "" : i.getStringExtra("title");
        sub = i.getStringExtra("sub") == null ? "" : i.getStringExtra("sub");
        cat = i.getIntExtra("cat", -1);

        body = (TextView) findViewById(R.id.fpBody);
        source = (TextView) findViewById(R.id.fpSource);
        btnBrowser = (TextView) findViewById(R.id.btnBrowser);

        ((TextView) findViewById(R.id.fpKicker)).setText("足迹 · " + prettyDate(date));
        ((TextView) findViewById(R.id.fpTitle)).setText(title);
        ((TextView) findViewById(R.id.fpSub)).setText(sub);

        ImageView img = (ImageView) findViewById(R.id.fpImage);
        loadImage(img);
        img.setOnClickListener(this);
        findViewById(R.id.fpImageBox).setOnClickListener(this);
        findViewById(R.id.btnBack).setOnClickListener(this);
        findViewById(R.id.btnRetry).setOnClickListener(this);
        btnBrowser.setOnClickListener(this);
        source.setOnClickListener(this);

        fetch();
    }

    private void fetch() {
        body.setText(R.string.fp_loading);
        source.setVisibility(View.GONE);
        sourceUrl = "";
        btnBrowser.setText(R.string.fp_open_web);
        baike = false;
        Wiki.load(title, new Wiki.Cb() {
            @Override
            public void ok(final String text, final String src, final String url) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        body.setText(text);
                        sourceUrl = url == null ? "" : url;
                        source.setText(getString(R.string.fp_source_prefix) + src
                                + (sourceUrl.isEmpty() ? "" : getString(R.string.fp_view_origin)));
                        source.setVisibility(View.VISIBLE);
                    }
                });
            }

            @Override
            public void fail() {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        body.setText(R.string.fp_fail);
                        source.setVisibility(View.GONE);
                        baike = true;
                        btnBrowser.setText(R.string.fp_open_baike);
                    }
                });
            }
        });
    }

    /** 2026-12-23 → 1989 年 12 月 17 日（与首页同一写法） */
    private static String prettyDate(String d) {
        try {
            String[] p = d.split("-");
            if (p.length < 3) return d;
            return Integer.parseInt(p[0]) + " 年 "
                    + Integer.parseInt(p[1]) + " 月 "
                    + Integer.parseInt(p[2]) + " 日";
        } catch (Exception e) {
            return d;
        }
    }

    private void loadImage(final ImageView img) {
        if (key.isEmpty()) return;
        final int wpx = Ui.dp(this, 240);
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                InputStream in = null;
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    in = getAssets().open("wallpapers/" + key);
                    BitmapFactory.decodeStream(in, null, o);
                    in.close();
                    in = null;
                    int sample = 1;
                    while (o.outWidth / (sample * 2) >= wpx) sample *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = sample;
                    in = getAssets().open("wallpapers/" + key);
                    bmp = BitmapFactory.decodeStream(in, null, o2);
                } catch (Exception ignored) {
                } finally {
                    if (in != null) try { in.close(); } catch (Exception ignored) { }
                }
                final Bitmap fb = bmp;
                if (fb == null) return;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        img.setImageBitmap(fb);
                        img.setAlpha(0f);
                        img.animate().alpha(1f).setDuration(Ui.FADE_MS)
                                .setInterpolator(Fx.EASE).start();
                    }
                });
            }
        }).start();
    }

    private void openPreview() {
        if (key.isEmpty()) return;
        Intent i = new Intent(this, WallpaperPreviewActivity.class);
        i.putExtra("url", "");
        i.putExtra("asset", "wallpapers/" + key);
        i.putExtra("title", title);
        i.putExtra("meta", sub);
        i.putExtra("cat", cat);
        startActivity(i);
    }

    private void openBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btnBack) {
            finish();
        } else if (id == R.id.btnRetry) {
            fetch();
        } else if (id == R.id.btnBrowser) {
            if (!sourceUrl.isEmpty()) {
                openBrowser(sourceUrl);
            } else if (baike) {
                openBrowser("https://baike.baidu.com/item/" + URLEncoder.encode(Wiki.clean(title)));
            } else {
                openBrowser("https://www.baidu.com/s?wd=" + URLEncoder.encode(Wiki.clean(title)));
            }
        } else if (id == R.id.fpSource) {
            if (!sourceUrl.isEmpty()) openBrowser(sourceUrl);
        } else if (id == R.id.fpImage || id == R.id.fpImageBox) {
            openPreview();
        }
    }
}
