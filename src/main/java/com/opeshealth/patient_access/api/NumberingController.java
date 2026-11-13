package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.api.PatientAccessDtos.NumberingRequest;
import com.opeshealth.patient_access.api.PatientAccessDtos.NumberingView;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Clinic-number configuration per facility; {@code id} is a facility id or {@code default} for the tenant default. Update is admin only. */
@RestController
@RequestMapping("/api/v1/patient-access/numbering")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NumberingController extends PatientAccessApi {
    private final PatientService service;

    public NumberingController(PatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static String facility(String id) { return "default".equals(id) ? null : id; }

    @GetMapping("/{id}")
    public NumberingView get(@PathVariable String id) {
        var n = service.getNumbering(gate(), facility(id));
        return new NumberingView(n.prefix(), n.start());
    }

    @PutMapping("/{id}")
    public NumberingView update(@PathVariable String id, @RequestBody NumberingRequest in) {
        var n = service.updateNumbering(gate(), facility(id), in.prefix(), in.start());
        return new NumberingView(n.prefix(), n.start());
    }
}
