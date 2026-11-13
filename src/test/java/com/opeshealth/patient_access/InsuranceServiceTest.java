package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.InsurerEligibilityPort;
import com.opeshealth.patient_access.application.InsurerEligibilityPort.Outcome;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsurancePolicy.CoverageLevel;
import com.opeshealth.patient_access.domain.InsurancePolicy.Provider;
import com.opeshealth.patient_access.domain.InsurancePolicy.Status;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import com.opeshealth.patient_access.domain.InsuranceVerification.Result;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.domain.Patient.Gender;
import com.opeshealth.patient_access.infrastructure.JdbcInsuranceRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Insurance policies + verification log on real PostgreSQL as the NOBYPASSRLS app role. */
class InsuranceServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InsuranceService unconfigured;   // default port: no insurer integration
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-13T10:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(InsuranceServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ins_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','A'),('ten_b','B')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ins_login", "postgres"), "ins_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        unconfigured = service(InsurerEligibilityPort.unconfigured());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static InsuranceService service(InsurerEligibilityPort port) {
        return new InsuranceService(tx, new JdbcInsuranceRepository(app), new JdbcPatientRepository(app), port, new OutboxPatientEvents(app), CLOCK);
    }

    private static TenantContext ctx(String tenant, String role, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "user-1", Set.of(role), false);
    }

    private static Patient patient(TenantContext c, String facility, String name) {
        return patients.register(c, facility, new Patient(null, null, null, null, name, 30, Gender.MALE, "+237600000001", "V", null, null,
                null, null, List.of(), List.of(), null, null, 0));
    }

    private static InsurancePolicy draft(String patientId, String number) {
        return new InsurancePolicy(null, null, patientId, Provider.CNPS, number, "G-1", LocalDate.of(2027, 6, 30), CoverageLevel.STANDARD, Status.PENDING_VERIFICATION, null, 0);
    }

    @Test
    void enrollCopiesPatientFacilityAndRejectsDuplicatePolicyForSamePatient() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = patient(c, "fac_i1", "Ins One");
        Patient other = patient(c, "fac_i1", "Ins Two");
        InsurancePolicy pol = unconfigured.enroll(c, p.id(), draft(p.id(), "POL-1"));
        assertThat(pol.facilityId()).isEqualTo("fac_i1");
        assertThat(pol.status()).isEqualTo(Status.PENDING_VERIFICATION);
        assertThat(pol.provider()).isEqualTo(Provider.CNPS);
        assertThat(pol.expiryDate()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThatThrownBy(() -> unconfigured.enroll(c, p.id(), draft(p.id(), "POL-1"))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(unconfigured.enroll(c, other.id(), draft(other.id(), "POL-1")).id()).isNotEqualTo(pol.id());   // another patient may hold the same number
        assertThat(unconfigured.listForPatient(c, p.id())).extracting(InsurancePolicy::policyNumber).containsExactly("POL-1");
    }

    @Test
    void enrollForUnknownOrArchivedPatientIsRejected() {
        TenantContext c = ctx("ten_a", "admin", "*");
        assertThatThrownBy(() -> unconfigured.enroll(c, "no-such-patient", draft("no-such-patient", "X"))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        Patient p = patient(c, "fac_i2", "Archived Ins");
        patients.archive(c, p.id(), "dup");
        assertThatThrownBy(() -> unconfigured.enroll(c, p.id(), draft(p.id(), "X"))).isInstanceOf(PatientAccessException.class);
    }

    @Test
    void withoutAnInsurerIntegrationVerificationIsAnErrorAndNeverInventsSuccess() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = patient(c, "fac_i3", "No Insurer");
        InsurancePolicy pol = unconfigured.enroll(c, p.id(), draft(p.id(), "POL-E"));
        for (int i = 0; i < 25; i++) {   // the TypeScript engine passed ~90% of these at random
            InsuranceVerification v = unconfigured.verify(c, pol.id(), null);
            assertThat(v.status()).isEqualTo(Result.ERROR);
            assertThat(v.offlineOverride()).isFalse();
        }
        InsurancePolicy after = unconfigured.get(c, pol.id());
        assertThat(after.status()).isEqualTo(Status.PENDING_VERIFICATION);
        assertThat(after.lastVerifiedAt()).isNull();
    }

    @Test
    void insurerOutcomesDriveThePolicyStatusAsInTypeScript() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = patient(c, "fac_i4", "Insurer Outcomes");
        InsurancePolicy pol = unconfigured.enroll(c, p.id(), draft(p.id(), "POL-O"));
        InsuranceService ok = service(x -> new Outcome(Result.VERIFIED, "System verification successful"));
        InsuranceService no = service(x -> new Outcome(Result.DENIED, "Coverage lapsed"));
        assertThat(ok.verify(c, pol.id(), null).status()).isEqualTo(Result.VERIFIED);
        InsurancePolicy active = unconfigured.get(c, pol.id());
        assertThat(active.status()).isEqualTo(Status.ACTIVE);
        assertThat(active.lastVerifiedAt()).isEqualTo(Instant.parse("2026-11-13T10:00:00Z"));
        assertThat(no.verify(c, pol.id(), null).status()).isEqualTo(Result.DENIED);
        assertThat(unconfigured.get(c, pol.id()).status()).isEqualTo(Status.SUSPENDED);
        assertThat(unconfigured.get(c, pol.id()).version()).isEqualTo(3);
        assertThat(unconfigured.verifications(c, pol.id())).hasSize(2).extracting(InsuranceVerification::status).containsExactlyInAnyOrder(Result.VERIFIED, Result.DENIED);
    }

    @Test
    void manualOverrideNeedsAReasonUsesTheAuthenticatedVerifierAndActivatesThePolicy() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = patient(c, "fac_i5", "Override Ins");
        InsurancePolicy pol = unconfigured.enroll(c, p.id(), draft(p.id(), "POL-M"));
        assertThatThrownBy(() -> unconfigured.verify(c, pol.id(), " ")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        InsuranceVerification v = unconfigured.verify(c, pol.id(), "certificate no. 5521 seen");
        assertThat(v.offlineOverride()).isTrue();
        assertThat(v.status()).isEqualTo(Result.VERIFIED);
        assertThat(v.message()).startsWith(InsuranceService.OVERRIDE_MESSAGE).contains("certificate no. 5521 seen");
        assertThat(v.verifiedBy()).isEqualTo("user-1");     // from the token, not client-supplied
        assertThat(unconfigured.get(c, pol.id()).status()).isEqualTo(Status.ACTIVE);
    }

    @Test
    void tenantIsolationOnReadAndWrite() {
        TenantContext a = ctx("ten_a", "admin", "*");
        TenantContext b = ctx("ten_b", "admin", "*");
        Patient p = patient(a, "fac_i6", "Iso Ins");
        InsurancePolicy pol = unconfigured.enroll(a, p.id(), draft(p.id(), "POL-ISO"));
        unconfigured.verify(a, pol.id(), "paper");
        assertThatThrownBy(() -> unconfigured.get(b, pol.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> unconfigured.verify(b, pol.id(), "paper")).isInstanceOf(PatientAccessException.class);
        assertThatThrownBy(() -> unconfigured.enroll(b, p.id(), draft(p.id(), "POL-X"))).isInstanceOf(PatientAccessException.class);
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from patient_access.insurance_policy", Integer.class))).isZero();
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from patient_access.insurance_verification", Integer.class))).isZero();
        assertThat(tx.execute(b, () -> app.update("update patient_access.insurance_policy set status='active' where id = ?", pol.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into patient_access.insurance_policy (tenant_id, id, patient_id, provider, policy_number, expiry_date, coverage_level, status) "
                + "values ('ten_a','evil',?, 'CNPS','X','2027-01-01','VIP','active')", p.id()))).isInstanceOf(Exception.class);
        assertThat(app.queryForObject("select count(*) from patient_access.insurance_policy", Integer.class)).as("no tenant bound").isZero();
    }

    @Test
    void facilityScopeAndRolesAreEnforced() {
        TenantContext all = ctx("ten_a", "admin", "*");
        Patient p = patient(all, "fac_i7", "Scoped Ins");
        InsurancePolicy pol = unconfigured.enroll(all, p.id(), draft(p.id(), "POL-S"));
        TenantContext elsewhere = ctx("ten_a", "clinician", "fac_other");
        assertThatThrownBy(() -> unconfigured.get(elsewhere, pol.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> unconfigured.enroll(elsewhere, p.id(), draft(p.id(), "POL-S2"))).isInstanceOf(PatientAccessException.class);
        assertThatThrownBy(() -> unconfigured.verify(elsewhere, pol.id(), "x")).isInstanceOf(PatientAccessException.class);
        TenantContext patientRole = ctx("ten_a", "patient", "*");
        assertThatThrownBy(() -> unconfigured.get(patientRole, pol.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        TenantContext saas = ctx("ten_a", "saas_admin", "*");
        assertThat(unconfigured.get(saas, pol.id()).id()).isEqualTo(pol.id());                       // read-only
        assertThatThrownBy(() -> unconfigured.verify(saas, pol.id(), "x")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
    }

    @Test
    void verificationLogIsAppendOnlyAndEventsAreEmitted() {
        TenantContext c = ctx("ten_a", "admin", "*");
        Patient p = patient(c, "fac_i8", "Log Ins");
        InsurancePolicy pol = unconfigured.enroll(c, p.id(), draft(p.id(), "POL-L"));
        unconfigured.verify(c, pol.id(), "paper");
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update patient_access.insurance_verification set message='x' where policy_id = ?", pol.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from patient_access.insurance_verification where policy_id = ?", pol.id()))).isInstanceOf(Exception.class);
        var types = tx.execute(c, () -> app.queryForList("select event_type from platform.outbox_events where aggregate_id = ?", String.class, pol.id()));
        assertThat(types).containsExactlyInAnyOrder("patient_access.insurance_policy.enrolled", "patient_access.insurance_policy.verified");
    }

    @Test
    void databaseConstraintsRejectInvalidData() {
        TenantContext c = ctx("ten_a", "admin", "*");
        Patient p = patient(c, "fac_i9", "Constraint Ins");
        String base = "insert into patient_access.insurance_policy (tenant_id, id, patient_id, provider, policy_number, expiry_date, coverage_level, status) values ('ten_a', ?, ?, %s)";
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "'Unknown Insurer','P','2027-01-01','Standard','active'"), "b1", p.id()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "'CNPS','P','2027-01-01','Gold','active'"), "b2", p.id()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "'CNPS','P','2027-01-01','VIP','approved'"), "b3", p.id()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "'CNPS',' ','2027-01-01','VIP','active'"), "b4", p.id()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "'CNPS','P','2027-01-01','VIP','active'"), "b5", "no-such-patient"))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
