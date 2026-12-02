package com.example.einkmatome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * まとめサイトやニュースサイトの RSS を集めて一覧にし、タップした記事の本文だけを白地に黒文字で表示する。
 * 画面は「一覧」「記事」「ブラウザ」「設定」の4つで、操作ボタンはすべて画面の下に置く。
 */
public class MainActivity extends Activity {

    private static final String PREFS = "matome";
    private static final int MAX_ITEMS = 1500;
    private static final int MAX_READ = 3000;
    private static final long AUTO_REFRESH_MS = 10 * 60 * 1000L; // 起動時、前回の更新から10分たっていれば更新する

    /** 文字の大きさ。真ん中（2）が最初の大きさで、上下に2段階ずつ変えられる */
    private static final int FONT_DEFAULT = 2;
    private static final float[] FONT_BODY_SP = {15f, 17f, 19f, 22f, 25f};   // 記事の本文
    private static final float[] FONT_TITLE_SP = {14f, 15.5f, 17f, 19f, 21f}; // 一覧の記事タイトル
    private static final float[] FONT_META_SP = {11.5f, 12f, 13f, 14f, 15f};  // 一覧のサイト名・日時
    private static final float[] FONT_SCALE = {0.8f, 0.9f, 1f, 1.15f, 1.3f};  // ブラウザの文字の倍率

    private static final String CAT_ADDED = "追加したサイト";
    /** 最初から用意するカテゴリ。利用者はカテゴリを追加・削除できる（「追加したサイト」は削除できない） */
    private static final String[] DEFAULT_CATEGORIES = {"2chまとめ", "テック", "カメラ", "車・バイク", "AI", "IT", CAT_ADDED};

    /** 最初から登録するサイト {カテゴリ, 名前, RSS の URL} */
    private static final String[][] DEFAULT_FEEDS = {
            {"2chまとめ", "痛いニュース(ﾉ∀`)", "http://blog.livedoor.jp/dqnplus/index.rdf"},
            {"2chまとめ", "ハムスター速報", "http://hamusoku.com/index.rdf"},
            {"2chまとめ", "アルファルファモザイク", "http://alfalfalfa.com/index.rdf"},
            {"2chまとめ", "【2ch】ニュー速クオリティ", "http://news4vip.livedoor.biz/index.rdf"},
            {"2chまとめ", "VIPPERな俺", "http://blog.livedoor.jp/news23vip/index.rdf"},
            {"2chまとめ", "哲学ニュースnwk", "http://blog.livedoor.jp/nwknews/index.rdf"},
            {"2chまとめ", "キニ速", "http://blog.livedoor.jp/kinisoku/index.rdf"},
            {"2chまとめ", "不思議.net", "http://world-fusigi.net/index.rdf"},
            {"2chまとめ", "ガハろぐNews", "http://gahalog.2chblog.jp/index.rdf"},
            {"2chまとめ", "ラビット速報", "http://rabitsokuhou.2chblog.jp/index.rdf"},
            {"2chまとめ", "ゴールデンタイムズ", "http://blog.livedoor.jp/goldennews/index.rdf"},
            {"2chまとめ", "IT速報", "http://blog.livedoor.jp/itsoku/index.rdf"},
            {"テック", "GIGAZINE", "https://gigazine.net/news/rss_2.0/"},
            {"テック", "ギズモード・ジャパン", "https://www.gizmodo.jp/index.xml"},
            {"テック", "PC Watch", "https://pc.watch.impress.co.jp/data/rss/1.0/pcw/feed.rdf"},
            {"テック", "ASCII.jp", "https://ascii.jp/rss.xml"},
            {"カメラ", "デジカメ Watch", "https://dc.watch.impress.co.jp/data/rss/1.0/dcw/feed.rdf"},
            {"カメラ", "とるなら", "https://asobinet.com/feed/"},
            {"車・バイク", "Car Watch", "https://car.watch.impress.co.jp/data/rss/1.0/car/feed.rdf"},
            {"車・バイク", "レスポンス", "https://response.jp/rss/index.rdf"},
            {"車・バイク", "AUTOCAR JAPAN", "https://www.autocar.jp/feed"},
            {"車・バイク", "バイクのニュース", "https://bike-news.jp/feed"},
            {"AI", "ITmedia AI＋", "https://rss.itmedia.co.jp/rss/2.0/aiplus.xml"},
            {"AI", "AINOW", "https://ainow.ai/feed/"},
            {"IT", "ITmedia NEWS", "https://rss.itmedia.co.jp/rss/2.0/news_bursts.xml"},
            {"IT", "Publickey", "https://www.publickey1.jp/atom.xml"},
            {"IT", "＠IT", "https://rss.itmedia.co.jp/rss/2.0/ait.xml"},
            {"IT", "INTERNET Watch", "https://internet.watch.impress.co.jp/data/rss/1.0/iw/feed.rdf"},
    };
    /** 1.0 で登録していたサイトの数（DEFAULT_FEEDS の先頭から）。更新したときに新しいサイトだけを加えるために使う */
    private static final int V1_DEFAULTS = 12;

    private static final class Feed {
        String url;
        String title;
        String cat;
        Feed(String url, String title, String cat) { this.url = url; this.title = title; this.cat = cat; }
    }

    private final List<Feed> feeds = new ArrayList<>();
    private final List<String> categories = new ArrayList<>(); // 表示する順。「追加したサイト」は常に最後
    private final List<Feeds.Item> items = new ArrayList<>();   // 新しい順
    private final List<Feeds.Item> shown = new ArrayList<>();   // 絞り込み後に一覧に出すもの
    private final Set<String> readLinks = new LinkedHashSet<>();

    /** おすすめサイトの一覧（自動で集めたカテゴリと RSS）。7日ごとに GitHub から読み直す */
    private Catalog catalog = new Catalog();
    private static final long CATALOG_CHECK_MS = 7L * 24 * 60 * 60 * 1000;
    /**
     * 「すべて」を表示しているときに混ぜる、登録していないカテゴリ（おすすめサイトの一覧から更新のたびに1つ選ぶ）。
     * discoveryItems はそのカテゴリのサイトの記事で、登録したサイトの記事（items）とは別に持つ
     */
    private String discoveryCat = null;
    private final List<Feeds.Item> discoveryItems = new ArrayList<>();
    private static final int MAX_DISCOVERY = 300;
    private static final int DISCOVERY_EVERY = 4;
    private final java.util.Random random = new java.util.Random();
    /** 絞り込み。null はすべて、"cat:カテゴリ名" はカテゴリ、それ以外はサイトの RSS の URL */
    private String filter = null;
    private int fontLevel = FONT_DEFAULT;

    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean refreshing = false;

    /** 本文と人気記事の HTML。同じ記事をもう一度開いたときに読み込み直さないために持っておく */
    private final Map<String, Shown> articleCache = new LinkedHashMap<String, Shown>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Shown> e) { return size() > 30; }
    };

    /** 記事の画面に表示する内容 */
    private static final class Shown {
        String notice;  // 本文の前に太字で出すお知らせ（読み込み中・取り出せなかったときなど）。なければ null
        String html = ""; // Extractor が作った本文の HTML
        List<Extractor.Section> related = new ArrayList<>();

        static Shown notice(String s) {
            Shown r = new Shown();
            r.notice = s;
            return r;
        }
    }
    private int articleRequest = 0;
    /** 記事の中の人気記事から開いたときの、前の記事。戻るボタンで順に戻る */
    private final List<Feeds.Item> articleHistory = new ArrayList<>();

    // 4つの画面
    private View listScreen, articleScreen, browserScreen, settingsScreen;
    private ListView listView;
    private ItemAdapter adapter;
    // 色とフォント。設定の「配色」と「フォント」で切り替え、切り替えたら画面を作り直す
    private Look P = Look.EINK;
    private Typeface fontRegular = Typeface.DEFAULT;
    private Typeface fontBold = Typeface.DEFAULT_BOLD;
    private boolean simpleFont = false;
    /** 一覧の下の帯の「フィルタ」ボタン（表示しているサイト・カテゴリの名前を出す）と「更新」ボタン（更新中の進み具合を出す） */
    private IconPill filterBtn;
    private ProgressButton refreshBtn;
    /**
     * フィルタのボタンの幅（固定）。名前の長さで幅が変わらないように、名前を出せる最大の幅にする。
     * アイコンの左右 10.5dp ずつ・アイコン 23dp・名前の前後 10dp・名前 150dp の合計
     */
    private static final int FILTER_WIDTH_DP = 204;
    // 記事の画面。一覧と同じ TextView で、タイトル・日時とサイト名・本文・人気記事を縦に並べる
    private ScrollView articleScroll;
    private TextView artTitle, artMeta, artBody, artRelated;
    private View artRelatedLine;
    private FrameLayout browserHolder;
    private WebView browser;
    private LinearLayout settingsRows;
    private EditText feedInput;

    private Feeds.Item currentItem;
    private Shown currentShown; // 表示中の記事の内容（文字の大きさを変えたときに描き直すため）
    private String injectJs = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        P = "color".equals(sp.getString("look", "eink")) ? Look.COLOR : Look.EINK;
        simpleFont = "simple".equals(sp.getString("fontStyle", "standard"));
        if (simpleFont) {
            Typeface r = Look.simpleFont(400);
            Typeface b = Look.simpleFont(700);
            if (r != null && b != null) {
                fontRegular = r;
                fontBold = b;
            }
        }
        getWindow().setStatusBarColor(P.card);
        getWindow().setNavigationBarColor(P.card);
        // 状態表示の文字を黒にする（地が白いため）
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        injectJs = readAsset("eink.js");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(P.card);
        listScreen = buildListScreen();
        articleScreen = buildArticleScreen();
        browserScreen = buildBrowserScreen();
        settingsScreen = buildSettingsScreen();
        for (View v : screens()) {
            root.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        setContentView(root);
        applyFonts(root);

        loadCatalog();
        loadState();
        applyFilter();
        updateCatalog();
        // 配色やフォントを切り替えて画面を作り直したときは、設定の画面に戻す
        if (savedInstanceState != null && "settings".equals(savedInstanceState.getString("screen"))) {
            openSettings();
            return;
        }
        show(listScreen);

        long last = sp.getLong("lastRefresh", 0);
        if (savedInstanceState == null && System.currentTimeMillis() - last > AUTO_REFRESH_MS) refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (settingsScreen != null && settingsScreen.getVisibility() == View.VISIBLE) out.putString("screen", "settings");
    }

    private View[] screens() {
        return new View[]{listScreen, articleScreen, browserScreen, settingsScreen};
    }

    // ================= 一覧の画面 =================

    private View buildListScreen() {
        listView = new ListView(this);
        listView.setBackgroundColor(P.card);
        listView.setDivider(new ColorDrawable(P.rule));
        listView.setDividerHeight(dp(1));
        // 押したときに灰色の色が付かないようにする（電子ペーパーで汚く見えるため）
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setCacheColorHint(P.card);
        listView.setVerticalFadingEdgeEnabled(false);
        listView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new ItemAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            articleHistory.clear();
            openArticle(shown.get(position));
        });

        TextView empty = new TextView(this);
        empty.setText("記事がありません。\n下の更新ボタンを押すと、登録したサイトの RSS から記事を集めます。");
        empty.setTextColor(P.text);
        empty.setTextSize(16);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(24), dp(24), dp(24));

        FrameLayout body = new FrameLayout(this);
        body.addView(listView);
        body.addView(empty);
        listView.setEmptyView(empty);

        // 左端に「設定」、右に左から「一番上へ」「フィルタ（アイコンと表示中の名前）」「更新」を置く。
        // 上には帯を置かず、一覧を画面の上端まで表示する
        View settings = roundButton(R.drawable.ic_settings, "設定", false, v -> openSettings());
        View top = roundButton(R.drawable.ic_top, "一覧の一番上へ", false, v -> listView.setSelection(0));
        filterBtn = new IconPill(R.drawable.ic_filter, "表示するサイトを選ぶ", v -> chooseFilter());
        filterBtn.setFixedWidth(FILTER_WIDTH_DP);
        refreshBtn = new ProgressButton(R.drawable.ic_refresh, "更新", v -> refresh());
        return screen(body, bottomBar(new View[]{settings}, new View[]{top, filterBtn, refreshBtn}));
    }

    private class ItemAdapter extends BaseAdapter {
        private final SimpleDateFormat fmt = new SimpleDateFormat("M/d HH:mm", Locale.JAPAN);

        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            LinearLayout row;
            TextView title, meta;
            if (convert == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                title = new TextView(MainActivity.this);
                title.setTextColor(P.text);
                title.setLineSpacing(0, 1.15f);
                meta = new TextView(MainActivity.this);
                meta.setTextColor(P.sub);
                meta.setTypeface(fontRegular);
                meta.setSingleLine(true);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                meta.setPadding(0, dp(4), 0, 0);
                row.addView(title);
                row.addView(meta);
            } else {
                row = (LinearLayout) convert;
                title = (TextView) row.getChildAt(0);
                meta = (TextView) row.getChildAt(1);
            }
            Feeds.Item it = shown.get(i);
            boolean read = readLinks.contains(it.link);
            title.setTextSize(FONT_TITLE_SP[fontLevel]);
            meta.setTextSize(FONT_META_SP[fontLevel]);
            title.setText(it.title);
            // 未読は太字、既読は細字にし、日時・サイト名の後ろに「既読」と書く（灰色は電子ペーパーで見づらいため使わない）
            title.setTypeface(read ? fontRegular : fontBold);
            meta.setText(metaText(it, fmt) + (read ? "　既読" : ""));
            return row;
        }
    }

    private Feed feedOf(String url) {
        for (Feed f : feeds) if (f.url.equals(url)) return f;
        return null;
    }

    private String siteName(Feeds.Item it) {
        Feed f = feedOf(it.feedUrl);
        if (f != null && !f.title.isEmpty()) return f.title;
        Catalog.Site s = catalog.find(it.feedUrl);
        if (s != null) return s.title;
        return it.site == null ? "" : it.site;
    }

    /** 記事のカテゴリ。登録したサイトはそのカテゴリ、登録していないサイトはおすすめサイトの一覧のカテゴリ */
    private String categoryOf(Feeds.Item it) {
        Feed f = feedOf(it.feedUrl);
        if (f != null) return f.cat;
        Catalog.Site s = catalog.find(it.feedUrl);
        return s != null ? s.cat : "";
    }

    /** 記事のタイトルの下に出す「日時　カテゴリ　サイト名」。分からないものは飛ばす */
    private String metaText(Feeds.Item it, SimpleDateFormat fmt) {
        StringBuilder sb = new StringBuilder();
        for (String s : new String[]{it.time > 0 ? fmt.format(new Date(it.time)) : "", categoryOf(it), siteName(it)}) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append("　");
            sb.append(s);
        }
        return sb.toString();
    }

    private boolean matchesFilter(Feeds.Item it) {
        if (filter == null) return true;
        if (filter.startsWith("cat:")) {
            Feed f = feedOf(it.feedUrl);
            return f != null && filter.substring(4).equals(f.cat);
        }
        return filter.equals(it.feedUrl);
    }

    private void applyFilter() {
        if (filter != null) {
            boolean exists = false;
            for (Feed f : feeds) {
                if (filter.equals(f.url) || filter.equals("cat:" + f.cat)) { exists = true; break; }
            }
            if (!exists) filter = null;
        }
        shown.clear();
        for (Feeds.Item it : items) if (matchesFilter(it)) shown.add(it);
        // 「すべて」のときは、登録していないカテゴリの記事を、登録したサイトの記事 DISCOVERY_EVERY 件ごとに1件ずつ新しい順に挟む。
        // 日時の順に混ぜると、更新の多いサイトの記事に埋もれて目に入らないため
        if (filter == null && !discoveryItems.isEmpty()) {
            Set<String> links = new HashSet<>();
            for (Feeds.Item it : items) links.add(it.link);
            List<Feeds.Item> extra = new ArrayList<>();
            for (Feeds.Item it : discoveryItems) {
                if (!links.contains(it.link) && feedOf(it.feedUrl) == null) extra.add(it);
            }
            List<Feeds.Item> mixed = new ArrayList<>();
            int e = 0;
            for (int i = 0; i < shown.size(); i++) {
                mixed.add(shown.get(i));
                if ((i + 1) % DISCOVERY_EVERY == 0 && e < extra.size()) mixed.add(extra.get(e++));
            }
            while (e < extra.size()) mixed.add(extra.get(e++));
            shown.clear();
            shown.addAll(mixed);
        }
        String label = "すべて";
        if (filter != null && filter.startsWith("cat:")) {
            label = filter.substring(4);
        } else if (filter != null) {
            Feed f = feedOf(filter);
            if (f != null) label = f.title;
        }
        filterBtn.setLabel(label);
        adapter.notifyDataSetChanged();
    }

    /** サイト選択で、サイトの一覧を開いているカテゴリ */
    private final Set<String> expandedCats = new HashSet<>();

    /**
     * 表示するものを選ぶ一覧を開く。カテゴリの行は、名前を押すとそのカテゴリのすべてを表示し、
     * 右端のボタンを押すとその中のサイトの一覧を開閉する。開閉の状態は次に開いたときも保つ。
     */
    private void chooseFilter() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(P.card);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setView(scroll)
                .create();
        renderFilterRows(rows, dialog);
        // 片手で持ったまま親指で押せるよう、一覧は画面の下端に寄せて表示する。
        // 一覧が伸びたときは上に向かって伸びる
        dialog.getWindow().setGravity(Gravity.BOTTOM);
        dialog.show();
    }

    private void renderFilterRows(LinearLayout rows, AlertDialog dialog) {
        rows.removeAllViews();
        rows.addView(filterRow("すべてのサイト", null, 0, true, null, dialog));
        for (String cat : categories) {
            List<Feed> in = new ArrayList<>();
            for (Feed f : feeds) if (cat.equals(f.cat)) in.add(f);
            if (in.isEmpty()) continue;
            boolean open = expandedCats.contains(cat);
            rows.addView(line(P.rule), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            View toggle = roundButton(open ? R.drawable.ic_expand : R.drawable.ic_collapsed,
                    open ? "サイトの一覧を閉じる" : "サイトの一覧を開く", false, v -> {
                        if (!expandedCats.remove(cat)) expandedCats.add(cat);
                        saveExpanded();
                        renderFilterRows(rows, dialog);
                    });
            rows.addView(filterRow(cat + "（" + in.size() + "）", "cat:" + cat, 0, true, toggle, dialog));
            if (!open) continue;
            for (Feed f : in) rows.addView(filterRow(f.title, f.url, 28, false, null, dialog));
        }
        applyFonts(rows);
    }

    /**
     * サイト選択の1行。押すと value で絞り込んで閉じる。選んでいる行は地の色を変える（E-ink は黒地に白文字）。
     * indent はサイトの行を字下げする幅（dp）、toggle は右端に置く開閉ボタン。
     */
    private View filterRow(String label, String value, int indent, boolean bold, View toggle, AlertDialog dialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean sel = value == null ? filter == null : value.equals(filter);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(16);
        t.setTypeface(bold ? fontBold : fontRegular);
        t.setTextColor(sel ? P.onSel : P.text);
        t.setBackgroundColor(sel ? P.selBg : P.card);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMinHeight(dp(52));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16 + indent), 0, dp(12), 0);
        t.setOnClickListener(v -> {
            filter = value;
            applyFilter();
            saveState();
            listView.setSelection(0);
            dialog.dismiss();
        });
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (toggle != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
            lp.setMargins(dp(8), dp(6), dp(12), dp(6));
            row.addView(toggle, lp);
        }
        return row;
    }

    private void saveExpanded() {
        JSONArray arr = new JSONArray();
        for (String c : expandedCats) arr.put(c);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("expanded", arr.toString()).apply();
    }

    /**
     * 登録したすべてのサイトの RSS を同時に読み、記事一覧に新しい記事を加える。
     * あわせて、おすすめサイトの一覧から登録していないカテゴリを1つ選び、そのサイトの RSS も読む
     * （「すべて」の一覧に混ぜて、新しいサイトを見つけられるようにするため）
     */
    private void refresh() {
        if (refreshing) return;
        String nextCat = pickDiscoveryCat();
        Set<String> discoverUrls = new HashSet<>();
        final List<Feed> targets = new ArrayList<>(feeds);
        Catalog.Category cc = nextCat == null ? null : catalog.category(nextCat);
        if (cc != null) {
            for (Catalog.Site s : cc.sites) {
                if (feedOf(s.url) != null || !discoverUrls.add(s.url)) continue;
                targets.add(new Feed(s.url, s.title, s.cat));
            }
        }
        if (targets.isEmpty()) {
            toast("サイトが登録されていません。設定で追加してください");
            return;
        }
        refreshing = true;
        final int[] done = {0};
        final List<Feeds.Item> got = new ArrayList<>();
        final List<Feeds.Item> gotDiscovery = new ArrayList<>();
        final List<String> failed = new ArrayList<>();
        refreshBtn.setLabel("0/" + targets.size());
        for (Feed f : targets) {
            final boolean discovery = discoverUrls.contains(f.url);
            pool.execute(() -> {
                Feeds.Result r = null;
                try {
                    r = Feeds.fetch(f.url);
                } catch (Exception ignored) { }
                final Feeds.Result res = r;
                main.post(() -> {
                    done[0]++;
                    if (discovery) {
                        // 登録していないサイトは、読めなくても知らせない
                        if (res != null) gotDiscovery.addAll(res.items);
                    } else if (res == null) {
                        failed.add(f.title);
                    } else {
                        got.addAll(res.items);
                        if (f.title.isEmpty() && res.siteTitle != null) f.title = res.siteTitle;
                    }
                    refreshBtn.setLabel(done[0] + "/" + targets.size());
                    if (done[0] == targets.size()) finishRefresh(got, failed, nextCat, gotDiscovery);
                });
            });
        }
    }

    private void finishRefresh(List<Feeds.Item> got, List<String> failed, String nextCat, List<Feeds.Item> gotDiscovery) {
        refreshing = false;
        refreshBtn.setLabel(null);
        int added = mergeItems(got);
        // 選んだカテゴリの記事が1件も読めなかったときは、前に選んだカテゴリの記事を残す
        boolean newDiscovery = nextCat != null && !gotDiscovery.isEmpty();
        if (newDiscovery) setDiscovery(nextCat, gotDiscovery);
        saveState();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong("lastRefresh", System.currentTimeMillis()).apply();
        applyFilter();
        String msg = "新着 " + added + " 件";
        if (newDiscovery) msg += "\n「" + nextCat + "」の記事を混ぜました";
        if (!failed.isEmpty()) msg += "\n読み込めなかったサイト：" + TextUtils.join("、", failed);
        toast(msg);
    }

    /**
     * おすすめサイトの一覧から、登録していないカテゴリを1つ選ぶ。同じ名前のカテゴリがあるもの、
     * 中のサイトを1つでも登録しているものは外す。前回と同じカテゴリはなるべく選ばない。なければ null
     */
    private String pickDiscoveryCat() {
        List<String> cand = new ArrayList<>();
        for (Catalog.Category c : catalog.categories) {
            if (categories.contains(c.name)) continue;
            boolean registered = false;
            for (Catalog.Site s : c.sites) {
                if (feedOf(s.url) != null) { registered = true; break; }
            }
            if (!registered) cand.add(c.name);
        }
        if (cand.size() > 1) cand.remove(discoveryCat);
        return cand.isEmpty() ? null : cand.get(random.nextInt(cand.size()));
    }

    /** 「すべて」に混ぜるカテゴリと記事を入れ替える */
    private void setDiscovery(String cat, List<Feeds.Item> got) {
        discoveryCat = cat;
        discoveryItems.clear();
        Set<String> known = new HashSet<>();
        long now = System.currentTimeMillis();
        for (Feeds.Item it : got) {
            if (!known.add(it.link)) continue;
            if (it.time <= 0) it.time = now;
            discoveryItems.add(it);
        }
        Collections.sort(discoveryItems, (a, b) -> Long.compare(b.time, a.time));
        while (discoveryItems.size() > MAX_DISCOVERY) discoveryItems.remove(discoveryItems.size() - 1);
    }

    /** 「すべて」に混ぜていた記事のうち、登録したサイトのものを、登録したサイトの記事に移す */
    private void moveDiscoveryToItems() {
        List<Feeds.Item> moved = new ArrayList<>();
        for (Feeds.Item it : discoveryItems) if (feedOf(it.feedUrl) != null) moved.add(it);
        if (moved.isEmpty()) return;
        discoveryItems.removeAll(moved);
        mergeItems(moved);
    }

    /** 取得した記事を一覧に加える。加えた件数を返す */
    private int mergeItems(List<Feeds.Item> got) {
        Set<String> known = new HashSet<>();
        for (Feeds.Item it : items) known.add(it.link);
        long now = System.currentTimeMillis();
        int added = 0;
        for (Feeds.Item it : got) {
            if (known.contains(it.link)) continue;
            if (it.time <= 0) it.time = now;
            known.add(it.link);
            items.add(it);
            added++;
        }
        // 登録を外したサイトの記事は消す
        Set<String> urls = new HashSet<>();
        for (Feed f : feeds) urls.add(f.url);
        items.removeIf(it -> !urls.contains(it.feedUrl));
        Collections.sort(items, (a, b) -> Long.compare(b.time, a.time));
        while (items.size() > MAX_ITEMS) items.remove(items.size() - 1);
        return added;
    }

    // ================= 記事の画面 =================

    private View buildArticleScreen() {
        articleScroll = new ScrollView(this);
        articleScroll.setBackgroundColor(P.card);
        articleScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        articleScroll.setVerticalFadingEdgeEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(12), dp(16), dp(40));
        articleScroll.addView(col);

        // タイトルと「日時　サイト名」は、一覧の行と同じ形（太字のタイトルの下に小さい文字）にする
        artTitle = new TextView(this);
        artTitle.setTextColor(P.text);
        artTitle.setTypeface(fontBold);
        artTitle.setLineSpacing(0, 1.15f);
        col.addView(artTitle);
        artMeta = new TextView(this);
        artMeta.setTextColor(P.sub);
        artMeta.setPadding(0, dp(4), 0, dp(10));
        col.addView(artMeta);
        col.addView(line(P.border), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        artBody = articleText();
        artBody.setPadding(0, dp(12), 0, 0);
        col.addView(artBody);

        // 人気記事・注目記事は太い線の下にまとめる
        artRelatedLine = line(P.border);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2));
        llp.setMargins(0, dp(32), 0, 0);
        col.addView(artRelatedLine, llp);
        artRelated = articleText();
        artRelated.setPadding(0, dp(12), 0, 0);
        col.addView(artRelated);

        // 右に左から「一番上へ」、少しあけて「E-ink ブラウザで表示」「外部ブラウザで表示」を置く
        View top = roundButton(R.drawable.ic_top, "一番上へ", false, v -> articleScroll.scrollTo(0, 0));
        View inner = roundButton(R.drawable.ic_globe, "E-ink ブラウザで表示", false,
                v -> { if (currentItem != null) openBrowser(currentItem.link); });
        View outer = roundButton(R.drawable.ic_external, "外部ブラウザで表示", false,
                v -> { if (currentItem != null) openExternal(currentItem.link); });
        return screen(articleScroll, bottomBar(new View[0], new View[]{top, null, inner, outer}));
    }

    /** 本文用の TextView。リンクをタップできるようにし、押したときに色が付かないようにする */
    private TextView articleText() {
        TextView t = new TextView(this);
        t.setTextColor(P.text);
        t.setLinkTextColor(P.accent);
        t.setHighlightColor(Color.TRANSPARENT);
        t.setLineSpacing(0, 1.5f);
        t.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        return t;
    }

    /** 人気記事のリンク先が登録したサイトなら、そのサイトの RSS の URL を返す（一覧にサイト名を出すため） */
    private String feedUrlForHost(String host) {
        if (host == null) return "";
        for (Feed f : feeds) {
            String h = Uri.parse(f.url).getHost();
            if (host.equals(h)) return f.url;
        }
        return "";
    }

    /** 本文の下の人気記事・注目記事は、本文だけを表示する画面で開く。戻るボタンで今の記事に戻る */
    private void openRelated(String url, String title) {
        Feeds.Item it = new Feeds.Item();
        it.link = url;
        it.title = title;
        Uri target = Uri.parse(url);
        it.site = target.getHost() == null ? "" : target.getHost();
        it.feedUrl = feedUrlForHost(target.getHost());
        if (currentItem != null) articleHistory.add(currentItem);
        openArticle(it);
    }

    private void openArticle(Feeds.Item it) {
        currentItem = it;
        readLinks.remove(it.link);
        readLinks.add(it.link);
        while (readLinks.size() > MAX_READ) readLinks.remove(readLinks.iterator().next());
        saveRead();
        adapter.notifyDataSetChanged();
        show(articleScreen);

        Shown cached = articleCache.get(it.link);
        if (cached != null) {
            showArticle(it, cached);
            return;
        }
        showArticle(it, Shown.notice("読み込み中…"));
        final int req = ++articleRequest;
        pool.execute(() -> {
            Shown result;
            try {
                Extractor.Article a = Extractor.fetch(it.link);
                result = new Shown();
                result.html = a.html;
                result.related = a.related;
                if (a.chars < 100) {
                    result.notice = "本文を取り出せませんでした。下の内部ブラウザか外部ブラウザのボタンで元のページを開けます。";
                }
            } catch (Exception e) {
                result = null;
            }
            final Shown r = result;
            main.post(() -> {
                if (r != null) articleCache.put(it.link, r);
                if (req != articleRequest || currentItem != it) return;
                showArticle(it, r != null ? r : Shown.notice("記事を読み込めませんでした。\n"
                        + "通信状態を確かめてから、一覧からもう一度開くか、下のブラウザのボタンで元のページを開いてください。"));
            });
        });
    }

    private void showArticle(Feeds.Item it, Shown shown) {
        currentShown = shown;
        SimpleDateFormat fmt = new SimpleDateFormat("M/d HH:mm", Locale.JAPAN);
        artTitle.setTextSize(FONT_TITLE_SP[fontLevel]);
        artTitle.setText(it.title == null ? "" : it.title);
        artMeta.setTextSize(FONT_META_SP[fontLevel]);
        artMeta.setText(metaText(it, fmt));

        android.text.SpannableStringBuilder body = new android.text.SpannableStringBuilder();
        if (shown.notice != null) {
            body.append(shown.notice);
            body.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, body.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!shown.html.isEmpty()) body.append("\n\n");
        }
        body.append(ArticleRenderer.render(shown.html, this::openBrowser, P.sub, P.accent, P.border));
        artBody.setTextSize(FONT_BODY_SP[fontLevel]);
        artBody.setText(body);

        boolean hasRelated = !shown.related.isEmpty();
        artRelatedLine.setVisibility(hasRelated ? View.VISIBLE : View.GONE);
        artRelated.setVisibility(hasRelated ? View.VISIBLE : View.GONE);
        if (hasRelated) {
            artRelated.setTextSize(FONT_BODY_SP[fontLevel]);
            artRelated.setText(relatedText(shown.related));
        }
        articleScroll.scrollTo(0, 0);
    }

    /** 元のページにあった人気記事・注目記事などの一覧。見出しを太字にし、記事のタイトルを「・」付きのリンクで並べる */
    private CharSequence relatedText(List<Extractor.Section> sections) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (Extractor.Section s : sections) {
            if (sb.length() > 0) sb.append("\n\n");
            int st = sb.length();
            sb.append(s.title);
            sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), st, sb.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            for (String[] l : s.links) {
                sb.append("\n・");
                int ls = sb.length();
                sb.append(l[1]);
                final String url = l[0], title = l[1];
                sb.setSpan(new ArticleRenderer.LinkSpan(url, u -> openRelated(url, title), P.accent), ls, sb.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }

    /** 記事の画面で戻るボタンを押したとき。人気記事から開いた記事なら前の記事に、そうでなければ一覧に戻る */
    private void articleBack() {
        if (!articleHistory.isEmpty()) {
            Feeds.Item prev = articleHistory.remove(articleHistory.size() - 1);
            openArticle(prev);
            return;
        }
        articleRequest++;
        currentItem = null;
        currentShown = null;
        artBody.setText("");
        artRelated.setText("");
        show(listScreen);
    }

    private void openExternal(String url) {
        if (url == null) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("外部ブラウザを開けませんでした");
        }
    }

    // ================= ブラウザの画面 =================

    private View buildBrowserScreen() {
        browserHolder = new FrameLayout(this);
        browserHolder.setBackgroundColor(Color.WHITE);
        // 右端に「外部ブラウザで表示」、その左に少しあけて「一番上へ」。前のページや記事へは端末の戻るボタンで戻る
        View top = roundButton(R.drawable.ic_top, "一番上へ", false, v -> {
            if (browser == null) return;
            browser.scrollTo(0, 0);
            browser.evaluateJavascript("window.scrollTo(0,0);", null);
        });
        View outer = roundButton(R.drawable.ic_external, "外部ブラウザで表示", false,
                v -> { if (browser != null) openExternal(browser.getUrl()); });
        return screen(browserHolder, bottomBar(new View[0], new View[]{top, null, outer}));
    }

    /** 元のページを、文字を黒・背景を白にして画像を消すブラウザで開く。開くたびに WebView を作り直す */
    private void openBrowser(String url) {
        if (browser != null) {
            browserHolder.removeView(browser);
            browser.destroy();
        }
        browser = createBrowserView();
        browserHolder.addView(browser, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        browser.loadUrl(url);
        show(browserScreen);
    }

    private void browserBack() {
        if (browser != null && browser.canGoBack()) browser.goBack();
        else closeBrowser();
    }

    private void closeBrowser() {
        if (browser != null) {
            browserHolder.removeView(browser);
            browser.destroy();
            browser = null;
        }
        show(currentItem != null ? articleScreen : listScreen);
    }

    private WebView createBrowserView() {
        WebView w = new WebView(this);
        w.setBackgroundColor(Color.WHITE);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // 画像をネットワークから読み込まない（通信量と描画の手間を減らす）
        s.setBlockNetworkImage(true);
        s.setLoadsImagesAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, false);
        }
        // ページの読み込み開始時点でCSSを入れ、色付きの画面が一瞬表示されるのを防ぐ
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(w, injectJs, Collections.singleton("*"));
        }
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, request.getUrl()));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return blockedResponse(request);
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                view.evaluateJavascript(injectJs, null);
                applyTextZoom(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(injectJs, null);
                applyTextZoom(view);
            }
        });
        return w;
    }

    // 動画・音声ファイルの拡張子
    private static final java.util.regex.Pattern MEDIA_EXT = java.util.regex.Pattern.compile(
            "\\.(mp4|m4v|webm|mov|mkv|avi|m3u8|mpd|ts|m4s|mp3|m4a|aac|ogg|oga|opus|wav|flac)$",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * 読み込まないリクエストなら空の応答を返す。読み込むものは null を返す。
     * ・埋め込み枠（iframe）の中のページ：メインのページ以外で HTML を要求するもの
     * ・動画・音声：拡張子で判定するもの、または途中から読む指定（Range）があるもの
     */
    private static WebResourceResponse blockedResponse(WebResourceRequest request) {
        if (request.isForMainFrame()) return null;
        Map<String, String> h = request.getRequestHeaders();
        String accept = "";
        String dest = "";
        boolean range = false;
        for (Map.Entry<String, String> e : h.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            if (k.equals("accept")) accept = e.getValue();
            else if (k.equals("sec-fetch-dest")) dest = e.getValue();
            else if (k.equals("range")) range = true;
        }
        boolean frame = dest.equals("iframe") || dest.equals("frame") || accept.startsWith("text/html");
        String path = request.getUrl().getPath();
        boolean media = dest.equals("video") || dest.equals("audio") || dest.equals("track")
                || range || (path != null && MEDIA_EXT.matcher(path).find());
        if (!frame && !media) return null;
        WebResourceResponse r = new WebResourceResponse(frame ? "text/html" : "application/octet-stream",
                "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
        if (!frame) r.setStatusCodeAndReasonPhrase(204, "No Content");
        return r;
    }

    // ページがスマホ向けかどうかを調べるJS。スマホ向けのページは
    // <meta name="viewport" content="width=device-width"> を指定している
    private static final String IS_MOBILE_JS =
            "(function(){var m=document.querySelector('meta[name=viewport]');"
                    + "return !!(m&&/width\\s*=\\s*device-width|initial-scale\\s*=\\s*1/i.test(m.content||''));})()";

    /** PC向けのページは文字を150％、スマホ向けのページは100％を基準にし、設定した文字の大きさの倍率をかける */
    private void applyTextZoom(WebView view) {
        view.evaluateJavascript(IS_MOBILE_JS, result -> {
            int base = "true".equals(result) ? 100 : 150;
            int zoom = Math.round(base * FONT_SCALE[fontLevel]);
            WebSettings s = view.getSettings();
            if (s.getTextZoom() != zoom) s.setTextZoom(zoom);
        });
    }

    // ================= 設定の画面 =================

    /**
     * 設定の画面。カレンダーの設定と同じく、上に「設定」の見出し、その下に灰色の小見出しと角の丸い枠を並べ、
     * 下の帯の右端に閉じるボタンを置く。
     */
    private View buildSettingsScreen() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(P.bg);
        TextView header = new TextView(this);
        header.setText("設定");
        header.setTextColor(P.text);
        header.setTextSize(16);
        header.setPadding(dp(16), dp(16), dp(16), dp(10));
        col.addView(header, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(P.bg);
        settingsRows = new LinearLayout(this);
        settingsRows.setOrientation(LinearLayout.VERTICAL);
        settingsRows.setPadding(dp(10), 0, dp(10), dp(16));
        scroll.addView(settingsRows);
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        feedInput = new EditText(this);
        feedInput.setSingleLine(true);
        feedInput.setTextColor(P.text);
        feedInput.setHintTextColor(P.sub);
        feedInput.setHint("RSS またはサイトの URL");
        feedInput.setTextSize(14);
        feedInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        feedInput.setBackground(null);
        feedInput.setPadding(0, dp(4), 0, dp(4));
        feedInput.setOnEditorActionListener((v, id, e) -> { addFeed(); return true; });

        View close = roundButton(R.drawable.ic_close, "閉じる", false, v -> closeSettings());
        return screen(col, bottomBar(new View[0], new View[]{close}));
    }

    private void openSettings() {
        renderSettings();
        show(settingsScreen);
    }

    private void closeSettings() {
        hideKeyboard();
        // 登録を外したサイトの記事を一覧から消す
        mergeItems(new ArrayList<>());
        saveState();
        applyFilter();
        show(listScreen);
        // おすすめのサイトから追加したサイトの記事を読み込む
        if (catalogAdded) {
            catalogAdded = false;
            refresh();
        }
    }

    private void renderSettings() {
        settingsRows.removeAllViews();

        settingsRows.addView(sectionLabel("配色"));
        LinearLayout look = panel();
        look.addView(choice("カラー（普通のスマホ向け）", null, !P.eink, v -> setLook(false)));
        look.addView(divider());
        look.addView(choice("E-ink（白黒）", null, P.eink, v -> setLook(true)));
        settingsRows.addView(look);

        settingsRows.addView(sectionLabel("フォント"));
        LinearLayout font = panel();
        font.addView(choice("標準", "端末のフォント", !simpleFont, v -> setFontStyle(false)));
        font.addView(divider());
        font.addView(choice("シンプル", "E-ink カレンダーと同じフォント", simpleFont, v -> setFontStyle(true)));
        settingsRows.addView(font);

        // 文字の大きさ。枠の中に大きさの違う「あ」を5つ並べ、選んでいるものを強調色で塗る
        settingsRows.addView(sectionLabel("文字の大きさ"));
        LinearLayout sizes = panel();
        sizes.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < FONT_BODY_SP.length; i++) {
            final int level = i;
            if (i > 0) sizes.addView(line(P.rule), new LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT));
            TextView b = new TextView(this);
            b.setText("あ");
            b.setGravity(Gravity.CENTER);
            b.setTextSize(12 + i * 3);
            boolean sel = i == fontLevel;
            b.setTextColor(sel ? P.onAccent : P.text);
            b.setBackgroundColor(sel ? P.accent : P.card);
            b.setMinHeight(dp(52));
            b.setOnClickListener(v -> setFontLevel(level));
            sizes.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        settingsRows.addView(sizes);

        // カテゴリとサイト。押したカテゴリの下に、そのカテゴリのサイトの一覧を開く（開くのは1つだけ）。
        // 枠の最後にカテゴリの追加の行を置く
        settingsRows.addView(sectionLabel("カテゴリとサイト"));
        LinearLayout cats = panel();
        boolean firstRow = true;
        for (String cat : categories) {
            if (!firstRow) cats.addView(divider());
            firstRow = false;
            cats.addView(categoryRow(cat));
            if (!cat.equals(settingsCat)) continue;
            boolean any = false;
            for (Feed f : new ArrayList<>(feeds)) {
                if (!cat.equals(f.cat)) continue;
                any = true;
                cats.addView(divider());
                cats.addView(feedRow(f));
            }
            if (!any) {
                cats.addView(divider());
                TextView t = new TextView(this);
                t.setText("このカテゴリにはサイトがありません。サイトの「移動」ボタンで入れるか、下の「サイトを追加」から追加してください。");
                t.setTextColor(P.sub);
                t.setTextSize(13);
                t.setPadding(dp(40), dp(12), dp(14), dp(12));
                cats.addView(t);
            }
        }
        cats.addView(divider());
        TextView addCat = new TextView(this);
        addCat.setText("＋ カテゴリを追加");
        addCat.setTextColor(P.accent);
        addCat.setTextSize(14);
        addCat.setPadding(dp(14), dp(14), dp(14), dp(14));
        addCat.setOnClickListener(v -> askNewCategory(null));
        cats.addView(addCat);
        settingsRows.addView(cats);

        // サイトの追加。枠の中に URL の入力欄と「追加」ボタンを並べる
        settingsRows.addView(sectionLabel("サイトを追加"));
        LinearLayout add = panel();
        add.setOrientation(LinearLayout.HORIZONTAL);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setPadding(dp(14), dp(6), dp(10), dp(6));
        if (feedInput.getParent() != null) ((ViewGroup) feedInput.getParent()).removeView(feedInput);
        add.addView(feedInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView addBtn = pill("追加", v -> addFeed());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        alp.setMargins(dp(8), 0, 0, 0);
        add.addView(addBtn, alp);
        settingsRows.addView(add);

        // おすすめのサイト。自動で集めた RSS をカテゴリごとに並べる。カテゴリの名前を押すとその下にサイトの一覧を開く
        if (!catalog.categories.isEmpty()) {
            String date = catalog.updated.isEmpty() ? "" : "（" + catalog.updated.replace('-', '/') + " 更新）";
            settingsRows.addView(sectionLabel("おすすめのサイト" + date));
            LinearLayout rec = panel();
            boolean first = true;
            for (Catalog.Category c : catalog.categories) {
                if (!first) rec.addView(divider());
                first = false;
                rec.addView(catalogCategoryRow(c));
                if (!c.name.equals(catalogOpen)) continue;
                for (Catalog.Site s : c.sites) {
                    rec.addView(divider());
                    rec.addView(catalogSiteRow(s));
                }
            }
            settingsRows.addView(rec);
        }

        applyFonts(settingsRows);
    }

    /** 設定画面で、おすすめのサイトの一覧を開いているカテゴリ。null はどれも開いていない */
    private String catalogOpen = null;
    /** 設定画面でおすすめのサイトを追加したか。追加したら、設定を閉じたときに更新する */
    private boolean catalogAdded = false;

    /**
     * おすすめのサイトのカテゴリの1行。左に開閉の矢印とカテゴリ名・登録済みの数／サイト数、
     * 右に「まとめて追加」ボタン（すべて登録済みなら「登録済み」の文字）を置く。
     */
    private View catalogCategoryRow(Catalog.Category c) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, dp(10), 0);
        boolean open = c.name.equals(catalogOpen);
        row.setBackgroundColor(open ? P.selBg : P.card);
        int registered = 0;
        for (Catalog.Site s : c.sites) if (feedOf(s.url) != null) registered++;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(8), dp(6));
        head.setMinimumHeight(dp(52));
        ImageView arrow = new ImageView(this);
        arrow.setImageResource(open ? R.drawable.ic_expand : R.drawable.ic_collapsed);
        arrow.setColorFilter(open ? P.onSel : P.sub);
        head.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView name = new TextView(this);
        name.setText(c.name + "（" + (registered > 0 ? registered + "/" : "") + c.sites.size() + "）");
        name.setTextColor(open ? P.onSel : P.text);
        name.setTextSize(14);
        name.setPadding(dp(8), 0, 0, 0);
        head.addView(name);
        head.setOnClickListener(v -> {
            catalogOpen = open ? null : c.name;
            renderSettings();
        });
        row.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (registered == c.sites.size()) {
            row.addView(registeredMark(open), smallButtonParams());
        } else {
            final int rest = c.sites.size() - registered;
            row.addView(pill("まとめて追加", v -> confirmAddCatalogCategory(c, rest)),
                    smallButtonParams());
        }
        return row;
    }

    /** おすすめのサイトの1行。字下げしてサイト名と URL を出し、右に「追加」ボタン（登録済みなら「登録済み」の文字）を置く */
    private View catalogSiteRow(Catalog.Site s) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(40), dp(10), dp(10), dp(10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(s.title);
        name.setTextColor(P.text);
        name.setTextSize(14);
        TextView url = new TextView(this);
        url.setText(s.url);
        url.setTextColor(P.sub);
        url.setTextSize(11);
        url.setSingleLine(true);
        url.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        texts.addView(url);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Feed f = feedOf(s.url);
        if (f != null) {
            row.addView(registeredMark(false), smallButtonParams());
        } else {
            row.addView(pill("追加", v -> chooseCategory("「" + s.title + "」を入れるカテゴリ",
                    cat -> addCatalogSites(java.util.Collections.singletonList(s), cat), null)), smallButtonParams());
        }
        return row;
    }

    /** 登録済みのサイト・カテゴリの右端に出す文字 */
    private TextView registeredMark(boolean onSel) {
        TextView t = new TextView(this);
        t.setText("登録済み");
        t.setTextSize(13);
        t.setTextColor(onSel ? P.onSel : P.sub);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), 0, dp(4), 0);
        return t;
    }

    /** おすすめのカテゴリを、同じ名前のカテゴリとして、まだ登録していないサイトごと追加する */
    private void confirmAddCatalogCategory(Catalog.Category c, int count) {
        boolean exists = categories.contains(c.name);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setMessage((exists ? "カテゴリ「" + c.name + "」に" : "カテゴリ「" + c.name + "」を作り、")
                        + "まだ登録していない " + count + " サイトを追加します。")
                .setPositiveButton("追加する", (d, w) -> {
                    if (!categories.contains(c.name)) {
                        int at = categories.indexOf(CAT_ADDED);
                        categories.add(at < 0 ? categories.size() : at, c.name);
                    }
                    addCatalogSites(c.sites, c.name);
                })
                .setNegativeButton("やめる", null)
                .show();
    }

    /** おすすめのサイトを、まだ登録していないものだけ cat に登録する */
    private void addCatalogSites(List<Catalog.Site> sites, String cat) {
        int n = 0;
        String last = "";
        for (Catalog.Site s : sites) {
            if (feedOf(s.url) != null) continue;
            feeds.add(new Feed(s.url, s.title, cat));
            last = s.title;
            n++;
        }
        if (n == 0) return;
        catalogAdded = true;
        moveDiscoveryToItems();
        saveState();
        renderSettings();
        toast((n == 1 ? "「" + last + "」" : n + " サイト") + "を「" + cat + "」に追加しました。\n設定を閉じると記事を読み込みます");
    }

    /** サイトの1行。カテゴリの行の下に字下げして表示し、右に「移動」「削除」ボタンを置く */
    private View feedRow(Feed f) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(40), dp(10), dp(10), dp(10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(f.title.isEmpty() ? f.url : f.title);
        name.setTextColor(P.text);
        name.setTextSize(14);
        TextView url = new TextView(this);
        url.setText(f.url);
        url.setTextColor(P.sub);
        url.setTextSize(11);
        url.setSingleLine(true);
        url.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        texts.addView(url);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView move = pill("移動", v -> chooseCategory("「" + f.title + "」の移動先", cat -> {
            f.cat = cat;
            saveState();
            renderSettings();
        }, null));
        row.addView(move, smallButtonParams());
        TextView del = pill("削除", v -> new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setMessage("「" + f.title + "」を登録から外します。このサイトの記事も一覧から消えます。")
                .setPositiveButton("外す", (d, w) -> {
                    feeds.remove(f);
                    saveState();
                    renderSettings();
                })
                .setNegativeButton("やめる", null)
                .show());
        row.addView(del, smallButtonParams());
        return row;
    }

    private LinearLayout.LayoutParams smallButtonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.setMargins(dp(6), 0, 0, 0);
        return lp;
    }

    /** 設定画面で、サイトの一覧を開いているカテゴリ。null はどれも開いていない */
    private String settingsCat = null;

    /**
     * カテゴリの1行。左に開閉の矢印とカテゴリ名・サイト数、右に「変更」「削除」ボタンを置く。
     * カテゴリ名を押すと、その下にサイトの一覧を開く（開いているときは閉じる）。開いている行は地の色を変える。
     */
    private View categoryRow(String cat) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, dp(10), 0);
        boolean open = cat.equals(settingsCat);
        row.setBackgroundColor(open ? P.selBg : P.card);
        int n = 0;
        for (Feed f : feeds) if (cat.equals(f.cat)) n++;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(8), dp(6));
        head.setMinimumHeight(dp(52));
        ImageView arrow = new ImageView(this);
        arrow.setImageResource(open ? R.drawable.ic_expand : R.drawable.ic_collapsed);
        arrow.setColorFilter(open ? P.onSel : P.sub);
        head.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView name = new TextView(this);
        name.setText(cat + "（" + n + "）");
        name.setTextColor(open ? P.onSel : P.text);
        name.setTextSize(14);
        name.setPadding(dp(8), 0, 0, 0);
        head.addView(name);
        head.setOnClickListener(v -> {
            settingsCat = open ? null : cat;
            renderSettings();
        });
        row.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 「追加したサイト」は、選ばなかったサイトの入れ先なので、名前の変更と削除をさせない
        if (!cat.equals(CAT_ADDED)) {
            final int count = n;
            row.addView(pill("変更", v -> askRenameCategory(cat)), smallButtonParams());
            row.addView(pill("削除", v -> new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setMessage("カテゴリ「" + cat + "」を削除します。"
                            + (count > 0 ? "\nこのカテゴリの " + count + " サイトは「" + CAT_ADDED + "」に移ります。" : ""))
                    .setPositiveButton("削除する", (d, w) -> deleteCategory(cat))
                    .setNegativeButton("やめる", null)
                    .show()), smallButtonParams());
        }
        return row;
    }

    /** 配色を切り替えて画面を作り直す。e が true なら E-ink（白黒）、false ならカラー */
    private void setLook(boolean e) {
        if (e == P.eink) return;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("look", e ? "eink" : "color").apply();
        saveState();
        recreate();
    }

    /** フォントを切り替えて画面を作り直す。simple が true なら E-ink カレンダーと同じフォント、false なら端末のフォント */
    private void setFontStyle(boolean simple) {
        if (simple == simpleFont) return;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("fontStyle", simple ? "simple" : "standard").apply();
        saveState();
        recreate();
    }

    /** カテゴリ名を入力し直す画面を開く。今の名前を入れた状態で開く */
    private void askRenameCategory(String cat) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(Color.BLACK);
        input.setText(cat);
        input.setSelection(cat.length());
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("カテゴリ名を変更")
                .setView(box)
                .setPositiveButton("変更", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { toast("カテゴリ名を入力してください"); return; }
                    if (name.equals(cat)) return;
                    if (categories.contains(name)) { toast("「" + name + "」はすでにあります"); return; }
                    renameCategory(cat, name);
                })
                .setNegativeButton("やめる", null)
                .show();
    }

    /** カテゴリ名を変え、そのカテゴリのサイト・開閉の状態・絞り込みも新しい名前に合わせる */
    private void renameCategory(String from, String to) {
        int i = categories.indexOf(from);
        if (i < 0) return;
        categories.set(i, to);
        for (Feed f : feeds) if (from.equals(f.cat)) f.cat = to;
        if (expandedCats.remove(from)) {
            expandedCats.add(to);
            saveExpanded();
        }
        if (("cat:" + from).equals(filter)) filter = "cat:" + to;
        if (from.equals(settingsCat)) settingsCat = to;
        saveState();
        renderSettings();
    }

    private void deleteCategory(String cat) {
        for (Feed f : feeds) if (cat.equals(f.cat)) f.cat = CAT_ADDED;
        categories.remove(cat);
        expandedCats.remove(cat);
        if (cat.equals(settingsCat)) settingsCat = null;
        saveExpanded();
        if (("cat:" + cat).equals(filter)) filter = null;
        saveState();
        renderSettings();
    }

    /**
     * 新しいカテゴリの名前を入力する画面を開く。追加したら then にカテゴリ名を渡す（then が null なら何もしない）。
     * 新しいカテゴリは「追加したサイト」の前に入れる。
     */
    private void askNewCategory(java.util.function.Consumer<String> then) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(Color.BLACK);
        input.setHint("カテゴリ名");
        input.setHintTextColor(Color.BLACK);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("カテゴリを追加")
                .setView(box)
                .setPositiveButton("追加", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { toast("カテゴリ名を入力してください"); return; }
                    if (categories.contains(name)) { toast("「" + name + "」はすでにあります"); return; }
                    int at = categories.indexOf(CAT_ADDED);
                    categories.add(at < 0 ? categories.size() : at, name);
                    saveState();
                    renderSettings();
                    if (then != null) then.accept(name);
                })
                .setNegativeButton("やめる", null)
                .show();
    }

    /**
     * カテゴリを選ぶ一覧を開く。最後の行の「新しいカテゴリを作る」を押すと、名前を入力して作ったカテゴリを選ぶ。
     * 選ばずに閉じたときは onCancel を実行する（null なら何もしない）。
     */
    private void chooseCategory(String title, java.util.function.Consumer<String> then, Runnable onCancel) {
        String[] names = new String[categories.size() + 1];
        for (int i = 0; i < categories.size(); i++) names[i] = categories.get(i);
        names[categories.size()] = "＋ 新しいカテゴリを作る";
        boolean[] chosen = {false};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle(title)
                .setItems(names, (d, which) -> {
                    chosen[0] = true;
                    if (which < categories.size()) {
                        then.accept(categories.get(which));
                    } else {
                        askNewCategory(name -> then.accept(name));
                    }
                })
                .setOnDismissListener(d -> { if (!chosen[0] && onCancel != null) onCancel.run(); })
                .show();
    }

    private void setFontLevel(int level) {
        fontLevel = level;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("font", level).apply();
        adapter.notifyDataSetChanged();
        if (currentItem != null && currentShown != null) showArticle(currentItem, currentShown);
        renderSettings();
    }

    private void addFeed() {
        String url = feedInput.getText().toString().trim();
        if (url.isEmpty()) return;
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
        if (feedOf(url) != null) { toast("このサイトは登録済みです"); return; }
        hideKeyboard();
        toast("RSS を確認しています…");
        final String input = url;
        pool.execute(() -> {
            Feeds.Result r;
            try {
                r = Feeds.discover(input);
            } catch (Exception e) {
                r = null;
            }
            final Feeds.Result res = r;
            main.post(() -> {
                if (res == null) {
                    toast("RSS を読み込めませんでした。URL を確かめてください");
                    return;
                }
                String feedUrl = res.resolvedUrl != null ? res.resolvedUrl : input;
                if (feedOf(feedUrl) != null) { toast("このサイトは登録済みです"); return; }
                String title = res.siteTitle == null ? "" : res.siteTitle;
                // 入れるカテゴリを選んでもらう。選ばずに閉じたら「追加したサイト」に入れる
                java.util.function.Consumer<String> add = cat -> {
                    if (feedOf(feedUrl) != null) return;
                    feeds.add(new Feed(feedUrl, title, cat));
                    mergeItems(res.items);
                    saveState();
                    feedInput.setText("");
                    renderSettings();
                    toast("「" + title + "」を「" + cat + "」に追加しました");
                };
                chooseCategory("「" + title + "」を入れるカテゴリ", add, () -> add.accept(CAT_ADDED));
            });
        });
    }

    // ================= 保存と読み込み =================

    /**
     * おすすめサイトの一覧を読む。GitHub から読んで保存したもの（files/catalog.json）があればそれを使い、
     * なければ（またはアプリに入れてあるものの方が新しければ）アプリに入れてある assets/catalog.json を使う
     */
    private void loadCatalog() {
        Catalog bundled = new Catalog();
        try {
            bundled = Catalog.parse(readAsset("catalog.json"));
        } catch (Exception ignored) { }
        catalog = bundled;
        File f = new File(getFilesDir(), "catalog.json");
        if (!f.exists()) return;
        try {
            Catalog saved = Catalog.parse(readFile(f));
            if (!saved.categories.isEmpty() && saved.updated.compareTo(bundled.updated) >= 0) catalog = saved;
        } catch (Exception ignored) { }
    }

    /** 前回 GitHub から読んでから7日たっていれば、おすすめサイトの一覧を読み直す */
    private void updateCatalog() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (System.currentTimeMillis() - sp.getLong("catalogChecked", 0) < CATALOG_CHECK_MS) return;
        final File file = new File(getFilesDir(), "catalog.json");
        pool.execute(() -> {
            String body;
            try {
                body = Catalog.download();
            } catch (Exception e) {
                return; // 読めなかったときは、次に起動したときにもう一度読む
            }
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file);
            main.post(() -> {
                sp.edit().putLong("catalogChecked", System.currentTimeMillis()).apply();
                loadCatalog();
                adapter.notifyDataSetChanged();
                if (settingsScreen.getVisibility() == View.VISIBLE) renderSettings();
            });
        });
    }

    private static String readFile(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }

    private static JSONArray itemsToJson(List<Feeds.Item> list) throws org.json.JSONException {
        JSONArray ia = new JSONArray();
        for (Feeds.Item it : list) {
            JSONObject o = new JSONObject();
            o.put("l", it.link);
            o.put("t", it.title);
            o.put("s", it.site == null ? "" : it.site);
            o.put("f", it.feedUrl);
            o.put("d", it.time);
            ia.put(o);
        }
        return ia;
    }

    private static void itemsFromJson(JSONArray arr, List<Feeds.Item> into) throws org.json.JSONException {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Feeds.Item it = new Feeds.Item();
            it.link = o.getString("l");
            it.title = o.getString("t");
            it.site = o.optString("s", "");
            it.feedUrl = o.optString("f", "");
            it.time = o.optLong("d", 0);
            into.add(it);
        }
    }

    /** data を file に書く。書きかけのファイルが残らないよう、別名で書いてから名前を変える */
    private void writeFileLater(File file, byte[] data) {
        pool.execute(() -> {
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
            } catch (Exception ex) {
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file);
        });
    }

    private void loadState() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        fontLevel = Math.max(0, Math.min(FONT_BODY_SP.length - 1, p.getInt("font", FONT_DEFAULT)));
        try {
            Set<String> known = new HashSet<>();
            if (!p.contains("feeds")) {
                for (String[] d : DEFAULT_FEEDS) feeds.add(new Feed(d[2], d[1], d[0]));
            } else {
                JSONArray arr = new JSONArray(p.getString("feeds", "[]"));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    feeds.add(new Feed(o.getString("url"), o.optString("title", ""), o.optString("cat", "")));
                }
                // 以前の版で登録済みのサイトを調べ、その後に増えた最初からのサイトだけを加える
                // （利用者が削除したサイトを、もう一度加えないようにするため）
                if (p.contains("knownDefaults")) {
                    JSONArray k = new JSONArray(p.getString("knownDefaults", "[]"));
                    for (int i = 0; i < k.length(); i++) known.add(k.getString(i));
                } else {
                    for (int i = 0; i < V1_DEFAULTS; i++) known.add(DEFAULT_FEEDS[i][2]);
                }
                for (String[] d : DEFAULT_FEEDS) {
                    if (!known.contains(d[2]) && feedOf(d[2]) == null) feeds.add(new Feed(d[2], d[1], d[0]));
                }
            }
            // カテゴリが決まっていないサイトに、カテゴリを付ける
            for (Feed f : feeds) {
                if (!f.cat.isEmpty()) continue;
                f.cat = CAT_ADDED;
                for (String[] d : DEFAULT_FEEDS) if (d[2].equals(f.url)) f.cat = d[0];
            }
            // カテゴリの一覧。保存したものがなければ最初のカテゴリを使い、サイトのカテゴリで抜けているものを加える
            if (p.contains("cats")) {
                JSONArray ca = new JSONArray(p.getString("cats", "[]"));
                for (int i = 0; i < ca.length(); i++) categories.add(ca.getString(i));
            } else {
                Collections.addAll(categories, DEFAULT_CATEGORIES);
            }
            categories.remove(CAT_ADDED);
            for (Feed fd : feeds) if (!fd.cat.equals(CAT_ADDED) && !categories.contains(fd.cat)) categories.add(fd.cat);
            categories.add(CAT_ADDED);
            JSONArray read = new JSONArray(p.getString("read", "[]"));
            for (int i = 0; i < read.length(); i++) readLinks.add(read.getString(i));
            filter = p.getString("filter", null);
            JSONArray exp = new JSONArray(p.getString("expanded", "[]"));
            for (int i = 0; i < exp.length(); i++) expandedCats.add(exp.getString(i));
        } catch (Exception ignored) { }
        if (categories.isEmpty()) Collections.addAll(categories, DEFAULT_CATEGORIES);

        File f = new File(getFilesDir(), "items.json");
        if (f.exists()) {
            try {
                itemsFromJson(new JSONArray(readFile(f)), items);
            } catch (Exception ignored) { }
        }
        File df = new File(getFilesDir(), "discovery.json");
        if (df.exists()) {
            try {
                JSONObject o = new JSONObject(readFile(df));
                discoveryCat = o.isNull("cat") ? null : o.optString("cat");
                itemsFromJson(o.getJSONArray("items"), discoveryItems);
            } catch (Exception ignored) { }
        }
        saveState();
    }

    private void saveState() {
        try {
            JSONArray fa = new JSONArray();
            for (Feed f : feeds) {
                JSONObject o = new JSONObject();
                o.put("url", f.url);
                o.put("title", f.title);
                o.put("cat", f.cat);
                fa.put(o);
            }
            JSONArray known = new JSONArray();
            for (String[] d : DEFAULT_FEEDS) known.put(d[2]);
            SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
            e.putString("feeds", fa.toString());
            e.putString("knownDefaults", known.toString());
            JSONArray ca = new JSONArray();
            for (String c : categories) ca.put(c);
            e.putString("cats", ca.toString());
            if (filter == null) e.remove("filter"); else e.putString("filter", filter);
            e.apply();

            writeFileLater(new File(getFilesDir(), "items.json"),
                    itemsToJson(items).toString().getBytes(StandardCharsets.UTF_8));
            JSONObject disc = new JSONObject();
            disc.put("cat", discoveryCat == null ? JSONObject.NULL : discoveryCat);
            disc.put("items", itemsToJson(discoveryItems));
            writeFileLater(new File(getFilesDir(), "discovery.json"),
                    disc.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void saveRead() {
        JSONArray arr = new JSONArray();
        for (String s : readLinks) arr.put(s);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("read", arr.toString()).apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveState();
        saveRead();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    // ================= キー操作 =================

    /** 表示中の画面 */
    private View currentScreen() {
        for (View v : screens()) if (v.getVisibility() == View.VISIBLE) return v;
        return listScreen;
    }

    /** 音量ボタンで1画面分スクロールする。アニメーションなしで一度に移動する。 */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                int dir = code == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1;
                View s = currentScreen();
                if (s == listScreen) {
                    listView.scrollListBy(dir * (listView.getHeight() - dp(24)));
                } else if (s == articleScreen) {
                    articleScroll.scrollBy(0, dir * (articleScroll.getHeight() - dp(16)));
                } else if (s == browserScreen && browser != null) {
                    pageScroll(browser, dir);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    // ページ全体がスクロールしないページで、画面中央にあるスクロール可能な要素を動かすJS
    private static final String PAGE_JS =
            "(function(d){"
                    + "var vv=window.visualViewport;"
                    + "var vh=vv?vv.height:innerHeight;"
                    + "var o=16/(vv?vv.scale:1);"
                    + "var cx=vv?vv.offsetLeft+vv.width/2:innerWidth/2;"
                    + "var cy=vv?vv.offsetTop+vv.height/2:innerHeight/2;"
                    + "var e=document.elementFromPoint(cx,cy);"
                    + "while(e&&e!==document.body&&e!==document.documentElement){"
                    + "var oy=getComputedStyle(e).overflowY;"
                    + "if((oy==='auto'||oy==='scroll')&&e.scrollHeight>e.clientHeight){"
                    + "e.scrollTo({top:e.scrollTop+d*(Math.min(e.clientHeight,vh)-o),behavior:'instant'});return;}"
                    + "e=e.parentElement;}"
                    + "})(%d);";

    private void pageScroll(WebView w, int dir) {
        int before = w.getScrollY();
        int step = w.getHeight() - dp(16); // 前の画面の最後の行が少し残るように、16dp 短くする
        w.scrollBy(0, dir * step);
        if (w.getScrollY() == before && w.getSettings().getJavaScriptEnabled()) {
            w.evaluateJavascript(String.format(Locale.ROOT, PAGE_JS, dir), null);
        }
    }

    @Override
    public void onBackPressed() {
        View s = currentScreen();
        if (s == browserScreen) browserBack();
        else if (s == articleScreen) articleBack();
        else if (s == settingsScreen) closeSettings();
        else super.onBackPressed();
    }

    // ================= 画面の部品 =================

    private void show(View screen) {
        for (View v : screens()) v.setVisibility(v == screen ? View.VISIBLE : View.GONE);
    }

    /** 上に内容、下に線と操作ボタンの帯を置いた1つの画面 */
    private View screen(View content, View bottomBar) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(P.card);
        l.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        l.addView(line(P.border), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        l.addView(bottomBar, matchWrap());
        return l;
    }

    /**
     * 画面の下の帯。カレンダーと同じく、left のボタンを左から、right のボタンを右端に寄せて並べる。
     * ボタンの間は 8dp あける。right の中の null は、ボタンの組の区切りで、24dp あける。
     */
    private LinearLayout bottomBar(View[] left, View[] right) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(12), dp(8), dp(12), dp(12));
        b.setBackgroundColor(P.card);
        addButtons(b, left);
        b.addView(new View(this), new LinearLayout.LayoutParams(0, dp(44), 1f));
        addButtons(b, right);
        return b;
    }

    private void addButtons(LinearLayout bar, View[] views) {
        boolean first = true;
        boolean gap = false;
        for (View v : views) {
            if (v == null) { gap = true; continue; }
            // 文字を出すボタン（IconPill）は決めた幅か文字の長さに合わせ、丸いボタンは 44dp の正円にする
            int w = dp(44);
            if (v instanceof IconPill) {
                int fixed = ((IconPill) v).fixedWidthDp;
                w = fixed > 0 ? dp(fixed) : ViewGroup.LayoutParams.WRAP_CONTENT;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, dp(44));
            if (!first) lp.setMargins(gap ? dp(24) : dp(8), 0, 0, 0);
            bar.addView(v, lp);
            first = false;
            gap = false;
        }
    }

    /**
     * 更新ボタン。丸いボタンと同じ 44dp の正円で、更新中はアイコンの代わりに「27/69」のような進み具合を出す。
     * フィルタのボタンを固定幅にしたため、更新中もボタンの幅を変えないようにする。
     */
    private class ProgressButton extends FrameLayout {
        private final ImageView icon;
        private final TextView text;

        ProgressButton(int iconRes, String description, View.OnClickListener onClick) {
            super(MainActivity.this);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(P.tonal);
            if (P.buttonLineDp > 0) bg.setStroke(dp(P.buttonLineDp), P.text);
            setBackground(bg);
            setContentDescription(description);
            setClickable(true);
            setOnClickListener(onClick);
            icon = new ImageView(MainActivity.this);
            icon.setImageResource(iconRes);
            icon.setColorFilter(P.onTonal);
            addView(icon, new LayoutParams(dp(23), dp(23), Gravity.CENTER));
            text = new TextView(MainActivity.this);
            text.setTextColor(P.onTonal);
            text.setTextSize(11);
            text.setTypeface(fontRegular);
            text.setSingleLine(true);
            text.setGravity(Gravity.CENTER);
            text.setVisibility(GONE);
            addView(text, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }

        void setLabel(String s) {
            boolean on = s != null && !s.isEmpty();
            text.setText(on ? s : "");
            text.setVisibility(on ? VISIBLE : GONE);
            icon.setVisibility(on ? GONE : VISIBLE);
        }
    }

    /**
     * アイコンの右に文字を出せるボタン。文字がないときは丸いボタンと同じ 44dp の正円になり、
     * 文字があるときは角の丸い横長のボタンになる（フィルタの名前、更新の進み具合を出すため）。
     */
    private class IconPill extends LinearLayout {
        final TextView label;
        int fixedWidthDp = 0; // 0 は文字の長さに合わせる

        IconPill(int icon, String description, View.OnClickListener onClick) {
            super(MainActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(P.tonal);
            bg.setCornerRadius(dp(22));
            if (P.buttonLineDp > 0) bg.setStroke(dp(P.buttonLineDp), P.text);
            setBackground(bg);
            setContentDescription(description);
            setClickable(true);
            setOnClickListener(onClick);
            // 44dp からアイコンの 23dp を引いた残りを左右に分けると、文字がないときに正円になる
            int side = Math.round((44 - 23) / 2f * getResources().getDisplayMetrics().density);
            setPadding(side, 0, side, 0);
            ImageView iv = new ImageView(MainActivity.this);
            iv.setImageResource(icon);
            iv.setColorFilter(P.onTonal);
            addView(iv, new LayoutParams(dp(23), dp(23)));
            label = new TextView(MainActivity.this);
            label.setTextColor(P.onTonal);
            label.setTextSize(14);
            label.setTypeface(fontRegular);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setPadding(dp(6), 0, dp(4), 0);
            label.setVisibility(GONE);
            addView(label, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /** 幅を固定する。名前は残りの幅に入れ、入りきらないときは末尾を「…」にする */
        void setFixedWidth(int widthDp) {
            fixedWidthDp = widthDp;
            label.setLayoutParams(new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        void setLabel(String s) {
            label.setText(s == null ? "" : s);
            label.setVisibility(s == null || s.isEmpty() ? GONE : VISIBLE);
        }
    }

    /**
     * 丸いアイコンだけのボタン（カレンダーの RoundIconButton と同じ形）。
     * カラーは薄紫の地に濃い色のアイコン、E-ink は白地に黒い枠と黒いアイコン。primary は強調色の地に白いアイコン。
     */
    private View roundButton(int icon, String description, boolean primary, View.OnClickListener onClick) {
        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(primary ? P.accent : P.tonal);
        if (P.buttonLineDp > 0) bg.setStroke(dp(P.buttonLineDp), P.text);
        box.setBackground(bg);
        box.setContentDescription(description);
        box.setClickable(true);
        box.setOnClickListener(onClick);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(primary ? P.onAccent : P.onTonal);
        box.addView(iv, new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        return box;
    }

    /** 小さい文字のボタン（「追加」「移動」「変更」「削除」）。丸いボタンと同じ地の色で、角を丸くする */
    private TextView pill(String text, View.OnClickListener onClick) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(P.onTonal);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(P.tonal);
        bg.setCornerRadius(dp(18));
        if (P.buttonLineDp > 0) bg.setStroke(dp(P.buttonLineDp), P.text);
        b.setBackground(bg);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setOnClickListener(onClick);
        return b;
    }

    /** 設定の小見出し（灰色の小さい文字） */
    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(P.sub);
        t.setTextSize(12);
        t.setPadding(dp(6), dp(10), dp(6), dp(6));
        return t;
    }

    /** 角の丸い枠（カレンダーの Panel と同じ形）。中に行を縦に並べる */
    private LinearLayout panel() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(P.card);
        bg.setCornerRadius(dp(P.radiusDp));
        bg.setStroke(dp(1), P.border);
        l.setBackground(bg);
        // 枠の中の行の地の色が外枠の線を覆わないように、線の太さだけ内側をあける。
        // 角からもはみ出さないように、枠の形で切り抜く
        l.setPadding(dp(1), dp(1), dp(1), dp(1));
        l.setClipToOutline(true);
        l.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        return l;
    }

    /** 枠の中の区切り線 */
    private View divider() {
        View v = line(P.rule);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    /** 設定の選択肢1行（カレンダーの Choice と同じ形）。右端の輪に、選んでいるものだけ点を入れる */
    private View choice(String label, String sub, boolean selected, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setOnClickListener(onClick);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(P.text);
        t.setTextSize(14);
        texts.addView(t);
        if (sub != null) {
            TextView st = new TextView(this);
            st.setText(sub);
            st.setTextColor(P.sub);
            st.setTextSize(11);
            texts.addView(st);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout radio = new FrameLayout(this);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Math.round(1.5f * getResources().getDisplayMetrics().density), selected ? P.accent : P.sub);
        radio.setBackground(ring);
        if (selected) {
            View dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(P.accent);
            dot.setBackground(d);
            radio.addView(dot, new FrameLayout.LayoutParams(dp(9), dp(9), Gravity.CENTER));
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(18), dp(18));
        rlp.setMargins(dp(10), 0, 0, 0);
        row.addView(radio, rlp);
        return row;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View line(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        return v;
    }

    /** v の中のすべての文字に、設定したフォントを付ける。太字の文字は太字のフォントにする */
    private void applyFonts(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface tf = t.getTypeface();
            t.setTypeface(tf != null && tf.isBold() ? fontBold : fontRegular);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) applyFonts(g.getChildAt(i));
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(feedInput.getWindowToken(), 0);
    }

    private String readAsset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
