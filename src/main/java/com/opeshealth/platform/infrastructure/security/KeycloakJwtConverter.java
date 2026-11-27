package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.domain.TenantContext;
import java.util.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Maps verified Keycloak JWT claims to authorities and a TenantContext. Unknown roles are dropped. */
public final class KeycloakJwtConverter {
    public static final Set<String> KNOWN_ROLES =
            Set.of("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner", "platform_admin",
                    "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");
    // platform_admin (control plane, D200) is deliberately NOT in STAFF: it carries no MFA flag until the owner decides its MFA policy (I6), so the
    // MFA-gated control-plane step (impersonation) stays unreachable. It is a realm role issued by the platform operator's identity setup, never a tenant claim.
    private static final Set<String> STAFF = Set.of("saas_admin", "research_officer", "admin", "clinician",
            "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");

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

    /** Fails closed: missing tenant_id claim throws. Staff without MFA claim get mfaVerified=false. */
    public static TenantContext toContext(Jwt jwt) {
        String tenant = jwt.getClaimAsString("tenant_id");
        if (tenant == null || tenant.isBlank()) throw new IllegalArgumentException("JWT has no tenant_id claim");
        List<String> fac = jwt.getClaimAsStringList("allowed_facility_ids");
        Set<String> facilities = fac == null ? Set.of() : new LinkedHashSet<>(fac);
        Set<String> roles = roles(jwt);
        boolean mfa = mfaVerified(jwt) && roles.stream().anyMatch(STAFF::contains);
        return new TenantContext(tenant, facilities, jwt.getSubject(), roles, mfa);
    }
}
