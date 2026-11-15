package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;

/** Port: the ward categories (lower-case, e.g. icu) the clinic has configured; each one needs a priced bed tariff. Implemented over the inpatient_acute module's public application API. */
public interface WardCategoryDirectory {
    List<String> wardCategories(TenantContext ctx);
}
