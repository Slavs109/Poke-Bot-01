package com.dealhunter.app.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether a deal post is men's clothing / boots / western wear and reads the discount the post
 * actually states. Only prices and percentages printed in the post are used; "up to N%" sale-event
 * claims are not counted as an item discount.
 */
public final class DealFilter {
    private DealFilter() {}

    private static final Pattern EXCLUDE_TITLE = Pattern.compile(
            "\\b(women|women's|women’s|womens|ladies|kids|kid's|children|girls|boys|toddler|baby|infant|expired|sold out|dead)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern APPAREL = Pattern.compile(
            "\\b(shoes?|boots?|cowboy|western|ropers?|wellingtons?|sneakers?|shirts?|t-shirts?|tees?|jeans|denim|pants|jackets?|hoodies?|"
            + "shorts|polos?|sweaters?|clothing|apparel|coats?|vests?|socks|underwear|chinos|suits?|blazers?|flannels?|outerwear|"
            + "sandals?|loafers?|chukkas?|workwear|westernwear|pearl snap|cowboy hats?|hats?|belts?|buckles?|activewear|fleece|"
            + "joggers|menswear|trucker|overalls)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MENS = Pattern.compile("\\b(men|mens|men's|men’s|menswear|unisex|gentlemen)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WESTERN = Pattern.compile("\\b(cowboy|western|ropers?|boot barn|sheplers|cavender|ariat|tecovas|wrangler|justin|lucchese|stetson|pearl snap)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BOOTS = Pattern.compile("\\bboots?\\b", Pattern.CASE_INSENSITIVE);

    private static final String MONEY = "\\$\\s?([0-9]{1,4}(?:,[0-9]{3})*(?:\\.[0-9]{2})?)";
    /** "$19.99 (reg. $60)", "$35, down from $130", "$49 list $120" ... sale first, then original. */
    private static final Pattern SALE_THEN_ORIG = Pattern.compile(MONEY
            + "\\s*(?:\\(|,|;|-|–|—|\\s)?\\s*(?:was|reg(?:ular)?\\.?|originally|orig\\.?|list(?: price)?|msrp|retail|down from|marked down from|normally|from a regular)\\s*[:]?\\s*"
            + MONEY, Pattern.CASE_INSENSITIVE);
    /** "$130 → $35", "was $130, now $35", "from $130 to $35". */
    private static final Pattern ORIG_THEN_SALE = Pattern.compile("(?:was|reg(?:ular)?\\.?|from)\\s*" + MONEY
            + "\\s*(?:,|;|-|–|—|→|->)?\\s*(?:now|to|is now|sale)\\s*" + MONEY, Pattern.CASE_INSENSITIVE);
    private static final Pattern PCT_OFF = Pattern.compile("(?<![\\d.])(\\d{1,2})\\s*%\\s*(?:off|discount|savings)", Pattern.CASE_INSENSITIVE);
    private static final Pattern UP_TO_PCT = Pattern.compile("(?:up\\s*to|as much as|save up to)\\s*(\\d{1,2})\\s*%", Pattern.CASE_INSENSITIVE);
    private static final Pattern STACK = Pattern.compile("(?<![\\d.])(\\d{1,2})\\s*%\\s*off\\s*(?:\\+|plus|and|&)\\s*(?:an\\s+)?(?:extra|additional)\\s*(\\d{1,2})\\s*%\\s*off", Pattern.CASE_INSENSITIVE);

    public static boolean excludedTitle(String title) {
        return EXCLUDE_TITLE.matcher(title).find();
    }

    public static boolean isMensApparel(String title, String body, boolean mensImplied) {
        if (excludedTitle(title)) return false;
        String all = title + " " + body;
        if (!APPAREL.matcher(title).find() && !WESTERN.matcher(title).find()) return false;
        return mensImplied || MENS.matcher(all).find();
    }

    public static String category(String text) {
        boolean western = WESTERN.matcher(text).find();
        if (BOOTS.matcher(text).find()) return western ? "Cowboy & Western Boots" : "Boots";
        return western ? "Western Wear" : "Clothing";
    }

    /**
     * Reads the discount the post states. Fills deal.original / deal.sale when a price pair is printed,
     * otherwise deal.discount comes from an explicit "N% off" in the title (or a stacked "N% off + extra M%").
     */
    public static void readDiscount(Deal d, String title, String body) {
        String text = title + " \n " + body;
        double sale = 0, orig = 0;
        Matcher m = SALE_THEN_ORIG.matcher(text);
        while (m.find()) {
            double s = Text.money(m.group(1)), o = Text.money(m.group(2));
            if (o > s && s > 0 && Text.pct(o, s) > Text.pct(orig, sale)) { sale = s; orig = o; }
        }
        m = ORIG_THEN_SALE.matcher(text);
        while (m.find()) {
            double o = Text.money(m.group(1)), s = Text.money(m.group(2));
            if (o > s && s > 0 && Text.pct(o, s) > Text.pct(orig, sale)) { sale = s; orig = o; }
        }
        int pairPct = Text.pct(orig, sale);
        if (pairPct > 0) { d.original = orig; d.sale = sale; }

        int titlePct = 0;
        String titleNoUpTo = UP_TO_PCT.matcher(title).replaceAll(" ");
        m = PCT_OFF.matcher(titleNoUpTo);
        while (m.find()) titlePct = Math.max(titlePct, Integer.parseInt(m.group(1)));
        m = STACK.matcher(titleNoUpTo);
        if (m.find()) {
            int first = Integer.parseInt(m.group(1)), extra = Integer.parseInt(m.group(2));
            titlePct = Math.max(titlePct, (int) Math.floor(100 - (100 - first) * (100 - extra) / 100.0));
            d.extraPct = extra;
            d.note = "Stacked: " + first + "% off + extra " + extra + "% (as stated in post)";
        }
        d.discount = Math.max(pairPct, titlePct);
        if (pairPct == 0 && titlePct == 0 && UP_TO_PCT.matcher(title).find())
            d.note = "Sale event (\"up to\") – no specific item price stated";
    }

    private static final Pattern EXPIRED = Pattern.compile("\\b(expired|sold out|dead|ended|no longer available|oos|out of stock)\\b", Pattern.CASE_INSENSITIVE);

    public static boolean looksExpired(String title, String flair) {
        return EXPIRED.matcher(title + " " + (flair == null ? "" : flair)).find();
    }
}
