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
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentService;
import com.opeshealth.patient_engagement.application.messaging.ChatFileDisclosureRecorder;
import com.opeshealth.patient_engagement.application.messaging.ChatFileSanitizer;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.ConversationInput;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.MemberInput;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.SendInput;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.patient_engagement.infrastructure.JdbcChatAttachmentRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcChatDisclosures;
import com.opeshealth.patient_engagement.infrastructure.JdbcClinicalMessagingRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcSecureCommsRepository;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Health Chat file attachments on real PostgreSQL as the NOBYPASSRLS app role: type and size rejection, EXIF stripped (and orientation applied), only members
 * upload, non-members and removed members get 404, history visibility, own-unsent-only, share policy, audit + disclosure entries, RLS isolation,
 * role-before-body and response headers over HTTP.
 */
class ChatAttachmentTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static ClinicalMessagingService svc;
    private static ChatAttachmentService files;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new CopyOnWriteArrayList<>();
    private static final List<String> DISCLOSED = new CopyOnWriteArrayList<>();
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(Instant.parse("2026-11-21T10:00:00Z"));

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ChatAttachmentTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE att_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a1','A1'), ('ten_a2','A2')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_a1','api.secure_comms',true), ('ten_a2','api.secure_comms',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("att_login", "postgres"), "att_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        AuditRecorder rec = (ctx, fac, action, entity, details) -> AUDITED.add(ctx.actorId() + "|" + action + "|" + entity + "|" + details);
        MessagingPorts.StaffLookup staff = new MessagingPorts.StaffLookup() {
            public List<MessagingPorts.StaffEntry> search(TenantContext c, String q, String d, String t, int l) { return List.of(); }
            public Optional<MessagingPorts.StaffEntry> byActor(TenantContext c, String a) { return Optional.empty(); }
            public Optional<MessagingPorts.StaffEntry> messageable(TenantContext c, String a) { return Optional.of(new MessagingPorts.StaffEntry(a, a + " (synthetic)", "staff", null, null, null)); }
        };
        com.opeshealth.patient_engagement.application.PatientDirectory patients = (ctx, id) -> Optional.ofNullable(
                "pat1".equals(id) ? new PatientSummary("pat1", "f1", "DEMO-1", "Synthetic One", 40, "female", null, "fr")
                        : "pat2".equals(id) ? new PatientSummary("pat2", "f1", "DEMO-2", "Synthetic Two", 52, "male", null, "fr") : null);
        Clock clock = new Clock() {
            public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public Instant instant() { return NOW.get(); }
        };
        files = new ChatAttachmentService(tx, new JdbcClinicalMessagingRepository(app), new JdbcChatAttachmentRepository(app), new JdbcIdempotencyKeys(app), clock)
                .withAudit(rec);
        var recorder = new ChatFileDisclosureRecorder(new JdbcChatDisclosures(app), clock);   // the production wiring (#356 disclosure log)
        files.withDisclosure((ctx, f, how, purpose) -> { DISCLOSED.add(ctx.actorId() + "|" + f.patientId() + "|" + f.id() + "|" + how); recorder.disclosed(ctx, f, how, purpose); });
        svc = new ClinicalMessagingService(tx, new JdbcClinicalMessagingRepository(app), new JdbcSecureCommsRepository(app), patients, new QuotedItems(List.of(), flags),
                new JdbcIdempotencyKeys(app), clock).withAudit(rec).withStaff(staff).withAttachments(files).withDisclosures(new JdbcChatDisclosures(app));
        mvc = MockMvcBuilders.standaloneSetup(new ClinicalMessagingController(svc, flags, files)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String actor, String role) { return new TenantContext("ten_a1", Set.of("f1"), actor, Set.of(role), false); }
    private static String key() { return java.util.UUID.randomUUID().toString(); }
    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }
    private static List<MemberInput> members(String... a) { return java.util.Arrays.stream(a).map(x -> new MemberInput(x, x + " (synthetic)")).toList(); }
    private static String group(TenantContext who, String... others) {
        return svc.create(who, new ConversationInput("group", "Synthetic group", "f1", null, null, null, members(others)), key()).conversation().id();
    }

    /** A small synthetic JPEG with an EXIF APP1 block (orientation 6 = rotate 90 CW, plus a fake GPS marker string). */
    static byte[] jpegWithExif(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpeg", bos);
        byte[] plain = bos.toByteArray();
        byte[] tiff = {'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0};
        byte[] marker = "GPSSYNTHETIC".getBytes();
        ByteArrayOutputStream app1 = new ByteArrayOutputStream();
        app1.write(new byte[] {'E', 'x', 'i', 'f', 0, 0});
        app1.write(tiff);
        app1.write(marker);
        byte[] seg = app1.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2);
        out.write(0xff); out.write(0xe1); out.write((seg.length + 2) >> 8); out.write((seg.length + 2) & 0xff);
        out.write(seg);
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }
    static byte[] png(int w, int h) throws Exception { ByteArrayOutputStream b = new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB), "png", b); return b.toByteArray(); }
    static final byte[] PDF = "%PDF-1.4\n% synthetic\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".getBytes();
    static boolean contains(byte[] hay, byte[] needle) { outer: for (int i = 0; i + needle.length <= hay.length; i++) { for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer; return true; } return false; }

    @Test
    void imagesAreReencodedExifStrippedOrientedAndThumbnailed() throws Exception {
        byte[] in = jpegWithExif(40, 20);
        assertThat(contains(in, "GPSSYNTHETIC".getBytes())).isTrue();
        var doc = ctx("dr-1", "clinician");
        String c = group(doc, "rn-1");
        var v = files.upload(doc, c, "image/jpeg", "../../etc/IMG 0001.jpeg", in, key());
        assertThat(v.meta().fileName()).isEqualTo("IMG 0001.jpg");
        assertThat(v.meta().width()).isEqualTo(20);   // EXIF orientation 6 applied: 40x20 -> 20x40
        assertThat(v.meta().height()).isEqualTo(40);
        assertThat(v.meta().uploaderActor()).isEqualTo("dr-1");
        byte[] stored = files.content(doc, v.meta().id(), false).bytes();
        assertThat(contains(stored, "Exif".getBytes())).isFalse();
        assertThat(contains(stored, "GPSSYNTHETIC".getBytes())).isFalse();
        assertThat(files.thumbnail(doc, v.meta().id()).bytes()).isNotEmpty();
        assertThat(AUDITED).anyMatch(a -> a.startsWith("dr-1|IMPORT_DATA|" + v.meta().id()));
    }

    @Test
    void typeAndSizeAreRejected() throws Exception {
        var doc = ctx("dr-2", "clinician");
        String c = group(doc, "rn-2");
        assertThat(fail(() -> files.upload(doc, c, "image/png", "x.png", PDF, key())).kind()).isEqualTo(Kind.UNSUPPORTED_MEDIA_TYPE);       // magic mismatch
        assertThat(fail(() -> files.upload(doc, c, "text/html", "x.html", "<script>".getBytes(), key())).kind()).isEqualTo(Kind.UNSUPPORTED_MEDIA_TYPE);
        byte[] heic = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0};
        assertThat(fail(() -> files.upload(doc, c, "image/jpeg", "x.heic", heic, key())).getMessage()).contains("HEIC");
        byte[] big = new byte[ChatAttachmentService.DEFAULT_MAX_BYTES + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        assertThat(fail(() -> files.upload(doc, c, "application/pdf", "big.pdf", big, key())).kind()).isEqualTo(Kind.PAYLOAD_TOO_LARGE);
        // tenant policy: documents off -> PDF refused; smaller cap applies
        var admin = ctx("adm-2", "admin");
        var p = files.putPolicy(admin, files.policy(admin).version(), 200 * 1024, true, false, 3, null, null);
        assertThat(fail(() -> files.upload(doc, c, "application/pdf", "a.pdf", PDF, key())).kind()).isEqualTo(Kind.UNSUPPORTED_MEDIA_TYPE);
        assertThat(fail(() -> files.putPolicy(doc, p.version(), null, true, true, null, null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> files.putPolicy(admin, p.version(), 1, null, null, null, null, null)).kind()).isEqualTo(Kind.INVALID);
        files.putPolicy(admin, p.version(), ChatAttachmentService.DEFAULT_MAX_BYTES, true, true, 5, false, false);
        assertThat(files.upload(doc, c, "application/pdf", "a.pdf", PDF, key()).meta().kind()).isEqualTo("document");
        assertThat(ChatFileSanitizer.fileName("", "application/pdf")).isEqualTo("document.pdf");
    }

    @Test
    void onlyMembersUploadAndReadAndRemovedMembersLoseAccess() throws Exception {
        var doc = ctx("dr-3", "clinician");
        var nurse = ctx("rn-3", "triage_nurse");
        String c = group(doc, "rn-3");
        assertThat(fail(() -> files.upload(ctx("dr-out", "clinician"), c, "image/png", "p.png", uncheckedPng(), key())).kind()).isEqualTo(Kind.NOT_FOUND);
        var up = files.upload(doc, c, "image/png", "p.png", png(10, 10), key());
        String id = up.meta().id();
        // unsent: only the uploader
        assertThat(fail(() -> files.meta(nurse, id)).kind()).isEqualTo(Kind.NOT_FOUND);
        // someone else cannot send my upload
        assertThat(fail(() -> svc.send(nurse, c, new SendInput(null, "routine", null, null, null, List.of(id)), key())).kind()).isEqualTo(Kind.INVALID);
        var sent = svc.send(doc, c, new SendInput(null, "routine", null, null, null, List.of(id)), key());   // a file-only message
        assertThat(sent.attachments()).singleElement().satisfies(a -> assertThat(a.meta().messageId()).isEqualTo(sent.message().id()));
        assertThat(fail(() -> svc.send(doc, c, new SendInput("again", "routine", null, null, null, List.of(id)), key())).kind()).isEqualTo(Kind.INVALID);   // sent once
        assertThat(files.content(nurse, id, false).bytes()).isNotEmpty();
        assertThat(svc.messages(nurse, c, null, null, 50).items().get(0).attachments()).hasSize(1);
        assertThat(fail(() -> files.content(ctx("dr-out", "clinician"), id, false)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> files.thumbnail(ctx("dr-out", "clinician"), id)).kind()).isEqualTo(Kind.NOT_FOUND);
        // removal (no removal endpoint exists on main; simulated as the table owner): access is re-checked at read time, so it ends immediately
        owner.update("delete from patient_engagement.cm_member where tenant_id = 'ten_a1' and conversation_id = ? and actor_id = 'rn-3'", c);
        assertThat(fail(() -> files.content(nurse, id, false)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> files.meta(nurse, id)).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    private static byte[] uncheckedPng() { try { return png(4, 4); } catch (Exception e) { throw new IllegalStateException(e); } }

    @Test
    void historyVisibilityIsRespected() throws Exception {
        var doc = ctx("dr-4", "clinician");
        String c = group(doc, "rn-4");
        var before = files.upload(doc, c, "application/pdf", "before.pdf", PDF, key());
        var conv = svc.send(doc, c, new SendInput("synthetic earlier file", "routine", null, null, null, List.of(before.meta().id())), key());
        NOW.set(NOW.get().plusSeconds(60));
        int version = svc.conversation(doc, c).conversation().version();
        svc.addMembers(doc, c, version, members("rn-late"), false);   // invited without history
        assertThat(fail(() -> files.content(ctx("rn-late", "triage_nurse"), before.meta().id(), false)).kind()).isEqualTo(Kind.NOT_FOUND);
        NOW.set(NOW.get().plusSeconds(60));
        var after = files.upload(doc, c, "application/pdf", "after.pdf", PDF, key());
        svc.send(doc, c, new SendInput(null, "routine", null, null, null, List.of(after.meta().id())), key());
        assertThat(files.content(ctx("rn-late", "triage_nurse"), after.meta().id(), false).bytes()).isEqualTo(PDF);
        assertThat(conv.attachments()).hasSize(1);
    }

    @Test
    void patientChatViewsAreAuditedAndDisclosedAndShareFollowsPolicy() throws Exception {
        var doc = ctx("dr-5", "clinician");
        var nurse = ctx("rn-5", "triage_nurse");
        String c = svc.create(doc, new ConversationInput("care_team", null, null, "pat1", null, null, members("rn-5")), key()).conversation().id();
        var up = files.upload(doc, c, "application/pdf", "Synthetic report.pdf", PDF, key());
        svc.send(doc, c, new SendInput(null, "routine", null, null, null, "consult", null, List.of(up.meta().id())), key());
        assertThat(files.meta(nurse, up.meta().id()).canShare()).isFalse();
        assertThat(fail(() -> files.content(nurse, up.meta().id(), true)).kind()).isEqualTo(Kind.FORBIDDEN);   // default: no external share of patient data
        files.content(nurse, up.meta().id(), false);
        assertThat(AUDITED).anyMatch(a -> a.startsWith("rn-5|EXPORT_DATA|" + up.meta().id()) && a.contains("viewed") && a.contains("pat1"));
        assertThat(AUDITED).anyMatch(a -> a.startsWith("rn-5|EXPORT_DATA|" + up.meta().id()) && a.contains("Refused"));
        assertThat(DISCLOSED).contains("rn-5|pat1|" + up.meta().id() + "|viewed");
        var admin = ctx("adm-5", "admin");
        var p = files.policy(admin);
        files.putPolicy(admin, p.version(), null, null, null, null, true, null);
        assertThat(files.content(nurse, up.meta().id(), true).disposition()).isEqualTo("attachment");
        assertThat(DISCLOSED).contains("rn-5|pat1|" + up.meta().id() + "|downloaded");
        files.putPolicy(admin, p.version() + 1, null, null, null, null, false, null);
    }

    @Test
    void patientChatFileViewWritesOneDisclosureRowAndRefusedCallersWriteNone() throws Exception {
        var doc = ctx("dr-8", "clinician");
        var nurse = ctx("rn-8", "triage_nurse");
        String c = svc.create(doc, new ConversationInput("care_team", null, null, "pat2", null, null, members("rn-8")), key()).conversation().id();
        var up = files.upload(doc, c, "application/pdf", "Synthetic scan.pdf", PDF, key());
        var sent = svc.send(doc, c, new SendInput(null, "routine", null, null, null, "result_review", null, List.of(up.meta().id())), key());   // file-only, with purpose
        String id = up.meta().id();
        String rows = "select count(*) from patient_engagement.chat_disclosure where item_id = ?";
        assertThat(owner.queryForObject(rows, Integer.class, id)).isZero();
        // a role outside Health Chat: 403 before anything is read, no row
        assertThat(fail(() -> files.content(ctx("pt-8", "patient"), id, false)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> files.content(ctx("cs-8", "cashier"), id, true)).kind()).isEqualTo(Kind.FORBIDDEN);
        // a staff member who is not in the conversation: refused (404, no existence leak), no row
        assertThat(fail(() -> files.content(ctx("dr-out8", "clinician"), id, false)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject(rows, Integer.class, id)).isZero();
        // the uploader opening their own file is not a disclosure
        files.content(doc, id, false);
        assertThat(owner.queryForObject(rows, Integer.class, id)).isZero();
        // a member's view: exactly one row (who, patient, conversation, message, file, purpose the file was shared under, time)
        NOW.set(NOW.get().plusSeconds(30));
        Instant viewedAt = NOW.get();
        files.content(nurse, id, false);
        var r = owner.queryForMap("select * from patient_engagement.chat_disclosure where item_id = ?", id);
        assertThat(r.get("recipient_actor")).isEqualTo("rn-8");
        assertThat(r.get("recipient_role")).isEqualTo("triage_nurse");
        assertThat(r.get("discloser_actor")).isEqualTo("dr-8");
        assertThat(r.get("patient_id")).isEqualTo("pat2");
        assertThat(r.get("conversation_id")).isEqualTo(c);
        assertThat(r.get("message_id")).isEqualTo(sent.message().id());
        assertThat(r.get("facility_id")).isEqualTo("f1");
        assertThat(r.get("item_type")).isEqualTo(ChatFileDisclosureRecorder.VIEWED);
        assertThat(r.get("purpose_code")).isEqualTo("result_review");
        assertThat(((java.sql.Timestamp) r.get("shared_at")).toInstant()).isEqualTo(viewedAt);
        assertThat(((java.sql.Timestamp) r.get("first_viewed_at")).toInstant()).isEqualTo(viewedAt);
        // a repeat view is audited again but the append-only log keeps one row per viewer per file per access kind
        files.content(nurse, id, false);
        assertThat(owner.queryForObject(rows, Integer.class, id)).isEqualTo(1);
        // it sits next to the message's share row (the reporting API reads both)
        assertThat(owner.queryForList("select item_type from patient_engagement.chat_disclosure where message_id = ? order by item_type", String.class, sent.message().id()))
                .containsExactly(ChatFileDisclosureRecorder.VIEWED, "conversation_context");
    }

    @Test
    void idempotentUploadAndRls() throws Exception {
        var doc = ctx("dr-6", "clinician");
        String c = group(doc, "rn-6");
        String k = key();
        var a = files.upload(doc, c, "application/pdf", "a.pdf", PDF, k);
        var b = files.upload(doc, c, "application/pdf", "a.pdf", PDF, k);
        assertThat(b.meta().id()).isEqualTo(a.meta().id());
        assertThat(fail(() -> files.upload(doc, c, "application/pdf", "other.pdf", PDF, k)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        // another tenant sees nothing (forced RLS + tenant filter)
        var other = new TenantContext("ten_a2", Set.of("f1"), "dr-6", Set.of("clinician"), false);
        assertThat(fail(() -> files.meta(other, a.meta().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        Integer visible = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(other,
                () -> app.queryForObject("select count(*) from patient_engagement.cm_attachment", Integer.class));
        assertThat(visible).isZero();
        // no DELETE grant
        assertThat(app.queryForObject("select has_table_privilege('opes_app', 'patient_engagement.cm_attachment', 'DELETE')", Boolean.class)).isFalse();
    }

    @Test
    void httpRoleBeforeBodyAndHeaders() throws Exception {
        var doc = ctx("dr-7", "clinician");
        String c = group(doc, "rn-7");
        TenantContextHolder.set(new TenantContext("ten_a1", Set.of("f1"), "pt-7", Set.of("patient"), false));
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations/" + c + "/attachments").contentType("application/pdf").content(PDF))
                .andExpect(status().isForbidden());
        TenantContextHolder.set(doc);
        mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/attachment-policy")).andExpect(status().isOk());
        var res = mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations/" + c + "/attachments").contentType("application/pdf")
                .header("Idempotency-Key", key()).header("X-File-Name", "Synthetic%20r%C3%A9sum%C3%A9.pdf").content(PDF)).andExpect(status().isCreated()).andReturn();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asString();
        mvc.perform(get("/api/v1/patient-engagement/clinical-messaging/attachments/" + id + "/content")).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff")).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(header().string("Content-Type", "application/pdf"));
        mvc.perform(post("/api/v1/patient-engagement/clinical-messaging/conversations/" + c + "/attachments").contentType("image/gif")
                .header("Idempotency-Key", key()).content("GIF89a".getBytes())).andExpect(status().isUnsupportedMediaType());
    }
}
