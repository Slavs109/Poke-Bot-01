package com.dealhunter.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.dealhunter.app.core.Deal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    LinearLayout root, feed;
    TextView status;
    int minimum = 50;
    boolean saved = false, verifiedOnly = false;
    String category = "All";
    SharedPreferences prefs;

    TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setPadding(16, 10, 16, 10);
        return t;
    }

    Button button(String s, Runnable r) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(v -> r.run());
        return b;
    }

    Spinner spinner(String[] items, java.util.function.IntConsumer onPick) {
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> p) { }
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { onPick.accept(pos); render(); }
        });
        return sp;
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("deals", 0);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 48, 20, 24);
        root.setBackgroundColor(0xff111827);
        setContentView(root);
        root.addView(text("DEALHUNTER", 30));
        root.addView(text("Men’s clothing, boots & western wear · 50%+ off", 14));
        LinearLayout nav = new LinearLayout(this);
        nav.addView(button("Discover", () -> { saved = false; render(); }));
        nav.addView(button("Saved", () -> { saved = true; render(); }));
        nav.addView(button("Alerts", this::settings));
        nav.addView(button("Sources", this::sources));
        root.addView(nav);
        LinearLayout filters = new LinearLayout(this);
        String[] cats = {"All", "Cowboy & Western Boots", "Western Wear", "Boots", "Clothing"};
        filters.addView(spinner(new String[]{"50%+ off", "60%+ off", "70%+ off", "80%+ off", "90%+ off"}, pos -> minimum = 50 + pos * 10));
        filters.addView(spinner(cats, pos -> category = cats[pos]));
        filters.addView(spinner(new String[]{"All deals", "Verified only"}, pos -> verifiedOnly = pos == 1));
        root.addView(filters);
        root.addView(button("Refresh deals", this::refresh));
        status = text("", 13);
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        feed = new LinearLayout(this);
        feed.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(feed);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("deal-scan", ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(DealWorker.class, 30, TimeUnit.MINUTES)
                        .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build());
        render();
        refresh();
    }

    void settings() {
        String[] choices = {"Off", "50%+", "60%+", "70%+", "80%+", "90%+"};
        int[] values = {101, 50, 60, 70, 80, 90};
        new AlertDialog.Builder(this).setTitle("Notify me about").setItems(choices, (d, i) -> prefs.edit().putInt("alert", values[i]).apply()).show();
    }

    void sources() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray a = new JSONArray(prefs.getString("statuses", "[]"));
            if (a.length() == 0) sb.append("No scan yet.");
            for (int i = 0; i < a.length(); i++) {
                JSONObject s = a.getJSONObject(i);
                sb.append(s.getBoolean("ok") ? "✅ " : "❌ ").append(s.getString("name")).append("\n   ");
                if (s.getBoolean("ok")) sb.append(s.getInt("raw")).append(" items read · ").append(s.getInt("matches")).append(" deals ≥50%");
                else sb.append(s.optString("error"));
                sb.append(" · ").append(s.optLong("ms")).append(" ms\n\n");
            }
        } catch (Exception e) {
            sb.append("Unavailable");
        }
        TextView t = text(sb.toString(), 13);
        t.setTextColor(Color.BLACK);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this).setTitle("Source status (last scan)").setView(sv).setPositiveButton("Close", null).show();
    }

    void refresh() {
        status.setText("Checking " + com.dealhunter.app.core.Sources.all().size() + " sources in parallel…");
        new Thread(() -> { DealWorker.scan(this); runOnUiThread(this::render); }).start();
    }

    void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
    }

    void render() {
        if (feed == null) return;
        feed.removeAllViews();
        status.setText(prefs.getString("status", "No scan yet"));
        List<Deal> deals = DealWorker.fromJson(prefs.getString(saved ? "saved" : "results", "[]"));
        int count = 0;
        for (Deal d : deals) {
            if (!saved && (d.discount < minimum || (verifiedOnly && !d.verified) || (!category.equals("All") && !category.equals(d.category)))) continue;
            count++;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(0xff253246);
            TextView heading = text(d.discount + "% OFF" + (d.verified ? "  ✓ verified" : ""), 22);
            heading.setTextColor(d.verified ? 0xff6ee7b7 : 0xfffcd34d);
            card.addView(heading);
            card.addView(text(d.title, 17));
            if (d.sale > 0 && d.original > 0)
                card.addView(text(String.format(Locale.US, "$%.2f  (was $%.2f)", d.sale, d.original), 16));
            if (d.extraPct > 0 && d.stackedPrice() > 0 && d.original > 0)
                card.addView(text(String.format(Locale.US, "With extra %d%% promo: $%.2f (%d%% total) – applied at checkout, confirm in cart",
                        d.extraPct, d.stackedPrice(), d.stackedDiscount()), 13));
            if (!d.promo.isEmpty()) card.addView(text("Promo: " + d.promo, 12));
            if (!d.note.isEmpty()) card.addView(text(d.note, 12));
            card.addView(text(d.source + " · " + d.category + " · " + (d.verified ? "Prices read from retailer page" : "Advertised in post – not verified"), 12));
            String link = d.direct.isEmpty() ? d.url : d.direct;
            card.addView(button(d.direct.isEmpty() ? "Open deal post" : "Open product", () -> open(link)));
            if (!d.direct.isEmpty() && !d.direct.equals(d.url)) card.addView(button("Original deal post", () -> open(d.url)));
            card.addView(button("Price history", () -> new AlertDialog.Builder(this).setTitle("Observed price history")
                    .setMessage(PriceHistory.summary(prefs, d)).setPositiveButton("Close", null).show()));
            card.addView(button(saved ? "Remove" : "Save", () -> {
                List<Deal> old = DealWorker.fromJson(prefs.getString("saved", "[]"));
                old.removeIf(x -> x.url.equals(d.url));
                if (!saved) old.add(d);
                prefs.edit().putString("saved", DealWorker.toJson(old).toString()).apply();
                render();
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = 16;
            feed.addView(card, lp);
        }
        if (count == 0) feed.addView(text(saved ? "No saved deals" : "No deals at this discount right now. Tap Sources to see what was checked.", 16));
    }
}
