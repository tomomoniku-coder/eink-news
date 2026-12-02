package com.example.einkmatome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * おすすめサイトの一覧。tools/build_catalog.py が RSS を集めてカテゴリに分けた catalog.json を読む。
 * catalog.json は GitHub Actions が毎月作り直してリポジトリに置き、アプリは REMOTE_URL から読み込む。
 * 読み込めないときは、アプリに入れてある assets/catalog.json を使う。
 */
final class Catalog {

    static final String REMOTE_URL =
            "https://raw.githubusercontent.com/tomomoniku-coder/eink-news/main/app/src/main/assets/catalog.json";

    static final class Site {
        final String title;
        final String url;
        final String cat;

        Site(String title, String url, String cat) {
            this.title = title;
            this.url = url;
            this.cat = cat;
        }
    }

    static final class Category {
        final String name;
        final List<Site> sites = new ArrayList<>();

        Category(String name) { this.name = name; }
    }

    /** 一覧を作った日（"2026-12-02" の形） */
    String updated = "";
    final List<Category> categories = new ArrayList<>();

    static Catalog parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        Catalog c = new Catalog();
        c.updated = o.optString("updated", "");
        JSONArray cats = o.getJSONArray("categories");
        for (int i = 0; i < cats.length(); i++) {
            JSONObject co = cats.getJSONObject(i);
            Category cat = new Category(co.getString("name"));
            JSONArray feeds = co.getJSONArray("feeds");
            for (int j = 0; j < feeds.length(); j++) {
                JSONObject f = feeds.getJSONObject(j);
                cat.sites.add(new Site(f.optString("title", f.getString("url")), f.getString("url"), cat.name));
            }
            if (!cat.sites.isEmpty()) c.categories.add(cat);
        }
        return c;
    }

    /** GitHub から最新の一覧を読む。中身が一覧の形になっていなければ例外を投げる */
    static String download() throws IOException {
        String body = Feeds.connect(REMOTE_URL).execute().body();
        try {
            if (parse(body).categories.isEmpty()) throw new IOException("一覧が空です");
        } catch (JSONException e) {
            throw new IOException(e);
        }
        return body;
    }

    Site find(String url) {
        if (url == null) return null;
        for (Category c : categories) for (Site s : c.sites) if (s.url.equals(url)) return s;
        return null;
    }

    Category category(String name) {
        for (Category c : categories) if (c.name.equals(name)) return c;
        return null;
    }
}
