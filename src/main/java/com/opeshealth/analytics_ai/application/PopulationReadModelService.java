package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.domain.Population;
import com.opeshealth.analytics_ai.domain.Population.*;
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

    public PopulationReadModelService(TenantScopedTransactions tx, PopulationReadModel model) { this.tx = tx; this.model = model; }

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
}
