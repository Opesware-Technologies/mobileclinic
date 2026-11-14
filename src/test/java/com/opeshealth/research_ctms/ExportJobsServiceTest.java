package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.api.DeidExportsController;
import com.opeshealth.research_ctms.api.ResearchDtos;
import com.opeshealth.research_ctms.api.ResearchProblemAdvice;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.InKindCatalog;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchRepository.ExportJobsStatusFilter;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.application.ResearchService.AgreementInput;
import com.opeshealth.research_ctms.application.ResearchService.PipelineInput;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.Licensing.*;
import com.opeshealth.research_ctms.infrastructure.DisabledExportRelease;
import com.opeshealth.research_ctms.infrastructure.JdbcResearchRepository;
import com.opeshealth.research_ctms.infrastructure.OutboxResearchEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * De-identified export jobs on real PostgreSQL as the NOBYPASSRLS app role: gates (role, facility scope, consent, k-anonymity, residual identifiers), the state machine and attestation, RLS read+write isolation,
 * idempotency, append-only records enforced by the database, the HTTP contract (no payload, flag-off 404) and the structural proof that nothing can transmit or release data (D135-D139). Patients are synthetic.
 */
class ExportJobsServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ResearchService research;
    private static ExportService exports;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final FakeSource SOURCE = new FakeSource();

    static final class FakeSource implements ExportService.ExportSource {
        List<SourcePatient> patients = List.of();
        final List<Set<String>> calls = new ArrayList<>();

        @Override
        public List<SourcePatient> patients(TenantContext ctx, Set<String> facilityIds, int maxRows) {
            calls.add(new TreeSet<>(facilityIds));
            return patients;
        }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ExportJobsServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ex_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_x' || g, 'X' || g FROM generate_series(1, 40) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_x39','api.research_ctms',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ex_login", "postgres"), "ex_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcResearchRepository(app);
        var events = new OutboxResearchEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        research = new ResearchService(tx, repo, events, idem, InKindCatalog.fromClasspath(), Clock.systemUTC());
        exports = new ExportService(tx, repo, events, idem, SOURCE, Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new DeidExportsController(exports, flags)).setControllerAdvice(new ResearchProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); SOURCE.patients = List.of(); SOURCE.calls.clear(); }

    private static TenantContext ctx(String tenant, String role, Set<String> facilities) { return new TenantContext(tenant, facilities, "u-" + role, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", Set.of("*")); }
    private static TenantContext researcher(String tenant) { return ctx(tenant, "research_officer", Set.of("*")); }

    private static final StandardRules ALL_ON = new StandardRules(true, true, true, true, true, true, true);

    private static Pipeline pipeline(TenantContext admin, String name, StandardRules std) {
        return research.savePipeline(admin, new PipelineInput(name, "", Origin.CUSTOM, "test-salt-" + name, "RSUB", Age.SAFE_HARBOR_5YR_90PLUS, Temporal.YEAR_QUARTER_OFFSET, Geo.REGION_ONLY, std, List.of()), "pk-" + name + admin.tenantId());
    }

    private static SourcePatient patient(int n, String facility, int age, String gender, String region) {
        return new SourcePatient("pat-" + n, facility, "CN-" + (5000 + n), "INS-CMR-" + (9000 + n), "Alicia Zorgblat" + n + " Quimbo" + n, age, gender, "670 12 34 " + (10 + n), "Quartier Zorgville" + n, region, "District" + n, "Kin" + n,
                List.of("Penicillin"), List.of("Asthma"), Instant.parse("2025-05-1" + (n % 9) + "T12:00:00Z"));
    }

    private static List<SourcePatient> cohort(String facility, int count, int from) {
        List<SourcePatient> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(patient(from + i, facility, 34, "female", "Littoral"));
        return out;
    }

    private static ExportJobs.Request req(Pipeline p, String... facilities) { return ExportService.request(p.id(), "IRB-TEST-1", "synthetic research", 5, new TreeSet<>(List.of(facilities))); }

    private static ResearchException fail(Runnable r) {
        try { r.run(); } catch (ResearchException e) { return e; }
        throw new AssertionError("expected ResearchException");
    }

    // ---- the happy path and the attestation -------------------------------------------------------------------------------------
    @Test
    void aCompletedJobRecordsTheArtefactChecksumAndAnAttestedCount() {
        var a = admin("ten_x1");
        var p = pipeline(a, "main", ALL_ON);
        SOURCE.patients = cohort("f1", 12, 1);
        var r = exports.create(a, req(p, "f1"), "k1");
        assertThat(r.job().status()).isEqualTo(ExportJobs.Status.COMPLETED);
        assertThat(r.job().version()).isEqualTo(3);                      // queued -> running -> completed
        assertThat(r.job().crossFacility()).isFalse();
        assertThat(r.job().pipelineVersion()).isEqualTo(p.version());
        var art = r.artefact();
        assertThat(art.recordCount()).isEqualTo(12);
        assertThat(art.recordsByFacility()).containsExactly(java.util.Map.entry("f1", 12L));
        assertThat(art.zeroPhiAttested()).isTrue();
        assertThat(art.certificateStatus()).isEqualTo("COMPLIANT_ZERO_PHI");
        // the database holds the same payload, checksum and count (it re-verifies them itself)
        String payload = owner.queryForObject("select payload from research_ctms.export_payload where tenant_id = 'ten_x1' and job_id = ?", String.class, r.job().id());
        assertThat(ExportJobs.sha256Hex(payload)).isEqualTo(art.checksumSha256());
        assertThat(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize((int) art.byteSize());
        assertThat(owner.queryForObject("select jsonb_array_length(payload::jsonb -> 'records') from research_ctms.export_payload where tenant_id = 'ten_x1'", Integer.class)).isEqualTo(12);
        // nothing identified is in it
        assertThat(payload).doesNotContain("Zorgblat", "Quimbo", "Zorgville", "670 12", "CN-50", "INS-CMR", "District", "Kin1");
        assertThat(payload).contains("\"ageBand\":\"30-34\"").contains("\"cohortRegistrationPeriod\":\"2025-Q2\"").contains("\"pipelineId\":\"" + p.id() + "\"");
        // one scrubbing-log entry was written in the same transaction and the artefact points at it
        var log = research.scrubbingLog(a, null, null, null, 10).items();
        assertThat(log).hasSize(1);
        assertThat(log.get(0).logId()).isEqualTo(art.scrubbingLogId());
        assertThat(log.get(0).zeroPhiAttested()).isTrue();
        assertThat(log.get(0).recordCount()).isEqualTo(12);
        assertThat(log.get(0).certificateDigestShort()).isEqualTo("SHA256:" + art.checksumSha256().substring(0, 15));
        assertThat(exports.get(a, r.job().id()).artefact().checksumSha256()).isEqualTo(art.checksumSha256());
        // an export does NOT accrue licensing balance (TypeScript accrues on pharmacy ingestion; minting money from an export is an owner decision)
        assertThat(owner.queryForObject("select count(*) from research_ctms.licence_ledger where tenant_id = 'ten_x1'", Integer.class)).isZero();
    }

    @Test
    void kAnonymityRemovesRareRecordsAndFailsWhenNothingRemains() {
        var a = admin("ten_x2");
        var p = pipeline(a, "main", ALL_ON);
        List<SourcePatient> mixed = new ArrayList<>(cohort("f1", 12, 1));
        mixed.add(patient(99, "f1", 95, "male", "Adamaoua"));       // alone in its class even after generalisation
        SOURCE.patients = mixed;
        var r = exports.create(a, req(p, "f1"), "k2");
        assertThat(r.artefact().recordCount()).isEqualTo(12);
        assertThat(r.artefact().sourceRecordCount()).isEqualTo(13);
        assertThat(r.artefact().removedByKAnonymity()).isEqualTo(1);
        SOURCE.patients = List.of(patient(1, "f1", 34, "female", "Littoral"), patient(2, "f1", 60, "male", "Centre"), patient(3, "f1", 7, "other", "Adamaoua"));
        var f = exports.create(a, req(p, "f1"), "k3");
        assertThat(f.job().status()).isEqualTo(ExportJobs.Status.FAILED);
        assertThat(f.job().errorCode()).isEqualTo(ExportJobs.Failure.K_ANONYMITY_REMOVED_ALL);
        assertThat(f.artefact()).isNull();
        assertThat(owner.queryForObject("select count(*) from research_ctms.export_payload where tenant_id = 'ten_x2' and job_id = ?", Integer.class, f.job().id())).isZero();
        assertThat(fail(() -> exports.create(a, ExportService.request(p.id(), "IRB", "use", 4, Set.of("f1")), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> ExportService.request(p.id(), "IRB", "use", null, Set.of("f1"))).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void aResidualIdentifierStopsTheExportAndNothingIsStored() {
        var a = admin("ten_x3");
        var p = pipeline(a, "main", ALL_ON);
        List<SourcePatient> ps = new ArrayList<>(cohort("f1", 11, 1));
        ps.add(new SourcePatient("pat-77", "f1", "CN-7777", null, "Bea Moukoko", 34, "female", "670 99 99 99", "Mbalmayo", "Littoral", null, null, List.of("Penicillin"), List.of("seen under file CN-7777 at clinic"),
                Instant.parse("2025-05-11T12:00:00Z")));      // the clinic number leaks through a free-text condition, which no standard detector knows
        SOURCE.patients = ps;
        var r = exports.create(a, req(p, "f1"), "r1");
        assertThat(r.job().status()).isEqualTo(ExportJobs.Status.FAILED);
        assertThat(r.job().errorCode()).isEqualTo(ExportJobs.Failure.PHI_RESIDUAL_DETECTED);
        assertThat(r.artefact()).isNull();
        assertThat(owner.queryForObject("select count(*) from research_ctms.export_payload where tenant_id = 'ten_x3'", Integer.class)).isZero();
        assertThat(research.scrubbingLog(a, null, null, null, 10).items()).isEmpty();      // no log entry claims an export that did not happen
    }

    @Test
    void aStandardNameInStructuredTextIsScrubbedWhichTheTypeScriptPassedThrough() {
        var a = admin("ten_x4");
        var p = pipeline(a, "main", ALL_ON);
        List<SourcePatient> ps = new ArrayList<>(cohort("f1", 11, 1));
        ps.add(new SourcePatient("pat-78", "f1", "CN-7878", null, "Bea Moukoko", 34, "female", "670 99 99 98", "Mbalmayo", "Littoral", null, null, List.of("allergic, says Bea Moukoko"), List.of("Asthma"), Instant.parse("2025-05-11T12:00:00Z")));
        SOURCE.patients = ps;
        var r = exports.create(a, req(p, "f1"), "s1");
        assertThat(r.job().status()).isEqualTo(ExportJobs.Status.COMPLETED);
        String payload = owner.queryForObject("select payload from research_ctms.export_payload where tenant_id = 'ten_x4'", String.class);
        assertThat(payload).contains("[NAME_REDACTED]").doesNotContain("Moukoko");
    }

    // ---- gates ------------------------------------------------------------------------------------------------------------------
    @Test
    void consentGatesCrossFacilityExportAndOnlyActiveFacilitiesAreIncluded() {
        var a = admin("ten_x5");
        var p = pipeline(a, "main", ALL_ON);
        research.createAgreement(a, agreement("f1"), "ag1");
        research.sign(a, "f1", "Dir", "DG");                       // active
        research.createAgreement(a, agreement("f2"), "ag2");      // pending signature: no consent
        SOURCE.patients = new ArrayList<>(cohort("f1", 8, 1));
        SOURCE.patients.addAll(cohort("f2", 8, 50));
        var r = exports.create(researcher("ten_x5"), req(p, "f1", "f2", "f3"), "c1");
        assertThat(r.job().crossFacility()).isTrue();
        assertThat(r.job().includedFacilityIds()).containsExactly("f1");
        assertThat(r.job().excludedFacilityIds()).containsExactly("f2", "f3");     // pending and missing agreements both withhold consent
        assertThat(SOURCE.calls).containsExactly(Set.of("f1"));                    // the source was never asked for a facility without consent
        assertThat(r.artefact().recordsByFacility()).containsExactly(java.util.Map.entry("f1", 8L));
        assertThat(r.artefact().recordCount()).isEqualTo(8);
        var none = exports.create(researcher("ten_x5"), req(p, "f2", "f3"), "c2");
        assertThat(none.job().status()).isEqualTo(ExportJobs.Status.FAILED);
        assertThat(none.job().errorCode()).isEqualTo(ExportJobs.Failure.NO_ELIGIBLE_FACILITY);
        assertThat(none.job().excludedFacilityIds()).containsExactly("f2", "f3");
        assertThat(SOURCE.calls).hasSize(1);
        // the licensing balance is untouched by exporting
        assertThat(research.getAgreement(a, "f1").totalRecordsContributed()).isZero();
    }

    private static AgreementInput agreement(String facility) {
        return new AgreementInput(facility, "Hopital " + facility, "CODE-" + facility, LicenseType.ENTERPRISE, Set.of(Purpose.ACADEMIC_CLINICAL_RESEARCH), Standard.HIPAA_SAFE_HARBOR, null, null, Compensation.CASH_XAF, 500L, null, null, null, null);
    }

    @Test
    void rolesAndFacilityScopeAreEnforced() {
        var a = admin("ten_x6");
        var p = pipeline(a, "main", ALL_ON);
        SOURCE.patients = cohort("f1", 8, 1);
        assertThat(fail(() -> exports.create(admin("ten_x6"), req(p, "f1", "f2"), "z1")).kind()).isEqualTo(Kind.FORBIDDEN);      // more than one facility needs a research role
        assertThat(fail(() -> exports.create(ctx("ten_x6", "patient", Set.of("*")), req(p, "f1"), "z2")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> exports.create(ctx("ten_x6", "fhir_partner", Set.of("*")), req(p, "f1"), "z3")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> exports.get(ctx("ten_x6", "patient", Set.of("*")), "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        var clinician = ctx("ten_x6", "clinician", Set.of("f1"));
        assertThat(fail(() -> exports.create(clinician, req(p, "f2"), "z4")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var own = exports.create(clinician, req(p, "f1"), "z5");                                                                   // a clinician may export their own facility
        assertThat(own.job().status()).isEqualTo(ExportJobs.Status.COMPLETED);
        // facility scope also limits what can be read back
        var other = ctx("ten_x6", "clinician", Set.of("f9"));
        assertThat(fail(() -> exports.get(other, own.job().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(exports.list(other, ExportJobsStatusFilter.ANY, null, 50).items()).isEmpty();
        assertThat(exports.list(clinician, ExportJobsStatusFilter.COMPLETED, null, 50).items()).hasSize(1);
    }

    @Test
    void thePipelineMustBeLiveAndKeepEverySafeHarborRule() {
        var a = admin("ten_x7");
        SOURCE.patients = cohort("f1", 8, 1);
        var weak = pipeline(a, "weak", new StandardRules(true, true, true, true, true, true, false));      // over-89 clamp off: ages would not be aggregated
        assertThat(fail(() -> exports.create(a, req(weak, "f1"), "p1")).kind()).isEqualTo(Kind.INVALID);
        var ok = pipeline(a, "ok", ALL_ON);
        research.retirePipeline(a, ok.id());
        assertThat(fail(() -> exports.create(a, req(ok, "f1"), "p2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> exports.create(a, ExportService.request("nope", "IRB", "use", 5, Set.of("f1")), "p3")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject("select count(*) from research_ctms.export_job where tenant_id = 'ten_x7'", Integer.class)).isZero();      // refusals leave no job behind
    }

    @Test
    void idempotentReplayReturnsTheSameJobAndAChangedRequestIsAConflict() {
        var a = admin("ten_x8");
        var p = pipeline(a, "main", ALL_ON);
        SOURCE.patients = cohort("f1", 8, 1);
        var first = exports.create(a, req(p, "f1"), "same");
        var again = exports.create(a, req(p, "f1"), "same");
        assertThat(again.job().id()).isEqualTo(first.job().id());
        assertThat(owner.queryForObject("select count(*) from research_ctms.export_job where tenant_id = 'ten_x8'", Integer.class)).isEqualTo(1);
        assertThat(fail(() -> exports.create(a, ExportService.request(p.id(), "IRB-OTHER", "synthetic research", 5, Set.of("f1")), "same")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    // ---- isolation --------------------------------------------------------------------------------------------------------------
    @Test
    void tenantIsolationHoldsForReadsAndWrites() {
        var a = admin("ten_x9");
        var p = pipeline(a, "main", ALL_ON);
        SOURCE.patients = cohort("f1", 8, 1);
        var job = exports.create(a, req(p, "f1"), "iso1");
        var b = admin("ten_x10");
        assertThat(fail(() -> exports.get(b, job.job().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(exports.list(b, ExportJobsStatusFilter.ANY, null, 50).items()).isEmpty();
        // read: the app role bound to tenant B sees none of tenant A's rows, in either table
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from research_ctms.export_job", Integer.class))).isZero();
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from research_ctms.export_payload", Integer.class))).isZero();
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from research_ctms.export_payload", Integer.class))).isEqualTo(1);
        // write: tenant B cannot insert a row for tenant A, nor touch A's rows
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into research_ctms.export_job (tenant_id, id, pipeline_id, pipeline_version, irb_protocol, intended_use, k_threshold, requested_facility_ids, cross_facility, requested_by_actor, requested_at, status) "
                + "values ('ten_x9', 'evil', ?, 1, 'I', 'U', 5, '[\"f1\"]'::jsonb, false, 'x', now(), 'queued')", p.id()))).isInstanceOf(Exception.class);
        assertThat(tx.execute(b, () -> app.update("update research_ctms.export_job set requested_by_actor = 'hacked' where tenant_id = 'ten_x9'"))).isZero();
    }

    // ---- append-only and immutability, enforced by the database ----------------------------------------------------------------------
    @Test
    void theDatabaseKeepsRecordsAppendOnlyAndChecksTheAttestation() {
        var a = admin("ten_x11");
        var p = pipeline(a, "main", ALL_ON);
        SOURCE.patients = cohort("f1", 8, 1);
        var done = exports.create(a, req(p, "f1"), "db1");
        String id = done.job().id();
        // the app role can neither change nor delete a payload record or a job
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update research_ctms.export_payload set filename = 'x.json' where job_id = ?", id))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from research_ctms.export_payload where job_id = ?", id))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from research_ctms.export_job where id = ?", id))).isInstanceOf(Exception.class);
        // not even the table owner can: triggers hold for everyone
        assertThatThrownBy(() -> owner.update("update research_ctms.export_payload set filename = 'x.json' where job_id = ?", id)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("delete from research_ctms.export_job where id = ?", id)).isInstanceOf(Exception.class);
        // a finished job cannot move again and its request cannot be rewritten
        assertThatThrownBy(() -> owner.update("update research_ctms.export_job set status = 'running' where id = ?", id)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.export_job set status = 'queued' where id = ?", id)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.export_job set irb_protocol = 'other' where id = ?", id)).isInstanceOf(Exception.class);
        assertThat(owner.queryForObject("select count(*) from research_ctms.export_payload where job_id = ?", Integer.class, id)).isEqualTo(1);

        // a new job in state running: the checks reject a payload whose checksum, count or attestation is wrong, and accept a consistent one (positive control)
        owner.update("insert into research_ctms.export_job (tenant_id, id, pipeline_id, pipeline_version, irb_protocol, intended_use, k_threshold, requested_facility_ids, cross_facility, requested_by_actor, requested_at, status, started_at) "
                + "values ('ten_x11', 'manual', ?, 1, 'I', 'U', 5, '[\"f1\"]'::jsonb, false, 'x', now(), 'running', now())", p.id());
        String payload = "{\"records\":[{\"a\":1},{\"a\":2}]}";
        String sum = ExportJobs.sha256Hex(payload);
        String log = done.artefact().scrubbingLogId();
        String insert = "insert into research_ctms.export_payload (tenant_id, job_id, filename, mime_type, record_count, source_record_count, removed_by_k_anonymity, records_by_facility, checksum_sha256, byte_size, payload, zero_phi_attested, "
                + "residual_phi_hits, certificate_id, certificate_status, scrubbing_log_id, created_at) values ('ten_x11', 'manual', 'f.json', 'application/json', ?, 2, 0, '{\"f1\":2}'::jsonb, ?, ?, ?, ?, ?, 'C', ?, ?, now())";
        assertThatThrownBy(() -> owner.update(insert, 2, "0".repeat(64), payload.length(), payload, true, 0, "COMPLIANT_ZERO_PHI", log)).isInstanceOf(Exception.class);                  // wrong checksum
        assertThatThrownBy(() -> owner.update(insert, 3, sum, payload.length(), payload, true, 0, "COMPLIANT_ZERO_PHI", log)).isInstanceOf(Exception.class);                          // count differs from the records in the payload
        assertThatThrownBy(() -> owner.update(insert, 2, sum, payload.length(), payload, true, 4, "COMPLIANT_ZERO_PHI", log)).isInstanceOf(Exception.class);                          // zero PHI attested despite residual hits
        assertThatThrownBy(() -> owner.update(insert, 2, sum, payload.length(), payload, false, 0, "COMPLIANT_ZERO_PHI", log)).isInstanceOf(Exception.class);                         // status contradicts the attestation
        assertThatThrownBy(() -> owner.update(insert, 2, sum, payload.length() + 1, payload, true, 0, "COMPLIANT_ZERO_PHI", log)).isInstanceOf(Exception.class);                     // wrong byte size
        assertThat(owner.update(insert, 2, sum, payload.length(), payload, true, 0, "COMPLIANT_ZERO_PHI", log)).isEqualTo(1);
    }

    // ---- HTTP -----------------------------------------------------------------------------------------------------------------------
    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void httpContractHasNoPayloadRequiresAKeyAndIsOffByDefault() throws Exception {
        // flag off (default): 404
        TenantContextHolder.set(admin("ten_x12"));
        send("/api/v1/research-ctms/deid-exports", "{}", "h0").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/research-ctms/deid-exports")).andExpect(status().isNotFound());

        var a = admin("ten_x39");
        TenantContextHolder.set(a);
        var p = pipeline(a, "http", ALL_ON);
        SOURCE.patients = cohort("f1", 8, 1);
        String json = "{\"pipelineId\":\"" + p.id() + "\",\"irbProtocol\":\"IRB-H\",\"intendedUse\":\"synthetic\",\"kAnonymityThreshold\":5,\"facilityIds\":[\"f1\"]}";
        send("/api/v1/research-ctms/deid-exports", json, null).andExpect(status().isBadRequest());                                   // Idempotency-Key is required
        send("/api/v1/research-ctms/deid-exports", json.replace("\"kAnonymityThreshold\":5,", ""), "h1").andExpect(status().isBadRequest());   // no default k
        send("/api/v1/research-ctms/deid-exports", json.replace("\"irbProtocol\":\"IRB-H\",", ""), "h2").andExpect(status().isBadRequest());   // no default protocol
        var created = send("/api/v1/research-ctms/deid-exports", json, "h3").andExpect(status().isCreated());
        JsonNode j = body(created);
        assertThat(j.get("status").asString()).isEqualTo("completed");
        assertThat(j.get("artefact").get("recordCount").asLong()).isEqualTo(8);
        assertThat(j.get("artefact").get("checksumSha256").asString()).matches("[0-9a-f]{64}");
        assertThat(j.toString()).doesNotContain("\"payload\"").doesNotContain("Zorgblat");
        assertThat(j.get("artefact").has("payload")).isFalse();
        mvc.perform(get("/api/v1/research-ctms/deid-exports/" + j.get("id").asString())).andExpect(status().isOk());
        JsonNode list = body(mvc.perform(get("/api/v1/research-ctms/deid-exports?status=completed")).andExpect(status().isOk()));
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("artefact").isNull()).isTrue();      // list pages carry no artefact
        // a replay with the same key returns the same job
        assertThat(body(send("/api/v1/research-ctms/deid-exports", json, "h3")).get("id").asString()).isEqualTo(j.get("id").asString());
        TenantContextHolder.set(ctx("ten_x39", "patient", Set.of("*")));
        mvc.perform(get("/api/v1/research-ctms/deid-exports/" + j.get("id").asString())).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_x38"));
        mvc.perform(get("/api/v1/research-ctms/deid-exports/" + j.get("id").asString())).andExpect(status().isNotFound());
    }

    // ---- nothing can transmit or release data ---------------------------------------------------------------------------------------
    @Test
    void releaseIsADisabledPortAndNoTransmissionPathExists() {
        assertThatThrownBy(() -> new DisabledExportRelease().release("ten_x1", "job", "anyone")).isInstanceOf(ExportJobs.ReleaseDisabledException.class);
        // no payload, download link or recipient in the public views
        var view = java.util.Arrays.stream(ResearchDtos.ExportArtefactView.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).toList();
        assertThat(view).doesNotContain("payload", "data", "downloadUrl", "downloadToken", "recipient");
        var jobView = java.util.Arrays.stream(ResearchDtos.ExportJobView.class.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).toList();
        assertThat(jobView).doesNotContain("payload", "data", "downloadUrl", "downloadToken", "recipient");
    }
}
