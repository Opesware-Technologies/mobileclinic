package com.opeshealth.inpatient_acute.api.neonatal;

import com.opeshealth.inpatient_acute.application.neonatal.NeonatalRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Paediatric, newborn and NICU form records. Gate: flag {@code api.neonatal} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/inpatient-acute/neonatal/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NeonatalFormRecordsController extends ClinicalRecordResourceSupport {
    public NeonatalFormRecordsController(@Qualifier("neonatalRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, NeonatalRecords.FLAG);
    }
}
