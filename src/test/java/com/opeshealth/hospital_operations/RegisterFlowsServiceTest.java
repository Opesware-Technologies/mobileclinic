package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.hospital_operations.application.RegisterService.ItemInput;
import com.opeshealth.hospital_operations.application.RegisterService.RecordInput;
import com.opeshealth.hospital_operations.infrastructure.JdbcRegisterRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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

/** Second half of the operational registers (D602): transport and ambulance times, mortuary optional autopsy, visitor exit checked against the mortuary release. Own database and tenants. */
class RegisterFlowsServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static RegisterService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RegisterFlowsServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE flow_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_q' || g, 'Q' || g FROM generate_series(1, 6) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("flow_login", "postgres"), "flow_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new RegisterService(tx, new JdbcRegisterRepository(app, tools.jackson.databind.json.JsonMapper.builder().build()), new OutboxOperationsEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext admin(String t) { return new TenantContext(t, Set.of("*"), "u-admin", Set.of("admin"), false); }

    private static void type(String t, String module, String code, boolean releaseCheck) {
        svc.createItem(admin(t), module, new ItemInput(code, "Type " + code, null, null, null, null, null, releaseCheck ? true : null), "ty-" + t + module + code);
    }

    private static OperationsException fail(Runnable r) {
        try { r.run(); } catch (OperationsException e) { return e; }
        throw new AssertionError("expected OperationsException");
    }

    @Test
    void retentionPolicyAndPartnerEcosystemCatalogueItemsPassTheDatabaseModuleConstraint() {
        type("ten_q5", "retention_policy", "ret-1", false);
        type("ten_q5", "partner_ecosystem", "par-1", false);
        assertThat(owner.queryForObject("select count(*) from hospital_operations.register_record_type where tenant_id = 'ten_q5' and module in ('retention_policy','partner_ecosystem')", Integer.class)).isEqualTo(2);
    }

    @Test
    void transportAndAmbulanceRecordsKeepTheTimeOfEveryStateAndTheBlueprintOrder() {
        type("ten_q1", "patient_transport", "bed-to-xray", false);
        var r = svc.createRecord(admin("ten_q1"), "patient_transport", new RecordInput("f1", "bed-to-xray", "Request 1", "bed-4", null, null, null, null, null), "t1");
        assertThat(r.status()).isEqualTo("requested");
        for (String s : List.of("dispatched", "picked_up", "delivered", "completed")) svc.transition(admin("ten_q1"), "patient_transport", r.id(), s, null);
        var times = svc.statusTimes(admin("ten_q1"), "patient_transport", null, null, null, 10).items().get(0);
        assertThat(times.history()).extracting(e -> e.toStatus()).containsExactly("requested", "dispatched", "picked_up", "delivered", "completed");
        assertThat(times.history()).isSortedAccordingTo((a, b) -> a.at().compareTo(b.at()));

        type("ten_q1", "ambulance_fleet", "emergency-call", false);
        var a = svc.createRecord(admin("ten_q1"), "ambulance_fleet", new RecordInput("f1", "emergency-call", "Call 1", null, null, null, null, null, null), "a1");
        assertThat(a.status()).isEqualTo("call_received");
        assertThat(fail(() -> svc.transition(admin("ten_q1"), "ambulance_fleet", a.id(), "on_scene", null)).getMessage()).contains("cannot be skipped");   // tracking is not optional
        for (String s : List.of("dispatched", "tracking", "on_scene", "transporting", "handed_over")) svc.transition(admin("ten_q1"), "ambulance_fleet", a.id(), s, null);
        assertThat(svc.get(admin("ten_q1"), "ambulance_fleet", a.id()).status()).isEqualTo("handed_over");
        // a vehicle upkeep log is just a one-state type: logged, editable, no flow
        svc.createItem(admin("ten_q1"), "ambulance_fleet", new ItemInput("fuel-log", "Fuel", null, List.of("call_received"), null, null, null, null), "fl");
        var fuel = svc.createRecord(admin("ten_q1"), "ambulance_fleet", new RecordInput("f1", "fuel-log", "Fuel 40 l", null, null, new java.math.BigDecimal("40"), "l", null, null), "fl1");
        assertThat(svc.updateRecord(admin("ten_q1"), "ambulance_fleet", fuel.id(), new RegisterService.RecordEdit("Fuel 45 l", null, null, new java.math.BigDecimal("45"), "l", null, fuel.version())).quantity()).isEqualByComparingTo("45");
    }

    @Test
    void mortuaryAutopsyIsOptionalButReleaseVerificationIsNot() {
        type("ten_q2", "mortuary", "body", false);
        var withAutopsy = svc.createRecord(admin("ten_q2"), "mortuary", new RecordInput("f1", "body", "Case A", null, null, null, null, null, null), "m1");
        var without = svc.createRecord(admin("ten_q2"), "mortuary", new RecordInput("f1", "body", "Case B", null, null, null, null, null, null), "m2");
        svc.transition(admin("ten_q2"), "mortuary", withAutopsy.id(), "stored", null);
        svc.transition(admin("ten_q2"), "mortuary", withAutopsy.id(), "autopsy", null);
        svc.transition(admin("ten_q2"), "mortuary", withAutopsy.id(), "release_verified", null);
        svc.transition(admin("ten_q2"), "mortuary", without.id(), "stored", null);
        svc.transition(admin("ten_q2"), "mortuary", without.id(), "release_verified", null);          // autopsy skipped
        assertThat(fail(() -> svc.transition(admin("ten_q2"), "mortuary", svc.createRecord(admin("ten_q2"), "mortuary", new RecordInput("f1", "body", "Case C", null, null, null, null, null, null), "m3").id(), "release_verified", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.get(admin("ten_q2"), "mortuary", without.id()).status()).isEqualTo("release_verified");
    }

    @Test
    void aVisitorExitIsRefusedUntilTheLinkedMortuaryReleaseIsVerified() {
        type("ten_q3", "mortuary", "body", false);
        type("ten_q3", "visitor_security", "family-pass", true);
        type("ten_q3", "visitor_security", "plain-pass", false);
        var body = svc.createRecord(admin("ten_q3"), "mortuary", new RecordInput("f1", "body", "Case", null, null, null, null, null, null), "b");
        // a release-check type needs the link; the link must be a real mortuary record of this tenant
        assertThat(fail(() -> svc.createRecord(admin("ten_q3"), "visitor_security", new RecordInput("f1", "family-pass", "Family", null, null, null, null, null, null), "v0")).getMessage()).contains("requires linkedRecordId");
        assertThat(fail(() -> svc.createRecord(admin("ten_q3"), "visitor_security", new RecordInput("f1", "family-pass", "Family", null, null, null, null, null, "nope"), "v00")).kind()).isEqualTo(Kind.NOT_FOUND);
        var visit = svc.createRecord(admin("ten_q3"), "visitor_security", new RecordInput("f1", "family-pass", "Family of case", null, null, null, null, null, body.id()), "v1");
        for (String s : List.of("pass_issued", "access_checked")) svc.transition(admin("ten_q3"), "visitor_security", visit.id(), s, null);
        assertThat(fail(() -> svc.transition(admin("ten_q3"), "visitor_security", visit.id(), "exited", null)).getMessage()).contains("not verified");   // body only "received"
        svc.transition(admin("ten_q3"), "mortuary", body.id(), "stored", null);
        svc.transition(admin("ten_q3"), "mortuary", body.id(), "release_verified", null);
        assertThat(svc.transition(admin("ten_q3"), "visitor_security", visit.id(), "exited", null).status()).isEqualTo("exited");
        // another tenant's mortuary record can never satisfy the check
        type("ten_q4", "mortuary", "body", false);
        var foreign = svc.createRecord(admin("ten_q4"), "mortuary", new RecordInput("f1", "body", "Other", null, null, null, null, null, null), "fb");
        assertThat(fail(() -> svc.createRecord(admin("ten_q3"), "visitor_security", new RecordInput("f1", "family-pass", "X", null, null, null, null, null, foreign.id()), "v2")).kind()).isEqualTo(Kind.NOT_FOUND);
        // a pass type without the check exits freely, and the link is only for visitor passes
        var plain = svc.createRecord(admin("ten_q3"), "visitor_security", new RecordInput("f1", "plain-pass", "Courier", null, null, null, null, null, null), "v3");
        for (String s : List.of("pass_issued", "access_checked", "exited")) svc.transition(admin("ten_q3"), "visitor_security", plain.id(), s, null);
        assertThat(fail(() -> svc.createRecord(admin("ten_q3"), "mortuary", new RecordInput("f1", "body", "Y", null, null, null, null, null, body.id()), "m9")).getMessage()).contains("not used by this module");
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_q3' and event_type = 'visitor_security.record.status_changed'", Integer.class)).isEqualTo(6);
    }
}
