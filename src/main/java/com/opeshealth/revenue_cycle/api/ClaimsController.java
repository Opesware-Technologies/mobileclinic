package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.ClaimService;
import com.opeshealth.revenue_cycle.application.ClaimService.*;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Claims register (module 52), HL7 FHIR R4 Claim/ClaimResponse. Flag api.claims_register (default OFF => 404). Submission goes through the PayerConnector port (mock adapter only). */
@RestController
@RequestMapping("/api/v1/revenue-cycle/claims")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClaimsController {
    public record ClaimRequest(String patientId, String invoiceId, String type, String use, String priority, String insurerName, String policyId, List<DiagnosisIn> diagnoses, List<ItemIn> items) {}
    public record ClaimView(String id, String facilityId, String claimNumber, String patientId, String invoiceId, String status, String type, String use, String priority, String insurerName, String policyId, long totalXaf,
                            Object diagnoses, Object items, String createdBy, String createdAt, long version) {}
    public record ResponseView(String id, String claimId, String status, String outcome, String disposition, long paymentXaf, Object adjudication, String source, String recordedBy, String createdAt) {}
    public record CloseRequest(String status) {}

    private final ClaimService service;
    private final TenantFeatureFlags flags;
    private final tools.jackson.databind.json.JsonMapper json = tools.jackson.databind.json.JsonMapper.builder().build();

    public ClaimsController(ClaimService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.claims_register")) throw new RevenueException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private ClaimView view(Claim c) {
        return new ClaimView(c.id(), c.facilityId(), c.claimNumber(), c.patientId(), c.invoiceId(), c.status(), c.type(), c.use(), c.priority(), c.insurerName(), c.policyId(), c.totalXaf(), json.readTree(c.diagnosesJson()), json.readTree(c.itemsJson()),
                c.createdBy(), c.createdAt().toString(), c.version());
    }

    private ResponseView view(ClaimResponse r) {
        return new ResponseView(r.id(), r.claimId(), r.status(), r.outcome(), r.disposition(), r.paymentXaf(), json.readTree(r.adjudicationJson()), r.source(), r.recordedBy(), r.createdAt().toString());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView create(@RequestBody ClaimRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (key == null || key.isBlank()) throw new RevenueException(Kind.INVALID, "Idempotency-Key header is required");
        return view(service.create(ctx, new ClaimIn(in.patientId(), in.invoiceId(), in.type(), in.use(), in.priority(), in.insurerName(), in.policyId(), in.diagnoses(), in.items()), key));
    }

    @GetMapping
    public List<ClaimView> list(@RequestParam(required = false) String patientId, @RequestParam(defaultValue = "50") int limit) { return service.list(gate(), patientId, limit).stream().map(this::view).toList(); }

    @GetMapping("/{id}")
    public ClaimView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/{id}/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseView submit(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.submit(gate(), id, ifMatch)); }

    @PostMapping("/{id}/closure")
    public ClaimView close(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody CloseRequest in) { return view(service.close(gate(), id, ifMatch, in.status())); }

    @GetMapping("/{id}/responses")
    public List<ResponseView> responses(@PathVariable String id) { return service.responses(gate(), id).stream().map(this::view).toList(); }

    @GetMapping(value = "/{id}/fhir", produces = "application/fhir+json")
    public Map<String, Object> fhirClaim(@PathVariable String id) { return service.fhirClaim(gate(), id); }

    @GetMapping(value = "/{id}/response/fhir", produces = "application/fhir+json")
    public Map<String, Object> fhirClaimResponse(@PathVariable String id) { return service.fhirClaimResponse(gate(), id); }
}
