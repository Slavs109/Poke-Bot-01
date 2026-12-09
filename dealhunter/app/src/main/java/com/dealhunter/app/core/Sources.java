package com.dealhunter.app.core;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.io.StringReader;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/** All deal sources. Each source has its own fallback URLs and fails independently of the others. */
public final class Sources {
    private Sources() {}

    public abstract static class Source {
        public final String name;
        public final String kind; // "Retailer" or "Community"
        protected final List<String> urls;
        /** URL that produced the last successful result. */
        public String usedUrl = "";
        /** Raw items read from the source before filtering. */
        public int rawItems;

        Source(String name, String kind, String... urls) {
            this.name = name;
            this.kind = kind;
            this.urls = Arrays.asList(urls);
        }

        /** Tries each URL in order and returns the first successful parse. Throws only if every URL fails. */
        public List<Deal> fetch(Http http) throws IOException {
            List<String> errors = new ArrayList<>();
            for (String u : urls) {
                try {
                    List<Deal> deals = parse(http, u);
                    usedUrl = u;
                    return deals;
                } catch (Exception e) {
                    errors.add(shortHost(u) + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                }
            }
            throw new IOException(String.join(" | ", errors));
        }

        protected abstract List<Deal> parse(Http http, String url) throws Exception;
    }

    static String shortHost(String u) {
        return u.replaceFirst("^https?://(www\\.)?", "").replaceFirst("[/?].*$", "");
    }

    // ------------------------------------------------------------------ RSS / Atom (Slickdeals, DealNews, Ben's Bargains, Reddit RSS)

    public static final class Feed {
        public String title = "", link = "", html = "";
        public long published;
    }

    private static final Pattern DOCTYPE = Pattern.compile("(?is)<!DOCTYPE[^>\\[]*(\\[.*?\\])?\\s*>");

    /**
     * Parses RSS 2.0 or Atom. Android's built-in DocumentBuilderFactory rejects the Xerces
     * "disallow-doctype-decl" feature with ParserConfigurationException (this is what made every feed
     * fail in v1.x), so the DOCTYPE is stripped manually and the feature is only set where supported.
     */
    public static List<Feed> parseFeed(String xml) throws Exception {
        xml = DOCTYPE.matcher(xml).replaceAll("");
        if (!xml.trim().startsWith("<")) throw new IOException("Not XML");
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        f.setExpandEntityReferences(false);
        f.setNamespaceAware(false);
        DocumentBuilder b = f.newDocumentBuilder();
        Document doc = b.parse(new InputSource(new StringReader(xml)));
        String root = doc.getDocumentElement().getTagName();
        List<Feed> out = new ArrayList<>();
        if (root.equals("rss") || root.endsWith("RDF")) {
            NodeList items = doc.getElementsByTagName("item");
            for (int i = 0; i < items.getLength(); i++) {
                Element e = (Element) items.item(i);
                Feed it = new Feed();
                it.title = Text.unescape(text(e, "title")).trim();
                it.link = text(e, "link").trim();
                String desc = text(e, "description"), content = text(e, "content:encoded");
                it.html = desc + " " + content;
                it.published = parseDate(text(e, "pubDate"));
                out.add(it);
            }
        } else if (root.equals("feed")) {
            NodeList entries = doc.getElementsByTagName("entry");
            for (int i = 0; i < entries.getLength(); i++) {
                Element e = (Element) entries.item(i);
                Feed it = new Feed();
                it.title = Text.unescape(text(e, "title")).trim();
                NodeList links = e.getElementsByTagName("link");
                if (links.getLength() > 0) it.link = ((Element) links.item(0)).getAttribute("href");
                it.html = text(e, "content");
                String date = text(e, "published");
                it.published = parseDate(date.isEmpty() ? text(e, "updated") : date);
                out.add(it);
            }
        } else {
            throw new IOException("Not RSS/Atom: <" + root + ">");
        }
        return out;
    }

    private static String text(Element e, String tag) {
        NodeList n = e.getElementsByTagName(tag);
        return n.getLength() > 0 ? n.item(0).getTextContent() : "";
    }

    static long parseDate(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        s = s.trim();
        for (String fmt : new String[]{"EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz",
                "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'"}) {
            try {
                SimpleDateFormat df = new SimpleDateFormat(fmt, Locale.US);
                if (fmt.endsWith("'Z'")) df.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                Date d = df.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) { }
        }
        return 0;
    }

    private static final Pattern HREF = Pattern.compile("href=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern AGGREGATOR = Pattern.compile("(?i)(^|\\.)(slickdeals\\.net|slickdealscdn\\.com|dealnews\\.com|dlnws\\.com|reddit\\.com|redd\\.it|redditmedia\\.com|bensbargains\\.com|imgur\\.com)$");

    /** First https link in post HTML that points at a retailer rather than back at the deal site. */
    public static String directLink(String html) {
        Matcher m = HREF.matcher(html == null ? "" : html);
        while (m.find()) {
            String u = Text.unescape(m.group(1));
            if (!u.startsWith("https://")) continue;
            String host = shortHost(u);
            if (!AGGREGATOR.matcher(host).find()) return u;
        }
        return "";
    }

    /** Converts aggregator posts into deals using only what the post states. */
    static List<Deal> postsToDeals(List<Feed> items, String source, boolean mensImplied) {
        List<Deal> out = new ArrayList<>();
        for (Feed it : items) {
            String body = Text.strip(it.html);
            if (!it.link.startsWith("https://")) continue;
            if (DealFilter.looksExpired(it.title, "")) continue;
            if (!DealFilter.isMensApparel(it.title, body, mensImplied)) continue;
            Deal d = new Deal();
            d.title = it.title;
            d.url = it.link;
            d.direct = directLink(it.html);
            d.source = source;
            d.published = it.published;
            d.category = DealFilter.category(it.title + " " + body);
            DealFilter.readDiscount(d, it.title, body);
            out.add(d);
        }
        return out;
    }

    public static final class RssSource extends Source {
        private final boolean mensImplied;
        /** Optional: post must mention this (e.g. the store), to keep brand searches on-target. */
        Pattern mustMention;

        public RssSource(String name, boolean mensImplied, String... urls) {
            super(name, "Community", urls);
            this.mensImplied = mensImplied;
        }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            List<Feed> items = parseFeed(http.get(url, "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5", Http.BROWSER_UA));
            rawItems = items.size();
            if (mustMention != null) {
                List<Feed> on = new ArrayList<>();
                for (Feed f : items) if (mustMention.matcher(f.title + " " + f.html).find()) on.add(f);
                items = on;
            }
            return postsToDeals(items, name, mensImplied);
        }
    }

    public static RssSource slickdealsSearch(String label, String query, String mustMention) {
        RssSource s = slickdealsSearch(label, query);
        s.mustMention = Pattern.compile(mustMention, Pattern.CASE_INSENSITIVE);
        return s;
    }

    public static RssSource slickdealsSearch(String label, String query) {
        String q;
        try { q = URLEncoder.encode(query, "UTF-8").replace("+", "%20"); } catch (Exception e) { q = query; }
        return new RssSource("Slickdeals: " + label, false,
                "https://slickdeals.net/newsearch.php?searchin=first&searcharea=deals&sort=newest&rss=1&q=" + q,
                "https://slickdeals.net/newsearch.php?searchin=first&rss=1&q=" + q);
    }

    // ------------------------------------------------------------------ Reddit (r/frugalmalefashion and other deal communities)

    public static final class RedditSource extends Source {
        private final boolean mensImplied;

        public RedditSource(String sub, boolean mensImplied) {
            super("Reddit r/" + sub, "Community",
                    "https://www.reddit.com/r/" + sub + "/new.json?limit=100&raw_json=1",
                    "https://old.reddit.com/r/" + sub + "/new.json?limit=100&raw_json=1",
                    "https://www.reddit.com/r/" + sub + "/new/.rss?limit=100",
                    "https://api.pullpush.io/reddit/search/submission/?subreddit=" + sub + "&size=100&sort=desc&sort_type=created_utc");
            this.mensImplied = mensImplied;
        }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            if (url.contains(".rss")) {
                List<Feed> items = parseFeed(http.get(url, "application/atom+xml, application/xml", Http.APP_UA));
                rawItems = items.size();
                return postsToDeals(items, name, mensImplied);
            }
            String body = http.get(url, "application/json", Http.APP_UA);
            JSONObject root = new JSONObject(body);
            JSONArray children = root.has("data") && root.get("data") instanceof JSONObject
                    ? root.getJSONObject("data").getJSONArray("children") : root.getJSONArray("data");
            rawItems = children.length();
            List<Deal> out = new ArrayList<>();
            for (int i = 0; i < children.length(); i++) {
                JSONObject p = children.getJSONObject(i);
                if (p.has("data")) p = p.getJSONObject("data");
                if (p.optBoolean("stickied") || p.optBoolean("over_18") || p.optBoolean("removed_by_category", false)) continue;
                String title = Text.unescape(p.optString("title"));
                String flair = p.optString("link_flair_text", "");
                if (DealFilter.looksExpired(title, flair)) continue;
                String self = p.optString("selftext", "");
                if (!DealFilter.isMensApparel(title, self, mensImplied)) continue;
                Deal d = new Deal();
                d.title = title;
                d.url = "https://www.reddit.com" + p.optString("permalink");
                String link = p.optString("url_overridden_by_dest", p.optString("url", ""));
                if (link.startsWith("https://") && !AGGREGATOR.matcher(shortHost(link)).find()) d.direct = link;
                else d.direct = directLink(p.optString("selftext_html", ""));
                d.source = name;
                d.published = (long) (p.optDouble("created_utc", 0) * 1000);
                d.category = DealFilter.category(title + " " + self);
                DealFilter.readDiscount(d, title, self);
                out.add(d);
            }
            return out;
        }
    }

    // ------------------------------------------------------------------ Retailer pages: Boot Barn / Sheplers (Salesforce Commerce Cloud tiles)

    private static final Pattern SFCC_NAME = Pattern.compile("class=\"name-link\"\\s+href=\"([^\"]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern SFCC_ORIG = Pattern.compile("product-standard-price.*?<del>\\s*\\$([0-9,]+\\.[0-9]{2})\\s*</del>", Pattern.DOTALL);
    private static final Pattern SFCC_TOTAL = Pattern.compile("product-total-price[^\"]*\"[^>]*>(.*?)</span>", Pattern.DOTALL);
    private static final Pattern SFCC_SAVINGS = Pattern.compile("(\\d{1,2})% Total Savings");
    private static final Pattern PROMO = Pattern.compile("promotional-message[^>]*>(.*?)</div>", Pattern.DOTALL);
    private static final Pattern EXTRA = Pattern.compile("(?i)extra\\s+(\\d{1,2})%\\s*off");
    private static final Pattern CATALOG_ID = Pattern.compile("/(\\d{7,})\\.html");
    private static final Pattern MONEY = Pattern.compile("\\$([0-9,]+\\.[0-9]{2})");

    /** Parses Boot Barn / Sheplers product tiles: name, link, original (struck) and final price, stated savings, tile promo. */
    public static List<Deal> parseSfccTiles(String html, String source, String retailer) {
        List<Deal> out = new ArrayList<>();
        String[] tiles = html.split("data-pid=\"");
        for (int i = 1; i < tiles.length; i++) {
            String t = tiles[i];
            int end = t.indexOf("product-swatches");
            if (end > 0) t = t.substring(0, end);
            Matcher n = SFCC_NAME.matcher(t);
            if (!n.find()) continue;
            String name = Text.strip(n.group(2));
            String o = Text.first(SFCC_ORIG, t, 1);
            String total = Text.first(SFCC_TOTAL, t, 1);
            if (o == null || total == null) continue; // not reduced, or no price shown
            Matcher money = MONEY.matcher(total);
            if (!money.find()) continue;
            double sale = Text.money(money.group(1));
            if (money.find()) continue; // price range - discount is ambiguous
            Deal d = retailerDeal(name, Text.unescape(n.group(1)), source, retailer, Text.money(o), sale);
            String pid = Text.first(CATALOG_ID, d.url, 1);
            if (pid != null) d.productKey = "shp-catalog:" + pid;
            String stated = Text.first(SFCC_SAVINGS, t, 1);
            if (stated != null && Math.abs(Integer.parseInt(stated) - d.discount) > 2) {
                d.verified = false;
                d.note = "Page states " + stated + "% savings; computed " + d.discount + "% from listed prices";
            }
            Matcher pm = PROMO.matcher(t);
            if (pm.find()) {
                d.promo = Text.strip(pm.group(1));
                String extra = Text.first(EXTRA, d.promo, 1);
                if (extra != null) d.extraPct = Integer.parseInt(extra);
            }
            out.add(d);
        }
        return out;
    }

    static Deal retailerDeal(String name, String url, String source, String retailer, double orig, double sale) {
        Deal d = new Deal();
        d.title = name;
        d.url = url;
        d.direct = url;
        d.source = source;
        d.retailer = retailer;
        d.original = orig;
        d.sale = sale;
        d.discount = Text.pct(orig, sale);
        d.verified = d.discount > 0;
        d.category = DealFilter.category(name + " " + retailer);
        return d;
    }

    public static final class SfccSource extends Source {
        private final String retailer;
        private final int pages;

        public SfccSource(String retailer, String baseUrl, int pages) {
            super(retailer + " Sale (direct)", "Retailer", baseUrl);
            this.retailer = retailer;
            this.pages = pages;
        }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            List<Deal> out = new ArrayList<>();
            rawItems = 0;
            for (int p = 0; p < pages; p++) {
                String page = url + (url.contains("?") ? "&" : "?") + "sz=96&start=" + (p * 96);
                String html;
                try { html = http.get(page, "text/html,application/xhtml+xml", Http.BROWSER_UA); }
                catch (IOException e) { if (p == 0) throw e; break; }
                List<Deal> tiles = parseSfccTiles(html, name, retailer);
                rawItems += html.split("data-pid=\"").length - 1;
                if (tiles.isEmpty() && p == 0 && !html.contains("data-pid=")) throw new IOException("No product tiles in page");
                for (Deal d : tiles) if (isMensRetailItem(d.title, false)) out.add(d);
                if (!html.contains("data-pid=")) break;
            }
            return out;
        }
    }

    /** Retailer listings: men's items only (by name, or the whole page is a men's category). */
    static boolean isMensRetailItem(String name, boolean mensPage) {
        if (DealFilter.excludedTitle(name)) return false;
        return mensPage || Pattern.compile("(?i)\\b(men's|mens|men|unisex)\\b").matcher(name).find();
    }

    // ------------------------------------------------------------------ Ariat (SFCC with strike-through list price)

    private static final Pattern ARIAT_NAME = Pattern.compile("data-product-name=\"([^\"]+)\"");
    private static final Pattern ARIAT_CAT = Pattern.compile("item_category&quot;:&quot;([^&]+)&quot;");
    private static final Pattern ARIAT_URL = Pattern.compile("productUrl&quot;:&quot;(https://[^&]+(?:&amp;[^&]+)*?)&quot;");
    private static final Pattern ARIAT_LIST = Pattern.compile("strike-through list\">\\s*<span class=\"value\" content=\"([0-9.]+)\"");
    private static final Pattern ARIAT_SALE = Pattern.compile("class=\"sales\"[^>]*>\\s*<span class=\"value\" content=\"([0-9.]+)\"");
    private static final Pattern ARIAT_CODE = Pattern.compile("(?i)extra\\s+(\\d{1,2})%\\s+off[^.<]{0,40}?\\.?\\s*use code\\s+([A-Z0-9]{3,20})");

    public static List<Deal> parseAriat(String html, String source) {
        List<Deal> out = new ArrayList<>();
        Matcher code = ARIAT_CODE.matcher(html);
        String promo = code.find() ? "Extra " + code.group(1) + "% off sale with code " + code.group(2) + " (site banner)" : "";
        int extra = promo.isEmpty() ? 0 : Integer.parseInt(code.group(1));
        String[] tiles = html.split("class=\"product-tile-container");
        for (int i = 1; i < tiles.length; i++) {
            String t = tiles[i];
            String name = Text.first(ARIAT_NAME, t, 1), cat = Text.first(ARIAT_CAT, t, 1), url = Text.first(ARIAT_URL, t, 1);
            String list = Text.first(ARIAT_LIST, t, 1), sale = Text.first(ARIAT_SALE, t, 1);
            if (name == null || url == null || list == null || sale == null) continue;
            if (cat == null || !cat.trim().equalsIgnoreCase("Men")) continue;
            Deal d = retailerDeal("Ariat Men's " + Text.unescape(name), Text.unescape(url), source, "Ariat", Text.money(list), Text.money(sale));
            d.promo = promo;
            d.extraPct = extra;
            if (DealFilter.excludedTitle(d.title) || d.discount <= 0) continue;
            out.add(d);
        }
        return out;
    }

    public static final class AriatSource extends Source {
        public AriatSource() { super("Ariat Sale (direct)", "Retailer", "https://www.ariat.com/sale"); }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            List<Deal> out = new ArrayList<>();
            rawItems = 0;
            int start = 0;
            for (int p = 0; p < 4; p++) {
                String html;
                try { html = http.get(url + "?sz=96&start=" + start, "text/html", Http.BROWSER_UA); }
                catch (IOException e) { if (p == 0) throw e; break; }
                int tiles = html.split("class=\"product-tile-container").length - 1;
                if (tiles == 0) { if (p == 0) throw new IOException("No product tiles in page"); break; }
                rawItems += tiles;
                start += tiles;
                out.addAll(parseAriat(html, name));
            }
            return out;
        }
    }

    // ------------------------------------------------------------------ American Eagle (embedded product JSON with listPrice / salePrice)

    private static final Pattern AE_PRODUCT = Pattern.compile("\\{\"id\":\"([0-9_]+)\",\"type\":\"product\",\"attributes\":\\{(.*?)\\},\"relationships\"", Pattern.DOTALL);

    public static List<Deal> parseAmericanEagle(String html, String source) {
        List<Deal> out = new ArrayList<>();
        Matcher m = AE_PRODUCT.matcher(html);
        while (m.find()) {
            try {
                JSONObject a = new JSONObject("{" + m.group(2) + "}");
                if (a.optBoolean("isSoldOut") || a.optBoolean("isComingSoon")) continue;
                double list = a.optDouble("listPrice", 0), sale = a.optDouble("salePrice", 0);
                String path = a.optString("url", "");
                if (path.isEmpty() || list <= sale) continue;
                String name = a.optString("displayName");
                if (DealFilter.excludedTitle(name)) continue;
                Deal d = retailerDeal("American Eagle Men's " + name, "https://www.ae.com/us/en" + path, source, "American Eagle", list, sale);
                if (a.optBoolean("isClearance")) d.note = "Clearance";
                out.add(d);
            } catch (Exception ignored) { }
        }
        return out;
    }

    public static final class AmericanEagleSource extends Source {
        public AmericanEagleSource() {
            super("American Eagle Men's Clearance (direct)", "Retailer",
                    "https://www.ae.com/us/en/c/men/clearance/clrmens",
                    "https://www.ae.com/us/en/c/clrmens");
        }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            String html = http.get(url, "text/html", Http.BROWSER_UA);
            if (html.contains("redirectedFrom=plp") && !html.contains("\"listPrice\"")) throw new IOException("Redirected away from clearance page");
            List<Deal> deals = parseAmericanEagle(html, name);
            rawItems = html.split("\"type\":\"product\"").length - 1;
            if (rawItems == 0) throw new IOException("No product data in page");
            return deals;
        }
    }

    // ------------------------------------------------------------------ Ralph Lauren (SFCC grid; often blocked by Akamai)

    private static final Pattern RL_TILE_SPLIT = Pattern.compile("class=\"\\s*grid-tile ");
    private static final Pattern RL_LINK = Pattern.compile("href=\"(/[^\"]+?-P\\.html[^\"]*)\"");
    private static final Pattern RL_NAME = Pattern.compile("(?:class=\"name-link[^\"]*\"[^>]*>|data-pname=\"|class=\"product-name[^\"]*\"[^>]*>(?:\\s*<a[^>]*>)?)\\s*([^<\"]{4,140})");
    private static final Pattern RL_STD = Pattern.compile("Standard Price\\s*</span>\\s*\\$([0-9,]+\\.[0-9]{2})");
    private static final Pattern RL_SALE = Pattern.compile("Sale Price\\s*</span>(.{0,120}?)\\$([0-9,]+\\.[0-9]{2})", Pattern.DOTALL);

    public static List<Deal> parseRalphLauren(String html, String source) {
        List<Deal> out = new ArrayList<>();
        String[] tiles = RL_TILE_SPLIT.split(html);
        for (int i = 1; i < tiles.length; i++) {
            String t = tiles[i];
            String link = Text.first(RL_LINK, t, 1), std = Text.first(RL_STD, t, 1);
            Matcher s = RL_SALE.matcher(t);
            if (link == null || std == null || !s.find()) continue;
            String name = Text.first(RL_NAME, t, 1);
            if (name == null) name = link.replaceFirst("^.*/([^/]+)/[^/]+-P\\.html.*$", "$1").replace('-', ' ');
            name = Text.unescape(name).trim();
            if (DealFilter.excludedTitle(name)) continue;
            Deal d = retailerDeal("Ralph Lauren Men's " + name, "https://www.ralphlauren.com" + Text.unescape(link), source, "Ralph Lauren",
                    Text.money(std), Text.money(s.group(2)));
            if (s.group(1).contains("Select Colors")) d.note = "Sale price applies to select colors";
            if (d.discount > 0) out.add(d);
        }
        return out;
    }

    public static final class RalphLaurenSource extends Source {
        public RalphLaurenSource() { super("Ralph Lauren Men's Sale (direct)", "Retailer", "https://www.ralphlauren.com/men-sale", "https://www.ralphlauren.com/men-sale?start=0&sz=96"); }

        @Override protected List<Deal> parse(Http http, String url) throws Exception {
            String html = http.get(url, "text/html", Http.BROWSER_UA);
            rawItems = RL_TILE_SPLIT.split(html).length - 1;
            if (rawItems == 0) throw new IOException("No product grid in page");
            return parseRalphLauren(html, name);
        }
    }

    // ------------------------------------------------------------------ Registry

    /** Priority brands and communities, each queried independently and in parallel. */
    public static List<Source> all() {
        List<Source> s = new ArrayList<>();
        s.add(new SfccSource("Boot Barn", "https://www.bootbarn.com/sale/", 3));
        s.add(new SfccSource("Sheplers", "https://www.sheplers.com/sale/", 2));
        s.add(new AriatSource());
        s.add(new AmericanEagleSource());
        s.add(new RalphLaurenSource());
        s.add(new RedditSource("frugalmalefashion", true));
        s.add(new RssSource("Slickdeals Frontpage", false, "https://slickdeals.net/newsearch.php?mode=frontpage&searcharea=deals&searchin=first&rss=1",
                "https://slickdeals.net/rss.php", "https://feeds.feedburner.com/SlickdealsnetFP"));
        s.add(new RssSource("DealNews Men's Clothing", false, "https://www.dealnews.com/c202/Clothing-Accessories/Mens-Clothing/?rss=1",
                "https://www.dealnews.com/c202/Clothing-Accessories/?rss=1"));
        s.add(new RssSource("DealNews Today", false, "https://www.dealnews.com/?rss=1", "https://www.dealnews.com/rss/todays-edition"));
        s.add(new RssSource("Ben's Bargains", false, "https://bensbargains.com/rss/"));
        String[][] searches = {{"Boot Barn", "Boot Barn"}, {"Cavender's", "Cavenders"}, {"Sheplers", "Sheplers"},
                {"Ariat", "Ariat"}, {"Tecovas", "Tecovas"}, {"Wrangler", "Wrangler"}, {"Ralph Lauren", "Ralph Lauren"}, {"Levi's", "Levi's"},
                {"American Eagle", "American Eagle"}, {"Cowboy boots", "cowboy boots"}, {"Western wear", "western shirt"}, {"Men's clearance", "men's clearance"}};
        for (String[] q : searches) s.add(slickdealsSearch(q[0], q[1]));
        s.add(slickdealsSearch("Buckle", "Buckle", "buckle\\.com|store-slug=\"buckle|\\bat buckle\\b|\\[buckle\\]"));
        return s;
    }
}
