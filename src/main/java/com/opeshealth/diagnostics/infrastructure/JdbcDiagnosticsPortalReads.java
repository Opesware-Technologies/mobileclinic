package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.ImagingResult;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.LabResult;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService.Observation;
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

/**
 * JdbcTemplate adapter for the portal reads; released/signed rows only (audit C-18). A lab result reaches the patient only when the order is COMPLETED and
 * released by a verifier ({@code verified_by_actor}) AND a signed result version exists ({@code signed_at}/{@code signed_by_actor}); the latest SIGNED
 * version is shown. Entered-but-unreleased results, legacy completions without a signed version and cancelled orders are never returned.
 */
public class JdbcDiagnosticsPortalReads implements Reads {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** The explicit release predicate on the order (C-18); the signed-version join is the second half of the guarantee. */
    static final String RELEASED = "o.status = 'completed' and o.verified_by_actor is not null and o.completed_at is not null";
    private final JdbcTemplate jdbc;

    public JdbcDiagnosticsPortalReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<LabResult> releasedLab(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select o.id, o.accession_number, o.test_name, o.test_category, o.requested_at, v.version_no, v.kind, v.results::text as results, v.interpretation, v.has_critical, v.signed_at, s.seen_at"
                + " from diagnostics.lab_order o join lateral (select * from diagnostics.lab_result_version x where x.tenant_id = o.tenant_id and x.lab_order_id = o.id and x.signed_at is not null and x.signed_by_actor is not null order by x.version_no desc limit 1) v on true"
                + " left join diagnostics.portal_result_seen s on s.tenant_id = o.tenant_id and s.patient_id = o.patient_id and s.result_kind = 'lab' and s.result_id = o.id"
                + " where o.tenant_id = ? and o.patient_id = ? and " + RELEASED);
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "o.requested_at", "o.id");
        sql.append(" order by o.requested_at desc, o.id desc limit ?");
        args.add(limit + 1);
        List<LabResult> rows = jdbc.query(sql.toString(), (rs, i) -> new LabResult(rs.getString("id"), rs.getString("accession_number"), rs.getString("test_name"), rs.getString("test_category"),
                rs.getTimestamp("requested_at").toInstant(), rs.getInt("version_no"), rs.getString("kind"), observations(rs.getString("results")), rs.getString("interpretation"),
                rs.getBoolean("has_critical"), rs.getTimestamp("signed_at").toInstant(), rs.getTimestamp("seen_at") != null, rs.getTimestamp("seen_at") == null ? null : rs.getTimestamp("seen_at").toInstant()), args.toArray());
        return page(rows, limit, r -> cursor(r.requestedAt(), r.id()));
    }

    @Override
    public Page<ImagingResult> signedImaging(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select r.id, r.study_number, r.study_type, r.body_part, r.ordered_at, r.findings, r.interpretation, r.signed_at, s.seen_at from diagnostics.radiology_study r"
                + " left join diagnostics.portal_result_seen s on s.tenant_id = r.tenant_id and s.patient_id = r.patient_id and s.result_kind = 'imaging' and s.result_id = r.id"
                + " where r.tenant_id = ? and r.patient_id = ? and r.status = 'completed' and r.signed_at is not null");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "r.ordered_at", "r.id");
        sql.append(" order by r.ordered_at desc, r.id desc limit ?");
        args.add(limit + 1);
        List<ImagingResult> rows = jdbc.query(sql.toString(), (rs, i) -> new ImagingResult(rs.getString("id"), rs.getString("study_number"), rs.getString("study_type"), rs.getString("body_part"),
                rs.getTimestamp("ordered_at").toInstant(), rs.getString("findings"), rs.getString("interpretation"), rs.getTimestamp("signed_at").toInstant(), rs.getTimestamp("seen_at") != null,
                rs.getTimestamp("seen_at") == null ? null : rs.getTimestamp("seen_at").toInstant()), args.toArray());
        return page(rows, limit, r -> cursor(r.orderedAt(), r.id()));
    }

    @Override
    public boolean releasedFor(String t, String patientId, String kind, String id) {
        String sql = "lab".equals(kind)
                ? "select count(*) from diagnostics.lab_order o where o.tenant_id = ? and o.patient_id = ? and o.id = ? and " + RELEASED
                        + " and exists (select 1 from diagnostics.lab_result_version v where v.tenant_id = o.tenant_id and v.lab_order_id = o.id and v.signed_at is not null and v.signed_by_actor is not null)"
                : "imaging".equals(kind) ? "select count(*) from diagnostics.radiology_study where tenant_id = ? and patient_id = ? and id = ? and status = 'completed' and signed_at is not null" : null;
        if (sql == null) return false;
        Integer n = jdbc.queryForObject(sql, Integer.class, t, patientId, id);
        return n != null && n > 0;
    }

    @Override
    public Instant markSeen(String t, String patientId, String kind, String id, String actor, Instant at) {
        jdbc.update("insert into diagnostics.portal_result_seen (tenant_id, patient_id, result_kind, result_id, seen_by, seen_at) values (?,?,?,?,?,?) on conflict do nothing", t, patientId, kind, id, actor, Timestamp.from(at));
        return jdbc.queryForObject("select seen_at from diagnostics.portal_result_seen where tenant_id = ? and patient_id = ? and result_kind = ? and result_id = ?", Timestamp.class, t, patientId, kind, id).toInstant();
    }

    private static final java.util.regex.Pattern RANGE = java.util.regex.Pattern.compile("^\\s*(-?\\d+(?:[.,]\\d+)?)\\s*(?:-|–|to)\\s*(-?\\d+(?:[.,]\\d+)?)\\s*$");

    /** Structured observations from the signed result set; a range that is not "low - high" numbers keeps refLow/refHigh null. */
    static List<Observation> observations(String json) {
        List<Observation> out = new ArrayList<>();
        var root = JSON.readTree(json);
        if (root == null || !root.isArray()) return out;
        for (var n : root) {
            String range = text(n, "referenceRange");
            java.math.BigDecimal lo = null, hi = null;
            if (range != null) {
                var m = RANGE.matcher(range);
                if (m.matches()) { lo = new java.math.BigDecimal(m.group(1).replace(',', '.')); hi = new java.math.BigDecimal(m.group(2).replace(',', '.')); }
            }
            out.add(new Observation(text(n, "parameter"), text(n, "value"), text(n, "unit"), range, lo, hi, text(n, "flag")));
        }
        return out;
    }

    private static String text(tools.jackson.databind.JsonNode n, String f) { var v = n.get(f); return v == null || v.isNull() ? null : v.asString(); }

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
