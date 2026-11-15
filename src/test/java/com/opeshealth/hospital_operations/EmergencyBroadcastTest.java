package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.api.EmergencyBroadcastsController;
import com.opeshealth.hospital_operations.api.EmergencyMigrationController;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.application.EmergencyMigrationService;
import com.opeshealth.hospital_operations.application.EmergencyMigrationService.*;
import com.opeshealth.hospital_operations.application.EmergencyService;
import com.opeshealth.hospital_operations.application.EmergencyService.TriggerInput;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.Emergency;
import com.opeshealth.hospital_operations.domain.Emergency.Code;
import com.opeshealth.hospital_operations.domain.Emergency.Status;
import com.opeshealth.hospital_operations.infrastructure.JdbcEmergencyRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.hospital_operations.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Emergency broadcasts (D483-D487) on real PostgreSQL as the NOBYPASSRLS app role. (1) domain parity: the default checklists and code list equal the TypeScript
 * read from emergencyBroadcastService.ts / types/index.ts; (2) service: lifecycle, idempotency, delivery stays queued, roles, facility scope, RLS, audit, append-only;
 * (3) contract: HTTP, flag-off 404, importer. Synthetic data.
 */
class EmergencyBroadcastTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static EmergencyService service;
    private static EmergencyMigrationService migration;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new ArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmergencyBroadcastTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE em_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_em' || g, 'E' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_em9','api.hospital_operations',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("em_login", "postgres"), "em_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = new PatientAccessPatientDirectory(patients);
        var repo = new JdbcEmergencyRepository(app);
        var events = new OutboxOperationsEvents(app);
        AuditRecorder rec = (ctx, facilityId, action, entityId, details) -> AUDITED.add(action + "|" + entityId + "|" + details);
        service = new EmergencyService(tx, repo, dir, events, new JdbcIdempotencyKeys(app), CLOCK).withAudit(rec);
        migration = new EmergencyMigrationService(tx, repo, dir, events, new JdbcMigrationRuns(app), CLOCK);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new EmergencyBroadcastsController(service, flags), new EmergencyMigrationController(migration, flags)).setControllerAdvice(new OperationsProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient newPatient(String tenant, String facility) {
        return patients.register(ctx(tenant, "admin", "*"), facility, new Patient(null, null, null, null, "Emergency Patient", 33, Patient.Gender.FEMALE, "+237600000096", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static TriggerInput trig(String facility, Code code) { return new TriggerInput(facility, code, "CODE BLUE: Cardiac Arrest", "Ward 3", "w3", null, null, "Dr Test", "Dr. Attending", "note"); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    // ---- 1. domain parity with the TypeScript ---------------------------------------------------------------------------------
    @Test
    void codesStatusesAndDefaultChecklistsAreTheTypeScriptVerbatim() throws Exception {
        String svc = Files.readString(Path.of("src/services/emergencyBroadcastService.ts"));
        String types = Files.readString(Path.of("src/types/index.ts"));
        Matcher codeDecl = Pattern.compile("export type EmergencyCode = ([^;]+);").matcher(types);
        assertThat(codeDecl.find()).isTrue();
        List<String> tsCodes = Pattern.compile("'([a-z_]+)'").matcher(codeDecl.group(1)).results().map(m -> m.group(1)).toList();
        assertThat(Code.values()).extracting(Code::db).containsExactlyElementsOf(tsCodes);
        Matcher statusDecl = Pattern.compile("status: ('active' \\| 'resolved' \\| 'acknowledged');").matcher(types);
        assertThat(statusDecl.find()).isTrue();
        assertThat(Status.values()).extracting(Status::db).containsExactlyInAnyOrder("active", "resolved", "acknowledged");
        int from = svc.indexOf("defaultChecklists");
        String block = svc.substring(from, svc.indexOf("const broadcast: EmergencyBroadcast", from));
        for (Code code : Code.values()) {
            Matcher m = Pattern.compile(code.db() + ": \\[(.*?)\\],", Pattern.DOTALL).matcher(block);
            assertThat(m.find()).as(code.db()).isTrue();
            List<String> labels = Pattern.compile("'([^']*)'").matcher(m.group(1)).results().map(x -> x.group(1)).toList();
            assertThat(Emergency.DEFAULT_CHECKLISTS.get(code)).as(code.db()).containsExactlyElementsOf(labels);
        }
        assertThat(Emergency.DEFAULT_CHECKLISTS).hasSize(tsCodes.size());
        assertThat(svc).contains("id: `chk-${index}`");
    }

    @Test
    void domainTransitionsMatchTheTypeScriptRules() {
        var t0 = java.time.Instant.parse("2026-01-01T00:00:00Z");
        var b = Emergency.Broadcast.trigger("id1", "f1", Code.CODE_RED, " Fire ", " Wing A ", null, null, null, " Nurse ", " Charge ", "u", null, t0);
        assertThat(b.status()).isEqualTo(Status.ACTIVE);
        assertThat(b.acknowledgedBy()).singleElement().satisfies(a -> { assertThat(a.name()).isEqualTo("Nurse"); assertThat(a.role()).isEqualTo("Charge"); });
        assertThat(b.checklist()).extracting(Emergency.ChecklistItem::id).containsExactly("chk-0", "chk-1", "chk-2", "chk-3", "chk-4");
        assertThat(b.acknowledged("Nurse", "x", t0.plusSeconds(1))).isSameAs(b);                                   // same name: no-op (TypeScript)
        var acked = b.acknowledged("Dr Z", "Doctor", t0.plusSeconds(2));
        assertThat(acked.status()).isEqualTo(Status.ACKNOWLEDGED);
        assertThat(acked.acknowledgedBy()).hasSize(2);
        var on = acked.toggled("chk-1", "Dr Z", t0.plusSeconds(3));
        assertThat(on.checklist().get(1)).satisfies(c -> { assertThat(c.checked()).isTrue(); assertThat(c.checkedBy()).isEqualTo("Dr Z"); assertThat(c.checkedAt()).isEqualTo(t0.plusSeconds(3)); });
        var off = on.toggled("chk-1", "Dr Z", t0.plusSeconds(4));
        assertThat(off.checklist().get(1)).satisfies(c -> { assertThat(c.checked()).isFalse(); assertThat(c.checkedBy()).isNull(); assertThat(c.checkedAt()).isNull(); });
        assertThatThrownBy(() -> b.toggled("nope", "x", t0)).isInstanceOf(Emergency.EmergencyValidationException.class);   // TypeScript silently ignored it
        var done = acked.resolved("Chief", t0.plusSeconds(9));
        assertThat(done.status()).isEqualTo(Status.RESOLVED);
        assertThat(done.resolvedBy()).isEqualTo("Chief");
        assertThat(done.delivery()).isEqualTo(Emergency.Delivery.QUEUED);
        assertThat(Emergency.Delivery.values()).containsExactly(Emergency.Delivery.QUEUED);                         // delivered does not exist
    }

    // ---- 2. service -----------------------------------------------------------------------------------------------------------
    @Test
    void lifecycleIsIdempotentQueuedAuditedAndEventsCarryNoPatientData() {
        var c = ctx("ten_em1", "clinician", "f1");
        var p = newPatient("ten_em1", "f1");
        var in = new TriggerInput("f1", Code.CODE_BLUE, "CODE BLUE: Cardiac Arrest", "Ward 3", "w3", p.id(), "Emergency Patient (C-1)", "Dr Test", "Dr. Attending", "note");
        AUDITED.clear();
        var b = service.trigger(c, in, "k1");
        assertThat(b.status()).isEqualTo(Status.ACTIVE);
        assertThat(b.delivery().db()).isEqualTo("queued");
        assertThat(count(c, "select count(*) from hospital_operations.emergency_broadcast where delivery_status = 'queued'")).isEqualTo(1);
        assertThat(service.trigger(c, in, "k1").id()).isEqualTo(b.id());
        assertThat(count(c, "select count(*) from hospital_operations.emergency_broadcast")).isEqualTo(1);
        assertThat(AUDITED).singleElement().satisfies(a -> { assertThat(a).startsWith("UPDATE_SYSTEM_CONFIG|" + b.id()); assertThat(a).doesNotContain("Emergency Patient").doesNotContain("Ward 3"); });
        assertThatThrownBy(() -> service.trigger(c, trig("f1", Code.TRAUMA), "k1")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        String payload = tx.execute(c, () -> app.queryForObject("select payload::text from platform.outbox_events where event_type = 'hospital_operations.emergency_broadcast.triggered'", String.class));
        assertThat(payload).doesNotContain("Emergency Patient").doesNotContain("Ward").contains(b.id());

        var acked = service.acknowledge(c, b.id(), "Nurse N", "Nurse");
        assertThat(acked.status()).isEqualTo(Status.ACKNOWLEDGED);
        assertThat(acked.acknowledgedBy()).hasSize(2);
        assertThat(service.acknowledge(c, b.id(), "Nurse N", "Nurse").acknowledgedBy()).hasSize(2);                    // same name: no duplicate
        assertThat(count(c, "select count(*) from hospital_operations.emergency_broadcast_ack")).isEqualTo(2);
        var t1 = service.toggleChecklist(c, b.id(), "chk-0", "Nurse N", "t1");
        assertThat(t1.checklist().get(0).checked()).isTrue();
        assertThat(service.toggleChecklist(c, b.id(), "chk-0", "Nurse N", "t1").checklist().get(0).checked()).isTrue();   // retried key does not flip back
        assertThat(service.toggleChecklist(c, b.id(), "chk-0", "Nurse N", "t2").checklist().get(0).checked()).isFalse();
        assertThatThrownBy(() -> service.toggleChecklist(c, b.id(), "chk-99", "Nurse N", "t3")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        var done = service.standDown(c, b.id(), "Chief");
        assertThat(done.status()).isEqualTo(Status.RESOLVED);
        assertThat(done.resolvedAt()).isNotNull();
        assertThat(done.delivery().db()).isEqualTo("queued");
        for (Runnable r : List.<Runnable>of(() -> service.standDown(c, b.id(), "Chief"), () -> service.acknowledge(c, b.id(), "Late", "x"), () -> service.toggleChecklist(c, b.id(), "chk-1", "x", "t9")))
            assertThatThrownBy(r::run).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(AUDITED).hasSize(1);                                                                                 // only the trigger is audited, as in the TypeScript
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type like 'hospital_operations.emergency_broadcast.%'")).isEqualTo(5);
    }

    @Test
    void validationRolesPatientAndFacilityScope() {
        var c = ctx("ten_em2", "clinician", "f1");
        assertThatThrownBy(() -> service.trigger(c, new TriggerInput("f1", Code.CODE_BLUE, "t", " ", null, null, null, "n", "r", null), "a")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> service.trigger(c, new TriggerInput("f1", null, "t", "l", null, null, null, "n", "r", null), "b")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> service.trigger(c, new TriggerInput("f1", Code.TRAUMA, "t", "l", null, "ghost", null, "n", "r", null), "c")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> service.trigger(c, new TriggerInput(null, Code.TRAUMA, "t", "l", null, null, null, "n", "r", null), "d")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        var other = newPatient("ten_em2", "f2");
        assertThatThrownBy(() -> service.trigger(ctx("ten_em2", "admin", "*"), new TriggerInput("f1", Code.TRAUMA, "t", "l", null, other.id(), null, "n", "r", null), "e")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> service.trigger(c, trig("f2", Code.TRAUMA), "f")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> service.trigger(ctx("ten_em2", "saas_admin", "*"), trig("f1", Code.TRAUMA), "g")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var b = service.trigger(c, trig("f1", Code.CODE_PINK), "ok");
        assertThat(service.get(ctx("ten_em2", "saas_admin", "*"), b.id()).codeType()).isEqualTo(Code.CODE_PINK);   // platform staff may read
        assertThatThrownBy(() -> service.acknowledge(ctx("ten_em2", "saas_admin", "*"), b.id(), "x", "y")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> service.acknowledge(c, b.id(), " ", "y")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.INVALID);
        var f2 = ctx("ten_em2", "clinician", "f2");
        assertThat(service.list(f2, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> service.get(f2, b.id())).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> service.standDown(f2, b.id(), "x")).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void tenantIsolationPagingAndDbGuards() {
        var c = ctx("ten_em3", "admin", "*");
        for (int i = 0; i < 3; i++) service.trigger(c, trig("f1", i == 0 ? Code.CODE_BLACK : Code.CODE_YELLOW), "p" + i);
        var first = service.list(c, null, null, null, 2);
        assertThat(first.items()).hasSize(2);
        assertThat(first.items().get(0).checklist()).isNotEmpty();
        assertThat(service.list(c, null, null, first.nextCursor(), 2).items()).hasSize(1);
        assertThat(service.list(c, null, Code.CODE_BLACK, null, 10).items()).hasSize(1);
        assertThat(service.list(c, Status.RESOLVED, null, null, 10).items()).isEmpty();
        var other = ctx("ten_em4", "admin", "*");
        assertThat(service.list(other, null, null, null, 10).items()).isEmpty();
        String id = service.list(c, null, null, null, 1).items().get(0).id();
        assertThatThrownBy(() -> service.get(other, id)).extracting(e -> ((OperationsException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into hospital_operations.emergency_broadcast (tenant_id, id, code_type, title, location, initiator_name, initiator_role, initiated_by_actor, initiated_at, status) values ('ten_em3','x','trauma','t','l','n','r','a',now(),'active')"))).isInstanceOf(Exception.class);
        assertThat(tx.execute(other, () -> app.update("update hospital_operations.emergency_broadcast_checklist set checked = true"))).isZero();   // RLS hides the rows: nothing updated
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from hospital_operations.emergency_broadcast"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update hospital_operations.emergency_broadcast_ack set role = 'x'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update hospital_operations.emergency_broadcast set delivery_status = 'delivered'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update hospital_operations.emergency_broadcast set status = 'resolved'"))).isInstanceOf(Exception.class);   // resolved without resolved_at
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update hospital_operations.emergency_broadcast set status = 'closed'"))).isInstanceOf(Exception.class);
    }

    // ---- 3. contract: HTTP + importer -------------------------------------------------------------------------------------------
    @Test
    void httpEnforcesFlagKeyRolesAndTheLifecycle() throws Exception {
        TenantContextHolder.set(ctx("ten_em9", "clinician", "*"));
        String ok = "{\"facilityId\":\"f1\",\"codeType\":\"code_blue\",\"title\":\"CODE BLUE\",\"location\":\"ER\",\"initiatorName\":\"Dr A\",\"initiatorRole\":\"Dr. Attending\"}";
        send("/api/v1/hospital-operations/emergency-broadcasts", ok, null).andExpect(status().isBadRequest());
        send("/api/v1/hospital-operations/emergency-broadcasts", ok.replace("code_blue", "code_purple"), "h0").andExpect(status().isBadRequest());
        send("/api/v1/hospital-operations/emergency-broadcasts", ok.replace("\"codeType\":\"code_blue\",", ""), "h00").andExpect(status().isBadRequest());
        JsonNode v = body(send("/api/v1/hospital-operations/emergency-broadcasts", ok, "h1").andExpect(status().isCreated()));
        String id = v.get("id").asString();
        assertThat(v.get("delivery").asString()).isEqualTo("queued");
        assertThat(v.get("status").asString()).isEqualTo("active");
        assertThat(v.get("acknowledgedBy").get(0).get("name").asString()).isEqualTo("Dr A");
        assertThat(v.get("checklist")).hasSize(5);
        String base = "/api/v1/hospital-operations/emergency-broadcasts/" + id;
        assertThat(body(send(base + "/acknowledge", "{\"responderName\":\"N1\",\"role\":\"Nurse\"}", null).andExpect(status().isOk())).get("status").asString()).isEqualTo("acknowledged");
        assertThat(body(send(base + "/checklist/chk-2/toggle", "{\"responderName\":\"N1\"}", "tg1").andExpect(status().isOk())).get("checklist").get(2).get("checked").asBoolean()).isTrue();
        send(base + "/checklist/chk-2/toggle", "{\"responderName\":\"N1\"}", null).andExpect(status().isBadRequest());
        send(base + "/checklist/zzz/toggle", "{\"responderName\":\"N1\"}", "tg2").andExpect(status().isBadRequest());
        mvc.perform(get(base)).andExpect(status().isOk());
        assertThat(body(mvc.perform(get("/api/v1/hospital-operations/emergency-broadcasts").param("status", "acknowledged")).andExpect(status().isOk())).get("items")).hasSize(1);
        mvc.perform(get("/api/v1/hospital-operations/emergency-broadcasts").param("status", "bogus")).andExpect(status().isBadRequest());
        send(base + "/stand-down", "{\"resolverName\":\"Chief\"}", null).andExpect(status().isOk());
        send(base + "/stand-down", "{\"resolverName\":\"Chief\"}", null).andExpect(status().isConflict());
        TenantContextHolder.set(ctx("ten_em9", "saas_admin", "*"));
        mvc.perform(get(base)).andExpect(status().isOk());
        send("/api/v1/hospital-operations/emergency-broadcasts", ok, "h9").andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_em1", "admin", "*"));
        mvc.perform(get("/api/v1/hospital-operations/emergency-broadcasts")).andExpect(status().isNotFound());       // flag off
        send("/api/v1/hospital-operations/migrations/emergency-broadcasts", "{\"facilityId\":\"f1\",\"dryRun\":true,\"data\":{\"emergencyBroadcasts\":[]}}", null).andExpect(status().isNotFound());
    }

    private static LegacyBroadcast leg(String id, String code, String status, String resolvedAt, String resolvedBy, String patientId, List<LegacyAck> acks, List<LegacyItem> items) {
        return new LegacyBroadcast(id, code, "CODE: Title", "Ward 1", null, "ZZPATIENTNAMEQX", patientId, "Dr A", "Dr. Attending", "2026-10-01T10:00:00.000Z", "ZZNOTEQX", status, acks, items, resolvedAt, resolvedBy);
    }

    @Test
    void importerIsIdempotentValidatingReconciledAndDryRunEqualsRealRun() {
        var admin = ctx("ten_em5", "admin", "*");
        var p1 = newPatient("ten_em5", "f1");
        var p2 = newPatient("ten_em5", "f2");
        var acks = List.of(new LegacyAck("Dr A", "Dr. Attending", "2026-10-01T10:00:00.000Z"), new LegacyAck("N1", "Nurse", "2026-10-01T10:01:00.000Z"));
        var items = List.of(new LegacyItem("chk-0", "Crash Cart", true, "N1", "2026-10-01T10:02:00.000Z"), new LegacyItem("chk-1", "Airway", false, null, null));
        var export = new LegacyExport(List.of(
                leg("EMG-A1", "code_blue", "resolved", "2026-10-01T11:00:00.000Z", "Chief", p1.id(), acks, items),
                leg("EMG-A2", "trauma", "active", null, null, null, acks.subList(0, 1), items),
                leg("EMG-BADCODE", "code_zz", "active", null, null, null, acks, items),
                leg("EMG-BADSTATUS", "code_blue", "closed", null, null, null, acks, items),
                leg("EMG-RESOLVED-NO-AT", "code_blue", "resolved", null, null, null, acks, items),
                leg("EMG-ACTIVE-WITH-AT", "code_blue", "active", "2026-10-01T11:00:00.000Z", "Chief", null, acks, items),
                leg("EMG-DUPACK", "code_blue", "active", null, null, null, List.of(acks.get(0), acks.get(0)), items),
                leg("EMG-GHOST", "code_blue", "active", null, null, "ghost", acks, items),
                leg("EMG-OTHERFAC", "code_blue", "active", null, null, p2.id(), acks, items),
                leg("EMG-UNCHK", "code_blue", "active", null, null, null, acks, List.of(new LegacyItem("chk-0", "x", false, "N1", null))),
                leg("EMG-A1", "code_blue", "resolved", "2026-10-01T11:00:00.000Z", "Chief", p1.id(), acks, items)));   // duplicate id inside the file
        var dry = migration.run(admin, "f1", export, true);
        assertThat(count(admin, "select count(*) from hospital_operations.emergency_broadcast")).isZero();
        var real = migration.run(admin, "f1", export, false);
        var e = real.entities().get(0);
        assertThat(real.reconciled()).isTrue();
        assertThat(e.checksumMatch()).isTrue();
        assertThat(e.source()).isEqualTo(11);
        assertThat(e.imported()).isEqualTo(2);
        assertThat(e.skippedExisting()).isEqualTo(1);
        assertThat(e.rejected()).isEqualTo(8);
        assertThat(dry.entities().get(0).imported()).isEqualTo(2);
        assertThat(dry.entities().get(0).rejected()).isEqualTo(8);
        assertThat(e.rejections().stream().map(x -> x.id() + ":" + x.reason()).toList()).contains("EMG-BADCODE:invalid codeType", "EMG-BADSTATUS:invalid status", "EMG-GHOST:unknown patient", "EMG-OTHERFAC:patient is registered in another facility");
        assertThat(e.rejections()).noneMatch(x -> x.reason().contains("ZZPATIENTNAMEQX") || x.reason().contains("ZZNOTEQX"));
        var imported = service.get(admin, "EMG-A1");
        assertThat(imported.status()).isEqualTo(Status.RESOLVED);
        assertThat(imported.delivery().db()).isEqualTo("queued");
        assertThat(imported.checklist().get(0).checked()).isTrue();
        assertThat(imported.acknowledgedBy()).hasSize(2);
        assertThat(imported.initiatedByActor()).isEqualTo("legacy-import");
        var again = migration.run(admin, "f1", export, false);
        assertThat(again.entities().get(0).imported()).isZero();
        assertThat(again.entities().get(0).skippedExisting()).isEqualTo(3);
        assertThat(count(admin, "select count(*) from hospital_operations.emergency_broadcast")).isEqualTo(2);
        assertThat(count(admin, "select count(*) from hospital_operations.emergency_broadcast_ack")).isEqualTo(3);
        assertThat(count(ctx("ten_em6", "admin", "*"), "select count(*) from hospital_operations.emergency_broadcast")).isZero();
        assertThatThrownBy(() -> migration.run(ctx("ten_em5", "clinician", "*"), "f1", export, true)).extracting(x -> ((OperationsException) x).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> migration.run(ctx("ten_em5", "admin", "f2"), "f1", export, true)).extracting(x -> ((OperationsException) x).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void importerOverHttpReadsTheLocalStorageShape() throws Exception {
        TenantContextHolder.set(ctx("ten_em9", "admin", "*"));
        String json = "{\"facilityId\":\"f1\",\"dryRun\":false,\"data\":{\"emergencyBroadcasts\":[{\"id\":\"EMG-HTTP\",\"codeType\":\"code_red\",\"title\":\"CODE RED\",\"location\":\"Wing\",\"initiatorName\":\"A\",\"initiatorRole\":\"Admin\","
                + "\"initiatedAt\":\"2026-10-01T10:00:00.000Z\",\"status\":\"active\",\"acknowledgedBy\":[{\"name\":\"A\",\"role\":\"Admin\",\"timestamp\":\"2026-10-01T10:00:00.000Z\"}],\"checklist\":[{\"id\":\"chk-0\",\"label\":\"L\",\"checked\":false}]}]}}";
        JsonNode r = body(send("/api/v1/hospital-operations/migrations/emergency-broadcasts", json, null).andExpect(status().isOk()));
        assertThat(r.get("entities").get(0).get("imported").asInt()).isEqualTo(1);
        TenantContextHolder.set(ctx("ten_em9", "clinician", "*"));
        send("/api/v1/hospital-operations/migrations/emergency-broadcasts", json, null).andExpect(status().isForbidden());
    }
}
