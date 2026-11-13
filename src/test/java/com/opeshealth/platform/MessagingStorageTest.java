package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.*;

import com.opeshealth.platform.application.ObjectStoragePort;
import com.opeshealth.platform.application.OutboxRelay;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.storage.LocalFsObjectStorage;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MessagingStorageTest {

    private static EmbeddedPostgres pg;
    private static JdbcTemplate appJdbc;
    private static RlsTenantScopedTransactions tx;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        DataSource owner = pg.getPostgresDatabase();
        Flyway.configure().dataSource(owner).locations("classpath:db/migration/platform").load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE relay_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("relay_login", "postgres"), "relay_login", "x");
        appJdbc = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), appJdbc);
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    private static TenantContext ctx(String t) {
        return new TenantContext(t, Set.of("*"), "system", Set.of("admin"), false);
    }

    private void seed(String tenant, int n) {
        tx.execute(ctx(tenant), () -> {
            for (int i = 0; i < n; i++) {
                appJdbc.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload) "
                        + "values (?, ?, 'T', '1', 'E', '{}'::jsonb)", UUID.randomUUID(), tenant);
            }
            return null;
        });
    }

    private int unpublished(String tenant) {
        return tx.execute(ctx(tenant), () -> appJdbc.queryForObject(
                "select count(*) from platform.outbox_events where published_at is null", Integer.class));
    }

    @Test
    void relayPublishesOnlyOwnTenantAndMarksPublished() {
        seed("ten_m1", 3);
        seed("ten_m2", 2);
        List<String> seen = new ArrayList<>();
        OutboxRelay relay = new OutboxRelay(tx, appJdbc, (id, t, type, payload, attrs) -> seen.add(t), 10);
        assertThat(relay.relay(ctx("ten_m1"))).isEqualTo(3);
        assertThat(seen).containsOnly("ten_m1");
        assertThat(unpublished("ten_m1")).isZero();
        assertThat(unpublished("ten_m2")).isEqualTo(2);
    }

    @Test
    void failedPublishKeepsEventForRetry() {
        seed("ten_m2", 1);
        int before = unpublished("ten_m2");
        AtomicBoolean fail = new AtomicBoolean(true);
        OutboxRelay relay = new OutboxRelay(tx, appJdbc, (id, t, type, payload, attrs) -> {
            if (fail.get()) throw new IllegalStateException("down");
        }, 10);
        assertThat(relay.relay(ctx("ten_m2"))).isZero();
        assertThat(unpublished("ten_m2")).isEqualTo(before);
        fail.set(false);
        assertThat(relay.relay(ctx("ten_m2"))).isEqualTo(before);
    }

    @Test
    void storageIsTenantKeyedAndRejectsTraversal(@TempDir Path dir) {
        LocalFsObjectStorage s = new LocalFsObjectStorage(dir);
        s.put("ten_a", "exports/x.json", "a".getBytes(), "application/json");
        assertThat(s.get("ten_a", "exports/x.json")).isPresent();
        assertThat(s.get("ten_b", "exports/x.json")).isEmpty();
        for (String bad : new String[] {"../ten_a/exports/x.json", "/etc/passwd", "a//b", "a/../b", ""}) {
            assertThatThrownBy(() -> s.get("ten_b", bad)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> ObjectStoragePort.physicalKey("../x", "k")).isInstanceOf(IllegalArgumentException.class);
        s.delete("ten_a", "exports/x.json");
        assertThat(s.get("ten_a", "exports/x.json")).isEmpty();
    }
}
