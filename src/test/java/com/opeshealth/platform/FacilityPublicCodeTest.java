package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.FacilityPublicCode;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Public facility ID (V60670): generator format / alphabet / length, backfill of existing rows, generation on insert, uniqueness, immutability. Synthetic data only. */
class FacilityPublicCodeTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        File root = new File(FacilityPublicCodeTest.class.getResource("/db/migration").toURI());
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        String[] locs = locations.toArray(new String[0]);
        // rows that exist BEFORE the migration, to prove the backfill
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locs).target("60610").load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        owner.update("insert into platform.tenants (tenant_id, display_name) values ('ten_fp1','Synthetic One'),('ten_fp2','Synthetic Two')");
        owner.update("insert into platform.facilities (tenant_id, facility_id, display_name, facility_level) values "
                + "('ten_fp1','f-ph','Pharmacie Synthetique','pharmacy'),('ten_fp1','f-ho','Synthetic District Hospital',null),('ten_fp1','f-la','Synthetic Lab','laboratory'),"
                + "('ten_fp2','f-im','Synthetic Imaging','imaging_centre'),('ten_fp2','f-cs','Centre de sante synthetique','health_centre')");
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locs).load().migrate();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static String code(String t, String f) {
        return owner.queryForObject("select public_code from platform.facilities where tenant_id = ? and facility_id = ?", String.class, t, f);
    }

    @Test
    void generatorFormatAlphabetAndLength() {
        for (int i = 0; i < 2000; i++) {
            String c = FacilityPublicCode.generate("pharmacy", "CM");
            assertThat(FacilityPublicCode.isValid(c)).as(c).isTrue();
            assertThat(c).startsWith("PHA-CM-").hasSize(13).doesNotContain("I", "L", "O", "U").matches("^PHA-CM-[0-9A-HJKMNP-TV-Z]{6}$");
        }
        assertThat(FacilityPublicCode.generate("laboratory", "CM", 9)).hasSize(16).startsWith("LAB-CM-");
        assertThat(FacilityPublicCode.generate("imaging_centre", "NG", 4)).matches("^IMG-NG-.{4}$");
        assertThat(FacilityPublicCode.prefixFor("hospital")).isEqualTo("HOS");
        assertThat(FacilityPublicCode.prefixFor("health_centre")).isEqualTo("CLI");
        assertThat(FacilityPublicCode.prefixFor(null)).isEqualTo("CLI");
        assertThatThrownBy(() -> FacilityPublicCode.generate("clinic", "CM", 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FacilityPublicCode.generate("clinic", "cm", 6)).isInstanceOf(IllegalArgumentException.class);
        assertThat(FacilityPublicCode.isValid("PHA-CM-1HSMN4")).isTrue();
        assertThat(FacilityPublicCode.isValid("PHA-CM-1HSMNO")).isFalse();   // O is excluded
        assertThat(FacilityPublicCode.isValid("XYZ-CM-1HSMN4")).isFalse();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 5000; i++) seen.add(FacilityPublicCode.generate("clinic", "CM"));
        assertThat(seen.size()).isGreaterThan(4990);
    }

    @Test
    void backfillMapsTypeToPrefix() {
        assertThat(code("ten_fp1", "f-ph")).matches("^PHA-CM-[0-9A-HJKMNP-TV-Z]{6}$");
        assertThat(code("ten_fp1", "f-ho")).startsWith("HOS-CM-");
        assertThat(code("ten_fp1", "f-la")).startsWith("LAB-CM-");
        assertThat(code("ten_fp2", "f-im")).startsWith("IMG-CM-");
        assertThat(code("ten_fp2", "f-cs")).startsWith("CLI-CM-");
        assertThat(owner.queryForObject("select count(*) from platform.facilities where public_code is null", Long.class)).isZero();
    }

    @Test
    void insertGeneratesUniqueCodesAndTheyAreImmutable() {
        owner.update("insert into platform.tenants (tenant_id, display_name) values ('ten_fp3','Synthetic Three')");
        for (int i = 0; i < 200; i++)
            owner.update("insert into platform.facilities (tenant_id, facility_id, display_name, facility_level, country_code) values ('ten_fp3', ?, 'Synthetic', ?, ?)",
                    "f" + i, i % 2 == 0 ? "pharmacy" : "clinic", i % 3 == 0 ? "GA" : "CM");
        assertThat(owner.queryForObject("select count(distinct public_code) from platform.facilities where tenant_id = 'ten_fp3'", Long.class)).isEqualTo(200);
        assertThat(code("ten_fp3", "f0")).startsWith("PHA-GA-");
        assertThat(code("ten_fp3", "f1")).startsWith("CLI-CM-");
        String c = code("ten_fp3", "f1");
        // immutable: a changed code is refused; other columns still update
        assertThatThrownBy(() -> owner.update("update platform.facilities set public_code = 'CLI-CM-AAAAAA' where tenant_id = 'ten_fp3' and facility_id = 'f1'"))
                .hasMessageContaining("immutable");
        owner.update("update platform.facilities set display_name = 'Renamed' where tenant_id = 'ten_fp3' and facility_id = 'f1'");
        assertThat(code("ten_fp3", "f1")).isEqualTo(c);
        // globally unique and format-checked by the database
        assertThatThrownBy(() -> owner.update("insert into platform.facilities (tenant_id, facility_id, display_name, public_code) values ('ten_fp1','dup','x',?)", c))
                .hasMessageContaining("facilities_public_code_uq");
        assertThatThrownBy(() -> owner.update("insert into platform.facilities (tenant_id, facility_id, display_name, public_code) values ('ten_fp1','bad','x','PHA-CM-OOOO')"))
                .hasMessageContaining("check");
    }
}
