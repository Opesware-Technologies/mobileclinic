package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.revenue_cycle.api.InvoicesController;
import com.opeshealth.revenue_cycle.api.PaymentsController;
import com.opeshealth.revenue_cycle.api.RevenueProblemAdvice;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import com.opeshealth.revenue_cycle.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP-level test of the diagnostics API: JSON binding, headers, flag gate, RFC 9457 errors, on real PostgreSQL as the app role. */
class RevenueApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static PatientService patients;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/revenue-cycle";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RevenueApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ra_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ra','RA'),('ten_off','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ra','api.revenue_cycle',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ra_login", "postgres"), "ra_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var svc = new BillingService(tx, new JdbcRevenueRepository(app), new PatientAccessPatientDirectory(patients), new OutboxRevenueEvents(app), new JdbcIdempotencyKeys(app), clock, 81, 101);
        mvc = MockMvcBuilders.standaloneSetup(new InvoicesController(svc, flags), new PaymentsController(svc, flags),
                new com.opeshealth.revenue_cycle.api.CashierShiftsController(new com.opeshealth.revenue_cycle.application.CashService(tx, new com.opeshealth.revenue_cycle.infrastructure.JdbcCashRepository(app), new PatientAccessPatientDirectory(patients), new OutboxRevenueEvents(app), new JdbcIdempotencyKeys(app), clock), flags)).setControllerAdvice(new RevenueProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static String patientId() {
        as("ten_ra", "admin", "*");
        Patient p = patients.register(TenantContextHolder.require(), "fac_ra", new Patient(null, null, null, null, "Http Payer", 40, Patient.Gender.MALE, "+237600000091", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        return p.id();
    }

    private static String invoice(String pid) {
        return "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Consult\",\"quantity\":2,\"unitPrice\":5000,\"category\":\"consultation\"}],\"tax\":0,\"discount\":1000}";
    }

    @Test
    void invoiceAndPaymentLifecycleOverHttp() throws Exception {
        String pid = patientId();
        as("ten_ra", "admin", "*");
        send(B + "/invoices", invoice(pid), null).andExpect(status().isBadRequest());                                  // Idempotency-Key required
        JsonNode inv = body(send(B + "/invoices", invoice(pid), "i1").andExpect(status().isCreated()));
        assertThat(inv.get("totalAmount").asLong()).isEqualTo(9000);
        assertThat(inv.get("status").asString()).isEqualTo("unpaid");
        String id = inv.get("id").asString();
        JsonNode pay = body(send(B + "/invoices/" + id + "/payments", "{\"amount\":4000,\"method\":\"cash\"}", "p1").andExpect(status().isCreated()));
        assertThat(pay.get("paymentNumber").asString()).startsWith("PAY-");
        assertThat(body(mvc.perform(get(B + "/invoices/" + id)).andExpect(status().isOk())).get("balanceDue").asLong()).isEqualTo(5000);
        send(B + "/invoices/" + id + "/payments", "{\"amount\":9000,\"method\":\"cash\"}", "p2").andExpect(status().isBadRequest());   // overpayment
        send(B + "/invoices/" + id + "/payments", "{\"amount\":5000,\"method\":\"mobile_money\",\"provider\":\"MTN\",\"reference\":\"T1\"}", "p3").andExpect(status().isCreated());
        assertThat(body(mvc.perform(get(B + "/invoices/" + id)).andExpect(status().isOk())).get("status").asString()).isEqualTo("paid");
        assertThat(body(mvc.perform(get(B + "/payments").param("invoiceId", id)).andExpect(status().isOk())).get("items")).hasSize(2);
        assertThat(body(mvc.perform(get(B + "/invoices/" + id + "/payments").param("limit", "1")).andExpect(status().isOk())).get("nextCursor").isNull()).isFalse();
        mvc.perform(get(B + "/payments/nope")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/invoices").param("status", "bogus")).andExpect(status().isBadRequest());
    }

    @Test
    void badInputsAreProblemsAndFlagOffIs404AndWrongRoleIs403() throws Exception {
        String pid = patientId();
        as("ten_ra", "admin", "*");
        send(B + "/invoices", invoice(pid).replace("2030-01-31", "soon"), "b1").andExpect(status().isBadRequest());
        send(B + "/invoices", invoice(pid).replace("consultation", "magic"), "b2").andExpect(status().isBadRequest());
        send(B + "/invoices", invoice(pid).replace("\"quantity\":2", "\"quantity\":0"), "b3").andExpect(status().isBadRequest());
        as("ten_off", "admin", "*");
        mvc.perform(get(B + "/invoices")).andExpect(status().isNotFound());
        as("ten_ra", "clinician", "*");
        send(B + "/invoices", invoice(pid), "b4").andExpect(status().isForbidden());
        // role before body: a forbidden role sending malformed JSON gets 403, not 400
        send(B + "/cashier-shifts", "{not json", "b5").andExpect(status().isForbidden());
        send(B + "/cashier-shifts/any/close", "{not json", null).andExpect(status().isForbidden());
        as("ten_ra", "admin", "*");
        send(B + "/cashier-shifts", "{not json", "b6").andExpect(status().isBadRequest());
    }
}
