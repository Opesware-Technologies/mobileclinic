package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.vigilance.VigilanceRepository;
import com.opeshealth.governance.domain.vigilance.Vigilance.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the Adverse Drug Reaction Reports table. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. Values are bound as text and cast in SQL. */
public class JdbcVigilanceRepository implements VigilanceRepository {
    private static final String[] KEYS = {"suspectProduct", "reactionDescription", "onsetDate", "serious", "seriousnessCriterion", "causality", "rationale", "regulatorRef", "submittedOn", "outcome", "causalityAssessmentBy", "causalityAssessmentAt", "regulatorSubmissionBy", "regulatorSubmissionAt", "closureBy", "closureAt"};
    private static final String[] COLS = {"suspect_product", "reaction_description", "onset_date", "serious", "seriousness_criterion", "causality", "rationale", "regulator_ref", "submitted_on", "outcome", "causality_assessment_by", "causality_assessment_at", "regulator_submission_by", "regulator_submission_at", "closure_by", "closure_at"};
    private static final String[] CASTS = {"", "", "::date", "::boolean", "", "", "", "", "::date", "", "", "::timestamptz", "", "::timestamptz", "", "::timestamptz"};
    private static final String SELECT = "id, facility_id, patient_id, suspect_product::text as suspect_product, reaction_description::text as reaction_description, onset_date::text as onset_date, serious::text as serious, seriousness_criterion::text as seriousness_criterion, causality::text as causality, rationale::text as rationale, regulator_ref::text as regulator_ref, submitted_on::text as submitted_on, outcome::text as outcome, causality_assessment_by::text as causality_assessment_by, replace(to_char(causality_assessment_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS.US'), ' ', 'T') || 'Z' as causality_assessment_at, regulator_submission_by::text as regulator_submission_by, replace(to_char(regulator_submission_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS.US'), ' ', 'T') || 'Z' as regulator_submission_at, closure_by::text as closure_by, replace(to_char(closure_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS.US'), ' ', 'T') || 'Z' as closure_at, status, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcVigilanceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Rec rec(ResultSet rs, int n) throws SQLException {
        Map<String, String> v = new LinkedHashMap<>();
        for (int i = 0; i < KEYS.length; i++) { String x = rs.getString(COLS[i]); if (x != null) v.put(KEYS[i], x); }
        return new Rec(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), v, Status.fromDb(rs.getString("status")), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static void facilityPredicate(StringBuilder sql, List<Object> args, Set<String> facilities) {
        if (facilities.contains(TenantContext.ALL_FACILITIES)) return;
        if (facilities.isEmpty()) { sql.append(" and false"); return; }
        sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")");
        args.addAll(facilities);
    }

    @Override
    public void insert(String t, Rec r) {
        StringBuilder cols = new StringBuilder("tenant_id, id, facility_id, patient_id, status, created_by, created_at, updated_at, version");
        StringBuilder marks = new StringBuilder("?, ?, ?, ?, ?, ?, ?, ?, 1");
        StringBuilder vcols = new StringBuilder(), vmarks = new StringBuilder();
        List<Object> vargs = new ArrayList<>();
        for (int i = 0; i < KEYS.length; i++) {
            String x = r.v().get(KEYS[i]);
            if (x == null) continue;
            vcols.append(", ").append(COLS[i]); vmarks.append(", ?").append(CASTS[i]); vargs.add(x);
        }
        List<Object> all = new ArrayList<>();
        all.add(t); all.add(r.id());
        all.add(r.facilityId());
        all.add(r.patientId());
        all.add(r.status().db()); all.add(r.createdBy()); all.add(ts(r.createdAt())); all.add(ts(r.updatedAt()));
        all.addAll(vargs);
        jdbc.update("insert into governance.vig_adr_report (" + cols + vcols + ") values (" + marks + vmarks + ")", all.toArray());
    }

    @Override
    public Optional<Rec> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + SELECT + " from governance.vig_adr_report where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcVigilanceRepository::rec, t, id).stream().findFirst();
    }

    @Override
    public boolean update(String t, Rec n, long expected) {
        StringBuilder set = new StringBuilder("status = ?, updated_at = ?, version = version + 1");
        List<Object> args = new ArrayList<>(List.of(n.status().db(), ts(n.updatedAt())));
        for (int i = 0; i < KEYS.length; i++) {
            set.append(", ").append(COLS[i]).append(" = ?").append(CASTS[i]);
            args.add(n.v().get(KEYS[i]));
        }
        args.add(t); args.add(n.id()); args.add(expected);
        return jdbc.update("update governance.vig_adr_report set " + set + " where tenant_id = ? and id = ? and version = ?", args.toArray()) == 1;
    }

    @Override
    public Page page(String t, Status status, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SELECT + " from governance.vig_adr_report where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        facilityPredicate(sql, args, facilities);
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Rec> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcVigilanceRepository::rec, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Rec last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public boolean exists(String t, Map<String, String> match) {
        StringBuilder sql = new StringBuilder("select count(*) from governance.vig_adr_report where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        for (Map.Entry<String, String> e : match.entrySet()) {
            int k = java.util.Arrays.asList(KEYS).indexOf(e.getKey());
            if (k < 0) throw new IllegalArgumentException(e.getKey());
            sql.append(" and ").append(COLS[k]).append(" = ?").append(CASTS[k]);
            args.add(e.getValue());
        }
        Integer c = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return c != null && c > 0;
    }

    @Override
    public List<Rec> dueOn(String t, String dateKey, List<Status> statuses, LocalDate asOf, Set<String> facilities, int limit) {
        int k = java.util.Arrays.asList(KEYS).indexOf(dateKey);
        if (k < 0) throw new IllegalArgumentException(dateKey);
        StringBuilder sql = new StringBuilder("select " + SELECT + " from governance.vig_adr_report where tenant_id = ? and status in (" + String.join(",", Collections.nCopies(statuses.size(), "?")) + ") and " + COLS[k] + " <= ?");
        List<Object> args = new ArrayList<>();
        args.add(t);
        statuses.forEach(s -> args.add(s.db()));
        args.add(java.sql.Date.valueOf(asOf));
        facilityPredicate(sql, args, facilities);
        sql.append(" order by ").append(COLS[k]).append(", id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcVigilanceRepository::rec, args.toArray());
    }
}
