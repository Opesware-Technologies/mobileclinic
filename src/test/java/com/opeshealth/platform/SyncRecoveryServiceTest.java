package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.SyncRecoveryService;
import com.opeshealth.platform.application.SyncReviewException;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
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

/** Sync recovery on PostgreSQL as the NOBYPASSRLS app role: rejected operations are recorded with the payload as received, tenant-isolated (read and write), admin only, retry once / discard with If-Match and Idempotency-Key, per-device listing, no DELETE grant. Synthetic data only. */
class SyncRecoveryServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static SyncService sync;
    private static SyncRecoveryService rec;
    private static JdbcTemplate owner;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SyncRecoveryServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_c1','C1'),('ten_c2','C2'),('ten_c3','C3')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rc_login", "postgres"), "rc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100);
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        var trail = new com.opeshealth.governance.application.AuditService(tx, new com.opeshealth.governance.infrastructure.JdbcAuditRepository(app), java.time.Clock.systemUTC());
        rec = new SyncRecoveryService(tx, app, sync, new JdbcIdempotencyKeys(app), new com.opeshealth.governance.infrastructure.audit.GovernanceAuditRecorder(trail));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String... fac) { return new TenantContext(t, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "dev-" + role, Set.of(role), false); }

    /** A clinician limited to fac_1 pushes for fac_2: rejected and recorded. */
    private static String reject(String tenant, String op, String record, String device) {
        var r = sync.push(ctx(tenant, "clinician", "fac_1"), List.of(new Change(op, "note", record, "fac_2", 0, "UPSERT", "{\"k\":\"" + record + "\"}")), device, true).get(0);
        assertThat(r.status()).isEqualTo(Status.REJECTED);
        return rec.list(ctx(tenant, "admin"), "pending", null, null, null, 200).items().stream().filter(o -> o.opId().equals(op)).findFirst().orElseThrow().rejectedId();
    }

    @Test
    void retryAndDiscardEachWriteExactlyOneGovernanceEntryAndAReplayWritesNone() {
        var admin = ctx("ten_c3", "admin");
        String q = "select count(*) from governance.audit_entry where tenant_id = 'ten_c3' and chain = 'tenant' and action = ?";
        String r = reject("ten_c3", "op-g1", "rec-g1", "dev-g");
        String d = reject("ten_c3", "op-g2", "rec-g2", "dev-g");
        var or = rec.get(admin, r);
        var od = rec.get(admin, d);
        rec.retry(admin, r, SyncRecoveryService.etag(or), "g-r", "Patient X private note");
        rec.discard(admin, d, SyncRecoveryService.etag(od), "g-d", null);
        assertThat(owner.queryForObject(q, Long.class, "RETRY_SYNC_OPERATION")).isEqualTo(1L);
        assertThat(owner.queryForObject(q, Long.class, "DISCARD_SYNC_OPERATION")).isEqualTo(1L);
        rec.retry(admin, r, SyncRecoveryService.etag(or), "g-r", "Patient X private note");    // idempotent replays
        rec.discard(admin, d, SyncRecoveryService.etag(od), "g-d", null);
        assertThat(owner.queryForObject(q, Long.class, "RETRY_SYNC_OPERATION")).isEqualTo(1L);
        assertThat(owner.queryForObject(q, Long.class, "DISCARD_SYNC_OPERATION")).isEqualTo(1L);
        var e = owner.queryForMap("select actor_id, entity_id, facility_id, details, status from governance.audit_entry where tenant_id = 'ten_c3' and action = 'RETRY_SYNC_OPERATION'");
        assertThat(e).containsEntry("actor_id", "dev-admin").containsEntry("entity_id", r).containsEntry("facility_id", "fac_2").containsEntry("status", "success");
        assertThat((String) e.get("details")).contains("retried, outcome APPLIED").doesNotContain("Patient X");
    }

    @Test
    void rejectedOperationIsRecordedAsReceivedAndRetryResubmitsOnceOnly() {
        var admin = ctx("ten_c1", "admin");
        String id = reject("ten_c1", "op-a", "rec-a", "dev-1");
        var o = rec.get(admin, id);
        assertThat(o.payloadJson()).contains("rec-a");
        assertThat(o.deviceId()).isEqualTo("dev-1");
        assertThat(o.facilityId()).isEqualTo("fac_2");
        assertThat(o.reason()).isEqualTo("facility not allowed");
        assertThat(o.status()).isEqualTo("pending");
        var done = rec.retry(admin, id, SyncRecoveryService.etag(o), "key-a", "checked");
        assertThat(done.status()).isEqualTo("retried");
        assertThat(done.retryStatus()).isEqualTo("APPLIED");
        assertThat(done.handledBy()).isEqualTo("dev-admin");
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.sync_records where record_id = 'rec-a'", Long.class))).isEqualTo(1L);
        // same key: stored outcome, nothing re-run; new key: 409 (already handled), still one record version
        assertThat(rec.retry(admin, id, SyncRecoveryService.etag(o), "key-a", null).status()).isEqualTo("retried");
        assertThatThrownBy(() -> rec.retry(admin, id, "\"x\"", "key-b", null)).isInstanceOf(SyncReviewException.class).extracting("kind").isEqualTo(SyncReviewException.Kind.CONFLICT);
        assertThatThrownBy(() -> rec.discard(admin, id, "\"x\"", "key-a", null)).isInstanceOf(SyncReviewException.class).extracting("kind").isEqualTo(SyncReviewException.Kind.CONFLICT);
        assertThat(tx.execute(admin, () -> app.queryForObject("select version from platform.sync_records where record_id = 'rec-a'", Long.class))).isEqualTo(1L);
    }

    @Test
    void discardWritesNothingAndPreconditionsAreEnforced() {
        var admin = ctx("ten_c1", "admin");
        String id = reject("ten_c1", "op-d", "rec-d", "dev-1");
        var o = rec.get(admin, id);
        assertThatThrownBy(() -> rec.discard(admin, id, null, "k1", null)).extracting("kind").isEqualTo(SyncReviewException.Kind.PRECONDITION_REQUIRED);
        assertThatThrownBy(() -> rec.discard(admin, id, SyncRecoveryService.etag(o), null, null)).extracting("kind").isEqualTo(SyncReviewException.Kind.INVALID);
        assertThatThrownBy(() -> rec.discard(admin, id, "\"stale\"", "k1", null)).extracting("kind").isEqualTo(SyncReviewException.Kind.PRECONDITION_FAILED);
        var d = rec.discard(admin, id, SyncRecoveryService.etag(o), "k-d", "not needed");
        assertThat(d.status()).isEqualTo("discarded");
        assertThat(d.retryStatus()).isNull();
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.sync_records where record_id = 'rec-d'", Long.class))).isEqualTo(0L);
        assertThat(rec.list(admin, "discarded", null, null, null, 50).items()).extracting(SyncRecoveryService.Op::rejectedId).contains(id);
    }

    @Test
    void refusedRetryIsStoredButNotQueuedAgain() {
        var admin = ctx("ten_c1", "admin");
        String id = reject("ten_c1", "op-r", "rec-r", "dev-2");
        // a facility-limited admin retries: the same path refuses it again
        var limited = ctx("ten_c1", "admin", "fac_1");
        assertThatThrownBy(() -> rec.get(limited, id)).extracting("kind").isEqualTo(SyncReviewException.Kind.NOT_FOUND);
        var done = rec.retry(admin, id, SyncRecoveryService.etag(rec.get(admin, id)), "k-r", null);
        assertThat(done.retryStatus()).isEqualTo("APPLIED");
        assertThat(rec.list(admin, "pending", null, "dev-2", null, 50).items()).isEmpty();
    }

    @Test
    void roleIsCheckedFirstAndPagesAreBounded() {
        var clin = ctx("ten_c1", "clinician");
        assertThatThrownBy(() -> rec.list(clin, "bogus", null, null, null, 10)).extracting("kind").isEqualTo(SyncReviewException.Kind.FORBIDDEN);
        assertThatThrownBy(() -> rec.retry(clin, "not-a-uuid", null, null, "x".repeat(900))).extracting("kind").isEqualTo(SyncReviewException.Kind.FORBIDDEN);
        assertThatThrownBy(() -> rec.devices(clin, null, 10)).extracting("kind").isEqualTo(SyncReviewException.Kind.FORBIDDEN);
        assertThatThrownBy(() -> rec.deviceOperations(clin, "dev-1", null, 10)).extracting("kind").isEqualTo(SyncReviewException.Kind.FORBIDDEN);
        var admin = ctx("ten_c1", "admin");
        for (int i = 0; i < 3; i++) reject("ten_c1", "op-p" + i, "rec-p" + i, "dev-3");
        var p1 = rec.list(admin, "pending", null, "dev-3", null, 2);
        assertThat(p1.items()).hasSize(2);
        assertThat(p1.nextCursor()).isNotNull();
        var p2 = rec.list(admin, "pending", null, "dev-3", p1.nextCursor(), 2);
        assertThat(p2.items()).hasSize(1);
        assertThat(p2.nextCursor()).isNull();
        assertThat(rec.list(admin, null, null, null, null, 100000).items().size()).isLessThanOrEqualTo(200);
    }

    @Test
    void devicesAndDeviceOperationsAreListedAndFacilityScoped() {
        var admin = ctx("ten_c1", "admin");
        sync.push(ctx("ten_c1", "clinician"), List.of(new Change("op-ok", "note", "rec-ok", "fac_1", 0, "UPSERT", "{}")), "dev-9", true);
        sync.push(ctx("ten_c1", "clinician", "fac_1"), List.of(new Change("op-bad", "note", "rec-bad", "fac_2", 0, "UPSERT", "{}")), "dev-9", true);
        var devs = rec.devices(admin, null, 200);
        var d9 = devs.items().stream().filter(d -> d.deviceId().equals("dev-9")).findFirst().orElseThrow();
        assertThat(d9.operations()).isEqualTo(2);
        assertThat(d9.pendingRejected()).isEqualTo(1);
        var ops = rec.deviceOperations(admin, "dev-9", null, 50).items();
        assertThat(ops).extracting(SyncRecoveryService.DeviceOp::opId).containsExactly("op-ok", "op-bad");
        assertThat(ops.get(1).rejectedId()).isNotNull();
        assertThat(ops.get(0).rejectedId()).isNull();
        var fac1 = ctx("ten_c1", "admin", "fac_1");
        assertThat(rec.deviceOperations(fac1, "dev-9", null, 50).items()).extracting(SyncRecoveryService.DeviceOp::opId).containsExactly("op-ok");
        assertThat(rec.list(fac1, null, null, "dev-9", null, 50).items()).isEmpty();
        var pg1 = rec.deviceOperations(admin, "dev-9", null, 1);
        assertThat(pg1.nextCursor()).isEqualTo("op-ok");
        assertThat(rec.deviceOperations(admin, "dev-9", pg1.nextCursor(), 1).items()).extracting(SyncRecoveryService.DeviceOp::opId).containsExactly("op-bad");
    }

    @Test
    void tenantIsolationOnReadAndWriteAndNoDeleteGrant() {
        reject("ten_c1", "op-t1", "rec-t1", "dev-t");
        reject("ten_c2", "op-t2", "rec-t2", "dev-t");
        var a2 = ctx("ten_c2", "admin");
        assertThat(rec.list(a2, null, null, null, null, 200).items()).extracting(SyncRecoveryService.Op::opId).containsExactly("op-t2");
        String foreign = rec.list(ctx("ten_c1", "admin"), null, null, "dev-t", null, 5).items().get(0).rejectedId();
        assertThatThrownBy(() -> rec.get(a2, foreign)).extracting("kind").isEqualTo(SyncReviewException.Kind.NOT_FOUND);
        assertThat(rec.devices(a2, null, 200).items()).hasSize(1);
        // write isolation: a tenant cannot insert or update rows of another tenant, and DELETE is not granted
        assertThatThrownBy(() -> tx.execute(a2, () -> app.update("insert into platform.sync_rejected_op (rejected_id, tenant_id, op_id, entity, record_id, base_version, action, payload, reason) values (gen_random_uuid(), 'ten_c1', 'x', 'e', 'r', 0, 'UPSERT', '{}', 'x')")))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(tx.execute(a2, () -> app.update("update platform.sync_rejected_op set reason = 'tampered' where op_id = 'op-t1'"))).isEqualTo(0);
        assertThatThrownBy(() -> tx.execute(a2, () -> app.update("delete from platform.sync_rejected_op"))).rootCause().hasMessageContaining("permission denied");
        assertThat(rec.get(ctx("ten_c1", "admin"), foreign).reason()).isEqualTo("facility not allowed");
    }

    @Test
    void onlineOnlyEntityIsRejectedButItsPayloadIsNeverKeptForRecovery() {
        var r = sync.push(ctx("ten_c1", "clinician"), List.of(new Change("op-hiv", "hiv_program_record", "rec-hiv", "fac_1", 0, "UPSERT", "{}")), "dev-h", true).get(0);
        assertThat(r.status()).isEqualTo(Status.REJECTED);
        assertThat(rec.list(ctx("ten_c1", "admin"), null, null, "dev-h", null, 200).items()).isEmpty();
    }

    @Test
    void pushWithoutDeviceIdKeepsThePreviousBehaviour() {
        var c = ctx("ten_c1", "clinician");
        var first = sync.push(c, List.of(new Change("op-nodev", "note", "rec-nodev", "fac_1", 0, "UPSERT", "{}"))).get(0);
        assertThat(first.status()).isNotEqualTo(Status.DUPLICATE);
        assertThat(sync.push(c, List.of(new Change("op-nodev", "note", "rec-nodev", "fac_1", 0, "UPSERT", "{}"))).get(0).status()).isEqualTo(Status.DUPLICATE);
    }
}
