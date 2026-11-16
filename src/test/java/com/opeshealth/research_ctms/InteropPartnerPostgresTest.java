package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.application.InteropPartnerService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.infrastructure.JdbcInteropPartnerRepository;
import com.opeshealth.research_ctms.infrastructure.OutboxResearchEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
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

/** Module 86 partner registry on real PostgreSQL as the NOBYPASSRLS app role: activation state and protocol changes are really persisted. Synthetic data only. */
class InteropPartnerPostgresTest {
    private static EmbeddedPostgres pg;
    private static InteropPartnerService svc;
    private static final TenantContext ADMIN = new TenantContext("ten_ip1", Set.of("*"), "u-admin", Set.of("admin"), false);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(InteropPartnerPostgresTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ip_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ip1', 'IP1')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ip_login", "postgres"), "ip_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new InteropPartnerService(tx, new JdbcInteropPartnerRepository(app), new OutboxResearchEvents(app), new JdbcIdempotencyKeys(app));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @Test
    void createPersistsRequestedActivationAndHashesIt() {
        var off = svc.create(ADMIN, "Inactive MPI", "HL7-FHIR-R4", "https://a.example.test", false, "pg-k1");
        assertThat(off.active()).isFalse();
        assertThat(svc.get(ADMIN, off.id()).active()).isFalse();
        assertThat(svc.create(ADMIN, "Default MPI", "HL7-FHIR-R4", "https://b.example.test", null, "pg-k2").active()).isTrue();
        assertThat(svc.create(ADMIN, "Inactive MPI", "HL7-FHIR-R4", "https://a.example.test", false, "pg-k1").id()).isEqualTo(off.id());
        assertThatThrownBy(() -> svc.create(ADMIN, "Inactive MPI", "HL7-FHIR-R4", "https://a.example.test", true, "pg-k1"))
                .isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
    }

    @Test
    void updatePersistsProtocolAndRejectsUnknownOnes() {
        var p = svc.create(ADMIN, "Proto MPI", "HL7-FHIR-R4", "https://c.example.test", true, "pg-k3");
        var u = svc.update(ADMIN, p.id(), 1, "Proto MPI", "DHIS2-REST", "https://c.example.test", true);
        assertThat(u.protocol()).isEqualTo("DHIS2-REST");
        assertThat(u.version()).isEqualTo(2);
        assertThat(svc.update(ADMIN, p.id(), 2, "Proto MPI", null, "https://c.example.test", true).protocol()).isEqualTo("DHIS2-REST");
        assertThatThrownBy(() -> svc.update(ADMIN, p.id(), 3, "Proto MPI", "NOPE", "https://c.example.test", true))
                .isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(svc.get(ADMIN, p.id()).version()).isEqualTo(3);
    }
}
