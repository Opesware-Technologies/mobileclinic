package com.opeshealth.platform.domain;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * SSRF-safe validation of a webhook target. HTTPS only, no credentials in the URL, no fragments, no IP literal or resolved address in a
 * private, loopback, link-local, CGNAT, documentation, multicast or otherwise non-public range, no internal-looking host names. Odd IPv4
 * spellings (decimal "2130706433", hex "0x7f000001", short "127.1") are refused outright because the resolver would turn them into loopback.
 * Run at registration AND again immediately before every delivery (DNS can change).
 */
public final class WebhookUrlPolicy {
    /** DNS lookup port (JDK types only so the domain stays pure; tests inject a fake). */
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    public static final class Rejected extends RuntimeException {
        public Rejected(String message) { super(message); }
    }

    private static final Pattern DOTTED_QUAD = Pattern.compile("^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$");
    private static final Pattern DNS_NAME = Pattern.compile("^(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?$");

    private final HostResolver resolver;

    public WebhookUrlPolicy(HostResolver resolver) { this.resolver = resolver; }

    /** @return the validated URI; throws {@link Rejected} (message safe to show to the caller). */
    public URI validate(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 2048) throw new Rejected("url is required (max 2048 characters)");
        if (!raw.equals(raw.strip()) || raw.chars().anyMatch(c -> c < 0x21 || c > 0x7e)) throw new Rejected("url must be plain ASCII without whitespace");
        URI uri;
        try {
            uri = new URI(raw);
        } catch (URISyntaxException e) {
            throw new Rejected("url is not valid");
        }
        if (!"https".equals(uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT))) throw new Rejected("only https URLs are allowed");
        if (uri.getRawUserInfo() != null) throw new Rejected("credentials in the url are not allowed");
        if (uri.getRawFragment() != null) throw new Rejected("url fragments are not allowed");
        String host = uri.getHost();
        if (host == null || host.isBlank()) throw new Rejected("url has no host");
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) throw new Rejected("invalid port");
        String h = host.toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);

        if (h.startsWith("[") && h.endsWith("]")) {
            checkAddress(parseLiteral(h.substring(1, h.length() - 1)));
        } else if (DOTTED_QUAD.matcher(h).matches()) {
            checkAddress(parseLiteral(h));
        } else {
            if (!DNS_NAME.matcher(h).matches()) throw new Rejected("host is not an acceptable public host name");
            if (h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal") || h.endsWith(".localdomain")
                    || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".corp") || h.endsWith(".intranet") || h.equals("metadata.google.internal")) {
                throw new Rejected("internal host names are not allowed");
            }
            InetAddress[] all;
            try {
                all = resolver.resolve(h);
            } catch (UnknownHostException e) {
                throw new Rejected("host does not resolve");
            }
            if (all == null || all.length == 0) throw new Rejected("host does not resolve");
            for (InetAddress a : all) checkAddress(a);
        }
        return uri;
    }

    private static InetAddress parseLiteral(String lit) {
        try {
            // literals only (digits/dots/colons/hex), so no DNS lookup happens here
            return InetAddress.getByName(lit);
        } catch (UnknownHostException e) {
            throw new Rejected("host is not an acceptable address");
        }
    }

    /** Public so the delivery adapter can re-check the address it actually connects to. */
    public static void checkAddress(InetAddress a) {
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            // IPv4-mapped / compatible forms are re-checked as IPv4
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapped = false;
            if (mapped && (b[10] == (byte) 0xff && b[11] == (byte) 0xff)) {
                checkV4(new int[] {u(b[12]), u(b[13]), u(b[14]), u(b[15])});
                return;
            }
            if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) deny();
            int b0 = u(b[0]);
            int b1 = u(b[1]);
            if ((b0 & 0xfe) == 0xfc) deny();                               // fc00::/7 unique local
            if (b0 == 0xff) deny();                                        // multicast
            if (b0 == 0xfe && (b1 & 0xc0) == 0x80) deny();                 // fe80::/10 link local
            if (b0 == 0x20 && b1 == 0x01 && b[2] == 0x0d && (b[3] & 0xff) == 0xb8) deny(); // 2001:db8::/32 documentation
            if (b0 == 0x20 && b1 == 0x02) deny();                          // 2002::/16 6to4 (embeds IPv4)
            if (b0 == 0x00 && b1 == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) deny(); // 64:ff9b::/96 NAT64
            boolean allZeroPrefix = true;
            for (int i = 0; i < 12; i++) if (b[i] != 0) allZeroPrefix = false;
            if (allZeroPrefix) deny();                                     // ::/96 compatible, :: and ::1
            return;
        }
        if (!(a instanceof Inet4Address)) deny();
        checkV4(new int[] {u(b[0]), u(b[1]), u(b[2]), u(b[3])});
    }

    private static void checkV4(int[] o) {
        int a = o[0];
        int b = o[1];
        boolean bad = a == 0 || a == 10 || a == 127 || a >= 224
                || (a == 100 && b >= 64 && b <= 127)
                || (a == 169 && b == 254)
                || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && b == 168)
                || (a == 192 && b == 0 && o[2] == 0)
                || (a == 192 && b == 0 && o[2] == 2)
                || (a == 198 && (b == 18 || b == 19))
                || (a == 198 && b == 51 && o[2] == 100)
                || (a == 203 && b == 0 && o[2] == 113);
        if (bad) deny();
    }

    private static int u(byte x) { return x & 0xff; }

    private static void deny() { throw new Rejected("target address is not a public internet address"); }
}
