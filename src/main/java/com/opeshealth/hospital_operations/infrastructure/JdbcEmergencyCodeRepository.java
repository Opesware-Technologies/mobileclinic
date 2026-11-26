package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.EmergencyCodeService.Broadcast;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.Code;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.Repository;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** hospital_operations.emergency_code / _broadcast / _ack (forced RLS from the surrounding tenant transaction; the tenant is in every predicate too). */
public class JdbcEmergencyCodeRepository implements Repository {
    private static final String CODE_COLS = "id, code, label_en, label_fr, colour_token, severity, audience_roles, trigger_roles, response_en, response_fr, enabled, created_by, created_at,"
            + " updated_by, updated_at, version";
    private static final String B_COLS = "id, code_id, code_version, facility_id, location_text, severity, raised_by, raised_at, recipients, status, ended_by, ended_at, version";
    private final JdbcTemplate jdbc;

    public JdbcEmergencyCodeRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static List<String> list(Array a) throws SQLException { return a == null ? List.of() : Arrays.asList((String[]) a.getArray()); }
    private static String arr(List<String> roles) { return "{" + String.join(",", roles) + "}"; }

    private static Code code(ResultSet rs, int n) throws SQLException {
        return new Code(rs.getString("id"), rs.getString("code"), rs.getString("label_en"), rs.getString("label_fr"), rs.getString("colour_token"), rs.getString("severity"),
                list(rs.getArray("audience_roles")), list(rs.getArray("trigger_roles")), rs.getString("response_en"), rs.getString("response_fr"), rs.getBoolean("enabled"),
                rs.getString("created_by"), inst(rs, "created_at"), rs.getString("updated_by"), inst(rs, "updated_at"), rs.getLong("version"));
    }

    private static Broadcast broadcast(ResultSet rs, int n) throws SQLException {
        return new Broadcast(rs.getString("id"), rs.getString("code_id"), rs.getLong("code_version"), rs.getString("facility_id"), rs.getString("location_text"), rs.getString("severity"),
                rs.getString("raised_by"), inst(rs, "raised_at"), rs.getInt("recipients"), rs.getString("status"), rs.getString("ended_by"), inst(rs, "ended_at"), rs.getLong("version"));
    }

    @Override
    public Optional<Code> find(String t, String id) {
        return jdbc.query("select " + CODE_COLS + " from hospital_operations.emergency_code where tenant_id = ? and id = ?", JdbcEmergencyCodeRepository::code, t, id).stream().findFirst();
    }

    @Override
    public boolean codeTaken(String t, String code, String exceptId) {
        Long n = jdbc.queryForObject("select count(*) from hospital_operations.emergency_code where tenant_id = ? and lower(code) = lower(?) and id <> coalesce(?, '')", Long.class, t, code, exceptId);
        return n != null && n > 0;
    }

    @Override
    public List<Code> page(String t, String afterCode, String afterId, int limit) {
        StringBuilder sql = new StringBuilder("select " + CODE_COLS + " from hospital_operations.emergency_code where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (afterCode != null) { sql.append(" and (lower(code), id) > (?, ?)"); args.add(afterCode); args.add(afterId); }
        sql.append(" order by lower(code), id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcEmergencyCodeRepository::code, args.toArray());
    }

    @Override
    public void insert(String t, Code c) {
        jdbc.update("insert into hospital_operations.emergency_code (tenant_id, " + CODE_COLS + ") values (?,?,?,?,?,?,?,?::text[],?::text[],?,?,?,?,?,?,?,?)", t, c.id(), c.code(), c.labelEn(), c.labelFr(),
                c.colourToken(), c.severity(), arr(c.audienceRoles()), arr(c.triggerRoles()), c.responseEn(), c.responseFr(), c.enabled(), c.createdBy(), ts(c.createdAt()), c.updatedBy(),
                ts(c.updatedAt()), c.version());
    }

    @Override
    public boolean update(String t, Code c, long expectedVersion) {
        return jdbc.update("update hospital_operations.emergency_code set code = ?, label_en = ?, label_fr = ?, colour_token = ?, severity = ?, audience_roles = ?::text[], trigger_roles = ?::text[],"
                + " response_en = ?, response_fr = ?, enabled = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", c.code(), c.labelEn(),
                c.labelFr(), c.colourToken(), c.severity(), arr(c.audienceRoles()), arr(c.triggerRoles()), c.responseEn(), c.responseFr(), c.enabled(), c.updatedBy(), ts(c.updatedAt()), t,
                c.id(), expectedVersion) == 1;
    }

    @Override
    public Optional<Broadcast> findBroadcast(String t, String id) {
        return jdbc.query("select " + B_COLS + " from hospital_operations.emergency_code_broadcast where tenant_id = ? and id = ?", JdbcEmergencyCodeRepository::broadcast, t, id).stream().findFirst();
    }

    @Override
    public void insertBroadcast(String t, Broadcast b) {
        jdbc.update("insert into hospital_operations.emergency_code_broadcast (tenant_id, " + B_COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, b.id(), b.codeId(), b.codeVersion(),
                b.facilityId(), b.locationText(), b.severity(), b.raisedBy(), ts(b.raisedAt()), b.recipients(), b.status(), b.endedBy(), ts(b.endedAt()), b.version());
    }

    @Override
    public void setRecipients(String t, String id, int recipients) {
        jdbc.update("update hospital_operations.emergency_code_broadcast set recipients = ? where tenant_id = ? and id = ?", recipients, t, id);
    }

    @Override
    public boolean endBroadcast(String t, String id, String actor, Instant at, long expectedVersion) {
        return jdbc.update("update hospital_operations.emergency_code_broadcast set status = 'ended', ended_by = ?, ended_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?"
                + " and status = 'active'", actor, ts(at), t, id, expectedVersion) == 1;
    }

    @Override
    public List<Broadcast> active(String t, Set<String> scope, int limit) {
        StringBuilder sql = new StringBuilder("select " + B_COLS + " from hospital_operations.emergency_code_broadcast where tenant_id = ? and status = 'active'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) return List.of();
            sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")");
            args.addAll(scope);
        }
        sql.append(" order by raised_at desc, id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcEmergencyCodeRepository::broadcast, args.toArray());
    }

    @Override
    public boolean insertAck(String t, String broadcastId, String actor, Instant at) {
        return jdbc.update("insert into hospital_operations.emergency_code_ack (tenant_id, broadcast_id, actor_id, acknowledged_at) values (?,?,?,?) on conflict do nothing", t, broadcastId, actor, ts(at)) == 1;
    }

    @Override
    public long acks(String t, String broadcastId) {
        Long n = jdbc.queryForObject("select count(*) from hospital_operations.emergency_code_ack where tenant_id = ? and broadcast_id = ?", Long.class, t, broadcastId);
        return n == null ? 0 : n;
    }

    @Override
    public boolean acked(String t, String broadcastId, String actor) {
        Long n = jdbc.queryForObject("select count(*) from hospital_operations.emergency_code_ack where tenant_id = ? and broadcast_id = ? and actor_id = ?", Long.class, t, broadcastId, actor);
        return n != null && n > 0;
    }

    /** Same directory rule as the platform staff notifications: active membership at the facility (or '*') and the role currently granted (latest event wins). */
    @Override
    public List<String> audience(String t, Set<String> roles, String facilityId) {
        if (roles.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(List.of(t, facilityId));
        args.addAll(roles);
        return jdbc.queryForList("select m.subject_id from platform.user_memberships m where m.tenant_id = ? and m.status = 'active' and (? = any(m.facility_ids) or '*' = any(m.facility_ids))"
                + " and exists (select 1 from (select distinct on (e.role_key) e.role_key, e.action from platform.role_assignment_events e where e.tenant_id = m.tenant_id and e.subject_id = m.subject_id"
                + " and e.role_key in (" + String.join(",", Collections.nCopies(roles.size(), "?")) + ") order by e.role_key, e.seq desc) x where x.action = 'grant')"
                + " order by m.subject_id limit 500", String.class, args.toArray());
    }
}
