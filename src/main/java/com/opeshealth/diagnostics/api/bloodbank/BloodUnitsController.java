package com.opeshealth.diagnostics.api.bloodbank;

import com.opeshealth.diagnostics.application.bloodbank.BloodBankRecords;
import com.opeshealth.platform.api.ClinicalRecordResourceSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Blood unit (bag) register: unit number (reference, unique per tenant) plus answers; records only. Gate: flag {@code api.blood_bank} (404 when off), then role, then body (D512). */
@RestController
@RequestMapping("/api/v1/diagnostics/blood-bank/units")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BloodUnitsController extends ClinicalRecordResourceSupport {
    public BloodUnitsController(@Qualifier("bloodUnitService") ClinicalRecordService service, TenantFeatureFlags flags) {
        super(service, flags, BloodBankRecords.FLAG);
    }
}
