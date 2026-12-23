package com.smartisan.icont;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 首页：照一卒听库「榜单」的版式，把全部「足迹」壁纸排成一列。
 * 封面在左、标题与日期在右，橙色一行写清这张离今天多久；点某一行看这一条的详情与全屏。
 * 图标包本体是安装包里的静态资源（appfilter + drawable），由桌面启动器读取，App 里不提供点选换图标；
 * 启用方法放在「我的」页。
 */
public class MainActivity extends Activity implements View.OnClickListener {

    private static final String INDEX = "wallpapers/index.txt";
    /** 分类项：0 最近（前后 45 天）/ 1 今日 / 2 全部 */
    private static final String[] TABS = {"最近", "今日", "全部"};

    /** {文件名, 日期, 标题, 离今天多少天} */
    private final List<String[]> all = new ArrayList<String[]>();
    private final List<String[]> shown = new ArrayList<String[]>();

    private ListView list;
    private FpAdapter adapter;
    private LinearLayout tabRow;
    private View searchBox;
    private EditText etSearch;
    private TextView ivClear;
    private TextView empty;

    private int tab = 0;
    private String query = "";
    private int month = 1;
    private int day = 1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (App.showReport(this)) return;
        App.mark(this, "打开");

        setContentView(R.layout.activity_main);

        Ui.bars(this);
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 0);

        Calendar now = Calendar.getInstance();
        month = now.get(Calendar.MONTH) + 1;
        day = now.get(Calendar.DAY_OF_MONTH);

        list = (ListView) findViewById(R.id.homeList);
        empty = (TextView) findViewById(R.id.homeEmpty);
        tabRow = (LinearLayout) findViewById(R.id.homeTabRow);
        searchBox = findViewById(R.id.homeSearchBox);
        etSearch = (EditText) findViewById(R.id.etHomeSearch);
        ivClear = (TextView) findViewById(R.id.ivHomeClear);

        loadIndex();
        adapter = new FpAdapter();
        list.addHeaderView(buildHead(), null, false);
        list.setAdapter(adapter);
        Fx.listPress(list);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                int i = pos - list.getHeaderViewsCount();
                if (i < 0 || i >= shown.size()) return;
                openDetail(shown.get(i));
            }
        });

        findViewById(R.id.btnShuffle).setOnClickListener(this);
        findViewById(R.id.btnHomeSearch).setOnClickListener(this);
        ivClear.setOnClickListener(this);
        PressFx.attach(findViewById(R.id.btnShuffle));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                ivClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                applyFilter();
            }
        });

        buildTabs();
        applyFilter();

        // 列表整体淡入，别让首帧跳一下
        list.setAlpha(0f);
        list.animate().alpha(1f).setDuration(Ui.FADE_MS).setInterpolator(Fx.EASE).start();

        App.mark(this, "首页已显示");
        // 进 App 后安静查一次更新：有新版才弹卡，查不到什么都不做
        findViewById(R.id.root).postDelayed(new Runnable() {
            @Override public void run() { UpdateGate.maybe(MainActivity.this); }
        }, 900);
    }

    /** 读壁纸索引，只留日期能解析的；顺带算好离今天多少天 */
    private void loadIndex() {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(getAssets().open(INDEX), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 2) continue;
                String key = p[0].trim();
                String date = p[1].trim();
                String title = p.length > 2 ? p[2].trim() : key;
                if (key.isEmpty() || title.isEmpty()) continue;
                int age = TodayFootprint.age(date, month, day);
                if (age < 0) continue;
                all.add(new String[]{key, date, title, String.valueOf(age)});
            }
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
        // 离今天最近的排最前，日期一样的按标题
        Collections.sort(all, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                int x = Integer.parseInt(a[3]);
                int y = Integer.parseInt(b[3]);
                if (x != y) return x < y ? -1 : 1;
                return a[2].compareTo(b[2]);
            }
        });
    }

    /** 列表头：两段细线夹一行「今天 · 12 月 23 日」 */
    private View buildHead() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        row.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 6));

        row.addView(lineView(), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView tv = new TextView(this);
        tv.setText("今天 · " + month + " 月 " + day + " 日");
        tv.setTextSize(12);
        tv.setTextColor(getResources().getColor(R.color.ink_3));
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 10);
        lp.rightMargin = Ui.dp(this, 10);
        row.addView(tv, lp);

        row.addView(lineView(), new LinearLayout.LayoutParams(0, 1, 1f));
        return row;
    }

    private View lineView() {
        View v = new View(this);
        v.setBackgroundColor(getResources().getColor(R.color.line));
        return v;
    }

    private void buildTabs() {
        tabRow.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView tv = Ui.chip(this, TABS[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32));
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (tab == idx) return;
                    tab = idx;
                    for (int k = 0; k < tabRow.getChildCount(); k++) {
                        Ui.chipStyle((TextView) tabRow.getChildAt(k), k == tab);
                    }
                    applyFilter();
                }
            });
            tabRow.addView(tv, lp);
        }
        for (int k = 0; k < tabRow.getChildCount(); k++) {
            Ui.chipStyle((TextView) tabRow.getChildAt(k), k == tab);
        }
    }

    private void applyFilter() {
        shown.clear();
        for (String[] row : all) {
            int age = Integer.parseInt(row[3]);
            int ahead = TodayFootprint.ahead(row[1], month, day);
            if (tab == 1 && age != 0) continue;
            if (tab == 0 && age > 45 && (ahead <= 0 || ahead > 45)) continue;
            if (!query.isEmpty() && !row[2].contains(query) && !row[1].contains(query)) continue;
            shown.add(row);
        }
        adapter.notifyDataSetChanged();
        boolean none = shown.isEmpty();
        empty.setText(query.isEmpty() ? R.string.fp_list_empty : R.string.fp_list_none);
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        list.setVisibility(none ? View.GONE : View.VISIBLE);
    }

    /** 封面 + 标题 / 日期 / 橙色相对时间 */
    private final class FpAdapter extends BaseAdapter {

        @Override public int getCount() { return shown.size(); }

        @Override public Object getItem(int p) { return shown.get(p); }

        @Override public long getItemId(int p) { return p; }

        @Override public View getView(int p, View convert, ViewGroup parent) {
            View v = convert;
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_footprint, parent, false);
            String[] row = shown.get(p);
            String key = row[0];

            TextView title = (TextView) v.findViewById(R.id.itemTitle);
            TextView date = (TextView) v.findViewById(R.id.itemDate);
            TextView note = (TextView) v.findViewById(R.id.itemNote);
            ImageView cover = (ImageView) v.findViewById(R.id.itemCover);

            title.setText(row[2]);
            date.setText(prettyDate(row[1]));
            note.setText(note(row));

            final int w = Ui.dp(MainActivity.this, 58);   // px，缩略图解码目标
            final int h = Ui.dp(MainActivity.this, 94);
            Bitmap cached = Thumbs.cached("fp_" + key);
            if (cached != null) {
                cover.setImageBitmap(cached);
            } else {
                Bitmap ph = Thumbs.placeholder(key, w, h);
                if (ph != null) cover.setImageBitmap(ph);
                else cover.setImageDrawable(null);
                loadCover(cover, key, w);
            }
            return v;
        }
    }

    /** 缩略图异步解码：一张 64×100dp 的封面只按需要的大小采样，不整张读原图 */
    private void loadCover(final ImageView iv, final String key, final int w) {
        iv.setTag(key);
        Thumbs.POOL.execute(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try {
                    bmp = Thumbs.decode(Thumbs.readAll(
                            getAssets().open("wallpapers/" + key)), w);
                } catch (Exception ignored) {
                }
                if (bmp == null) return;
                Thumbs.keep("fp_" + key, bmp);
                final Bitmap fb = bmp;
                iv.post(new Runnable() {
                    @Override public void run() {
                        if (!key.equals(iv.getTag()) || isFinishing()) return;
                        iv.setImageBitmap(fb);
                    }
                });
            }
        });
    }

    /** 橙色那行：今天就是「N 年前的今天」，往后的写还有几天 */
    private String note(String[] row) {
        int age = Integer.parseInt(row[3]);
        int year = TodayFootprint.year(row[1]);
        int gap = Calendar.getInstance().get(Calendar.YEAR) - year;
        if (age == 0) {
            return year > 0 ? Math.max(0, gap) + " 年前的今天" : "历史上的今天";
        }
        int ahead = TodayFootprint.ahead(row[1], month, day);
        if (ahead > 0) return "还有 " + ahead + " 天";
        return age + " 天前";
    }

    /** 1989-12-17 → 1989 年 12 月 17 日 */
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

    private static int catOf(String key) {
        return key.startsWith("apple_") ? 4 : (key.startsWith("scene_") ? 5 : -1);
    }

    private void openDetail(String[] row) {
        Intent i = new Intent(this, FootprintActivity.class);
        i.putExtra("key", row[0]);
        i.putExtra("date", row[1]);
        i.putExtra("title", row[2]);
        i.putExtra("sub", note(row));
        i.putExtra("cat", catOf(row[0]));
        startActivity(i);
    }

    /** 随机一张：直接进预览，不追位置，落在中间浮现 */
    private void openShuffle() {
        if (all.isEmpty()) return;
        Random rnd = new Random();
        String[] r = all.get(rnd.nextInt(all.size()));
        WallpaperPreviewActivity.source = null;
        Intent i = new Intent(this, WallpaperPreviewActivity.class);
        i.putExtra("url", "");
        i.putExtra("asset", "wallpapers/" + r[0]);
        i.putExtra("title", r[2]);
        i.putExtra("meta", note(r));
        i.putExtra("cat", catOf(r[0]));
        startActivity(i);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btnShuffle) {
            openShuffle();
        } else if (id == R.id.btnHomeSearch) {
            boolean open = searchBox.getVisibility() != View.VISIBLE;
            searchBox.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open) {
                etSearch.requestFocus();
            } else {
                etSearch.setText("");
                hideKeyboard();
            }
        } else if (id == R.id.ivHomeClear) {
            etSearch.setText("");
        }
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
            etSearch.clearFocus();
        } catch (Exception ignored) {
        }
    }
}
