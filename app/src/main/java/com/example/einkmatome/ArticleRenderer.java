package com.example.einkmatome;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.style.QuoteSpan;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.View;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Extractor が作った本文の HTML を、TextView に表示する文字列（太字・小さい文字・リンクの印を付けたもの）にする。
 * 記事の画面を一覧の画面と同じ TextView で表示し、端末のフォントで表示するために使う。
 *
 * ・div や p などのブロック要素の前後と、br で改行する。
 * ・2ch の書き込みの見出し（class="h"）は 0.75 倍の文字にして1行にまとめ、前に空行を1行入れる
 *   （書き込みと書き込みの間に改行が2つ入る）。
 * ・b・strong・見出しタグは太字、a はタップできるリンクにする。
 */
final class ArticleRenderer {

    interface LinkHandler {
        void open(String url);
    }

    /** 下線付きのリンク。color の色で描き、タップすると LinkHandler に URL を渡す */
    static final class LinkSpan extends ClickableSpan {
        private final String url;
        private final LinkHandler handler;
        private final int color;

        LinkSpan(String url, LinkHandler handler, int color) {
            this.url = url;
            this.handler = handler;
            this.color = color;
        }

        @Override
        public void onClick(View widget) {
            handler.open(url);
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            ds.setColor(color);
            ds.setUnderlineText(true);
        }
    }

    private final SpannableStringBuilder sb = new SpannableStringBuilder();
    private final LinkHandler links;
    private final int headerColor;
    private final int linkColor;
    private final int quoteColor;

    private ArticleRenderer(LinkHandler links, int headerColor, int linkColor, int quoteColor) {
        this.links = links;
        this.headerColor = headerColor;
        this.linkColor = linkColor;
        this.quoteColor = quoteColor;
    }

    /** headerColor は書き込みの見出しの色、linkColor はリンクの色、quoteColor は引用の左の線の色 */
    static SpannableStringBuilder render(String html, LinkHandler links, int headerColor, int linkColor, int quoteColor) {
        ArticleRenderer r = new ArticleRenderer(links, headerColor, linkColor, quoteColor);
        r.walk(Jsoup.parseBodyFragment(html).body());
        // 末尾の改行を消す
        while (r.sb.length() > 0 && r.sb.charAt(r.sb.length() - 1) == '\n') r.sb.delete(r.sb.length() - 1, r.sb.length());
        return r.sb;
    }

    private void walk(Node node) {
        for (Node c : node.childNodes()) {
            if (c instanceof TextNode) {
                appendText(((TextNode) c).text());
            } else if (c instanceof Element) {
                element((Element) c);
            }
        }
    }

    private void element(Element e) {
        String tag = e.tagName();
        int start;
        switch (tag) {
            case "br":
                if (!endsWith("\n\n")) sb.append('\n');
                return;
            case "span":
                if (e.hasClass("h")) {
                    header(e);
                    return;
                }
                walk(e);
                return;
            case "b": case "strong":
                start = sb.length();
                walk(e);
                span(new StyleSpan(Typeface.BOLD), start);
                return;
            case "a":
                start = sb.length();
                walk(e);
                String href = e.absUrl("href");
                if (href.isEmpty()) href = e.attr("href");
                if (href.startsWith("http")) span(new LinkSpan(href, links, linkColor), start);
                return;
            case "h1": case "h2": case "h3": case "h4": case "h5": case "h6":
                newline();
                start = sb.length();
                walk(e);
                span(new StyleSpan(Typeface.BOLD), start);
                newline();
                return;
            case "li":
                newline();
                sb.append("・");
                walk(e);
                newline();
                return;
            case "blockquote":
                newline();
                start = sb.length();
                walk(e);
                newline();
                if (sb.length() > start) span(new QuoteSpan(quoteColor), start);
                return;
            case "td": case "th":
                walk(e);
                sb.append(' ');
                return;
            case "hr":
                newline();
                return;
            case "div": case "p": case "dl": case "dt": case "dd": case "ul": case "ol": case "table":
            case "tr": case "section": case "article": case "center": case "pre": case "tbody": case "thead":
                newline();
                walk(e);
                newline();
                return;
            default:
                walk(e);
        }
    }

    /** 書き込みの見出し。最初の見出しと ID だけの行の前には空行を入れない */
    private void header(Element e) {
        boolean first = e.hasClass("f") || e.hasClass("c") || sb.length() == 0;
        if (first) newline(); else blankLine();
        int start = sb.length();
        sb.append(e.text().trim());
        span(new RelativeSizeSpan(0.75f), start);
        span(new android.text.style.ForegroundColorSpan(headerColor), start);
        newline();
    }

    private void appendText(String t) {
        if (t.isEmpty()) return;
        // 行の先頭の空白は表示しない
        if (sb.length() == 0 || sb.charAt(sb.length() - 1) == '\n') {
            int i = 0;
            while (i < t.length() && Character.isWhitespace(t.charAt(i))) i++;
            t = t.substring(i);
            if (t.isEmpty()) return;
        }
        sb.append(t);
    }

    private void span(Object what, int start) {
        if (sb.length() > start) sb.setSpan(what, start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private boolean endsWith(String s) {
        int n = sb.length();
        if (n < s.length()) return false;
        for (int i = 0; i < s.length(); i++) if (sb.charAt(n - s.length() + i) != s.charAt(i)) return false;
        return true;
    }

    /** 行の途中なら改行する */
    private void newline() {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
    }

    /** 空行を1行入れる（改行を2つにする） */
    private void blankLine() {
        newline();
        if (sb.length() > 0 && !endsWith("\n\n")) sb.append('\n');
    }
}
