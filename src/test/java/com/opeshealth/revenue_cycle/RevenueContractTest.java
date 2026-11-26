package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.revenue_cycle.api.CashierShiftsController;
import com.opeshealth.revenue_cycle.api.InvoicesController;
import com.opeshealth.revenue_cycle.api.LettersOfGuaranteeController;
import com.opeshealth.revenue_cycle.api.PayerConventionsController;
import com.opeshealth.revenue_cycle.api.JournalEntriesController;
import com.opeshealth.revenue_cycle.api.PaymentsController;
import com.opeshealth.revenue_cycle.api.TariffPricesController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI is the source of truth: every revenue route is declared with the same method, and vice versa; every operation has an API product. */
class RevenueContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {com.opeshealth.revenue_cycle.api.CreditNotesController.class, com.opeshealth.revenue_cycle.api.ClaimsController.class, InvoicesController.class, PaymentsController.class, com.opeshealth.revenue_cycle.api.MoneyControlsController.class, com.opeshealth.revenue_cycle.api.PaymentCollectionsController.class, PayerConventionsController.class, LettersOfGuaranteeController.class, CashierShiftsController.class, TariffPricesController.class, com.opeshealth.revenue_cycle.api.TariffChangesController.class, com.opeshealth.revenue_cycle.api.PricingController.class, JournalEntriesController.class, com.opeshealth.revenue_cycle.api.CatalogueItemsController.class, com.opeshealth.revenue_cycle.api.PaymentGatewaysController.class, com.opeshealth.revenue_cycle.api.MigrationController.class, com.opeshealth.revenue_cycle.api.CashMigrationController.class, com.opeshealth.revenue_cycle.api.TariffLedgerMigrationController.class, com.opeshealth.revenue_cycle.api.GeneralLedgerController.class, com.opeshealth.revenue_cycle.api.FinanceReportsController.class, com.opeshealth.revenue_cycle.api.BillingPortalController.class, com.opeshealth.revenue_cycle.api.MasterCatalogueController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + join(base, m.getAnnotation(PutMapping.class).value()));
                if (m.getAnnotation(org.springframework.web.bind.annotation.DeleteMapping.class) != null) routes.add("DELETE " + join(base, m.getAnnotation(org.springframework.web.bind.annotation.DeleteMapping.class).value()));
            }
        }
        return routes;
    }

    private static String join(String base, String[] p) { return p.length == 0 ? base : base + p[0]; }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/revenue-cycle")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(107);   // + the 9 master-catalogue operations (search, match, proposals, from-master, link put/delete, proposal, auto-link, reconcile-import); + patient portal invoices/invoice detail/payments/mobile money start+status (5); + the 3 provider-adapter payment-collection operations; + the patient-scoped invoice list (listPatientInvoices); typed pack: + credit notes (5) + claims register (8); + the 7 general-ledger operations (module 55); 52 on main + the 8 W4 money-rule operations (D1110-D1117); + the 5 tariff maker-checker operations (D1080: retire, list/get/approve/reject changes); + the 6 pricing-configuration operations (D801-D809: readiness, export, import, starter template, settings get/put); + price-an-unpriced-invoice-line (D764, intentional contract extension); incl. the 7 payment-gateway operations (D401-D405, Pass 10A, intentional contract extension) and the legacy-export importers (billing, cash, tariff+journal) + the 5 clinic-catalogue operations (D372, intentional contract extension)
        for (String create : new String[] {"/api/v1/revenue-cycle/invoices", "/api/v1/revenue-cycle/invoices/{id}/payments", "/api/v1/revenue-cycle/payer-conventions", "/api/v1/revenue-cycle/letters-of-guarantee", "/api/v1/revenue-cycle/cashier-shifts", "/api/v1/revenue-cycle/tariff-prices", "/api/v1/revenue-cycle/journal-entries"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
        // cursor pagination on the patient-scoped invoice list
        String byPatient = spec.at("/paths/" + "/api/v1/revenue-cycle/invoices/by-patient/{patientId}".replace("/", "~1") + "/get").toString();
        assertThat(byPatient).contains("#/components/parameters/Cursor").contains("#/components/parameters/Limit").contains("InvoicePage");
    }
}
