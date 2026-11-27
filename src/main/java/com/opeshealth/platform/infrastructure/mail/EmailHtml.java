package com.opeshealth.platform.infrastructure.mail;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one branded e-mail layout (src/main/resources/email/layout.html) and the e-mail-safe building blocks of every message body. Table layout, inline CSS,
 * 600px max width, no background images, system font stack, bulletproof (VML) buttons for Outlook.
 * <p>
 * SAFETY: every helper HTML-escapes the text it is given ({@link #esc}); {@code {{name}}} placeholders of the layout are escaped too. Only
 * {@code {{{body}}}} is inserted raw, and the body is always assembled from these helpers. URLs are built by the application (configured base URL, fixed
 * contact links, validated e-mail addresses) and are escaped as attribute values as well.
 */
public final class EmailHtml {
    public static final String NAVY = "#0B2545", NAVY_2 = "#10345F", TEAL = "#008A6E", AMBER = "#F59E0B";
    public static final String WHATSAPP_URL = "https://wa.me/237670416238", WHATSAPP_LABEL = "+237 670 416 238";
    public static final String CONTACT_EMAIL = "medicabria@opeshealthsystems.com";
    private static final String FONT = "'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif";
    private static final Pattern SLOT = Pattern.compile("\\{\\{\\{(\\w+)}}}|\\{\\{(\\w+)}}");
    private static final String LAYOUT = load("/email/layout.html");

    private EmailHtml() {}

    private static String load(String resource) {
        try (InputStream in = EmailHtml.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("missing e-mail layout " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** HTML-escapes text for element content AND attribute values. Null is the empty string. */
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    /**
     * Fills the layout. {@code {{x}}} values are escaped; {@code {{{body}}}} is the only raw slot. Unknown slots render empty.
     */
    public static String layout(String lang, String title, String preheader, String body, String why, String baseUrl) {
        String base = baseUrl;
        Map<String, String> v = Map.of("lang", "fr".equals(lang) ? "fr" : "en", "title", title, "preheader", preheader, "why", why,
                "siteUrl", base + "/", "siteLabel", base.replaceFirst("^https?://", ""), "logoUrl", base + "/email/logo.png", "sealUrl", base + "/email/seal.png",
                "developedBy", "fr".equals(lang) ? "Développé par Opes Health Systems" : "Developed by Opes Health Systems");
        Matcher m = SLOT.matcher(LAYOUT);
        StringBuilder out = new StringBuilder(LAYOUT.length() + body.length() + 256);
        while (m.find()) {
            String rep = m.group(1) != null ? ("body".equals(m.group(1)) ? body : "") : esc(v.getOrDefault(m.group(2), ""));
            m.appendReplacement(out, Matcher.quoteReplacement(rep));
        }
        m.appendTail(out);
        return out.toString();
    }

    // ---- body blocks (all escape their text) -----------------------------------------------------------------------------------------------------

    public static String h1(String text) {
        return "<h1 style=\"margin:0 0 16px 0;font-family:" + FONT + ";font-size:24px;line-height:32px;font-weight:bold;color:" + NAVY + ";\">" + esc(text) + "</h1>\n";
    }

    public static String h2(String text) {
        return "<h2 style=\"margin:24px 0 10px 0;font-family:" + FONT + ";font-size:18px;line-height:26px;font-weight:bold;color:" + NAVY_2 + ";\">" + esc(text) + "</h2>\n";
    }

    public static String p(String text) {
        return "<p style=\"margin:0 0 16px 0;font-size:16px;line-height:24px;color:#1F2937;\">" + esc(text) + "</p>\n";
    }

    public static String muted(String text) {
        return "<p style=\"margin:16px 0 0 0;font-size:14px;line-height:21px;color:#5B6B7C;\">" + esc(text) + "</p>\n";
    }

    /** Multi-line plain text (a submitted message): escaped, line breaks kept. */
    public static String quote(String text) {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:0 0 16px 0;\"><tr>"
                + "<td style=\"border-left:4px solid " + TEAL + ";background-color:#F4F7FA;padding:12px 16px;font-size:15px;line-height:22px;color:#1F2937;\">"
                + esc(text).replace("\n", "<br>") + "</td></tr></table>\n";
    }

    /** The reference code, prominent. */
    public static String reference(String label, String code) {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:4px 0 20px 0;\"><tr>"
                + "<td style=\"border:1px solid #CFE7E0;background-color:#EEF8F5;padding:14px 18px;\">"
                + "<p style=\"margin:0;font-size:13px;line-height:18px;color:#3F5468;text-transform:uppercase;letter-spacing:0.5px;\">" + esc(label) + "</p>"
                + "<p style=\"margin:2px 0 0 0;font-family:Consolas,'Courier New',monospace;font-size:22px;line-height:30px;font-weight:bold;color:" + NAVY + ";\">" + esc(code) + "</p>"
                + "</td></tr></table>\n";
    }

    /** Label / value rows. */
    public static String facts(List<String[]> rows) {
        StringBuilder b = new StringBuilder("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:0 0 16px 0;border-collapse:collapse;\">");
        for (String[] r : rows) {
            if (r[1] == null || r[1].isBlank()) continue;
            b.append("<tr><td valign=\"top\" style=\"padding:7px 12px 7px 0;border-bottom:1px solid #E5EAF0;font-size:14px;line-height:20px;color:#5B6B7C;width:38%;\">")
                    .append(esc(r[0])).append("</td><td valign=\"top\" style=\"padding:7px 0;border-bottom:1px solid #E5EAF0;font-size:15px;line-height:20px;color:#1F2937;font-weight:bold;\">")
                    .append(esc(r[1])).append("</td></tr>");
        }
        return b.append("</table>\n").toString();
    }

    /** Numbered steps. */
    public static String steps(List<String> items) {
        StringBuilder b = new StringBuilder("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:0 0 16px 0;\">");
        int n = 1;
        for (String s : items) {
            b.append("<tr><td valign=\"top\" width=\"36\" style=\"padding:0 0 12px 0;\">")
                    .append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr><td align=\"center\" width=\"26\" height=\"26\" style=\"width:26px;height:26px;background-color:")
                    .append(TEAL).append(";border-radius:13px;font-size:13px;line-height:26px;font-weight:bold;color:#FFFFFF;\">").append(n++).append("</td></tr></table>")
                    .append("</td><td valign=\"top\" style=\"padding:2px 0 12px 0;font-size:15px;line-height:22px;color:#1F2937;\">").append(esc(s)).append("</td></tr>");
        }
        return b.append("</table>\n").toString();
    }

    /** Primary call to action: amber, navy text (contrast), bulletproof. */
    public static String primaryButton(String label, String url) { return button(label, url, AMBER, NAVY); }

    /** Secondary call to action: teal, white text. */
    public static String secondaryButton(String label, String url) { return button(label, url, TEAL, "#FFFFFF"); }

    static String button(String label, String url, String bg, String fg) {
        String u = esc(url), l = esc(label);
        return "<table role=\"presentation\" class=\"mc-btn\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:4px 0 12px 0;\"><tr><td align=\"center\" bgcolor=\"" + bg + "\" style=\"border-radius:6px;background-color:" + bg + ";\">"
                + "<!--[if mso]><v:roundrect xmlns:v=\"urn:schemas-microsoft-com:vml\" xmlns:w=\"urn:schemas-microsoft-com:office:word\" href=\"" + u + "\" style=\"height:46px;v-text-anchor:middle;width:300px;\" arcsize=\"13%\" stroke=\"f\" fillcolor=\"" + bg + "\">"
                + "<w:anchorlock/><center style=\"color:" + fg + ";font-family:Arial,sans-serif;font-size:16px;font-weight:bold;\">" + l + "</center></v:roundrect><![endif]-->"
                + "<!--[if !mso]><!--><a href=\"" + u + "\" target=\"_blank\" style=\"display:inline-block;min-width:240px;padding:12px 24px;border-radius:6px;background-color:" + bg + ";color:" + fg
                + ";font-family:" + FONT + ";font-size:16px;line-height:22px;font-weight:bold;text-align:center;text-decoration:none;-webkit-text-size-adjust:none;mso-hide:all;\">" + l + "</a><!--<![endif]-->"
                + "</td></tr></table>\n";
    }

    /** A thin divider. */
    public static String divider() {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:20px 0;\"><tr><td style=\"height:1px;line-height:1px;font-size:0;background-color:#E5EAF0;\">&nbsp;</td></tr></table>\n";
    }
}
