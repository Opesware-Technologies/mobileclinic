package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.TerminologyCatalogService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcTerminologyCatalogStore;
import com.opeshealth.governance.infrastructure.audit.GovernanceAuditRecorder;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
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

/** Terminology writes through the REAL governance audit recorder (hash-chained trail + DB vocabulary constraint): every write persists and is audited. Synthetic data. */
class TerminologyAuditWiringTest {
    private static EmbeddedPostgres pg;
    private static TerminologyCatalogService svc;
    private static AuditService audit;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TerminologyAuditWiringTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ta_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ta1', 'TA1')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ta_login", "postgres"), "ta_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC());
        svc = new TerminologyCatalogService(tx, new JdbcTerminologyCatalogStore(app), new JdbcIdempotencyKeys(app), Clock.systemUTC()).withAudit(new GovernanceAuditRecorder(audit));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String actor) { return new TenantContext("ten_ta1", Set.of("*"), actor, Set.of("admin"), false); }

    @Test
    void everyTerminologyWritePersistsAndIsAudited() {
        var maker = ctx("u-maker");
        var src = svc.createSystem(maker, "Src", "urn:test:wsrc", "1", "w1");
        var tgt = svc.createSystem(maker, "Tgt", "urn:test:wtgt", "1", "w2");
        assertThat(svc.setSystemStatus(maker, src.id(), "active", 1L).status()).isEqualTo("active");
        svc.addConcept(maker, src.id(), "A", "Alpha");
        svc.addConcept(maker, tgt.id(), "B", "Bravo");
        var m = svc.createMap(maker, "map", src.id(), tgt.id(), "w3");
        var e = svc.propose(maker, m.id(), "A", "B", "w4");
        assertThat(svc.decide(ctx("u-checker"), m.id(), e.id(), true, null).status()).isEqualTo("approved");
        assertThat(svc.systems(maker, 10)).hasSize(2);
        var entries = audit.list(maker, Chain.TENANT, null, null, null, null, null, 100).items();
        assertThat(entries).hasSizeGreaterThanOrEqualTo(8);
        assertThat(entries).extracting(x -> x.entityId()).contains(src.id(), m.id(), e.id());
        assertThat(audit.verify(maker, Chain.TENANT).intact()).isTrue();
    }
}
