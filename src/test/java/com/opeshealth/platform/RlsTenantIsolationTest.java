package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Proves tenant isolation on real PostgreSQL as the NON-owner, NOBYPASSRLS application role:
 * cross-tenant READ, INSERT, UPDATE and DELETE are all blocked, and no setting leaks across transactions.
 */
class RlsTenantIsolationTest {

    private static final String TENANT_A = "ten_test_a";
    private static final String TENANT_B = "ten_test_b";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private static EmbeddedPostgres pg;
    private static DataSource ownerDs;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        ownerDs = pg.getPostgresDatabase();
        Flyway.configure().dataSource(ownerDs)
                .locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai", "classpath:db/migration/research_ctms", "classpath:db/demo/platform")
                .load().migrate();
        try (Connection c = ownerDs.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE app_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('" + TENANT_A + "','A'),('" + TENANT_B + "','B')");
            s.execute("INSERT INTO platform.facilities (tenant_id, facility_id, display_name) VALUES ('" + TENANT_A + "','fa1','FA1'),('" + TENANT_B + "','fb1','FB1')");
        }
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    private static Connection appConnection() throws SQLException {
        Properties p = new Properties();
        p.setProperty("user", "app_login");
        p.setProperty("password", "x");
        return DriverManager.getConnection(pg.getJdbcUrl("app_login", "postgres"), p);
    }

    private static Connection asTenant(String tenant) throws SQLException {
        Connection c = appConnection();
        c.setAutoCommit(false);
        try (PreparedStatement ps = c.prepareStatement("select set_config('app.tenant_id', ?, true)")) {
            ps.setString(1, tenant);
            ps.execute();
        }
        return c;
    }

    private static int exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps.executeUpdate();
        }
    }

    private static int count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static void insertOutbox(Connection c, String tenant) throws SQLException {
        exec(c, "insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload) "
                + "values (?, ?, 'T', '1', 'E', '{}'::jsonb)", UUID.randomUUID(), tenant);
    }

    @Test
    @DisplayName("app role is not owner, not superuser, and has no BYPASSRLS")
    void appRoleIsUnprivileged() throws Exception {
        try (Connection c = appConnection()) {
            assertThat(count(c, "select count(*) from pg_roles where rolname = 'app_login' and (rolsuper or rolbypassrls)")).isZero();
            assertThat(count(c, "select count(*) from pg_tables where schemaname = 'platform' and tableowner = 'app_login'")).isZero();
        }
    }

    @Test
    @DisplayName("every table with tenant_id has RLS enabled + forced and a policy with USING and WITH CHECK")
    void everyTenantTableIsProtected() throws Exception {
        String sql = """
            select count(*) from information_schema.columns col
            join pg_class cls on cls.relname = col.table_name
            join pg_namespace ns on ns.oid = cls.relnamespace and ns.nspname = col.table_schema
            where col.column_name = 'tenant_id'
              and col.table_schema in ('platform','patient_access','outpatient_clinical','orders_medication','diagnostics',
                  'inpatient_acute','specialties','public_health','patient_engagement','revenue_cycle',
                  'hospital_operations','workforce','governance','research_ctms','analytics_ai')
              and not (cls.relrowsecurity and cls.relforcerowsecurity
                  and exists (select 1 from pg_policy p where p.polrelid = cls.oid
                       and p.polqual is not null and p.polwithcheck is not null))
            """;
        try (Connection c = ownerDs.getConnection()) {
            assertThat(count(c, sql)).as("tenant tables lacking forced RLS with USING+WITH CHECK").isZero();
            assertThat(count(c, "select count(*) from information_schema.columns where column_name='tenant_id' and table_schema='platform'"))
                    .isGreaterThanOrEqualTo(5);
        }
    }

    @Test
    @DisplayName("cross-tenant READ is blocked")
    void crossTenantReadBlocked() throws Exception {
        try (Connection c = asTenant(TENANT_A)) {
            assertThat(count(c, "select count(*) from platform.facilities where tenant_id = '" + TENANT_B + "'")).isZero();
            assertThat(count(c, "select count(*) from platform.facilities")).isEqualTo(1);
            assertThat(count(c, "select count(*) from platform.tenants")).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("cross-tenant INSERT is blocked by WITH CHECK")
    void crossTenantInsertBlocked() throws Exception {
        try (Connection c = asTenant(TENANT_A)) {
            insertOutbox(c, TENANT_A); // own tenant works
            assertThatThrownBy(() -> insertOutbox(c, TENANT_B))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
        }
    }

    @Test
    @DisplayName("cross-tenant UPDATE and DELETE are blocked (re-parenting a row into another tenant included)")
    void crossTenantUpdateAndDeleteBlocked() throws Exception {
        UUID bEvent = UUID.randomUUID();
        try (Connection b = asTenant(TENANT_B)) {
            exec(b, "insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload) "
                    + "values (?, ?, 'T', '1', 'E', '{}'::jsonb)", bEvent, TENANT_B);
            b.commit();
        }
        UUID aEvent = UUID.randomUUID();
        try (Connection a = asTenant(TENANT_A)) {
            exec(a, "insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload) "
                    + "values (?, ?, 'T', '1', 'E', '{}'::jsonb)", aEvent, TENANT_A);
            assertThat(exec(a, "update platform.outbox_events set attempts = 9 where event_id = ?", bEvent)).isZero();
            assertThat(exec(a, "delete from platform.outbox_events where event_id = ?", bEvent)).isZero();
            assertThatThrownBy(() -> exec(a, "update platform.outbox_events set tenant_id = ? where event_id = ?", TENANT_B, aEvent))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
        }
        try (Connection b = asTenant(TENANT_B)) {
            assertThat(count(b, "select count(*) from platform.outbox_events where event_id = '" + bEvent + "' and attempts = 0")).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("no tenant set => fail closed (no reads, no writes)")
    void noTenantFailsClosed() throws Exception {
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            assertThat(count(c, "select count(*) from platform.facilities")).isZero();
            assertThatThrownBy(() -> insertOutbox(c, TENANT_A))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
        }
    }

    @Test
    @DisplayName("audit log is append-only for the app role")
    void auditLogAppendOnly() throws Exception {
        try (Connection c = asTenant(TENANT_A)) {
            exec(c, "insert into platform.audit_log_entries (entry_id, tenant_id, actor_id, action) values (?, ?, 'u1', 'TEST')",
                    UUID.randomUUID(), TENANT_A);
            c.commit();
        }
        try (Connection c = asTenant(TENANT_A)) {
            assertThatThrownBy(() -> exec(c, "update platform.audit_log_entries set action = 'X'"))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
        }
        try (Connection c = asTenant(TENANT_A)) {
            assertThatThrownBy(() -> exec(c, "delete from platform.audit_log_entries"))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
        }
    }

    @Test
    @DisplayName("tenant binding is transaction-local: a reused pooled connection never leaks the previous tenant")
    void tenantDoesNotLeakAcrossTransactions() throws Exception {
        try (SingleConnectionDataSource single = new SingleConnectionDataSource(
                pg.getJdbcUrl("app_login", "postgres"), "app_login", "x", true)) {
            JdbcTemplate jdbc = new JdbcTemplate(single);
            RlsTenantScopedTransactions tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(single), jdbc);
            TenantContext a = new TenantContext(TENANT_A, Set.of("*"), "u1", Set.of("clinician"), true);

            Integer inTx = tx.execute(a, () -> jdbc.queryForObject("select count(*) from platform.facilities", Integer.class));
            assertThat(inTx).isEqualTo(1);

            // Same physical connection, no tenant bound: must see nothing.
            Integer outside = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(single))
                    .execute(s -> jdbc.queryForObject("select count(*) from platform.facilities", Integer.class));
            assertThat(outside).isZero();
        }
    }

    @Test
    @DisplayName("demo seed (demo location only) creates the neutral sandbox tenant with AI disabled")
    void demoSeedIsNeutral() throws Exception {
        try (Connection c = ownerDs.getConnection()) {
            assertThat(count(c, "select count(*) from platform.tenants where tenant_id='ten_opes_demo_sandbox' and is_demo and not ai_enabled")).isEqualTo(1);
            assertThat(count(c, "select count(*) from platform.facilities where tenant_id='ten_opes_demo_sandbox' and display_name not like 'Demo %'")).isZero();
        }
    }
}
