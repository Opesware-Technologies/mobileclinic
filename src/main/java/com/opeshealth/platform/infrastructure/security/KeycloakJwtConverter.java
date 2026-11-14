package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.domain.TenantContext;
import java.util.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Maps verified Keycloak JWT claims to authorities and a TenantContext. Unknown roles are dropped. */
public final class KeycloakJwtConverter {
    public static final Set<String> KNOWN_ROLES =
            Set.of("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner");
    private static final Set<String> STAFF = Set.of("saas_admin", "research_officer", "admin", "clinician");

    private KeycloakJwtConverter() {}

    @SuppressWarnings("unchecked")
    public static Set<String> roles(Jwt jwt) {
        Map<String, Object> ra = jwt.getClaim("realm_access");
        Set<String> out = new LinkedHashSet<>();
        if (ra != null && ra.get("roles") instanceof Collection<?> c) {
            for (Object o : c) if (o instanceof String s && KNOWN_ROLES.contains(s)) out.add(s);
        }
        return out;
    }

    public static List<GrantedAuthority> authorities(Jwt jwt) {
        List<GrantedAuthority> l = new ArrayList<>();
        for (String r : roles(jwt)) l.add(new SimpleGrantedAuthority("ROLE_" + r));
        return l;
    }

    public static boolean mfaVerified(Jwt jwt) {
        List<String> amr = jwt.getClaimAsStringList("amr");
        return amr != null && (amr.contains("otp") || amr.contains("mfa"));
    }

    /** Control-plane role (blocker I6). Never in KNOWN_ROLES: it is honoured only for the configured platform tenant, see toContext(jwt, tenant). */
    public static final String PLATFORM_ADMIN = "platform_admin";

    /** Fails closed: missing tenant_id claim throws. Staff without MFA claim get mfaVerified=false. platform_admin is always dropped. */
    public static TenantContext toContext(Jwt jwt) { return toContext(jwt, null); }

    /**
     * Same, and additionally keeps the realm role {@code platform_admin} when (and only when) the token's tenant is
     * {@code platformAdminTenantId} (opes.security.identity.platform-admin-tenant-id; null/blank = never). A tenant realm that hands
     * out a role named platform_admin therefore gains nothing.
     */
    @SuppressWarnings("unchecked")
    public static TenantContext toContext(Jwt jwt, String platformAdminTenantId) {
        String tenant = jwt.getClaimAsString("tenant_id");
        if (tenant == null || tenant.isBlank()) throw new IllegalArgumentException("JWT has no tenant_id claim");
        List<String> fac = jwt.getClaimAsStringList("allowed_facility_ids");
        Set<String> facilities = fac == null ? Set.of() : new LinkedHashSet<>(fac);
        Set<String> roles = roles(jwt);
        if (platformAdminTenantId != null && !platformAdminTenantId.isBlank() && platformAdminTenantId.equals(tenant)
                && jwt.getClaim("realm_access") instanceof Map<?, ?> ra && ra.get("roles") instanceof Collection<?> c && c.contains(PLATFORM_ADMIN)) {
            roles = new LinkedHashSet<>(roles);
            roles.add(PLATFORM_ADMIN);
        }
        boolean mfa = mfaVerified(jwt) && roles.stream().anyMatch(r -> STAFF.contains(r) || PLATFORM_ADMIN.equals(r));
        return new TenantContext(tenant, facilities, jwt.getSubject(), roles, mfa);
    }
}
