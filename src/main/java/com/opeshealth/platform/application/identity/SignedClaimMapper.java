package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tenant, facilities and roles from claims SIGNED by an issuer the owner controls (Keycloak: {@code tenant_id},
 * {@code allowed_facility_ids}, {@code realm_access.roles}, {@code amr}). Same rules as KeycloakJwtConverter (parity is tested);
 * a missing tenant claim fails closed. Never use this mapper with an issuer whose claims an end user can influence.
 */
public final class SignedClaimMapper implements IdentityClaimMapper {
    private final IdentityPolicy policy;

    public SignedClaimMapper(IdentityPolicy policy) { this.policy = policy; }

    @Override
    public TenantContext map(ExternalIdentity id) {
        Map<String, Object> c = id.claims();
        if (!(c.get("tenant_id") instanceof String tenant) || tenant.isBlank()) throw new IdentityException(Reason.NO_TENANT_CLAIM);
        Set<String> facilities = strings(c.get("allowed_facility_ids"));
        Object ra = c.get("realm_access");
        Set<String> roles = policy.effectiveRoles(tenant, ra instanceof Map<?, ?> m ? strings(m.get("roles")) : List.of());
        Set<String> amr = strings(c.get("amr"));
        boolean mfa = (amr.contains("otp") || amr.contains("mfa")) && IdentityPolicy.anyStaff(roles);
        return new TenantContext(tenant, facilities, id.subject(), roles, mfa);
    }

    private static Set<String> strings(Object o) {
        Set<String> out = new LinkedHashSet<>();
        if (o instanceof Collection<?> col) for (Object x : col) if (x instanceof String s) out.add(s);
        return out;
    }
}
