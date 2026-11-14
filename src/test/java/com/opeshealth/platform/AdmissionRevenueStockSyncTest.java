package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.sync.InpatientSyncHandlers;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.orders_medication.infrastructure.sync.StockSyncHandlers;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Result;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.CallerTransaction;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import com.opeshealth.revenue_cycle.infrastructure.sync.RevenueSyncHandlers;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline sync handlers for admissions (D122), invoices and payments (D123-D125) and stock receipts (D126): platform SyncService + the real handlers joined to
 * the batch transaction, on PostgreSQL as the NOBYPASSRLS role. Create-only, idempotent through the opId AND the recordId, deletes refused, server-owned ids,
 * actors, numbers and money, version mismatches of financial/stock entities go to the review queue, per-tenant module flag OFF => rejected, RLS read and write
 * isolation. Synthetic fixtures only.
 */
class AdmissionRevenueStockSyncTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InpatientService inpatient;
    private static BillingService billing;
    private static SyncService sync;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(AdmissionRevenueStockSyncTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ars_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 10) g");
            // modules ON for ten_s1..ten_s8; ten_s9 / ten_s10 keep every flag OFF (absence of a row)
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_s' || g, f, true FROM generate_series(1, 8) g, "
                    + "unnest(array['api.inpatient_acute','api.revenue_cycle','api.orders_medication']) f");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s10', 'api.revenue_cycle', false)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ars_login", "postgres"), "ars_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        var joined = new CallerTransaction();
        var flags = new JdbcTenantFeatureFlags(joined, app);
        var mapper = JsonMapper.builder().build();

        var iRepo = new JdbcInpatientRepository(app);
        var iDir = new com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory(patients);
        var iEvents = new OutboxInpatientEvents(app);
        inpatient = new InpatientService(tx, iRepo, iDir, iEvents, idem, CLOCK);
        var rRepo = new JdbcRevenueRepository(app);
        var rDir = new com.opeshealth.revenue_cycle.infrastructure.PatientAccessPatientDirectory(patients);
        var rEvents = new OutboxRevenueEvents(app);
        billing = new BillingService(tx, rRepo, rDir, rEvents, idem, CLOCK, 81, 101);
        var sRepo = new JdbcStockRepository(app);
        var sEvents = new OutboxStockEvents(app);

        List<EntitySyncHandler> handlers = new ArrayList<>();
        handlers.add(InpatientSyncHandlers.admission(new InpatientService(joined, iRepo, iDir, iEvents, idem, CLOCK), mapper, flags));
        handlers.addAll(RevenueSyncHandlers.of(new BillingService(joined, rRepo, rDir, rEvents, idem, CLOCK, 81, 101), mapper, flags));
        handlers.addAll(StockSyncHandlers.of(new StockService(joined, sRepo, sEvents, idem, CLOCK), mapper, flags));
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "dev-" + role, Set.of(role), false); }

    private static String patient(String tenant) {
        return patients.register(ctx(tenant, "admin"), "fac_s", new Patient(null, null, null, null, "Synthetic Sync", 40, Patient.Gender.MALE, "+237600000091", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static Change ch(String op, String entity, String id, String action, String payload) { return new Change(op, entity, id, "fac_s", 0, action, payload); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static Result push(TenantContext c, Change ch) { return sync.push(c, List.of(ch)).get(0); }

    // ---- admissions ----------------------------------------------------------------------------------------------------
    @Test
    void admissionsAreCreateOnlyIdempotentAndTheServerOwnsTheBed() {
        var admin = ctx("ten_s1", "admin");
        var c = ctx("ten_s1", "clinician");
        String pid = patient("ten_s1"), pid2 = patient("ten_s1");
        var ward = inpatient.createWard(admin, "fac_s", "Ward S", Inpatient.WardCategory.GENERAL, 2);
        String bed = inpatient.addBed(admin, ward.id(), "S-01").id();
        String json = "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bed + "\",\"wardId\":\"" + ward.id() + "\",\"provisionalDiagnosis\":\"Synthetic dx\","
                + "\"id\":\"forged\",\"status\":\"discharged\",\"admittedAt\":\"1999-01-01T00:00:00Z\",\"admittedByActor\":\"forged\"}";
        assertThat(push(c, ch("op-a1", "admission", "dev-adm-1", "UPSERT", json)).status()).isEqualTo(Status.APPLIED);
        assertThat(push(c, ch("op-a1", "admission", "dev-adm-1", "UPSERT", json)).status()).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-a2", "admission", "dev-adm-1", "UPSERT", json)));                                          // retry, new opId
        assertThat(count(c, "select count(*) from inpatient_acute.admission")).isEqualTo(1);
        assertThat(count(c, "select count(*) from inpatient_acute.admission where id <> 'forged' and status = 'admitted' and admitted_at > '2000-01-01'")).isEqualTo(1);
        assertThat(count(c, "select count(*) from inpatient_acute.bed where id = ? and status = 'occupied'", bed)).isEqualTo(1);
        // a second offline device admitting another patient into the same bed is refused by the server
        List<Result> rs = sync.push(c, List.of(
                ch("op-a3", "admission", "dev-adm-2", "UPSERT", json.replace(pid, pid2)),
                ch("op-a4", "admission", "dev-adm-del", "DELETE", "{}"),
                ch("op-a5", "admission", "dev-adm-3", "UPSERT", "{\"patientId\":\"" + pid2 + "\"}"),
                ch("op-a6", "admission", "dev-adm-4", "UPSERT", "{oops")));
        assertThat(rs.stream().map(Result::status).toList()).containsOnly(Status.REJECTED);
        assertThat(rs.get(1).detail()).contains("cannot be deleted");
        assertThat(count(c, "select count(*) from inpatient_acute.admission")).isEqualTo(1);
        // tenant isolation (read + write) and flag OFF
        assertThat(count(ctx("ten_s2", "clinician"), "select count(*) from inpatient_acute.admission")).isZero();
        assertThat(push(ctx("ten_s2", "clinician"), ch("op-a7", "admission", "dev-adm-5", "UPSERT", json.replace(pid, pid2))).status()).isEqualTo(Status.REJECTED);
        Result off = push(ctx("ten_s9", "clinician"), ch("op-a8", "admission", "dev-adm-6", "UPSERT", json));
        assertThat(off.status()).isEqualTo(Status.REJECTED);
        assertThat(off.detail()).contains("not enabled");
    }

    // ---- invoices and payments -------------------------------------------------------------------------------------------
    private static String invoiceJson(String pid, String extra) {
        return "{\"patientId\":\"" + pid + "\",\"dueDate\":\"" + LocalDate.now().plusDays(30) + "\",\"lines\":[{\"description\":\"Consultation\",\"quantity\":2,\"unitPrice\":5000,\"category\":\"consultation\"}],"
                + "\"tax\":500,\"discount\":0,\"invoiceNumber\":\"INV-FORGED\",\"id\":\"forged\",\"createdByActor\":\"forged\"" + extra + "}";
    }

    @Test
    void invoicesAreCreateOnlyAndTheServerComputesTheMoney() {
        var c = ctx("ten_s3", "admin");
        String pid = patient("ten_s3");
        assertThat(push(c, ch("op-i1", "invoice", "dev-inv-1", "UPSERT", invoiceJson(pid, ",\"totalAmount\":10500"))).status()).isEqualTo(Status.APPLIED);
        assertThat(push(c, ch("op-i1", "invoice", "dev-inv-1", "UPSERT", invoiceJson(pid, ""))).status()).isEqualTo(Status.DUPLICATE);
        assertThat(count(c, "select count(*) from revenue_cycle.invoice where subtotal = 10000 and total_amount = 10500 and balance_due = 10500 and status = 'unpaid' "
                + "and invoice_number <> 'INV-FORGED' and id <> 'forged' and created_by_actor = 'dev-admin'")).isEqualTo(1);
        // a re-send of an existing financial record never merges: version mismatch => review queue, nothing written
        Result again = push(c, ch("op-i2", "invoice", "dev-inv-1", "UPSERT", invoiceJson(pid, "")));
        assertThat(again.status()).isEqualTo(Status.REVIEW_QUEUED);
        assertThat(count(c, "select count(*) from platform.sync_review_queue where entity = 'invoice' and record_id = 'dev-inv-1'")).isEqualTo(1);
        assertThat(count(c, "select count(*) from revenue_cycle.invoice")).isEqualTo(1);
        // client money is never trusted: a wrong total, a forged paid status, a negative price, delete and a client balance are refused
        List<Result> rs = sync.push(c, List.of(
                ch("op-i3", "invoice", "dev-inv-2", "UPSERT", invoiceJson(pid, ",\"totalAmount\":1")),
                ch("op-i4", "invoice", "dev-inv-3", "UPSERT", invoiceJson(pid, ",\"status\":\"paid\"")),
                ch("op-i5", "invoice", "dev-inv-4", "UPSERT", invoiceJson(pid, "").replace("5000", "-5000")),
                ch("op-i6", "invoice", "dev-inv-del", "DELETE", "{}"),
                ch("op-i7", "invoice", "dev-inv-5", "UPSERT", invoiceJson(pid, ",\"balanceDue\":0")),
                ch("op-i8", "invoice", "dev-inv-6", "UPSERT", invoiceJson(pid, ",\"subtotal\":10000"))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.APPLIED);
        assertThat(rs.get(0).detail()).contains("10500");
        assertThat(rs.get(3).detail()).contains("cannot be deleted");
        assertThat(count(c, "select count(*) from revenue_cycle.invoice")).isEqualTo(2);
        // roles: a clinician cannot bill (placeholder roles, D37); tenant isolation; flag OFF (no row, and an explicit false row)
        assertThat(push(ctx("ten_s3", "clinician"), ch("op-i9", "invoice", "dev-inv-7", "UPSERT", invoiceJson(pid, ""))).status()).isEqualTo(Status.REJECTED);
        assertThat(count(ctx("ten_s4", "admin"), "select count(*) from revenue_cycle.invoice")).isZero();
        assertThat(push(ctx("ten_s4", "admin"), ch("op-i10", "invoice", "dev-inv-8", "UPSERT", invoiceJson(pid, ""))).status()).isEqualTo(Status.REJECTED);
        assertThat(push(ctx("ten_s9", "admin"), ch("op-i11", "invoice", "dev-inv-9", "UPSERT", invoiceJson(pid, ""))).detail()).contains("not enabled");
        assertThat(push(ctx("ten_s10", "admin"), ch("op-i12", "invoice", "dev-inv-10", "UPSERT", invoiceJson(pid, ""))).detail()).contains("not enabled");
    }

    @Test
    void paymentsAreCreateOnlyAndCannotOverpay() {
        var c = ctx("ten_s5", "admin");
        String pid = patient("ten_s5");
        var inv = billing.createInvoice(c, new BillingService.InvoiceInput(pid, LocalDate.now().plusDays(30), null,
                List.of(new com.opeshealth.revenue_cycle.domain.Billing.Line("Ward day", 1, 20000, com.opeshealth.revenue_cycle.domain.Billing.Category.WARD)), 0, 0, null), "inv-s5");
        String pay = "{\"invoiceId\":\"" + inv.id() + "\",\"amount\":15000,\"method\":\"cash\",\"paymentNumber\":\"PAY-FORGED\",\"recordedByActor\":\"forged\",\"balanceDue\":0}";
        assertThat(push(c, ch("op-p1", "payment", "dev-pay-1", "UPSERT", pay)).status()).isEqualTo(Status.APPLIED);
        assertThat(push(c, ch("op-p1", "payment", "dev-pay-1", "UPSERT", pay)).status()).isEqualTo(Status.DUPLICATE);
        assertThat(push(c, ch("op-p2", "payment", "dev-pay-1", "UPSERT", pay)).status()).isEqualTo(Status.REVIEW_QUEUED);   // re-send => human review, never a 2nd payment
        assertThat(count(c, "select count(*) from revenue_cycle.payment")).isEqualTo(1);
        assertThat(count(c, "select count(*) from revenue_cycle.payment where payment_number <> 'PAY-FORGED' and recorded_by_actor = 'dev-admin'")).isEqualTo(1);
        assertThat(count(c, "select count(*) from revenue_cycle.invoice where id = ? and balance_due = 5000 and status = 'partial'", inv.id())).isEqualTo(1);   // the client's balanceDue:0 was ignored
        List<Result> rs = sync.push(c, List.of(
                ch("op-p3", "payment", "dev-pay-2", "UPSERT", pay.replace("15000", "6000")),                       // exceeds the 5000 balance
                ch("op-p4", "payment", "dev-pay-3", "UPSERT", pay.replace("cash", "mobile_money")),                 // non-cash without reference
                ch("op-p5", "payment", "dev-pay-4", "UPSERT", pay.replace("cash", "barter")),
                ch("op-p6", "payment", "dev-pay-del", "DELETE", "{}"),
                ch("op-p7", "payment", "dev-pay-5", "UPSERT", pay.replace("15000", "5000"))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.APPLIED);
        assertThat(count(c, "select count(*) from revenue_cycle.invoice where id = ? and balance_due = 0 and status = 'paid'", inv.id())).isEqualTo(1);
        assertThat(count(ctx("ten_s6", "admin"), "select count(*) from revenue_cycle.payment")).isZero();
        assertThat(push(ctx("ten_s6", "admin"), ch("op-p8", "payment", "dev-pay-6", "UPSERT", pay)).status()).isEqualTo(Status.REJECTED);   // invoice invisible to that tenant
        Integer touched = tx.execute(ctx("ten_s6", "admin"), () -> app.update("update revenue_cycle.invoice set balance_due = 0 where id = ?", inv.id()));
        assertThat(touched).isZero();                                                                                         // RLS write isolation
        assertThat(count(c, "select count(*) from revenue_cycle.payment")).isEqualTo(2);
    }

    // ---- stock receipts --------------------------------------------------------------------------------------------------
    @Test
    void stockReceiptsAreCreateOnlyAndFacilityBound() {
        var c = ctx("ten_s7", "clinician");
        String json = "{\"name\":\"Synthetic Tab\",\"genericName\":\"synthetic\",\"category\":\"analgesic\",\"form\":\"tablet\",\"unit\":\"tab\",\"quantity\":100,\"minThreshold\":10,"
                + "\"batchNumber\":\"B-S7\",\"expiryDate\":\"2031-01-31\",\"onHand\":999999,\"id\":\"forged\"}";
        assertThat(push(c, ch("op-s1", "stock_receipt", "dev-rcv-1", "UPSERT", json)).status()).isEqualTo(Status.APPLIED);
        assertThat(push(c, ch("op-s1", "stock_receipt", "dev-rcv-1", "UPSERT", json)).status()).isEqualTo(Status.DUPLICATE);
        assertThat(push(c, ch("op-s2", "stock_receipt", "dev-rcv-1", "UPSERT", json)).status()).isEqualTo(Status.REVIEW_QUEUED);
        assertThat(count(c, "select count(*) from orders_medication.stock_lot where on_hand = 100 and id <> 'forged' and facility_id = 'fac_s'")).isEqualTo(1);
        List<Result> rs = sync.push(c, List.of(
                ch("op-s3", "stock_receipt", "dev-rcv-2", "UPSERT", json.replace("{\"name\"", "{\"facilityId\":\"fac_other\",\"name\"")),
                ch("op-s4", "stock_receipt", "dev-rcv-3", "UPSERT", json.replace("tablet", "potion")),
                ch("op-s5", "stock_receipt", "dev-rcv-4", "UPSERT", json.replace("2031-01-31", "soon")),
                ch("op-s6", "stock_receipt", "dev-rcv-del", "DELETE", "{}"),
                ch("op-s7", "stock_receipt", "dev-rcv-5", "UPSERT", json.replace("B-S7", "B-S7b"))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.APPLIED);
        assertThat(rs.get(3).detail()).contains("cannot be deleted");
        assertThat(count(c, "select count(*) from orders_medication.stock_lot")).isEqualTo(2);
        assertThat(count(ctx("ten_s8", "clinician"), "select count(*) from orders_medication.stock_lot")).isZero();
        assertThat(push(ctx("ten_s9", "clinician"), ch("op-s8", "stock_receipt", "dev-rcv-6", "UPSERT", json)).detail()).contains("not enabled");
        assertThat(count(ctx("ten_s9", "clinician"), "select count(*) from orders_medication.stock_lot")).isZero();
    }
}
