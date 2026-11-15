package com.opeshealth.inpatient_acute.api.theatre;

import com.opeshealth.inpatient_acute.application.theatre.TheatreRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Theatre case (booking to ward or home), forward-only flow from blueprint Part 3 module 22. Gate: flag {@code api.theatre} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/inpatient-acute/theatre/cases")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TheatreCasesController extends ClinicalRecordResourceSupport {
    public TheatreCasesController(@Qualifier("theatreCaseService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, TheatreRecords.FLAG);
    }

    @PostMapping("/{id}/transition")
    public RecordView transition(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        return doTransition(id, ifMatch, body);
    }
}
