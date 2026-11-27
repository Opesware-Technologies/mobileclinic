package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * W4 (D1105-D1108): sensitive-read audit. Records WHO viewed WHICH sensitive record and WHEN (append-only, tenant RLS). A record kind is sensitive when the
 * tenant's {@code sensitive_category} data says so, or when it is one of the built-in kinds below (HIV and pregnancy programme records are never unaudited).
 * The log holds ids only: no clinical content. Recording happens in the caller's request; a failure to record fails the read (no unaudited sensitive read).
 */
public class SensitiveReadAudit {
    /** Safety floor in code: these kinds are audited even before a tenant configures anything. */
    public static final Map<String, String> BUILT_IN_KINDS = Map.of("hiv_program_record", "hiv", "pregnancy_record", "pregnancy");
    public static final Set<String> VIEW_ROLES = Set.of("admin", "platform_admin", "auditor");
    public static final Set<String> CONFIG_ROLES = Set.of("admin", "platform_admin");
    private static final Pattern TOKEN = Pattern.compile("^[a-z0-9_]{2,60}$");

    public record Category(String recordKind, String category, boolean enabled, String changedBy, Instant changedAt) {}
    public record ReadEntry(String id, String category, String recordKind, String recordId, String patientId, String actorId, String actorRoles, String facilityId, String access, Instant viewedAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    public static class AuditException extends RuntimeException {
        public enum Kind { FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT }
        private final Kind kind;
        public AuditException(Kind kind, String message) { super(message); this.kind = kind; }
        public Kind kind() { return kind; }
    }

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public SensitiveReadAudit(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.jdbc = jdbc; this.idempotency = idempotency; this.clock = clock;
    }

    public SensitiveReadAudit withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /** Category of a record kind for this tenant, or null when the kind is not sensitive. A tenant row can disable an extra kind, never a built-in one. */
    String categoryOf(String tenantId, String recordKind) {
        List<Map<String, Object>> rows = jdbc.queryForList("select category, enabled from platform.sensitive_category where tenant_id = ? and record_kind = ?", tenantId, recordKind);
        String builtIn = BUILT_IN_KINDS.get(recordKind);
        if (builtIn != null) return rows.isEmpty() || !(Boolean) rows.get(0).get("enabled") ? builtIn : (String) rows.get(0).get("category");
        return rows.isEmpty() || !(Boolean) rows.get(0).get("enabled") ? null : (String) rows.get(0).get("category");
    }

    /** One entry per record read. {@code patientIds} is parallel to {@code recordIds} (entries may be null). A kind that is not sensitive records nothing. */
    public void recordReads(TenantContext ctx, String facilityId, String recordKind, List<String> recordIds, List<String> patientIds, boolean list) {
        if (recordIds.isEmpty()) return;
        tx.execute(ctx, () -> {
            String category = categoryOf(ctx.tenantId(), recordKind);
            if (category == null) return null;
            Timestamp now = Timestamp.from(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
            String roles = String.join(",", new java.util.TreeSet<>(ctx.roles()));
            if (roles.length() > 300) roles = roles.substring(0, 300);
            for (int i = 0; i < recordIds.size(); i++) {
                jdbc.update("insert into platform.sensitive_read_log (tenant_id, id, category, record_kind, record_id, patient_id, actor_id, actor_roles, facility_id, access, viewed_at) values (?,?,?,?,?,?,?,?,?,?,?)",
                        ctx.tenantId(), UUID.randomUUID().toString(), category, recordKind, recordIds.get(i), patientIds == null ? null : patientIds.get(i), ctx.actorId(), roles, facilityId, list ? "list" : "view", now);
            }
            return null;
        });
    }

    public Page<ReadEntry> reads(TenantContext ctx, String patientId, String category, String actorId, String cursor, int limit) {
        requireRole(ctx, VIEW_ROLES);
        int n = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            StringBuilder sql = new StringBuilder("select id, category, record_kind, record_id, patient_id, actor_id, actor_roles, facility_id, access, viewed_at from platform.sensitive_read_log where tenant_id = ?");
            java.util.ArrayList<Object> args = new java.util.ArrayList<>(List.of(ctx.tenantId()));
            if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
            if (category != null) { sql.append(" and category = ?"); args.add(category); }
            if (actorId != null) { sql.append(" and actor_id = ?"); args.add(actorId); }
            if (cursor != null && !cursor.isBlank()) {
                int bar = cursor.indexOf('|');
                if (bar < 0) throw new AuditException(AuditException.Kind.INVALID, "invalid cursor");
                try { args.add(Timestamp.from(Instant.parse(cursor.substring(0, bar)))); } catch (java.time.format.DateTimeParseException e) { throw new AuditException(AuditException.Kind.INVALID, "invalid cursor"); }
                args.add(cursor.substring(bar + 1));
                sql.append(" and (viewed_at, id) < (?, ?)");
            }
            sql.append(" order by viewed_at desc, id desc limit ?");
            args.add(n + 1);
            List<ReadEntry> rows = jdbc.query(sql.toString(), (rs, i) -> new ReadEntry(rs.getString("id"), rs.getString("category"), rs.getString("record_kind"), rs.getString("record_id"), rs.getString("patient_id"),
                    rs.getString("actor_id"), rs.getString("actor_roles"), rs.getString("facility_id"), rs.getString("access"), rs.getTimestamp("viewed_at").toInstant()), args.toArray());
            String next = null;
            if (rows.size() > n) { rows = rows.subList(0, n); var last = rows.get(n - 1); next = last.viewedAt() + "|" + last.id(); }
            return new Page<>(List.copyOf(rows), next);
        });
    }

    /**
     * Read-log entries for the activity views: by patient, actor and/or record id, optional time window, within a facility scope ({@code null} = all facilities;
     * entries without a facility are always included). Same roles as {@link #reads}.
     */
    public Page<ReadEntry> readsFor(TenantContext ctx, String patientId, String actorId, String recordId, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit) {
        requireRole(ctx, VIEW_ROLES);
        return tx.execute(ctx, () -> readPage(ctx.tenantId(), patientId, actorId, recordId, from, to, facilityScope, cursor, limit));
    }

    /** The patient's own record reads for the portal access log; no role check here: the caller (portal) has verified the patient link. */
    public Page<ReadEntry> readsForPatientPortal(TenantContext ctx, String patientId, Instant before, int limit) {
        return tx.execute(ctx, () -> readPage(ctx.tenantId(), patientId, null, null, null, before, null, null, limit));
    }

    private Page<ReadEntry> readPage(String tenantId, String patientId, String actorId, String recordId, Instant from, Instant to, Set<String> scope, String cursor, int limit) {
        int n = Math.max(1, Math.min(limit, 1000));
        StringBuilder sql = new StringBuilder("select id, category, record_kind, record_id, patient_id, actor_id, actor_roles, facility_id, access, viewed_at from platform.sensitive_read_log where tenant_id = ?");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>(List.of(tenantId));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (actorId != null) { sql.append(" and actor_id = ?"); args.add(actorId); }
        if (recordId != null) { sql.append(" and record_id = ?"); args.add(recordId); }
        if (from != null) { sql.append(" and viewed_at >= ?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" and viewed_at < ?"); args.add(Timestamp.from(to)); }
        if (scope != null) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            int bar = cursor.indexOf('|');
            if (bar < 0) throw new AuditException(AuditException.Kind.INVALID, "invalid cursor");
            try { args.add(Timestamp.from(Instant.parse(cursor.substring(0, bar)))); } catch (java.time.format.DateTimeParseException e) { throw new AuditException(AuditException.Kind.INVALID, "invalid cursor"); }
            args.add(cursor.substring(bar + 1));
            sql.append(" and (viewed_at, id) < (?, ?)");
        }
        sql.append(" order by viewed_at desc, id desc limit ?");
        args.add(n + 1);
        List<ReadEntry> rows = jdbc.query(sql.toString(), (rs, i) -> new ReadEntry(rs.getString("id"), rs.getString("category"), rs.getString("record_kind"), rs.getString("record_id"), rs.getString("patient_id"),
                rs.getString("actor_id"), rs.getString("actor_roles"), rs.getString("facility_id"), rs.getString("access"), rs.getTimestamp("viewed_at").toInstant()), args.toArray());
        String next = null;
        if (rows.size() > n) { rows = rows.subList(0, n); var last = rows.get(n - 1); next = last.viewedAt() + "|" + last.id(); }
        return new Page<>(List.copyOf(rows), next);
    }

    public List<Category> categories(TenantContext ctx) {
        requireRole(ctx, CONFIG_ROLES);
        return tx.execute(ctx, () -> jdbc.query("select record_kind, category, enabled, changed_by, changed_at from platform.sensitive_category where tenant_id = ? order by record_kind",
                (rs, i) -> new Category(rs.getString("record_kind"), rs.getString("category"), rs.getBoolean("enabled"), rs.getString("changed_by"), rs.getTimestamp("changed_at").toInstant()), ctx.tenantId()));
    }

    public Category setCategory(TenantContext ctx, String recordKind, String category, Boolean enabled, String idempotencyKey) {
        requireRole(ctx, CONFIG_ROLES);                                                        // role BEFORE body validation
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new AuditException(AuditException.Kind.INVALID, "Idempotency-Key header is required");
        if (recordKind == null || !TOKEN.matcher(recordKind).matches()) throw new AuditException(AuditException.Kind.INVALID, "recordKind must be 2-60 of a-z 0-9 _");
        if (category == null || !TOKEN.matcher(category).matches() || category.length() > 40) throw new AuditException(AuditException.Kind.INVALID, "category must be 2-40 of a-z 0-9 _");
        if (enabled == null) throw new AuditException(AuditException.Kind.INVALID, "enabled is required");
        if (BUILT_IN_KINDS.containsKey(recordKind) && !enabled) throw new AuditException(AuditException.Kind.INVALID, "the audit of HIV and pregnancy records cannot be switched off");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("sensitive-category|" + recordKind + "|" + category + "|" + enabled);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new AuditException(AuditException.Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return jdbc.queryForObject("select record_kind, category, enabled, changed_by, changed_at from platform.sensitive_category where tenant_id = ? and record_kind = ?",
                        (rs, i) -> new Category(rs.getString("record_kind"), rs.getString("category"), rs.getBoolean("enabled"), rs.getString("changed_by"), rs.getTimestamp("changed_at").toInstant()), ctx.tenantId(), recordKind);
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            jdbc.update("insert into platform.sensitive_category (tenant_id, record_kind, category, enabled, changed_by, changed_at) values (?,?,?,?,?,?) "
                    + "on conflict (tenant_id, record_kind) do update set category = excluded.category, enabled = excluded.enabled, changed_by = excluded.changed_by, changed_at = excluded.changed_at",
                    ctx.tenantId(), recordKind, category, enabled, ctx.actorId(), Timestamp.from(now));
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", recordKind, "Sensitive-read category for " + recordKind + " set to " + category + (enabled ? " (on)" : " (off)"));
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, recordKind);
            return new Category(recordKind, category, enabled, ctx.actorId(), now);
        });
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new AuditException(AuditException.Kind.FORBIDDEN, "role not permitted");
    }
}
