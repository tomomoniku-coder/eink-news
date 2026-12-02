#!/usr/bin/env python3
"""
おすすめサイトの一覧（app/src/main/assets/catalog.json）を作り直す。
GitHub Actions（.github/workflows/catalog.yml）が月に1回実行し、変わっていればコミットする。
アプリは GitHub 上のこのファイルを7日ごとに読み込む。

1. SEEDS に書いたサイトの RSS を読み、使えるものを残す
   ・URL が RSS でなければ、ページの <link rel="alternate"> から RSS を探す
   ・記事が3件以上あり、一番新しい記事が MAX_AGE_DAYS 日以内のものだけを残す
2. 前回の一覧で自動で見つけたサイトを読み直し、使えるものを残す
3. はてなブックマークの人気エントリー・新着エントリーに2回以上出てくるサイトの RSS を探し、
   はてなのカテゴリに対応するカテゴリに加える（1回に1カテゴリ NEW_PER_RUN 件まで）

消えたサイト（404・410・名前が引けない・RSS がない・更新が止まっている）は外す。
タイムアウトなど一時的に読めなかったサイトは、前回の一覧にあれば残す
（自動で見つけたサイトは MAX_MISS 回続けて読めなければ外す）。

使い方: python3 tools/build_catalog.py
"""
import concurrent.futures
import email.utils
import json
import os
import re
import socket
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import datetime, timezone
from html.parser import HTMLParser
from urllib.parse import urljoin, urlparse

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
MAX_AGE_DAYS = 60
NEW_PER_RUN = 3       # 1回の実行で1カテゴリに加える新しいサイトの数
MAX_FOUND = 10        # 自動で見つけたサイトを1カテゴリに置く最大の数（古いものから外す）
MAX_MISS = 2          # 自動で見つけたサイトを、続けて何回読めなければ外すか
OUT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                    "..", "app", "src", "main", "assets", "catalog.json"))
TODAY = datetime.now(timezone.utc).strftime("%Y-%m-%d")

# カテゴリと候補。文字列は URL、組は (URL, 表示する名前)。カテゴリの順が設定画面に出る順になる
SEEDS = {
    "ニュース総合": [
        "https://www.nhk.or.jp/rss/news/cat0.xml",
        "https://news.yahoo.co.jp/rss/topics/top-picks.xml",
        "https://www.asahi.com/rss/asahi/newsheadlines.rdf",
        ("https://mainichi.jp/rss/etc/mainichi-flash.rss", "毎日新聞 ニュース速報"),
        "https://www.jiji.com/rss/ranking.rdf",
        "https://www.j-cast.com/index.xml",
        ("https://www.huffingtonpost.jp/feeds/index.xml", "ハフポスト日本版"),
        "https://bunshun.jp/list/feed/rss",
        "https://b.hatena.ne.jp/hotentry.rss",
        "https://b.hatena.ne.jp/hotentry/social.rss",
    ],
    "政治・社会": [
        "https://www.nhk.or.jp/rss/news/cat4.xml",
        "https://www.nhk.or.jp/rss/news/cat1.xml",
        "https://news.yahoo.co.jp/rss/topics/domestic.xml",
        "https://gendai.media/list/feed/rss",
        "https://dot.asahi.com/list/feed/rss",
    ],
    "国際": [
        "https://www.nhk.or.jp/rss/news/cat6.xml",
        "https://news.yahoo.co.jp/rss/topics/world.xml",
        "https://feeds.bbci.co.uk/japanese/rss.xml",
        "http://feeds.cnn.co.jp/rss/cnn/cnn.rdf",
        "https://www.newsweekjapan.jp/",
        "https://www.afpbb.com/",
    ],
    "経済・ビジネス": [
        "https://www.nhk.or.jp/rss/news/cat5.xml",
        "https://news.yahoo.co.jp/rss/topics/business.xml",
        "https://toyokeizai.net/list/feed/rss",
        "https://diamond.jp/list/feed/rss/dol",
        "https://president.jp/list/rss",
        "https://rss.itmedia.co.jp/rss/2.0/business.xml",
        ("https://business.nikkei.com/rss/sns/nb.rdf", "日経ビジネス電子版"),
        "https://www.businessinsider.jp/feed/index.xml",
        "https://b.hatena.ne.jp/hotentry/economics.rss",
    ],
    "テック・ガジェット": [
        "https://rss.itmedia.co.jp/rss/2.0/mobile.xml",
        "https://rss.itmedia.co.jp/rss/2.0/pcuser.xml",
        "https://k-tai.watch.impress.co.jp/data/rss/1.0/ktw/feed.rdf",
        "https://av.watch.impress.co.jp/data/rss/1.0/avw/feed.rdf",
        "https://forest.watch.impress.co.jp/data/rss/1.0/wf/feed.rdf",
        "https://news.mynavi.jp/rss/index",
        "https://smhn.info/feed",
        "https://getnews.jp/feed/ext/orig",
        "https://gadget.phileweb.com/",
        "https://www.gizmodo.jp/index.xml",
        "https://gigazine.net/news/rss_2.0/",
        "https://pc.watch.impress.co.jp/data/rss/1.0/pcw/feed.rdf",
        "https://ascii.jp/rss.xml",
        "https://getnavi.jp/",
    ],
    "IT・開発": [
        "https://b.hatena.ne.jp/hotentry/it.rss",
        "https://qiita.com/popular-items/feed",
        "https://zenn.dev/feed",
        "https://gihyo.jp/feed/rss2",
        "https://codezine.jp/rss/new/20/index.xml",
        "https://dev.classmethod.jp/feed/",
        "https://rss.itmedia.co.jp/rss/2.0/enterprise.xml",
        "https://enterprisezine.jp/rss/new/20/index.xml",
        "https://www.publickey1.jp/atom.xml",
        "https://rss.itmedia.co.jp/rss/2.0/ait.xml",
        "https://internet.watch.impress.co.jp/data/rss/1.0/iw/feed.rdf",
        "https://rss.itmedia.co.jp/rss/2.0/news_bursts.xml",
    ],
    "AI": [
        "https://rss.itmedia.co.jp/rss/2.0/aiplus.xml",
        "https://ainow.ai/feed/",
        "https://zenn.dev/topics/llm/feed",
        "https://zenn.dev/topics/ai/feed",
        "https://qiita.com/tags/ai/feed",
        "https://www.technologyreview.jp/feed/",
        "https://openai.com/news/rss.xml",
        "https://huggingface.co/blog/feed.xml",
        ("https://blog.google/technology/ai/rss/", "Google AI ブログ"),
    ],
    "海外テック（英語）": [
        "https://hnrss.org/frontpage",
        "https://www.theverge.com/rss/index.xml",
        "https://feeds.arstechnica.com/arstechnica/index",
        "https://techcrunch.com/feed/",
        "https://www.wired.com/feed/rss",
        ("https://www.engadget.com/rss.xml", "Engadget"),
        "https://9to5mac.com/feed/",
        "https://9to5google.com/feed/",
    ],
    "科学・宇宙": [
        "https://www.nhk.or.jp/rss/news/cat3.xml",
        "https://news.yahoo.co.jp/rss/topics/science.xml",
        "https://sorae.info/feed",
        "https://nazology.kusuguru.co.jp/feed",
        "https://karapaia.com/index.rdf",
        ("https://scienceportal.jst.go.jp/feed/", "サイエンスポータル"),
        "https://www.astroarts.co.jp/",
    ],
    "ゲーム": [
        "https://www.4gamer.net/rss/index.xml",
        "https://game.watch.impress.co.jp/data/rss/1.0/gmw/feed.rdf",
        "https://automaton-media.com/feed/",
        "https://www.gamespark.jp/rss/index.rdf",
        "https://www.inside-games.jp/rss/index.rdf",
        "https://b.hatena.ne.jp/hotentry/game.rss",
        "http://blog.esuteru.com/index.rdf",
        "http://jin115.com/index.rdf",
    ],
    "アニメ・漫画": [
        "https://natalie.mu/comic/feed/news",
        "https://animeanime.jp/rss/index.rdf",
        "http://yaraon-blog.com/feed",
        "https://www.animatetimes.com/",
        "https://mantan-web.jp/",
    ],
    "映画・音楽・エンタメ": [
        "https://news.yahoo.co.jp/rss/topics/entertainment.xml",
        "https://natalie.mu/music/feed/news",
        "https://natalie.mu/eiga/feed/news",
        "https://natalie.mu/owarai/feed/news",
        "https://natalie.mu/stage/feed/news",
        "https://www.cinematoday.jp/index.xml",
        "https://b.hatena.ne.jp/hotentry/entertainment.rss",
    ],
    "スポーツ": [
        ("https://www.nhk.or.jp/rss/news/cat7.xml", "NHK ニュース｜スポーツ"),
        "https://news.yahoo.co.jp/rss/topics/sports.xml",
        "https://www.soccer-king.jp/RSS.rdf",
        "https://full-count.jp/feed/",
        "https://baseballking.jp/feed",
        "http://blog.livedoor.jp/livejupiter2/index.rdf",
        "https://number.bunshun.jp/",
    ],
    "2chまとめ": [
        "http://matometanews.com/index.rdf",
        "http://burusoku-vip.com/index.rdf",
        "http://blog.livedoor.jp/rock1963roll/index.rdf",
        "http://workingnews.blog117.fc2.com/?xml",
        "http://www.negisoku.com/index.rdf",
        "http://blog.livedoor.jp/dqnplus/index.rdf",
        "http://hamusoku.com/index.rdf",
        "http://alfalfalfa.com/index.rdf",
        "http://news4vip.livedoor.biz/index.rdf",
        "http://blog.livedoor.jp/news23vip/index.rdf",
        "http://blog.livedoor.jp/nwknews/index.rdf",
        "http://blog.livedoor.jp/kinisoku/index.rdf",
        "http://world-fusigi.net/index.rdf",
        "http://gahalog.2chblog.jp/index.rdf",
        "http://rabitsokuhou.2chblog.jp/index.rdf",
        "http://blog.livedoor.jp/goldennews/index.rdf",
        "http://blog.livedoor.jp/itsoku/index.rdf",
    ],
    "暮らし・ライフハック": [
        "https://www.lifehacker.jp/feed/index.xml",
        "https://b.hatena.ne.jp/hotentry/life.rss",
        "https://b.hatena.ne.jp/hotentry/knowledge.rss",
        "https://b.hatena.ne.jp/hotentry/fun.rss",
        "https://limo.media/list/feed/rss",
        "https://dailyportalz.jp/feed/headline",
    ],
    "グルメ": [
        "https://news.cookpad.com/feeds/news.rss",
        "https://www.hotpepper.jp/mesitsu/feed",
        "https://www.lettuceclub.net/",
        "https://www.orangepage.net/",
        "https://macaro-ni.jp/",
    ],
    "旅行・乗りもの": [
        "https://travel.watch.impress.co.jp/data/rss/1.0/trw/feed.rdf",
        "https://www.traicy.com/feed",
        "https://www.aviationwire.jp/feed",
        "https://tabiris.com/feed/",
        ("https://tetsudo-shimbun.com/rss2.xml", "鉄道新聞"),
        "https://trafficnews.jp/",
    ],
    "車・バイク": [
        "https://www.webcartop.jp/feed/",
        "https://kuruma-news.jp/feed",
        ("https://bestcarweb.jp/feed", "ベストカーWeb"),
        "https://car.watch.impress.co.jp/data/rss/1.0/car/feed.rdf",
        "https://response.jp/rss/index.rdf",
        "https://www.autocar.jp/feed",
        "https://bike-news.jp/feed",
    ],
    "カメラ": [
        "https://petapixel.com/feed/",
        "https://www.dpreview.com/feeds/news.xml",
        "https://nikonrumors.com/feed/",
        "https://dc.watch.impress.co.jp/data/rss/1.0/dcw/feed.rdf",
        "https://asobinet.com/feed/",
    ],
}

# はてなブックマークのカテゴリと、見つけたサイトを入れるカテゴリ
HATENA = {
    "it": "IT・開発",
    "social": "政治・社会",
    "economics": "経済・ビジネス",
    "life": "暮らし・ライフハック",
    "knowledge": "暮らし・ライフハック",
    "fun": "暮らし・ライフハック",
    "entertainment": "映画・音楽・エンタメ",
    # はてなの「アニメとゲーム」から見つかるサイトは漫画のサイトが多いため、「アニメ・漫画」に入れる。
    # ゲームのサイトは、下の TITLE_RULES でサイト名から「ゲーム」に入れる
    "game": "アニメ・漫画",
}
# 自動で見つけたサイトは、サイト名にこの語があれば、はてなのカテゴリより優先してこのカテゴリに入れる
TITLE_RULES = [
    (r"ゲーム|[Gg]ame|GAME", "ゲーム"),
    (r"漫画|マンガ|まんが|コミック|ジャンプ|サンデー|マガジン|ヤング|アニメ", "アニメ・漫画"),
]
# 自動で見つけるときに外すサイト（投稿サービスや動画・SNS など、サイト全体の RSS が記事の出どころを表さないもの）
EXCLUDE_HOSTS = {
    "b.hatena.ne.jp", "anond.hatelabo.jp", "note.com", "x.com", "twitter.com", "www.youtube.com", "youtube.com",
    "github.com", "gist.github.com", "speakerdeck.com", "www.slideshare.net", "docs.google.com",
    "www.amazon.co.jp", "amzn.asia", "qiita.com", "zenn.dev", "togetter.com", "posfie.com", "www.instagram.com",
    "www.facebook.com", "www.threads.net", "bsky.app", "www.nicovideo.jp", "www.itmedia.co.jp", "medium.com",
    "news.yahoo.co.jp", "www.nikkei.com", "www3.nhk.or.jp", "news.web.nhk", "www.nhk.or.jp", "apps.apple.com",
    "play.google.com", "store.steampowered.com", "www.pixiv.net", "dic.pixiv.net", "ja.wikipedia.org",
}


class _Redirect308(urllib.request.HTTPRedirectHandler):
    """Python 3.9 の urllib は 308 の転送を扱わないため、307 と同じく転送する"""

    def http_error_308(self, req, fp, code, msg, headers):
        return self.http_error_302(req, fp, 302, msg, headers)


_opener = urllib.request.build_opener(_Redirect308)


class Fail(Exception):
    """gone が True なら消えたサイト、False なら一時的に読めなかったサイト"""

    def __init__(self, reason, gone):
        super().__init__(reason)
        self.gone = gone


def get(url, timeout=20):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Language": "ja,en;q=0.8"})
    last = None
    for attempt in range(2):
        try:
            with _opener.open(req, timeout=timeout) as r:
                return r.geturl(), r.read(8 * 1024 * 1024)
        except urllib.error.HTTPError as ex:
            if ex.code in (404, 410):
                raise Fail(f"HTTP {ex.code}", True)
            last = Fail(f"HTTP {ex.code}", False)
        except urllib.error.URLError as ex:
            if isinstance(ex.reason, socket.gaierror):
                raise Fail("名前が引けない", True)
            last = Fail(str(ex.reason), False)
        except Exception as ex:
            last = Fail(str(ex), False)
        time.sleep(2)
    raise last


def local(tag):
    return tag.rsplit("}", 1)[-1].lower()


def child_text(e, name):
    for c in e:
        if local(c.tag) == name:
            return (c.text or "").strip()
    return ""


def child_link(e):
    for c in e:
        if local(c.tag) != "link":
            continue
        href = c.get("href")
        if href and c.get("rel") in (None, "", "alternate"):
            return href.strip()
        if (c.text or "").strip():
            return c.text.strip()
    return ""


def parse_date(s):
    if not s:
        return 0
    s = s.strip()
    try:
        return email.utils.parsedate_to_datetime(s).timestamp()
    except Exception:
        pass
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp()
    except Exception:
        return 0


def parse_feed(data):
    """{title, count, newest, links} を返す。RSS でなければ None"""
    try:
        root = ET.fromstring(data)
    except ET.ParseError:
        return None
    if local(root.tag) not in ("rss", "rdf", "feed"):
        return None
    title = ""
    for e in root.iter():
        if local(e.tag) in ("channel", "feed"):
            title = child_text(e, "title")
            break
    newest = 0
    links = []
    for e in root.iter():
        if local(e.tag) not in ("item", "entry") or not child_text(e, "title"):
            continue
        links.append(child_link(e))
        for n in ("date", "pubdate", "published", "updated"):
            t = parse_date(child_text(e, n))
            if t:
                newest = max(newest, t)
                break
    return {"title": title, "count": len(links), "newest": newest, "links": links}


class AltLinks(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = []

    def handle_starttag(self, tag, attrs):
        if tag != "link":
            return
        a = dict(attrs)
        if (a.get("rel") or "").lower() == "alternate" and re.search(r"rss|atom", a.get("type") or "") \
                and a.get("href"):
            self.links.append(a["href"])


def clean_title(t):
    t = re.sub(r"\s+", " ", t).strip()
    # 「AUTOCAR JAPANAUTOCAR JAPAN」のように同じ名前が2回続くもの
    m = re.fullmatch(r"(.+?)\s*\1", t)
    if m:
        t = m.group(1)
    # 「LIMO | くらしとお金の経済メディア」のような、名前の後ろの説明を外す
    t = re.split(r" \| |：| ― ", t)[0].strip()
    return t


def check(url):
    """使える RSS なら {url, title} を返す。使えなければ Fail を投げる"""
    final, data = get(url)
    feed_url, parsed = url, parse_feed(data)
    if not parsed:
        p = AltLinks()
        try:
            p.feed(data.decode("utf-8", "replace"))
        except Exception:
            pass
        for href in p.links[:3]:
            feed_url = urljoin(final, href)
            if "comments" in feed_url:
                continue
            try:
                _, d = get(feed_url)
            except Fail:
                continue
            parsed = parse_feed(d)
            if parsed:
                break
    if not parsed:
        raise Fail("RSS なし", True)
    if parsed["count"] < 3:
        raise Fail(f"記事が少ない ({parsed['count']})", True)
    if parsed["newest"]:
        age = (time.time() - parsed["newest"]) / 86400
        if age > MAX_AGE_DAYS:
            raise Fail(f"更新が止まっている ({int(age)} 日前)", True)
    return {"url": feed_url, "title": clean_title(parsed["title"]) or feed_url}


def run_all(fn, args):
    def safe(a):
        try:
            return fn(a)
        except Fail as f:
            return f
        except Exception as ex:
            return Fail(str(ex), False)
    with concurrent.futures.ThreadPoolExecutor(12) as ex:
        return list(ex.map(safe, args))


def log(s):
    print(s, file=sys.stderr)


def load_previous():
    try:
        with open(OUT, encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {"categories": []}


def hatena_hosts():
    """はてなの各カテゴリで2回以上出てくるサイトのホスト名 {カテゴリ: [ホスト名]}（多い順）"""
    urls = []
    for h in HATENA:
        urls.append((h, f"https://b.hatena.ne.jp/hotentry/{h}.rss"))
        urls.append((h, f"https://b.hatena.ne.jp/entrylist/{h}.rss"))

    def links(u):
        _, data = get(u[1])
        p = parse_feed(data)
        return p["links"] if p else []
    counts = {}
    for (h, _), r in zip(urls, run_all(links, urls)):
        if isinstance(r, Fail):
            log(f"x はてな {h}: {r}")
            continue
        c = counts.setdefault(HATENA[h], Counter())
        for link in r:
            host = urlparse(link).hostname or ""
            if host and host not in EXCLUDE_HOSTS:
                c[host] += 1
    return {cat: [h for h, n in c.most_common() if n >= 2] for cat, c in counts.items()}


def main():
    prev = load_previous()
    prev_feeds = {}  # RSS の URL -> (カテゴリ, 前回の項目)
    for c in prev.get("categories", []):
        for f in c["feeds"]:
            prev_feeds[f["url"]] = (c["name"], f)

    # 1. SEEDS
    seeds = []
    for cat, entries in SEEDS.items():
        for e in entries:
            url, name = (e, None) if isinstance(e, str) else e
            seeds.append((cat, url, name))
    by_cat = {cat: [] for cat in SEEDS}
    seen_urls, seen_titles, known_hosts = set(), set(), set()

    def add(cat, entry):
        key = entry["title"].lower()
        if entry["url"] in seen_urls or key in seen_titles:
            return False
        seen_urls.add(entry["url"])
        seen_titles.add(key)
        known_hosts.add(urlparse(entry["url"]).hostname)
        by_cat.setdefault(cat, []).append(entry)
        return True

    for (cat, url, name), r in zip(seeds, run_all(check, [s[1] for s in seeds])):
        known_hosts.add(urlparse(url).hostname)
        if isinstance(r, Fail):
            old = prev_feeds.get(url)
            if not r.gone and old and "found" not in old[1]:
                add(cat, {"title": old[1]["title"], "url": url})
                log(f"? [{cat}] {url}: {r}（前回の一覧にあるため残す）")
            else:
                log(f"x [{cat}] {url}: {r}")
            continue
        if name:
            r["title"] = name
        if add(cat, r):
            log(f"o [{cat}] {r['title']} {r['url']}")

    # 2. 前回、自動で見つけたサイト
    found_prev = [(cat, f) for url, (cat, f) in prev_feeds.items() if "found" in f and url not in seen_urls]
    for (cat, f), r in zip(found_prev, run_all(check, [f["url"] for _, f in found_prev])):
        if cat not in by_cat:
            continue
        if isinstance(r, Fail):
            miss = f.get("miss", 0) + 1
            if r.gone or miss >= MAX_MISS:
                log(f"x [{cat}] {f['title']}（自動）: {r}")
                continue
            add(cat, {"title": f["title"], "url": f["url"], "found": f["found"], "miss": miss})
            log(f"? [{cat}] {f['title']}（自動）: {r}（{miss} 回目）")
            continue
        add(cat, {"title": f["title"], "url": f["url"], "found": f["found"]})

    # 3. はてなブックマークから新しいサイトを探す
    for cat, hosts in hatena_hosts().items():
        hosts = [h for h in hosts if h not in known_hosts][:NEW_PER_RUN * 3]
        added = 0
        for h, r in zip(hosts, run_all(check, [f"https://{h}/" for h in hosts])):
            if added >= NEW_PER_RUN:
                break
            if isinstance(r, Fail):
                log(f"x [{cat}] {h}（はてな）: {r}")
                continue
            r["found"] = TODAY
            to = next((c for rx, c in TITLE_RULES if re.search(rx, r["title"])), cat)
            if add(to, r):
                added += 1
                log(f"+ [{to}] {r['title']} {r['url']}（はてな {cat}）")
    # 自動で見つけたサイトが多すぎるカテゴリは、古いものから外す
    for cat, feeds in by_cat.items():
        found = sorted([f for f in feeds if "found" in f], key=lambda f: f["found"])
        for f in found[:max(0, len(found) - MAX_FOUND)]:
            feeds.remove(f)

    catalog = [{"name": c, "feeds": by_cat[c]} for c in SEEDS if by_cat.get(c)]
    total = sum(len(c["feeds"]) for c in catalog)
    if catalog == prev.get("categories"):
        log(f"変更なし（{len(catalog)} カテゴリ / {total} サイト）")
        return
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump({"updated": TODAY, "categories": catalog}, f, ensure_ascii=False, indent=1)
        f.write("\n")
    log(f"{len(catalog)} カテゴリ / {total} サイト -> {OUT}")


if __name__ == "__main__":
    main()
