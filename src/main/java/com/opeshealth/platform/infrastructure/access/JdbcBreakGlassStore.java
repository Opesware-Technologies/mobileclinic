package com.opeshealth.platform.infrastructure.access;

import com.opeshealth.platform.application.access.BreakGlassService;
import com.opeshealth.platform.application.access.BreakGlassService.Page;
import com.opeshealth.platform.application.access.BreakGlassService.Purpose;
import com.opeshealth.platform.application.access.BreakGlassService.Session;
import com.opeshealth.platform.application.access.BreakGlassService.Settings;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate store of break-glass (platform schema, forced RLS: runs inside the caller's tenant transaction; tenant_id is in every predicate too). */
public class JdbcBreakGlassStore implements BreakGlassService.Store {
    private final JdbcTemplate jdbc;

    public JdbcBreakGlassStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Settings> settings(String t) {
        return jdbc.query("select session_minutes, updated_by, updated_at, version from platform.break_glass_settings where tenant_id = ?",
                (rs, n) -> new Settings(rs.getInt(1), List.of(), false, rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getLong(4)), t).stream().findFirst();
    }

    @Override
    public List<Purpose> purposes(String t) {
        return jdbc.query("select code, label_en, label_fr, enabled, sort_order from platform.break_glass_purpose where tenant_id = ? order by sort_order, code",
                (rs, n) -> new Purpose(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getInt(5)), t);
    }

    @Override
    public boolean saveSettings(String t, int minutes, String actor, Instant at, long expectedVersion) {
        if (expectedVersion == 0) {
            return jdbc.update("insert into platform.break_glass_settings (tenant_id, session_minutes, updated_by, updated_at, version) values (?,?,?,?,1) on conflict (tenant_id) do nothing",
                    t, minutes, actor, Timestamp.from(at)) == 1;
        }
        return jdbc.update("update platform.break_glass_settings set session_minutes = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and version = ?",
                minutes, actor, Timestamp.from(at), t, expectedVersion) == 1;
    }

    /** Replaces the list: codes not in the new list are kept DISABLED (history of the codes sessions name), the others are upserted. */
    @Override
    public void replacePurposes(String t, List<Purpose> ps) {
        jdbc.update("update platform.break_glass_purpose set enabled = false where tenant_id = ?", t);
        for (Purpose p : ps)
            jdbc.update("insert into platform.break_glass_purpose (tenant_id, code, label_en, label_fr, enabled, sort_order) values (?,?,?,?,?,?) "
                    + "on conflict (tenant_id, code) do update set label_en = excluded.label_en, label_fr = excluded.label_fr, enabled = excluded.enabled, sort_order = excluded.sort_order",
                    t, p.code(), p.labelEn().trim(), p.labelFr().trim(), p.enabled(), p.sortOrder());
    }

    @Override
    public Optional<Optional<String>> patientFacility(String t, String patientId) {
        return jdbc.query("select facility_id from patient_access.patient where tenant_id = ? and id = ?", (rs, n) -> Optional.ofNullable(rs.getString(1)), t, patientId).stream().findFirst();
    }

    @Override
    public void insertSession(String t, Session s, String actorRoles) {
        jdbc.update("insert into platform.break_glass_session (tenant_id, id, patient_id, facility_id, actor_id, actor_roles, purpose_code, purpose_text, started_at, expires_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.patientId(), s.facilityId(), s.actorId(), actorRoles, s.purposeCode(), s.purposeText(), Timestamp.from(s.startedAt()), Timestamp.from(s.expiresAt()));
    }

    private static Session row(ResultSet rs, int n) throws SQLException {
        return new Session(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(), rs.getTimestamp(8).toInstant());
    }

    private static final String COLS = "id, patient_id, facility_id, actor_id, purpose_code, purpose_text, started_at, expires_at";

    @Override
    public Optional<Session> find(String t, String id) {
        return jdbc.query("select " + COLS + " from platform.break_glass_session where tenant_id = ? and id = ?", JdbcBreakGlassStore::row, t, id).stream().findFirst();
    }

    @Override
    public boolean anyActive(String t, String actorId, Instant now) {
        Boolean b = jdbc.queryForObject("select exists (select 1 from platform.break_glass_session where tenant_id = ? and actor_id = ? and expires_at > ? and started_at <= ?)",
                Boolean.class, t, actorId, Timestamp.from(now), Timestamp.from(now));
        return Boolean.TRUE.equals(b);
    }

    @Override
    public Optional<Session> activeFor(String t, String actorId, String patientId, Instant now) {
        return jdbc.query("select " + COLS + " from platform.break_glass_session where tenant_id = ? and actor_id = ? and patient_id = ? and expires_at > ? and started_at <= ? order by expires_at desc limit 1",
                JdbcBreakGlassStore::row, t, actorId, patientId, Timestamp.from(now), Timestamp.from(now)).stream().findFirst();
    }

    @Override
    public Page list(String t, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from platform.break_glass_session where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (cursor != null && !cursor.isBlank()) {
            String[] c = cursor.split("\\|", 2);
            try {
                if (c.length != 2) throw new IllegalArgumentException();
                Instant at = Instant.parse(c[0]);
                sql.append(" and (started_at, id) < (?, ?)");
                args.add(Timestamp.from(at)); args.add(c[1]);
            } catch (RuntimeException e) {
                throw new com.opeshealth.platform.application.forms.FormRegister.Failure(com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.INVALID, "invalid cursor");
            }
        }
        sql.append(" order by started_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Session> rows = jdbc.query(sql.toString(), JdbcBreakGlassStore::row, args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = rows.subList(0, limit); Session last = rows.get(limit - 1); next = last.startedAt() + "|" + last.id(); }
        return new Page(List.copyOf(rows), next);
    }

    @Override
    public void logRead(String t, String recordKind, String recordId, String patientId, String actorId, String actorRoles, String facilityId, Instant at) {
        String rid = recordId.length() > 64 ? recordId.substring(0, 64) : recordId;
        jdbc.update("insert into platform.sensitive_read_log (tenant_id, id, category, record_kind, record_id, patient_id, actor_id, actor_roles, facility_id, access, viewed_at) values (?,?,?,?,?,?,?,?,?,'view',?)",
                t, UUID.randomUUID().toString(), BreakGlassService.READ_CATEGORY, recordKind, rid, patientId, actorId, actorRoles, facilityId, Timestamp.from(at));
    }
}
