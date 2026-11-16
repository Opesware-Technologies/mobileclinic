package com.opeshealth.specialties.api.maternity;

import com.opeshealth.specialties.application.maternity.MaternityRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Module 23 form records. Gate: flag {@code api.specialties} (404 when off), then role (403), then body; Idempotency-Key on create, If-Match on update. */
@RestController
@RequestMapping("/api/v1/specialties/maternity/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MaternityFormRecordsController extends ClinicalRecordResourceSupport {
    public MaternityFormRecordsController(@Qualifier("maternityRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, MaternityRecords.FLAG);
    }
}
