package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_engagement.domain.Delivery;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Retry/backoff rules of the delivery engine (placeholders, D440): pure, no database. */
class DeliveryDomainTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private final Policy p = new Policy(3, Duration.ofSeconds(60), Duration.ofSeconds(200));

    @Test
    void backoffDoublesAndIsCapped() {
        assertThat(p.backoff(1)).isEqualTo(Duration.ofSeconds(60));
        assertThat(p.backoff(2)).isEqualTo(Duration.ofSeconds(120));
        assertThat(p.backoff(3)).isEqualTo(Duration.ofSeconds(200));      // 240 capped
        assertThat(p.backoff(50)).isEqualTo(Duration.ofSeconds(200));     // no overflow
        assertThatThrownBy(() -> p.backoff(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policyIsValidated() {
        assertThatThrownBy(() -> new Policy(0, Duration.ofSeconds(1), Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Policy(3, Duration.ZERO, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Policy(3, Duration.ofSeconds(10), Duration.ofSeconds(5))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptedNeedsAProviderReferenceToBeSent() {
        assertThatThrownBy(() -> new Accepted(" ")).isInstanceOf(IllegalArgumentException.class);
        Next n = Delivery.apply(p, 0, new Accepted("prov-1"), NOW, NOW);
        assertThat(n.status()).isEqualTo(Status.SENT);
        assertThat(n.providerRef()).isEqualTo("prov-1");
        assertThat(n.attempts()).isEqualTo(1);
    }

    @Test
    void transientRetriesThenExhausts() {
        Next first = Delivery.apply(p, 0, new Transient("timeout"), NOW, NOW);
        assertThat(first.status()).isEqualTo(Status.QUEUED);
        assertThat(first.nextAttemptAt()).isEqualTo(NOW.plusSeconds(60));
        Next second = Delivery.apply(p, 1, new Transient("timeout"), NOW, NOW);
        assertThat(second.nextAttemptAt()).isEqualTo(NOW.plusSeconds(120));
        Next last = Delivery.apply(p, 2, new Transient("timeout"), NOW, NOW);
        assertThat(last.status()).isEqualTo(Status.FAILED);
        assertThat(last.lastError()).isEqualTo("retries_exhausted:timeout");
        assertThat(last.providerRef()).isNull();
    }

    @Test
    void permanentFailsAtOnceAndNeverReachesDelivered() {
        Next n = Delivery.apply(p, 0, new Permanent("invalid_number"), NOW, NOW);
        assertThat(n.status()).isEqualTo(Status.FAILED);
        assertThat(n.attempts()).isEqualTo(1);
        assertThat(n.status()).isNotEqualTo(Status.DELIVERED);   // only a provider receipt (DeliveryService.receipt, D1480) can reach delivered
        // DELIVERED now exists but only a provider receipt (DeliveryService.receipt) can set it: no send outcome maps to it
        for (Outcome o : new Outcome[] {new Accepted("r"), new Transient("t"), new Permanent("p")}) assertThat(Delivery.apply(p, 0, o, NOW, NOW).status()).isNotEqualTo(Status.DELIVERED);
    }
}
