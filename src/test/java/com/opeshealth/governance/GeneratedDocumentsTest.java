package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.GeneratedDocumentsController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.application.GeneratedDocumentService;
import com.opeshealth.governance.application.GeneratedDocumentService.SaveInput;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.GeneratedDocuments;
import com.opeshealth.governance.infrastructure.JdbcGeneratedDocumentRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.governance.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generated documents (D593) on real PostgreSQL as the NOBYPASSRLS app role: (1) template vocabulary and verification-code format parity with the TypeScript;
 * (2) service: save, replay, list, void instead of delete, roles, facility scope, RLS, audit, no DELETE; (3) HTTP: flag-off 404, role before body. Synthetic data.
 */
class GeneratedDocumentsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static GeneratedDocumentService service;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new ArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(GeneratedDocumentsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE gd_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_gd' || g, 'G' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_gd5','api.governance',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("gd_login", "postgres"), "gd_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        AuditRecorder rec = (ctx, facilityId, action, entityId, details) -> AUDITED.add(action + "|" + entityId + "|" + details);
        service = new GeneratedDocumentService(tx, new JdbcGeneratedDocumentRepository(app), new PatientAccessPatientDirectory(patients), new OutboxGovernanceEvents(app),
                new JdbcIdempotencyKeys(app), CLOCK).withAudit(rec);
        mvc = MockMvcBuilders.standaloneSetup(new GeneratedDocumentsController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient newPatient(String tenant, String facility) {
        return patients.register(ctx(tenant, "admin", "*"), facility, new Patient(null, null, null, null, "Document Patient", 41, Patient.Gender.MALE, "+237600000071", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static SaveInput doc(String patientId, String template) {
        return new SaveInput(template, "Medical certificate", patientId, null, "Synthetic CSI", "Dr Synthetic", null, "2026-11-15", JSON.readTree("{\"restDays\":3}"));
    }

    private static Kind kind(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e.kind(); }
        throw new AssertionError("no GovernanceException");
    }

    @Test
    void templateTypesMatchTheClientAndCodesAreServerIssued() throws Exception {
        // the offline archive union (src/types) is a subset; the documents module list is the full vocabulary
        String types = Files.readString(Path.of("src/types/index.ts"));
        Matcher m = Pattern.compile("export type DocumentTemplateType =([^;]+);").matcher(types);
        assertThat(m.find()).isTrue();
        assertThat(GeneratedDocuments.TEMPLATE_TYPES).containsAll(Pattern.compile("'([a-z_0-9]+)'").matcher(m.group(1)).results().map(x -> x.group(1)).toList());
        String client = Files.readString(Path.of("src/components/documents/documentTypes.ts"));
        String list = client.substring(client.indexOf("DOCUMENT_TYPES = ["), client.indexOf("] as const"));
        assertThat(GeneratedDocuments.TEMPLATE_TYPES).containsExactlyElementsOf(Pattern.compile("'([a-z_0-9]+)'").matcher(list).results().map(x -> x.group(1)).toList());
        String ui = Files.readString(Path.of("src/components/DocumentTemplates.tsx"));
        assertThat(ui).doesNotContain("Math.random().toString(36)").doesNotContain("CM-AUTH-");   // the client never invents a code
        assertThat(GeneratedDocuments.verificationCode("lab_referral", Year.of(2026))).matches("CM-LAB-2026-[0-9A-Z]{10}").matches(GeneratedDocuments.CODE);
    }

    @Test
    void publicVerificationValidVoidUnknownDigestAndNoPhi() {
        TenantContext c = ctx("ten_gd1", "clinician", "fac_g1");
        Patient p = newPatient("ten_gd1", "fac_g1");
        var d = service.save(c, doc(p.id(), "sick_leave_certificate"), "pv1");
        assertThat(d.contentSha256()).matches("[0-9a-f]{64}");
        var v = service.verifyPublic(d.verificationCode(), null);
        assertThat(v.status()).isEqualTo("valid");
        assertThat(v.documentType()).isEqualTo("sick_leave_certificate");
        assertThat(v.issueDate()).isEqualTo("2026-11-15");
        assertThat(v.organisation()).isEqualTo("G1");
        assertThat(v.digestMatch()).isTrue();
        assertThat(service.verifyPublic(d.verificationCode().toLowerCase(), d.contentSha256()).digestMatch()).isTrue();
        assertThat(service.verifyPublic(d.verificationCode(), "0".repeat(64)).digestMatch()).isFalse();   // presented digest differs
        // no PHI: the answer carries none of the patient, clinician or content values
        assertThat(v.toString()).doesNotContain("Document Patient").doesNotContain(p.id()).doesNotContain("Dr Synthetic").doesNotContain("restDays");
        // tampering with the stored content (as the owner, bypassing the app) breaks the digest
        try (Connection con = pg.getPostgresDatabase().getConnection(); Statement st = con.createStatement()) {
            st.execute("update governance.generated_document set content_data = '{\"restDays\":30}' where id = '" + d.id() + "'");
        } catch (java.sql.SQLException e) { throw new AssertionError(e); }
        assertThat(service.verifyPublic(d.verificationCode(), null).digestMatch()).isFalse();
        var e = service.save(c, doc(p.id(), "medical_certificate"), "pv2");
        service.voidDocument(c, e.id(), "issued in error", e.version());
        assertThat(service.verifyPublic(e.verificationCode(), null).status()).isEqualTo("void");
        assertThat(service.verifyPublic("CM-MED-2026-ZZZZZZZZZZ", null).status()).isEqualTo("unknown");
        assertThat(service.verifyPublic("'; select 1 --", null)).isEqualTo(GeneratedDocumentService.PublicVerification.unknown());
        assertThat(service.verifyPublic(null, null).status()).isEqualTo("unknown");
    }

    @Test
    void publicVerifyHttpIsRateLimitedAndLeaksNothing() throws Exception {
        TenantContextHolder.clear();
        var pub = MockMvcBuilders.standaloneSetup(new com.opeshealth.governance.api.PublicDocumentVerificationController(service, new org.springframework.beans.factory.support.StaticListableBeanFactory().getBeanProvider(Clock.class), 3, 0)).build();
        String body = pub.perform(get("/api/v1/public/documents/verify/CM-MED-2026-QQQQQQQQQQ")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(body).get("status").asText()).isEqualTo("unknown");
        assertThat(JSON.readTree(body).has("patientName")).isFalse();
        pub.perform(get("/api/v1/public/documents/verify/x")).andExpect(status().isOk());
        pub.perform(get("/api/v1/public/documents/verify/y")).andExpect(status().isOk());
        pub.perform(get("/api/v1/public/documents/verify/z")).andExpect(status().isTooManyRequests()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("Retry-After"));
    }

    @Test
    void payslipsHaveNoPatientButNeedAnAllowedFacility() {
        TenantContext c = ctx("ten_gd2", "admin", "fac_p");
        var in = new SaveInput("salary_payslip", "Payslip 2026-11", null, null, "F", "HR", null, "2026-11-30", JSON.readTree("{\"net\":1}"), "fac_p");
        var d = service.save(c, in, "ps1");
        assertThat(d.patientId()).isNull();
        assertThat(d.facilityId()).isEqualTo("fac_p");
        assertThat(service.verifyPublic(d.verificationCode(), null).status()).isEqualTo("valid");
        assertThat(kind(() -> service.save(c, new SaveInput("salary_payslip", "P", null, null, "F", "HR", null, "2026-11-30", JSON.readTree("{}"), null), "ps2"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.save(c, new SaveInput("salary_payslip", "P", null, null, "F", "HR", null, "2026-11-30", JSON.readTree("{}"), "fac_other"), "ps3"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void letterheadFallsBackToTheTenantRecordAndIsAdminWritten() {
        var branding = new com.opeshealth.governance.application.DocumentBrandingService(tx, new com.opeshealth.governance.infrastructure.JdbcDocumentBrandingRepository(app), CLOCK);
        TenantContext admin = ctx("ten_gd4", "admin", "*");
        assertThat(branding.effective(admin, null).organisationName()).isEqualTo("G4");
        var in = new com.opeshealth.governance.application.DocumentBrandingService.Input("Org Four", null, "1 Street", "+000", null, "TAX-4", "REG-4", null, "ORG FOUR");
        branding.put(admin, "*", in, 0L);
        var eff = branding.effective(admin, "fac_x");
        assertThat(eff.organisationName()).isEqualTo("Org Four");
        assertThat(eff.taxId()).isEqualTo("TAX-4");
        assertThat(kind(() -> branding.put(admin, "*", in, 0L))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(kind(() -> branding.put(ctx("ten_gd4", "clinician", "*"), "*", in, 1L))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> branding.put(admin, "*", new com.opeshealth.governance.application.DocumentBrandingService.Input(null, null, null, null, null, null, null, "javascript:x", null), 1L))).isEqualTo(Kind.INVALID);
        assertThat(branding.effective(ctx("ten_gd3", "admin", "*"), null).organisationName()).isEqualTo("G3");   // RLS: tenant 3 never sees tenant 4
    }

    @Test
    void saveReplaysListsAndVoidsInsteadOfDeleting() {
        TenantContext c = ctx("ten_gd1", "clinician", "fac_g1");
        Patient p = newPatient("ten_gd1", "fac_g1");
        var d = service.save(c, doc(p.id(), "medical_certificate"), "k1");
        assertThat(d.patientName()).isEqualTo("Document Patient");   // from the patient record, never the client
        assertThat(d.facilityId()).isEqualTo("fac_g1");
        assertThat(d.verificationCode()).startsWith("CM-MED-");
        assertThat(service.save(c, doc(p.id(), "medical_certificate"), "k1").id()).isEqualTo(d.id());   // replay
        assertThat(kind(() -> service.save(c, doc(p.id(), "lab_referral"), "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(AUDITED).filteredOn(a -> a.startsWith("GENERATE_DOCUMENT|" + d.id())).hasSize(1);
        assertThat(service.list(c, p.id(), false, null, 10).items()).extracting(x -> x.id()).containsExactly(d.id());
        // the TypeScript delete becomes a void: the row stays, out of the default list
        var voided = service.voidDocument(c, d.id(), "issued in error", d.version());
        assertThat(voided.voided()).isTrue();
        assertThat(voided.voidedBy()).isEqualTo("u-clinician");
        assertThat(voided.voidReason()).isEqualTo("issued in error");
        assertThat(service.list(c, p.id(), false, null, 10).items()).isEmpty();
        assertThat(service.list(c, p.id(), true, null, 10).items()).hasSize(1);
        assertThat(service.get(c, d.id()).voided()).isTrue();
        assertThat(kind(() -> service.voidDocument(c, d.id(), "again", voided.version()))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(kind(() -> service.voidDocument(c, d.id(), " ", voided.version()))).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from governance.generated_document"))).isInstanceOf(Exception.class);   // no DELETE grant
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from governance.generated_document", Integer.class))).isEqualTo(1);
        // RLS: another tenant sees nothing
        assertThat(kind(() -> service.get(ctx("ten_gd2", "admin", "*"), d.id()))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void validationRolesAndFacilityScopeIncludingReplay() {
        TenantContext c = ctx("ten_gd3", "clinician", "fac_g3");
        Patient p = newPatient("ten_gd3", "fac_g3");
        assertThat(kind(() -> service.save(c, doc(p.id(), "not_a_template"), "a"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.save(c, doc(p.id(), "lab_referral"), null))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.save(c, new SaveInput("lab_referral", "T", p.id(), null, "F", "C", null, "2026-11-15", JSON.readTree("[1]")), "b"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.save(c, doc("nope", "lab_referral"), "c"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> service.save(ctx("ten_gd3", "saas_admin", "*"), doc(p.id(), "lab_referral"), "d"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> service.save(ctx("ten_gd3", "clinician", "fac_other"), doc(p.id(), "lab_referral"), "e"))).isNotNull();
        var d = service.save(c, doc(p.id(), "lab_referral"), "f");
        assertThat(kind(() -> service.save(ctx("ten_gd3", "clinician", "fac_other"), doc(p.id(), "lab_referral"), "f"))).isEqualTo(Kind.FACILITY_FORBIDDEN);   // replay re-checks
        assertThat(kind(() -> service.get(ctx("ten_gd3", "clinician", "fac_other"), d.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(kind(() -> service.voidDocument(ctx("ten_gd3", "saas_admin", "*"), d.id(), "x", 1L))).isEqualTo(Kind.FORBIDDEN);
        assertThat(service.list(ctx("ten_gd3", "clinician", "fac_other"), null, true, null, 10).items()).isEmpty();
    }

    @Test
    void httpFlagOffIs404AndTheRoleIsCheckedBeforeTheBody() throws Exception {
        TenantContextHolder.set(ctx("ten_gd4", "admin", "*"));
        mvc.perform(get("/api/v1/governance/generated-documents")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_gd5", "saas_admin", "*"));
        mvc.perform(post("/api/v1/governance/generated-documents").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        Patient p = newPatient("ten_gd5", "fac_g5");
        TenantContextHolder.set(ctx("ten_gd5", "clinician", "*"));
        mvc.perform(post("/api/v1/governance/generated-documents").header("Idempotency-Key", "h2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"templateType\":\"lab_referral\",\"title\":\"Referral\",\"patientId\":\"" + p.id() + "\",\"facilityName\":\"F\",\"clinicianName\":\"C\",\"issuedDate\":\"2026-11-15\",\"contentData\":{\"a\":1}}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/governance/generated-documents").param("patientId", p.id())).andExpect(status().isOk());
    }
}
