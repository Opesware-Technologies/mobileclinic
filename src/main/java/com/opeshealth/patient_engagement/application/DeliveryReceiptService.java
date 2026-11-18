package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.MessageProvider.Receipt;
import com.opeshealth.patient_engagement.application.MessageProvider.ReceiptStatus;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Maps provider delivery receipts onto the notification dispatch log: queued -> sent (by the delivery engine, with a provider reference) -> delivered | failed (by a receipt only).
 * Rules: a receipt is de-duplicated by its event key (replay safe); a receipt for an unknown provider reference is stored and ignored (never creates state); 'delivered' is applied
 * only to a dispatch that is 'sent' (a receipt cannot skip the send); a delivered dispatch never moves back; 'failed' may follow 'sent'. Called from the webhook receiver
 * after the signature was verified, under the tenant named in the verified callback.
 */
public class DeliveryReceiptService {
    public enum Result { DELIVERED, FAILED, DUPLICATE, UNMATCHED, IGNORED }

    public interface ReceiptRepository {
        /** Inserts the receipt event; false when the same event key was already stored (replay). */
        boolean recordEvent(String tenantId, String eventKey, String providerRef, String status, Instant now);
        Optional<String> findLogByProviderRef(String tenantId, String providerRef);
        /** sent -> delivered; false when the dispatch is not in 'sent'. */
        boolean markDelivered(String tenantId, String logId, Instant now);
        /** sent -> failed with a short code; false when not in 'sent'. */
        boolean markFailed(String tenantId, String logId, String code, Instant now);
        /** Current delivery status ('queued','sent','delivered','failed'). */
        Optional<String> statusOf(String tenantId, String logId);
    }

    private final TenantScopedTransactions tx;
    private final ReceiptRepository repo;
    private final Clock clock;

    public DeliveryReceiptService(TenantScopedTransactions tx, ReceiptRepository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }

    public Result apply(TenantContext systemCtx, String channel, Receipt r) {
        if (r == null || r.providerRef() == null || r.providerRef().isBlank() || r.eventId() == null) return Result.IGNORED;
        return tx.execute(systemCtx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            String key = channel + "|" + r.eventId();
            if (!repo.recordEvent(systemCtx.tenantId(), key.length() > 200 ? key.substring(0, 200) : key, r.providerRef(), r.status().name().toLowerCase(), now)) return Result.DUPLICATE;
            Optional<String> log = repo.findLogByProviderRef(systemCtx.tenantId(), r.providerRef());
            if (log.isEmpty()) return Result.UNMATCHED;
            if (r.status() == ReceiptStatus.SENT) return Result.IGNORED;   // 'sent' is already recorded by the engine from the provider's synchronous answer
            if (r.status() == ReceiptStatus.DELIVERED) return repo.markDelivered(systemCtx.tenantId(), log.get(), now) ? Result.DELIVERED : Result.IGNORED;
            return repo.markFailed(systemCtx.tenantId(), log.get(), r.error() == null || r.error().isBlank() ? "provider_failed" : "receipt:" + r.error(), now) ? Result.FAILED : Result.IGNORED;
        });
    }
}
