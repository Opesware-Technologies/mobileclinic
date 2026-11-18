package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.api.MySubscriptionController;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;

/** D1580: the function returns only the bound tenant's row; role is checked before the flag; flag OFF => 404; no subscription => UNCONFIGURED. */
class MySubscriptionTest {
    static EmbeddedPostgres pg;
    static JdbcTemplate owner;

    static JdbcTemplate app;
    static RlsTenantScopedTransactions tx;

    @BeforeAll
    static void up() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        java.util.List<String> locations = new java.util.ArrayList<>();
        java.io.File root = new java.io.File(MySubscriptionTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE ROLE ms_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            st.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','A'),('ten_b','B'),('ten_c','C')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        owner.update("insert into platform.cp_subscriptions (tenant_id, plan_id, status, monthly_fee_xaf, billing_cycle, updated_at, updated_by) "
                + "select 'ten_a', plan_id, 'active', 12000, 'monthly', now(), 'x' from platform.cp_plans limit 1");
        owner.update("insert into platform.cp_subscriptions (tenant_id, plan_id, status, monthly_fee_xaf, billing_cycle, updated_at, updated_by) "
                + "select 'ten_b', plan_id, 'trial', 0, 'annual', now(), 'x' from platform.cp_plans limit 1");
        var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(pg.getJdbcUrl("ms_login", "postgres"), "ms_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds), app);
    }

    @AfterAll
    static void down() throws Exception { pg.close(); }

    private static MySubscriptionController.SubscriptionView call(boolean flag, TenantContext ctx) {
        TenantContextHolder.set(ctx);
        try {
            TenantFeatureFlags flags = new TenantFeatureFlags() {
                public boolean aiEnabled(TenantContext c) { return false; }
                public boolean isEnabled(TenantContext c, String f) { return flag; }
            };
            return tx.execute(ctx, () -> new MySubscriptionController(app, flags).get());
        } finally { TenantContextHolder.clear(); }
    }

    private static TenantContext ctx(String tenant, String role) {
        return new TenantContext(tenant, Set.of("*"), "u1", Set.of(role), true);
    }

    @Test
    void returnsOnlyTheCallersOwnRow() throws Exception {
        var v = call(true, ctx("ten_a", "admin"));
        assertThat(v.status()).isEqualTo("active");
        assertThat(v.monthlyFeeXaf()).isEqualTo(12000L);
        assertThat(call(true, ctx("ten_b", "admin")).status()).isEqualTo("trial");
    }

    @Test
    void noSubscriptionIsUnconfigured() throws Exception {
        var v = call(true, ctx("ten_c", "admin"));
        assertThat(v.planId()).isEqualTo(MySubscriptionController.UNCONFIGURED);
        assertThat(v.monthlyFeeXaf()).isNull();
    }

    @Test
    void roleBeforeFlagAndFlagOffIs404() throws Exception {
        assertThatThrownBy(() -> call(false, ctx("ten_a", "clinician"))).isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThatThrownBy(() -> call(false, ctx("ten_a", "admin"))).isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }
}
