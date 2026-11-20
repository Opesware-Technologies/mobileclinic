package com.opeshealth.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsPortalReads;
import com.opeshealth.governance.application.DocumentsPortalService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.infrastructure.JdbcDocumentsPortalReads;
import com.opeshealth.orders_medication.application.MedicationPortalService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.infrastructure.JdbcMedicationPortalReads;
import com.opeshealth.outpatient_clinical.application.flow.FlowSettingsService;
import com.opeshealth.outpatient_clinical.application.flow.SchedulingService;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcFlowSettingsRepository;
import com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcSchedulingRepository;
import com.opeshealth.patient_access.api.PatientAccessProblemAdvice;
import com.opeshealth.patient_access.api.PortalController;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPortalRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.api.PortalInboxController;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.PortalInboxService;
import com.opeshealth.patient_engagement.infrastructure.JdbcPortalInboxRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.revenue_cycle.application.BillingPortalService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.infrastructure.JdbcBillingPortalReads;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Patient portal backend (Medicabria mobile app). Real PostgreSQL, the app connects as a NOBYPASSRLS member of opes_app (forced RLS). Proves: a patient reaches only
 * the records of patients linked to its own account (another patient of the SAME tenant is 404 everywhere); unreleased lab results and unsigned imaging are never
 * returned; the role is refused (403) before any header or body is looked at; RLS keeps another tenant out even with the same account subject. Synthetic data only.
 */
class PatientPortalBackendTest {
    private static final String T = "ten_portal_a", T2 = "ten_portal_b";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner, app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static PortalService portal;
    private static DiagnosticsPortalService diagnostics;
    private static MedicationPortalService medication;
    private static BillingPortalService billing;
    private static DocumentsPortalService documents;
    private static PortalInboxService inbox;
    private static SchedulingService scheduling;
    private static MockMvc mvc;
    private static com.opeshealth.revenue_cycle.application.payments.CollectionService collections;
    private static Patient mine, other;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientPortalBackendTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE portal_be LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('" + T + "','A'),('" + T2 + "','B')");
            for (String f : List.of("api.patient_access", "api.patient_engagement", "api.outpatient_clinical", "api.revenue_cycle", "api.provider_adapters"))
                s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('" + T + "','" + f + "',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("portal_be", "postgres"), "portal_be", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var pr = new JdbcPatientRepository(app);
        patients = new PatientService(tx, pr, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        portal = new PortalService(tx, new JdbcPortalRepository(app), pr, new OutboxPatientEvents(app), CLOCK);
        diagnostics = new DiagnosticsPortalService(tx, new JdbcDiagnosticsPortalReads(app), new com.opeshealth.diagnostics.infrastructure.PatientAccessPortalLinks(portal));
        var staffDir = new com.opeshealth.workforce.application.StaffDirectory(new com.opeshealth.workforce.infrastructure.JdbcStaffDirectoryReads(app));
        medication = new MedicationPortalService(tx, new JdbcMedicationPortalReads(app), new com.opeshealth.orders_medication.infrastructure.PatientAccessPortalLinks(portal))
                .withPrescribers(new com.opeshealth.orders_medication.infrastructure.WorkforcePrescriberDirectory(staffDir));
        billing = new BillingPortalService(tx, new JdbcBillingPortalReads(app), new com.opeshealth.revenue_cycle.infrastructure.PatientAccessPortalLinks(portal));
        documents = new DocumentsPortalService(tx, new JdbcDocumentsPortalReads(app), new com.opeshealth.governance.infrastructure.PatientAccessPortalLinks(portal));
        var idem = new JdbcIdempotencyKeys(app);
        inbox = new PortalInboxService(tx, new JdbcPortalInboxRepository(app), new com.opeshealth.patient_engagement.infrastructure.PatientAccessPortalLinks(portal), new OutboxEngagementEvents(app), idem, CLOCK);
        scheduling = new SchedulingService(tx, new JdbcSchedulingRepository(app), new FlowSettingsService(tx, new JdbcFlowSettingsRepository(app), CLOCK), null, new OutboxOutpatientEvents(app), idem, CLOCK)
                .withPortal(new com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPortalLinks(portal))
                .withDirectory(new com.opeshealth.outpatient_clinical.infrastructure.DirectoryClinicDirectory(staffDir, new com.opeshealth.hospital_operations.application.ResourceDirectory(new com.opeshealth.hospital_operations.infrastructure.JdbcOperationsRepository(app))));
        // a synthetic provider: accepts every request-to-pay, never confirms (the collection stays pending)
        var fakeProvider = new com.opeshealth.revenue_cycle.application.payments.PaymentProvider() {
            public String name() { return "MTN MoMo"; }
            public Initiation requestToPay(CollectionRequest r) { return new Initiation("tok-" + r.referenceId(), null, null); }
            public StatusResult status(Lookup l) { return new StatusResult(State.PENDING, null, null); }
        };
        collections = new com.opeshealth.revenue_cycle.application.payments.CollectionService(tx, app, new com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository(app), null,
                java.util.Map.of("MTN MoMo", fakeProvider), idem, CLOCK, "XAF", (tenant, id) -> "https://callback.invalid/" + id);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new PortalController(portal, flags), new PortalInboxController(inbox, flags),
                        new com.opeshealth.outpatient_clinical.api.flow.PortalAppointmentsController(scheduling, flags),
                        new com.opeshealth.revenue_cycle.api.BillingPortalController(billing, flags, new org.springframework.beans.factory.support.StaticListableBeanFactory(java.util.Map.of("collections", collections)).getBeanProvider(com.opeshealth.revenue_cycle.application.payments.CollectionService.class)))
                .setControllerAdvice(new PatientAccessProblemAdvice(), new EngagementProblemAdvice(), new com.opeshealth.platform.api.FormRegisterProblemAdvice(), new com.opeshealth.revenue_cycle.api.RevenueProblemAdvice()).build();

        // synthetic staff (linked to login subject 'clin') and a room, for display names only
        owner.update("insert into workforce.staff_employee (tenant_id, id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, hire_date, phone, email, status, annual_leave_days_remaining, created_by_actor, created_at) "
                + "values (?,'emp-1','E-1','Dr Synthetic Ndi','Senior Clinician','clinician','Clinical OPD','Permanent (CDI)','LIC-SYN','2020-01-01','+237600000009','syn@example.invalid','active',10,'adm',now())", T);
        owner.update("insert into workforce.employee_login_link (tenant_id, employee_id, subject_id, linked_at, linked_by) values (?,'emp-1','clin',now(),'adm')", T);
        owner.update("insert into hospital_operations.resource (tenant_id, id, facility_id, name, category, status, created_by_actor, created_at) values (?,'room-1','f1','Consult Room 2','room','available','adm',now())", T);
        mine = patient(T, "Portal Mine");
        other = patient(T, "Portal Other");   // same tenant, NOT linked to the caller
        portal.link(ctx(T, "adm", "admin"), mine.id(), "acct-mine");
        portal.link(ctx(T, "adm", "admin"), other.id(), "acct-other");
        seed(mine.id(), "M");
        seed(other.id(), "O");
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TenantContext me() { return ctx(T, "acct-mine", "patient"); }

    private static Patient patient(String tenant, String name) {
        return patients.register(ctx(tenant, "setup", "admin"), "f1", new Patient(null, null, null, null, name, 30, Patient.Gender.FEMALE, "+2376000" + Math.abs(name.hashCode() % 100000), "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    /** Synthetic clinical/financial rows for one patient, written by the owner (setup only). Tags: R = released, U = unreleased. */
    private static void seed(String pid, String tag) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        java.sql.Timestamp ts = java.sql.Timestamp.from(now);
        // lab: one released (completed + signed version 1), one unreleased (in progress, no version)
        owner.update("insert into diagnostics.lab_order (tenant_id, id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, requested_by, requested_by_actor, requested_at, completed_at, status, verified_by_actor) "
                + "values (?,?,?,?,'Synthetic','CN-1','hematology','FBC " + tag + "R','blood','completed','routine','Dr Synthetic','clin',?,?,'completed','clin2')", T, "lab-" + tag + "R", "LAB-" + tag + "R", pid, ts, ts);
        owner.update("insert into diagnostics.lab_result_version (tenant_id, lab_order_id, version_no, kind, interpretation, results, signed_by_actor, signed_at) values (?,?,1,'original','Synthetic released comment','[{\"parameter\":\"Hb\",\"value\":\"12\",\"unit\":\"g/dL\",\"referenceRange\":\"11.5 - 16.5\",\"flag\":\"normal\"},{\"parameter\":\"Film\",\"value\":\"no parasites\",\"unit\":\"\",\"referenceRange\":\"negative\",\"flag\":null}]'::jsonb,'clin2',?)", T, "lab-" + tag + "R", ts);
        owner.update("insert into diagnostics.lab_order (tenant_id, id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, requested_by, requested_by_actor, requested_at, status) "
                + "values (?,?,?,?,'Synthetic','CN-1','hematology','FBC " + tag + "U','blood','processing','routine','Dr Synthetic','clin',?,'in_progress')", T, "lab-" + tag + "U", "LAB-" + tag + "U", pid, ts);
        // imaging: one signed final report, one completed but unsigned
        owner.update("insert into diagnostics.radiology_study (tenant_id, id, study_number, patient_id, patient_name, study_type, body_part, ordered_at, ordered_by_actor, status, findings, completed_by_actor, completed_at, signed_by_actor, signer_kind, signed_at) "
                + "values (?,?,?,?,'Synthetic','xray','Chest',?,'clin','completed','clear','rad',?,'rad','radiologist',?)", T, "rad-" + tag + "R", "RAD-" + tag + "R", pid, ts, ts, ts);
        owner.update("insert into diagnostics.radiology_study (tenant_id, id, study_number, patient_id, patient_name, study_type, body_part, ordered_at, ordered_by_actor, status, completed_by_actor, completed_at) "
                + "values (?,?,?,?,'Synthetic','xray','Chest',?,'clin','completed','rad',?)", T, "rad-" + tag + "U", "RAD-" + tag + "U", pid, ts, ts);
        // prescriptions: one active, one cancelled
        owner.update("insert into orders_medication.rx_order (tenant_id, id, facility_id, patient_id, encounter_id, state, prescriber_id, prescriber_licence_number, signature_ref, created_by, created_at, updated_at) values (?,?,'f1',?,'enc','ordered','clin','LIC-1','sig',?,?,?)", T, "rx-" + tag + "A", pid, "clin", ts, ts);
        owner.update("insert into orders_medication.rx_order_line (tenant_id, order_id, line_no, medication_id, medication_name, dosage, frequency, duration_days, quantity_ordered) values (?,?,0,'med-1','Synthetic Med','1 tab','bd',3,6)", T, "rx-" + tag + "A");
        owner.update("insert into orders_medication.rx_order (tenant_id, id, facility_id, patient_id, encounter_id, state, prescriber_id, prescriber_licence_number, signature_ref, cancel_reason, created_by, created_at, updated_at) values (?,?,'f1',?,'enc','cancelled','clin','LIC-1','sig','stop',?,?,?)", T, "rx-" + tag + "C", pid, "clin", ts, ts);
        // invoices: one issued + payment, one draft
        owner.update("insert into revenue_cycle.invoice (tenant_id, id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor) values (?,?,?,?,'Synthetic',?,current_date,'partial',1000,0,0,1000,400,'cash')", T, "inv-" + tag, "INV-" + tag, pid, ts);
        owner.update("insert into revenue_cycle.invoice_line (tenant_id, invoice_id, position, description, quantity, unit_price, total, category) values (?,?,0,'Synthetic consult',1,1000,1000,'consultation')", T, "inv-" + tag);
        owner.update("insert into revenue_cycle.payment (tenant_id, id, payment_number, invoice_id, amount, method, paid_at, recorded_by_actor) values (?,?,?,?,600,'cash',?,'cash')", T, "pay-" + tag, "PAY-" + tag, "inv-" + tag, ts);
        owner.update("insert into revenue_cycle.invoice (tenant_id, id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor) values (?,?,?,?,'Synthetic',?,current_date,'draft',1000,0,0,1000,1000,'cash')", T, "inv-" + tag + "D", "INV-" + tag + "D", pid, ts);
        // documents: one valid, one voided
        owner.update("insert into governance.generated_document (tenant_id, id, template_type, title, patient_id, patient_name, facility_name, clinician_name, issued_date, content_data, verification_code, created_at, created_by) values (?,?,'sick_note','Note " + tag + "',?,'Synthetic','Clinic','Dr Synthetic','2026-11-01','{}'::jsonb,?,?,'clin')", T, "doc-" + tag, pid, "VC-" + tag, ts);
        owner.update("insert into governance.generated_document (tenant_id, id, template_type, title, patient_id, patient_name, facility_name, clinician_name, issued_date, content_data, verification_code, created_at, created_by, voided_at, voided_by, void_reason) values (?,?,'sick_note','Void " + tag + "',?,'Synthetic','Clinic','Dr Synthetic','2026-11-01','{}'::jsonb,?,?,'clin',?,'clin','wrong')", T, "doc-" + tag + "V", pid, "VCV-" + tag, ts, ts);
        // a notification sent to the patient
        owner.update("insert into patient_engagement.sms_log (tenant_id, id, patient_id, phone, message, type, channel, status, created_by_actor, created_at) values (?,?,?,'+237600000000','Your result is ready','lab_ready','sms','queued','sys',?)", T, "sms-" + tag, pid, ts);
        // an appointment
        owner.update("insert into outpatient_clinical.visit_type (tenant_id, code, name_en, name_fr, created_by, created_at, updated_at) values (?,'gen','General','Generale','adm',?,?) on conflict do nothing", T, ts, ts);
        owner.update("insert into outpatient_clinical.appointment (tenant_id, id, facility_id, patient_id, visit_type_code, starts_at, ends_at, status, channel, created_by, created_at, updated_at) values (?,?,'f1',?,'gen',?,?,'confirmed','desk','adm',?,?)",
                T, "appt-" + tag, pid, java.sql.Timestamp.from(now.plus(2, ChronoUnit.DAYS)), java.sql.Timestamp.from(now.plus(2, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES)), ts, ts);
    }

    private static void notFound(Runnable r) {
        assertThatThrownBy(r::run).satisfies(e -> {
            String kind = switch (e) {
                case DiagnosticsException d -> d.kind().name();
                case StockException s -> s.kind().name();
                case RevenueException rv -> rv.kind().name();
                case GovernanceException g -> g.kind().name();
                case EngagementException en -> en.kind().name();
                case PatientAccessException p -> p.kind().name();
                case Failure f -> f.kind().name();
                default -> e.toString();
            };
            assertThat(kind).isEqualTo("NOT_FOUND");
        });
    }

    /** C-18: a signed version row alone is not enough; the order must also be completed and released by a verifier. */
    @Test
    void portalLabResultsRequireAReleasedOrderAndASignedVersion() {
        java.sql.Timestamp ts = java.sql.Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS));
        String cols = "insert into diagnostics.lab_order (tenant_id, id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, requested_by, requested_by_actor, requested_at, completed_at, status, verified_by_actor, cancel_reason) ";
        String version = "insert into diagnostics.lab_result_version (tenant_id, lab_order_id, version_no, kind, results, signed_by_actor, signed_at) values (?,?,1,'original','[]'::jsonb,'clin2',?)";
        try {
            // in progress (not released) although a version row exists
            owner.update(cols + "values (?,'c18-prog','LAB-C18P',?,'Synthetic','CN-1','hematology','FBC','blood','processing','routine','Dr Synthetic','clin',?,null,'in_progress',null,null)", T, mine.id(), ts);
            owner.update(version, T, "c18-prog", ts);
            // cancelled after a version was signed
            owner.update(cols + "values (?,'c18-canc','LAB-C18C',?,'Synthetic','CN-1','hematology','FBC','blood','rejected','routine','Dr Synthetic','clin',?,null,'cancelled',null,'synthetic')", T, mine.id(), ts);
            owner.update(version, T, "c18-canc", ts);
            // completed before the release workflow: no signed version
            owner.update(cols + "values (?,'c18-legacy','LAB-C18L',?,'Synthetic','CN-1','hematology','FBC','blood','completed','routine','Dr Synthetic','clin',?,?,'completed','clin2',null)", T, mine.id(), ts, ts);
            var ids = diagnostics.labResults(me(), mine.id(), null, 50).items().stream().map(DiagnosticsPortalService.LabResult::id).toList();
            assertThat(ids).contains("lab-MR").doesNotContain("c18-prog", "c18-canc", "c18-legacy");
            notFound(() -> diagnostics.markSeen(me(), mine.id(), "lab", "c18-prog"));
            notFound(() -> diagnostics.markSeen(me(), mine.id(), "lab", "c18-canc"));
            notFound(() -> diagnostics.markSeen(me(), mine.id(), "lab", "c18-legacy"));
        } finally {
            owner.update("delete from diagnostics.lab_result_version where tenant_id = ? and lab_order_id like 'c18-%'", T);
            owner.update("delete from diagnostics.lab_order where tenant_id = ? and id like 'c18-%'", T);
        }
    }

    @Test
    void ownRecordsAreReadableAndOnlyReleasedResultsAppear() {
        var lab = diagnostics.labResults(me(), mine.id(), null, 50).items();
        assertThat(lab).extracting(DiagnosticsPortalService.LabResult::id).containsExactly("lab-MR");   // the in-progress order without a signed version is invisible
        assertThat(lab.get(0).note()).isEqualTo("Synthetic released comment");
        assertThat(lab.get(0).seen()).isFalse();
        assertThat(lab.get(0).observations()).hasSize(2);
        var hb = lab.get(0).observations().get(0);
        assertThat(hb.name()).isEqualTo("Hb");
        assertThat(hb.refLow()).isEqualByComparingTo("11.5");
        assertThat(hb.refHigh()).isEqualByComparingTo("16.5");
        assertThat(hb.flag()).isEqualTo("normal");
        assertThat(lab.get(0).observations().get(1).refLow()).isNull();   // a text range keeps refLow/refHigh null
        // read receipt: own released result only, idempotent
        var seen = diagnostics.markSeen(me(), mine.id(), "lab", "lab-MR");
        assertThat(diagnostics.markSeen(me(), mine.id(), "lab", "lab-MR").seenAt()).isEqualTo(seen.seenAt());
        assertThat(diagnostics.labResults(me(), mine.id(), null, 50).items().get(0).seen()).isTrue();
        notFound(() -> diagnostics.markSeen(me(), mine.id(), "lab", "lab-MU"));   // unreleased
        notFound(() -> diagnostics.markSeen(me(), mine.id(), "lab", "lab-OR"));   // another patient's
        notFound(() -> diagnostics.markSeen(me(), mine.id(), "imaging", "rad-MU"));   // unsigned
        assertThat(diagnostics.markSeen(me(), mine.id(), "imaging", "rad-MR").kind()).isEqualTo("imaging");
        // invoice detail carries lines and payments; drafts and foreign invoices are 404
        var inv = billing.invoice(me(), mine.id(), "inv-M");
        assertThat(inv.lines()).singleElement().satisfies(l -> assertThat(l.total()).isEqualTo(1000));
        assertThat(inv.payments()).extracting(BillingPortalService.Payment::id).containsExactly("pay-M");
        notFound(() -> billing.invoice(me(), mine.id(), "inv-MD"));
        notFound(() -> billing.invoice(me(), mine.id(), "inv-O"));
        assertThat(diagnostics.imagingResults(me(), mine.id(), null, 50).items()).extracting(DiagnosticsPortalService.ImagingResult::id).containsExactly("rad-MR");   // unsigned study hidden
        assertThat(medication.activePrescriptions(me(), mine.id(), null, 50).items()).singleElement().satisfies(p -> {
            assertThat(p.id()).isEqualTo("rx-MA");
            assertThat(p.lines()).singleElement().satisfies(l -> assertThat(l.medicationName()).isEqualTo("Synthetic Med"));
        });
        assertThat(billing.invoices(me(), mine.id(), null, 50).items()).extracting(BillingPortalService.Invoice::id).containsExactly("inv-M");   // the draft is hidden
        assertThat(billing.payments(me(), mine.id(), null, 50).items()).extracting(BillingPortalService.Payment::id).containsExactly("pay-M");
        assertThat(documents.documents(me(), mine.id(), null, 50).items()).singleElement().satisfies(d -> assertThat(d.verificationCode()).isEqualTo("VC-M"));   // voided hidden
        assertThat(inbox.notifications(me(), mine.id(), null, 50).items()).extracting(PortalInboxService.Notification::id).containsExactly("sms-M");
        assertThat(scheduling.portalList(me(), mine.id(), null, 50).items()).extracting(a -> a.id()).containsExactly("appt-M");
        // display names come from the read-only directories (employee id or login subject); unknown = null
        owner.update("update outpatient_clinical.appointment set provider_id = 'clin', room_id = 'room-1' where tenant_id = ? and id = 'appt-M'", T);
        var appt = scheduling.portalGet(me(), mine.id(), "appt-M");
        assertThat(appt.clinicianName()).isEqualTo("Dr Synthetic Ndi, Senior Clinician");
        assertThat(appt.roomName()).isEqualTo("Consult Room 2");
        owner.update("update outpatient_clinical.appointment set provider_id = 'nobody', room_id = null where tenant_id = ? and id = 'appt-M'", T);
        assertThat(scheduling.portalGet(me(), mine.id(), "appt-M").clinicianName()).isNull();
        assertThat(medication.activePrescriptions(me(), mine.id(), null, 50).items().get(0).prescriberName()).isEqualTo("Dr Synthetic Ndi, Senior Clinician");
    }

    @Test
    void anotherPatientOfTheSameTenantIsNotFoundEverywhere() {
        String o = other.id();
        notFound(() -> diagnostics.labResults(me(), o, null, 50));
        notFound(() -> diagnostics.imagingResults(me(), o, null, 50));
        notFound(() -> medication.activePrescriptions(me(), o, null, 50));
        notFound(() -> billing.invoices(me(), o, null, 50));
        notFound(() -> billing.payments(me(), o, null, 50));
        notFound(() -> documents.documents(me(), o, null, 50));
        notFound(() -> inbox.notifications(me(), o, null, 50));
        notFound(() -> inbox.messages(me(), o, null, 50));
        notFound(() -> inbox.send(me(), o, new PortalInboxService.SendInput("s", "b"), "k-x1"));
        notFound(() -> scheduling.portalList(me(), o, null, 50));
        notFound(() -> scheduling.portalGet(me(), o, "appt-O"));
        notFound(() -> scheduling.portalCancel(me(), o, "appt-O", "r", 1L));
        notFound(() -> portal.myContact(me(), o));
        notFound(() -> portal.updateMyContact(me(), o, 1L, new PortalService.ContactChange("+237611111111", null, null, null, null)));
        // my own patient id with ANOTHER patient's appointment id is also 404
        notFound(() -> scheduling.portalGet(me(), mine.id(), "appt-O"));
        notFound(() -> scheduling.portalCancel(me(), mine.id(), "appt-O", "r", 1L));
        // a revoked link cuts access at once
        var temp = patient(T, "Portal Temp");
        var link = portal.link(ctx(T, "adm", "admin"), temp.id(), "acct-mine");
        assertThat(diagnostics.labResults(me(), temp.id(), null, 50).items()).isEmpty();
        portal.revoke(ctx(T, "adm", "admin"), link.id());
        notFound(() -> diagnostics.labResults(me(), temp.id(), null, 50));
        // the other patient's appointment is untouched
        assertThat(owner.queryForObject("select status from outpatient_clinical.appointment where tenant_id = ? and id = 'appt-O'", String.class, T)).isEqualTo("confirmed");
    }

    @Test
    void staffRolesCannotUseThePortalAndPatientsCannotUseTheClinicInbox() {
        for (String role : List.of("admin", "clinician", "cashier", "lab_technician")) {
            var staff = ctx(T, "u", role);
            assertThatThrownBy(() -> diagnostics.labResults(staff, mine.id(), null, 50)).isInstanceOfSatisfying(DiagnosticsException.class, e -> assertThat(e.kind()).isEqualTo(DiagnosticsException.Kind.FORBIDDEN));
            assertThatThrownBy(() -> billing.invoices(staff, mine.id(), null, 50)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.FORBIDDEN));
            assertThatThrownBy(() -> scheduling.portalList(staff, mine.id(), null, 50)).isInstanceOfSatisfying(Failure.class, e -> assertThat(e.kind()).isEqualTo(Failure.Kind.FORBIDDEN));
        }
        assertThatThrownBy(() -> inbox.clinicInbox(me(), null, 50)).isInstanceOfSatisfying(EngagementException.class, e -> assertThat(e.kind()).isEqualTo(EngagementException.Kind.FORBIDDEN));
    }

    @Test
    void theRoleIsRefusedBeforeAnyHeaderOrBodyIsUsed() throws Exception {
        TenantContextHolder.set(ctx(T, "u", "clinician"));
        // no Idempotency-Key, no If-Match, empty or invalid body: still 403, never 400/404/422
        mvc.perform(post("/api/v1/outpatient-clinical/portal/patients/" + other.id() + "/appointments").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/outpatient-clinical/portal/patients/x/appointments/y/cancel").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/outpatient-clinical/portal/patients/x/appointments/y/reschedule").header("If-Match", "not-a-number")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/patient-access/portal/patients/x/contact").header("If-Match", "nope").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/patient-engagement/portal/patients/x/messages").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(me());
        mvc.perform(post("/api/v1/patient-engagement/portal-messages/x/replies").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        // and the patient's own calls still validate: missing key = 400, other patient = 404
        mvc.perform(post("/api/v1/patient-engagement/portal/patients/" + mine.id() + "/messages").contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"s\",\"body\":\"b\"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/patient-engagement/portal/patients/" + other.id() + "/notifications")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/outpatient-clinical/portal/patients/" + mine.id() + "/appointments")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value("appt-M"));
    }

    @Test
    void writesAreIdempotentVersionedAuditedAndOwnOnly() throws Exception {
        // request an appointment (idempotent on the key)
        Instant s = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        var in = new SchedulingService.PortalRequestInput("f1", "gen", s, s.plus(30, ChronoUnit.MINUTES), "Synthetic cough");
        var a = scheduling.portalRequest(me(), mine.id(), in, "k-appt");
        assertThat(scheduling.portalRequest(me(), mine.id(), in, "k-appt").id()).isEqualTo(a.id());
        assertThat(a.status()).isEqualTo("requested");
        assertThat(a.channel()).isEqualTo("portal");
        assertThat(a.statusReason()).isEqualTo("Synthetic cough");
        assertThat(scheduling.portalVisitTypes(me(), mine.id())).extracting(SchedulingService.PortalVisitType::code).containsExactly("gen");
        notFound(() -> scheduling.portalVisitTypes(me(), other.id()));
        // cancel needs a reason and the right version
        assertThatThrownBy(() -> scheduling.portalCancel(me(), mine.id(), a.id(), " ", 1L)).isInstanceOf(Failure.class);
        assertThatThrownBy(() -> scheduling.portalCancel(me(), mine.id(), a.id(), "travel", 9L)).isInstanceOfSatisfying(Failure.class, e -> assertThat(e.kind()).isEqualTo(Failure.Kind.VERSION_CONFLICT));
        assertThat(scheduling.portalCancel(me(), mine.id(), a.id(), "travel", 1L).status()).isEqualTo("cancelled");
        // reschedule the seeded visit
        var next = scheduling.portalReschedule(me(), mine.id(), "appt-M", s.plus(1, ChronoUnit.DAYS), s.plus(1, ChronoUnit.DAYS).plus(20, ChronoUnit.MINUTES), "clash", 1L);
        assertThat(next.status()).isEqualTo("requested");
        assertThat(scheduling.portalGet(me(), mine.id(), "appt-M").status()).isEqualTo("rescheduled");
        // a facility where the patient is neither registered nor seen: 422; seen there (checked-in visit) = allowed
        var elsewhere = new SchedulingService.PortalRequestInput("f9", "gen", s.plus(2, ChronoUnit.DAYS), s.plus(2, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES), null);
        assertThatThrownBy(() -> scheduling.portalRequest(me(), mine.id(), elsewhere, "k-f9")).isInstanceOfSatisfying(Failure.class, e -> assertThat(e.kind()).isEqualTo(Failure.Kind.UNPROCESSABLE));
        TenantContextHolder.set(me());
        mvc.perform(post("/api/v1/outpatient-clinical/portal/patients/" + mine.id() + "/appointments").header("Idempotency-Key", "k-f9h").contentType(MediaType.APPLICATION_JSON)
                .content("{\"facilityId\":\"f9\",\"visitTypeCode\":\"gen\",\"startsAt\":\"" + s.plus(3, ChronoUnit.DAYS) + "\",\"endsAt\":\"" + s.plus(3, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES) + "\"}"))
                .andExpect(status().isUnprocessableEntity());
        TenantContextHolder.clear();
        owner.update("insert into outpatient_clinical.appointment (tenant_id, id, facility_id, patient_id, visit_type_code, starts_at, ends_at, status, channel, created_by, created_at, updated_at) values (?,'appt-f9',?,?,'gen',now() - interval '30 days',now() - interval '30 days' + interval '20 minutes','checked_in','desk','adm',now(),now())", T, "f9", mine.id());
        assertThat(scheduling.portalRequest(me(), mine.id(), elsewhere, "k-f9").facilityId()).isEqualTo("f9");
        // contact update: If-Match, audit, outbox
        var c = portal.myContact(me(), mine.id());
        var updated = portal.updateMyContact(me(), mine.id(), c.version(), new PortalService.ContactChange("+237699999999", null, null, "Synthetic Relative +237600000001", "fr"));
        assertThat(updated.phone()).isEqualTo("+237699999999");
        assertThat(updated.version()).isEqualTo(c.version() + 1);
        assertThatThrownBy(() -> portal.updateMyContact(me(), mine.id(), c.version(), new PortalService.ContactChange("+237611111111", null, null, null, null)))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(PatientAccessException.Kind.VERSION_CONFLICT));
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type = 'patient_access.patient.updated' and aggregate_id = ?", Integer.class, T, mine.id())).isGreaterThanOrEqualTo(1);
        // secure message round trip
        var m = inbox.send(me(), mine.id(), new PortalInboxService.SendInput("Question", "Synthetic question"), "k-msg");
        assertThat(inbox.send(me(), mine.id(), new PortalInboxService.SendInput("Question", "Synthetic question"), "k-msg").id()).isEqualTo(m.id());
        assertThatThrownBy(() -> inbox.send(me(), mine.id(), new PortalInboxService.SendInput("Other", "x"), "k-msg")).isInstanceOfSatisfying(EngagementException.class, e -> assertThat(e.kind()).isEqualTo(EngagementException.Kind.IDEMPOTENCY_CONFLICT));
        assertThat(m.facilityId()).isEqualTo("f1");   // the patient's registration facility
        var clin = new TenantContext(T, Set.of("f1"), "clin", Set.of("clinician"), false);
        assertThat(inbox.clinicInbox(clin, null, 50).items()).extracting(PortalInboxService.Message::id).contains(m.id());
        var otherSite = new TenantContext(T, Set.of("f2"), "clin2", Set.of("clinician"), false);   // a clinician of another facility sees none of it
        assertThat(inbox.clinicInbox(otherSite, null, 50).items()).extracting(PortalInboxService.Message::id).doesNotContain(m.id());
        assertThatThrownBy(() -> inbox.reply(otherSite, m.id(), new PortalInboxService.SendInput("x", "y"), "k-other")).isInstanceOfSatisfying(EngagementException.class, e -> assertThat(e.kind()).isEqualTo(EngagementException.Kind.FACILITY_FORBIDDEN));
        var reply = inbox.reply(clin, m.id(), new PortalInboxService.SendInput("Re: Question", "Synthetic answer"), "k-reply");
        assertThat(inbox.messages(me(), mine.id(), null, 50).items()).extracting(PortalInboxService.Message::id).contains(m.id(), reply.id());
        assertThat(inbox.markRead(me(), mine.id(), reply.id()).readAt()).isNotNull();
        notFound(() -> inbox.markRead(ctx(T, "acct-other", "patient"), other.id(), reply.id()));   // the other patient cannot touch my thread
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type like 'patient_engagement.portal_message.%'", Integer.class, T)).isEqualTo(2);
    }

    @Test
    void rlsKeepsAnotherTenantOutEvenWithTheSameAccountSubject() {
        var sameSubject = ctx(T2, "acct-mine", "patient");
        notFound(() -> diagnostics.labResults(sameSubject, mine.id(), null, 50));
        notFound(() -> billing.invoices(sameSubject, mine.id(), null, 50));
        notFound(() -> inbox.messages(sameSubject, mine.id(), null, 50));
        // under tenant B's RLS context the portal tables of tenant A are invisible and cannot be written
        Supplier<Integer> count = () -> app.queryForObject("select count(*) from patient_engagement.portal_message", Integer.class);
        inbox.send(me(), mine.id(), new PortalInboxService.SendInput("RLS", "Synthetic"), "k-rls");
        assertThat(tx.execute(ctx(T2, "adm", "admin"), count)).isZero();
        assertThat(tx.execute(me(), count)).isPositive();
        assertThat(tx.execute(ctx(T2, "adm", "admin"), () -> app.queryForObject("select count(*) from diagnostics.lab_result_version", Integer.class))).isZero();
        assertThatThrownBy(() -> tx.execute(ctx(T2, "adm", "admin"), () -> app.update("insert into patient_engagement.portal_message (tenant_id, id, patient_id, direction, subject, body, sender_actor, sent_at) values (?,'x',?,'patient_to_clinic','s','b','a',now())", T, mine.id())))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(me(), () -> app.update("delete from patient_engagement.portal_message"))).isInstanceOf(Exception.class);   // never deleted
        assertThatThrownBy(() -> tx.execute(me(), () -> app.update("update patient_engagement.portal_message set body = 'changed'"))).isInstanceOf(Exception.class);   // never edited
    }

    @Test
    void ownMobileMoneyPaymentStatusIsReadableOnlyByThatPatient() throws Exception {
        String base = "/api/v1/revenue-cycle/portal/patients/";
        TenantContextHolder.set(me());
        String body = mvc.perform(post(base + mine.id() + "/invoices/inv-M/mobile-money-payments").header("Idempotency-Key", "k-mm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":400,\"provider\":\"MTN MoMo\",\"payerPhone\":\"" + mine.phone() + "\"}")).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("pending")).andReturn().getResponse().getContentAsString();
        String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        // own -> 200
        mvc.perform(get(base + mine.id() + "/invoices/inv-M/mobile-money-payments/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.invoiceId").value("inv-M"));
        // amount above the balance due is refused; paying another patient's invoice is 404
        mvc.perform(post(base + mine.id() + "/invoices/inv-M/mobile-money-payments").header("Idempotency-Key", "k-mm2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":401,\"provider\":\"MTN MoMo\",\"payerPhone\":\"" + mine.phone() + "\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(base + mine.id() + "/invoices/inv-O/mobile-money-payments").header("Idempotency-Key", "k-mm3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":100,\"provider\":\"MTN MoMo\",\"payerPhone\":\"" + mine.phone() + "\"}")).andExpect(status().isNotFound());
        // the payment under the wrong invoice, another patient's id, or read by another patient: 404
        mvc.perform(get(base + mine.id() + "/invoices/inv-O/mobile-money-payments/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(base + mine.id() + "/invoices/inv-MD/mobile-money-payments/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(base + other.id() + "/invoices/inv-M/mobile-money-payments/" + id)).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx(T, "acct-other", "patient"));
        mvc.perform(get(base + other.id() + "/invoices/inv-O/mobile-money-payments/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(base + mine.id() + "/invoices/inv-M/mobile-money-payments/" + id)).andExpect(status().isNotFound());
        // wrong role -> 403 before any header or body is used
        for (String role : List.of("cashier", "admin", "clinician")) {
            TenantContextHolder.set(ctx(T, "u", role));
            mvc.perform(get(base + mine.id() + "/invoices/inv-M/mobile-money-payments/" + id)).andExpect(status().isForbidden());
            mvc.perform(post(base + mine.id() + "/invoices/inv-M/mobile-money-payments").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        }
    }

    // ---- mobile audit wave: S-06 / S-07 / S-12 / S-11 / S-09 -------------------------------------------------------------------
    private static Patient patientAged(String name, int age) {
        return patients.register(ctx(T, "setup", "admin"), "f1", new Patient(null, null, null, null, name, age, Patient.Gender.FEMALE, "+2376001" + Math.abs(name.hashCode() % 10000), "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static void invoice(String id, String pid, long balance) {
        owner.update("insert into revenue_cycle.invoice (tenant_id, id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor) values (?,?,?,?,'Synthetic',now(),current_date,'unpaid',?,0,0,?,?,'cash')",
                T, id, "N-" + id, pid, balance, balance, balance);
    }

    private static String mm(long amount, String phone) { return "{\"amount\":" + amount + ",\"provider\":\"MTN MoMo\",\"payerPhone\":\"" + phone + "\"}"; }

    @Test
    void s06OnePendingCollectionPerInvoiceAndRetriesReuseIt() throws Exception {
        Patient p = patientAged("Synthetic Payer Six", 40);
        portal.link(ctx(T, "adm", "admin"), p.id(), "acct-s06");
        invoice("inv-s06", p.id(), 1000);
        TenantContextHolder.set(ctx(T, "acct-s06", "patient"));
        String base = "/api/v1/revenue-cycle/portal/patients/" + p.id() + "/invoices/inv-s06/mobile-money-payments";
        String first = mvc.perform(post(base).header("Idempotency-Key", "s06-a").contentType(MediaType.APPLICATION_JSON).content(mm(500, p.phone()))).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String id = first.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        // same key -> same collection
        mvc.perform(post(base).header("Idempotency-Key", "s06-a").contentType(MediaType.APPLICATION_JSON).content(mm(500, p.phone()))).andExpect(status().isAccepted()).andExpect(jsonPath("$.id").value(id));
        // a lost key, same payer/amount -> the SAME pending collection (no second prompt)
        mvc.perform(post(base).header("Idempotency-Key", "s06-b").contentType(MediaType.APPLICATION_JSON).content(mm(500, p.phone()))).andExpect(status().isAccepted()).andExpect(jsonPath("$.id").value(id));
        // a different amount while one is pending -> 409 (pending total can never exceed the balance)
        mvc.perform(post(base).header("Idempotency-Key", "s06-c").contentType(MediaType.APPLICATION_JSON).content(mm(500 - 1, p.phone()))).andExpect(status().isConflict());
        assertThat(tx.execute(me(), () -> app.queryForObject("select count(*) from revenue_cycle.payment_collection where invoice_id = 'inv-s06' and status = 'pending'", Integer.class))).isEqualTo(1);
        // the cashier path obeys the same one-pending rule
        assertThatThrownBy(() -> collections.request(ctx(T, "cash", "cashier"), "inv-s06", 100, "MTN MoMo", p.phone(), "s06-cash"))
                .isInstanceOf(com.opeshealth.revenue_cycle.application.RevenueException.class).hasMessageContaining("already pending");
    }

    @Test
    void s07PayerMustBeRegisteredPhoneAndQuotasApply() throws Exception {
        Patient p = patientAged("Synthetic Payer Seven", 40);
        portal.link(ctx(T, "adm", "admin"), p.id(), "acct-s07");
        TenantContext pt = ctx(T, "acct-s07", "patient");
        var links = new com.opeshealth.revenue_cycle.infrastructure.PatientAccessPortalLinks(portal);
        invoice("inv-s07-0", p.id(), 1000);
        // any other number is refused (no USSD prompt to arbitrary phones)
        assertThatThrownBy(() -> collections.requestForPatient(pt, p.id(), "inv-s07-0", 100, "MTN MoMo", "+237699999999", "s07-x", links)).hasMessageContaining("registered phone");
        assertThat(tx.execute(pt, () -> app.queryForObject("select count(*) from revenue_cycle.payment_collection where invoice_id = 'inv-s07-0'", Integer.class))).isZero();
        // national format of the same number is accepted
        String national = "00" + p.phone().substring(1);   // international-prefix form of the same number
        collections.withPortalQuotas(new com.opeshealth.revenue_cycle.application.payments.CollectionService.PortalQuotas(10, 2));
        try {
            collections.requestForPatient(pt, p.id(), "inv-s07-0", 100, "MTN MoMo", national, "s07-0", links);
            invoice("inv-s07-1", p.id(), 1000);
            collections.requestForPatient(pt, p.id(), "inv-s07-1", 100, "MTN MoMo", p.phone(), "s07-1", links);
            invoice("inv-s07-2", p.id(), 1000);
            // third collection to the same phone within 24 h -> 429
            assertThatThrownBy(() -> collections.requestForPatient(pt, p.id(), "inv-s07-2", 100, "MTN MoMo", p.phone(), "s07-2", links))
                    .isInstanceOf(com.opeshealth.platform.application.ratelimit.RateLimitedException.class);
            collections.withPortalQuotas(new com.opeshealth.revenue_cycle.application.payments.CollectionService.PortalQuotas(2, 10));
            assertThatThrownBy(() -> collections.requestForPatient(pt, p.id(), "inv-s07-2", 100, "MTN MoMo", p.phone(), "s07-3", links))
                    .isInstanceOf(com.opeshealth.platform.application.ratelimit.RateLimitedException.class);
            // per-account burst limiter (in memory)
            collections.withPortalQuotas(new com.opeshealth.revenue_cycle.application.payments.CollectionService.PortalQuotas(100, 100))
                    .withPortalBurstLimiter(new com.opeshealth.platform.application.ratelimit.RateLimiter("b", com.opeshealth.platform.application.ratelimit.RateLimiter.Config.of(1, 60), CLOCK));
            collections.requestForPatient(pt, p.id(), "inv-s07-2", 100, "MTN MoMo", p.phone(), "s07-4", links);
            assertThatThrownBy(() -> collections.requestForPatient(pt, p.id(), "inv-s07-2", 100, "MTN MoMo", p.phone(), "s07-5", links))
                    .isInstanceOf(com.opeshealth.platform.application.ratelimit.RateLimitedException.class);
        } finally {
            collections.withPortalQuotas(com.opeshealth.revenue_cycle.application.payments.CollectionService.PortalQuotas.DEFAULT).withPortalBurstLimiter(null);
        }
    }

    @Test
    void s12RoleIsCheckedBeforeTheMalformedBody() throws Exception {
        TenantContextHolder.set(ctx(T, "u", "cashier"));
        mvc.perform(post("/api/v1/revenue-cycle/portal/patients/" + mine.id() + "/invoices/inv-M/mobile-money-payments").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().isForbidden());
        TenantContextHolder.set(me());
        mvc.perform(post("/api/v1/revenue-cycle/portal/patients/" + mine.id() + "/invoices/inv-M/mobile-money-payments").header("Idempotency-Key", "s12").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/revenue-cycle/portal/patients/" + mine.id() + "/invoices/inv-M/mobile-money-payments").header("Idempotency-Key", "s12b").contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"9\",\"provider\":\"MTN MoMo\",\"payerPhone\":\"1\"}")).andExpect(status().isBadRequest());
        // admin link body: role before body too
        TenantContextHolder.set(ctx(T, "u", "clinician"));
        mvc.perform(post("/api/v1/patient-access/portal-links").contentType(MediaType.APPLICATION_JSON).content("{broken")).andExpect(status().isForbidden());
    }

    @Test
    void s11GuardianLinksOnMinorsExpireAtMajorityAndAdultsCanRevoke() throws Exception {
        TenantContext adm = ctx(T, "adm", "admin");
        Patient child = patientAged("Synthetic Child", 10);
        var g = portal.link(adm, new PortalService.LinkRequest(child.id(), "acct-guardian", "guardian", null, null));
        assertThat(g.validUntil()).isNotNull().isBefore(Instant.now().plus(365L * 12, ChronoUnit.DAYS)).isAfter(Instant.now().plus(365L * 10, ChronoUnit.DAYS));   // default 21
        // tenant policy changes the age for new links
        assertThat(portal.setPolicy(adm, 18).ageOfMajority()).isEqualTo(18);
        Patient child2 = patientAged("Synthetic Child Two", 10);
        var g2 = portal.link(adm, new PortalService.LinkRequest(child2.id(), "acct-guardian", "guardian", null, null));
        assertThat(g2.validUntil()).isBefore(Instant.now().plus(365L * 9, ChronoUnit.DAYS));
        portal.setPolicy(adm, 21);
        // invalid requests
        assertThatThrownBy(() -> portal.link(adm, new PortalService.LinkRequest(child.id(), "acct-x", "caregiver", Set.of("appointments"), null))).hasMessageContaining("validUntil");
        assertThatThrownBy(() -> portal.link(adm, new PortalService.LinkRequest(child.id(), "acct-x", "self", Set.of("billing"), null))).hasMessageContaining("never scoped");
        assertThatThrownBy(() -> portal.link(adm, new PortalService.LinkRequest(child.id(), "acct-x", "boss", null, null))).hasMessageContaining("relationship");
        assertThatThrownBy(() -> portal.setPolicy(adm, 40)).isInstanceOf(PatientAccessException.class);
        assertThatThrownBy(() -> portal.setPolicy(ctx(T, "u", "patient"), 18)).isInstanceOf(PatientAccessException.class);
        // an expired link answers 404 like no link
        owner.update("update patient_access.patient_portal_link set linked_at = now() - interval '2 day', valid_until = now() - interval '1 day' where tenant_id = ? and id = ?", T, g.id());
        notFound(() -> portal.myPatient(ctx(T, "acct-guardian", "patient"), child.id()));
        assertThat(portal.myPatients(ctx(T, "acct-guardian", "patient"))).extracting(PortalService.PortalPatient::id).doesNotContain(child.id()).contains(child2.id());

        // scoped caregiver: appointments only -> other areas are 404 (scope comes from the request path)
        Patient adult = patientAged("Synthetic Adult", 45);
        portal.link(adm, adult.id(), "acct-adult");
        var cg = portal.link(adm, new PortalService.LinkRequest(adult.id(), "acct-carer", "caregiver", Set.of("appointments"), Instant.now().plus(30, ChronoUnit.DAYS)));
        assertThat(cg.scopes()).containsExactly("appointments");
        assertThat(com.opeshealth.patient_access.infrastructure.HttpPortalAccess.scopeOf("/api/v1/revenue-cycle/portal/patients/x/invoices")).isEqualTo("billing");
        String[] scope = {"billing"};
        PortalService scoped = new PortalService(tx, new JdbcPortalRepository(app), new JdbcPatientRepository(app), new OutboxPatientEvents(app), CLOCK)
                .withAccess(() -> new com.opeshealth.patient_access.application.PortalAccess.Access(scope[0], true));
        TenantContext carer = ctx(T, "acct-carer", "patient");
        notFound(() -> tx.execute(carer, () -> { scoped.requireLinkedJoined(carer, adult.id()); return null; }));
        scope[0] = "appointments";
        tx.execute(carer, () -> { scoped.requireLinkedJoined(carer, adult.id()); return null; });
        scope[0] = "unknown";
        notFound(() -> tx.execute(carer, () -> { scoped.requireLinkedJoined(carer, adult.id()); return null; }));

        // the adult sees and revokes the caregiver link (HTTP), never their own; a minor cannot manage links; the carer cannot either
        TenantContextHolder.set(ctx(T, "acct-adult", "patient"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + adult.id() + "/links")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].accountId").doesNotExist());
        mvc.perform(post("/api/v1/patient-access/portal/patients/" + adult.id() + "/links/" + cg.id() + "/revoke")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("revoked"));
        notFound(() -> tx.execute(carer, () -> { scoped.requireLinkedJoined(carer, adult.id()); return null; }));
        String selfId = tx.execute(me(), () -> app.queryForObject("select id from patient_access.patient_portal_link where account_id = 'acct-adult'", String.class));
        mvc.perform(post("/api/v1/patient-access/portal/patients/" + adult.id() + "/links/" + selfId + "/revoke")).andExpect(status().isBadRequest());
        TenantContextHolder.set(carer);
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + adult.id() + "/links")).andExpect(status().isNotFound());
        portal.link(adm, child2.id(), "acct-child2");
        TenantContextHolder.set(ctx(T, "acct-child2", "patient"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + child2.id() + "/links")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx(T, "u", "admin"));
        mvc.perform(get("/api/v1/patient-access/portal/patients/" + adult.id() + "/links")).andExpect(status().isForbidden());
    }

    @Test
    void s09PortalReadsAreAuditedWithIdsOnly() {
        var reads = new com.opeshealth.platform.infrastructure.persistence.AsyncPatientReadAudit(tx, app, CLOCK, 100);
        try {
            PortalService audited = new PortalService(tx, new JdbcPortalRepository(app), new JdbcPatientRepository(app), new OutboxPatientEvents(app), CLOCK).withReadAudit(reads)
                    .withAccess(() -> new com.opeshealth.patient_access.application.PortalAccess.Access("results", true));
            tx.execute(me(), () -> { audited.requireLinkedJoined(me(), mine.id()); return null; });
            reads.flush();
            var row = tx.execute(me(), () -> app.queryForMap("select category, record_kind, record_id, patient_id, actor_id, purpose from platform.sensitive_read_log where record_kind = 'portal_results' and patient_id = ?", mine.id()));
            assertThat(row).containsEntry("category", "patient_read").containsEntry("actor_id", "acct-mine").containsEntry("purpose", "self").containsEntry("record_id", mine.id());
        } finally { reads.close(); }
    }
}
