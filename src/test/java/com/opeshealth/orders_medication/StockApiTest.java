package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.orders_medication.api.StockController;
import com.opeshealth.orders_medication.api.StockProblemAdvice;
import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxDispenseFeed;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP-level test of the pharmacy stock API plus the spec-vs-controller contract check. */
class StockApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/orders-medication";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(StockApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sa_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_sa','SA'),('ten_off','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_sa','api.orders_medication',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sa_login", "postgres"), "sa_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var service = new StockService(tx, new JdbcStockRepository(app), new OutboxStockEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new StockController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new StockProblemAdvice()).build();
        assertThat(DispenseConsumer.class).isNotNull();
        assertThat(new OutboxDispenseFeed(new JdbcOutboxReader(tx, app), JSON)).isNotNull();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static String receive(String name, String batch, String expiry, int qty, int min) {
        return "{\"facilityId\":\"fac_api\",\"name\":\"" + name + "\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":" + qty + ",\"minThreshold\":" + min
                + ",\"batchNumber\":\"" + batch + "\",\"expiryDate\":\"" + expiry + "\"}";
    }

    @Test
    void stockFlowOverHttp() throws Exception {
        as("ten_off", "admin");
        send(B + "/stock-lots", receive("X", "B", "2030-01-01", 1, 1), "k").andExpect(status().isNotFound()).andExpect(jsonPath("$.title").value("NOT_FOUND"));
        as("ten_sa", "admin");
        send(B + "/stock-lots", receive("Coartem", "C-1", "2030-01-01", 40, 10), null).andExpect(status().isBadRequest());
        JsonNode lot = body(send(B + "/stock-lots", receive("Coartem", "C-1", "2030-01-01", 40, 10), "k1").andExpect(status().isCreated()).andExpect(jsonPath("$.stockQuantity").value(40)).andExpect(jsonPath("$.lowStock").value(false)));
        String id = lot.get("id").asString();
        assertThat(body(send(B + "/stock-lots", receive("Coartem", "C-1", "2030-01-01", 40, 10), "k1")).get("id").asString()).isEqualTo(id);             // idempotent retry
        send(B + "/stock-lots", receive("Coartem", "C-1", "2030-01-01", 5, 10), "k2").andExpect(status().isCreated()).andExpect(jsonPath("$.stockQuantity").value(45));
        send(B + "/stock-lots", receive("Coartem", "C-1", "2031-01-01", 5, 10), "k3").andExpect(status().isBadRequest());                                  // changed expiry
        send(B + "/stock-lots", receive("Coartem", "C-1", "2030-01-01", 5, 10).replace("antimalarial", "sweets"), "k4").andExpect(status().isBadRequest());
        send(B + "/stock-lots", receive("Old", "O-1", "2026-12-01", 3, 10), "k5").andExpect(status().isCreated()).andExpect(jsonPath("$.lowStock").value(true));
        mvc.perform(get(B + "/stock-lots").param("sort", "fefo")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Old"));
        mvc.perform(get(B + "/stock-lots").param("sort", "name")).andExpect(jsonPath("$.items[0].name").value("Coartem"));
        mvc.perform(get(B + "/stock-lots").param("sort", "bogus")).andExpect(status().isBadRequest());
        mvc.perform(get(B + "/stock-lots").param("category", "sweets")).andExpect(status().isBadRequest());
        mvc.perform(get(B + "/stock-lots").param("lowOnly", "true")).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(B + "/stock-lots/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.stockQuantity").value(45));
        mvc.perform(get(B + "/stock-lots/nope")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/stock-lots/" + id + "/movements")).andExpect(jsonPath("$.items[0].kind").value("receipt")).andExpect(jsonPath("$.items[0].balanceAfter").value(45));
        mvc.perform(get(B + "/stock-summaries/current")).andExpect(jsonPath("$.lots").value(2)).andExpect(jsonPath("$.totalUnits").value(48)).andExpect(jsonPath("$.lowStockLots").value(1));
        mvc.perform(get(B + "/stock-summaries/other")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/stock-shortfalls").param("status", "open")).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(B + "/stock-shortfalls").param("status", "bogus")).andExpect(status().isBadRequest());
        send(B + "/stock-shortfalls/none/resolve", "{\"resolution\":\"x\"}", null).andExpect(status().isUnprocessableContent());   // W2: a note-only resolution is refused
        as("ten_sa", "patient");
        mvc.perform(get(B + "/stock-lots")).andExpect(status().isForbidden());
        as("ten_sa", "saas_admin");
        mvc.perform(get(B + "/stock-lots")).andExpect(status().isOk());
        send(B + "/stock-lots", receive("Nope", "N", "2030-01-01", 1, 1), "k9").andExpect(status().isForbidden());
    }

    @Test
    void specAndControllerAgreeAndEveryOperationHasAProduct() throws Exception {
        JsonNode spec = JSON.readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> implemented = new TreeSet<>();
        String base = StockController.class.getAnnotation(RequestMapping.class).value()[0];
        for (Method m : StockController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) implemented.add("GET " + base + m.getAnnotation(GetMapping.class).value()[0]);
            if (m.getAnnotation(PostMapping.class) != null) implemented.add("POST " + base + m.getAnnotation(PostMapping.class).value()[0]);
        }
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith(base + "/stock-")) continue;   // the stock resources; the generic medication-orders/prescriptions/dispensations are not typed yet
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(spec.at("/paths/" + (base + "/stock-lots").replace("/", "~1") + "/post").toString()).contains("IdempotencyKeyRequired");
    }
}
