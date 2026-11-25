package com.opeshealth.e2e;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole Spring application on embedded PostgreSQL, connected as the NOBYPASSRLS application role, in the real (keycloak/JWT) security mode.
 * Two tenants: A has every module flag ON, B has none (the default). All data is synthetic.
 */
@SpringBootTest(classes = E2eApp.class)
@AutoConfigureMockMvc
@Import(E2eFakes.class)
abstract class E2eBase {
    static final EmbeddedPostgres PG;
    /** Owner connection: sees every tenant (used only to ASSERT on stored rows, never by the application). */
    static final JdbcTemplate OWNER;
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final String A = "ten_a";
    static final String B = "ten_b";
    static final List<String> MODULE_FLAGS = List.of("api.integration_gateway", "api.patient_access", "api.outpatient_clinical", "api.diagnostics",
            "api.revenue_cycle", "api.orders_medication", "api.inpatient_acute", "api.governance",
            "api.hospital_operations", "api.workforce", "api.patient_engagement", "api.public_health",
            "api.research_ctms", "api.interop_partners", "api.specialties", "api.analytics_ai",
            "api.keys", "api.webhooks", "api.medical_waste", "api.facility_preparedness",
            "api.staff_learning", "api.medical_education", "api.data_master", "api.clinical_media",
            "api.health_information_mgmt", "api.long_term_care", "api.school_health", "api.correctional_health",
            "api.committees_policies", "api.patient_relations", "api.infection_control", "api.medico_legal_roi",
            "api.document_services", "api.vigilance", "api.biomedical_equipment", "api.inventory_procurement",
            "api.analytics_bi", "api.linen_laundry", "api.housekeeping", "api.cssd",
            "api.budgeting_treasury_assets", "api.charity_donor_grants", "api.clinical_coding_cdi", "api.contact_centre",
            "api.chw_mobile", "api.immunisation_cold_chain", "api.dermatology_wound_care", "api.sports_pain_integrative",
            "api.occupational_health", "api.fertility_ivf", "api.forensic_medico_legal", "api.transplant_management",
            "api.clinical_nutrition", "api.home_health_palliative", "api.dietary_food_services", "api.anatomic_pathology",
            "api.procedure_diagnostics", "api.consent", "api.clinician_inbox", "api.ent",
            "api.oncology", "api.dental", "api.ophthalmology", "api.rehabilitation",
            "api.neurology", "api.cardiology", "api.nephrology", "api.behavioural_health",
            "api.blood_bank", "api.neonatal", "api.theatre", "api.emergency",
            "api.patient_transport", "api.ambulance_fleet", "api.mortuary", "api.visitor_security",
            "api.ai_services", "api.quality_incidents", "api.clinical_comms", "api.ctms_studies",
            "api.secure_comms", "api.general_ledger", "api.retention_policy", "api.partner_ecosystem",
            "api.e_signature", "api.access_review", "api.emar", "api.referrals",
            "api.credit_notes", "api.claims_register",
            "api.disease_surveillance", "api.malaria_register", "api.ncd_register",
            "api.video_consultation", "api.clinical_photography", "api.provider_adapters", "api.device_interop", "api.export_jobs", "api.mobile_practitioner", "api.care_plans");

    static {
        try {
            PG = EmbeddedPostgres.builder().start();
            List<String> locations = new ArrayList<>();
            File root = new File(E2eBase.class.getResource("/db/migration").toURI());
            for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
            Flyway.configure().dataSource(PG.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
            try (Connection c = PG.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
                s.execute("CREATE ROLE e2e_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
                s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','Tenant A'),('ten_b','Tenant B')");
                for (String f : MODULE_FLAGS) s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_a','" + f + "',true)");
                // W1: the clinical logic gates are default OFF; tenant A turns ALL FIVE on explicitly (synthetic sign-off), tenant B has none
                for (String g : java.util.Arrays.stream(com.opeshealth.platform.domain.ClinicalGate.values()).map(com.opeshealth.platform.domain.ClinicalGate::key).toList())
                    s.execute("INSERT INTO platform.clinical_gate (tenant_id, gate, enabled, signoff_reference, policy_version, changed_by, changed_at) VALUES ('ten_a','" + g + "',true,'TEST-SIGNOFF','test-policy-1','e2e',now())");
            }
            OWNER = new JdbcTemplate(PG.getPostgresDatabase());
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    /** W3: the four record-control gates are default OFF per tenant; a test tenant that exercises them turns them ON explicitly (synthetic sign-off). */
    static void enableW3Gates(String tenant) {
        for (String g : List.of("lab_release_workflow", "radiology_signed_reports", "inpatient_bed_controls", "consultation_record_controls"))
            OWNER.update("insert into platform.w3_gate (tenant_id, gate, enabled, signoff_reference, policy_version, changed_by, changed_at) values (?,?,true,'TEST-SIGNOFF','test-policy-1','e2e',now()) on conflict (tenant_id, gate) do update set enabled = true, signoff_reference = 'TEST-SIGNOFF', policy_version = 'test-policy-1'", tenant, g);
    }

    /** W1: the five clinical logic gates are default OFF per tenant; a test tenant that exercises the clinical rules turns them ON explicitly (synthetic sign-off). */
    static void enableClinicalGates(String tenant) {
        for (String g : java.util.Arrays.stream(com.opeshealth.platform.domain.ClinicalGate.values()).map(com.opeshealth.platform.domain.ClinicalGate::key).toList())
            OWNER.update("insert into platform.clinical_gate (tenant_id, gate, enabled, signoff_reference, policy_version, changed_by, changed_at) values (?,?,true,'TEST-SIGNOFF','test-policy-1','e2e',now()) on conflict (tenant_id, gate) do nothing", tenant, g);
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        commonProps(r);
        r.add("opes.security.mode", () -> "keycloak");
        r.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://127.0.0.1:1/jwks");
    }

    /** Everything except the security mode: a class that runs the application in another mode (OnboardingRehearsalE2eTest) reuses it. */
    static void commonProps(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("e2e_login", "postgres"));
        r.add("spring.datasource.username", () -> "e2e_login");
        r.add("spring.datasource.password", () -> "x");
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        r.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.flyway.enabled", () -> "false");
        r.add("opes.security.environment", () -> "test");
        r.add("opes.api.v1.enabled", () -> "true");
        r.add("opes.sync.enabled", () -> "true");
        r.add("opes.revenue.money-rules-default-enforced", () -> "false");   // W4: legacy tests bill free-form; a test that exercises the money rules turns them ON for its tenant
        r.add("opes.api-keys.enabled", () -> "true");
        r.add("opes.api-keys.per-key-per-minute", () -> "1000");
        r.add("opes.api-keys.per-tenant-per-minute", () -> "10000");
        r.add("opes.api-keys.product-roles.patient-health-id", () -> "clinician");
        r.add("opes.jobs.webhooks.enabled", () -> "true");
        r.add("opes.webhooks.secret-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
        r.add("opes.webhooks.fan-out-lag-seconds", () -> "0");
        // native in-app sign-in routes exist (their signed-in rows are in the matrix); the identity provider is unreachable on purpose
        r.add("opes.native-auth.enabled", () -> "true");
        r.add("opes.native-auth.keycloak.base-url", () -> "http://127.0.0.1:1");
        r.add("opes.native-auth.keycloak.timeout-ms", () -> "500");
        r.add("OPES_NATIVE_BROKER_SECRET", () -> "e2e-broker-placeholder");
        r.add("OPES_NATIVE_VERIFY_SECRET", () -> "e2e-verify-placeholder");
        r.add("OPES_NATIVE_TOTP_KEY", () -> Base64.getEncoder().encodeToString(new byte[32]));
    }

    @Autowired MockMvc mvc;

    /** A verified-token login (the same Authentication the JWT filter would build), for tenant {@code tenant} with the given role. */
    static RequestPostProcessor login(String tenant, String role) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("u-" + role + "-" + tenant).claim("tenant_id", tenant)
                .claim("realm_access", Map.of("roles", List.of(role))).claim("allowed_facility_ids", List.of("*")).build();
        return authentication(new JwtAuthenticationToken(jwt, KeycloakJwtConverter.authorities(jwt)));
    }

    /** A login with an explicit subject, for a SECOND person in the same tenant (maker-checker, D1080). */
    static RequestPostProcessor login(String tenant, String role, String subject) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(subject).claim("tenant_id", tenant)
                .claim("realm_access", Map.of("roles", List.of(role))).claim("allowed_facility_ids", List.of("*")).build();
        return authentication(new JwtAuthenticationToken(jwt, KeycloakJwtConverter.authorities(jwt)));
    }

    /** Approves every draft clinic tariff change of {@code tenant} as {@code checker} (a different person than the proposer). */
    void approveTariffDrafts(String tenant, RequestPostProcessor checker) throws Exception {
        JsonNode drafts = json(get("/api/v1/revenue-cycle/tariff-changes?status=draft&limit=200", checker).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())).get("items");
        for (JsonNode d : drafts) post("/api/v1/revenue-cycle/tariff-changes/" + d.get("id").asString() + "/approve", checker, "{}", null).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
    }

    /** A write with an If-Match header (optimistic concurrency). */
    ResultActions sendMatch(String method, String url, RequestPostProcessor who, String body, String idemKey, long ifMatch) throws Exception {
        MockHttpServletRequestBuilder r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), url).header("If-Match", ifMatch);
        if (body != null) r.contentType(MediaType.APPLICATION_JSON).content(body);
        if (idemKey != null) r.header("Idempotency-Key", idemKey);
        if (who != null) r.with(who);
        return mvc.perform(r);
    }

    ResultActions send(String method, String url, RequestPostProcessor who, String body, String idemKey) throws Exception {
        MockHttpServletRequestBuilder r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), url);
        if (body != null) r.contentType(MediaType.APPLICATION_JSON).content(body);
        if (idemKey != null) r.header("Idempotency-Key", idemKey);
        if (who != null) r.with(who);
        return mvc.perform(r);
    }

    ResultActions post(String url, RequestPostProcessor who, String body, String idemKey) throws Exception { return send("POST", url, who, body, idemKey); }

    ResultActions get(String url, RequestPostProcessor who) throws Exception { return send("GET", url, who, null, null); }

    static JsonNode json(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    static int owned(String sql, Object... args) { return OWNER.queryForObject(sql, Integer.class, args); }
}
