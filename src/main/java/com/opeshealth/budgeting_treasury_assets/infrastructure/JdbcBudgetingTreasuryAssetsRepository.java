package com.opeshealth.budgeting_treasury_assets.infrastructure;

import com.opeshealth.budgeting_treasury_assets.application.BudgetingTreasuryAssetsRepository;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** JDBC adapter of revenue_cycle.budgeting_treasury_assets_assessment. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcBudgetingTreasuryAssetsRepository implements BudgetingTreasuryAssetsRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, facility_id, patient_id, instrument, inputs, score, band, flags, details, rule_edition, status, recorded_by, recorded_at, reviewed_by, reviewed_at, review_note, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcBudgetingTreasuryAssetsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static String json(Object o) {
        try { return JSON.writeValueAsString(o); } catch (Exception e) { throw new IllegalArgumentException("value is not serialisable"); }
    }

    private static Assessment row(ResultSet rs, int n) throws SQLException {
        try {
            Map<String, Object> inputs = JSON.readValue(rs.getString("inputs"), new TypeReference<Map<String, Object>>() {});
            List<String> flags = JSON.readValue(rs.getString("flags"), new TypeReference<List<String>>() {});
            Map<String, Object> details = JSON.readValue(rs.getString("details"), new TypeReference<Map<String, Object>>() {});
            BigDecimal score = rs.getBigDecimal("score");
            return new Assessment(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("instrument"), inputs, score, rs.getString("band"), flags, details,
                    rs.getString("rule_edition"), Status.fromDb(rs.getString("status")), rs.getString("recorded_by"), ts(rs, "recorded_at"), rs.getString("reviewed_by"), ts(rs, "reviewed_at"),
                    rs.getString("review_note"), ts(rs, "updated_at"), rs.getLong("version"));
        } catch (SQLException e) { throw e; } catch (Exception e) { throw new SQLException("bad stored assessment", e); }
    }

    @Override
    public void insert(String t, Assessment a) {
        jdbc.update("insert into revenue_cycle.budgeting_treasury_assets_assessment (tenant_id, " + COLS + ") values (?,?,?,?,?,?::jsonb,?,?,?::jsonb,?::jsonb,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.facilityId(), a.patientId(), a.instrument(), json(a.inputs()), a.score(), a.band(), json(a.flags()), json(a.details()), a.ruleEdition(), a.status().db(), a.recordedBy(),
                ts(a.recordedAt()), a.reviewedBy(), ts(a.reviewedAt()), a.reviewNote(), ts(a.updatedAt()), a.version());
    }

    @Override
    public Optional<Assessment> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from revenue_cycle.budgeting_treasury_assets_assessment where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcBudgetingTreasuryAssetsRepository::row, t, id).stream().findFirst();
    }

    @Override
    public boolean markReviewed(String t, Assessment n, long expectedVersion) {
        return jdbc.update("update revenue_cycle.budgeting_treasury_assets_assessment set status = ?, reviewed_by = ?, reviewed_at = ?, review_note = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                n.status().db(), n.reviewedBy(), ts(n.reviewedAt()), n.reviewNote(), ts(n.updatedAt()), n.version(), t, n.id(), expectedVersion) == 1;
    }

    @Override
    public Page page(String t, String instrument, Status status, String patientId, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from revenue_cycle.budgeting_treasury_assets_assessment where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (instrument != null) { sql.append(" and instrument = ?"); args.add(instrument); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (!facilities.contains(TenantContext.ALL_FACILITIES)) {
            if (facilities.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")"); args.addAll(facilities); }
        }
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (recorded_at, id) < (?, ?)");
        }
        sql.append(" order by recorded_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Assessment> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcBudgetingTreasuryAssetsRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Assessment last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.recordedAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }
}
