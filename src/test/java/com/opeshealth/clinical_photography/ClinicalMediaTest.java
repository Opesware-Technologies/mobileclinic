package com.opeshealth.clinical_photography;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.clinical_photography.api.ClinicalPhotographyController;
import com.opeshealth.clinical_photography.api.MediaProblemAdvice;
import com.opeshealth.clinical_photography.application.ClinicalMediaService;
import com.opeshealth.clinical_photography.infrastructure.JdbcMediaStore;
import com.opeshealth.clinical_photography.infrastructure.LocalMockStoragePort;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Module 100 on real PostgreSQL as the NOBYPASSRLS app role, with the local mock StoragePort. Synthetic bytes only. */
class ClinicalMediaTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static MockMvc mvc;
    private static LocalMockStoragePort storage;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> AUDITS = new ArrayList<>();
    private static final String B = "/api/v1/clinical-photography/assets";
    private static int n;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform", "classpath:db/migration/clinical_photography").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE media_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'), ('ten_m2','M2'), ('ten_m3','M3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_m1','api.clinical_photography',true), ('ten_m2','api.clinical_photography',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("media_login", "postgres"), "media_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        storage = new LocalMockStoragePort();
        var svc = new ClinicalMediaService(new JdbcTenantFeatureFlags(tx, app), tx, new JdbcMediaStore(app), (ctx, f, a, e, d) -> AUDITS.add(a + "|" + d), storage, Duration.ofMinutes(10), Duration.ofMinutes(2));
        mvc = MockMvcBuilders.standaloneSetup(new ClinicalPhotographyController(svc)).setControllerAdvice(new ProblemAdvice(), new MediaProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static String sha(byte[] b) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }

    private static String body(byte[] bytes, String sha) {
        return "{\"patientId\":\"P-SYN-1\",\"contentType\":\"image/jpeg\",\"bodySite\":\"left forearm\",\"consentRef\":\"CONSENT-SYN-1\",\"consentScope\":\"CLINICAL_RECORD\",\"sha256\":\"" + sha + "\",\"sizeBytes\":" + bytes.length + "}";
    }

    private static JsonNode json(org.springframework.test.web.servlet.ResultActions r) throws Exception { return JSON.readTree(r.andReturn().getResponse().getContentAsString()); }

    @Test
    void flagOff404RoleBeforeBodyAndValidation() throws Exception {
        as("ten_m3", "nurse");
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isNotFound());
        as("ten_m1", "nurse");
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        as("ten_m1", "clinician");
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        byte[] b = "x".getBytes(StandardCharsets.UTF_8);
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content(body(b, "ABC"))).andExpect(status().isBadRequest());   // bad hash
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content(body(b, sha(b)).replace("CONSENT-SYN-1", " "))).andExpect(status().isBadRequest());   // consent link required
        mvc.perform(post(B).header("Idempotency-Key", "k").contentType("application/json").content(body(b, sha(b)).replace("image/jpeg", "application/x-msdownload"))).andExpect(status().isBadRequest());
        mvc.perform(post(B).contentType("application/json").content(body(b, sha(b)))).andExpect(status().isBadRequest());   // Idempotency-Key required
    }

    @Test
    void registerUploadVerifyDownloadRetire() throws Exception {
        as("ten_m1", "clinician");
        byte[] bytes = "synthetic image bytes".getBytes(StandardCharsets.UTF_8);
        String key = "reg-" + (++n), req = body(bytes, sha(bytes));
        var reg = json(mvc.perform(post(B).header("Idempotency-Key", key).contentType("application/json").content(req)).andExpect(status().isCreated()));
        String id = reg.get("asset").get("id").asString();
        assertThat(reg.get("upload").get("method").asString()).isEqualTo("PUT");
        assertThat(storage.verify(reg.get("upload").get("url").asString())).isTrue();
        assertThat(storage.verify(reg.get("upload").get("url").asString() + "x")).isFalse();
        // replay and conflict
        assertThat(json(mvc.perform(post(B).header("Idempotency-Key", key).contentType("application/json").content(req))).get("asset").get("id").asString()).isEqualTo(id);
        mvc.perform(post(B).header("Idempotency-Key", key).contentType("application/json").content(req.replace("P-SYN-1", "P-SYN-2"))).andExpect(status().isConflict());
        // no bytes in the database: the table has no bytea/oid columns
        assertThat(owner.queryForObject("select count(*) from information_schema.columns where table_schema = 'clinical_photography' and data_type in ('bytea','oid')", Integer.class)).isZero();
        // not uploaded yet
        mvc.perform(post(B + "/" + id + "/confirm-upload").header("If-Match", "1")).andExpect(status().isConflict());
        mvc.perform(post(B + "/" + id + "/download-url")).andExpect(status().isConflict());   // not VERIFIED
        // wrong bytes uploaded -> integrity failure
        String storageKey = owner.queryForObject("select storage_key from clinical_photography.media_asset where asset_id = ?::uuid", String.class, id);
        storage.put(storageKey, "synthetic image bytez".getBytes(StandardCharsets.UTF_8));
        mvc.perform(post(B + "/" + id + "/confirm-upload").header("If-Match", "1")).andExpect(status().isConflict());
        assertThat(json(mvc.perform(get(B + "/" + id))).get("status").asString()).isEqualTo("REGISTERED");
        storage.put(storageKey, bytes);
        mvc.perform(post(B + "/" + id + "/confirm-upload")).andExpect(status().isBadRequest());   // If-Match required
        var ok = json(mvc.perform(post(B + "/" + id + "/confirm-upload").header("If-Match", "1")).andExpect(status().isOk()));
        assertThat(ok.get("status").asString()).isEqualTo("VERIFIED");
        // signed download URL, audited
        int before = AUDITS.size();
        var url = json(mvc.perform(post(B + "/" + id + "/download-url")).andExpect(status().isOk()));
        assertThat(url.get("method").asString()).isEqualTo("GET");
        assertThat(storage.verify(url.get("url").asString())).isTrue();
        assertThat(Instant.parse(url.get("expiresAt").asString())).isBefore(Instant.now().plusSeconds(301));
        assertThat(AUDITS).hasSize(before + 1).noneMatch(a -> a.contains(url.get("url").asString()));
        // metadata edit with If-Match; hash cannot be edited
        mvc.perform(put(B + "/" + id).header("If-Match", "1").contentType("application/json").content("{\"description\":\"x\"}")).andExpect(status().isPreconditionFailed());
        var upd = json(mvc.perform(put(B + "/" + id).header("If-Match", "2").contentType("application/json").content("{\"description\":\"healing well\",\"sha256\":\"" + "0".repeat(64) + "\"}")).andExpect(status().isOk()));
        assertThat(upd.get("sha256").asString()).isEqualTo(sha(bytes));
        // other tenant cannot see it
        as("ten_m2", "admin");
        mvc.perform(get(B + "/" + id)).andExpect(status().isNotFound());
        mvc.perform(post(B + "/" + id + "/download-url")).andExpect(status().isNotFound());
        assertThat(json(mvc.perform(get(B))).get("items").size()).isZero();
        // retire, then no download
        as("ten_m1", "admin");
        mvc.perform(post(B + "/" + id + "/retire").header("If-Match", "3").contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/" + id + "/retire").header("If-Match", "3").contentType("application/json").content("{\"reason\":\"consent withdrawn\"}")).andExpect(status().isOk());
        mvc.perform(post(B + "/" + id + "/download-url")).andExpect(status().isConflict());
    }

    @Test
    void mockSignedUrlExpires() {
        var clock = new java.time.Clock() {
            Instant now = Instant.parse("2026-01-01T00:00:00Z");
            public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public Instant instant() { return now; }
        };
        var s = new LocalMockStoragePort(clock);
        var u = s.signDownload("k", Duration.ofSeconds(120));
        assertThat(s.verify(u.url())).isTrue();
        clock.now = clock.now.plusSeconds(121);
        assertThat(s.verify(u.url())).isFalse();
    }
}
