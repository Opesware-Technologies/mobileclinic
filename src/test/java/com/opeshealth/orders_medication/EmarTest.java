package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.EmarService;
import com.opeshealth.orders_medication.application.EmarService.*;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.infrastructure.JdbcEmarRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** eMAR (module 19): five rights, windows, not-given reasons, high-alert double check. Synthetic data, real PostgreSQL as the NOBYPASSRLS app role. */
class EmarTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static EmarService svc;
    static final java.util.Map<String, List<String>> ALLERGIES = new java.util.HashMap<>();
    static final java.util.Map<String, Staff> STAFF = new java.util.HashMap<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmarTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE em_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 4) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("em_login", "postgres"), "em_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new EmarService(tx, new JdbcEmarRepository(app), new EmarService.PatientLookup() {
            @Override public Optional<PatientRef> find(TenantContext c, String id) { return Optional.of(new PatientRef(id, "f1")); }
            @Override public Optional<String> wristbandPatient(TenantContext c, String code) { return code.startsWith("WB-") ? Optional.of(code.substring(3)) : Optional.empty(); }
            @Override public List<String> allergies(TenantContext c, String id) { return ALLERGIES.getOrDefault(id, List.of()); }
        }, new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withStaff((c, id) -> Optional.ofNullable(STAFF.get(id)));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String actor) {
        // feat/rbac-tightening: an admin no longer gives or orders medication; the tests' "admin" is the clinic lead who also holds the clinician role
        return new TenantContext(t, Set.of("*"), actor, "admin".equals(role) ? Set.of("admin", "clinician") : Set.of(role), false);
    }
    private static StockException fail(Runnable r) { try { r.run(); } catch (StockException e) { return e; } throw new AssertionError("expected StockException"); }
    private static OrderInput order(String code, String cls, Instant at, boolean tc) { return new OrderInput("p1", code, "Drug", cls, new BigDecimal("500"), "mg", "oral", tc, List.of(at)); }
    /** Manual product identification (with reason) plus a wristband scan of p1. */
    private static Presented ok(String code) { return p("WB-p1", code, new BigDecimal("500.0"), "MG", "ORAL", null, null); }
    private static Presented p(String band, String code, BigDecimal dose, String unit, String route, String witness, String late) {
        return new Presented("wristband_scan", band, null, null, true, null, "pack label torn", code, dose, unit, route, witness, late, null);
    }

    @Test
    void fiveRightsAreCheckedByTheServer() {
        var doc = ctx("ten_m1", "clinician", "doc");
        var nurse = ctx("ten_m1", "triage_nurse", "nurse1");
        var r = svc.createOrder(doc, order("amox500", null, Instant.now(), false), "o1");
        var task = r.tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, task.id(), p("WB-other", "amox500", new BigDecimal("500"), "mg", "oral", null, null), "a")).getMessage()).contains("patient");
        assertThat(fail(() -> svc.administer(nurse, task.id(), p("WB-p1", "wrong", new BigDecimal("250"), "mg", "iv", null, null), "a")).getMessage()).contains("drug, dose, route");
        assertThat(svc.tasks(nurse, "p1", "scheduled", null, 10)).hasSize(1);      // nothing recorded by failed checks
        var done = svc.administer(nurse, task.id(), ok("AMOX500"), "a1");
        assertThat(done.status()).isEqualTo("given");
        assertThat(done.withinWindow()).isTrue();
        assertThat(fail(() -> svc.administer(ctx("ten_m1", "triage_nurse", "nurse2"), task.id(), ok("amox500"), "a2")).kind()).isEqualTo(Kind.CONFLICT);
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("update orders_medication.emar_administration set status = 'scheduled'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("delete from orders_medication.emar_administration"))).isInstanceOf(Exception.class);
    }

    @Test
    void windowIsConfigurableAndLateNeedsAReason() {
        var admin = ctx("ten_m2", "admin", "adm");
        var late = Instant.now().minus(3, ChronoUnit.HOURS);
        var t1 = svc.createOrder(admin, order("c1", null, late, false), "o").tasks().get(0);
        assertThat(fail(() -> svc.administer(admin, t1.id(), ok("c1"), "k")).getMessage()).contains("time");
        var d = svc.administer(admin, t1.id(), p("WB-p1", "c1", new BigDecimal("500"), "mg", "oral", null, "ward emergency"), "k");
        assertThat(d.withinWindow()).isFalse();
        assertThat(svc.config(admin).windowMinutes()).isEqualTo(60);
        assertThat(svc.config(admin).configured()).isFalse();
        var cfg = svc.putConfig(admin, 0, 240, 30);
        assertThat(fail(() -> svc.putConfig(admin, 0, 10, 10)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(cfg.version()).isEqualTo(1);
        var t2 = svc.createOrder(admin, order("c2", null, late, false), "o2").tasks().get(0);
        assertThat(svc.administer(admin, t2.id(), ok("c2"), "k2").withinWindow()).isTrue();   // 3h is inside the configured 240 min
    }

    @Test
    void notGivenNeedsReasonAndHighAlertNeedsDifferentSecondChecker() {
        var admin = ctx("ten_m3", "admin", "adm");
        var nurse = ctx("ten_m3", "triage_nurse", "n1");
        var t = svc.createOrder(admin, order("ins1", "insulin, subcutaneous and IV", Instant.now(), true), "o").tasks().get(0);
        assertThat(fail(() -> svc.notGiven(nurse, t.id(), "held", null, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.notGiven(nurse, t.id(), "given", "other", "x")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.administer(nurse, t.id(), ok("ins1"), "k").status()).isEqualTo("given");   // list not yet loaded: no double check
        assertThat(svc.importIsmp(admin)).isGreaterThan(20);
        assertThat(svc.importIsmp(admin)).isZero();
        var t2 = svc.createOrder(admin, order("ins1", "Insulin, subcutaneous and IV", Instant.now(), true), "o2").tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, t2.id(), ok("ins1"), "k2")).getMessage()).contains("double check");
        assertThat(fail(() -> svc.administer(nurse, t2.id(), p("WB-p1", "ins1", new BigDecimal("500"), "mg", "oral", "forged-token", null), "k2")).getMessage()).contains("invalid, used or expired");
        assertThat(fail(() -> svc.witness(nurse, t2.id(), "n1", "123456")).getMessage()).contains("different person");
        STAFF.put("n2", new Staff("n2", true, Set.of("triage_nurse"), Set.of("f1")));
        svc.setWitnessPin(ctx("ten_m3", "triage_nurse", "n2"), "482913", null);
        var g = svc.witness(nurse, t2.id(), "n2", "482913");
        assertThat(svc.administer(nurse, t2.id(), p("WB-p1", "ins1", new BigDecimal("500"), "mg", "oral", g.witnessToken(), null), "k2").secondChecker()).isEqualTo("n2");
        var t3 = svc.createOrder(admin, order("para", null, Instant.now(), false), "o3").tasks().get(0);
        assertThat(svc.notGiven(nurse, t3.id(), "refused", "patient_refused", null).status()).isEqualTo("refused");
        assertThat(fail(() -> svc.createOrder(nurse, order("x", null, Instant.now(), false), "o4")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.tasks(ctx("ten_m1", "admin", "z"), null, null, null, 50)).extracting(a -> a.orderId()).doesNotContain(t3.orderId());   // tenant isolation
    }

    @Test
    void newerOrderTasksAreNotHiddenByOlderTasksOfTheSamePatient() {
        var admin = ctx("ten_m4", "admin", "adm");
        for (int o = 0; o < 3; o++) {
            final int base = o * 200;
            svc.createOrder(admin, new OrderInput("p1", "old" + o, "Drug", null, new BigDecimal("500"), "mg", "oral", false,
                    java.util.stream.IntStream.range(0, 200).mapToObj(i -> Instant.parse("2030-01-01T00:00:00Z").plusSeconds(60L * (base + i))).toList()), "big" + o);
        }
        var newer = svc.createOrder(admin, order("new1", null, Instant.parse("2031-01-01T00:00:00Z"), false), "newer");
        assertThat(newer.tasks()).hasSize(1);
        assertThat(svc.order(admin, newer.order().id()).tasks()).hasSize(1);
    }

    @Test
    void wristbandIsResolvedByTheServerAndManualIdNeedsAReason() {
        var admin = ctx("ten_m1", "admin", "adm");
        var nurse = ctx("ten_m1", "triage_nurse", "nw");
        var t = svc.createOrder(admin, order("wb1", null, Instant.now(), false), "wb-o").tasks().get(0);
        var typed = new Presented("wristband_scan", "p1", null, null, true, null, "x", "wb1", new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, t.id(), typed, "w1")).getMessage()).contains("wristband not recognised");
        var noReason = new Presented("manual_override", null, "p1", null, true, null, "x", "wb1", new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, t.id(), noReason, "w1")).getMessage()).contains("needs a reason");
        var unconfirmed = new Presented("wristband_scan", "WB-p1", null, null, false, null, "x", "wb1", new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, t.id(), unconfirmed, "w1")).getMessage()).contains("two patient identifiers");
        assertThat(fail(() -> svc.administer(nurse, t.id(), new Presented("typed", null, "p1", null, true, null, "x", "wb1", new BigDecimal("500"), "mg", "oral", null, null, null), "w1")).kind()).isEqualTo(Kind.INVALID);
        var manual = new Presented("manual_override", null, "p1", "wristband damaged", true, null, "x", "wb1", new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(svc.administer(nurse, t.id(), manual, "w1").status()).isEqualTo("given");
        assertThat(tx.execute(nurse, () -> app.queryForObject("select patient_id_method || '|' || patient_id_reason from orders_medication.emar_administration where tenant_id = 'ten_m1' and id = ?", String.class, t.id())))
                .isEqualTo("manual_override|wristband damaged");
    }

    @Test
    void medicationBarcodeIsMatchedToTheOrderedDrug() {
        var admin = ctx("ten_m2", "admin", "adm");
        var nurse = ctx("ten_m2", "triage_nurse", "nb");
        assertThat(fail(() -> svc.addProductBarcode(nurse, "09506000134352", "amx", null, null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        svc.addProductBarcode(ctx("ten_m2", "pharmacist", "ph"), "(01)09506000134352(17)301231(10)LOT7", "amx", "Amoxicillin 500 mg caps", null, null);
        svc.addProductBarcode(admin, "4006381333931", "para", "Paracetamol 500 mg", null, null);   // EAN-13 stored as GTIN-14
        assertThat(svc.productBarcodes(nurse, "amx", 10)).extracting(b -> b.barcode() + "/" + b.lotNumber()).containsExactly("09506000134352/LOT7");
        var t = svc.createOrder(admin, order("amx", null, Instant.now(), false), "bc-o").tasks().get(0);
        java.util.function.Function<String, Presented> scan = code -> new Presented("wristband_scan", "WB-p1", null, null, true, code, null, null, new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, t.id(), scan.apply("04006381333931"), "b")).getMessage()).contains("wrong drug");
        assertThat(fail(() -> svc.administer(nurse, t.id(), scan.apply("0000000000000"), "b")).getMessage()).contains("not registered");
        assertThat(fail(() -> svc.administer(nurse, t.id(), scan.apply("]d201095060001343521720010110OLD"), "b")).getMessage()).contains("expired");
        assertThat(fail(() -> svc.administer(nurse, t.id(), new Presented("wristband_scan", "WB-p1", null, null, true, null, null, "amx", new BigDecimal("500"), "mg", "oral", null, null, null), "b")).getMessage()).contains("give a reason");
        assertThat(svc.administer(nurse, t.id(), scan.apply("0109506000134352\u001d10LOT7"), "b").status()).isEqualTo("given");
    }

    @Test
    void scanResolvesThroughTheProductMasterFirstAndFallsBackToTheEmarBarcodeTable() {
        // integration W1+W5: product_identifier (barcode -> facility stock item -> its ATC/SNOMED code) is checked first; emar_product_barcode is the fallback
        var master = new EmarService(tx, new JdbcEmarRepository(app), new EmarService.PatientLookup() {
            @Override public Optional<PatientRef> find(TenantContext c, String id) { return Optional.of(new PatientRef(id, "f1")); }
            @Override public Optional<String> wristbandPatient(TenantContext c, String code) { return code.startsWith("WB-") ? Optional.of(code.substring(3)) : Optional.empty(); }
            @Override public List<String> allergies(TenantContext c, String id) { return List.of(); }
        }, new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withProductIdentifiers(new com.opeshealth.orders_medication.infrastructure.JdbcProductIdentifierRepository(app));
        var admin = ctx("ten_m4", "admin", "adm4");
        var nurse = ctx("ten_m4", "triage_nurse", "n4");
        tx.execute(admin, () -> {
            String ins = "insert into orders_medication.product_identifier (tenant_id, id, facility_id, item_name, kind, value, created_by, created_at) values ('ten_m4', ?, 'f1', 'Ceftriaxone 1 g (synthetic)', ?, ?, 'adm4', now())";
            app.update(ins, "pi1", "barcode", "5012345678900");        // stored as EAN-13 by pharmacy; the scan arrives as a GS1 GTIN-14
            app.update(ins, "pi2", "atc", "J01DD04");
            return null;
        });
        master.addProductBarcode(admin, "4006381333931", "para", "Paracetamol 500 mg", null, null);   // legacy eMAR table only
        var t = master.createOrder(admin, new OrderInput("p1", "J01DD04", "Ceftriaxone", null, new BigDecimal("1"), "g", "iv", false, List.of(Instant.now())), "pm-o").tasks().get(0);
        java.util.function.Function<String, Presented> scan = code -> new Presented("wristband_scan", "WB-p1", null, null, true, code, null, null, new BigDecimal("1"), "g", "iv", null, null, null);
        assertThat(fail(() -> master.administer(nurse, t.id(), scan.apply("4006381333931"), "pm")).getMessage()).contains("wrong drug").contains("Paracetamol");   // fallback table answered
        assertThat(fail(() -> master.administer(nurse, t.id(), scan.apply("(01)05012345678900(17)200131"), "pm")).getMessage()).contains("expired");          // GS1 expiry still enforced
        assertThat(fail(() -> master.administer(nurse, t.id(), scan.apply("0000000000000"), "pm")).getMessage()).contains("not registered");
        assertThat(master.administer(nurse, t.id(), scan.apply("(01)05012345678900(17)301231"), "pm").status()).isEqualTo("given");                          // product master answered
    }

    @Test
    void allergyCheckWarnsOrStops() {
        var admin = ctx("ten_m4", "admin", "adm");
        var nurse = ctx("ten_m4", "triage_nurse", "na");
        ALLERGIES.put("pa", List.of("Penicillin (rash)"));
        ALLERGIES.put("pb", List.of("amoxicillin"));
        var warn = svc.createOrder(admin, new OrderInput("pa", "amx", "Amoxicillin", "penicillins", new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now())), "al1").tasks().get(0);
        assertThat(svc.safety(nurse, warn.id()).allergyLevel()).isEqualTo("warning");
        var body = new Presented("wristband_scan", "WB-pa", null, null, true, null, "x", "amx", new BigDecimal("500"), "mg", "oral", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, warn.id(), body, "a")).getMessage()).contains("allergy warning");
        var overridden = new Presented("wristband_scan", "WB-pa", null, null, true, null, "x", "amx", new BigDecimal("500"), "mg", "oral", null, null, "tolerated amoxicillin 2025, prescriber aware");
        assertThat(svc.administer(nurse, warn.id(), overridden, "a").status()).isEqualTo("given");
        var stop = svc.createOrder(admin, new OrderInput("pb", "amx", "Amoxicillin", "penicillins", new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now())), "al2").tasks().get(0);
        assertThat(svc.safety(nurse, stop.id()).allergyLevel()).isEqualTo("stop");
        var stopBody = new Presented("wristband_scan", "WB-pb", null, null, true, null, "x", "amx", new BigDecimal("500"), "mg", "oral", null, null, "override");
        assertThat(fail(() -> svc.administer(nurse, stop.id(), stopBody, "s")).getMessage()).contains("hard stop");
    }

    @Test
    void secondCheckerMustBeARealActiveUserWithTheRightRoleAndPin() {
        var admin = ctx("ten_m4", "admin", "adm");
        var nurse = ctx("ten_m4", "triage_nurse", "giver");
        svc.addHighAlert(admin, "hep", null, null);
        var t = svc.createOrder(admin, order("hep", null, Instant.now(), false), "w-o").tasks().get(0);
        assertThat(svc.safety(nurse, t.id()).highAlert()).isTrue();
        assertThat(fail(() -> svc.witness(nurse, t.id(), "ghost", "111222")).getMessage()).contains("not a user");
        STAFF.put("cashier1", new Staff("cashier1", true, Set.of("cashier"), Set.of("*")));
        assertThat(fail(() -> svc.witness(nurse, t.id(), "cashier1", "111222")).getMessage()).contains("doctor or nurse");
        STAFF.put("gone", new Staff("gone", false, Set.of("triage_nurse"), Set.of("*")));
        assertThat(fail(() -> svc.witness(nurse, t.id(), "gone", "111222")).getMessage()).contains("not active");
        STAFF.put("elsewhere", new Staff("elsewhere", true, Set.of("clinician"), Set.of("f9")));
        assertThat(fail(() -> svc.witness(nurse, t.id(), "elsewhere", "111222")).getMessage()).contains("facility");
        STAFF.put("w1", new Staff("w1", true, Set.of("clinician"), Set.of("f1")));
        assertThat(fail(() -> svc.witness(nurse, t.id(), "w1", "111222")).getMessage()).contains("not set");
        var w = ctx("ten_m4", "clinician", "w1");
        assertThat(fail(() -> svc.setWitnessPin(w, "111111", null)).kind()).isEqualTo(Kind.INVALID);
        svc.setWitnessPin(w, "730194", null);
        assertThat(fail(() -> svc.setWitnessPin(w, "555123", "000000")).getMessage()).contains("wrong");
        for (int i = 0; i < 3; i++) assertThat(fail(() -> svc.witness(nurse, t.id(), "w1", "999999")).getMessage()).contains("wrong");   // 1 failure above + 3 = 4
        assertThat(fail(() -> svc.witness(nurse, t.id(), "w1", "999999")).getMessage()).contains("locked");
        assertThat(fail(() -> svc.witness(nurse, t.id(), "w1", "730194")).getMessage()).contains("locked");   // even the right PIN while locked
        svc.resetWitnessPin(admin, "w1");
        svc.setWitnessPin(w, "730194", null);
        var g = svc.witness(nurse, t.id(), "w1", "730194");
        var other = ctx("ten_m4", "triage_nurse", "someone-else");
        var body = new Presented("wristband_scan", "WB-p1", null, null, true, null, "x", "hep", new BigDecimal("500"), "mg", "oral", g.witnessToken(), null, null);
        assertThat(fail(() -> svc.administer(other, t.id(), body, "h")).getMessage()).contains("invalid, used or expired");   // token is bound to the giver
        var done = svc.administer(nurse, t.id(), body, "h");
        assertThat(done.secondChecker()).isEqualTo("w1");
    }

    @Test
    void offlineHighAlertDoseSyncsWithAPinVerifiedAtSync() {
        var admin = ctx("ten_m2", "admin", "adm");
        var nurse = ctx("ten_m2", "triage_nurse", "off-giver");
        svc.addHighAlert(admin, "kcl", null, null);
        STAFF.put("off-w", new Staff("off-w", true, Set.of("clinician"), Set.of("f1")));
        STAFF.put("off-ph", new Staff("off-ph", true, Set.of("pharmacist"), Set.of("f1")));
        svc.setWitnessPin(ctx("ten_m2", "clinician", "off-w"), "604182", null);
        assertThat(fail(() -> svc.setWitnessPin(ctx("ten_m2", "pharmacist", "off-ph"), "604182", null)).kind()).isEqualTo(Kind.FORBIDDEN);   // doctors and nurses only
        Instant bedside = Instant.now().minus(20, ChronoUnit.MINUTES);
        var t = svc.createOrder(admin, order("kcl", null, bedside, false), "off-o").tasks().get(0);
        var body = p("WB-p1", "kcl", new BigDecimal("500"), "mg", "oral", null, null);
        var offline = new Timing(bedside, Instant.now(), true);
        assertThat(fail(() -> svc.administer(nurse, t.id(), body, "off", Timing.NONE, new OfflineWitness("off-w", "604182", bedside))).kind()).isEqualTo(Kind.INVALID);   // online must use the token flow
        assertThat(fail(() -> svc.administer(nurse, t.id(), body, "off", offline, new OfflineWitness("off-ph", "604182", bedside))).getMessage()).contains("doctor or nurse");
        assertThat(fail(() -> svc.administer(nurse, t.id(), body, "off", offline, new OfflineWitness("off-w", "000999", bedside))).getMessage()).contains("wrong");
        // the refusal left a pending review row (admins are notified from it) and counted toward lockout
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from orders_medication.emar_offline_review where tenant_id = 'ten_m2' and task_id = ?", Integer.class, t.id()))).isEqualTo(1);
        assertThat(tx.execute(admin, () -> app.queryForObject("select failed_attempts from orders_medication.emar_witness_pin where tenant_id = 'ten_m2' and subject_id = 'off-w'", Integer.class))).isEqualTo(1);
        var done = svc.administer(nurse, t.id(), body, "off", offline, new OfflineWitness("off-w", "604182", bedside));
        assertThat(done.secondChecker()).isEqualTo("off-w");
        assertThat(tx.execute(admin, () -> app.queryForObject("select second_check_method || '|' || (witnessed_at = ?) || '|' || recorded_offline from orders_medication.emar_administration where tenant_id = 'ten_m2' and id = ?",
                String.class, java.sql.Timestamp.from(bedside.truncatedTo(ChronoUnit.MICROS)), t.id()))).isEqualTo("witness_pin_offline|true|true");
    }

    @Test
    void prnFieldsComeFromTheOrderAndAreNeverInvented() {
        var admin = ctx("ten_m3", "admin", "adm");
        var prn = svc.createOrder(admin, new OrderInput("p1", "para", "Paracetamol", null, new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now()), true, 240), "prn1");
        assertThat(svc.order(admin, prn.order().id()).order().prn()).isTrue();
        assertThat(svc.order(admin, prn.order().id()).order().prnMinIntervalMinutes()).isEqualTo(240);
        var noInterval = svc.createOrder(admin, new OrderInput("p1", "para", "Paracetamol", null, new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now()), true, null), "prn2");
        assertThat(svc.order(admin, noInterval.order().id()).order().prnMinIntervalMinutes()).isNull();
        var regular = svc.createOrder(admin, order("reg", null, Instant.now(), false), "prn3");
        assertThat(regular.order().prn()).isFalse();
        assertThat(fail(() -> svc.createOrder(admin, new OrderInput("p1", "x", "X", null, new BigDecimal("1"), "mg", "oral", false, List.of(Instant.now()), false, 60), "prn4")).kind()).isEqualTo(Kind.INVALID);
    }

    /** PRN tests use their own patient pq so the scheduled-task counts of p1 elsewhere are unaffected. */
    private static Presented okq(String code) { return p("WB-pq", code, new BigDecimal("500.0"), "MG", "ORAL", null, null); }
    private static OrderInput prnOrder(String code, Integer minInterval, List<Instant> times) { return new OrderInput("pq", code, "Drug", null, new BigDecimal("500"), "mg", "oral", false, times, true, minInterval); }

    @Test
    void prnOrderNeedsNoScheduledTimeAndIsGivenOnDemandNoCloserThanTheMinimumInterval() {
        var doc = ctx("ten_m1", "clinician", "doc-prn");
        var nurse = ctx("ten_m1", "triage_nurse", "nurse-prn");
        var prn = svc.createOrder(doc, prnOrder("prnpara", 240, List.of()), "prn-o1");
        assertThat(prn.tasks()).isEmpty();                                                                     // nothing is invented as due
        assertThat(svc.createOrder(doc, prnOrder("prnpara", null, null), "prn-o0").tasks()).isEmpty();
        assertThat(svc.createOrder(doc, prnOrder("prnpara", 240, List.of(Instant.now())), "prn-o4").tasks()).hasSize(1);   // fixed times are still allowed on a PRN order
        assertThat(fail(() -> svc.createOrder(doc, new OrderInput("pq", "x", "X", null, new BigDecimal("1"), "mg", "oral", false, List.of(), false, null), "prn-o2")).getMessage()).contains("1-200");
        assertThat(fail(() -> svc.createOrder(doc, new OrderInput("pq", "x", "X", null, new BigDecimal("1"), "mg", "oral", false, null), "prn-o5")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.tasks(nurse, "pq", "scheduled", null, 200)).extracting(a -> a.orderId()).doesNotContain(prn.order().id());
        String id = prn.order().id();
        java.util.function.Supplier<OrderState> state = () -> svc.orderStates(nurse, "pq", true, 200).stream().filter(x -> x.order().id().equals(id)).findFirst().orElseThrow();
        assertThat(state.get().lastGivenAt()).isNull();
        assertThat(state.get().nextDoseAllowedAt()).isNull();
        assertThat(svc.orderStates(nurse, "pq", false, 200)).noneMatch(x -> x.order().prn());

        var dose = svc.administerPrn(nurse, id, okq("PRNPARA"), "prn-g1");
        assertThat(dose.status()).isEqualTo("given");
        assertThat(dose.withinWindow()).isTrue();                                                              // no window applies to an on-demand dose
        assertThat(dose.scheduledAt()).isEqualTo(dose.administeredAt());
        assertThat(svc.administerPrn(nurse, id, okq("PRNPARA"), "prn-g1").id()).isEqualTo(dose.id());           // same Idempotency-Key = same dose
        assertThat(fail(() -> svc.administerPrn(nurse, id, okq("other"), "prn-g1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        Instant next = dose.administeredAt().plus(java.time.Duration.ofMinutes(240));
        var tooSoon = fail(() -> svc.administerPrn(nurse, id, okq("prnpara"), "prn-g2"));
        assertThat(tooSoon.kind()).isEqualTo(Kind.RESOLUTION_REFUSED);
        assertThat(tooSoon.getMessage()).contains("240 minutes").contains("next dose is allowed from " + next);
        assertThat(state.get().lastGivenAt()).isEqualTo(dose.administeredAt());
        assertThat(state.get().nextDoseAllowedAt()).isEqualTo(next);
        assertThat(svc.order(nurse, id).tasks()).extracting(a -> a.status()).containsExactly("given");      // the refused dose recorded nothing

        // the same bedside checks as a scheduled dose
        var free = svc.createOrder(doc, prnOrder("prnfree", null, List.of()), "prn-o6").order().id();
        assertThat(fail(() -> svc.administerPrn(nurse, free, p("WB-other", "prnfree", new BigDecimal("500"), "mg", "oral", null, null), "prn-f0")).getMessage()).contains("patient");
        assertThat(fail(() -> svc.administerPrn(nurse, free, p("WB-pq", "prnfree", new BigDecimal("500"), "mg", "oral", null, "late"), "prn-f0")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.order(nurse, free).tasks()).isEmpty();
        assertThat(svc.administerPrn(nurse, free, okq("prnfree"), "prn-f1").status()).isEqualTo("given");
        assertThat(svc.administerPrn(nurse, free, okq("prnfree"), "prn-f2").status()).isEqualTo("given");      // no interval on the order: nothing invented

        // a non-PRN order is refused on every PRN route
        var reg = svc.createOrder(doc, new OrderInput("pq", "regprn", "Drug", null, new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now())), "prn-o3").order().id();
        assertThat(fail(() -> svc.administerPrn(nurse, reg, okq("regprn"), "prn-g3")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.prnSafety(nurse, reg)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.witnessPrn(nurse, reg, "anyone", "123456")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.administerPrn(nurse, "no-such-order", okq("x"), "prn-g4")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void highAlertPrnDoseNeedsAWitnessTokenBoundToThatOrder() {
        var admin = ctx("ten_m1", "admin", "adm-prn");
        var nurse = ctx("ten_m1", "triage_nurse", "giver-prn");
        svc.addHighAlert(admin, "prnmorph", null, null);
        String id = svc.createOrder(admin, prnOrder("prnmorph", 60, List.of()), "prn-h-o").order().id();
        assertThat(svc.prnSafety(nurse, id).highAlert()).isTrue();
        assertThat(svc.prnSafety(nurse, id).orderId()).isEqualTo(id);
        assertThat(fail(() -> svc.administerPrn(nurse, id, okq("prnmorph"), "prn-h0")).getMessage()).contains("double check");
        STAFF.put("prn-w", new Staff("prn-w", true, Set.of("clinician"), Set.of("f1")));
        svc.setWitnessPin(ctx("ten_m1", "clinician", "prn-w"), "583920", null);
        assertThat(fail(() -> svc.witnessPrn(nurse, id, "giver-prn", "583920")).getMessage()).contains("different person");
        assertThat(fail(() -> svc.witnessPrn(nurse, id, "prn-w", "000111")).getMessage()).contains("wrong");
        // a token granted for another dose (a scheduled task) does not open this PRN order
        var task = svc.createOrder(admin, new OrderInput("pq", "prnmorph", "Drug", null, new BigDecimal("500"), "mg", "oral", false, List.of(Instant.now())), "prn-h-t").tasks().get(0);
        var taskToken = svc.witness(nurse, task.id(), "prn-w", "583920");
        java.util.function.Function<String, Presented> withToken = tok -> p("WB-pq", "prnmorph", new BigDecimal("500"), "mg", "oral", tok, null);
        assertThat(fail(() -> svc.administerPrn(nurse, id, withToken.apply(taskToken.witnessToken()), "prn-h1")).getMessage()).contains("invalid, used or expired");
        var g = svc.witnessPrn(nurse, id, "prn-w", "583920");
        assertThat(fail(() -> svc.administerPrn(ctx("ten_m1", "triage_nurse", "someone-else"), id, withToken.apply(g.witnessToken()), "prn-h2")).getMessage()).contains("invalid, used or expired");   // bound to the giver
        var dose = svc.administerPrn(nurse, id, withToken.apply(g.witnessToken()), "prn-h3");
        assertThat(dose.secondChecker()).isEqualTo("prn-w");
        assertThat(tx.execute(admin, () -> app.queryForObject("select second_check_method from orders_medication.emar_administration where tenant_id = 'ten_m1' and id = ?", String.class, dose.id()))).isEqualTo("witness_pin");
    }

    @Test
    void prnRoutesAreForTheRolesThatGiveDoses() {
        var doc = ctx("ten_m1", "clinician", "doc-prn-r");
        String id = svc.createOrder(doc, prnOrder("prnrole", null, List.of()), "prn-r-o").order().id();
        assertThat(svc.administerPrn(ctx("ten_m1", "triage_nurse", "nurse-r"), id, okq("prnrole"), "prn-r1").status()).isEqualTo("given");
        assertThat(svc.administerPrn(doc, id, okq("prnrole"), "prn-r2").status()).isEqualTo("given");
        for (String role : List.of("pharmacist", "cashier")) {
            var c = ctx("ten_m1", role, "r-" + role);
            assertThat(fail(() -> svc.administerPrn(c, id, okq("prnrole"), "prn-r-" + role)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.witnessPrn(c, id, "prn-w", "583920")).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.prnSafety(c, id)).kind()).isEqualTo(Kind.FORBIDDEN);
            if (role.equals("pharmacist")) assertThat(svc.orderStates(c, null, true, 10)).isNotNull();   // pharmacy audit: the pharmacist reads ward and PRN orders (read only)
            else assertThat(fail(() -> svc.orderStates(c, "p1", true, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(fail(() -> svc.tasks(ctx("ten_m1", "cashier", "r-c"), null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.order(ctx("ten_m1", "pharmacist", "r-p"), id).order().id()).isEqualTo(id);
        assertThat(svc.tasks(ctx("ten_m1", "pharmacist", "r-p"), null, null, null, 10)).isNotNull();
        assertThat(fail(() -> svc.administerPrn(ctx("ten_m2", "admin", "other-tenant"), id, okq("prnrole"), "prn-r3")).kind()).isEqualTo(Kind.NOT_FOUND);   // tenant isolation
    }
}
