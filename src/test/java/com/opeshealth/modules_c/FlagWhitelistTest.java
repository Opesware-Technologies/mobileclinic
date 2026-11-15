package com.opeshealth.modules_c;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.domain.ApiModules;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** The platform flag whitelist function must accept every module of ApiModules.ALL (later migrations must never drop earlier modules). */
class FlagWhitelistTest {
    @Test
    void whitelistFunctionAcceptsEveryApiModule() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            List<String> locations = new ArrayList<>();
            java.io.File root = new java.io.File(FlagWhitelistTest.class.getResource("/db/migration").toURI());
            for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
            Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
            var listed = new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select array_to_string(platform.cp_flag_modules(), ',')", String.class);
            assertThat(List.of(listed.split(","))).containsAll(ApiModules.ALL);
        }
    }
}
