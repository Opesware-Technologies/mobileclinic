package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.api.HealthIdTagsController;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.mobile.HealthIdTagCodec;
import com.opeshealth.patient_access.application.mobile.HealthIdTagService;
import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.patient_access.application.network.DisabledHealthNetworkAdapter;
import com.opeshealth.patient_access.application.network.HealthNetworkPort;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcHealthIdTagRepository;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcWristbandRepository;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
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

/** NFC health ID tags on real PostgreSQL as the NOBYPASSRLS app role: codec, issue, resolve (local / network / not configured), revoke, list, roles, RLS, audit. Synthetic data only. */
class HealthIdTagTest {
    private static final String KEY = "synthetic-nfc-test-key-0123456789abcdef";
    private static final String OLD_KEY = "synthetic-retired-nfc-key-0123456789abcd";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static HealthIdTagService tags, offline;
    private static final FakeHealthNetworkAdapter NETWORK = new FakeHealthNetworkAdapter();
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(HealthIdTagTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE nfc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_nf1','N1'),('ten_nf2','N2'),('ten_nf3','N3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_nf1','api.mobile_practitioner',true),('ten_nf2','api.mobile_practitioner',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("nfc_login", "postgres"), "nfc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcPatientRepository(app);
        patients = new PatientService(tx, repo, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + details);
        var banner = new PatientBannerService(tx, repo, new JdbcWristbandRepository(app), new OutboxPatientEvents(app), idem, audit, CLOCK);
        tags = new HealthIdTagService(tx, repo, new JdbcHealthIdTagRepository(app), banner, HealthIdTagCodec.of("k2", KEY, "k1:" + OLD_KEY), idem, audit, new OutboxPatientEvents(app), CLOCK)
                .withNetwork(NETWORK).withUriBase("https://id.example.invalid").withResolveLimiter(new RateLimiter("nfc_resolve_test", RateLimiter.Config.of(1000, 60), CLOCK));
        offline = new HealthIdTagService(tx, repo, new JdbcHealthIdTagRepository(app), banner, HealthIdTagCodec.of("k2", KEY, null), idem, audit, new OutboxPatientEvents(app), CLOCK)
                .withNetwork(new DisabledHealthNetworkAdapter());
        mvc = MockMvcBuilders.standaloneSetup(new HealthIdTagsController(tags, flags)).setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant, String fac) {
        return patients.register(ctx(tenant, "admin", fac), fac, new Patient(null, null, null, null, "Synthetic Nfc Patient", 40, Patient.Gender.MALE, "+237600000098", "V", null, null, null, null,
                List.of("Synthetic allergen"), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    @Test
    void codecSignsVerifiesRotatesAndRejects() {
        var c = HealthIdTagCodec.of("k2", KEY, "k1:" + OLD_KEY);
        String ref = HealthIdTagCodec.newHealthIdRef();
        String t = c.token(ref, "k2");
        assertThat(t).matches("^v1\\.[A-Za-z0-9_-]{22}\\.k2\\.[A-Za-z0-9_-]{22}$");
        assertThat(c.verify(t)).hasValueSatisfying(v -> assertThat(v[0]).isEqualTo(ref));
        assertThat(c.verify(c.token(ref, "k1"))).isPresent();                                    // retired key still verifies
        assertThat(HealthIdTagCodec.of("k2", KEY, null).verify(c.token(ref, "k1"))).isEmpty();   // ... until dropped from the ring
        String forged = t.substring(0, t.length() - 2) + (t.endsWith("AA") ? "BB" : "AA");
        assertThat(c.verify(forged)).isEmpty();
        assertThat(c.verify(t.replace(ref, HealthIdTagCodec.newHealthIdRef()))).isEmpty();      // enumeration: a guessed ref has no valid signature
        assertThat(HealthIdTagCodec.of("k2", "another-synthetic-key-0123456789abcdefg", null).verify(t)).isEmpty();
        assertThat(HealthIdTagCodec.extractToken("https://id.example.invalid/h/" + t)).contains(t);
        assertThat(HealthIdTagCodec.extractToken("  " + t + " ")).contains(t);
        assertThat(HealthIdTagCodec.extractToken("Synthetic Name 1980-01-01")).isEmpty();
        assertThat(HealthIdTagCodec.unconfigured().configured()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> HealthIdTagCodec.of("k1", "too-short", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void issueResolveRevokeAndList() {
        var p = patient("ten_nf1", "f1");
        var nurse = ctx("ten_nf1", "triage_nurse", "f1");
        assertThat(fail(() -> tags.issue(ctx("ten_nf1", "pharmacist", "f1"), p.id(), "nf-1"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> tags.issue(nurse, p.id(), null))).isEqualTo(Kind.INVALID);
        var issued = tags.issue(nurse, p.id(), "nf-1");
        assertThat(issued.ndef().externalType()).isEqualTo("opeshealth.net:hid");
        assertThat(issued.ndef().uri()).isEqualTo("https://id.example.invalid/h/" + issued.ndef().token());
        assertThat(issued.ndef().token()).doesNotContain(p.clinicNumber()).doesNotContain("Synthetic");
        assertThat(tags.issue(nurse, p.id(), "nf-1").tag().id()).isEqualTo(issued.tag().id());   // replay

        var lab = ctx("ten_nf1", "lab_technician", "f1");
        var r = tags.resolve(lab, issued.ndef().uri(), null);
        assertThat(r.outcome()).isEqualTo("local");
        assertThat(r.banner().patientId()).isEqualTo(p.id());
        assertThat(r.banner().allergies()).containsExactly("Synthetic allergen");
        assertThat(AUDIT).anyMatch(a -> a.startsWith("NFC_RESOLVE|" + p.id()));
        assertThat(AUDIT).noneMatch(a -> a.contains(issued.ndef().token()));
        assertThat(fail(() -> tags.resolve(ctx("ten_nf1", "cashier", "f1"), issued.ndef().token(), null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> tags.resolve(ctx("ten_nf1", "triage_nurse", "f2"), issued.ndef().token(), null))).isEqualTo(Kind.NOT_FOUND);   // other facility: no oracle
        assertThat(fail(() -> tags.resolve(lab, "garbage", null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> tags.resolve(lab, issued.ndef().token(), "marketing"))).isEqualTo(Kind.INVALID);
        assertThat(AUDIT).anyMatch(a -> a.startsWith("NFC_RESOLVE|rejected"));

        // a new tag replaces the old one; the old card now answers 409 (revoked)
        var second = tags.issue(nurse, p.id(), "nf-2");
        assertThat(fail(() -> tags.resolve(lab, issued.ndef().token(), null))).isEqualTo(Kind.STATE_CONFLICT);
        // lost card: revoke with If-Match
        assertThat(fail(() -> tags.revoke(lab, second.tag().id(), "1", "lost"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> tags.revoke(nurse, second.tag().id(), "7", "lost"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> tags.revoke(nurse, second.tag().id(), "1", "stolen-ish"))).isEqualTo(Kind.INVALID);
        var rv = tags.revoke(nurse, second.tag().id(), "1", "lost");
        assertThat(rv.active()).isFalse();
        assertThat(rv.revokeReason()).isEqualTo("lost");
        assertThat(fail(() -> tags.revoke(nurse, second.tag().id(), "2", "lost"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> tags.resolve(lab, second.ndef().token(), null))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(AUDIT).anyMatch(a -> a.startsWith("REVOKE_HEALTH_ID_TAG|" + p.id()));

        var page = tags.list(nurse, p.id(), null, 1);
        assertThat(page.items()).hasSize(1);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(tags.list(nurse, p.id(), page.nextCursor(), 1).items()).hasSize(1).extracting(HealthIdTagService.TagView::id).doesNotContain(page.items().get(0).id());
        assertThat(fail(() -> tags.list(nurse, p.id(), "%%", 1))).isEqualTo(Kind.INVALID);

        // forced RLS: another tenant sees no rows and cannot resolve this tenant's card locally
        assertThat(tx.execute(ctx("ten_nf2", "admin", "*"), () -> app.queryForObject("select count(*) from patient_access.health_id_tag", Long.class))).isZero();
        var third = tags.issue(nurse, p.id(), "nf-3");
        assertThat(fail(() -> offline.resolve(ctx("ten_nf2", "admin", "*"), "x", null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(offline.resolve(ctx("ten_nf2", "admin", "*"), third.ndef().token(), null).outcome()).isEqualTo("network_not_configured");
    }

    @Test
    void networkDelegationCarriesPurposeOfUse() {
        var codec = HealthIdTagCodec.of("k2", KEY, null);
        String ref = HealthIdTagCodec.newHealthIdRef();
        NETWORK.directory.put(ref, new HealthNetworkPort.NetworkPatientSummary("net-synthetic-1", "Synthetic Network Patient", 30, "female", "Synthetic Facility", List.of("penicillin")));
        var r = tags.resolve(ctx("ten_nf1", "clinician", "f1"), codec.token(ref, "k2"), "emergency");
        assertThat(r.outcome()).isEqualTo("network");
        assertThat(r.network().networkPatientId()).isEqualTo("net-synthetic-1");
        assertThat(NETWORK.requests).anyMatch(q -> q.purposeOfUse().equals("emergency") && q.tenantId().equals("ten_nf1") && "f1".equals(q.facilityId()));
        assertThat(fail(() -> tags.resolve(ctx("ten_nf1", "clinician", "f1"), codec.token(HealthIdTagCodec.newHealthIdRef(), "k2"), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(AUDIT).anyMatch(a -> a.startsWith("NFC_RESOLVE|net-synthetic-1"));
        assertThat(NETWORK.fetchSummary("net-synthetic-1", NETWORK.requests.get(0))).hasValueSatisfying(b -> assertThat(b).contains("\"Bundle\"", "Immunization"));
    }

    @Test
    void controllerFlagRoleBeforeBody() throws Exception {
        TenantContextHolder.set(ctx("ten_nf3", "admin", "*"));
        mvc.perform(post("/api/v1/patient-access/health-id-tags/resolve").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());   // flag off
        TenantContextHolder.set(ctx("ten_nf1", "cashier", "f1"));
        mvc.perform(post("/api/v1/patient-access/health-id-tags/resolve").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/patient-access/health-id-tags").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_nf1", "clinician", "f1"));
        mvc.perform(post("/api/v1/patient-access/health-id-tags/resolve").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isBadRequest());
        var p = patient("ten_nf1", "f1");
        TenantContextHolder.set(ctx("ten_nf1", "clinician", "f1"));
        mvc.perform(post("/api/v1/patient-access/health-id-tags").header("Idempotency-Key", "nf-mvc-1").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + p.id() + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ndef.externalType").value("opeshealth.net:hid"));
        mvc.perform(get("/api/v1/patient-access/health-id-tags").param("patientId", p.id())).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
    }
}
