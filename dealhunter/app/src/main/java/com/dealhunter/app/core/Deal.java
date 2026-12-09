package com.dealhunter.app.core;

import java.util.Locale;

/** One deal found by a source. Every value comes from fetched source data; nothing is invented. */
public final class Deal {
    public String title = "";
    /** Link the user opens: the retailer product page for direct sources, the deal post for aggregators. */
    public String url = "";
    /** Direct retailer product link when known. */
    public String direct = "";
    public String source = "";
    public String retailer = "";
    public String category = "Clothing";
    /** Original / list price shown by the source; 0 when unknown. */
    public double original;
    /** Current sale price shown by the source; 0 when unknown. */
    public double sale;
    /** Extra promo percentage (e.g. "Extra 10% off") shown alongside the item; 0 when none. */
    public int extraPct;
    public String promo = "";
    /** Discount percentage from original to sale. */
    public int discount;
    /** True when original and sale prices were both read from the retailer's own page. */
    public boolean verified;
    /** Epoch millis the post was published; 0 for live retailer listings. */
    public long published;
    public String note = "";
    /** Shared product id across sister stores (Boot Barn / Sheplers use the same catalog); empty if none. */
    public String productKey = "";

    /** Final price if the extra promo stacks on the sale price; 0 when no extra promo. */
    public double stackedPrice() {
        return extraPct > 0 && sale > 0 ? Math.round(sale * (100 - extraPct)) / 100.0 : 0;
    }

    public int stackedDiscount() {
        double s = stackedPrice();
        return s > 0 && original > s ? Text.pct(original, s) : discount;
    }

    /** Key used to collapse the same product reported by several sources. */
    public String dedupeKey() {
        if (!productKey.isEmpty()) return "p:" + productKey;
        String link = !direct.isEmpty() ? direct : (verified ? url : "");
        if (!link.isEmpty()) {
            String k = link.toLowerCase(Locale.US).replaceFirst("^https?://(www\\.)?", "");
            int q = k.indexOf('?');
            return "u:" + (q >= 0 ? k.substring(0, q) : k);
        }
        return "t:" + title.toLowerCase(Locale.US).replaceAll("[^a-z0-9$.%]+", " ").trim();
    }

    @Override public String toString() {
        return String.format(Locale.US, "%d%% %s | %s | orig=%.2f sale=%.2f%s | %s", discount,
                verified ? "VERIFIED" : "advertised", title, original, sale,
                extraPct > 0 ? " +extra " + extraPct + "%" : "", url);
    }
}
