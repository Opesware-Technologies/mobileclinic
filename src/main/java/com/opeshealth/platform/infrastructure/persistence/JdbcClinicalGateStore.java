package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.ClinicalGateService.Change;
import com.opeshealth.platform.application.ClinicalGateService.Page;
import com.opeshealth.platform.application.ClinicalGateService.State;
import com.opeshealth.platform.application.ClinicalGateService.Store;
import com.opeshealth.platform.domain.ClinicalGate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter of the clinical gate tables (RLS enforced by the surrounding tenant transaction; the tenant is also in every predicate). */
public class JdbcClinicalGateStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcClinicalGateStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final RowMapper<State> STATE = JdbcClinicalGateStore::map;

    private static State map(ResultSet rs, int n) throws SQLException {
        return new State(ClinicalGate.fromKey(rs.getString("gate")).orElseThrow(), rs.getBoolean("enabled"), rs.getString("signoff_reference"), rs.getString("policy_version"),
                rs.getString("changed_by"), rs.getTimestamp("changed_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public Optional<State> find(String tenantId, ClinicalGate gate) {
        return jdbc.query("select * from platform.clinical_gate where tenant_id = ? and gate = ?", STATE, tenantId, gate.key()).stream().findFirst();
    }

    @Override
    public List<State> all(String tenantId) { return jdbc.query("select * from platform.clinical_gate where tenant_id = ? order by gate", STATE, tenantId); }

    @Override
    public boolean save(String tenantId, State s, long expectedVersion) {
        if (expectedVersion == 0) {
            return jdbc.update("insert into platform.clinical_gate (tenant_id, gate, enabled, signoff_reference, policy_version, changed_by, changed_at, version) values (?,?,?,?,?,?,?,?) on conflict do nothing",
                    tenantId, s.gate().key(), s.enabled(), s.signoffReference(), s.policyVersion(), s.changedBy(), Timestamp.from(s.changedAt()), s.version()) == 1;
        }
        return jdbc.update("update platform.clinical_gate set enabled = ?, signoff_reference = ?, policy_version = ?, changed_by = ?, changed_at = ?, version = ? where tenant_id = ? and gate = ? and version = ?",
                s.enabled(), s.signoffReference(), s.policyVersion(), s.changedBy(), Timestamp.from(s.changedAt()), s.version(), tenantId, s.gate().key(), expectedVersion) == 1;
    }

    @Override
    public void appendHistory(String tenantId, Change c) {
        jdbc.update("insert into platform.clinical_gate_history (tenant_id, id, gate, from_enabled, to_enabled, signoff_reference, policy_version, changed_by, changed_at) values (?,?,?,?,?,?,?,?,?)",
                tenantId, c.id(), c.gate().key(), c.fromEnabled(), c.toEnabled(), c.signoffReference(), c.policyVersion(), c.changedBy(), Timestamp.from(c.changedAt()));
    }

    @Override
    public Page<Change> history(String tenantId, String cursor, int limit) {
        // keyset on (changed_at, id) descending; cursor = "<epochMicros>|<id>"
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        String where = "where tenant_id = ?";
        if (cursor != null && !cursor.isBlank()) {
            String[] p = cursor.split("\\|", 2);
            if (p.length != 2) throw new IllegalArgumentException("bad cursor");
            long micros = Long.parseLong(p[0]);
            where += " and (changed_at, id) < (?, ?)";
            args.add(Timestamp.from(java.time.Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L), Math.floorMod(micros, 1_000_000L) * 1000)));
            args.add(p[1]);
        }
        args.add(limit + 1);
        List<Change> rows = jdbc.query("select * from platform.clinical_gate_history " + where + " order by changed_at desc, id desc limit ?", (rs, n) -> new Change(rs.getString("id"),
                ClinicalGate.fromKey(rs.getString("gate")).orElseThrow(), rs.getBoolean("from_enabled"), rs.getBoolean("to_enabled"), rs.getString("signoff_reference"), rs.getString("policy_version"),
                rs.getString("changed_by"), rs.getTimestamp("changed_at").toInstant()), args.toArray());
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Change last = rows.get(rows.size() - 1);
            var t = last.changedAt();
            next = (t.getEpochSecond() * 1_000_000L + t.getNano() / 1000) + "|" + last.id();
        }
        return new Page<>(rows, next);
    }
}
