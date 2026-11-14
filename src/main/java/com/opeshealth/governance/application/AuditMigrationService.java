package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy audit trail (D212): {@code state.auditLogs} (TypeScript AuditLogEntry, logActivity) into the tenant chain and {@code state.globalAuditLogs}
 * (PlatformGlobalAuditEntry, recordGlobalAuditLog) into the importing tenant's platform chain. Admin only; facilityId required and checked (ABAC).
 *
 * <p>Every accepted entry is appended through {@link AuditService#appendLegacy}, i.e. the same locked-head chain path as live entries: the server assigns
 * id, sequence, previous hash and SHA-256 entry hash; the legacy time, actor ({@code legacy:<id>} + display name), ip address and legacy id are preserved and
 * covered by the hash. Each chain is processed in legacy timestamp order (ties broken by legacy id) so a re-run appends in a deterministic order; imported
 * entries come AFTER any entry already in the chain (sequence order is append order, not occurrence order). Existing legacy ids are skipped, never rewritten.
 * A dry run performs the same checks and writes nothing (the chain head does not move). Vocabularies are verbatim; unknown values are rejected, not mapped.
 * Rejection reasons name the field only: audit details may contain patient data and are never echoed. The legacy {@code securityHash} is not trusted or stored.
 */
public class AuditMigrationService {
    public static final String MODULE = "governance";
    public static final String NO_TENANT_HOME = "platform-wide audit entries have no tenant home";
    static final Set<String> PLATFORM_IMPORT_ROLES = AuditService.PLATFORM_READ_ROLES;

    public record LegacyAuditLog(String id, String timestamp, String userId, String userName, String userRole, String action, String entityId, String details, String ipAddress, String status) {}
    public record LegacyGlobalAudit(String id, String timestamp, String actorName, String actorRole, String actionType, String facilityId, String facilityName, String details, String ipAddress,
                                    String securityHash) {}
    public record LegacyExport(List<LegacyAuditLog> auditLogs, List<LegacyGlobalAudit> globalAuditLogs) {}

    /** One validated legacy entry, ready to append. */
    record Parsed(String legacyId, Chain chain, Instant at, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId, String details,
                  Status status, String ip, String actorName) {}

    private final TenantScopedTransactions tx;
    private final AuditService audit;
    private final AuditRepository repo;
    private final GovernanceEvents events;
    private final MigrationRuns runs;

    public AuditMigrationService(TenantScopedTransactions tx, AuditService audit, AuditRepository repo, GovernanceEvents events, MigrationRuns runs) {
        this.tx = tx; this.audit = audit; this.repo = repo; this.events = events; this.runs = runs;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new GovernanceException(Kind.INVALID, "facilityId is required");
        if (facilityId.length() > 64) throw new GovernanceException(Kind.INVALID, "facilityId is too long");
        if (!ctx.canAccessFacility(facilityId)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
        List<LegacyAuditLog> logs = nz(export == null ? null : export.auditLogs());
        List<LegacyGlobalAudit> globals = nz(export == null ? null : export.globalAuditLogs());
        try {
            Reconciliation.checkSizes(logs, globals);
        } catch (IllegalArgumentException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
        boolean platformAllowed = ctx.roles().stream().anyMatch(PLATFORM_IMPORT_ROLES::contains);
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();

            EntityRun te = new EntityRun("auditLogs", logs.size());
            List<Parsed> tenant = new ArrayList<>();
            for (LegacyAuditLog l : logs) {
                try { tenant.add(parse(l, facilityId)); } catch (IllegalArgumentException e) { te.reject(l == null ? null : safeId(l.id()), e.getMessage()); }
            }
            importChain(ctx, tenant, dryRun, te);

            EntityRun pe = new EntityRun("globalAuditLogs", globals.size());
            List<Parsed> platform = new ArrayList<>();
            for (LegacyGlobalAudit g : globals) {
                String id = g == null ? null : safeId(g.id());
                if (!platformAllowed) { pe.reject(id, "platform audit entries require the saas_admin role"); continue; }
                try { platform.add(parse(g, facilityId)); } catch (IllegalArgumentException e) { pe.reject(id, e.getMessage()); }
            }
            importChain(ctx, platform, dryRun, pe);

            var all = List.of(te.finish(), pe.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                // Security review of D212: imported entries are attributed to legacy:<id> actors, so WHO injected them into the tamper-evident chain would otherwise
                // live only in the non-chained migration_run table. One LIVE chained entry per chain (the real authenticated actor, ids and counts only) closes that.
                if (all.get(0).imported() > 0)
                    audit.record(ctx, facilityId, "IMPORT_DATA", runId, "chain=tenant imported=" + all.get(0).imported() + " skipped=" + all.get(0).skippedExisting() + " rejected=" + all.get(0).rejected(), Status.SUCCESS);
                if (all.get(1).imported() > 0)
                    audit.recordPlatform(ctx, "SCHEMA_MIGRATION", facilityId, null, "run=" + runId + " chain=platform imported=" + all.get(1).imported() + " skipped=" + all.get(1).skippedExisting() + " rejected=" + all.get(1).rejected());
                events.publish(ctx, facilityId, runId, "migration_run", "governance.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"auditEntries\":" + all.get(0).imported() + ",\"platformAuditEntries\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    /** Legacy timestamp order, stable by legacy id; repeats inside the file and ids already imported are skipped. */
    private void importChain(TenantContext ctx, List<Parsed> parsed, boolean dryRun, EntityRun run) {
        parsed.sort(Comparator.comparing(Parsed::at).thenComparing(Parsed::legacyId));
        Set<String> seen = new HashSet<>();
        for (Parsed p : parsed) {
            if (!seen.add(p.legacyId())) { run.skip(identity(p.chain(), p.legacyId()), identity(p.chain(), p.legacyId())); continue; }
            var existing = repo.findLegacy(ctx.tenantId(), p.chain(), p.legacyId());
            if (existing.isPresent()) { run.skip(identity(p.chain(), p.legacyId()), identity(existing.get().chain(), existing.get().legacyId())); continue; }
            if (dryRun) { run.imported(line(p), line(p)); continue; }
            Entry e;
            try {
                e = audit.appendLegacy(ctx, p.chain(), p.at(), p.facilityId(), p.facilityName(), p.actorId(), p.actorRoles(), p.action(), p.entityId(), p.details(), p.status(), p.ip(),
                        p.legacyId(), p.actorName());
            } catch (GovernanceException ex) {
                run.reject(p.legacyId(), ex.getMessage()); // domain validation only; messages never carry field values
                continue;
            }
            run.imported(line(p), line(repo.findAnyChain(ctx.tenantId(), e.id()).orElseThrow()));
        }
    }

    // ---- parsing ---------------------------------------------------------------------------------------------------------------
    static Parsed parse(LegacyAuditLog l, String facilityId) {
        if (l == null) throw new IllegalArgumentException("empty record");
        validId(l.id());
        Instant at = instant(l.timestamp());
        required(l.userId(), "userId"); len(l.userId(), 113, "userId");
        required(l.userName(), "userName"); len(l.userName(), 200, "userName");
        required(l.userRole(), "userRole"); len(l.userRole(), 200, "userRole");
        if (l.action() == null || !AuditEntries.TENANT_ACTIONS.contains(l.action())) throw new IllegalArgumentException("action is not a known AuditAction");
        Status status = status(l.status());
        len(l.entityId(), 200, "entityId");
        details(l.details());
        len(l.ipAddress(), 64, "ipAddress");
        return checked(new Parsed(l.id(), Chain.TENANT, at, facilityId, null, "legacy:" + l.userId().trim(), l.userRole().trim(), l.action(), trim(l.entityId()), l.details().trim(), status,
                trim(l.ipAddress()), l.userName().trim()));
    }

    static Parsed parse(LegacyGlobalAudit g, String facilityId) {
        if (g == null) throw new IllegalArgumentException("empty record");
        validId(g.id());
        // the per-tenant platform chain can only hold entries about the importing facility; platform-wide or other-facility entries are not moved anywhere
        if (blank(g.facilityId()) == null || !g.facilityId().trim().equals(facilityId)) throw new IllegalArgumentException(NO_TENANT_HOME);
        Instant at = instant(g.timestamp());
        required(g.actorName(), "actorName"); len(g.actorName(), 113, "actorName");
        required(g.actorRole(), "actorRole"); len(g.actorRole(), 200, "actorRole");
        if (g.actionType() == null || !AuditEntries.PLATFORM_ACTIONS.contains(g.actionType())) throw new IllegalArgumentException("actionType is not a known PlatformGlobalAuditEntry actionType");
        len(g.facilityName(), 200, "facilityName");
        details(g.details());
        len(g.ipAddress(), 64, "ipAddress");
        return checked(new Parsed(g.id(), Chain.PLATFORM, at, g.facilityId().trim(), trim(g.facilityName()), "legacy:" + g.actorName().trim(), g.actorRole().trim(), g.actionType(), null,
                g.details().trim(), Status.SUCCESS, trim(g.ipAddress()), g.actorName().trim()));
    }

    /** Runs the domain entry validation on a throw-away seal so a dry run rejects exactly what the real append would. */
    private static Parsed checked(Parsed p) {
        try {
            AuditEntries.seal(UUID.randomUUID().toString(), p.chain(), 1, p.at(), p.facilityId(), p.facilityName(), p.actorId(), p.actorRoles(), p.action(), p.entityId(), p.details(), p.status(),
                    p.ip(), AuditEntries.GENESIS_HASH, p.legacyId(), p.actorName());
        } catch (AuditEntries.AuditValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        return p;
    }

    private static void details(String d) {
        required(d, "details");
        if (d.trim().length() > AuditEntries.MAX_DETAILS) throw new IllegalArgumentException("details is longer than " + AuditEntries.MAX_DETAILS + " characters");
    }

    private static Status status(String s) {
        if ("success".equals(s)) return Status.SUCCESS;
        if ("failure".equals(s)) return Status.FAILURE;
        throw new IllegalArgumentException("status is not success or failure");
    }

    private static Instant instant(String s) {
        required(s, "timestamp");
        try {
            return Instant.parse(s.trim()).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid timestamp");
        }
    }

    private static String trim(String s) { return blank(s) == null ? null : s.trim(); }

    /** The id is echoed in the report only when it is a well-formed legacy id. */
    private static String safeId(String id) { return id != null && Reconciliation.ID.matcher(id).matches() ? id : null; }

    // ---- canonical lines ---------------------------------------------------------------------------------------------------------
    static String line(Parsed p) {
        return String.join("|", "AUDIT", p.chain().db(), p.legacyId(), micros(p.at()), n(p.facilityId()), n(p.facilityName()), p.actorId(), p.actorRoles(), p.action(), n(p.entityId()),
                p.details(), p.status().db(), n(p.ip()), p.actorName());
    }

    static String line(Entry e) {
        return String.join("|", "AUDIT", e.chain().db(), n(e.legacyId()), micros(e.occurredAt()), n(e.facilityId()), n(e.facilityName()), e.actorId(), e.actorRoles(), e.action(), n(e.entityId()),
                e.details(), e.status().db(), n(e.ipAddress()), n(e.legacyActorName()));
    }

    static String identity(Chain chain, String legacyId) { return String.join("|", "AUDIT-ID", chain.db(), legacyId); }

    private static String micros(Instant i) { return Long.toString(i.getEpochSecond() * 1_000_000L + i.getNano() / 1000); }
}
