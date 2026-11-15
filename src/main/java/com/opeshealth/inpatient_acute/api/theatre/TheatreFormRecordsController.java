package com.opeshealth.inpatient_acute.api.theatre;

import com.opeshealth.inpatient_acute.application.theatre.TheatreRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Theatre and anaesthesia form records (2.7). Gate: flag {@code api.theatre} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/inpatient-acute/theatre/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TheatreFormRecordsController extends ClinicalRecordResourceSupport {
    public TheatreFormRecordsController(@Qualifier("theatreRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, TheatreRecords.FLAG);
    }
}
