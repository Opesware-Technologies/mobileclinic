package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Server side of the offline sync protocol (docs/SYNC_PROTOCOL.md). Idempotent per opId, versioned per record,
 * facility-ABAC enforced, and NEVER auto-merges medication entities (they go to the human review queue).
 */
public class SyncService {

    /** Never auto-merged: medication (D28) plus financial and stock-ledger entities (D124): a version mismatch goes to the human review queue. */
    /** W4 (D1109): highly sensitive entities are never part of the broad offline synchronisation (neither pushed nor pulled); they are online-only, with the sensitive-read audit. */
    public static final Set<String> OFFLINE_BLOCKED_ENTITIES = Set.of("hiv_program_record");
    public static final Set<String> DEFAULT_REVIEW_ENTITIES = Set.of("medication_order", "medication_administration", "invoice", "payment", "stock_receipt");

    public record Change(String opId, String entity, String recordId, String facilityId, long baseVersion,
                         String action, String payloadJson) {}

    public enum Status { APPLIED, DUPLICATE, CONFLICT, REVIEW_QUEUED, REJECTED }

    public record Result(String opId, Status status, Long version, String detail) {}

    public record PulledRecord(String entity, String recordId, String facilityId, long version, boolean deleted,
                               String payloadJson, long serverSeq) {}

    public record PullPage(List<PulledRecord> records, long nextCursor) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final Set<String> reviewEntities;
    private final int maxBatch;
    private final Map<String, EntitySyncHandler> handlers;
    private final OpesMetrics metrics;

    public SyncService(TenantScopedTransactions tx, JdbcTemplate jdbc, Set<String> reviewEntities, int maxBatch) {
        this(tx, jdbc, reviewEntities, maxBatch, List.of());
    }

    /** With per-entity handlers: changes for those entities are applied to the owning module's typed tables. */
    public SyncService(TenantScopedTransactions tx, JdbcTemplate jdbc, Set<String> reviewEntities, int maxBatch, List<EntitySyncHandler> handlers) {
        this(tx, jdbc, reviewEntities, maxBatch, handlers, OpesMetrics.NOOP);
    }

    /** With metrics (D270): request counters and a per-record outcome counter tagged by entity type and status only. */
    public SyncService(TenantScopedTransactions tx, JdbcTemplate jdbc, Set<String> reviewEntities, int maxBatch, List<EntitySyncHandler> handlers,
            OpesMetrics metrics) {
        this.metrics = metrics == null ? OpesMetrics.NOOP : metrics;
        this.handlers = handlers.stream().collect(Collectors.toMap(EntitySyncHandler::entity, h -> h));
        this.tx = tx;
        this.jdbc = jdbc;
        this.reviewEntities = reviewEntities;
        this.maxBatch = maxBatch;
    }

    public List<Result> push(TenantContext ctx, List<Change> changes) { return push(ctx, changes, null, true); }

    /** deviceId (optional, from X-Device-Id) is recorded with each operation; recordRejections=false is used by the manual recovery retry so a refused retry does not queue a new entry. */
    public List<Result> push(TenantContext ctx, List<Change> changes, String deviceId, boolean recordRejections) {
        metrics.syncRequest(OpesMetrics.SyncRequest.PUSH);
        if (changes.size() > maxBatch) {
            throw new IllegalArgumentException("batch exceeds " + maxBatch);
        }
        List<Result> results = tx.execute(ctx, () -> {
            List<Result> out = new ArrayList<>();
            for (Change c : changes) out.add(applyOne(ctx, c, deviceId, recordRejections));
            return out;
        });
        // counted after commit, so a rolled-back batch is not reported
        for (int i = 0; i < results.size(); i++) metrics.syncRecord(changes.get(i).entity(), results.get(i).status().name());
        return results;
    }

    private Result applyOne(TenantContext ctx, Change c, String deviceId, boolean recordRejections) {
        List<String> prior = jdbc.queryForList(
                "select result->>'status' from platform.sync_ops where op_id = ?", String.class, c.opId());
        if (!prior.isEmpty()) {
            return new Result(c.opId(), Status.DUPLICATE, null, "already processed: " + prior.get(0));
        }
        Result r = decide(ctx, c);
        jdbc.update("insert into platform.sync_ops (tenant_id, op_id, result, device_id, facility_id) values (?, ?, ?::jsonb, ?, ?)",
                ctx.tenantId(), c.opId(), "{\"status\":\"" + r.status() + "\"}", deviceId, c.facilityId());
        // online-only entities (D1109) are never kept for recovery: their payload must not be stored outside the online path
        if (recordRejections && r.status() == Status.REJECTED && !OFFLINE_BLOCKED_ENTITIES.contains(c.entity())) {
            // the payload is kept as received (sync_ops has none) so an admin can retry or discard it (sync recovery)
            jdbc.update("insert into platform.sync_rejected_op (rejected_id, tenant_id, op_id, device_id, facility_id, entity, record_id, base_version, action, payload, reason) "
                            + "values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?) on conflict (tenant_id, op_id) do nothing",
                    UUID.randomUUID(), ctx.tenantId(), c.opId(), deviceId, c.facilityId(), c.entity(), c.recordId(), c.baseVersion(),
                    c.action() == null ? "" : c.action().length() > 20 ? c.action().substring(0, 20) : c.action(), storablePayload(c.payloadJson()),
                    r.detail() == null ? "rejected" : r.detail().length() > 300 ? r.detail().substring(0, 300) : r.detail());
        }
        return r;
    }

    private Result decide(TenantContext ctx, Change c) {
        if (!ctx.canAccessFacility(c.facilityId())) {
            return new Result(c.opId(), Status.REJECTED, null, "facility not allowed");
        }
        if (OFFLINE_BLOCKED_ENTITIES.contains(c.entity())) {
            return new Result(c.opId(), Status.REJECTED, null, "this record type is online-only and is not synchronised offline");
        }
        if (!"UPSERT".equals(c.action()) && !"DELETE".equals(c.action())) {
            return new Result(c.opId(), Status.REJECTED, null, "unknown action");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select version, facility_id from platform.sync_records where entity = ? and record_id = ? for update",
                c.entity(), c.recordId());
        long current = rows.isEmpty() ? 0 : ((Number) rows.get(0).get("version")).longValue();
        if (!rows.isEmpty()) {
            String existingFacility = (String) rows.get(0).get("facility_id");
            if (!ctx.canAccessFacility(existingFacility)) {
                return new Result(c.opId(), Status.REJECTED, null, "facility not allowed");
            }
        }
        if (c.baseVersion() != current) {
            if (reviewEntities.contains(c.entity())) {
                UUID id = UUID.randomUUID();
                jdbc.update("insert into platform.sync_review_queue (review_id, tenant_id, facility_id, entity, record_id, "
                                + "client_version, server_version, payload, reason) values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                        id, ctx.tenantId(), c.facilityId(), c.entity(), c.recordId(), c.baseVersion(), current,
                        c.payloadJson(), "version mismatch on never-auto-merge entity");
                return new Result(c.opId(), Status.REVIEW_QUEUED, current, id.toString());
            }
            return new Result(c.opId(), Status.CONFLICT, current, "server version " + current);
        }
        EntitySyncHandler handler = handlers.get(c.entity());
        if (handler != null) {
            try {
                handler.apply(ctx, c);
            } catch (SyncRejectedException e) {
                return new Result(c.opId(), Status.REJECTED, null, e.getMessage());
            }
        }
        long next = current + 1;
        boolean deleted = "DELETE".equals(c.action());
        if (rows.isEmpty()) {
            jdbc.update("insert into platform.sync_records (tenant_id, facility_id, entity, record_id, version, payload, deleted) "
                            + "values (?, ?, ?, ?, ?, ?::jsonb, ?)",
                    ctx.tenantId(), c.facilityId(), c.entity(), c.recordId(), next, c.payloadJson(), deleted);
        } else {
            jdbc.update("update platform.sync_records set version = ?, payload = ?::jsonb, deleted = ?, updated_at = now(), "
                            + "server_seq = DEFAULT where entity = ? and record_id = ?",
                    next, c.payloadJson(), deleted, c.entity(), c.recordId());
        }
        return new Result(c.opId(), Status.APPLIED, next, null);
    }

    public PullPage pull(TenantContext ctx, long cursor, int limit) {
        metrics.syncRequest(OpesMetrics.SyncRequest.PULL);
        int n = Math.max(1, Math.min(limit, 500));
        return tx.execute(ctx, () -> {
            boolean all = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES);
            List<PulledRecord> recs = new ArrayList<>();
            jdbc.query("select entity, record_id, facility_id, version, deleted, payload::text as payload, server_seq "
                            + "from platform.sync_records where server_seq > ? order by server_seq limit ?",
                    rs -> {
                        String fac = rs.getString("facility_id");
                        if (OFFLINE_BLOCKED_ENTITIES.contains(rs.getString("entity"))) return;
                        if (all || fac == null || ctx.allowedFacilityIds().contains(fac)) {
                            recs.add(new PulledRecord(rs.getString("entity"), rs.getString("record_id"), fac,
                                    rs.getLong("version"), rs.getBoolean("deleted"), rs.getString("payload"),
                                    rs.getLong("server_seq")));
                        }
                    }, cursor, n);
            return new PullPage(recs, recs.isEmpty() ? cursor : recs.get(recs.size() - 1).serverSeq());
        });
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** The payload as received, as valid JSON: a malformed body (itself a rejection reason) is kept as a JSON string so recording it can never fail the push. */
    static String storablePayload(String raw) {
        if (raw == null) return "{}";
        if (raw.isBlank()) return JSON.writeValueAsString(raw);
        try { JSON.readTree(raw); return raw; } catch (RuntimeException e) { return JSON.writeValueAsString(raw); }
    }
}
