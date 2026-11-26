package com.opeshealth.master_catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.master_catalogue.application.MasterCatalogueService.Decision;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Fields;
import com.opeshealth.master_catalogue.infrastructure.JdbcMasterCatalogueRepository;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCatalogueRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Master catalogue on real PostgreSQL as the NOBYPASSRLS app role: platform-only writes, dedupe constraints, tenant links, proposals, onboarding import. Synthetic data only. */
class MasterCatalogueServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static MasterCatalogueService svc;
    private static Instant now = Instant.parse("2030-01-01T08:00:00Z");
    private static final Clock CLOCK = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    };

    private static final TenantContext PLATFORM = new TenantContext("ten_home", Set.of("*"), "u-platform", Set.of("platform_admin"), true);
    private static final TenantContext ADMIN_A = new TenantContext("ten_a", Set.of("*"), "u-admin-a", Set.of("admin"), true);
    private static final TenantContext CLIN_A = new TenantContext("ten_a", Set.of("*"), "u-clin-a", Set.of("clinician"), true);
    private static final TenantContext ADMIN_B = new TenantContext("ten_b", Set.of("*"), "u-admin-b", Set.of("admin"), true);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MasterCatalogueServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_home', 'Home'), ('ten_a', 'Clinic A'), ('ten_b', 'Clinic B')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mc_login", "postgres"), "mc_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new MasterCatalogueService(tx, new JdbcMasterCatalogueRepository(app), new JdbcCatalogueRepository(app), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @BeforeEach
    void reset() {
        now = now.plusSeconds(60);   // past the 30 s match cache
        owner.update("delete from platform.mc_proposal");
        owner.update("delete from revenue_cycle.catalogue_item");
        owner.update("delete from platform.mc_item_history");
        owner.update("update platform.mc_item set merged_into = null, status = 'deprecated'");
        owner.update("delete from platform.mc_item");
    }

    private static Fields f(String name, String strength, String form, String... syn) {
        return new Fields(name, strength, form, null, null, null, null, null, null, null, null, null, List.of(syn));
    }

    private static RevenueException fail(Runnable r) {
        try { r.run(); } catch (RevenueException e) { return e; }
        throw new AssertionError("expected RevenueException");
    }

    private String para() { return svc.create(PLATFORM, new MasterCatalogueService.ItemInput("drug", f("Paracetamol", "500 mg", "tablet", "Doliprane"))).id(); }

    @Test
    void onlyThePlatformOwnerWritesAndTheMasterRefusesNearDuplicates() {
        assertThat(fail(() -> svc.create(ADMIN_A, new MasterCatalogueService.ItemInput("drug", f("X", null, null)))).kind()).isEqualTo(RevenueException.Kind.FORBIDDEN);
        String id = para();
        assertThat(fail(() -> svc.create(PLATFORM, new MasterCatalogueService.ItemInput("drug", f("PARACÉTAMOL", "500mg", "cp")))).kind()).isEqualTo(RevenueException.Kind.STATE_CONFLICT);
        // the database refuses it too, and the app role cannot write the master without the platform actor bound
        assertThatThrownBy(() -> app.update("insert into platform.mc_item (id, item_type, name, name_key, created_by, created_at, updated_by, updated_at) values ('z', 'drug', 'z', 'z||', 'x', now(), 'x', now())"))
                .isInstanceOf(Exception.class);
        var hist = svc.history(PLATFORM, id, null, 10);
        assertThat(hist.items()).extracting("action").containsExactly("create");
    }

    @Test
    void tenantsSearchAndLinkOncePerMasterItem() {
        String id = para();
        var hits = svc.search(CLIN_A, "drug", "doliprane 500", 0, 10);
        assertThat(hits.get(0).item().id()).isEqualTo(id);
        var item = svc.createFromMaster(ADMIN_A, id, null, "T-1");
        assertThat(svc.links(ADMIN_A, List.of(item.id())).get(item.id()).masterStatus()).isEqualTo("linked");
        assertThat(fail(() -> svc.createFromMaster(ADMIN_A, id, null, null)).kind()).isEqualTo(RevenueException.Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.createFromMaster(CLIN_A, id, null, null)).kind()).isEqualTo(RevenueException.Kind.FORBIDDEN);
        // another tenant may link the same master item: unique per tenant, not global
        svc.createFromMaster(ADMIN_B, id, null, null);
        // the DB constraint itself
        assertThatThrownBy(() -> owner.update("insert into revenue_cycle.catalogue_item (tenant_id, id, kind, code, name, created_by_actor, created_at, updated_at, master_item_id, master_status) "
                + "values ('ten_a', 'dup', 'medication', 'dup', 'dup', 'x', now(), now(), ?, 'linked')", id)).isInstanceOf(Exception.class);
        svc.unlink(ADMIN_A, item.id());
        assertThat(svc.links(ADMIN_A, List.of(item.id())).get(item.id()).masterStatus()).isEqualTo("unmatched");
        svc.link(ADMIN_A, item.id(), id);
    }

    @Test
    void unmatchedItemsBecomeProposalsThatThePlatformAcceptsOrMerges() {
        String id = para();
        var r = svc.reconcileImport(ADMIN_A, "kind,name,code\nmedication,Doliprane 500mg cp,D500\nmedication,Quinine Resorcine 400mg,Q400\nlab_test,Goutte epaisse,GE\nbed,Ward bed,B1\n", null, true, null);
        assertThat(r.dryRun()).isTrue();
        assertThat(r.rows()).extracting("action").containsExactly("link", "new", "new", "new");
        assertThat(owner.queryForObject("select count(*) from revenue_cycle.catalogue_item", Integer.class)).isZero();

        var commit = svc.reconcileImport(ADMIN_A, "kind,name,code\nmedication,Doliprane 500mg cp,D500\nmedication,Quinine Resorcine 400mg,Q400\nlab_test,Goutte epaisse,GE\nbed,Ward bed,B1\n", null, false,
                List.of(new Decision(1, "link", id)));
        assertThat(commit.created()).isEqualTo(4);
        assertThat(commit.linked()).isEqualTo(1);
        assertThat(commit.proposed()).isEqualTo(2);
        // idempotent: the same file again creates nothing
        var again = svc.reconcileImport(ADMIN_A, "kind,name,code\nmedication,Doliprane 500mg cp,D500\nmedication,Quinine Resorcine 400mg,Q400\nlab_test,Goutte epaisse,GE\nbed,Ward bed,B1\n", null, false, null);
        assertThat(again.created()).isZero();
        assertThat(owner.queryForObject("select count(*) from revenue_cycle.catalogue_item", Integer.class)).isEqualTo(4);

        var pending = svc.platformProposals(PLATFORM, "pending", null, 50).items();
        assertThat(pending).hasSize(2);
        assertThat(fail(() -> svc.platformProposals(ADMIN_A, null, null, 50)).kind()).isEqualTo(RevenueException.Kind.FORBIDDEN);
        assertThat(svc.tenantProposals(ADMIN_B, null, null, 50).items()).isEmpty();   // RLS: B never sees A's proposals

        var quinine = pending.stream().filter(p -> p.proposedName().startsWith("Quinine")).findFirst().orElseThrow();
        var ge = pending.stream().filter(p -> p.proposedName().startsWith("Goutte")).findFirst().orElseThrow();
        svc.decide(PLATFORM, quinine.id(), "accept", null, new MasterCatalogueService.ItemInput("drug", f("Quinine resorcine", "400 mg", null)), null);
        String gt = svc.create(PLATFORM, new MasterCatalogueService.ItemInput("lab_test", f("Malaria thick blood smear", null, null))).id();
        svc.decide(PLATFORM, ge.id(), "merge", gt, null, null);
        assertThat(fail(() -> svc.decide(PLATFORM, ge.id(), "reject", null, null, "late")).kind()).isEqualTo(RevenueException.Kind.STATE_CONFLICT);

        assertThat(svc.syncDecisions(ADMIN_A)).isEqualTo(2);
        assertThat(owner.queryForObject("select count(*) from revenue_cycle.catalogue_item where master_status = 'linked'", Integer.class)).isEqualTo(3);
        now = now.plusSeconds(60);
        assertThat(svc.search(CLIN_A, "lab_test", "goutte epaisse", 0, 5).get(0).item().id()).isEqualTo(gt);   // merged name is now a synonym
    }

    @Test
    void mergeAndAutoLink() {
        String a = para();
        String b = svc.create(PLATFORM, new MasterCatalogueService.ItemInput("drug", f("Acetaminophen", "500 mg", "tablet"))).id();
        svc.merge(PLATFORM, b, a);
        now = now.plusSeconds(60);
        owner.update("insert into revenue_cycle.catalogue_item (tenant_id, id, kind, code, name, created_by_actor, created_at, updated_at) values ('ten_a', 'i1', 'medication', 'ACE', 'acetaminophen 500mg tab', 'x', now(), now())");
        owner.update("insert into revenue_cycle.catalogue_item (tenant_id, id, kind, code, name, created_by_actor, created_at, updated_at) values ('ten_a', 'i2', 'medication', 'ZZ', 'Totally unknown thing', 'x', now(), now())");
        var dry = svc.autoLink(ADMIN_A, true);
        assertThat(dry.linked()).isEqualTo(1);
        assertThat(dry.proposed()).isEqualTo(1);
        assertThat(owner.queryForObject("select count(*) from revenue_cycle.catalogue_item where master_item_id is not null", Integer.class)).isZero();
        svc.autoLink(ADMIN_A, false);
        assertThat(owner.queryForObject("select master_item_id from revenue_cycle.catalogue_item where id = 'i1'", String.class)).isEqualTo(a);
        assertThat(owner.queryForObject("select master_status from revenue_cycle.catalogue_item where id = 'i2'", String.class)).isEqualTo("pending_review");
    }
}
