package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.hospital_operations.application.WorkflowConsumer;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.domain.TenantContext;
import java.net.URI;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * SaaS ONBOARDING REHEARSAL (D330-D339): what the platform operator does for a new clinic, end to end, on the REAL application with the REAL membership-enforced
 * identity bridge (opes.security.mode=firebase, claim-source=membership) and a FAKE identity provider (a key pair generated at run time behind the JWKS fetcher port:
 * no network, no real project, no real key). Every request carries a bearer token; nothing uses the test-only authentication shortcut of the other e2e classes.
 *
 * <pre>
 *  operator (platform_admin) -> prices + entitlements -> provisions clinic A -> flags in the runbook order -> first admin (D330)
 *  clinic A admin signs in -> staff memberships for every catalogue role -> clinic-number prefix MC -> register -> triage -> encounter (Rx, lab, imaging)
 *  -> worklist items -> dispense deducts stock -> administered treatment charges the invoice -> payment -> clinic B sees nothing
 *  -> suspend a user / suspend the tenant: refused on the NEXT request, restored on reactivation
 * </pre>
 *
 * Own tenants only (the operator tenant, clinic A, clinic B), all created here, so the class is independent of the others and of their order.
 * All data is synthetic. The facts this rehearsal CANNOT prove (a live identity provider, real credentials, a deployment) are listed in docs/SAAS_READINESS.md.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@org.springframework.boot.test.context.SpringBootTest(classes = E2eApp.class)
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Import({E2eFakes.class, OnboardingRehearsalE2eTest.FakeIdp.class})
class OnboardingRehearsalE2eTest {
    static final org.springframework.jdbc.core.JdbcTemplate OWNER = E2eBase.OWNER;
    static final List<String> MODULE_FLAGS = E2eBase.MODULE_FLAGS;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    static final String PROJECT = "synthetic-rehearsal-project";
    static final String OPS = "ten_9e_operator";
    static final String CA = "ten_9e_clinic_a";
    static final String CB = "ten_9e_clinic_b";
    static final String FAC_A = "fac_9e_a";
    static final String FAC_B = "fac_9e_b";
    static final String PLAN = "district-hospital-tier";
    static final String OPERATOR = "uid-9e-operator";
    static final String OPERATOR2 = "uid-9e-operator-2";   // the second platform admin who approves commercial changes (maker-checker, D1100)
    static final String OPS_ADMIN = "uid-9e-ops-admin";
    static final String ADMIN_A = "uid-9e-admin-a";
    static final String ADMIN_A2 = "uid-9e-admin-a2";   // the second admin who approves tariff proposals (maker-checker, D1080)
    static final String ADMIN_B = "uid-9e-admin-b";
    static final String DOCTOR = "uid-9e-staff-senior_doctor";

    static final RSAKey KEY = newKey("kid-9e-1");
    static final RSAKey OTHER_KEY = newKey("kid-9e-attacker");
    /** State handed from one ordered step to the next (the steps are one story). */
    static String lotId, patientId, rxItem, invoiceId;
    static long doctorVersion;

    static {
        // The platform OPERATOR's own tenant and people are the one thing that cannot come from the control plane (it IS the control plane): owner setup, as in the runbook.
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, 'Rehearsal operator') on conflict do nothing", OPS);
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, 'api.platform_admin', true) on conflict (tenant_id, flag) do update set enabled = true", OPS);
        for (String[] m : new String[][] {{OPERATOR, "platform_admin"}, {OPERATOR2, "platform_admin"}, {OPS_ADMIN, "admin"}})
            OWNER.update("insert into platform.user_memberships (tenant_id, subject_id, status, facility_ids, login_roles, created_at, created_by, updated_at, updated_by) "
                    + "values (?, ?, 'active', '{*}', ?::text[], now(), 'owner-setup', now(), 'owner-setup') on conflict do nothing", OPS, m[0], "{" + m[1] + "}");
    }

    /** This class's own application context (membership-enforced firebase bridge) on the same embedded database as the other e2e classes. */
    @DynamicPropertySource
    static void identityBridge(DynamicPropertyRegistry r) {
        E2eBase.commonProps(r);
        r.add("opes.security.mode", () -> "firebase");
        r.add("opes.security.firebase-project-id", () -> PROJECT);
        r.add("opes.security.identity.claim-source", () -> "membership");
        r.add("opes.security.identity.platform-admin-tenant-id", () -> OPS);
        r.add("opes.security.identity.blocked-tenant-statuses", () -> "deprovisioned,suspended");
    }

    // ---- the fake identity provider ---------------------------------------------------------------------------------------------------
    static RSAKey newKey(String kid) {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair p = g.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) p.getPublic()).privateKey((RSAPrivateKey) p.getPrivate()).keyID(kid).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).build();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    @TestConfiguration
    static class FakeIdp {
        /** Serves only the PUBLIC half of the synthetic key; the production fetcher (an HTTPS call to Google) is replaced, so no test touches the network. */
        @Bean @Primary
        JwksFetcher rehearsalJwksFetcher() {
            return new JwksFetcher() {
                @Override public String fetch(URI uri) { return new JWKSet(List.of(KEY.toPublicJWK())).toString(); }
            };
        }
    }

    static String token(RSAKey signer, String sub) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet c = new JWTClaimsSet.Builder().issuer("https://securetoken.google.com/" + PROJECT).audience(PROJECT).subject(sub).issueTime(Date.from(now.minusSeconds(10)))
                    .expirationTime(Date.from(now.plusSeconds(3000))).claim("auth_time", now.minusSeconds(600).getEpochSecond()).claim("user_id", sub)
                    .claim("firebase", Map.of("sign_in_provider", "google.com")).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signer.getKeyID()).build(), c);
            jwt.sign(new RSASSASigner(signer));
            return jwt.serialize();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** A request authenticated by a bearer token of the fake provider (a fresh token per request, as a real client refreshes it). */
    static RequestPostProcessor as(String sub) { return req -> { req.addHeader("Authorization", "Bearer " + token(KEY, sub)); return req; }; }

    @Autowired WorkflowConsumer consumer;

    private final RequestPostProcessor operator = as(OPERATOR);
    private final RequestPostProcessor adminA = as(ADMIN_A);
    private final RequestPostProcessor doctor = as(DOCTOR);
    private final TenantContext system = new TenantContext(CA, Set.of("*"), "system:workflow", Set.of(WorkflowConsumer.SYSTEM_ROLE), false);
    private static final String CP = "/api/v1/platform/control-plane";

    private ResultActions send(String method, String url, RequestPostProcessor who, String body, String idemKey) throws Exception {
        var r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), url);
        if (body != null) r.contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body);
        if (idemKey != null) r.header("Idempotency-Key", idemKey);
        if (who != null) r.with(who);
        return mvc.perform(r);
    }

    private ResultActions post(String url, RequestPostProcessor who, String body, String idemKey) throws Exception { return send("POST", url, who, body, idemKey); }

    private ResultActions get(String url, RequestPostProcessor who) throws Exception { return send("GET", url, who, null, null); }

    private static JsonNode json(ResultActions a) throws Exception { return E2eBase.json(a); }

    private static int owned(String sql, Object... args) { return E2eBase.owned(sql, args); }

    private ResultActions put(String url, RequestPostProcessor who, String body, String key) throws Exception { return send("PUT", url, who, body, key); }

    private static String provisionBody(String tenant, String facility, String code) {
        return "{\"tenantId\":\"" + tenant + "\",\"displayName\":\"Rehearsal clinic " + tenant + "\",\"demo\":false,\"facilityId\":\"" + facility + "\",\"facilityName\":\"Main site\","
                + "\"facilityLevel\":\"District Hospital\",\"legalEntity\":\"Synthetic Health SARL\",\"minsanteCode\":\"" + code + "\",\"category\":\"Integrated Health Centre (CSI)\","
                + "\"region\":\"Centre\",\"district\":\"Mfoundi\",\"address\":\"1 Synthetic Road\",\"adminEmail\":\"admin@example.invalid\",\"adminName\":\"Synthetic Admin\","
                + "\"bedCapacity\":10,\"activeModules\":[],\"planId\":\"" + PLAN + "\",\"status\":\"trial\",\"billingCycle\":\"monthly\"}";
    }

    private JsonNode items(String url, RequestPostProcessor who) throws Exception { return json(get(url, who).andExpect(status().isOk())).get("items"); }

    private JsonNode queue(String q) throws Exception { return items("/api/v1/hospital-operations/queues/" + q + "?patientId=" + patientId, doctor); }

    // =================================================================================================================================
    @Test @Order(1)
    void operatorConfiguresPlanAndProvisionsTwoClinics() throws Exception {
        // the identity bridge is the ONLY way in: no bearer, a forged signature, and a valid Google-style token without a membership all get nothing
        get(CP + "/plans", null).andExpect(status().isUnauthorized());
        get(CP + "/plans", req -> { req.addHeader("Authorization", "Bearer " + token(OTHER_KEY, OPERATOR)); return req; }).andExpect(status().isUnauthorized());
        get(CP + "/plans", as("uid-9e-stranger")).andExpect(status().isForbidden());
        // a clinic-style admin of the operator tenant is not a platform_admin
        get(CP + "/plans", as(OPS_ADMIN)).andExpect(status().isForbidden());

        // price (a SYNTHETIC fixture inside the default band) and entitlements of the plan; the plan includes only patient_access, the rest is switched through the flag admin
        // E2e classes share one database and other classes (e.g. the authorization-matrix harvest) may have changed the pricing settings: reset them to the
        // shipped V1791 defaults first so this rehearsal does not depend on class order (D522)
        put(CP + "/pricing-settings", operator, "{\"minMonthlyFeeXaf\":5000,\"maxMonthlyFeeXaf\":55000,\"quarterlyDiscountPct\":0,\"annualDiscountPct\":0,\"trialMonths\":3}", null).andExpect(status().isOk());
        JsonNode fee = json(put(CP + "/plans/" + PLAN + "/price", operator, "{\"monthlyFeeXaf\":10000}", null).andExpect(status().isAccepted()));   // D1100: a proposal
        post(CP + "/changes/" + fee.get("id").asString() + "/approve", operator, "{}", null).andExpect(status().isConflict());                          // the proposer cannot approve it
        post(CP + "/changes/" + fee.get("id").asString() + "/approve", as(OPERATOR2), "{}", null).andExpect(status().isOk());
        put(CP + "/plans/" + PLAN + "/entitlements", operator, "{\"maxBeds\":20,\"maxActiveStaffUsers\":25,\"maxFacilities\":1,\"apiModules\":[\"patient_access\"]}", null).andExpect(status().isOk());

        JsonNode a = json(post(CP + "/tenants", operator, provisionBody(CA, FAC_A, "MIN-9E-A"), null).andExpect(status().isCreated()));
        assertThat(a.get("tenantId").asString()).isEqualTo(CA);
        assertThat(a.get("status").asString()).isEqualTo("trial");
        assertThat(a.get("monthlyFeeXaf").asLong()).isEqualTo(10000);
        assertThat(a.get("facilityIds")).hasSize(1);
        json(post(CP + "/tenants", operator, provisionBody(CB, FAC_B, "MIN-9E-B"), null).andExpect(status().isCreated()));
        // the same tenant id twice is a conflict, never a second tenant
        post(CP + "/tenants", operator, provisionBody(CA, FAC_A, "MIN-9E-A2"), null).andExpect(status().isConflict());
        assertThat(json(get(CP + "/tenants/" + CA + "/invoice-preview", operator).andExpect(status().isOk())).get("invoice").get("amountDueXaf").asLong()).isEqualTo(10000);
        assertThat(json(get(CP + "/tenants/" + CA + "/health", operator).andExpect(status().isOk())).get("tenantId").asString()).isEqualTo(CA);
        // provisioning writes the platform audit chain
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'FACILITY_PROVISIONED'", OPS)).isEqualTo(2);
    }

    @Test @Order(2)
    void operatorSetsModuleFlagsInTheRunbookOrder() throws Exception {
        // runbook section 7: patient_access first (the plan already switched it on), then orders_medication, outpatient_clinical, diagnostics, inpatient_acute, revenue_cycle,
        // hospital_operations, governance. api.platform_admin is never switched on for a clinic.
        JsonNode before = json(get(CP + "/tenants/" + CA + "/api-flags", operator).andExpect(status().isOk())).get("flags");
        for (JsonNode f : before) assertThat(f.get("enabled").asBoolean()).as(f.get("module").asString()).isEqualTo(f.get("module").asString().equals("patient_access"));
        int n = 0;
        for (String m : List.of("patient_access", "orders_medication", "outpatient_clinical", "diagnostics", "inpatient_acute", "revenue_cycle", "hospital_operations", "governance")) {
            JsonNode r = json(put(CP + "/tenants/" + CA + "/api-flags/" + m, operator, "{\"enabled\":true}", "9e-flag-" + m).andExpect(status().isOk()));
            assertThat(r.at("/flag/enabled").asBoolean()).isTrue();
            n++;
        }
        // replay with the same key writes nothing more; an unknown module and a missing key are refused
        assertThat(json(put(CP + "/tenants/" + CA + "/api-flags/hospital_operations", operator, "{\"enabled\":true}", "9e-flag-hospital_operations").andExpect(status().isOk())).get("replayed").asBoolean()).isTrue();
        put(CP + "/tenants/" + CA + "/api-flags/not_a_module", operator, "{\"enabled\":true}", "9e-flag-bad").andExpect(status().isBadRequest());
        put(CP + "/tenants/" + CA + "/api-flags/governance", operator, "{\"enabled\":true}", null).andExpect(status().isBadRequest());
        E2eBase.enableClinicalGates(CA);   // W1: the clinical logic gates are default OFF; this clinic's clinical lead has signed (synthetic reference), so triage scoring may run
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'CONFIG_UPDATED' and details like ?", OPS, "Tenant " + CA + " flag api.%")).isEqualTo(n - 1 + 1 /* patient_access: set explicitly after the plan */);
        // clinic B keeps only what its plan gave it
        for (JsonNode f : json(get(CP + "/tenants/" + CB + "/api-flags", operator).andExpect(status().isOk())).get("flags"))
            assertThat(f.get("enabled").asBoolean()).as(f.get("module").asString()).isEqualTo(f.get("module").asString().equals("patient_access"));
    }

    @Test @Order(3)
    void firstAdminBootstrapIsPlatformAdminOnlyAuditedAndOneShot() throws Exception {
        String url = CP + "/tenants/" + CA + "/first-admin";
        String body = "{\"subjectId\":\"" + ADMIN_A + "\",\"displayName\":\"Clinic A administrator\",\"reason\":\"onboarding rehearsal\"}";
        // role BEFORE body: a non-platform_admin gets 403 for a valid body, an empty body and no body at all, never a 400 that would reveal the validation rules
        for (String b : new String[] {body, "{}", null}) post(url, as(OPS_ADMIN), b, null).andExpect(status().isForbidden());
        // and a platform_admin with a bad body gets the RFC 9457 problem
        ResultActions bad = post(url, operator, "{}", null).andExpect(status().isBadRequest());
        assertThat(bad.andReturn().getResponse().getContentType()).contains("application/problem+json");
        post(CP + "/tenants/ten_9e_unknown/first-admin", operator, body, null).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from platform.user_memberships where subject_id = ?", ADMIN_A)).isZero();

        JsonNode created = json(post(url, operator, body, null).andExpect(status().isCreated()));
        assertThat(created.get("loginRoles").get(0).asString()).isEqualTo("admin");
        assertThat(created.get("facilityIds").get(0).asString()).isEqualTo("*");
        assertThat(owned("select count(*) from platform.user_memberships where tenant_id = ? and subject_id = ? and status = 'active' and 'admin' = any(login_roles)", CA, ADMIN_A)).isEqualTo(1);
        assertThat(owned("select count(*) from platform.user_membership_events where tenant_id = ? and subject_id = ? and actor_id = ?", CA, ADMIN_A, OPERATOR)).isEqualTo(2);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'CONFIG_UPDATED' and details like ?", OPS, "Tenant " + CA + " first administrator%")).isEqualTo(1);
        // one shot: the tenant has an active admin now, so a second bootstrap (another identity, or the same one) is a 409 problem and writes nothing
        ResultActions again = post(url, operator, body.replace(ADMIN_A, "uid-9e-second"), null).andExpect(status().isConflict());
        assertThat(again.andReturn().getResponse().getContentType()).contains("application/problem+json");
        post(url, operator, body, null).andExpect(status().isConflict());
        assertThat(owned("select count(*) from platform.user_memberships where tenant_id = ?", CA)).isEqualTo(1);
        // an identity that belongs to ANOTHER tenant cannot be taken over, and the other clinic gets its own admin
        post(CP + "/tenants/" + CB + "/first-admin", operator, body, null).andExpect(status().isConflict());
        post(CP + "/tenants/" + CB + "/first-admin", operator, body.replace(ADMIN_A, ADMIN_B), null).andExpect(status().isCreated());
        // the clinic's own admin cannot use the control plane (flag off on the clinic: 404, and no platform_admin role anyway)
        post(url, adminA, body.replace(ADMIN_A, "uid-9e-third"), null).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from platform.user_memberships where subject_id = 'uid-9e-third'")).isZero();
    }

    @Test @Order(4)
    void firstAdminSignsInAndBuildsTheStaff() throws Exception {
        JsonNode me = json(get("/api/v1/platform/identity/me", adminA).andExpect(status().isOk()));
        assertThat(me.get("tenantId").asString()).isEqualTo(CA);
        assertThat(me.get("roles").get(0).asString()).isEqualTo("admin");
        // a staff membership for every role of the role catalogue, with the catalogue role granted; roles that have a LOGIN role also get it
        JsonNode roles = items("/api/v1/platform/roles", adminA);
        assertThat(roles.size()).isGreaterThanOrEqualTo(6);
        List<String> granted = new ArrayList<>();
        for (JsonNode role : roles) {
            String key = role.get("roleKey").asString();
            String sub = "uid-9e-staff-" + key;
            post("/api/v1/platform/user-memberships", adminA, "{\"subjectId\":\"" + sub + "\",\"displayName\":\"Synthetic " + key + "\",\"facilityIds\":[\"" + FAC_A + "\"],\"reason\":\"staff onboarding\"}", null).andExpect(status().isCreated());
            // a tenant admin can grant only roles whose permissions it holds itself (facility_director: no dispense_pharmacy): super_admin and pharmacist are refused here (finding F-ONB-2)
            ResultActions g = post("/api/v1/platform/roles/assignments/grant", adminA, "{\"subjectId\":\"" + sub + "\",\"roleKey\":\"" + key + "\",\"reason\":\"staff onboarding\"}", null);
            if (key.equals("super_admin") || key.equals("pharmacist")) g.andExpect(status().isForbidden()); else { g.andExpect(status().isOk()); granted.add(key); }
        }
        assertThat(granted).containsExactlyInAnyOrder("facility_director", "senior_doctor", "triage_nurse", "cashier");
        // login role of the doctor (the clinician login role is what the clinical modules check today)
        doctorVersion = json(get("/api/v1/platform/user-memberships/" + DOCTOR, adminA).andExpect(status().isOk())).get("version").asLong();
        assertThat(json(put("/api/v1/platform/user-memberships/" + DOCTOR + "/login-roles", adminA, "{\"roles\":[\"clinician\",\"pharmacist\"],\"version\":" + doctorVersion + ",\"reason\":\"doctor\"}", null).andExpect(status().isOk())).get("roles").get(0).asString()).isEqualTo("clinician");
        // a role-less staff member (triage nurse, pharmacist, cashier have NO login role yet: owner decision, docs/ROLE_MIGRATION_PLAN.md) authenticates but is denied by default
        RequestPostProcessor nurse = as("uid-9e-staff-triage_nurse");
        assertThat(json(get("/api/v1/platform/identity/me", nurse).andExpect(status().isOk())).get("roles")).isEmpty();
        get("/api/v1/hospital-operations/queues/triage", nurse).andExpect(status().isForbidden());
        // the doctor reaches the clinical modules; the platform control plane is closed to a clinic user
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isOk());
        get(CP + "/plans", doctor).andExpect(status().isNotFound());
        // the staff-user limit of the plan is counted (1 admin + 6 staff)
        assertThat(items("/api/v1/platform/user-memberships", adminA).size()).isEqualTo(1 + roles.size());
    }

    @Test @Order(5)
    void clinicWorksTheDayFromRegistrationToPayment() throws Exception {
        // clinic-number prefix: admin-editable, MC confirmed; a clinician may not change it
        put("/api/v1/patient-access/numbering/default", doctor, "{\"prefix\":\"MC\"}", null).andExpect(status().isForbidden());
        assertThat(json(put("/api/v1/patient-access/numbering/default", adminA, "{\"prefix\":\"MC\",\"start\":1}", null).andExpect(status().isOk())).get("prefix").asString()).isEqualTo("MC");
        put("/api/v1/patient-access/numbering/default", adminA, "{\"prefix\":\"bad prefix\"}", null).andExpect(status().isBadRequest());

        // the clinic configures its OWN tariffs (nothing is seeded) and stock; every price needs a SECOND admin to approve it (D1080)
        OWNER.update("insert into platform.user_memberships (tenant_id, subject_id, status, facility_ids, login_roles, created_at, created_by, updated_at, updated_by) values (?, ?, 'active', '{*}', '{admin}'::text[], now(), 'owner-setup', now(), 'owner-setup') on conflict do nothing", CA, ADMIN_A2);
        tariff("RH-MED-ACT", "Antimalarial strip tariff", "pharmacy", 1200);
        tariff("RH-SVC-DRESS", "Wound dressing tariff", "procedure", 2000);
        catalogue("medication", "RH-ACT", "RH Synthetic ACT", "RH-MED-ACT");
        catalogue("service", "RH-DRESS", "Wound dressing", "RH-SVC-DRESS");
        lotId = json(post("/api/v1/orders-medication/stock-lots", doctor, "{\"facilityId\":\"" + FAC_A + "\",\"name\":\"RH Synthetic ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\","
                + "\"quantity\":40,\"minThreshold\":10,\"batchNumber\":\"B-RH\",\"expiryDate\":\"2031-01-01\"}", "9e-lot").andExpect(status().isCreated())).get("id").asString();

        // registration -> triage queue
        JsonNode p = json(post("/api/v1/patient-access/patients", adminA, "{\"facilityId\":\"" + FAC_A + "\",\"fullName\":\"Rehearsal Patient\",\"age\":40,\"gender\":\"female\",\"phone\":\"+237600000909\","
                + "\"village\":\"Village R\",\"preferredLanguage\":\"fr\"}", "9e-patient").andExpect(status().isCreated()));
        patientId = p.get("id").asString();
        assertThat(p.get("clinicNumber").asString()).startsWith("MC");
        consumer.drain(system, 1000, true);
        assertThat(queue("triage")).hasSize(1);

        // triage -> doctor queue; encounter with a prescription; lab and imaging orders
        String visitId = json(post("/api/v1/outpatient-clinical/preconsults", doctor, "{\"patientId\":\"" + patientId + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\","
                + "\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", "9e-triage").andExpect(status().isCreated())).at("/preconsult/id").asString();
        consumer.drain(system, 1000, true);
        assertThat(queue("doctor")).hasSize(1);
        post("/api/v1/outpatient-clinical/encounters", doctor, "{\"patientId\":\"" + patientId + "\",\"preconsultId\":\"" + visitId + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\","
                + "\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2},\"labTests\":[],"
                + "\"prescriptions\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"RH Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24,\"instructions\":\"with food\"}]}",
                "9e-enc").andExpect(status().isCreated());
        String rhEnc = OWNER.queryForObject("select id from outpatient_clinical.encounter where tenant_id = ? and patient_id = ?", String.class, CA, patientId);
        String rhOrder = json(post("/api/v1/orders-medication/prescription-orders", doctor, "{\"encounterId\":\"" + rhEnc + "\",\"prescriberLicenceNumber\":\"LIC-RH\",\"signatureRef\":\"SIG-RH\",\"lines\":[{\"medicationId\":\"" + lotId
                + "\",\"medicationName\":\"RH Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantity\":24,\"instructions\":\"\"}]}", "9e-rx").andExpect(status().isCreated())).get("id").asString();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/orders-medication/prescription-orders/" + rhOrder + "/verification").header("If-Match", 1).with(doctor)).andExpect(status().isForbidden());   // maker-checker: the prescriber cannot verify their own prescription, even holding the pharmacist role
        // maker-checker: a second staff member with the pharmacist login role verifies (D1018)
        long phVersion = json(get("/api/v1/platform/user-memberships/uid-9e-staff-pharmacist", adminA).andExpect(status().isOk())).get("version").asLong();
        put("/api/v1/platform/user-memberships/uid-9e-staff-pharmacist/login-roles", adminA, "{\"roles\":[\"pharmacist\"],\"version\":" + phVersion + ",\"reason\":\"pharmacy\"}", null).andExpect(status().isOk());
        RequestPostProcessor pharmacist = as("uid-9e-staff-pharmacist");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/orders-medication/prescription-orders/" + rhOrder + "/verification").header("If-Match", 1).with(pharmacist)).andExpect(status().isOk());
        post("/api/v1/diagnostics/lab-orders", doctor, "{\"patientId\":\"" + patientId + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", "9e-lab").andExpect(status().isCreated());
        post("/api/v1/diagnostics/radiology-studies", doctor, "{\"patientId\":\"" + patientId + "\",\"studyType\":\"ultrasound\",\"bodyPart\":\"abdomen\"}", "9e-rad").andExpect(status().isCreated());
        consumer.drain(system, 1000, true);

        // every desk sees its own work (workflow automation in hospital_operations)
        assertThat(queue("doctor").size()).isZero();
        JsonNode pharmacy = queue("pharmacy");
        assertThat(pharmacy).hasSize(1);
        assertThat(pharmacy.get(0).get("quantity").asInt()).isEqualTo(24);
        assertThat(queue("lab")).hasSize(1);
        assertThat(queue("imaging")).hasSize(1);
        rxItem = pharmacy.get(0).get("id").asString();
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, doctor)).get("stockQuantity").asInt()).isEqualTo(40);   // not deducted until the pharmacy dispenses

        // pharmacy dispenses -> stock deducts once (replay changes nothing)
        assertThat(json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", doctor, null, null).andExpect(status().isOk())).get("deducted").asInt()).isEqualTo(24);
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, doctor)).get("stockQuantity").asInt()).isEqualTo(16);
        assertThat(json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", doctor, null, null).andExpect(status().isOk())).get("replay").asBoolean()).isTrue();
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, doctor)).get("stockQuantity").asInt()).isEqualTo(16);

        // an administered treatment charges the invoice at the clinic tariff; the invoice is exactly the sum of configured prices
        json(post("/api/v1/hospital-operations/administrations", doctor, "{\"patientId\":\"" + patientId + "\",\"kind\":\"procedure\",\"itemRef\":\"RH-DRESS\",\"description\":\"Dressing\",\"quantity\":1}", "9e-adm").andExpect(status().isCreated()));
        consumer.drain(system, 1000, true);
        JsonNode inv = items("/api/v1/revenue-cycle/invoices?patientId=" + patientId, adminA);
        assertThat(inv).hasSize(1);
        invoiceId = inv.get(0).get("id").asString();
        long total = 24L * 1200 + 2000;
        assertThat(inv.get(0).get("totalAmount").asLong()).isEqualTo(total).isEqualTo(30800);
        assertThat(inv.get(0).get("status").asString()).isEqualTo("unpaid");

        // payment closes the bill and the cashier queue
        assertThat(queue("cashier")).hasSize(1);
        post("/api/v1/revenue-cycle/invoices/" + invoiceId + "/payments", adminA, "{\"amount\":" + total + ",\"method\":\"cash\"}", "9e-pay").andExpect(status().isCreated());
        consumer.drain(system, 1000, true);
        assertThat(queue("cashier").size()).isZero();
        assertThat(json(get("/api/v1/revenue-cycle/invoices/" + invoiceId, adminA).andExpect(status().isOk())).get("balanceDue").asLong()).isZero();
        // the clinic's audit chain is intact
        assertThat(json(post("/api/v1/governance/audit-log-entries/verifications", adminA, null, null).andExpect(status().isOk())).get("intact").asBoolean()).isTrue();
    }

    @Test @Order(6)
    void otherClinicSeesNothingOfClinicA() throws Exception {
        RequestPostProcessor adminB = as(ADMIN_B);
        assertThat(json(get("/api/v1/platform/identity/me", adminB).andExpect(status().isOk())).get("tenantId").asString()).isEqualTo(CB);
        assertThat(items("/api/v1/patient-access/patients", adminB)).isEmpty();
        get("/api/v1/patient-access/patients/" + patientId, adminB).andExpect(status().isNotFound());
        // modules clinic B was never given answer 404 (flag OFF), and A's records are not reachable even for an id B guesses
        get("/api/v1/revenue-cycle/invoices/" + invoiceId, adminB).andExpect(status().isNotFound());
        get("/api/v1/hospital-operations/queues/pharmacy", adminB).andExpect(status().isNotFound());
        get("/api/v1/platform/user-memberships/" + DOCTOR, adminB).andExpect(status().isNotFound());
        assertThat(items("/api/v1/platform/user-memberships", adminB).size()).isEqualTo(1);
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ?", CB)).isZero();
    }

    @Test @Order(7)
    void suspendingAUserAndTheTenantTakeEffectOnTheNextRequest() throws Exception {
        // user: the clinic admin suspends the doctor; the very next request with a still-valid token is refused, then restored
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isOk());
        long v = json(get("/api/v1/platform/user-memberships/" + DOCTOR, adminA).andExpect(status().isOk())).get("version").asLong();
        post("/api/v1/platform/user-memberships/" + DOCTOR + "/suspension", adminA, "{\"version\":" + v + ",\"reason\":\"device lost\"}", null).andExpect(status().isOk());
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isForbidden());
        post("/api/v1/platform/user-memberships/" + DOCTOR + "/reactivation", adminA, "{\"version\":" + (v + 1) + ",\"reason\":\"device found\"}", null).andExpect(status().isOk());
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isOk());

        // tenant: the operator suspends clinic A (e.g. unpaid invoice); every user of A is refused on the next request, clinic B and the operator are untouched
        put(CP + "/tenants/" + CA + "/subscription", operator, "{\"status\":\"suspended\",\"reason\":\"rehearsal: unpaid\"}", null).andExpect(status().isOk());
        get("/api/v1/platform/identity/me", adminA).andExpect(status().isForbidden());
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isForbidden());
        get("/api/v1/platform/identity/me", as(ADMIN_B)).andExpect(status().isOk());
        get(CP + "/tenants/" + CA, operator).andExpect(status().isOk());
        put(CP + "/tenants/" + CA + "/subscription", operator, "{\"status\":\"active\",\"reason\":\"rehearsal: paid\"}", null).andExpect(status().isOk());
        get("/api/v1/platform/identity/me", adminA).andExpect(status().isOk());
        get("/api/v1/hospital-operations/queues/triage", doctor).andExpect(status().isOk());
        // nothing was deleted: the clinic's records are still there after the suspension
        assertThat(items("/api/v1/revenue-cycle/invoices?patientId=" + patientId, adminA)).hasSize(1);
    }

    @Test @Order(8)
    void twoSimultaneousFirstAdminCallsCreateExactlyOneAdmin() throws Exception {
        String t = "ten_9e_clinic_c";
        post(CP + "/tenants", operator, provisionBody(t, "fac_9e_c", "MIN-9E-C"), null).andExpect(status().isCreated());
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            List<java.util.concurrent.Future<Integer>> f = new ArrayList<>();
            for (String sub : List.of("uid-9e-race-1", "uid-9e-race-2")) f.add(pool.submit(() -> {
                go.await();
                return post(CP + "/tenants/" + t + "/first-admin", operator, "{\"subjectId\":\"" + sub + "\",\"reason\":\"race\"}", null).andReturn().getResponse().getStatus();
            }));
            go.countDown();
            List<Integer> codes = new ArrayList<>();
            for (var x : f) codes.add(x.get());
            assertThat(codes).containsExactlyInAnyOrder(201, 409);
        } finally { pool.shutdownNow(); }
        assertThat(owned("select count(*) from platform.user_memberships where tenant_id = ? and 'admin' = any(login_roles)", t)).isEqualTo(1);
    }

    // ---- fixtures ---------------------------------------------------------------------------------------------------------------------
    private void tariff(String code, String name, String category, long price) throws Exception {
        post("/api/v1/revenue-cycle/tariff-prices", adminA, "{\"category\":\"" + category + "\",\"minsanteTariffCode\":\"" + code + "\",\"name\":\"" + name + "\",\"standardPriceXaf\":" + price
                + ",\"cnpsCoPayPercentage\":0,\"subsidizedPriceXaf\":0,\"ledgerAccountCode\":\"7000\",\"ledgerAccountName\":\"Synthetic revenue\",\"isTaxExempt\":false}", "9e-t-" + code).andExpect(status().isAccepted());
        var checker = as(ADMIN_A2);   // D1080: a second admin approves the proposal
        for (JsonNode d : json(get("/api/v1/revenue-cycle/tariff-changes?status=draft&limit=200", checker).andExpect(status().isOk())).get("items"))
            post("/api/v1/revenue-cycle/tariff-changes/" + d.get("id").asString() + "/approve", checker, "{}", null).andExpect(status().isOk());
    }

    private void catalogue(String kind, String code, String name, String tariff) throws Exception {
        post("/api/v1/revenue-cycle/catalogue-items", adminA, "{\"kind\":\"" + kind + "\",\"code\":\"" + code + "\",\"name\":\"" + name + "\",\"tariffCode\":\"" + tariff + "\"}", "9e-c-" + code).andExpect(status().isCreated());
    }
}
