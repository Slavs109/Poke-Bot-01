package com.dealhunter.app.core;

import static org.junit.Assert.*;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.FileWriter;
import java.util.HashSet;
import java.util.Set;

/**
 * Hits the real sites with the same code the app runs. Enabled with DEALHUNTER_LIVE=true.
 * Writes build/live-report/live-report.md and asserts the results are real and well-formed.
 */
public class LiveSourcesTest {
    @Test public void liveScan() throws Exception {
        Assume.assumeTrue("set DEALHUNTER_LIVE=true to run", "true".equals(System.getProperty("live")));
        long now = System.currentTimeMillis();
        DealEngine.Report r = new DealEngine(new Http(), Sources.all()).run(now);
        StringBuilder md = new StringBuilder("## DealHunter live source check\n\n| Source | Status | Items read | Deals ≥50% | Detail |\n|---|---|---|---|---|\n");
        for (DealEngine.Status s : r.statuses) {
            md.append("| ").append(s.name).append(" | ").append(s.ok ? "✅ OK" : "❌ FAIL").append(" | ").append(s.raw).append(" | ").append(s.matches)
                    .append(" | ").append((s.ok ? Sources.shortHost(s.via) : s.error).replace("|", "/")).append(" |\n");
            System.out.println(s);
        }
        md.append("\n**").append(r.okCount()).append("/").append(r.statuses.size()).append(" sources OK · ").append(r.deals.size())
                .append(" unique deals ≥50% after de-duplication**\n\n| % | Verified | Title | Price | Source | Link |\n|---|---|---|---|---|---|\n");
        Set<String> keys = new HashSet<>();
        for (Deal d : r.deals) {
            System.out.println(d);
            md.append("| ").append(d.discount).append(" | ").append(d.verified ? "✓" : "advertised").append(" | ").append(d.title.replace("|", "/"))
                    .append(" | ").append(d.sale > 0 ? String.format("$%.2f / was $%.2f%s", d.sale, d.original, d.extraPct > 0 ? " (+extra " + d.extraPct + "%)" : "") : "")
                    .append(" | ").append(d.source).append(" | ").append(d.direct.isEmpty() ? d.url : d.direct).append(" |\n");
            assertTrue("real https link: " + d, d.url.startsWith("https://"));
            assertTrue("discount threshold: " + d, d.discount >= DealEngine.MIN_DISCOUNT && d.discount <= 95);
            assertFalse("title present", d.title.trim().isEmpty());
            if (d.verified) assertTrue("verified prices consistent: " + d, d.original > d.sale && d.sale > 0 && Text.pct(d.original, d.sale) == d.discount);
            if (d.published > 0) assertTrue("not expired: " + d, now - d.published <= DealEngine.MAX_POST_AGE_MS);
            assertTrue("no duplicates: " + d, keys.add(d.dedupeKey()));
        }
        File dir = new File(System.getProperty("reportDir", "build/live-report"));
        dir.mkdirs();
        try (FileWriter w = new FileWriter(new File(dir, "live-report.md"))) { w.write(md.toString()); }
        assertTrue("at least one source must be reachable", r.okCount() > 0);
    }
}
