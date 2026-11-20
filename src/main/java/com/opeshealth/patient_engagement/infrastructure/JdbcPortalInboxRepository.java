package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.PortalInboxService.Message;
import com.opeshealth.patient_engagement.application.PortalInboxService.Notification;
import com.opeshealth.patient_engagement.application.PortalInboxService.Page;
import com.opeshealth.patient_engagement.application.PortalInboxService.Repository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcPortalInboxRepository implements Repository {
    private static final String M = "id, facility_id, patient_id, direction, subject, body, in_reply_to, sent_at, read_at";
    private static final RowMapper<Message> MAP = (rs, i) -> new Message(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("direction"), rs.getString("subject"), rs.getString("body"),
            rs.getString("in_reply_to"), inst(rs, "sent_at"), inst(rs, "read_at"));
    private final JdbcTemplate jdbc;

    public JdbcPortalInboxRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<Notification> notifications(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, type, channel, message, status, created_at from patient_engagement.sms_log where tenant_id = ? and patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Notification> rows = jdbc.query(sql.toString(), (rs, i) -> new Notification(rs.getString("id"), rs.getString("type"), rs.getString("channel"), rs.getString("message"), rs.getString("status"),
                inst(rs, "created_at")), args.toArray());
        return page(rows, limit, n -> cursor(n.createdAt(), n.id()));
    }

    @Override
    public Page<Message> messages(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + M + " from patient_engagement.portal_message where tenant_id = ? and patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        return messagePage(sql, args, cursor, limit);
    }

    @Override
    public Page<Message> clinicInbox(String t, java.util.Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + M + " from patient_engagement.portal_message where tenant_id = ? and direction = 'patient_to_clinic'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(com.opeshealth.platform.domain.TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and 1 = 0");
            else { sql.append(" and facility_id in (").append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append(")"); args.addAll(scope); }
        }
        return messagePage(sql, args, cursor, limit);
    }

    private Page<Message> messagePage(StringBuilder sql, List<Object> args, String cursor, int limit) {
        keyset(sql, args, cursor, "sent_at");
        sql.append(" order by sent_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), MAP, args.toArray()), limit, m -> cursor(m.sentAt(), m.id()));
    }

    @Override
    public Optional<Message> find(String t, String id) {
        return jdbc.query("select " + M + " from patient_engagement.portal_message where tenant_id = ? and id = ?", MAP, t, id).stream().findFirst();
    }

    @Override
    public void insert(String t, Message m, String senderActor) {
        jdbc.update("insert into patient_engagement.portal_message (tenant_id, id, facility_id, patient_id, direction, subject, body, in_reply_to, sender_actor, sent_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, m.id(), m.facilityId(), m.patientId(), m.direction(), m.subject(), m.body(), m.inReplyTo(), senderActor, Timestamp.from(m.sentAt()));
    }

    @Override
    public void markRead(String t, String id, Instant at) {
        jdbc.update("update patient_engagement.portal_message set read_at = ? where tenant_id = ? and id = ? and read_at is null", Timestamp.from(at), t, id);
    }

    private static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp ts = rs.getTimestamp(c); return ts == null ? null : ts.toInstant(); }

    private static void keyset(StringBuilder sql, List<Object> args, String cursor, String atCol) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            Instant at = Instant.parse(c[0]);
            sql.append(" and (").append(atCol).append(", id) < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new EngagementException(EngagementException.Kind.INVALID, "invalid cursor");
        }
    }

    private static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
