package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.RulePolicyService.Page;
import com.opeshealth.platform.application.RulePolicyService.Store;
import com.opeshealth.platform.application.RulePolicyService.Version;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** JDBC adapter of platform.rule_policy_version (RLS by the surrounding tenant transaction; the tenant is also in every predicate). */
public class JdbcRulePolicyStore implements Store {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcRulePolicyStore(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }

    private Version map(ResultSet rs, int n) throws SQLException {
        Map<String, Object> params = json.readValue(rs.getString("params"), new TypeReference<Map<String, Object>>() {});
        Timestamp decided = rs.getTimestamp("decided_at");
        return new Version(rs.getString("id"), rs.getString("family"), rs.getInt("version_no"), rs.getString("label"), rs.getString("signoff_reference"), rs.getTimestamp("effective_from").toInstant(),
                params, rs.getString("status"), rs.getString("maker"), rs.getTimestamp("proposed_at").toInstant(), rs.getString("checker"), decided == null ? null : decided.toInstant(), rs.getString("decision_note"));
    }

    private final RowMapper<Version> row = this::map;

    @Override
    public int latestVersionNo(String tenantId, String family) {
        return jdbc.queryForObject("select coalesce(max(version_no), 0) from platform.rule_policy_version where tenant_id = ? and family = ?", Integer.class, tenantId, family);
    }

    @Override
    public int pendingCount(String tenantId, String family) {
        return jdbc.queryForObject("select count(*) from platform.rule_policy_version where tenant_id = ? and family = ? and status = 'draft'", Integer.class, tenantId, family);
    }

    @Override
    public void insert(String tenantId, Version v) {
        jdbc.update("insert into platform.rule_policy_version (tenant_id, id, family, version_no, label, signoff_reference, effective_from, params, status, maker, proposed_at) values (?,?,?,?,?,?,?,?::jsonb,'draft',?,?)",
                tenantId, v.id(), v.family(), v.versionNo(), v.label(), v.signoffReference(), Timestamp.from(v.effectiveFrom()), json.writeValueAsString(v.params()), v.maker(), Timestamp.from(v.proposedAt()));
    }

    @Override
    public Optional<Version> find(String tenantId, String id, boolean forUpdate) {
        return jdbc.query("select * from platform.rule_policy_version where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), row, tenantId, id).stream().findFirst();
    }

    @Override
    public boolean decide(String tenantId, String id, String status, String checker, Instant at, String note) {
        return jdbc.update("update platform.rule_policy_version set status = ?, checker = ?, decided_at = ?, decision_note = ?, applied_ref = ? where tenant_id = ? and id = ? and status = 'draft'",
                status, checker, Timestamp.from(at), note, "approved".equals(status) ? id : null, tenantId, id) == 1;
    }

    @Override
    public Page<Version> page(String tenantId, String family, String cursor, int limit) {
        int before = cursor == null || cursor.isBlank() ? Integer.MAX_VALUE : Integer.parseInt(cursor);
        List<Version> rows = new ArrayList<>(jdbc.query("select * from platform.rule_policy_version where tenant_id = ? and family = ? and version_no < ? order by version_no desc limit ?", row, tenantId, family, before, limit + 1));
        String next = null;
        if (rows.size() > limit) { rows.remove(limit); next = String.valueOf(rows.get(limit - 1).versionNo()); }
        return new Page<>(rows, next);
    }

    @Override
    public Optional<Version> effective(String tenantId, String family, Instant at) {
        return jdbc.query("select * from platform.rule_policy_version where tenant_id = ? and family = ? and status = 'approved' and greatest(effective_from, decided_at) <= ? "
                + "order by greatest(effective_from, decided_at) desc, version_no desc limit 1", row, tenantId, family, Timestamp.from(at)).stream().findFirst();
    }
}
