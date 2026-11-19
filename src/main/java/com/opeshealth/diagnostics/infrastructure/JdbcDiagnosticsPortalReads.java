package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.ImagingResult;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.LabResult;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.Page;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.Reads;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** JdbcTemplate adapter for the portal reads; released/signed rows only. */
public class JdbcDiagnosticsPortalReads implements Reads {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcDiagnosticsPortalReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<LabResult> releasedLab(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select o.id, o.accession_number, o.test_name, o.test_category, o.requested_at, v.version_no, v.kind, v.results::text as results, v.interpretation, v.has_critical, v.signed_at"
                + " from diagnostics.lab_order o join lateral (select * from diagnostics.lab_result_version x where x.tenant_id = o.tenant_id and x.lab_order_id = o.id order by x.version_no desc limit 1) v on true"
                + " where o.tenant_id = ? and o.patient_id = ? and o.status <> 'cancelled'");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "o.requested_at", "o.id");
        sql.append(" order by o.requested_at desc, o.id desc limit ?");
        args.add(limit + 1);
        List<LabResult> rows = jdbc.query(sql.toString(), (rs, i) -> new LabResult(rs.getString("id"), rs.getString("accession_number"), rs.getString("test_name"), rs.getString("test_category"),
                rs.getTimestamp("requested_at").toInstant(), rs.getInt("version_no"), rs.getString("kind"), JSON.readValue(rs.getString("results"), Object.class), rs.getString("interpretation"),
                rs.getBoolean("has_critical"), rs.getTimestamp("signed_at").toInstant()), args.toArray());
        return page(rows, limit, r -> cursor(r.requestedAt(), r.id()));
    }

    @Override
    public Page<ImagingResult> signedImaging(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, study_number, study_type, body_part, ordered_at, findings, interpretation, signed_at from diagnostics.radiology_study"
                + " where tenant_id = ? and patient_id = ? and status = 'completed' and signed_at is not null");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "ordered_at", "id");
        sql.append(" order by ordered_at desc, id desc limit ?");
        args.add(limit + 1);
        List<ImagingResult> rows = jdbc.query(sql.toString(), (rs, i) -> new ImagingResult(rs.getString("id"), rs.getString("study_number"), rs.getString("study_type"), rs.getString("body_part"),
                rs.getTimestamp("ordered_at").toInstant(), rs.getString("findings"), rs.getString("interpretation"), rs.getTimestamp("signed_at").toInstant()), args.toArray());
        return page(rows, limit, r -> cursor(r.orderedAt(), r.id()));
    }

    static void keyset(StringBuilder sql, List<Object> args, String cursor, String atCol, String idCol) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            Instant at = Instant.parse(c[0]);
            sql.append(" and (").append(atCol).append(", ").append(idCol).append(") < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new DiagnosticsException(DiagnosticsException.Kind.INVALID, "invalid cursor");
        }
    }

    static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
