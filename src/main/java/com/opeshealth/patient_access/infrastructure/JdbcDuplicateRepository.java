package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.DuplicateRepository;
import com.opeshealth.patient_access.domain.DuplicateMatcher;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter. Every statement filters by tenant explicitly AND runs under RLS; facility scope is applied to BOTH patients of a pair. */
public class JdbcDuplicateRepository implements DuplicateRepository {
    private final JdbcTemplate jdbc;

    public JdbcDuplicateRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** SQL predicate that the patient aliased {@code alias} is inside the scope (organisation-wide patients are always visible). */
    private static String scopeSql(String alias, Set<String> scope, List<Object> args) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return "true";
        if (scope.isEmpty()) return alias + ".facility_id is null";
        args.addAll(scope);
        return "(" + alias + ".facility_id is null or " + alias + ".facility_id in (" + String.join(",", Collections.nCopies(scope.size(), "?")) + "))";
    }

    @Override
    public List<Candidate> candidates(String tenantId, Set<String> scope, String afterA, String afterB, int limit) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(tenantId);
        StringBuilder sql = new StringBuilder("select a.id aid, a.facility_id afac, a.clinic_number anum, a.full_name aname, a.national_health_id anhid, a.phone aphone, "
                + "b.id bid, b.facility_id bfac, b.clinic_number bnum, b.full_name bname, b.national_health_id bnhid, b.phone bphone "
                + "from patient_access.patient a join patient_access.patient b on b.tenant_id = ? and a.id < b.id "
                + "where a.tenant_id = ? and a.archived_at is null and b.archived_at is null "
                + "and ((coalesce(a.national_health_id, '') <> '' and a.national_health_id = b.national_health_id) or (btrim(a.phone) <> '' and a.phone = b.phone)) and ");
        sql.append(scopeSql("a", scope, args)).append(" and ").append(scopeSql("b", scope, args));
        if (afterA != null) {
            sql.append(" and (a.id, b.id) > (?, ?)");
            args.add(afterA);
            args.add(afterB);
        }
        sql.append(" order by a.id, b.id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, i) -> new Candidate(
                new Side(rs.getString("aid"), rs.getString("afac"), rs.getString("anum"), rs.getString("aname")),
                new Side(rs.getString("bid"), rs.getString("bfac"), rs.getString("bnum"), rs.getString("bname")),
                DuplicateMatcher.matchedFields(rs.getString("anhid"), rs.getString("aphone"), rs.getString("bnhid"), rs.getString("bphone"))), args.toArray());
    }

    private static final String REQ_SELECT = "select r.id, r.facility_id, r.matched_fields, r.reason, r.requested_by, r.requested_at, "
            + "pa.id aid, pa.facility_id afac, pa.clinic_number anum, pa.full_name aname, pb.id bid, pb.facility_id bfac, pb.clinic_number bnum, pb.full_name bname, "
            + "d.decision, d.decided_by, d.decided_at, d.note "
            + "from patient_access.merge_request r "
            + "join patient_access.patient pa on pa.tenant_id = r.tenant_id and pa.id = r.patient_a_id "
            + "join patient_access.patient pb on pb.tenant_id = r.tenant_id and pb.id = r.patient_b_id "
            + "left join patient_access.merge_request_decision d on d.tenant_id = r.tenant_id and d.request_id = r.id ";

    private Request map(ResultSet rs) throws SQLException {
        Array arr = rs.getArray("matched_fields");
        List<String> fields = List.of((String[]) arr.getArray());
        String decision = rs.getString("decision");
        Timestamp decidedAt = rs.getTimestamp("decided_at");
        return new Request(rs.getString("id"), rs.getString("facility_id"),
                new Side(rs.getString("aid"), rs.getString("afac"), rs.getString("anum"), rs.getString("aname")),
                new Side(rs.getString("bid"), rs.getString("bfac"), rs.getString("bnum"), rs.getString("bname")),
                fields, rs.getString("reason"), rs.getString("requested_by"), rs.getTimestamp("requested_at").toInstant(),
                decision == null ? "pending_review" : decision, rs.getString("decided_by"), decidedAt == null ? null : decidedAt.toInstant(), rs.getString("note"));
    }

    @Override
    public Optional<Request> findRequest(String tenantId, String id) {
        return jdbc.query(REQ_SELECT + "where r.tenant_id = ? and r.id = ?", (rs, i) -> map(rs), tenantId, id).stream().findFirst();
    }

    @Override
    public boolean insertRequest(String tenantId, String id, String facilityId, String a, String b, List<String> fields, String reason, String actor, Instant at) {
        try {
            jdbc.update(con -> {
                var ps = con.prepareStatement("insert into patient_access.merge_request (tenant_id, id, facility_id, patient_a_id, patient_b_id, matched_fields, reason, requested_by, requested_at) "
                        + "values (?,?,?,?,?,?,?,?,?)");
                ps.setString(1, tenantId);
                ps.setString(2, id);
                ps.setString(3, facilityId);
                ps.setString(4, a);
                ps.setString(5, b);
                ps.setArray(6, con.createArrayOf("text", fields.toArray()));
                ps.setString(7, reason);
                ps.setString(8, actor);
                ps.setTimestamp(9, Timestamp.from(at));
                return ps;
            });
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public boolean insertDecision(String tenantId, String requestId, String decision, String actor, String note, Instant at) {
        try {
            jdbc.update("insert into patient_access.merge_request_decision (tenant_id, request_id, decision, decided_by, decided_at, note) values (?,?,?,?,?,?)",
                    tenantId, requestId, decision, actor, Timestamp.from(at), note);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public List<Request> listRequests(String tenantId, Set<String> scope, String status, String afterId, int limit) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        StringBuilder sql = new StringBuilder(REQ_SELECT + "where r.tenant_id = ? and ");
        sql.append(scopeSql("pa", scope, args)).append(" and ").append(scopeSql("pb", scope, args));
        if (status != null) {
            if (status.equals("pending_review")) sql.append(" and d.request_id is null");
            else { sql.append(" and d.decision = ?"); args.add(status); }
        }
        if (afterId != null && !afterId.isBlank()) {
            sql.append(" and (r.requested_at, r.id) < (select requested_at, id from patient_access.merge_request where tenant_id = ? and id = ?)");
            args.add(tenantId);
            args.add(afterId);
        }
        sql.append(" order by r.requested_at desc, r.id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, i) -> map(rs), args.toArray());
    }

    @Override
    public void publish(String tenantId, String facilityId, String aggregateId, String type, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) "
                + "values (?, ?, ?, 'merge_request', ?, ?, ?::jsonb)", UUID.randomUUID(), tenantId, facilityId, aggregateId, type, payloadJson);
    }
}
