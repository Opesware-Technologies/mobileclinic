package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.api.PatientAccessProblemAdvice;
import com.opeshealth.patient_access.api.PortalController;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPortalRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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

/** Safe patient portal (D421): a patient token reads ONLY the patients linked to its account. Real PostgreSQL as the NOBYPASSRLS role. */
class PortalServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static PortalService portal;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PortalServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE portal_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_pa','A'),('ten_pb','B'),('ten_poff','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_pa','api.patient_access',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("portal_login", "postgres"), "portal_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var pr = new JdbcPatientRepository(app);
        patients = new PatientService(tx, pr, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        portal = new PortalService(tx, new JdbcPortalRepository(app), pr, new OutboxPatientEvents(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new PortalController(portal, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new PatientAccessProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }

    private static Patient patient(String tenant, String name) {
        return patients.register(ctx(tenant, "setup", "admin"), "f1", new Patient(null, null, null, null, name, 30, Patient.Gender.FEMALE, "+2376000" + Math.abs(name.hashCode() % 100000), "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind kind(Throwable t) { return ((PatientAccessException) t).kind(); }

    // 1. The safe behaviour: own linked record readable, everything else is 404 (the same as a record that does not exist).
    @Test
    void aPatientTokenReadsOnlyItsLinkedRecords() {
        var mine = patient("ten_pa", "Mine Patient");
        var other = patient("ten_pa", "Other Patient");
        var admin = ctx("ten_pa", "adm", "admin");
        var link = portal.link(admin, mine.id(), "acct-1");
        assertThat(link.active()).isTrue();
        assertThat(portal.link(admin, mine.id(), "acct-1").id()).isEqualTo(link.id());   // idempotent
        var me = ctx("ten_pa", "acct-1", "patient");
        assertThat(portal.myPatients(me)).extracting(PortalService.PortalPatient::id).containsExactly(mine.id());
        assertThat(portal.myPatient(me, mine.id()).fullName()).isEqualTo("Mine Patient");
        assertThatThrownBy(() -> portal.myPatient(me, other.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> portal.myPatient(me, "does-not-exist")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        var stranger = ctx("ten_pa", "acct-2", "patient");
        assertThat(portal.myPatients(stranger)).isEmpty();
        assertThatThrownBy(() -> portal.myPatient(stranger, mine.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        // revoking cuts access at once; the link stays as history
        portal.revoke(admin, link.id());
        assertThat(portal.myPatients(me)).isEmpty();
        assertThatThrownBy(() -> portal.myPatient(me, mine.id())).isInstanceOf(PatientAccessException.class);
        assertThat(portal.links(admin, mine.id(), null, null, 10).items()).singleElement().satisfies(l -> assertThat(l.status().db()).isEqualTo("revoked"));
        assertThatThrownBy(() -> portal.revoke(admin, link.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(portal.link(admin, mine.id(), "acct-1").id()).isNotEqualTo(link.id());   // can be linked again
    }

    // 2. Roles: staff cannot use the portal reads, a patient cannot link or list links, a link needs an existing patient.
    @Test
    void rolesAreEnforcedBeforeAnythingElse() {
        var p = patient("ten_pa", "Role Patient");
        for (String role : List.of("admin", "clinician", "saas_admin"))
            assertThatThrownBy(() -> portal.myPatients(ctx("ten_pa", "u", role))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var patientToken = ctx("ten_pa", "acct-r", "patient");
        assertThatThrownBy(() -> portal.link(patientToken, p.id(), "acct-r")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> portal.link(ctx("ten_pa", "c", "clinician"), p.id(), "acct-r")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> portal.links(patientToken, null, null, null, 10)).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> portal.requireLinkedJoined(ctx("ten_pa", "u", "admin"), p.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var admin = ctx("ten_pa", "adm", "admin");
        assertThatThrownBy(() -> portal.link(admin, "no-such", "acct-r")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> portal.link(admin, p.id(), " ")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(portal.myPatients(patientToken)).isEmpty();   // not linked, so nothing
    }

    // 3. Tenant isolation (RLS read and write), no hard delete, flag gate and HTTP behaviour.
    @Test
    void isolatesTenantsNeverDeletesAndSpeaksHttp() throws Exception {
        var p = patient("ten_pa", "Http Patient");
        var admin = ctx("ten_pa", "adm", "admin");
        var link = portal.link(admin, p.id(), "acct-h");
        // the same account subject in another tenant sees nothing and cannot read the first tenant's patient
        var sameSubjectOtherTenant = ctx("ten_pb", "acct-h", "patient");
        assertThat(portal.myPatients(sameSubjectOtherTenant)).isEmpty();
        assertThatThrownBy(() -> portal.myPatient(sameSubjectOtherTenant, p.id())).isInstanceOf(PatientAccessException.class);
        assertThat(portal.links(ctx("ten_pb", "adm2", "admin"), null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(ctx("ten_pb", "adm2", "admin"), () -> app.update("insert into patient_access.patient_portal_link (tenant_id, id, patient_id, account_id, linked_by, linked_at) values ('ten_pa','x',?,'a','u',now())", p.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from patient_access.patient_portal_link where id = ?", link.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("insert into patient_access.patient_portal_link (tenant_id, id, patient_id, account_id, linked_by, linked_at) values ('ten_pa','dup',?,'acct-h','u',now())", p.id()))).isInstanceOf(Exception.class);   // one active link per account+patient
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'patient_access.portal_link.created'", Integer.class))).isGreaterThanOrEqualTo(1);
        // HTTP
        TenantContextHolder.set(ctx("ten_poff", "adm", "admin"));
        mvc.perform(get("/api/v1/patient-access/portal-links")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_poff", "acct-h", "patient"));
        mvc.perform(get("/api/v1/patient-access/portal/patients")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_pa", "acct-h", "patient"));
        mvc.perform(get("/api/v1/patient-access/portal/patients")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].fullName").value("Http Patient"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + p.id())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/patient-access/portal/patients/someone-else")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/patient-access/portal-links").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + p.id() + "\",\"accountId\":\"acct-h\"}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_pa", "adm", "admin"));
        mvc.perform(get("/api/v1/patient-access/portal/patients")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/patient-access/portal-links").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + p.id() + "\",\"accountId\":\"acct-new\"}")).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("active"));
        mvc.perform(post("/api/v1/patient-access/portal-links/" + link.id() + "/revoke")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("revoked"));
    }
}
