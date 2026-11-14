package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.domain.TenantContext;

/** Port: decides tenant, facility scope and roles of a verified identity. Never reads anything the client controls. */
public interface IdentityClaimMapper {
    TenantContext map(ExternalIdentity identity);
}
