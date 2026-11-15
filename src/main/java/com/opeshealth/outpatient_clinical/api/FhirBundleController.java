package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** FHIR R4 transaction bundle export (D592; flag api.outpatient_clinical, default OFF => 404). Read-only; exactly one of encounterId / patientId. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/fhir-bundle")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FhirBundleController extends OutpatientApi {
    private final EncounterService service;

    public FhirBundleController(EncounterService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> export(@RequestParam(required = false) String encounterId, @RequestParam(required = false) String patientId) {
        return service.fhirBundle(gate(), encounterId, patientId);
    }
}
