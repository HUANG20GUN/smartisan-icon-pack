package com.smartisan.icont;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 铃声库：内置 Smartisan OS 原厂音效（来自官方 OTA 包 system/media/audio），
 * 按 来电 / 通知 / 闹钟 分类，支持试听、一键设为系统铃声，也可导入自己的音频。
 *
 * 内置音效首次进入时从 assets 复制到私有目录，统一按本地文件播放与设置——
 * 直接读 assets 的 FileDescriptor 在 zip 压缩存储时会失败，这是上一版「没法播放」的原因。
 */
public class SoundActivity extends Activity {

    private static final int REQ_OPEN = 11;
    private static final int REQ_WRITE = 12;
    private static final String PREFS = "sound_meta";
    private static final String SEP = "\u0001";

    private static final int CAT_RING = 0;
    private static final int CAT_NOTICE = 1;
    private static final int CAT_ALARM = 2;
    private static final int CAT_OTHER = 3;

    private static final int FILTER_ALL = -1;

    private LinearLayout listBox;
    private TextView empty;
    private LinearLayout seg;
    private final TextView[] segTabs = new TextView[4];
    private final int[] segVals = {FILTER_ALL, CAT_RING, CAT_NOTICE, CAT_ALARM};

    private SharedPreferences meta;
    private File userDir;
    private File builtinDir;

    private MediaPlayer player;
    private String playingKey;
    private MediaPlayer fading;          // 正在淡出的上一首
    private ValueAnimator fadeAnim;
    private ObjectAnimator breath;       // 播放中那一行的播放键轻轻地一呼一吸

    // 切到别的页再回来时，沿用上次选的分类
    private static int keepFilter = FILTER_ALL;
    private int filter = keepFilter;
    private int pendingType = RingtoneManager.TYPE_RINGTONE;
    private Item pendingItem;

    private final List<Item> builtins = new ArrayList<Item>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sound);

        meta = getSharedPreferences(PREFS, MODE_PRIVATE);
        userDir = new File(getFilesDir(), "sounds");
        if (!userDir.exists()) userDir.mkdirs();
        builtinDir = new File(getFilesDir(), "builtin_sounds");
        if (!builtinDir.exists()) builtinDir.mkdirs();

        listBox = (LinearLayout) findViewById(R.id.soundList);
        empty = (TextView) findViewById(R.id.soundEmpty);
        seg = (LinearLayout) findViewById(R.id.soundSeg);

        findViewById(R.id.btnImport).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickAudio(); }
        });

        bindSeg();
        Ui.bars(this);
        PressFx.attach(findViewById(R.id.btnImport));
        Ui.applyFont(this, findViewById(R.id.root));
        Ui.tabs(this, 3);
        loadBuiltins();
        render();
    }

    private void bindSeg() {
        String[] names = {getString(R.string.seg_all), getString(R.string.seg_ring),
                getString(R.string.seg_notice), getString(R.string.seg_alarm)};
        seg.removeAllViews();
        for (int i = 0; i < names.length; i++) {
            final int val = segVals[i];
            TextView tv = Ui.chip(this, names[i]);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    filter = val;
                    applySegState();
                    render();
                }
            });
            segTabs[i] = tv;
            seg.addView(tv);
        }
        applySegState();
    }

    private void applySegState() {
        for (int i = 0; i < segTabs.length; i++) {
            Ui.chipStyle(segTabs[i], segVals[i] == filter);
        }
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------- 数据 ----------------

    private static class Item {
        String name;
        int cat;
        boolean builtin;
        String asset;
        File file;

        String key() { return builtin ? "asset:" + asset : "file:" + file.getAbsolutePath(); }
    }

    private void loadBuiltins() {
        builtins.clear();
        BufferedReader br = null;
        List<String[]> rows = new ArrayList<String[]>();
        try {
            br = new BufferedReader(new InputStreamReader(getAssets().open("sounds.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 3) continue;
                rows.add(p);
            }
        } catch (Exception e) {
            Log.w("SoundActivity", "内置音效清单读取失败", e);
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }

        for (String[] p : rows) {
            String asset = p[0].trim();
            File dst = new File(builtinDir, asset);
            if (!dst.exists() || dst.length() < 1024) {
                try {
                    InputStream is = getAssets().open("sounds/" + asset);
                    writeTo(is, dst);
                } catch (Exception e) {
                    Log.w("SoundActivity", "内置音效解包失败: " + asset, e);
                    continue;
                }
            }
            Item it = new Item();
            it.asset = asset;
            it.name = p[1].trim();
            it.cat = parseInt(p[2], CAT_OTHER);
            it.builtin = true;
            it.file = dst;
            builtins.add(it);
        }
    }

    private List<Item> users() {
        List<Item> out = new ArrayList<Item>();
        File[] fs = userDir.listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            String raw = meta.getString(f.getName(), null);
            Item it = new Item();
            it.file = f;
            if (raw != null && raw.contains(SEP)) {
                it.name = raw.substring(0, raw.indexOf(SEP));
                it.cat = parseInt(raw.substring(raw.indexOf(SEP) + SEP.length()), CAT_OTHER);
            } else {
                it.name = stripExt(f.getName());
                it.cat = CAT_OTHER;
            }
            it.builtin = false;
            out.add(it);
        }
        Collections.sort(out, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) { return a.name.compareToIgnoreCase(b.name); }
        });
        return out;
    }

    private static int parseInt(String s, int dflt) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return dflt; }
    }

    private static String stripExt(String n) {
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static String catName(int cat) {
        switch (cat) {
            case CAT_RING: return "来电";
            case CAT_NOTICE: return "通知";
            case CAT_ALARM: return "闹钟";
            default: return "我导入的";
        }
    }

    private String sectionTitle(int cat) {
        switch (cat) {
            case CAT_RING: return "来电铃声";
            case CAT_NOTICE: return "通知音";
            case CAT_ALARM: return "闹钟铃声";
            default: return "我导入的";
        }
    }

    // ---------------- 渲染 ----------------

    private void render() {
        listBox.removeAllViews();

        List<Item> all = new ArrayList<Item>();
        all.addAll(builtins);
        all.addAll(users());

        LayoutInflater inf = LayoutInflater.from(this);
        LinearLayout card = null;
        int lastCat = -99;
        int shown = 0;

        for (final Item it : all) {
            if (filter != FILTER_ALL && it.cat != filter) continue;

            // 「全部」时按类别分成一组一组的白卡；单选某一类时只有一张卡
            boolean newCard = card == null || (filter == FILTER_ALL && it.cat != lastCat);
            if (newCard) {
                lastCat = it.cat;
                if (filter == FILTER_ALL) {
                    TextView h = new TextView(this);
                    h.setText(sectionTitle(it.cat));
                    h.setTextColor(getResources().getColor(R.color.ink_3));
                    h.setTextSize(11f);
                    h.setPadding(dp(2), dp(6), dp(2), dp(8));
                    listBox.addView(h);
                }
                card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_card);
                // 首行和末行按下的浅灰高亮不能画出圆角
                card.setClipToOutline(true);
                card.setElevation(dp(1));
                listBox.addView(card);
            }
            if (card.getChildCount() > 0) {
                View divider = new View(this);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1);
                dlp.leftMargin = dp(20);
                divider.setBackgroundColor(getResources().getColor(R.color.line));
                card.addView(divider, dlp);
            }

            View row = inf.inflate(R.layout.item_sound, card, false);
            ((PressLinear) row).setHighlight(true);
            TextView name = (TextView) row.findViewById(R.id.soundName);
            TextView metaTv = (TextView) row.findViewById(R.id.soundMeta);
            ImageView play = (ImageView) row.findViewById(R.id.soundPlay);

            name.setText(it.name);
            metaTv.setText((it.builtin ? "锤子原厂 · " : "我导入的 · ") + catName(it.cat));

            boolean on = it.key().equals(playingKey);
            play.setImageResource(on ? R.drawable.ic_stop : R.drawable.ic_play);
            if (breath != null) { breath.cancel(); breath = null; }
            if (on) {
                // 播放键换成停止图标时轻轻弹一下，之后一直很轻地一呼一吸，表示「就是它在响」
                play.setScaleX(0.7f);
                play.setScaleY(0.7f);
                play.animate().scaleX(1f).scaleY(1f).setDuration(360).setInterpolator(Fx.SPRING).start();
                play.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!on || play.getWindowToken() == null || !it.key().equals(playingKey)) return;
                        breath = ObjectAnimator.ofPropertyValuesHolder(play,
                                PropertyValuesHolder.ofFloat("scaleX", 1f, 1.07f, 1f),
                                PropertyValuesHolder.ofFloat("scaleY", 1f, 1.07f, 1f));
                        breath.setDuration(1400);
                        breath.setInterpolator(Fx.EASE);
                        breath.setRepeatCount(ObjectAnimator.INFINITE);
                        breath.start();
                    }
                }, 380);
            }
            play.setBackgroundResource(on ? R.drawable.bg_play_on : R.drawable.bg_play_off);
            play.setColorFilter(getResources().getColor(on ? R.color.white : R.color.ink_2));
            name.setTextColor(getResources().getColor(on ? R.color.brick : R.color.ink));
            metaTv.setTextColor(getResources().getColor(R.color.ink_3));

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggle(it); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { showActions(it); return true; }
            });
            // 行内的「设为」：和长按走同一条路。按钮自己可点，事件被它吃掉，不会顺带触发整行的试听
            row.findViewById(R.id.soundSet).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showActions(it); }
            });
            card.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(58)));
            shown++;
        }

        if (shown > 0) {
            TextView tip = new TextView(this);
            tip.setText(R.string.sound_tip);
            tip.setTextColor(getResources().getColor(R.color.ink_3));
            tip.setTextSize(10f);
            tip.setLineSpacing(dp(3), 1f);
            tip.setPadding(dp(6), dp(14), dp(6), dp(4));
            listBox.addView(tip);
        }

        Ui.applyFont(this, listBox);
        empty.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
        findViewById(R.id.soundHint).setVisibility(shown == 0 ? View.GONE : View.VISIBLE);
        empty.setText(filter == FILTER_ALL
                ? getString(R.string.sound_empty)
                : "这一类还没有音频\n点右上角「＋」添加自己的");
    }

    // ---------------- 试听 ----------------

    private void toggle(Item it) {
        if (it.key().equals(playingKey)) {
            stopPlay();
            return;
        }
        // 上一首快速淡出，新的从无声淡入，两段声音不硬切
        fadeOutCurrent();
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(it.file.getAbsolutePath());
            mp.setVolume(0f, 0f);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer m) {
                    m.start();
                    fadeIn(m);
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { stopPlay(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer m, int what, int extra) {
                    stopPlay();
                    return true;
                }
            });
            // 读文件放到后台线程，准备好再响，不卡界面
            mp.prepareAsync();
            player = mp;
            playingKey = it.key();
        } catch (Exception e) {
            stopPlay();
            Ui.toast(this, "这个文件没法播放：" + e.getMessage());
        }
        render();
    }

    /** 新响起来的这首在 220ms 里从无声到正常音量 */
    private void fadeIn(final MediaPlayer m) {
        if (fadeAnim != null) fadeAnim.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(220);
        a.setInterpolator(Fx.EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                float v = (Float) an.getAnimatedValue();
                try { m.setVolume(v, v); } catch (Exception ignored) { }
            }
        });
        fadeAnim = a;
        a.start();
    }

    /** 正在放的那首在 160ms 里淡出到无声，然后释放 */
    private void fadeOutCurrent() {
        if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
        if (fading != null) { releaseQuietly(fading); fading = null; }
        final MediaPlayer old = player;
        player = null;
        playingKey = null;
        if (old == null) return;
        fading = old;
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0f);
        a.setDuration(160);
        a.setInterpolator(Fx.EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator an) {
                float v = (Float) an.getAnimatedValue();
                try { old.setVolume(v, v); } catch (Exception ignored) { }
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                releaseQuietly(old);
                if (fading == old) fading = null;
            }
        });
        fadeAnim = a;
        a.start();
    }

    private void stopPlay() {
        fadeOutCurrent();
        if (breath != null) { breath.cancel(); breath = null; }
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        keepFilter = filter;
        if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
        releaseQuietly(fading);
        fading = null;
        releaseQuietly(player);
        player = null;
        if (playingKey != null || breath != null) {
            playingKey = null;
            if (breath != null) { breath.cancel(); breath = null; }
            render();
        }
    }

    private static void releaseQuietly(MediaPlayer m) {
        if (m == null) return;
        try { m.stop(); } catch (Exception ignored) {}
        try { m.release(); } catch (Exception ignored) {}
    }

    // ---------------- 长按操作 ----------------

    private void showActions(final Item it) {
        String[] acts = it.builtin
                ? new String[]{"设为来电铃声", "设为通知音", "设为闹钟铃声"}
                : new String[]{"设为来电铃声", "设为通知音", "设为闹钟铃声", "删除"};
        Ui.menu(this, it.name, acts, -1, new Ui.OnPick() {
            @Override public void pick(int which) {
                if (which == 0) setAs(it, RingtoneManager.TYPE_RINGTONE);
                else if (which == 1) setAs(it, RingtoneManager.TYPE_NOTIFICATION);
                else if (which == 2) setAs(it, RingtoneManager.TYPE_ALARM);
                else remove(it);
            }
        });
    }

    private void remove(Item it) {
        stopPlay();
        if (it.file != null && it.file.delete()) {
            meta.edit().remove(it.file.getName()).apply();
            render();
            Ui.toast(this, "已删除");
        }
    }

    // ---------------- 设为系统铃声 ----------------

    private void setAs(Item it, int type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            pendingItem = it;
            pendingType = type;
            Ui.toast(this, "需要「修改系统设置」权限，授权后返回即可完成");
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:" + getPackageName())), REQ_WRITE);
            } catch (Exception e) {
                Ui.toast(this, "这台机器没有开放该权限页，可去「设置 → 声音与振动」手动选择");
            }
            return;
        }
        doSet(it, type);
    }

    private void doSet(Item it, int type) {
        Uri uri = exportToRingtones(it.file);
        if (uri == null) {
            Ui.toast(this, "导出失败，请检查存储权限");
            return;
        }
        try {
            RingtoneManager.setActualDefaultRingtoneUri(this, type, uri);
            String what = type == RingtoneManager.TYPE_RINGTONE ? "来电铃声"
                    : type == RingtoneManager.TYPE_NOTIFICATION ? "通知音" : "闹钟铃声";
            Ui.tap(this);
            Ui.toast(this, "已设为" + what);
        } catch (Exception e) {
            Ui.toast(this, "设置失败：" + e.getMessage());
        }
    }

    private Uri exportToRingtones(File src) {
        String display = src.getName();
        String mime = mimeOf(display);
        String rel = Environment.DIRECTORY_RINGTONES + "/细红线/";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                // 同一个文件以前设置过就直接复用，不然每设置一次就多出一份「xxx (1).mp3」
                Cursor old = null;
                try {
                    old = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[]{MediaStore.Audio.Media._ID},
                            MediaStore.Audio.Media.DISPLAY_NAME + "=? AND "
                                    + MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ? AND "
                                    + MediaStore.Audio.Media.SIZE + "=?",
                            new String[]{display, rel + "%", String.valueOf(src.length())}, null);
                    if (old != null && old.moveToFirst()) {
                        return android.content.ContentUris.withAppendedId(
                                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, old.getLong(0));
                    }
                } catch (Exception ignored) {
                } finally {
                    if (old != null) old.close();
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.Audio.Media.DISPLAY_NAME, display);
                v.put(MediaStore.Audio.Media.MIME_TYPE, mime);
                v.put(MediaStore.Audio.Media.RELATIVE_PATH,
                        rel);
                v.put(MediaStore.Audio.Media.IS_PENDING, 1);
                Uri uri = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return null;
                OutputStream os = getContentResolver().openOutputStream(uri);
                copyFileToStream(src, os);
                v.clear();
                v.put(MediaStore.Audio.Media.IS_PENDING, 0);
                getContentResolver().update(uri, v, null, null);
                return uri;
            } else {
                File publicDir = new File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES),
                        "细红线");
                if (!publicDir.exists()) publicDir.mkdirs();
                File dst = new File(publicDir, display);
                writeTo(new FileInputStream(src), dst);
                android.media.MediaScannerConnection.scanFile(
                        this, new String[]{dst.getAbsolutePath()}, new String[]{mime}, null);
                return Uri.fromFile(dst);
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** 按扩展名给媒体库报正确的格式，ogg 报成 mp3 的话有些系统设为铃声后不响 */
    private static String mimeOf(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".ogg")) return "audio/ogg";
        if (n.endsWith(".wav")) return "audio/wav";
        if (n.endsWith(".m4a") || n.endsWith(".mp4") || n.endsWith(".aac")) return "audio/mp4";
        return "audio/mpeg";
    }

    private static void copyFileToStream(File src, OutputStream os) throws Exception {
        FileInputStream is = new FileInputStream(src);
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        is.close();
        os.flush();
        os.close();
    }

    private static void writeTo(InputStream is, File dst) throws Exception {
        FileOutputStream os = new FileOutputStream(dst);
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        is.close();
        os.flush();
        os.close();
    }

    // ---------------- 导入 ----------------

    private void pickAudio() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        try {
            startActivityForResult(i, REQ_OPEN);
        } catch (Exception e) {
            Ui.toast(this, "这台机器没有文件选择器");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WRITE) {
            if (pendingItem != null && Settings.System.canWrite(this)) {
                doSet(pendingItem, pendingType);
            }
            pendingItem = null;
            return;
        }
        if (req == REQ_OPEN && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String name = queryName(uri);
            if (name == null) name = "导入音频_" + System.currentTimeMillis() + ".mp3";
            name = name.replace('/', '_').replace('\\', '_');
            File dst = new File(userDir, name);
            int n = 1;
            while (dst.exists()) {
                String base = stripExt(name);
                String ext = name.substring(base.length());
                dst = new File(userDir, base + "_" + n + ext);
                n++;
            }
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                writeTo(is, dst);
                int cat = filter == FILTER_ALL ? CAT_OTHER : filter;
                meta.edit().putString(dst.getName(), stripExt(dst.getName()) + SEP + cat).apply();
                Ui.toast(this, "已导入");
                render();
            } catch (Exception e) {
                Ui.toast(this, "导入失败：" + e.getMessage());
            }
        }
    }

    private String queryName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }
}
