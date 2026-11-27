package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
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

    /** Branded e-mails: emailTheme medicabria with an HTML and a text template for every Keycloak 26 base e-mail; SMTP without a password in git. */
    @Test
    void emailThemeAndSmtpServerWithoutPassword() throws Exception {
        JsonNode r = realm();
        assertThat(r.get("emailTheme").asText()).isEqualTo("medicabria");
        JsonNode smtp = r.get("smtpServer");
        assertThat(smtp.get("host").asText()).isEqualTo("smtp.hostinger.com");
        assertThat(smtp.get("port").asText()).isEqualTo("465");
        assertThat(smtp.get("ssl").asText()).isEqualTo("true");
        assertThat(smtp.get("auth").asText()).isEqualTo("true");
        assertThat(smtp.get("from").asText()).isEqualTo("medicabria@opeshealthsystems.com");
        assertThat(smtp.has("password")).as("the SMTP password is set by deploy/compose/scripts/enable-keycloak-email.sh, never in git").isFalse();
        Path theme = Path.of("config/keycloak/themes/medicabria/email");
        assertThat(Files.readString(theme.resolve("theme.properties"))).contains("parent=base").contains("locales=en,fr");
        List<String> templates = List.of("template", "password-reset", "email-verification", "email-verification-with-code", "executeActions",
                "email-update-confirmation", "identity-provider-link", "org-invite", "email-test", "event-login_error", "event-update_password",
                "event-update_totp", "event-remove_totp", "event-update_credential", "event-remove_credential",
                "event-user_disabled_by_temporary_lockout", "event-user_disabled_by_permanent_lockout");
        for (String t : templates) {
            String html = Files.readString(theme.resolve("html/" + t + ".ftl"));
            String text = Files.readString(theme.resolve("text/" + t + ".ftl"));
            assertThat(text).as("text/" + t).startsWith("<#ftl output_format=\"plainText\">");
            // user-controlled values are only ever printed through the HTML auto-escaping, never unescaped
            assertThat(html).as("html/" + t).doesNotContain("?no_esc").doesNotContain("noautoesc");
        }
        for (String lang : List.of("en", "fr")) {
            java.util.Properties p = new java.util.Properties();
            try (var in = Files.newBufferedReader(theme.resolve("messages/messages_" + lang + ".properties"), java.nio.charset.StandardCharsets.UTF_8)) { p.load(in); }
            for (String k : List.of("passwordResetSubject", "executeActionsSubject", "emailVerificationSubject", "emailUpdateConfirmationSubject",
                    "eventUpdatePasswordSubject", "eventUpdateTotpSubject", "eventRemoveTotpSubject", "securityIgnore", "requiredAction.CONFIGURE_TOTP"))
                assertThat(p.getProperty(k)).as(lang + " " + k).isNotBlank();
            // MessageFormat: a single apostrophe swallows the rest of the message
            p.forEach((k, v) -> assertThat(v.toString().replace("''", "")).as(lang + " " + k + " has a single apostrophe (write '')").doesNotContain("'"));
            for (String k : p.stringPropertyNames()) assertThat(new java.text.MessageFormat(p.getProperty(k)).getFormats()).as(lang + " " + k).isNotNull(); // pattern parses
        }
    }

    /** Native in-app sign-in broker: two CONFIDENTIAL server-side clients (secrets set by kcadm from the environment, never in git), no browser flow. */
    @Test
    void nativeSignInBrokerClientsAreConfidentialServerSideOnly() throws Exception {
        JsonNode r = realm();
        JsonNode broker = null, verify = null;
        for (JsonNode c : r.get("clients")) {
            if ("medicabria-native-broker".equals(c.get("clientId").asText())) broker = c;
            if ("medicabria-native-verify".equals(c.get("clientId").asText())) verify = c;
            // the app's public clients keep the password grant OFF (OAuth 2.1: no ROPC for public clients)
            if (c.path("publicClient").asBoolean(false)) assertThat(c.path("directAccessGrantsEnabled").asBoolean(false)).as(c.get("clientId").asText()).isFalse();
        }
        assertThat(broker).as("medicabria-native-broker").isNotNull();
        assertThat(broker.get("publicClient").asBoolean()).isFalse();
        assertThat(broker.get("clientAuthenticatorType").asText()).isEqualTo("client-secret");
        assertThat(broker.has("secret")).isFalse();
        assertThat(broker.get("standardFlowEnabled").asBoolean()).isFalse();
        assertThat(broker.get("implicitFlowEnabled").asBoolean()).isFalse();
        assertThat(broker.get("directAccessGrantsEnabled").asBoolean()).isTrue();
        assertThat(broker.get("serviceAccountsEnabled").asBoolean()).isTrue();   // identifier lookup only (view-users, query-users): no impersonation
        assertThat(broker.get("fullScopeAllowed").asBoolean()).isFalse();
        assertThat(broker.get("redirectUris")).isEmpty();
        assertThat(broker.get("defaultClientScopes").toString()).contains("opes-tenant");
        assertThat(Integer.parseInt(broker.at("/attributes/access.token.lifespan").asText())).isLessThanOrEqualTo(300);
        assertThat(Integer.parseInt(broker.at("/attributes/client.session.max.lifespan").asText())).isLessThanOrEqualTo(r.get("ssoSessionMaxLifespan").asInt());
        java.util.Set<String> mapped = new java.util.TreeSet<>();
        for (JsonNode m : r.get("scopeMappings")) if ("medicabria-native-broker".equals(m.path("client").asText())) m.get("roles").forEach(x -> mapped.add(x.asText()));
        // blocker of the PR #342 review: the broker secret must not be able to obtain administrator tokens
        assertThat(mapped).contains("clinician", "patient").doesNotContain("fhir_partner", "offline_access", "platform_admin", "saas_admin", "admin");
        assertThat(r.toString()).doesNotContain("token-exchange").doesNotContain("requested_subject").doesNotContain("impersonation\"");

        assertThat(verify).as("medicabria-native-verify").isNotNull();
        assertThat(verify.get("publicClient").asBoolean()).isFalse();
        assertThat(verify.has("secret")).isFalse();
        assertThat(verify.get("standardFlowEnabled").asBoolean()).isFalse();
        assertThat(verify.get("serviceAccountsEnabled").asBoolean()).isFalse();
        assertThat(verify.get("fullScopeAllowed").asBoolean()).isFalse();
        assertThat(verify.get("defaultClientScopes")).isEmpty();   // no audience opes-api: its tokens are useless against the API
        assertThat(Integer.parseInt(verify.at("/attributes/access.token.lifespan").asText())).isLessThanOrEqualTo(60);

        // the realm direct-grant flow is NOT replaced; the native flows are bound to their client only (authenticationFlowBindingOverrides.direct_grant)
        assertThat(r.has("directGrantFlow")).as("realm directGrantFlow stays the built-in one").isFalse();
        java.util.Map<String, JsonNode> flows = new java.util.HashMap<>();
        for (JsonNode f : r.get("authenticationFlows")) flows.put(f.get("alias").asText(), f);
        // bindings take flow ids (not importable by alias): the kcadm steps bind each native flow to its own client, and no other client is bound
        for (JsonNode c : r.get("clients")) assertThat(c.has("authenticationFlowBindingOverrides")).as(c.get("clientId").asText()).isFalse();
        for (String doc : List.of("config/keycloak/README.md", "docs/deploy/keycloak-changes/feat-native-auth.md")) {
            String d = Files.readString(Path.of(doc));
            assertThat(d).as(doc).contains("authenticationFlowBindingOverrides.direct_grant=$GRANT_FLOW").contains("authenticationFlowBindingOverrides.direct_grant=$CHECK_FLOW")
                    .doesNotContain("-s directGrantFlow=opes-native");
        }
        // broker flow: username, password, then OTP REQUIRED for every non-patient (staff) and for patients who configured one; the two branches are disjoint
        java.util.List<String> top = new java.util.ArrayList<>();
        flows.get("opes-native-direct-grant").get("authenticationExecutions").forEach(e -> top.add(e.path("authenticator").asText(e.path("flowAlias").asText()) + ":" + e.get("requirement").asText()));
        assertThat(top).containsExactly("direct-grant-validate-username:REQUIRED", "direct-grant-validate-password:REQUIRED",
                "opes-native-direct-grant staff-otp:CONDITIONAL", "opes-native-direct-grant otp:CONDITIONAL");
        String staff = flows.get("opes-native-direct-grant staff-otp").get("authenticationExecutions").toString();
        assertThat(staff).contains("conditional-user-role").contains("opes-mfa-unless-patient").contains("direct-grant-validate-otp").doesNotContain("conditional-user-configured");
        String patient = flows.get("opes-native-direct-grant otp").get("authenticationExecutions").toString();
        assertThat(patient).contains("opes-native-patient-role").contains("conditional-user-configured").contains("direct-grant-validate-otp");
        for (JsonNode c : r.get("authenticatorConfig")) {
            if ("opes-mfa-unless-patient".equals(c.get("alias").asText())) assertThat(c.at("/config/negate").asText()).isEqualTo("true");
            if ("opes-native-patient-role".equals(c.get("alias").asText())) assertThat(c.at("/config/condUserRole").asText() + c.at("/config/negate").asText()).isEqualTo("patientfalse");
        }
        for (String alias : List.of("opes-native-direct-grant staff-otp", "opes-native-direct-grant otp"))
            for (JsonNode e : flows.get(alias).get("authenticationExecutions"))
                if ("direct-grant-validate-otp".equals(e.path("authenticator").asText())) assertThat(e.path("authenticatorConfig").asText()).isEqualTo("opes-otp-amr");
        assertThat(flows.get("opes-native-password-check").get("authenticationExecutions").toString()).doesNotContain("otp");
        // staff keep Keycloak's CONFIGURE_TOTP required action (no enrolment with the password alone)
        assertThat(r.get("requiredActions").toString()).contains("CONFIGURE_TOTP");
    }
}
