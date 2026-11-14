package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.IdempotencyStore;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.InsurerEligibilityPort;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.patient_access.infrastructure.JdbcInsuranceRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_access.infrastructure.sync.PatientAccessSyncHandlers;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Result;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** Offline sync for patient_access: platform SyncService + real handlers on PostgreSQL as the NOBYPASSRLS role. */
class PatientAccessSyncTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static SyncService sync;
    private static PatientService patients;
    private static InsuranceService insurance;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientAccessSyncTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sy_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','A'),('ten_b','B'),('ten_c','C')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_a','api.patient_access',true),('ten_b','api.patient_access',true)");   // D251; ten_c OFF
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sy_login", "postgres"), "sy_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        IdempotencyStore idem = new JdbcIdempotencyStore(app);
        var events = new OutboxPatientEvents(app);
        var patientRepo = new JdbcPatientRepository(app);
        patients = new PatientService(tx, patientRepo, events, ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC(), idem);
        insurance = new InsuranceService(tx, new JdbcInsuranceRepository(app), patientRepo, InsurerEligibilityPort.unconfigured(), events, Clock.systemUTC(), idem);
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100, PatientAccessSyncHandlers.of(patients, insurance, JsonMapper.builder().build(), new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(new com.opeshealth.platform.infrastructure.persistence.CallerTransaction(), app)));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "dev-" + role, Set.of(role), false);
    }

    private static Change ch(String op, String entity, String id, String fac, long base, String action, String payload) {
        return new Change(op, entity, id, fac, base, action, payload);
    }

    private static String patientJson(String name, String extra) {
        return "{\"fullName\":\"" + name + "\",\"age\":40,\"gender\":\"male\",\"phone\":\"+237600000010\",\"village\":\"Vsync\"" + extra + "}";
    }

    private static Result one(TenantContext c, Change ch) { return sync.push(c, List.of(ch)).get(0); }

    private static int count(TenantContext c, String sql, Object... args) {
        return tx.execute(c, () -> app.queryForObject(sql, Integer.class, args));
    }

    @Test
    void offlineCreatedPatientIsAppliedWithServerAssignedClinicNumberAndLaterUpdated() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Result created = one(c, ch("op-c1", "patient", "dev-p-1", "fac_s1", 0, "UPSERT", patientJson("Offline One", ",\"clinicNumber\":\"HACK-1\"")));
        assertThat(created.status()).isEqualTo(Status.APPLIED);
        assertThat(created.version()).isEqualTo(1);
        var p = patients.get(c, "dev-p-1");
        assertThat(p.clinicNumber()).startsWith("MC-").isNotEqualTo("HACK-1");   // server-owned
        assertThat(p.facilityId()).isEqualTo("fac_s1");
        Result upd = one(c, ch("op-c2", "patient", "dev-p-1", "fac_s1", 1, "UPSERT", patientJson("Offline One Renamed", "")));
        assertThat(upd.status()).isEqualTo(Status.APPLIED);
        assertThat(upd.version()).isEqualTo(2);
        var after = patients.get(c, "dev-p-1");
        assertThat(after.fullName()).isEqualTo("Offline One Renamed");
        assertThat(after.clinicNumber()).isEqualTo(p.clinicNumber());
        assertThat(after.registeredAt()).isEqualTo(p.registeredAt());
    }

    @Test
    void replayedOperationsAreIdempotentAndStaleVersionsConflictWithoutChangingTypedData() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Change create = ch("op-r1", "patient", "dev-p-2", "fac_s2", 0, "UPSERT", patientJson("Replay", ""));
        assertThat(one(c, create).status()).isEqualTo(Status.APPLIED);
        int events = count(c, "select count(*) from platform.outbox_events where aggregate_id = ?", "dev-p-2");
        assertThat(one(c, create).status()).isEqualTo(Status.DUPLICATE);                  // same opId
        assertThat(count(c, "select count(*) from platform.outbox_events where aggregate_id = ?", "dev-p-2")).isEqualTo(events);
        assertThat(count(c, "select count(*) from patient_access.patient where id = ?", "dev-p-2")).isEqualTo(1);
        Result stale = one(c, ch("op-r2", "patient", "dev-p-2", "fac_s2", 0, "UPSERT", patientJson("Stale Writer", "")));
        assertThat(stale.status()).isEqualTo(Status.CONFLICT);
        assertThat(patients.get(c, "dev-p-2").fullName()).isEqualTo("Replay");
    }

    @Test
    void offlineDeleteArchivesInsteadOfDeleting() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        one(c, ch("op-d1", "patient", "dev-p-3", "fac_s3", 0, "UPSERT", patientJson("To Delete", "")));
        Result del = one(c, ch("op-d2", "patient", "dev-p-3", "fac_s3", 1, "DELETE", "{}"));
        assertThat(del.status()).isEqualTo(Status.APPLIED);
        assertThat(count(c, "select count(*) from patient_access.patient where id = ? and archived_at is not null and archive_reason like 'deleted on an offline device%'", "dev-p-3")).isEqualTo(1);
        assertThat(count(c, "select count(*) from platform.sync_records where record_id = ? and deleted", "dev-p-3")).isEqualTo(1);   // tombstone for other devices
        assertThat(one(c, ch("op-d3", "patient", "dev-p-3", "fac_s3", 2, "UPSERT", patientJson("Resurrect", ""))).status()).isEqualTo(Status.REJECTED);   // archived
    }

    @Test
    void invalidPayloadsAreRejectedAndWriteNothing() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        for (String bad : new String[] {patientJson("X", "").replace("male", "robot"), patientJson("X", "").replace("\"age\":40", "\"age\":999"), "{\"fullName\":\"No Age\"}", "not json"}) {
            Result r = one(c, ch("op-bad-" + bad.hashCode(), "patient", "dev-p-bad", "fac_s4", 0, "UPSERT", bad));
            assertThat(r.status()).as(bad).isEqualTo(Status.REJECTED);
        }
        assertThat(one(c, ch("op-bad-id", "patient", "bad id!", "fac_s4", 0, "UPSERT", patientJson("X", ""))).status()).isEqualTo(Status.REJECTED);
        assertThat(count(c, "select count(*) from patient_access.patient where id = ?", "dev-p-bad")).isZero();
        assertThat(count(c, "select count(*) from platform.sync_records where record_id = ?", "dev-p-bad")).isZero();
        // the same record can still be created afterwards (rejections do not consume a version)
        assertThat(one(c, ch("op-good", "patient", "dev-p-bad", "fac_s4", 0, "UPSERT", patientJson("Now Valid", ""))).status()).isEqualTo(Status.APPLIED);
    }

    @Test
    void facilityAndRoleAreEnforcedBySync() {
        assertThat(one(ctx("ten_a", "clinician", "fac_only"), ch("op-f1", "patient", "dev-p-5", "fac_other", 0, "UPSERT", patientJson("Wrong Site", ""))).status()).isEqualTo(Status.REJECTED);
        Result role = one(ctx("ten_a", "patient", "*"), ch("op-f2", "patient", "dev-p-6", "fac_s5", 0, "UPSERT", patientJson("Wrong Role", "")));
        assertThat(role.status()).isEqualTo(Status.REJECTED);
        assertThat(role.detail()).contains("role");
        assertThat(count(ctx("ten_a", "admin", "*"), "select count(*) from patient_access.patient where id in ('dev-p-5','dev-p-6')")).isZero();
    }

    @Test
    void tenantsAreIsolatedInSync() {
        TenantContext a = ctx("ten_a", "clinician", "*");
        TenantContext b = ctx("ten_b", "clinician", "*");
        one(a, ch("op-t1", "patient", "dev-shared", "fac_s6", 0, "UPSERT", patientJson("Tenant A Patient", "")));
        assertThat(one(b, ch("op-t2", "patient", "dev-shared", "fac_s6", 0, "UPSERT", patientJson("Tenant B Patient", ""))).status()).isEqualTo(Status.APPLIED);   // independent record
        assertThat(patients.get(a, "dev-shared").fullName()).isEqualTo("Tenant A Patient");
        assertThat(patients.get(b, "dev-shared").fullName()).isEqualTo("Tenant B Patient");
    }

    @Test
    void insuranceChangesAndOfflineVerificationInOneMixedBatch() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        String policy = "{\"patientId\":\"dev-p-7\",\"provider\":\"CNPS\",\"policyNumber\":\"OFF-1\",\"expiryDate\":\"2027-01-31\",\"coverageLevel\":\"VIP\",\"status\":\"pending_verification\"}";
        List<Result> r = sync.push(c, List.of(
                ch("op-i1", "patient", "dev-p-7", "fac_s7", 0, "UPSERT", patientJson("Insured Offline", "")),
                ch("op-i2", "insurance_policy", "dev-pol-1", "fac_s7", 0, "UPSERT", policy),
                ch("op-i3", "insurance_verification", "dev-ver-1", "fac_s7", 0, "UPSERT", "{\"policyId\":\"dev-pol-1\",\"offlineOverrideReason\":\"paper certificate 12\"}")));
        assertThat(r).extracting(Result::status).containsExactly(Status.APPLIED, Status.APPLIED, Status.APPLIED);
        var pol = insurance.get(c, "dev-pol-1");
        assertThat(pol.status().db()).isEqualTo("active");
        assertThat(pol.lastVerifiedAt()).isNotNull();
        var log = insurance.verifications(c, "dev-pol-1");
        assertThat(log).hasSize(1);
        assertThat(log.get(0).verifiedBy()).isEqualTo("dev-clinician");        // server-set actor
        assertThat(log.get(0).offlineOverride()).isTrue();
    }

    @Test
    void insuranceRulesHoldOverSync() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        one(c, ch("op-j0", "patient", "dev-p-8", "fac_s8", 0, "UPSERT", patientJson("Ins Rules", "")));
        String policy = "{\"patientId\":\"dev-p-8\",\"provider\":\"NSIA\",\"policyNumber\":\"R-1\",\"expiryDate\":\"2027-01-31\",\"coverageLevel\":\"Standard\",\"status\":\"active\"}";
        assertThat(one(c, ch("op-j1", "insurance_policy", "dev-pol-8", "fac_s8", 0, "UPSERT", policy)).status()).isEqualTo(Status.APPLIED);
        assertThat(one(c, ch("op-j2", "insurance_policy", "dev-pol-8b", "fac_s8", 0, "UPSERT", policy)).status()).as("same provider+number twice").isEqualTo(Status.REJECTED);
        assertThat(one(c, ch("op-j3", "insurance_policy", "dev-pol-8", "fac_s8", 1, "UPSERT", policy.replace("Standard", "VIP"))).status()).as("immutable").isEqualTo(Status.REJECTED);
        assertThat(one(c, ch("op-j4", "insurance_policy", "dev-pol-8", "fac_s8", 1, "DELETE", "{}")).status()).isEqualTo(Status.REJECTED);
        assertThat(one(c, ch("op-j5", "insurance_verification", "dev-ver-8", "fac_s8", 0, "UPSERT", "{\"policyId\":\"dev-pol-8\"}")).status()).as("reason required").isEqualTo(Status.REJECTED);
        assertThat(one(c, ch("op-j6", "insurance_verification", "dev-ver-8", "fac_s8", 0, "UPSERT", "{\"policyId\":\"nope\",\"offlineOverrideReason\":\"r\"}")).status()).isEqualTo(Status.REJECTED);
        assertThat(one(c, ch("op-j7", "insurance_verification", "dev-ver-8", "fac_s8", 0, "DELETE", "{}")).status()).isEqualTo(Status.REJECTED);
    }

    // D251: with api.patient_access OFF every patient/insurance sync change is rejected and nothing is written (intentional behaviour change)
    @Test
    void flagOffRejectsPatientPolicyAndVerification() {
        TenantContext c = ctx("ten_c", "clinician", "*");
        for (String e : List.of("patient", "insurance_policy", "insurance_verification")) {
            Result r = one(c, ch("op-off-" + e, e, "dev-off-" + e, "fac_s5", 0, "UPSERT", "{}"));
            assertThat(r.status()).isEqualTo(Status.REJECTED);
            assertThat(r.detail()).contains("not enabled");
        }
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.sync_records", Integer.class))).isZero();
    }
}
