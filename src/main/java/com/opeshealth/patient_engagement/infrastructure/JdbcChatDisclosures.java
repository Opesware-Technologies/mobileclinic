package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.messaging.ChatDisclosures;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** RLS-bound adapter over patient_engagement.chat_disclosure (INSERT, lifecycle UPDATE columns, resolution through the dedicated function). */
public class JdbcChatDisclosures implements ChatDisclosures {
    private static final String COLS = "id, facility_id, conversation_id, message_id, discloser_actor, discloser_role, recipient_actor, recipient_role, patient_id, item_type, item_id, "
            + "purpose_code, purpose_text, shared_at, delivered_at, first_viewed_at, acknowledged_at, resolution_status, resolved_at, resolved_by, resolution_note";
    private final JdbcTemplate jdbc;

    public JdbcChatDisclosures(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Disclosure map(ResultSet rs, int i) throws SQLException {
        return new Disclosure(rs.getString("id"), rs.getString("facility_id"), rs.getString("conversation_id"), rs.getString("message_id"), rs.getString("discloser_actor"),
                rs.getString("discloser_role"), rs.getString("recipient_actor"), rs.getString("recipient_role"), rs.getString("patient_id"), rs.getString("item_type"), rs.getString("item_id"),
                rs.getString("purpose_code"), rs.getString("purpose_text"), ts(rs, "shared_at"), ts(rs, "delivered_at"), ts(rs, "first_viewed_at"), ts(rs, "acknowledged_at"),
                rs.getString("resolution_status"), ts(rs, "resolved_at"), rs.getString("resolved_by"), rs.getString("resolution_note"));
    }

    @Override
    public void insert(String t, Disclosure d) {
        jdbc.update("insert into patient_engagement.chat_disclosure (tenant_id, " + COLS + ") values (?,?::uuid,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict do nothing",
                t, d.id(), d.facilityId(), d.conversationId(), d.messageId(), d.discloserActor(), d.discloserRole(), d.recipientActor(), d.recipientRole(), d.patientId(), d.itemType(),
                d.itemId(), d.purposeCode(), d.purposeText(), ts(d.sharedAt()), ts(d.deliveredAt()), ts(d.firstViewedAt()), ts(d.acknowledgedAt()), d.resolutionStatus(),
                ts(d.resolvedAt()), d.resolvedBy(), d.resolutionNote());
    }

    @Override
    public List<Disclosure> forMessage(String t, String messageId) {
        return jdbc.query("select " + COLS + " from patient_engagement.chat_disclosure where tenant_id = ? and message_id = ? order by recipient_actor, item_type, item_id", JdbcChatDisclosures::map, t, messageId);
    }

    @Override
    public int markDelivered(String t, List<String> messageIds, String recipient, Instant at) {
        if (messageIds.isEmpty()) return 0;
        List<Object> args = new ArrayList<>(List.of(ts(at), t, recipient));
        args.addAll(messageIds);
        return jdbc.update("update patient_engagement.chat_disclosure set delivered_at = ? where tenant_id = ? and recipient_actor = ? and delivered_at is null and message_id in ("
                + String.join(",", Collections.nCopies(messageIds.size(), "?")) + ")", args.toArray());
    }

    @Override
    public int markViewed(String t, String conversationId, String messageId, String recipient, Instant at) {
        // viewing implies delivery
        String where = " where tenant_id = ? and recipient_actor = ? and " + (messageId != null ? "message_id = ?" : "conversation_id = ?");
        String key = messageId != null ? messageId : conversationId;
        jdbc.update("update patient_engagement.chat_disclosure set delivered_at = ?" + where + " and delivered_at is null", ts(at), t, recipient, key);
        return jdbc.update("update patient_engagement.chat_disclosure set first_viewed_at = ?" + where + " and first_viewed_at is null", ts(at), t, recipient, key);
    }

    @Override
    public int markAcknowledged(String t, String messageId, String recipient, Instant at) {
        markViewed(t, null, messageId, recipient, at);
        return jdbc.update("update patient_engagement.chat_disclosure set acknowledged_at = ? where tenant_id = ? and message_id = ? and recipient_actor = ? and acknowledged_at is null",
                ts(at), t, messageId, recipient);
    }

    @Override
    public int resolve(String t, String messageId, String recipient, String status, String by, String note, Instant at) {
        Integer n = jdbc.queryForObject("select patient_engagement.chat_disclosure_resolve(?, ?, ?, ?, ?, ?, ?)", Integer.class, t, messageId, recipient, status, by, note, ts(at));
        return n == null ? 0 : n;
    }

    @Override
    public Page page(String t, Filter f, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from patient_engagement.chat_disclosure where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.from() != null) { sql.append(" and shared_at >= ?"); args.add(ts(f.from())); }
        if (f.to() != null) { sql.append(" and shared_at < ?"); args.add(ts(f.to())); }
        if (f.discloserActor() != null) { sql.append(" and discloser_actor = ?"); args.add(f.discloserActor()); }
        if (f.recipientActor() != null) { sql.append(" and recipient_actor = ?"); args.add(f.recipientActor()); }
        if (f.practitioner() != null) { sql.append(" and (discloser_actor = ? or recipient_actor = ?)"); args.add(f.practitioner()); args.add(f.practitioner()); }
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.purposeCode() != null) { sql.append(" and purpose_code = ?"); args.add(f.purposeCode()); }
        if (f.status() != null) { sql.append(" and resolution_status = ?"); args.add(f.status()); }
        if (f.facilityScope() != null) {
            if (f.facilityScope().isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(f.facilityScope().size(), "?"))).append(")"); args.addAll(f.facilityScope()); }
        }
        if (cursor != null && !cursor.isBlank()) {
            int bar = cursor.indexOf('|');
            if (bar < 0) throw new IllegalArgumentException("invalid cursor");
            Instant at;
            try { at = Instant.parse(cursor.substring(0, bar)); UUID.fromString(cursor.substring(bar + 1)); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and (shared_at, id) < (?, ?::uuid)"); args.add(ts(at)); args.add(cursor.substring(bar + 1));
        }
        sql.append(" order by shared_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Disclosure> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcChatDisclosures::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); Disclosure last = rows.get(limit - 1); next = last.sharedAt() + "|" + last.id(); }
        return new Page(rows, next);
    }

    @Override
    public List<Purpose> purposes(String t) {
        return jdbc.query("select code, label, requires_text, active, position from patient_engagement.cm_disclosure_purpose where tenant_id = ? order by position, code",
                (rs, i) -> new Purpose(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4), rs.getInt(5)), t);
    }

    @Override
    public int purposesVersion(String t) {
        return jdbc.query("select version from patient_engagement.cm_disclosure_purpose_set where tenant_id = ?", (rs, i) -> rs.getInt(1), t).stream().findFirst().orElse(0);
    }

    @Override
    public void replacePurposes(String t, List<Purpose> purposes, int newVersion, String by, Instant at) {
        jdbc.update("delete from patient_engagement.cm_disclosure_purpose where tenant_id = ?", t);
        for (Purpose p : purposes)
            jdbc.update("insert into patient_engagement.cm_disclosure_purpose (tenant_id, code, label, requires_text, active, position) values (?,?,?,?,?,?)", t, p.code(), p.label(), p.requiresText(), p.active(), p.position());
        jdbc.update("insert into patient_engagement.cm_disclosure_purpose_set (tenant_id, version, updated_by, updated_at) values (?,?,?,?) on conflict (tenant_id) do update set "
                + "version = excluded.version, updated_by = excluded.updated_by, updated_at = excluded.updated_at", t, newVersion, by, ts(at));
    }

    @Override
    public Optional<Position> cursor(String t) {
        return jdbc.query("select last_at, last_id from patient_engagement.cm_disclosure_event_cursor where tenant_id = ?", (rs, i) -> new Position(rs.getTimestamp(1).toInstant(), rs.getString(2)), t)
                .stream().findFirst();
    }

    @Override
    public void saveCursor(String t, Position p, Instant now) {
        jdbc.update("insert into patient_engagement.cm_disclosure_event_cursor (tenant_id, last_at, last_id, updated_at) values (?,?,?,?) on conflict (tenant_id) do update set "
                + "last_at = excluded.last_at, last_id = excluded.last_id, updated_at = excluded.updated_at", t, ts(p.at()), p.id(), ts(now));
    }

    @Override
    public List<Completion> completionsAfter(String t, Position after, int limit) {
        // Two producers: outpatient_clinical.clinician_inbox_task.completed {source:chat_message, sourceRef, completedBy} and
        // worklist.item.completed {chatMessageIds[], assignee, status DONE|CANCELLED} (feat/worklist). One row per event keeps the cursor exact.
        StringBuilder sql = new StringBuilder("select occurred_at, event_id::text, "
                + "case when event_type = 'worklist.item.completed' then array(select jsonb_array_elements_text(payload->'chatMessageIds')) else array[payload->>'sourceRef'] end, "
                + "case when event_type = 'worklist.item.completed' then payload->>'assignee' else payload->>'completedBy' end, "
                + "case when event_type = 'worklist.item.completed' and payload->>'status' = 'CANCELLED' then 'not_needed' else 'resolved' end "
                + "from platform.outbox_events where tenant_id = ? and ("
                + "(event_type = 'outpatient_clinical.clinician_inbox_task.completed' and payload->>'source' = 'chat_message') "
                + "or (event_type = 'worklist.item.completed' and payload->>'status' in ('DONE', 'CANCELLED') and jsonb_typeof(payload->'chatMessageIds') = 'array'))");
        List<Object> args = new ArrayList<>(List.of(t));
        if (after != null) { sql.append(" and (occurred_at, event_id::text) > (?, ?)"); args.add(ts(after.at())); args.add(after.id()); }
        sql.append(" order by occurred_at, event_id::text limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, i) -> new Completion(rs.getTimestamp(1).toInstant(), rs.getString(2), messageIds(rs.getArray(3)), rs.getString(4), rs.getString(5)), args.toArray());
    }

    private static List<String> messageIds(java.sql.Array a) throws java.sql.SQLException {
        if (a == null) return List.of();
        List<String> out = new ArrayList<>();
        for (Object o : (Object[]) a.getArray()) if (o != null) out.add(o.toString());
        return out;
    }
}
