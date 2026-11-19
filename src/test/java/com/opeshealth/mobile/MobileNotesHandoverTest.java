package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.handover.MobileNotesController;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService.NoteInput;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService.SbarInput;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.handover.JdbcMobileNotesRepository;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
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

/**
 * C-16 shift handover (SBAR) and C-15 mobile progress notes on real PostgreSQL as the NOBYPASSRLS app role: roles, facility scope, tenant isolation,
 * idempotency, If-Match, writer != acknowledger, author-only sign, final records (trigger), outbox and audit. Synthetic data only.
 */
class MobileNotesHandoverTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static MobileNotesService notes;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MobileNotesHandoverTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mn_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_mn1','N1'),('ten_mn2','N2'),('ten_mn3','N3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_mn1','api.mobile_practitioner',true),('ten_mn2','api.mobile_practitioner',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mn_login", "postgres"), "mn_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId() + "|" + details);
        notes = new MobileNotesService(tx, new JdbcMobileNotesRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app),
                new JdbcIdempotencyKeys(app), audit, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new MobileNotesController(notes, flags)).setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static Patient patient(String tenant, String fac) {
        return patients.register(new TenantContext(tenant, Set.of(fac), "u-admin", Set.of("admin"), false), fac, new Patient(null, null, null, null, "Synthetic Ward Patient", 61,
                Patient.Gender.MALE, "+237600000098", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static SbarInput sbar(String pid) { return new SbarInput(pid, "Synthetic situation", "Synthetic background", "Synthetic assessment", "Synthetic recommendation"); }

    @Test
    void handoverWriteListAcknowledge() {
        var p = patient("ten_mn1", "f1");
        var other = patient("ten_mn1", "f2");
        var out = ctx("ten_mn1", "triage_nurse", "u-out", "f1");
        var in = ctx("ten_mn1", "triage_nurse", "u-in", "f1");

        assertThat(fail(() -> notes.writeHandover(ctx("ten_mn1", "pharmacist", "u-ph", "f1"), sbar(p.id()), "h-0"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> notes.writeHandover(ctx("ten_mn1", "admin", "u-ad", "*"), sbar(p.id()), "h-0"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> notes.writeHandover(out, sbar(p.id()), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> notes.writeHandover(out, new SbarInput(p.id(), "s", " ", "a", "r"), "h-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> notes.writeHandover(out, sbar(other.id()), "h-x"))).isEqualTo(Kind.FACILITY_FORBIDDEN);

        var h = notes.writeHandover(out, sbar(p.id()), "h-1");
        assertThat(h.patientName()).isEqualTo("Synthetic Ward Patient");
        assertThat(h.clinicNumber()).isNotBlank();
        assertThat(notes.writeHandover(out, sbar(p.id()), "h-1").id()).isEqualTo(h.id());
        assertThat(fail(() -> notes.writeHandover(out, new SbarInput(p.id(), "changed", "b", "a", "r"), "h-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);

        assertThat(notes.handovers(in, null, "open", null, 50).items()).extracting(x -> x.id()).containsExactly(h.id());
        assertThat(notes.handovers(ctx("ten_mn1", "clinician", "u-c2", "f2"), null, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> notes.handovers(ctx("ten_mn1", "clinician", "u-c2", "f2"), "f1", null, null, 50))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> notes.handovers(in, null, "bogus", null, 50))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> notes.handover(ctx("ten_mn1", "clinician", "u-c2", "f2"), h.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);

        // the writer cannot acknowledge; the incoming nurse does, once, at the current version
        assertThat(fail(() -> notes.acknowledge(out, h.id(), "1"))).isEqualTo(Kind.UNPROCESSABLE);
        assertThat(fail(() -> notes.acknowledge(in, h.id(), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> notes.acknowledge(in, h.id(), "7"))).isEqualTo(Kind.VERSION_CONFLICT);
        var ack = notes.acknowledge(in, h.id(), "1");
        assertThat(ack.acknowledgedBy()).isEqualTo("u-in");
        assertThat(ack.version()).isEqualTo(2);
        assertThat(fail(() -> notes.acknowledge(ctx("ten_mn1", "clinician", "u-c", "f1"), h.id(), "2"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(notes.handovers(in, "f1", "open", null, 50).items()).isEmpty();
        assertThat(notes.handovers(in, "f1", "acknowledged", null, 50).items()).hasSize(1);

        // final record (trigger), audit and outbox (ids only)
        assertThat(fail2(() -> owner.update("update outpatient_clinical.shift_handover set situation = 'x' where id = ?", h.id()))).contains("final");
        assertThat(AUDIT).anyMatch(a -> a.contains("u-out|Shift handover (SBAR) written")).anyMatch(a -> a.contains("u-in|Shift handover (SBAR) acknowledged"));
        assertThat(owner.queryForList("select payload::text from platform.outbox_events where event_type like 'outpatient_clinical.handover.%' and aggregate_id = ?", String.class, h.id()))
                .hasSize(2).noneMatch(x -> x.contains("Synthetic"));

        // tenant isolation (forced RLS)
        assertThat(fail(() -> notes.handover(ctx("ten_mn2", "clinician", "u-z", "*"), h.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_mn2", "clinician", "u-z", "*"), () -> app.queryForObject("select count(*) from outpatient_clinical.shift_handover", Long.class))).isZero();
    }

    @Test
    void handoverPagination() {
        var p = patient("ten_mn1", "f9");
        var n = ctx("ten_mn1", "clinician", "u-pg", "f9");
        for (int i = 0; i < 3; i++) notes.writeHandover(n, sbar(p.id()), "pg-" + i);
        var first = notes.handovers(n, "f9", null, null, 2);
        assertThat(first.items()).hasSize(2);
        assertThat(first.nextCursor()).isNotNull();
        var second = notes.handovers(n, "f9", null, first.nextCursor(), 2);
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
        assertThat(fail(() -> notes.handovers(n, "f9", null, "not-a-cursor", 2))).isEqualTo(Kind.INVALID);
    }

    @Test
    void progressNotesDraftAndSign() {
        var p = patient("ten_mn1", "f3");
        var doc = ctx("ten_mn1", "clinician", "u-doc", "f3");
        var nurse = ctx("ten_mn1", "triage_nurse", "u-nurse", "f3");
        NoteInput in = new NoteInput(p.id(), "soap", "Synthetic S", "Synthetic O", "Synthetic A", "Synthetic P");
        assertThat(fail(() -> notes.writeNote(nurse, in, "n-0"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> notes.writeNote(doc, new NoteInput(p.id(), "essay", "x", null, null, null), "n-0"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> notes.writeNote(doc, new NoteInput(p.id(), "free", " ", null, null, null), "n-0"))).isEqualTo(Kind.INVALID);
        var n = notes.writeNote(doc, in, "n-1");
        assertThat(n.status()).isEqualTo("draft");
        assertThat(notes.writeNote(doc, in, "n-1").id()).isEqualTo(n.id());
        assertThat(notes.notes(nurse, p.id())).extracting(x -> x.id()).containsExactly(n.id());
        assertThat(fail(() -> notes.sign(ctx("ten_mn1", "clinician", "u-doc2", "f3"), n.id(), "1"))).isEqualTo(Kind.UNPROCESSABLE);
        assertThat(fail(() -> notes.sign(doc, n.id(), "3"))).isEqualTo(Kind.VERSION_CONFLICT);
        var s = notes.sign(doc, n.id(), "1");
        assertThat(s.status()).isEqualTo("signed");
        assertThat(s.signedAt()).isNotNull();
        assertThat(fail(() -> notes.sign(doc, n.id(), "2"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail2(() -> owner.update("update outpatient_clinical.progress_note set plan = 'x' where id = ?", n.id()))).contains("final");
        assertThat(AUDIT).anyMatch(a -> a.contains("u-doc|Progress note signed"));
        assertThat(fail(() -> notes.notes(ctx("ten_mn2", "clinician", "u-z", "*"), p.id()))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void httpFlagRoleFirstAndShapes() throws Exception {
        var p = patient("ten_mn1", "f4");
        TenantContextHolder.set(ctx("ten_mn3", "clinician", "u-c", "*"));
        mvc.perform(get("/api/v1/outpatient-clinical/handovers")).andExpect(status().isNotFound());   // flag OFF
        TenantContextHolder.set(ctx("ten_mn1", "pharmacist", "u-ph", "f4"));
        mvc.perform(post("/api/v1/outpatient-clinical/handovers").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());   // role before body
        mvc.perform(post("/api/v1/outpatient-clinical/handovers/x/acknowledge")).andExpect(status().isForbidden());   // role before If-Match
        TenantContextHolder.set(ctx("ten_mn1", "triage_nurse", "u-n1", "f4"));
        mvc.perform(post("/api/v1/outpatient-clinical/progress-notes").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/outpatient-clinical/handovers").header("Idempotency-Key", "http-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + p.id() + "\",\"situation\":\"S\",\"background\":\"B\",\"assessment\":\"A\",\"recommendation\":\"R\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("open")).andExpect(jsonPath("$.patientName").value("Synthetic Ward Patient"));
        mvc.perform(post("/api/v1/outpatient-clinical/handovers").header("Idempotency-Key", "http-2").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/outpatient-clinical/handovers").param("facilityId", "f4")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].clinicNumber").isNotEmpty());
        mvc.perform(get("/api/v1/outpatient-clinical/patients/" + p.id() + "/progress-notes")).andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
    }

    private static String fail2(Runnable r) {
        try { r.run(); } catch (RuntimeException e) { return String.valueOf(e.getMessage()); }
        throw new AssertionError("expected a failure");
    }
}
