package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.domain.Population;
import com.opeshealth.analytics_ai.domain.Population.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Module 82 population health read model (verification required, from memory: CMS cell size suppression policy; HIPAA 164.514(b); rules 'pending' in docs/CERTIFICATION_REGISTER.md).
 * Read-only: no write, so no Idempotency-Key or If-Match applies. Role before parameters; the facility scope of the caller limits the counts; the minimum cell size and the band width
 * are required request values (no default exists) so that the clinic's own disclosure policy decides them.
 */
public class PopulationReadModelService {
    /** Placeholder role (docs/CLINICAL_REVIEW_TODO.md). */
    public static final Set<String> READ_ROLES = Set.of("admin");

    private final TenantScopedTransactions tx;
    private final PopulationReadModel model;
    private final AuditRecorder audit;

    public PopulationReadModelService(TenantScopedTransactions tx, PopulationReadModel model) { this(tx, model, AuditRecorder.NONE); }

    public PopulationReadModelService(TenantScopedTransactions tx, PopulationReadModel model, AuditRecorder audit) { this.tx = tx; this.model = model; this.audit = audit; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(READ_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public Registrations registrations(TenantContext ctx, Instant from, Instant to, Integer bandWidthYears, Integer minCellSize) {
        authorize(ctx);
        if (bandWidthYears == null || bandWidthYears < 1 || bandWidthYears > 150) throw new Failure(Kind.INVALID, "bandWidthYears is required (1 to 150)");
        if (minCellSize == null || minCellSize < 1) throw new Failure(Kind.INVALID, "minCellSize is required (1 or more)");
        if (from != null && to != null && !from.isBefore(to)) throw new Failure(Kind.INVALID, "from must be before to");
        return tx.execute(ctx, () -> {
            List<Cell> cells = model.registrationCounts(ctx.tenantId(), ctx.allowedFacilityIds(), from, to, bandWidthYears).stream().map(c -> Population.apply(c, bandWidthYears, minCellSize)).toList();
            return new Registrations(bandWidthYears, minCellSize, cells);
        });
    }

    /**
     * TS getCoverageClusters (FieldCoverageMap, PrivacyExposureMap) as an aggregate: patient counts per region / health district / village, suppressed below the clinic's configured
     * minimum cell size. Unset configuration => the owner-decided default of {@link #DEFAULT_MIN_CELL_SIZE} (5, owner decision 2026-11-18); a clinic may set its own value (1-1000). The TS fixed coordinates, invented encounter counts and diagnoses are not ported.
     */
    /** Owner decision 2026-11-18 (docs/DECISIONS_LOG.md): minimum cell size used when the clinic has not set one. */
    public static final int DEFAULT_MIN_CELL_SIZE = 5;

    public Coverage coverage(TenantContext ctx, Instant from, Instant to) {
        authorize(ctx);
        if (from != null && to != null && !from.isBefore(to)) throw new Failure(Kind.INVALID, "from must be before to");
        return tx.execute(ctx, () -> {
            Integer configured = model.config(ctx.tenantId()).minCellSize();
            int min = configured == null ? DEFAULT_MIN_CELL_SIZE : configured;
            return new Coverage(min, model.coverageCounts(ctx.tenantId(), ctx.allowedFacilityIds(), from, to).stream().map(c -> Population.apply(c, min)).toList());
        });
    }

    public ReportingConfig config(TenantContext ctx) {
        authorize(ctx);
        return tx.execute(ctx, () -> model.config(ctx.tenantId()));
    }

    /** If-Match = current version (0 when never set); a reason is required and goes to the audit trail. */
    public ReportingConfig setConfig(TenantContext ctx, Long ifMatch, Integer minCellSize, String reason) {
        authorize(ctx);
        if (ifMatch == null || ifMatch < 0) throw new Failure(Kind.INVALID, "If-Match (current version, 0 when never set) is required");
        if (minCellSize == null || minCellSize < 1 || minCellSize > 1000) throw new Failure(Kind.INVALID, "minCellSize is required (1 to 1000)");
        if (reason == null || reason.isBlank() || reason.length() > 300) throw new Failure(Kind.INVALID, "reason is required (at most 300 characters)");
        return tx.execute(ctx, () -> {
            if (!model.saveConfig(ctx.tenantId(), minCellSize, ifMatch, ctx.actorId())) throw new Failure(Kind.VERSION_CONFLICT, "version mismatch");
            ReportingConfig now = model.config(ctx.tenantId());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "reporting-config", "Reporting minimum cell size set to " + minCellSize + " (version " + now.version() + "); reason: " + reason.strip());
            return now;
        });
    }
}
