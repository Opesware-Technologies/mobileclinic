package com.opeshealth.diagnostics.api.bloodbank;

import com.opeshealth.diagnostics.application.bloodbank.BloodBankRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Blood bank forms (donor screening, deferral, group and cross-match slip, issue voucher, reaction investigation, discard log); patient optional for donor/discard forms. Gate: flag {@code api.blood_bank} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/diagnostics/blood-bank/form-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BloodBankFormRecordsController extends ClinicalRecordResourceSupport {
    public BloodBankFormRecordsController(@Qualifier("bloodBankRecordService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, BloodBankRecords.FLAG);
    }
}
