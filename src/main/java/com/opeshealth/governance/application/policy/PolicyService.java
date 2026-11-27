package com.opeshealth.governance.application.policy;

import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.domain.policy.Policy.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 77 policy document control (verification required: ISO 9001:2015 7.5.2-7.5.3 and ISO 15189:2022 8.3, from memory; rules 'pending' in docs/CERTIFICATION_REGISTER.md).
 * Role before body; tenant by RLS; create is idempotent (Idempotency-Key); every change is If-Match guarded; audit records ids, version and state only (never the policy text).
 * Policies are tenant-wide (no facility): the facility re-check on replay does not apply and the table is listed in the replay guard's NO_FACILITY set.
 */
public class PolicyService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): admin controls documents; every staff desk acknowledges. */
    public static final Set<String> MANAGE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");

    public record CreateInput(String title, String body, String ownerId, Integer reviewIntervalDays) {}
    public record ReviseInput(String title, String body, String ownerId, Integer reviewIntervalDays) {}
    public record Acknowledgements(String policyId, int docVersion, int count, List<Receipt> items) {}

    private final TenantScopedTransactions tx;
    private final PolicyRepository repo;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public PolicyService(TenantScopedTransactions tx, PolicyRepository repo, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public PolicyService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }
    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }

    public Document create(TenantContext ctx, CreateInput in, String key) {
        requireRole(ctx, MANAGE_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String title = text(in.title(), 200, "title"), body = text(in.body(), 20000, "body"), owner = text(in.ownerId(), 120, "ownerId");
        int interval = interval(in.reviewIntervalDays());
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("policy|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
            }
            Instant now = now();
            Document d = new Document(UUID.randomUUID().toString(), title, body, owner, interval, 1, Status.DRAFT, null, null, null, ctx.actorId(), now, now, 1);
            repo.insert(ctx.tenantId(), d);
            audit.record(ctx, null, "GENERATE_DOCUMENT", d.id(), "Policy " + d.id() + " drafted (version 1)");
            publish(ctx, d, "drafted");
            idempotency.remember(ctx.tenantId(), key, hash, d.id());
            return d;
        });
    }

    public Document get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public PolicyRepository.Page list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), status, cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** Published documents whose next review date is on or before {@code asOf} (default: today, UTC). */
    public List<Document> reviewDue(TenantContext ctx, LocalDate asOf) {
        requireRole(ctx, MANAGE_ROLES);
        LocalDate d = asOf == null ? LocalDate.now(clock.withZone(ZoneOffset.UTC)) : asOf;
        return tx.execute(ctx, () -> repo.reviewDue(ctx.tenantId(), d, 200));
    }

    /** draft -> published; the next review date is the publication date plus the owner's typed interval. */
    public Document publishDocument(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Document cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.DRAFT) throw new Failure(Kind.STATE_CONFLICT, "only a draft can be published (it is " + cur.status().db() + ")");
            Instant now = now();
            LocalDate review = now.atZone(ZoneOffset.UTC).toLocalDate().plusDays(cur.reviewIntervalDays());
            Document next = new Document(id, cur.title(), cur.body(), cur.ownerId(), cur.reviewIntervalDays(), cur.docVersion(), Status.PUBLISHED, now, ctx.actorId(), review, cur.createdBy(), cur.createdAt(), now, cur.version());
            save(ctx, next, ifMatch);
            audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Policy " + id + " version " + cur.docVersion() + " published");
            publish(ctx, next, "published");
            return load(ctx, id, false);
        });
    }

    /** published -> draft with a new document version; earlier receipts stay attached to the earlier version, so a revision needs fresh acknowledgements. */
    public Document revise(TenantContext ctx, String id, long ifMatch, ReviseInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null) throw invalid("body is required");
        String title = text(in.title(), 200, "title"), body = text(in.body(), 20000, "body"), owner = text(in.ownerId(), 120, "ownerId");
        int interval = interval(in.reviewIntervalDays());
        return tx.execute(ctx, () -> {
            Document cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.PUBLISHED) throw new Failure(Kind.STATE_CONFLICT, "only a published document can be revised (it is " + cur.status().db() + ")");
            Document next = new Document(id, title, body, owner, interval, cur.docVersion() + 1, Status.DRAFT, null, null, null, cur.createdBy(), cur.createdAt(), now(), cur.version());
            save(ctx, next, ifMatch);
            audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Policy " + id + " revised to version " + next.docVersion());
            publish(ctx, next, "revised");
            return load(ctx, id, false);
        });
    }

    public Document retire(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Document cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() == Status.RETIRED) throw new Failure(Kind.STATE_CONFLICT, "already retired");
            Document next = new Document(id, cur.title(), cur.body(), cur.ownerId(), cur.reviewIntervalDays(), cur.docVersion(), Status.RETIRED, cur.publishedAt(), cur.publishedBy(), null, cur.createdBy(), cur.createdAt(), now(), cur.version());
            save(ctx, next, ifMatch);
            audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Policy " + id + " retired");
            publish(ctx, next, "retired");
            return load(ctx, id, false);
        });
    }

    /** The caller acknowledges the CURRENT published version. Repeating is harmless (same receipt returned); the Idempotency-Key is required for contract uniformity. */
    public Receipt acknowledge(TenantContext ctx, String id, String key) {
        requireRole(ctx, READ_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            Document cur = load(ctx, id, false);
            if (cur.status() != Status.PUBLISHED) throw new Failure(Kind.STATE_CONFLICT, "only a published document can be acknowledged (it is " + cur.status().db() + ")");
            Receipt r = new Receipt(id, cur.docVersion(), ctx.actorId(), now());
            if (repo.insertReceipt(ctx.tenantId(), r)) {
                audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Policy " + id + " version " + cur.docVersion() + " acknowledged");
                events.publish(ctx, null, id, "policy_document", "governance.policy_document.acknowledged", "{\"policyId\":\"" + id + "\",\"docVersion\":" + cur.docVersion() + "}");
            }
            return r;
        });
    }

    /** Receipts for a version (default the current one); admin only. */
    public Acknowledgements acknowledgements(TenantContext ctx, String id, Integer docVersion) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Document cur = load(ctx, id, false);
            int v = docVersion == null ? cur.docVersion() : docVersion;
            return new Acknowledgements(id, v, repo.countReceipts(ctx.tenantId(), id, v), repo.receipts(ctx.tenantId(), id, v, 500));
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Document load(TenantContext ctx, String id, boolean forUpdate) {
        return repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "policy not found"));
    }

    private static void check(Document cur, long ifMatch) {
        if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
    }

    private void save(TenantContext ctx, Document next, long ifMatch) {
        if (!repo.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "policy changed concurrently");
    }

    private void publish(TenantContext ctx, Document d, String what) {
        events.publish(ctx, null, d.id(), "policy_document", "governance.policy_document." + what, "{\"policyId\":\"" + d.id() + "\",\"docVersion\":" + d.docVersion() + ",\"event\":\"" + what + "\"}");
    }

    private static int interval(Integer v) {
        if (v == null) throw invalid("reviewIntervalDays is required (no default interval exists)");
        if (v < 1 || v > 3660) throw invalid("reviewIntervalDays must be between 1 and 3660");
        return v;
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
