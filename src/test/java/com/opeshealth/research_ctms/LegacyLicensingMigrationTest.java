package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** A V13000 licensing row that is already 'active' (typed signature columns did not exist) must survive the V13100 migration unchanged, so cross-facility export eligibility does not silently change. */
class LegacyLicensingMigrationTest {
    @Test
    void preExistingActiveRowMigratesAndStaysActive() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            List<String> locations = new ArrayList<>();
            java.io.File root = new java.io.File(LegacyLicensingMigrationTest.class.getResource("/db/migration").toURI());
            for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
            Flyway before = Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).target("13000").load();
            before.migrate();
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            jdbc.update("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_leg','L')");
            jdbc.update("INSERT INTO research_ctms.licensing_agreements (tenant_id, facility_id, consent_status) VALUES ('ten_leg','fac1','active')");
            jdbc.update("INSERT INTO research_ctms.licensing_agreements (tenant_id, facility_id, consent_status) VALUES ('ten_leg','fac2','pending')");
            Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();   // must not fail on the active legacy row
            assertThat(jdbc.queryForObject("select consent_status from research_ctms.licensing_agreements where facility_id = 'fac1'", String.class)).isEqualTo("active");
            assertThat(jdbc.queryForObject("select consent_status from research_ctms.licensing_agreements where facility_id = 'fac2'", String.class)).isEqualTo("pending_signature");
            // a NEW typed active row without a signature is still rejected
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("INSERT INTO research_ctms.licensing_agreements (tenant_id, facility_id, id, consent_status) VALUES ('ten_leg','fac3','x','active')")).isInstanceOf(Exception.class);
        }
    }
}
