package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.ReferralService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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

/** Referral coordination extras (module 7): events, counter-referral, worklist, external physicians, settings on real PostgreSQL as the NOBYPASSRLS app role. Synthetic data. */
class ReferralCoordinationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ReferralService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ReferralCoordinationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 3) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rc_login", "postgres"), "rc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        PatientDirectory dir = new PatientDirectory() {
            public Optional<PatientSummary> find(TenantContext ctx, String id) { return Optional.of(new PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")); }
        };
        svc = new ReferralService(tx, app, dir, new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String... fac) { return new TenantContext(t, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static OutpatientException fail(Runnable r) { try { r.run(); } catch (OutpatientException e) { return e; } throw new AssertionError("expected OutpatientException"); }

    private static TenantContext as(String t, String actor, String role, String... fac) { return new TenantContext(t, Set.of(fac), actor, Set.of(role), false); }

    @Test
    void eventsCounterReferralAndWorklist() {
        var referrer = as("ten_c1", "u-ref", "clinician", "f1");
        var receiver = as("ten_c1", "u-rcv", "clinician", "f2");
        var outsider = as("ten_c1", "u-out", "clinician", "f3");
        var r = svc.create(referrer, "p1", null, "urgent", "synthetic work-up", null, "Synthetic Clinic B", "f2", "cardiology", null, "c-k1");
        assertThat(r.targetFacilityId()).isEqualTo("f2");
        assertThat(svc.get(receiver, r.id()).id()).isEqualTo(r.id());              // receiving facility can see it
        assertThat(fail(() -> svc.get(outsider, r.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        // worklist
        var wl = svc.worklist(receiver, null, "cardiology", "requested", null, null, 50);
        assertThat(wl.items()).extracting(ReferralService.Referral::id).containsExactly(r.id());
        assertThat(svc.worklist(referrer, null, null, null, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.worklist(receiver, "f1", null, null, null, null, 50)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.worklist(receiver, null, null, null, null, "!!bad", 50)).kind()).isEqualTo(Kind.INVALID);
        var r2 = svc.create(referrer, "p2", null, null, "second", null, "Synthetic Clinic B", "f2", "cardiology", null, "c-k2");
        var p1 = svc.worklist(receiver, "f2", null, null, null, null, 1);
        assertThat(p1.items()).extracting(ReferralService.Referral::id).containsExactly(r2.id());
        assertThat(p1.nextCursor()).isNotNull();
        var p2 = svc.worklist(receiver, "f2", null, null, null, p1.nextCursor(), 1);
        assertThat(p2.items()).extracting(ReferralService.Referral::id).containsExactly(r.id());
        // counter-referral: receiving side, after accept
        assertThat(fail(() -> svc.addCounterReferral(receiver, r.id(), "consultation_findings", "synthetic findings", "n0")).kind()).isEqualTo(Kind.CONFLICT);
        svc.transition(receiver, r.id(), 1, "accept", null);
        assertThat(fail(() -> svc.addCounterReferral(referrer, r.id(), "consultation_findings", "x", "n1")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.addCounterReferral(receiver, r.id(), "bogus", "x", "n2")).kind()).isEqualTo(Kind.INVALID);
        var n = svc.addCounterReferral(receiver, r.id(), "consultation_findings", "synthetic findings", "n3");
        assertThat(svc.addCounterReferral(receiver, r.id(), "consultation_findings", "synthetic findings", "n3").id()).isEqualTo(n.id());
        assertThat(fail(() -> svc.addCounterReferral(receiver, r.id(), "treatment_plan", "other", "n3")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(svc.counterReferrals(referrer, r.id())).extracting(ReferralService.CounterNote::id).containsExactly(n.id());
        // events
        var ev = svc.events(referrer, r.id());
        assertThat(ev).extracting(ReferralService.ReferralEvent::eventType).containsExactly("requested", "accepted", "counter_referral");
        assertThat(ev).extracting(ReferralService.ReferralEvent::seq).containsExactly(1, 2, 3);
        assertThat(ev.get(1).actorId()).isEqualTo("u-rcv");
        assertThatThrownBy(() -> tx.execute(referrer, () -> app.update("update outpatient_clinical.referral_event set reason = 'x'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(referrer, () -> app.update("delete from outpatient_clinical.referral_counter_note"))).isInstanceOf(Exception.class);
        assertThat(fail(() -> svc.events(as("ten_c1", "u-p", "patient", "f1"), r.id())).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.events(as("ten_c2", "u-x", "admin", "*"), r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void externalPhysiciansAndSettings() {
        var admin = as("ten_c3", "u-adm", "admin", "f1");
        var doc = as("ten_c3", "u-doc", "clinician", "f1");
        assertThat(fail(() -> svc.addExternalPhysician(doc, "Synthetic Physician A", null, null, null, null, null, "e1")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.addExternalPhysician(admin, " ", null, null, null, null, null, "e1")).kind()).isEqualTo(Kind.INVALID);
        var p = svc.addExternalPhysician(admin, "Synthetic Physician A", "nephrology", "Synthetic Org", null, null, null, "e2");
        assertThat(svc.addExternalPhysician(admin, "Synthetic Physician A", "nephrology", "Synthetic Org", null, null, null, "e2").id()).isEqualTo(p.id());
        assertThat(p.version()).isEqualTo(1);
        assertThat(fail(() -> svc.updateExternalPhysician(admin, p.id(), "9", "Synthetic Physician A", null, null, null, null, null, false)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(fail(() -> svc.updateExternalPhysician(admin, p.id(), null, "Synthetic Physician A", null, null, null, null, null, false)).kind()).isEqualTo(Kind.INVALID);
        var r = svc.create(doc, "p5", null, null, "synthetic", null, "Synthetic Clinic C", null, null, p.id(), "e3");
        assertThat(r.externalPhysicianId()).isEqualTo(p.id());
        var u = svc.updateExternalPhysician(admin, p.id(), "1", "Synthetic Physician A", "nephrology", null, null, null, null, false);
        assertThat(u.active()).isFalse();
        assertThat(u.version()).isEqualTo(2);
        assertThat(fail(() -> svc.create(doc, "p5", null, null, "synthetic", null, "Synthetic Clinic C", null, null, p.id(), "e4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.externalPhysicians(doc, true, 50)).isEmpty();
        assertThat(svc.externalPhysicians(as("ten_c2", "u", "admin", "f1"), null, 50)).isEmpty();
        // settings: unset until saved, versioned
        var s0 = svc.settings(doc);
        assertThat(s0.version()).isZero();
        assertThat(s0.acceptanceTargetHours()).isNull();
        assertThat(s0.counterReferralRequired()).isNull();
        assertThat(s0.defaultPriority()).isNull();
        assertThat(fail(() -> svc.putSettings(doc, "0", 48, null, null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.putSettings(admin, "1", 48, null, null, null)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(fail(() -> svc.putSettings(admin, "0", 0, null, null, null)).kind()).isEqualTo(Kind.INVALID);
        var s1 = svc.putSettings(admin, "0", 48, true, null, null);
        assertThat(s1.version()).isEqualTo(1);
        assertThat(s1.requireDirectoryEntry()).isNull();
        var s2 = svc.putSettings(admin, "1", null, true, false, "urgent");
        assertThat(s2.version()).isEqualTo(2);
        assertThat(s2.acceptanceTargetHours()).isNull();
        assertThat(fail(() -> svc.putSettings(admin, "1", null, null, null, null)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(svc.settings(as("ten_c2", "u", "admin", "f1")).version()).isZero();
    }
}
