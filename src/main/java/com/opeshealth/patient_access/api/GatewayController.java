package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.DuplicateMatcher;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/**
 * D1590: integration gateway contracts (flag api.patient_access, default OFF => 404; role checked before the body; admin manages nodes and records test runs).
 * Stores endpoint metadata only (secret_ref is a NAME, never a value). The server makes NO outbound call: MPI search and import compare against the local
 * registry with the existing duplicate rule (DuplicateMatcher); dispatch is configuration only.
 */
@RestController
@RequestMapping("/api/v1/patient-access/gateway")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class GatewayController extends PatientAccessApi {
    static final Set<String> KINDS = Set.of("mpi", "fhir", "hl7v2", "other");
    static final Set<String> OUTCOMES = Set.of("passed", "failed", "skipped");

    public record NodeInput(String name, String kind, String endpointUrl, String secretRef, Boolean enabled) {}
    public record NodeView(String id, String name, String kind, String endpointUrl, String secretRef, boolean enabled, long version, String updatedAt) {}
    public record TestRunInput(String outcome, String note) {}
    public record TestRunView(String id, String nodeId, String outcome, String note, String recordedBy, String recordedAt) {}
    public record MpiQuery(String nationalHealthId, String phone) {}
    public record MpiMatch(String patientId, String clinicNumber, String fullName, List<String> matchedFields) {}
    public record MpiImportResult(String status, List<MpiMatch> matches) {}

    private final JdbcTemplate jdbc;
    private final TenantScopedTransactions tx;
    private final Clock clock;
    @Autowired(required = false) private AuditRecorder audit = AuditRecorder.NONE;

    public GatewayController(TenantFeatureFlags flags, JdbcTemplate jdbc, TenantScopedTransactions tx, Clock clock) {
        super(flags);
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    private TenantContext admin() {
        TenantContext ctx = gate();
        if (!ctx.hasRole("admin")) throw new PatientAccessException(Kind.FORBIDDEN, "admin role required");
        return ctx;
    }

    private static NodeView node(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new NodeView(rs.getString("id"), rs.getString("name"), rs.getString("kind"), rs.getString("endpoint_url"), rs.getString("secret_ref"), rs.getBoolean("enabled"),
                rs.getLong("version"), rs.getTimestamp("updated_at").toInstant().toString());
    }

    private static void validate(NodeInput in) {
        if (in == null || in.name() == null || in.name().isBlank()) throw new PatientAccessException(Kind.INVALID, "name is required");
        if (in.kind() == null || !KINDS.contains(in.kind())) throw new PatientAccessException(Kind.INVALID, "kind must be one of mpi, fhir, hl7v2, other");
        if (in.endpointUrl() == null || !in.endpointUrl().startsWith("https://")) throw new PatientAccessException(Kind.INVALID, "endpointUrl must be https");
        if (in.endpointUrl().matches("(?s).*://[^/]*@.*")) throw new PatientAccessException(Kind.INVALID, "endpointUrl must not embed credentials");
    }

    @GetMapping("/nodes")
    public List<NodeView> list() {
        var ctx = admin();
        return tx.execute(ctx, () -> jdbc.query("select * from patient_access.gateway_node where tenant_id = ? order by name limit 200", GatewayController::node, ctx.tenantId()));
    }

    @PostMapping("/nodes")
    @ResponseStatus(HttpStatus.CREATED)
    public NodeView create(@RequestBody NodeInput in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = admin();
        if (key == null || key.isBlank()) throw new PatientAccessException(Kind.INVALID, "Idempotency-Key header is required");
        validate(in);
        String id = UUID.nameUUIDFromBytes((ctx.tenantId() + "|gwnode|" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return tx.execute(ctx, () -> {
            var now = Timestamp.from(clock.instant());
            jdbc.update("insert into patient_access.gateway_node (tenant_id, id, name, kind, endpoint_url, secret_ref, enabled, created_by, created_at, updated_at) values (?,?,?,?,?,?,?,?,?,?) "
                    + "on conflict (tenant_id, id) do nothing", ctx.tenantId(), id, in.name().trim(), in.kind(), in.endpointUrl(), in.secretRef(), Boolean.TRUE.equals(in.enabled()), ctx.actorId(), now, now);
            audit.record(ctx, null, "CONFIG_UPDATED", id, "Gateway node registered");
            return jdbc.queryForObject("select * from patient_access.gateway_node where tenant_id = ? and id = ?", GatewayController::node, ctx.tenantId(), id);
        });
    }

    @PutMapping("/nodes/{id}")
    public NodeView update(@PathVariable String id, @RequestBody NodeInput in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = admin();
        validate(in);
        long v;
        try { v = Long.parseLong(ifMatch == null ? "" : ifMatch.replace("\"", "").trim()); } catch (NumberFormatException e) { throw new PatientAccessException(Kind.INVALID, "If-Match version is required"); }
        return tx.execute(ctx, () -> {
            int n = jdbc.update("update patient_access.gateway_node set name=?, kind=?, endpoint_url=?, secret_ref=?, enabled=?, version=version+1, updated_at=? where tenant_id=? and id=? and version=?",
                    in.name().trim(), in.kind(), in.endpointUrl(), in.secretRef(), Boolean.TRUE.equals(in.enabled()), Timestamp.from(clock.instant()), ctx.tenantId(), id, v);
            if (n == 0) {
                boolean exists = !jdbc.queryForList("select 1 from patient_access.gateway_node where tenant_id=? and id=?", ctx.tenantId(), id).isEmpty();
                throw new PatientAccessException(exists ? Kind.VERSION_CONFLICT : Kind.NOT_FOUND, exists ? "version mismatch" : "node not found");
            }
            audit.record(ctx, null, "CONFIG_UPDATED", id, "Gateway node updated");
            return jdbc.queryForObject("select * from patient_access.gateway_node where tenant_id = ? and id = ?", GatewayController::node, ctx.tenantId(), id);
        });
    }

    @DeleteMapping("/nodes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = admin();
        long v;
        try { v = Long.parseLong(ifMatch == null ? "" : ifMatch.replace("\"", "").trim()); } catch (NumberFormatException e) { throw new PatientAccessException(Kind.INVALID, "If-Match version is required"); }
        tx.execute(ctx, () -> {
            try {
                if (jdbc.update("delete from patient_access.gateway_node where tenant_id=? and id=? and version=?", ctx.tenantId(), id, v) == 0) throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch or node not found");
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new PatientAccessException(Kind.VERSION_CONFLICT, "node has recorded test runs; disable it instead");
            }
            audit.record(ctx, null, "CONFIG_UPDATED", id, "Gateway node removed");
            return null;
        });
    }

    @PostMapping("/nodes/{id}/test-runs")
    @ResponseStatus(HttpStatus.CREATED)
    public TestRunView record(@PathVariable String id, @RequestBody TestRunInput in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = admin();
        if (key == null || key.isBlank()) throw new PatientAccessException(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null || in.outcome() == null || !OUTCOMES.contains(in.outcome())) throw new PatientAccessException(Kind.INVALID, "outcome must be passed, failed or skipped");
        String runId = UUID.nameUUIDFromBytes((ctx.tenantId() + "|gwrun|" + id + "|" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return tx.execute(ctx, () -> {
            if (jdbc.queryForList("select 1 from patient_access.gateway_node where tenant_id=? and id=?", ctx.tenantId(), id).isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "node not found");
            jdbc.update("insert into patient_access.interop_test_run (tenant_id, id, node_id, outcome, note, recorded_by, recorded_at) values (?,?,?,?,?,?,?) on conflict (tenant_id, id) do nothing",
                    ctx.tenantId(), runId, id, in.outcome(), in.note() == null ? null : in.note().substring(0, Math.min(500, in.note().length())), ctx.actorId(), Timestamp.from(clock.instant()));
            audit.record(ctx, null, "CONFIG_UPDATED", id, "Interop test run recorded " + runId);
            return jdbc.queryForObject("select * from patient_access.interop_test_run where tenant_id=? and id=?",
                    (rs, i) -> new TestRunView(rs.getString("id"), rs.getString("node_id"), rs.getString("outcome"), rs.getString("note"), rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant().toString()),
                    ctx.tenantId(), runId);
        });
    }

    @GetMapping("/nodes/{id}/test-runs")
    public List<TestRunView> runs(@PathVariable String id) {
        var ctx = admin();
        return tx.execute(ctx, () -> jdbc.query("select * from patient_access.interop_test_run where tenant_id=? and node_id=? order by recorded_at desc limit 100",
                (rs, i) -> new TestRunView(rs.getString("id"), rs.getString("node_id"), rs.getString("outcome"), rs.getString("note"), rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant().toString()),
                ctx.tenantId(), id));
    }

    private List<MpiMatch> localMatches(TenantContext ctx, MpiQuery q) {
        if (q == null || ((q.nationalHealthId() == null || q.nationalHealthId().isBlank()) && (q.phone() == null || q.phone().isBlank()))) throw new PatientAccessException(Kind.INVALID, "nationalHealthId or phone is required");
        return tx.execute(ctx, () -> jdbc.query("select id, clinic_number, full_name, national_health_id, phone from patient_access.patient where tenant_id = ? and archived_at is null "
                + "and ((coalesce(national_health_id,'') <> '' and national_health_id = ?) or (btrim(phone) <> '' and phone = ?)) order by id limit 50", (rs, i) ->
                new MpiMatch(rs.getString("id"), rs.getString("clinic_number"), rs.getString("full_name"),
                        DuplicateMatcher.matchedFields(rs.getString("national_health_id"), rs.getString("phone"), q.nationalHealthId(), q.phone())),
                ctx.tenantId(), q.nationalHealthId() == null ? "" : q.nationalHealthId(), q.phone() == null ? "" : q.phone()));
    }

    /** Contract: search the LOCAL registry with the existing duplicate rule. Nothing is sent to an external MPI. */
    @PostMapping("/mpi/search")
    public List<MpiMatch> search(@RequestBody MpiQuery q) { return localMatches(gate(), q); }

    /** Contract: reports whether an MPI patient would duplicate a local one ("duplicate") or is "new". Creates nothing; import dispatch is configuration only. */
    @PostMapping("/mpi/import-check")
    public MpiImportResult importCheck(@RequestBody MpiQuery q) {
        var m = localMatches(gate(), q);
        return new MpiImportResult(m.isEmpty() ? "new" : "duplicate", m);
    }
}
