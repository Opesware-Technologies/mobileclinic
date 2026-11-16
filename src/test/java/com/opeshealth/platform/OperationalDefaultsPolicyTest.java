package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.OperationalDefaultsPolicy;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RulePolicyException;
import com.opeshealth.platform.application.RulePolicyService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcRulePolicyStore;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** D1207: the operational defaults family on the rule-policy framework: default = legacy values, a changed version changes them, tenant isolation, history retained. */
class OperationalDefaultsPolicyTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static RulePolicyService svc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OperationalDefaultsPolicyTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE od_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_o1','O1'), ('ten_o2','O2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("od_login", "postgres"), "od_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofHours(1)), java.time.ZoneOffset.UTC);
        List<RuleFamilyDefinition> fams = List.of(new OperationalDefaultsPolicy());
        svc = new RulePolicyService(tx, new JdbcRulePolicyStore(app, JSON), new JdbcIdempotencyKeys(app), past, () -> fams);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String actor) { return new TenantContext(t, Set.of("*"), actor, Set.of("admin"), false); }

    @Test
    void defaultsChangeIsolationAndHistory() {
        var a = ctx("ten_o1", "maker");
        assertThat(OperationalDefaultsPolicy.resolve(svc, a).params()).isEqualTo(new OperationalDefaultsPolicy.Params(8841, 100));
        assertThat(OperationalDefaultsPolicy.resolve(svc, a).label()).isEqualTo("legacy-ported, owner-provisional");
        Map<String, Object> p = new LinkedHashMap<>(new OperationalDefaultsPolicy().defaults());
        p.put("tbDotsDefaultAdherencePct", 90);
        var v = svc.propose(a, OperationalDefaultsPolicy.FAMILY, "eval", null, "SIGN-1", p, 0, "o-1");
        svc.approve(ctx("ten_o1", "checker"), OperationalDefaultsPolicy.FAMILY, v.id(), null, 1, "o-2");
        assertThat(OperationalDefaultsPolicy.resolve(svc, a).params().tbDotsDefaultAdherencePct()).isEqualTo(90);
        assertThat(OperationalDefaultsPolicy.resolve(svc, ctx("ten_o2", "maker")).params().tbDotsDefaultAdherencePct()).isEqualTo(100);
        assertThat(svc.versions(a, OperationalDefaultsPolicy.FAMILY, null, 10).items()).hasSize(1);
        Map<String, Object> bad = new LinkedHashMap<>(p);
        bad.put("tbDotsDefaultAdherencePct", 101);
        assertThatThrownBy(() -> svc.propose(a, OperationalDefaultsPolicy.FAMILY, "bad", null, "S", bad, 1, "o-3")).isInstanceOf(RulePolicyException.class);
    }
}
