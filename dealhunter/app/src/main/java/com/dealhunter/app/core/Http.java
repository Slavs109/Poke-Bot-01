package com.dealhunter.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Plain HttpURLConnection fetcher used by every source; no paid services or API keys. */
public class Http {
    public static final String BROWSER_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    public static final String APP_UA = "android:com.dealhunter.app:v2.0 (DealHunter personal deal reader)";
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    public String get(String url, String accept, String userAgent) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(25000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", userAgent);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        c.setRequestProperty("Accept-Encoding", "gzip");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + (code == 403 || code == 429 ? " (blocked/rate limited)" : ""));
            InputStream in = c.getInputStream();
            if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            try (InputStream s = in) {
                for (int n; (n = s.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_BYTES) break;
                }
            }
            String body = out.toString(StandardCharsets.UTF_8.name());
            if (body.contains("<title>Just a moment...</title>") || body.contains("cf-challenge"))
                throw new IOException("Cloudflare bot challenge");
            if (body.contains("<TITLE>Access Denied</TITLE>")) throw new IOException("Akamai access denied");
            return body;
        } finally {
            c.disconnect();
        }
    }
}
