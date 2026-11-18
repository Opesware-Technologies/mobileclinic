package com.opeshealth.specialty_pack.infrastructure;

import com.opeshealth.specialty_pack.application.SpecialtyPackRepository;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Assessment;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Checklist;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.RuleConfig;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Status;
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

/** JDBC adapter of specialties.specialty_pack_assessment and specialty_pack_rule_config. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcSpecialtyPackRepository implements SpecialtyPackRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, facility_id, module, rule_code, subject_ref, inputs, params_used, score, band, flags, details, rule_edition, status, recorded_by, recorded_at, reviewed_by, reviewed_at, review_note, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcSpecialtyPackRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static String json(Object o) {
        try { return JSON.writeValueAsString(o); } catch (Exception e) { throw new IllegalArgumentException("value is not serialisable"); }
    }

    private static Assessment row(ResultSet rs, int n) throws SQLException {
        try {
            Map<String, Object> inputs = JSON.readValue(rs.getString("inputs"), new TypeReference<Map<String, Object>>() {});
            Map<String, String> used = JSON.readValue(rs.getString("params_used"), new TypeReference<Map<String, String>>() {});
            List<String> flags = JSON.readValue(rs.getString("flags"), new TypeReference<List<String>>() {});
            Map<String, Object> details = JSON.readValue(rs.getString("details"), new TypeReference<Map<String, Object>>() {});
            BigDecimal score = rs.getBigDecimal("score");
            return new Assessment(rs.getString("id"), rs.getString("facility_id"), rs.getString("module"), rs.getString("rule_code"), rs.getString("subject_ref"), inputs, used, score, rs.getString("band"), flags, details,
                    rs.getString("rule_edition"), Status.fromDb(rs.getString("status")), rs.getString("recorded_by"), ts(rs, "recorded_at"), rs.getString("reviewed_by"), ts(rs, "reviewed_at"),
                    rs.getString("review_note"), ts(rs, "updated_at"), rs.getLong("version"));
        } catch (SQLException e) { throw e; } catch (Exception e) { throw new SQLException("bad stored assessment", e); }
    }

    private static RuleConfig cfg(ResultSet rs, int n) throws SQLException {
        try {
            return new RuleConfig(rs.getString("module"), rs.getString("rule_code"), JSON.readValue(rs.getString("params"), new TypeReference<Map<String, String>>() {}), rs.getString("updated_by"), ts(rs, "updated_at"), rs.getLong("version"));
        } catch (SQLException e) { throw e; } catch (Exception e) { throw new SQLException("bad stored configuration", e); }
    }

    @Override
    public void insert(String t, Assessment a) {
        jdbc.update("insert into specialties.specialty_pack_assessment (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?::jsonb,?::jsonb,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.facilityId(), a.module(), a.ruleCode(), a.subjectRef(), json(a.inputs()), json(a.paramsUsed()), a.score(), a.band(), json(a.flags()), json(a.details()), a.ruleEdition(), a.status().db(),
                a.recordedBy(), ts(a.recordedAt()), a.reviewedBy(), ts(a.reviewedAt()), a.reviewNote(), ts(a.updatedAt()), a.version());
    }

    @Override
    public Optional<Assessment> find(String t, String module, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from specialties.specialty_pack_assessment where tenant_id = ? and module = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcSpecialtyPackRepository::row, t, module, id).stream().findFirst();
    }

    @Override
    public boolean markReviewed(String t, Assessment n, long expectedVersion) {
        return jdbc.update("update specialties.specialty_pack_assessment set status = ?, reviewed_by = ?, reviewed_at = ?, review_note = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                n.status().db(), n.reviewedBy(), ts(n.reviewedAt()), n.reviewNote(), ts(n.updatedAt()), n.version(), t, n.id(), expectedVersion) == 1;
    }

    @Override
    public Page page(String t, String module, String ruleCode, Status status, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from specialties.specialty_pack_assessment where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (ruleCode != null) { sql.append(" and rule_code = ?"); args.add(ruleCode); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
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
        List<Assessment> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcSpecialtyPackRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Assessment last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.recordedAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public Optional<RuleConfig> findConfig(String t, String module, String ruleCode) {
        return jdbc.query("select module, rule_code, params, updated_by, updated_at, version from specialties.specialty_pack_rule_config where tenant_id = ? and module = ? and rule_code = ?",
                JdbcSpecialtyPackRepository::cfg, t, module, ruleCode).stream().findFirst();
    }

    @Override
    public List<RuleConfig> configs(String t, String module) {
        return jdbc.query("select module, rule_code, params, updated_by, updated_at, version from specialties.specialty_pack_rule_config where tenant_id = ? and module = ? order by rule_code",
                JdbcSpecialtyPackRepository::cfg, t, module);
    }

    @Override
    public boolean saveConfig(String t, RuleConfig n, long expectedVersion) {
        if (expectedVersion == 0)
            return jdbc.update("insert into specialties.specialty_pack_rule_config (tenant_id, module, rule_code, params, updated_by, updated_at, version) values (?,?,?,?::jsonb,?,?,?) on conflict do nothing",
                    t, n.module(), n.ruleCode(), json(n.params()), n.updatedBy(), ts(n.updatedAt()), n.version()) == 1;
        return jdbc.update("update specialties.specialty_pack_rule_config set params = ?::jsonb, updated_by = ?, updated_at = ?, version = ? where tenant_id = ? and module = ? and rule_code = ? and version = ?",
                json(n.params()), n.updatedBy(), ts(n.updatedAt()), n.version(), t, n.module(), n.ruleCode(), expectedVersion) == 1;
    }

    private static Checklist chk(ResultSet rs, int n) throws SQLException {
        try {
            return new Checklist(rs.getString("code"), rs.getString("protocol"), rs.getString("protocol_version"), JSON.readValue(rs.getString("definition"), new TypeReference<Map<String, Object>>() {}),
                    rs.getString("imported_by"), ts(rs, "imported_at"), rs.getLong("version"));
        } catch (SQLException e) { throw e; } catch (Exception e) { throw new SQLException("bad stored checklist", e); }
    }

    private static final String CHK = "code, protocol, protocol_version, definition, imported_by, imported_at, version";

    @Override
    public Optional<Checklist> findChecklist(String t, String code) {
        return jdbc.query("select " + CHK + " from specialties.specialty_pack_checklist where tenant_id = ? and code = ?", JdbcSpecialtyPackRepository::chk, t, code).stream().findFirst();
    }

    @Override
    public List<Checklist> checklists(String t) {
        return jdbc.query("select " + CHK + " from specialties.specialty_pack_checklist where tenant_id = ? order by code", JdbcSpecialtyPackRepository::chk, t);
    }

    @Override
    public boolean saveChecklist(String t, Checklist n, long expectedVersion) {
        if (expectedVersion == 0)
            return jdbc.update("insert into specialties.specialty_pack_checklist (tenant_id, " + CHK + ") values (?,?,?,?,?::jsonb,?,?,?) on conflict do nothing",
                    t, n.code(), n.protocol(), n.protocolVersion(), json(n.definition()), n.importedBy(), ts(n.importedAt()), n.version()) == 1;
        return jdbc.update("update specialties.specialty_pack_checklist set protocol = ?, protocol_version = ?, definition = ?::jsonb, imported_by = ?, imported_at = ?, version = ? where tenant_id = ? and code = ? and version = ?",
                n.protocol(), n.protocolVersion(), json(n.definition()), n.importedBy(), ts(n.importedAt()), n.version(), t, n.code(), expectedVersion) == 1;
    }
}
