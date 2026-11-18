package com.opeshealth.diagnostics.api;

import static com.opeshealth.diagnostics.api.W3Body.*;

import com.opeshealth.diagnostics.api.DiagnosticsDtos.LabOrderView;
import com.opeshealth.diagnostics.api.DiagnosticsDtos.ResultDto;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.LabWorkflowService;
import com.opeshealth.diagnostics.application.W3DiagnosticsRepository.Escalation;
import com.opeshealth.diagnostics.application.W3Json;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * Lab release, corrections and critical escalation (D1052-D1055). Gate {@code lab_release_workflow} (default OFF => 403 FEATURE_NOT_ENABLED); role first, then gate,
 * then the body (raw text); Idempotency-Key and If-Match on every write.
 */
@RestController
@RequestMapping("/api/v1/diagnostics/lab-orders/{id}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LabWorkflowController extends DiagnosticsApi {
    public record VersionView(int versionNo, String kind, List<ResultDto> results, String interpretation, String reason, boolean hasCriticalResult, String signedBy, String signedAt) {}
    public record VersionList(List<VersionView> items) {}
    public record EscalationView(String id, int resultVersionNo, String recordedBy, String calledPersonName, String calledPersonRole, String method, String calledAt, boolean readBackConfirmed, String note, String recordedAt) {}
    public record EscalationList(List<EscalationView> items) {}
    public record WorkflowView(String releaseState, int resultVersion, boolean hasCriticalResult, boolean criticalAcknowledged, boolean accessionLegacy) {}

    private final LabWorkflowService service;

    public LabWorkflowController(LabWorkflowService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    @PostMapping("/release")
    public LabOrderView release(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx);
        return DiagnosticsDtos.view(service.release(ctx, id, W3Body.ifMatch(ifMatch), key));
    }

    @PostMapping("/corrections")
    public LabOrderView correct(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx);
        JsonNode b = body(raw);
        List<LabOrder.Result> rs = new ArrayList<>();
        JsonNode arr = b.get("results");
        if (arr != null && !arr.isNull()) {
            if (!arr.isArray()) throw new DiagnosticsException(Kind.INVALID, "results must be an array");
            for (JsonNode n : arr) {
                try {
                    rs.add(new LabOrder.Result(text(n, "parameter"), text(n, "value"), text(n, "unit"), text(n, "referenceRange"), parse(text(n, "flag"), LabOrder.Flag::fromDb, "flag")));
                } catch (LabOrder.DiagnosticsValidationException e) { throw new DiagnosticsException(Kind.INVALID, e.getMessage()); }
            }
        }
        return DiagnosticsDtos.view(service.correct(ctx, id, new LabWorkflowService.CorrectionInput(text(b, "kind"), text(b, "reason"), rs, text(b, "interpretation")), W3Body.ifMatch(ifMatch), key));
    }

    @GetMapping("/versions")
    public VersionList versions(@PathVariable String id) {
        return new VersionList(service.versions(gate(), id).stream().map(v -> new VersionView(v.versionNo(), v.kind(),
                W3Json.results(v.resultsJson()).stream().map(r -> new ResultDto(r.parameter(), r.value(), r.unit(), r.referenceRange(), r.flag() == null ? null : r.flag().db())).toList(),
                v.interpretation(), v.reason(), v.hasCritical(), v.signedBy(), v.signedAt().toString())).toList());
    }

    @PostMapping("/critical-escalations")
    @ResponseStatus(HttpStatus.CREATED)
    public EscalationView escalate(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx);
        JsonNode b = body(raw);
        return view(service.escalate(ctx, id, new LabWorkflowService.EscalationInput(text(b, "calledPersonName"), text(b, "calledPersonRole"), text(b, "method"), instant(b, "calledAt"), bool(b, "readBackConfirmed"), text(b, "note")), key));
    }

    @GetMapping("/critical-escalations")
    public EscalationList escalations(@PathVariable String id) { return new EscalationList(service.escalations(gate(), id).stream().map(LabWorkflowController::view).toList()); }

    @GetMapping("/workflow")
    public WorkflowView workflow(@PathVariable String id) {
        var s = service.state(gate(), id);
        return new WorkflowView(s.releaseState(), s.resultVersion(), s.hasCritical(), s.criticalAcknowledged(), s.accessionLegacy());
    }

    private static EscalationView view(Escalation e) {
        return new EscalationView(e.id(), e.resultVersionNo(), e.recordedBy(), e.calledPersonName(), e.calledPersonRole(), e.method(), e.calledAt().toString(), e.readBackConfirmed(), e.note(), e.recordedAt().toString());
    }
}
