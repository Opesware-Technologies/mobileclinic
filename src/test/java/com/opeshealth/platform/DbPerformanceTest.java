package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Database performance guard (docs/DB_PERFORMANCE.md). Loads SYNTHETIC volume (4 tenants: 20,000 patients, 50,000 encounters, 20,000 invoices,
 * 100,000 audit entries, 200,000 outbox rows, 100,000 sync rows, ...) into embedded PostgreSQL, binds a tenant as the NOBYPASSRLS application role
 * (so the RLS predicate is part of every plan) and runs EXPLAIN (ANALYZE, BUFFERS) for every hot-path query of the Jdbc repositories. The test fails
 * when a listed hot query reads a large table with a sequential scan, i.e. when an index is dropped or a query stops matching its index.
 * The same run writes target/db-performance-report.md. With -Dopes.perf.before=true the perf_* migrations are left out, to capture the
 * "before" plans (the seq-scan assertion is then skipped).
 */
class DbPerformanceTest {
    /** A table with more estimated rows than this must never be read with a sequential scan by a hot query. */
    private static final long SEQ_SCAN_ROW_LIMIT = 1000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static EmbeddedPostgres pg;
    private static Connection owner;
    private static final Map<String, Long> ROWS = new HashMap<>();
    private static final List<Result> RESULTS = new ArrayList<>();
    private static final boolean BEFORE = Boolean.getBoolean("opes.perf.before");

    record Q(String name, String sql, Object... args) { }

    record Result(Q q, double ms, long sharedHit, long sharedRead, List<String> nodes, List<String> seqScans, boolean tenantInIndexCond) { }

    static final String T = "t1";
    static final String FAC = "f-t1";

    static List<Q> hotQueries() {
        Timestamp ts = Timestamp.from(Instant.now().minusSeconds(86400 * 30));
        String like = "%ab%";
        List<Q> q = new ArrayList<>();
        String facScope = " and (facility_id is null or facility_id in (?))";
        String pat = "select id, full_name, clinic_number, phone, registered_at from patient_access.patient where tenant_id = ?";
        q.add(new Q("patient.directory (default page)", pat + " and archived_at is null" + facScope + " order by registered_at desc, id desc limit 51", T, FAC));
        q.add(new Q("patient.directory (next page, keyset)", pat + " and archived_at is null" + facScope + " and (registered_at, id) < (?, ?) order by registered_at desc, id desc limit 51", T, FAC, ts, "p-t1-2500"));
        q.add(new Q("patient.directory (text search)", pat + " and archived_at is null" + facScope
                + " and (lower(full_name) like ? or lower(clinic_number) like ? or lower(coalesce(national_health_id,'')) like ? or lower(id) like ? or lower(village) like ? or lower(coalesce(health_district,'')) like ? or lower(phone) like ?)"
                + " order by registered_at desc, id desc limit 51", T, FAC, like, like, like, like, like, like, like));
        q.add(new Q("patient.by phone", pat + " and phone = ?", T, "+23760002500"));
        q.add(new Q("patient.clinic number exists", "select count(*) from patient_access.patient where tenant_id = ? and coalesce(facility_id,'') = ? and clinic_number = ?", T, FAC, "CN-2500"));
        q.add(new Q("patient.by national health id", pat + " and national_health_id = ?", T, "INS-2500"));
        String pre = "select id, patient_name, clinic_number, created_at from outpatient_clinical.preconsult where tenant_id = ?";
        q.add(new Q("preconsult.waiting queue", pre + " and status = 'waiting'" + facScope + " order by created_at desc, id desc limit 51", T, FAC));
        q.add(new Q("preconsult.waiting queue (keyset)", pre + " and status = 'waiting'" + facScope + " and (created_at, id) < (?, ?) order by created_at desc, id desc limit 51", T, FAC, ts, "pc-t1-9"));
        q.add(new Q("encounter.of patient", "select id, created_at from outpatient_clinical.encounter where tenant_id = ? and patient_id = ?" + facScope + " order by created_at desc, id desc limit 51", T, "p-t1-2500", FAC));
        String fu = "select id, status, created_at from outpatient_clinical.follow_up where tenant_id = ?";
        q.add(new Q("follow_up.by status", fu + " and status = ?" + facScope + " order by created_at desc, id desc limit 51", T, "pending", FAC));
        q.add(new Q("follow_up.all", fu + facScope + " order by created_at desc, id desc limit 51", T, FAC));
        String lab = "select id, status, requested_at from diagnostics.lab_order where tenant_id = ?";
        q.add(new Q("lab_order.by status", lab + " and status = ?" + facScope + " order by requested_at desc, id desc limit 51", T, "pending", FAC));
        q.add(new Q("lab_order.by patient", lab + " and patient_id = ?" + facScope + " order by requested_at desc, id desc limit 51", T, "p-t1-2500", FAC));
        q.add(new Q("lab_order.all (keyset)", lab + facScope + " and (requested_at, id) < (?, ?) order by requested_at desc, id desc limit 51", T, FAC, ts, "lo-t1-9"));
        String stock = "select id, name, expiry_date, on_hand from orders_medication.stock_lot where tenant_id = ?";
        q.add(new Q("stock_lot.FEFO", stock + facScope + " order by expiry_date, id limit 51", T, FAC));
        q.add(new Q("stock_lot.FEFO (keyset)", stock + facScope + " and (expiry_date, id) > (?::date, ?) order by expiry_date, id limit 51", T, FAC, "2027-06-01", "sl-t1-9"));
        q.add(new Q("stock_lot.by name", stock + facScope + " order by lower(name), id limit 51", T, FAC));
        q.add(new Q("stock_movement.of lot", "select id from orders_medication.stock_movement where tenant_id = ? and lot_id = ? order by id desc limit 51", T, "sl-t1-9"));
        String inv = "select id, status, issued_at, balance_due from revenue_cycle.invoice where tenant_id = ?";
        q.add(new Q("invoice.by patient", inv + " and patient_id = ?" + facScope + " order by issued_at desc, id desc limit 51", T, "p-t1-2500", FAC));
        q.add(new Q("invoice.by status", inv + " and status = ?" + facScope + " order by issued_at desc, id desc limit 51", T, "unpaid", FAC));
        q.add(new Q("invoice.all (keyset)", inv + facScope + " and (issued_at, id) < (?, ?) order by issued_at desc, id desc limit 51", T, FAC, ts, "inv-t1-9"));
        q.add(new Q("outbox.unpublished fetch (relay)", "select event_id::text, event_type, payload::text from platform.outbox_events where published_at is null order by occurred_at limit 100 for update skip locked"));
        q.add(new Q("outbox.after cursor by event type", "select event_id::text, occurred_at from platform.outbox_events where tenant_id = ? and event_type = ? and (occurred_at, event_id::text) > (?, ?) order by occurred_at, event_id limit 100", T, "patient.registered", ts, "00000000-0000-0000-0000-000000000000"));
        q.add(new Q("outbox.after cursor (webhook feed)", "select event_id::text, occurred_at from platform.outbox_events where tenant_id = ? and (occurred_at, event_id::text) > (?, ?) and occurred_at <= ? order by occurred_at, event_id limit 100", T, ts, "00000000-0000-0000-0000-000000000000", Timestamp.from(Instant.now())));
        q.add(new Q("sync.pull by cursor", "select entity, record_id, facility_id, version, deleted, payload::text, server_seq from platform.sync_records where server_seq > ? order by server_seq limit 500", 60000L));
        q.add(new Q("audit.page (newest first)", "select seq, action from governance.audit_entry where tenant_id = ? and chain = ? order by seq desc limit 51", T, "tenant"));
        q.add(new Q("audit.page by actor", "select seq, action from governance.audit_entry where tenant_id = ? and chain = ? and actor_id = ? and seq < ? order by seq desc limit 51", T, "tenant", "actor-3", 20000L));
        q.add(new Q("audit.chain scan/verify", "select seq, prev_hash, entry_hash from governance.audit_entry where tenant_id = ? and chain = ? and seq > ? order by seq asc limit 1000", T, "tenant", 10000L));
        q.add(new Q("audit.by entity", "select seq from governance.audit_entry where tenant_id = ? and entity_id = ? order by seq desc limit 51", T, "entity-77"));
        q.add(new Q("idempotency.lookup", "select request_hash, response_body->>'id' from platform.idempotency_keys where tenant_id = ? and idempotency_key = ?", T, "key-5000"));
        q.add(new Q("webhook_delivery.pick-up due", "select d.id from platform.webhook_deliveries d join platform.webhook_subscriptions s on s.tenant_id = d.tenant_id and s.id = d.subscription_id where d.tenant_id = ? and d.status in ('pending', 'retrying') and d.next_attempt_at <= ? and s.status = 'active' order by d.next_attempt_at, d.id limit 50 for update of d skip locked", T, Timestamp.from(Instant.now())));
        q.add(new Q("webhook_delivery.list", "select id from platform.webhook_deliveries where tenant_id = ? order by created_at desc, id desc limit 51", T));
        q.add(new Q("roles.list", "select role_key, name from platform.roles order by sort_order, role_key"));
        q.add(new Q("role_permissions.list", "select role_key, permission_code, allowed from platform.role_permissions order by role_key, permission_code"));
        q.add(new Q("role_assignment.roles of subject", "select role_key from (select distinct on (role_key) role_key, action from platform.role_assignment_events where subject_id = ? order by role_key, seq desc) x where action = 'grant' order by role_key", "u-t1-7"));
        q.add(new Q("user_membership.per-request lookup", "select subject_id, status, facility_ids from platform.user_memberships where subject_id = ?", "u-t1-7"));
        q.add(new Q("tenant.ai flag", "select ai_enabled from platform.tenants where tenant_id = ?", T));
        return q;
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        File root = new File(DbPerformanceTest.class.getResource("/db/migration").toURI());
        Path tmp = BEFORE ? Files.createTempDirectory("mig-before") : null;
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) {
            if (!BEFORE) { locations.add("classpath:db/migration/" + d.getName()); continue; }
            Path dst = Files.createDirectories(tmp.resolve(d.getName()));
            for (File f : Objects.requireNonNull(d.listFiles()))
                if (!f.getName().contains("__perf_")) Files.copy(f.toPath(), dst.resolve(f.getName()), StandardCopyOption.REPLACE_EXISTING);
            locations.add("filesystem:" + dst);
        }
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = pg.getPostgresDatabase().getConnection();
        load();
        exec("analyze");
        try (ResultSet rs = owner.createStatement().executeQuery("select n.nspname || '.' || c.relname, c.reltuples::bigint from pg_class c join pg_namespace n on n.oid = c.relnamespace where c.relkind = 'r'")) {
            while (rs.next()) ROWS.put(rs.getString(1), rs.getLong(2));
        }
        for (Q q : hotQueries()) RESULTS.add(run(q));
    }

    @AfterAll
    static void stop() throws Exception {
        StringBuilder md = new StringBuilder("# DB performance report (" + (BEFORE ? "BEFORE perf_* indexes" : "AFTER perf_* indexes") + ")\n\n| query | ms | shared hit | shared read | plan nodes | seq scans |\n|---|---|---|---|---|---|\n");
        for (Result r : RESULTS)
            md.append("| ").append(r.q.name).append(" | ").append(String.format("%.2f", r.ms)).append(" | ").append(r.sharedHit).append(" | ").append(r.sharedRead).append(" | ")
              .append(String.join(" > ", r.nodes)).append(" | ").append(r.seqScans.isEmpty() ? "-" : String.join(", ", r.seqScans)).append(" |\n");
        Path out = Path.of("target", BEFORE ? "db-performance-before.md" : "db-performance-report.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, md.toString());
        owner.close();
        pg.close();
    }

    private static void exec(String sql) throws Exception { try (Statement s = owner.createStatement()) { s.execute(sql); } }

    /** 4 tenants x synthetic rows, generated with generate_series (never real data). The owner is a superuser: FK triggers are skipped and RLS does not apply. */
    private static void load() throws Exception {
        exec("set session_replication_role = replica");
        exec("insert into platform.tenants (tenant_id, display_name) select 't' || n, 'Synthetic clinic ' || n from generate_series(1, 4) n");
        exec("create temp table tn as select 't' || n as t from generate_series(1, 4) n");
        exec("insert into patient_access.patient (tenant_id, id, facility_id, clinic_number, national_health_id, full_name, age_years, gender, phone, village, registered_at, archived_at, archived_by) "
                + "select t, 'p-' || t || '-' || g, case when g % 10 = 0 then null else 'f-' || t end, 'CN-' || g, case when g % 3 = 0 then 'INS-' || g end, "
                + "'Name ' || md5(g::text) || ' ' || md5((g * 7)::text), (g % 90)::smallint, (array['male','female','other'])[1 + g % 3], '+2376' || lpad(g::text, 7, '0'), 'village ' || g % 50, "
                + "now() - (g || ' minutes')::interval, case when g % 50 = 0 then now() end, case when g % 50 = 0 then 'seed' end from tn, generate_series(1, 5000) g");
        exec("insert into outpatient_clinical.preconsult (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, reason_for_visit, duration_value, duration_unit, took_prior_medication, pain_score, triage_acuity, status, closed_by_encounter_id, created_by, created_at) "
                + "select t, 'pc-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, 'CN-' || (1 + g % 5000), 'fever', 2, 'days', false, 3, 'routine', "
                + "case when g % 50 = 0 then 'waiting' else 'completed' end, case when g % 50 = 0 then null else 'e-' || g end, 'seed', now() - (g || ' minutes')::interval from tn, generate_series(1, 5000) g");
        exec("insert into outpatient_clinical.encounter (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, clinician_actor_id, clinician_name, clinician_role, encounter_date, chief_complaint, examination_notes, primary_diagnosis, follow_up_required, created_at) "
                + "select t, 'e-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, 'CN-' || (1 + g % 5000), 'actor', 'Dr Seed', 'doctor', current_date - (g % 300), 'cough', 'notes', 'dx', false, now() - (g || ' minutes')::interval "
                + "from tn, generate_series(1, 12500) g");
        exec("insert into outpatient_clinical.follow_up (tenant_id, id, facility_id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status, created_at) "
                + "select t, 'fu-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, '+237600', 'e-' || g, 'encounter', current_date + (g % 30), 'review', 'staff', "
                + "(array['pending','contacted','resolved','requires_visit'])[case when g % 20 = 0 then 1 else 3 end], now() - (g || ' minutes')::interval from tn, generate_series(1, 2500) g");
        exec("insert into diagnostics.lab_order (tenant_id, id, facility_id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, requested_by, requested_by_actor, requested_at, status, completed_at, verified_by_actor) "
                + "select t, 'lo-' || t || '-' || g, 'f-' || t, 'ACC-' || g, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, 'CN-' || (1 + g % 5000), 'hematology', 'FBC', 'blood', "
                + "case when g % 25 = 0 then 'pending_collection' else 'completed' end, 'routine', 'Dr Seed', 'actor', now() - (g || ' minutes')::interval, "
                + "case when g % 25 = 0 then 'pending' else 'completed' end, case when g % 25 = 0 then null else now() end, case when g % 25 = 0 then null else 'actor' end from tn, generate_series(1, 5000) g");
        exec("insert into orders_medication.stock_lot (tenant_id, id, facility_id, name, generic_name, category, form, unit, min_threshold, batch_number, expiry_date, on_hand) "
                + "select t, 'sl-' || t || '-' || g, 'f-' || t, 'Drug ' || (g % 400), 'generic', 'antibiotic', 'tablet', 'tab', 10, 'B' || g, current_date + (g % 700), 100 from tn, generate_series(1, 2000) g");
        exec("insert into orders_medication.stock_movement (tenant_id, lot_id, facility_id, kind, quantity, balance_after, actor) "
                + "select t, 'sl-' || t || '-' || (1 + g % 2000), 'f-' || t, 'receipt', 5, 100, 'seed' from tn, generate_series(1, 5000) g");
        exec("insert into revenue_cycle.invoice (tenant_id, id, facility_id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor) "
                + "select t, 'inv-' || t || '-' || g, 'f-' || t, 'INV-' || g, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, now() - (g || ' minutes')::interval, current_date, "
                + "case when g % 10 = 0 then 'unpaid' else 'paid' end, 1000, 0, 0, 1000, case when g % 10 = 0 then 1000 else 0 end, 'actor' from tn, generate_series(1, 5000) g");
        exec("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at, published_at) "
                + "select gen_random_uuid(), t, 'patient', 'p-' || g, (array['patient.registered','encounter.created','invoice.issued','lab.ordered','stock.received'])[1 + g % 5], '{}'::jsonb, "
                + "now() - ((50000 - g) || ' seconds')::interval, case when g % 50 = 0 then null else now() end from tn, generate_series(1, 50000) g");
        exec("insert into platform.sync_records (tenant_id, facility_id, entity, record_id, version, payload) select t, 'f-' || t, 'patient', 'r-' || g, 1, '{}'::jsonb from generate_series(1, 25000) g, tn");
        exec("insert into governance.audit_entry (tenant_id, id, chain, seq, occurred_at, actor_id, actor_roles, action, entity_id, details, status, prev_hash, entry_hash) "
                + "select t, gen_random_uuid(), 'tenant', g, now() - ((25000 - g) || ' seconds')::interval, 'actor-' || g % 10, 'doctor', 'LOGIN', 'entity-' || g % 500, 'login', 'success', repeat('0', 64), repeat('a', 64) from tn, generate_series(1, 25000) g");
        exec("insert into platform.idempotency_keys (tenant_id, idempotency_key, request_hash) select t, 'key-' || g, 'h' from tn, generate_series(1, 5000) g");
        exec("insert into platform.webhook_subscriptions (tenant_id, id, url, event_types, status, secret_ciphertext, secret_fingerprint, created_by) "
                + "select t, ('00000000-0000-0000-0000-00000000000' || s)::uuid, 'https://example.test/hook', array['*'], 'active', 'x', 'fp', 'seed' from tn, generate_series(1, 4) s");
        exec("insert into platform.webhook_deliveries (tenant_id, id, subscription_id, event_id, event_type, status, next_attempt_at, created_at) "
                + "select t, gen_random_uuid(), ('00000000-0000-0000-0000-00000000000' || (1 + g % 4))::uuid, 'ev-' || g, 'patient.registered', case when g % 100 = 0 then 'pending' else 'delivered' end, "
                + "case when g % 100 = 0 then now() - interval '1 minute' end, now() - ((5000 - g) || ' seconds')::interval from tn, generate_series(1, 5000) g");
        exec("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) select t, 'role_' || g, 'Role', 'b', 'd', g, now() from tn, generate_series(1, 10) g");
        exec("insert into platform.user_memberships (tenant_id, subject_id, created_at, created_by, updated_at, updated_by) select t, 'u-' || t || '-' || g, now(), 'seed', now(), 'seed' from tn, generate_series(1, 50) g");
        exec("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) "
                + "select gen_random_uuid(), t, 'u-' || t || '-' || g, 'role_' || r, 'grant', 'seed', now() from tn, generate_series(1, 50) g, generate_series(1, 3) r");
        exec("set session_replication_role = origin");
    }

    /** Runs the query as opes_app bound to tenant t1 in a rolled-back transaction and returns the EXPLAIN ANALYZE result. */
    private static Result run(Q q) throws Exception {
        try (Connection c = pg.getPostgresDatabase().getConnection()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("set local role opes_app");
                s.execute("select set_config('app.tenant_id', '" + T + "', true)");
            }
            JsonNode root = null;
            for (int pass = 0; pass < 2; pass++) { // second pass = warm cache
                try (PreparedStatement ps = c.prepareStatement("explain (analyze, buffers, verbose, format json) " + q.sql)) {
                    for (int i = 0; i < q.args.length; i++) ps.setObject(i + 1, q.args[i]);
                    try (ResultSet rs = ps.executeQuery()) { rs.next(); root = JSON.readTree(rs.getString(1)).get(0); }
                }
            }
            c.rollback();
            List<String> nodes = new ArrayList<>();
            List<String> seq = new ArrayList<>();
            boolean[] tenantIdx = {false};
            walk(root.get("Plan"), nodes, seq, tenantIdx);
            JsonNode plan = root.get("Plan");
            return new Result(q, root.get("Execution Time").asDouble(), plan.path("Shared Hit Blocks").asLong(), plan.path("Shared Read Blocks").asLong(), nodes, seq, tenantIdx[0]);
        }
    }

    private static void walk(JsonNode n, List<String> nodes, List<String> seq, boolean[] tenantIdx) {
        String type = n.get("Node Type").asText();
        String rel = n.path("Relation Name").asText("");
        String idx = n.path("Index Name").asText("");
        nodes.add(type + (idx.isEmpty() ? (rel.isEmpty() ? "" : " on " + rel) : " using " + idx));
        if (type.equals("Seq Scan")) {
            long rows = ROWS.getOrDefault(n.path("Schema").asText() + "." + rel, 0L);
            if (rows > SEQ_SCAN_ROW_LIMIT) seq.add(rel + " (~" + rows + " rows)");
        }
        if (type.equals("Sort") && n.has("Plans")) {   // a full sort of a large input = the ORDER BY is not supported by an index
            long in = n.get("Plans").get(0).path("Actual Rows").asLong() * n.get("Plans").get(0).path("Actual Loops").asLong();
            if (in > SEQ_SCAN_ROW_LIMIT) seq.add("Sort of " + in + " rows (order not index supported)");
        }
        String cond = n.path("Index Cond").asText("");
        if (cond.contains("tenant_id")) tenantIdx[0] = true;
        if (n.has("Plans")) for (JsonNode c : n.get("Plans")) walk(c, nodes, seq, tenantIdx);
    }

    @Test
    void noHotQueryDoesASequentialScanOnALargeTable() {
        List<String> bad = new ArrayList<>();
        for (Result r : RESULTS) if (!r.seqScans.isEmpty()) bad.add(r.q.name + ": " + r.seqScans + " plan=" + r.nodes);
        if (!BEFORE) assertThat(bad).as("hot queries must be index supported (tenant_id first); add an index in the module's migration folder").isEmpty();
    }

    @Test
    void rlsTenantPredicateIsStableSoItIsEvaluatedOnceAndUsableAsIndexCondition() throws Exception {
        // platform.current_tenant_id() is a STABLE SQL function: inlined to NULLIF(current_setting(...)), evaluated once per scan, usable as an index condition.
        try (Statement s = owner.createStatement(); ResultSet rs = s.executeQuery("select provolatile from pg_proc where proname = 'current_tenant_id' and pronamespace = 'platform'::regnamespace")) {
            rs.next();
            assertThat(rs.getString(1)).isEqualTo("s");
        }
        // a plain tenant-scoped read (no explicit tenant_id in the SQL) must still use the tenant index condition from the RLS policy
        Result r = run(new Q("rls only", "select id from patient_access.patient where phone = ?", "+23760002500"));
        assertThat(r.tenantInIndexCond).as("RLS predicate used as index condition: " + r.nodes).isTrue();
        assertThat(r.seqScans).isEmpty();
    }

    @Test
    void syntheticVolumeIsLoaded() {
        assertThat(ROWS.get("platform.outbox_events")).isGreaterThanOrEqualTo(150_000);
        assertThat(ROWS.get("patient_access.patient")).isGreaterThanOrEqualTo(15_000);
        assertThat(ROWS.get("governance.audit_entry")).isGreaterThanOrEqualTo(80_000);
    }
}
