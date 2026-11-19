package com.opeshealth.analytics_ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.analytics_ai.application.ClinicalReportsService;
import com.opeshealth.analytics_ai.domain.ClinicalReports;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Row;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Table;
import com.opeshealth.analytics_ai.infrastructure.JdbcClinicalReportsReadModel;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Clinical and operational reports on real PostgreSQL as the NOBYPASSRLS role: golden numbers from synthetic rows, suppression, role, 409, facility scope and RLS. */
class ClinicalReportsTest {
    private static EmbeddedPostgres pg;
    private static ClinicalReportsService svc;
    private static final String T = "ten_r1";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicalReportsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE r_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_r1','R1'),('ten_r2','R2')");
            s.execute("SET session_replication_role = replica");   // synthetic rows only: parent catalogue rows (visit types, service points) are not needed for aggregates
            // OPD: 6 x B54 at f1 on 2026-03-02, 2 x J06.9 at f1, 3 free-text at f1, 4 x B54 at f2; one B54 at the other tenant
            for (int i = 0; i < 15; i++) {
                String fac = i < 11 ? "f1" : "f2";
                String dx = i < 6 ? "B54 Malaria" : i < 8 ? "j06.9 - URTI" : i < 11 ? "fever" : "B54";
                s.execute("INSERT INTO outpatient_clinical.encounter (tenant_id,id,facility_id,patient_id,patient_name,clinic_number,clinician_actor_id,clinician_name,clinician_role,encounter_date,chief_complaint,examination_notes,primary_diagnosis,follow_up_required) VALUES"
                        + " ('" + T + "','e" + i + "','" + fac + "','p" + i + "','n','c','u','u','doctor','2026-03-02','cc','ex','" + dx + "',false)");
            }
            s.execute("INSERT INTO outpatient_clinical.encounter (tenant_id,id,facility_id,patient_id,patient_name,clinic_number,clinician_actor_id,clinician_name,clinician_role,encounter_date,chief_complaint,examination_notes,primary_diagnosis,follow_up_required) VALUES"
                    + " ('ten_r2','x','f1','p','n','c','u','u','doctor','2026-03-02','cc','ex','B54',false)");
            // LAB: hematology order->collect 10,20,30 min; collect->result 60,60,120; one cancelled (excluded); one critical with a read-back call 15 min after the result
            int[][] lab = {{10, 60}, {20, 60}, {30, 120}};
            for (int i = 0; i < 3; i++) {
                s.execute("INSERT INTO diagnostics.lab_order (tenant_id,id,facility_id,accession_number,patient_id,patient_name,clinic_number,test_category,test_name,specimen_type,specimen_status,urgency,requested_by,requested_by_actor,requested_at,collected_at,completed_at,status,verified_by_actor,has_critical) VALUES"
                        + " ('" + T + "','l" + i + "','f1','A" + i + "','p','n','c','hematology','FBC','blood','completed','routine','d','u','2026-03-02T08:00:00Z','2026-03-02T08:00:00Z'::timestamptz + interval '" + lab[i][0] + " min',"
                        + " '2026-03-02T08:00:00Z'::timestamptz + interval '" + (lab[i][0] + lab[i][1]) + " min','completed','v'," + (i == 2) + ")");
            }
            s.execute("INSERT INTO diagnostics.lab_order (tenant_id,id,facility_id,accession_number,patient_id,patient_name,clinic_number,test_category,test_name,specimen_type,specimen_status,urgency,requested_by,requested_by_actor,requested_at,status) VALUES"
                    + " ('" + T + "','lc','f1','AC','p','n','c','hematology','FBC','blood','rejected','routine','d','u','2026-03-02T08:00:00Z','cancelled')");
            s.execute("INSERT INTO diagnostics.lab_critical_escalation (tenant_id,id,lab_order_id,facility_id,result_version_no,recorded_by_actor,called_person_name,called_person_role,method,called_at,read_back_confirmed,recorded_at) VALUES"
                    + " ('" + T + "','esc1','l2','f1',1,'u','Dr X','doctor','telephone','2026-03-02T10:45:00Z',true,now())");
            // RADIOLOGY: xray 30 and 90 min completed, one still ordered
            s.execute("INSERT INTO diagnostics.radiology_study (tenant_id,id,facility_id,study_number,patient_id,patient_name,study_type,body_part,ordered_at,ordered_by_actor,status,completed_at,completed_by_actor) VALUES"
                    + " ('" + T + "','r1','f1','S1','p','n','xray','chest','2026-03-02T08:00:00Z','u','completed','2026-03-02T08:30:00Z','u'),"
                    + " ('" + T + "','r2','f1','S2','p','n','xray','chest','2026-03-02T08:00:00Z','u','completed','2026-03-02T09:30:00Z','u'),"
                    + " ('" + T + "','r3','f1','S3','p','n','xray','chest','2026-03-02T08:00:00Z','u','ordered',null,null)");
            // INPATIENT: ward W1 capacity 4; 1 bed occupied now; 6 admissions in March, 5 discharged after 2 days each and one still in
            s.execute("INSERT INTO inpatient_acute.ward (tenant_id,id,facility_id,name,category,capacity) VALUES ('" + T + "','w1','f1','W1','general',4)");
            for (int i = 0; i < 4; i++) s.execute("INSERT INTO inpatient_acute.bed (tenant_id,id,facility_id,ward_id,label,status,current_admission_id) VALUES ('" + T + "','b" + i + "','f1','w1','B" + i + "'," + (i == 0 ? "'occupied','a5'" : "'available',null") + ")");
            for (int i = 0; i < 6; i++) {
                boolean out = i < 5;
                s.execute("INSERT INTO inpatient_acute.admission (tenant_id,id,facility_id,patient_id,patient_name,ward_id,bed_id,admitted_at,admitted_by,admitted_by_actor,provisional_diagnosis,status,discharged_at) VALUES"
                        + " ('" + T + "','a" + i + "','f1','p" + i + "','n','w1','b" + (out ? 1 + (i % 3) : 0) + "','2026-03-0" + (i + 1) + "T10:00:00Z','d','u','dx','" + (out ? "discharged" : "admitted") + "',"
                        + (out ? "'2026-03-0" + (i + 3) + "T10:00:00Z'" : "null") + ")");
            }
            // APPOINTMENTS: GEN 3 checked in, 1 no-show, 1 cancelled
            String[] st = {"checked_in", "checked_in", "checked_in", "no_show", "cancelled"};
            for (int i = 0; i < st.length; i++) s.execute("INSERT INTO outpatient_clinical.appointment (tenant_id,id,facility_id,patient_id,visit_type_code,starts_at,ends_at,status,channel,created_by,created_at,updated_at) VALUES"
                    + " ('" + T + "','ap" + i + "','f1','p','GEN','2026-03-02T09:00:00Z','2026-03-02T09:15:00Z','" + st[i] + "','desk','u',now(),now())");
            // QUEUE: TRIAGE waits 5, 15, 25 min; service 10 min each
            for (int i = 0; i < 3; i++) {
                s.execute("INSERT INTO outpatient_clinical.queue_ticket (tenant_id,id,facility_id,patient_id,token_label,service_point_code,status,checked_in_at,created_by,updated_at) VALUES ('" + T + "','q" + i + "','f1','p','T" + i + "','TRIAGE','served','2026-03-02T08:00:00Z','u',now())");
                s.execute("INSERT INTO outpatient_clinical.queue_movement (tenant_id,ticket_id,seq,service_point_code,entered_at,called_at,served_at) VALUES ('" + T + "','q" + i + "',1,'TRIAGE','2026-03-02T08:00:00Z',"
                        + "'2026-03-02T08:00:00Z'::timestamptz + interval '" + (5 + 10 * i) + " min','2026-03-02T08:00:00Z'::timestamptz + interval '" + (15 + 10 * i) + " min')");
            }
            // STOCK: one lot expiring 2026-04-01 (today 2026-03-02 => 30 days), one empty lot (excluded), one far later (outside range)
            s.execute("INSERT INTO orders_medication.stock_lot (tenant_id,id,facility_id,name,generic_name,category,form,unit,min_threshold,batch_number,expiry_date,on_hand) VALUES"
                    + " ('" + T + "','s1','f1','Amoxicillin 500','amoxicillin','antibiotic','tablet','tab',0,'B1','2026-04-01',100),"
                    + " ('" + T + "','s2','f1','Paracetamol','paracetamol','analgesic','tablet','tab',0,'B2','2026-03-20',0),"
                    + " ('" + T + "','s3','f1','ACT','artemether','antimalarial','tablet','tab',0,'B3','2027-06-01',10)");
            // BIRTHS/DEATHS: March: 7 birth notifications, 2 perinatal deaths; 1 ED death
            for (int i = 0; i < 9; i++) s.execute("INSERT INTO inpatient_acute.neonatal_form_record (tenant_id,id,facility_id,patient_id,kind,recorded_by_actor,recorded_at,updated_by_actor,updated_at) VALUES"
                    + " ('" + T + "','n" + i + "','f1','p" + i + "','" + (i < 7 ? "birth_notification" : "perinatal_death_notification") + "','u','2026-03-05T10:00:00Z','u',now())");
            s.execute("INSERT INTO outpatient_clinical.emergency_visit (tenant_id,id,facility_id,patient_id,kind,status,outcome,outcome_at,recorded_by_actor,recorded_at,updated_by_actor,updated_at) VALUES"
                    + " ('" + T + "','ev1','f1','p','emergency_visit','disposition','death','2026-03-06T10:00:00Z','u',now(),'u',now())");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("r_login", "postgres"), "r_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        svc = new ClinicalReportsService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app), new JdbcClinicalReportsReadModel(app),
                Clock.fixed(Instant.parse("2026-03-02T12:00:00Z"), ZoneOffset.UTC));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String role, Set<String> facilities) { return new TenantContext(T, facilities, "u1", Set.of(role), false); }
    private static final TenantContext ADMIN = ctx("admin", Set.of(TenantContext.ALL_FACILITIES));

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static Row row(Table t, String key, Object value) { return t.rows().stream().filter(r -> value.equals(r.values().get(key))).findFirst().orElseThrow(); }

    @Test
    void opdMorbidityGroupsByLeadingIcd10CodeAndSuppressesSmallCells() {
        Table t = svc.run(ADMIN, "opd-morbidity", "2026-03-01", "2026-03-31", null);
        assertThat(t.minCellSize()).isEqualTo(5);
        assertThat(row(t, "icd10", "B54").values().get("encounters")).isEqualTo(10L);
        Row urti = row(t, "icd10", "J06.9");
        assertThat(urti.values().get("encounters")).isNull();
        assertThat(urti.suppressed()).containsExactly("encounters");
        assertThat(row(t, "icd10", "UNCODED").suppressed()).containsExactly("encounters");
        assertThat(ClinicalReports.csv(t, false)).contains("2026-03-02,J06.9,<5");
        // facility scope: f1 only => B54 is 6
        assertThat(row(svc.run(ctx("clinician", Set.of("f1")), "opd-morbidity", "2026-03-01", "2026-03-31", null), "icd10", "B54").values().get("encounters")).isEqualTo(6L);
        assertThat(fail(() -> svc.run(ctx("clinician", Set.of("f1")), "opd-morbidity", "2026-03-01", "2026-03-31", "f2"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void labTurnaroundAndCriticalNotification() {
        Row h = row(svc.run(ADMIN, "lab-turnaround", "2026-03-01", "2026-03-31", null), "testCategory", "hematology");
        assertThat(h.values().get("orders")).isEqualTo(3L);
        assertThat(h.values().get("resulted")).isEqualTo(3L);
        assertThat(h.values().get("medianOrderToCollectMin")).isEqualTo(20.0);
        assertThat(h.values().get("p90OrderToCollectMin")).isEqualTo(28.0);
        assertThat(h.values().get("medianCollectToResultMin")).isEqualTo(60.0);
        assertThat(h.values().get("medianOrderToResultMin")).isEqualTo(80.0);
        Row c = row(svc.run(ctx("lab_technician", Set.of("f1")), "lab-critical-notification", "2026-03-01", "2026-03-31", null), "testCategory", "hematology");
        assertThat(c.values().get("criticalResults")).isEqualTo(1L);
        assertThat(c.values().get("notified")).isEqualTo(1L);
        assertThat(c.values().get("readBackConfirmed")).isEqualTo(1L);
        assertThat(c.values().get("notifiedPct")).isEqualTo(100.0);
        assertThat(c.values().get("medianResultToCallMin")).isEqualTo(15.0);
    }

    @Test
    void radiologyTurnaround() {
        Row x = row(svc.run(ctx("radiographer", Set.of("f1")), "radiology-turnaround", "2026-03-01", "2026-03-31", null), "studyType", "xray");
        assertThat(x.values().get("ordered")).isEqualTo(3L);
        assertThat(x.values().get("completed")).isEqualTo(2L);
        assertThat(x.values().get("medianOrderToCompleteMin")).isEqualTo(60.0);
        assertThat(x.values().get("p90OrderToCompleteMin")).isEqualTo(84.0);
    }

    @Test
    void inpatientCensus() {
        Row w = row(svc.run(ADMIN, "inpatient-census", "2026-03-01", "2026-03-31", null), "ward", "W1");
        assertThat(w.values().get("capacity")).isEqualTo(4L);
        assertThat(w.values().get("occupiedNow")).isEqualTo(1L);
        assertThat(w.values().get("occupancyPctNow")).isEqualTo(25.0);
        assertThat(w.values().get("admissions")).isEqualTo(6L);
        assertThat(w.values().get("discharges")).isEqualTo(5L);
        assertThat(w.values().get("alosDays")).isEqualTo(2.0);
        assertThat(w.values().get("deaths")).isNull();
        // a range with 1 discharge: suppressed
        Row one = row(svc.run(ADMIN, "inpatient-census", "2026-03-03", "2026-03-03", null), "ward", "W1");
        assertThat(one.suppressed()).contains("discharges");
    }

    @Test
    void noShowAndQueueWaiting() {
        Row g = row(svc.run(ctx("triage_nurse", Set.of("f1")), "appointment-no-show", "2026-03-01", "2026-03-31", null), "visitType", "GEN");
        assertThat(g.values().get("booked")).isEqualTo(5L);
        assertThat(g.values().get("noShow")).isEqualTo(1L);
        assertThat(g.values().get("noShowPct")).isEqualTo(25.0);
        Row q = row(svc.run(ADMIN, "queue-waiting-time", "2026-03-01", "2026-03-31", null), "servicePoint", "TRIAGE");
        assertThat(q.values().get("visits")).isEqualTo(3L);
        assertThat(q.values().get("medianWaitMin")).isEqualTo(15.0);
        assertThat(q.values().get("p90WaitMin")).isEqualTo(23.0);
        assertThat(q.values().get("medianServiceMin")).isEqualTo(10.0);
    }

    @Test
    void stockExpiryAndBirthsDeaths() {
        Table s = svc.run(ctx("pharmacist", Set.of("f1")), "stock-expiry", "2026-01-01", "2026-12-31", null);
        assertThat(s.rows()).hasSize(1);
        assertThat(s.rows().get(0).values().get("batch")).isEqualTo("B1");
        assertThat(s.rows().get(0).values().get("daysToExpiry")).isEqualTo(30);
        Row m = row(svc.run(ADMIN, "births-deaths", "2026-03-01", "2026-03-31", null), "month", "2026-03");
        assertThat(m.values().get("birthNotifications")).isEqualTo(7L);
        assertThat(m.values().get("liveBirthCertificates")).isEqualTo(0L);
        assertThat(m.suppressed()).containsExactlyInAnyOrder("perinatalDeaths", "edDeaths");
    }

    @Test
    void rolesFirstThenNoDataSourceThenParameters() {
        assertThat(fail(() -> svc.run(ctx("cashier", Set.of("f1")), "opd-morbidity", null, null, null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.run(ctx("pharmacist", Set.of("f1")), "theatre-utilisation", null, null, null))).isEqualTo(Kind.FORBIDDEN);
        for (String id : List.of("ed-door-to-doctor", "theatre-utilisation", "controlled-substance-register", "stock-valuation", "stock-abc-ven", "immunisation-coverage"))
            assertThat(fail(() -> svc.run(ADMIN, id, null, null, null))).as(id).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.run(ADMIN, "opd-morbidity", null, "2026-03-01", null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.run(ADMIN, "opd-morbidity", "2026-03-02", "2026-03-01", null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.run(ADMIN, "opd-morbidity", "2025-01-01", "2026-03-01", null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.available(ctx("patient", Set.of("f1"))))).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.available(ctx("pharmacist", Set.of("f1")))).extracting(ClinicalReports.Report::id).containsExactlyInAnyOrder("stock-expiry", "controlled-substance-register", "stock-valuation", "stock-abc-ven");
        // another tenant sees only its own row (RLS + predicate)
        var other = svc.run(new TenantContext("ten_r2", Set.of(TenantContext.ALL_FACILITIES), "u", Set.of("admin"), false), "opd-morbidity", "2026-03-01", "2026-03-31", null);
        assertThat(other.rows()).hasSize(1);
        assertThat(other.rows().get(0).suppressed()).containsExactly("encounters");
    }
}
