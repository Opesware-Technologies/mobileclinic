package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.Signatures.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Access-rights review report (module 87). Standard: ISO/IEC 27001:2022 Annex A control 5.18 (access rights: provision, review, modify, remove) and ISO/IEC 27002:2022 5.18.
 * The report is read-only: who holds which role (current state of the append-only role-assignment history) and which permissions that role grants.
 * A reviewer attestation freezes the SHA-256 of the report the reviewer saw. Roles: admin only. Export formats: JSON and CSV (RFC 4180, formula-injection safe).
 */
public class AccessReviewService {
    public static final Set<String> ROLES = Set.of("admin");
    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final SignatureRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public AccessReviewService(TenantScopedTransactions tx, SignatureRepository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public AccessReviewService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public AccessReport report(TenantContext ctx) {
        requireRole(ctx);
        return tx.execute(ctx, () -> build(ctx));
    }

    private AccessReport build(TenantContext ctx) {
        List<AccessSubject> rows = repo.currentAssignments(ctx.tenantId());
        long subjects = rows.stream().map(AccessSubject::subjectId).distinct().count();
        StringBuilder canon = new StringBuilder();
        for (AccessSubject r : rows) canon.append(r.subjectId().length()).append(':').append(r.subjectId()).append('|').append(r.roleKey()).append('|').append(r.grantedAt().getEpochSecond()).append('|').append(String.join(",", r.permissions())).append('\n');
        return new AccessReport(Instant.now(clock).truncatedTo(ChronoUnit.SECONDS), (int) subjects, rows.size(), IdempotencyKeys.sha256(canon.toString()), rows);
    }

    public String csv(TenantContext ctx) {
        AccessReport r = report(ctx);
        StringBuilder b = new StringBuilder("subject_id,role_key,role_name,granted_at,granted_by,permissions\r\n");
        for (AccessSubject s : r.rows()) b.append(cell(s.subjectId())).append(',').append(cell(s.roleKey())).append(',').append(cell(s.roleName())).append(',').append(s.grantedAt()).append(',').append(cell(s.grantedBy())).append(',').append(cell(String.join(";", s.permissions()))).append("\r\n");
        audit.record(ctx, null, "EXPORT_DATA", "access-review", "Exported access-rights review report (CSV, " + r.assignmentCount() + " assignments)");
        return b.toString();
    }

    /** RFC 4180 quoting plus a leading apostrophe for cells starting with = + - @ (CSV formula injection). */
    static String cell(String v) {
        if (v == null) return "";
        String t = v;
        if (!t.isEmpty() && "=+-@\t\r".indexOf(t.charAt(0)) >= 0) t = "'" + t;
        return "\"" + t.replace("\"", "\"\"") + "\"";
    }

    public Attestation attest(TenantContext ctx, String decision, String comment, String reportHash, String key) {
        requireRole(ctx);
        if (!"approved".equals(decision) && !"changes_required".equals(decision)) throw new GovernanceException(Kind.INVALID, "decision must be approved or changes_required");
        if (comment != null && comment.length() > 1000) throw new GovernanceException(Kind.INVALID, "comment is too long");
        if ("changes_required".equals(decision) && (comment == null || comment.isBlank())) throw new GovernanceException(Kind.INVALID, "changes_required needs a comment");
        if (reportHash == null || !reportHash.matches("^[0-9a-f]{64}$")) throw new GovernanceException(Kind.INVALID, "reportHash (from the report the reviewer saw) is required");
        return tx.execute(ctx, () -> {
            String reqHash = null;
            if (key != null && idempotency != null) {
                reqHash = IdempotencyKeys.sha256("accessreview|" + decision + "|" + comment + "|" + reportHash + "|" + ctx.actorId());
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(reqHash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.attestation(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                }
            }
            AccessReport now = build(ctx);
            if (!now.reportHash().equals(reportHash)) throw new GovernanceException(Kind.VERSION_CONFLICT, "access assignments changed since the report was generated; review the new report");
            String id = UUID.randomUUID().toString();
            repo.insertAttestation(ctx.tenantId(), new Attestation(0, id, ctx.actorId(), decision, comment == null || comment.isBlank() ? null : comment.trim(), reportHash, now.subjectCount(), now.assignmentCount(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
            audit.record(ctx, null, "UPDATE_RBAC", id, "Access-rights review attested: " + decision);
            if (reqHash != null) idempotency.remember(ctx.tenantId(), key, reqHash, id);
            return repo.attestation(ctx.tenantId(), id).orElseThrow();
        });
    }

    public List<Attestation> attestations(TenantContext ctx, Long beforeSeq, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.attestations(ctx.tenantId(), beforeSeq, Math.max(1, Math.min(limit, 200))));
    }

    private static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
