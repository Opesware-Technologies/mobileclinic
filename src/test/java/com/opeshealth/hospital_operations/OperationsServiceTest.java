package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import com.opeshealth.hospital_operations.api.BookingsController;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.api.ResourcesController;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.application.OperationsService.BookingInput;
import com.opeshealth.hospital_operations.application.OperationsService.ResourceInput;
import com.opeshealth.hospital_operations.domain.Operations.*;
import com.opeshealth.hospital_operations.infrastructure.JdbcOperationsRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.hospital_operations.infrastructure.PatientAccessPatientDirectory;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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
import java.time.LocalDate;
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

/** Programme enrolments and advisories on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, idempotency, confidentiality) and the HTTP layer. */
class OperationsServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static OperationsService svc;
        private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OperationsServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ho_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_h' || g, 'H' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_h9','api.hospital_operations',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ho_login", "postgres"), "ho_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        svc = new OperationsService(tx, new JdbcOperationsRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOperationsEvents(app), idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new ResourcesController(svc, flags), new BookingsController(svc, flags)).setControllerAdvice(new OperationsProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "f1"); }
    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static Instant t(int hour) { return Instant.parse("2030-06-01T00:00:00Z").plusSeconds(hour * 3600L); }

    private static Resource room(String tenant, String name) { return svc.createResource(admin(tenant), new ResourceInput("f1", name, Category.ROOM, "OR 1", null, "Block A"), "r-" + name + "-" + System.nanoTime()); }

    private static BookingInput slot(String resourceId, int from, int to) { return new BookingInput(resourceId, "Surgery", null, t(from), t(to)); }

    private static OperationsException fail(Runnable r) {
        try { r.run(); } catch (OperationsException e) { return e; }
        throw new AssertionError("expected OperationsException");
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static com.opeshealth.patient_access.domain.Patient patient(String tenant) {
        return patients.register(admin(tenant), "f1", new com.opeshealth.patient_access.domain.Patient(null, null, null, null, "Booked Patient", 41, com.opeshealth.patient_access.domain.Patient.Gender.MALE, "+237600000140", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    @Test
    void resourcesAreUniquePerFacilityIdempotentAndAvailabilityIsEditable() {
        var a = admin("ten_h1");
        var r = svc.createResource(a, new ResourceInput("f1", "Theatre 1", Category.ROOM, null, null, null), "k1");
        assertThat(r.status()).isEqualTo(ResourceStatus.AVAILABLE);
        assertThat(svc.createResource(a, new ResourceInput("f1", "Theatre 1", Category.ROOM, null, null, null), "k1").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.createResource(a, new ResourceInput("f1", "THEATRE 1", Category.EQUIPMENT, null, null, null), "k2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createResource(a, new ResourceInput("f1", " ", Category.ROOM, null, null, null), "k3")).kind()).isEqualTo(Kind.INVALID);
        var upd = svc.updateResource(a, r.id(), "Main theatre", "Block B", ResourceStatus.MAINTENANCE);
        assertThat(upd.status()).isEqualTo(ResourceStatus.MAINTENANCE);
        assertThat(upd.name()).isEqualTo("Theatre 1");
        assertThat(svc.resources(a, Category.ROOM, ResourceStatus.MAINTENANCE, null, 10).items()).hasSize(1);
        assertThat(svc.resources(a, Category.VEHICLE, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.createResource(ctx("ten_h1", "clinician", "f1"), new ResourceInput("f1", "X", Category.ROOM, null, null, null), "k4")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void aSlotCannotBeDoubleBookedAdjacentSlotsAreFineAndCancellationFreesTheSlot() {
        var a = admin("ten_h2");
        var r = room("ten_h2", "OR");
        var b1 = svc.book(a, slot(r.id(), 8, 10), "b1");
        assertThat(b1.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(b1.bookedByActor()).isEqualTo("u-admin");
        assertThat(fail(() -> svc.book(a, slot(r.id(), 9, 11), "b2")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.book(a, slot(r.id(), 8, 10), "b3")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.book(a, slot(r.id(), 7, 12), "b4")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.book(a, slot(r.id(), 8, 9), "b5")).kind()).isEqualTo(Kind.CONFLICT);
        svc.book(a, slot(r.id(), 10, 12), "b6");
        svc.book(a, slot(r.id(), 6, 8), "b7");
        assertThat(svc.book(a, slot(r.id(), 8, 10), "b1").id()).isEqualTo(b1.id());
        var other = room("ten_h2", "OR 2");
        svc.book(a, slot(other.id(), 8, 10), "b8");
        var cancelled = svc.cancel(a, b1.id(), "surgery postponed");
        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.cancelReason()).isEqualTo("surgery postponed");
        svc.book(a, slot(r.id(), 8, 10), "b9");
        assertThat(fail(() -> svc.cancel(a, b1.id(), "again")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.cancel(a, b1.id(), " ")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.bookings(a, r.id(), null, BookingStatus.CONFIRMED, null, null, null, 10).items()).hasSize(3).extracting(Booking::startTime).isSorted();
        assertThat(svc.bookings(a, r.id(), null, null, t(9), t(11), null, 10).items()).hasSize(3);
    }

    @Test
    void bookingValidationAndResourceState() {
        var a = admin("ten_h3");
        var r = room("ten_h3", "Van");
        assertThat(fail(() -> svc.book(a, slot(r.id(), 10, 10), "v1")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.book(a, slot(r.id(), 12, 10), "v2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.book(a, new BookingInput(r.id(), " ", null, t(1), t(2)), "v3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.book(a, new BookingInput(r.id(), "x", null, null, t(2)), "v4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.book(a, slot("ghost", 1, 2), "v5")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.book(a, new BookingInput(r.id(), "x", "ghost-patient", t(1), t(2)), "v6")).kind()).isEqualTo(Kind.NOT_FOUND);
        var p = patient("ten_h3");
        assertThat(svc.book(a, new BookingInput(r.id(), "Consultation", p.id(), t(1), t(2)), "v7").patientId()).isEqualTo(p.id());
        svc.updateResource(a, r.id(), null, null, ResourceStatus.OUT_OF_SERVICE);
        assertThat(fail(() -> svc.book(a, slot(r.id(), 20, 21), "v8")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.getBooking(a, svc.bookings(a, r.id(), null, null, null, null, null, 10).items().get(0).id()).status()).isEqualTo(BookingStatus.CONFIRMED);
        var past = room("ten_h3", "Old");
        var ended = svc.book(a, new BookingInput(past.id(), "history", null, Instant.parse("2020-01-01T08:00:00Z"), Instant.parse("2020-01-01T09:00:00Z")), "v9");
        assertThat(fail(() -> svc.cancel(a, ended.id(), "too late")).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update hospital_operations.booking set end_time = start_time"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from hospital_operations.booking"))).isInstanceOf(Exception.class);
    }

    @Test
    void concurrentRequestsForTheSameSlotCannotBothSucceed() throws Exception {
        var a = admin("ten_h4");
        var r = room("ten_h4", "Scanner");
        var pool = Executors.newFixedThreadPool(4);
        List<Callable<Boolean>> jobs = new ArrayList<>();
        for (int n = 0; n < 4; n++) {
            final int id = n;
            jobs.add(() -> {
                try {
                    svc.book(a, slot(r.id(), 8, 10), "c" + id);
                    return true;
                } catch (OperationsException e) {
                    return false;
                }
            });
        }
        var results = pool.invokeAll(jobs);
        pool.shutdown();
        int ok = 0;
        for (var f : results) if (f.get()) ok++;
        assertThat(ok).isEqualTo(1);
        assertThat(count(a, "select count(*) from hospital_operations.booking where status = 'confirmed'")).isEqualTo(1);
    }

    @Test
    void rolesTenantIsolationAndFacilityScope() {
        var a = admin("ten_h5");
        var r = room("ten_h5", "Iso");
        var b = svc.book(a, slot(r.id(), 8, 10), "k");
        var clin = ctx("ten_h5", "clinician", "f1");
        assertThat(svc.book(clin, slot(r.id(), 10, 11), "k2").bookedByActor()).isEqualTo("u-clinician");
        assertThat(svc.cancel(clin, b.id(), "moved").status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(fail(() -> svc.book(ctx("ten_h5", "nurse", "f1"), slot(r.id(), 12, 13), "k3")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.updateResource(clin, r.id(), "x", null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.getResource(ctx("ten_h5", "saas_admin", "f1"), r.id()).id()).isEqualTo(r.id());
        var other = admin("ten_h6");
        assertThat(svc.resources(other, null, null, null, 10).items()).isEmpty();
        assertThat(svc.bookings(other, null, null, null, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.book(other, slot(r.id(), 14, 15), "k4")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.cancel(other, b.id(), "x")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into hospital_operations.resource (tenant_id, id, name, category, status, created_by_actor, created_at) values ('ten_h5','x','n','room','available','a',now())"))).isInstanceOf(Exception.class);
        var f2 = ctx("ten_h5", "admin", "f2");
        assertThat(svc.resources(f2, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.getResource(f2, r.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.book(f2, slot(r.id(), 16, 17), "k5")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void httpLayerBindsInstantsConflictsAndFlags() throws Exception {
        as("ten_h9", "admin");
        JsonNode r = body(send("/api/v1/hospital-operations/resources", "{\"name\":\"Http Room\",\"category\":\"room\"}", "h1").andExpect(status().isCreated()));
        send("/api/v1/hospital-operations/resources", "{\"name\":\"X\",\"category\":\"submarine\"}", "h2").andExpect(status().isBadRequest());
        send("/api/v1/hospital-operations/resources", "{\"name\":\"Http Room\",\"category\":\"room\"}", null).andExpect(status().isBadRequest());
        String id = r.get("id").asString();
        String bk = "{\"resourceId\":\"" + id + "\",\"purpose\":\"Op\",\"startTime\":\"2030-06-01T08:00:00Z\",\"endTime\":\"2030-06-01T10:00:00+00:00\"}";
        JsonNode b = body(send("/api/v1/hospital-operations/bookings", bk, "h3").andExpect(status().isCreated()));
        assertThat(b.get("status").asString()).isEqualTo("confirmed");
        send("/api/v1/hospital-operations/bookings", bk.replace("08:00", "09:00").replace("10:00:00+00:00", "11:00:00Z"), "h4").andExpect(status().isConflict());
        send("/api/v1/hospital-operations/bookings", bk.replace("2030-06-01T08:00:00Z", "yesterday"), "h5").andExpect(status().isBadRequest());
        send("/api/v1/hospital-operations/bookings", bk.replace("2030-06-01T10:00:00+00:00", "2030-06-01T07:00:00Z"), "h6").andExpect(status().isBadRequest());
        assertThat(body(mvc.perform(get("/api/v1/hospital-operations/bookings").param("resourceId", id).param("from", "2030-06-01T09:00:00Z").param("to", "2030-06-01T09:30:00Z")).andExpect(status().isOk())).get("items")).hasSize(1);
        mvc.perform(get("/api/v1/hospital-operations/bookings").param("from", "soon")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/hospital-operations/resources/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"maintenance\"}")).andExpect(status().isOk());
        send("/api/v1/hospital-operations/bookings", bk.replace("08:00", "12:00").replace("10:00:00+00:00", "13:00:00Z"), "h7").andExpect(status().isBadRequest());
        assertThat(body(send("/api/v1/hospital-operations/bookings/" + b.get("id").asString() + "/cancel", "{\"reason\":\"cleaning\"}", null).andExpect(status().isOk())).get("status").asString()).isEqualTo("cancelled");
        as("ten_h9", "nurse");
        mvc.perform(get("/api/v1/hospital-operations/resources")).andExpect(status().isForbidden());
        as("ten_h1", "admin");
        mvc.perform(get("/api/v1/hospital-operations/resources")).andExpect(status().isNotFound());
    }
}
