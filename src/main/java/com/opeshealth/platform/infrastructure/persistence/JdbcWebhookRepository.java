package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.WebhookException;
import com.opeshealth.platform.application.WebhookPorts.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter; every call must run inside a tenant-bound transaction (RLS), and every statement also filters on tenant_id. */
public class JdbcWebhookRepository implements WebhookRepository {
    private static final String SUB_COLS = "id::text, url, event_types, description, status, secret_fingerprint, version, created_by, created_at, updated_at, secret_ciphertext";
    private static final String DEL_COLS = "id::text, subscription_id::text, event_id, event_type, status, attempt_count, cycle_attempts, next_attempt_at, last_status_code, last_error, created_at, updated_at";
    private final JdbcTemplate jdbc;

    public JdbcWebhookRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static StoredSubscription sub(ResultSet rs) throws SQLException {
        String[] types = (String[]) rs.getArray(3).getArray();
        return new StoredSubscription(new Subscription(rs.getString(1), rs.getString(2), List.of(types), rs.getString(4), SubscriptionStatus.fromDb(rs.getString(5)),
                rs.getString(6), rs.getLong(7), rs.getString(8), inst(rs.getTimestamp(9)), inst(rs.getTimestamp(10))), rs.getString(11));
    }

    private static Delivery del(ResultSet rs) throws SQLException {
        int code = rs.getInt(9);
        Integer status = rs.wasNull() ? null : code;
        return new Delivery(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), DeliveryStatus.fromDb(rs.getString(5)), rs.getInt(6), rs.getInt(7),
                inst(rs.getTimestamp(8)), status, rs.getString(10), inst(rs.getTimestamp(11)), inst(rs.getTimestamp(12)));
    }

    private static EventEnvelope env(ResultSet rs) throws SQLException {
        return new EventEnvelope(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), inst(rs.getTimestamp(7)));
    }

    private static final String ENV_COLS = "event_id::text, facility_id, aggregate_type, aggregate_id, event_type, schema_version, occurred_at";

    @Override
    public void insertSubscription(String tenantId, Subscription s, String secretCiphertext) {
        jdbc.update("insert into platform.webhook_subscriptions (tenant_id, id, url, event_types, description, status, secret_ciphertext, secret_fingerprint, version, created_by, created_at, updated_at) "
                + "values (?, ?::uuid, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)", ps -> {
            ps.setString(1, tenantId);
            ps.setString(2, s.id());
            ps.setString(3, s.url());
            ps.setArray(4, ps.getConnection().createArrayOf("text", s.eventTypes().toArray()));
            ps.setString(5, s.description());
            ps.setString(6, s.status().db());
            ps.setString(7, secretCiphertext);
            ps.setString(8, s.secretFingerprint());
            ps.setString(9, s.createdBy());
            ps.setTimestamp(10, ts(s.createdAt()));
            ps.setTimestamp(11, ts(s.updatedAt()));
        });
    }

    @Override
    public Optional<StoredSubscription> findSubscription(String tenantId, String id) {
        UUID u = uuid(id);
        if (u == null) return Optional.empty();
        return jdbc.query("select " + SUB_COLS + " from platform.webhook_subscriptions where tenant_id = ? and id = ?::uuid", (rs, i) -> sub(rs), tenantId, id).stream().findFirst();
    }

    private static UUID uuid(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException | NullPointerException e) { return null; }
    }

    @Override
    public Page<Subscription> listSubscriptions(String tenantId, String afterId, int limit) {
        String after = afterId == null || afterId.isBlank() ? "" : afterId;
        if (!after.isEmpty() && uuid(after) == null) throw new WebhookException(WebhookException.Kind.INVALID, "invalid cursor");
        List<Subscription> rows = new ArrayList<>(jdbc.query("select " + SUB_COLS + " from platform.webhook_subscriptions where tenant_id = ? and id::text > ? order by id::text limit ?",
                (rs, i) -> sub(rs).subscription(), tenantId, after, limit + 1));
        String next = null;
        if (rows.size() > limit) { rows = rows.subList(0, limit); next = rows.get(limit - 1).id(); }
        return new Page<>(rows, next);
    }

    @Override
    public List<StoredSubscription> activeSubscriptions(String tenantId) {
        return jdbc.query("select " + SUB_COLS + " from platform.webhook_subscriptions where tenant_id = ? and status = 'active'", (rs, i) -> sub(rs), tenantId);
    }

    @Override
    public boolean updateSubscription(String tenantId, String id, String url, List<String> eventTypes, String description, SubscriptionStatus status, Instant now) {
        if (uuid(id) == null) return false;
        return jdbc.update("update platform.webhook_subscriptions set url = ?, event_types = ?, description = ?, status = ?, version = version + 1, updated_at = ? where tenant_id = ? and id = ?::uuid", ps -> {
            ps.setString(1, url);
            ps.setArray(2, ps.getConnection().createArrayOf("text", eventTypes.toArray()));
            ps.setString(3, description);
            ps.setString(4, status.db());
            ps.setTimestamp(5, ts(now));
            ps.setString(6, tenantId);
            ps.setString(7, id);
        }) == 1;
    }

    @Override
    public boolean replaceSecret(String tenantId, String id, String ciphertext, String fingerprint, Instant now) {
        if (uuid(id) == null) return false;
        return jdbc.update("update platform.webhook_subscriptions set secret_ciphertext = ?, secret_fingerprint = ?, version = version + 1, updated_at = ? where tenant_id = ? and id = ?::uuid",
                ciphertext, fingerprint, ts(now), tenantId, id) == 1;
    }

    @Override
    public void ensureCursor(String tenantId, Instant startAt) {
        jdbc.update("insert into platform.webhook_cursors (tenant_id, last_occurred_at, last_event_id) values (?, ?, '') on conflict (tenant_id) do nothing", tenantId, ts(startAt));
    }

    @Override
    public Optional<Cursor> cursor(String tenantId) {
        return jdbc.query("select last_occurred_at, last_event_id from platform.webhook_cursors where tenant_id = ?", (rs, i) -> new Cursor(inst(rs.getTimestamp(1)), rs.getString(2)), tenantId).stream().findFirst();
    }

    @Override
    public void setCursor(String tenantId, Cursor c) {
        jdbc.update("update platform.webhook_cursors set last_occurred_at = ?, last_event_id = ?, updated_at = now() where tenant_id = ?", ts(c.occurredAt()), c.eventId(), tenantId);
    }

    @Override
    public List<EventEnvelope> eventsAfter(String tenantId, Cursor after, Instant notAfter, int limit) {
        return jdbc.query("select " + ENV_COLS + " from platform.outbox_events where tenant_id = ? and (occurred_at, event_id::text) > (?, ?) and occurred_at <= ? order by occurred_at, event_id limit ?",
                (rs, i) -> env(rs), tenantId, ts(after.occurredAt()), after.eventId(), ts(notAfter), limit);
    }

    @Override
    public Optional<EventEnvelope> event(String tenantId, String eventId) {
        if (uuid(eventId) == null) return Optional.empty();
        return jdbc.query("select " + ENV_COLS + " from platform.outbox_events where tenant_id = ? and event_id = ?::uuid", (rs, i) -> env(rs), tenantId, eventId).stream().findFirst();
    }

    @Override
    public boolean insertDelivery(String tenantId, String id, String subscriptionId, EventEnvelope e, Instant now) {
        return jdbc.update("insert into platform.webhook_deliveries (tenant_id, id, subscription_id, event_id, event_type, status, next_attempt_at, created_at, updated_at) "
                + "values (?, ?::uuid, ?::uuid, ?, ?, 'pending', ?, ?, ?) on conflict (tenant_id, subscription_id, event_id) do nothing", tenantId, id, subscriptionId, e.eventId(), e.eventType(), ts(now), ts(now), ts(now)) == 1;
    }

    @Override
    public List<Due> claimDue(String tenantId, Instant now, int limit, Instant leaseUntil) {
        List<Delivery> ds = jdbc.query("select d." + DEL_COLS.replace(", ", ", d.") + " from platform.webhook_deliveries d join platform.webhook_subscriptions s on s.tenant_id = d.tenant_id and s.id = d.subscription_id "
                + "where d.tenant_id = ? and d.status in ('pending', 'retrying') and d.next_attempt_at <= ? and s.status = 'active' order by d.next_attempt_at, d.id limit ? for update of d skip locked",
                (rs, i) -> del(rs), tenantId, ts(now), limit);
        List<Due> out = new ArrayList<>();
        for (Delivery d : ds) {
            jdbc.update("update platform.webhook_deliveries set next_attempt_at = ? where tenant_id = ? and id = ?::uuid", ts(leaseUntil), tenantId, d.id());
            out.add(new Due(d, findSubscription(tenantId, d.subscriptionId()).orElseThrow()));
        }
        return out;
    }

    @Override
    public void recordAttempt(String tenantId, String deliveryId, int attemptNo, Instant at, String outcome, Integer statusCode, String error, Integer durationMs) {
        jdbc.update("insert into platform.webhook_delivery_attempts (tenant_id, id, delivery_id, attempt_no, attempted_at, outcome, status_code, error, duration_ms) values (?, ?::uuid, ?::uuid, ?, ?, ?, ?, ?, ?)",
                tenantId, UUID.randomUUID().toString(), deliveryId, attemptNo, ts(at), outcome, statusCode, error, durationMs);
    }

    @Override
    public void updateDelivery(String tenantId, String deliveryId, DeliveryStatus status, int attemptCount, int cycleAttempts, Instant nextAttemptAt, Integer lastStatusCode, String lastError, Instant now) {
        jdbc.update("update platform.webhook_deliveries set status = ?, attempt_count = ?, cycle_attempts = ?, next_attempt_at = ?, last_status_code = ?, last_error = ?, updated_at = ? where tenant_id = ? and id = ?::uuid",
                status.db(), attemptCount, cycleAttempts, ts(nextAttemptAt), lastStatusCode, lastError, ts(now), tenantId, deliveryId);
    }

    @Override
    public Page<Delivery> listDeliveries(String tenantId, String subscriptionId, DeliveryStatus status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + DEL_COLS + " from platform.webhook_deliveries where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (subscriptionId != null) {
            if (uuid(subscriptionId) == null) throw new WebhookException(WebhookException.Kind.INVALID, "invalid subscriptionId");
            sql.append(" and subscription_id = ?::uuid");
            args.add(subscriptionId);
        }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (cursor != null && !cursor.isBlank()) {
            int us = cursor.indexOf('_');
            try {
                long micros = Long.parseLong(cursor.substring(0, us));
                String id = cursor.substring(us + 1);
                if (uuid(id) == null) throw new NumberFormatException();
                sql.append(" and (created_at, id) < (?, ?::uuid)");
                args.add(Timestamp.from(Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L), Math.floorMod(micros, 1_000_000L) * 1000L)));
                args.add(id);
            } catch (RuntimeException e) {
                throw new WebhookException(WebhookException.Kind.INVALID, "invalid cursor");
            }
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Delivery> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> del(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            Delivery last = rows.get(limit - 1);
            Instant c = last.createdAt();
            next = (c.getEpochSecond() * 1_000_000L + c.getNano() / 1000) + "_" + last.id();
        }
        return new Page<>(rows, next);
    }

    @Override
    public Optional<Delivery> findDelivery(String tenantId, String id) {
        if (uuid(id) == null) return Optional.empty();
        return jdbc.query("select " + DEL_COLS + " from platform.webhook_deliveries where tenant_id = ? and id = ?::uuid", (rs, i) -> del(rs), tenantId, id).stream().findFirst();
    }

    @Override
    public List<Attempt> attempts(String tenantId, String deliveryId) {
        return jdbc.query("select id::text, delivery_id::text, attempt_no, attempted_at, outcome, status_code, error, duration_ms from platform.webhook_delivery_attempts where tenant_id = ? and delivery_id = ?::uuid order by attempt_no",
                (rs, i) -> {
                    int sc = rs.getInt(6);
                    Integer status = rs.wasNull() ? null : sc;
                    int ms = rs.getInt(8);
                    Integer dur = rs.wasNull() ? null : ms;
                    return new Attempt(rs.getString(1), rs.getString(2), rs.getInt(3), inst(rs.getTimestamp(4)), rs.getString(5), status, rs.getString(7), dur);
                }, tenantId, deliveryId);
    }

    @Override
    public boolean requeue(String tenantId, String deliveryId, Instant now) {
        return jdbc.update("update platform.webhook_deliveries set status = 'pending', cycle_attempts = 0, next_attempt_at = ?, updated_at = ? where tenant_id = ? and id = ?::uuid and status in ('dead', 'delivered')",
                ts(now), ts(now), tenantId, deliveryId) == 1;
    }
}
