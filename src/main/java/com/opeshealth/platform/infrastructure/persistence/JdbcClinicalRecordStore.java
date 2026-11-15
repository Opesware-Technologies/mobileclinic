package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.records.ClinicalRecord;
import com.opeshealth.platform.application.records.ClinicalRecordStore;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter for the generic clinical record tables (D512). Table names come only from code-defined specs (validated schema.table), never from requests. */
public class JdbcClinicalRecordStore implements ClinicalRecordStore {
    private static final String COLS = "id, facility_id, patient_id, linked_patient_id, kind, reference, status, outcome, outcome_at, answers::text as answers, notes, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcClinicalRecordStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String safe(String table) {
        if (!table.matches("[a-z_]+\\.[a-z_]+")) throw new IllegalArgumentException("bad table");
        return table;
    }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static ClinicalRecord row(ResultSet rs, int n) throws SQLException {
        Timestamp oa = rs.getTimestamp("outcome_at");
        return new ClinicalRecord(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("linked_patient_id"), rs.getString("kind"), rs.getString("reference"),
                rs.getString("status"), rs.getString("outcome"), oa == null ? null : oa.toInstant(), rs.getString("answers"), rs.getString("notes"), rs.getString("recorded_by_actor"),
                rs.getTimestamp("recorded_at").toInstant(), rs.getString("updated_by_actor"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public boolean insert(String table, String t, ClinicalRecord r) {
        try {
            jdbc.update("insert into " + safe(table) + " (tenant_id, id, facility_id, patient_id, linked_patient_id, kind, reference, status, outcome, outcome_at, answers, notes, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version)"
                            + " values (?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)",
                    t, r.id(), r.facilityId(), r.patientId(), r.linkedPatientId(), r.kind(), r.reference(), r.status(), r.outcome(), ts(r.outcomeAt()), r.answersJson(), r.notes(), r.recordedBy(),
                    ts(r.recordedAt()), r.updatedBy(), ts(r.updatedAt()), r.version());
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public Optional<ClinicalRecord> find(String table, String t, String id) {
        return jdbc.query("select " + COLS + " from " + safe(table) + " where tenant_id = ? and id = ?", JdbcClinicalRecordStore::row, t, id).stream().findFirst();
    }

    @Override
    public Page page(String table, String t, Filter f, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from " + safe(table) + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.kind() != null) { sql.append(" and kind = ?"); args.add(f.kind()); }
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status()); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else {
                sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
                args.addAll(scope);
            }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (recorded_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by recorded_at desc, id desc limit ?");
        args.add(limit + 1);
        List<ClinicalRecord> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcClinicalRecordStore::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            ClinicalRecord last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.recordedAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public boolean update(String table, String t, ClinicalRecord r, long expectedVersion) {
        try {
            return jdbc.update("update " + safe(table) + " set reference = ?, status = ?, outcome = ?, outcome_at = ?, answers = ?::jsonb, notes = ?, updated_by_actor = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                    r.reference(), r.status(), r.outcome(), ts(r.outcomeAt()), r.answersJson(), r.notes(), r.updatedBy(), ts(r.updatedAt()), r.version(), t, r.id(), expectedVersion) == 1;
        } catch (DuplicateKeyException e) {
            throw new com.opeshealth.platform.application.records.ClinicalRecordException(com.opeshealth.platform.application.records.ClinicalRecordException.Kind.DUPLICATE, "a record with this reference already exists");
        }
    }
}
