package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.worklist.WorklistController;
import com.opeshealth.outpatient_clinical.application.inbox.InboxRepository;
import com.opeshealth.outpatient_clinical.application.inbox.InboxService;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.worklist.WorklistRepository;
import com.opeshealth.outpatient_clinical.application.worklist.WorklistService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.LinkType;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.Status;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.inbox.JdbcInboxRepository;
import com.opeshealth.outpatient_clinical.infrastructure.messaging.WorklistChatBridge;
import com.opeshealth.outpatient_clinical.infrastructure.mobile.JdbcPractitionerReadModel;
import com.opeshealth.outpatient_clinical.infrastructure.worklist.JdbcWorklistRepository;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.*;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems.RefInput;
import com.opeshealth.patient_engagement.infrastructure.JdbcClinicalMessagingRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcSecureCommsRepository;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
 * Unified per-person worklist on real PostgreSQL as the NOBYPASSRLS app role: chat ack -> item (+ result ack when allowed), result-loop ack -> same item (dedupe),
 * the tenant setting, RBAC (own items only; a link is never a grant), idempotent complete with a single "worklist.item.completed" event, legacy inbox unchanged.
 * Synthetic data only.
 */
class WorklistTest {
    private static final String T = "ten_wl1", F = "f1", PAT = "wl-pat-1";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static PractitionerService practitioner;
    private static WorklistService worklist;
    private static ClinicalMessagingService chat;
    private static InboxService inbox;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(WorklistTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE wl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_wl1','W1'),('ten_wl2','W2')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_wl1','api.outpatient_clinical',true),('ten_wl1','api.secure_comms',true),"
                    + "('ten_wl1','api.diagnostics',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("wl_login", "postgres"), "wl_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var idem = new JdbcIdempotencyKeys(app);
        Clock clock = Clock.systemUTC();
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId() + "|" + details);
        worklist = new WorklistService(tx, new JdbcWorklistRepository(app), new OutboxOutpatientEvents(app), idem, audit, clock)
                .withAssignees((ctx, actor, fac) -> actor.startsWith("dr-"));
        practitioner = new PractitionerService(tx, new JdbcPractitionerReadModel(app), new OutboxOutpatientEvents(app), idem, audit, clock).withWorklist(worklist);
        worklist.withResultEntitlement(practitioner::entitled);
        // quotable lab results: the stand-in source reads the real lab_order row (clinician / triage_nurse may quote)
        QuotedItemSource lab = QuotedItemSource.of("lab_result", "Lab result", "api.diagnostics", (ctx, id) -> {
            if (ctx.roles().stream().noneMatch(Set.of("clinician", "triage_nurse")::contains)) throw new IllegalStateException("role");
            return new QuotedItemSource.Item(id, String.valueOf(owner.queryForObject("select version from diagnostics.lab_order where tenant_id = ? and id = ?", Long.class, T, id)), PAT, F, "Synthetic FBC", Map.of());
        }, null);
        MessagingPorts.StaffLookup staff = new MessagingPorts.StaffLookup() {
            public List<MessagingPorts.StaffEntry> search(TenantContext c, String q, String d, String t, int l) { return List.of(); }
            public Optional<MessagingPorts.StaffEntry> byActor(TenantContext c, String a) { return Optional.empty(); }
            public Optional<MessagingPorts.StaffEntry> messageable(TenantContext c, String a) {
                return a.matches("(dr|rn|ph)-[a-z0-9-]+") ? Optional.of(new MessagingPorts.StaffEntry(a, a, "staff", null, null, F)) : Optional.empty();
            }
        };
        com.opeshealth.patient_engagement.application.PatientDirectory engagementPatients = (ctx, id) ->
                PAT.equals(id) ? Optional.of(new PatientSummary(PAT, F, "DEMO-W1", "Synthetic Worklist", 40, "female", null, "en")) : Optional.empty();
        chat = new ClinicalMessagingService(tx, new JdbcClinicalMessagingRepository(app), new JdbcSecureCommsRepository(app), engagementPatients,
                new QuotedItems(List.of(lab), flags), idem, clock).withAudit(audit).withStaff(staff).withWorklist(WorklistChatBridge.of(worklist, practitioner));
        com.opeshealth.outpatient_clinical.application.PatientDirectory dir = (ctx, id) ->
                PAT.equals(id) ? Optional.of(new PatientSummary(PAT, F, "DEMO-W1", "Synthetic Worklist", 40, "female", null, "en")) : Optional.empty();
        inbox = new InboxService(tx, new JdbcInboxRepository(app), dir, new OutboxOutpatientEvents(app), idem, clock);
        mvc = MockMvcBuilders.standaloneSetup(new WorklistController(worklist, flags)).setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String actor, String role) { return new TenantContext(T, Set.of(F), actor, Set.of(role), false); }
    private static String key() { return UUID.randomUUID().toString(); }

    private static RlsTenantScopedTransactions tx;

    private static WorklistItem.Link link(WorklistService.Detail d, LinkType t) { return d.links().stream().filter(l -> l.type() == t).findFirst().orElseThrow(); }

    /** Codex P1: a chat ack of a message that quoted an OLDER order version must not acknowledge the current result. */
    @Test
    void chatAckOfAStaleQuotedVersionIsNotAResultAck() {
        var doc = ctx("dr-8", "clinician");
        setting(true);
        String lo = labOrder("dr-8");
        String msg = urgentMessage(lo, "dr-8");   // quotes order version 1
        owner.update("update diagnostics.lab_order set version = version + 1 where tenant_id = ? and id = ?", T, lo);   // the result is amended: version 2
        AckResult r = chat.acknowledgeWithWorklist(doc, msg);
        // the worklist item exists and links the chat message, but there is NO result acknowledgement (so the unacknowledged-result escalation continues)
        assertThat(r.worklistItemIds()).hasSize(1);
        assertThat(practitioner.acknowledgements(doc, lo)).isEmpty();
        var d = worklist.get(doc, r.worklistItemIds().get(0));
        assertThat(d.links()).extracting(WorklistItem.Link::type).containsExactly(LinkType.CHAT_MESSAGE);
        assertThat(AUDIT).noneMatch(a -> a.contains(lo) && a.contains("acknowledged via Health Chat"));
        // a message quoting the CURRENT version does count, and joins the same item
        String msg2 = urgentMessage(lo, "dr-8");
        assertThat(chat.acknowledgeWithWorklist(doc, msg2).worklistItemIds()).containsExactly(r.worklistItemIds().get(0));
        assertThat(practitioner.acknowledgements(doc, lo)).singleElement().satisfies(a -> assertThat(a.orderVersion()).isEqualTo(2));
        assertThat(link(worklist.get(doc, r.worklistItemIds().get(0)), LinkType.RESULT_ACK)).isNotNull();
        // direct calls: an unknown / missing quoted version is never a result ack
        String lo2 = labOrder("dr-8");
        assertThat(practitioner.acknowledgeFromChat(doc, lo2, "m", null)).isEmpty();
        assertThat(practitioner.acknowledgeFromChat(doc, lo2, "m", "7")).isEmpty();
        assertThat(practitioner.acknowledgeFromChat(doc, lo2, "m", "1")).isPresent();
    }

    /** Codex P2: the dedupe keeps the higher of the existing and the incoming priority, and never lowers it. */
    @Test
    void anExistingOpenItemTakesTheHigherPriority() {
        var doc = ctx("dr-9", "clinician");
        setting(true);
        // routine result-loop item, then an URGENT chat about the same result: the one item becomes high
        String lo = labOrder("dr-9");
        practitioner.acknowledge(doc, lo, "1", key(), null);
        var open = worklist.mine(doc, new WorklistRepository.Filter(Set.of(), null, null, null, null, null), null, 50).items().stream().filter(i -> lo.equals(i.sourceId())).findFirst().orElseThrow();
        assertThat(open.priority()).isEqualTo(InboxTask.Priority.ROUTINE);
        String same = chat.acknowledgeWithWorklist(doc, urgentMessage(lo, "dr-9")).worklistItemIds().get(0);
        assertThat(same).isEqualTo(open.id());
        assertThat(worklist.get(doc, same).item().priority()).isEqualTo(InboxTask.Priority.HIGH);
        // a later routine reference never lowers it; a critical one raises it again
        var up = new WorklistService.Upsert(F, PAT, WorklistItem.SourceType.LAB_RESULT, lo, "1", WorklistItem.Origin.RESULT_LOOP, InboxTask.Priority.ROUTINE, null, null, null, null);
        assertThat(worklist.upsert(doc, up).priority()).isEqualTo(InboxTask.Priority.HIGH);
        assertThat(worklist.upsert(doc, new WorklistService.Upsert(F, PAT, WorklistItem.SourceType.LAB_RESULT, lo, "1", WorklistItem.Origin.RESULT_LOOP, InboxTask.Priority.CRITICAL, null, null, null, null))
                .priority()).isEqualTo(InboxTask.Priority.CRITICAL);
        assertThat(worklist.upsert(doc, up).id()).isEqualTo(open.id());
        assertThat(worklist.get(doc, open.id()).item().priority()).isEqualTo(InboxTask.Priority.CRITICAL);
        assertThat(worklist.upsert(doc, new WorklistService.Upsert(F, PAT, WorklistItem.SourceType.LAB_RESULT, lo, "1", WorklistItem.Origin.RESULT_LOOP, null, null, null, null, null))
                .priority()).isEqualTo(InboxTask.Priority.CRITICAL);
    }

    /** Codex P2: a reassignment target must hold a worklist-eligible clinical role at the item's facility; being messageable (a cashier is) is not enough. */
    @Test
    void reassignmentTargetsNeedAWorklistRoleAtTheFacility() {
        var admin = ctx("adm-1", "admin");
        String[][] staff = {{"e-doc", "dr-20", "Senior Clinician", null, F}, {"e-cash", "cash-20", "Billing & Cashier", null, F}, {"e-hr", "hr-20", "Billing & Cashier", "hr_payroll", F},
                {"e-nurse", "rn-20", "Ward Matron", null, F}, {"e-lab", "lab-20", "Lab Scientist", null, F}, {"e-far", "dr-21", "Senior Clinician", null, "fac-elsewhere"}};
        for (String[] e : staff) tx.execute(admin, () -> {
            app.update("insert into workforce.staff_employee (tenant_id, id, facility_id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, hire_date,"
                    + " phone, email, status, annual_leave_days_remaining, created_by_actor, created_at, staff_role_code) values (?,?,?,?,?,?,'clinician','Pharmacy','Permanent (CDI)','L','2020-01-01','p','a@b.cd','active',0,'seed',now(),?)",
                    T, e[0], e[4], "EMP-" + e[0], "Synthetic " + e[0], e[2], e[3]);
            return app.update("insert into workforce.employee_login_link (tenant_id, employee_id, subject_id, linked_at, linked_by) values (?,?,?,now(),'seed')", T, e[0], e[1]);
        });
        var dir = new com.opeshealth.workforce.application.StaffDirectory(new com.opeshealth.workforce.infrastructure.JdbcStaffDirectoryReads(app));
        var eligible = com.opeshealth.outpatient_clinical.infrastructure.worklist.WorklistConfig.assignees(dir);
        var doc = ctx("dr-19", "clinician");
        java.util.function.Function<String, Boolean> at = actor -> tx.execute(doc, () -> eligible.eligible(doc, actor, F));
        assertThat(at.apply("dr-20")).isTrue();
        assertThat(at.apply("rn-20")).isTrue();
        assertThat(at.apply("lab-20")).isTrue();
        assertThat(at.apply("cash-20")).isFalse();   // messageable, but cannot open a worklist item
        assertThat(at.apply("hr-20")).isFalse();
        assertThat(at.apply("dr-21")).isFalse();     // clinician, but at another facility
        assertThat(at.apply("nobody")).isFalse();
        assertThat(tx.execute(doc, () -> dir.messageableSubject(T, "cash-20", Set.of(F), false)).isPresent()).isTrue();   // the old check would have let the cashier through
        // end to end: a (non-result) item cannot be handed to the cashier, and can be handed to the nurse
        var svc = new WorklistService(tx, new JdbcWorklistRepository(app), new OutboxOutpatientEvents(app), new JdbcIdempotencyKeys(app), (c, f, a, i, d) -> { }, Clock.systemUTC()).withAssignees(eligible);
        var item = svc.upsert(doc, new WorklistService.Upsert(F, PAT, WorklistItem.SourceType.TASK, "task-" + UUID.randomUUID(), null, WorklistItem.Origin.CHAT, InboxTask.Priority.ROUTINE, null, null, null, null));
        assertThat(fail(() -> svc.reassign(doc, item.id(), "cash-20", String.valueOf(item.version()), key()))).isEqualTo(Kind.UNPROCESSABLE);
        assertThat(svc.reassign(doc, item.id(), "rn-20", String.valueOf(item.version()), key()).assignee()).isEqualTo("rn-20");
        assertThat(svc.get(ctx("rn-20", "triage_nurse"), item.id()).item().id()).isEqualTo(item.id());
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    /** A completed lab result ordered by {@code orderedBy}. */
    private static String labOrder(String orderedBy) {
        String id = "wl-lo-" + UUID.randomUUID().toString().substring(0, 8);
        owner.update("INSERT INTO diagnostics.lab_order (tenant_id,id,facility_id,accession_number,patient_id,patient_name,clinic_number,test_category,test_name,specimen_type,specimen_status,urgency,"
                + "requested_by,requested_by_actor,requested_at,completed_at,status,verified_by_actor,has_critical) VALUES (?,?,?,?,?,'n','c','hematology','FBC','blood','completed','routine','d',?,now(),now(),'completed','v',false)",
                T, id, F, "A-" + id, PAT, orderedBy);
        return id;
    }

    /** A nurse sends an urgent message quoting {@code labId} (or plain text when null) into a patient conversation with {@code members}. */
    private static String urgentMessage(String labId, String... members) {
        var nurse = ctx("rn-1", "triage_nurse");
        var conv = chat.create(nurse, new ConversationInput("group", "Synthetic ward", F, PAT, null, null,
                java.util.Arrays.stream(members).map(m -> new MemberInput(m, m)).toList()), key());
        var m = chat.send(nurse, conv.conversation().id(), new SendInput("Synthetic: please review", "urgent", null, null,
                labId == null ? null : List.of(new RefInput("lab_result", labId)), "result_review", null), key());   // feat/audit-trail: a patient conversation needs a purpose
        return m.message().id();
    }

    private static void setting(boolean counts) {
        var admin = ctx("adm-1", "admin");
        int v = chat.settings(admin).version();
        chat.putSettings(admin, v, null, null, counts);
    }

    private static long outbox(String itemId, String type) {
        return owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and aggregate_id = ? and event_type = ?", Long.class, T, itemId, type);
    }

    @Test
    void chatAckWritesTheResultAckAndTheSettingOffPreventsIt() {
        var doc = ctx("dr-1", "clinician");
        setting(true);
        String lo = labOrder("dr-1");
        String msg = urgentMessage(lo, "dr-1");
        AckResult r = chat.acknowledgeWithWorklist(doc, msg);
        assertThat(r.worklistItemIds()).hasSize(1);
        assertThat(practitioner.acknowledgements(doc, lo)).singleElement().satisfies(a -> assertThat(a.acknowledgedBy()).isEqualTo("dr-1"));
        var d = worklist.get(doc, r.worklistItemIds().get(0));
        assertThat(d.item().status()).isEqualTo(Status.TODO);
        assertThat(d.item().chatMessageId()).isEqualTo(msg);
        assertThat(d.item().acknowledgedBy()).isEqualTo("dr-1");
        assertThat(d.links()).extracting(WorklistItem.Link::type).containsExactlyInAnyOrder(LinkType.RESULT_ACK, LinkType.CHAT_MESSAGE);
        // acknowledging again joins the same item
        assertThat(chat.acknowledgeWithWorklist(doc, msg).worklistItemIds()).containsExactly(r.worklistItemIds().get(0));

        // setting off: the chat ack creates the item but NOT the result acknowledgement
        setting(false);
        String lo2 = labOrder("dr-1");
        AckResult r2 = chat.acknowledgeWithWorklist(doc, urgentMessage(lo2, "dr-1"));
        assertThat(r2.worklistItemIds()).hasSize(1);
        assertThat(practitioner.acknowledgements(doc, lo2)).isEmpty();
        setting(true);

        // an unentitled clinician (did not order, no cover) gets an item but no result acknowledgement
        String lo3 = labOrder("dr-1");
        var other = ctx("dr-2", "clinician");
        assertThat(chat.acknowledgeWithWorklist(other, urgentMessage(lo3, "dr-2")).worklistItemIds()).hasSize(1);
        assertThat(practitioner.acknowledgements(doc, lo3)).isEmpty();

        // FYI / plain message: no item
        assertThat(chat.acknowledgeWithWorklist(doc, urgentMessage(null, "dr-1")).worklistItemIds()).isEmpty();
    }

    @Test
    void sameResultViaChatAndResultLoopIsOneItem() {
        var doc = ctx("dr-3", "clinician");
        setting(false);   // the chat ack alone does not acknowledge the result, so the result loop can
        String lo = labOrder("dr-3");
        String itemId = chat.acknowledgeWithWorklist(doc, urgentMessage(lo, "dr-3")).worklistItemIds().get(0);
        setting(true);
        practitioner.acknowledge(doc, lo, "1", key(), null);
        var mine = worklist.mine(doc, new WorklistRepository.Filter(Set.of(), null, null, null, null, null), null, 50);
        assertThat(mine.items()).filteredOn(i -> lo.equals(i.sourceId())).singleElement().satisfies(i -> assertThat(i.id()).isEqualTo(itemId));
        assertThat(worklist.get(doc, itemId).links()).extracting(WorklistItem.Link::type).containsExactlyInAnyOrder(LinkType.CHAT_MESSAGE, LinkType.RESULT_ACK);

        // result loop first, then chat: still one item
        String lo2 = labOrder("dr-3");
        practitioner.acknowledge(doc, lo2, "1", key(), null);
        String fromChat = chat.acknowledgeWithWorklist(doc, urgentMessage(lo2, "dr-3")).worklistItemIds().get(0);
        assertThat(worklist.mine(doc, new WorklistRepository.Filter(Set.of(), null, null, null, null, null), null, 50).items())
                .filteredOn(i -> lo2.equals(i.sourceId())).singleElement().satisfies(i -> assertThat(i.id()).isEqualTo(fromChat));
    }

    @Test
    void rbacOwnItemsOnlyAndALinkIsNotAGrant() throws Exception {
        var doc = ctx("dr-4", "clinician");
        String lo = labOrder("dr-4");
        String itemId = chat.acknowledgeWithWorklist(doc, urgentMessage(lo, "dr-4", "ph-1")).worklistItemIds().get(0);
        // another user's item is invisible (404, no leak), and absent from their list
        var other = ctx("dr-5", "clinician");
        assertThat(fail(() -> worklist.get(other, itemId))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> worklist.complete(other, itemId, "1", key(), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(worklist.mine(other, new WorklistRepository.Filter(Set.of(), null, null, null, null, null), null, 50).items()).noneMatch(i -> i.id().equals(itemId));
        // cashier: no worklist at all
        assertThat(fail(() -> worklist.mine(ctx("cash-1", "cashier"), new WorklistRepository.Filter(Set.of(), null, null, null, null, null), null, 50))).isEqualTo(Kind.FORBIDDEN);
        // a pharmacist acknowledging the same chat gets their own item linking to the lab result ...
        var ph = ctx("ph-1", "pharmacist");
        String phMsg = urgentMessage(lo, "ph-1");
        String phItem = chat.acknowledgeWithWorklist(ph, phMsg).worklistItemIds().get(0);
        var d = worklist.get(ph, phItem);
        assertThat(d.item().sourceId()).isEqualTo(lo);
        assertThat(practitioner.acknowledgements(doc, lo)).noneMatch(a -> a.acknowledgedBy().equals("ph-1"));   // not entitled: no result ack
        // ... but the source itself still refuses them (403 at the source)
        assertThat(fail(() -> practitioner.acknowledgements(ph, lo))).isEqualTo(Kind.FORBIDDEN);
        TenantContextHolder.set(ph);
        mvc.perform(get("/api/v1/outpatient-clinical/worklist/mine/" + phItem)).andExpect(status().isOk())
                .andExpect(jsonPath("$.source.href").value("/api/v1/outpatient-clinical/lab-results/" + lo + "/loop"))
                .andExpect(jsonPath("$.chat.messageId").value(phMsg));
        // role before body: a cashier with a malformed body is refused, not parsed
        TenantContextHolder.set(ctx("cash-1", "cashier"));
        mvc.perform(post("/api/v1/outpatient-clinical/worklist/mine/x/complete").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        // reassign: only to an eligible, entitled clinician; audited
        assertThat(fail(() -> worklist.reassign(doc, itemId, "rn-9", "1", key()))).isIn(Kind.UNPROCESSABLE, Kind.VERSION_CONFLICT);
        long v = worklist.get(doc, itemId).item().version();
        assertThat(fail(() -> worklist.reassign(doc, itemId, "dr-5", String.valueOf(v), key()))).isEqualTo(Kind.UNPROCESSABLE);   // not entitled to this result
    }

    @Test
    void completeIsIdempotentAndEmitsTheChatClosedEventOnce() {
        var doc = ctx("dr-6", "clinician");
        String lo = labOrder("dr-6");
        String itemId = chat.acknowledgeWithWorklist(doc, urgentMessage(lo, "dr-6")).worklistItemIds().get(0);
        long v = worklist.get(doc, itemId).item().version();
        var started = worklist.start(doc, itemId, String.valueOf(v));
        assertThat(started.status()).isEqualTo(Status.IN_PROGRESS);
        assertThat(worklist.start(doc, itemId, "999").status()).isEqualTo(Status.IN_PROGRESS);   // already started: unchanged
        assertThat(fail(() -> worklist.complete(doc, itemId, String.valueOf(started.version()), null, null))).isEqualTo(Kind.INVALID);   // Idempotency-Key required
        String k = key();
        var done = worklist.complete(doc, itemId, String.valueOf(started.version()), k, "Synthetic: reviewed, no action");
        assertThat(done.status()).isEqualTo(Status.DONE);
        assertThat(done.completedBy()).isEqualTo("dr-6");
        assertThat(worklist.complete(doc, itemId, String.valueOf(started.version()), k, "Synthetic: reviewed, no action").version()).isEqualTo(done.version());   // replay
        assertThat(fail(() -> worklist.complete(doc, itemId, "1", k, "different"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(worklist.complete(doc, itemId, "1", key(), null).version()).isEqualTo(done.version());   // already DONE: idempotent
        assertThat(outbox(itemId, "worklist.item.completed")).isEqualTo(1);
        String payload = owner.queryForObject("select payload::text from platform.outbox_events where aggregate_id = ? and event_type = 'worklist.item.completed'", String.class, itemId);
        assertThat(payload).contains("\"assignee\": \"dr-6\"").contains("\"status\": \"done\"").contains("chatMessageIds").contains(PAT);
        assertThat(AUDIT).anyMatch(a -> a.contains(itemId) && a.contains("WORKLIST_COMPLETE"));
        assertThat(AUDIT).anyMatch(a -> a.contains(itemId) && a.contains("WORKLIST_START"));
        // the legacy inbox view of the same row reads as signed
        assertThat(inbox.get(doc, itemId).status()).isEqualTo(InboxTask.Status.SIGNED);
        // a new acknowledgement of the same source after DONE opens a fresh item (history kept)
        var after = worklist.mine(doc, new WorklistRepository.Filter(Set.of(Status.DONE), null, null, null, null, null), null, 50);
        assertThat(after.items()).extracting(WorklistItem::id).contains(itemId);
    }

    @Test
    void legacyInboxBehaviourIsUnchanged() {
        var doc = ctx("dr-7", "clinician");
        var t = inbox.create(doc, new InboxService.CreateInput(PAT, InboxTask.TaskType.RESULT_SIGN_OFF, InboxTask.Priority.HIGH, "dr-7", null, "Synthetic sign-off", "Signature synthétique"), key());
        assertThat(t.status()).isEqualTo(InboxTask.Status.PENDING);
        // the same row shows on the worklist as TODO (manual origin, no source)
        var w = worklist.get(doc, t.id()).item();
        assertThat(w.status()).isEqualTo(Status.TODO);
        assertThat(w.origin()).isEqualTo(WorklistItem.Origin.MANUAL);
        var signed = inbox.sign(doc, t.id(), t.version());
        assertThat(signed.status()).isEqualTo(InboxTask.Status.SIGNED);
        assertThat(fail(() -> inbox.sign(doc, t.id(), signed.version()))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(inbox.list(doc, new InboxRepository.Filter(null, "dr-7", InboxTask.Status.SIGNED, null), null, 50).items()).extracting(InboxTask::id).contains(t.id());
        assertThat(worklist.get(doc, t.id()).item().status()).isEqualTo(Status.DONE);
        assertThat(worklist.get(doc, t.id()).item().completedBy()).isEqualTo("dr-7");
        // tenant isolation: another tenant sees nothing
        assertThat(fail(() -> worklist.get(new TenantContext("ten_wl2", Set.of("*"), "dr-7", Set.of("clinician"), false), t.id()))).isEqualTo(Kind.NOT_FOUND);
    }
}
