package com.opeshealth.outpatient_clinical.api.emergency;

import com.opeshealth.outpatient_clinical.application.emergency.EmergencyRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Emergency department visit (arrival to disposition), forward-only flow from blueprint Part 3 module 20 / 13.2. Gate: flag {@code api.emergency} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/emergency/visits")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyVisitsController extends ClinicalRecordResourceSupport {
    public EmergencyVisitsController(@Qualifier("emergencyVisitService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, EmergencyRecords.FLAG);
    }

    @PostMapping("/{id}/transition")
    public RecordView transition(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        return doTransition(id, ifMatch, body);
    }
}
