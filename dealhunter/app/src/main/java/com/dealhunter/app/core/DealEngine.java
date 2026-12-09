package com.dealhunter.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Runs every source in parallel, then filters, verifies, expires and de-duplicates the results. */
public final class DealEngine {
    public static final int MIN_DISCOUNT = 50;
    /** Community posts older than this are treated as expired. */
    public static final long MAX_POST_AGE_MS = 10L * 24 * 3600 * 1000;

    public static final class Status {
        public String name, kind, error = "", via = "";
        public boolean ok;
        public int raw, matches;
        public long ms;

        @Override public String toString() {
            return (ok ? "OK  " : "FAIL") + " " + name + " · " + raw + " items · " + matches + " deals ≥" + MIN_DISCOUNT + "% · " + ms + " ms"
                    + (ok ? " · " + Sources.shortHost(via) : " · " + error);
        }
    }

    public static final class Report {
        public final List<Deal> deals = new ArrayList<>();
        public final List<Status> statuses = new ArrayList<>();
        /** Per-source deals before cross-source de-duplication (used for last-good caching). */
        public final Map<String, List<Deal>> bySource = new LinkedHashMap<>();

        public int okCount() { int n = 0; for (Status s : statuses) if (s.ok) n++; return n; }
    }

    private final Http http;
    private final List<Sources.Source> sources;

    public DealEngine(Http http, List<Sources.Source> sources) {
        this.http = http;
        this.sources = sources;
    }

    public Report run(long now) {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Status>> futures = new ArrayList<>();
        final Map<String, List<Deal>> found = new java.util.concurrent.ConcurrentHashMap<>();
        for (final Sources.Source src : sources) {
            futures.add(pool.submit(() -> {
                Status st = new Status();
                st.name = src.name;
                st.kind = src.kind;
                long t0 = System.currentTimeMillis();
                try {
                    List<Deal> deals = keep(src.fetch(http), now);
                    found.put(src.name, deals);
                    st.ok = true;
                    st.via = src.usedUrl;
                    st.raw = src.rawItems;
                    st.matches = deals.size();
                } catch (Exception e) {
                    st.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                st.ms = System.currentTimeMillis() - t0;
                return st;
            }));
        }
        Report r = new Report();
        long deadline = System.currentTimeMillis() + 90_000;
        for (int i = 0; i < futures.size(); i++) {
            Status st;
            try {
                st = futures.get(i).get(Math.max(1, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                futures.get(i).cancel(true);
                st = new Status();
                st.name = sources.get(i).name;
                st.kind = sources.get(i).kind;
                st.error = "Timed out";
            }
            r.statuses.add(st);
            List<Deal> d = found.get(st.name);
            if (st.ok && d != null) r.bySource.put(st.name, d);
        }
        pool.shutdownNow();
        List<Deal> all = new ArrayList<>();
        for (List<Deal> d : r.bySource.values()) all.addAll(d);
        r.deals.addAll(dedupe(all));
        return r;
    }

    /** Filters one source's results: real link, ≥50% stated/verified discount, not expired, sane numbers. */
    public static List<Deal> keep(List<Deal> in, long now) {
        List<Deal> out = new ArrayList<>();
        for (Deal d : in) {
            if (d.title.isEmpty() || !d.url.startsWith("https://")) continue;
            if (d.discount < MIN_DISCOUNT || d.discount > 95) continue;
            if (d.published > 0 && now - d.published > MAX_POST_AGE_MS) continue;
            if (d.original > 0 && d.sale > 0 && d.sale >= d.original) continue;
            out.add(d);
        }
        return out;
    }

    /** Collapses the same product from several sources, preferring retailer-verified prices, then the bigger discount. */
    public static List<Deal> dedupe(List<Deal> all) {
        Map<String, Deal> best = new LinkedHashMap<>();
        for (Deal d : all) {
            String k = d.dedupeKey();
            Deal cur = best.get(k);
            if (cur == null || better(d, cur)) best.put(k, d);
        }
        List<Deal> out = new ArrayList<>(best.values());
        out.sort((a, b) -> a.verified != b.verified ? (a.verified ? -1 : 1) : Integer.compare(b.discount, a.discount));
        return out;
    }

    private static boolean better(Deal a, Deal b) {
        if (a.verified != b.verified) return a.verified;
        if (a.discount != b.discount) return a.discount > b.discount;
        return a.sale > 0 && b.sale > 0 && a.sale < b.sale;
    }
}
