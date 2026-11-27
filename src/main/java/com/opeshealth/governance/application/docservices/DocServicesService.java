package com.opeshealth.governance.application.docservices;

import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.domain.docservices.DocServices;
import com.opeshealth.governance.domain.docservices.DocServices.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Module 93 rendering and verification (verification required: NIST FIPS 180-4, ISO/IEC 18004:2015; rules 'pending' in docs/CERTIFICATION_REGISTER.md). Role before body; facility checked on every call
 * and on idempotent replay; issue is idempotent (Idempotency-Key); revoke is If-Match guarded; audit records ids and digests only, never the rendered text.
 */
public class DocServicesService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): admin and clinicians issue; every staff desk verifies; admin revokes. */
    public static final Set<String> ISSUE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> VERIFY_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");
    public static final Set<String> REVOKE_ROLES = Set.of("admin");

    public record IssueInput(String facilityId, String kind, String templateRef, String templateText, Map<String, String> values) {}

    private final TenantScopedTransactions tx;
    private final DocServicesRepository repo;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public DocServicesService(TenantScopedTransactions tx, DocServicesRepository repo, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public DocServicesService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeIssue(TenantContext ctx) { requireRole(ctx, ISSUE_ROLES); }
    public void authorizeManage(TenantContext ctx) { requireRole(ctx, REVOKE_ROLES); }

    public Issued issue(TenantContext ctx, IssueInput in, String key) {
        requireRole(ctx, ISSUE_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId"), ref = text(in.templateRef(), 120, "templateRef"), tpl = text(in.templateText(), 50000, "templateText");
        String kind = text(in.kind(), 60, "kind");
        if (!kind.matches("^[a-z][a-z0-9_]{0,59}$")) throw invalid("kind must be lower-case letters, digits and underscore");
        String rendered;
        try { rendered = DocServices.render(tpl, in.values() == null ? Map.of() : in.values()); } catch (IllegalArgumentException e) { throw invalid(e.getMessage()); }
        if (rendered.length() > 50000) throw invalid("rendered text too long (max 50000)");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("issued|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Issued replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());
                return replayed;
            }
            requireFacility(ctx, facility);
            Instant now = now();
            Issued d = new Issued(UUID.randomUUID().toString(), facility, kind, ref, rendered, DocServices.sha256(rendered), DocServices.newCode(), Status.ISSUED, ctx.actorId(), now, null, null, null, 1);
            repo.insert(ctx.tenantId(), d);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", d.id(), "Document " + d.id() + " issued (" + kind + ") sha256 " + d.contentSha256());
            events.publish(ctx, facility, d.id(), "issued_document", "governance.issued_document.issued", "{\"documentId\":\"" + d.id() + "\",\"kind\":\"" + kind + "\"}");
            idempotency.remember(ctx.tenantId(), key, hash, d.id());
            return d;
        });
    }

    public Issued get(TenantContext ctx, String id) {
        requireRole(ctx, ISSUE_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public DocServicesRepository.Page list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, ISSUE_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public Issued revoke(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, REVOKE_ROLES);
        String why = text(reason, 500, "reason");
        return tx.execute(ctx, () -> {
            Issued cur = load(ctx, id, true);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (cur.status() == Status.REVOKED) throw new Failure(Kind.STATE_CONFLICT, "already revoked");
            if (!repo.revoke(ctx.tenantId(), id, ctx.actorId(), now(), why, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "document changed concurrently");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Document " + id + " revoked");
            events.publish(ctx, cur.facilityId(), id, "issued_document", "governance.issued_document.revoked", "{\"documentId\":\"" + id + "\"}");
            return load(ctx, id, false);
        });
    }

    /**
     * Checks a code (and optionally the SHA-256 of the printed text) for the caller's own tenant. Unknown codes and other facilities' documents both answer not_found; every attempt is logged.
     * The rendered text is never returned: verification confirms authenticity and status only.
     */
    public Verification verify(TenantContext ctx, String code, String contentSha256) {
        requireRole(ctx, VERIFY_ROLES);
        String c = text(code, 40, "code").trim().toUpperCase(java.util.Locale.ROOT);
        String sha = contentSha256 == null || contentSha256.isBlank() ? null : contentSha256.toLowerCase(java.util.Locale.ROOT);
        if (sha != null && !sha.matches("^[0-9a-f]{64}$")) throw invalid("contentSha256 must be 64 hex characters");
        return tx.execute(ctx, () -> {
            Instant now = now();
            var found = repo.findByCode(ctx.tenantId(), c).filter(d -> ctx.canAccessFacility(d.facilityId()));
            Outcome o = found.isEmpty() ? Outcome.NOT_FOUND : found.get().status() == Status.REVOKED ? Outcome.REVOKED
                    : sha != null && !sha.equals(found.get().contentSha256()) ? Outcome.MISMATCH : Outcome.VALID;
            repo.log(ctx.tenantId(), UUID.randomUUID().toString(), found.map(Issued::id).orElse(null), o, ctx.actorId(), now);
            return found.isEmpty() ? new Verification(o, null, null, null) : new Verification(o, found.get().id(), found.get().kind(), found.get().issuedAt());
        });
    }

    private Issued load(TenantContext ctx, String id, boolean forUpdate) {
        Issued d = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "document not found"));
        requireFacility(ctx, d.facilityId());
        return d;
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
