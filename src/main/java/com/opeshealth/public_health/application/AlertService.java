package com.opeshealth.public_health.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.PublicHealthException.Kind;
import com.opeshealth.public_health.application.PublicHealthRepository.Page;
import com.opeshealth.public_health.domain.Alert;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/** Publishes and lists advisories. Roles are placeholders: publish = admin; read = admin|clinician|saas_admin. */
public class AlertService {
    public static final Set<String> PUBLISH_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");

    public record AlertInput(String title, Alert.Category category, Alert.Severity severity, String description, String region, String actionRequired, String facilityId) {}

    private final TenantScopedTransactions tx;
    private final PublicHealthRepository repo;
    private final PublicHealthEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public AlertService(TenantScopedTransactions tx, PublicHealthRepository repo, PublicHealthEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Alert publish(TenantContext ctx, AlertInput in, String idempotencyKey) {
        requireRole(ctx, PUBLISH_ROLES);
        if (in.facilityId() != null && !ctx.canAccessFacility(in.facilityId())) throw new PublicHealthException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("alert|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new PublicHealthException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new PublicHealthException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Alert a;
            try {
                a = new Alert(UUID.randomUUID().toString(), in.facilityId(), in.title(), in.category(), in.severity(), LocalDate.ofInstant(now, ZoneOffset.UTC), in.description(), blank(in.region()), blank(in.actionRequired()), ctx.actorId(), now, 1);
            } catch (Alert.AlertValidationException e) {
                throw new PublicHealthException(Kind.INVALID, e.getMessage());
            }
            repo.insert(ctx.tenantId(), a);
            events.publish(ctx, a.facilityId(), a.id(), "alert", "public_health.alert.published", "{\"alertId\":\"" + a.id() + "\",\"severity\":\"" + a.severity().db() + "\",\"category\":\"" + a.category().db() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    public Alert get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Alert a = repo.find(ctx.tenantId(), id).orElseThrow(() -> new PublicHealthException(Kind.NOT_FOUND, "alert not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new PublicHealthException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return a;
        });
    }

    public Page<Alert> list(TenantContext ctx, Alert.Category category, Alert.Severity severity, String region, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), category, severity, region, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new PublicHealthException(Kind.FORBIDDEN, "role not permitted");
    }
}
