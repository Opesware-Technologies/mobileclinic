package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.GatewayService;
import com.opeshealth.patient_access.application.GatewayService.ImportCheck;
import com.opeshealth.patient_access.application.GatewayService.MpiMatch;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.domain.GatewayNode;
import com.opeshealth.patient_access.domain.InteropTestRun;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * D1590: integration gateway contracts. Flag api.integration_gateway (default OFF => 404). The service checks the admin role before looking at any body or id.
 * Endpoint metadata only (no secrets); the server makes no outbound call.
 */
@RestController
@RequestMapping("/api/v1/patient-access/gateway")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class GatewayController extends PatientAccessApi {
    public static final String GATEWAY_FLAG = "api.integration_gateway";

    public record NodeInput(String name, String kind, String endpointUrl, String secretRef, Boolean enabled) {}
    public record NodeView(String id, String name, String kind, String endpointUrl, String secretRef, boolean enabled, long version, String updatedAt) {}
    public record TestRunInput(String outcome, String note) {}
    public record TestRunView(String id, String nodeId, String outcome, String note, String recordedBy, String recordedAt) {}
    public record MpiQuery(String nationalHealthId, String phone) {}

    private final GatewayService service;
    private final TenantFeatureFlags gatewayFlags;

    public GatewayController(GatewayService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
        this.gatewayFlags = flags;
    }

    @Override
    com.opeshealth.platform.domain.TenantContext gate() {
        var ctx = com.opeshealth.platform.application.TenantContextHolder.require();
        if (!gatewayFlags.isEnabled(ctx, GATEWAY_FLAG)) throw new PatientAccessException(PatientAccessException.Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static NodeView view(GatewayNode n) { return new NodeView(n.id(), n.name(), n.kind(), n.endpointUrl(), n.secretRef(), n.enabled(), n.version(), n.updatedAt().toString()); }

    private static TestRunView view(InteropTestRun r) { return new TestRunView(r.id(), r.nodeId(), r.outcome(), r.note(), r.recordedBy(), r.recordedAt().toString()); }

    static Long version(String ifMatch) {
        if (ifMatch == null) return null;
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { return null; }
    }

    @GetMapping("/nodes")
    public List<NodeView> list() { return service.list(gate()).stream().map(GatewayController::view).toList(); }

    @PostMapping("/nodes")
    @ResponseStatus(HttpStatus.CREATED)
    public NodeView create(@RequestBody NodeInput in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.create(ctx, in.name(), in.kind(), in.endpointUrl(), in.secretRef(), Boolean.TRUE.equals(in.enabled()), key));
    }

    @PutMapping("/nodes/{id}")
    public NodeView update(@PathVariable String id, @RequestBody NodeInput in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return view(service.update(gate(), id, in.name(), in.kind(), in.endpointUrl(), in.secretRef(), Boolean.TRUE.equals(in.enabled()), version(ifMatch)));
    }

    @DeleteMapping("/nodes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) { service.delete(gate(), id, version(ifMatch)); }

    @PostMapping("/nodes/{id}/test-runs")
    @ResponseStatus(HttpStatus.CREATED)
    public TestRunView record(@PathVariable String id, @RequestBody TestRunInput in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.recordRun(gate(), id, in.outcome(), in.note(), key));
    }

    @GetMapping("/nodes/{id}/test-runs")
    public List<TestRunView> runs(@PathVariable String id) { return service.runs(gate(), id).stream().map(GatewayController::view).toList(); }

    @PostMapping("/mpi/search")
    public List<MpiMatch> search(@RequestBody MpiQuery q) { return service.search(gate(), q.nationalHealthId(), q.phone()); }

    @PostMapping("/mpi/import-check")
    public ImportCheck importCheck(@RequestBody MpiQuery q) { return service.importCheck(gate(), q.nationalHealthId(), q.phone()); }
}
