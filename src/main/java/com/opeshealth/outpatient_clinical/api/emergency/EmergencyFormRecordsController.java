package com.opeshealth.outpatient_clinical.api.emergency;

import com.opeshealth.outpatient_clinical.application.emergency.EmergencyRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Emergency department form records (2.4, ED parts; triage form excluded: module 5). Gate: flag {@code api.emergency} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/emergency/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyFormRecordsController extends ClinicalRecordResourceSupport {
    public EmergencyFormRecordsController(@Qualifier("emergencyRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, EmergencyRecords.FLAG);
    }
}
