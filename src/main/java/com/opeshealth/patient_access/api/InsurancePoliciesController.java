package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.api.PatientAccessDtos.*;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Typed insurance API (flag api.patient_access, default OFF). */
@RestController
@RequestMapping("/api/v1/patient-access/insurance-policies")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InsurancePoliciesController extends PatientAccessApi {
    private final InsuranceService service;

    public InsurancePoliciesController(InsuranceService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public PolicyPage listForPatient(@RequestParam(required = false) String patientId, @RequestParam(required = false) String facilityId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = (patientId == null || patientId.isBlank())
                ? service.listFacilityWide(gate(), facilityId, cursor, bounded(limit))
                : service.listForPatient(gate(), patientId, cursor, bounded(limit));
        return new PolicyPage(page.items().stream().map(PatientAccessDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PolicyView get(@PathVariable String id) {
        return PatientAccessDtos.view(service.get(gate(), id));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PolicyView enroll(@RequestBody PolicyInput in, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        var ctx = gate();
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new PatientAccessException(Kind.INVALID, "Idempotency-Key header is required");
        return PatientAccessDtos.view(service.enroll(ctx, in.patientId(), PatientAccessDtos.toDraft(in), idempotencyKey));
    }

    @PostMapping("/{id}/verify")
    public VerificationView verify(@PathVariable String id, @RequestBody(required = false) VerifyRequest in) {
        return PatientAccessDtos.view(service.verify(gate(), id, in == null ? null : in.offlineOverrideReason()));
    }

    @GetMapping("/{id}/verifications")
    public VerificationPage verifications(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.verifications(gate(), id, cursor, bounded(limit));
        return new VerificationPage(page.items().stream().map(PatientAccessDtos::view).toList(), page.nextCursor());
    }
}
