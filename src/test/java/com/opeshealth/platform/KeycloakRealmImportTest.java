package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The realm import file (D1511) matches what the backend expects: role names, claim mappers, audience and the MFA flow. No secrets or users. */
class KeycloakRealmImportTest {
    private static JsonNode realm() throws Exception { return new ObjectMapper().readTree(Files.readString(Path.of("config/keycloak/opes-realm-export.json"))); }

    @Test
    void realmRolesEqualTheApplicationRoles() throws Exception {
        Set<String> roles = new HashSet<>();
        realm().at("/roles/realm").forEach(r -> roles.add(r.get("name").asText()));
        Set<String> expected = new HashSet<>(KeycloakJwtConverter.KNOWN_ROLES);
        expected.remove("platform_admin"); // blocker I6: never issued through this realm
        assertThat(roles).isEqualTo(expected);
    }

    @Test
    void claimAndAudienceMappersMatchTheConverter() throws Exception {
        JsonNode mappers = realm().at("/clientScopes/0/protocolMappers");
        Set<String> claims = new HashSet<>();
        mappers.forEach(m -> claims.add(m.at("/config/claim.name").asText(m.get("protocolMapper").asText())));
        assertThat(claims).contains("tenant_id", "allowed_facility_ids", "realm_access.roles", "oidc-audience-mapper");
        for (JsonNode m : mappers) {
            if ("allowed_facility_ids".equals(m.at("/config/claim.name").asText())) assertThat(m.at("/config/multivalued").asText()).isEqualTo("true");
            if ("oidc-audience-mapper".equals(m.get("protocolMapper").asText())) assertThat(m.at("/config/included.client.audience").asText()).isEqualTo("opes-api");
        }
        assertThat(realm().get("clients").findValuesAsText("clientId")).contains("opes-web", "opes-api");
        for (JsonNode c : realm().get("clients")) {
            if (!"opes-web".equals(c.get("clientId").asText())) continue;
            assertThat(c.get("publicClient").asBoolean()).isTrue(); // SPA: no client secret
            assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isFalse();
            assertThat(c.get("implicitFlowEnabled").asBoolean()).isFalse();
            assertThat(c.at("/attributes/pkce.code.challenge.method").asText()).isEqualTo("S256");
            c.get("redirectUris").forEach(u -> assertThat(u.asText()).startsWith("https://").doesNotContain("*")); // exact redirect URI, no wildcard
        }
        boolean mobile = false;
        for (JsonNode c : realm().get("clients")) {
            if (!"medicabria-mobile".equals(c.get("clientId").asText())) continue;
            mobile = true;
            assertThat(c.get("publicClient").asBoolean()).isTrue(); // native app: no client secret (RFC 8252)
            assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isFalse();
            assertThat(c.get("implicitFlowEnabled").asBoolean()).isFalse();
            assertThat(c.at("/attributes/pkce.code.challenge.method").asText()).isEqualTo("S256");
            assertThat(c.get("defaultClientScopes").toString()).contains("opes-tenant"); // audience opes-api + tenant claims
            // S-05: claimed https redirect (App Links / Universal Links) only, no custom scheme that another app could register
            assertThat(c.get("redirectUris")).hasSize(1);
            assertThat(c.get("redirectUris").get(0).asText()).isEqualTo("https://${OPES_DOMAIN}/app/auth");
            assertThat(c.at("/attributes/post.logout.redirect.uris").asText()).doesNotContain("://auth").doesNotContain("oauthredirect");
            // S-03: only the mapped realm roles reach the token; short client session lifetimes
            assertThat(c.get("fullScopeAllowed").asBoolean(true)).isFalse();
            assertThat(Integer.parseInt(c.at("/attributes/access.token.lifespan").asText())).isLessThanOrEqualTo(300);
            assertThat(Integer.parseInt(c.at("/attributes/client.session.idle.timeout").asText())).isLessThanOrEqualTo(realm().get("ssoSessionIdleTimeout").asInt());
            assertThat(Integer.parseInt(c.at("/attributes/client.session.max.lifespan").asText())).isLessThanOrEqualTo(realm().get("ssoSessionMaxLifespan").asInt());
        }
        assertThat(mobile).as("medicabria-mobile client").isTrue();
    }

    @Test
    void refreshTokensRotateWithReuseDetectionAndMobileScopeIsExplicit() throws Exception {
        JsonNode r = realm();
        assertThat(r.get("revokeRefreshToken").asBoolean()).isTrue();      // S-03: rotation (OAuth 2.0 Security BCP 4.14)
        assertThat(r.get("refreshTokenMaxReuse").asInt(-1)).isZero();       // a replayed refresh token is rejected and ends the session
        Set<String> mapped = new HashSet<>();
        boolean found = false;
        for (JsonNode m : r.get("scopeMappings")) {
            if (!"medicabria-mobile".equals(m.path("client").asText())) continue;
            found = true;
            m.get("roles").forEach(x -> mapped.add(x.asText()));
        }
        assertThat(found).as("scope mapping for medicabria-mobile").isTrue();
        Set<String> realmRoles = new HashSet<>();
        r.at("/roles/realm").forEach(x -> realmRoles.add(x.get("name").asText()));
        assertThat(realmRoles).containsAll(mapped);
        assertThat(mapped).contains("clinician", "triage_nurse", "pharmacist", "lab_technician", "admin", "patient")
                .doesNotContain("fhir_partner", "offline_access", "platform_admin");
    }

    @Test
    void mfaIsRequiredForEveryoneExceptPatients() throws Exception {
        JsonNode r = realm();
        assertThat(r.get("browserFlow").asText()).isEqualTo("opes-browser");
        JsonNode cfg = r.at("/authenticatorConfig/0/config");
        assertThat(cfg.get("condUserRole").asText()).isEqualTo("patient");
        assertThat(cfg.get("negate").asText()).isEqualTo("true");
        String flows = r.get("authenticationFlows").toString();
        assertThat(flows).contains("auth-otp-form").contains("conditional-user-role").contains("auth-username-password-form");
        assertThat(r.at("/requiredActions/0/alias").asText()).isEqualTo("CONFIGURE_TOTP");
        assertThat(r.get("registrationAllowed").asBoolean()).isFalse();
        assertThat(r.get("sslRequired").asText()).isEqualTo("external");
        assertThat(r.has("users")).isFalse(); // no users, no credentials in git
        assertThat(r.toString()).doesNotContain("\"secret\"").doesNotContain("\"password\"");
    }

    @Test
    void amrMapperAndOtpReferenceLetTheBackendSeeMfa() throws Exception {
        JsonNode r = realm();
        boolean mapper = false;
        for (JsonNode m : r.at("/clientScopes/0/protocolMappers")) {
            if ("oidc-amr-mapper".equals(m.get("protocolMapper").asText())) {
                mapper = true;
                assertThat(m.at("/config/access.token.claim").asText()).isEqualTo("true"); // the API reads the access token
            }
        }
        assertThat(mapper).as("amr protocol mapper in the opes-tenant scope").isTrue();
        // the OTP execution carries a reference so amr contains "otp" (KeycloakJwtConverter.mfaVerified accepts otp or mfa)
        String alias = null;
        for (JsonNode f : r.get("authenticationFlows")) {
            if (!"opes-browser mfa".equals(f.get("alias").asText())) continue;
            for (JsonNode e : f.get("authenticationExecutions")) if ("auth-otp-form".equals(e.path("authenticator").asText())) alias = e.path("authenticatorConfig").asText(null);
        }
        assertThat(alias).isNotNull();
        for (JsonNode c : r.get("authenticatorConfig")) if (alias.equals(c.get("alias").asText())) assertThat(c.at("/config/default.reference.value").asText()).isIn("otp", "mfa");
    }
}
