package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.api.PatientAccessProblemAdvice;
import com.opeshealth.patient_access.api.PatientDetailsController;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.patient_access.application.mobile.PatientDetailsService;
import com.opeshealth.patient_access.application.mobile.PatientDetailsService.ContactInput;
import com.opeshealth.patient_access.application.mobile.PatientDetailsService.DobInput;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPortalRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcEmergencyContactRepository;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcPrecautionRepository;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcWristbandRepository;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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

/** Mobile registration with date of birth and emergency contacts, contact edits, banner and portal reads, on real PostgreSQL as the NOBYPASSRLS role. Synthetic data only. */
class PatientDetailsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientDetailsService details;
    private static PatientBannerService banner;
    private static PortalService portal;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-19T10:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientDetailsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pd_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_pd1','D1'),('ten_pd2','D2')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_pd1','api.mobile_practitioner',true),('ten_pd1','api.patient_access',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pd_login", "postgres"), "pd_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var repo = new JdbcPatientRepository(app);
        var patients = new PatientService(tx, repo, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        AuditRecorder audit = (ctx, f, action, id, d) -> AUDIT.add(action + "|" + id + "|" + d);
        var idem = new JdbcIdempotencyKeys(app);
        portal = new PortalService(tx, new JdbcPortalRepository(app), repo, new OutboxPatientEvents(app), CLOCK);
        var ec = new JdbcEmergencyContactRepository(app);
        details = new PatientDetailsService(tx, patients, repo, ec, new OutboxPatientEvents(app), idem, audit, CLOCK).withPortal(portal);
        banner = new PatientBannerService(tx, repo, new JdbcWristbandRepository(app), new OutboxPatientEvents(app), idem, audit, CLOCK).withPrecautions(new JdbcPrecautionRepository(app))
                .withEmergencyContacts(ec);
        mvc = MockMvcBuilders.standaloneSetup(new PatientDetailsController(details, new JdbcTenantFeatureFlags(tx, app)))
                .setControllerAdvice(new FormRegisterProblemAdvice(), new PatientAccessProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static Patient draft() {
        return new Patient(null, "f1", null, null, "Synthetic Registered Patient", 0, Patient.Gender.FEMALE, "+237600000097", "V", null, null, null, null, List.of(), List.of(), null, null, 0);
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static ContactInput c(String name, String rel, Boolean primary) { return new ContactInput(name, "+237 6000 00001", rel, primary); }

    @Test
    void registerWithDobAndContactsThenEdit() {
        var doc = ctx("ten_pd1", "clinician", "u-doc", "f1");
        var nurse = ctx("ten_pd1", "triage_nurse", "u-n", "f1");
        assertThat(fail(() -> details.register(nurse, "f1", draft(), new DobInput("1990-05-04", false), List.of(c("A", "parent", null)), "r-0"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> details.register(doc, "f1", draft(), null, List.of(c("A", "parent", null)), "r-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> details.register(doc, "f1", draft(), new DobInput("2030-01-01", false), List.of(c("A", "parent", null)), "r-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> details.register(doc, "f1", draft(), new DobInput("1990-05-04", false), List.of(), "r-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> details.register(doc, "f1", draft(), new DobInput("1990-05-04", false), List.of(c("A", "cousin", null)), "r-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> details.register(doc, "f1", draft(), new DobInput("1990-05-04", false), List.of(c("A", "parent", true), c("B", "friend", true)), "r-0"))).isEqualTo(Kind.INVALID);

        var r = details.register(doc, "f1", draft(), new DobInput("1980-06-15", true), List.of(c("Synthetic Parent", "parent", null), c("Synthetic Friend", "friend", null)), "r-1");
        assertThat(r.dateOfBirth().date().toString()).isEqualTo("1980-01-01");
        assertThat(r.dateOfBirth().approximate()).isTrue();
        assertThat(r.patient().ageYears()).isEqualTo(46);
        assertThat(r.emergencyContacts()).hasSize(2);
        assertThat(r.emergencyContacts().get(0).primary()).isTrue();
        var pid = r.patient().id();
        // replay: same patient, no duplicate contacts
        assertThat(details.register(doc, "f1", draft(), new DobInput("1980-06-15", true), List.of(c("Synthetic Parent", "parent", null), c("Synthetic Friend", "friend", null)), "r-1")
                .emergencyContacts()).hasSize(2);

        var b = banner.banner(nurse, pid);
        assertThat(b.dateOfBirth()).isEqualTo("1980-01-01");
        assertThat(b.dateOfBirthApproximate()).isTrue();
        assertThat(b.primaryEmergencyContact().relationship()).isEqualTo("parent");

        // add a new primary: the old one is no longer primary
        var x = details.addContact(nurse, pid, c("Synthetic Guardian", "guardian", true), "ec-1");
        assertThat(details.addContact(nurse, pid, c("Synthetic Guardian", "guardian", true), "ec-1").id()).isEqualTo(x.id());
        assertThat(details.contacts(ctx("ten_pd1", "pharmacist", "u-p", "f1"), pid)).filteredOn(y -> y.primary()).extracting(y -> y.id()).containsExactly(x.id());
        assertThat(fail(() -> details.addContact(ctx("ten_pd1", "pharmacist", "u-p", "f1"), pid, c("Z", "other", null), "ec-2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> details.removeContact(nurse, pid, x.id(), "9"))).isEqualTo(Kind.VERSION_CONFLICT);
        details.removeContact(nurse, pid, x.id(), "1");
        assertThat(details.contacts(nurse, pid)).hasSize(2);

        // DOB update with If-Match on the patient version
        long v = owner.queryForObject("select version from patient_access.patient where id = ?", Long.class, pid);
        assertThat(fail(() -> details.setDateOfBirth(doc, pid, new DobInput("1981-02-03", false), String.valueOf(v + 5)))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(details.setDateOfBirth(doc, pid, new DobInput("1981-02-03", false), String.valueOf(v)).approximate()).isFalse();
        assertThat(AUDIT).anyMatch(a -> a.contains("emergency contact(s) recorded at registration")).anyMatch(a -> a.contains("Emergency contact removed"));

        // facility scope, tenant isolation (forced RLS), portal: unlinked = 404, wrong role = 404/403
        assertThat(fail(() -> details.contacts(ctx("ten_pd1", "clinician", "u-x", "f2"), pid))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> details.contacts(ctx("ten_pd2", "admin", "u-y", "*"), pid))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_pd2", "admin", "u-y", "*"), () -> app.queryForObject("select count(*) from patient_access.patient_emergency_contact", Long.class))).isZero();
        try { details.portalContacts(ctx("ten_pd1", "patient", "acct-1", "*"), pid); throw new AssertionError("expected 404"); }
        catch (PatientAccessException e) { assertThat(e.kind()).isEqualTo(PatientAccessException.Kind.NOT_FOUND); }
        portal.link(ctx("ten_pd1", "admin", "u-adm", "*"), pid, "acct-1");
        assertThat(details.portalContacts(ctx("ten_pd1", "patient", "acct-1", "*"), pid)).hasSize(2);
    }

    @Test
    void httpRoleBeforeBodyAndRegistrationShape() throws Exception {
        TenantContextHolder.set(ctx("ten_pd1", "triage_nurse", "u-n", "f1"));
        mvc.perform(post("/api/v1/patient-access/registrations").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_pd1", "clinician", "u-doc", "f1"));
        mvc.perform(post("/api/v1/patient-access/registrations").header("Idempotency-Key", "http-r1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"patient\":{\"facilityId\":\"f1\",\"fullName\":\"Synthetic Http Patient\",\"age\":1,\"gender\":\"male\",\"phone\":\"+237600000096\",\"village\":\"V\"},"
                        + "\"dateOfBirth\":\"2000-03-01\",\"emergencyContacts\":[{\"fullName\":\"Synthetic Sibling\",\"phone\":\"+237600000095\",\"relationship\":\"sibling\"}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.patient.age").value(26)).andExpect(jsonPath("$.emergencyContacts[0].primary").value(true));
        mvc.perform(post("/api/v1/patient-access/registrations").header("Idempotency-Key", "http-r2").contentType(MediaType.APPLICATION_JSON).content("{\"patient\":{}}"))
                .andExpect(status().isBadRequest());
    }
}
