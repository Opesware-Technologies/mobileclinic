package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_engagement.application.DeliveryReceiptService;
import com.opeshealth.patient_engagement.application.DeliveryReceiptService.Result;
import com.opeshealth.patient_engagement.application.MessageProvider.Receipt;
import com.opeshealth.patient_engagement.application.MessageProvider.ReceiptStatus;
import com.opeshealth.patient_engagement.infrastructure.JdbcDeliveryReceiptRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Receipt state machine against an in-memory repository: delivered only from sent, replays ignored, unknown refs never create state. */
class DeliveryReceiptServiceTest {
    static class Mem implements DeliveryReceiptService.ReceiptRepository {
        java.util.Set<String> events = new java.util.HashSet<>();
        java.util.Map<String, String> status = new java.util.HashMap<>();   // logId -> status
        java.util.Map<String, String> byRef = new java.util.HashMap<>();
        public boolean recordEvent(String t, String k, String r, String s, Instant n) { return events.add(k); }
        public Optional<String> findLogByProviderRef(String t, String r) { return Optional.ofNullable(byRef.get(r)); }
        public boolean markDelivered(String t, String l, Instant n) { if (!"sent".equals(status.get(l))) return false; status.put(l, "delivered"); return true; }
        public boolean markFailed(String t, String l, String c, Instant n) { if (!"sent".equals(status.get(l))) return false; status.put(l, "failed"); return true; }
        public Optional<String> statusOf(String t, String l) { return Optional.ofNullable(status.get(l)); }
    }

    final Mem m = new Mem();
    final DeliveryReceiptService svc = new DeliveryReceiptService(new com.opeshealth.platform.application.TenantScopedTransactions() {
        public <T> T execute(com.opeshealth.platform.domain.TenantContext c, java.util.function.Supplier<T> w) { return w.get(); }
    }, m, Clock.systemUTC());
    final com.opeshealth.platform.domain.TenantContext ctx = new com.opeshealth.platform.domain.TenantContext("t", java.util.Set.of("*"), "sys", java.util.Set.of("system"), false);

    @Test void deliveredOnlyFromSentAndReplaySafe() {
        m.byRef.put("r1", "L1"); m.status.put("L1", "queued");
        assertThat(svc.apply(ctx, "sms", new Receipt("r1", ReceiptStatus.DELIVERED, "e1", null))).isEqualTo(Result.IGNORED);   // queued: a receipt cannot skip the send
        assertThat(m.status.get("L1")).isEqualTo("queued");
        m.status.put("L1", "sent");
        assertThat(svc.apply(ctx, "sms", new Receipt("r1", ReceiptStatus.DELIVERED, "e2", null))).isEqualTo(Result.DELIVERED);
        assertThat(svc.apply(ctx, "sms", new Receipt("r1", ReceiptStatus.DELIVERED, "e2", null))).isEqualTo(Result.DUPLICATE);
        assertThat(svc.apply(ctx, "sms", new Receipt("r1", ReceiptStatus.FAILED, "e3", "x"))).isEqualTo(Result.IGNORED);   // delivered never moves back
        assertThat(m.status.get("L1")).isEqualTo("delivered");
    }

    @Test void unknownRefAndFailure() {
        assertThat(svc.apply(ctx, "sms", new Receipt("nope", ReceiptStatus.DELIVERED, "e9", null))).isEqualTo(Result.UNMATCHED);
        m.byRef.put("r2", "L2"); m.status.put("L2", "sent");
        assertThat(svc.apply(ctx, "whatsapp", new Receipt("r2", ReceiptStatus.FAILED, "e1", "code_1"))).isEqualTo(Result.FAILED);
    }

    @Test void repositoryClassLoads() { assertThat(JdbcDeliveryReceiptRepository.class).isNotNull(); }
}
