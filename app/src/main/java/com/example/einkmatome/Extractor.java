package com.example.einkmatome;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 記事ページの HTML から本文だけを取り出し、画像・動画・色・装飾を消した HTML にする。
 * Android の部品を使わない（パソコンの Java でも試せるようにするため）。
 *
 * 本文の範囲の決め方：
 * 1. script・画像・動画・フォームなどの要素と、class や id が
 *    「コメント欄」「サイドバー」「関連記事」「広告」などを表す要素を消す。
 * 2. ページ全体（body）から始め、子要素の1つが「リンク以外の文字」の大部分を
 *    含んでいる間は、その子要素へ降りていく。降りられなくなった要素を本文とする。
 *
 * 人気記事・注目記事などのリンク一覧は、1. で消す前に取り出し、本文の下にまとめて表示する。
 * 2ch の書き込みの見出し（番号・名前・日時・ID の行）には class="h" を付ける。
 */
public final class Extractor {

    public static final class Article {
        public String html;   // 本文の HTML（許可したタグだけ）
        public int chars;     // 本文の文字数
        public String path;   // 本文と判定した要素（tag.class#id）。調べるときに使う
        public final List<Section> related = new ArrayList<>(); // 人気記事・注目記事など
    }

    /** 元のページにあった「人気記事」「注目記事」などのリンク一覧1つ */
    public static final class Section {
        public String title;
        public final List<String[]> links = new ArrayList<>(); // {URL, 記事タイトル}
    }

    /** 本文ではない部分に付く class・id の名前 */
    // 語の先頭が一致すれば本文以外とみなす語（sidebar・sidebody・comments など）
    private static final Pattern JUNK = Pattern.compile(
            "(^|[^a-z])(comment|side|related|ranking|popular|recommend|osusume|"
                    + "advert|sponsor|banner|share|social|footer|header|menu|navi|"
                    + "widget|plugin|pager|pagination|breadcrumb|trackback|"
                    + "category|calendar|profile|search|login|bookmark|hatena|"
                    + "antenna|pickup|newsticker|donat)"
                    // 語全体が一致したときだけ本文以外とみなす短い語（address・tagline などを消さないため）
                    + "|(^|[^a-z])(ads?|pr|tb|tags?|line|sns|rss|nav|rank|archive)($|[^a-z])",
            Pattern.CASE_INSENSITIVE);

    /** 最初に消すタグ（中身ごと）。画像・動画・スクリプトなど */
    private static final String MEDIA_TAGS =
            "script,style,noscript,template,iframe,frame,object,embed,svg,canvas,video,audio,source,track,"
                    + "picture,img,map,link,meta,dialog";

    /** 人気記事などを取り出した後に消すタグ（中身ごと）。サイドバー・ヘッダー・フォームなど */
    private static final String LAYOUT_TAGS =
            "form,input,button,select,textarea,label,nav,aside,header,footer";

    private Extractor() { }

    public static Article fetch(String url) throws IOException {
        Document doc = Feeds.connect(url).get();
        return extract(doc);
    }

    public static Article extract(Document doc) {
        doc.select(MEDIA_TAGS).remove();
        Article a = new Article();
        collectRelated(doc, a.related);
        doc.select(LAYOUT_TAGS).remove();
        Element body = doc.body();
        int before = plainLen(body);

        // class・id で見分けた本文以外の部分を消す。消しすぎて文字がほとんど残らないときは消さない
        // （コメント欄が本文より長い記事があるため、割合ではなく残った文字数で判断する）
        Document copy = doc.clone();
        removeJunk(copy.body());
        int after = plainLen(copy.body());
        if (after >= 300 || after >= before * 0.5) {
            doc = copy;
            body = doc.body();
        }

        Element main = findMain(body);
        a.html = clean(main, doc.location());
        a.chars = plainLen(main);
        a.path = main.tagName() + "." + main.className() + "#" + main.id();
        return a;
    }

    private static void removeJunk(Element root) {
        List<Element> hit = new ArrayList<>();
        for (Element e : root.getAllElements()) {
            if (e == root) continue;
            // 文中の要素（span など）は名前で消さない。コメント欄はブロック要素で作られている。
            // ハムスター速報は本文の中の書き込みを <span class="comment-body"> で囲んでいるため
            if (INLINE.contains(e.tagName())) continue;
            String name = e.id() + " " + e.className();
            if (name.trim().isEmpty()) continue;
            if (isJunkName(name)) hit.add(e);
        }
        for (Element e : hit) {
            if (e.parent() != null) e.remove();
        }
    }

    private static final java.util.Set<String> INLINE = new java.util.HashSet<>(java.util.Arrays.asList(
            "span", "b", "strong", "em", "i", "u", "font", "small", "big", "s", "del", "ins"));

    private static boolean isJunkName(String name) {
        // 単語の区切り（- _ 空白）ごとに、先頭が本文以外を表す語かどうかを見る。
        // 「article-body」「entry_content」のように本文を表す語を含むものは消さない
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.matches(".*(article|entry|content|honbun|main|body|text|post|blogbody|mainmore|more).*")
                && !lower.matches(".*(comment|side|related|footer|header|rss|ad[s_-]|widget|plugin).*")) {
            return false;
        }
        return JUNK.matcher(lower).find();
    }

    /**
     * 子要素の1つがリンク以外の文字の大部分を持ち、ほかの子要素にまとまった文字がない間、
     * その子要素へ降りる。本文が「最初の部分」と「続き」の2つの要素に分かれている記事で、
     * 続きだけを選ばないよう、ほかの部分の文字の合計が「80文字以上かつ全体の5%以上」なら降りない。
     */
    private static Element findMain(Element body) {
        Element cur = body;
        while (true) {
            int total = plainLen(cur);
            if (total == 0) return cur;
            Element best = null;
            int bestLen = 0;
            for (Element c : cur.children()) {
                int l = plainLen(c);
                if (l > bestLen) { bestLen = l; best = c; }
            }
            if (best == null || bestLen < total * 0.6) return cur;
            int others = total - bestLen; // ほかの子要素と、直下の文字の合計
            if (others >= 80 && others >= total * 0.05) return cur;
            cur = best;
        }
    }

    /** リンクの中ではない文字の数（空白を除く） */
    static int plainLen(Element e) {
        int[] n = {0};
        countPlain(e, n);
        return n[0];
    }

    private static void countPlain(Node node, int[] n) {
        for (Node c : node.childNodes()) {
            if (c instanceof TextNode) {
                String t = ((TextNode) c).text();
                for (int i = 0; i < t.length(); i++) if (!Character.isWhitespace(t.charAt(i))) n[0]++;
            } else if (c instanceof Element) {
                if (((Element) c).tagName().equals("a")) continue;
                countPlain(c, n);
            }
        }
    }

    private static final java.util.Set<String> BLOCKS = new java.util.HashSet<>(java.util.Arrays.asList(
            "div", "p", "blockquote", "ul", "ol", "li", "dl", "dt", "dd", "table", "h1", "h2", "h3", "h4",
            "h5", "h6", "hr", "pre", "section", "article", "center"));

    private static boolean isBlankOrNull(Node n) {
        return n instanceof TextNode && ((TextNode) n).isBlank();
    }

    private static Node prevMeaningful(Node n) {
        Node p = n.previousSibling();
        while (p != null && isBlankOrNull(p)) p = p.previousSibling();
        return p;
    }

    private static Node nextMeaningful(Node n) {
        Node p = n.nextSibling();
        while (p != null && isBlankOrNull(p)) p = p.nextSibling();
        return p;
    }

    private static boolean isBlock(Node n) {
        return n instanceof Element && BLOCKS.contains(((Element) n).tagName());
    }

    /**
     * ブロック要素（div・p など）の直前・直後や、要素の先頭・末尾にある改行を消す。
     * ブロック要素は前後で自動的に改行されるため、そこにある改行は余分な空白になる。
     */
    private static void removeEdgeBreaks(Element root) {
        List<Element> brs = root.select("br");
        for (Element br : brs) {
            Node p = prevMeaningful(br);
            if (p == null || isBlock(p)) br.remove();
        }
        brs = root.select("br");
        for (int i = brs.size() - 1; i >= 0; i--) {
            Element br = brs.get(i);
            Node n = nextMeaningful(br);
            if (n == null || isBlock(n)) br.remove();
        }
    }

    /** 本文の要素を、許可したタグだけの HTML にする。大きな文字は太字にする */
    private static String clean(Element main, String baseUri) {
        Element m = main.clone();
        for (Element e : m.getAllElements()) {
            String style = e.attr("style").toLowerCase(Locale.ROOT);
            boolean big = style.matches(".*font-size\\s*:\\s*(large|x-large|xx-large|larger|"
                    + "(1[2-9][0-9]|[2-9][0-9][0-9])%|(1[89]|[2-9][0-9])px|[12](\\.[0-9]+)?em).*")
                    || (e.tagName().equals("font") && e.attr("size").matches("\\+?[4-7]|\\+[1-4]"));
            if (big) e.tagName("b");
        }
        // 本文の中に入っている通販サイトのアフィリエイト広告のリンクを消す
        m.select("a[href*=amazon.co.jp], a[href*=amzn.to], a[href*=amzn.asia], a[href*=dmm.co.jp], "
                + "a[href*=dlsite.com], a[href*=rakuten.co.jp], a[href*=a8.net], a[href*=valuecommerce]").remove();
        // 画像だけを囲んでいたリンクや、改行だけが入った要素など、文字のない要素を消す
        for (Element e : m.select("a,span,div,p,b,strong,li,font,center,section,article")) {
            if (e.parent() != null && e.text().trim().isEmpty()) e.remove();
        }
        removeEdgeBreaks(m);
        Safelist sl = Safelist.relaxed()
                .removeTags("img", "col", "colgroup")
                .addTags("hr", "s", "del", "ins", "font", "center", "small", "big", "article", "section");
        sl.removeAttributes(":all", "style", "class", "width", "height", "title");
        sl.preserveRelativeLinks(false);
        Document holder = Document.createShell(baseUri);
        holder.body().appendChild(m);
        Document cleaned = new Cleaner(sl).clean(holder);
        markHeaders(cleaned.body());
        // 3つ以上続く改行を2つにまとめる
        String html = cleaned.body().html();
        html = html.replaceAll("(?i)(<br\\s*/?>\\s*){3,}", "<br><br>");
        return html;
    }

    // ================= 書き込みの見出し =================

    /** 「1: 名無し 2026/11/16(月) 12:27:36 ID:abc」のような行の先頭（番号と区切り） */
    private static final Pattern HEAD_START = Pattern.compile(
            "^[\\s◇◆■□●○・※★☆▼▽>＞]*[0-9０-９]{1,4}\\s*([:：.．]|\\s|名前)");
    /** 見出しの行に含まれる情報（ID・時刻・日付・投稿日） */
    private static final Pattern HEAD_INFO = Pattern.compile(
            "(ID[:：]|[0-9]{1,2}:[0-9]{2}|[0-9]{2,4}/[0-9]{1,2}/[0-9]{1,2}|投稿日)");
    /** 見出しの次の行に ID だけが書かれている場合の行 */
    private static final Pattern ID_ONLY = Pattern.compile("^\\s*ID[:：]\\S{4,}\\s*$");

    /**
     * 2ch の書き込みの見出しの行を <span class="h"> で囲む。
     * 改行（br）かブロック要素で区切られた範囲を1行とし、行の文字が見出しの形なら囲む。
     * 見出しは表示のときに小さい文字のブロックにするので、前後の改行は消す。
     */
    static void markHeaders(Element root) {
        List<Element> heads = new ArrayList<>();
        // 内側の要素から順に調べる。「投稿者の情報」と「本文」が1つの要素の中に並んでいるサイト（キニ速など）で、
        // 外側の要素ごと見出しにせず、投稿者の情報の部分だけを見出しにするため
        List<Element> all = new ArrayList<>(root.getAllElements());
        Collections.reverse(all);
        for (Element e : all) {
            if (e.parent() == null && e != root) continue;
            if (insideHead(e)) continue;
            List<List<Node>> lines = new ArrayList<>();
            List<Node> line = new ArrayList<>();
            for (Node c : new ArrayList<>(e.childNodes())) {
                boolean brk = c instanceof Element && (((Element) c).tagName().equals("br") || isBlock(c));
                if (brk) {
                    if (!line.isEmpty()) lines.add(line);
                    line = new ArrayList<>();
                } else {
                    line.add(c);
                }
            }
            if (!line.isEmpty()) lines.add(line);
            for (List<Node> l : lines) {
                StringBuilder sb = new StringBuilder();
                for (Node n : l) {
                    sb.append(n instanceof TextNode ? ((TextNode) n).text() : ((Element) n).text());
                }
                String t = sb.toString().trim();
                if (t.isEmpty() || t.length() > 160) continue;
                if (containsHead(l)) continue; // 内側ですでに見出しを見つけた行
                boolean head = HEAD_START.matcher(t).find() && HEAD_INFO.matcher(t).find();
                // ID だけの行は、ブロック要素の中で改行に区切られた行のときだけ見出しの続きとみなす
                // （内側の要素から調べるので、見出しの中の ID の部分だけを先に囲まないようにするため）
                boolean idOnly = !head && (e == root || isBlock(e)) && ID_ONLY.matcher(t).matches();
                if (!head && !idOnly) continue;
                Element span = new Element("span").addClass("h");
                if (idOnly) span.addClass("c");
                l.get(0).before(span);
                for (Node n : l) span.appendChild(n);
                // 見出しの前にある改行をすべて、後ろの改行を1つ消す
                Node p = prevMeaningful(span);
                while (p instanceof Element && ((Element) p).tagName().equals("br")) {
                    p.remove();
                    p = prevMeaningful(span);
                }
                Node nx = nextMeaningful(span);
                if (nx instanceof Element && ((Element) nx).tagName().equals("br")) nx.remove();
                if (head) heads.add(span);
            }
        }
        // 文書の中で最初の見出しに印を付ける（最初の見出しの前には空きを入れないため）
        if (!heads.isEmpty()) {
            Element first = root.selectFirst("span.h:not(.c)");
            if (first != null) first.addClass("f");
        }
    }

    private static boolean containsHead(List<Node> line) {
        for (Node n : line) {
            if (!(n instanceof Element)) continue;
            Element el = (Element) n;
            if ((el.tagName().equals("span") && el.hasClass("h")) || !el.select("span.h").isEmpty()) return true;
        }
        return false;
    }

    private static boolean insideHead(Element e) {
        for (Element p = e; p != null; p = p.parent()) {
            if (p.tagName().equals("span") && p.hasClass("h")) return true;
        }
        return false;
    }

    // ================= 人気記事・注目記事 =================

    /** 人気記事などの見出しに使われる語 */
    private static final Pattern REL_WORD = Pattern.compile(
            "人気|注目|おすすめ|オススメ|お勧め|関連|ランキング|話題|ピックアップ|読まれ|アクセス|"
                    + "PICKUP|POPULAR|RANKING|RECOMMEND|RELATED", Pattern.CASE_INSENSITIVE);
    /** 人気記事などの一覧に付く class・id の名前 */
    private static final Pattern REL_CLASS = Pattern.compile(
            "popular|ranking|recommend|osusume|pickup|related|ninki|chumoku|attention",
            Pattern.CASE_INSENSITIVE);
    /** 記事ではないリンク（ページ送りなど）の文字 */
    private static final Pattern NAV_TEXT = Pattern.compile(
            "次の記事|前の記事|もっと見る|続きを読む|一覧|コメント|トップ|ホーム|ページ|^[«»<>＜＞]");
    private static final Pattern AD_HOST = Pattern.compile(
            "amazon\\.co\\.jp|amzn\\.|dmm\\.co\\.jp|dlsite\\.com|rakuten\\.co\\.jp|a8\\.net|valuecommerce");
    private static final int MAX_SECTIONS = 6;
    private static final int MAX_LINKS = 15;

    /**
     * 「人気記事」などの見出しの近くにあるリンク一覧と、class・id で人気記事などと分かる
     * リンク一覧を取り出す。取り出した一覧はページから消す（本文の判定に混ざらないようにするため）。
     */
    private static void collectRelated(Document doc, List<Section> out) {
        String self = stripUrl(doc.location());
        java.util.Set<String> used = new java.util.HashSet<>();
        used.add(self);
        List<Element> taken = new ArrayList<>();

        // 1. 見出しの文字から探す
        for (Element h : doc.body().getAllElements()) {
            if (out.size() >= MAX_SECTIONS) break;
            String own = h.ownText().trim();
            if (own.length() < 2 || own.length() > 30 || !REL_WORD.matcher(own).find()) continue;
            if (h.tagName().equals("a") || isInside(h, taken)) continue;
            Element box = null;
            Element cur = h;
            for (int i = 0; i < 5 && cur.parent() != null; i++) {
                cur = cur.parent();
                if (articleLinks(cur).size() >= 3) { box = cur; break; }
            }
            if (box == null || box == doc.body() || !mostlyLinks(box)) continue;
            if (addSection(box, sectionTitle(own), used, out)) taken.add(box);
        }

        // 2. class・id から探す
        for (Element e : doc.body().getAllElements()) {
            if (out.size() >= MAX_SECTIONS) break;
            String name = e.id() + " " + e.className();
            if (!REL_CLASS.matcher(name).find() || isInside(e, taken)) continue;
            if (articleLinks(e).size() < 3 || !mostlyLinks(e)) continue;
            String title = null;
            for (Element t : e.select("h1,h2,h3,h4,h5,h6,[class*=title],[class*=head]")) {
                String tt = t.ownText().trim();
                if (tt.isEmpty()) tt = t.text().trim();
                if (tt.length() >= 2 && tt.length() <= 30) { title = sectionTitle(tt); break; }
            }
            if (title == null) {
                String n = name.toLowerCase(Locale.ROOT);
                title = n.contains("related") ? "関連記事"
                        : (n.contains("recommend") || n.contains("osusume") || n.contains("pickup")) ? "おすすめ記事"
                        : "人気記事";
            }
            if (addSection(e, title, used, out)) taken.add(e);
        }
        for (Element e : taken) if (e.parent() != null) e.remove();
    }

    private static boolean isInside(Element e, List<Element> boxes) {
        for (Element b : boxes) {
            for (Element p = e; p != null; p = p.parent()) if (p == b) return true;
        }
        return false;
    }

    /**
     * リンクの一覧らしい要素か。文字の半分以上がリンクの文字で、リンク以外の文字が400文字以下のもの。
     * 本文とリンク一覧を囲む大きな要素を、一覧と間違えて消さないようにするため。
     */
    private static boolean mostlyLinks(Element e) {
        int all = e.text().replaceAll("\\s", "").length();
        if (all == 0) return false;
        int plain = plainLen(e);
        return plain <= 400 && all - plain >= all * 0.5;
    }

    /** 記事へのリンクらしい a 要素（12文字以上の文字があり、ページ送りや広告ではないもの） */
    private static List<Element> articleLinks(Element box) {
        List<Element> r = new ArrayList<>();
        for (Element a : box.select("a[href]")) {
            String href = a.absUrl("href");
            String text = a.text().trim();
            if (!href.startsWith("http") || text.length() < 12) continue;
            if (NAV_TEXT.matcher(text).find() || AD_HOST.matcher(href).find()) continue;
            r.add(a);
        }
        return r;
    }

    private static boolean addSection(Element box, String title, java.util.Set<String> used, List<Section> out) {
        Section sec = new Section();
        sec.title = title;
        java.util.Set<String> titles = new java.util.HashSet<>();
        for (Element a : articleLinks(box)) {
            String href = a.absUrl("href");
            String key = stripUrl(href);
            String text = a.text().trim();
            if (used.contains(key) || titles.contains(text)) continue;
            used.add(key);
            titles.add(text);
            sec.links.add(new String[]{href, text});
            if (sec.links.size() >= MAX_LINKS) break;
        }
        if (sec.links.size() < 3) return false;
        out.add(sec);
        return true;
    }

    private static String sectionTitle(String t) {
        t = t.replaceAll("^[\\s■□▼▽●○◆◇★☆【\\[]+|[\\s】\\]]+$", "");
        return t.length() > 20 ? t.substring(0, 20) : t;
    }

    /** 比べるために URL の # 以降と末尾の / を取る */
    private static String stripUrl(String u) {
        int i = u.indexOf('#');
        if (i >= 0) u = u.substring(0, i);
        if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u.replaceFirst("^https?://", "");
    }
}
