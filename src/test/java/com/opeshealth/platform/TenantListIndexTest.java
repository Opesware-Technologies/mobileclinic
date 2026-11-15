package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * D580: structural guard next to DbPerformanceTest. Every tenant table that the generic engines list newest-first (a {@code tenant_id} column plus one of
 * the list-order columns below) must have an index whose FIRST column is {@code tenant_id} and which contains that order column, so a cursor page is an
 * index range scan under RLS, never a scan + sort of the whole tenant. A new module that adds such a table without the index fails here, before the
 * volume test ever sees it. Older tables already breaking a rule are frozen in {@link #LEGACY}; that list may only shrink.
 */
class TenantListIndexTest {
    /** The columns the Jdbc stores order cursor pages by ({@code order by <col> desc, id desc}). */
    static final List<String> ORDER_COLUMNS = List.of("created_at", "recorded_at", "occurred_at");

    /** D581: the pre-slice-14 tables that break a rule, frozen. They are paged by other columns (status, a parent key, a business date) or looked up by id, and their
     *  real hot queries are measured with volume by DbPerformanceTest. The list may only shrink: a NEW table that breaks a rule fails this test. */
    static final Set<String> LEGACY = Set.of(
            "analytics_ai.ai_decision_audit_log:time",
            "diagnostics.lab_order:time",
            "diagnostics.lab_orders:time",
            "diagnostics.radiology_studies:time",
            "diagnostics.radiology_study:time",
            "governance.audit_entry:time",
            "governance.change_request:time",
            "governance.form_template:time",
            "governance.terminology_concept:time",
            "governance.workflow_rule:time",
            "hospital_operations.booking:time",
            "hospital_operations.bookings:time",
            "hospital_operations.emergency_broadcast:patient",
            "hospital_operations.inpatient_stay:patient",
            "hospital_operations.inventory_items:time",
            "hospital_operations.resources:time",
            "inpatient_acute.admission:time",
            "inpatient_acute.admissions:time",
            "inpatient_acute.bed:time",
            "inpatient_acute.beds:time",
            "inpatient_acute.nursing_notes:time",
            "inpatient_acute.ward:time",
            "orders_medication.dispensations:time",
            "orders_medication.medication_orders:time",
            "orders_medication.prescriptions:time",
            "orders_medication.stock_lot:time",
            "orders_medication.stock_movement:time",
            "outpatient_clinical.encounters:time",
            "outpatient_clinical.follow_ups:time",
            "outpatient_clinical.preconsults:time",
            "outpatient_clinical.triage_vitals:patient",
            "patient_access.appointments:time",
            "patient_access.insurance_policies:time",
            "patient_access.insurance_policy:time",
            "patient_access.patient:time",
            "patient_access.patients:time",
            "patient_engagement.messages:time",
            "patient_engagement.notification_delivery:time",
            "patient_engagement.notification_template:time",
            "patient_engagement.sms_logs:time",
            "platform.api_clients:time",
            "platform.api_keys:time",
            "platform.audit_log_entries:time",
            "platform.cp_tenant_profiles:time",
            "platform.facilities:time",
            "platform.idempotency_keys:time",
            "platform.role_assignment_events:time",
            "platform.role_permission_events:time",
            "platform.roles:time",
            "platform.sync_ops:time",
            "platform.tenants:time",
            "platform.user_membership_events:time",
            "platform.user_memberships:time",
            "platform.webhook_subscriptions:time",
            "public_health.public_health_alerts:time",
            "research_ctms.deid_pipeline:time",
            "research_ctms.export_audit_log:time",
            "research_ctms.export_payload:time",
            "research_ctms.licensing_agreements:time",
            "research_ctms.study_protocol_salts:time",
            "revenue_cycle.catalogue_item:time",
            "revenue_cycle.charge_posting:patient",
            "revenue_cycle.gateway_log:time",
            "revenue_cycle.invoice:time",
            "revenue_cycle.invoices:time",
            "revenue_cycle.letter_of_guarantee:time",
            "revenue_cycle.payer_convention:time",
            "revenue_cycle.payment_gateway:time",
            "revenue_cycle.payments:time",
            "specialties.hiv_program_records:time",
            "specialties.pregnancy_records:time",
            "workforce.shift:time",
            "workforce.staff_employee:time",
            "workforce.staff_shifts:time");

    private static EmbeddedPostgres pg;
    private static Connection owner;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        File root = new File(TenantListIndexTest.class.getResource("/db/migration").toURI());
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = pg.getPostgresDatabase().getConnection();
    }

    @AfterAll
    static void stop() throws Exception { owner.close(); pg.close(); }

    /** schema.table:rule for every tenant table that breaks a rule: "time" = has a list-order column but no tenant-first index containing any of them;
     *  "patient" = has patient_id but no tenant-first index containing it (the per-patient lists of the engines). */
    static List<String> missing(Connection c) throws Exception {
        String sql = """
                with t as (
                  select c.oid, n.nspname || '.' || c.relname as name, ta.attnum as tenant_att
                  from pg_class c join pg_namespace n on n.oid = c.relnamespace
                  join pg_attribute ta on ta.attrelid = c.oid and ta.attname = 'tenant_id' and not ta.attisdropped
                  where c.relkind in ('r', 'p') and n.nspname not in ('pg_catalog', 'information_schema', 'public'))
                select t.name || ':time' from t
                 where exists (select 1 from pg_attribute a where a.attrelid = t.oid and a.attname = any (?) and not a.attisdropped)
                   and not exists (select 1 from pg_index i join pg_attribute a on a.attrelid = t.oid and a.attnum = any (i.indkey::int2[]) and a.attname = any (?)
                                   where i.indrelid = t.oid and i.indkey[0] = t.tenant_att)
                union all
                select t.name || ':patient' from t
                 where exists (select 1 from pg_attribute a where a.attrelid = t.oid and a.attname = 'patient_id' and not a.attisdropped)
                   and not exists (select 1 from pg_index i join pg_attribute a on a.attrelid = t.oid and a.attnum = any (i.indkey::int2[]) and a.attname = 'patient_id'
                                   where i.indrelid = t.oid and i.indkey[0] = t.tenant_att)
                order by 1""";
        List<String> out = new ArrayList<>();
        try (var ps = c.prepareStatement(sql)) {
            var cols = c.createArrayOf("text", ORDER_COLUMNS.toArray());
            ps.setArray(1, cols);
            ps.setArray(2, cols);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(rs.getString(1)); }
        }
        return out;
    }

    @Test
    void everyTenantTableListedByTimeHasATenantFirstIndexOnItsOrderColumn() throws Exception {
        List<String> raw = missing(owner);
        assertThat(LEGACY.stream().filter(l -> !raw.contains(l)).toList()).as("LEGACY entries that are indexed now: remove them").isEmpty();
        assertThat(raw.stream().filter(v -> !LEGACY.contains(v)).toList()).as("add CREATE INDEX ... (tenant_id, [facility_id,] <order col> DESC, id DESC) in a NEW migration, never by growing LEGACY").isEmpty();
    }

    @Test
    void theGuardDetectsADroppedIndex() throws Exception {
        // mutation check built in: a tenant table listed by created_at with only its primary key is reported
        try (var s = owner.createStatement()) {
            s.execute("create schema if not exists perf_probe; create table perf_probe.probe (tenant_id text not null, id text not null, created_at timestamptz not null, primary key (id))");
            try {
                assertThat(missing(owner)).contains("perf_probe.probe:time");
                s.execute("create index probe_tenant_created on perf_probe.probe (tenant_id, created_at desc, id desc)");
                assertThat(missing(owner)).doesNotContain("perf_probe.probe:time");
            } finally {
                s.execute("drop schema perf_probe cascade");
            }
        }
    }
}
