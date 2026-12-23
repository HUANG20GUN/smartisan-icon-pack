package com.smartisan.icont;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 足迹详情页的正文来源。
 *
 * 顺序：中文维基 REST 摘要 → 维基搜索一次再取摘要 → 必应 RSS 摘要。
 * 中文维基在内地直连不通（需要代理），必应国内可达，所以第三条是兜底；
 * 三条都失败就交给调用方显示「没取到」+ 浏览器入口，不编内容。
 */
final class Wiki {

    interface Cb {
        /** source 是显示给用户看的来源名，url 是原文地址（可能为空） */
        void ok(String text, String source, String url);

        void fail();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String UA = "Mozilla/5.0 (Linux; Android 13; M153) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    private static final int TIMEOUT = 6000;

    static void load(final String title, final Cb cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String text = null, source = null, url = null;

                String q = clean(title);
                String core = core(q);

                // 1. 维基摘要：先按清洗后的整句查，查不到再按去掉动词的核心词查
                String[] tries = core.equals(q) ? new String[]{q} : new String[]{q, core};
                for (int i = 0; i < tries.length && text == null; i++) {
                    String[] r = summary(tries[i]);
                    if (r != null) {
                        text = r[0];
                        url = r[1];
                        source = "中文维基百科";
                    }
                }
                // 2. 维基搜索一次，拿最像的词条再取摘要
                if (text == null) {
                    String hit = search(core.length() > 0 ? core : q);
                    if (hit != null) {
                        String[] r = summary(hit);
                        if (r != null) {
                            text = r[0];
                            url = r[1];
                            source = "中文维基百科";
                        }
                    }
                }
                // 3. 必应 RSS 摘要（国内可达，内容较短）
                if (text == null) {
                    String[] r = bing(core.length() > 0 ? core : q);
                    if (r != null) {
                        text = r[0];
                        url = r[1];
                        source = "必应搜索摘要";
                    }
                }

                final String ft = text, fs = source, fu = url;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ft != null && ft.trim().length() > 0) cb.ok(ft.trim(), fs, fu);
                        else cb.fail();
                    }
                });
            }
        }).start();
    }

    /** 标题清洗：去行首日期、去行尾英文、去书名号 */
    static String clean(String t) {
        String s = t == null ? "" : t.trim();
        s = s.replaceAll("^\\d{4}-\\d{1,2}-\\d{1,2}\\s*", "");
        s = s.replaceAll("\\s+[A-Za-z][A-Za-z0-9 ,.'\"()&+\\-]*$", "");
        s = s.replaceAll("[《》「」]", "");
        return s.trim();
    }

    /** 再去掉常见的事件动词，留出实体名，检索命中率更高 */
    static String core(String t) {
        String s = clean(t);
        s = s.replaceAll("(首播|面世|问世|出版|成立|建成|诞生|出生|去世|逝世|首次公开演出"
                + "|开始五年的环球旅行|发明|获得专利|推倒|建成开放|落成)$", "").trim();
        return s;
    }

    /** @return {摘要素, 原文地址} */
    private static String[] summary(String q) {
        // 路径段里不能出现 +（URLEncoder 会把空格编成 +），换成 %20
        String body = get("https://zh.wikipedia.org/api/rest_v1/page/summary/"
                + URLEncoder.encode(q).replace("+", "%20"));
        if (body == null) return null;
        try {
            JSONObject o = new JSONObject(body);
            if ("disambiguation".equals(o.optString("type"))) return null;
            String ext = o.optString("extract", "");
            if (ext.length() < 30) return null;
            String page = "";
            JSONObject cu = o.optJSONObject("content_urls");
            if (cu != null) {
                JSONObject desk = cu.optJSONObject("desktop");
                if (desk != null) page = desk.optString("page", "");
            }
            return new String[]{ext, page};
        } catch (Exception e) {
            return null;
        }
    }

    private static String search(String q) {
        String body = get("https://zh.wikipedia.org/w/api.php?action=query&list=search&srlimit=1"
                + "&format=json&srsearch=" + URLEncoder.encode(q));
        if (body == null) return null;
        try {
            JSONObject o = new JSONObject(body);
            JSONObject qy = o.optJSONObject("query");
            if (qy == null) return null;
            JSONArray a = qy.optJSONArray("search");
            if (a == null || a.length() == 0) return null;
            JSONObject first = a.optJSONObject(0);
            return first == null ? null : first.optString("title", null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 必应 RSS：一次返回十余条，取「最像词条」的那条。
     * 百科/维基/知乎这类站点加权，论坛帖减权，再按摘要长度挑，避免把一条论坛问答当正文。
     *
     * @return {摘要, 链接}
     */
    private static String[] bing(String q) {
        String xml = get("https://cn.bing.com/search?format=rss&q=" + URLEncoder.encode(q));
        if (xml == null) return null;
        try {
            Matcher m = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL).matcher(xml);
            String bestDesc = null, bestLink = null;
            int bestScore = -1;
            while (m.find()) {
                String item = m.group(1);
                String desc = pick(item, "description");
                String link = pick(item, "link");
                if (desc == null) continue;
                desc = strip(desc);
                if (desc.length() < 40) continue;
                String l = link == null ? "" : link.toLowerCase();
                int score = Math.min(desc.length(), 400);
                if (l.contains("baike.baidu.com") || l.contains("wikipedia.org")
                        || l.contains("zhihu.com") || l.contains("baike.so.com")
                        || l.contains("douban.com") || l.contains("thepaper.cn")) score += 300;
                if (l.contains("52pojie") || l.contains("tieba.baidu") || l.contains("zhidao.baidu")
                        || l.contains("bbs.") || l.contains("weibo.com")) score -= 200;
                if (score > bestScore) {
                    bestScore = score;
                    bestDesc = desc;
                    bestLink = link;
                }
            }
            // 只认词条站点的结果：论坛帖、贴吧、问答再长也不当正文
            if (bestDesc == null || bestScore < 300) return null;
            return new String[]{bestDesc, bestLink == null ? "" : bestLink};
        } catch (Exception e) {
            return null;
        }
    }

    private static String pick(String item, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">(.*?)</" + tag + ">", Pattern.DOTALL).matcher(item);
        if (!m.find()) return null;
        String s = m.group(1).trim();
        s = s.replace("<![CDATA[", "").replace("]]>", "");
        return s;
    }

    /** 去 HTML 标签、解几个常见实体 */
    private static String strip(String s) {
        String t = s.replaceAll("<[^>]+>", " ");
        t = t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    private static String get(String url) {
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(TIMEOUT);
            c.setReadTimeout(TIMEOUT);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            if (c.getResponseCode() != 200) return null;
            in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 512 * 1024) break;      // 详情页只要摘要，别把整页拖下来
            }
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
            if (c != null) c.disconnect();
        }
    }

    private Wiki() { }
}
