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
        moreHotQueries(q, ts);
        return q;
    }

    /**
     * Pass 6O (D390): the remaining modules. WHERE / ORDER BY / LIMIT copied from the Jdbc repositories (the select list is shortened);
     * the facility scope clause comes after the filters and before the keyset cursor, exactly as the repositories append it.
     */
    static void moreHotQueries(List<Q> q, Timestamp ts) {
        String facScope = " and (facility_id is null or facility_id in (?))";
        String desc = " desc, id desc limit 51";
        Timestamp now = Timestamp.from(Instant.now());
        Timestamp weekAgo = Timestamp.from(Instant.now().minusSeconds(86400 * 7));
        // workforce (JdbcWorkforceRepository.employees / payslips / shifts / overlap count)
        String emp = "select id, full_name, status, created_at from workforce.staff_employee where tenant_id = ?";
        q.add(new Q("workforce.staff list", emp + facScope + " order by created_at" + desc, T, FAC));
        q.add(new Q("workforce.staff list (keyset)", emp + facScope + " and (created_at, id) < (?, ?) order by created_at" + desc, T, FAC, ts, "st-t1-9"));
        q.add(new Q("workforce.staff by status", emp + " and status = ?" + facScope + " order by created_at" + desc, T, "active", FAC));
        q.add(new Q("workforce.staff text search", emp + " and (lower(full_name) like ? or lower(employee_number) like ?)" + facScope + " order by created_at" + desc, T, "%ab%", "%ab%", FAC));
        String ps = "select id, status, generated_at from workforce.payslip where tenant_id = ?";
        q.add(new Q("workforce.payslips list", ps + " order by generated_at" + desc, T));
        q.add(new Q("workforce.payslips list (keyset)", ps + " and (generated_at, id) < (?, ?) order by generated_at" + desc, T, ts, "ps-t1-9"));
        q.add(new Q("workforce.payslips of employee", ps + " and employee_id = ? order by generated_at" + desc, T, "st-t1-77"));
        q.add(new Q("workforce.payslips by status", ps + " and status = ? order by generated_at" + desc, T, "draft"));
        String sh = "select id, user_id, start_time from workforce.shift where tenant_id = ?";
        q.add(new Q("workforce.shifts list", sh + facScope + " order by start_time" + desc, T, FAC));
        q.add(new Q("workforce.shifts of user", sh + " and user_id = ?" + facScope + " order by start_time" + desc, T, "u-7", FAC));
        q.add(new Q("workforce.shifts in window", sh + " and end_time > ? and start_time < ?" + facScope + " order by start_time" + desc, T, weekAgo, now, FAC));
        q.add(new Q("workforce.shift overlap check", "select count(*) from workforce.shift where tenant_id = ? and user_id = ? and status <> 'absent' and tstzrange(start_time, end_time) && tstzrange(?::timestamptz, ?::timestamptz)", T, "u-7", weekAgo, now));
        // hospital_operations (JdbcOperationsRepository.resources / bookings / overlapping)
        String res = "select id, name, created_at from hospital_operations.resource where tenant_id = ?";
        q.add(new Q("hospital_ops.resources list", res + facScope + " order by created_at" + desc, T, FAC));
        q.add(new Q("hospital_ops.resources by category", res + " and category = ?" + facScope + " order by created_at" + desc, T, "equipment", FAC));
        String bk = "select id, resource_id, start_time from hospital_operations.booking where tenant_id = ?";
        String asc = " asc, id asc limit 51";
        q.add(new Q("hospital_ops.bookings list", bk + facScope + " order by start_time" + asc, T, FAC));
        q.add(new Q("hospital_ops.bookings list (keyset)", bk + facScope + " and (start_time, id) > (?, ?) order by start_time" + asc, T, FAC, ts, "bk-t1-9"));
        q.add(new Q("hospital_ops.bookings of resource", bk + " and resource_id = ?" + facScope + " order by start_time" + asc, T, "rs-t1-7", FAC));
        q.add(new Q("hospital_ops.bookings of patient", bk + " and patient_id = ?" + facScope + " order by start_time" + asc, T, "p-t1-77", FAC));
        q.add(new Q("hospital_ops.bookings in window", bk + " and end_time > ? and start_time < ?" + facScope + " order by start_time" + asc, T, weekAgo, now, FAC));
        q.add(new Q("hospital_ops.booking overlap check", "select id from hospital_operations.booking where tenant_id = ? and resource_id = ? and status <> 'cancelled' and start_time < ? and ? < end_time order by start_time", T, "rs-t1-7", now, weekAgo));
        // public_health (JdbcPublicHealthRepository.list)
        String al = "select id, title, published_at from public_health.alert where tenant_id = ?";
        q.add(new Q("public_health.alerts list", al + facScope + " order by published_at" + desc, T, FAC));
        q.add(new Q("public_health.alerts list (keyset)", al + facScope + " and (published_at, id) < (?, ?) order by published_at" + desc, T, FAC, ts, "al-t1-9"));
        q.add(new Q("public_health.alerts by category", al + " and category = ?" + facScope + " order by published_at" + desc, T, "epidemic", FAC));
        // research_ctms (JdbcResearchRepository.ledger / scrubbing / pipelines / exportJobs / ledgerOf)
        q.add(new Q("research.licence ledger of facility", "select id, kind, created_at from research_ctms.licence_ledger where tenant_id = ? and facility_id = ? order by created_at" + desc, T, FAC));
        String sc = "select log_id, occurred_at from research_ctms.scrubbing_log where tenant_id = ?";
        q.add(new Q("research.scrubbing log", sc + " order by occurred_at desc, log_id desc limit 51", T));
        q.add(new Q("research.scrubbing log (keyset)", sc + " and (occurred_at, log_id) < (?, ?) order by occurred_at desc, log_id desc limit 51", T, ts, "sl-9"));
        q.add(new Q("research.scrubbing log by category", sc + " and selected_category = ? order by occurred_at desc, log_id desc limit 51", T, "pharmacy_safe_harbor"));
        q.add(new Q("research.pipelines (active)", "select id, name, created_at from research_ctms.deid_pipeline where tenant_id = ? and retired_at is null order by created_at" + desc, T));
        String jb = "select id, status, requested_at from research_ctms.export_job where tenant_id = ?";
        q.add(new Q("research.export jobs", jb + " order by requested_at" + desc, T));
        q.add(new Q("research.export jobs by status", jb + " and status = ? order by requested_at" + desc, T, "failed"));
        // specialties (JdbcSpecialtiesRepository.pregnancies / hivRecords)
        for (String tbl : List.of("pregnancy_record", "hiv_program_record")) {
            String b = "select id, patient_id, enrolled_at from specialties." + tbl + " where tenant_id = ?";
            String n = "specialties." + tbl.replace("_record", "").replace("_program", "");
            q.add(new Q(n + " list", b + facScope + " order by enrolled_at" + desc, T, FAC));
            q.add(new Q(n + " list (keyset)", b + facScope + " and (enrolled_at, id) < (?, ?) order by enrolled_at" + desc, T, FAC, ts, "x-t1-9"));
            q.add(new Q(n + " of patient", b + " and patient_id = ?" + facScope + " order by enrolled_at" + desc, T, "p-t1-77", FAC));
            q.add(new Q(n + " by status", b + " and status = ?" + facScope + " order by enrolled_at" + desc, T, "active", FAC));
        }
        // patient_engagement (JdbcEngagementRepository.messages / templates / logs)
        q.add(new Q("engagement.chat messages of channel", "select id, body, sent_at from patient_engagement.chat_message where tenant_id = ? and channel_id = ?" + facScope + " order by sent_at" + desc, T, "ch-7", FAC));
        q.add(new Q("engagement.notification templates", "select id, template_code from patient_engagement.notification_template where tenant_id = ? and is_active = ? order by created_at" + desc, T, true));
        String sms = "select id, status, created_at from patient_engagement.sms_log where tenant_id = ?";
        q.add(new Q("engagement.sms log list", sms + facScope + " order by created_at" + desc, T, FAC));
        q.add(new Q("engagement.sms log list (keyset)", sms + facScope + " and (created_at, id) < (?, ?) order by created_at" + desc, T, FAC, ts, "sms-t1-9"));
        q.add(new Q("engagement.sms log of patient", sms + " and patient_id = ?" + facScope + " order by created_at" + desc, T, "p-t1-77", FAC));
        q.add(new Q("engagement.sms log by status", sms + " and status = ?" + facScope + " order by created_at" + desc, T, "failed", FAC));
        // inpatient_acute (JdbcInpatientRepository.admissions / beds / notes)
        String adm = "select id, status, admitted_at from inpatient_acute.admission where tenant_id = ?";
        q.add(new Q("inpatient.admissions list", adm + facScope + " order by admitted_at" + desc, T, FAC));
        q.add(new Q("inpatient.admissions list (keyset)", adm + facScope + " and (admitted_at, id) < (?, ?) order by admitted_at" + desc, T, FAC, ts, "adm-t1-9"));
        q.add(new Q("inpatient.admissions by status", adm + " and status = ?" + facScope + " order by admitted_at" + desc, T, "admitted", FAC));
        q.add(new Q("inpatient.admissions of patient", adm + " and patient_id = ?" + facScope + " order by admitted_at" + desc, T, "p-t1-77", FAC));
        String bed = "select id, status from inpatient_acute.bed where tenant_id = ?";
        q.add(new Q("inpatient.beds list", bed + facScope + " order by id limit 51", T, FAC));
        q.add(new Q("inpatient.beds of ward (keyset)", bed + " and ward_id = ?" + facScope + " and id > ? order by id limit 51", T, "w-t1-3", FAC, "bed-t1-9"));
        q.add(new Q("inpatient.beds by status", bed + " and status = ?" + facScope + " order by id limit 51", T, "available", FAC));
        q.add(new Q("inpatient.nursing notes of admission", "select id, noted_at from inpatient_acute.nursing_note where tenant_id = ? and admission_id = ? order by noted_at" + desc, T, "adm-t1-77"));
        // revenue_cycle tariff / cash / ledger lists (JdbcTariffRepository, JdbcCashRepository): MEASURED ONLY, see ALLOWED_GAPS (D391)
        q.add(new Q("revenue.tariff prices", "select id, name, last_modified_at from revenue_cycle.tariff_price where tenant_id = ? order by last_modified_at" + desc, T));
        q.add(new Q("revenue.tariff prices by category", "select id, name, last_modified_at from revenue_cycle.tariff_price where tenant_id = ? and category = ? order by last_modified_at" + desc, T, "pharmacy"));
        q.add(new Q("revenue.journal entries", "select id, entry_date from revenue_cycle.accounting_journal_entry where tenant_id = ? order by entry_date" + desc, T));
        q.add(new Q("revenue.journal entries by type", "select id, entry_date from revenue_cycle.accounting_journal_entry where tenant_id = ? and transaction_type = ? order by entry_date" + desc, T, "cnps_subsidy"));
        q.add(new Q("revenue.conventions", "select id, payer_name from revenue_cycle.payer_convention where tenant_id = ? order by created_at" + desc, T));
        String pec = "select id, status from revenue_cycle.letter_of_guarantee where tenant_id = ?";
        q.add(new Q("revenue.letters of guarantee", pec + facScope + " order by created_at" + desc, T, FAC));
        q.add(new Q("revenue.letters of guarantee of patient", pec + " and patient_id = ?" + facScope + " order by created_at" + desc, T, "p-t1-77", FAC));
        String cs = "select id, status, opened_at from revenue_cycle.cashier_shift where tenant_id = ?";
        q.add(new Q("revenue.cashier shifts", cs + facScope + " order by opened_at" + desc, T, FAC));
        q.add(new Q("revenue.cashier shifts by status", cs + " and status = ?" + facScope + " order by opened_at" + desc, T, "closed_balanced", FAC));
        // platform: sync review queue (SyncReviewService.list, RLS supplies the tenant), webhooks, api keys
        String srq = "select review_id::text as review_id from platform.sync_review_queue q where true";
        q.add(new Q("sync_review.pending list", srq + " and q.status = ? order by q.created_at, q.review_id limit 101", "pending"));
        q.add(new Q("sync_review.pending list (cursor)", srq + " and q.status = ? and (q.created_at, q.review_id) > (select created_at, review_id from platform.sync_review_queue where review_id = ?::uuid) order by q.created_at, q.review_id limit 101",
                "pending", "00000000-0000-0000-0000-000000100100"));
        q.add(new Q("sync_review.all list", srq + " order by q.created_at, q.review_id limit 101"));
        q.add(new Q("webhook_subscription.list", "select id::text from platform.webhook_subscriptions where tenant_id = ? and id::text > ? order by id::text limit 51", T, ""));
        q.add(new Q("api_clients.list", "select client_id from platform.api_clients where tenant_id = ? and (?::text is null or client_id > ?) order by client_id limit 51", T, null, null));
        q.add(new Q("api_keys.of client", "select key_id from platform.api_keys where tenant_id = ? and client_id = ? and (?::text is null or key_id > ?) order by key_id limit 51", T, "cl-t1-3", null, null));
        q.add(new Q("api_usage.daily report (30 days)", "select day, key_id, product, calls, errors, rate_limited from ("
                + " select (occurred_at at time zone 'UTC')::date as day, key_id, coalesce(product_id, '-') as product, count(*) as calls,"
                + " count(*) filter (where status_code >= 400 and outcome <> 'rate_limited') as errors, count(*) filter (where outcome = 'rate_limited') as rate_limited"
                + " from platform.api_usage_events where tenant_id = ? and occurred_at >= ? and occurred_at < ?"
                + " and (?::text is null or product_id = ?) and (?::text is null or key_id = ?) group by 1, 2, 3) u"
                + " where (?::text is null or day < ?::date or (day = ?::date and (key_id, product) > (?, ?)))"
                + " order by day desc, key_id, product limit 51",
                T, Timestamp.from(Instant.now().minusSeconds(86400 * 30)), now, null, null, null, null, null, null, null, null, null));
    }

    /**
     * D391: revenue_cycle list queries that are measured but may not be indexed in this pass (the revenue_cycle migration folder is owned elsewhere).
     * Each D391 entry is a known gap owed to the revenue_cycle owner (docs/DB_PERFORMANCE.md); the one D390 entry is a bounded aggregate report.
     * The test fails if an entry is no longer needed.
     */
    static final Map<String, String> ALLOWED_GAPS = Map.of(
            "revenue.tariff prices", "D391: needs (tenant_id, last_modified_at DESC, id DESC) on revenue_cycle.tariff_price",
            "revenue.letters of guarantee", "D391: needs (tenant_id, created_at DESC, id DESC) on revenue_cycle.letter_of_guarantee",
            "revenue.cashier shifts", "D391: needs (tenant_id, opened_at DESC, id DESC) on revenue_cycle.cashier_shift",
            "revenue.cashier shifts by status", "D391: needs (tenant_id, status, opened_at DESC, id DESC) on revenue_cycle.cashier_shift",
            "api_usage.daily report (30 days)", "D390: bounded aggregate report, not a page: the top-N sort is over the (day, key, product) groups of a window capped at 92 days; no b-tree index removes it");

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
              .append(String.join(" > ", r.nodes)).append(" | ").append(r.seqScans.isEmpty() ? "-" : String.join(", ", r.seqScans)).append(ALLOWED_GAPS.containsKey(r.q.name) ? " (allowed: " + ALLOWED_GAPS.get(r.q.name) + ")" : "").append(" |\n");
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
        loadRemainingModules();
        exec("set session_replication_role = origin");
    }

    /** Pass 6O (D390): synthetic volume for the remaining modules (per tenant numbers; all strings synthetic, constraint-consistent). */
    private static void loadRemainingModules() throws Exception {
        String ago = "now() - (g || ' minutes')::interval";
        // workforce: 500 staff, 6,000 payslips (500 x 12 months), 10,000 shifts (50 users, non-overlapping hourly starts)
        exec("insert into workforce.staff_employee (tenant_id, id, facility_id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, hire_date, phone, email, status, annual_leave_days_remaining, created_by_actor, created_at, staff_role_code, staff_id) "
                + "select t, 'st-' || t || '-' || g, case when g % 10 = 0 then null else 'f-' || t end, 'EMP-' || g, 'Staff ' || md5(g::text), 'Triage Nurse', 'clinician', 'Clinical OPD', 'Permanent (CDI)', 'LIC-SYN-' || g, current_date, '+000' || g, 'staff' || g || '@example.test', "
                + "(array['onboarding','active','leave','appraisal','offboarded'])[1 + g % 5], 10, 'seed', " + ago + ", 'triage_nurse', 'NURS-' || lpad(g::text, 6, '0') from tn, generate_series(1, 500) g");  // triggers are off (replica) here
        exec("insert into workforce.payslip (tenant_id, id, payslip_number, employee_id, employee_number, employee_name, role, department, contract_type, period_month, base_salary_xaf, on_call_allowance_xaf, clinical_risk_allowance_xaf, transport_housing_allowance_xaf, "
                + "gross_salary_xaf, cnps_pvid_employee_xaf, irpp_tax_xaf, cac_surtax_xaf, credit_foncier_employee_xaf, rav_tax_xaf, tdl_tax_xaf, total_employee_deductions_xaf, cnps_family_allowance_employer_xaf, cnps_pvid_employer_xaf, cnps_work_injury_employer_xaf, "
                + "total_employer_cnps_xaf, net_payable_xaf, payment_method, status, generated_by_actor, approved_by_actor, paid_at, generated_at) "
                + "select t, 'ps-' || t || '-' || g || '-' || m, 'PS-' || g || '-' || m, 'st-' || t || '-' || g, 'EMP-' || g, 'Staff ' || g, 'Triage Nurse', 'Clinical OPD', 'Permanent (CDI)', to_char(date '2025-01-01' + ((m - 1) || ' months')::interval, 'YYYY-MM'), "
                + "100000, 0, 0, 0, 100000, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 100000, 'bank transfer', case when m = 12 then 'draft' else 'paid' end, 'seed', case when m = 12 then null else 'approver' end, "
                + "case when m = 12 then null else now() end, now() - ((12 - m) || ' months')::interval - (g || ' minutes')::interval from tn, generate_series(1, 500) g, generate_series(1, 12) m");
        exec("insert into workforce.shift (tenant_id, id, facility_id, user_id, user_name, start_time, end_time, role, assigned_area, status, created_by_actor, created_at) "
                + "select t, 'sh-' || t || '-' || g, 'f-' || t, 'u-' || g % 50, 'Staff ' || g % 50, now() - (g || ' hours')::interval, now() - (g || ' hours')::interval + interval '45 minutes', 'nurse', 'ward A', "
                + "case when g % 20 = 0 then 'absent' else 'completed' end, 'seed', now() from tn, generate_series(1, 10000) g");
        // hospital_operations: 1,000 resources (rooms, equipment items, vehicles), 10,000 bookings (30-minute slots)
        exec("insert into hospital_operations.resource (tenant_id, id, facility_id, name, category, status, created_by_actor, created_at) "
                + "select t, 'rs-' || t || '-' || g, 'f-' || t, 'Resource ' || g, (array['room','equipment','vehicle'])[1 + g % 3], 'available', 'seed', " + ago + " from tn, generate_series(1, 1000) g");
        exec("insert into hospital_operations.booking (tenant_id, id, facility_id, resource_id, purpose, patient_id, start_time, end_time, booked_by_actor, status, cancel_reason, created_at) "
                + "select t, 'bk-' || t || '-' || g, 'f-' || t, 'rs-' || t || '-' || (1 + g % 1000), 'synthetic purpose', 'p-' || t || '-' || (1 + g % 5000), now() - ((g * 30) || ' minutes')::interval, "
                + "now() - ((g * 30 - 25) || ' minutes')::interval, 'seed', case when g % 10 = 0 then 'cancelled' else 'confirmed' end, case when g % 10 = 0 then 'synthetic' end, now() from tn, generate_series(1, 10000) g");
        // public_health: 2,000 alerts
        exec("insert into public_health.alert (tenant_id, id, facility_id, title, category, severity, published_date, description, published_by_actor, published_at) "
                + "select t, 'al-' || t || '-' || g, case when g % 4 = 0 then null else 'f-' || t end, 'Alert ' || g, (array['epidemic','vaccination','ministry_notice'])[1 + g % 3], 'low', current_date, 'synthetic', 'seed', "
                + "now() - (g || ' hours')::interval from tn, generate_series(1, 2000) g");
        // research_ctms: 5,000 ledger rows, 5,000 scrubbing log rows, 100 pipelines, 5,000 export jobs
        exec("insert into research_ctms.licence_ledger (tenant_id, id, facility_id, agreement_id, kind, amount_xaf, records, balance_after_xaf, reference, actor, created_at) "
                + "select t, 'lg-' || t || '-' || g, 'f-' || t, 'ag-' || t, 'accrual', 10, 100, 10 * g, 'REF-' || g, 'seed', " + ago + " from tn, generate_series(1, 5000) g");
        exec("insert into research_ctms.scrubbing_log (tenant_id, log_id, occurred_at, operation_type, selected_category, category_label, output_format, record_count, pii_fields_scrubbed_count, compliance_standard, rules_applied, "
                + "schema_validation_status, certificate_digest_short, zero_phi_attested, recorded_by_actor) select t, 'sl-' || g, " + ago + ", 'RESEARCH_EXPORT_DOWNLOAD', "
                + "(array['clinical_medicine_research','pharmacy_safe_harbor','epidemiological_surveillance'])[1 + g % 3], 'label', 'json', 10, 5, 'HIPAA', '[]'::jsonb, 'VERIFIED', 'abc', true, 'seed' from tn, generate_series(1, 5000) g");
        exec("insert into research_ctms.deid_pipeline (tenant_id, id, name, preset_origin, pseudonym_salt, pseudonym_prefix, age_strategy, temporal_strategy, geo_strategy, standard_rules, created_by_actor, created_at, updated_at, retired_at) "
                + "select t, 'pl-' || t || '-' || g, 'Pipeline ' || g, 'custom', 'salt', 'PX', 'suppress_age', 'year_only', 'region_only', '{}'::jsonb, 'seed', " + ago + ", now(), case when g % 5 = 0 then now() end from tn, generate_series(1, 100) g");
        exec("insert into research_ctms.export_job (tenant_id, id, pipeline_id, pipeline_version, irb_protocol, intended_use, k_threshold, requested_facility_ids, cross_facility, requested_by_actor, requested_at, status, started_at, finished_at, error_code) "
                + "select t, 'jb-' || t || '-' || g, 'pl-' || t || '-1', 1, 'IRB-SYN', 'synthetic', 5, '[\"f\"]'::jsonb, false, 'seed', " + ago + ", case when g % 20 = 0 then 'failed' else 'completed' end, now(), now(), "
                + "case when g % 20 = 0 then 'E' end from tn, generate_series(1, 5000) g");
        // specialties: 3,000 pregnancy and 3,000 HIV programme records
        exec("insert into specialties.pregnancy_record (tenant_id, id, facility_id, patient_id, expected_delivery_date, gravidity, parity, status, enrolled_by_actor, enrolled_at) "
                + "select t, 'pr-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), current_date + 100, 1, 0, case when g % 4 = 0 then 'active' else 'completed' end, 'seed', " + ago + " from tn, generate_series(1, 3000) g");
        exec("insert into specialties.hiv_program_record (tenant_id, id, facility_id, patient_id, enrollment_date, regimen, status, enrolled_by_actor, enrolled_at) "
                + "select t, 'hv-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), current_date, 'regimen X', case when g % 10 = 0 then 'lost_to_followup' else 'active' end, 'seed', " + ago + " from tn, generate_series(1, 3000) g");
        // patient_engagement: 20,000 chat messages (200 channels), 100 templates, 20,000 SMS log rows
        exec("insert into patient_engagement.chat_message (tenant_id, id, facility_id, channel_id, sender_actor, sender_name, body, sent_at) "
                + "select t, 'cm-' || t || '-' || g, 'f-' || t, 'ch-' || g % 200, 'seed', 'Staff', 'synthetic message', " + ago + " from tn, generate_series(1, 20000) g");
        exec("insert into patient_engagement.notification_template (tenant_id, id, template_code, category, name_en, name_fr, channels, subject_en, subject_fr, body_en, body_fr, is_active, created_by_actor, created_at) "
                + "select t, 'tp-' || t || '-' || g, 'TPL_' || g, 'Appointments', 'n', 'n', '[\"sms\"]'::jsonb, 's', 's', 'b', 'b', g % 5 <> 0, 'seed', " + ago + " from tn, generate_series(1, 100) g");
        exec("insert into patient_engagement.sms_log (tenant_id, id, facility_id, patient_id, phone, message, type, channel, status, created_by_actor, created_at) "
                + "select t, 'sms-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), '+000' || g, 'synthetic', 'lab_ready', 'sms', case when g % 50 = 0 then 'failed' else 'delivered' end, 'seed', " + ago + " from tn, generate_series(1, 20000) g");
        // inpatient_acute: 20 wards, 500 beds, 5,000 admissions (2% admitted), 30,000 nursing notes
        exec("insert into inpatient_acute.ward (tenant_id, id, facility_id, name, category, capacity) select t, 'w-' || t || '-' || g, 'f-' || t, 'Ward ' || g, 'general', 25 from tn, generate_series(1, 20) g");
        exec("insert into inpatient_acute.bed (tenant_id, id, facility_id, ward_id, label, status, current_admission_id) "
                + "select t, 'bed-' || t || '-' || g, 'f-' || t, 'w-' || t || '-' || (1 + g % 20), 'B' || g, case when g % 5 = 0 then 'occupied' else 'available' end, case when g % 5 = 0 then 'adm-' || t || '-' || g end from tn, generate_series(1, 500) g");
        exec("insert into inpatient_acute.admission (tenant_id, id, facility_id, patient_id, patient_name, ward_id, bed_id, admitted_at, admitted_by, admitted_by_actor, provisional_diagnosis, status, discharged_at) "
                + "select t, 'adm-' || t || '-' || g, 'f-' || t, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, 'w-' || t || '-1', 'bed-' || t || '-' || g, " + ago + ", 'Dr Seed', 'seed', 'dx', "
                + "case when g % 50 = 0 and g <= 2500 then 'admitted' else 'discharged' end, case when g % 50 = 0 and g <= 2500 then null else now() end from tn, generate_series(1, 5000) g");
        exec("insert into inpatient_acute.nursing_note (tenant_id, id, facility_id, admission_id, nurse_name, recorded_by_actor, observation, noted_at) "
                + "select t, 'nn-' || t || '-' || g, 'f-' || t, 'adm-' || t || '-' || (1 + g % 5000), 'Nurse', 'seed', 'synthetic observation', " + ago + " from tn, generate_series(1, 30000) g");
        // revenue_cycle (measured only): 2,000 tariffs, 20,000 journal entries, 50 conventions, 5,000 letters of guarantee, 3,000 cashier shifts
        exec("insert into revenue_cycle.tariff_price (tenant_id, id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor) "
                + "select t, 'tf-' || t || '-' || g, (array['consultation','laboratory','pharmacy','inpatient_bed','procedure'])[1 + g % 5], 'TC-' || g, 'Tariff ' || g, 1000, 0, 1000, '706', 'Sales', false, " + ago + ", 'seed' from tn, generate_series(1, 2000) g");
        exec("insert into revenue_cycle.accounting_journal_entry (tenant_id, id, entry_date, voucher_number, transaction_type, account_debit_code, account_debit_name, account_credit_code, account_credit_name, amount_xaf, reference_id, description, recorded_by_actor) "
                + "select t, 'je-' || t || '-' || g, " + ago + ", 'V-' || g, (array['patient_billing','momo_collection','tariff_adjustment','cnps_subsidy'])[1 + g % 4], '411', 'Clients', '706', 'Sales', 1000, 'ref', 'synthetic', 'seed' from tn, generate_series(1, 20000) g");
        exec("insert into revenue_cycle.payer_convention (tenant_id, id, convention_code, payer_name, payer_type, negotiated_discount_pct, default_co_pay_pct, annual_ceiling_per_beneficiary_xaf, claim_submission_channel, payment_terms_days, valid_from, valid_until, status, created_by_actor, created_at) "
                + "select t, 'cv-' || t || '-' || g, 'CV-' || g, 'Payer ' || g, 'private_insurer', 10, 20, 100000, 'PORTAL', 30, current_date, current_date + 365, 'active', 'seed', " + ago + " from tn, generate_series(1, 50) g");
        exec("insert into revenue_cycle.letter_of_guarantee (tenant_id, id, facility_id, pec_number, patient_id, patient_name, convention_id, payer_name, coverage_pct, ceiling_amount_xaf, covered_services, issued_at, expires_at, authorized_by_actor, status, created_at) "
                + "select t, 'pec-' || t || '-' || g, 'f-' || t, 'PEC-' || g, 'p-' || t || '-' || (1 + g % 5000), 'Name ' || g, 'cv-' || t || '-1', 'Payer 1', 80, 100000, '[]'::jsonb, current_date, current_date + 90, 'seed', 'active', " + ago + " from tn, generate_series(1, 5000) g");
        exec("insert into revenue_cycle.cashier_shift (tenant_id, id, facility_id, shift_code, cashier_actor, cashier_name, desk_name, opened_at, closed_at, status, opening_float_xaf, expected_closing_cash_xaf, counted_physical_cash_xaf, variance_xaf, supervisor_sign_off) "
                + "select t, 'cs-' || t || '-' || g, 'f-' || t, 'CS-' || g, 'cashier-' || g, 'Cashier', 'Desk 1', now() - (g || ' hours')::interval, now(), 'closed_balanced', 1000, 1000, 1000, 0, 'supervisor' from tn, generate_series(1, 3000) g");
        // platform: 5,000 sync review items (10% pending), 25 webhook subscriptions, 20 API clients, 100 API keys, 50,000 API usage events (about 90 days)
        exec("insert into platform.sync_review_queue (review_id, tenant_id, facility_id, entity, record_id, client_version, server_version, payload, reason, status, created_at) "
                + "select ('00000000-0000-0000-0000-' || lpad((n * 100000 + g)::text, 12, '0'))::uuid, t, 'f-' || t, 'patient', 'r-' || g, 1, 2, '{}'::jsonb, 'version conflict', case when g % 10 = 0 then 'pending' else 'resolved' end, " + ago + " "
                + "from (select t, row_number() over (order by t) as n from tn) x, generate_series(1, 5000) g");
        exec("insert into platform.webhook_subscriptions (tenant_id, id, url, event_types, status, secret_ciphertext, secret_fingerprint, created_by) "
                + "select t, gen_random_uuid(), 'https://example.test/hook', array['*'], 'paused', 'x', 'fp', 'seed' from tn, generate_series(1, 21) s");
        exec("insert into platform.api_clients (tenant_id, client_id, name, created_by, created_at) select t, 'cl-' || t || '-' || g, 'Client ' || g, 'seed', now() from tn, generate_series(1, 20) g");
        exec("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) "
                + "select t, 'k-' || t || '-' || g, 'cl-' || t || '-' || (1 + g % 20), substr(md5(t || g), 1, 10), md5(t || g) || md5(g || t), 'seed', now(), now() + interval '1 year' from tn, generate_series(1, 100) g");
        exec("insert into platform.api_usage_events (event_id, tenant_id, key_id, client_id, product_id, http_method, status_code, outcome, occurred_at) "
                + "select gen_random_uuid(), t, 'k-' || t || '-' || (1 + g % 100), 'cl-' || t || '-' || (1 + g % 20), (array['clinical-records','patient-health-id','billing-claims'])[1 + g % 3], 'GET', "
                + "case when g % 40 = 0 then 429 else 200 end, case when g % 40 = 0 then 'rate_limited' else 'ok' end, now() - ((g * 155) || ' seconds')::interval from tn, generate_series(1, 50000) g");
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
        List<String> staleAllowed = new ArrayList<>();
        for (Result r : RESULTS) {
            boolean allowed = ALLOWED_GAPS.containsKey(r.q.name);
            if (!r.seqScans.isEmpty() && !allowed) bad.add(r.q.name + ": " + r.seqScans + " plan=" + r.nodes);
            if (r.seqScans.isEmpty() && allowed) staleAllowed.add(r.q.name);
        }
        if (!BEFORE) {
            assertThat(bad).as("hot queries must be index supported (tenant_id first); add an index in the module's migration folder").isEmpty();
            assertThat(staleAllowed).as("allow-listed (D390/D391) queries that are index supported now: remove them from ALLOWED_GAPS").isEmpty();
        }
        assertThat(RESULTS.stream().map(r -> r.q.name).toList()).containsAll(ALLOWED_GAPS.keySet());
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
