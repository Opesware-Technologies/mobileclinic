package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.W3OutpatientRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcW3OutpatientRepository implements W3OutpatientRepository {
    private final JdbcTemplate jdbc;

    public JdbcW3OutpatientRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    @Override public void insertSignature(String t, String facilityId, Signature s) {
        jdbc.update("insert into outpatient_clinical.encounter_signature (tenant_id, encounter_id, facility_id, signed_by_actor, signer_role, signed_at) values (?,?,?,?,?,?) on conflict do nothing", t, s.encounterId(), facilityId, s.signedBy(), s.signerRole(), ts(s.signedAt()));
    }
    @Override public Optional<Signature> signature(String t, String encounterId) {
        return jdbc.query("select encounter_id, signed_by_actor, signer_role, signed_at from outpatient_clinical.encounter_signature where tenant_id = ? and encounter_id = ?",
                (rs, i) -> new Signature(rs.getString(1), rs.getString(2), rs.getString(3), inst(rs.getTimestamp(4))), t, encounterId).stream().findFirst();
    }

    @Override public int nextAddendumSeq(String t, String encounterId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, t + "|addendum|" + encounterId);
        Integer n = jdbc.queryForObject("select coalesce(max(seq), 0) + 1 from outpatient_clinical.encounter_addendum where tenant_id = ? and encounter_id = ?", Integer.class, t, encounterId);
        return n == null ? 1 : n;
    }
    @Override public void insertAddendum(String t, Addendum a) {
        jdbc.update("insert into outpatient_clinical.encounter_addendum (tenant_id, id, encounter_id, facility_id, patient_id, seq, kind, reason, body, corrects_field, author_actor, author_role, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.encounterId(), a.facilityId(), a.patientId(), a.seq(), a.kind(), a.reason(), a.body(), a.correctsField(), a.author(), a.authorRole(), ts(a.createdAt()));
    }
    @Override public List<Addendum> addenda(String t, String encounterId) {
        return jdbc.query("select id, encounter_id, facility_id, patient_id, seq, kind, reason, body, corrects_field, author_actor, author_role, created_at from outpatient_clinical.encounter_addendum where tenant_id = ? and encounter_id = ? order by seq",
                (rs, i) -> new Addendum(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), inst(rs.getTimestamp(12))), t, encounterId);
    }

    @Override public void log(String t, Access a) {
        jdbc.update("insert into outpatient_clinical.record_access_log (tenant_id, id, occurred_at, actor, actor_roles, facility_id, patient_id, record_type, record_id, action) values (?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), ts(a.occurredAt()), a.actor(), a.actorRoles(), a.facilityId(), a.patientId(), a.recordType(), a.recordId(), a.action());
    }
    @Override public AccessPage accessLog(String t, String patientId, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, occurred_at, actor, actor_roles, facility_id, patient_id, record_type, record_id, action from outpatient_clinical.record_access_log where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (!scope.contains("*")) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (occurred_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by occurred_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Access> rows = jdbc.query(sql.toString(), (rs, i) -> new Access(rs.getString(1), inst(rs.getTimestamp(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)), args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); var last = rows.get(limit - 1); next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.occurredAt() + "|" + last.id()).getBytes()); }
        return new AccessPage(rows, next);
    }
}
