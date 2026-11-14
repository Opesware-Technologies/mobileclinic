package com.opeshealth.platform.application;

import java.util.List;

/** Port: the ids of all tenants, for background jobs that must run once per tenant. Lists ids only; never exposes tenant data. */
public interface TenantDirectory {
    List<String> tenantIds();
}
