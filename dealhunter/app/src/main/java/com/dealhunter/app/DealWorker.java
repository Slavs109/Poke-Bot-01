package com.dealhunter.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.dealhunter.app.core.Deal;
import com.dealhunter.app.core.DealEngine;
import com.dealhunter.app.core.Http;
import com.dealhunter.app.core.Sources;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DealWorker extends Worker {
    /** A failed source may reuse its last good results for this long; older results are dropped as possibly expired. */
    static final long LAST_GOOD_MAX_AGE = 12L * 3600 * 1000;

    public DealWorker(Context c, WorkerParameters p) { super(c, p); }

    @Override public Result doWork() {
        return scan(getApplicationContext()) ? Result.success() : Result.retry();
    }

    static synchronized boolean scan(Context c) {
        SharedPreferences p = c.getSharedPreferences("deals", 0);
        long now = System.currentTimeMillis();
        DealEngine.Report r = new DealEngine(new Http(), Sources.all()).run(now);
        SharedPreferences.Editor e = p.edit();
        List<Deal> pool = new ArrayList<>();
        JSONArray statuses = new JSONArray();
        int reused = 0;
        for (DealEngine.Status s : r.statuses) {
            try {
                statuses.put(new JSONObject().put("name", s.name).put("kind", s.kind).put("ok", s.ok).put("raw", s.raw)
                        .put("matches", s.matches).put("ms", s.ms).put("error", s.error).put("via", s.via));
            } catch (Exception ignored) { }
            if (s.ok) {
                List<Deal> d = r.bySource.get(s.name);
                pool.addAll(d);
                e.putString("src:" + s.name, toJson(d).toString()).putLong("srcTime:" + s.name, now);
            } else {
                long t = p.getLong("srcTime:" + s.name, 0);
                if (t > 0 && now - t < LAST_GOOD_MAX_AGE) {
                    List<Deal> old = DealEngine.keep(fromJson(p.getString("src:" + s.name, "[]")), now);
                    String when = new SimpleDateFormat("MMM d h:mm a", Locale.US).format(new Date(t));
                    for (Deal d : old) d.note = (d.note.isEmpty() ? "" : d.note + " · ") + "From last successful check " + when;
                    pool.addAll(old);
                    reused++;
                }
            }
        }
        List<Deal> deals = DealEngine.dedupe(pool);
        for (Deal d : deals) PriceHistory.record(p, d);
        int ok = r.okCount();
        String status = ok + "/" + r.statuses.size() + " sources OK · " + deals.size() + " deals ≥" + DealEngine.MIN_DISCOUNT + "%"
                + (reused > 0 ? " · " + reused + " cached" : "") + " · " + new SimpleDateFormat("h:mm a", Locale.US).format(new Date(now));
        if (ok == 0) status = "All sources failed – check your connection. Tap Sources for details.";
        e.putString("statuses", statuses.toString()).putString("status", status);
        e.putString("results", toJson(deals).toString());
        e.apply();
        notifyDeals(c, p, deals);
        return ok > 0;
    }

    static void notifyDeals(Context c, SharedPreferences p, List<Deal> deals) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("deals", "Exceptional deals", NotificationManager.IMPORTANCE_HIGH));
        if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        int threshold = p.getInt("alert", 70);
        for (Deal d : deals) {
            String key = "alert:" + d.url;
            if (d.discount < threshold || d.discount <= p.getInt(key, 0)) continue;
            String link = d.direct.isEmpty() ? d.url : d.direct;
            PendingIntent pi = PendingIntent.getActivity(c, key.hashCode(), new Intent(Intent.ACTION_VIEW, Uri.parse(link)), PendingIntent.FLAG_IMMUTABLE);
            String price = d.sale > 0 && d.original > 0 ? String.format(Locale.US, " · $%.2f (was $%.2f)", d.sale, d.original) : "";
            nm.notify(key.hashCode(), new Notification.Builder(c, "deals").setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(d.discount + "% off" + (d.verified ? " · verified" : "") + price)
                    .setContentText(d.title).setStyle(new Notification.BigTextStyle().bigText(d.title + "\n" + d.source))
                    .setContentIntent(pi).setAutoCancel(true).build());
            p.edit().putInt(key, d.discount).apply();
        }
    }

    static JSONArray toJson(List<Deal> deals) {
        JSONArray a = new JSONArray();
        for (Deal d : deals) {
            try {
                a.put(new JSONObject().put("title", d.title).put("url", d.url).put("direct", d.direct).put("source", d.source)
                        .put("retailer", d.retailer).put("category", d.category).put("original", d.original).put("sale", d.sale)
                        .put("extraPct", d.extraPct).put("promo", d.promo).put("discount", d.discount).put("verified", d.verified)
                        .put("published", d.published).put("note", d.note));
            } catch (Exception ignored) { }
        }
        return a;
    }

    static List<Deal> fromJson(String json) {
        List<Deal> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) out.add(fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static Deal fromJson(JSONObject o) {
        Deal d = new Deal();
        d.title = o.optString("title");
        d.url = o.optString("url");
        d.direct = o.optString("direct");
        d.source = o.optString("source");
        d.retailer = o.optString("retailer");
        d.category = o.optString("category", "Clothing");
        d.original = o.optDouble("original", 0);
        d.sale = o.optDouble("sale", 0);
        d.extraPct = o.optInt("extraPct");
        d.promo = o.optString("promo");
        d.discount = o.optInt("discount");
        d.verified = o.optBoolean("verified");
        d.published = o.optLong("published");
        d.note = o.optString("note");
        return d;
    }
}
