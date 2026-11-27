package com.opeshealth.platform.application.handoff;

/** Coarse browser / OS family from a User-Agent header, only to label a linked PC for its owner ("Chrome on Windows"). Never used for any security decision. */
public final class UserAgents {
    private UserAgents() {}

    public record Parsed(String browser, String os) {
        public String label() { return browser + " · " + os; }
    }

    public static Parsed parse(String ua) {
        if (ua == null || ua.isBlank()) return new Parsed("Browser", "Unknown OS");
        String u = ua.length() > 512 ? ua.substring(0, 512) : ua;
        String browser;
        if (u.contains("Edg/") || u.contains("EdgA/") || u.contains("EdgiOS/")) browser = "Edge";
        else if (u.contains("OPR/") || u.contains("Opera")) browser = "Opera";
        else if (u.contains("Firefox/") || u.contains("FxiOS/")) browser = "Firefox";
        else if (u.contains("SamsungBrowser/")) browser = "Samsung Internet";
        else if (u.contains("Chrome/") || u.contains("CriOS/") || u.contains("Chromium/")) browser = "Chrome";
        else if (u.contains("Safari/")) browser = "Safari";
        else browser = "Browser";
        String os;
        if (u.contains("Windows")) os = "Windows";
        else if (u.contains("iPhone") || u.contains("iPad") || u.contains("iPod")) os = "iOS";
        else if (u.contains("Android")) os = "Android";
        else if (u.contains("CrOS")) os = "ChromeOS";
        else if (u.contains("Mac OS X") || u.contains("Macintosh")) os = "macOS";
        else if (u.contains("Linux")) os = "Linux";
        else os = "Unknown OS";
        return new Parsed(browser, os);
    }
}
