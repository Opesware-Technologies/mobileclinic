package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.TerminologyCatalogService;
import com.opeshealth.governance.infrastructure.JdbcTerminologyCatalogStore;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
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

/** Module 90 on real PostgreSQL as the NOBYPASSRLS app role: systems, prefix search (case-insensitive, bounded, tenant-isolated), maker-checker concept maps, audit. Synthetic codes only. */
class TerminologyCatalogTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static TerminologyCatalogService svc;
    private static final List<String> AUDITED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TerminologyCatalogTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_tc' || g, 'T' || g FROM generate_series(1, 3) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tc_login", "postgres"), "tc_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        AuditRecorder rec = (ctx, f, action, entity, details) -> AUDITED.add(action + "|" + entity);
        svc = new TerminologyCatalogService(tx, new JdbcTerminologyCatalogStore(app), new JdbcIdempotencyKeys(app), Clock.systemUTC()).withAudit(rec);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }

    private static Kind kind(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e.kind(); }
        throw new AssertionError("no GovernanceException");
    }

    @Test
    void systemsSearchAndTenantIsolation() {
        var a = ctx("ten_tc1", "u-a", "admin");
        var s = svc.createSystem(a, "Local Test Codes", "urn:test:local", "1", "k1");
        assertThat(svc.createSystem(a, "Local Test Codes", "urn:test:local", "1", "k1").id()).isEqualTo(s.id());   // replay
        assertThat(kind(() -> svc.createSystem(a, "Other", "urn:test:local", "1", "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(kind(() -> svc.createSystem(ctx("ten_tc1", "u-c", "clinician"), "x", "u", "1", "k2"))).isEqualTo(Kind.FORBIDDEN);   // role before body
        for (int i = 0; i < 60; i++) svc.addConcept(a, s.id(), "T" + i, "Synthetic Alpha " + i);
        svc.addConcept(a, s.id(), "Z1", "beta thing");
        assertThat(svc.search(a, null, "SYNTHETIC alp", 500)).hasSize(TerminologyCatalogService.MAX_SEARCH);   // case-insensitive and bounded
        assertThat(svc.search(a, s.id(), "z1", 5)).extracting(c -> c.display()).containsExactly("beta thing");
        assertThat(svc.search(a, null, "100%", 5)).isEmpty();   // wildcard characters are literal
        assertThat(svc.search(ctx("ten_tc2", "u-b", "admin"), null, "synthetic", 5)).isEmpty();   // RLS
        assertThat(kind(() -> svc.setSystemStatus(a, s.id(), "active", 9L))).isEqualTo(Kind.VERSION_CONFLICT);   // If-Match
        assertThat(svc.setSystemStatus(a, s.id(), "active", 1L).status()).isEqualTo("active");
        assertThat(kind(() -> svc.setSystemStatus(a, s.id(), "active", 2L))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(AUDITED).anyMatch(x -> x.startsWith("UPDATE_SYSTEM_CONFIG|" + s.id()));
    }

    @Test
    void conceptMapMakerChecker() {
        var maker = ctx("ten_tc3", "u-maker", "admin");
        var checker = ctx("ten_tc3", "u-checker", "admin");
        var src = svc.createSystem(maker, "Src", "urn:test:src", "1", "s1");
        var tgt = svc.createSystem(maker, "Tgt", "urn:test:tgt", "1", "s2");
        svc.addConcept(maker, src.id(), "A", "Alpha");
        svc.addConcept(maker, tgt.id(), "B", "Bravo");
        var m1 = svc.createMap(maker, "src-to-tgt", src.id(), tgt.id(), "m1");
        var m2 = svc.createMap(maker, "src-to-tgt", src.id(), tgt.id(), "m2");
        assertThat(m1.mapVersion()).isEqualTo(1);
        assertThat(m2.mapVersion()).isEqualTo(2);   // versioned
        assertThat(kind(() -> svc.propose(maker, m1.id(), "A", "NOPE", "e0"))).isEqualTo(Kind.INVALID);
        var e = svc.propose(maker, m1.id(), "A", "B", "e1");
        assertThat(e.status()).isEqualTo("draft");
        assertThat(kind(() -> svc.decide(maker, m1.id(), e.id(), true, null))).isEqualTo(Kind.FORBIDDEN);   // maker cannot approve
        assertThat(kind(() -> svc.decide(checker, m1.id(), e.id(), false, " "))).isEqualTo(Kind.INVALID);   // rejection needs a reason
        var done = svc.decide(checker, m1.id(), e.id(), true, null);
        assertThat(done.status()).isEqualTo("approved");
        assertThat(done.checker()).isEqualTo("u-checker");
        assertThat(kind(() -> svc.decide(checker, m1.id(), e.id(), false, "late"))).isEqualTo(Kind.VERSION_CONFLICT);
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class, () -> app.update("update governance.concept_map_element set target_code = 'X' where id = ?", e.id()));   // no column grant / guard
        assertThat(AUDITED).anyMatch(x -> x.startsWith("UPDATE_SYSTEM_CONFIG|" + e.id()));
    }

    @Test
    void idempotencyMaterialIsUnambiguous() {
        var a = ctx("ten_tc2", "u-amb", "admin");
        svc.createSystem(a, "N", "A|B", "C", "kamb");
        assertThat(kind(() -> svc.createSystem(a, "N", "A", "B|C", "kamb"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);   // shifted field boundary is a different request
        assertThat(TerminologyCatalogService.material("concept_map", "n", "A|B", "C")).isNotEqualTo(TerminologyCatalogService.material("concept_map", "n", "A", "B|C"));
    }
}
