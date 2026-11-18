package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.domain.Delivery;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Delivery engine (module 92): sends QUEUED dispatches through the provider adapter registered for their channel, retries transient failures with exponential
 * backoff, honours scheduling. Fail closed (D441): no adapter for the channel = the dispatch is left queued and nothing is recorded; the engine never writes 'delivered'.
 * Runs as the internal {@code system} role from the job, or as admin. The provider call happens inside the tenant transaction, so an adapter must bound its network time.
 */
public class DeliveryService {
    public static final Set<String> RUN_ROLES = Set.of("admin", "system");
    public static final Set<String> READ_ROLES = Set.of("admin");

    private final TenantScopedTransactions tx;
    private final DeliveryRepository repo;
    private final EngagementRepository logs;
    private final EngagementEvents events;
    private final Map<Channel, NotificationProvider> providers = new EnumMap<>(Channel.class);
    private final Policy policy;
    private final Clock clock;

    public DeliveryService(TenantScopedTransactions tx, DeliveryRepository repo, EngagementRepository logs, EngagementEvents events, List<NotificationProvider> providers, Policy policy, Clock clock) {
        this.tx = tx; this.repo = repo; this.logs = logs; this.events = events; this.policy = policy; this.clock = clock;
        for (NotificationProvider p : providers) {
            if (this.providers.putIfAbsent(p.channel(), p) != null) throw new IllegalArgumentException("two providers for channel " + p.channel().db());
        }
    }

    public record RunResult(int enqueued, int attempted, int sent, int retryScheduled, int failed, int skippedNoProvider) {}

    public RunResult run(TenantContext ctx, int batch) {
        if (ctx.roles().stream().noneMatch(RUN_ROLES::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
        int limit = Math.max(1, Math.min(batch, 200));
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            int enqueued = repo.enqueueMissing(ctx.tenantId(), now);
            int attempted = 0, sent = 0, retry = 0, failed = 0, skipped = 0;
            for (var d : repo.due(ctx.tenantId(), now, limit)) {
                NotificationProvider p = providers.get(d.channel());
                if (p == null) { skipped++; continue; }
                Outcome out;
                try {
                    out = p.send(new NotificationProvider.Request(d.logId(), d.channel(), d.phone(), d.message(), d.templateCode()));
                    if (out == null) out = new Transient("null_outcome");
                } catch (RuntimeException e) {
                    out = new Transient("provider_error:" + e.getClass().getSimpleName());
                }
                Next next = Delivery.apply(policy, d.attempts(), out, now, d.nextAttemptAt());
                repo.save(ctx.tenantId(), d.logId(), next, now);
                attempted++;
                switch (next.status()) {
                    case SENT -> { sent++; publish(ctx, d, "sent", next); }
                    case FAILED -> { failed++; publish(ctx, d, "failed", next); }
                    case QUEUED -> retry++;
                    case DELIVERED -> { }   // the engine never produces this; only a receipt does
                }
            }
            return new RunResult(enqueued, attempted, sent, retry, failed, skipped);
        });
    }

    public State state(TenantContext ctx, String logId) {
        if (ctx.roles().stream().noneMatch(READ_ROLES::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
        return tx.execute(ctx, () -> {
            var log = logs.findLog(ctx.tenantId(), logId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "log entry not found"));
            if (!ctx.canAccessFacility(log.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return repo.find(ctx.tenantId(), logId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "no delivery record yet"));
        });
    }

    /** Admin only until the owner decides whether the internal "system" role may also record receipts (D1480). */
    public static final Set<String> RECEIPT_ROLES = Set.of("admin");

    private com.opeshealth.platform.application.AuditRecorder audit = com.opeshealth.platform.application.AuditRecorder.NONE;

    public DeliveryService withAudit(com.opeshealth.platform.application.AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /**
     * Records a provider delivery receipt (D1480). Role check first. Only a SENT delivery can receive one, and the receipt must quote the provider reference stored when it was
     * sent (so a receipt for another message cannot be applied). Replaying the same outcome returns the stored state unchanged; a different outcome after a final one is refused.
     * {@code reason} (failed receipts) is a short machine code, never message content.
     */
    public State receipt(TenantContext ctx, String logId, String providerRef, ReceiptOutcome outcome, String reason) {
        if (ctx.roles().stream().noneMatch(RECEIPT_ROLES::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
        if (outcome == null) throw new EngagementException(Kind.INVALID, "outcome is required");
        if (providerRef == null || providerRef.isBlank()) throw new EngagementException(Kind.INVALID, "providerRef is required");
        String code = reason == null || reason.isBlank() ? (outcome == ReceiptOutcome.FAILED ? "unspecified" : null) : reason.trim().substring(0, Math.min(reason.trim().length(), 100));
        return tx.execute(ctx, () -> {
            var log = logs.findLog(ctx.tenantId(), logId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "log entry not found"));
            if (!ctx.canAccessFacility(log.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            State cur = repo.find(ctx.tenantId(), logId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "no delivery record yet"));
            Status target = Status.valueOf(outcome.name());
            if (cur.providerRef() == null || !cur.providerRef().equals(providerRef)) throw new EngagementException(Kind.INVALID, "providerRef does not match this message");
            if (cur.receiptAt() != null) {
                if (cur.status() == target) return cur;   // replay
                throw new EngagementException(Kind.CONFLICT, "a receipt is already recorded for this message");
            }
            if (cur.status() != Status.SENT) throw new EngagementException(Kind.CONFLICT, "only a sent message can receive a receipt");
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            repo.saveReceipt(ctx.tenantId(), logId, target, code, now, ctx.actorId());
            events.publish(ctx, log.facilityId(), logId, "notification", "patient_engagement.notification." + outcome.db(), "{\"logId\":\"" + logId + "\",\"channel\":\"" + log.channel().db() + "\"}");
            audit.record(ctx, log.facilityId(), "UPDATE_PATIENT", logId, "Delivery receipt " + outcome.db() + " for notification " + logId);
            return repo.find(ctx.tenantId(), logId).orElseThrow();
        });
    }

    private void publish(TenantContext ctx, DeliveryRepository.Due d, String what, Next n) {
        events.publish(ctx, d.facilityId(), d.logId(), "notification", "patient_engagement.notification." + what, "{\"logId\":\"" + d.logId() + "\",\"channel\":\"" + d.channel().db() + "\",\"attempts\":" + n.attempts() + "}");
    }
}
