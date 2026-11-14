package com.opeshealth.inpatient_acute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.inpatient_acute.api.IcuFlowsheetsController;
import com.opeshealth.inpatient_acute.api.InpatientProblemAdvice;
import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.application.InpatientService.FlowsheetInput;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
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

/** Critical-care flowsheet (D420) on real PostgreSQL as the NOBYPASSRLS app role: round trip, refusals, RLS, append-only, idempotency, flag gate. */
class IcuFlowsheetTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InpatientService svc;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(IcuFlowsheetTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE flw_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_fa','A'),('ten_fb','B'),('ten_foff','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_fa','api.inpatient_acute',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("flw_login", "postgres"), "flw_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        svc = new InpatientService(tx, new JdbcInpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxInpatientEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new IcuFlowsheetsController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new InpatientProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin"), "f1", new Patient(null, null, null, null, "Icu Patient", 60, Patient.Gender.FEMALE, "+237600000071", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static FlowsheetInput input(String patientId) {
        return new FlowsheetInput("ICU", "ICU-BED-02", patientId, 6, 14, -1, "CPAP", 45, 6.0, false, false, -180);
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    // 1. Round trip: values are stored exactly as recorded (TypeScript seed icu-flw-01), name/author/time are the server's.
    @Test
    void recordsTheTypeScriptShapeExactlyAndTheServerOwnsNameAuthorAndTime() {
        var p = patient("ten_fa");
        var c = ctx("ten_fa", "clinician");
        var f = svc.recordFlowsheet(c, input(p.id()), "k1");
        assertThat(f.unitType().db()).isEqualTo("ICU");
        assertThat(f.sofaScore()).isEqualTo(6);
        assertThat(f.apacheIiScore()).isEqualTo(14);
        assertThat(f.rassSedationScore()).isEqualTo(-1);
        assertThat(f.ventilatorMode().db()).isEqualTo("CPAP");
        assertThat(f.fio2Pct()).isEqualTo(45);
        assertThat(f.peepCmH2o()).isEqualTo(6.0);
        assertThat(f.fluidBalanceMl24h()).isEqualTo(-180);
        assertThat(f.patientName()).isEqualTo("Icu Patient");
        assertThat(f.recordedByActor()).isEqualTo("u-clinician");
        assertThat(f.recordedAt()).isNotNull();
        var back = svc.getFlowsheet(c, f.id());
        assertThat(back.sofaScore()).isEqualTo(6);
        assertThat(svc.flowsheets(c, p.id(), "ICU", null, 10).items()).hasSize(1);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'inpatient_acute.icu_flowsheet.recorded' and aggregate_id = ?", f.id())).isEqualTo(1);
    }

    // 2. Refusals: role before validation, enumerations, missing patient, idempotency conflict, replay adds nothing.
    @Test
    void refusesRolesBadEnumerationsAndUnknownPatientsAndReplaysAreIdempotent() {
        var p = patient("ten_fa");
        var bad = new FlowsheetInput("WARD", "", "x", 0, 0, 0, "BOGUS", 0, 0.0, false, false, 0);
        assertThatThrownBy(() -> svc.recordFlowsheet(ctx("ten_fa", "patient"), bad, "k")).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));   // role first, not 400
        assertThatThrownBy(() -> svc.flowsheets(ctx("ten_fa", "patient"), null, null, null, 10)).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var c = ctx("ten_fa", "clinician");
        assertThatThrownBy(() -> svc.recordFlowsheet(c, bad, "k")).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.recordFlowsheet(c, input(p.id()), null)).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.recordFlowsheet(c, input("nope"), "k2")).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        var first = svc.recordFlowsheet(c, input(p.id()), "same");
        var replay = svc.recordFlowsheet(c, input(p.id()), "same");
        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(count(c, "select count(*) from inpatient_acute.icu_flowsheet where patient_id = ?", p.id())).isEqualTo(1);
        var missing = new FlowsheetInput("ICU", "B1", p.id(), null, 1, 1, "CPAP", 21, 5.0, null, null, 0);
        assertThatThrownBy(() -> svc.recordFlowsheet(c, missing, "k3")).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        var other = new FlowsheetInput("NICU", "NICU-INC-01", p.id(), 2, 5, 0, "HFNC", 30, 4.0, true, true, 12);
        assertThatThrownBy(() -> svc.recordFlowsheet(c, other, "same")).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
    }

    // 3. Isolation and immutability: RLS read AND write, append-only grants, flag gate over HTTP.
    @Test
    void isolatesTenantsIsAppendOnlyAndFlagOffIs404() throws Exception {
        var p = patient("ten_fa");
        var f = svc.recordFlowsheet(ctx("ten_fa", "clinician"), input(p.id()), "iso");
        var b = ctx("ten_fb", "admin");
        assertThatThrownBy(() -> svc.getFlowsheet(b, f.id())).isInstanceOfSatisfying(InpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(svc.flowsheets(b, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into inpatient_acute.icu_flowsheet (tenant_id, id, unit_type, bed_code, patient_id, patient_name, sofa_score, apache_ii_score, rass_sedation_score, ventilator_mode, fio2_pct, peep_cmh2o, fluid_balance_ml_24h, recorded_by_actor, recorded_at) values ('ten_fa','x','ICU','B','p','n',0,0,0,'CPAP',21,5,0,'u',now())")))
                .isInstanceOf(Exception.class);   // RLS WITH CHECK refuses a write for another tenant
        var a = ctx("ten_fa", "admin");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update inpatient_acute.icu_flowsheet set sofa_score = 99 where id = ?", f.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from inpatient_acute.icu_flowsheet where id = ?", f.id()))).isInstanceOf(Exception.class);
        assertThat(svc.getFlowsheet(a, f.id()).sofaScore()).isEqualTo(6);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into inpatient_acute.icu_flowsheet (tenant_id, id, unit_type, bed_code, patient_id, patient_name, sofa_score, apache_ii_score, rass_sedation_score, ventilator_mode, fio2_pct, peep_cmh2o, fluid_balance_ml_24h, recorded_by_actor, recorded_at) values ('ten_fa','y','WARD','B','p','n',0,0,0,'CPAP',21,5,0,'u',now())")))
                .isInstanceOf(Exception.class);   // unit enumeration enforced by the database
        TenantContextHolder.set(ctx("ten_foff", "admin"));
        mvc.perform(get("/api/v1/inpatient-acute/icu-flowsheets")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/inpatient-acute/icu-flowsheets").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "k").content("{}")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_fa", "clinician"));
        String body = "{\"unitType\":\"NICU\",\"bedCode\":\"NICU-INC-01\",\"patientId\":\"" + p.id() + "\",\"sofaScore\":2,\"apacheIiScore\":5,\"rassSedationScore\":0,\"ventilatorMode\":\"HFNC\",\"fio2Pct\":30,\"peepCmH2o\":4.0,\"nicuPhototherapyActive\":true,\"kangarooMotherCare\":false,\"fluidBalanceMl24h\":55}";
        mvc.perform(post("/api/v1/inpatient-acute/icu-flowsheets").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // key required
        mvc.perform(post("/api/v1/inpatient-acute/icu-flowsheets").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h1").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.unitType").value("NICU")).andExpect(jsonPath("$.nicuPhototherapyActive").value(true)).andExpect(jsonPath("$.peepCmH2o").value(4.0));
        TenantContextHolder.set(ctx("ten_fa", "patient"));
        mvc.perform(get("/api/v1/inpatient-acute/icu-flowsheets")).andExpect(status().isForbidden());
    }
}
