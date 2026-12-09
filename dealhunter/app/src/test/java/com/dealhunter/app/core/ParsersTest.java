package com.dealhunter.app.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Offline tests built from markup captured from the live sites on 2026-12-08. */
public class ParsersTest {

    @Test public void rssWithDoctypeParsesWithoutXercesFeature() throws Exception {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE rss [<!ENTITY x \"y\">]><rss version=\"2.0\" xmlns:content=\"http://purl.org/rss/1.0/modules/content/\"><channel>"
                + "<item><title>Men's Ariat Boots $59.99 (reg. $199.99)</title><link>https://slickdeals.net/f/1</link>"
                + "<description><![CDATA[<a href=\"https://slickdeals.net/click?x=1\">x</a> <a href=\"https://www.bootbarn.com/p/1.html\">Boot Barn</a>]]></description>"
                + "<pubDate>Tue, 08 Dec 2026 20:59:53 -0500</pubDate></item></channel></rss>";
        List<Sources.Feed> items = Sources.parseFeed(xml);
        assertEquals(1, items.size());
        assertTrue(items.get(0).published > 0);
        List<Deal> d = Sources.postsToDeals(items, "t", false);
        assertEquals(1, d.size());
        assertEquals(70, d.get(0).discount);
        assertEquals(199.99, d.get(0).original, 0.001);
        assertEquals("https://www.bootbarn.com/p/1.html", d.get(0).direct);
    }

    @Test public void atomFeed() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><title>[Tecovas] The Cartwright Boot $120 (was $275)</title>"
                + "<link href=\"https://www.reddit.com/r/frugalmalefashion/comments/abc/x/\"/><updated>2026-12-08T10:00:00+00:00</updated>"
                + "<content type=\"html\">&lt;a href=&quot;https://www.tecovas.com/products/the-cartwright&quot;&gt;[link]&lt;/a&gt;</content></entry></feed>";
        List<Deal> d = Sources.postsToDeals(Sources.parseFeed(xml), "r", true);
        assertEquals(1, d.size());
        assertEquals(56, d.get(0).discount);
        assertEquals("https://www.tecovas.com/products/the-cartwright", d.get(0).direct);
        assertEquals("Cowboy & Western Boots", d.get(0).category);
    }

    @Test public void discountRules() {
        Deal d = new Deal();
        DealFilter.readDiscount(d, "Foot Locker Cyber Week Sale: Up to 60% off + free shipping", "Men's PUMA Hali 1 sneakers drop to $35, down from $130.");
        assertEquals(73, d.discount);
        d = new Deal();
        DealFilter.readDiscount(d, "Levi's Sale: Up to 70% off", "Shop now");
        assertEquals(0, d.discount); // "up to" is not an item discount
        d = new Deal();
        DealFilter.readDiscount(d, "Wrangler Men's Jeans 40% off + extra 20% off", "");
        assertEquals(52, d.discount);
        assertFalse(DealFilter.isMensApparel("Women's Ariat Boots 60% off", "", true));
        assertFalse(DealFilter.isMensApparel("Instant Pot 50% off", "men", false));
        assertTrue(DealFilter.isMensApparel("Ariat Sport Patriot Western Boot $93", "for men", false));
        assertTrue(DealFilter.looksExpired("[Boot Barn] clearance - EXPIRED", ""));
        assertFalse(DealFilter.looksExpired("Extended sizes on sale", ""));
    }

    static final String BOOTBARN_TILE = "<div class=\"product-tile\" data-pid=\"2000442488\"><a class=\"thumb-link\" href=\"x\"></a>"
            + "<h6 class=\"product-name\"> <a class=\"name-link\" href=\"https://www.bootbarn.com/ariat-mens-highland/2000442488.html?dwvar_2000442488_color=200\" title=\"Go\"> Ariat Men&#39;s Highland Toughstock Western Boots </a> </h6>"
            + "<div class=\"product-pricing\"> <div class=\"product-prices-container\"> <span class=\"product-standard-price\" title=\"Standard Price \"> <small>Original Price</small> <del>$219.99</del> </span>"
            + " <span class=\"product-total-price savings\" title=\"Total Price\"> $99.97 </span> </div> <span class=\"product-sales-price product-total-savings\" title=\"Total Savings\"> 54% Total Savings </span> </div>"
            + "<div class=\"product-promo\"> <div class=\"promotional-message\" promotion-id=\"HITS-10-off-clearance\"> Extra 10% Off </div> </div><div class=\"product-swatches\"></div>";

    @Test public void bootBarnTiles() {
        String womens = BOOTBARN_TILE.replace("Ariat Men&#39;s", "Ariat Women&#39;s").replace("2000442488", "2000000001");
        String range = BOOTBARN_TILE.replace("$99.97", "$19.18 - $33.97").replace("2000442488", "2000000002");
        List<Deal> d = Sources.parseSfccTiles("<html>" + BOOTBARN_TILE + womens + range + "</html>", "Boot Barn Sale (direct)", "Boot Barn");
        List<Deal> mens = new ArrayList<>();
        for (Deal x : d) if (Sources.isMensRetailItem(x.title, false)) mens.add(x);
        assertEquals(1, mens.size());
        Deal b = mens.get(0);
        assertEquals("Ariat Men's Highland Toughstock Western Boots", b.title);
        assertEquals(54, b.discount);
        assertTrue(b.verified);
        assertEquals(10, b.extraPct);
        assertEquals(89.97, b.stackedPrice(), 0.01);
        assertEquals("Cowboy & Western Boots", b.category);
    }

    @Test public void sisterStoresCollapseToCheapest() {
        List<Deal> all = new ArrayList<>(Sources.parseSfccTiles(BOOTBARN_TILE, "Boot Barn", "Boot Barn"));
        all.addAll(Sources.parseSfccTiles(BOOTBARN_TILE.replace("$99.97", "$99.00").replace("www.bootbarn.com", "www.sheplers.com"), "Sheplers", "Sheplers"));
        List<Deal> out = DealEngine.dedupe(DealEngine.keep(all, System.currentTimeMillis()));
        assertEquals(1, out.size());
        assertEquals(99.00, out.get(0).sale, 0.001);
    }

    @Test public void ariatTiles() {
        String tile = "<div class=\"product-tile-container js-product-tile\" data-pid=\"10031424\" data-master-id=\"P20685_M_APP\" data-product-name=\"New Team Softshell Jacket\" >"
                + "<div data-datalayer=\"{&quot;item_category&quot;:&quot;Men&quot;,&quot;productUrl&quot;:&quot;https://www.ariat.com/P20685_M_APP.html?dwvar_P20685__M__APP_color=BLACK&quot;}\">"
                + "<del data-each=\"/ea\"> <span class=\"strike-through list\"> <span class=\"value\" content=\"149.95\"> $149.95 </span> </span> </del>"
                + " <span class=\"sales\" data-each=\"/ea\"> <span class=\"value\" content=\"69.99\"> $69.99 </span> </span>";
        List<Deal> d = Sources.parseAriat("Extra 20% off Sale. Use code SAVE20 at checkout." + tile + tile.replace("&quot;Men&quot;", "&quot;Women&quot;"), "Ariat");
        assertEquals(1, d.size());
        assertEquals(53, d.get(0).discount);
        assertEquals(20, d.get(0).extraPct);
        assertEquals("https://www.ariat.com/P20685_M_APP.html?dwvar_P20685__M__APP_color=BLACK", d.get(0).url);
    }

    @Test public void americanEagleJson() {
        String html = "x{\"id\":\"1165_4983_167\",\"type\":\"product\",\"attributes\":{\"salePrice\":15.98,\"displayName\":\"AE Boxy Fit Pique Polo Shirt\",\"url\":\"/p/men/tops/polos/ae-boxy-fit-pique-polo-shirt/1165_4983_167\","
                + "\"colorSwatches\":[{\"id\":\"1\",\"name\":\"Navy\"}],\"isClearance\":true,\"isSoldOut\":false,\"listPrice\":39.95},\"relationships\":{}},"
                + "{\"id\":\"1165_1\",\"type\":\"product\",\"attributes\":{\"salePrice\":10,\"displayName\":\"Sold Out Tee\",\"url\":\"/p/x\",\"isSoldOut\":true,\"listPrice\":40},\"relationships\":{}}";
        List<Deal> d = Sources.parseAmericanEagle(html, "AE");
        assertEquals(1, d.size());
        assertEquals(60, d.get(0).discount);
        assertEquals("https://www.ae.com/us/en/p/men/tops/polos/ae-boxy-fit-pique-polo-shirt/1165_4983_167", d.get(0).url);
    }

    @Test public void dedupePrefersVerifiedAndDropsStale() {
        Deal a = new Deal(); a.title = "Ariat Men's Boot"; a.url = "https://slickdeals.net/f/1"; a.direct = "https://www.bootbarn.com/p/1.html?utm=x"; a.discount = 60;
        Deal b = new Deal(); b.title = "Ariat Men's Boot"; b.url = "https://www.bootbarn.com/p/1.html"; b.direct = b.url; b.discount = 55; b.verified = true; b.original = 200; b.sale = 90;
        Deal old = new Deal(); old.title = "Old"; old.url = "https://slickdeals.net/f/2"; old.discount = 70; old.published = 1;
        Deal low = new Deal(); low.title = "Low"; low.url = "https://x.com/a"; low.discount = 30;
        List<Deal> kept = DealEngine.keep(Arrays.asList(a, b, old, low), System.currentTimeMillis());
        assertEquals(2, kept.size());
        List<Deal> out = DealEngine.dedupe(kept);
        assertEquals(1, out.size());
        assertTrue(out.get(0).verified);
    }
}
