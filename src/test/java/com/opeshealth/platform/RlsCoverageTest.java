package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Fails when a FUTURE table forgets tenant isolation: enumerates EVERY table (incl. partitioned) of EVERY module schema after all migrations and
 * asserts row level security is enabled AND forced, at least one policy exists, and nothing is granted to PUBLIC. Also checks sequences and that
 * the application role is neither superuser nor BYPASSRLS.
 */
class RlsCoverageTest {
    private static final List<String> SCHEMAS = List.of("platform", "patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute",
            "specialties", "public_health", "patient_engagement", "revenue_cycle", "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "telehealth", "clinical_photography", "care_plans");
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        File root = new File(RlsCoverageTest.class.getResource("/db/migration").toURI());
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static String in() { return "(" + "?,".repeat(SCHEMAS.size() - 1) + "?)"; }

    @Test
    void everyModuleSchemaExistsAndHasTables() {
        for (String s : SCHEMAS)
            assertThat(owner.queryForObject("select count(*) from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = ? and c.relkind in ('r','p')", Integer.class, s))
                    .as("schema %s has tables", s).isGreaterThan(0);
    }

    @Test
    void everyTableHasRlsEnabledAndForcedAndAPolicy() {
        List<String> bad = owner.queryForList(
                "select n.nspname || '.' || c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace "
                        + "where n.nspname in " + in() + " and c.relkind in ('r','p') and not c.relispartition "
                        + "and (not c.relrowsecurity or not c.relforcerowsecurity or not exists (select 1 from pg_policy p where p.polrelid = c.oid)) order by 1",
                String.class, SCHEMAS.toArray());
        assertThat(bad).as("tables without enabled+forced RLS and a policy (call platform.enable_tenant_rls in the migration)").isEmpty();
    }

    @Test
    void noPolicyIsUnconditionalForTheApplicationRole() {
        // the only sanctioned non-tenant policy is the narrow tenant-listing one (V1004), restricted to its own role and to SELECT
        List<String> bad = owner.queryForList(
                "select n.nspname || '.' || c.relname || ':' || p.polname from pg_policy p join pg_class c on c.oid = p.polrelid join pg_namespace n on n.oid = c.relnamespace "
                        + "where n.nspname in " + in() + " and pg_get_expr(p.polqual, p.polrelid) = 'true' "
                        + "and not (p.polname = 'tenant_enumeration' and p.polcmd = 'r')", String.class, SCHEMAS.toArray());
        assertThat(bad).isEmpty();
    }

    @Test
    void nothingIsGrantedToPublic() {
        List<String> bad = owner.queryForList(
                "select n.nspname || '.' || c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace, aclexplode(c.relacl) a "
                        + "where n.nspname in " + in() + " and c.relkind in ('r','p','v','m','S') and a.grantee = 0 order by 1", String.class, SCHEMAS.toArray());
        assertThat(bad).as("relations granted to PUBLIC").isEmpty();
        List<String> schemas = owner.queryForList("select n.nspname from pg_namespace n, aclexplode(n.nspacl) a where n.nspname in " + in() + " and a.grantee = 0",
                String.class, SCHEMAS.toArray());
        assertThat(schemas).as("schemas granted to PUBLIC").isEmpty();
        List<String> fns = owner.queryForList("select n.nspname || '.' || p.proname from pg_proc p join pg_namespace n on n.oid = p.pronamespace "
                + "where n.nspname in " + in() + " and has_function_privilege('public', p.oid, 'EXECUTE') and p.proname not in ('current_tenant_id') and p.prorettype <> 'trigger'::regtype order by 1",
                String.class, SCHEMAS.toArray());
        assertThat(fns).as("functions executable by PUBLIC (trigger functions and the read-only current_tenant_id helper excepted: not callable, or harmless)").isEmpty();
    }

    @Test
    void applicationRoleCannotBypassRls() {
        assertThat(owner.queryForObject("select rolsuper or rolbypassrls from pg_roles where rolname = 'opes_app'", Boolean.class)).isFalse();
        assertThat(owner.queryForObject("select rolsuper or rolbypassrls from pg_roles where rolname = 'opes_tenant_lister'", Boolean.class)).isFalse();
    }
}
