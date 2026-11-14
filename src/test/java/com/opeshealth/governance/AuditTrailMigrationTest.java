package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.AuditMigrationController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.application.AuditMigrationService;
import com.opeshealth.governance.application.AuditMigrationService.LegacyAuditLog;
import com.opeshealth.governance.application.AuditMigrationService.LegacyExport;
import com.opeshealth.governance.application.AuditMigrationService.LegacyGlobalAudit;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Legacy audit-trail importer (D212) on real PostgreSQL as the NOBYPASSRLS app role: chain append through the live path, chain verification after import and after
 * a later live append, timestamp order, idempotency, dry run == real run (chain head untouched), rejections without PHI echo, roles, ABAC, RLS, audit row, HTTP.
 * Synthetic data only.
 */
class AuditTrailMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static AuditService audit;
    private static AuditMigrationService importer;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(AuditTrailMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE aum_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 12) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_m12','api.governance',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("aum_login", "postgres"), "aum_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcAuditRepository(app);
        audit = new AuditService(tx, repo, Clock.systemUTC());
        importer = new AuditMigrationService(tx, audit, repo, new OutboxGovernanceEvents(app), new JdbcMigrationRuns(app));
        mvc = MockMvcBuilders.standaloneSetup(new AuditMigrationController(importer, flags)).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, Set<String> roles, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-importer", roles, false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, Set.of("admin"), "*"); }
    private static TenantContext platformAdmin(String tenant) { return ctx(tenant, Set.of("admin", "saas_admin"), "*"); }

    private static LegacyAuditLog log(String id, String ts, String action, String details) {
        return new LegacyAuditLog(id, ts, "usr-7", "Synthetic Clerk", "receptionist", action, "pat-001", details, "10.0.0.1", "success");
    }

    private static LegacyGlobalAudit global(String id, String ts, String facility, String action) {
        return new LegacyGlobalAudit(id, ts, "Synthetic Operator", "SaaS Admin", action, facility, "Synthetic Hospital", "Plan changed", null, "aaaa1234");
    }

    /** Three tenant entries deliberately out of timestamp order, plus two global entries (one for this facility, one platform-wide). */
    private static LegacyExport sample() {
        return new LegacyExport(
                List.of(log("audit-3", "2024-03-01T10:00:00.000Z", "UPDATE_PATIENT", "Edited demographics"),
                        log("audit-1", "2024-01-01T08:00:00.000Z", "LOGIN", "Signed in"),
                        log("audit-2", "2024-02-01T09:00:00.000Z", "CREATE_PATIENT", "Registered")),
                List.of(global("aud-glob-1-1", "2024-01-15T00:00:00.000Z", "fac-1", "SUBSCRIPTION_CHANGE"),
                        global("aud-glob-2-2", "2024-01-16T00:00:00.000Z", null, "SCHEMA_MIGRATION")));
    }

    private static Reconciliation.EntityReport entity(Reconciliation.Report r, String name) {
        return r.entities().stream().filter(e -> e.entity().equals(name)).findFirst().orElseThrow();
    }

    private static Map<String, Object> head(String tenant, String chain) {
        var rows = owner.queryForList("select last_seq, last_hash from governance.audit_chain_head where tenant_id = ? and chain = ?", tenant, chain);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private static int count(String tenant, String sql, Object... args) {
        return tx.execute(admin(tenant), () -> app.queryForObject(sql, Integer.class, args));
    }

    private static GovernanceException fail(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e; }
        throw new AssertionError("expected GovernanceException");
    }

    // ---- chain ------------------------------------------------------------------------------------------------------------
    @Test
    void importAppendsInTimestampOrderThroughTheChainAndStillVerifiesAfterALiveAppend() {
        var a = platformAdmin("ten_m1");
        Entry live = audit.record(a, null, "LOGIN", null, "pre-existing live entry", null);   // the import must append after it, never rewrite it
        var r = importer.run(a, "fac-1", sample(), false);
        assertThat(r.reconciled()).isTrue();
        assertThat(entity(r, "auditLogs").imported()).isEqualTo(3);
        assertThat(entity(r, "globalAuditLogs").imported()).isEqualTo(1);
        assertThat(entity(r, "globalAuditLogs").rejected()).isEqualTo(1);
        assertThat(entity(r, "globalAuditLogs").rejections().get(0).reason()).isEqualTo(AuditMigrationService.NO_TENANT_HOME);

        var page = audit.list(a, Chain.TENANT, null, null, null, null, null, 50).items();
        assertThat(page).hasSize(5);   // the live entry, 3 imported legacy entries and the live IMPORT_DATA marker written by the importing admin (security review of D212)
        List<Entry> asc = new ArrayList<>(page);
        asc.sort(java.util.Comparator.comparingLong(Entry::seq));
        assertThat(asc.get(0)).isEqualTo(live);
        assertThat(asc.subList(1, 4)).extracting(Entry::legacyId).containsExactly("audit-1", "audit-2", "audit-3");
        Entry marker = asc.get(4);
        assertThat(marker.legacy()).isFalse();
        assertThat(marker.action()).isEqualTo("IMPORT_DATA");
        assertThat(marker.actorId()).isEqualTo(a.actorId());   // the REAL authenticated actor, not legacy:<id>
        assertThat(marker.entityId()).isEqualTo(r.runId());
        assertThat(marker.details()).isEqualTo("chain=tenant imported=3 skipped=0 rejected=0");
        Entry first = asc.get(1);
        assertThat(first.occurredAt()).isEqualTo(Instant.parse("2024-01-01T08:00:00Z"));
        assertThat(first.actorId()).isEqualTo("legacy:usr-7");
        assertThat(first.legacyActorName()).isEqualTo("Synthetic Clerk");
        assertThat(first.actorRoles()).isEqualTo("receptionist");
        assertThat(first.facilityId()).isEqualTo("fac-1");
        assertThat(first.ipAddress()).isEqualTo("10.0.0.1");
        assertThat(first.prevHash()).isEqualTo(live.entryHash());
        assertThat(first.entryHash()).isEqualTo(first.expectedHash());
        assertThat(live.legacy()).isFalse();
        assertThat(first.legacy()).isTrue();

        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        assertThat(audit.verify(a, Chain.TENANT).entries()).isEqualTo(5);
        var pv = audit.verify(a, Chain.PLATFORM);
        assertThat(pv.intact()).isTrue();
        assertThat(pv.entries()).isEqualTo(2);   // the imported platform entry + the live SCHEMA_MIGRATION marker of the importing admin

        Entry after = audit.record(a, null, "LOGOUT", null, "live entry after the import", null);
        assertThat(after.seq()).isEqualTo(6);
        assertThat(after.legacyId()).isNull();
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        assertThat(audit.verify(a, Chain.TENANT).entries()).isEqualTo(6);
    }

    @Test
    void unmarkingOrAlteringALegacyRowIsDetectedByVerification() {
        var a = admin("ten_m2");
        importer.run(a, "fac-1", new LegacyExport(List.of(log("audit-1", "2024-01-01T08:00:00Z", "LOGIN", "Signed in")), null), false);
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        owner.execute("alter table governance.audit_entry disable trigger audit_entry_no_update_delete");
        try {
            owner.update("update governance.audit_entry set legacy_id = null, legacy_actor_name = null where tenant_id = 'ten_m2' and actor_id like 'legacy:%'");
            assertThat(audit.verify(a, Chain.TENANT).intact()).isFalse();
            owner.update("update governance.audit_entry set legacy_id = 'audit-1', legacy_actor_name = 'Synthetic Clerk' where tenant_id = 'ten_m2' and actor_id like 'legacy:%'");
            assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
            owner.update("update governance.audit_entry set legacy_actor_name = 'Someone Else' where tenant_id = 'ten_m2' and actor_id like 'legacy:%'");
            assertThat(audit.verify(a, Chain.TENANT).intact()).isFalse();
        } finally {
            owner.update("update governance.audit_entry set legacy_actor_name = 'Synthetic Clerk' where tenant_id = 'ten_m2' and actor_id like 'legacy:%'");
            owner.execute("alter table governance.audit_entry enable trigger audit_entry_no_update_delete");
        }
    }

    // ---- dry run / idempotency ------------------------------------------------------------------------------------------
    @Test
    void dryRunHasTheSameCountsWritesNothingAndLeavesTheChainHeadUnchanged() {
        var a = platformAdmin("ten_m3");
        audit.record(a, null, "LOGIN", null, "live", null);
        var headBefore = head("ten_m3", "tenant");
        var dry = importer.run(a, "fac-1", sample(), true);
        assertThat(head("ten_m3", "tenant")).isEqualTo(headBefore);
        assertThat(head("ten_m3", "platform")).isEmpty();
        assertThat(count("ten_m3", "select count(*) from governance.audit_entry")).isEqualTo(1);
        assertThat(count("ten_m3", "select count(*) from platform.outbox_events where event_type = 'governance.migration.completed'")).isZero();
        var real = importer.run(a, "fac-1", sample(), false);
        for (String e : List.of("auditLogs", "globalAuditLogs")) {
            assertThat(entity(dry, e).source()).isEqualTo(entity(real, e).source());
            assertThat(entity(dry, e).imported()).isEqualTo(entity(real, e).imported());
            assertThat(entity(dry, e).skippedExisting()).isEqualTo(entity(real, e).skippedExisting());
            assertThat(entity(dry, e).rejected()).isEqualTo(entity(real, e).rejected());
            assertThat(entity(dry, e).sourceChecksum()).isEqualTo(entity(real, e).sourceChecksum());
        }
        assertThat(dry.reconciled()).isTrue();
        assertThat(real.reconciled()).isTrue();
        assertThat(count("ten_m3", "select count(*) from platform.outbox_events where event_type = 'governance.migration.completed'")).isEqualTo(1);
        assertThat(count("ten_m3", "select count(*) from platform.migration_run where module = 'governance'")).isEqualTo(2);
    }

    @Test
    void reRunSkipsEveryExistingIdNeverOverwritesAndDoesNotMoveTheChain() {
        var a = platformAdmin("ten_m4");
        importer.run(a, "fac-1", sample(), false);
        var headT = head("ten_m4", "tenant");
        var headP = head("ten_m4", "platform");
        var again = importer.run(a, "fac-1", sample(), false);
        assertThat(entity(again, "auditLogs").imported()).isZero();
        assertThat(entity(again, "auditLogs").skippedExisting()).isEqualTo(3);
        assertThat(entity(again, "globalAuditLogs").skippedExisting()).isEqualTo(1);
        assertThat(again.reconciled()).isTrue();
        assertThat(head("ten_m4", "tenant")).isEqualTo(headT);
        assertThat(head("ten_m4", "platform")).isEqualTo(headP);
        // a changed payload under an existing id is skipped, not overwritten
        var changed = importer.run(a, "fac-1", new LegacyExport(List.of(log("audit-1", "2025-01-01T00:00:00Z", "LOGOUT", "Different")), null), false);
        assertThat(entity(changed, "auditLogs").skippedExisting()).isEqualTo(1);
        assertThat(count("ten_m4", "select count(*) from governance.audit_entry where legacy_id = 'audit-1' and action = 'LOGIN'")).isEqualTo(1);
        // a repeat inside one file is accounted for as skipped
        var dup = importer.run(admin("ten_m5"), "fac-1", new LegacyExport(List.of(log("audit-9", "2024-01-01T00:00:00Z", "LOGIN", "x"), log("audit-9", "2024-01-01T00:00:00Z", "LOGIN", "x")), null), false);
        assertThat(entity(dup, "auditLogs").imported()).isEqualTo(1);
        assertThat(entity(dup, "auditLogs").skippedExisting()).isEqualTo(1);
        assertThat(audit.verify(admin("ten_m5"), Chain.TENANT).intact()).isTrue();
    }

    // ---- rejections --------------------------------------------------------------------------------------------------------
    @Test
    void invalidRecordsAreRejectedWithAReasonThatNeverEchoesTheDetails() {
        var a = admin("ten_m6");
        String phi = "Patient SYNTHETIC-NAME-XYZ diagnosed with condition ";
        var bad = List.of(
                log("audit-a", "2024-01-01T00:00:00Z", "VIEW_RECORD", phi),                                                   // unknown action: rejected, not mapped
                log("audit-b", "2024-01-01T00:00:00Z", "login", phi),                                                         // case differs: rejected
                new LegacyAuditLog("audit-c", "2024-01-01T00:00:00Z", "u", "n", "r", "LOGIN", null, phi, null, "ok"),        // unknown status
                log("audit-d", "yesterday", "LOGIN", phi),
                log("audit-e", "2024-01-01T00:00:00Z", "LOGIN", phi.repeat(30)),                                              // too long
                log("audit-f", "2024-01-01T00:00:00Z", "LOGIN", "  "),
                new LegacyAuditLog("audit-g", "2024-01-01T00:00:00Z", null, "n", "r", "LOGIN", null, phi, null, "success"),
                log("bad id with spaces", "2024-01-01T00:00:00Z", "LOGIN", phi),
                log("audit-ok", "2024-01-01T00:00:00Z", "EXPORT_DATA", "fine"));
        var globals = new ArrayList<LegacyGlobalAudit>();
        globals.add(global("g-1", "2024-01-01T00:00:00Z", "fac-1", "CONFIG_UPDATED"));                                    // admin without saas_admin
        var r = importer.run(a, "fac-1", new LegacyExport(bad, globals), false);
        var e = entity(r, "auditLogs");
        assertThat(e.source()).isEqualTo(9);
        assertThat(e.imported()).isEqualTo(1);
        assertThat(e.rejected()).isEqualTo(8);
        assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
        assertThat(r.reconciled()).isTrue();
        String reasons = e.rejections().toString();
        assertThat(reasons).doesNotContain("SYNTHETIC-NAME-XYZ").doesNotContain("diagnosed").doesNotContain("bad id with spaces");
        assertThat(e.rejections()).extracting(Reconciliation.Rejection::reason).contains("action is not a known AuditAction", "status is not success or failure", "invalid timestamp",
                "details is longer than 1000 characters", "details is required", "userId is required", "invalid id");
        assertThat(entity(r, "globalAuditLogs").rejections().get(0).reason()).contains("saas_admin");
        // a platform action in the tenant list (or vice versa) is unknown there
        var cross = importer.run(platformAdmin("ten_m6"), "fac-1", new LegacyExport(List.of(log("audit-x", "2024-01-01T00:00:00Z", "ADMIN_LOGIN", "x")),
                List.of(global("g-x", "2024-01-01T00:00:00Z", "fac-1", "LOGIN"), global("g-y", "2024-01-01T00:00:00Z", "fac-2", "ADMIN_LOGIN"))), true);
        assertThat(entity(cross, "auditLogs").rejected()).isEqualTo(1);
        assertThat(entity(cross, "globalAuditLogs").rejections()).extracting(Reconciliation.Rejection::reason)
                .containsExactly("actionType is not a known PlatformGlobalAuditEntry actionType", AuditMigrationService.NO_TENANT_HOME);
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
    }

    @Test
    void adminOnlyFacilityRequiredAndCheckedAndOversizeFailsClosed() {
        var ex = sample();
        assertThat(fail(() -> importer.run(ctx("ten_m7", Set.of("clinician"), "*"), "fac-1", ex, true)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> importer.run(ctx("ten_m7", Set.of("saas_admin"), "*"), "fac-1", ex, true)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> importer.run(admin("ten_m7"), null, ex, true)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> importer.run(ctx("ten_m7", Set.of("admin"), "fac-2"), "fac-1", ex, true)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var many = new ArrayList<LegacyAuditLog>();
        for (int i = 0; i <= Reconciliation.MAX_RECORDS; i++) many.add(log("audit-" + i, "2024-01-01T00:00:00Z", "LOGIN", "x"));
        assertThat(fail(() -> importer.run(admin("ten_m7"), "fac-1", new LegacyExport(many, null), true)).kind()).isEqualTo(Kind.INVALID);
        assertThat(count("ten_m7", "select count(*) from platform.migration_run")).isZero();
        assertThat(head("ten_m7", "tenant")).isEmpty();
    }

    // ---- database guarantees -----------------------------------------------------------------------------------------------
    @Test
    void importedRowsAreTenantIsolatedAndStillAppendOnly() {
        var a = admin("ten_m8");
        var b = admin("ten_m9");
        importer.run(a, "fac-1", new LegacyExport(List.of(log("audit-1", "2024-01-01T00:00:00Z", "LOGIN", "Signed in")), null), false);
        // READ isolation
        assertThat(count("ten_m9", "select count(*) from governance.audit_entry")).isZero();
        assertThat(count("ten_m8", "select count(*) from governance.audit_entry where legacy_id is not null")).isEqualTo(1);
        // the same legacy id in another tenant is a different record (imported, not skipped)
        var rb = importer.run(b, "fac-1", new LegacyExport(List.of(log("audit-1", "2024-01-01T00:00:00Z", "LOGIN", "Signed in")), null), false);
        assertThat(entity(rb, "auditLogs").imported()).isEqualTo(1);
        // WRITE isolation: tenant B's session cannot write a legacy row into tenant A or move A's head
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into governance.audit_entry (tenant_id, id, chain, seq, occurred_at, actor_id, actor_roles, action, details, status, prev_hash, entry_hash, legacy_id) "
                + "values ('ten_m8', gen_random_uuid(), 'tenant', 99, now(), 'legacy:x', 'r', 'LOGIN', 'forged', 'success', repeat('0',64), repeat('0',64), 'audit-forged')"))).isInstanceOf(Exception.class);
        assertThat((int) tx.execute(b, () -> app.update("update governance.audit_chain_head set last_seq = 50 where tenant_id = 'ten_m8'"))).isZero();
        // append-only: the app role can neither update nor delete imported rows
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update governance.audit_entry set details = 'edited'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update governance.audit_entry set legacy_id = null"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from governance.audit_entry"))).isInstanceOf(Exception.class);
        assertThat(audit.verify(a, Chain.TENANT).intact()).isTrue();
        assertThat(audit.verify(b, Chain.TENANT).intact()).isTrue();
    }

    @Test
    void everyRunIsAuditedAndTheChecksumReconcilesWithTheReadBack() {
        var a = admin("ten_m10");
        var r = importer.run(a, "fac-1", sample(), false);
        var t = entity(r, "auditLogs");
        assertThat(t.checksumMatch()).isTrue();
        assertThat(t.sourceChecksum()).isEqualTo(t.targetChecksum());
        assertThat(count("ten_m10", "select count(*) from platform.migration_run where module = 'governance' and id = ?", r.runId())).isEqualTo(1);
        // order-independent: the same file shuffled gives the same source checksum
        var dry = importer.run(admin("ten_m11"), "fac-1", new LegacyExport(List.of(sample().auditLogs().get(2), sample().auditLogs().get(0), sample().auditLogs().get(1)), null), true);
        assertThat(entity(dry, "auditLogs").sourceChecksum()).isEqualTo(t.sourceChecksum());
        String payload = owner.queryForObject("select payload::text from platform.outbox_events where tenant_id = 'ten_m10' and event_type = 'governance.migration.completed'", String.class);
        assertThat(payload).contains("\"auditEntries\": 3").doesNotContain("Signed in").doesNotContain("usr-7");
    }

    // ---- HTTP -------------------------------------------------------------------------------------------------------------
    @Test
    void httpIsFlagGatedAdminOnlyAndSupportsDryRun() throws Exception {
        String body = JSON.writeValueAsString(Map.of("facilityId", "fac-1", "dryRun", true, "data", sample()));
        TenantContextHolder.set(admin("ten_m1"));
        mvc.perform(post("/api/v1/governance/migrations/audit-entries").contentType("application/json").content(body)).andExpect(status().isNotFound());   // flag OFF
        TenantContextHolder.set(ctx("ten_m12", Set.of("clinician"), "*"));
        mvc.perform(post("/api/v1/governance/migrations/audit-entries").contentType("application/json").content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_m12"));
        mvc.perform(post("/api/v1/governance/migrations/audit-entries").contentType("application/json").content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.entities.length()").value(2)).andExpect(jsonPath("$.entities[0].imported").value(3));
        assertThat(head("ten_m12", "tenant")).isEmpty();
    }
}
