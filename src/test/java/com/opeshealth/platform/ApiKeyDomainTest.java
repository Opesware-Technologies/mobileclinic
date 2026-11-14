package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.ApiKeyTokens;
import com.opeshealth.platform.domain.ApiProducts;
import com.opeshealth.platform.domain.ApiProducts.Access;
import com.opeshealth.platform.domain.TokenBucketRateLimiter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Pure rules of the API-key feature: key format and hashing, constant-time compare, product map parity with OpenAPI, token bucket with a fake clock. */
class ApiKeyDomainTest {
    static final class FakeClock extends Clock {
        volatile Instant now;
        FakeClock(Instant t) { now = t; }
        void advance(long seconds) { now = now.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void generatedKeysParseHashAndAreUnique() {
        var a = ApiKeyTokens.generate();
        var b = ApiKeyTokens.generate();
        assertThat(a.token()).isNotEqualTo(b.token()).startsWith("opk_" + a.prefix() + "_");
        var p = ApiKeyTokens.parse(a.token()).orElseThrow();
        assertThat(p.prefix()).isEqualTo(a.prefix());
        assertThat(ApiKeyTokens.hash(p.secret())).isEqualTo(a.secretHash()).hasSize(64);
        assertThat(a.secretHash()).doesNotContain(p.secret());
        assertThat(ApiKeyTokens.matches(p.secret(), a.secretHash())).isTrue();
        assertThat(ApiKeyTokens.matches(p.secret(), b.secretHash())).isFalse();
        assertThat(ApiKeyTokens.matches("nope", null)).isFalse();
    }

    @Test
    void malformedKeysDoNotParse() {
        for (String bad : new String[] {null, "", "opk_", "bearer abc", "opk_short_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", "x".repeat(200),
                "opk_abcdefghij_" + "a".repeat(42), "opk_abcdefghij_" + "a".repeat(44), "opk_ABCDEFGHIJ_" + "a".repeat(43)}) {
            assertThat(ApiKeyTokens.parse(bad)).as(String.valueOf(bad)).isEmpty();
        }
        assertThat(ApiKeyTokens.parse("opk_abcdefghij_" + "a".repeat(43))).isPresent();
    }

    @Test
    void keyMaterialNeverAppearsInToString() {
        var g = ApiKeyTokens.generate();
        var secret = ApiKeyTokens.parse(g.token()).orElseThrow().secret();
        assertThat(g.toString()).doesNotContain(secret).doesNotContain(g.secretHash());
        assertThat(ApiKeyTokens.parse(g.token()).orElseThrow().toString()).doesNotContain(secret).doesNotContain(g.prefix());
    }

    /** The compare must be MessageDigest.isEqual over the hashes (constant time), never String.equals / Arrays.equals on key material. */
    @Test
    void comparisonIsConstantTime() throws Exception {
        String src = Files.readString(Path.of("src/main/java/com/opeshealth/platform/domain/ApiKeyTokens.java"));
        assertThat(src).contains("MessageDigest.isEqual(a, b)");
        assertThat(src).doesNotContain("secretHash.equals").doesNotContain("storedHash.equals").doesNotContain("Arrays.equals");
        String gw = Files.readString(Path.of("src/main/java/com/opeshealth/platform/application/ApiKeyGateway.java"));
        assertThat(gw).contains("ApiKeyTokens.matches(").doesNotContain("secretHash().equals").doesNotContain(".secret().equals");
    }

    @Test
    void accessLevels() {
        assertThat(Access.WRITE.allows(Access.READ)).isTrue();
        assertThat(Access.READ.allows(Access.WRITE)).isFalse();
        assertThat(ApiProducts.accessFor("get")).isEqualTo(Access.READ);
        assertThat(ApiProducts.accessFor("HEAD")).isEqualTo(Access.READ);
        for (String m : new String[] {"POST", "PUT", "PATCH", "DELETE", "OPTIONS"}) assertThat(ApiProducts.accessFor(m)).isEqualTo(Access.WRITE);
    }

    @Test
    void pathsOutsideTheProductMapAreDenied() {
        assertThat(ApiProducts.productFor("/api/v1/platform/api-keys/x/revoke")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/platform/api-usage")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/platform/api-flags")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/platform/control-plane/tenants/t1/usage")).isEmpty();     // Pass 6N: platform_admin only, no key
        assertThat(ApiProducts.productFor("/api/v1/platform/control-plane/tenants/t1/health")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/sync/push")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/research-ctms/export-jobs")).isEmpty();   // generic scaffold, no product: stays denied
        assertThat(ApiProducts.productFor("/api/v1/research-ctms/pipelines")).contains("de-identified-research-data");   // typed in Pass 4A
        assertThat(ApiProducts.productFor("/api/v1/patient-access/patients/../../platform/api-clients")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/hospital-operations//resources")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/patient-accessX/patients")).isEmpty();
        assertThat(ApiProducts.productFor("/api/v2/patient-access/patients")).isEmpty();
        assertThat(ApiProducts.productFor(null)).isEmpty();
        assertThat(ApiProducts.productFor("/api/v1/patient-access/patients/p1")).contains("patient-health-id");
        assertThat(ApiProducts.productFor("/api/v1/patient-access/insurance-policies")).contains("billing-claims");
    }

    /** Every operation of openapi/opes-v1.json that declares an x-opes-product maps to that product at runtime; the grantable set equals the spec's (minus "platform"). */
    @Test
    void productMapMatchesTheOpenApiContract() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> products = new HashSet<>();
        for (var path : spec.get("paths").properties()) {
            for (var op : path.getValue().properties()) {
                String prod = op.getValue().path("x-opes-product").asString("");
                if (prod.isBlank()) continue;
                products.add(prod);
                if (prod.equals("platform")) {
                    assertThat(ApiProducts.productFor(path.getKey())).as(path.getKey()).isEmpty();
                } else {
                    assertThat(ApiProducts.productFor(path.getKey().replaceAll("\\{[^}]+}", "x"))).as(op.getKey() + " " + path.getKey()).contains(prod);
                }
            }
        }
        products.remove("platform");
        assertThat(ApiProducts.PRODUCTS).containsExactlyInAnyOrderElementsOf(products);
    }

    @Test
    void tokenBucketBurstsThenLimitsThenRefillsOnTheFakeClock() {
        var clock = new FakeClock(Instant.parse("2030-01-01T00:00:00Z"));
        var l = new TokenBucketRateLimiter(clock);
        for (int i = 0; i < 6; i++) assertThat(l.tryAcquire("k", 6).allowed()).as("burst " + i).isTrue();
        var denied = l.tryAcquire("k", 6);
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isEqualTo(10); // 6/min = one token per 10 s
        clock.advance(4);
        assertThat(l.tryAcquire("k", 6)).extracting("allowed", "retryAfterSeconds").containsExactly(false, 6L);
        clock.advance(6);
        assertThat(l.tryAcquire("k", 6).allowed()).isTrue();
        assertThat(l.tryAcquire("k", 6).allowed()).isFalse();
        clock.advance(3600);
        for (int i = 0; i < 6; i++) assertThat(l.tryAcquire("k", 6).allowed()).isTrue(); // refill is capped at the limit
        assertThat(l.tryAcquire("k", 6).allowed()).isFalse();
    }

    @Test
    void bucketsAreIndependentAndRefundWorksAndLimitsMustBePositive() {
        var clock = new FakeClock(Instant.parse("2030-01-01T00:00:00Z"));
        var l = new TokenBucketRateLimiter(clock);
        assertThat(l.tryAcquire("a", 1).allowed()).isTrue();
        assertThat(l.tryAcquire("a", 1).allowed()).isFalse();
        assertThat(l.tryAcquire("b", 1).allowed()).isTrue();
        l.refund("a");
        assertThat(l.tryAcquire("a", 1).allowed()).isTrue();
        l.refund("missing");
        assertThatThrownBy(() -> l.tryAcquire("a", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(l.tryAcquire("slow", 1).allowed()).isTrue();
        assertThat(l.tryAcquire("slow", 1).retryAfterSeconds()).isEqualTo(60);
    }
}
