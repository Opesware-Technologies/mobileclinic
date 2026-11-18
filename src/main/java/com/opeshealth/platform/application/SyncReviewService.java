package com.opeshealth.platform.application;

import com.opeshealth.platform.application.SyncReviewException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Human review queue of the offline sync protocol (D260). {@link SyncService} parks a change here instead of merging it when the entity is on the review list
 * (medication, invoice, payment, stock receipt) and its base version is stale. An admin lists the queue (facility-scoped), reads an item and resolves it ONCE:
 * <ul>
 *   <li>{@code accept_server}: the server version stays, the client change is discarded (nothing is written to business tables);</li>
 *   <li>{@code reject}: the client change is refused as invalid (nothing is written); recorded separately from accept_server for the record;</li>
 *   <li>{@code reapply_client}: the parked change is pushed again through {@link SyncService} against the CURRENT server version, so the owning module's
 *       handler validates it exactly like a fresh change (role, facility, module flag, business rules); if the handler refuses, nothing is written and the
 *       item is still resolved with that outcome. Nothing is ever merged field by field.</li>
 * </ul>
 * Every resolution is an append-only row ({@code platform.sync_review_resolution}: decision, verified actor, note, outcome, time) which is the audit record
 * of the step: the governance chain vocabulary is pinned to the TypeScript AuditAction list, which has no review action (D260, LAUNCH_BLOCKERS M5).
 * Resolving an already-resolved item with the same decision returns the existing resolution (idempotent); a different decision is a conflict.
 */
public class SyncReviewService {
    public static final Set<String> ROLES = Set.of("admin");

    public enum Decision { ACCEPT_SERVER, REAPPLY_CLIENT, REJECT;
        public String db() { return name().toLowerCase(); }
        public static Decision fromDb(String s) {
            try { return valueOf(s.trim().toUpperCase()); } catch (RuntimeException e) { throw new SyncReviewException(Kind.INVALID, "decision must be accept_server, reapply_client or reject"); }
        }
    }

    public record Item(String reviewId, String facilityId, String entity, String recordId, long clientVersion, long serverVersion, String payloadJson, String reason,
                       String status, Instant createdAt, Resolution resolution) {}

    public record Resolution(String decision, String resolvedBy, String note, String resultStatus, Long resultVersion, String resultDetail, Instant resolvedAt) {}

    public record Health(long pending, long resolved, Instant oldestPendingAt, long resolvedLast24h, long rejectedLast24h) {}

    public record Page(List<Item> items, String nextCursor) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final SyncService sync;

    public SyncReviewService(TenantScopedTransactions tx, JdbcTemplate jdbc, SyncService sync) {
        this.tx = tx; this.jdbc = jdbc; this.sync = sync;
    }

    private static void requireAdmin(TenantContext ctx) {
        if (ROLES.stream().noneMatch(ctx::hasRole)) throw new SyncReviewException(Kind.FORBIDDEN, "role not permitted");
    }

    private static boolean visible(TenantContext ctx, String facilityId) { return facilityId == null || ctx.canAccessFacility(facilityId); }

    /** Oldest first (the order the work arrived); cursor = last review id of the previous page. Items of facilities the caller may not access are not returned. */
    public Page list(TenantContext ctx, String status, String entity, String cursor, int limit) {
        requireAdmin(ctx);
        int n = Math.max(1, Math.min(limit, 200));
        if (status != null && !Set.of("pending", "resolved").contains(status)) throw new SyncReviewException(Kind.INVALID, "status must be pending or resolved");
        return tx.execute(ctx, () -> {
            StringBuilder sql = new StringBuilder("select review_id::text as review_id from platform.sync_review_queue q where true");
            List<Object> args = new ArrayList<>();
            if (status != null) { sql.append(" and q.status = ?"); args.add(status); }
            if (entity != null) { sql.append(" and q.entity = ?"); args.add(entity); }
            if (cursor != null) {
                sql.append(" and (q.created_at, q.review_id) > (select created_at, review_id from platform.sync_review_queue where review_id = ?::uuid)");
                args.add(validId(cursor));
            }
            sql.append(" order by q.created_at, q.review_id");
            List<Item> out = new ArrayList<>();
            String last = null;
            // over-fetch in pages so facility filtering cannot starve a page
            for (String id : jdbc.queryForList(sql + " limit " + (n * 5 + 1), String.class, args.toArray())) {
                last = id;
                Item it = load(id);
                if (visible(ctx, it.facilityId())) out.add(it);
                if (out.size() == n) break;
            }
            String next = out.size() == n ? out.get(n - 1).reviewId() : null;
            return new Page(out, next);
        });
    }

    /** Facility-scoped counts for the sync health screen; only items the caller may see are counted. */
    public Health health(TenantContext ctx) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> {
            long pending = 0, resolved = 0, res24 = 0, rej24 = 0; Instant oldest = null;
            Instant since = Instant.now().minusSeconds(86400);
            for (String id : jdbc.queryForList("select review_id::text from platform.sync_review_queue order by created_at, review_id", String.class)) {
                Item it = load(id);
                if (!visible(ctx, it.facilityId())) continue;
                if (it.resolution() == null) { pending++; if (oldest == null) oldest = it.createdAt(); }
                else { resolved++;
                    if (it.resolution().resolvedAt() != null && it.resolution().resolvedAt().isAfter(since)) { res24++; if ("rejected".equals(it.resolution().resultStatus())) rej24++; } }
            }
            return new Health(pending, resolved, oldest, res24, rej24);
        });
    }

    /** Version tag of an item for If-Match: changes when the item is resolved. */
    public static String etag(Item it) { return "\"" + it.reviewId() + "-" + it.status() + "\""; }

    public Item get(TenantContext ctx, String reviewId) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> visibleOrThrow(ctx, load(validId(reviewId))));
    }

    public Item resolve(TenantContext ctx, String reviewId, Decision decision, String note) {
        requireAdmin(ctx);
        if (decision == null) throw new SyncReviewException(Kind.INVALID, "decision is required");
        if (note != null && note.length() > 500) throw new SyncReviewException(Kind.INVALID, "note is limited to 500 characters");
        String id = validId(reviewId);
        // reapply runs the normal sync push (its own tenant transaction); the queue row is locked and re-checked inside each step
        Item before = tx.execute(ctx, () -> visibleOrThrow(ctx, load(id)));
        if (before.resolution() != null) {
            if (before.resolution().decision().equals(decision.db())) return before;   // idempotent repeat
            throw new SyncReviewException(Kind.CONFLICT, "already resolved as " + before.resolution().decision());
        }
        String resultStatus; Long resultVersion = null; String detail = null;
        switch (decision) {
            case ACCEPT_SERVER -> resultStatus = "kept_server";
            case REJECT -> resultStatus = "rejected";
            default -> {
                long current = tx.execute(ctx, () -> {
                    List<Long> v = jdbc.queryForList("select version from platform.sync_records where entity = ? and record_id = ?", Long.class, before.entity(), before.recordId());
                    return v.isEmpty() ? 0L : v.get(0);
                });
                SyncService.Result r = sync.push(ctx, List.of(new SyncService.Change("review:" + id, before.entity(), before.recordId(), before.facilityId(), current,
                        "UPSERT", before.payloadJson()))).get(0);
                resultStatus = r.status() == SyncService.Status.APPLIED || (r.status() == SyncService.Status.DUPLICATE) ? "applied" : "rejected";
                resultVersion = r.version();
                detail = r.status() + (r.detail() == null ? "" : ": " + r.detail());
                if (detail.length() > 300) detail = detail.substring(0, 300);
            }
        }
        final String rs = resultStatus; final Long rv = resultVersion; final String rd = detail;
        return tx.execute(ctx, () -> {
            String status = jdbc.queryForObject("select status from platform.sync_review_queue where review_id = ?::uuid for update", String.class, id);
            if (!"pending".equals(status)) throw new SyncReviewException(Kind.CONFLICT, "resolved concurrently");
            jdbc.update("insert into platform.sync_review_resolution (tenant_id, review_id, decision, resolved_by, note, result_status, result_version, result_detail) "
                    + "values (?, ?::uuid, ?, ?, ?, ?, ?, ?)", ctx.tenantId(), id, decision.db(), ctx.actorId(), note == null || note.isBlank() ? null : note.trim(), rs, rv, rd);
            jdbc.update("update platform.sync_review_queue set status = 'resolved' where review_id = ?::uuid", id);
            return load(id);
        });
    }

    private Item visibleOrThrow(TenantContext ctx, Item it) {
        if (!visible(ctx, it.facilityId())) throw new SyncReviewException(Kind.NOT_FOUND, "review item not found");
        return it;
    }

    private static String validId(String id) {
        try {
            return UUID.fromString(id).toString();
        } catch (RuntimeException e) {
            throw new SyncReviewException(Kind.NOT_FOUND, "review item not found");
        }
    }

    private Item load(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select q.review_id::text as review_id, q.facility_id, q.entity, q.record_id, q.client_version, q.server_version, "
                + "q.payload::text as payload, q.reason, q.status, q.created_at, r.decision, r.resolved_by, r.note, r.result_status, r.result_version, r.result_detail, r.resolved_at "
                + "from platform.sync_review_queue q left join platform.sync_review_resolution r on r.review_id = q.review_id and r.tenant_id = q.tenant_id where q.review_id = ?::uuid", id);
        if (rows.isEmpty()) throw new SyncReviewException(Kind.NOT_FOUND, "review item not found");
        Map<String, Object> m = rows.get(0);
        Resolution res = m.get("decision") == null ? null : new Resolution((String) m.get("decision"), (String) m.get("resolved_by"), (String) m.get("note"), (String) m.get("result_status"),
                m.get("result_version") == null ? null : ((Number) m.get("result_version")).longValue(), (String) m.get("result_detail"), ts(m.get("resolved_at")));
        return new Item((String) m.get("review_id"), (String) m.get("facility_id"), (String) m.get("entity"), (String) m.get("record_id"), ((Number) m.get("client_version")).longValue(),
                ((Number) m.get("server_version")).longValue(), (String) m.get("payload"), (String) m.get("reason"), (String) m.get("status"), ts(m.get("created_at")), res);
    }

    private static Instant ts(Object o) {
        if (o == null) return null;
        if (o instanceof java.sql.Timestamp t) return t.toInstant();
        if (o instanceof java.time.OffsetDateTime t) return t.toInstant();
        return Instant.parse(o.toString());
    }
}
