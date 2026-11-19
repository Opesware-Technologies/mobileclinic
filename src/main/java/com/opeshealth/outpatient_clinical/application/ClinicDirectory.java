package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.platform.domain.TenantContext;

/** Port: display names only (clinician "Name, Title"; room / service point name). null when unknown. Called inside the tenant transaction. */
public interface ClinicDirectory {
    String clinicianName(TenantContext ctx, String providerId);
    String roomName(TenantContext ctx, String roomId);

    ClinicDirectory NONE = new ClinicDirectory() {
        public String clinicianName(TenantContext ctx, String providerId) { return null; }
        public String roomName(TenantContext ctx, String roomId) { return null; }
    };
}
