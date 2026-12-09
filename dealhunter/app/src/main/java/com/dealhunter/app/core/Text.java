package com.dealhunter.app.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small HTML helpers that work identically on Android and the JVM. */
public final class Text {
    private Text() {}
    private static final Pattern NUM_ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]+);");

    public static String unescape(String s) {
        if (s == null) return "";
        Matcher m = NUM_ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int cp;
            try { cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16); } catch (NumberFormatException e) { cp = '?'; }
            m.appendReplacement(out, Matcher.quoteReplacement(new String(Character.toChars(cp))));
        }
        m.appendTail(out);
        return out.toString().replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&nbsp;", " ").replace("&reg;", "®").replace("&trade;", "™")
                .replace("&amp;", "&");
    }

    public static String strip(String html) {
        if (html == null) return "";
        String s = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ").replaceAll("(?s)<[^>]*>", " ");
        return unescape(s).replaceAll("\\s+", " ").trim();
    }

    public static String first(Pattern p, String s, int group) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(group) : null;
    }

    public static double money(String s) {
        if (s == null) return 0;
        try { return Double.parseDouble(s.replace(",", "").replace("$", "").trim()); } catch (NumberFormatException e) { return 0; }
    }

    public static int pct(double original, double sale) {
        return original > 0 && sale > 0 && original > sale ? (int) Math.floor(100 * (original - sale) / original + 1e-9) : 0;
    }
}
