package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.hospital_operations.application.ResourceDirectory;
import com.opeshealth.outpatient_clinical.application.ClinicDirectory;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.StaffDirectory;

/** Adapter over the workforce and hospital_operations PUBLIC read-only directories (display names only). */
public class DirectoryClinicDirectory implements ClinicDirectory {
    private final StaffDirectory staff;
    private final ResourceDirectory resources;

    public DirectoryClinicDirectory(StaffDirectory staff, ResourceDirectory resources) { this.staff = staff; this.resources = resources; }

    @Override
    public String clinicianName(TenantContext ctx, String providerId) {
        if (staff == null) return null;
        return staff.displayJoined(ctx.tenantId(), providerId).map(s -> s.title() == null ? s.displayName() : s.displayName() + ", " + s.title()).orElse(null);
    }

    @Override
    public String roomName(TenantContext ctx, String roomId) { return resources == null ? null : resources.nameJoined(ctx.tenantId(), roomId).orElse(null); }
}
