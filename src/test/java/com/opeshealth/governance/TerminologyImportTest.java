package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.api.TerminologyImportsController;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.TerminologyImportService;
import com.opeshealth.governance.application.TerminologyImportService.Request;
import com.opeshealth.governance.domain.CodeSystemCsv;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.governance.infrastructure.JdbcGovernanceRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Module 90 generic importer. All code sets here are SYNTHETIC (no ICD-10/LOINC/ATC content is bundled or used). */
class TerminologyImportTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static TerminologyImportService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TerminologyImportTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ti_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_t' || g, 'T' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_t9','api.governance',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ti_login", "postgres"), "ti_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new TerminologyImportService(tx, new JdbcGovernanceRepository(app), new OutboxGovernanceEvents(app), Clock.systemUTC(), 50);
        mvc = MockMvcBuilders.standaloneSetup(new TerminologyImportsController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }
    private static int count(String tenant, String sql) { return tx.execute(ctx(tenant, "admin"), () -> app.queryForObject(sql, Integer.class)); }
    private static GovernanceException fail(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e; }
        throw new AssertionError("expected GovernanceException");
    }

    private static Request req(String csv, boolean fallback, boolean dry) {
        return new Request(CodeSystem.ICD_10, Domain.DIAGNOSIS, "Synthetic category", "Code", "Title", fallback ? null : "Titre", fallback, ',', csv, dry);
    }

    private static final String FILE = "Code,Title,Titre\nSYN-001,Synthetic one,Synthetique un\nSYN-002,\"Synthetic, two\",Synthetique deux\n";

    @Test
    void parserHandlesQuotesEmbeddedDelimitersNewlinesAndBom() {
        var rows = CodeSystemCsv.parse("﻿a,b\r\n\"x,1\",\"he said \"\"hi\"\"\"\r\n\"multi\nline\",z\r\n\r\n", ',', 10);
        assertThat(rows).containsExactly(List.of("a", "b"), List.of("x,1", "he said \"hi\""), List.of("multi\nline", "z"));
        assertThatThrownBy(() -> CodeSystemCsv.parse("a,\"open", ',', 10)).hasMessageContaining("unterminated");
        assertThatThrownBy(() -> CodeSystemCsv.parse("h\n1\n2\n3", ',', 2)).hasMessageContaining("more than 2");
        assertThat(CodeSystemCsv.parse("a;b\n1;2", ';', 5)).containsExactly(List.of("a", "b"), List.of("1", "2"));
    }

    @Test
    void importsOwnerFileAndIsIdempotent() {
        var admin = ctx("ten_t1", "admin");
        var r = svc.importCsv(admin, req(FILE, false, false));
        assertThat(r.created()).isEqualTo(2);
        assertThat(count("ten_t1", "select count(*) from governance.terminology_concept where primary_system = 'ICD-10' and minsante_category = 'Synthetic category'")).isEqualTo(2);
        assertThat(count("ten_t1", "select count(*) from governance.terminology_concept where display_en = 'Synthetic, two' and display_fr = 'Synthetique deux'")).isEqualTo(1);
        var again = svc.importCsv(admin, req(FILE, false, false));
        assertThat(again.created()).isZero();
        assertThat(again.skippedExisting()).isEqualTo(2);
        assertThat(count("ten_t1", "select count(*) from governance.terminology_concept")).isEqualTo(2);
        assertThat(count("ten_t1", "select count(*) from platform.outbox_events where event_type = 'governance.terminology.imported'")).isEqualTo(1);   // the no-op repeat publishes nothing
    }

    @Test
    void dryRunWritesNothingButCounts() {
        var r = svc.importCsv(ctx("ten_t2", "admin"), req(FILE, false, true));
        assertThat(r.dryRun()).isTrue();
        assertThat(r.created()).isEqualTo(2);
        assertThat(count("ten_t2", "select count(*) from governance.terminology_concept")).isZero();
    }

    @Test
    void invalidRowsAreReportedByRowNumberNotDropped() {
        String csv = "Code,Title,Titre\nA-1,One,Un\n,NoCode,SansCode\nA-1,Dup,Doublon\nA-2,,SansTitre\nA-3,Ok,Ok\n" + "X".repeat(81) + ",Long,Long\n";
        var r = svc.importCsv(ctx("ten_t3", "admin"), req(csv, false, false));
        assertThat(r.rowsRead()).isEqualTo(6);
        assertThat(r.created()).isEqualTo(2);
        assertThat(r.rejected()).isEqualTo(4);
        assertThat(r.rejects()).extracting(x -> x.row()).containsExactly(3, 4, 5, 7);
        assertThat(r.rejects().get(1).reason()).contains("duplicate");
    }

    @Test
    void frenchDisplayIsNeverGuessed() {
        var admin = ctx("ten_t4", "admin");
        String enOnly = "Code,Title\nE-1,English only\n";
        assertThat(fail(() -> svc.importCsv(admin, new Request(CodeSystem.LOINC, Domain.LABORATORY, "Cat", "Code", "Title", null, false, ',', enOnly, false))).kind()).isEqualTo(Kind.INVALID);
        var r = svc.importCsv(admin, req(enOnly, true, false));   // explicit owner choice
        assertThat(r.created()).isEqualTo(1);
        assertThat(count("ten_t4", "select count(*) from governance.terminology_concept where display_fr = 'English only'")).isEqualTo(1);
        assertThat(fail(() -> svc.importCsv(admin, new Request(CodeSystem.ATC, Domain.MEDICATION, "Cat", "Nope", "Title", null, true, ',', enOnly, false))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.importCsv(admin, new Request(CodeSystem.ATC, Domain.MEDICATION, " ", "Code", "Title", null, true, ',', enOnly, false))).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void rolesAndTenantIsolation() {
        assertThat(fail(() -> svc.importCsv(ctx("ten_t5", "clinician"), req(FILE, false, false))).kind()).isEqualTo(Kind.FORBIDDEN);
        svc.importCsv(ctx("ten_t5", "admin"), req(FILE, false, false));
        assertThat(count("ten_t6", "select count(*) from governance.terminology_concept")).isZero();                  // read isolation
        assertThat(svc.importCsv(ctx("ten_t6", "admin"), req(FILE, false, false)).created()).isEqualTo(2);              // same codes in another tenant are not "existing"
        assertThatThrownBy(() -> tx.execute(ctx("ten_t6", "admin"), () -> app.update("update governance.terminology_concept set display_en = 'x'"))).rootCause().hasMessageContaining("permission denied");   // imports are insert-only
    }

    @Test
    void httpRoleBeforeBodyFlagOffAndOk() throws Exception {
        String body = "{\"codeSystem\":\"ICD-10\",\"domain\":\"diagnosis\",\"minsanteCategory\":\"C\",\"codeColumn\":\"Code\",\"displayEnColumn\":\"Title\",\"displayFrColumn\":\"Titre\",\"csv\":\"Code,Title,Titre\\nH-1,One,Un\\n\"}";
        TenantContextHolder.set(ctx("ten_t9", "clinician"));
        mvc.perform(post("/api/v1/governance/terminology-imports").contentType(MediaType.APPLICATION_JSON).content("{\"codeSystem\":\"BOGUS\"}")).andExpect(status().isForbidden());   // role before body validation
        TenantContextHolder.set(ctx("ten_t9", "admin"));
        mvc.perform(post("/api/v1/governance/terminology-imports").contentType(MediaType.APPLICATION_JSON).content("{\"codeSystem\":\"BOGUS\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/governance/terminology-imports").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        TenantContextHolder.set(ctx("ten_t1", "admin"));   // flag OFF
        mvc.perform(post("/api/v1/governance/terminology-imports").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
    }
}
