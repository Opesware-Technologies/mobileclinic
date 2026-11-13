package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class SyncServiceTest {

    private static EmbeddedPostgres pg;
    private static SyncService sync;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        DataSource owner = pg.getPostgresDatabase();
        Flyway.configure().dataSource(owner).locations("classpath:db/migration/platform").load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sync_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_s1','S1'),('ten_s2','S2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sync_login", "postgres"), "sync_login", "x");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        sync = new SyncService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), jdbc), jdbc,
                SyncService.DEFAULT_REVIEW_ENTITIES, 100);
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    private static TenantContext ctx(String tenant, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "u1", Set.of("clinician"), false);
    }

    private static Change ch(String op, String entity, String id, String fac, long base, String action) {
        return new Change(op, entity, id, fac, base, action, "{\"v\":" + base + "}");
    }

    @Test
    void appliesThenDetectsConflictThenIsIdempotent() {
        TenantContext c = ctx("ten_s1", "*");
        assertThat(sync.push(c, List.of(ch("op1", "patient", "p1", "f1", 0, "UPSERT"))).get(0).status()).isEqualTo(Status.APPLIED);
        var again = sync.push(c, List.of(ch("op1", "patient", "p1", "f1", 0, "UPSERT"))).get(0);
        assertThat(again.status()).isEqualTo(Status.DUPLICATE);
        var stale = sync.push(c, List.of(ch("op2", "patient", "p1", "f1", 0, "UPSERT"))).get(0);
        assertThat(stale.status()).isEqualTo(Status.CONFLICT);
        assertThat(stale.version()).isEqualTo(1L);
        var ok = sync.push(c, List.of(ch("op3", "patient", "p1", "f1", 1, "UPSERT"))).get(0);
        assertThat(ok.status()).isEqualTo(Status.APPLIED);
        assertThat(ok.version()).isEqualTo(2L);
    }

    @Test
    void medicationEntitiesNeverAutoMergeAndAreQueuedForReview() {
        TenantContext c = ctx("ten_s1", "*");
        sync.push(c, List.of(ch("m1", "medication_order", "mo1", "f1", 0, "UPSERT")));
        var r = sync.push(c, List.of(ch("m2", "medication_order", "mo1", "f1", 0, "UPSERT"))).get(0);
        assertThat(r.status()).isEqualTo(Status.REVIEW_QUEUED);
        var page = sync.pull(c, 0, 100);
        var rec = page.records().stream().filter(x -> x.recordId().equals("mo1")).findFirst().orElseThrow();
        assertThat(rec.version()).isEqualTo(1L);
        assertThat(rec.payloadJson()).contains("\"v\": 0");
    }

    @Test
    void facilityAbacRejectsOtherFacilities() {
        var r = sync.push(ctx("ten_s1", "f1"), List.of(ch("a1", "patient", "px", "f2", 0, "UPSERT"))).get(0);
        assertThat(r.status()).isEqualTo(Status.REJECTED);
    }

    @Test
    void tenantsAreIsolatedInPullAndPush() {
        sync.push(ctx("ten_s1", "*"), List.of(ch("t1", "patient", "shared-id", "f1", 0, "UPSERT")));
        var other = sync.push(ctx("ten_s2", "*"), List.of(ch("t1", "patient", "shared-id", "f1", 0, "UPSERT"))).get(0);
        assertThat(other.status()).isEqualTo(Status.APPLIED);
        assertThat(sync.pull(ctx("ten_s2", "*"), 0, 500).records()).extracting("recordId")
                .contains("shared-id").doesNotContain("p1", "mo1", "n1");
    }

    @Test
    void pullIsCursorPaginatedAndFacilityFiltered() {
        TenantContext all = ctx("ten_s2", "*");
        sync.push(all, List.of(ch("c1", "visit", "v1", "fa", 0, "UPSERT"), ch("c2", "visit", "v2", "fb", 0, "UPSERT")));
        var page1 = sync.pull(all, 0, 1);
        assertThat(page1.records()).hasSize(1);
        var rest = sync.pull(all, page1.nextCursor(), 100);
        assertThat(rest.records()).isNotEmpty();
        var onlyFa = sync.pull(ctx("ten_s2", "fa"), 0, 100).records();
        assertThat(onlyFa).extracting("facilityId").doesNotContain("fb");
    }

    @Test
    void deleteIsTombstone() {
        TenantContext c = ctx("ten_s1", "*");
        sync.push(c, List.of(ch("d1", "note", "n1", null, 0, "UPSERT")));
        assertThat(sync.push(c, List.of(ch("d2", "note", "n1", null, 1, "DELETE"))).get(0).status()).isEqualTo(Status.APPLIED);
        var rec = sync.pull(c, 0, 500).records().stream().filter(x -> x.recordId().equals("n1")).findFirst().orElseThrow();
        assertThat(rec.deleted()).isTrue();
    }
}
