package com.opeshealth.platform.infrastructure.hardening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/** D310-D314: error containment, security headers, request size, failed-authentication throttle and CORS allow-list. Synthetic data, fake clock. */
class HardeningFiltersTest {
    static final class FakeClock extends Clock {
        Instant now = Instant.parse("2026-11-14T10:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    @RestController
    static class Boom {
        @GetMapping("/api/v1/boom")
        String boom() { throw new IllegalStateException("SELECT * FROM patient_access.patients WHERE national_id='SYNTHETIC-123'; password=hunter2"); }

        @GetMapping("/api/v1/sql")
        String sql() throws Exception { throw new SQLException("ERROR: duplicate key value violates unique constraint \"patients_pkey\" Detail: Key (id)=(p-secret)", "23505"); }

        @GetMapping("/api/v1/ok")
        String ok() { return "fine"; }

        @PostMapping("/api/v1/echo")
        String echo(@RequestBody String body) { return "len=" + body.length(); }
    }

    // ---------------------------------------------------------------- D310 generic 500

    @Test
    void unexpectedExceptionBecomesAGenericProblemWithACorrelationId() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(new ErrorContainmentFilter()).build();
        for (String path : List.of("/api/v1/boom", "/api/v1/sql")) {
            MvcResult r = mvc.perform(get(path)).andExpect(status().isInternalServerError()).andExpect(header().exists("X-Correlation-Id"))
                    .andExpect(jsonPath("$.type").value("https://opeshealth.example/problems/internal-error")).andExpect(jsonPath("$.title").value("Internal Server Error"))
                    .andExpect(jsonPath("$.status").value(500)).andReturn();
            String body = r.getResponse().getContentAsString();
            assertThat(r.getResponse().getContentType()).startsWith("application/problem+json");
            assertThat(body).contains(r.getResponse().getHeader("X-Correlation-Id"));
            for (String leak : new String[] {"SELECT", "patients", "SYNTHETIC", "hunter2", "IllegalState", "SQLException", "duplicate", "p-secret", "at com.", "Exception", "stackTrace", "trace"})
                assertThat(body).as("body must not contain %s", leak).doesNotContain(leak);
        }
    }

    @Test
    void correlationIdIsEchoedWhenAcceptableAndReplacedWhenNot() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(new ErrorContainmentFilter()).build();
        mvc.perform(get("/api/v1/ok").header("X-Correlation-Id", "abc-12345678")).andExpect(header().string("X-Correlation-Id", "abc-12345678"));
        MvcResult r = mvc.perform(get("/api/v1/ok").header("X-Correlation-Id", "<script>alert(1)</script>")).andReturn();
        assertThat(r.getResponse().getHeader("X-Correlation-Id")).matches("[0-9a-f-]{36}");
        // framework-level client errors are not turned into 500
        mvc.perform(post("/api/v1/ok")).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/api/v1/nope")).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- D313 headers

    @Test
    void securityHeadersAreSetAndHstsOnlyWhenEnabled() throws Exception {
        MockMvc prod = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(new SecurityHeadersFilter(true)).build();
        prod.perform(get("/api/v1/ok")).andExpect(header().string("X-Content-Type-Options", "nosniff")).andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy", SecurityHeadersFilter.CSP)).andExpect(header().string("Strict-Transport-Security", SecurityHeadersFilter.HSTS))
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(header().string("Referrer-Policy", "no-referrer"));
        assertThat(SecurityHeadersFilter.CSP).contains("default-src 'none'").contains("frame-ancestors 'none'");
        MockMvc local = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(new SecurityHeadersFilter(false)).build();
        MvcResult r = local.perform(get("/api/v1/ok")).andReturn();
        assertThat(r.getResponse().getHeader("Strict-Transport-Security")).isNull();
        assertThat(r.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        // an authenticated request outside /api is also no-store; developer pages are exempt from CSP/frame headers
        assertThat(local.perform(get("/other").header("Authorization", "Bearer x")).andReturn().getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(local.perform(get("/swagger-ui/index.html")).andReturn().getResponse().getHeader("Content-Security-Policy")).isNull();
    }

    // ---------------------------------------------------------------- D314 size limits

    @Test
    void declaredOversizeBodyIsAnswered413WithoutReadingIt() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(new RequestSizeLimitFilter(10)).build();
        mvc.perform(post("/api/v1/echo").contentType(MediaType.TEXT_PLAIN).content("x".repeat(11))).andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.type").value("https://opeshealth.example/problems/payload-too-large"));
        mvc.perform(post("/api/v1/echo").contentType(MediaType.TEXT_PLAIN).content("x".repeat(10))).andExpect(status().isOk());
    }

    @Test
    void chunkedOversizeBodyIsCutOffWhileReading() throws Exception {
        RequestSizeLimitFilter f = new RequestSizeLimitFilter(10);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/echo") {
            @Override public jakarta.servlet.ServletInputStream getInputStream() { return new DelegatingServletInputStream(new ByteArrayInputStream(new byte[1000])); }
            @Override public long getContentLengthLong() { return -1; } // chunked: no declared length
        };
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, (rq, rs) -> { ((jakarta.servlet.http.HttpServletRequest) rq).getInputStream().readAllBytes(); });
        assertThat(res.getStatus()).isEqualTo(413);
        assertThat(res.getContentAsString()).contains("payload-too-large").doesNotContain("1000");
        assertThatThrownBy(() -> new RequestSizeLimitFilter(0)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------- D312 throttle

    @Test
    void limiterLocksAfterTheThresholdAndUnlocksOnTheFakeClock() {
        FakeClock clock = new FakeClock();
        AuthFailureLimiter l = new AuthFailureLimiter(clock, 3, Duration.ofSeconds(60), Duration.ofSeconds(120), 100);
        l.recordFailure("k"); l.recordFailure("k");
        assertThat(l.retryAfterSeconds("k")).isZero();
        l.recordFailure("k");
        assertThat(l.retryAfterSeconds("k")).isEqualTo(120);
        clock.advance(Duration.ofSeconds(100));
        assertThat(l.retryAfterSeconds("k")).isEqualTo(20);
        l.recordFailure("k"); // while locked: never extends the lock
        assertThat(l.retryAfterSeconds("k")).isEqualTo(20);
        clock.advance(Duration.ofSeconds(20));
        assertThat(l.retryAfterSeconds("k")).isZero();
        assertThat(l.size()).isZero();
        // failures spread beyond the window do not accumulate
        l.recordFailure("w"); l.recordFailure("w");
        clock.advance(Duration.ofSeconds(61));
        l.recordFailure("w");
        assertThat(l.retryAfterSeconds("w")).isZero();
        // a success clears an unlocked counter but never an active lock
        l.recordSuccess("w");
        assertThat(l.size()).isZero();
        for (int i = 0; i < 3; i++) l.recordFailure("z");
        l.recordSuccess("z");
        assertThat(l.retryAfterSeconds("z")).isPositive();
    }

    @Test
    void limiterMemoryIsBounded() {
        AuthFailureLimiter l = new AuthFailureLimiter(new FakeClock(), 3, Duration.ofSeconds(60), Duration.ofSeconds(60), 50);
        for (int i = 0; i < 10_000; i++) l.recordFailure("ip-" + i);
        assertThat(l.size()).isEqualTo(50);
        assertThatThrownBy(() -> new AuthFailureLimiter(new FakeClock(), 0, Duration.ofSeconds(1), Duration.ofSeconds(1), 1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** A stand-in for the security chain: every request without the magic bearer is a 401, exactly as for a bad token or an unknown user alike. */
    @RestController
    static class Gate {
        @GetMapping("/api/v1/secure")
        org.springframework.http.ResponseEntity<String> secure(@org.springframework.web.bind.annotation.RequestHeader(value = "Authorization", required = false) String a) {
            return "Bearer good".equals(a) ? org.springframework.http.ResponseEntity.ok("hi") : org.springframework.http.ResponseEntity.status(401).body("no");
        }
    }

    @Test
    void failedAuthenticationsAreThrottledPerAddressAndPerCredentialWithoutAnOracle() throws Exception {
        FakeClock clock = new FakeClock();
        AuthRateLimitFilter f = new AuthRateLimitFilter(new AuthFailureLimiter(clock, 4, Duration.ofSeconds(300), Duration.ofSeconds(300), 1000),
                new AuthFailureLimiter(clock, 2, Duration.ofSeconds(300), Duration.ofSeconds(300), 1000), 0);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Gate()).addFilters(f).build();
        // per credential: the same wrong token from different addresses locks that credential only
        for (int i = 0; i < 2; i++) mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer stolen").with(r -> { r.setRemoteAddr("10.0.0." + (r.getRemoteAddr().hashCode() % 7 + 20)); return r; })).andExpect(status().isUnauthorized());
        MvcResult credLocked = mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer stolen").with(r -> { r.setRemoteAddr("10.9.9.9"); return r; }))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "300")).andReturn();
        // a different credential from a fresh address still works
        mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer good").with(r -> { r.setRemoteAddr("10.9.9.8"); return r; })).andExpect(status().isOk());
        // per address: varying credentials from one address
        for (int i = 0; i < 4; i++) mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer guess" + i).with(r -> { r.setRemoteAddr("192.0.2.7"); return r; })).andExpect(status().isUnauthorized());
        MvcResult ipLocked = mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer guess99").with(r -> { r.setRemoteAddr("192.0.2.7"); return r; }))
                .andExpect(status().isTooManyRequests()).andReturn();
        // even the right credential from the locked address is refused (the lock is on the address) ...
        mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer good").with(r -> { r.setRemoteAddr("192.0.2.7"); return r; })).andExpect(status().isTooManyRequests());
        // ... and the 429 body is byte-identical whichever limit fired and whatever the caller tried (no user/tenant oracle)
        assertThat(ipLocked.getResponse().getContentAsString()).isEqualTo(credLocked.getResponse().getContentAsString()).doesNotContain("user").doesNotContain("tenant");
        assertThat(ipLocked.getResponse().getContentType()).startsWith("application/problem+json");
        // time heals
        clock.advance(Duration.ofSeconds(301));
        mvc.perform(get("/api/v1/secure").header("Authorization", "Bearer good").with(r -> { r.setRemoteAddr("192.0.2.7"); return r; })).andExpect(status().isOk());
    }

    @Test
    void forwardedHeaderIsIgnoredUnlessProxiesAreTrusted() throws Exception {
        FakeClock clock = new FakeClock();
        AuthFailureLimiter ip = new AuthFailureLimiter(clock, 2, Duration.ofSeconds(300), Duration.ofSeconds(300), 100);
        AuthFailureLimiter cr = new AuthFailureLimiter(clock, 1000, Duration.ofSeconds(300), Duration.ofSeconds(300), 100);
        MockMvc untrusted = MockMvcBuilders.standaloneSetup(new Gate()).addFilters(new AuthRateLimitFilter(ip, cr, 0)).build();
        // a spoofed X-Forwarded-For cannot dodge the lock when no proxy is trusted
        for (int i = 0; i < 2; i++) untrusted.perform(get("/api/v1/secure").header("X-Forwarded-For", "1.1.1." + i).header("Authorization", "Bearer a" + i)).andExpect(status().isUnauthorized());
        untrusted.perform(get("/api/v1/secure").header("X-Forwarded-For", "8.8.8.8")).andExpect(status().isTooManyRequests());
        // one trusted proxy: the rightmost entry (appended by the proxy) is the client; what the client prepended is ignored
        AuthFailureLimiter ip2 = new AuthFailureLimiter(clock, 2, Duration.ofSeconds(300), Duration.ofSeconds(300), 100);
        MockMvc trusted = MockMvcBuilders.standaloneSetup(new Gate()).addFilters(new AuthRateLimitFilter(ip2, cr, 1)).build();
        for (int i = 0; i < 2; i++) trusted.perform(get("/api/v1/secure").header("X-Forwarded-For", "spoof" + i + ", 203.0.113.5")).andExpect(status().isUnauthorized());
        trusted.perform(get("/api/v1/secure").header("X-Forwarded-For", "other, 203.0.113.5")).andExpect(status().isTooManyRequests());
        trusted.perform(get("/api/v1/secure").header("X-Forwarded-For", "other, 203.0.113.6")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- D311 CORS

    private static CorsFilter cors(CorsProperties p) {
        UrlBasedCorsConfigurationSource s = new UrlBasedCorsConfigurationSource();
        CorsConfiguration c = HardeningConfig.toConfiguration(p);
        if (c != null) s.registerCorsConfiguration("/**", c);
        return new CorsFilter(s);
    }

    private static CorsProperties props(List<String> origins, boolean credentials) { return new CorsProperties(origins, null, null, null, credentials, null); }

    @Test
    void corsAllowListHandlesPreflightForListedOriginsOnly() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(cors(props(List.of("https://app.example.org"), false))).build();
        mvc.perform(options("/api/v1/ok").header("Origin", "https://app.example.org").header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,idempotency-key,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://app.example.org"))
                .andExpect(header().string("Access-Control-Max-Age", "3600")).andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        mvc.perform(options("/api/v1/ok").header("Origin", "https://evil.example.com").header("Access-Control-Request-Method", "POST")).andExpect(status().isForbidden());
        mvc.perform(options("/api/v1/ok").header("Origin", "https://app.example.org").header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "x-evil")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/ok").header("Origin", "https://evil.example.com")).andExpect(status().isForbidden());
        // same-origin requests (no Origin header) are untouched
        mvc.perform(get("/api/v1/ok")).andExpect(status().isOk()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void emptyAllowListMeansNoCorsAndWildcardsRefuseToStart() {
        assertThat(HardeningConfig.toConfiguration(props(List.of(), false))).isNull();
        assertThat(new CorsProperties(null, null, null, null, false, null).allowedOrigins()).isEmpty();
        for (boolean credentials : new boolean[] {false, true})
            for (String bad : List.of("*", "https://*.example.org", "https://*", "*.example.org"))
                assertThatThrownBy(() -> HardeningConfig.toConfiguration(props(List.of(bad), credentials))).isInstanceOf(IllegalStateException.class).hasMessageContaining("wildcard");
        for (String bad : List.of("app.example.org", "https://app.example.org/path", "javascript:alert(1)", "https://a.example.org, https://b.example.org"))
            assertThatThrownBy(() -> HardeningConfig.toConfiguration(props(List.of(bad), false))).isInstanceOf(IllegalStateException.class);
        CorsConfiguration ok = HardeningConfig.toConfiguration(props(List.of("https://app.example.org"), true));
        assertThat(ok.getAllowCredentials()).isTrue();
        assertThat(ok.getAllowedOrigins()).containsExactly("https://app.example.org");
    }

    @Test
    void emptyAllowListFilterLetsEverythingThroughUntouched() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Boom()).addFilters(cors(props(List.of(), false))).build();
        MvcResult r = mvc.perform(get("/api/v1/ok").header("Origin", "https://evil.example.com")).andReturn();
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin")).isNull(); // the browser then blocks reading the response
    }
}
