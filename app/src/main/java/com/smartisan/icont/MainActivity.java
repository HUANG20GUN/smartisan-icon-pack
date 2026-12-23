package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 首页：一张离今天最近的「足迹」大卡，下面一行「即将到来」的足迹。
 * 图标包本体是安装包里的静态资源（appfilter + drawable），由桌面启动器读取，App 里不提供点选换图标；
 * 启用方法放在「我的」页。
 */
public class MainActivity extends Activity implements View.OnClickListener {

    private static final int UPCOMING_COUNT = 4;

    /** 本地壁纸索引：{文件名, 日期, 标题} */
    private final List<String[]> rows = new ArrayList<String[]>();

    private ImageView heroImage;
    private Bitmap heroBmp;      // 大图本身（按屏宽解码），放大进预览时用
    private String heroKey = "";
    private String heroDate = "";
    private String heroSub = "";
    private int heroCat = -1;
    private int thumbPx;
    private WallpaperPreviewActivity.RectProvider rectProvider;
    private View previewSrc;              // 这次从哪个控件点开预览，返回时缩回它

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (App.showReport(this)) return;
        App.mark(this, "打开");

        App.mark(this, "开始排首页");
        setContentView(R.layout.activity_main);
        App.mark(this, "首页布局完成");

        Ui.bars(this);
        App.mark(this, "状态栏");
        Ui.applyFont(this, findViewById(R.id.root));
        App.mark(this, "字体");
        Ui.tabs(this, 0);
        App.mark(this, "底部导航");
        thumbPx = Ui.dp(this, 150);

        // 大卡左图右文：左边竖图按足迹图原比例（1080×1948 ≈ 1:1.80）完整显示，
        // 高度定死在布局里（360dp），宽度按比例算，换任何屏宽都不会把图裁掉
        findViewById(R.id.heroClip).post(new Runnable() {
            @Override public void run() {
                View clip = findViewById(R.id.heroClip);
                if (clip == null) return;
                int h = clip.getHeight();
                if (h <= 0) h = Ui.dp(MainActivity.this, 360);   // 首帧还没量到就用布局里的 360dp
                int w = Math.round(h * 0.554f);         // 1080 / 1948
                android.view.ViewGroup.LayoutParams lp = clip.getLayoutParams();
                if (lp.width != w) {
                    lp.width = w;
                    clip.setLayoutParams(lp);
                }
            }
        });
        findViewById(R.id.btnShuffle).setOnClickListener(this);
        findViewById(R.id.hero).setOnClickListener(this);
        PressFx.attach(findViewById(R.id.btnShuffle));

        loadIndex();
        List<String> keys = new ArrayList<String>();
        for (String[] r : rows) keys.add(r[0]);
        Thumbs.loadTiny(getAssets(), keys);
        bindHero();
        bindUpcoming();
        // 预览页返回时问大图卡在哪，好把大图缩回原位；记住这次是从哪个控件点开的
        rectProvider = new WallpaperPreviewActivity.RectProvider() {
            @Override public int[] rectFor(int index) {
                View clip = previewSrc != null ? previewSrc : findViewById(R.id.heroClip);
                if (clip == null || clip.getWidth() <= 0 || clip.getVisibility() != View.VISIBLE) return null;
                int[] loc = new int[2];
                clip.getLocationOnScreen(loc);
                return new int[]{loc[0], loc[1], clip.getWidth(), clip.getHeight()};
            }
        };
        WallpaperPreviewActivity.source = rectProvider;
        App.mark(this, "内容填好");
        enter();
        findViewById(R.id.root).post(new Runnable() {
            @Override public void run() {
                App.mark(MainActivity.this, "首页已显示");
            }
        });
        // 进 App 后安静查一次更新：有新版才弹卡，查不到什么都不做
        findViewById(R.id.root).postDelayed(new Runnable() {
            @Override public void run() { UpdateGate.maybe(MainActivity.this); }
        }, 900);
    }

    /** 读壁纸索引，顺便记下每张的日期 */
    private void loadIndex() {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(
                    getAssets().open("wallpapers/index.txt"), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 1 || p[0].trim().isEmpty()) continue;
                rows.add(new String[]{p[0].trim(), p.length > 1 ? p[1].trim() : "",
                        p.length > 2 ? p[2].trim() : p[0].trim()});
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
    }

    private static int catOf(String key) {
        return key.startsWith("apple_") ? 4 : (key.startsWith("scene_") ? 5 : -1);
    }

    private static String monthDay(String date) {
        return Integer.parseInt(date.substring(5, 7)) + " 月 "
                + Integer.parseInt(date.substring(8, 10)) + " 日";
    }

    /** 挑出离今天最近的一张足迹壁纸：当天有就用当天的，没有就写清楚是几天前的 */
    private void bindHero() {
        heroImage = (ImageView) findViewById(R.id.heroImage);
        String[] dates = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) dates[i] = rows.get(i)[1];

        Calendar now = Calendar.getInstance();
        int month = now.get(Calendar.MONTH) + 1;
        int day = now.get(Calendar.DAY_OF_MONTH);
        int pick = TodayFootprint.pick(dates, month, day);
        if (pick < 0) {
            findViewById(R.id.hero).setVisibility(View.GONE);
            findViewById(R.id.homeUpcomingLabel).setVisibility(View.GONE);
            findViewById(R.id.homeStrip).setVisibility(View.GONE);
            return;
        }

        String[] row = rows.get(pick);
        heroKey = row[0];
        heroDate = row[1];
        heroCat = catOf(heroKey);

        int year = TodayFootprint.year(heroDate);
        int age = TodayFootprint.age(heroDate, month, day);
        String md = monthDay(heroDate);
        String when = year > 0 ? year + " 年 " + md : md;

        ((TextView) findViewById(R.id.heroKicker)).setText("足迹 · " + when);
        ((TextView) findViewById(R.id.heroTitle)).setText(row[2]);
        heroSub = age == 0
                ? (year > 0 ? Math.max(0, now.get(Calendar.YEAR) - year) + " 年前的今天" : "历史上的今天")
                : "离今天最近的一张 · " + age + " 天前";
        ((TextView) findViewById(R.id.heroSub)).setText(heroSub);

        final String asset = "wallpapers/" + heroKey;
        // 先用它自己的微型图顶着（模糊），避免一进来是一块灰
        Bitmap ph = Thumbs.placeholder(heroKey, 144, 260);
        if (ph != null) {
            heroImage.setImageBitmap(ph);
            heroImage.setAlpha(1f);
        }
        final int target = Math.min(getResources().getDisplayMetrics().widthPixels, 1080);
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                // 足迹图按屏幕宽度采样解码，避免把 1080×1948 的原图整张读进内存
                Bitmap bmp = decode(asset, target);
                if (bmp == null) return;
                final Bitmap b = bmp;
                heroImage.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        heroBmp = b;
                        android.graphics.drawable.BitmapDrawable nd =
                                new android.graphics.drawable.BitmapDrawable(getResources(), b);
                        android.graphics.drawable.Drawable old = heroImage.getDrawable();
                        heroImage.animate().cancel();
                        if (old != null) {
                            android.graphics.drawable.TransitionDrawable td =
                                    new android.graphics.drawable.TransitionDrawable(
                                            new android.graphics.drawable.Drawable[]{old, nd});
                            td.setCrossFadeEnabled(false);
                            heroImage.setImageDrawable(td);
                            td.startTransition(Ui.FADE_MS);
                        } else {
                            heroImage.setImageDrawable(nd);
                            heroImage.animate().alpha(1f).setDuration(Ui.FADE_MS).setInterpolator(Fx.EASE).start();
                        }
                        // 像一张海报轻轻落下来
                        heroImage.setScaleX(1.04f);
                        heroImage.setScaleY(1.04f);
                        heroImage.animate().scaleX(1f).scaleY(1f).setDuration(520)
                                .setInterpolator(Fx.EASE).start();
                    }
                });
            }
        });
    }

    /** 「即将到来」：今天之后最近的几张足迹，由近到远横排 */
    private void bindUpcoming() {
        if (heroKey.isEmpty()) return;
        Calendar now = Calendar.getInstance();
        final int month = now.get(Calendar.MONTH) + 1;
        final int day = now.get(Calendar.DAY_OF_MONTH);

        List<String[]> dated = new ArrayList<String[]>();
        for (String[] r : rows) {
            if (!r[0].equals(heroKey) && TodayFootprint.ahead(r[1], month, day) > 0) dated.add(r);
        }
        if (dated.isEmpty()) {
            findViewById(R.id.homeUpcomingLabel).setVisibility(View.GONE);
            findViewById(R.id.homeStrip).setVisibility(View.GONE);
            return;
        }
        Collections.sort(dated, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                return TodayFootprint.ahead(a[1], month, day) - TodayFootprint.ahead(b[1], month, day);
            }
        });
        final LinearLayout strip = (LinearLayout) findViewById(R.id.homeStripList);
        int n = Math.min(UPCOMING_COUNT, dated.size());
        for (int i = 0; i < n; i++) {
            final String[] r = dated.get(i);
            strip.addView(makeCard(r, i > 0));
        }
        Ui.applyFont(this, strip);
    }

    private View makeCard(final String[] r, boolean gap) {
        PressLinear col = new PressLinear(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(this, 116), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (gap) cp.leftMargin = Ui.dp(this, 12);
        col.setLayoutParams(cp);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundResource(R.drawable.bg_thumb_frame_sm);
        frame.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        frame.setElevation(Ui.dp(this, 1));
        col.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)));

        FrameLayout clip = new FrameLayout(this);
        clip.setBackgroundResource(R.drawable.bg_thumb_clip_sm);
        clip.setClipToOutline(true);
        frame.addView(clip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap ph = Thumbs.placeholder(r[0], Ui.dp(this, 104), Ui.dp(this, 138));
        if (ph != null) thumb.setImageBitmap(ph);
        clip.addView(thumb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView name = new TextView(this);
        name.setText(r[2]);
        name.setTextSize(13);
        name.setTextColor(getResources().getColor(R.color.ink_2));
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = Ui.dp(this, 6);
        col.addView(name, np);

        TextView date = new TextView(this);
        date.setText(monthDay(r[1]));
        date.setTextSize(12);
        date.setTextColor(getResources().getColor(R.color.ink_3));
        date.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.topMargin = Ui.dp(this, 2);
        col.addView(date, dp);

        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // 从点开的这张小卡的图的位置放大出去
                openPreview(r[0], r[2], r[1], catOf(r[0]), clip);
            }
        });

        final String asset = "wallpapers/" + r[0];
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = decode(asset, thumbPx);
                if (b == null) return;
                Thumbs.keep(asset, b);
                thumb.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        android.graphics.drawable.BitmapDrawable nd =
                                new android.graphics.drawable.BitmapDrawable(getResources(), b);
                        android.graphics.drawable.Drawable old = thumb.getDrawable();
                        if (old != null) {
                            android.graphics.drawable.TransitionDrawable td =
                                    new android.graphics.drawable.TransitionDrawable(
                                            new android.graphics.drawable.Drawable[]{old, nd});
                            td.setCrossFadeEnabled(false);
                            thumb.setImageDrawable(td);
                            td.startTransition(Ui.FADE_MS);
                        } else {
                            thumb.setAlpha(0f);
                            thumb.setImageDrawable(nd);
                            thumb.animate().alpha(1f).setDuration(Ui.FADE_MS).setInterpolator(Fx.EASE).start();
                        }
                    }
                });
            }
        });
        return col;
    }

    private Bitmap decode(String asset, int target) {
        try {
            byte[] data = readAll(getAssets().open(asset));
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / sample > target) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    /** 进场：大卡、小标题、足迹小卡依次浮上来 */
    private void enter() {
        View[] vs = {findViewById(R.id.hero), findViewById(R.id.homeUpcomingLabel), findViewById(R.id.homeStrip)};
        float dy = Ui.dp(this, 18);
        for (int i = 0; i < vs.length; i++) {
            if (vs[i] == null || vs[i].getVisibility() != View.VISIBLE) continue;
            vs[i].setAlpha(0f);
            vs[i].setTranslationY(dy);
            vs[i].animate().alpha(1f).translationY(0f).setDuration(380)
                    .setInterpolator(Fx.EASE).setStartDelay(35L * i).start();
        }
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.hero) {
            // 点大卡进「足迹详情」：这一天发生了什么 + 上网取历史介绍；图在详情页里点开才是预览
            Intent i = new Intent(this, FootprintActivity.class);
            i.putExtra("key", heroKey);
            i.putExtra("date", heroDate);
            i.putExtra("title", ((TextView) findViewById(R.id.heroTitle)).getText().toString());
            i.putExtra("sub", heroSub);
            i.putExtra("cat", heroCat);
            startActivity(i);
        } else if (id == R.id.btnShuffle) {
            if (rows.isEmpty()) return;
            Random rnd = new Random();
            for (int t = 0; t < 6; t++) {
                String[] r = rows.get(rnd.nextInt(rows.size()));
                if (!r[0].equals(heroKey) || rows.size() == 1) {
                    openPreview(r[0], r[2], r[1], catOf(r[0]), findViewById(R.id.btnShuffle));
                    return;
                }
            }
        }
    }

    /** 从首页进预览：大卡是横的、预览是竖的，不追位置，预览页用「柔和浮现 / 隐去」 */
    private void openPreview(String key, String title, String meta, int cat, View src) {
        previewSrc = src;
        Intent i = new Intent(this, WallpaperPreviewActivity.class);
        i.putExtra("url", "");
        i.putExtra("asset", "wallpapers/" + key);
        i.putExtra("title", title);
        i.putExtra("meta", meta);
        i.putExtra("cat", cat);
        startActivity(i);
    }
}
