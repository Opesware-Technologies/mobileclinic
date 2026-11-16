package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Versioned document templates. All text is entered by the clinic; the service seeds nothing. Update/retire need If-Match (the head version) and append a
 * history row. Role check runs before any body validation. Roles follow the module placeholders (D37): read admin|clinician|saas_admin, write admin|clinician.
 */
public class DocumentTemplateService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final int MAX_CONTENT = 65_536;

    public record Template(String id, String facilityId, String name, String templateType, String content, String status, long version, Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {}
    public record Version(String templateId, long version, String name, String content, String status, Instant createdAt, String createdBy) {}
    public record Page<T>(List<T> items, String nextCursor) {}
    public record Input(String name, String templateType, String content, String status, String facilityId) {}

    /** Port (JdbcTemplate adapter in infrastructure). */
    public interface Repo {
        void insert(String tenantId, Template t);
        java.util.Optional<Template> find(String tenantId, String id);
        boolean update(String tenantId, Template t, long expectedVersion);
        void appendVersion(String tenantId, Version v);
        Page<Template> list(String tenantId, String cursor, int limit);
        Page<Version> versions(String tenantId, String id, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Repo repo;
    private final IdempotencyKeys idempotency;
    private AuditRecorder audit = AuditRecorder.NONE;

    public DocumentTemplateService(TenantScopedTransactions tx, Repo repo, IdempotencyKeys idempotency) { this.tx = tx; this.repo = repo; this.idempotency = idempotency; }

    public DocumentTemplateService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public void requireWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }

    public Template create(TenantContext ctx, Input in, String key) {
        requireRole(ctx, WRITE_ROLES);
        if (key == null || key.isBlank()) throw new GovernanceException(Kind.INVALID, "Idempotency-Key header is required");
        String name = required(in == null ? null : in.name(), "name", 200), type = required(in.templateType(), "templateType", 40), content = content(in.content());
        if (in.facilityId() != null && !ctx.canAccessFacility(in.facilityId())) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("document_template|" + name + "|" + type + "|" + in.facilityId() + "|" + content);
            String scoped = "document_template:" + key;
            if (idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), scoped);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return load(ctx, prior.get().resultId());
                }
            }
            Instant at = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            Template t = new Template("tpl-" + UUID.randomUUID(), in.facilityId(), name, type, content, "active", 1, at, ctx.actorId(), at, ctx.actorId());
            repo.insert(ctx.tenantId(), t);
            repo.appendVersion(ctx.tenantId(), new Version(t.id(), 1, t.name(), t.content(), t.status(), at, ctx.actorId()));
            audit.record(ctx, t.facilityId(), "CREATE_DOCUMENT_TEMPLATE", t.id(), "Created document template " + t.id());
            if (idempotency != null) idempotency.remember(ctx.tenantId(), scoped, hash, t.id());
            return t;
        });
    }

    public Template update(TenantContext ctx, String id, long ifMatch, Input in) {
        requireRole(ctx, WRITE_ROLES);
        String name = required(in == null ? null : in.name(), "name", 200), content = content(in.content());
        String status = in.status() == null ? "active" : in.status();
        if (!status.equals("active") && !status.equals("retired")) throw new GovernanceException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> {
            Template cur = load(ctx, id);
            if (cur.version() != ifMatch) throw new GovernanceException(Kind.VERSION_CONFLICT, "template was changed (version " + cur.version() + ")");
            Instant at = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            Template n = new Template(id, cur.facilityId(), name, cur.templateType(), content, status, cur.version() + 1, cur.createdAt(), cur.createdBy(), at, ctx.actorId());
            if (!repo.update(ctx.tenantId(), n, ifMatch)) throw new GovernanceException(Kind.VERSION_CONFLICT, "template was changed concurrently");
            repo.appendVersion(ctx.tenantId(), new Version(id, n.version(), name, content, status, at, ctx.actorId()));
            audit.record(ctx, n.facilityId(), "UPDATE_DOCUMENT_TEMPLATE", id, "Updated document template " + id + " to version " + n.version());
            return n;
        });
    }

    public Page<Template> list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public Template get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public Page<Version> versions(TenantContext ctx, String id, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> { load(ctx, id); return repo.versions(ctx.tenantId(), id, cursor, Math.max(1, Math.min(limit, 200))); });
    }

    private Template load(TenantContext ctx, String id) {
        Template t = repo.find(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "template not found"));
        if (t.facilityId() != null && !ctx.canAccessFacility(t.facilityId())) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return t;
    }

    private static String content(String c) {
        if (c == null || c.isBlank()) throw new GovernanceException(Kind.INVALID, "content is required");
        if (c.length() > MAX_CONTENT) throw new GovernanceException(Kind.INVALID, "content is too large");
        return c;
    }

    private static String required(String v, String f, int max) {
        if (v == null || v.isBlank()) throw new GovernanceException(Kind.INVALID, f + " is required");
        String t = v.strip();
        if (t.length() > max) throw new GovernanceException(Kind.INVALID, f + " is too long");
        return t;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
