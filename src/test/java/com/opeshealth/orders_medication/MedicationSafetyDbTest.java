package com.opeshealth.orders_medication;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.diagnostics.application.bloodbank.BloodBankRecords;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.orders_medication.application.MedicationSafetyService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.*;
import com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code;
import com.opeshealth.orders_medication.infrastructure.JdbcSafetyDatasetRepository;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.FeatureNotEnabledException;
import com.opeshealth.platform.application.records.ClinicalRecordService.CreateInput;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Medication safety dataset import and check on real PostgreSQL as the NOBYPASSRLS app role; crossmatch_decision form kind. Synthetic codes only. */
class MedicationSafetyDbTest {
    private static ClinicalRecordsDb db;
    private static MedicationSafetyService on, off;
    private static final String DS = """
        {"schema":"opes.medication-safety.dataset/1","source":"Synthetic","sourceVersion":"%s","licence":"test",
         "interactions":[{"a":{"system":"RxNorm","code":"1001"},"b":{"system":"RxNorm","code":"1002"},"severity":"major"}]}""";

    @BeforeAll static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_ms", "api.blood_bank");
        var repo = new JdbcSafetyDatasetRepository(db.app);
        on = new MedicationSafetyService(db.tx, repo, Clock.systemUTC()).withGates((c, g) -> true);
        off = new MedicationSafetyService(db.tx, repo, Clock.systemUTC()).withGates(ClinicalGates.ALL_OFF);
    }
    @AfterAll static void stop() throws Exception { db.close(); }

    @Test void importVersioningIdempotencyAndTenantIsolation() {
        var t1 = ctx("ten_ms1", "pharmacist", "f1"); var t2 = ctx("ten_ms2", "pharmacist", "f1");
        var a = on.importDataset(t1, json(DS.formatted("v1")), "k1");
        assertThat(a.dataset().version()).isEqualTo(1);
        assertThat(on.importDataset(t1, json(DS.formatted("v1")), "k1").replay()).isTrue();
        assertThatThrownBy(() -> on.importDataset(t1, json(DS.formatted("other")), "k1")).isInstanceOf(StockException.class).hasMessageContaining("different dataset");
        var b = on.importDataset(t1, json(DS.formatted("v2")), "k2");
        assertThat(b.dataset().version()).isEqualTo(2);
        assertThat(on.active(t1).orElseThrow().version()).isEqualTo(2);
        assertThat(on.list(t1, 10)).hasSize(2);
        assertThat(db.count(t1, "select count(*) from orders_medication.safety_dataset where active")).isEqualTo(1);
        assertThat(on.list(t2, 10)).isEmpty();                                   // RLS: other tenant sees nothing
        assertThat(db.count(t2, "select count(*) from orders_medication.safety_dataset")).isZero();
        assertThatThrownBy(() -> on.check(t2, new Request(List.of(new Line(new Code("RxNorm", "1"), null, null)), List.of(), List.of(), null, null)))
                .isInstanceOf(StockException.class).hasMessageContaining("no medication safety dataset");
        var r = on.check(t1, new Request(List.of(new Line(new Code("RxNorm", "1001"), null, null)), List.of(new Line(new Code("RxNorm", "1002"), null, null)), List.of(new Code("RxNorm", "9")), null, null));
        assertThat(r.result().findings()).anyMatch(f -> f.type().equals("interaction"));
        assertThat(r.result().review()).contains("Clinician review required");
    }

    @Test void roleGateAndValidation() {
        var ph = ctx("ten_ms3", "pharmacist", "f1");
        assertThatThrownBy(() -> on.importDataset(ctx("ten_ms3", "clinician", "f1"), json(DS.formatted("v1")), "k")).isInstanceOf(StockException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> off.importDataset(ph, json(DS.formatted("v1")), "k")).isInstanceOf(FeatureNotEnabledException.class);
        assertThatThrownBy(() -> on.importDataset(ph, json("{\"schema\":\"bad\"}"), "k")).isInstanceOf(StockException.class).hasMessageContaining("validation");
        assertThatThrownBy(() -> on.importDataset(ph, json(DS.formatted("v1")), " ")).isInstanceOf(StockException.class).hasMessageContaining("Idempotency-Key");
        assertThat(db.count(ph, "select count(*) from orders_medication.safety_dataset")).isZero();
    }

    @Test void crossmatchDecisionKindIsAcceptedByTheFormRecordTable() {
        var dir = new PatientAccessPatientDirectory(db.patients);
        var ev = new OutboxDiagnosticsEvents(db.app);
        var svc = db.service(BloodBankRecords.FORM_RECORDS, dir::find, ev::publish);
        var rec = svc.create(ctx("ten_ms1", "clinician", "f1"), new CreateInput("crossmatch_decision", null, null, "f1", "XM-1", json("{\"decision\":\"ABO_RH_COMPATIBLE\"}"), null), "xm1");
        assertThat(rec.kind()).isEqualTo("crossmatch_decision");
    }

    @Test void concurrentImportsSerializePerTenantNeverRawConstraintViolation() throws Exception {
        var t = ctx("ten_ms4", "pharmacist", "f1");
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var gate = new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.function.Function<String, java.util.concurrent.Future<Object>> go = key -> pool.submit(() -> {
                gate.await();
                try { return on.importDataset(t, json(DS.formatted("c")), key); } catch (StockException e) { return e; }
            });
            var f1 = go.apply("ck"); var f2 = go.apply("ck");
            gate.countDown();
            var r = List.of(f1.get(30, java.util.concurrent.TimeUnit.SECONDS), f2.get(30, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(r).allSatisfy(o -> assertThat(o).isInstanceOf(MedicationSafetyService.ImportResult.class));
            assertThat(r.stream().filter(o -> ((MedicationSafetyService.ImportResult) o).replay()).count()).isEqualTo(1);
            assertThat(db.count(t, "select count(*) from orders_medication.safety_dataset")).isEqualTo(1);
        } finally { pool.shutdownNow(); }
        var pool2 = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var fa = pool2.submit(() -> on.importDataset(t, json(DS.formatted("a")), "ka"));
            var fb = pool2.submit(() -> on.importDataset(t, json(DS.formatted("b")), "kb"));
            assertThat(java.util.Set.of(fa.get(30, java.util.concurrent.TimeUnit.SECONDS).dataset().version(), fb.get(30, java.util.concurrent.TimeUnit.SECONDS).dataset().version())).hasSize(2);
            assertThat(db.count(t, "select count(*) from orders_medication.safety_dataset where active")).isEqualTo(1);
        } finally { pool2.shutdownNow(); }
    }
}
