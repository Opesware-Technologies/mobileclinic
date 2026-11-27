package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Maps a VERIFIED Firebase ID token to a TenantContext (D231). The tenant, facility scope and roles come only from custom claims
 * (tenant_id, allowed_facility_ids, roles), which can be set only by the server-side Admin SDK (a client cannot add or change them).
 * Fails closed: no tenant_id claim means no context. Unknown roles are dropped. MFA is true only when Firebase recorded a second factor.
 */
public final class FirebaseJwtConverter {
    private static final Set<String> STAFF = Set.of("saas_admin", "research_officer", "admin", "clinician",
            "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");   // feat/rbac-tightening: + ward_nurse; + pharmacy_assistant (missing here since feat/workspaces D6)

    private FirebaseJwtConverter() {}

    public static Set<String> roles(Jwt jwt) {
        Set<String> out = new LinkedHashSet<>();
        if (jwt.getClaim("roles") instanceof Collection<?> c) {
            for (Object o : c) if (o instanceof String s && KeycloakJwtConverter.KNOWN_ROLES.contains(s)) out.add(s);
        }
        return out;
    }

    public static List<GrantedAuthority> authorities(Jwt jwt) {
        List<GrantedAuthority> l = new ArrayList<>();
        for (String r : roles(jwt)) l.add(new SimpleGrantedAuthority("ROLE_" + r));
        return l;
    }

    public static boolean mfaVerified(Jwt jwt) {
        return jwt.getClaim("firebase") instanceof Map<?, ?> m && m.get("sign_in_second_factor") instanceof String s && !s.isBlank();
    }

    public static TenantContext toContext(Jwt jwt) {
        if (!(jwt.getClaim("tenant_id") instanceof String tenant) || tenant.isBlank()) throw new IllegalArgumentException("Firebase token has no tenant_id claim");
        List<String> fac = jwt.getClaimAsStringList("allowed_facility_ids");
        Set<String> facilities = fac == null ? Set.of() : new LinkedHashSet<>(fac);
        Set<String> roles = roles(jwt);
        boolean mfa = mfaVerified(jwt) && roles.stream().anyMatch(STAFF::contains);
        return new TenantContext(tenant, facilities, jwt.getSubject(), roles, mfa);
    }
}
