package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.api.CategoryExportJobsController;
import com.opeshealth.research_ctms.application.CategoryExportService;
import com.opeshealth.research_ctms.application.ExportEngineException;
import com.opeshealth.research_ctms.application.DispensationDataset;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.PharmacyExportRepository;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import com.opeshealth.research_ctms.application.ResearchCategoryDatasets;
import com.opeshealth.research_ctms.domain.CategoryExports.Status;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import com.opeshealth.research_ctms.infrastructure.JdbcCategoryExportRepository;
import com.opeshealth.research_ctms.infrastructure.JdbcResearchRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Category export job engine on real PostgreSQL as the NOBYPASSRLS app role. Synthetic patients only (no real names or numbers). */
class CategoryExportEnginePgTest {
    private static final String GOOD_SECRET = "test-only-export-signing-secret-0123456789abcdef";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-11-18T10:00:00Z"));
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static final class MutableClock extends Clock {
        volatile Instant now;
        MutableClock(Instant now) { this.now = now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    }

    /** 12 synthetic patients at facility fac-a: 10 share one quasi-identifier class, 2 are rare (removed by k = 5). */
    static final ExportService.ExportSource SOURCE = (ctx, facilities, max) -> {
        List<SourcePatient> out = new ArrayList<>();
        for (int i = 0; i < 10; i++)
            out.add(new SourcePatient("pt-" + i, "fac-a", "CLN-90" + i, "INS-CMR-SYN" + i, "Synthname Testperson" + i, 34, "female", "699000" + (100 + i), "Synthvillage", "Centre", "Synthdistrict", null, null, null,
                    Instant.parse("2026-01-01T00:00:00Z")));
        out.add(new SourcePatient("pt-r1", "fac-a", "CLN-991", null, "Rare Synthperson", 93, "male", null, null, "Nord", null, null, null, null, Instant.parse("2026-01-01T00:00:00Z")));
        out.add(new SourcePatient("pt-r2", "fac-a", "CLN-992", null, "Other Synthperson", 61, "male", null, null, "Est", null, null, null, null, Instant.parse("2026-01-01T00:00:00Z")));
        return out.stream().filter(p -> facilities.contains(p.facilityId())).limit(max).toList();
    };

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CategoryExportEnginePgTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cx_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 6) g");
            s.execute("INSERT INTO research_ctms.study_protocol_salts (tenant_id, protocol_id, key_version, salt, created_by) SELECT 'ten_c' || g, 'IRB-SYN-1', 1, 'synthetic-salt-' || g, 'test' FROM generate_series(1, 6) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cx_login", "postgres"), "cx_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
    }

    @AfterAll
    static void stop() throws Exception { if (pg != null) pg.close(); }

    private static CategoryExportService svc(String secret) { return svc(secret, 50_000); }

    private static CategoryExportService svc(String secret, int maxRows) { return svc(secret, maxRows, new ResearchCategoryDatasets(SOURCE, Map.of())); }

    private static CategoryExportService svc(String secret, int maxRows, ResearchCategoryDatasets datasets) {
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(ctx.tenantId() + "|" + action + "|" + details);
        return new CategoryExportService(tx, new JdbcCategoryExportRepository(app), new JdbcResearchRepository(app), datasets, new JdbcIdempotencyKeys(app), audit, CLOCK,
                new CategoryExportService.Settings(secret, Duration.ofMinutes(5), Duration.ofHours(24), maxRows, 10_000_000));
    }

    private static TenantContext ctx(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("fac-a"), actor, Set.of(role), true); }

    private static TenantContext system(String tenant) { return new TenantContext(tenant, Set.of(TenantContext.ALL_FACILITIES), "system:test", Set.of("system"), false); }

    private static CategoryExportService.Submit cohort(String format) {
        return CategoryExportService.request("clinical_medicine_research", "patients_cohort", format, "IRB-SYN-1", "Synthetic engine test", Set.of("fac-a"));
    }

    private static String code(Throwable e) { return ((ExportEngineException) e).code(); }

    private static int jobs(String tenant) { return owner.queryForObject("select count(*) from research_ctms.category_export_job where tenant_id = ?", Integer.class, tenant); }

    @Test
    void refusesUntilTheClinicConfiguresThresholdsAndForUnmodelledCategories() {
        var s = svc(GOOD_SECRET);
        var officer = ctx("ten_c1", "officer-1", "research_officer");
        assertThatThrownBy(() -> s.submit(officer, cohort("json"), "k1")).satisfies(e -> assertThat(code(e)).isEqualTo("PRIVACY_CONFIG_UNSET"));
        for (String[] c : new String[][] {{"ai_machine_learning_training", "all_combined", "SOURCE_NOT_MODELLED"}, {"clinical_medicine_research", "clinical_encounters", "SOURCE_NOT_MODELLED"},
                {"drug_betterment_pharmacology", "pharmacy_dispensations", "PRODUCER_NOT_WIRED"}, {"epidemiological_surveillance", "all_combined", "PRODUCER_NOT_WIRED"},
                {"health_economics_supply_chain", "pharmacy_dispensations", "SOURCE_NOT_MODELLED"}}) {
            var req = CategoryExportService.request(c[0], c[1], "json", "IRB-SYN-1", "x", Set.of("fac-a"));
            assertThatThrownBy(() -> s.submit(officer, req, "k-" + c[0])).isInstanceOfSatisfying(ExportEngineException.class, e -> {
                assertThat(e.code()).isEqualTo(c[2]);
                assertThat(e.kind()).isEqualTo(ExportEngineException.Kind.CONFLICT);
            });
        }
        // the config role is admin / saas_admin only; k below 5 is refused; no defaults
        assertThatThrownBy(() -> s.savePrivacyConfig(officer, 5, 3, null, null)).satisfies(e -> assertThat(((ExportEngineException) e).kind()).isEqualTo(ExportEngineException.Kind.FORBIDDEN));
        var admin = ctx("ten_c1", "admin-1", "admin");
        assertThatThrownBy(() -> s.savePrivacyConfig(admin, 4, 3, null, null)).satisfies(e -> assertThat(code(e)).isEqualTo("INVALID"));
        assertThatThrownBy(() -> s.savePrivacyConfig(admin, null, 3, null, null)).satisfies(e -> assertThat(code(e)).isEqualTo("INVALID"));
        var cfg = s.savePrivacyConfig(admin, 5, 3, null, null);
        assertThatThrownBy(() -> s.savePrivacyConfig(admin, 6, 3, null, null)).satisfies(e -> assertThat(code(e)).isEqualTo("IF_MATCH_REQUIRED"));
        assertThat(s.savePrivacyConfig(admin, 6, 3, null, cfg.version()).kThreshold()).isEqualTo(6);
        // a protocol without a study salt is refused, never derived
        var noSalt = CategoryExportService.request("clinical_medicine_research", "patients_cohort", "json", "IRB-NO-SALT", "x", Set.of("fac-a"));
        assertThatThrownBy(() -> s.submit(officer, noSalt, "k-ns")).satisfies(e -> assertThat(code(e)).isEqualTo("STUDY_SALT_MISSING"));
        // a role without RESEARCH_DEID_EXPORT is refused first
        assertThatThrownBy(() -> s.submit(ctx("ten_c1", "p-1", "patient"), cohort("json"), "k-p")).satisfies(e -> assertThat(((ExportEngineException) e).kind()).isEqualTo(ExportEngineException.Kind.FORBIDDEN));
        assertThat(jobs("ten_c1")).isZero();
    }

    @Test
    void jobRunsDeidentifiedWithKAnonymityAndDownloadsOnlyThroughAShortLivedRequesterBoundReference() throws Exception {
        String t = "ten_c2";
        var s = svc(GOOD_SECRET);
        s.savePrivacyConfig(ctx(t, "admin-2", "admin"), 5, 3, null, null);
        var officer = ctx(t, "officer-2", "research_officer");
        var job = s.submit(officer, cohort("json"), "k-run");
        assertThat(job.status()).isEqualTo(Status.QUEUED);
        assertThat(s.submit(officer, cohort("json"), "k-run").id()).isEqualTo(job.id());   // idempotent replay
        assertThatThrownBy(() -> s.issueDownload(officer, job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_READY"));

        assertThat(s.runQueued(system(t), 5)).isEqualTo(1);
        var done = s.get(officer, job.id());
        assertThat(done.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(done.recordCount()).isEqualTo(10L);
        assertThat(done.removedByKAnonymity()).isEqualTo(2L);
        assertThat(done.filename()).doesNotContain("fac-a").doesNotContain("officer").startsWith("opes-clinical-medicine-research-2026-11-18-");
        assertThat(done.expiresAt()).isEqualTo(CLOCK.now.plus(Duration.ofHours(24)));

        // other tenants never see it (forced RLS)
        assertThatThrownBy(() -> s.get(ctx("ten_c3", "officer-2", "research_officer"), job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
        // another officer of the same tenant does not see it; an admin does but cannot download
        assertThatThrownBy(() -> s.get(ctx(t, "officer-x", "research_officer"), job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> s.issueDownload(ctx(t, "admin-2", "admin"), job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_REQUESTER"));

        // the shipped placeholder secret never signs
        assertThatThrownBy(() -> svc("OPES-SERVER-KMS-SECRET-2026").issueDownload(officer, job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("DOWNLOAD_SIGNING_UNCONFIGURED"));
        assertThatThrownBy(() -> svc("").issueDownload(officer, job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("DOWNLOAD_SIGNING_UNCONFIGURED"));

        var link = s.issueDownload(officer, job.id());
        assertThat(link.expiresAt()).isEqualTo(CLOCK.now.plus(Duration.ofMinutes(5)));
        assertThat(link.ref()).doesNotContain(t).doesNotContain(job.id()).doesNotContain("officer");
        var d = s.download(officer, job.id(), link.ref());
        JsonNode doc = JSON.readTree(d.payload());
        assertThat(doc.at("/records")).hasSize(10);
        assertThat(doc.at("/records/0/researchSubjectToken").asString()).startsWith("SUBJ-");
        assertThat(doc.at("/exportMetadata/privacy/kAnonymitySatisfied").asBoolean()).isTrue();
        for (String phi : new String[] {"Synthname", "Testperson", "Synthvillage", "Synthdistrict", "CLN-90", "INS-CMR", "699000", "pt-0", "Rare Synthperson"}) assertThat(d.payload()).doesNotContain(phi);
        // tampered, other-actor and other-job references are refused; an elapsed reference is gone
        assertThatThrownBy(() -> s.download(officer, job.id(), link.ref() + "0")).satisfies(e -> assertThat(code(e)).isEqualTo("REF_INVALID"));
        assertThatThrownBy(() -> s.download(officer, job.id(), null)).satisfies(e -> assertThat(code(e)).isEqualTo("INVALID"));
        assertThatThrownBy(() -> s.download(officer, "no-such-job", null)).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
        Instant before = CLOCK.now;
        CLOCK.now = before.plus(Duration.ofMinutes(6));
        assertThatThrownBy(() -> s.download(officer, job.id(), link.ref())).satisfies(e -> assertThat(code(e)).isEqualTo("REF_EXPIRED"));
        // after retention the worker drops the payload: expired, nothing downloadable
        CLOCK.now = before.plus(Duration.ofHours(25));
        s.runQueued(system(t), 5);
        assertThat(s.get(officer, job.id()).status()).isEqualTo(Status.EXPIRED);
        assertThat(owner.queryForObject("select payload is null from research_ctms.category_export_job where id = ?", Boolean.class, job.id())).isTrue();
        assertThatThrownBy(() -> s.issueDownload(officer, job.id())).satisfies(e -> assertThat(code(e)).isEqualTo("EXPIRED"));
        CLOCK.now = before;

        assertThat(AUDIT.stream().filter(a -> a.startsWith(t + "|EXPORT_DATA|")).count()).isGreaterThanOrEqualTo(4);   // queued, succeeded, link, download
        assertThat(String.join("\n", AUDIT)).doesNotContain("Synthname").doesNotContain("Synthvillage");
    }

    @Test
    void cancellationRowLimitAndCsvAndTheDatabaseGuard() {
        String t = "ten_c4";
        var s = svc(GOOD_SECRET);
        var admin = ctx(t, "admin-4", "admin");
        s.savePrivacyConfig(admin, 5, 3, null, null);
        var officer = ctx(t, "officer-4", "research_officer");
        var queued = s.submit(officer, cohort("csv"), "k-c1");
        var cancelled = s.cancel(officer, queued.id());
        assertThat(cancelled.status()).isEqualTo(Status.CANCELLED);
        assertThat(cancelled.cancelledBy()).isEqualTo("officer-4");
        assertThatThrownBy(() -> s.cancel(officer, queued.id())).satisfies(e -> assertThat(code(e)).isEqualTo("NOT_CANCELLABLE"));
        assertThat(s.runQueued(system(t), 5)).isZero();

        var csv = s.submit(officer, cohort("csv"), "k-c2");
        s.runQueued(system(t), 5);
        var ok = s.get(officer, csv.id());
        assertThat(ok.status()).isEqualTo(Status.SUCCEEDED);
        String payload = s.download(officer, csv.id(), s.issueDownload(officer, csv.id()).ref()).payload();
        assertThat(payload).startsWith("researchSubjectToken,ageBand,gender,region\r\n");
        assertThat(payload.split("\r\n")).hasSize(11);

        // a clinic row cap below the source size fails the job without storing anything
        var cfg = s.privacyConfig(officer).orElseThrow();
        s.savePrivacyConfig(admin, 5, 3, 5, cfg.version());
        var big = s.submit(officer, cohort("json"), "k-c3");
        s.runQueued(system(t), 5);
        var failed = s.get(officer, big.id());
        assertThat(failed.status()).isEqualTo(Status.FAILED);
        assertThat(failed.errorCode()).isEqualTo("ROW_LIMIT_EXCEEDED");
        assertThat(owner.queryForObject("select payload is null from research_ctms.category_export_job where id = ?", Boolean.class, big.id())).isTrue();

        // the database refuses illegal transitions and deletes even for the owner role
        assertThatThrownBy(() -> owner.update("update research_ctms.category_export_job set status = 'running' where id = ?", cancelled.id())).rootCause().hasMessageContaining("illegal export job transition");
        assertThatThrownBy(() -> owner.update("delete from research_ctms.category_export_job where id = ?", ok.id())).rootCause().hasMessageContaining("cannot be deleted");
        assertThatThrownBy(() -> owner.update("update research_ctms.category_export_job set irb_protocol = 'X' where id = ?", ok.id())).isInstanceOf(Exception.class);
    }

    /** 6 synthetic dispensations of 6 synthetic patients sharing one quasi-identifier class, plus 1 rare one (removed by k = 5). */
    static final class StubDispensations implements PharmacyExportRepository {
        @Override public java.util.Optional<Salt> studySalt(String tenantId, String protocolId) { return java.util.Optional.empty(); }
        @Override public List<Source> dispensations(String tenantId, Set<String> facilityIds, int maxRows) {
            List<Source> out = new ArrayList<>();
            for (int i = 0; i < 6; i++)
                out.add(new Source("disp-" + i, "fac-a", "Centre", "PTREF-SYN-00" + i, "1990-03-01", "female", "Synthbrand Amox", "amoxicillin", "J01CA04", "antibiotic", "Synthdose text", 21, "capsule", 7, "J18",
                        "Synthfree indication text", Instant.parse("2026-08-14T09:00:00Z")));
            out.add(new Source("disp-r", "fac-a", "Nord", "PTREF-SYN-RARE", "1931-01-01", "male", "Synthbrand Met", "metformin", "A10BA02", "antidiabetic", null, 60, "tablet", 30, "E11", null,
                    Instant.parse("2026-08-14T09:00:00Z")));
            return out.stream().filter(x -> facilityIds.contains(x.facilityId())).limit(maxRows).toList();
        }
        @Override public long countDispensations(String tenantId, Set<String> facilityIds) { return 7; }
        @Override public void insertJob(String tenantId, JobRow job, String payload) { throw new UnsupportedOperationException(); }
        @Override public java.util.Optional<JobRow> findJob(String tenantId, String id) { return java.util.Optional.empty(); }
        @Override public List<JobRow> jobs(String tenantId, String afterId, int limit) { return List.of(); }
    }

    @Test
    void fhirBundleExportCarriesPseudonymsOnlyAndRefusesUnmodelledResources() throws Exception {
        String t = "ten_c5";
        var s = svc(GOOD_SECRET, 50_000, new ResearchCategoryDatasets(SOURCE, Map.of(), new DispensationDataset(tx, new StubDispensations(), CLOCK)));
        s.savePrivacyConfig(ctx(t, "admin-5", "admin"), 5, 3, null, null);
        var officer = ctx(t, "officer-5", "research_officer");
        // no Java source for encounters / AI training / costs: 409, nothing stored
        for (String[] c : new String[][] {{"clinical_medicine_research", "clinical_encounters"}, {"ai_machine_learning_training", "all_combined"}, {"health_economics_supply_chain", "pharmacy_dispensations"},
                {"drug_betterment_pharmacology", "all_combined"}}) {
            var req = CategoryExportService.request(c[0], c[1], "fhir", "IRB-SYN-1", "x", Set.of("fac-a"));
            assertThatThrownBy(() -> s.submit(officer, req, "f-" + c[0] + c[1])).isInstanceOfSatisfying(ExportEngineException.class, e -> {
                assertThat(e.code()).isEqualTo("SOURCE_NOT_MODELLED");
                assertThat(e.kind()).isEqualTo(ExportEngineException.Kind.CONFLICT);
            });
        }
        assertThat(jobs(t)).isZero();
        // without the dispensation producer the dispensation bundle is not wired
        assertThatThrownBy(() -> svc(GOOD_SECRET).submit(officer, CategoryExportService.request("drug_betterment_pharmacology", "pharmacy_dispensations", "fhir", "IRB-SYN-1", "x", Set.of("fac-a")), "f-nw"))
                .satisfies(e -> assertThat(code(e)).isEqualTo("PRODUCER_NOT_WIRED"));

        // cohort -> Patient resources only
        var cohortJob = s.submit(officer, cohort("fhir"), "f-cohort");
        s.runQueued(system(t), 5);
        var cdone = s.get(officer, cohortJob.id());
        assertThat(cdone.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(cdone.mimeType()).startsWith("application/fhir+json");
        assertThat(cdone.filename()).endsWith(".fhir.json");
        var cd = s.download(officer, cohortJob.id(), s.issueDownload(officer, cohortJob.id()).ref());
        JsonNode cb = JSON.readTree(cd.payload());
        assertThat(cb.at("/resourceType").asString()).isEqualTo("Bundle");
        assertThat(cb.at("/type").asString()).isEqualTo("collection");
        assertThat(cb.at("/entry")).hasSize(10);
        for (JsonNode e : cb.at("/entry")) {
            JsonNode r = e.get("resource");
            assertThat(r.get("resourceType").asString()).isEqualTo("Patient");
            assertThat(r.get("id").asString()).startsWith("SUBJ-");
            assertThat(r.has("name") || r.has("address") || r.has("birthDate") || r.has("telecom") || r.has("identifier")).isFalse();
        }
        for (String phi : new String[] {"Synthname", "Testperson", "Synthvillage", "Synthdistrict", "CLN-90", "INS-CMR", "699000", "pt-0"}) assertThat(cd.payload()).doesNotContain(phi);

        // dispensations -> Patient + MedicationDispense, k-anonymised (the rare record is removed), no dates, no free text
        var dj = s.submit(officer, CategoryExportService.request("drug_betterment_pharmacology", "pharmacy_dispensations", "fhir", "IRB-SYN-1", "Synthetic FHIR test", Set.of("fac-a")), "f-disp");
        s.runQueued(system(t), 5);
        var ddone = s.get(officer, dj.id());
        assertThat(ddone.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(ddone.recordCount()).isEqualTo(6L);
        assertThat(ddone.removedByKAnonymity()).isEqualTo(1L);
        String payload = s.download(officer, dj.id(), s.issueDownload(officer, dj.id()).ref()).payload();
        JsonNode db = JSON.readTree(payload);
        long patients = 0, dispenses = 0;
        for (JsonNode e : db.at("/entry")) {
            String type = e.at("/resource/resourceType").asString();
            assertThat(type).isIn("Patient", "MedicationDispense");
            if (type.equals("Patient")) patients++; else {
                dispenses++;
                assertThat(e.at("/resource/subject/reference").asString()).startsWith("Patient/PT-SH-");
                assertThat(e.at("/resource/medicationCodeableConcept/coding/0/code").asString()).isEqualTo("J01CA04");
                assertThat(e.at("/resource/whenHandedOver").isMissingNode()).isTrue();
            }
        }
        assertThat(patients).isEqualTo(6);
        assertThat(dispenses).isEqualTo(6);
        for (String phi : new String[] {"PTREF-SYN", "1990-03-01", "Synthfree", "Synthdose", "disp-", "2026-08-14", "metformin"}) assertThat(payload).doesNotContain(phi);
        assertThat(AUDIT.stream().filter(a -> a.startsWith(t + "|EXPORT_DATA|")).count()).isGreaterThanOrEqualTo(6);
    }

    @Test
    void specAndControllerAgree() throws Exception {
        JsonNode spec = JSON.readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/research-ctms/export-jobs")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("tags").get(0).asString()).isEqualTo("export_jobs");
                assertThat(op.getValue().path("x-opes-product").asString()).isEqualTo("platform");   // interactive login only
            }
        }
        Set<String> implemented = new TreeSet<>();
        for (Method m : CategoryExportJobsController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) implemented.add("GET " + m.getAnnotation(GetMapping.class).value()[0]);
            if (m.getAnnotation(PostMapping.class) != null) implemented.add("POST " + m.getAnnotation(PostMapping.class).value()[0]);
            if (m.getAnnotation(PutMapping.class) != null) implemented.add("PUT " + m.getAnnotation(PutMapping.class).value()[0]);
        }
        assertThat(implemented).containsExactlyInAnyOrderElementsOf(declared).hasSize(8);
        for (String schema : new String[] {"CategoryExportJob", "CategoryExportJobRequest"}) {
            for (String forbidden : new String[] {"payload", "data", "salt", "studySalt", "mode"}) assertThat(spec.at("/components/schemas/" + schema + "/properties").has(forbidden)).as(schema + "." + forbidden).isFalse();
        }
    }
}
