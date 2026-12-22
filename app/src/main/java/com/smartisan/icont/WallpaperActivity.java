package com.smartisan.icont;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 壁纸库：内置 足迹/苹果/风景 三类 + 在线壁纸（锤子官方接口，含多个第三方图源） */
public class WallpaperActivity extends Activity {

    /** 官方接口支持 &source= 图源过滤，下面这些取值都是从接口实测出来的 */
    private static final String API = "https://wallpaper-api.smartisan.com/app/index.php"
            + "?r=paperapi/index/list&client_version=2&limit=40&paper_id=";

    /** 在线图源：{接口 source 值, 界面显示名, 中文注释}，source 为 null 表示全部；注释为空则不加 */
    private static final String[][] ONLINE_CATS = {
            {null, "全部", ""},
            {"Smartisan", "锤子官方", "官方壁纸"},
            {"纹理与材质壁纸", "纹理与材质", "官方质感"},
            {"壁纸摄影大赛精选", "摄影大赛", "获奖作品"},
            {"Unsplash", "Unsplash", "海量风光"},
            {"Pexels", "Pexels", "全景图库"},
            {"Fancycrave", "Fancycrave", "生活文艺"},
            {"Magdeleine", "Magdeleine", "文艺精选"},
            {"Snapwiresnaps", "Snapwiresnaps", "纪实摄影"},
            {"Memento", "Memento", ""},
    };

    public static class Wm {
        public String key;      // 本地文件名 或 远程 md5 名
        public String url;      // 远程地址（本地为空）
        public String title;
        public String meta;
        public int cat;         // 0 人物 1 科技 2 历史 3 文艺（在线为 -1）
        public Bitmap bmp;
        public boolean loading;
        public boolean failed;
    }

    private static final int CAT_ALL = -1;
    private static final int CAT_PEOPLE = 0;
    private static final int CAT_TECH = 1;
    private static final int CAT_HISTORY = 2;
    private static final int CAT_ART = 3;
    private static final int CAT_APPLE = 4;      // 苹果原厂风格壁纸
    private static final int CAT_SCENERY = 5;    // 4K 自然风景
    private static final int CAT_FOOTPRINT = 9; // 「足迹」= 人物/科技/历史/文艺 四类的合称

    private GridView grid;
    private TextView tabLocal, tabOnline, hint;
    private ImageView emptyIcon;
    private View segPill;                       // 本地/在线分段里的白色滑块
    private LinearLayout wmChips;               // 本地分类胶囊
    private WallAdapter adapter;
    private final List<Wm> items = new ArrayList<Wm>();
    private final List<Wm> localList = new ArrayList<Wm>();
    private boolean online = false;
    private int localCat = CAT_ALL;

    // 在线：按图源分桶缓存，每桶独立的翻页游标
    private LinearLayout onlineTabs;           // 在线图源胶囊
    private final Map<String, List<Wm>> onlineCache = new HashMap<String, List<Wm>>();
    private final Map<String, String> onlineCursor = new HashMap<String, String>();
    private final Map<String, Boolean> loadingBucket = new HashMap<String, Boolean>();
    private final java.util.Set<String> finishedBucket = new java.util.HashSet<String>();
    private final Map<String, Integer> onlinePos = new HashMap<String, Integer>();
    private String onlineCat = null;          // null = 全部

    private static String bucketKey(String source) { return source == null ? "__ALL__" : source; }

    private ExecutorService pool;                 // 只跑在线列表接口
    private Handler ui;
    private File cacheDir;
    private int thumbPx;
    private boolean flinging;
    private WallpaperPreviewActivity.RectProvider rectProvider;                     // 手指甩动中：暂停提交解码，停下再补

    // 切到别的页再回来时，沿用上次的分类、本地/在线和滚动位置
    private static int keepCat = CAT_ALL;
    private static boolean keepOnline = false;
    private static int keepPos = 0, keepTop = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_wallpaper);
        pool = Executors.newFixedThreadPool(2);
        ui = new Handler(Looper.getMainLooper());
        cacheDir = new File(getCacheDir(), "wm");
        if (!cacheDir.exists()) cacheDir.mkdirs();
        // 顺手把在线图缓存压回 200MB 以内，删的是最久没用过的那些；
        // 放后台跑，目录里文件多的时候别拖慢首屏
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() { WmCache.trim(WallpaperActivity.this); }
        });
        thumbPx = dp(170);

        grid = (GridView) findViewById(R.id.wmGrid);
        tabLocal = (TextView) findViewById(R.id.tabLocal);
        tabOnline = (TextView) findViewById(R.id.tabOnline);
        hint = (TextView) findViewById(R.id.wmHint);
        emptyIcon = (ImageView) findViewById(R.id.wmEmptyIcon);
        hint.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (online) {
                    loadingBucket.clear();
                    loadOnlinePage();
                }
            }
        });
        segPill = findViewById(R.id.wmSegPill);
        wmChips = (LinearLayout) findViewById(R.id.wmChips);
        onlineTabs = (LinearLayout) findViewById(R.id.wmOnlineTabs);

        Ui.bars(this);
        // 顶栏不再额外垫状态栏高度：内容本来就排在状态栏下面，再加一次会多出一截空白
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 2);
        localCat = keepCat;
        buildLocalChips();
        buildOnlineTabs();

        ScrollTune.tune(grid);
        Fx.listPress(grid);
        ScrollTune.tuneH(findViewById(R.id.wmChipScroll));

        adapter = new WallAdapter();
        grid.setAdapter(adapter);
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) {
                if (s == AbsListView.OnScrollListener.SCROLL_STATE_FLING) {
                    flinging = true;
                } else if (s == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    // 甩动停下后，把屏幕上还没图的几格补上
                    flinging = false;
                    loadVisible();
                }
            }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                if (online && total > 0 && first + visible >= total - 4) {
                    loadOnlinePage();
                }
            }
        });

        tabLocal.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchMode(false); }
        });
        tabOnline.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchMode(true); }
        });

        loadLocal();
        switchMode(keepOnline);
        if (keepPos >= 0 && keepPos < items.size()) grid.setSelectionFromTop(keepPos, keepTop);

        // 预览页返回时问「第 index 张现在在哪」，好把大图缩回原位
        final WallpaperPreviewActivity.RectProvider provider =
                new WallpaperPreviewActivity.RectProvider() {
            @Override public int[] rectFor(int at) {
                int off = at - grid.getFirstVisiblePosition();
                if (off < 0 || off >= grid.getChildCount()) return null;
                View frame = grid.getChildAt(off).findViewById(R.id.wmFrame);
                // 要的是白边里面那块图的位置，大图回去时正好落在缩略图上
                if (frame instanceof android.view.ViewGroup && ((android.view.ViewGroup) frame).getChildCount() > 0) {
                    frame = ((android.view.ViewGroup) frame).getChildAt(0);
                }
                if (frame == null || frame.getWidth() <= 0) return null;
                int[] loc = new int[2];
                frame.getLocationOnScreen(loc);
                return new int[]{loc[0], loc[1], frame.getWidth(), frame.getHeight()};
            }
        };
        rectProvider = provider;
        WallpaperPreviewActivity.source = provider;
    }

    @Override
    protected void onPause() {
        super.onPause();
        keepCat = localCat;
        keepOnline = online;
        keepPos = grid.getFirstVisiblePosition();
        View first = grid.getChildAt(0);
        keepTop = first == null ? 0 : first.getTop() - grid.getPaddingTop();
    }

    /** 本地分类胶囊：{显示名, 分类值} */
    private static final Object[][] LOCAL_CATS = {
            {"全部", CAT_ALL}, {"足迹", CAT_FOOTPRINT}, {"人物", CAT_PEOPLE}, {"科技", CAT_TECH},
            {"历史", CAT_HISTORY}, {"文艺", CAT_ART}, {"苹果", CAT_APPLE}, {"风景", CAT_SCENERY},
    };

    private void buildLocalChips() {
        wmChips.removeAllViews();
        for (int i = 0; i < LOCAL_CATS.length; i++) {
            final int cat = (Integer) LOCAL_CATS[i][1];
            TextView tv = Ui.chip(this, (String) LOCAL_CATS[i][0]);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    localCat = cat;
                    applySegState();
                    rebuildLocal();
                }
            });
            wmChips.addView(tv);
        }
        applySegState();
    }

    private void applySegState() {
        for (int i = 0; i < wmChips.getChildCount(); i++) {
            Ui.chipStyle((TextView) wmChips.getChildAt(i), (Integer) LOCAL_CATS[i][1] == localCat);
        }
    }

    private String catLabel(int cat) {
        switch (cat) {
            case CAT_PEOPLE: return "人物";
            case CAT_TECH: return "科技";
            case CAT_HISTORY: return "历史";
            case CAT_ART: return "文艺";
            case CAT_FOOTPRINT: return "足迹";
            case CAT_APPLE: return "苹果";
            case CAT_SCENERY: return "风景";
            default: return "本地壁纸";
        }
    }

    /** 分类简介：足迹系列讲历史，另外两类讲画质与来源 */
    private String catBlurb(int cat) {
        if (cat == CAT_APPLE) return "系统原厂质感，5K / 6K 原图裁切";
        if (cat == CAT_SCENERY) return "4K 自然风景，竖屏裁切";
        if (cat == CAT_FOOTPRINT) return "每张对应一个历史上的今天";
        return "足迹系列，每张对应一个历史上的今天";
    }

    /** 这张壁纸是否属于当前选中的分类 */
    private boolean matchCat(Wm w) {
        if (localCat == CAT_ALL) return true;
        if (localCat == CAT_FOOTPRINT) return w.cat >= CAT_PEOPLE && w.cat <= CAT_ART;
        return w.cat == localCat;
    }

    /** 本地/在线分段的白色滑块滑到对应一半 */
    private void moveSegPill(final boolean toOnline) {
        segPill.post(new Runnable() {
            @Override public void run() {
                View track = (View) segPill.getParent();
                int inner = track.getWidth() - track.getPaddingLeft() - track.getPaddingRight();
                if (inner <= 0) return;
                int half = inner / 2;
                android.view.ViewGroup.LayoutParams lp = segPill.getLayoutParams();
                if (lp.width != half) { lp.width = half; segPill.setLayoutParams(lp); }
                segPill.animate().translationX(toOnline ? half : 0).setDuration(240).setInterpolator(Fx.EASE).start();
            }
        });
    }

    /** 本地模式按分类重排列表 */
    private void rebuildLocal() {
        items.clear();
        int n = 0;
        for (Wm w : localList) {
            if (matchCat(w)) {
                items.add(w);
                n++;
            }
        }
        adapter.notifyDataSetChanged();
        grid.setSelection(0);
        hint.setVisibility(View.GONE);
    }

    // ---------------- 在线图源分类 ----------------

    private void buildOnlineTabs() {
        onlineTabs.removeAllViews();
        for (int i = 0; i < ONLINE_CATS.length; i++) {
            final String source = ONLINE_CATS[i][0];
            TextView tv = Ui.chip(this, ONLINE_CATS[i][1], true);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectOnlineCat(source); }
            });
            onlineTabs.addView(tv);
        }
        updateOnlineTabs();
    }

    private void updateOnlineTabs() {
        for (int i = 0; i < onlineTabs.getChildCount(); i++) {
            String src = ONLINE_CATS[i][0];
            boolean on = (src == null && onlineCat == null) || (src != null && src.equals(onlineCat));
            Ui.chipStyle((TextView) onlineTabs.getChildAt(i), on);
        }
    }

    /** 选中哪枚就把它滚到左边留 20dp 的位置，长长一串图源也不会找不到选中的那枚 */
    private void scrollSelectedIntoView() {
        for (int i = 0; i < ONLINE_CATS.length; i++) {
            String src = ONLINE_CATS[i][0];
            boolean on = (src == null && onlineCat == null) || (src != null && src.equals(onlineCat));
            if (!on || i >= onlineTabs.getChildCount()) continue;
            final View chip = onlineTabs.getChildAt(i);
            final int target = Math.max(0, chip.getLeft() - dp(20));
            findViewById(R.id.wmChipScroll).post(new Runnable() {
                @Override public void run() {
                    ((android.widget.HorizontalScrollView) findViewById(R.id.wmChipScroll)).smoothScrollTo(target, 0);
                }
            });
        }
    }

    private static String onlineLabel(String source) {
        for (String[] c : ONLINE_CATS) {
            if (c[0] == null && source == null) return c[1];
            if (c[0] != null && c[0].equals(source)) return c[1];
        }
        return source == null ? "全部" : source;
    }

    /** 秒级时间戳转中文日期，接口没有中文名的壁纸，至少把发布时间说清楚 */
    private static String fmtDate(String sec) {
        try {
            long t = Long.parseLong(sec.trim()) * 1000L;
            if (t <= 0) return "";
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t);
            return c.get(Calendar.YEAR) + "年" + (c.get(Calendar.MONTH) + 1) + "月"
                    + c.get(Calendar.DAY_OF_MONTH) + "日";
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 图源的中文说明：官方接口不提供单张壁纸的中文名，这里按图源给出中文出处，
     * 让每张在线壁纸的副标题至少是一句能看懂的中文，而不是一串英文用户名。
     */
    private static String onlineNote(String source) {
        if (source == null || source.length() == 0) return "锤子官方壁纸接口汇总";
        if ("Smartisan".equals(source)) return "Smartisan OS 官方壁纸";
        if ("纹理与材质壁纸".equals(source)) return "Smartisan OS 纹理与材质系列";
        if ("壁纸摄影大赛精选".equals(source)) return "锤子壁纸摄影大赛获奖作品";
        if ("Unsplash".equals(source)) return "Unsplash 免费图库摄影作品";
        if ("Pexels".equals(source)) return "Pexels 免费图库摄影作品";
        if ("Fancycrave".equals(source)) return "Fancycrave 生活文艺图集";
        if ("Magdeleine".equals(source)) return "Magdeleine 文艺图集";
        if ("Snapwiresnaps".equals(source)) return "Snapwiresnaps 纪实摄影";
        if ("Memento".equals(source)) return "Memento 珍藏图集";
        return source;
    }

    private void selectOnlineCat(String source) {
        if (online) onlinePos.put(bucketKey(onlineCat), grid.getFirstVisiblePosition());
        onlineCat = source;
        updateOnlineTabs();
        scrollSelectedIntoView();
        items.clear();
        List<Wm> cached = onlineCache.get(bucketKey(source));
        if (cached != null) items.addAll(cached);
        adapter.notifyDataSetChanged();
        Integer pos = onlinePos.get(bucketKey(source));
        grid.setSelection(pos != null ? pos : 0);
        if (cached == null || cached.isEmpty()) {
            setHint("正在加载「" + onlineLabel(source) + "」…");
            loadOnlinePage();
        } else {
            updateOnlineHint(cached.size());
        }
    }

    /** 在线状态的提示：只有在线时才显示这一行 */
    private void setHint(String text) {
        if (emptyIcon != null) emptyIcon.setVisibility(View.GONE);
        hint.setText(text);
        hint.setTextColor(getResources().getColor(R.color.ink_3));
        hint.setVisibility(View.VISIBLE);
    }

    /** 空结果：一行文案配一个简笔图标，别只留一句灰字 */
    private void setEmptyHint(String text) {
        if (emptyIcon != null) emptyIcon.setVisibility(View.VISIBLE);
        hint.setText(text);
        hint.setTextColor(getResources().getColor(R.color.ink_3));
        hint.setVisibility(View.VISIBLE);
    }

    /** 失败时的入口：文字转砖橙，明确告诉用户这一行能点 */
    private void setRetryHint(String text) {
        hint.setText(text);
        hint.setTextColor(getResources().getColor(R.color.brick));
        hint.setVisibility(View.VISIBLE);
    }

    private void updateOnlineHint(int n) {
        String label = onlineCat == null ? "全部图源" : onlineLabel(onlineCat);
        if (n == 0) {
            // 接口通了但一张都没有：说清楚是空的，别写成「已加载 0 张，下滑继续加载」
            setEmptyHint(label + " · 这里暂时没有可用的图，换个图源看看");
            return;
        }
        setHint(label + " · 已加载 " + n + " 张，下滑继续加载");
    }

    private void switchMode(boolean toOnline) {
        online = toOnline;
        // 文字颜色跟着滑块一起渐变，不瞬间切换
        Fx.color(tabLocal, tabLocal.getCurrentTextColor(),
                getResources().getColor(toOnline ? R.color.ink_2 : R.color.ink), 200);
        Fx.color(tabOnline, tabOnline.getCurrentTextColor(),
                getResources().getColor(toOnline ? R.color.ink : R.color.ink_2), 200);
        Ui.bold(tabLocal, !toOnline);
        Ui.bold(tabOnline, toOnline);
        wmChips.setVisibility(toOnline ? View.GONE : View.VISIBLE);
        onlineTabs.setVisibility(toOnline ? View.VISIBLE : View.GONE);
        moveSegPill(toOnline);
        items.clear();
        if (toOnline) {
            List<Wm> cached = onlineCache.get(bucketKey(onlineCat));
            if (cached != null) items.addAll(cached);
            adapter.notifyDataSetChanged();
            Integer pos = onlinePos.get(bucketKey(onlineCat));
            grid.setSelection(pos != null ? pos : 0);
            if (cached == null || cached.isEmpty()) {
                setHint("正在加载在线壁纸…");
                loadOnlinePage();
            } else {
                updateOnlineHint(cached.size());
            }
        } else {
            rebuildLocal();
        }
    }

    /** 给屏幕上可见、还没有图的几格发起加载 */
    private void loadVisible() {
        int first = grid.getFirstVisiblePosition();
        for (int i = 0; i < grid.getChildCount(); i++) {
            int pos = first + i;
            if (pos < 0 || pos >= items.size()) continue;
            Wm w = items.get(pos);
            if (w.bmp == null && !w.loading) request(w);
        }
    }

    private void loadLocal() {
        // 分类标签：文件名 \t 类别
        Map<String, Integer> cats = new HashMap<String, Integer>();
        BufferedReader cr = null;
        try {
            cr = new BufferedReader(new InputStreamReader(
                    getAssets().open("wallpapers/groups.txt"), "UTF-8"));
            String line;
            while ((line = cr.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 2) continue;
                try { cats.put(p[0], Integer.parseInt(p[1].trim())); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {
        } finally {
            if (cr != null) try { cr.close(); } catch (Exception ignored) {}
        }

        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    getAssets().open("wallpapers/index.txt"), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 1) continue;
                Wm w = new Wm();
                w.key = p[0];
                w.title = p.length > 2 ? p[2] : p[0];
                w.meta = p.length > 1 ? p[1] : "";
                Integer c = cats.get(w.key);
                w.cat = c == null ? CAT_ART : c;
                localList.add(w);
            }
            r.close();
            List<String> keys = new ArrayList<String>();
            for (Wm w : localList) keys.add(w.key);
            Thumbs.loadTiny(getAssets(), keys);
        } catch (Exception ignored) { }
    }

    /** 按当前图源翻一页；每个图源各有一条独立游标 */
    private void loadOnlinePage() {
        final String source = onlineCat;
        final String bucket = bucketKey(source);
        if (Boolean.TRUE.equals(loadingBucket.get(bucket))) return;
        if (finishedBucket.contains(bucket)) return;
        loadingBucket.put(bucket, Boolean.TRUE);

        final String cursor = onlineCursor.containsKey(bucket) ? onlineCursor.get(bucket) : "0";

        pool.execute(new Runnable() {
            @Override
            public void run() {
                List<Wm> got = null;
                String nextId = cursor;
                try {
                    String api = API + cursor;
                    if (source != null && source.length() > 0) {
                        api += "&source=" + java.net.URLEncoder.encode(source, "UTF-8");
                    }
                    HttpURLConnection c = (HttpURLConnection) new URL(api).openConnection();
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(15000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "okhttp/3.12.0");
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    InputStream in = c.getInputStream();
                    BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String l;
                    while ((l = r.readLine()) != null) sb.append(l);
                    r.close();
                    JSONObject o = new JSONObject(sb.toString());
                    JSONArray arr = o.optJSONArray("data");
                    got = new ArrayList<Wm>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject it = arr.getJSONObject(i);
                            String url = it.optString("url");
                            if (url.isEmpty()) continue;
                            url = url.replace("http://", "https://");
                            Wm w = new Wm();
                            w.url = url;
                            w.key = url.substring(url.lastIndexOf('/') + 1);
                            String src = it.optString("source");
                            String author = it.optString("author").trim();
                            String apiTitle = it.optString("title").trim();
                            if (apiTitle.isEmpty()) apiTitle = it.optString("sub_title").trim();
                            String label = src.isEmpty() ? "在线壁纸" : onlineLabel(src);
                            String when = fmtDate(it.optString("created_time"));

                            // 接口现在 title / sub_title 恒为空，只有图源（整页同值）和作者（逐张不同），
                            // 所以：官方一旦补了中文标题就用它；没有就用「中文图源 · 作者」，作者也没有就只留图源
                            if (!apiTitle.isEmpty()) {
                                w.title = apiTitle;
                            } else if (!author.isEmpty()) {
                                w.title = label + " · " + author;
                            } else {
                                w.title = label;
                            }

                            // 预览页副标题：中文出处 + 摄影者 + 尺寸 + 发布时间
                            StringBuilder meta = new StringBuilder(onlineNote(src));
                            if (!author.isEmpty()) meta.append(" · 摄影 ").append(author);
                            String pw = it.optString("width").trim();
                            String ph = it.optString("height").trim();
                            if (!pw.isEmpty() && !ph.isEmpty()) meta.append(" · ").append(pw).append(" × ").append(ph);
                            if (!when.isEmpty()) meta.append(" · ").append(when);
                            w.meta = meta.toString();
                            got.add(w);
                            nextId = it.optString("id", nextId);
                        }
                    }
                } catch (Exception e) {
                    got = null;
                }
                final List<Wm> result = got;
                final String nextId2 = nextId;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        loadingBucket.remove(bucket);
                        if (result == null) {
                            if (online && bucket.equals(bucketKey(onlineCat))) {
                                setRetryHint("连不上壁纸服务器，点这里重试");
                            }
                            return;
                        }
                        onlineCursor.put(bucket, nextId2);
                        if (result.isEmpty()) finishedBucket.add(bucket);
                        List<Wm> list = onlineCache.get(bucket);
                        if (list == null) {
                            list = new ArrayList<Wm>();
                            onlineCache.put(bucket, list);
                        }
                        list.addAll(result);
                        if (online && bucket.equals(bucketKey(onlineCat))) {
                            items.clear();
                            items.addAll(list);
                            adapter.notifyDataSetChanged();
                            updateOnlineHint(list.size());
                        }
                    }
                });
            }
        });
    }

    private class WallAdapter extends BaseAdapter {
        private final LayoutInflater inf = LayoutInflater.from(WallpaperActivity.this);

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) v = inf.inflate(R.layout.item_wallpaper, parent, false);
            final Wm w = items.get(pos);
            // 缩略图按壁纸原比例（竖图）定高度，整张图都能看到，不裁切
            View frame = v.findViewById(R.id.wmFrame);
            int cw = grid.getColumnWidth();
            int h = 0;
            if (cw > 0) {
                h = cw * 1948 / 1080;
                ViewGroup.LayoutParams lp = frame.getLayoutParams();
                if (lp.height != h) {
                    lp.height = h;
                    frame.setLayoutParams(lp);
                }
            }
            ImageView iv = (ImageView) v.findViewById(R.id.wmThumb);
            TextView tv = (TextView) v.findViewById(R.id.wmName);
            iv.animate().cancel();
            iv.setAlpha(1f);
            iv.setTag(w);
            if (w.bmp == null) {
                // 这个 Activity 是新建的，先看看之前解码过的还在不在内存里
                Bitmap cached = Thumbs.cached(cacheKey(w));
                if (cached != null) w.bmp = cached;
            }
            if (w.bmp != null) {
                iv.setImageBitmap(w.bmp);
            } else if (flinging) {
                // 甩动中不解码，只放占位
                iv.setImageDrawable(placeholderFor(w, cw, h));
            } else {
                iv.setImageDrawable(placeholderFor(w, cw, h));
                request(w);
            }
            tv.setText(w.title);
            v.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Intent i = WallpaperPreviewActivity.intent(WallpaperActivity.this, items, pos);
                    // 记下点中的这张书封在屏幕上的位置，预览页从这里放大出来、回去时缩回这里
                    WallpaperPreviewActivity.fromRect(i, view.findViewById(R.id.wmFrame));
                    startActivity(i);
                }
            });
            return v;
        }
    }

    private String cacheKey(Wm w) {
        return w.url == null ? "wallpapers/" + w.key : w.url;
    }

    /** 还没加载出清晰图时先放的东西：本地壁纸用它自己的 12×22 微型图放大，在线的只能是灰底 */
    private android.graphics.drawable.Drawable placeholderFor(Wm w, int colW, int h) {
        int pad = dp(4) * 2;
        Bitmap ph = w.url == null ? Thumbs.placeholder(w.key, colW - pad, h - pad) : null;
        if (ph == null) {
            iv_placeholder.setColor(getResources().getColor(R.color.paper_deep));
            return iv_placeholder;
        }
        return new android.graphics.drawable.BitmapDrawable(getResources(), ph);
    }

    private final android.graphics.drawable.ColorDrawable iv_placeholder =
            new android.graphics.drawable.ColorDrawable(0xFFD8DCE4);

    private void request(final Wm w) {
        if (w.loading || w.failed || flinging) return;
        w.loading = true;
        final String key = cacheKey(w);
        Thumbs.POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    if (w.url == null) {
                        bmp = Thumbs.decode(Thumbs.readAll(getAssets().open("wallpapers/" + w.key)), thumbPx);
                    } else {
                        String thumbUrl = w.url + "?x-oss-process=image/resize,w_320";
                        File f = new File(cacheDir, w.key + ".s");
                        if (!f.exists() || f.length() < 1024) {
                            download(thumbUrl, f);
                            WmCache.trim(WallpaperActivity.this);
                        }
                        bmp = Thumbs.decode(Thumbs.readAll(new java.io.FileInputStream(f)), thumbPx);
                    }
                } catch (Exception e) {
                    w.failed = true;
                }
                w.bmp = bmp;
                w.loading = false;
                if (bmp != null) Thumbs.keep(key, bmp);
                final Bitmap b = bmp;
                if (b != null) {
                    ui.post(new Runnable() {
                        @Override public void run() { bindLoaded(w, b); }
                    });
                }
            }
        });
    }

    /**
     * 一张缩略图加载好后，只把它填到屏幕上对应的那几格，并从模糊占位图过渡到清晰图。
     * 不刷新整个列表，否则滑动时所有图会被反复重排，看起来一闪一闪。
     */
    private void bindLoaded(Wm w, Bitmap b) {
        int first = grid.getFirstVisiblePosition();
        for (int i = 0; i < grid.getChildCount(); i++) {
            View v = grid.getChildAt(i);
            int pos = first + i;
            if (v == null || pos < 0 || pos >= items.size() || items.get(pos) != w) continue;
            ImageView iv = (ImageView) v.findViewById(R.id.wmThumb);
            if (iv == null || iv.getTag() != w) continue;
            iv.animate().cancel();
            iv.setAlpha(1f);
            android.graphics.drawable.BitmapDrawable nd =
                    new android.graphics.drawable.BitmapDrawable(getResources(), b);
            android.graphics.drawable.Drawable old = iv.getDrawable();
            if (old != null) {
                // 旧的模糊图留在下面，清晰图在上面淡入：由糊变清，中间不会出现灰底
                android.graphics.drawable.TransitionDrawable td =
                        new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{old, nd});
                td.setCrossFadeEnabled(false);
                iv.setImageDrawable(td);
                td.startTransition(Ui.FADE_MS);
            } else {
                iv.setAlpha(0f);
                iv.setImageDrawable(nd);
                iv.animate().alpha(1f).setDuration(Ui.FADE_MS).setInterpolator(Fx.EASE).start();
            }
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    private Bitmap decodeBytes(byte[] data, int target) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / sample > target * 2) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    }

    static void download(String url, File out) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "okhttp/3.12.0");
        InputStream in = c.getInputStream();
        FileOutputStream fos = new FileOutputStream(out);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        fos.close();
        in.close();
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (rectProvider == WallpaperPreviewActivity.source) WallpaperPreviewActivity.source = null;
        super.onDestroy();
        if (pool != null) pool.shutdownNow();
        ui.removeCallbacksAndMessages(null);
    }
}
