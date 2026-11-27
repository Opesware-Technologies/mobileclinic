package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_engagement.api.ClinicalMessagingController;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.PortalInboxService;
import com.opeshealth.patient_engagement.application.PortalLinks;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.*;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems.RefInput;
import com.opeshealth.patient_engagement.infrastructure.JdbcPortalInboxRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcSecureCommsRepository;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.PatientReadAudit;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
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
 * Clinical secure messaging on real PostgreSQL as the NOBYPASSRLS app role: send/receive, membership, priority + acknowledgement + escalation, templates,
 * quoted items re-authorised per READER (role, facility, patient linkage / release), denied reads audited, sender cannot quote what they cannot read,
 * idempotency, RLS isolation, role-before-body over HTTP, ETag polling, delete-for-me retention, portal quotes and triage.
 *
 * <p>The quoted-item source here is a stand-in with the SAME rules as the lab endpoint (LabService.LAB_READ_ROLES + facility scope; portal = linked patient +
 * released only); production sources delegate to the module services themselves (see DiagnosticsQuotedItems etc.).
 */
class ClinicalMessagingTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static ClinicalMessagingService svc;
    private static PortalInboxService portal;
    private static MockMvc mvc;
    private static MockMvc reportsMvc;
    private static RlsTenantScopedTransactions TX;
    private static com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports reports;
    private static final List<String> AUDITED = new CopyOnWriteArrayList<>();
    private static final List<String> READS = new CopyOnWriteArrayList<>();
    private static final List<String> PUSHED = new CopyOnWriteArrayList<>();
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(Instant.parse("2026-11-20T10:00:00Z"));

    /** Synthetic lab results: id -> (patient, facility, released). */
    record Lab(String patient, String facility, boolean released) {}
    private static final Map<String, Lab> LABS = Map.of("lab1", new Lab("pat1", "f1", true), "lab2", new Lab("pat2", "f2", true), "lab3", new Lab("pat1", "f1", false));
    static final Set<String> LAB_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "lab_technician");
    /** Synthetic workforce directory: staff ids look like dr-/rn-/cash-/adm-; a few are bound to one facility; patients and unknown ids are not messageable. */
    private static final Map<String, String> STAFF_FACILITY = Map.of("rn-f2only", "f2");
    private static final MessagingPorts.StaffLookup STAFF = new MessagingPorts.StaffLookup() {
        public List<MessagingPorts.StaffEntry> search(TenantContext c, String q, String d, String t, int l) { return List.of(); }
        public Optional<MessagingPorts.StaffEntry> byActor(TenantContext c, String a) { return Optional.empty(); }
        public Optional<MessagingPorts.StaffEntry> messageable(TenantContext c, String a) {
            if (!a.matches("(dr|rn|cash|adm)-[a-z0-9-]+")) return Optional.empty();
            String f = STAFF_FACILITY.get(a);
            if (f != null && !c.canAccessFacility(f)) return Optional.empty();
            return Optional.of(new MessagingPorts.StaffEntry(a, a + " (synthetic)", "staff", null, null, f));
        }
    };
    /** Portal links: patient actor -> patient id. */
    private static final Map<String, String> LINKS = Map.of("portal-pat1", "pat1", "portal-pat2", "pat2");

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicalMessagingTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 3) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_m1','api.secure_comms',true), ('ten_m1','api.diagnostics',true), ('ten_m1','api.governance',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cm_login", "postgres"), "cm_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        TX = tx;
        var flags = new JdbcTenantFeatureFlags(tx, app);
        AuditRecorder rec = (ctx, fac, action, entity, details) -> AUDITED.add(action + "|" + entity + "|" + details);
        PatientReadAudit reads = (ctx, r) -> READS.add(ctx.actorId() + "|" + r.recordKind() + "|" + r.recordId() + "|" + r.purpose());
        QuotedItemSource lab = QuotedItemSource.of("lab_result", "Lab result", "api.diagnostics", (ctx, id) -> {
            if (ctx.roles().stream().noneMatch(LAB_READ_ROLES::contains)) throw new IllegalStateException("role");
            Lab l = Optional.ofNullable(LABS.get(id)).orElseThrow();
            if (!ctx.canAccessFacility(l.facility())) throw new IllegalStateException("facility");
            return new QuotedItemSource.Item(id, "3", l.patient(), l.facility(), "Synthetic FBC", Map.of("testName", "Synthetic FBC", "hb", "12.1 g/dL (synthetic)"));
        }, (ctx, patientId, id) -> {
            if (!ctx.roles().contains("patient") || !patientId.equals(LINKS.get(ctx.actorId()))) throw new IllegalStateException("not linked");
            Lab l = Optional.ofNullable(LABS.get(id)).orElseThrow();
            if (!l.patient().equals(patientId) || !l.released()) throw new IllegalStateException("not released");
            return new QuotedItemSource.Item(id, "3", l.patient(), l.facility(), "Synthetic FBC", Map.of("testName", "Synthetic FBC"));
        });
        QuotedItems quotes = new QuotedItems(List.of(lab), flags).withAudit(rec, reads);
        com.opeshealth.patient_engagement.application.PatientDirectory patients = (ctx, id) -> Optional.ofNullable(switch (id) {
            case "pat1" -> new PatientSummary("pat1", "f1", "DEMO-1", "Synthetic One", 40, "female", null, "fr");
            case "pat2" -> new PatientSummary("pat2", "f2", "DEMO-2", "Synthetic Two", 50, "male", null, "en");
            default -> null;
        });
        Clock clock = new Clock() {
            public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public Instant instant() { return NOW.get(); }
        };
        svc = new ClinicalMessagingService(tx, new com.opeshealth.patient_engagement.infrastructure.JdbcClinicalMessagingRepository(app), new JdbcSecureCommsRepository(app), patients, quotes,
                new JdbcIdempotencyKeys(app), clock).withAudit(rec).withPush((ctx, actors, key) -> PUSHED.add(key + "|" + String.join(",", actors)))
                .withChart((ctx, patientId, text, key) -> "note-" + patientId).withStaff(STAFF).withDisclosures(new com.opeshealth.patient_engagement.infrastructure.JdbcChatDisclosures(app));
        reports = new com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports(tx, new com.opeshealth.patient_engagement.infrastructure.JdbcChatDisclosures(app));
        var govAudit = new com.opeshealth.governance.application.AuditService(tx, new com.opeshealth.governance.infrastructure.JdbcAuditRepository(app), Clock.systemUTC());
        var activity = new com.opeshealth.governance.application.AuditActivityService(govAudit, new com.opeshealth.platform.application.SensitiveReadAudit(tx, app, new JdbcIdempotencyKeys(app), Clock.systemUTC()));
        reportsMvc = MockMvcBuilders.standaloneSetup(new com.opeshealth.governance.api.DisclosureReportsController(reports, activity, flags))
                .setControllerAdvice(new com.opeshealth.governance.api.GovernanceProblemAdvice()).build();
        PortalLinks links = new PortalLinks() {
            public void requireLinked(TenantContext ctx, String patientId) { if (!patientId.equals(LINKS.get(ctx.actorId()))) throw new EngagementException(Kind.NOT_FOUND, "patient not found"); }
            public String requireLinkedFacility(TenantContext ctx, String patientId) { requireLinked(ctx, patientId); return "pat1".equals(patientId) ? "f1" : "f2"; }
        };
        portal = new PortalInboxService(tx, new JdbcPortalInboxRepository(app), links, (ctx, f, a, t, e, p) -> { }, new JdbcIdempotencyKeys(app), Clock.systemUTC()).withAudit(rec).withQuotes(quotes);
        mvc = MockMvcBuilders.standaloneSetup(new ClinicalMessagingController(svc, flags)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String actor, String role, String... fac) { return new TenantContext("ten_m1", Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext ctxT(String tenant, String actor, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static String key() { return java.util.UUID.randomUUID().toString(); }
    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }
    private static List<MemberInput> members(String... actors) { return java.util.Arrays.stream(actors).map(a -> new MemberInput(a, a + " (synthetic)")).toList(); }

    @Test
    void sendReceiveReadReceiptsAndDirectGetOrCreate() {
        var doc = ctx("dr-a", "clinician", "f1");
        var nurse = ctx("rn-b", "triage_nurse", "f1");
        var d1 = svc.create(doc, new ConversationInput("direct", null, "f1", null, null, null, members("rn-b")), key());
        var d2 = svc.create(nurse, new ConversationInput("direct", null, "f1", null, null, null, members("dr-a")), key());
        assertThat(d2.conversation().id()).isEqualTo(d1.conversation().id());   // one direct conversation per pair
        String id = d1.conversation().id();
        svc.send(doc, id, new SendInput("Synthetic: please review bed 4", "routine", null, null, null), key());
        assertThat(svc.conversations(nurse, null, 50).items()).singleElement().satisfies(s -> assertThat(s.unread()).isEqualTo(1));
        var page = svc.messages(nurse, id, null, null, 50);
        assertThat(page.items()).singleElement().satisfies(v -> { assertThat(v.mine()).isFalse(); assertThat(v.message().body()).contains("bed 4"); });
        svc.markRead(nurse, id);
        assertThat(svc.conversations(nurse, null, 50).items().get(0).unread()).isZero();
        assertThat(svc.messages(doc, id, null, null, 50).items().get(0).readCount()).isEqualTo(1);
        assertThat(PUSHED).anyMatch(p -> p.equals("message.new|rn-b"));
        // a non-member cannot see it (404, no existence leak)
        assertThat(fail(() -> svc.messages(ctx("dr-z", "clinician", "f1"), id, null, null, 50)).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void groupMembershipAndMute() {
        var doc = ctx("dr-g", "clinician", "f1");
        var d = svc.create(doc, new ConversationInput("group", "Synthetic ward round", "f1", null, null, null, members("rn-g1")), key());
        String id = d.conversation().id();
        assertThat(fail(() -> svc.send(ctx("rn-g2", "triage_nurse", "f1"), id, new SendInput("x", "routine", null, null, null), key())).kind()).isEqualTo(Kind.NOT_FOUND);
        var after = svc.addMembers(doc, id, d.conversation().version(), members("rn-g2"));
        assertThat(after.members()).extracting(m -> m.actorId()).contains("rn-g2");
        assertThat(fail(() -> svc.addMembers(doc, id, d.conversation().version(), members("rn-g3"))).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);   // stale If-Match
        svc.mute(ctx("rn-g2", "triage_nurse", "f1"), id, true);
        PUSHED.clear();
        svc.send(doc, id, new SendInput("routine note", "routine", null, null, null), key());
        assertThat(PUSHED).noneMatch(p -> p.contains("rn-g2"));                                        // muted: no routine push
        svc.send(doc, id, new SendInput("urgent note", "urgent", null, null, null), key());
        assertThat(PUSHED).anyMatch(p -> p.startsWith("message.urgent|") && p.contains("rn-g2"));       // urgent bypasses mute
    }

    @Test
    void urgentNeedsAcknowledgementAndEscalatesToOnCallAfterTenantInterval() {
        var admin = ctx("adm-e", "admin", "f1");
        var doc = ctx("dr-e", "clinician", "f1");
        // no tenant setting: never escalates
        var conv = svc.create(doc, new ConversationInput("department", "Synthetic surgery", "f1", null, null, "Surgery", members("rn-e")), key());
        var m0 = svc.send(doc, conv.conversation().id(), new SendInput("STAT synthetic", "stat", null, null, null), key());
        assertThat(m0.message().requiresAck()).isTrue();
        assertThat(m0.message().escalateAt()).isNull();
        svc.putSettings(admin, 0, 15, 5);
        assertThat(fail(() -> svc.putSettings(doc, 1, 10, 5)).kind()).isEqualTo(Kind.FORBIDDEN);
        new JdbcSecureCommsRepository(app);
        // on-call roster entry (clinic-entered) for Surgery
        app.execute("select 1");
        var comms = new com.opeshealth.patient_engagement.application.SecureCommsService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app),
                new JdbcSecureCommsRepository(app), new com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        comms.addOnCall(admin, new com.opeshealth.patient_engagement.application.SecureCommsService.OnCallInput("f1", "Surgery", "dr-oncall", "Synthetic On-call", null,
                NOW.get().minus(Duration.ofHours(1)), NOW.get().plus(Duration.ofHours(8))), key());
        var m1 = svc.send(doc, conv.conversation().id(), new SendInput("STAT synthetic 2", "stat", null, null, null), key());
        assertThat(m1.message().escalateAt()).isEqualTo(NOW.get().plus(Duration.ofMinutes(5)));
        var system = ctx("system", "system", TenantContext.ALL_FACILITIES);
        assertThat(svc.escalateOverdue(system, 10)).isZero();                       // not due yet
        NOW.set(NOW.get().plus(Duration.ofMinutes(6)));
        PUSHED.clear();
        assertThat(svc.escalateOverdue(system, 10)).isEqualTo(1);
        assertThat(PUSHED).contains("message.stat|dr-oncall");
        var oncall = ctx("dr-oncall", "clinician", "f1");
        var seen = svc.messages(oncall, conv.conversation().id(), null, null, 50);   // the on-call joined the conversation
        assertThat(seen.items()).anyMatch(v -> v.message().kind().equals("system") && v.message().body().startsWith("escalated:"));
        assertThat(seen.items()).filteredOn(v -> v.message().id().equals(m1.message().id())).singleElement().satisfies(v -> assertThat(v.message().escalatedAt()).isNotNull());
        // acknowledgement: not by the sender; once by a recipient, with name and time
        assertThat(fail(() -> svc.acknowledge(doc, m1.message().id())).kind()).isEqualTo(Kind.CONFLICT);
        var acked = svc.acknowledge(oncall, m1.message().id());
        assertThat(acked.acks()).singleElement().satisfies(a -> { assertThat(a.actorId()).isEqualTo("dr-oncall"); assertThat(a.ackAt()).isNotNull(); });
        assertThat(svc.escalateOverdue(system, 10)).isZero();
        // m0 (sent before the setting) never escalates
        assertThat(app.queryForObject("select count(*) from patient_engagement.escalation where subject like ?", Integer.class, "%" + m0.message().id() + "%")).isZero();
    }

    @Test
    void consultRoutesToDepartmentOnCallAndTemplatesAreValidated() {
        var admin = ctx("adm-c", "admin", "f1");
        var comms = new com.opeshealth.patient_engagement.application.SecureCommsService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app),
                new JdbcSecureCommsRepository(app), new com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        comms.addOnCall(admin, new com.opeshealth.patient_engagement.application.SecureCommsService.OnCallInput("f1", "Cardiology", "dr-cardio", "Synthetic Cardiologist", null,
                NOW.get().minus(Duration.ofHours(1)), NOW.get().plus(Duration.ofDays(2))), key());
        var doc = ctx("dr-c", "clinician", "f1");
        var d = svc.create(doc, new ConversationInput("consult", "Synthetic consult", "f1", "pat1", null, "Cardiology", List.of()), key());
        assertThat(d.routedTo()).extracting(o -> o.staffActor()).contains("dr-cardio");
        assertThat(d.members()).extracting(m -> m.actorId()).contains("dr-cardio");
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput(null, "routine", "consult_request", Map.of("question", "q"), null), key())).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput(null, "routine", "sbar", Map.of("situation", "s", "recommendation", "r", "bogus", "x"), null), key())).kind()).isEqualTo(Kind.INVALID);
        var v = svc.send(doc, d.conversation().id(), new SendInput(null, "routine", "consult_request", Map.of("question", "Synthetic: rate control?", "urgency", "urgent", "reason", "Synthetic AF"), null, "consult", null), key());
        assertThat(v.message().priority()).isEqualTo("urgent");            // the consult urgency raises the priority
        assertThat(v.message().requiresAck()).isTrue();
        assertThat(v.fields()).containsEntry("question", "Synthetic: rate control?");
        // save to chart: clinician only, patient conversation, once
        var charted = svc.saveToChart(doc, v.message().id(), key());
        assertThat(charted.message().chartedNoteId()).isEqualTo("note-pat1");
        assertThat(AUDITED).anyMatch(a -> a.startsWith("CHAT_SAVE_TO_CHART|pat1|") && a.contains(v.message().id()));
        assertThat(fail(() -> svc.saveToChart(doc, v.message().id(), key())).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.saveToChart(ctx("rn-c", "triage_nurse", "f1"), v.message().id(), key())).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void quotedItemIsReauthorisedPerReader() {
        var doc = ctx("dr-q", "clinician", "f1");
        var cashier = ctx("cash-q", "radiographer", "f1");   // feat/rbac-tightening: cashier has no clinical messaging any more; a radiographer is a member without lab-result read
        var otherFacilityDoc = ctx("dr-q2", "clinician", "f2");
        var d = svc.create(doc, new ConversationInput("group", "Synthetic team", null, null, null, null, members("cash-q", "dr-q2")), key());
        var sent = svc.send(doc, d.conversation().id(), new SendInput("see result", "routine", null, null, List.of(new RefInput("lab_result", "lab1")), "result_review", null), key());
        assertThat(sent.message().items()).singleElement().satisfies(r -> { assertThat(r.label()).isEqualTo("Lab result"); assertThat(r.version()).isEqualTo("3"); });
        // the message row stores ONLY the reference + generic label, never content
        assertThat(app.queryForObject("select count(*) from patient_engagement.cm_message where body like '%12.1%' or structured::text like '%12.1%'", Integer.class)).isZero();
        String mid = sent.message().id();
        // authorised recipient: live content + sensitive-read audit
        var mine = svc.openItem(doc, mid, 0);
        assertThat(mine.cleared()).isTrue();
        assertThat(mine.content()).containsKey("hb");
        assertThat(READS).anyMatch(r -> r.equals("dr-q|quoted_lab_result|lab1|care"));
        // unauthorised role (cashier): generic, no type details, denial audited
        AUDITED.clear(); READS.clear();
        var denied = svc.openItem(cashier, mid, 0);
        assertThat(denied.cleared()).isFalse();
        assertThat(denied.label()).isEqualTo("Clinical item");
        assertThat(denied.type()).isNull(); assertThat(denied.id()).isNull(); assertThat(denied.content()).isNull(); assertThat(denied.title()).isNull();
        assertThat(AUDITED).anyMatch(a -> a.contains("not cleared") && a.contains(mid));
        assertThat(READS).anyMatch(r -> r.startsWith("cash-q|quoted_item_denied|"));
        // cross-facility: the chat is bound to f1, so a member acting with f2 access only cannot even open it (internal-only, one facility)
        assertThat(fail(() -> svc.openItem(otherFacilityDoc, mid, 0)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        // the sender can only quote what they can read: cashier cannot quote a lab result; nobody can quote another facility's item
        assertThat(fail(() -> svc.send(cashier, d.conversation().id(), new SendInput("x", "routine", null, null, List.of(new RefInput("lab_result", "lab1"))), key())).getMessage())
                .contains("only quote items you can read");
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput("x", "routine", null, null, List.of(new RefInput("lab_result", "lab2"))), key())).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput("x", "routine", null, null, List.of(new RefInput("unknown_type", "z"))), key())).kind()).isEqualTo(Kind.INVALID);
        // in a patient conversation a quoted item must be that patient's
        var care = svc.create(doc, new ConversationInput("care_team", null, null, "pat1", null, null, List.of()), key());
        assertThat(care.conversation().facilityId()).isEqualTo("f1");
        var other = ctx("dr-q3", "clinician", "f1", "f2");
        var care2 = svc.create(other, new ConversationInput("care_team", null, null, "pat2", null, null, List.of()), key());
        assertThat(fail(() -> svc.send(other, care2.conversation().id(), new SendInput("x", "routine", null, null, List.of(new RefInput("lab_result", "lab1"))), key())).getMessage()).contains("another patient");
        // care team: get-or-create per patient; an INVITED colleague gets the same conversation back
        svc.addMembers(doc, care.conversation().id(), care.conversation().version(), members("rn-q"));
        var joined = svc.create(ctx("rn-q", "triage_nurse", "f1"), new ConversationInput("care_team", null, null, "pat1", null, null, List.of()), key());
        assertThat(joined.conversation().id()).isEqualTo(care.conversation().id());
        assertThat(joined.members()).extracting(m -> m.actorId()).contains("rn-q", "dr-q");
        assertThat(fail(() -> svc.create(ctx("rn-q9", "triage_nurse", "f2"), new ConversationInput("care_team", null, null, "pat1", null, null, List.of()), key())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void careTeamIsNeedToKnowInvitationOrAuditedBreakGlass() throws Exception {
        var doc = ctx("dr-n", "clinician", "f1");
        var care = svc.create(doc, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of()), key());
        String id = care.conversation().id();
        var before = svc.send(doc, id, new SendInput("Synthetic: earlier plan", "urgent", null, null, null, "handover", null), key());
        NOW.set(NOW.get().plusSeconds(60));
        // an unrelated nurse at the same facility (can read the patient) cannot self-join: 403, attempt audited, no membership created
        AUDITED.clear();
        var nurse = ctx("rn-unrelated", "triage_nurse", "f1");
        assertThat(fail(() -> svc.create(nurse, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of()), key())).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(AUDITED).anyMatch(a -> a.contains("Refused: not a member") && a.contains(id));
        assertThat(fail(() -> svc.messages(nurse, id, null, null, 50)).kind()).isEqualTo(Kind.NOT_FOUND);
        TenantContextHolder.set(nurse);
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key())
                .content("{\"kind\":\"care_team\",\"patientId\":\"pat1\",\"encounterId\":\"enc-n\"}")).andExpect(status().isForbidden());
        TenantContextHolder.clear();
        // invited WITHOUT history (default): sees only what is sent from the join on; cannot act on earlier messages
        var d1 = svc.addMembers(doc, id, care.conversation().version(), members("rn-invited"));
        assertThat(d1.members()).filteredOn(m -> m.actorId().equals("rn-invited")).singleElement().satisfies(m -> assertThat(m.historyFrom()).isEqualTo(NOW.get()));
        var invited = ctx("rn-invited", "triage_nurse", "f1");
        NOW.set(NOW.get().plusSeconds(60));
        svc.send(doc, id, new SendInput("Synthetic: after invite", "routine", null, null, null, "handover", null), key());
        assertThat(svc.messages(invited, id, null, null, 50).items()).extracting(v -> v.message().body()).containsExactly("Synthetic: after invite");
        assertThat(svc.conversations(invited, null, 50).items()).filteredOn(x -> x.conversation().id().equals(id)).singleElement().satisfies(x -> {
            assertThat(x.unread()).isEqualTo(1); assertThat(x.unreadUrgent()).isZero(); });
        assertThat(fail(() -> svc.acknowledge(invited, before.message().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.create(invited, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of()), key()).conversation().id()).isEqualTo(id);
        // invited WITH history: sees everything
        var d2 = svc.addMembers(doc, id, d1.conversation().version(), members("rn-history"), true);
        assertThat(svc.messages(ctx("rn-history", "triage_nurse", "f1"), id, null, null, 50).items()).extracting(v -> v.message().id()).contains(before.message().id());
        // break-glass: purpose mandatory (10-500 chars); then recorded, audited, announced, and every existing member is alerted
        var bg = ctx("rn-emergency", "triage_nurse", "f1");
        assertThat(fail(() -> svc.create(bg, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of(), "short"), key())).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(bg, new ConversationInput("group", "x", "f1", null, null, null, members("dr-n"), "Synthetic emergency purpose"), key())).kind()).isEqualTo(Kind.INVALID);
        // RBAC audit: a non-clinical desk (cashier) cannot break the glass into a patient's care team; the refusal is audited and nothing is recorded
        AUDITED.clear();
        assertThat(fail(() -> svc.create(ctx("cash-bg", "cashier", "f1"), new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of(), "Synthetic emergency purpose text"), key())).kind()).isEqualTo(Kind.FORBIDDEN);
        // feat/rbac-tightening: cashier is no longer a messaging role at all, so it is refused by the role check before the break-glass audit (no "non-clinical role" entry)
        assertThat(new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select count(*) from patient_engagement.cm_break_glass where actor_id = 'cash-bg'", Integer.class)).isZero();
        AUDITED.clear(); PUSHED.clear();
        var entered = svc.create(bg, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of(), "Synthetic: cardiac arrest call, team unreachable"), key());
        assertThat(entered.conversation().id()).isEqualTo(id);
        assertThat(entered.members()).filteredOn(m -> m.actorId().equals("rn-emergency")).singleElement().satisfies(m -> assertThat(m.joinedReason()).isEqualTo("break_glass"));
        assertThat(AUDITED).anyMatch(a -> a.startsWith("BREAK_GLASS_ACCESS|" + id + "|BREAK-GLASS") && a.contains("pat1") && !a.contains("cardiac arrest"));   // purpose: structured column only
        assertThat(PUSHED).singleElement().satisfies(p -> { assertThat(p).startsWith("message.break_glass|"); assertThat(p).contains("dr-n", "rn-invited", "rn-history"); assertThat(p).doesNotContain("rn-emergency"); });
        assertThat(new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select purpose from patient_engagement.cm_break_glass where conversation_id = ? and actor_id = 'rn-emergency'",
                String.class, id)).contains("cardiac arrest");
        var seen = svc.messages(bg, id, null, null, 50).items();
        assertThat(seen).extracting(v -> v.message().id()).contains(before.message().id());
        assertThat(seen).anyMatch(v -> v.message().kind().equals("system") && v.message().body().startsWith("break_glass:"));
        // a repeat open by the now-member is not another break-glass
        PUSHED.clear();
        svc.create(bg, new ConversationInput("care_team", null, null, "pat1", "enc-n", null, List.of()), key());
        assertThat(PUSHED).isEmpty();
        assertThat(d2.conversation().version()).isGreaterThan(d1.conversation().version());
    }

    @Test
    void membersMustBeMessageableStaffInScope() {
        var doc = ctx("dr-v", "clinician", "f1");
        for (String bad : new String[] {"portal-pat1", "pat1", "ghost-actor", "rn-f2only"})
            assertThat(fail(() -> svc.create(doc, new ConversationInput("group", "Synthetic v", "f1", null, null, null, members(bad)), key())).getMessage())
                    .contains("not a staff member you can message");
        assertThat(fail(() -> svc.create(doc, new ConversationInput("direct", null, "f1", null, null, null, members("portal-pat2")), key())).kind()).isEqualTo(Kind.INVALID);
        var d = svc.create(doc, new ConversationInput("group", "Synthetic v", "f1", null, null, null, members("rn-v")), key());
        assertThat(d.members()).filteredOn(m -> m.actorId().equals("rn-v")).singleElement().satisfies(m -> assertThat(m.displayName()).isEqualTo("rn-v (synthetic)"));   // directory name, not the client's
        assertThat(fail(() -> svc.addMembers(doc, d.conversation().id(), d.conversation().version(), members("portal-pat1"))).kind()).isEqualTo(Kind.INVALID);
        // internal-only: a Health Chat belongs to ONE facility. A caller who covers f2 may add the f2-bound nurse to an f2 chat, never to an f1 chat
        var both = ctx("dr-v2", "clinician", "f1", "f2");
        assertThat(svc.create(both, new ConversationInput("group", "Synthetic v2", "f2", null, null, null, members("rn-f2only")), key()).members()).extracting(m -> m.actorId()).contains("rn-f2only");
        assertThat(fail(() -> svc.create(both, new ConversationInput("group", "Synthetic v3", "f1", null, null, null, members("rn-f2only")), key())).getMessage()).contains("does not work at this conversation's facility");
        var f1chat = svc.create(both, new ConversationInput("group", "Synthetic v4", "f1", null, null, null, members("rn-v")), key());
        assertThat(fail(() -> svc.addMembers(both, f1chat.conversation().id(), f1chat.conversation().version(), members("rn-f2only"))).getMessage()).contains("does not work at this conversation's facility");
        // a caller with several facilities must name the one facility
        assertThat(fail(() -> svc.create(both, new ConversationInput("group", "Synthetic v5", null, null, null, null, members("rn-v")), key())).getMessage()).contains("exactly one facility");
        // a patient chat belongs to the patient's facility
        assertThat(fail(() -> svc.create(both, new ConversationInput("care_team", null, "f2", "pat1", null, null, List.of()), key())).getMessage()).contains("patient's facility");
    }

    @Test
    void crossFacilitySendIsRefused() {
        var doc = ctx("dr-xf", "clinician", "f1");
        var d = svc.create(doc, new ConversationInput("group", "Synthetic xf", "f1", null, null, null, members("rn-xf")), key());
        assertThat(d.conversation().facilityId()).isEqualTo("f1");
        // the same member, acting with access to another facility only, cannot send into the f1 chat
        assertThat(fail(() -> svc.send(ctx("rn-xf", "triage_nurse", "f2"), d.conversation().id(), new SendInput("x", "routine", null, null, null), key())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.send(ctx("rn-xf", "triage_nurse", "f1"), d.conversation().id(), new SendInput("ok", "routine", null, null, null), key()).message().body()).isEqualTo("ok");
    }

    @Test
    void patientDataSharesNeedAPurposeAndAreLoggedPerRecipient() throws Exception {
        var doc = ctx("dr-dl", "clinician", "f1");
        var care = svc.create(doc, new ConversationInput("care_team", null, null, "pat1", "enc-dl", null, List.of()), key());
        String cid = care.conversation().id();
        var c2 = svc.addMembers(doc, cid, care.conversation().version(), members("rn-dl", "dr-dl2"));
        // missing purpose -> 400; unknown -> 400; other without text -> 400; a purpose on a non-patient message -> 400
        assertThat(fail(() -> svc.send(doc, cid, new SendInput("Synthetic: plan", "routine", null, null, null), key())).getMessage()).contains("purposeCode is required");
        assertThat(fail(() -> svc.send(doc, cid, new SendInput("Synthetic: plan", "routine", null, null, null, "gossip", null), key())).getMessage()).contains("not a known purpose");
        assertThat(fail(() -> svc.send(doc, cid, new SendInput("Synthetic: plan", "routine", null, null, null, "other", null), key())).getMessage()).contains("purposeText is required");
        var plain = svc.create(doc, new ConversationInput("group", "Synthetic plain", "f1", null, null, null, members("rn-dl")), key());
        assertThat(fail(() -> svc.send(doc, plain.conversation().id(), new SendInput("x", "routine", null, null, null, "consult", null), key())).getMessage()).contains("only when a message shares patient data");
        TenantContextHolder.set(doc);
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations/" + cid + "/messages").header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Synthetic\",\"priority\":\"routine\"}")).andExpect(status().isBadRequest());
        TenantContextHolder.clear();
        // a share with a quoted lab result: one row per recipient per item; audit CHAT_SHARE_PATIENT_DATA with only the length and hash of the free text
        AUDITED.clear();
        var m = svc.send(doc, cid, new SendInput("Synthetic: see result", "urgent", null, null, List.of(new RefInput("lab_result", "lab1")), "other", "Synthetic: prepare for theatre"), key());
        String mid = m.message().id();
        var rows = app.queryForList("select recipient_actor, item_type, item_id, purpose_code, purpose_text, resolution_status from patient_engagement.chat_disclosure where message_id = ?", mid);
        assertThat(rows).isEmpty();   // RLS: no tenant context, nothing visible
        var owner = new JdbcTemplate(pg.getPostgresDatabase());
        rows = owner.queryForList("select recipient_actor, item_type, item_id, purpose_code, purpose_text, resolution_status, discloser_actor, patient_id, facility_id from patient_engagement.chat_disclosure where message_id = ? order by recipient_actor", mid);
        assertThat(rows).extracting(r -> r.get("recipient_actor") + "|" + r.get("item_type") + "|" + r.get("item_id") + "|" + r.get("purpose_code") + "|" + r.get("resolution_status") + "|" + r.get("discloser_actor") + "|" + r.get("patient_id") + "|" + r.get("facility_id"))
                .containsExactly("dr-dl2|lab_result|lab1|other|open|dr-dl|pat1|f1", "rn-dl|lab_result|lab1|other|open|dr-dl|pat1|f1");
        assertThat(AUDITED).anyMatch(a -> a.startsWith("CHAT_SHARE_PATIENT_DATA|pat1|") && a.contains(mid) && !a.contains("theatre"));
        assertThat(AUDITED).anyMatch(a -> a.startsWith("CHAT_SEND|" + mid));
        // a plain care-team message (no quoted item) is logged as the conversation context
        var ctxMsg = svc.send(doc, cid, new SendInput("Synthetic: handover", "routine", null, null, null, "handover", null), key());
        assertThat(owner.queryForList("select item_type from patient_engagement.chat_disclosure where message_id = ?", String.class, ctxMsg.message().id())).containsOnly("conversation_context").hasSize(2);
        // lifecycle: delivered on fetch, viewed on read, acknowledged
        var rn = ctx("rn-dl", "triage_nurse", "f1");
        svc.messages(rn, cid, null, null, 50);
        assertThat(owner.queryForObject("select delivered_at is not null from patient_engagement.chat_disclosure where message_id = ? and recipient_actor = 'rn-dl'", Boolean.class, mid)).isTrue();
        svc.openItem(rn, mid, 0);
        svc.acknowledge(rn, mid);
        assertThat(owner.queryForObject("select first_viewed_at is not null and acknowledged_at is not null from patient_engagement.chat_disclosure where message_id = ? and recipient_actor = 'rn-dl'", Boolean.class, mid)).isTrue();
        assertThat(owner.queryForObject("select acknowledged_at is null from patient_engagement.chat_disclosure where message_id = ? and recipient_actor = 'dr-dl2'", Boolean.class, mid)).isTrue();
        // resolution: a non-member is 404; a recipient resolves their own row; the sender resolves the rest; twice is 409
        assertThat(fail(() -> svc.resolveDisclosure(ctx("dr-out", "clinician", "f1"), mid, "resolved", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.resolveDisclosure(rn, mid, "closed", null)).kind()).isEqualTo(Kind.INVALID);
        var after = svc.resolveDisclosure(rn, mid, "resolved", "Synthetic: done");
        assertThat(after).extracting(d -> d.recipientActor() + "|" + d.resolutionStatus()).containsExactlyInAnyOrder("rn-dl|resolved", "dr-dl2|open");
        assertThat(fail(() -> svc.resolveDisclosure(rn, mid, "resolved", null)).kind()).isEqualTo(Kind.CONFLICT);
        TenantContextHolder.set(doc);
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/messages/" + mid + "/disclosures/resolution").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"not_needed\"}"))
                .andExpect(status().isOk());
        TenantContextHolder.clear();
        assertThat(owner.queryForList("select resolution_status from patient_engagement.chat_disclosure where message_id = ? order by recipient_actor", String.class, mid)).containsExactly("not_needed", "resolved");
        assertThat(AUDITED).anyMatch(a -> a.startsWith("CHAT_DISCLOSURE_RESOLVE|" + mid));
        // append-only: the app role cannot change who/what/why, re-resolve, or delete
        var tx2 = TX;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx2.execute(doc, () -> app.update("update patient_engagement.chat_disclosure set purpose_code = 'consult' where message_id = ?", mid)))
                .hasStackTraceContaining("permission denied");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx2.execute(doc, () -> app.update("update patient_engagement.chat_disclosure set resolution_status = 'open', resolved_at = null, resolved_by = null where message_id = ?", mid)))
                .hasStackTraceContaining("resolved once");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx2.execute(doc, () -> app.update("delete from patient_engagement.chat_disclosure where message_id = ?", mid)))
                .hasStackTraceContaining("permission denied");
        // a member invited WITH history becomes a recipient of the earlier shares
        svc.addMembers(doc, cid, c2.conversation().version(), members("rn-dl3"), true);
        assertThat(owner.queryForObject("select count(*) from patient_engagement.chat_disclosure where recipient_actor = 'rn-dl3'", Integer.class)).isEqualTo(2);
        // worklist link: a completed worklist item from this chat message resolves the open shares (outbox contract)
        var m2 = svc.send(doc, cid, new SendInput("Synthetic: task", "routine", null, null, null, "consult", null), key());
        owner.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (gen_random_uuid(), 'ten_m1', 'f1', "
                + "'clinician_inbox_task', 'task-1', 'outpatient_clinical.clinician_inbox_task.completed', ?::jsonb)", "{\"source\":\"chat_message\",\"sourceRef\":\"" + m2.message().id() + "\",\"completedBy\":\"rn-dl\"}");
        assertThat(svc.resolveFromWorklist(new TenantContext("ten_m1", Set.of("*"), "system:jobs", Set.of(), false), 50)).isEqualTo(3);
        assertThat(svc.resolveFromWorklist(new TenantContext("ten_m1", Set.of("*"), "system:jobs", Set.of(), false), 50)).isZero();   // cursor
        assertThat(owner.queryForList("select distinct resolution_status from patient_engagement.chat_disclosure where message_id = ?", String.class, m2.message().id())).containsExactly("resolved");
        // worklist.item.completed (feat/worklist): DONE resolves every chatMessageId, CANCELLED marks not_needed; other statuses are ignored
        var jobs = new TenantContext("ten_m1", Set.of("*"), "system:jobs", Set.of(), false);
        var m3 = svc.send(doc, cid, new SendInput("Synthetic: wl done", "routine", null, null, null, "consult", null), key());
        var m4 = svc.send(doc, cid, new SendInput("Synthetic: wl cancelled", "routine", null, null, null, "consult", null), key());
        String wl = "insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (gen_random_uuid(), 'ten_m1', 'f1', "
                + "'worklist_item', ?, 'worklist.item.completed', ?::jsonb)";
        owner.update(wl, "wl-0", "{\"tenantId\":\"ten_m1\",\"itemId\":\"wl-0\",\"assignee\":\"rn-dl\",\"chatMessageIds\":[\"" + m4.message().id() + "\"],\"patientId\":\"pat1\",\"status\":\"IN_PROGRESS\"}");
        owner.update(wl, "wl-1", "{\"tenantId\":\"ten_m1\",\"itemId\":\"wl-1\",\"assignee\":\"rn-dl\",\"chatMessageIds\":[\"" + m3.message().id() + "\"],\"patientId\":\"pat1\",\"status\":\"DONE\"}");
        owner.update(wl, "wl-2", "{\"tenantId\":\"ten_m1\",\"itemId\":\"wl-2\",\"assignee\":\"rn-dl\",\"chatMessageIds\":[\"" + m4.message().id() + "\"],\"patientId\":\"pat1\",\"status\":\"CANCELLED\"}");
        assertThat(svc.resolveFromWorklist(jobs, 50)).isEqualTo(6);
        assertThat(svc.resolveFromWorklist(jobs, 50)).isZero();
        assertThat(owner.queryForList("select distinct resolution_status from patient_engagement.chat_disclosure where message_id = ?", String.class, m3.message().id())).containsExactly("resolved");
        assertThat(owner.queryForList("select distinct resolution_status from patient_engagement.chat_disclosure where message_id = ?", String.class, m4.message().id())).containsExactly("not_needed");
        assertThat(owner.queryForList("select distinct resolved_by from patient_engagement.chat_disclosure where message_id = ?", String.class, m3.message().id())).containsExactly("rn-dl");
        // the purpose list is tenant-configurable (admin, If-Match)
        assertThat(svc.purposes(doc).configured()).isFalse();
        assertThat(fail(() -> svc.putPurposes(doc, 0, List.of(new com.opeshealth.patient_engagement.application.messaging.ChatDisclosures.Purpose("audit_review", "Audit review", false, true, 0)))).kind())
                .isEqualTo(Kind.FORBIDDEN);
        var adm = ctx("adm-dl", "admin", "f1");
        svc.putPurposes(adm, 0, List.of(new com.opeshealth.patient_engagement.application.messaging.ChatDisclosures.Purpose("handover", "Handover", false, true, 0)));
        assertThat(fail(() -> svc.send(doc, cid, new SendInput("x", "routine", null, null, null, "consult", null), key())).getMessage()).contains("not a known purpose");
        assertThat(fail(() -> svc.putPurposes(adm, 0, List.of(new com.opeshealth.patient_engagement.application.messaging.ChatDisclosures.Purpose("consult", "Consult", false, true, 0)))).kind())
                .isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void disclosureReportsAreForAdminAndAuditorWithFiltersCursorAndAuditedCsv() throws Exception {
        var doc = ctx("dr-rep", "clinician", "f1");
        var care = svc.create(doc, new ConversationInput("care_team", null, null, "pat1", "enc-rep", null, List.of()), key());
        svc.addMembers(doc, care.conversation().id(), care.conversation().version(), members("rn-rep"));
        for (int i = 0; i < 3; i++) svc.send(doc, care.conversation().id(), new SendInput("Synthetic " + i, "routine", null, null, null, i == 0 ? "referral" : "consult", null), key());
        for (String role : List.of("clinician", "triage_nurse", "patient", "cashier")) {
            TenantContextHolder.set(ctx("x-" + role, role, "*"));
            reportsMvc.perform(get("/api/v1/governance/disclosures")).andExpect(status().isForbidden());
        }
        TenantContextHolder.set(ctx("aud-rep", "auditor", "*"));
        var n = tools.jackson.databind.json.JsonMapper.builder().build().readTree(reportsMvc.perform(get("/api/v1/governance/actors/dr-rep/disclosures?limit=2")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(n.get("items")).hasSize(2);
        String cursor = n.get("nextCursor").asString();
        var n2 = tools.jackson.databind.json.JsonMapper.builder().build().readTree(reportsMvc.perform(get("/api/v1/governance/actors/dr-rep/disclosures?limit=2&cursor=" + cursor)).andReturn().getResponse().getContentAsString());
        assertThat(n2.get("items")).hasSize(1);
        assertThat(n2.get("nextCursor").isNull()).isTrue();
        var byPurpose = tools.jackson.databind.json.JsonMapper.builder().build().readTree(reportsMvc.perform(get("/api/v1/governance/patients/pat1/disclosures?purpose=referral&practitionerId=dr-rep")).andReturn().getResponse().getContentAsString());
        assertThat(byPurpose.get("items")).hasSize(1);
        reportsMvc.perform(get("/api/v1/governance/disclosures?status=bogus")).andExpect(status().isBadRequest());
        var csv = reportsMvc.perform(get("/api/v1/governance/patients/pat1/disclosures?format=csv&practitionerId=dr-rep")).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(csv.getContentType()).startsWith("text/csv");
        assertThat(csv.getContentAsString().lines().count()).isEqualTo(4);
        assertThat(new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select count(*) from governance.audit_entry where tenant_id = 'ten_m1' and action = 'EXPORT_DATA' and actor_id = 'aud-rep'", Integer.class)).isEqualTo(1);
    }

    @Test
    void concurrentEscalationSweepsClaimEachMessageOnce() throws Exception {
        var admin = ctxT("ten_m3", "adm-x", "admin", "f1");
        var doc = ctxT("ten_m3", "dr-x", "clinician", "f1");
        svc.putSettings(admin, 0, 15, 5);
        var txm = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app);
        var comms = new com.opeshealth.patient_engagement.application.SecureCommsService(txm, new JdbcSecureCommsRepository(app),
                new com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        comms.addOnCall(admin, new com.opeshealth.patient_engagement.application.SecureCommsService.OnCallInput("f1", "ICU", "dr-x-oncall", "Synthetic ICU On-call", null,
                NOW.get().minus(Duration.ofHours(1)), NOW.get().plus(Duration.ofDays(30))), key());
        var conv = svc.create(doc, new ConversationInput("department", "Synthetic ICU", "f1", null, null, "ICU", members("rn-x")), key());
        svc.send(doc, conv.conversation().id(), new SendInput("STAT synthetic x", "stat", null, null, null), key());
        NOW.set(NOW.get().plus(Duration.ofMinutes(6)));
        var system = ctxT("ten_m3", "system", "system", TenantContext.ALL_FACILITIES);
        var repo = new com.opeshealth.patient_engagement.infrastructure.JdbcClinicalMessagingRepository(app);
        var claimed = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var other = new java.util.concurrent.atomic.AtomicInteger(-1);
        Thread a = new Thread(() -> txm.execute(system, () -> {          // instance A holds its claim (open transaction)
            other.set(repo.dueForEscalation("ten_m3", NOW.get(), 10).size());
            claimed.countDown();
            try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return null;
        }));
        a.start();
        assertThat(claimed.await(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(other.get()).isEqualTo(1);
        assertThat(svc.escalateOverdue(system, 10)).isZero();               // instance B skips the locked row instead of escalating it again
        release.countDown();
        a.join(30_000);
        assertThat(svc.escalateOverdue(system, 10)).isEqualTo(1);           // A released without escalating: B now claims it once
        assertThat(svc.escalateOverdue(system, 10)).isZero();
        assertThat(new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select count(*) from patient_engagement.escalation where tenant_id = 'ten_m3'", Integer.class)).isEqualTo(1);
    }

    @Test
    void portalPatientQuotesOwnReleasedDataOnly() {
        var p1 = ctxT("ten_m1", "portal-pat1", "patient");
        var p2 = ctxT("ten_m1", "portal-pat2", "patient");
        // own, released: accepted
        var m = portal.send(p1, "pat1", new PortalInboxService.SendInput("Synthetic question", "About this result"), key(), List.of(new RefInput("lab_result", "lab1")));
        // unreleased own result / another patient's result: refused at send
        assertThat(fail(() -> portal.send(p1, "pat1", new PortalInboxService.SendInput("s", "body text"), key(), List.of(new RefInput("lab_result", "lab3")))).getMessage()).contains("only quote");
        assertThat(fail(() -> portal.send(p1, "pat1", new PortalInboxService.SendInput("s", "body text"), key(), List.of(new RefInput("lab_result", "lab2")))).getMessage()).contains("only quote");
        assertThat(portal.openItemAsPatient(p1, "pat1", m.id(), 0).cleared()).isTrue();
        // another patient cannot open it (their own link is checked first: 404)
        assertThat(fail(() -> portal.openItemAsPatient(p2, "pat1", m.id(), 0)).kind()).isEqualTo(Kind.NOT_FOUND);
        // clinic staff see it through their own RBAC; cashier is not cleared
        assertThat(portal.openItemAsStaff(ctx("dr-p", "clinician", "f1"), m.id(), 0).cleared()).isTrue();
        // staff reply quoting: must be this patient's item and visible to the patient at read time
        var staff = ctx("dr-p", "clinician", "f1");
        assertThat(fail(() -> portal.reply(staff, m.id(), new PortalInboxService.SendInput("Re", "Synthetic reply"), key(), List.of(new RefInput("lab_result", "lab2")))).kind()).isIn(Kind.INVALID);
        var r = portal.reply(staff, m.id(), new PortalInboxService.SendInput("Re", "Synthetic reply"), key(), List.of(new RefInput("lab_result", "lab3")));   // staff may share an unreleased one...
        var opened = portal.openItemAsPatient(p1, "pat1", r.id(), 0);
        assertThat(opened.cleared()).isFalse();                                                              // ...but the patient only ever sees released data
        assertThat(opened.label()).isEqualTo("Clinical item");
        assertThat(portal.messages(p1, "pat1", null, 50).items()).anyMatch(x -> x.id().equals(m.id()) && x.items().size() == 1);
        // clinician triage with If-Match
        var tri = portal.triage(staff, m.id(), 0, new PortalInboxService.TriageInput("in_review", "urgent", "dr-p", null));
        assertThat(tri.triage().status()).isEqualTo("in_review");
        assertThat(tri.triage().version()).isEqualTo(1);
        assertThat(fail(() -> portal.triage(staff, m.id(), 0, new PortalInboxService.TriageInput("closed", "routine", null, null))).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> portal.triage(p1, m.id(), 1, new PortalInboxService.TriageInput("closed", "routine", null, null))).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void idempotencyDeleteForMeAndRetention() {
        var doc = ctx("dr-i", "clinician", "f1");
        var d = svc.create(doc, new ConversationInput("group", "Synthetic idem", "f1", null, null, null, members("rn-i")), key());
        String k = key();
        var a = svc.send(doc, d.conversation().id(), new SendInput("same", "routine", null, null, null), k);
        var b = svc.send(doc, d.conversation().id(), new SendInput("same", "routine", null, null, null), k);
        assertThat(b.message().id()).isEqualTo(a.message().id());
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput("different", "routine", null, null, null), k)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.send(doc, d.conversation().id(), new SendInput("no key", "routine", null, null, null), null)).kind()).isEqualTo(Kind.INVALID);
        var nurse = ctx("rn-i", "triage_nurse", "f1");
        svc.hide(nurse, a.message().id());
        assertThat(svc.messages(nurse, d.conversation().id(), null, null, 50).items()).isEmpty();
        assertThat(svc.messages(doc, d.conversation().id(), null, null, 50).items()).hasSize(1);   // hidden for the nurse only
        assertThat(new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select count(*) from patient_engagement.cm_message where id = ?", Integer.class, a.message().id())).isEqualTo(1);
        // the app role cannot hard-delete (retention / legal hold)
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> app.update("delete from patient_engagement.cm_message where id = ?", a.message().id())).rootCause().hasStackTraceContaining("permission denied");
    }

    @Test
    void rlsIsolatesTenants() {
        var doc = ctx("dr-r", "clinician", "f1");
        var d = svc.create(doc, new ConversationInput("group", "Synthetic rls", "f1", null, null, null, members("rn-r")), key());
        var foreign = ctxT("ten_m2", "dr-r", "clinician", "f1");
        assertThat(fail(() -> svc.conversation(foreign, d.conversation().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.conversations(foreign, null, 50).items()).isEmpty();
        // without a tenant context the app role sees nothing
        assertThat(app.queryForObject("select count(*) from patient_engagement.cm_conversation", Integer.class)).isZero();
    }

    @Test
    void httpRoleBeforeBodyFlagAndEtagPolling() throws Exception {
        TenantContextHolder.set(ctx("fhir-x", "fhir_partner", "f1"));
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations").contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"group\"}"))
                .andExpect(status().isForbidden());   // role refused before the body or the (missing) Idempotency-Key is used
        mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/conversations")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctxT("ten_m2", "dr-h", "clinician", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/conversations")).andExpect(status().isNotFound());   // flag off
        TenantContextHolder.set(ctx("dr-h", "clinician", "f1"));
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations").contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"group\",\"title\":\"Synthetic\",\"members\":[{\"actorId\":\"rn-h\",\"displayName\":\"RN\"}]}")).andExpect(status().isBadRequest());   // no Idempotency-Key
        var res = mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/conversations")).andExpect(status().isOk()).andExpect(header().exists("ETag")).andReturn();
        String etag = res.getResponse().getHeader("ETag");
        mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/conversations").header("If-None-Match", etag)).andExpect(status().isNotModified());
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/messages/nope/acknowledgements")).andExpect(status().isNotFound());
    }
}
