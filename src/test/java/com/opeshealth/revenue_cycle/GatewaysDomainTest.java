package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.revenue_cycle.domain.Gateways;
import com.opeshealth.revenue_cycle.domain.Gateways.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GatewaysDomainTest {
    static Gateway gw(boolean active, String ref, List<String> scopes) {
        Instant t = Instant.parse("2026-01-01T00:00:00Z");
        return new Gateway("g1", "MTN MoMo", "sandbox", "https://x.example.test/a", "M1", "https://x.example.test/cb", scopes, active, false, ref, null, null, null, "a", t, t, 1);
    }

    @Test
    void phoneKeepsOnlyLastThreeDigits() {
        assertThat(Gateways.maskPhone("+237 670 23 89 01")).isEqualTo("+*** *** ** *9 01");
        assertThat(Gateways.maskPhone("677123456")).isEqualTo("******456");
        assertThatThrownBy(() -> Gateways.maskPhone(" ")).isInstanceOf(GatewayValidationException.class);
    }

    @Test
    void secretReferencesNotValues() {
        assertThat(gw(true, "momo/sandbox/primary", List.of("hospital_collection")).primaryKeyRef()).isEqualTo("momo/sandbox/primary");
        assertThatThrownBy(() -> gw(false, "sk live=abc 123", List.of("hospital_collection"))).isInstanceOf(GatewayValidationException.class);
        assertThatThrownBy(() -> gw(true, null, List.of("hospital_collection"))).hasMessageContaining("primaryKeyRef");   // active needs a reference
    }

    @Test
    void scopesNeedAtLeastOneAndAreKnown() {
        assertThatThrownBy(() -> gw(false, null, List.of())).isInstanceOf(GatewayValidationException.class);
        assertThatThrownBy(() -> gw(false, null, List.of("other"))).isInstanceOf(GatewayValidationException.class);
        assertThat(gw(false, null, List.of("platform_subscription", "hospital_collection")).scopes()).containsExactly("hospital_collection", "platform_subscription");
    }

    @Test
    void logSnippetTruncatedAndValidated() {
        Log l = new Log(0, "l", "MTN MoMo", "hospital_collection", "/e", 202, "***", 5, "R", "SUCCESSFUL", "y".repeat(800), "a", Instant.EPOCH);
        assertThat(l.responseSnippet()).hasSize(500);
        assertThatThrownBy(() -> new Log(0, "l", "MTN MoMo", "hospital_collection", "/e", 700, "***", 5, "R", "SUCCESSFUL", "", "a", Instant.EPOCH)).isInstanceOf(GatewayValidationException.class);
    }
}
