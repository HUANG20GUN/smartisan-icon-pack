package com.smartisan.icont;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 图标页：把 assets 里的三份映射合并成一份图标清单，按应用名 / 包名搜索，点开看大图。
 * 这一页只做搜索和预览，不提供一键应用、不跳启动器设置。
 */
public class IconActivity extends Activity {

    /** 网格里每格解码到的最大边长；源图 192px，144 刚好够 48dp 在 3x 屏上清晰 */
    private static final int GRID_PX = 144;
    /** 预览大图用满源图，128dp 在 3x 屏上约 384px，靠缩放显示 */
    private static final int PREVIEW_PX = 216;   // 详情卡 72dp（按 3x 取整）

    private static final class Item {
        String draw;    // drawable 名，如 icon_qq
        int resId;      // 预先查好的资源 id，getView 里不再查
        String name;    // 完整名：aliases 应用名 > generic 中文名 > 包名 > 资源名，大图详情用
        String label;   // 格子标签：name 收拾过的短版本，包名只留一段
        String pkg;     // 第一个包名，可能为空
        String search;  // 该图标下全部应用名 + 全部包名，小写，供搜索匹配
    }

    /** 包名里这些段落基本不携带识别信息，取名字时跳过 */
    private static final Set<String> GENERIC = new HashSet<String>(java.util.Arrays.asList(
            "app", "apps", "android", "mobile", "phone", "client", "main", "release", "pro", "free",
            "com", "cn", "net", "org", "air", "io", "cc", "apk", "lite", "plus", "hd"));

    /**
     * 格子标签的美化：有中文/英文名的原样；只有包名的取最后一段有意义的，
     * 像 air.tv.douyu.android 显示 douyu、ai.zuoye.app 显示 zuoye；资源名去掉 icon_ 前缀。
     */
    private static String pretty(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("icon_")) {
            return s.substring(5).replace('_', ' ');
        }
        if (s.indexOf('.') < 0) return s;
        String[] p = s.split("\\.");
        int i = p.length - 1;
        while (i > 0 && (p[i].length() == 0 || GENERIC.contains(p[i].toLowerCase()))) i--;
        return p[i];
    }

    private GridView grid;
    private EditText search;
    private TextView clear;
    private View empty;
    private TextView count;

    private final List<Item> all = new ArrayList<Item>();
    private final List<Item> show = new ArrayList<Item>();

    private final Handler main = new Handler(Looper.getMainLooper());
    private IconAdapter adapter;

    /** 图标位图缓存，按 1/8 堆内存算；键带尺寸后缀，网格和预览不会互相顶掉 */
    private final LruCache<String, Bitmap> cache =
            new LruCache<String, Bitmap>(Math.max(8, (int) (Runtime.getRuntime().maxMemory() / 1024 / 8))) {
                @Override protected int sizeOf(String key, Bitmap b) {
                    return b == null ? 1 : Math.max(1, b.getByteCount() / 1024);
                }
            };

    /** 预解码单独一条线程，永远排在可见项后面，滑动时不会把 3 线程池堵死 */
    private final ExecutorService prePool = Executors.newSingleThreadExecutor();
    private int preAt = -1;

    private int seq;
    private boolean ready;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_icon);
        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 3);

        grid = (GridView) findViewById(R.id.gvIcons);
        search = (EditText) findViewById(R.id.etIconSearch);
        // 空状态是「图标 + 文案」的容器，不是 TextView（v2.11.1 在这里强转炸过）
        empty = findViewById(R.id.tvIconEmpty);
        count = (TextView) findViewById(R.id.tvIconCount);
        findViewById(R.id.btnIconBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }   // 从「我的」进来，关掉就回去
        });

        clear = (TextView) findViewById(R.id.ivIconClear);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                search.setText("");
                hideKeyboard();
            }
        });

        // 一滑动就收键盘，别让输入法挡着半个屏幕看图标
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) {
                if (state != SCROLL_STATE_IDLE) hideKeyboard();
            }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) { }
        });

        adapter = new IconAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> p, View v, int position, long id) {
                hideKeyboard();
                if (position >= 0 && position < show.size()) preview(show.get(position));
            }
        });

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                // 清空按钮跟着输入框走：清单还在后台读的时候 filter 会提前返回，
                // 光靠 filter 里那行会把 ✕ 一直藏着，输入了字也清不掉
                clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        load();
    }

    // ---------------- 数据：三份映射取并集 ----------------

    private void load() {
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                Map<String, String> alias = new HashMap<String, String>();          // drawable -> 应用名
                Map<String, String> generic = new HashMap<String, String>();        // drawable -> 中文名
                Map<String, String> firstPkg = new HashMap<String, String>();       // drawable -> 第一个包名
                Map<String, Set<String>> names = new HashMap<String, Set<String>>(); // drawable -> 全部名称
                Map<String, Set<String>> pkgs = new HashMap<String, Set<String>>();  // drawable -> 全部包名

                // aliases.txt：应用名 <Tab> icon_xxx（同一图标可能有多条别名）
                read("aliases.txt", new Line() {
                    @Override public void on(String[] f) {
                        if (f.length < 2) return;
                        String draw = f[1].trim();
                        String name = f[0].trim();
                        if (draw.length() == 0 || name.length() == 0) return;
                        if (!alias.containsKey(draw)) alias.put(draw, name);
                        set(names, draw).add(name);
                    }
                });

                // generic.txt：icon_xxx <Tab> system <Tab> 中文名
                read("generic.txt", new Line() {
                    @Override public void on(String[] f) {
                        if (f.length < 3) return;
                        String draw = f[0].trim();
                        String name = f[2].trim();
                        if (draw.length() == 0 || name.length() == 0) return;
                        if (!generic.containsKey(draw)) generic.put(draw, name);
                        set(names, draw).add(name);
                    }
                });

                // iconmap.txt：包名 <Tab> icon_xxx（同一图标会被很多包名共用）
                read("iconmap.txt", new Line() {
                    @Override public void on(String[] f) {
                        if (f.length < 2) return;
                        String pkg = f[0].trim();
                        String draw = f[1].trim();
                        if (pkg.length() == 0 || draw.length() == 0) return;
                        if (!firstPkg.containsKey(draw)) firstPkg.put(draw, pkg);
                        set(pkgs, draw).add(pkg);
                    }
                });

                // 清单本身决定展示范围：R.drawable 里所有 icon_* 都在，
                // 三份 txt 只负责往上补名字和包名，没被映射到的图标也会以资源名出现
                List<Item> list = new ArrayList<Item>(2200);
                for (java.lang.reflect.Field f : R.drawable.class.getFields()) {
                    String draw = f.getName();
                    if (!draw.startsWith("icon_")) continue;
                    int rid;
                    try {
                        rid = f.getInt(null);
                    } catch (Exception e) {
                        continue;
                    }
                    if (rid == 0) continue;   // 查不到资源就不建条目，列表里不会出现空格子

                    Item it = new Item();
                    it.draw = draw;
                    it.resId = rid;
                    it.pkg = firstPkg.get(draw);
                    if (alias.containsKey(draw)) {
                        it.name = alias.get(draw);
                    } else if (generic.containsKey(draw)) {
                        it.name = generic.get(draw);
                    } else if (it.pkg != null) {
                        it.name = it.pkg;
                    } else {
                        it.name = draw;
                    }

                    it.label = pretty(it.name);
                    // 映射里有 "1" 这种两三个字符的脏包名，退回资源名更好认
                    if (it.pkg != null && it.pkg.indexOf('.') < 0 && it.pkg.length() <= 2) {
                        it.label = pretty(it.draw);
                    }

                    StringBuilder sb = new StringBuilder(draw).append('\n');
                    Set<String> ns = names.get(draw);
                    if (ns != null) for (String n : ns) sb.append(n).append('\n');
                    Set<String> ps = pkgs.get(draw);
                    if (ps != null) for (String p : ps) sb.append(p).append('\n');
                    it.search = sb.toString().toLowerCase();

                    list.add(it);
                }

                Collections.sort(list, new Comparator<Item>() {
                    @Override public int compare(Item a, Item b) {
                        return a.name.compareToIgnoreCase(b.name);
                    }
                });

                final List<Item> done = list;
                main.post(new Runnable() {
                    @Override public void run() {
                        all.clear();
                        all.addAll(done);
                        ready = true;
                        count.setText(getString(R.string.icon_total, all.size()));
                        filter(search.getText().toString());
                    }
                });
            }
        });
    }

    private static Set<String> set(Map<String, Set<String>> m, String k) {
        Set<String> s = m.get(k);
        if (s == null) {
            s = new HashSet<String>();
            m.put(k, s);
        }
        return s;
    }

    private interface Line {
        void on(String[] f);
    }

    private void read(String asset, Line line) {
        InputStream in = null;
        try {
            in = getAssets().open(asset);
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String s;
            while ((s = br.readLine()) != null) {
                if (s.length() == 0) continue;
                line.on(s.split("\t"));
            }
            br.close();
        } catch (Exception ignored) {
            // 某个清单缺失时只影响那一部分，不打断整页
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }

    // ---------------- 搜索：后台过滤，旧结果不许盖新结果 ----------------

    private void filter(final String keyword) {
        if (!ready) return;   // 数据还没装好，先把输入攒着，装好后统一过滤一次
        final int my = ++seq;
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                String kw = keyword.trim().toLowerCase();
                final List<Item> out = new ArrayList<Item>();
                for (Item it : all) {
                    if (kw.length() == 0 || it.search.contains(kw)) out.add(it);
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        if (my != seq) return;   // 已经又输入了新内容，这次结果作废
                        show.clear();
                        show.addAll(out);
                        preAt = -1;   // 结果集变了，预解码的位置作废
                        adapter.notifyDataSetChanged();
                        boolean none = show.isEmpty();
                        empty.setVisibility(none ? View.VISIBLE : View.GONE);
                        grid.setVisibility(none ? View.GONE : View.VISIBLE);
                        clear.setVisibility(kw.length() == 0 ? View.GONE : View.VISIBLE);
                    }
                });
            }
        });
    }

    // ---------------- 解码：后台降采样，主线程淡入 ----------------

    private static Bitmap decode(Resources r, int rid, int target) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(r, rid, o);
        int size = Math.max(o.outWidth, o.outHeight);
        int sample = 1;
        while (size / (sample * 2) >= target) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap b;
        try {
            b = BitmapFactory.decodeResource(r, rid, o2);
        } catch (OutOfMemoryError e) {
            b = null;
        }
        return b;
    }

    /** 后台解码一张图，回到主线程时用 tag 校验，格子被复用就把结果丢掉 */
    private void load(final ImageView view, final int rid, final String key, final int target) {
        view.setTag(key);
        Bitmap hit = cache.get(key);
        if (hit != null) {
            view.setImageBitmap(hit);
            view.setAlpha(1f);
            return;
        }
        // 先撤掉旧图，露出的浅灰圆角底就是占位，不再是一片空白。
        // 这里必须把 alpha 拨回 1：上一次淡入可能播到一半就被复用，留着 0 会把占位底也一起透明掉
        view.animate().cancel();
        view.setAlpha(1f);
        view.setImageDrawable(null);
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                // 排队期间格子可能已经被滑走、换成别的图标，这时候再解码纯属浪费
                if (!key.equals(view.getTag())) return;
                final Bitmap b = decode(getResources(), rid, target);
                if (b != null) cache.put(key, b);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (b == null) return;
                        if (!key.equals(view.getTag())) return;
                        Ui.fadeIn(view, b);
                    }
                });
            }
        });
    }

    /** 顺手把接下来两屏的图标先解码进缓存，滑过去就不用等，少闪一次白 */
    private void prefetch(int position) {
        // 只认往前走：往回滑、原地刷新都不再重复提交
        if (position <= preAt) return;
        preAt = position;
        int cols = grid.getNumColumns();
        if (cols <= 0) cols = 4;
        // 在主线程取快照，后台只碰自己的副本，免得跟过滤线程抢 ArrayList
        final List<Item> snapshot = new ArrayList<Item>(
                show.subList(Math.max(0, position), Math.min(show.size(), position + cols * 2 + 1)));
        prePool.execute(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < snapshot.size(); i++) {
                    final Item it = snapshot.get(i);
                    final String key = it.draw + "@" + GRID_PX;
                    if (cache.get(key) != null) continue;
                    Bitmap b = decode(getResources(), it.resId, GRID_PX);
                    if (b != null) cache.put(key, b);
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        prePool.shutdownNow();
        super.onDestroy();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.clearFocus();
        } catch (Exception ignored) {
        }
    }

    // ---------------- 预览：白卡居中，点空白关闭 ----------------

    private void preview(final Item it) {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.setCanceledOnTouchOutside(false);

        final FrameLayout root = new FrameLayout(this);
        final ColorDrawable dim = new ColorDrawable(0x59000000);
        dim.setAlpha(0);
        root.setBackground(dim);

        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getResources().getColor(R.color.card));
        bg.setCornerRadius(Ui.dp(this, 12));
        card.setBackground(bg);
        card.setClickable(true);   // 卡片自己吃掉点击，只有点空白才关

        final ImageView pic = new ImageView(this);
        card.addView(pic, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));

        TextView name = new TextView(this);
        name.setText(it.name);
        name.setTextSize(16f);
        name.setTextColor(getResources().getColor(R.color.ink));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = Ui.dp(this, 14);
        card.addView(name, np);

        if (it.pkg != null) {
            TextView pkg = new TextView(this);
            pkg.setText(it.pkg);
            pkg.setTextSize(12f);
            pkg.setTextColor(getResources().getColor(R.color.ink_3));
            pkg.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.topMargin = Ui.dp(this, 6);
            card.addView(pkg, pp);
        }

        // 关闭：次按钮规格（白面 + 1px 描边，高 44dp，16sp 深灰字）
        TextView close = new TextView(this);
        close.setText(getString(R.string.close));
        close.setTextSize(16f);
        close.setTextColor(getResources().getColor(R.color.body));
        close.setGravity(Gravity.CENTER);
        close.setBackgroundResource(R.drawable.bg_btn_ghost);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44));
        clp.topMargin = Ui.dp(this, 16);
        card.addView(close, clp);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Ui.dismissCard(dlg, root, card); }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        lp.leftMargin = Ui.dp(this, 34);
        lp.rightMargin = Ui.dp(this, 34);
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

        load(pic, it.resId, it.draw + "@" + PREVIEW_PX, PREVIEW_PX);
    }

    // ---------------- 网格 ----------------

    private final class IconAdapter extends BaseAdapter {

        final LayoutInflater inflater = LayoutInflater.from(IconActivity.this);

        @Override public int getCount() { return show.size(); }
        @Override public Object getItem(int position) { return show.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            Holder h;
            if (convert == null) {
                convert = inflater.inflate(R.layout.item_icon_grid, parent, false);
                h = new Holder();
                h.pic = (ImageView) convert.findViewById(R.id.item_icon_img);
                h.text = (TextView) convert.findViewById(R.id.item_icon_text);
                convert.setTag(h);
            } else {
                h = (Holder) convert.getTag();
            }
            Item it = show.get(position);
            h.text.setText(it.label);
            load(h.pic, it.resId, it.draw + "@" + GRID_PX, GRID_PX);
            prefetch(position);
            return convert;
        }
    }

    private static final class Holder {
        ImageView pic;
        TextView text;
    }
}
