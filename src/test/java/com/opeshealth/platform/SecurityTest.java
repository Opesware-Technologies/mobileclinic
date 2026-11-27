package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.*;

import com.opeshealth.platform.application.StepUpMfaService;
import com.opeshealth.platform.infrastructure.security.*;
import java.time.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    private Jwt jwt(Map<String, Object> extra) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "none").subject("u1").claim("tenant_id", "ten_a");
        extra.forEach(b::claim);
        return b.build();
    }

    @Test
    void stepUpRoundTripAndBinding() {
        StepUpMfaService s = new StepUpMfaService(SECRET, Clock.fixed(T0, ZoneOffset.UTC), Duration.ofMinutes(15));
        String tok = s.issue("ten_a", "u1", "CLINICAL_PHI_EXPORT").token();
        assertThat(s.verify(tok, "ten_a", "u1", "CLINICAL_PHI_EXPORT")).isTrue();
        assertThat(s.verify(tok, "ten_b", "u1", "CLINICAL_PHI_EXPORT")).isFalse();
        assertThat(s.verify(tok, "ten_a", "u2", "CLINICAL_PHI_EXPORT")).isFalse();
        assertThat(s.verify(tok, "ten_a", "u1", "OTHER")).isFalse();
        assertThat(s.verify(tok + "x", "ten_a", "u1", "CLINICAL_PHI_EXPORT")).isFalse();
        assertThat(s.verify(null, "ten_a", "u1", "CLINICAL_PHI_EXPORT")).isFalse();
    }

    @Test
    void stepUpExpires() {
        StepUpMfaService s = new StepUpMfaService(SECRET, Clock.fixed(T0, ZoneOffset.UTC), Duration.ofMinutes(15));
        String tok = s.issue("ten_a", "u1", "S").token();
        StepUpMfaService later = new StepUpMfaService(SECRET, Clock.fixed(T0.plusSeconds(901), ZoneOffset.UTC), Duration.ofMinutes(15));
        assertThat(later.verify(tok, "ten_a", "u1", "S")).isFalse();
    }

    @Test
    void stepUpRejectsMissingOrWeakSecret() {
        assertThatThrownBy(() -> new StepUpMfaService(null, Clock.systemUTC(), Duration.ofMinutes(1)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new StepUpMfaService("short", Clock.systemUTC(), Duration.ofMinutes(1)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void converterDropsUnknownRolesAndRequiresTenant() {
        Jwt j = jwt(Map.of("realm_access", Map.of("roles", List.of("clinician", "root")),
                "allowed_facility_ids", List.of("f1"), "amr", List.of("otp")));
        assertThat(KeycloakJwtConverter.roles(j)).containsExactly("clinician");
        var ctx = KeycloakJwtConverter.toContext(j);
        assertThat(ctx.mfaVerified()).isTrue();
        assertThat(ctx.canAccessFacility("f1")).isTrue();
        assertThat(ctx.canAccessFacility("f2")).isFalse();
        Jwt noTenant = Jwt.withTokenValue("t").header("alg", "none").subject("u").claim("x", "y").build();
        assertThatThrownBy(() -> KeycloakJwtConverter.toContext(noTenant)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void platformAdminRealmRoleMapsToThatRoleOnlyAndOtherRolesAreUnchanged() {
        assertThat(KeycloakJwtConverter.KNOWN_ROLES).containsExactlyInAnyOrder("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner", "platform_admin",
                "triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor", "ward_nurse");   // feat/rbac-tightening: + ward_nurse; feat/audit-trail: + auditor; feat/workspaces D6: + pharmacy_assistant; D760: + the five desk roles; D831: + hr_payroll
        Jwt only = jwt(Map.of("realm_access", Map.of("roles", List.of("platform_admin")), "amr", List.of("otp")));
        assertThat(KeycloakJwtConverter.roles(only)).containsExactly("platform_admin");
        assertThat(KeycloakJwtConverter.authorities(only)).extracting(Object::toString).containsExactly("ROLE_platform_admin");
        // holding platform_admin grants no other role, and no other role grants platform_admin
        Jwt mixed = jwt(Map.of("realm_access", Map.of("roles", List.of("platform_admin", "clinician", "root", "platform_admin_x", "PLATFORM_ADMIN"))));
        assertThat(KeycloakJwtConverter.roles(mixed)).containsExactlyInAnyOrder("platform_admin", "clinician");
        for (String r : List.of("saas_admin", "admin", "clinician", "research_officer", "patient", "fhir_partner"))
            assertThat(KeycloakJwtConverter.roles(jwt(Map.of("realm_access", Map.of("roles", List.of(r)))))).containsExactly(r);
        assertThat(KeycloakJwtConverter.roles(jwt(Map.of("realm_access", Map.of("roles", List.of("root", "superuser", "platform"))))).isEmpty()).isTrue();
        // no MFA flag is granted to platform_admin (its MFA policy is an open owner decision)
        assertThat(KeycloakJwtConverter.toContext(only).mfaVerified()).isFalse();
    }

    @Test
    void patientNeverMfaStaffAndNoAmrMeansNoMfa() {
        assertThat(KeycloakJwtConverter.toContext(jwt(Map.of("realm_access", Map.of("roles", List.of("patient")),
                "amr", List.of("otp")))).mfaVerified()).isFalse();
        assertThat(KeycloakJwtConverter.toContext(jwt(Map.of("realm_access", Map.of("roles", List.of("admin")))))
                .mfaVerified()).isFalse();
    }

    @Test
    void headerAuthForbiddenInProduction() {
        assertThatThrownBy(() -> ProductionSecurityGuard.check(new SecurityProperties("keycloak", true, null, "production")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ProductionSecurityGuard.check(new SecurityProperties("keycloak", true, null, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> ProductionSecurityGuard.check(new SecurityProperties("disabled", true, null, "demo")))
                .doesNotThrowAnyException();
    }
}
