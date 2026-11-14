package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.GatewayRepository.LogPage;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Gateways;
import com.opeshealth.revenue_cycle.domain.Gateways.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Payment gateway configuration records, gateway log and ping (module 53, D400-D409). Placeholder roles as the tariff list: configuration and ping = admin, read = admin|saas_admin,
 * log recording = admin|system. Gateways are deactivated, never deleted. No gateway is ever contacted: the ping goes through {@link GatewayPingPort} (fail-closed adapter only).
 */
public class GatewayService {
    private AuditRecorder audit = AuditRecorder.NONE;
    public GatewayService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public static final Set<String> READ_ROLES = Set.of("admin", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final Set<String> LOG_ROLES = Set.of("admin", "system");

    public record GatewayInput(String provider, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, List<String> scopes, Boolean disbursementEnabled, String primaryKeyRef, String secondaryKeyRef) {}
    public record LogInput(String provider, String scope, String endpoint, int httpStatus, String phone, long amountXaf, String reference, String transactionStatus, String responseSnippet) {}
    public record PingOutcome(String status, String reason, Instant pingedAt, Gateway gateway) {}

    private final TenantScopedTransactions tx;
    private final GatewayRepository repo;
    private final GatewayPingPort ping;
    private final RevenueEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public GatewayService(TenantScopedTransactions tx, GatewayRepository repo, GatewayPingPort ping, RevenueEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.ping = ping; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    /** Role gate first, so a refused role gets 403 whatever the body says (the controller parses the body after this). */
    public void requireWriteRole(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void requireLogRole(TenantContext ctx) { requireRole(ctx, LOG_ROLES); }

    public Gateway create(TenantContext ctx, GatewayInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("gateway|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                }
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            // New gateways start INACTIVE (activation is a separate, audited update that needs a key reference).
            Gateway g = valid(() -> new Gateway(UUID.randomUUID().toString(), in.provider(), in.environment(), in.apiEndpoint(), in.merchantCode(), in.callbackWebhookUrl(), in.scopes(), false,
                    Boolean.TRUE.equals(in.disbursementEnabled()), in.primaryKeyRef(), in.secondaryKeyRef(), null, null, ctx.actorId(), now, now, 1));
            if (repo.findByProviderEnvironment(ctx.tenantId(), g.provider(), g.environment()).isPresent()) throw new RevenueException(Kind.INVALID, "a gateway for this provider and environment already exists");
            repo.insert(ctx.tenantId(), g);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", g.id(), "Payment Gateway created: " + g.provider() + " (" + g.environment() + ")");
            events.publish(ctx, null, g.id(), "payment_gateway", "revenue_cycle.gateway.created", "{\"gatewayId\":\"" + g.id() + "\",\"provider\":\"" + g.provider() + "\",\"environment\":\"" + g.environment() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, g.id());
            return g;
        });
    }

    public Gateway update(TenantContext ctx, String id, Update in) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Gateway before = repo.find(ctx.tenantId(), id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "gateway not found"));
            if (before.version() != in.version()) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            Gateway after = valid(() -> before.with(in, Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
            if (!after.environment().equals(before.environment()) && repo.findByProviderEnvironment(ctx.tenantId(), after.provider(), after.environment()).isPresent())
                throw new RevenueException(Kind.INVALID, "a gateway for this provider and environment already exists");
            if (!repo.save(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Payment Gateway updated: " + after.provider() + " (" + after.environment() + ")");
            events.publish(ctx, null, id, "payment_gateway", "revenue_cycle.gateway.updated", "{\"gatewayId\":\"" + id + "\",\"active\":" + after.active() + "}");
            return after;
        });
    }

    public Gateway get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "gateway not found")));
    }

    /** At most a handful per tenant (one per provider and environment): unpaginated. */
    public List<Gateway> list(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId()));
    }

    /**
     * Health check. FAILS CLOSED: a gateway without a credential reference is reported offline without calling the port; with one, the port is asked and the only adapter reports offline.
     * Persists lastPingStatus/lastPingAt (as TS pingGateway). The latency is not reported (the TS one was random).
     */
    public PingOutcome ping(TenantContext ctx, String id) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Gateway before = repo.find(ctx.tenantId(), id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "gateway not found"));
            GatewayPingPort.Result r = before.primaryKeyRef() == null ? new GatewayPingPort.Result("offline", "no credential reference is configured; the gateway was not contacted") : safePing(before);
            String status = r.status() != null && Gateways.PING.contains(r.status()) ? r.status() : "offline";
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Gateway after = before.pinged(status, now);
            if (!repo.save(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Payment Gateway ping: " + after.provider() + " (" + after.environment() + ") " + status);
            events.publish(ctx, null, id, "payment_gateway", "revenue_cycle.gateway.pinged", "{\"gatewayId\":\"" + id + "\",\"status\":\"" + status + "\"}");
            return new PingOutcome(status, r.reason(), now, after);
        });
    }

    private GatewayPingPort.Result safePing(Gateway g) {
        try { return ping.ping(g); } catch (RuntimeException e) { return new GatewayPingPort.Result("offline", "the gateway adapter failed"); }   // never leak adapter details
    }

    public Log recordLog(TenantContext ctx, LogInput in, String key) {
        requireRole(ctx, LOG_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("gatewaylog|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.findLog(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                }
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Log l = valid(() -> new Log(0, UUID.randomUUID().toString(), in.provider(), in.scope(), in.endpoint(), in.httpStatus(), Gateways.maskPhone(in.phone()), in.amountXaf(), in.reference(), in.transactionStatus(),
                    in.responseSnippet(), ctx.actorId(), now));
            repo.insertLog(ctx.tenantId(), l);
            events.publish(ctx, null, l.id(), "gateway_log", "revenue_cycle.gateway_log.recorded", "{\"logId\":\"" + l.id() + "\",\"provider\":\"" + l.provider() + "\",\"status\":\"" + l.transactionStatus() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, l.id());
            return repo.findLog(ctx.tenantId(), l.id()).orElseThrow();
        });
    }

    public LogPage logs(TenantContext ctx, String provider, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (provider != null && !Gateways.PROVIDERS.contains(provider)) throw new RevenueException(Kind.INVALID, "invalid provider");
        return tx.execute(ctx, () -> repo.listLogs(ctx.tenantId(), provider, cursor, Math.max(1, Math.min(limit, 200))));
    }

    private static <T> T valid(Supplier<T> s) {
        try { return s.get(); } catch (Gateways.GatewayValidationException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
