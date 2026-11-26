package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.Workspaces;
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
 * V60760-V60767 against data that existed BEFORE them: every existing facility gets its type from the tenant category / name and ALL services (nothing
 * disappears for anyone live); the category CHECK accepts the non-hospital categories; the catalogue is readable by a tenant-bound app session only.
 */
class WorkspaceBackfillMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;

    static String[] locations() throws Exception {
        List<String> l = new ArrayList<>();
        File root = new File(WorkspaceBackfillMigrationTest.class.getResource("/db/migration").toURI());
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) l.add("classpath:db/migration/" + d.getName());
        return l.toArray(new String[0]);
    }

    @BeforeAll
    static void migrate() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations()).target("60593").load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        owner.update("insert into platform.tenants (tenant_id, display_name) values ('t_hosp','Hopital Synthetique'),('t_csi','CSI Synthetique'),('t_none','No profile Ltd')");
        owner.update("insert into platform.cp_tenant_profiles (tenant_id, legal_entity, minsante_code, category, region, district, address, admin_email, admin_name, bed_capacity, created_by, created_at) values "
                + "('t_hosp','L','M-1','District Hospital','R','D','A','a@example.invalid','A',10,'test',now()),"
                + "('t_csi','L','M-2','Integrated Health Centre (CSI)','R','D','A','a@example.invalid','A',0,'test',now())");
        owner.update("insert into platform.facilities (tenant_id, facility_id, display_name) values ('t_hosp','f1','F1'),('t_hosp','f2','F2'),('t_csi','f1','F1'),('t_none','f1','F1')");
        // before the fix, a pharmacy category was refused by the database
        assertThatThrownBy(() -> owner.update("insert into platform.cp_tenant_profiles (tenant_id, legal_entity, minsante_code, category, region, district, address, admin_email, admin_name, bed_capacity, created_by, created_at) "
                + "values ('t_none','L','M-3','Pharmacy','R','D','A','a@example.invalid','A',0,'test',now())")).hasMessageContaining("category");
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations()).load().migrate();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @Test
    void existingFacilitiesGetTheirTypeAndEveryService() {
        assertThat(owner.queryForList("select tenant_id || '/' || facility_id || '=' || facility_type from platform.facilities order by 1", String.class))
                .containsExactly("t_csi/f1=health_centre", "t_hosp/f1=hospital", "t_hosp/f2=hospital", "t_none/f1=hospital");
        assertThat(owner.queryForObject("select count(*) from platform.facilities where services is null or cardinality(services) <> 13", Integer.class)).isZero();
        assertThat(owner.queryForObject("select count(*) from platform.workspace_service where not is_common", Integer.class)).isEqualTo(13);
    }

    @Test
    void categoryCheckAcceptsNonHospitalCategoriesAndIsValidated() {
        owner.update("insert into platform.cp_tenant_profiles (tenant_id, legal_entity, minsante_code, category, region, district, address, admin_email, admin_name, bed_capacity, created_by, created_at) "
                + "values ('t_none','L','M-3','Pharmacy','R','D','A','a@example.invalid','A',0,'test',now())");
        assertThat(owner.queryForObject("select convalidated from pg_constraint where conname = 'cp_tenant_profiles_category_check'", Boolean.class)).isTrue();
        assertThatThrownBy(() -> owner.update("update platform.cp_tenant_profiles set category = 'Spaceport' where tenant_id = 't_none'")).hasMessageContaining("category");
        assertThatThrownBy(() -> owner.update("update platform.facilities set services = '{wards}' where tenant_id = 't_none'")).hasMessageContaining("services");
    }

    @Test
    void sqlAndJavaCategoryMappingsAgreeAndThePerTypePlansCarryNoPrice() {
        for (String[] c : new String[][] {{"Pharmacy", "X"}, {"Laboratory", "X"}, {"Imaging Centre", "X"}, {"Diagnostic Centre", "X"}, {"Clinic", "X"},
                {"Integrated Health Centre (CSI)", "X"}, {"District Hospital", "CMA de Test"}, {"National Referral", "X"}, {null, "Centre de santé Y"}})
            assertThat(owner.queryForObject("select platform.facility_type_of_category(?, ?)", String.class, c[0], c[1])).as(c[0]).isEqualTo(Workspaces.typeOfCategory(c[0], c[1]));
        assertThat(owner.queryForObject("select count(*) from platform.cp_plans where facility_type is not null and monthly_fee_xaf is null", Integer.class)).isEqualTo(7);
    }

    @Test
    void catalogueIsReadOnlyAndReadableOnlyByATenantBoundAppSession() {
        owner.execute("do $$ begin if not exists (select 1 from pg_roles where rolname = 'ws_app') then create role ws_app login password 'x' in role opes_app nosuperuser nobypassrls; end if; end $$");
        JdbcTemplate app = new JdbcTemplate(new org.springframework.jdbc.datasource.SingleConnectionDataSource(pg.getJdbcUrl("ws_app", "postgres"), "ws_app", "x", true));
        assertThat(app.queryForObject("select count(*) from platform.workspace_item", Integer.class)).isZero();   // no tenant bound: nothing
        assertThatThrownBy(() -> app.update("update platform.workspace_profile set default_services = '{}'")).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> app.update("update platform.facilities set display_name = 'x'")).rootCause().hasMessageContaining("permission denied");   // only the workspace columns
        app.execute("begin");
        app.queryForObject("select set_config('app.tenant_id', 't_hosp', true)", String.class);
        assertThat(app.queryForObject("select count(*) from platform.workspace_item", Integer.class)).isGreaterThan(40);
        assertThat(app.queryForObject("select count(*) from platform.facilities", Integer.class)).isEqualTo(2);   // RLS: own tenant only
        app.update("update platform.facilities set services = '{laboratory}' where facility_id = 'f1'");
        app.execute("rollback");
    }
}
