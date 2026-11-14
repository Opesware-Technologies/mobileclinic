package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;

/** Port to revenue_cycle's PUBLIC charge capture (never its tables). Idempotent on {@code sourceKey}. */
public interface ChargePort {
    enum Kind { MEDICATION, LAB_TEST, IMAGING, SERVICE, BED }

    record Charge(String patientId, Kind kind, List<String> refs, String description, int quantity, String sourceKey) {}
    record Posted(String invoiceId, boolean unpriced, boolean duplicate) {}

    Posted post(TenantContext ctx, Charge charge);
}
