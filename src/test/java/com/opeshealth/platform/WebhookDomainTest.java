package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.WebhookRetryPolicy;
import com.opeshealth.platform.domain.WebhookSignature;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Pure rules: signature known-answer + replay window, SSRF-safe URL policy, retry schedule. No network (DNS is a fake). */
class WebhookDomainTest {
    private static final String SECRET = "whsec_test_secret_0123456789";
    private static final String BODY = "{\"id\":\"11111111-1111-1111-1111-111111111111\",\"type\":\"patient_access.patient.registered\"}";
    // computed independently with python3 hmac/hashlib: HMAC-SHA256(SECRET, "1700000000." + BODY)
    private static final String KAT = "bdb878e3672d2b1bee193410728abc5383d260b997eb7aabc76bb6afe3c4a203";

    @Test
    void signatureMatchesTheIndependentlyComputedKnownAnswer() {
        assertThat(WebhookSignature.hmacHex(SECRET, 1_700_000_000L, BODY)).isEqualTo(KAT);
        assertThat(WebhookSignature.header(SECRET, Instant.ofEpochSecond(1_700_000_000L), BODY)).isEqualTo("t=1700000000,v1=" + KAT);
    }

    @Test
    void verifyAcceptsInsideTheWindowAndRejectsTamperingWrongSecretAndReplay() {
        Instant t = Instant.ofEpochSecond(1_700_000_000L);
        String h = WebhookSignature.header(SECRET, t, BODY);
        Duration tol = WebhookSignature.DEFAULT_TOLERANCE;
        assertThat(WebhookSignature.verify(SECRET, h, BODY, t.plusSeconds(299), tol)).isTrue();
        assertThat(WebhookSignature.verify(SECRET, h, BODY + " ", t, tol)).isFalse();
        assertThat(WebhookSignature.verify("other", h, BODY, t, tol)).isFalse();
        assertThat(WebhookSignature.verify(SECRET, h, BODY, t.plusSeconds(301), tol)).as("replay after the window").isFalse();
        assertThat(WebhookSignature.verify(SECRET, h, BODY, t.minusSeconds(301), tol)).as("timestamp from the future").isFalse();
        // a captured signature cannot be re-stamped: changing t invalidates v1
        assertThat(WebhookSignature.verify(SECRET, "t=1700000100,v1=" + KAT, BODY, t.plusSeconds(100), tol)).isFalse();
        assertThat(WebhookSignature.verify(SECRET, null, BODY, t, tol)).isFalse();
        assertThat(WebhookSignature.verify(SECRET, "garbage", BODY, t, tol)).isFalse();
        assertThat(WebhookSignature.verify(SECRET, "t=abc,v1=" + KAT, BODY, t, tol)).isFalse();
    }

    private static WebhookUrlPolicy policy(Map<String, String> dns) {
        return new WebhookUrlPolicy(host -> {
            String ip = dns.get(host);
            if (ip == null) throw new UnknownHostException(host);
            return new InetAddress[] {InetAddress.getByName(ip)};
        });
    }

    private static final WebhookUrlPolicy P = policy(Map.of("partner.example.com", "93.184.216.34", "evil.example.com", "10.1.2.3", "meta.example.com", "169.254.169.254",
            "loop.example.com", "127.0.0.1", "v6.example.com", "2606:2800:220:1:248:1893:25c8:1946", "ula.example.com", "fd00::1"));

    @Test
    void acceptsAPublicHttpsHost() {
        assertThat(P.validate("https://partner.example.com/hooks/opes?x=1").getHost()).isEqualTo("partner.example.com");
        assertThat(P.validate("https://partner.example.com:8443/h").getPort()).isEqualTo(8443);
        assertThat(P.validate("https://93.184.216.34/h")).isNotNull();
        assertThat(P.validate("https://v6.example.com/h")).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://partner.example.com/h",                // not https
            "ftp://partner.example.com/h",
            "https://localhost/h", "https://LOCALHOST/h", "https://a.localhost/h", "https://printer.local/h", "https://db.internal/h",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://127.0.0.1/h", "https://127.1.2.3/h", "https://0.0.0.0/h", "https://10.0.0.5/h", "https://172.16.0.1/h", "https://172.31.255.255/h",
            "https://192.168.1.1/h", "https://169.254.169.254/latest/meta-data/", "https://100.64.0.1/h", "https://198.18.0.1/h", "https://224.0.0.1/h",
            "https://255.255.255.255/h", "https://192.0.2.1/h", "https://203.0.113.9/h",
            "https://[::1]/h", "https://[::]/h", "https://[fe80::1]/h", "https://[fd00::1]/h", "https://[fc00::1]/h", "https://[ff02::1]/h",
            "https://[::ffff:127.0.0.1]/h", "https://[::ffff:10.0.0.1]/h", "https://[::ffff:169.254.169.254]/h", "https://[2001:db8::1]/h", "https://[64:ff9b::7f00:1]/h",
            "https://2130706433/h",                         // decimal loopback
            "https://0x7f000001/h", "https://0x7f.0.0.1/h", "https://0177.0.0.1/h", "https://127.1/h", "https://017700000001/h",
            "https://user:pw@partner.example.com/h",        // credentials
            "https://partner.example.com/h#frag",
            "https://evil.example.com/h",                   // DNS resolves to a private address
            "https://meta.example.com/h", "https://loop.example.com/h", "https://ula.example.com/h",
            "https://nonexistent.example.com/h",            // does not resolve
            "https://partner.example.com:0/h", "https://partner.example.com:70000/h",
            "https:///h", "https://", "not a url", "", " https://partner.example.com/h", "https://partner.example.com/h\n",
            "https://exa mple.com/h", "https://partner.example.com\\@127.0.0.1/h", "https://127.0.0.1.nip/h"})
    void refusesEverythingThatCouldReachInternalOrNonPublicTargets(String url) {
        assertThatThrownBy(() -> P.validate(url)).isInstanceOf(WebhookUrlPolicy.Rejected.class);
    }

    @Test
    void nullAndOverlongUrlsAreRejected() {
        assertThatThrownBy(() -> P.validate(null)).isInstanceOf(WebhookUrlPolicy.Rejected.class);
        assertThatThrownBy(() -> P.validate("https://partner.example.com/" + "a".repeat(2100))).isInstanceOf(WebhookUrlPolicy.Rejected.class);
    }

    @Test
    void ifAnyResolvedAddressIsPrivateTheHostIsRefused() {
        var mixed = new WebhookUrlPolicy(h -> new InetAddress[] {InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.0.0.1")});
        assertThatThrownBy(() -> mixed.validate("https://rebind.example.com/h")).isInstanceOf(WebhookUrlPolicy.Rejected.class);
    }

    @Test
    void backoffDoublesIsCappedAndDeadLettersAfterTheLastAttempt() {
        var r = new WebhookRetryPolicy(5, Duration.ofSeconds(30), Duration.ofSeconds(100));
        assertThat(r.delayAfterFailure(1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(r.delayAfterFailure(2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(r.delayAfterFailure(3)).isEqualTo(Duration.ofSeconds(100));
        assertThat(r.delayAfterFailure(200)).isEqualTo(Duration.ofSeconds(100));
        assertThat(r.exhausted(4)).isFalse();
        assertThat(r.exhausted(5)).isTrue();
        assertThatThrownBy(() -> new WebhookRetryPolicy(0, Duration.ofSeconds(1), Duration.ofSeconds(2))).isInstanceOf(IllegalArgumentException.class);
    }
}
