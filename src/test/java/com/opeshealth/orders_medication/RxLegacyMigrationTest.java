package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.RxLegacyMigrationService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.infrastructure.JdbcLegacyPrescriptionReader;
import com.opeshealth.orders_medication.infrastructure.JdbcRxRepository;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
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

/**
 * The two old generic prescription tables are mapped into the new order records ONLY through this tested importer: provenance kept (origin, legacy id, migrated at), a record that cannot be mapped
 * is rejected with the reason and never guessed, imported records are closed history (never dispensable, no stock or invoice effect), a re-run adds nothing, a dry run writes nothing, tenants are isolated.
 */
class RxLegacyMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static RxLegacyMigrationService migration;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RxLegacyMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rxm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 4) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rxm_login", "postgres"), "rxm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        migration = new RxLegacyMigrationService(tx, new JdbcRxRepository(app), new JdbcLegacyPrescriptionReader(app), new JdbcMigrationRuns(app), JsonMapper.builder().build(), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    private static void legacy(String tenant, String table, String id, String facility, String json) {
        tx.execute(ctx(tenant, "admin"), () -> app.update("insert into orders_medication." + table + " (tenant_id, id, facility_id, data) values (?,?,?,?::jsonb)", tenant, id, facility, json));
    }

    private static int count(String tenant, String sql, Object... a) { return tx.execute(ctx(tenant, "admin"), () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void legacyRecordsAreMappedWithProvenanceRejectedWhenUnmappableAndNeverReopened() {
        String t = "ten_m1";
        legacy(t, "prescriptions", "rx-1", "fac_m", "{\"patientId\":\"p1\",\"encounterId\":\"e1\",\"items\":[{\"medicationId\":\"lot-1\",\"medicationName\":\"ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24}]}");
        legacy(t, "prescriptions", "rx-2", "fac_m", "{\"patientId\":\"p2\",\"items\":[{\"medicationId\":\"lot-1\",\"medicationName\":\"ACT\",\"quantity\":5}]}");                       // no consultation: not guessed
        legacy(t, "prescriptions", "rx-3", "fac_m", "{\"patientId\":\"p3\",\"encounterId\":\"e3\",\"items\":[]}");                                                                       // no lines
        legacy(t, "prescriptions", "rx-4", "fac_m", "{\"patientId\":\"p4\",\"encounterId\":\"e4\",\"items\":[{\"medicationId\":\"lot-1\",\"medicationName\":\"ACT\",\"quantity\":2.5}]}"); // fractional quantity
        legacy(t, "medication_orders", "mo-1", "fac_m", "{\"patientId\":\"p5\",\"encounterId\":\"e5\",\"lines\":[{\"drugId\":\"lot-9\",\"name\":\"Paracetamol\",\"quantity\":10},{\"drugId\":\"lot-8\",\"name\":\"ORS\",\"quantity\":3}]}");
        assertThatThrownBy(() -> migration.run(ctx(t, "clinician"), false)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(StockException.Kind.FORBIDDEN));

        var dry = migration.run(ctx(t, "admin"), true);
        assertThat(dry.dryRun()).isTrue();
        assertThat(count(t, "select count(*) from orders_medication.rx_order where tenant_id = ?", t)).as("a dry run writes nothing").isZero();
        assertThat(dry.entities()).extracting(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.rejected()).containsExactly("prescriptions:4/1/3", "medication_orders:1/1/0");

        var report = migration.run(ctx(t, "admin"), false);
        assertThat(report.reconciled()).isTrue();
        assertThat(report.entities().get(0).rejections()).extracting(r -> r.id() + ": " + r.reason()).anySatisfy(x -> assertThat(x).contains("rx-2").contains("encounterId is missing"))
                .anySatisfy(x -> assertThat(x).contains("rx-3").contains("no prescription lines")).anySatisfy(x -> assertThat(x).contains("rx-4").contains("whole quantity"));
        assertThat(count(t, "select count(*) from orders_medication.rx_order where tenant_id = ?", t)).isEqualTo(2);
        // provenance and closed state
        assertThat(count(t, "select count(*) from orders_medication.rx_order where tenant_id = ? and origin = 'legacy_prescriptions' and legacy_ref = 'rx-1' and encounter_id = 'e1' and patient_id = 'p1' and state = 'dispensed' "
                + "and verified_by is null and prescriber_licence_number is null and migrated_at is not null and created_by = 'legacy-import'", t)).isEqualTo(1);
        assertThat(count(t, "select count(*) from orders_medication.rx_order where tenant_id = ? and origin = 'legacy_medication_orders' and legacy_ref = 'mo-1'", t)).isEqualTo(1);
        assertThat(count(t, "select count(*) from orders_medication.rx_order_line where tenant_id = ?", t)).isEqualTo(3);
        assertThat(count(t, "select count(*) from orders_medication.rx_order_line where tenant_id = ? and medication_name = 'ACT' and quantity_ordered = 24 and quantity_dispensed = 24 and duration_days = 3", t)).isEqualTo(1);
        // importing moved no stock and created no dispensing or invoice record
        assertThat(count(t, "select count(*) from orders_medication.rx_dispensing where tenant_id = ?", t)).isZero();
        assertThat(count(t, "select count(*) from orders_medication.stock_movement where tenant_id = ?", t)).isZero();
        // a re-run adds nothing: both are skipped
        var again = migration.run(ctx(t, "admin"), false);
        assertThat(again.entities()).extracting(e -> e.entity() + ":" + e.imported() + "/" + e.skippedExisting()).containsExactly("prescriptions:0/1", "medication_orders:0/1");
        assertThat(count(t, "select count(*) from orders_medication.rx_order where tenant_id = ?", t)).isEqualTo(2);
        // the database refuses an imported record that is not a closed history record
        assertThatThrownBy(() -> tx.execute(ctx(t, "admin"), () -> app.update("update orders_medication.rx_order set state = 'ordered' where tenant_id = ? and origin <> 'native'", t))).isInstanceOf(Exception.class);
        // every run is recorded
        assertThat(count(t, "select count(*) from platform.migration_run where tenant_id = ? and module = 'orders_medication.prescription_orders'", t)).isEqualTo(3);
    }

    @Test
    void tenantsAreIsolated() {
        legacy("ten_m2", "prescriptions", "rx-a", "fac_m", "{\"patientId\":\"p1\",\"encounterId\":\"e1\",\"items\":[{\"medicationId\":\"l\",\"medicationName\":\"N\",\"quantity\":1}]}");
        legacy("ten_m3", "prescriptions", "rx-b", "fac_m", "{\"patientId\":\"p1\",\"encounterId\":\"e1\",\"items\":[{\"medicationId\":\"l\",\"medicationName\":\"N\",\"quantity\":1}]}");
        migration.run(ctx("ten_m2", "admin"), false);
        assertThat(count("ten_m2", "select count(*) from orders_medication.rx_order")).isEqualTo(1);
        assertThat(count("ten_m3", "select count(*) from orders_medication.rx_order")).as("tenant 3 was not migrated and sees nothing of tenant 2").isZero();
        migration.run(ctx("ten_m3", "admin"), false);
        assertThat(count("ten_m3", "select count(*) from orders_medication.rx_order where legacy_ref = 'rx-b'")).isEqualTo(1);
        assertThat(count("ten_m3", "select count(*) from orders_medication.rx_order where legacy_ref = 'rx-a'")).isZero();
    }
}
