package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.SyncReviewException;
import com.opeshealth.platform.application.SyncReviewService;
import com.opeshealth.platform.application.SyncReviewService.Decision;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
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

/**
 * Sync review queue endpoints' service (D260) on PostgreSQL as the NOBYPASSRLS app role: list/read/resolve, admin only, facility-scoped, tenant-isolated,
 * resolution once (idempotent repeat, conflicting decision refused), append-only history, reapply goes through the normal sync path, audited.
 * Uses the never-auto-merge entity medication_order (no handler) so a stale base version lands in the queue. Synthetic data only.
 */
class SyncReviewServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static SyncService sync;
    private static SyncReviewService review;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SyncReviewServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_r1','R1'),('ten_r2','R2'),('ten_r3','R3')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sr_login", "postgres"), "sr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100);
        review = new SyncReviewService(tx, app, sync);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String... fac) { return new TenantContext(t, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "dev-" + role, Set.of(role), false); }

    /** Applies v1 then pushes a stale change for the same record: returns the review id it was parked under. */
    private static String queue(String tenant, String fac, String record, String dose) {
        var c = ctx(tenant, "clinician");
        assertThat(sync.push(c, List.of(new Change("op-" + record + "-1", "medication_order", record, fac, 0, "UPSERT", "{\"dose\":\"10mg\"}"))).get(0).status()).isEqualTo(Status.APPLIED);
        var r = sync.push(c, List.of(new Change("op-" + record + "-2", "medication_order", record, fac, 0, "UPSERT", "{\"dose\":\"" + dose + "\"}"))).get(0);
        assertThat(r.status()).isEqualTo(Status.REVIEW_QUEUED);
        return r.detail();
    }

    private static String payloadOf(String tenant, String record) {
        return tx.execute(ctx(tenant, "admin"), () -> app.queryForObject("select payload->>'dose' from platform.sync_records where entity = 'medication_order' and record_id = ?", String.class, record));
    }

    @Test
    void listReadAndAcceptServerKeepTheServerVersionWithOneResolutionRecord() {
        var admin = ctx("ten_r1", "admin");
        String id = queue("ten_r1", "fac_1", "med-a", "20mg");
        var page = review.list(admin, "pending", null, null, 50);
        assertThat(page.items()).extracting(SyncReviewService.Item::reviewId).contains(id);
        var item = review.get(admin, id);
        assertThat(item.entity()).isEqualTo("medication_order");
        assertThat(item.clientVersion()).isZero();
        assertThat(item.serverVersion()).isEqualTo(1);
        assertThat(item.resolution()).isNull();

        var done = review.resolve(admin, id, Decision.ACCEPT_SERVER, "client was stale");
        assertThat(done.status()).isEqualTo("resolved");
        assertThat(done.resolution().resultStatus()).isEqualTo("kept_server");
        assertThat(done.resolution().resolvedBy()).isEqualTo("dev-admin");
        assertThat(payloadOf("ten_r1", "med-a")).isEqualTo("10mg");                                     // no silent data change
        // idempotent repeat; a different decision afterwards is a conflict
        assertThat(review.resolve(admin, id, Decision.ACCEPT_SERVER, null).resolution().resolvedAt()).isEqualTo(done.resolution().resolvedAt());
        assertThatThrownBy(() -> review.resolve(admin, id, Decision.REAPPLY_CLIENT, null)).isInstanceOf(SyncReviewException.class).hasMessageContaining("already resolved");
        Integer rows = tx.execute(admin, () -> app.queryForObject("select count(*) from platform.sync_review_resolution where review_id = ?::uuid and resolved_by = 'dev-admin' and note = 'client was stale'", Integer.class, id));
        assertThat(rows).isEqualTo(1);                                                                    // exactly one append-only resolution record
        assertThat(review.list(admin, "pending", null, null, 50).items()).extracting(SyncReviewService.Item::reviewId).doesNotContain(id);
        assertThat(review.list(admin, "resolved", "medication_order", null, 50).items()).extracting(SyncReviewService.Item::reviewId).contains(id);
    }

    @Test
    void reapplyRunsTheChangeThroughTheNormalSyncPathAndRejectWritesNothing() {
        var admin = ctx("ten_r1", "admin");
        String a = queue("ten_r1", "fac_1", "med-b", "25mg");
        var applied = review.resolve(admin, a, Decision.REAPPLY_CLIENT, null);
        assertThat(applied.resolution().resultStatus()).isEqualTo("applied");
        assertThat(applied.resolution().resultVersion()).isEqualTo(2);
        assertThat(payloadOf("ten_r1", "med-b")).isEqualTo("25mg");

        String b = queue("ten_r1", "fac_1", "med-c", "99mg");
        assertThat(review.resolve(admin, b, Decision.REJECT, "implausible").resolution().resultStatus()).isEqualTo("rejected");
        assertThat(payloadOf("ten_r1", "med-c")).isEqualTo("10mg");
    }

    @Test
    void adminOnlyFacilityScopedTenantIsolatedAndAppendOnly() {
        String id = queue("ten_r1", "fac_2", "med-d", "30mg");
        assertThatThrownBy(() -> review.list(ctx("ten_r1", "clinician"), null, null, null, 10)).isInstanceOf(SyncReviewException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> review.resolve(ctx("ten_r1", "clinician"), id, Decision.REJECT, null)).isInstanceOf(SyncReviewException.class);
        // an admin restricted to another facility neither lists nor reads it
        var other = ctx("ten_r1", "admin", "fac_9");
        assertThat(review.list(other, null, null, null, 50).items()).extracting(SyncReviewService.Item::reviewId).doesNotContain(id);
        assertThatThrownBy(() -> review.get(other, id)).isInstanceOf(SyncReviewException.class).hasMessageContaining("not found");
        // another tenant sees nothing and cannot resolve (RLS)
        var t2 = ctx("ten_r3", "admin");
        assertThat(review.list(t2, null, null, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> review.resolve(t2, id, Decision.REJECT, null)).isInstanceOf(SyncReviewException.class).hasMessageContaining("not found");
        assertThatThrownBy(() -> review.get(ctx("ten_r1", "admin"), "not-a-uuid")).isInstanceOf(SyncReviewException.class);
        // the resolution history is append-only for the app role
        review.resolve(ctx("ten_r1", "admin"), id, Decision.REJECT, null);
        assertThatThrownBy(() -> tx.execute(ctx("ten_r1", "admin"), () -> app.update("update platform.sync_review_resolution set decision = 'accept_server'"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(ctx("ten_r1", "admin"), () -> app.update("delete from platform.sync_review_resolution"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        Integer leaked = tx.execute(t2, () -> app.queryForObject("select count(*) from platform.sync_review_resolution", Integer.class));
        assertThat(leaked).isZero();
    }

    @Test
    void cursorPaginationWalksTheQueueInArrivalOrder() {
        var admin = ctx("ten_r2", "admin");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) ids.add(queue("ten_r2", "fac_1", "med-p" + i, i + "mg"));
        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            var p = review.list(admin, "pending", null, cursor, 2);
            p.items().forEach(it -> seen.add(it.reviewId()));
            cursor = p.nextCursor();
        } while (cursor != null);
        assertThat(seen).containsExactlyElementsOf(ids);
        assertThatThrownBy(() -> review.list(admin, "weird", null, null, 5)).isInstanceOf(SyncReviewException.class);
    }

    @Test
    void healthCountsOnlyVisibleItemsAndIsAdminOnly() {
        var admin = ctx("ten_r1", "admin");
        String id = queue("ten_r1", "fac_2", "med-h", "1mg");
        var before = review.health(admin);
        assertThat(before.pending()).isGreaterThanOrEqualTo(1);
        assertThat(review.health(ctx("ten_r1", "admin", "fac_9")).pending()).isLessThan(before.pending());
        assertThat(review.health(ctx("ten_r3", "admin")).pending()).isZero();
        assertThatThrownBy(() -> review.health(ctx("ten_r1", "clinician"))).isInstanceOf(SyncReviewException.class);
        var resolved = review.resolve(admin, id, Decision.REJECT, null);
        assertThat(SyncReviewService.etag(resolved)).isNotEqualTo(SyncReviewService.etag(review.get(admin, id)).replace("resolved", "pending"));
        assertThat(review.health(admin).rejectedLast24h()).isGreaterThanOrEqualTo(1);
    }
}
