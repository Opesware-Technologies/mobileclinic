package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.DuplicateMatcher;
import com.opeshealth.patient_access.domain.GatewayNode;
import com.opeshealth.patient_access.domain.InteropTestRun;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Integration gateway (D1590): node registry and interop test-run log (admin only, role checked before anything else), plus MPI search / import-check against the
 * LOCAL registry with the existing duplicate rule. Makes no outbound call. Audit action UPDATE_SYSTEM_CONFIG (tenant chain), tenant-level so facility is null.
 */
public class GatewayService {
    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final GatewayRepository repo;
    private final IdempotencyStore idem;
    private final Clock clock;

    public GatewayService(TenantScopedTransactions tx, GatewayRepository repo, IdempotencyStore idem, Clock clock) {
        this.tx = tx; this.repo = repo; this.idem = idem; this.clock = clock;
    }

    public GatewayService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public record MpiMatch(String patientId, String clinicNumber, String fullName, List<String> matchedFields) {}
    public record ImportCheck(String status, List<MpiMatch> matches) {}

    private static void admin(TenantContext ctx) {
        if (!ctx.hasRole("admin")) throw new PatientAccessException(Kind.FORBIDDEN, "admin role required");
    }

    private static void key(String k) {
        if (k == null || k.isBlank()) throw new PatientAccessException(Kind.INVALID, "Idempotency-Key header is required");
    }

    private static void valid(String name, String kind, String url, String ref) {
        String e = GatewayNode.validate(name, kind, url, ref);
        if (e != null) throw new PatientAccessException(Kind.INVALID, e);
    }

    public List<GatewayNode> list(TenantContext ctx) {
        admin(ctx);
        return tx.execute(ctx, () -> repo.listNodes(ctx.tenantId(), 200));
    }

    public GatewayNode create(TenantContext ctx, String name, String kind, String url, String secretRef, boolean enabled, String idemKey) {
        admin(ctx);
        key(idemKey);
        valid(name, kind, url, secretRef);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyStore.sha256("gwnode|" + name.trim() + "|" + kind + "|" + url + "|" + secretRef + "|" + enabled);
            var prior = idem.find(ctx.tenantId(), "gwnode:" + idemKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return repo.findNode(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "node not found"));
            }
            String id = UUID.randomUUID().toString();
            var now = clock.instant();
            try {
                repo.insertNode(ctx.tenantId(), id, new GatewayNode(id, name.trim(), kind, url, secretRef, enabled, 1, now), ctx.actorId(), now);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "a node with this name already exists");
            }
            idem.remember(ctx.tenantId(), "gwnode:" + idemKey, hash, id);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Registered gateway node " + id + " (" + kind + ")");
            return repo.findNode(ctx.tenantId(), id).orElseThrow();
        });
    }

    public GatewayNode update(TenantContext ctx, String id, String name, String kind, String url, String secretRef, boolean enabled, Long ifMatch) {
        admin(ctx);
        if (ifMatch == null) throw new PatientAccessException(Kind.INVALID, "If-Match version is required");
        valid(name, kind, url, secretRef);
        return tx.execute(ctx, () -> {
            if (repo.findNode(ctx.tenantId(), id).isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "node not found");
            if (!repo.updateNode(ctx.tenantId(), id, new GatewayNode(id, name.trim(), kind, url, secretRef, enabled, 0, null), ifMatch, clock.instant()))
                throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Updated gateway node " + id);
            return repo.findNode(ctx.tenantId(), id).orElseThrow();
        });
    }

    public void delete(TenantContext ctx, String id, Long ifMatch) {
        admin(ctx);
        if (ifMatch == null) throw new PatientAccessException(Kind.INVALID, "If-Match version is required");
        tx.execute(ctx, () -> {
            if (repo.findNode(ctx.tenantId(), id).isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "node not found");
            boolean ok;
            try { ok = repo.deleteNode(ctx.tenantId(), id, ifMatch); }
            catch (org.springframework.dao.DataIntegrityViolationException e) { throw new PatientAccessException(Kind.VERSION_CONFLICT, "node has recorded test runs; disable it instead"); }
            if (!ok) throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Removed gateway node " + id);
            return null;
        });
    }

    public InteropTestRun recordRun(TenantContext ctx, String nodeId, String outcome, String note, String idemKey) {
        admin(ctx);
        key(idemKey);
        if (outcome == null || !GatewayNode.OUTCOMES.contains(outcome)) throw new PatientAccessException(Kind.INVALID, "outcome must be passed, failed or skipped");
        if (note != null && note.length() > 500) throw new PatientAccessException(Kind.INVALID, "note is too long (max 500)");
        return tx.execute(ctx, () -> {
            if (repo.findNode(ctx.tenantId(), nodeId).isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "node not found");
            String hash = IdempotencyStore.sha256("gwrun|" + nodeId + "|" + outcome + "|" + note);
            var prior = idem.find(ctx.tenantId(), "gwrun:" + idemKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return repo.findRun(ctx.tenantId(), prior.get().resultId()).orElseThrow();
            }
            String id = UUID.randomUUID().toString();
            repo.insertRun(ctx.tenantId(), new InteropTestRun(id, nodeId, outcome, note, ctx.actorId(), clock.instant()));
            idem.remember(ctx.tenantId(), "gwrun:" + idemKey, hash, id);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", nodeId, "Recorded interop test run " + id + " (" + outcome + ")");
            return repo.findRun(ctx.tenantId(), id).orElseThrow();
        });
    }

    public List<InteropTestRun> runs(TenantContext ctx, String nodeId) {
        admin(ctx);
        return tx.execute(ctx, () -> {
            if (repo.findNode(ctx.tenantId(), nodeId).isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "node not found");
            return repo.listRuns(ctx.tenantId(), nodeId, 100);
        });
    }

    private List<MpiMatch> matches(TenantContext ctx, String nhid, String phone) {
        admin(ctx);
        boolean noN = nhid == null || nhid.isBlank(), noP = phone == null || phone.isBlank();
        if (noN && noP) throw new PatientAccessException(Kind.INVALID, "nationalHealthId or phone is required");
        return tx.execute(ctx, () -> repo.findMatches(ctx.tenantId(), ctx.allowedFacilityIds(), noN ? "" : nhid, noP ? "" : phone, 50).stream()
                .filter(m -> ctx.canAccessFacility(m.facilityId()))
                .map(m -> new MpiMatch(m.patientId(), m.clinicNumber(), m.fullName(), DuplicateMatcher.matchedFields(m.nationalHealthId(), m.phone(), nhid, phone))).toList());
    }

    /** Search the LOCAL registry with the existing duplicate rule. Nothing is sent to an external MPI. */
    public List<MpiMatch> search(TenantContext ctx, String nhid, String phone) { return matches(ctx, nhid, phone); }

    /** "duplicate" when an MPI patient would match a local one, else "new". Creates nothing. */
    public ImportCheck importCheck(TenantContext ctx, String nhid, String phone) {
        var m = matches(ctx, nhid, phone);
        return new ImportCheck(m.isEmpty() ? "new" : "duplicate", m);
    }
}
