package com.opeshealth.telehealth.infrastructure;

import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.telehealth.application.VideoConsultService.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Runs inside the caller's tenant transaction (forced RLS); tenant_id is also always in the predicate. */
public class JdbcVideoStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcVideoStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(java.sql.ResultSet rs, String c) throws java.sql.SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static final String SCOLS = "session_id, facility_id, patient_id, consult_ref, scheduled_for, status, recording_requested, created_by, started_at, ended_at, version, created_at, request_hash";
    private static final RowMapper<Session> SMAP = (rs, i) -> new Session(rs.getObject("session_id", UUID.class), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("consult_ref"),
            at(rs, "scheduled_for"), rs.getString("status"), rs.getBoolean("recording_requested"), rs.getString("created_by"), at(rs, "started_at"), at(rs, "ended_at"), rs.getLong("version"), at(rs, "created_at"), rs.getString("request_hash"));
    private static final String PCOLS = "participant_id, session_id, role, display_name, user_ref, joined_actor, joined_at, added_by, created_at";
    private static final RowMapper<Participant> PMAP = (rs, i) -> new Participant(rs.getObject("participant_id", UUID.class), rs.getObject("session_id", UUID.class), rs.getString("role"), rs.getString("display_name"),
            rs.getString("user_ref"), rs.getString("joined_actor"), at(rs, "joined_at"), rs.getString("added_by"), at(rs, "created_at"));
    private static final String CCOLS = "consent_id, session_id, consent_to_video, consent_to_recording, given_by, relationship, statement_version, captured_by, captured_at";
    private static final RowMapper<Consent> CMAP = (rs, i) -> new Consent(rs.getObject("consent_id", UUID.class), rs.getObject("session_id", UUID.class), rs.getBoolean("consent_to_video"), rs.getBoolean("consent_to_recording"),
            rs.getString("given_by"), rs.getString("relationship"), rs.getString("statement_version"), rs.getString("captured_by"), at(rs, "captured_at"));
    private static final RowMapper<Signal> GMAP = (rs, i) -> new Signal(rs.getLong("seq"), rs.getObject("session_id", UUID.class), rs.getObject("from_participant", UUID.class), rs.getObject("to_participant", UUID.class),
            rs.getString("kind"), rs.getString("payload"), at(rs, "created_at"));

    @Override public Optional<Session> findSessionByKey(String tenantId, String key) {
        return jdbc.query("select " + SCOLS + " from telehealth.video_session where tenant_id = ? and idempotency_key = ?", SMAP, tenantId, key).stream().findFirst();
    }
    @Override public void insert(String tenantId, String key, Session s) {
        jdbc.update("insert into telehealth.video_session (session_id, tenant_id, facility_id, patient_id, consult_ref, scheduled_for, status, recording_requested, created_by, idempotency_key, request_hash, created_at, updated_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?)", s.id(), tenantId, s.facilityId(), s.patientId(), s.consultRef(), ts(s.scheduledFor()), s.status(), s.recordingRequested(), s.createdBy(), key, s.requestHash(), ts(s.createdAt()), ts(s.createdAt()));
    }
    @Override public Optional<Session> findSession(String tenantId, UUID id) {
        return jdbc.query("select " + SCOLS + " from telehealth.video_session where tenant_id = ? and session_id = ?", SMAP, tenantId, id).stream().findFirst();
    }
    @Override public Page<Session> listSessions(String tenantId, String patientId, String cursor, int limit) {
        Object[] c = cursor(cursor);
        List<Session> rows = new ArrayList<>(jdbc.query("select " + SCOLS + " from telehealth.video_session where tenant_id = ? and (?::text is null or patient_id = ?) "
                + "and (?::timestamptz is null or (created_at, session_id) < (?::timestamptz, ?::uuid)) order by created_at desc, session_id desc limit ?", SMAP, tenantId, patientId, patientId, c[0], c[0], c[1], limit + 1));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(limit - 1).createdAt() + "|" + rows.get(limit - 1).id(); }
        return new Page<>(rows, next);
    }
    @Override public boolean updateSession(String tenantId, UUID id, long expectedVersion, String status, Instant startedAt, Instant endedAt) {
        return jdbc.update("update telehealth.video_session set status = ?, started_at = ?, ended_at = ?, version = version + 1, updated_at = now() where tenant_id = ? and session_id = ? and version = ?",
                status, ts(startedAt), ts(endedAt), tenantId, id, expectedVersion) == 1;
    }
    @Override public Optional<Participant> findParticipant(String tenantId, UUID id) {
        return jdbc.query("select " + PCOLS + " from telehealth.video_participant where tenant_id = ? and participant_id = ?", PMAP, tenantId, id).stream().findFirst();
    }
    @Override public List<Participant> participants(String tenantId, UUID sessionId) {
        return jdbc.query("select " + PCOLS + " from telehealth.video_participant where tenant_id = ? and session_id = ? order by created_at, participant_id", PMAP, tenantId, sessionId);
    }
    @Override public void insert(String tenantId, Participant p) {
        jdbc.update("insert into telehealth.video_participant (participant_id, tenant_id, session_id, role, display_name, user_ref, added_by, created_at) values (?,?,?,?,?,?,?,?)",
                p.id(), tenantId, p.sessionId(), p.role(), p.displayName(), p.userRef(), p.addedBy(), ts(p.createdAt()));
    }
    @Override public boolean markJoined(String tenantId, UUID participantId, String actor, Instant at) {
        return jdbc.update("update telehealth.video_participant set joined_actor = ?, joined_at = ? where tenant_id = ? and participant_id = ? and joined_actor is null", actor, ts(at), tenantId, participantId) == 1;
    }
    @Override public Optional<Consent> findConsent(String tenantId, UUID id) {
        return jdbc.query("select " + CCOLS + " from telehealth.video_consent where tenant_id = ? and consent_id = ?", CMAP, tenantId, id).stream().findFirst();
    }
    @Override public List<Consent> consents(String tenantId, UUID sessionId) {
        return jdbc.query("select " + CCOLS + " from telehealth.video_consent where tenant_id = ? and session_id = ? order by captured_at desc", CMAP, tenantId, sessionId);
    }
    @Override public void insert(String tenantId, Consent c) {
        jdbc.update("insert into telehealth.video_consent (consent_id, tenant_id, session_id, consent_to_video, consent_to_recording, given_by, relationship, statement_version, captured_by, captured_at) values (?,?,?,?,?,?,?,?,?,?)",
                c.id(), tenantId, c.sessionId(), c.video(), c.recording(), c.givenBy(), c.relationship(), c.statementVersion(), c.capturedBy(), ts(c.capturedAt()));
    }
    @Override public void insertToken(String tenantId, UUID tokenId, UUID sessionId, UUID participantId, String tokenHash, String issuedBy, Instant expiresAt) {
        jdbc.update("insert into telehealth.video_join_token (token_id, tenant_id, session_id, participant_id, token_hash, issued_by, expires_at) values (?,?,?,?,?,?,?)",
                tokenId, tenantId, sessionId, participantId, tokenHash, issuedBy, ts(expiresAt));
    }
    @Override public Optional<UUID[]> consumeToken(String tenantId, String tokenHash, Instant now) {
        List<UUID[]> r = jdbc.query("update telehealth.video_join_token set used_at = ? where tenant_id = ? and token_hash = ? and used_at is null and expires_at > ? returning session_id, participant_id",
                (rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, ts(now), tenantId, tokenHash, ts(now));
        return r.stream().findFirst();
    }
    @Override public long countSignals(String tenantId, UUID sessionId) {
        Long n = jdbc.queryForObject("select count(*) from telehealth.video_signal where tenant_id = ? and session_id = ?", Long.class, tenantId, sessionId);
        return n == null ? 0 : n;
    }
    @Override public long insert(String tenantId, Signal s) {
        Long seq = jdbc.queryForObject("insert into telehealth.video_signal (tenant_id, session_id, from_participant, to_participant, kind, payload, created_at) values (?,?,?,?,?,?,?) returning seq",
                Long.class, tenantId, s.sessionId(), s.from(), s.to(), s.kind(), s.payload(), ts(s.createdAt()));
        return seq == null ? 0 : seq;
    }
    @Override public List<Signal> signalsFor(String tenantId, UUID sessionId, UUID toParticipant, long after, int limit) {
        return jdbc.query("select seq, session_id, from_participant, to_participant, kind, payload, created_at from telehealth.video_signal where tenant_id = ? and session_id = ? and to_participant = ? and seq > ? order by seq limit ?",
                GMAP, tenantId, sessionId, toParticipant, after, limit);
    }
    @Override public int purgeSignals(String tenantId, UUID sessionId) {
        return jdbc.update("delete from telehealth.video_signal where tenant_id = ? and session_id = ?", tenantId, sessionId);
    }
    @Override public Optional<Settings> settings(String tenantId) {
        return jdbc.query("select recording_allowed, updated_by, updated_at, version from telehealth.video_settings where tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getString(2), at(rs, "updated_at"), rs.getLong(4)), tenantId).stream().findFirst();
    }
    @Override public boolean saveSettings(String tenantId, long expectedVersion, boolean recordingAllowed, String by, Instant at) {
        if (expectedVersion == 0) {
            return jdbc.update("insert into telehealth.video_settings (tenant_id, recording_allowed, updated_by, updated_at, version) values (?,?,?,?,1) on conflict (tenant_id) do nothing", tenantId, recordingAllowed, by, ts(at)) == 1;
        }
        return jdbc.update("update telehealth.video_settings set recording_allowed = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and version = ?", recordingAllowed, by, ts(at), tenantId, expectedVersion) == 1;
    }

    private static Object[] cursor(String cursor) {
        if (cursor == null) return new Object[] {null, null};
        try { int bar = cursor.indexOf('|'); return new Object[] {Timestamp.from(Instant.parse(cursor.substring(0, bar))), UUID.fromString(cursor.substring(bar + 1)).toString()}; }
        catch (RuntimeException e) { throw new DocumentStoreException(DocumentStoreException.Kind.INVALID, "invalid cursor"); }
    }
}
