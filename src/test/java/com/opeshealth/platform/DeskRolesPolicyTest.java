package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.hospital_operations.application.WorkflowService;
import com.opeshealth.hospital_operations.domain.Workflow.Queue;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.ChargePostingService;
import com.opeshealth.revenue_cycle.domain.Billing;
import com.opeshealth.revenue_cycle.domain.Billing.Category;
import com.opeshealth.revenue_cycle.domain.Billing.Invoice;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Desk login roles (D760-D764), pure rules: the golden table of which desk may do what (written here independently of the production constants), the least-privilege invariants as a
 * function that can be run against MUTATED policies (the mutation check: every mutant must be reported), and the whole-XAF invoice recalculation when an unpriced line is priced.
 */
class DeskRolesPolicyTest {
    static final Set<String> DESKS = Set.of("triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer");

    /** The golden queue of each desk. */
    static final Map<String, Set<Queue>> GOLDEN_QUEUES = Map.of("triage_nurse", Set.of(Queue.TRIAGE), "pharmacist", Set.of(Queue.PHARMACY), "cashier", Set.of(Queue.CASHIER),
            "lab_technician", Set.of(Queue.LAB), "radiographer", Set.of(Queue.IMAGING));

    /** Least-privilege invariants over a queue policy and the route-level role sets; returns the violations (empty = the policy is acceptable). */
    static List<String> violations(Map<String, Set<Queue>> deskQueues, Map<String, Set<String>> routeSets) {
        List<String> v = new ArrayList<>();
        for (String d : DESKS) {
            Set<Queue> q = deskQueues.getOrDefault(d, Set.of());
            if (!q.equals(GOLDEN_QUEUES.get(d))) v.add(d + " queue policy " + q + " differs from " + GOLDEN_QUEUES.get(d));
        }
        for (Map.Entry<String, Set<String>> e : routeSets.entrySet())
            for (String d : DESKS)
                if (e.getValue().contains(d) && !GOLDEN_ROUTE_DESKS.getOrDefault(e.getKey(), Set.of()).contains(d)) v.add(d + " must not be in " + e.getKey());
        for (Map.Entry<String, Set<String>> e : GOLDEN_ROUTE_DESKS.entrySet())
            for (String d : e.getValue())
                if (!routeSets.getOrDefault(e.getKey(), Set.of()).contains(d)) v.add(d + " is missing from " + e.getKey());
        return v;
    }

    /** Which desk roles each role set may contain (golden, independent of the production constants). */
    static final Map<String, Set<String>> GOLDEN_ROUTE_DESKS = Map.ofEntries(
            Map.entry("WorkflowService.READ", Set.of()),
            Map.entry("WorkflowService.WORK", Set.of()),
            Map.entry("WorkflowService.DESK_COMPLETE", Set.of("triage_nurse", "lab_technician", "radiographer", "pharmacist")),   // pharmacy audit: the pharmacist closes a pharmacy item by hand
            Map.entry("BillingService.READ", Set.of()),
            Map.entry("BillingService.WRITE", Set.of()),
            Map.entry("BillingService.BILLING_READ", Set.of("cashier")),
            Map.entry("BillingService.PAYMENT", Set.of("cashier")),
            Map.entry("BillingService.PRICE", Set.of("cashier")),
            Map.entry("LabService.READ", Set.of()),
            Map.entry("LabService.WORK", Set.of()),
            Map.entry("LabService.ORDER", Set.of()),
            Map.entry("LabService.LAB_READ", Set.of("lab_technician")),
            Map.entry("LabService.LAB_BENCH", Set.of("lab_technician")),
            Map.entry("LabService.IMAGING_READ", Set.of("radiographer")),
            Map.entry("LabService.IMAGING_REPORT", Set.of("radiographer")),
            Map.entry("StockService.READ", Set.of("pharmacist")),   // pharmacy audit (X1): stock reads and receiving
            Map.entry("StockService.WRITE", Set.of()),
            Map.entry("StockService.RECEIVE", Set.of("pharmacist")),
            Map.entry("StockService.DISPENSE", Set.of("pharmacist")),
            Map.entry("ChargePostingService.POST", Set.of("pharmacist")),
            Map.entry("PatientService.SUMMARY", Set.of("triage_nurse", "pharmacist", "cashier")),
            Map.entry("PatientService.READ", Set.of()),
            Map.entry("PatientService.WRITE", Set.of()),
            Map.entry("PatientService.DIRECTORY_READ", Set.of("triage_nurse", "pharmacist", "cashier")),   // nurse audit (X5); pharmacy audit (X2): pharmacist and cashier find a patient (read only)
            Map.entry("PatientService.REGISTER", Set.of("triage_nurse")),
            Map.entry("BillingService.CREATE", Set.of("cashier")),   // pharmacy audit: the cashier issues an invoice (counter sale)
            Map.entry("CashService.SHIFT_WRITE", Set.of("cashier")),   // the cashier opens / closes their own shift
            Map.entry("RxService.EXTERNAL_ENTRY", Set.of("pharmacist")));   // the pharmacist enters an external (paper) prescription

    static Map<String, Set<String>> productionRouteSets() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        m.put("WorkflowService.READ", WorkflowService.READ_ROLES);
        m.put("WorkflowService.WORK", WorkflowService.WORK_ROLES);
        m.put("WorkflowService.DESK_COMPLETE", WorkflowService.DESK_COMPLETE_ROLES);
        m.put("BillingService.READ", BillingService.READ_ROLES);
        m.put("BillingService.WRITE", BillingService.WRITE_ROLES);
        m.put("BillingService.BILLING_READ", BillingService.BILLING_READ_ROLES);
        m.put("BillingService.PAYMENT", BillingService.PAYMENT_ROLES);
        m.put("BillingService.PRICE", BillingService.PRICE_ROLES);
        m.put("LabService.READ", LabService.READ_ROLES);
        m.put("LabService.WORK", LabService.WORK_ROLES);
        m.put("LabService.ORDER", LabService.ORDER_ROLES);
        m.put("LabService.LAB_READ", LabService.LAB_READ_ROLES);
        m.put("LabService.LAB_BENCH", LabService.LAB_BENCH_ROLES);
        m.put("LabService.IMAGING_READ", LabService.IMAGING_READ_ROLES);
        m.put("LabService.IMAGING_REPORT", LabService.IMAGING_REPORT_ROLES);
        m.put("StockService.READ", StockService.READ_ROLES);
        m.put("StockService.WRITE", StockService.WRITE_ROLES);
        m.put("StockService.RECEIVE", StockService.RECEIVE_ROLES);
        m.put("StockService.DISPENSE", StockService.DISPENSE_ROLES);
        m.put("ChargePostingService.POST", ChargePostingService.POST_ROLES);
        m.put("PatientService.SUMMARY", PatientService.SUMMARY_ROLES);
        m.put("PatientService.READ", PatientService.READ_ROLES);
        m.put("PatientService.WRITE", PatientService.WRITE_ROLES);
        m.put("PatientService.DIRECTORY_READ", PatientService.DIRECTORY_READ_ROLES);
        m.put("PatientService.REGISTER", PatientService.REGISTER_ROLES);
        m.put("BillingService.CREATE", BillingService.CREATE_ROLES);
        m.put("CashService.SHIFT_WRITE", com.opeshealth.revenue_cycle.application.CashService.SHIFT_WRITE_ROLES);
        m.put("RxService.EXTERNAL_ENTRY", com.opeshealth.orders_medication.application.RxService.EXTERNAL_ENTRY_ROLES);
        return m;
    }

    @Test
    void theShippedPolicyHasNoViolation() {
        assertThat(violations(WorkflowService.DESK_QUEUES, productionRouteSets())).isEmpty();
    }

    @Test
    void everyDeskRoleIsALoginRoleAndNothingElseGainedOne() {
        assertThat(RoleCatalogueDefaults.DESK_ROLES).isEqualTo(DESKS);
        assertThat(RoleCatalogueDefaults.JWT_ROLES).containsAll(DESKS).contains("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner", "hr_payroll", "accountant", "pharmacy_assistant", "auditor", "ward_nurse").hasSize(16);   // feat/rbac-tightening: + ward_nurse;   // feat/audit-trail: + auditor;   // feat/workspaces D6: + pharmacy_assistant (a login role, not a desk role); D831: + hr_payroll
        assertThat(KeycloakJwtConverter.KNOWN_ROLES).containsAll(DESKS).contains("pharmacy_assistant", "auditor", "ward_nurse").hasSize(17);   // + ward_nurse (feat/rbac-tightening),   // + auditor (feat/audit-trail), + pharmacy_assistant (feat/workspaces D6), + platform_admin, + hr_payroll (D831)
        // a tenant admin may hand out the desk roles and the two clinical ones, never the platform, partner, research or patient roles
        assertThat(IdentityPolicy.defaults().grantableRoles()).containsExactlyInAnyOrder("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");
        // the catalogue roles that already existed in the TypeScript matrix map to the desk login role of the same name
        assertThat(RoleCatalogueDefaults.JWT_ROLE_OF_MATRIX_ROLE).containsEntry("triage_nurse", "triage_nurse").containsEntry("pharmacist", "pharmacist").containsEntry("cashier", "cashier")
                .doesNotContainKey("lab_technician").doesNotContainKey("radiographer");
        assertThat(RoleCatalogueDefaults.MATRIX_ROLE_OF_JWT_ROLE).containsEntry("saas_admin", "super_admin").containsEntry("admin", "facility_director").containsEntry("clinician", "senior_doctor");
    }

    @Test
    void anUnknownOrPlatformRoleIsStillNotAcceptedFromATenantAdmin() {
        for (String r : List.of("saas_admin", "platform_admin", "root"))
            assertThatThrownBy(() -> new IdentityPolicy(null, null, Set.of("pharmacist", r))).as(r).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- the mutation check: every mutant of the policy must be reported -------------------------------------------------------------------
    @Test
    void mutationCheckEveryWideningOrNarrowingOfADeskIsReported() {
        int caught = 0;
        // queue mutants: a desk gains another desk's queue / loses its own / gains every queue
        for (String d : DESKS)
            for (Queue q : Queue.values()) {
                Map<String, Set<Queue>> m = new LinkedHashMap<>(GOLDEN_QUEUES);
                Set<Queue> widened = EnumSet.noneOf(Queue.class);
                widened.addAll(GOLDEN_QUEUES.get(d));
                if (!widened.add(q)) continue;   // already its own
                m.put(d, widened);
                assertThat(violations(m, productionRouteSets())).as(d + " + " + q).isNotEmpty();
                caught++;
            }
        for (String d : DESKS) {
            Map<String, Set<Queue>> m = new LinkedHashMap<>(GOLDEN_QUEUES);
            m.put(d, Set.of());
            assertThat(violations(m, productionRouteSets())).as(d + " loses its queue").isNotEmpty();
            m.put(d, EnumSet.allOf(Queue.class));
            assertThat(violations(m, productionRouteSets())).as(d + " gets every queue").isNotEmpty();
            caught += 2;
        }
        // route-set mutants: any desk added to (or removed from) any role set
        for (String set : GOLDEN_ROUTE_DESKS.keySet())
            for (String d : DESKS) {
                Map<String, Set<String>> m = productionRouteSets();
                Set<String> changed = new java.util.HashSet<>(m.get(set));
                if (GOLDEN_ROUTE_DESKS.get(set).contains(d)) changed.remove(d); else changed.add(d);
                m.put(set, changed);
                assertThat(violations(WorkflowService.DESK_QUEUES, m)).as(set + " mutated for " + d).isNotEmpty();
                caught++;
            }
        assertThat(caught).isGreaterThanOrEqualTo(150);
    }

    // ---- pricing an unpriced line: whole XAF recalculation -------------------------------------------------------------------------------
    private static Invoice invoice(Status status, long tax, long discount, Line... lines) {
        return Invoice.create("i1", "fac", "INV-2030-001", "p1", "P", Instant.parse("2030-01-01T00:00:00Z"), LocalDate.parse("2030-01-31"), status, List.of(lines), tax, discount, null, "a");
    }

    private static final Line CONSULT = new Line("Consult", 2, 5000, Category.CONSULTATION);
    private static final Line UNPRICED = new Line("Ultrasound", 3, 0, Category.PROCEDURE, true, null, "event:1");

    @Test
    void pricingALineRecalculatesSubtotalTotalAndBalanceInWholeXaf() {
        Invoice inv = invoice(Status.UNPAID, 500, 200, CONSULT, UNPRICED);
        assertThat(inv.totalAmount()).isEqualTo(10_300);
        Invoice after = inv.withLinePriced(1, 7_500);
        assertThat(after.lines().get(1).unitPrice()).isEqualTo(7_500);
        assertThat(after.lines().get(1).unpriced()).isFalse();
        assertThat(after.lines().get(1).total()).isEqualTo(22_500);
        assertThat(after.subtotal()).isEqualTo(10_000 + 22_500);
        assertThat(after.totalAmount()).isEqualTo(10_000 + 22_500 + 500 - 200);
        assertThat(after.balanceDue()).isEqualTo(after.totalAmount());
        assertThat(after.lines().get(0)).isEqualTo(CONSULT);   // other lines untouched
        assertThat(after.status()).isEqualTo(Status.UNPAID);
    }

    @Test
    void aPartlyPaidInvoiceKeepsWhatWasPaidAndOwesTheDifference() {
        Invoice partial = invoice(Status.UNPAID, 0, 0, CONSULT, UNPRICED).withPayment(4_000);
        assertThat(partial.status()).isEqualTo(Status.PARTIAL);
        Invoice after = partial.withLinePriced(1, 1_000);
        assertThat(after.totalAmount()).isEqualTo(13_000);
        assertThat(after.balanceDue()).isEqualTo(13_000 - 4_000);
        assertThat(after.status()).isEqualTo(Status.PARTIAL);
    }

    @Test
    void paidVoidAlreadyPricedUnknownAndNonPositivePricesAreRefused() {
        Invoice paid = invoice(Status.UNPAID, 0, 0, new Line("Ultrasound", 1, 0, Category.PROCEDURE, true, null, "k")).withLinePriced(0, 1_000).withPayment(1_000);
        assertThat(paid.status()).isEqualTo(Status.PAID);
        Invoice paidWithUnpriced = new Invoice("i2", "f", "N", "p", "P", Instant.now(), LocalDate.now(), Status.PAID, List.of(UNPRICED), 0, 0, 0, 0, 0, null, "a", 1);
        assertThatThrownBy(() -> paidWithUnpriced.withLinePriced(0, 500)).isInstanceOf(Billing.BillingValidationException.class).hasMessageContaining("paid");
        Invoice voided = new Invoice("i3", "f", "N", "p", "P", Instant.now(), LocalDate.now(), Status.VOID, List.of(UNPRICED), 0, 0, 0, 0, 0, null, "a", 1);
        assertThatThrownBy(() -> voided.withLinePriced(0, 500)).isInstanceOf(Billing.BillingValidationException.class).hasMessageContaining("void");
        Invoice open = invoice(Status.UNPAID, 0, 0, CONSULT, UNPRICED);
        assertThatThrownBy(() -> open.withLinePriced(0, 500)).hasMessageContaining("already priced");   // a normal priced line
        assertThatThrownBy(() -> open.withLinePriced(2, 500)).hasMessageContaining("not found");
        assertThatThrownBy(() -> open.withLinePriced(-1, 500)).hasMessageContaining("not found");
        assertThatThrownBy(() -> open.withLinePriced(1, 0)).hasMessageContaining("positive");
        assertThatThrownBy(() -> open.withLinePriced(1, -5)).hasMessageContaining("positive");
        assertThatThrownBy(() -> open.withLinePriced(1, Long.MAX_VALUE)).hasMessageContaining("too large");
        assertThat(open.lines().get(1).unpriced()).as("a refused pricing never changes the invoice").isTrue();
    }
}
