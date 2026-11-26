package com.opeshealth.sandbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.master_catalogue.infrastructure.JdbcMasterCatalogueRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCatalogueRepository;
import com.opeshealth.sandbox.application.MasterCatalogueSeeder;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** The master catalogue fill + tenant auto-link on real PostgreSQL as the NOBYPASSRLS app role, against the catalogue the clinical seeder creates. Synthetic data only. */
class MasterCatalogueSeederTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static MasterCatalogueSeeder seeder;
    private static Instant now = Instant.parse("2030-01-01T08:00:00Z");
    private static final Clock CLOCK = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    };

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MasterCatalogueSeederTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mcs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('test-clinic-01', 'Test clinic')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mcs_login", "postgres"), "mcs_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var svc = new MasterCatalogueService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app), new JdbcMasterCatalogueRepository(app), new JdbcCatalogueRepository(app), CLOCK);
        seeder = new MasterCatalogueSeeder(svc);
        // the catalogue the clinical seeder left in the test clinic (same kinds and names), plus a bed which has no master type
        int n = 0;
        for (String[] it : MasterCatalogueSeeder.seededTenantItems()) {
            n++;
            owner.update("insert into revenue_cycle.catalogue_item (tenant_id, id, kind, code, name, created_by_actor, created_at, updated_at) values ('test-clinic-01', ?, ?, ?, ?, 'seed', now(), now())",
                    "ci-" + n, it[0], "C" + n, it[1]);
        }
        owner.update("insert into revenue_cycle.catalogue_item (tenant_id, id, kind, code, name, created_by_actor, created_at, updated_at) values ('test-clinic-01', 'ci-bed', 'bed', 'BED-GENERAL', 'Bed day - general ward', 'seed', now(), now())");
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static int count(String sql) { return owner.queryForObject(sql, Integer.class); }

    @Test
    void seedsOnceAndLinksTheSeededClinicItemsWithoutDuplicates() {
        var rows = MasterCatalogueSeeder.rows();
        Set<String> keys = new HashSet<>();
        rows.forEach(r -> keys.add(r.type().db() + "#" + MasterCatalogue.key(r.type(), r.fields())));
        int items = MasterCatalogueSeeder.seededTenantItems().size();

        // dry run: nothing written, counts reported
        var dry = seeder.run("test-clinic-01", List.of("test-clinic-01"), true);
        System.out.println("master catalogue seed " + MasterCatalogueSeeder.describe(dry));
        assertThat(dry.seed().created()).isEqualTo(keys.size());
        assertThat(dry.seed().rejected()).isZero();
        assertThat(dry.plan().linked()).isGreaterThanOrEqualTo((int) Math.ceil(items * 0.95));
        assertThat(count("select count(*) from platform.mc_item")).isZero();
        assertThat(count("select count(*) from revenue_cycle.catalogue_item where master_status <> 'unmatched'")).isZero();

        // apply
        now = now.plusSeconds(60);
        var applied = seeder.run("test-clinic-01", List.of("test-clinic-01"), false);
        System.out.println("master catalogue seed " + MasterCatalogueSeeder.describe(applied));
        assertThat(applied.seed().created()).isEqualTo(keys.size());
        assertThat(count("select count(*) from platform.mc_item")).isEqualTo(keys.size());
        int linked = count("select count(*) from revenue_cycle.catalogue_item where master_status = 'linked'");
        assertThat(linked).isGreaterThanOrEqualTo((int) Math.ceil(items * 0.95));
        assertThat(applied.links().get("test-clinic-01").linked()).isEqualTo(linked);
        assertThat(count("select count(distinct master_item_id) from revenue_cycle.catalogue_item where master_item_id is not null")).isEqualTo(linked);
        assertThat(count("select count(*) from revenue_cycle.catalogue_item where id = 'ci-bed' and master_status = 'unmatched' and master_item_id is null")).isEqualTo(1);

        // re-run: no new master item, no new link, no duplicate
        now = now.plusSeconds(60);
        var again = seeder.run("test-clinic-01", List.of("test-clinic-01"), false);
        assertThat(again.seed().created()).isZero();
        assertThat(again.seed().synonymsAdded()).isZero();
        assertThat(again.links().get("test-clinic-01").linked()).isZero();
        assertThat(count("select count(*) from platform.mc_item")).isEqualTo(keys.size());
        assertThat(count("select count(*) from revenue_cycle.catalogue_item where master_status = 'linked'")).isEqualTo(linked);
        assertThat(count("select count(*) from revenue_cycle.catalogue_item")).isEqualTo(items + 1);
        assertThat(count("select count(*) from (select item_type, name_key from platform.mc_item group by 1, 2 having count(*) > 1) d")).isZero();
    }
}
