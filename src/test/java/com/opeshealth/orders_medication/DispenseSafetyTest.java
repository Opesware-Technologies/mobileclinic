package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.orders_medication.domain.DispenseSafety;
import com.opeshealth.orders_medication.domain.DispenseSafety.Alert;
import com.opeshealth.orders_medication.domain.DispenseSafety.Override;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** C-14 pure rules: stable alert keys, configurable override severities, missing/unknown overrides, the undo window, barcode normalisation. */
class DispenseSafetyTest {
    @Test
    void rules() {
        assertThat(DispenseSafety.key("interaction", List.of("ATC:B", "ATC:A"))).isEqualTo(DispenseSafety.key("interaction", List.of("ATC:A", "ATC:B")));
        assertThat(DispenseSafety.key("interaction", List.of("ATC:A"))).isNotEqualTo(DispenseSafety.key("allergy", List.of("ATC:A")));
        assertThat(DispenseSafety.overrideRequired("minor", Set.of("*"))).isTrue();
        assertThat(DispenseSafety.overrideRequired("minor", Set.of("major", "contraindicated"))).isFalse();
        assertThat(DispenseSafety.overrideRequired("Major", Set.of("major"))).isTrue();
        var alerts = List.of(new Alert("k1", "interaction", "major", "m", true), new Alert("k2", "note", "minor", "m", false));
        assertThat(DispenseSafety.missingOverrides(alerts, List.of(), 5)).containsExactly("k1");
        assertThat(DispenseSafety.missingOverrides(alerts, List.of(new Override("k1", " abc ")), 5)).containsExactly("k1");
        assertThat(DispenseSafety.missingOverrides(alerts, List.of(new Override("k1", "reviewed with prescriber")), 5)).isEmpty();
        assertThat(DispenseSafety.unknownOverrides(alerts, List.of(new Override("zz", "x")))).containsExactly("zz");
        Instant t = Instant.parse("2026-01-01T10:00:00Z");
        assertThat(DispenseSafety.voidable(t, t.plusSeconds(599), Duration.ofMinutes(10))).isTrue();
        assertThat(DispenseSafety.voidable(t, t.plusSeconds(600), Duration.ofMinutes(10))).isFalse();
        assertThat(DispenseSafety.voidable(t, t, Duration.ZERO)).isFalse();
        assertThat(DispenseSafety.normaliseBarcode(" ]C1123456 ")).isEqualTo("123456");
        assertThat(DispenseSafety.normaliseBarcode("  ")).isNull();
    }
}
