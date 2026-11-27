package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.AuditActivityController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.api.PatientAccessLogController;
import com.opeshealth.governance.application.AuditActivityService;
import com.opeshealth.governance.application.AuditChainVerifyJob;
import com.opeshealth.governance.application.AuditRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.AuditSettingsService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.IdentityEventImport;
import com.opeshealth.governance.application.IdentityEventSource;
import com.opeshealth.governance.application.PatientAccessLogService;
import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Extra;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.governance.infrastructure.audit.GovernanceAuditRecorder;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPortalRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.api.MyTelemetryController;
import com.opeshealth.platform.application.SensitiveReadAudit;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.application.telemetry.ClientTelemetryService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcAuditVerificationLog;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Audit trail upgrade on real PostgreSQL as the NOBYPASSRLS app role: version-2 hash over the structured fields (old entries still verify), tamper detection,
 * vocabulary (Java = DB constraint = migration), activity timelines + RBAC + CSV export audited, daily HMAC anchors, patient access log behind its setting,
 * client telemetry outside the chain, Keycloak event import (fake source).
 */
class AuditTrailUpgradeTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static AuditService audit;
    private static AuditActivityService activity;
    private static AuditSettingsService settings;
    private static SensitiveReadAudit reads;
    private static PatientAccessLogService accessLog;
    private static PortalService portal;
    private static PatientService patients;
    private static ClientTelemetryService telemetry;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(AuditTrailUpgradeTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE aup_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_u' || g, 'U' || g FROM generate_series(1, 12) g");
            for (String t : List.of("ten_u1", "ten_u2", "ten_u3", "ten_u4", "ten_u5", "ten_u6", "ten_u7", "ten_u8"))
                for (String f : List.of("api.governance", "api.patient_access", "api.mobile_practitioner"))
                    s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('" + t + "','" + f + "',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("aup_login", "postgres"), "aup_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        Clock clock = Clock.systemUTC();
        audit = new AuditService(tx, new JdbcAuditRepository(app), clock);
        reads = new SensitiveReadAudit(tx, app, new JdbcIdempotencyKeys(app), clock);
        activity = new AuditActivityService(audit, reads);
        settings = new AuditSettingsService(tx, app, audit, clock);
        var pr = new JdbcPatientRepository(app);
        patients = new PatientService(tx, pr, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        portal = new PortalService(tx, new JdbcPortalRepository(app), pr, new OutboxPatientEvents(app), clock);
        accessLog = new PatientAccessLogService(portal, audit, settings, reads, null);
        telemetry = new ClientTelemetryService(tx, app, clock, new RateLimiter("t", RateLimiter.Config.of(8, 3600), clock)).withAudit(new GovernanceAuditRecorder(audit));
        mvc = MockMvcBuilders.standaloneSetup(new AuditActivityController(activity, settings, flags), new PatientAccessLogController(accessLog, flags), new MyTelemetryController(telemetry, flags))
                .setControllerAdvice(new GovernanceProblemAdvice(), new FormRegisterProblemAdvice(), new com.opeshealth.platform.api.ProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac.length == 0 ? new String[] {"*"} : fac), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin"); }

    // ---- hash v2 --------------------------------------------------------------------------------------------------------------
    @Test
    void everyStructuredFieldIsHashedAndVersion1HashesAreUnchanged() {
        Instant at = Instant.parse("2026-01-02T03:04:05.123456Z");
        // v1 known answer from AuditTrailTest stays identical: old entries still verify
        Entry v1 = AuditEntries.seal("00000000-0000-0000-0000-000000000001", Chain.TENANT, 1, at, "f1", null, "u-admin", "admin", "CREATE_PATIENT", "p-1", "Registered patient", Status.SUCCESS, null,
                AuditEntries.GENESIS_HASH);
        assertThat(v1.entryHash()).isEqualTo("d0b579079920ab1653352dbc6d07afe7d589d857108457c9c39212a0bb10af78");
        Extra x = new Extra("{\"a\":1}", "{\"a\":2}", "Synthetic purpose", "dev-1", "1.2.3", at);
        String base = AuditEntries.sealV2("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "CHAT_SEND", "e", "d", Status.SUCCESS, null, AuditEntries.GENESIS_HASH, x).entryHash();
        List<Extra> mutants = List.of(new Extra("{\"a\":9}", "{\"a\":2}", "Synthetic purpose", "dev-1", "1.2.3", at), new Extra("{\"a\":1}", "{\"a\":9}", "Synthetic purpose", "dev-1", "1.2.3", at),
                new Extra("{\"a\":1}", "{\"a\":2}", "Other purpose", "dev-1", "1.2.3", at), new Extra("{\"a\":1}", "{\"a\":2}", "Synthetic purpose", "dev-2", "1.2.3", at),
                new Extra("{\"a\":1}", "{\"a\":2}", "Synthetic purpose", "dev-1", "1.2.4", at), new Extra("{\"a\":1}", "{\"a\":2}", "Synthetic purpose", "dev-1", "1.2.3", at.plusNanos(1000)),
                new Extra(null, "{\"a\":2}", "Synthetic purpose", "dev-1", "1.2.3", at));
        for (Extra m : mutants) assertThat(AuditEntries.sealV2("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "CHAT_SEND", "e", "d", Status.SUCCESS, null, AuditEntries.GENESIS_HASH, m).entryHash())
                .isNotEqualTo(base);
        // an empty v2 entry is NOT the same hash as the v1 entry with the same content (the version is part of the hash)
        assertThat(AuditEntries.sealV2("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "CHAT_SEND", "e", "d", Status.SUCCESS, null, AuditEntries.GENESIS_HASH, Extra.NONE).entryHash())
                .isNotEqualTo(AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "CHAT_SEND", "e", "d", Status.SUCCESS, null, AuditEntries.GENESIS_HASH).entryHash());
    }

    @Test
    void structuredEntriesAreStoredExactlyAndAMixedChainVerifies() {
        var a = admin("ten_u1");
        audit.record(a, null, "LOGIN", null, "v1 entry", null);
        Entry e = audit.record(a, "f1", "CHAT_SEND", "m-1", "message", Status.SUCCESS,
                new Extra("{ \"status\" : \"open\" }", "{\"status\":\"sent\",\"quoted\":2,\"ids\":[\"lab-1\",\"lab-2\"]}", null, "dev-9", "2.0.1", Instant.parse("2026-11-20T10:00:00.1234567Z")));
        assertThat(e.hashVersion()).isEqualTo(2);
        assertThat(e.extra().beforeJson()).isEqualTo("{\"status\":\"open\"}");   // canonical compact form is what is hashed and stored
        Entry back = audit.get(a, Chain.TENANT, e.id());
        assertThat(back).isEqualTo(e);
        assertThat(back.expectedHash()).isEqualTo(back.entryHash());
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
    }

    @Test
    void freeTextAndBadShapesAreRefusedInStructuredFields() {
        var a = admin("ten_u1");
        for (String bad : List.of("{\"note\":\"the patient said she feels dizzy\"}", "[1,2]", "not json", "{\"x\":{\"nested\":1}}", "{\"1bad\":1}"))
            assertThatThrownBy(() -> audit.record(a, null, "CHAT_SEND", "m", "d", Status.SUCCESS, new Extra(null, bad, null, null, null, null)))
                    .isInstanceOf(GovernanceException.class);
        assertThatThrownBy(() -> audit.record(a, null, "BREAK_GLASS_ACCESS", "c", "d", Status.SUCCESS, new Extra(null, null, null, null, null, null)))
                .isInstanceOf(GovernanceException.class).hasMessageContaining("purpose");
        assertThat(audit.record(a, null, "BREAK_GLASS_ACCESS", "c", "refused", Status.FAILURE, new Extra(null, null, null, null, null, null)).status()).isEqualTo(Status.FAILURE);
        assertThat(audit.record(a, null, "BREAK_GLASS_ACCESS", "c", "granted", Status.SUCCESS, new Extra(null, null, "Synthetic emergency", null, null, null)).extra().purpose())
                .isEqualTo("Synthetic emergency");
    }

    @Test
    void tamperingWithAStructuredFieldIsDetected() {
        var a = admin("ten_u2");
        Entry e = audit.record(a, null, "CHAT_ACK", "m-2", "ack", Status.SUCCESS, new Extra(null, "{\"conversationId\":\"c-1\"}", null, "dev-1", "1.0.0", null));
        audit.record(a, null, "CHAT_HIDE", "m-3", "hide", Status.SUCCESS, new Extra(null, "{\"conversationId\":\"c-1\"}", null, null, null, null));
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        owner.execute("alter table governance.audit_entry disable trigger audit_entry_no_update_delete");
        try {
            for (String col : List.of("after_json = '{\"conversationId\":\"c-2\"}'", "device_id = 'dev-2'", "app_version = '9.9.9'", "purpose = 'x'", "client_time = now()")) {
                owner.update("update governance.audit_entry set " + col + " where tenant_id = 'ten_u2' and id = ?::uuid", e.id());
                var v = audit.verify(a, Chain.TENANT);
                assertThat(v.intact()).as(col).isFalse();
                assertThat(v.firstBrokenSeq()).isEqualTo(e.seq());
                owner.update("update governance.audit_entry set after_json = ?, device_id = 'dev-1', app_version = '1.0.0', purpose = null, client_time = null where tenant_id = 'ten_u2' and id = ?::uuid",
                        e.extra().afterJson(), e.id());
                assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
            }
            // downgrading a v2 row to v1 (to drop its structured fields from the hash) is refused by the shape constraint, and detected anyway
            assertThatThrownBy(() -> owner.update("update governance.audit_entry set hash_version = 1 where tenant_id = 'ten_u2' and id = ?::uuid", e.id())).hasStackTraceContaining("v1_has_no_structured_fields");
        } finally {
            owner.execute("alter table governance.audit_entry enable trigger audit_entry_no_update_delete");
        }
    }

    // ---- vocabulary ---------------------------------------------------------------------------------------------------------
    @Test
    void vocabularyIsCompleteInJavaTheMigrationAndTheDatabase() throws Exception {
        Set<String> required = Set.of("CHAT_CREATE", "CHAT_SEND", "CHAT_ACK", "CHAT_HIDE", "CHAT_MEMBER_ADD", "CHAT_ESCALATE", "CHAT_SAVE_TO_CHART", "CHAT_SHARE_PATIENT_DATA",
                "CHAT_SCREENSHOT_DETECTED", "BREAK_GLASS_ACCESS", "RESULT_ACK", "WORKLIST_START", "WORKLIST_COMPLETE", "WORKLIST_REASSIGN", "LOGIN_FAILED", "ACCOUNT_LOCKED",
                "TOKEN_REUSE_DETECTED", "DEVICE_REGISTER", "DEVICE_REMOVE", "SESSION_SWITCH_USER", "EMERGENCY_BROADCAST", "EMERGENCY_ACK", "HANDOFF_PAIR_REQUEST", "HANDOFF_PAIR_CLAIM",
                "HANDOFF_PAIR_APPROVE", "HANDOFF_PAIR_DENY", "HANDOFF_TRANSFER_SEND", "HANDOFF_TRANSFER_ACCEPT", "DEVICE_LINK_REVOKE", "HANDOFF_LEASE_TAKEOVER", "EXPORT_DATA");
        assertThat(AuditEntries.TENANT_ACTIONS).containsAll(required);
        // the migration list is exactly the Java list (nothing dropped: the previous migration's list is a subset)
        String latest = Files.readString(Path.of("src/main/resources/db/migration/governance/V60810__audit_actions_union_all_branches.sql"));   // integration: the final union rebuild (V60721 + V60770 + V60800)
        String previous = Files.readString(Path.of("src/main/resources/db/migration/governance/V60672__audit_actions_health_id_tags.sql"));
        assertThat(tenantList(latest)).isEqualTo(new TreeSet<>(AuditEntries.TENANT_ACTIONS)).containsAll(tenantList(previous));
        // the database accepts every action and refuses an unknown one
        var a = admin("ten_u3");
        for (String act : new TreeSet<>(AuditEntries.TENANT_ACTIONS))
            audit.record(a, null, act, null, "vocabulary " + act, Status.FAILURE, act.equals("BREAK_GLASS_ACCESS") ? new Extra(null, null, "p", null, null, null) : Extra.NONE);
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        String def = owner.queryForObject("select pg_get_constraintdef(oid) from pg_constraint where conname = 'audit_action_vocabulary'", String.class);
        for (String act : AuditEntries.TENANT_ACTIONS) assertThat(def).contains("'" + act + "'");
        assertThat(owner.queryForObject("select convalidated from pg_constraint where conname = 'audit_action_vocabulary'", Boolean.class)).isTrue();
    }

    private static Set<String> tenantList(String sql) {
        Matcher m = Pattern.compile("chain = 'tenant' AND action IN \\((.*?)\\)\\)\\s*OR", Pattern.DOTALL).matcher(sql);
        assertThat(m.find()).isTrue();
        Set<String> out = new TreeSet<>();
        for (Matcher q = Pattern.compile("'([A-Z_]+)'").matcher(m.group(1)); q.find(); ) out.add(q.group(1));
        return out;
    }

    // ---- activity -----------------------------------------------------------------------------------------------------------
    @Test
    void activityMergesAuditAndReadsWithCursorAndEnforcesRbac() throws Exception {
        String t = "ten_u4";
        var clin = ctx(t, "clinician", "dr-act", "f1");
        audit.record(clin, "f1", "UPDATE_PATIENT", "pat-a", "Updated patient pat-a", Status.SUCCESS, Extra.NONE);
        reads.recordReads(clin, "f1", "hiv_program_record", List.of("hiv-1"), List.of("pat-a"), false);
        audit.record(clin, "f1", "CHAT_SAVE_TO_CHART", "pat-a", "Saved", Status.SUCCESS, new Extra(null, "{\"messageId\":\"m-1\"}", null, null, null, null));
        reads.recordReads(clin, "f1", "pregnancy_record", List.of("preg-1"), List.of("pat-a"), true);
        audit.record(clin, "f1", "UPDATE_PATIENT", "pat-other", "other", Status.SUCCESS, Extra.NONE);

        // RBAC: admin and auditor read; clinician, patient and others are 403 before any parameter is used
        for (String role : List.of("clinician", "patient", "triage_nurse", "accountant", "saas_admin")) {
            TenantContextHolder.set(ctx(t, role, "x-" + role));
            mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/governance/audit/actors/dr-act/activity?from=garbage")).andExpect(status().isForbidden());
        }
        TenantContextHolder.set(ctx("ten_u9", "admin", "adm"));   // flag OFF
        mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity")).andExpect(status().isNotFound());

        TenantContextHolder.set(ctx(t, "auditor", "aud-1"));
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            String body = mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity?limit=1" + (cursor == null ? "" : "&cursor=" + cursor)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            JsonNode n = JSON.readTree(body);
            for (JsonNode i : n.get("items")) seen.add(i.get("source").asString() + ":" + i.get("action").asString());
            cursor = n.get("nextCursor").isNull() ? null : n.get("nextCursor").asString();
        } while (cursor != null && ++pages < 10);
        assertThat(seen).containsExactly("read:READ_RECORD", "audit:CHAT_SAVE_TO_CHART", "read:READ_RECORD", "audit:UPDATE_PATIENT");
        // filters
        String onlyAudit = mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity?source=audit&action=CHAT_SAVE_TO_CHART")).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(onlyAudit).get("items")).hasSize(1);
        String actor = mvc.perform(get("/api/v1/governance/audit/actors/dr-act/activity?limit=50")).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(actor).get("items")).hasSize(5);
        mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity?cursor=%%%")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/governance/audit/entities/Bad Type/pat-a/activity")).andExpect(status().isNotFound());

        // CSV export: rows + an EXPORT_DATA entry
        long before = owner.queryForObject("select count(*) from governance.audit_entry where tenant_id = ? and action = 'EXPORT_DATA'", Long.class, t);
        var csv = mvc.perform(get("/api/v1/governance/audit/entities/patient/pat-a/activity?format=csv")).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(csv.getContentType()).startsWith("text/csv");
        assertThat(csv.getContentAsString().lines().count()).isEqualTo(5);
        assertThat(owner.queryForObject("select count(*) from governance.audit_entry where tenant_id = ? and action = 'EXPORT_DATA'", Long.class, t)).isEqualTo(before + 1);
        assertThat(owner.queryForObject("select actor_id from governance.audit_entry where tenant_id = ? and action = 'EXPORT_DATA' order by seq desc limit 1", String.class, t)).isEqualTo("aud-1");
        assertThat(AuditActivityService.cell("=HYPERLINK(1)")).startsWith("\"'=");
    }

    // ---- patient access log ---------------------------------------------------------------------------------------------------
    @Test
    void patientAccessLogIsHiddenUntilTheSettingIsOnAndShowsNoStaffIdentity() throws Exception {
        String t = "ten_u5";
        Patient p = patients.register(ctx(t, "admin", "setup"), "f1", new Patient(null, null, null, null, "Synthetic Log", 30, Patient.Gender.FEMALE, "+237600000777", "V", null, null, null,
                null, List.of(), List.of(), null, null, 0));
        portal.link(ctx(t, "admin", "adm"), p.id(), "acct-log");
        reads.recordReads(ctx(t, "clinician", "dr-viewer", "f1"), "f1", "hiv_program_record", List.of("hiv-9"), List.of(p.id()), false);
        TenantContextHolder.set(ctx(t, "patient", "acct-log"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + p.id() + "/access-log")).andExpect(status().isNotFound());   // setting OFF (default)

        // only an admin may switch it on (auditor can read the setting, not change it); If-Match
        TenantContextHolder.set(ctx(t, "auditor", "aud"));
        mvc.perform(get("/api/v1/governance/audit/settings")).andExpect(status().isOk());
        mvc.perform(put("/api/v1/governance/audit/settings").header("If-Match", "0").contentType(MediaType.APPLICATION_JSON).content("{\"patientAccessLogVisible\":true}"))
                .andExpect(status().isForbidden());
        TenantContextHolder.set(ctx(t, "admin", "adm"));
        mvc.perform(put("/api/v1/governance/audit/settings").header("If-Match", "5").contentType(MediaType.APPLICATION_JSON).content("{\"patientAccessLogVisible\":true}"))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/v1/governance/audit/settings").header("If-Match", "0").contentType(MediaType.APPLICATION_JSON).content("{\"patientAccessLogVisible\":true}"))
                .andExpect(status().isOk());

        TenantContextHolder.set(ctx(t, "patient", "acct-log"));
        String body = mvc.perform(get("/api/v1/patient-access/portal/patients/" + p.id() + "/access-log")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode items = JSON.readTree(body).get("items");
        assertThat(items).isNotEmpty();
        assertThat(items.get(0).get("role").asString()).isEqualTo("clinician");
        assertThat(body).doesNotContain("dr-viewer");
        // another patient's record, and staff, are refused
        mvc.perform(get("/api/v1/patient-access/portal/patients/not-mine/access-log")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx(t, "clinician", "dr-viewer"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + p.id() + "/access-log")).andExpect(status().isForbidden());
    }

    // ---- telemetry --------------------------------------------------------------------------------------------------------------
    @Test
    void telemetryIsStrictOwnDeviceOnlyRateLimitedAndStaysOutOfTheChain() throws Exception {
        String t = "ten_u6";
        owner.update("insert into platform.push_device (tenant_id, actor_id, device_id, platform, push_token, registered_at, updated_at) values (?, 'dr-tel', 'dev-tel', 'android', "
                + "'ExponentPushToken[abcdefghijklmnop]', now(), now())", t);
        var a = admin(t);
        audit.record(a, null, "LOGIN", null, "seed", null);
        long chain = owner.queryForObject("select count(*) from governance.audit_entry where tenant_id = ?", Long.class, t);
        TenantContextHolder.set(ctx(t, "clinician", "dr-tel", "f1"));
        mvc.perform(post("/api/v1/platform/my-telemetry").header("Idempotency-Key", "k1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventType\":\"ota_applied\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\",\"updateId\":\"0f1e2d3c-aaaa-bbbb-cccc-123456789abc\",\"runtimeVersion\":\"1.4\",\"channel\":\"production\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/platform/my-telemetry").header("Idempotency-Key", "k1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventType\":\"ota_applied\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\",\"updateId\":\"0f1e2d3c-aaaa-bbbb-cccc-123456789abc\",\"runtimeVersion\":\"1.4\",\"channel\":\"production\"}"))
                .andExpect(status().isOk());   // replay
        assertThat(owner.queryForObject("select count(*) from governance.audit_entry where tenant_id = ?", Long.class, t)).isEqualTo(chain);   // NOT in the chain
        assertThat(owner.queryForObject("select source from platform.client_telemetry where tenant_id = ?", String.class, t)).isEqualTo("client");
        // strict schema: free text, unknown fields, fields of another type, missing ota fields, someone else's device
        for (String bad : List.of("{\"eventType\":\"app_version\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\",\"note\":\"hello\"}",
                "{\"eventType\":\"app_version\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0 beta with spaces\"}",
                "{\"eventType\":\"push_opened\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\",\"channel\":\"production\"}",
                "{\"eventType\":\"ota_applied\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\"}",
                "{\"eventType\":\"crash\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\"}",
                "{\"eventType\":\"app_version\",\"deviceId\":\"dev-tel\",\"appVersion\":1}"))
            mvc.perform(post("/api/v1/platform/my-telemetry").header("Idempotency-Key", "kb-" + bad.hashCode()).contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/platform/my-telemetry").header("Idempotency-Key", "k3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventType\":\"app_version\",\"deviceId\":\"someone-elses\",\"appVersion\":\"1.4.0\"}")).andExpect(status().isNotFound());
        // rate limited per actor (capacity 8 in this test, already spent: the non-string body is refused by the controller before the limiter)
        mvc.perform(post("/api/v1/platform/my-telemetry").header("Idempotency-Key", "k4").contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventType\":\"app_version\",\"deviceId\":\"dev-tel\",\"appVersion\":\"1.4.0\"}")).andExpect(status().isTooManyRequests());
        // a role outside the list is refused before the body is read
        TenantContextHolder.set(ctx(t, "fhir_partner", "fp"));
        mvc.perform(post("/api/v1/platform/my-telemetry").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
    }

    @Test
    void aScreenshotDetectedIsTelemetryPlusOneChainedAuditEntry() {
        String t = "ten_u7";
        owner.update("insert into platform.push_device (tenant_id, actor_id, device_id, platform, push_token, registered_at, updated_at) values (?, 'rn-shot', 'dev-shot', 'ios', "
                + "'ExponentPushToken[abcdefghijklmnop]', now(), now())", t);
        var rn = ctx(t, "triage_nurse", "rn-shot", "f1");
        telemetry.record(rn, Map.of("eventType", "screenshot_detected", "deviceId", "dev-shot", "appVersion", "1.4.0", "screen", "health-chat/conversation", "conversationId", "conv-77",
                "platform", "ios"), "s1");
        Map<String, Object> row = owner.queryForMap("select action, entity_id, device_id, app_version, after_json, hash_version from governance.audit_entry where tenant_id = ? and action = 'CHAT_SCREENSHOT_DETECTED'", t);
        assertThat(row.get("entity_id")).isEqualTo("conv-77");
        assertThat(row.get("device_id")).isEqualTo("dev-shot");
        assertThat(((Number) row.get("hash_version")).intValue()).isEqualTo(2);
        assertThat(audit.verify(admin(t), Chain.TENANT).intact()).isTrue();
        assertThatThrownBy(() -> telemetry.record(rn, Map.of("eventType", "screenshot_detected", "deviceId", "dev-shot", "appVersion", "1.4.0"), "s2")).isInstanceOf(Failure.class);
    }

    // ---- scheduled verify + anchor ----------------------------------------------------------------------------------------------
    @Test
    void theDailyJobVerifiesRecordsAnHmacAnchorAndABrokenChainAlertsAdmins() {
        String t = "ten_u8";
        var a = admin(t);
        audit.record(a, null, "LOGIN", null, "one", null);
        audit.record(a, null, "CHAT_SEND", "m", "two", Status.SUCCESS, new Extra(null, "{\"x\":1}", null, null, null, null));
        byte[] key = "0123456789abcdef0123456789abcdef".getBytes();
        var log = new JdbcAuditVerificationLog(tx, app);
        var job = new AuditChainVerifyJob(audit, log, null, Clock.systemUTC(), Duration.ZERO).withAnchorKey(key, "k1");
        TenantContext sys = new TenantContext(t, Set.of("*"), "system:jobs", Set.of(), false);
        assertThat(job.run(sys)).isEqualTo(2);
        List<AuditRepository.Anchor> anchors = tx.execute(sys, () -> new JdbcAuditRepository(app).anchors(t, Chain.TENANT, 5));
        assertThat(anchors).hasSize(1);
        AuditRepository.Anchor an = anchors.get(0);
        assertThat(an.lastSeq()).isEqualTo(2);
        assertThat(an.hmac()).isEqualTo(AuditService.anchorMac(key, t, Chain.TENANT, an.day(), new AuditRepository.Head(an.lastSeq(), an.lastHash())));
        assertThat(an.hmac()).isNotEqualTo(AuditService.anchorMac("ffffffffffffffffffffffffffffffff".getBytes(), t, Chain.TENANT, an.day(), new AuditRepository.Head(an.lastSeq(), an.lastHash())));
        assertThat(an.day()).isEqualTo(LocalDate.now(java.time.ZoneOffset.UTC));
        // second run the same day: one anchor per day; anchors are append-only
        job.run(sys);
        assertThat(owner.queryForObject("select count(*) from governance.audit_chain_anchor where tenant_id = ? and chain = 'tenant'", Long.class, t)).isEqualTo(1);
        assertThatThrownBy(() -> owner.update("update governance.audit_chain_anchor set hmac = repeat('0', 64) where tenant_id = ?", t)).hasStackTraceContaining("append-only");
        // break the chain: the job records BROKEN, and the notification source turns it into an admin alert
        owner.execute("alter table governance.audit_entry disable trigger audit_entry_no_update_delete");
        try {
            owner.update("update governance.audit_entry set details = 'forged' where tenant_id = ? and seq = 1", t);
        } finally {
            owner.execute("alter table governance.audit_entry enable trigger audit_entry_no_update_delete");
        }
        job.run(sys);
        assertThat(owner.queryForObject("select count(*) from platform.audit_chain_verifications where tenant_id = ? and outcome = 'broken'", Long.class, t)).isEqualTo(1);
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, status, facility_ids, created_at, created_by, updated_at, updated_by) values (?, 'adm-alert', 'active', array['*'], now(), 'setup', now(), 'setup')", t);
        var items = tx.execute(sys, () -> new com.opeshealth.platform.infrastructure.push.JdbcNotificationSources(app).after(t, "audit_chain", null, null, 10, Instant.now()));
        assertThat(items).hasSize(1);
        assertThat(items.get(0).signals().get(0).messageKey()).isEqualTo("audit.chain_broken");
    }

    // ---- Keycloak import (fake source) --------------------------------------------------------------------------------------------
    @Test
    void keycloakEventsMapToSignInActions() {
        Instant at = Instant.parse("2026-11-20T08:00:00Z");
        assertThat(IdentityEventImport.map(new IdentityEventSource.LoginEvent("e1", at, "LOGIN_ERROR", "u1", "s", "opes-web", "invalid_user_credentials", Map.of())).orElseThrow().action())
                .isEqualTo("LOGIN_FAILED");
        assertThat(IdentityEventImport.map(new IdentityEventSource.LoginEvent("e2", at, "LOGIN_ERROR", "u1", "s", "opes-web", "user_temporarily_disabled", Map.of())).orElseThrow().action())
                .isEqualTo("ACCOUNT_LOCKED");
        assertThat(IdentityEventImport.map(new IdentityEventSource.LoginEvent("e3", at, "REFRESH_TOKEN_ERROR", "u1", "s", "opes-web", "invalid_token", Map.of("reason", "Maximum allowed refresh token reuse exceeded")))
                .orElseThrow().action()).isEqualTo("TOKEN_REUSE_DETECTED");
        assertThat(IdentityEventImport.map(new IdentityEventSource.LoginEvent("e4", at, "LOGIN_ERROR", null, "s", "opes-web", "user_not_found", Map.of()))).isEmpty();   // no user: not attributable
        assertThat(IdentityEventImport.map(new IdentityEventSource.LoginEvent("e5", at, "LOGIN", "u1", "s", "opes-web", null, Map.of()))).isEmpty();
        assertThat(IdentityEventImport.map(new IdentityEventSource.AdminEvent("a1", at, "UPDATE", "USER", "users/u1", "{\"enabled\":false}")).orElseThrow().action()).isEqualTo("ACCOUNT_LOCKED");
        assertThat(IdentityEventImport.map(new IdentityEventSource.AdminEvent("a2", at, "UPDATE", "USER", "users/u1", "{\"enabled\":true}"))).isEmpty();
    }

    @Test
    void theImportWritesEachEventOnceForMembersOnly() {
        String t = "ten_u10";
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, status, facility_ids, created_at, created_by, updated_at, updated_by) values (?, 'kc-user-1', 'active', array['*'], now(), 'setup', now(), 'setup')", t);
        Instant now = Instant.now();
        List<IdentityEventSource.LoginEvent> events = List.of(
                new IdentityEventSource.LoginEvent("ev-1", now.minusSeconds(30), "LOGIN_ERROR", "kc-user-1", "s1", "opes-web", "invalid_user_credentials", Map.of()),
                new IdentityEventSource.LoginEvent("ev-2", now.minusSeconds(20), "LOGIN_ERROR", "kc-user-1", "s1", "opes-web", "user_temporarily_disabled", Map.of()),
                new IdentityEventSource.LoginEvent("ev-3", now.minusSeconds(10), "LOGIN_ERROR", "kc-other-tenant", "s2", "opes-web", "invalid_user_credentials", Map.of()));
        IdentityEventSource fake = new IdentityEventSource() {
            public List<LoginEvent> loginEvents(Instant from, int max) { return events.stream().filter(e -> !e.time().isBefore(from)).toList(); }
            public List<AdminEvent> adminEvents(Instant from, int max) { return List.of(); }
        };
        var job = new IdentityEventImport(tx, app, audit, fake, Clock.systemUTC(), Duration.ofHours(1), 100);
        TenantContext sys = new TenantContext(t, Set.of("*"), "system:jobs", Set.of(), false);
        assertThat(job.run(sys)).isEqualTo(2);
        assertThat(job.run(sys)).isEqualTo(0);   // ledger + cursor: no duplicates
        List<Map<String, Object>> rows = owner.queryForList("select action, actor_id, status from governance.audit_entry where tenant_id = ? order by seq", t);
        assertThat(rows).extracting(r -> r.get("action") + "|" + r.get("actor_id") + "|" + r.get("status")).containsExactly("LOGIN_FAILED|kc-user-1|failure", "ACCOUNT_LOCKED|kc-user-1|failure");
        assertThat(audit.verify(admin(t), Chain.TENANT).intact()).isTrue();
    }
}
