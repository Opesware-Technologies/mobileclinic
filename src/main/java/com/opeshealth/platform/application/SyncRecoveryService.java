package com.opeshealth.platform.application;

import com.opeshealth.platform.application.SyncReviewException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Recovery of sync operations the server REJECTED, and per-device operation listing. {@link SyncService} records a rejected change (payload as received, reason,
 * device, facility) in {@code platform.sync_rejected_op}. An admin lists them and either retries one ONCE, manually, or discards it. There is no automatic retry and
 * no retry policy: retry re-submits the stored change through {@link SyncService#push} (same entity handler, role, facility and version rules) under the fixed
 * operation id {@code retry:<id>}, so a repeat can never apply twice, and the outcome is stored on the row (actor, time, note, outcome). Each retry or discard is
 * ALSO written to the governance tenant hash chain ({@code RETRY_SYNC_OPERATION} / {@code DISCARD_SYNC_OPERATION}, added by governance/V60260 under D6026, which
 * supersedes the "none is invented" note of D260 for these two) in the same transaction as the row change; an idempotent replay writes nothing. The free-text
 * note is not copied into the chain.
 * Every call checks the admin role first, before any header or body is judged. Facility scope is applied in SQL.
 */
public class SyncRecoveryService {
    public static final Set<String> ROLES = Set.of("admin");
    public static final int MAX_PAGE = 200;

    public record Op(String rejectedId, String opId, String deviceId, String facilityId, String entity, String recordId, long baseVersion, String action, String payloadJson,
                     String reason, String status, Instant createdAt, String handledBy, Instant handledAt, String handledNote, String retryStatus, Long retryVersion, String retryDetail) {}

    public record OpPage(List<Op> items, String nextCursor) {}

    public record Device(String deviceId, long operations, Instant lastOperationAt, long pendingRejected) {}

    public record DevicePage(List<Device> items, String nextCursor) {}

    public record DeviceOp(String opId, String status, String facilityId, Instant createdAt, String rejectedId, String rejectedStatus, String reason) {}

    public record DeviceOpPage(List<DeviceOp> items, String nextCursor) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final SyncService sync;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;

    public SyncRecoveryService(TenantScopedTransactions tx, JdbcTemplate jdbc, SyncService sync, IdempotencyKeys idempotency, AuditRecorder audit) {
        this.tx = tx; this.jdbc = jdbc; this.sync = sync; this.idempotency = idempotency;
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
    }

    private static void requireAdmin(TenantContext ctx) {
        if (ROLES.stream().noneMatch(ctx::hasRole)) throw new SyncReviewException(Kind.FORBIDDEN, "role not permitted");
    }

    public static String etag(Op o) { return "\"" + o.rejectedId() + "-" + o.status() + "\""; }

    private static boolean allFacilities(TenantContext ctx) { return ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES); }

    /** SQL fragment limiting rows to the facilities the caller may see (a row with no facility is visible to all); args appended. */
    private static String facilityClause(TenantContext ctx, String col, List<Object> args) {
        if (allFacilities(ctx)) return "";
        args.add(ctx.allowedFacilityIds().toArray(new String[0]));
        return " and (" + col + " is null or " + col + " = any (?))";
    }

    private static int bound(int limit) { return Math.max(1, Math.min(limit, MAX_PAGE)); }

    /** Oldest first; cursor = rejected id of the last row of the previous page. */
    public OpPage list(TenantContext ctx, String status, String entity, String deviceId, String cursor, int limit) {
        requireAdmin(ctx);
        if (status != null && !Set.of("pending", "retried", "discarded").contains(status)) throw new SyncReviewException(Kind.INVALID, "status must be pending, retried or discarded");
        int n = bound(limit);
        String cur = cursor == null ? null : validId(cursor);
        return tx.execute(ctx, () -> {
            List<Object> args = new ArrayList<>();
            StringBuilder sql = new StringBuilder(SELECT + " from platform.sync_rejected_op q where true");
            if (status != null) { sql.append(" and q.status = ?"); args.add(status); }
            if (entity != null) { sql.append(" and q.entity = ?"); args.add(entity); }
            if (deviceId != null) { sql.append(" and q.device_id = ?"); args.add(deviceId); }
            sql.append(facilityClause(ctx, "q.facility_id", args));
            if (cur != null) {
                sql.append(" and (q.created_at, q.rejected_id) > (select created_at, rejected_id from platform.sync_rejected_op where rejected_id = ?::uuid)");
                args.add(cur);
            }
            sql.append(" order by q.created_at, q.rejected_id limit ").append(n + 1);
            List<Op> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> map(rs), args.toArray()));
            String next = null;
            if (rows.size() > n) { rows = new ArrayList<>(rows.subList(0, n)); next = rows.get(n - 1).rejectedId(); }
            return new OpPage(rows, next);
        });
    }

    public Op get(TenantContext ctx, String id) {
        requireAdmin(ctx);
        String rid = validId(id);
        return tx.execute(ctx, () -> requireFacility(ctx, load(rid)));
    }

    public Op retry(TenantContext ctx, String id, String ifMatch, String idemKey, String note) { return handle(ctx, id, ifMatch, idemKey, note, true); }

    public Op discard(TenantContext ctx, String id, String ifMatch, String idemKey, String note) { return handle(ctx, id, ifMatch, idemKey, note, false); }

    private Op handle(TenantContext ctx, String id, String ifMatch, String idemKey, String note, boolean retry) {
        requireAdmin(ctx);                                                                   // role BEFORE header/body/path validation
        if (idemKey == null || idemKey.isBlank() || idemKey.length() > 128) throw new SyncReviewException(Kind.INVALID, "Idempotency-Key header (1-128 characters) is required");
        if (ifMatch == null || ifMatch.isBlank()) throw new SyncReviewException(Kind.PRECONDITION_REQUIRED, "If-Match header is required");
        if (note != null && note.length() > 500) throw new SyncReviewException(Kind.INVALID, "note is limited to 500 characters");
        String rid = validId(id);
        String hash = IdempotencyKeys.sha256((retry ? "sync-retry|" : "sync-discard|") + rid);
        Op before = tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idemKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new SyncReviewException(Kind.CONFLICT, "Idempotency-Key reused with a different request");
                return requireFacility(ctx, load(rid));                                       // replay: the stored outcome, nothing is re-run
            }
            Op o = requireFacility(ctx, load(rid));
            if (!"pending".equals(o.status())) throw new SyncReviewException(Kind.CONFLICT, "operation already " + o.status());
            if (!etag(o).equals(ifMatch)) throw new SyncReviewException(Kind.PRECONDITION_FAILED, "If-Match does not match the current operation version");
            return o;
        });
        if (!"pending".equals(before.status())) return before;                               // idempotent replay
        String retryStatus = null, detail = null; Long version = null;
        if (retry) {
            // the same path as a fresh push (handler, role, facility, version rules), once, with the original base version and no new rejection entry
            SyncService.Result r = sync.push(ctx, List.of(new SyncService.Change("retry:" + rid, before.entity(), before.recordId(), before.facilityId(), before.baseVersion(),
                    before.action(), before.payloadJson())), before.deviceId(), false).get(0);
            retryStatus = r.status().name();
            version = r.version();
            detail = r.detail() == null ? null : r.detail().length() > 300 ? r.detail().substring(0, 300) : r.detail();
        }
        final String rs = retryStatus, rd = detail; final Long rv = version;
        return tx.execute(ctx, () -> {
            String cur = jdbc.queryForObject("select status from platform.sync_rejected_op where rejected_id = ?::uuid for update", String.class, rid);
            if (!"pending".equals(cur)) throw new SyncReviewException(Kind.CONFLICT, "operation handled concurrently");
            jdbc.update("update platform.sync_rejected_op set status = ?, handled_by = ?, handled_at = now(), handled_note = ?, retry_status = ?, retry_version = ?, retry_detail = ? "
                    + "where rejected_id = ?::uuid", retry ? "retried" : "discarded", ctx.actorId(), note == null || note.isBlank() ? null : note.trim(), rs, rv, rd, rid);
            audit.record(ctx, before.facilityId(), retry ? "RETRY_SYNC_OPERATION" : "DISCARD_SYNC_OPERATION", rid,
                    "Rejected sync operation " + (retry ? "retried, outcome " + rs : "discarded"));
            idempotency.remember(ctx.tenantId(), idemKey, hash, rid);
            return load(rid);
        });
    }

    /** Devices that pushed operations (newest facility scope applied), ordered by device id; cursor = last device id. */
    public DevicePage devices(TenantContext ctx, String cursor, int limit) {
        requireAdmin(ctx);
        int n = bound(limit);
        return tx.execute(ctx, () -> {
            List<Object> args = new ArrayList<>();
            StringBuilder sql = new StringBuilder("select o.device_id, count(*) as ops, max(o.created_at) as last_at, "
                    + "(select count(*) from platform.sync_rejected_op r where r.device_id = o.device_id and r.status = 'pending') as pending_rejected "
                    + "from platform.sync_ops o where o.device_id is not null");
            sql.append(facilityClause(ctx, "o.facility_id", args));
            if (cursor != null) { sql.append(" and o.device_id > ?"); args.add(cursor); }
            sql.append(" group by o.device_id order by o.device_id limit ").append(n + 1);
            List<Device> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> new Device(rs.getString("device_id"), rs.getLong("ops"), ts(rs.getObject("last_at")), rs.getLong("pending_rejected")), args.toArray()));
            String next = null;
            if (rows.size() > n) { rows = new ArrayList<>(rows.subList(0, n)); next = rows.get(n - 1).deviceId(); }
            return new DevicePage(rows, next);
        });
    }

    /** Operations one device pushed, oldest first; cursor = last op id of the previous page paired by time (opaque to the caller). */
    public DeviceOpPage deviceOperations(TenantContext ctx, String deviceId, String cursor, int limit) {
        requireAdmin(ctx);
        if (deviceId == null || deviceId.isBlank() || deviceId.length() > 128) throw new SyncReviewException(Kind.NOT_FOUND, "device not found");
        int n = bound(limit);
        return tx.execute(ctx, () -> {
            List<Object> args = new ArrayList<>();
            args.add(deviceId);
            StringBuilder sql = new StringBuilder("select o.op_id, o.result->>'status' as status, o.facility_id, o.created_at, r.rejected_id::text as rejected_id, r.status as rejected_status, r.reason "
                    + "from platform.sync_ops o left join platform.sync_rejected_op r on r.tenant_id = o.tenant_id and r.op_id = o.op_id where o.device_id = ?");
            sql.append(facilityClause(ctx, "o.facility_id", args));
            if (cursor != null) {
                sql.append(" and (o.created_at, o.op_id) > (select created_at, op_id from platform.sync_ops where device_id = ? and op_id = ?)");
                args.add(deviceId); args.add(cursor);
            }
            sql.append(" order by o.created_at, o.op_id limit ").append(n + 1);
            List<DeviceOp> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> new DeviceOp(rs.getString("op_id"), rs.getString("status"), rs.getString("facility_id"), ts(rs.getObject("created_at")),
                    rs.getString("rejected_id"), rs.getString("rejected_status"), rs.getString("reason")), args.toArray()));
            if (rows.isEmpty() && cursor == null) throw new SyncReviewException(Kind.NOT_FOUND, "device not found");   // unknown, other tenant's or invisible device
            String next = null;
            if (rows.size() > n) { rows = new ArrayList<>(rows.subList(0, n)); next = rows.get(n - 1).opId(); }
            return new DeviceOpPage(rows, next);
        });
    }

    private Op requireFacility(TenantContext ctx, Op o) {
        if (!ctx.canAccessFacility(o.facilityId()) && o.facilityId() != null) throw new SyncReviewException(Kind.NOT_FOUND, "operation not found");
        return o;
    }

    private static String validId(String id) {
        try { return UUID.fromString(id).toString(); } catch (RuntimeException e) { throw new SyncReviewException(Kind.NOT_FOUND, "operation not found"); }
    }

    private static final String SELECT = "select q.rejected_id::text as rejected_id, q.op_id, q.device_id, q.facility_id, q.entity, q.record_id, q.base_version, q.action, q.payload::text as payload, "
            + "q.reason, q.status, q.created_at, q.handled_by, q.handled_at, q.handled_note, q.retry_status, q.retry_version, q.retry_detail";

    private Op load(String id) {
        List<Op> rows = jdbc.query(SELECT + " from platform.sync_rejected_op q where q.rejected_id = ?::uuid", (rs, i) -> map(rs), id);
        if (rows.isEmpty()) throw new SyncReviewException(Kind.NOT_FOUND, "operation not found");
        return rows.get(0);
    }

    private static Op map(java.sql.ResultSet rs) throws java.sql.SQLException {
        long rv = rs.getLong("retry_version");
        return new Op(rs.getString("rejected_id"), rs.getString("op_id"), rs.getString("device_id"), rs.getString("facility_id"), rs.getString("entity"), rs.getString("record_id"),
                rs.getLong("base_version"), rs.getString("action"), rs.getString("payload"), rs.getString("reason"), rs.getString("status"), ts(rs.getObject("created_at")),
                rs.getString("handled_by"), ts(rs.getObject("handled_at")), rs.getString("handled_note"), rs.getString("retry_status"), rs.wasNull() ? null : rv, rs.getString("retry_detail"));
    }

    private static Instant ts(Object o) {
        if (o == null) return null;
        if (o instanceof Timestamp t) return t.toInstant();
        if (o instanceof java.time.OffsetDateTime t) return t.toInstant();
        return Instant.parse(o.toString());
    }
}
