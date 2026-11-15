package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.WardCategoryDirectory;
import java.util.List;

/** Adapter over the inpatient_acute module's PUBLIC application API only (InpatientService.wardCategories). */
public class InpatientWardCategories implements WardCategoryDirectory {
    private final InpatientService inpatient;

    public InpatientWardCategories(InpatientService inpatient) { this.inpatient = inpatient; }

    @Override
    public List<String> wardCategories(TenantContext ctx) { return inpatient.wardCategories(ctx); }
}
