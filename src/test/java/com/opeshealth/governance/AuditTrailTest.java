package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.AuditLogEntriesController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.api.PlatformAuditEntriesController;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import tools.jackson.databind.json.JsonMapper;

/** The audit trail on real PostgreSQL as the NOBYPASSRLS app role: append-only, hash chain + tamper detection, RLS read and write isolation, roles, facility scope, HTTP. */
class AuditTrailTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static AuditService audit;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(AuditTrailTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE au_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_a' || g, 'A' || g FROM generate_series(1, 12) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_a9','api.governance',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("au_login", "postgres"), "au_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new AuditLogEntriesController(audit, flags), new PlatformAuditEntriesController(audit, flags)).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin", "*"); }
    private static GovernanceException fail(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e; }
        throw new AssertionError("expected GovernanceException");
    }

    // ---- hash chain: known answer + mutation ------------------------------------------------------------------------------
    @Test
    void hashMatchesAnIndependentSha256KnownAnswer() {
        Entry e = AuditEntries.seal("00000000-0000-0000-0000-000000000001", Chain.TENANT, 1, Instant.parse("2026-01-02T03:04:05.123456Z"), "f1", null, "u-admin", "admin", "CREATE_PATIENT", "p-1",
                "Registered patient", Status.SUCCESS, null, AuditEntries.GENESIS_HASH);
        // computed independently with Python hashlib over the documented canonical form
        assertThat(e.entryHash()).isEqualTo("d0b579079920ab1653352dbc6d07afe7d589d857108457c9c39212a0bb10af78");
        assertThat(e.expectedHash()).isEqualTo(e.entryHash());
    }

    @Test
    void everyFieldAndThePreviousHashChangeTheHash() {
        Instant at = Instant.parse("2026-01-02T03:04:05.123456Z");
        String base = AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH).entryHash();
        List<Entry> mutants = List.of(
                AuditEntries.seal("j", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 2, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at.plusNanos(1000), "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f2", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "v", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "clinician", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGOUT", "e", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "x", "d", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "dd", Status.SUCCESS, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.FAILURE, "1.2.3.4", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.5", AuditEntries.GENESIS_HASH),
                AuditEntries.seal("i", Chain.TENANT, 1, at, "f1", null, "u", "admin", "LOGIN", "e", "d", Status.SUCCESS, "1.2.3.4", "1".repeat(64)));
        for (Entry m : mutants) assertThat(m.entryHash()).isNotEqualTo(base);
        // field-injection: moving text between neighbouring fields must not collide
        assertThat(AuditEntries.seal("i", Chain.TENANT, 1, at, null, null, "u", "admin", "LOGIN", "ab", "c", Status.SUCCESS, null, AuditEntries.GENESIS_HASH).entryHash())
                .isNotEqualTo(AuditEntries.seal("i", Chain.TENANT, 1, at, null, null, "u", "admin", "LOGIN", "a", "bc", Status.SUCCESS, null, AuditEntries.GENESIS_HASH).entryHash());
    }

    @Test
    void vocabulariesAreExactlyTheTypeScriptOnes() {
        assertThat(AuditEntries.TENANT_ACTIONS).hasSize(106).contains("HANDLE_WEBSITE_INQUIRY", "APPROVE_ARTICLE_COMMENT", "REJECT_ARTICLE_COMMENT", "NFC_RESOLVE", "ISSUE_HEALTH_ID_TAG", "REVOKE_HEALTH_ID_TAG", "CLOCK_IN_SHIFT", "APPROVE_SHIFT_SWAP", "WITHDRAW_UNAVAILABILITY", "CREATE_PAYROLL_RUN", "SUBMIT_PAYROLL_RUN", "APPROVE_PAYROLL_RUN", "REJECT_PAYROLL_RUN", "PAY_PAYROLL_RUN", "ADD_PAYROLL_ADJUSTMENT", "REMOVE_PAYROLL_ADJUSTMENT", "SUBMIT_PAYSLIP", "APPROVE_PAYSLIP", "REJECT_PAYSLIP", "PAY_PAYSLIP", "LOGIN", "CREATE_CHANGE_REQUEST", "DISPATCH_NOTIFICATION_TEMPLATE", "RETRY_SYNC_OPERATION", "DISCARD_SYNC_OPERATION");
        assertThat(AuditEntries.PLATFORM_ACTIONS).containsExactlyInAnyOrder("FACILITY_PROVISIONED", "CONFIG_UPDATED", "ADMIN_LOGIN", "SUBSCRIPTION_CHANGE", "STATUS_TOGGLED", "CLINICAL_ACCESS",
                "SCHEMA_MIGRATION", "DISPENSATION_AUDIT");
    }

    // ---- service ----------------------------------------------------------------------------------------------------------
    @Test
    void entriesAreChainedAttributedToTheAuthenticatedActorAndVerify() {
        var a = admin("ten_a1");
        var clin = ctx("ten_a1", "clinician", "u-clin", "f1");
        Entry e1 = audit.record(a, null, "LOGIN", null, "User logged in", Status.SUCCESS);
        Entry e2 = audit.record(clin, "f1", "CREATE_PATIENT", "p-1", "Registered patient p-1", null);
        Entry e3 = audit.record(a, null, "IMPORT_DATA", null, "Failed attempt to restore from backup (Invalid format)", Status.FAILURE);
        assertThat(List.of(e1.seq(), e2.seq(), e3.seq())).containsExactly(1L, 2L, 3L);
        assertThat(e1.prevHash()).isEqualTo(AuditEntries.GENESIS_HASH);
        assertThat(e2.prevHash()).isEqualTo(e1.entryHash());
        assertThat(e3.prevHash()).isEqualTo(e2.entryHash());
        assertThat(e2.actorId()).isEqualTo("u-clin");
        assertThat(e2.actorRoles()).isEqualTo("clinician");
        assertThat(e2.status()).isEqualTo(Status.SUCCESS);                       // default as in TypeScript logActivity
        assertThat(e3.status()).isEqualTo(Status.FAILURE);
        var v = audit.verify(a, Chain.TENANT);
        assertThat(v.intact()).isTrue();
        assertThat(v.entries()).isEqualTo(3);
        assertThat(audit.get(a, Chain.TENANT, e2.id())).isEqualTo(e2);
        assertThat(audit.list(a, Chain.TENANT, null, null, "u-clin", null, null, 10).items()).containsExactly(e2);
        assertThat(audit.list(a, Chain.TENANT, "IMPORT_DATA", Status.FAILURE, null, null, null, 10).items()).containsExactly(e3);
        assertThat(audit.list(a, Chain.TENANT, null, null, null, "p-1", null, 10).items()).containsExactly(e2);
    }

    @Test
    void paginationIsNewestFirstAndStable() {
        var a = admin("ten_a2");
        for (int i = 0; i < 5; i++) audit.record(a, null, "LOGIN", null, "login " + i, null);
        var p1 = audit.list(a, Chain.TENANT, null, null, null, null, null, 2);
        assertThat(p1.items()).extracting(Entry::seq).containsExactly(5L, 4L);
        var p2 = audit.list(a, Chain.TENANT, null, null, null, null, p1.nextCursor(), 2);
        assertThat(p2.items()).extracting(Entry::seq).containsExactly(3L, 2L);
        var p3 = audit.list(a, Chain.TENANT, null, null, null, null, p2.nextCursor(), 2);
        assertThat(p3.items()).extracting(Entry::seq).containsExactly(1L);
        assertThat(p3.nextCursor()).isNull();
    }

    @Test
    void invalidEntriesAreRejectedAndNeverWritten() {
        var a = admin("ten_a3");
        assertThat(fail(() -> audit.record(a, null, "NOT_AN_ACTION", null, "x", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.record(a, null, "FACILITY_PROVISIONED", null, "platform action on tenant chain", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.record(a, null, "LOGIN", null, "  ", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.record(a, null, "LOGIN", null, null, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.record(a, null, "LOGIN", null, "x".repeat(1001), null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.record(a, null, "LOGIN", "e".repeat(201), "x", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(audit.verify(a, Chain.TENANT).entries()).isZero();
        // a failed append must not consume a sequence number
        assertThat(audit.record(a, null, "LOGIN", null, "ok", null).seq()).isEqualTo(1L);
    }

    @Test
    void auditRowsJoinTheCallersTransactionAndRollBackWithIt() {
        var a = admin("ten_a4");
        assertThatThrownBy(() -> tx.execute(a, () -> {
            audit.record(a, null, "CREATE_INVOICE", "inv-1", "Created invoice inv-1", null);
            throw new IllegalStateException("business failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(audit.verify(a, Chain.TENANT).entries()).isZero();
        tx.execute(a, () -> { audit.record(a, null, "CREATE_INVOICE", "inv-2", "Created invoice inv-2", null); audit.record(a, null, "RECORD_PAYMENT", "pay-1", "Recorded payment", null); return null; });
        assertThat(audit.verify(a, Chain.TENANT).entries()).isEqualTo(2);
    }

    @Test
    void concurrentAppendsNeverForkTheChain() throws Exception {
        var a = admin("ten_a5");
        var pool = Executors.newFixedThreadPool(8);
        List<Future<Entry>> fs = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int n = i;
            Callable<Entry> c = () -> audit.record(a, null, "LOGIN", null, "login " + n, null);
            fs.add(pool.submit(c));
        }
        for (var f : fs) f.get();
        pool.shutdown();
        var v = audit.verify(a, Chain.TENANT);
        assertThat(v.intact()).as(String.valueOf(v.reason())).isTrue();
        assertThat(v.entries()).isEqualTo(40);
    }

    @Test
    void rolesAndPlatformSeparation() {
        var a = admin("ten_a6");
        var clin = ctx("ten_a6", "clinician", "u-clin", "*");
        var saas = ctx("ten_a6", "saas_admin", "u-saas", "*");
        audit.record(a, null, "LOGIN", null, "x", null);
        assertThat(fail(() -> audit.list(clin, Chain.TENANT, null, null, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> audit.verify(clin, Chain.TENANT)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> audit.list(saas, Chain.TENANT, null, null, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);   // saas_admin reads platform entries only
        // the platform chain is written by saas_admin only, read by saas_admin only, and is a separate chain
        assertThat(fail(() -> audit.recordPlatform(a, "STATUS_TOGGLED", "f1", "Hospital", "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        Entry p1 = audit.recordPlatform(saas, "STATUS_TOGGLED", "fac-1", "Hospital X", "Facility operational status transitioned");
        assertThat(p1.seq()).isEqualTo(1L);
        assertThat(p1.chain()).isEqualTo(Chain.PLATFORM);
        assertThat(p1.actorId()).isEqualTo("u-saas");
        assertThat(fail(() -> audit.recordPlatform(saas, "LOGIN", null, null, "tenant action on platform chain")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> audit.list(a, Chain.PLATFORM, null, null, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(audit.list(saas, Chain.PLATFORM, null, null, null, null, null, 10).items()).containsExactly(p1);
        assertThat(audit.list(a, Chain.TENANT, null, null, null, null, null, 10).items()).hasSize(1);                                  // platform entries are not in the tenant list
        assertThat(audit.verify(saas, Chain.PLATFORM).intact()).isTrue();
        assertThat(fail(() -> audit.get(saas, Chain.PLATFORM, "not-a-uuid")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void facilityScopeLimitsReadsAndVerificationNeedsEveryFacility() {
        var all = admin("ten_a7");
        var f1 = ctx("ten_a7", "admin", "u-f1", "f1");
        audit.record(all, null, "LOGIN", null, "org wide", null);
        Entry in1 = audit.record(all, "f1", "CREATE_PATIENT", "p1", "f1 patient", null);
        Entry in2 = audit.record(all, "f2", "CREATE_PATIENT", "p2", "f2 patient", null);
        assertThat(audit.list(f1, Chain.TENANT, null, null, null, null, null, 10).items()).extracting(Entry::details).containsExactlyInAnyOrder("org wide", "f1 patient");
        assertThat(audit.get(f1, Chain.TENANT, in1.id())).isEqualTo(in1);
        assertThat(fail(() -> audit.get(f1, Chain.TENANT, in2.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> audit.verify(f1, Chain.TENANT)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> audit.record(f1, "f2", "CREATE_PATIENT", "p3", "not my facility", null)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    // ---- database guarantees ----------------------------------------------------------------------------------------------
    @Test
    void rowsCanNeverBeUpdatedDeletedOrTruncatedEvenByTheOwner() {
        var a = admin("ten_a8");
        audit.record(a, null, "LOGIN", null, "x", null);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update governance.audit_entry set details = 'edited'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from governance.audit_entry"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> app.execute("truncate governance.audit_entry")).isInstanceOf(Exception.class);
        // the owner (table owner bypasses grants, not triggers)
        assertThatThrownBy(() -> owner.update("update governance.audit_entry set details = 'edited' where tenant_id = 'ten_a8'")).rootCause().hasMessageContaining("append-only");
        assertThatThrownBy(() -> owner.update("delete from governance.audit_entry where tenant_id = 'ten_a8'")).rootCause().hasMessageContaining("append-only");
        assertThatThrownBy(() -> owner.execute("truncate governance.audit_entry")).rootCause().hasMessageContaining("append-only");
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
    }

    @Test
    void tamperingIsDetected() {
        var a = admin("ten_a10");
        Entry e1 = audit.record(a, null, "LOGIN", null, "one", null);
        audit.record(a, null, "LOGIN", null, "two", null);
        Entry e3 = audit.record(a, null, "LOGIN", null, "three", null);
        owner.execute("alter table governance.audit_entry disable trigger audit_entry_no_update_delete");
        try {
            // 1. edit a row's content
            owner.update("update governance.audit_entry set details = 'forged' where tenant_id = 'ten_a10' and id = ?::uuid", e1.id());
            var v = audit.verify(a, Chain.TENANT);
            assertThat(v.intact()).isFalse();
            assertThat(v.firstBrokenSeq()).isEqualTo(1L);
            owner.update("update governance.audit_entry set details = 'one' where tenant_id = 'ten_a10' and id = ?::uuid", e1.id());
            assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
            // 2. delete the last row (head no longer matches)
            owner.update("delete from governance.audit_entry where tenant_id = 'ten_a10' and id = ?::uuid", e3.id());
            var tail = audit.verify(a, Chain.TENANT);
            assertThat(tail.intact()).isFalse();
            assertThat(tail.reason()).contains("head");
            // 3. delete a middle row (gap)
            owner.update("update governance.audit_chain_head set last_seq = 3, last_hash = ? where tenant_id = 'ten_a10'", e3.entryHash());
            owner.update("delete from governance.audit_entry where tenant_id = 'ten_a10' and seq = 2");
            assertThat(audit.verify(a, Chain.TENANT).intact()).isFalse();
        } finally {
            owner.execute("alter table governance.audit_entry enable trigger audit_entry_no_update_delete");
        }
    }

    @Test
    void tenantsAreIsolatedOnReadAndWriteAndChainsAreIndependent() {
        var a = admin("ten_a11");
        var b = admin("ten_a12");
        Entry ea = audit.record(a, null, "LOGIN", null, "a", null);
        Entry eb = audit.record(b, null, "LOGIN", null, "b", null);
        assertThat(ea.seq()).isEqualTo(1L);
        assertThat(eb.seq()).isEqualTo(1L);
        assertThat(audit.list(a, Chain.TENANT, null, null, null, null, null, 10).items()).containsExactly(ea);
        assertThat(fail(() -> audit.get(a, Chain.TENANT, eb.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat((int) tx.execute(a, () -> app.queryForObject("select count(*) from governance.audit_entry", Integer.class))).isEqualTo(1);
        // WRITE isolation: tenant A's session cannot insert a row or move the head for tenant B
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into governance.audit_entry (tenant_id, id, chain, seq, occurred_at, actor_id, actor_roles, action, details, status, prev_hash, entry_hash) "
                + "values ('ten_a12', gen_random_uuid(), 'tenant', 99, now(), 'x', 'admin', 'LOGIN', 'forged', 'success', repeat('0',64), repeat('0',64))"))).isInstanceOf(Exception.class);
        assertThat((int) tx.execute(a, () -> app.update("update governance.audit_chain_head set last_seq = 50 where tenant_id = 'ten_a12'"))).isZero();
        assertThat(audit.verify(b, Chain.TENANT).intact()).isTrue();
    }

    // ---- HTTP -------------------------------------------------------------------------------------------------------------
    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    @Test
    void httpIsReadOnlyFlagGatedAndRoleChecked() throws Exception {
        as("ten_a1", "admin", "*");
        mvc.perform(get("/api/v1/governance/audit-log-entries")).andExpect(status().isNotFound());                                  // flag api.governance OFF
        var a = new TenantContext("ten_a9", Set.of("*"), "u-admin", Set.of("admin"), false);
        TenantContextHolder.set(a);
        Entry e = audit.record(a, null, "LOGIN", null, "User logged in", null);
        var res = mvc.perform(get("/api/v1/governance/audit-log-entries")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode list = JSON.readTree(res);
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("action").asString()).isEqualTo("LOGIN");
        assertThat(list.get("items").get(0).get("entryHash").asString()).isEqualTo(e.entryHash());
        mvc.perform(get("/api/v1/governance/audit-log-entries/" + e.id())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/governance/audit-log-entries/not-a-uuid")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/governance/audit-log-entries?status=bogus")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/governance/audit-log-entries?cursor=zzz")).andExpect(status().isBadRequest());
        var ver = JSON.readTree(mvc.perform(post("/api/v1/governance/audit-log-entries/verifications")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(ver.get("intact").asBoolean()).isTrue();
        mvc.perform(get("/api/v1/governance/platform-audit-entries")).andExpect(status().isForbidden());                            // admin is not saas_admin
        // the trail cannot be written, edited or deleted over HTTP
        mvc.perform(post("/api/v1/governance/audit-log-entries").contentType("application/json").content("{\"action\":\"LOGIN\"}")).andExpect(status().isMethodNotAllowed());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/governance/audit-log-entries/" + e.id())).andExpect(status().isMethodNotAllowed());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/governance/audit-log-entries/" + e.id()).contentType("application/json").content("{}")).andExpect(status().isMethodNotAllowed());
        as("ten_a9", "clinician", "*");
        mvc.perform(get("/api/v1/governance/audit-log-entries")).andExpect(status().isForbidden());
        as("ten_a9", "saas_admin", "*");
        mvc.perform(get("/api/v1/governance/platform-audit-entries")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/governance/audit-log-entries")).andExpect(status().isForbidden());
    }
}
