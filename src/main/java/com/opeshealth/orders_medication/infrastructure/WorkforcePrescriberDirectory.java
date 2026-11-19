package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.PrescriberDirectory;
import com.opeshealth.workforce.application.StaffDirectory;

/** Adapter over the workforce PUBLIC read-only staff directory (display name and title only). */
public class WorkforcePrescriberDirectory implements PrescriberDirectory {
    private final StaffDirectory staff;

    public WorkforcePrescriberDirectory(StaffDirectory staff) { this.staff = staff; }

    @Override
    public String prescriberName(String tenantId, String prescriberId) {
        if (staff == null) return null;
        return staff.displayJoined(tenantId, prescriberId).map(s -> s.title() == null ? s.displayName() : s.displayName() + ", " + s.title()).orElse(null);
    }
}
