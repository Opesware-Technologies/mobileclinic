package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.application.PharmacyIngestService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.infrastructure.JdbcResearchRepository;
import com.opeshealth.research_ctms.infrastructure.OutboxResearchEvents;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Module 81 ingest on real PostgreSQL as the NOBYPASSRLS app role: effective-facility authorisation (also by omission), the accepted dispensation persisted with its dedupe key, original outcome on replay. Synthetic bundles only. */
class PharmacyIngestPgTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static PharmacyIngestService svc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PharmacyIngestPgTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pi_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_p' || g, 'P' || g FROM generate_series(1, 4) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pi_login", "postgres"), "pi_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new PharmacyIngestService(tx, new JdbcResearchRepository(app), new OutboxResearchEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC(), "", null);
    }

    @AfterAll
    static void stop() throws Exception { if (pg != null) pg.close(); }

    private static TenantContext ctx(String tenant, Set<String> facilities) { return new TenantContext(tenant, facilities, "actor-1", Set.of("research_officer"), true); }

    private static JsonNode bundle(String... dispenseIds) throws Exception {
        StringBuilder e = new StringBuilder("{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"pt-synth-1\",\"gender\":\"female\"}}");
        for (String id : dispenseIds)
            e.append(",{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"").append(id).append("\",\"subject\":{\"reference\":\"Patient/pt-synth-1\"},\"medicationCodeableConcept\":{\"text\":\"Synthetic Drug\",\"coding\":[{\"code\":\"P01BF01\",\"display\":\"synthetic\"}]},\"quantity\":{\"value\":12,\"unit\":\"tablets\"},\"daysSupply\":{\"value\":3}}}");
        return JSON.readTree("{\"resourceType\":\"Bundle\",\"entry\":[" + e + "]}");
    }

    private static int rows(String tenant) { return owner.queryForObject("select count(*) from research_ctms.pharmacy_dispensation where tenant_id = ?", Integer.class, tenant); }

    @Test
    void facilityScopedActorCannotWriteOutsideTheirSetEvenByOmission() throws Exception {
        var scoped = ctx("ten_p1", Set.of("fac-a"));
        // explicit foreign facility
        assertThatThrownBy(() -> svc.ingest(scoped, bundle("x1"), "fac-b", "k-foreign")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        // omission resolves to the actor's single facility, never the gateway default
        var out = svc.ingest(scoped, bundle("x1"), null, "k-omit");
        assertThat(out.ingestedCount()).isEqualTo(1);
        assertThat(owner.queryForList("select distinct facility_id from research_ctms.pharmacy_dispensation where tenant_id = 'ten_p1'", String.class)).containsExactly("fac-a");
        assertThat(owner.queryForObject("select count(*) from research_ctms.pharmacy_dispensation where facility_id = 'th-hgy-001'", Integer.class)).isZero();
        // several facilities and no explicit one: rejected, nothing written
        var multi = ctx("ten_p1", Set.of("fac-a", "fac-c"));
        int before = rows("ten_p1");
        assertThatThrownBy(() -> svc.ingest(multi, bundle("x2"), null, "k-multi")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.ingest(ctx("ten_p1", Set.of()), bundle("x2"), null, "k-none")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThat(rows("ten_p1")).isEqualTo(before);
        // tenant-wide actor may name any facility
        assertThat(svc.ingest(ctx("ten_p1", Set.of("*")), bundle("x3"), "fac-z", "k-wide").ingestedCount()).isEqualTo(1);
    }

    @Test
    void acceptedDispensationIsPersistedWithItsKeyAndTenantIsolated() throws Exception {
        var c = ctx("ten_p2", Set.of("*"));
        var out = svc.ingest(c, bundle("d1", "d2", "d1"), "fac-a", "k-persist");
        assertThat(out.ingestedCount()).isEqualTo(2);
        assertThat(out.skippedDuplicatesCount()).isEqualTo(1);
        var row = owner.queryForMap("select * from research_ctms.pharmacy_dispensation where tenant_id = 'ten_p2' and external_key = 'fac-a::d1'");
        assertThat(row.get("patient_ref")).isEqualTo("pt-synth-1");
        assertThat(row.get("atc_code")).isEqualTo("P01BF01");
        assertThat(row.get("drug_category")).isEqualTo("antimalarial");
        assertThat(((java.math.BigDecimal) row.get("quantity_dispensed")).intValue()).isEqualTo(12);
        assertThat(row.get("duration_days")).isEqualTo(3);
        assertThat(row.get("facility_id")).isEqualTo("fac-a");
        assertThat(row.get("total_cost")).isNull();
        assertThat(owner.queryForObject("select count(*) from research_ctms.pharmacy_ingest_key k join research_ctms.pharmacy_dispensation d on d.tenant_id = k.tenant_id and d.id = k.dispensation_id and d.external_key = k.external_key where k.tenant_id = 'ten_p2'", Integer.class)).isEqualTo(2);
        // a different request reusing a stored external key is a duplicate, not a second row
        assertThat(svc.ingest(c, bundle("d1"), "fac-a", "k-persist-2").skippedDuplicatesCount()).isEqualTo(1);
        assertThat(rows("ten_p2")).isEqualTo(2);
        assertThatThrownBy(() -> app.update("delete from research_ctms.pharmacy_dispensation")).hasRootCauseMessage("ERROR: permission denied for table pharmacy_dispensation");
        assertThatThrownBy(() -> app.update("update research_ctms.pharmacy_dispensation set unit = 'x'")).hasRootCauseMessage("ERROR: permission denied for table pharmacy_dispensation");
    }

    @Test
    void retryReturnsTheOriginalOutcome() throws Exception {
        var c = ctx("ten_p3", Set.of("*"));
        var b = bundle("r1", "r2", "r1");
        var first = svc.ingest(c, b, "fac-a", "k-retry");
        assertThat(first.ingestedCount()).isEqualTo(2);
        var again = svc.ingest(c, b, "fac-a", "k-retry");
        assertThat(again).isEqualTo(first);
        assertThat(rows("ten_p3")).isEqualTo(2);
        // a dead-lettered request replays with its errors
        var bad = JSON.readTree("{\"resourceType\":\"Observation\"}");
        var dl = svc.ingest(c, bad, "fac-a", "k-bad");
        assertThat(dl.deadLettered()).isTrue();
        assertThat(dl.errors()).isNotEmpty();
        assertThat(svc.ingest(c, bad, "fac-a", "k-bad")).isEqualTo(dl);
        assertThat(owner.queryForObject("select count(*) from research_ctms.pharmacy_ingest_dead_letter where tenant_id = 'ten_p3'", Integer.class)).isEqualTo(1);
        assertThatThrownBy(() -> svc.ingest(c, b, "fac-b", "k-retry")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
    }

    /** D1658: nothing is defaulted, a tenant-wide actor must name the facility, and over-limit input is refused (dead-lettered with the reason), never a 500. */
    @Test
    void strictValidationStoresOnlyWhatTheBundleStatesAndBoundsIt() throws Exception {
        var c = ctx("ten_p4", Set.of("*"));
        assertThatThrownBy(() -> svc.ingest(c, bundle("s0"), null, "k-strict-nofac")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.ingest(c, bundle("s0"), "f".repeat(65), "k-strict-longfac")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        String head = "{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"pt-synth-9\"}},{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"s1\",\"subject\":{\"reference\":\"Patient/pt-synth-9\"},";
        var minimal = JSON.readTree(head + "\"medicationCodeableConcept\":{\"coding\":[{\"code\":\"P01BF01\",\"display\":\"synthetic\"}]},\"quantity\":{\"value\":1.5}}}]}");
        assertThat(svc.ingest(c, minimal, "fac-s", "k-strict-min").ingestedCount()).isEqualTo(1);
        var row = owner.queryForMap("select * from research_ctms.pharmacy_dispensation where tenant_id = 'ten_p4' and external_key = 'fac-s::s1'");
        assertThat(row.get("duration_days")).isNull();
        assertThat(row.get("formulation")).isNull();
        assertThat(row.get("frequency")).isNull();
        assertThat(row.get("dosage")).isNull();
        assertThat(row.get("unit")).isNull();
        assertThat(row.get("indication_icd10")).isNull();
        assertThat((java.math.BigDecimal) row.get("quantity_dispensed")).isEqualByComparingTo("1.5");
        for (String bad : new String[] {
                "\"medicationCodeableConcept\":{\"text\":\"" + "x".repeat(301) + "\",\"coding\":[{\"code\":\"P01BF01\"}]},\"quantity\":{\"value\":1}}}]}",
                "\"medicationCodeableConcept\":{\"text\":\"X\",\"coding\":[{\"code\":\"P01BF01\"}]},\"quantity\":{\"value\":1e15}}}]}",
                "\"medicationCodeableConcept\":{\"text\":\"X\",\"coding\":[{\"code\":\"P01BF01\"}]},\"quantity\":{\"value\":\"12\"}}}]}",
                "\"medicationCodeableConcept\":{\"text\":\"X\",\"coding\":[{\"code\":\"P01BF01\"}]},\"quantity\":{\"value\":1},\"daysSupply\":{\"value\":2.5}}}]}"}) {
            var out = svc.ingest(c, JSON.readTree(head.replace("\"s1\"", "\"s2\"") + bad), "fac-s", "k-strict-" + Math.abs(bad.hashCode()));
            assertThat(out.deadLettered()).isTrue();
            assertThat(out.errors()).hasSize(1);
        }
        assertThat(owner.queryForObject("select count(*) from research_ctms.pharmacy_dispensation where tenant_id = 'ten_p4' and external_key = 'fac-s::s2'", Integer.class)).isZero();
    }
}
