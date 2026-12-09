package com.dealhunter.app;

import android.content.SharedPreferences;

import com.dealhunter.app.core.Deal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Observed price history per deal link. Same storage keys as v1 ("history:" + url), so existing history is kept. */
final class PriceHistory {
    private PriceHistory() {}

    static String key(String url) { return "history:" + url; }

    /** Price to record: the sale price read from the source, else a single unambiguous price in the title. */
    static double observedPrice(Deal d) {
        if (d.sale > 0) return d.sale;
        String title = d.title;
        Matcher m = Pattern.compile("\\$([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{2})?)").matcher(title);
        if (!m.find()) return 0;
        double price = Double.parseDouble(m.group(1).replace(",", ""));
        if (m.find() || title.toLowerCase(Locale.US).matches(".*(from |starting at|up to|under |gift card|cashback|cash back|save \\$).*")) return 0;
        return price;
    }

    static void record(SharedPreferences p, Deal d) {
        double price = observedPrice(d);
        if (price <= 0) return;
        for (String url : d.direct.isEmpty() || d.direct.equals(d.url) ? new String[]{d.url} : new String[]{d.url, d.direct}) {
            try {
                JSONArray h = new JSONArray(p.getString(key(url), "[]"));
                if (h.length() > 0 && h.getJSONObject(h.length() - 1).getDouble("price") == price) continue;
                h.put(new JSONObject().put("price", price).put("time", System.currentTimeMillis()).put("original", d.original));
                while (h.length() > 200) h.remove(0);
                p.edit().putString(key(url), h.toString()).apply();
            } catch (Exception ignored) { }
        }
    }

    static String summary(SharedPreferences p, Deal d) {
        try {
            JSONArray h = new JSONArray(p.getString(key(d.url), "[]"));
            if (h.length() == 0 && !d.direct.isEmpty()) h = new JSONArray(p.getString(key(d.direct), "[]"));
            if (h.length() == 0) return "No unambiguous price recorded yet.";
            double min = Double.MAX_VALUE;
            StringBuilder rows = new StringBuilder();
            SimpleDateFormat f = new SimpleDateFormat("MMM d, yyyy HH:mm", Locale.US);
            for (int i = 0; i < h.length(); i++) {
                JSONObject v = h.getJSONObject(i);
                double price = v.getDouble("price");
                min = Math.min(min, price);
                rows.append(f.format(new Date(v.getLong("time")))).append("  ").append(String.format(Locale.US, "$%.2f", price)).append("\n");
            }
            double latest = h.getJSONObject(h.length() - 1).getDouble("price");
            return String.format(Locale.US, "Latest observed: $%.2f\nLowest observed: $%.2f\n", latest, min)
                    + (h.length() > 1 ? String.format(Locale.US, "Previous: $%.2f\n", h.getJSONObject(h.length() - 2).getDouble("price")) : "")
                    + "\n" + rows + "\n" + (d.verified ? "Prices read from the retailer's page during your scans."
                    : "Prices as advertised in the deal post; not checked against the retailer.");
        } catch (Exception e) {
            return "History unavailable.";
        }
    }
}
