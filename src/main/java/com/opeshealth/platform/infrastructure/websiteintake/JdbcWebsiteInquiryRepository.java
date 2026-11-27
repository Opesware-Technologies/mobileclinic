package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** platform.website_inquiry (V60723) under forced RLS; the public and mailer scopes are bound for one transaction only (SET LOCAL semantics). */
public class JdbcWebsiteInquiryRepository implements WebsiteInquiryRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, reference_code, kind, full_name, email, organization, facility_type, message, details::text as details, status, created_at, "
            + "handled_by, handled_at, notify_status, notify_attempts, version";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcWebsiteInquiryRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
    }

    private <T> T inScope(String scope, Supplier<T> work) {
        return tx.execute(s -> {
            jdbc.queryForObject("select set_config('app.website_intake', ?, true)", String.class, scope);
            return work.get();
        });
    }

    static String json(Map<String, Object> details) {
        ObjectNode o = JSON.createObjectNode();
        details.forEach((k, v) -> {
            if (v instanceof Integer i) o.put(k, i);
            else if (v instanceof Long l) o.put(k, l);
            else if (v instanceof Boolean b) o.put(k, b);
            else if (v != null) o.put(k, v.toString());
        });
        return o.toString();
    }

    static Map<String, Object> details(String raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (var e : JSON.readTree(raw).properties()) {
            JsonNode n = e.getValue();
            out.put(e.getKey(), n.isBoolean() ? (Object) n.booleanValue() : n.isIntegralNumber() ? (Object) n.longValue() : n.asString());
        }
        return out;
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp v = rs.getTimestamp(c); return v == null ? null : v.toInstant(); }

    private static Inquiry map(ResultSet rs) throws SQLException {
        return new Inquiry(rs.getString("id"), rs.getString("reference_code"), rs.getString("kind"), rs.getString("full_name"), rs.getString("email"),
                rs.getString("organization"), rs.getString("facility_type"), rs.getString("message"), details(rs.getString("details")), rs.getString("status"),
                ts(rs, "created_at"), rs.getString("handled_by"), ts(rs, "handled_at"), rs.getString("notify_status"), rs.getInt("notify_attempts"), rs.getLong("version"));
    }

    @Override
    public void insert(Inquiry i, String submitterHash) {
        inScope("public", () -> jdbc.update("insert into platform.website_inquiry (id, reference_code, kind, full_name, email, organization, facility_type, message, details, "
                        + "status, submitter_hash, created_at, notify_status, notify_attempts, version) values (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'NEW', ?, ?, 'PENDING', 0, 1)",
                i.id(), i.referenceCode(), i.kind(), i.fullName(), i.email(), i.organization(), i.facilityType(), i.message(), json(i.details()), submitterHash,
                Timestamp.from(i.createdAt())));
    }

    @Override
    public void recordNotification(String id, String notifyStatus, int attempts, Instant at) {
        inScope("mailer", () -> jdbc.update("update platform.website_inquiry set notify_status = ?, notify_attempts = ?, notified_at = ? where id = ?",
                notifyStatus, Math.min(attempts, 20), "SENT".equals(notifyStatus) ? Timestamp.from(at) : null, id));
    }

    @Override
    public void recordAcknowledgement(String id, String ackStatus, int attempts, Instant at) {
        inScope("mailer", () -> jdbc.update("update platform.website_inquiry set ack_status = ?, ack_attempts = ?, acked_at = ? where id = ?",
                ackStatus, Math.min(attempts, 20), "SENT".equals(ackStatus) ? Timestamp.from(at) : null, id));
    }

    @Override
    public void bindPlatformActor(String actorId) { jdbc.queryForObject("select set_config('app.platform_actor', ?, true)", String.class, actorId); }

    @Override
    public List<Inquiry> list(String status, String kind, int offset, int limit) {
        if (kind == null)
            return jdbc.query("select " + COLS + " from platform.website_inquiry where status = ? order by created_at desc, id desc limit ? offset ?", (rs, n) -> map(rs), status, limit, offset);
        return jdbc.query("select " + COLS + " from platform.website_inquiry where status = ? and kind = ? order by created_at desc, id desc limit ? offset ?",
                (rs, n) -> map(rs), status, kind, limit, offset);
    }

    @Override
    public Optional<Inquiry> lock(String id) {
        return jdbc.query("select " + COLS + " from platform.website_inquiry where id = ? for update", (rs, n) -> map(rs), id).stream().findFirst();
    }

    @Override
    public boolean markHandled(String id, String actorId, Instant at, long expectedVersion) {
        return jdbc.update("update platform.website_inquiry set status = 'HANDLED', handled_by = ?, handled_at = ?, version = version + 1 where id = ? and version = ?",
                actorId, Timestamp.from(at), id, expectedVersion) == 1;
    }
}
