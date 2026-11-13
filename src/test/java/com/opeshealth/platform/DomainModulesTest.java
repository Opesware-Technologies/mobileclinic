package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.api.DocumentResourceSupport;
import com.opeshealth.platform.application.DocumentStore;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.ModuleResources;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exercises EVERY resource of EVERY ModuleResources found on the classpath (plus a built-in test resource) against real
 * PostgreSQL as the NOBYPASSRLS app role: create/get/list/update, optimistic version conflict, cross-tenant isolation,
 * facility ABAC, idempotency, outbox event emission, pagination, and the per-tenant API flag (default OFF).
 */
class DomainModulesTest {

    private static EmbeddedPostgres pg;
    private static JdbcTemplate jdbc;
    private static DataSource owner;
    private static DocumentStore store;
    private static RlsTenantScopedTransactions tx;
    private static final List<DocumentStore.Resource> RESOURCES = new ArrayList<>();
    private static final DocumentStore.Resource TEST_RESOURCE =
            new DocumentStore.Resource("workforce", "workforce", "zz_test_docs", "test_doc");

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        owner = pg.getPostgresDatabase();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DomainModulesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) {
            locations.add("classpath:db/migration/" + d.getName());
        }
        assertThat(locations).contains("classpath:db/migration/platform");
        Flyway.configure().dataSource(owner).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_d1','D1'),('ten_d2','D2')");
            s.execute("CREATE TABLE workforce.zz_test_docs (tenant_id varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id), "
                    + "id varchar(120) NOT NULL, facility_id varchar(64), version bigint NOT NULL DEFAULT 1, "
                    + "data jsonb NOT NULL DEFAULT '{}'::jsonb, created_at timestamptz NOT NULL DEFAULT now(), "
                    + "updated_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY (tenant_id, id))");
            s.execute("SELECT platform.enable_tenant_rls('workforce.zz_test_docs')");
            s.execute("GRANT SELECT, INSERT, UPDATE ON workforce.zz_test_docs TO opes_app");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dm_login", "postgres"), "dm_login", "x");
        jdbc = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), jdbc);
        store = new DocumentStore(tx, jdbc);

        RESOURCES.add(TEST_RESOURCE);
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ModuleResources.class));
        for (BeanDefinition bd : scanner.findCandidateComponents("com.opeshealth")) {
            Class<?> c = Class.forName(bd.getBeanClassName());
            if (c.isInterface()) continue;
            RESOURCES.addAll(((ModuleResources) c.getDeclaredConstructor().newInstance()).resources());
        }
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    private static TenantContext ctx(String tenant, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "u1", Set.of("clinician"), false);
    }

    @Test
    void everyResourceBehavesCorrectlyAndIsTenantIsolated() {
        for (DocumentStore.Resource r : RESOURCES) {
            String label = r.schema() + "." + r.table();
            TenantContext a = ctx("ten_d1", "*");
            TenantContext b = ctx("ten_d2", "*");

            var created = store.create(a, r, null, "fa1", "{\"k\":1}", null);
            assertThat(created.version()).as(label).isEqualTo(1L);

            assertThatThrownBy(() -> store.get(b, r, created.id())).as(label)
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
            assertThat(store.list(b, r, null, 100).items()).as(label).extracting("id").doesNotContain(created.id());

            assertThatThrownBy(() -> store.update(a, r, created.id(), 99, "{\"k\":2}")).as(label)
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.VERSION_CONFLICT));
            assertThat(store.update(a, r, created.id(), 1, "{\"k\":2}").version()).as(label).isEqualTo(2L);

            TenantContext other = ctx("ten_d1", "fx");
            assertThatThrownBy(() -> store.get(other, r, created.id())).as(label)
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
            assertThatThrownBy(() -> store.create(other, r, null, "fa1", "{}", null)).as(label)
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
            assertThat(store.list(other, r, null, 100).items()).as(label).extracting("id").doesNotContain(created.id());

            String key = "idem-" + UUID.randomUUID();
            var first = store.create(a, r, "fixed-" + UUID.randomUUID(), "fa1", "{\"x\":1}", key);
            // replay with the SAME request returns the same document
            assertThat(store.create(a, r, first.id(), "fa1", "{\"x\":1}", key).id()).as(label).isEqualTo(first.id());
            assertThatThrownBy(() -> store.create(a, r, first.id(), "fa1", "{\"x\":2}", key)).as(label)
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));

            Integer events = tx.execute(a, () -> jdbc.queryForObject(
                    "select count(*) from platform.outbox_events where aggregate_id = ? and event_type = ?", Integer.class,
                    created.id(), r.module() + "." + r.aggregate() + ".created"));
            assertThat(events).as(label + " outbox created event").isEqualTo(1);

            var page1 = store.list(a, r, null, 1);
            assertThat(page1.items()).as(label).hasSize(1);
            assertThat(page1.nextCursor()).as(label).isNotNull();
            assertThat(store.list(a, r, page1.nextCursor(), 100).items()).as(label).isNotEmpty();
        }
    }

    @Test
    void tenantApiFlagDefaultsOffAndGatesTheController() throws Exception {
        JdbcTenantFeatureFlags flags = new JdbcTenantFeatureFlags(tx, jdbc);
        class Probe extends DocumentResourceSupport {
            Probe() {
                super(store, flags, JsonMapper.builder().build(), TEST_RESOURCE, false);
            }

            DocView create() {
                return doCreate(new DocInput(null, "fa1", java.util.Map.of("a", 1)), null);
            }
        }
        TenantContext c = ctx("ten_d1", "*");
        TenantContextHolder.set(c);
        try {
            assertThatThrownBy(() -> new Probe().create()).isInstanceOfSatisfying(DocumentStoreException.class,
                    e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
            try (Connection con = owner.getConnection(); Statement s = con.createStatement()) {
                s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_d1','api.workforce',true)");
            }
            assertThat(new Probe().create().version()).isEqualTo(1L);
            TenantContextHolder.set(ctx("ten_d2", "*"));
            assertThatThrownBy(() -> new Probe().create()).isInstanceOf(DocumentStoreException.class);
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void identifiersAreValidated() {
        assertThatThrownBy(() -> new DocumentStore.Resource("m", "workforce", "x; drop table y", "a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.create(ctx("ten_d1", "*"), TEST_RESOURCE, "bad id!", null, "{}", null))
                .isInstanceOf(DocumentStoreException.class);
    }
}
