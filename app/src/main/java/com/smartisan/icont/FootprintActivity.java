package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.InputStream;

/**
 * 足迹详情：这一天的壁纸 + 日期 + 这件史事。
 * 不联网，只展示本地素材；点图进全屏预览。
 */
public class FootprintActivity extends Activity implements View.OnClickListener {

    private String key = "";
    private String date = "";
    private String title = "";
    private String sub = "";
    private int cat = -1;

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

        ((TextView) findViewById(R.id.fpKicker)).setText("足迹 · " + prettyDate(date));
        ((TextView) findViewById(R.id.fpTitle)).setText(title);
        ((TextView) findViewById(R.id.fpSub)).setText(sub);

        ImageView img = (ImageView) findViewById(R.id.fpImage);
        loadImage(img);
        img.setOnClickListener(this);
        findViewById(R.id.fpImageBox).setOnClickListener(this);
        findViewById(R.id.btnBack).setOnClickListener(this);
    }

    /** 1989-12-17 → 1989 年 12 月 17 日（与首页同一写法） */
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

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btnBack) {
            finish();
        } else if (id == R.id.fpImage || id == R.id.fpImageBox) {
            openPreview();
        }
    }
}
