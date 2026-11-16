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
                    case DELIVERED -> { }   // unreachable from a send: only a provider receipt delivers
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

    private void publish(TenantContext ctx, DeliveryRepository.Due d, String what, Next n) {
        events.publish(ctx, d.facilityId(), d.logId(), "notification", "patient_engagement.notification." + what, "{\"logId\":\"" + d.logId() + "\",\"channel\":\"" + d.channel().db() + "\",\"attempts\":" + n.attempts() + "}");
    }
}
