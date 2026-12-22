package com.smartisan.icont;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.WallpaperManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * 壁纸预览：可拖动/缩放取景 → 设为桌面（可选模糊）/ 锁屏 / 下载。
 * 窗口是半透明的：进来时大图从点中的那张缩略图的位置放大到取景框，返回时再缩回原位。
 */
public class WallpaperPreviewActivity extends Activity {

    private static final float MAX_ZOOM = 2.4f;

    private Bitmap bmp;
    private TextView loadingHint;
    private String title;
    private String metaText;
    private int cat = -1;
    private String assetPath;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ImageView big;
    private ImageView thumbOverlay;
    private View viewport;
    private View header, controls;
    private ColorDrawable rootBg;
    private ZoomSlider zoomBar;
    private CheckBox blurBox;

    private int screenW, screenH;
    private int vpW, vpH;
    private float scale = 1f, baseScale = 1f, tx = 0f, ty = 0f;
    private boolean syncing = false;

    /** 左右滑动切换用的同组列表；从首页进来时为空 */
    private static List<WallpaperActivity.Wm> browse;
    private int index = -1;
    private boolean switching = false;
    private String curUrl, curAsset;

    /** 来源页提供「第 index 张缩略图现在在屏幕上的位置」，用于放大进入与缩回；首页传 -1 */
    interface RectProvider {
        int[] rectFor(int index);
    }

    static RectProvider source;

    /** 从哪里点进来的（屏幕坐标），没有就淡入 */
    private int srcL, srcT, srcW, srcH;
    private boolean entryDone, exiting, entryStarted, morph;
    private float vpOriginX, vpOriginY;    // 取景框在屏幕上的原始位置
    private ValueAnimator entryAnim, exitAnim;

    /** 从壁纸列表进入：带上整份列表和当前位置，预览时可以滑到上一张、下一张 */
    static Intent intent(Context c, List<WallpaperActivity.Wm> list, int at) {
        // 只复制文字信息，不带缩略图，离开壁纸页后缩略图内存才能正常释放
        browse = new java.util.ArrayList<WallpaperActivity.Wm>();
        for (WallpaperActivity.Wm x : list) {
            WallpaperActivity.Wm y = new WallpaperActivity.Wm();
            y.key = x.key;
            y.url = x.url;
            y.title = x.title;
            y.meta = x.meta;
            y.cat = x.cat;
            browse.add(y);
        }
        WallpaperActivity.Wm w = list.get(at);
        Intent i = new Intent(c, WallpaperPreviewActivity.class);
        i.putExtra("index", at);
        i.putExtra("url", w.url == null ? "" : w.url);
        i.putExtra("asset", w.url == null ? "wallpapers/" + w.key : "");
        i.putExtra("title", w.title);
        i.putExtra("meta", w.meta == null ? "" : w.meta);
        i.putExtra("cat", w.cat);
        return i;
    }

    /** 把点中的那张缩略图在屏幕上的位置塞进 Intent */
    static void fromRect(Intent i, View v) {
        if (v == null) return;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        i.putExtra("rx", loc[0]);
        i.putExtra("ry", loc[1]);
        i.putExtra("rw", v.getWidth());
        i.putExtra("rh", v.getHeight());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_wm_preview);
        loadingHint = (TextView) findViewById(R.id.wmLoading);
        // 底色自己画：进入时从透明渐入（放大过程中还能看见下面的列表），返回时渐出
        rootBg = new ColorDrawable(getResources().getColor(R.color.paper));
        rootBg.setAlpha(0);
        findViewById(R.id.root).setBackground(rootBg);
        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));

        readScreenSize();

        final String url = getIntent().getStringExtra("url");
        String asset = getIntent().getStringExtra("asset");
        assetPath = asset;
        curUrl = url == null ? "" : url;
        curAsset = asset == null ? "" : asset;
        index = getIntent().getIntExtra("index", -1);
        // 不是从列表进来的，或者列表已经换过了，就不支持滑动切换
        if (index < 0 || browse == null || index >= browse.size()) browse = null;
        title = getIntent().getStringExtra("title");
        String meta = getIntent().getStringExtra("meta");
        cat = getIntent().getIntExtra("cat", -1);
        metaText = meta;
        srcL = getIntent().getIntExtra("rx", 0);
        srcT = getIntent().getIntExtra("ry", 0);
        srcW = getIntent().getIntExtra("rw", 0);
        srcH = getIntent().getIntExtra("rh", 0);
        // 带了起点位置（壁纸列表的书封）才做「从那块图长开 / 收回去」；首页的大卡是横的、预览是竖的，
        // 裁切差太多，硬做位置动画反而难看，首页一律用「柔和浮现 / 隐去」
        morph = srcW > 0 && srcH > 0;

        header = findViewById(R.id.wmHeader);
        controls = findViewById(R.id.wmControls);

        TextView t = (TextView) findViewById(R.id.wmTitle);
        t.setText(title == null ? "壁纸" : title);
        TextView m = (TextView) findViewById(R.id.wmMeta);
        m.setText(meta == null ? "" : meta);
        // 点标题或日期看这张壁纸的说明（以前是双击图片，现在双击用来缩放）
        View.OnClickListener info = new View.OnClickListener() {
            @Override public void onClick(View v) { showHistoricDetail(); }
        };
        t.setOnClickListener(info);
        m.setOnClickListener(info);

        findViewById(R.id.wmBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        PressFx.attach(findViewById(R.id.wmBack), 0.94f, 1f);

        big = (ImageView) findViewById(R.id.wmBig);
        thumbOverlay = (ImageView) findViewById(R.id.wmThumb);
        viewport = findViewById(R.id.wmViewport);
        zoomBar = (ZoomSlider) findViewById(R.id.wmZoom);
        blurBox = (CheckBox) findViewById(R.id.wmBlur);

        // 第一帧起就藏起来，等放大动画开始再出现，避免闪一下
        header.setAlpha(0f);
        controls.setAlpha(0f);
        viewport.setAlpha(0f);

        loadInto(curUrl, curAsset, false);

        findViewById(R.id.btnDesktop).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { apply(WallpaperManager.FLAG_SYSTEM, "已设为桌面壁纸"); }
        });
        findViewById(R.id.btnLock).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { apply(WallpaperManager.FLAG_LOCK, "已设为锁屏壁纸"); }
        });
        findViewById(R.id.btnBoth).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                apply(WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK, "已同时设为桌面与锁屏壁纸");
            }
        });
        findViewById(R.id.wmDownload).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveToGallery(); }
        });

        PressFx.attach(findViewById(R.id.btnDesktop), 0.97f, 1f);
        PressFx.attach(findViewById(R.id.btnLock), 0.97f, 1f);
        PressFx.attach(findViewById(R.id.btnBoth), 0.97f, 1f);
        PressFx.attach(findViewById(R.id.wmDownload), 0.97f, 1f);

        zoomBar.setOnChangeListener(new ZoomSlider.OnChange() {
            @Override public void onChange(int p, boolean fromUser) {
                if (!fromUser || syncing || bmp == null) return;
                float target = baseScale * (1f + (MAX_ZOOM - 1f) * p / 100f);
                zoomTo(target, viewport.getWidth() / 2f, viewport.getHeight() / 2f);
            }
        });

        final ScaleGestureDetector sgd = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(ScaleGestureDetector d) {
                        zoomTo(scale * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                        return true;
                    }
                });

        final GestureDetector gd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    /** 双击：没放大就放到两倍，已放大就回到原样，以点的位置为中心 */
                    @Override public boolean onDoubleTap(MotionEvent e) {
                        if (bmp == null) return true;
                        boolean zoomed = scale > baseScale * 1.01f;
                        animateZoom(zoomed ? baseScale : baseScale * 2f, e.getX(), e.getY());
                        return true;
                    }

                    /** 没有放大时，左右快滑切换到上一张、下一张 */
                    @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (browse == null || switching || bmp == null || e1 == null || e2 == null) return false;
                        if (scale > baseScale * 1.01f) return false;
                        float dx = e2.getX() - e1.getX(), dy = e2.getY() - e1.getY();
                        if (Math.abs(dx) < dp(48) || Math.abs(dx) < Math.abs(dy) * 1.4f) return false;
                        step(dx < 0 ? 1 : -1);
                        return true;
                    }
                });

        // 触摸监听放在取景框上：上面的缩略图占位层不会把触摸吃掉
        viewport.setOnTouchListener(new View.OnTouchListener() {
            float lx, ly, dragY;
            boolean dragging;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (exiting) return true;
                gd.onTouchEvent(e);
                sgd.onTouchEvent(e);
                if (bmp == null) return true;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lx = e.getX(); ly = e.getY();
                        dragging = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (e.getPointerCount() == 1 && !sgd.isInProgress()) {
                            float dx = e.getX() - lx, dy = e.getY() - ly;
                            boolean zoomed = scale > baseScale * 1.01f;
                            // 没放大时，手指往下拖超过 10dp 且明显是竖向：当作「把图拖下去关掉」
                            if (!dragging && !zoomed && dy > dp(10) && dy > Math.abs(dx) * 1.2f) {
                                dragging = true;
                                dragY = e.getY();
                                if (entryAnim != null) entryAnim.cancel();
                                viewport.animate().cancel();
                                viewport.setPivotX(viewport.getWidth() / 2f);
                                viewport.setPivotY(viewport.getHeight() / 2f);
                            }
                            if (dragging) {
                                applyDrag(e.getY() - dragY);
                                return true;
                            }
                            tx += dx;
                            ty += dy;
                            lx = e.getX(); ly = e.getY();
                            clampOffsets();
                            applyMatrix();
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            dragging = false;
                            endDrag(e.getY() - dragY, e.getActionMasked() == MotionEvent.ACTION_UP);
                            return true;
                        }
                        break;
                    default:
                        break;
                }
                return true;
            }
        });

        // 取景框的尺寸只跟屏幕比例有关，不用等图片：先量好，马上开始放大进入
        findViewById(R.id.wmFrame).post(new Runnable() {
            @Override public void run() { sizeViewport(); }
        });
        // 兜底：首帧量尺寸若还是 0，稍后再量一次；仍不行就直接把界面显示出来，绝不卡在全透明
        findViewById(R.id.root).postDelayed(new Runnable() {
            @Override public void run() {
                if (vpW <= 0 || vpH <= 0) {
                    sizeViewport();
                    findViewById(R.id.root).postDelayed(new Runnable() {
                        @Override public void run() { if (!entryStarted) startEntry(); }
                    }, 120);
                }
            }
        }, 260);
    }

    /** 取景框按屏幕比例贴合，保证所见即所得 */
    private void sizeViewport() {
        View frame = findViewById(R.id.wmFrame);
        int availW = frame.getWidth(), availH = frame.getHeight();
        if (availW <= 0 || availH <= 0) return;
        float ratio = (float) screenH / screenW;
        int vw = availW;
        int vh = (int) (vw * ratio + 0.5f);
        if (vh > availH) {
            vh = availH;
            vw = (int) (vh / ratio + 0.5f);
        }
        vpW = vw;
        vpH = vh;
        ViewGroup.LayoutParams lp = viewport.getLayoutParams();
        lp.width = vw;
        lp.height = vh;
        viewport.setLayoutParams(lp);
        viewport.post(new Runnable() {
            @Override public void run() {
                // 记下取景框在屏幕上的原始位置（没缩放、没平移时），进出动画都以它为基准
                int[] o = new int[2];
                viewport.getLocationOnScreen(o);
                if (o[0] != 0 || o[1] != 0) { vpOriginX = o[0]; vpOriginY = o[1]; }
                if (bmp != null) initMatrix();
                startEntry();
            }
        });
    }

    /**
     * 把取景框摆到屏幕上指定的盒子里（左上角 bl、bt，宽高 bw、bh），盒子比例可以和取景框不同；
     * 里面的图始终保持预览时的比例不变形，按屏幕上的缩放 imgS、中心 (imgCx, imgCy) 摆放，超出盒子的部分被裁掉。
     * 这样缩略图（接近方形）和预览（细长）之间来回收放时，图不会先变一下再跳回去。
     */
    private void applyBox(float bl, float bt, float bw, float bh, float imgS, float imgCx, float imgCy) {
        float sx = bw / vpW, sy = bh / vpH;
        viewport.setPivotX(0f);
        viewport.setPivotY(0f);
        viewport.setScaleX(sx);
        viewport.setScaleY(sy);
        viewport.setTranslationX(bl - vpOriginX);
        viewport.setTranslationY(bt - vpOriginY);
        if (bmp == null) return;
        float S = Math.max(imgS, Math.max(bw / bmp.getWidth(), bh / bmp.getHeight()));
        Matrix m = new Matrix();
        m.setScale(S / sx, S / sy);
        m.postTranslate((imgCx - S * bmp.getWidth() / 2f - bl) / sx,
                (imgCy - S * bmp.getHeight() / 2f - bt) / sy);
        big.setImageMatrix(m);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    /** 拖下去关掉：图跟手往下走（略有阻尼），越拖越小、越淡，底色也跟着退 */
    private void applyDrag(float d) {
        if (d < 0) d = 0;
        float k = Math.min(d / (float) screenH, 0.5f);      // 拖过半屏就算到底
        viewport.setTranslationY(d * 0.55f);
        float s = 1f - k * 0.3f;
        viewport.setScaleX(s);
        viewport.setScaleY(s);
        viewport.setAlpha(1f - k * 1.6f);
        rootBg.setAlpha((int) Math.max(0f, 255f * (1f - k * 1.6f)));
        header.setAlpha(1f - k * 2f);
        controls.setAlpha(1f - k * 2f);
    }

    /** 松手：拖得够远（超过 150dp）就关，不够就弹回原位 */
    private void endDrag(float d, boolean released) {
        if (released && d > dp(150)) {
            finish();
            return;
        }
        viewport.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(300).setInterpolator(Fx.SPRING).start();
        header.animate().alpha(1f).setDuration(240).setInterpolator(Fx.EASE).start();
        controls.animate().alpha(1f).setDuration(240).setInterpolator(Fx.EASE).start();
        Fx.tween(rootBg.getAlpha() / 255f, 1f, 260, new Fx.Tween() {
            @Override public void on(float t) { rootBg.setAlpha((int) (t * 255)); }
        });
    }

    /** 进入：取景框从点中的缩略图位置连比例一起长开到全宽，页面底色渐入，顶栏和控制区随后淡入 */
    private void startEntry() {
        if (entryStarted) return;
        entryStarted = true;
        header.setAlpha(0f);
        controls.setAlpha(0f);
        viewport.setAlpha(1f);
        boolean fromRect = morph && vpW > 0 && vpH > 0;
        if (fromRect) {
            final float srcCx = srcL + srcW / 2f, srcCy = srcT + srcH / 2f;
            final float vpCx = vpOriginX + vpW / 2f, vpCy = vpOriginY + vpH / 2f;
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(440);
            a.setInterpolator(Fx.EASE);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator an) {
                    float t = (Float) an.getAnimatedValue();
                    float bw = lerp(srcW, vpW, t), bh = lerp(srcH, vpH, t);
                    float bl = lerp(srcCx - srcW / 2f, vpOriginX, t);
                    float bt = lerp(srcCy - srcH / 2f, vpOriginY, t);
                    if (bmp != null) {
                        float s0 = Math.max(srcW / (float) bmp.getWidth(), srcH / (float) bmp.getHeight());
                        float s1 = Math.max(vpW / (float) bmp.getWidth(), vpH / (float) bmp.getHeight());
                        applyBox(bl, bt, bw, bh, lerp(s0, s1, t), lerp(srcCx, vpCx, t), lerp(srcCy, vpCy, t));
                    } else {
                        applyBox(bl, bt, bw, bh, 0f, 0f, 0f);
                    }
                }
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    if (bmp != null) initMatrix();
                    entryDone = true;
                }
            });
            entryAnim = a;
            a.start();
        } else {
            // 首页进来：取景框从略微缩小、全透明，轻轻浮到原位（不追位置，只做柔和浮现）
            viewport.setAlpha(0f);
            viewport.setScaleX(0.94f);
            viewport.setScaleY(0.94f);
            viewport.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(360).setInterpolator(Fx.EASE)
                    .withEndAction(new Runnable() {
                        @Override public void run() { entryDone = true; }
                    }).start();
        }
        // 底色跟着大图一起渐入，放大过程中下面的列表还隐约可见
        ValueAnimator d = ValueAnimator.ofInt(0, 255);
        d.setDuration(fromRect ? Ui.PAGE_IN_MS : Ui.SCRIM_MS);
        d.setInterpolator(Fx.EASE);
        d.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) { rootBg.setAlpha((Integer) an.getAnimatedValue()); }
        });
        d.start();
        header.animate().alpha(1f).setDuration(220).setStartDelay(60).setInterpolator(Fx.EASE).start();
        controls.animate().alpha(1f).setDuration(280).setStartDelay(140).setInterpolator(Fx.EASE).start();
    }

    /** 返回：顶栏和控制区先淡出，大图按预览时的比例直接收回缩略图里（盒子连比例一起收，图本身不变形），页面底色渐出 */
    @Override public void finish() {
        if (exiting || isFinishing()) {
            super.finish();
            return;
        }
        exiting = true;
        if (entryAnim != null) entryAnim.cancel();
        viewport.animate().cancel();
        header.animate().cancel();
        controls.animate().cancel();
        header.animate().alpha(0f).setDuration(120).setInterpolator(Fx.EASE).start();
        controls.animate().alpha(0f).setDuration(120).setInterpolator(Fx.EASE).start();
        ValueAnimator d = ValueAnimator.ofInt(rootBg.getAlpha(), 0);
        d.setDuration(Ui.PAGE_OUT_MS);
        d.setStartDelay(100);
        d.setInterpolator(Fx.EASE);
        d.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) { rootBg.setAlpha((Integer) an.getAnimatedValue()); }
        });
        d.start();

        int[] rect = source == null ? null : source.rectFor(index);
        boolean toRect = morph && bmp != null && rect != null && rect[2] > 0 && rect[3] > 0 && vpW > 0 && vpH > 0;
        if (toRect) {
            // 起点：此刻预览里的样子（当前的缩放和平移）；终点：缩略图的裁切（居中铺满那块小图）
            final float bw1 = rect[2], bh1 = rect[3];
            final float bl1 = rect[0], bt1 = rect[1];
            final float cx1 = bl1 + bw1 / 2f, cy1 = bt1 + bh1 / 2f;
            final float s0 = scale, tx0 = tx, ty0 = ty;
            final float cx0 = vpOriginX + s0 * bmp.getWidth() / 2f + tx0;
            final float cy0 = vpOriginY + s0 * bmp.getHeight() / 2f + ty0;
            final float s1 = Math.max(bw1 / bmp.getWidth(), bh1 / bmp.getHeight());
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(360);
            a.setInterpolator(Fx.EASE);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator an) {
                    float t = (Float) an.getAnimatedValue();
                    applyBox(lerp(vpOriginX, bl1, t), lerp(vpOriginY, bt1, t),
                            lerp(vpW, bw1, t), lerp(vpH, bh1, t),
                            lerp(s0, s1, t), lerp(cx0, cx1, t), lerp(cy0, cy1, t));
                }
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) { finishNow(); }
            });
            exitAnim = a;
            a.start();
        } else {
            // 找不到原来的位置（比如已经滑到别处）：轻轻缩小淡出
            viewport.animate().scaleX(0.96f).scaleY(0.96f).alpha(0f)
                    .setDuration(220).setInterpolator(Fx.EASE)
                    .withEndAction(new Runnable() {
                        @Override public void run() { finishNow(); }
                    }).start();
        }
        // 万一动画被系统打断，也要保证关得掉
        viewport.postDelayed(new Runnable() {
            @Override public void run() { finishNow(); }
        }, 560);
    }

    private boolean finished;

    private void finishNow() {
        if (finished) return;
        finished = true;
        super.finish();
        overridePendingTransition(0, 0);
    }

    /** 清晰图加载完之前，先把它在列表里的缩略图放到占位层上，放大进入时看到的就是这张图 */
    private void showThumb(String url, String asset) {
        Bitmap t = Thumbs.cached(asset.length() > 0 ? asset : url);
        if (t == null && asset.startsWith("wallpapers/")) {
            t = Thumbs.placeholder(asset.substring("wallpapers/".length()), 144, 260);
        }
        thumbOverlay.animate().cancel();
        if (t != null) {
            thumbOverlay.setImageBitmap(t);
            thumbOverlay.setVisibility(View.VISIBLE);
            thumbOverlay.setAlpha(1f);
        } else {
            thumbOverlay.setVisibility(View.GONE);
        }
    }

    /** 加载一张壁纸；slideIn 为 true 时从侧面滑进来 */
    private void loadInto(final String url, final String asset, final boolean slideIn) {
        showThumb(url, asset);
        loadingHint.setText(R.string.wm_loading);
        loadingHint.setTextColor(getResources().getColor(R.color.ink_3));
        loadingHint.setVisibility(View.VISIBLE);
        loadingHint.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // 只有失败态才让它可点：正常加载中点了也白点
                if (curUrl == null || curUrl.isEmpty()) return;
                loadInto(curUrl, curAsset, false);
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap loaded = null;
                try {
                    if (asset != null && !asset.isEmpty()) {
                        InputStream in = getAssets().open(asset);
                        loaded = BitmapFactory.decodeStream(in);
                        in.close();
                    } else if (url != null && !url.isEmpty()) {
                        File f = new File(getCacheDir(), "wm/" + url.substring(url.lastIndexOf('/') + 1));
                        if (!f.exists() || f.length() < 4096) {
                            if (!f.getParentFile().exists()) f.getParentFile().mkdirs();
                            WallpaperActivity.download(url, f);
                            // 新存了一张全图，顺手把超过 200MB 的老图清掉（后台线程）
                            WmCache.trim(WallpaperPreviewActivity.this);
                        }
                        loaded = BitmapFactory.decodeStream(new FileInputStream(f));
                    }
                } catch (Exception ignored) { }
                final Bitmap r = loaded;
                final boolean in = slideIn;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        loadingHint.setVisibility(View.GONE);
                        if (r == null) {
                            if (curUrl != null && !curUrl.isEmpty()) {
                                // 在线图没下来：把加载提示变成可点的重试入口
                                loadingHint.setText("加载失败，点这里重试");
                                loadingHint.setTextColor(getResources().getColor(R.color.brick));
                                loadingHint.setVisibility(View.VISIBLE);
                            } else {
                                Ui.toast(WallpaperPreviewActivity.this, "图片加载失败");
                            }
                            if (in) {
                                viewport.animate().cancel();
                                viewport.setAlpha(1f);
                                viewport.setTranslationX(0f);
                            }
                            switching = false;
                            return;
                        }
                        bmp = r;
                        if (in) {
                            viewport.animate().translationX(0f).alpha(1f)
                                    .setDuration(280).setInterpolator(Fx.EASE)
                                    .withEndAction(new Runnable() {
                                        @Override public void run() { switching = false; }
                                    }).start();
                        } else {
                            switching = false;
                        }
                        if (vpW > 0) initMatrix();
                    }
                });
            }
        }).start();
    }

    /** 滑到相邻的一张：当前这张轻轻滑出，新的那张从另一侧滑进来 */
    private void step(int dir) {
        int n = index + dir;
        if (n < 0 || browse == null || n >= browse.size()) return;
        switching = true;
        final float w = Math.max(dp(40), viewport.getWidth() / 5f);
        viewport.animate().cancel();
        viewport.animate().translationX(-dir * w).alpha(0f)
                .setDuration(150).setInterpolator(Fx.EASE)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        viewport.setTranslationX(dir * w);
                        showAt(n);
                    }
                }).start();
    }

    private void showAt(int n) {
        index = n;
        WallpaperActivity.Wm w = browse.get(n);
        curUrl = w.url == null ? "" : w.url;
        curAsset = w.url == null ? "wallpapers/" + w.key : "";
        title = w.title;
        metaText = w.meta == null ? "" : w.meta;
        cat = w.cat;
        assetPath = curAsset;
        bmp = null;
        syncing = true;
        zoomBar.setProgress(0);
        syncing = false;
        ((TextView) findViewById(R.id.wmTitle)).setText(title == null ? "壁纸" : title);
        ((TextView) findViewById(R.id.wmMeta)).setText(metaText == null ? "" : metaText);
        loadingHint.setVisibility(View.VISIBLE);
        loadInto(curUrl, curAsset, true);
    }

    /** 足迹系列彩蛋：点标题或日期，底部浮起一张说明卡 */
    private void showHistoricDetail() {
        if (assetPath == null || !assetPath.startsWith("wallpapers/")) return;
        String t = title == null ? "" : title.trim();
        String mm = metaText == null ? "" : metaText.trim();
        if (t.isEmpty() && mm.isEmpty()) return;

        final Dialog dlg = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(false);

        final FrameLayout root = new FrameLayout(this);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Ui.dismissCard(dlg, root, root.findViewWithTag("card")); }
        });
        dlg.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() {
            @Override public boolean onKey(android.content.DialogInterface d, int code, KeyEvent e) {
                if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    Ui.dismissCard(dlg, root, root.findViewWithTag("card"));
                    return true;
                }
                return false;
            }
        });

        LinearLayout card = new LinearLayout(this);
        card.setTag("card");
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(panelBg());
        card.setPadding(dp(22), dp(20), dp(22), dp(24));

        TextView kicker = new TextView(this);
        kicker.setText(cat == 4 ? "APPLE WALLPAPER"
                : (cat == 5 ? "4K 风景" : getString(R.string.wm_historic)));
        kicker.setTextSize(10.5f);
        kicker.setTextColor(getResources().getColor(R.color.ink_3));
        kicker.setLetterSpacing(0.18f);
        card.addView(kicker);

        TextView head = new TextView(this);
        head.setText(t.isEmpty() ? mm : t);
        head.setTextSize(17f);
        head.setTextColor(getResources().getColor(R.color.ink));
        head.getPaint().setFakeBoldText(true);
        head.setLineSpacing(dp(5), 1f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(9);
        card.addView(head, hp);

        if (!t.isEmpty() && !mm.isEmpty()) {
            TextView date = new TextView(this);
            date.setText(mm);
            date.setTextSize(11f);
            date.setTextColor(getResources().getColor(R.color.ink_3));
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp2.topMargin = dp(10);
            card.addView(date, lp2);
        }

        View rule = new View(this);
        rule.setBackgroundColor(getResources().getColor(R.color.line));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        rl.topMargin = dp(16);
        rl.bottomMargin = dp(13);
        card.addView(rule, rl);

        TextView foot = new TextView(this);
        foot.setText(cat == 4 ? "苹果原厂风格壁纸 · 由系统原图裁切，仅作个人美化使用"
                : (cat == 5 ? "4K 自然风景 · 竖屏裁切，来源见应用说明"
                : "锤子「足迹」系列壁纸 · 每张对应一个历史上的今天"));
        foot.setTextSize(11f);
        foot.setTextColor(getResources().getColor(R.color.ink_3));
        foot.setLineSpacing(dp(4), 1f);
        card.addView(foot);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = dp(18);
        lp.rightMargin = dp(18);
        lp.bottomMargin = dp(24);
        root.addView(card, lp);

        dlg.setContentView(root);
        Ui.present(this, dlg, root, card);
    }

    private GradientDrawable panelBg() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFFFCFDFF);
        d.setCornerRadius(dp(16));
        return d;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void readScreenSize() {
        screenW = getResources().getDisplayMetrics().widthPixels;
        screenH = getResources().getDisplayMetrics().heightPixels;
        try {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                screenW = dm.widthPixels;
                screenH = dm.heightPixels;
            }
        } catch (Throwable ignore) { }
    }

    private void initMatrix() {
        if (bmp == null) return;
        int vw = viewport.getWidth(), vh = viewport.getHeight();
        if (vw <= 0 || vh <= 0) return;
        baseScale = Math.max((float) vw / bmp.getWidth(), (float) vh / bmp.getHeight());
        scale = baseScale;
        tx = (vw - bmp.getWidth() * scale) / 2f;
        ty = (vh - bmp.getHeight() * scale) / 2f;
        clampOffsets();
        big.setImageBitmap(bmp);
        applyMatrix();
        syncing = true;
        zoomBar.setProgress(0);
        syncing = false;
        // 清晰图就位后，上面的缩略图淡出
        thumbOverlay.animate().cancel();
        thumbOverlay.animate().alpha(0f).setDuration(220).setInterpolator(Fx.EASE)
                .withEndAction(new Runnable() {
                    @Override public void run() { thumbOverlay.setVisibility(View.GONE); }
                }).start();
    }

    private void zoomTo(float target, float fx, float fy) {
        if (bmp == null) return;
        float[] r = zoomed(target, fx, fy);
        scale = r[0];
        tx = r[1];
        ty = r[2];
        applyMatrix();
        syncSlider();
    }

    /** 双击用的平滑缩放：260ms 内从当前值过渡到目标值 */
    private void animateZoom(float target, float fx, float fy) {
        if (bmp == null) return;
        final float s0 = scale, x0 = tx, y0 = ty;
        final float[] r = zoomed(target, fx, fy);
        syncing = true;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(260);
        a.setInterpolator(Fx.EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                float t = (Float) an.getAnimatedValue();
                scale = s0 + (r[0] - s0) * t;
                tx = x0 + (r[1] - x0) * t;
                ty = y0 + (r[2] - y0) * t;
                applyMatrix();
                zoomBar.setProgress((int) (((scale / baseScale - 1f) / (MAX_ZOOM - 1f)) * 100f + 0.5f));
            }
        });
        a.start();
    }

    /** 算出缩放到 target、以 (fx, fy) 为不动点时的位置，并夹在合法范围内；不改当前状态 */
    private float[] zoomed(float target, float fx, float fy) {
        float st = scale, xt = tx, yt = ty;
        float lo = baseScale, hi = baseScale * MAX_ZOOM;
        float nt = Math.max(lo, Math.min(hi, target));
        float cx = (fx - tx) / scale, cy = (fy - ty) / scale;
        scale = nt;
        tx = fx - cx * nt;
        ty = fy - cy * nt;
        clampOffsets();
        float[] r = {scale, tx, ty};
        scale = st;
        tx = xt;
        ty = yt;
        return r;
    }

    private void syncSlider() {
        syncing = true;
        zoomBar.setProgress((int) (((scale / baseScale - 1f) / (MAX_ZOOM - 1f)) * 100f + 0.5f));
        syncing = false;
    }

    private void clampOffsets() {
        int vw = viewport.getWidth(), vh = viewport.getHeight();
        float dw = bmp.getWidth() * scale, dh = bmp.getHeight() * scale;
        if (dw <= vw) tx = (vw - dw) / 2f;
        else tx = Math.min(0f, Math.max(vw - dw, tx));
        if (dh <= vh) ty = (vh - dh) / 2f;
        else ty = Math.min(0f, Math.max(vh - dh, ty));
    }

    private void applyMatrix() {
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(tx, ty);
        big.setImageMatrix(m);
    }

    /** 按当前取景渲染成屏幕原尺寸位图 */
    private Bitmap renderCrop() {
        int vw = viewport.getWidth(), vh = viewport.getHeight();
        RectF srcF;
        if (vw > 0 && vh > 0 && scale > 0) {
            srcF = new RectF(-tx / scale, -ty / scale, (vw - tx) / scale, (vh - ty) / scale);
        } else {
            float cover = Math.max((float) screenW / bmp.getWidth(), (float) screenH / bmp.getHeight());
            float cw = screenW / cover, ch = screenH / cover;
            srcF = new RectF((bmp.getWidth() - cw) / 2f, (bmp.getHeight() - ch) / 2f,
                    (bmp.getWidth() + cw) / 2f, (bmp.getHeight() + ch) / 2f);
        }
        Rect src = new Rect(Math.round(srcF.left), Math.round(srcF.top),
                Math.round(srcF.right), Math.round(srcF.bottom));
        src.intersect(0, 0, bmp.getWidth(), bmp.getHeight());
        if (src.width() <= 0 || src.height() <= 0) src.set(0, 0, bmp.getWidth(), bmp.getHeight());
        Bitmap out = Bitmap.createBitmap(screenW, screenH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(bmp, src, new RectF(0, 0, screenW, screenH), p);
        return out;
    }

    private void apply(int which, String ok) {
        if (bmp == null) {
            Ui.toast(this, "图片还没加载完，稍等一下");
            return;
        }
        try {
            WallpaperManager wm = WallpaperManager.getInstance(this);
            Bitmap crop = renderCrop();
            boolean blur = blurBox.isChecked();

            if ((which & WallpaperManager.FLAG_SYSTEM) != 0) {
                Bitmap sys = blur ? blurBitmap(crop) : crop;
                Rect full = new Rect(0, 0, sys.getWidth(), sys.getHeight());
                if (Build.VERSION.SDK_INT >= 24) wm.setBitmap(sys, full, true, WallpaperManager.FLAG_SYSTEM);
                else wm.setBitmap(sys);
            }
            if ((which & WallpaperManager.FLAG_LOCK) != 0) {
                Rect full = new Rect(0, 0, crop.getWidth(), crop.getHeight());
                if (Build.VERSION.SDK_INT >= 24) wm.setBitmap(crop, full, true, WallpaperManager.FLAG_LOCK);
                else wm.setBitmap(crop);
            }
            Ui.tap(this);
            Ui.toast(this, ok + (blur && (which & WallpaperManager.FLAG_SYSTEM) != 0 ? "（桌面已模糊）" : ""));
        } catch (Exception e) {
            Ui.toast(this, "设置失败：" + e.getMessage());
        }
    }

    /** 缩图 + 三次方框模糊，再放大，效果接近高斯，手机上够快 */
    private static Bitmap blurBitmap(Bitmap src) {
        int sw = Math.max(4, src.getWidth() / 10), sh = Math.max(4, src.getHeight() / 10);
        Bitmap small = Bitmap.createScaledBitmap(src, sw, sh, true);
        int[] px = new int[sw * sh];
        small.getPixels(px, 0, sw, 0, 0, sw, sh);
        int radius = Math.max(2, Math.round(Math.min(sw, sh) / 22f));
        for (int i = 0; i < 3; i++) {
            px = boxH(px, sw, sh, radius);
            px = boxV(px, sw, sh, radius);
        }
        Bitmap blurred = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888);
        return Bitmap.createScaledBitmap(blurred, src.getWidth(), src.getHeight(), true);
    }

    private static int clampInt(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

    private static int[] boxH(int[] src, int w, int h, int r) {
        int[] dst = new int[w * h];
        int div = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int base = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = src[base + clampInt(i, 0, w - 1)];
                sa += p >>> 24; sr += (p >> 16) & 0xFF; sg += (p >> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[base + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int po = src[base + clampInt(x - r, 0, w - 1)];
                int pi = src[base + clampInt(x + r + 1, 0, w - 1)];
                sa += (pi >>> 24) - (po >>> 24);
                sr += ((pi >> 16) & 0xFF) - ((po >> 16) & 0xFF);
                sg += ((pi >> 8) & 0xFF) - ((po >> 8) & 0xFF);
                sb += (pi & 0xFF) - (po & 0xFF);
            }
        }
        return dst;
    }

    private static int[] boxV(int[] src, int w, int h, int r) {
        int[] dst = new int[w * h];
        int div = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = src[clampInt(i, 0, h - 1) * w + x];
                sa += p >>> 24; sr += (p >> 16) & 0xFF; sg += (p >> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int po = src[clampInt(y - r, 0, h - 1) * w + x];
                int pi = src[clampInt(y + r + 1, 0, h - 1) * w + x];
                sa += (pi >>> 24) - (po >>> 24);
                sr += ((pi >> 16) & 0xFF) - ((po >> 16) & 0xFF);
                sg += ((pi >> 8) & 0xFF) - ((po >> 8) & 0xFF);
                sb += (pi & 0xFF) - (po & 0xFF);
            }
        }
        return dst;
    }

    /** 保存原图到相册 Pictures/细红线 */
    private void saveToGallery() {
        if (bmp == null) {
            Ui.toast(this, "图片还没加载完，稍等一下");
            return;
        }
        String name = "细红线壁纸_" + System.currentTimeMillis() + ".jpg";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/细红线");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new Exception("无法写入相册");
                OutputStream os = getContentResolver().openOutputStream(uri);
                bmp.compress(Bitmap.CompressFormat.JPEG, 96, os);
                os.flush();
                os.close();
                Ui.toast(this, "已保存到相册：Pictures/细红线");
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_PICTURES), "细红线");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, name);
                FileOutputStream fos = new FileOutputStream(f);
                bmp.compress(Bitmap.CompressFormat.JPEG, 96, fos);
                fos.flush();
                fos.close();
                MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()},
                        new String[]{"image/jpeg"}, null);
                Ui.toast(this, "已保存到相册：Pictures/细红线");
            }
        } catch (Exception e) {
            Ui.toast(this, "保存失败：" + e.getMessage());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }
}
