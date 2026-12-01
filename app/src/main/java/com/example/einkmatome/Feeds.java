package com.example.einkmatome;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** RSS 1.0 / RSS 2.0 / Atom を取得して記事の一覧にする。Android の部品を使わない。 */
public final class Feeds {

    /** パソコンの Chrome として接続する（スマホ用の別レイアウトを返すサイトがあるため） */
    public static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36";

    public static final class Item {
        public String link;
        public String title;
        public String site;
        public String feedUrl;
        public long time;
    }

    public static final class Result {
        public String siteTitle;
        public String resolvedUrl; // discover() でページから見つけた RSS の URL
        public final List<Item> items = new ArrayList<>();
    }

    private Feeds() { }

    public static Connection connect(String url) {
        return Jsoup.connect(url)
                .userAgent(UA)
                .timeout(20000)
                .followRedirects(true)
                .ignoreContentType(true)
                .ignoreHttpErrors(false)
                .maxBodySize(8 * 1024 * 1024)
                .header("Accept-Language", "ja,en;q=0.8");
    }

    public static Result fetch(String feedUrl) throws IOException {
        Document doc = connect(feedUrl).parser(Parser.xmlParser()).get();
        Result r = new Result();
        Element channel = doc.selectFirst("channel");
        if (channel == null) channel = doc.selectFirst("feed");
        r.siteTitle = channel == null ? feedUrl : childText(channel, "title");
        if (r.siteTitle.isEmpty()) r.siteTitle = feedUrl;

        List<Element> entries = doc.select("item");
        if (entries.isEmpty()) entries = doc.select("entry");
        for (Element e : entries) {
            Item it = new Item();
            it.title = childText(e, "title");
            it.link = link(e);
            it.site = r.siteTitle;
            it.feedUrl = feedUrl;
            it.time = parseDate(firstNonEmpty(childText(e, "dc:date"), childText(e, "pubDate"),
                    childText(e, "published"), childText(e, "updated")));
            if (it.link.isEmpty() || it.title.isEmpty()) continue;
            if (isAd(it.title)) continue;
            r.items.add(it);
        }
        return r;
    }

    /**
     * 入力された URL から RSS を読む。RSS の URL ではなくサイトのページの URL だった場合は、
     * ページの <link rel="alternate" type="application/rss+xml"> に書かれた RSS を読む。
     */
    public static Result discover(String url) throws IOException {
        try {
            Result r = fetch(url);
            if (!r.items.isEmpty()) return r;
        } catch (IOException ignored) { }
        Document page = connect(url).get();
        for (Element l : page.select("link[rel=alternate][type*=rss], link[rel=alternate][type*=atom]")) {
            String href = l.absUrl("href");
            if (href.isEmpty()) continue;
            Result r = fetch(href);
            r.resolvedUrl = href;
            if (!r.items.isEmpty()) return r;
        }
        throw new IOException("RSS が見つかりません");
    }

    /** 広告として配信される項目（タイトルが「PR:」「AD:」で始まるもの） */
    private static boolean isAd(String title) {
        String t = title.trim().toUpperCase(Locale.ROOT);
        return t.startsWith("PR:") || t.startsWith("PR：") || t.startsWith("AD:") || t.startsWith("[PR]")
                || t.startsWith("【PR】");
    }

    private static String link(Element e) {
        for (Element c : e.children()) {
            if (!c.tagName().equals("link")) continue;
            String href = c.attr("href");
            String rel = c.attr("rel");
            if (!href.isEmpty() && (rel.isEmpty() || rel.equals("alternate"))) return href.trim();
            String t = c.text().trim();
            if (!t.isEmpty()) return t;
        }
        String about = e.attr("rdf:about");
        return about.trim();
    }

    private static String childText(Element e, String tag) {
        for (Element c : e.children()) {
            if (c.tagName().equalsIgnoreCase(tag)) return Parser.unescapeEntities(c.text(), false).trim();
        }
        return "";
    }

    private static String firstNonEmpty(String... v) {
        for (String s : v) if (s != null && !s.isEmpty()) return s;
        return "";
    }

    /** ISO 8601（dc:date, Atom）と RFC 822（pubDate）の日時を読む。読めなければ 0 */
    static long parseDate(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        String[] patterns = {"EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz",
                "dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd HH:mm:ss"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                java.util.Date d = f.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) { }
        }
        return 0;
    }
}
