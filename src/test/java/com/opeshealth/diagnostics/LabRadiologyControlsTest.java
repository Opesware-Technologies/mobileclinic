package com.opeshealth.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.diagnostics.application.DiagnosticsControlsService;
import com.opeshealth.diagnostics.application.DiagnosticsControlsService.ReferenceInput;
import com.opeshealth.diagnostics.application.DiagnosticsControlsService.SignerInput;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.LabWorkflowService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.JdbcW3DiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.W3FeatureNotEnabledException;
import com.opeshealth.platform.application.W3GateService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.W3Gate;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcW3GateStore;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * W3 laboratory and radiology controls (D1050-D1061) on real PostgreSQL as the NOBYPASSRLS app role: gates default OFF, separate verifier release, signed corrections that keep
 * earlier values, clinic reference data empty by default, critical escalation with read-back, site-scoped numbers, signed radiology reports, legacy-import with unknown completion.
 */
class LabRadiologyControlsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static LabService labs;
    private static RadiologyService radiology;
    private static LabWorkflowService flow;
    private static DiagnosticsControlsService controls;
    private static W3GateService gates;
    private static final Clock CLOCK = Clock.systemUTC();
    private static final int YEAR = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(LabRadiologyControlsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE w3_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_w' || g, 'W' || g FROM generate_series(1, 14) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("w3_login", "postgres"), "w3_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        gates = new W3GateService(tx, new JdbcW3GateStore(app), idem, CLOCK);
        var repo = new JdbcDiagnosticsRepository(app);
        var w3 = new JdbcW3DiagnosticsRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxDiagnosticsEvents(app);
        labs = new LabService(tx, repo, dir, events, idem, CLOCK, LabService.DEFAULT_ACCESSION_START).withControls(gates, w3);
        radiology = new RadiologyService(tx, repo, dir, events, idem, CLOCK, RadiologyService.DEFAULT_STUDY_START).withControls(gates, w3);
        flow = new LabWorkflowService(tx, repo, w3, labs, events, idem, gates, CLOCK);
        controls = new DiagnosticsControlsService(tx, w3, idem, CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String actor, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static void gateOn(String tenant, W3Gate g) {
        gates.set(ctx(tenant, "adm", "admin", "*"), g, true, "SIGN-1", "policy-1", gates.list(ctx(tenant, "adm", "admin", "*")).stream().filter(x -> x.gate() == g).findFirst().orElseThrow().version(), "g-" + tenant + g);
    }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "reg", "admin", "f1"), "f1", new Patient(null, null, null, null, "W3 Patient", 30, Patient.Gender.FEMALE, "+237600000050", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static LabService.OrderInput order(String pid) { return new LabService.OrderInput(pid, LabOrder.Category.BIOCHEMISTRY, "Potassium", LabOrder.SpecimenType.SERUM, null, LabOrder.Urgency.URGENT, "weak", null); }

    private static List<LabOrder.Result> k(String v) { return List.of(new LabOrder.Result("K", v, "mmol/L", "see clinic", null)); }

    private static void addVerifier(String tenant, String actor) { controls.addSigner(ctx(tenant, "adm", "admin", "*"), new SignerInput("lab_verifier", actor, "Verifier " + actor, "LIC-" + actor), "s-" + tenant + actor); }

    @Test
    void gatesAreOffByDefaultAndNeedASignoffToTurnOn() {
        var a = ctx("ten_w1", "adm", "admin", "*");
        assertThat(gates.list(a)).hasSize(4).allMatch(s -> !s.enabled());
        assertThatThrownBy(() -> gates.set(a, W3Gate.LAB_RELEASE_WORKFLOW, true, null, null, 0, "k1")).hasMessageContaining("sign-off");
        assertThatThrownBy(() -> flow.release(ctx("ten_w1", "v1", "clinician", "f1"), "x", 1, "k")).isInstanceOf(W3FeatureNotEnabledException.class);
        // role is judged before the gate: a role that is not allowed gets FORBIDDEN even while the gate is off
        assertThatThrownBy(() -> flow.release(ctx("ten_w1", "c", "cashier", "f1"), "x", 1, "k")).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void withTheGateOffTheLegacyBehaviourIsUnchanged() {
        var c = ctx("ten_w2", "doc", "clinician", "f1");
        var p = patient("ten_w2");
        var o = labs.order(c, order(p.id()), "o1");
        assertThat(o.accessionNumber()).isEqualTo("ACC-" + YEAR + "-081");
        var done = labs.recordResults(c, o.id(), k("4.0"), "ok", "Tech");
        assertThat(done.status()).isEqualTo(LabOrder.Status.COMPLETED);
        assertThat(done.verifiedByActor()).isEqualTo("doc");
    }

    @Test
    void siteScopedAccessionNeedsASiteCodeAndNeverInventsOne() {
        String t = "ten_w3";
        gateOn(t, W3Gate.LAB_RELEASE_WORKFLOW);
        var c = ctx(t, "doc", "clinician", "f1");
        var p = patient(t);
        assertThatThrownBy(() -> labs.order(c, order(p.id()), "o0")).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.NOT_CONFIGURED);
        assertThatThrownBy(() -> controls.setSiteCode(c, "f1", "ab")).isInstanceOf(DiagnosticsException.class);   // not an admin
        var admin = ctx(t, "adm", "admin", "*");
        assertThatThrownBy(() -> controls.setSiteCode(admin, "f1", "a b")).hasMessageContaining("2 to 8");
        controls.setSiteCode(admin, "f1", "dla");
        var a = labs.order(c, order(p.id()), "o1");
        var b = labs.order(c, order(p.id()), "o2");
        assertThat(a.accessionNumber()).isEqualTo("ACC-DLA-" + YEAR + "-000001");
        assertThat(b.accessionNumber()).isEqualTo("ACC-DLA-" + YEAR + "-000002");
        assertThatThrownBy(() -> controls.setSiteCode(admin, "f1", "XYZ")).isInstanceOf(DiagnosticsException.class);   // a code never changes once numbers may exist
        assertThat(flow.state(c, a.id()).accessionLegacy()).isFalse();
    }

    @Test
    void entryThenSeparateVerifierReleaseCorrectionsKeepEarlierValuesAndEscalationNeedsReadBack() {
        String t = "ten_w4";
        gateOn(t, W3Gate.LAB_RELEASE_WORKFLOW);
        var admin = ctx(t, "adm", "admin", "*");
        controls.setSiteCode(admin, "f1", "DLA");
        var doc = ctx(t, "doc", "clinician", "f1");
        var tech = ctx(t, "tech", "lab_technician", "f1");
        var ver = ctx(t, "ver", "clinician", "f1");
        var p = patient(t);
        // no reference configured: UNSET, nothing is flagged by the system
        assertThat(controls.references(admin, null, true)).isEmpty();
        var o = labs.order(doc, order(p.id()), "o1");
        labs.updateSpecimen(tech, o.id(), LabOrder.SpecimenStatus.COLLECTED, null);
        var entered = labs.recordResults(tech, o.id(), k("6.9"), "first", "Tech");
        assertThat(entered.status()).isEqualTo(LabOrder.Status.IN_PROGRESS);
        assertThat(entered.verifiedByActor()).isNull();
        assertThat(flow.state(tech, o.id()).releaseState()).isEqualTo("awaiting_release");
        assertThatThrownBy(() -> labs.recordResults(tech, o.id(), k("1"), null, null)).hasMessageContaining("already entered");
        assertThatThrownBy(() -> labs.recordResults(admin, o.id(), k("1"), null, null)).isInstanceOf(DiagnosticsException.class);   // an administrator never enters results
        // release: not a listed verifier, the entering person, stale If-Match
        assertThatThrownBy(() -> flow.release(ver, o.id(), entered.version(), "r0")).hasMessageContaining("authorised lab verifier");
        addVerifier(t, "ver");
        addVerifier(t, "tech");
        assertThatThrownBy(() -> flow.release(tech, o.id(), entered.version(), "r1")).hasMessageContaining("separation");
        assertThatThrownBy(() -> flow.release(ver, o.id(), entered.version() + 5, "r2")).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        var released = flow.release(ver, o.id(), entered.version(), "r3");
        assertThat(released.status()).isEqualTo(LabOrder.Status.COMPLETED);
        assertThat(released.verifiedByActor()).isEqualTo("ver");
        assertThat(flow.release(ver, o.id(), entered.version(), "r3").id()).isEqualTo(o.id());   // idempotent replay
        assertThat(flow.versions(doc, o.id())).hasSize(1);
        // the clinic may allow the same person to enter and release
        var setting = controls.saveSetting(admin, false, 0);
        assertThat(setting.requireSeparateVerifier()).isFalse();
        // correction: reason required, new signed version, earlier value kept
        assertThatThrownBy(() -> flow.correct(ver, o.id(), new LabWorkflowService.CorrectionInput("correction", " ", k("4.1"), null), released.version(), "c0")).hasMessageContaining("reason");
        var corrected = flow.correct(ver, o.id(), new LabWorkflowService.CorrectionInput("correction", "transcription error", k("4.1"), "recheck"), released.version(), "c1");
        assertThat(corrected.results().get(0).value()).isEqualTo("4.1");
        assertThat(corrected.version()).isGreaterThan(released.version());
        var versions = flow.versions(doc, o.id());
        assertThat(versions).hasSize(2);
        assertThat(versions.get(0).resultsJson()).contains("6.9");
        assertThat(versions.get(1).kind()).isEqualTo("correction");
        assertThat(tx.execute(doc, () -> app.queryForObject("select value from diagnostics.lab_result where tenant_id = ? and lab_order_id = ?", String.class, t, o.id()))).isEqualTo("6.9");   // the original row is untouched
        var addendum = flow.correct(ver, o.id(), new LabWorkflowService.CorrectionInput("addendum", "clinical comment", null, "seen by the clinician"), corrected.version(), "c2");
        assertThat(addendum.results().get(0).value()).isEqualTo("4.1");
        assertThat(flow.versions(doc, o.id())).hasSize(3);
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("delete from diagnostics.lab_result_version where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("update diagnostics.lab_result_version set reason = 'x' where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void criticalLimitsAreClinicDataAndAnEscalationNeedsWhoReadBackAndWhen() {
        String t = "ten_w5";
        gateOn(t, W3Gate.LAB_RELEASE_WORKFLOW);
        var admin = ctx(t, "adm", "admin", "*");
        controls.setSiteCode(admin, "f1", "DLA");
        addVerifier(t, "ver");
        var doc = ctx(t, "doc", "clinician", "f1");
        var tech = ctx(t, "tech", "lab_technician", "f1");
        var ver = ctx(t, "ver", "clinician", "f1");
        var p = patient(t);
        // an invalid reference is refused; a valid one is stored; nothing existed before
        assertThatThrownBy(() -> controls.addReference(admin, new ReferenceInput("Potassium", "K", "mmol/L", null, "any", null, null, BigDecimal.TEN, BigDecimal.ONE, null, null), "ref0")).isInstanceOf(DiagnosticsException.class);
        controls.addReference(admin, new ReferenceInput("Potassium", "K", "mmol/L", "ISE", "any", 0, 150, null, null, new BigDecimal("2.0"), new BigDecimal("7.0")), "ref1");   // SYNTHETIC test limits
        var o = labs.order(doc, order(p.id()), "o1");
        var entered = labs.recordResults(tech, o.id(), k("7.5"), null, "Tech");
        assertThat(entered.hasCritical()).isTrue();
        assertThat(entered.results().get(0).flag()).isEqualTo(LabOrder.Flag.CRITICAL);
        var released = flow.release(ver, o.id(), entered.version(), "r1");
        assertThat(flow.state(doc, o.id()).hasCritical()).isTrue();
        assertThat(flow.state(doc, o.id()).criticalAcknowledged()).isFalse();   // the internal event never counts
        var bad = new LabWorkflowService.EscalationInput("", "Ward doctor", "telephone", Instant.now(), true, null);
        assertThatThrownBy(() -> flow.escalate(tech, o.id(), bad, "e0")).hasMessageContaining("who was called");
        assertThatThrownBy(() -> flow.escalate(tech, o.id(), new LabWorkflowService.EscalationInput("Dr X", "Ward doctor", "telephone", Instant.now(), null, null), "e0")).hasMessageContaining("readBackConfirmed");
        var notRead = flow.escalate(tech, o.id(), new LabWorkflowService.EscalationInput("Dr X", "Ward doctor", "telephone", Instant.now().minusSeconds(60), false, "no answer"), "e1");
        assertThat(notRead.readBackConfirmed()).isFalse();
        assertThat(flow.state(doc, o.id()).criticalAcknowledged()).isFalse();
        var ok = flow.escalate(tech, o.id(), new LabWorkflowService.EscalationInput("Dr X", "Ward doctor", "telephone", Instant.now().minusSeconds(30), true, null), "e2");
        assertThat(flow.escalate(tech, o.id(), new LabWorkflowService.EscalationInput("Dr X", "Ward doctor", "telephone", ok.calledAt(), true, null), "e2").id()).isEqualTo(ok.id());
        assertThat(flow.state(doc, o.id()).criticalAcknowledged()).isTrue();
        assertThat(flow.escalations(doc, o.id())).hasSize(2);
        // a result without a critical value cannot be escalated
        var o2 = labs.order(doc, order(p.id()), "o2");
        labs.recordResults(tech, o2.id(), k("4.0"), null, "Tech");
        assertThatThrownBy(() -> flow.escalate(tech, o2.id(), new LabWorkflowService.EscalationInput("Dr X", "Ward doctor", "telephone", Instant.now(), true, null), "e3")).hasMessageContaining("no critical result");
        assertThat(released.version()).isPositive();
    }

    @Test
    void otherTenantsNeverSeeTheClinicData() {
        gateOn("ten_w6", W3Gate.LAB_RELEASE_WORKFLOW);
        addVerifier("ten_w6", "ver");
        controls.addReference(ctx("ten_w6", "adm", "admin", "*"), new ReferenceInput("Sodium", "Na", "mmol/L", null, null, null, null, null, null, new BigDecimal("1"), null), "rr");
        var other = ctx("ten_w7", "adm", "admin", "*");
        assertThat(controls.signers(other, null, false)).isEmpty();
        assertThat(controls.references(other, null, false)).isEmpty();
        assertThat(controls.siteCodes(other)).isEmpty();
    }

    @Test
    void radiologyFinalReportIsSignedByAnAuthorisedPersonAndNumbersAreSiteScoped() {
        String t = "ten_w8";
        gateOn(t, W3Gate.RADIOLOGY_SIGNED_REPORTS);
        var admin = ctx(t, "adm", "admin", "*");
        var doc = ctx(t, "doc", "clinician", "f1");
        var p = patient(t);
        assertThatThrownBy(() -> radiology.order(doc, p.id(), RadiologyStudy.Type.XRAY, "chest", "r0")).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.NOT_CONFIGURED);
        controls.setSiteCode(admin, "f1", "DLA");
        var s = radiology.order(doc, p.id(), RadiologyStudy.Type.XRAY, "chest", "r1");
        assertThat(s.studyNumber()).isEqualTo("RAD-DLA-" + YEAR + "-000001");
        assertThatThrownBy(() -> radiology.complete(ctx(t, "rg", "radiographer", "f1"), s.id(), "f", "i")).hasMessageContaining("final-report");
        assertThatThrownBy(() -> radiology.finalReport(doc, s.id(), "clear", "normal", s.version(), "f0")).hasMessageContaining("authorised radiologist");
        assertThatThrownBy(() -> radiology.finalReport(ctx(t, "rg", "radiographer", "f1"), s.id(), "clear", "normal", s.version(), "f0")).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        controls.addSigner(admin, new SignerInput("radiologist", "doc", "Dr Doc", "LIC-1"), "sg1");
        assertThatThrownBy(() -> radiology.finalReport(doc, s.id(), "clear", "normal", s.version() + 3, "f1")).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        var done = radiology.finalReport(doc, s.id(), "clear", "normal", s.version(), "f2");
        assertThat(done.status()).isEqualTo(RadiologyStudy.Status.COMPLETED);
        assertThat(done.completedAt()).isNotNull();
        var info = radiology.signature(doc, s.id());
        assertThat(info.signedBy()).isEqualTo("doc");
        assertThat(info.signerKind()).isEqualTo("radiologist");
        assertThat(info.source()).isEqualTo("native");
    }

    @Test
    void legacyImportKeepsAnUnknownCompletionTimeAndLegacyNumbersCannotLookNew() {
        String t = "ten_w9";
        var doc = ctx(t, "doc", "clinician", "f1");
        var p = patient(t);
        // simulate the importer's write path
        var repo = new JdbcDiagnosticsRepository(app);
        var study = new RadiologyStudy("RAD-2026-081", "f1", "RAD-2026-081", p.id(), "W3 Patient", RadiologyStudy.Type.XRAY, "chest", Instant.parse("2026-01-01T08:00:00Z"), "legacy-import", RadiologyStudy.Status.COMPLETED,
                "f", "i", "legacy-import", null, 1);
        tx.execute(doc, () -> { repo.importStudy(t, study); return null; });
        var read = radiology.get(doc, "RAD-2026-081");
        assertThat(read.completedAt()).isNull();
        var info = radiology.signature(doc, "RAD-2026-081");
        assertThat(info.source()).isEqualTo("legacy-import");
        assertThat(info.legacySource()).isEqualTo("typescript-offline-app");
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("update diagnostics.radiology_study set study_number = 'RAD-DLA-2026-000001' where tenant_id = ? and id = ?", t, "RAD-2026-081"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        // an existing placeholder (completion time = order time) becomes unknown through the migration's data fix
        assertThat(owner.queryForObject("select count(*) from diagnostics.radiology_study where source = 'legacy-import' and status = 'completed' and completed_at is not null", Integer.class)).isZero();
    }
}
