package com.opeshealth.inpatient_acute.api.criticalcare;

import com.opeshealth.inpatient_acute.application.criticalcare.CriticalCareRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Module 21 form records. Gate: flag {@code api.inpatient_acute} (404 when off), then role (403), then body; Idempotency-Key on create, If-Match on update. */
@RestController
@RequestMapping("/api/v1/inpatient-acute/critical-care/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CriticalCareFormRecordsController extends ClinicalRecordResourceSupport {
    public CriticalCareFormRecordsController(@Qualifier("criticalCareRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, CriticalCareRecords.FLAG);
    }
}
