package com.opeshealth.public_health.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.PublicHealthException.Kind;
import com.opeshealth.public_health.domain.Alert;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy public-health advisories ({@code state.alerts}; TypeScript PublicHealthAlert, types/index.ts:526-535) into {@code public_health.alert}.
 * Admin only; idempotent (existing ids skipped, never overwritten); validating; reconciled through {@link Reconciliation}. Field-by-field port; no rule added.
 *
 * <p>Alerts reference no patient. Each imported alert is scoped to the run's facility (the browser data came from that facility). The legacy record has only
 * a {@code publishedDate}: {@code published_at} is that date at 00:00 UTC and {@code published_by_actor} is {@code legacy-import}. No per-alert
 * {@code public_health.alert.published} event is raised (the advisories were already published in the legacy app); one completion event carries counts.
 */
public class AlertsMigrationService {
    public static final String MODULE = "public_health";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyAlert(String id, String title, String category, String severity, String publishedDate, String description, String region, String actionRequired) {}
    public record LegacyExport(List<LegacyAlert> alerts) {}

    private final TenantScopedTransactions tx;
    private final PublicHealthRepository repo;
    private final PublicHealthEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public AlertsMigrationService(TenantScopedTransactions tx, PublicHealthRepository repo, PublicHealthEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new PublicHealthException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new PublicHealthException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new PublicHealthException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyAlert> alerts = nz(export == null ? null : export.alerts());
        try {
            Reconciliation.checkSizes(alerts);
        } catch (IllegalArgumentException e) {
            throw new PublicHealthException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            EntityRun ae = new EntityRun("alerts", alerts.size());
            Map<String, Alert> seen = new HashMap<>();
            for (LegacyAlert la : alerts) {
                String id = la == null ? null : la.id();
                try {
                    Alert a = toAlert(facilityId, la);
                    Optional<Alert> existing = seen.containsKey(a.id()) ? Optional.of(seen.get(a.id())) : repo.find(ctx.tenantId(), a.id());
                    if (existing.isPresent()) {
                        seen.putIfAbsent(a.id(), existing.get());
                        ae.skip(identity(a), identity(existing.get()));
                        continue;
                    }
                    seen.put(a.id(), a);
                    if (dryRun) { ae.imported(line(a), line(a)); continue; }
                    repo.insert(ctx.tenantId(), a);
                    ae.imported(line(a), line(repo.find(ctx.tenantId(), a.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    ae.reject(id, e.getMessage());
                }
            }
            var all = List.of(ae.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "public_health.migration.completed", "{\"runId\":\"" + runId + "\",\"alerts\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private Alert toAlert(String facility, LegacyAlert la) {
        if (la == null) throw new IllegalArgumentException("empty record");
        validId(la.id());
        required(la.title(), "title"); required(la.description(), "description");
        required(la.category(), "category"); required(la.severity(), "severity"); required(la.publishedDate(), "publishedDate");
        len(la.title(), 300, "title"); len(la.region(), 120, "region");
        Alert.Category category;
        try { category = Alert.Category.fromDb(la.category()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid category '" + la.category() + "'"); }
        Alert.Severity severity;
        try { severity = Alert.Severity.fromDb(la.severity()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid severity '" + la.severity() + "'"); }
        LocalDate published = date(la.publishedDate());
        try {
            return new Alert(la.id(), facility, la.title(), category, severity, published, la.description(), blank(la.region()), blank(la.actionRequired()), LEGACY_ACTOR,
                    published.atStartOfDay().toInstant(ZoneOffset.UTC), 1);
        } catch (Alert.AlertValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    /** ISO date (what createPublicHealthAlert stored), or the date part of an ISO timestamp. */
    private static LocalDate date(String s) {
        try {
            if (s.length() == 10) return LocalDate.parse(s);
            Instant.parse(s);
            return LocalDate.parse(s.substring(0, 10));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid publishedDate");
        }
    }

    static String line(Alert a) {
        return String.join("|", "ALERT", a.id(), n(a.facilityId()), a.title(), a.category().db(), a.severity().db(), a.publishedDate().toString(), a.description(), n(a.region()), n(a.actionRequired()),
                a.publishedByActor(), String.valueOf(a.publishedAt().toEpochMilli()));
    }

    static String identity(Alert a) { return String.join("|", "ALERT-ID", a.id()); }
}
