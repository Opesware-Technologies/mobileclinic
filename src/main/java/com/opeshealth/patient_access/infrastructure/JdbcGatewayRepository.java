package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.GatewayRepository;
import com.opeshealth.patient_access.domain.GatewayNode;
import com.opeshealth.patient_access.domain.InteropTestRun;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcGatewayRepository implements GatewayRepository {
    private static final RowMapper<GatewayNode> NODE = (rs, i) -> new GatewayNode(rs.getString("id"), rs.getString("name"), rs.getString("kind"), rs.getString("endpoint_url"),
            rs.getString("secret_ref"), rs.getBoolean("enabled"), rs.getLong("version"), rs.getTimestamp("updated_at").toInstant());
    private static final RowMapper<InteropTestRun> RUN = (rs, i) -> new InteropTestRun(rs.getString("id"), rs.getString("node_id"), rs.getString("outcome"), rs.getString("note"),
            rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcGatewayRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insertNode(String t, String id, GatewayNode n, String actor, Instant at) {
        jdbc.update("insert into patient_access.gateway_node (tenant_id, id, name, kind, endpoint_url, secret_ref, enabled, created_by, created_at, updated_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, id, n.name(), n.kind(), n.endpointUrl(), n.secretRef(), n.enabled(), actor, Timestamp.from(at), Timestamp.from(at));
    }

    @Override
    public Optional<GatewayNode> findNode(String t, String id) {
        return jdbc.query("select * from patient_access.gateway_node where tenant_id = ? and id = ?", NODE, t, id).stream().findFirst();
    }

    @Override
    public List<GatewayNode> listNodes(String t, int limit) {
        return jdbc.query("select * from patient_access.gateway_node where tenant_id = ? order by name limit ?", NODE, t, limit);
    }

    @Override
    public boolean updateNode(String t, String id, GatewayNode n, long v, Instant at) {
        return jdbc.update("update patient_access.gateway_node set name=?, kind=?, endpoint_url=?, secret_ref=?, enabled=?, version=version+1, updated_at=? where tenant_id=? and id=? and version=?",
                n.name(), n.kind(), n.endpointUrl(), n.secretRef(), n.enabled(), Timestamp.from(at), t, id, v) > 0;
    }

    @Override
    public boolean deleteNode(String t, String id, long v) {
        return jdbc.update("delete from patient_access.gateway_node where tenant_id=? and id=? and version=?", t, id, v) > 0;
    }

    @Override
    public void insertRun(String t, InteropTestRun r) {
        jdbc.update("insert into patient_access.interop_test_run (tenant_id, id, node_id, outcome, note, recorded_by, recorded_at) values (?,?,?,?,?,?,?)",
                t, r.id(), r.nodeId(), r.outcome(), r.note(), r.recordedBy(), Timestamp.from(r.recordedAt()));
    }

    @Override
    public Optional<InteropTestRun> findRun(String t, String id) {
        return jdbc.query("select * from patient_access.interop_test_run where tenant_id=? and id=?", RUN, t, id).stream().findFirst();
    }

    @Override
    public List<InteropTestRun> listRuns(String t, String nodeId, int limit) {
        return jdbc.query("select * from patient_access.interop_test_run where tenant_id=? and node_id=? order by recorded_at desc, id limit ?", RUN, t, nodeId, limit);
    }

    @Override
    public List<Match> findMatches(String t, java.util.Set<String> scope, String nhid, String phone, int limit) {
        List<Object> args = new java.util.ArrayList<>(List.of(t, nhid, phone));
        String facility;
        if (scope.contains(com.opeshealth.platform.domain.TenantContext.ALL_FACILITIES)) facility = "true";
        else if (scope.isEmpty()) facility = "facility_id is null";
        else {
            args.addAll(scope);
            facility = "(facility_id is null or facility_id in (" + String.join(",", java.util.Collections.nCopies(scope.size(), "?")) + "))";
        }
        args.add(limit);
        return jdbc.query("select id, facility_id, clinic_number, full_name, national_health_id, phone from patient_access.patient where tenant_id = ? and archived_at is null "
                + "and ((coalesce(national_health_id,'') <> '' and national_health_id = ?) or (btrim(phone) <> '' and phone = ?)) and " + facility + " order by id limit ?",
                (rs, i) -> new Match(rs.getString("id"), rs.getString("facility_id"), rs.getString("clinic_number"), rs.getString("full_name"), rs.getString("national_health_id"), rs.getString("phone")),
                args.toArray());
    }
}
