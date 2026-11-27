package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentRepository;
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentService;
import com.opeshealth.patient_engagement.application.messaging.ChatFileSanitizer;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService.*;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts.StaffEntry;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.patient_engagement.domain.SecureComms.OnCall;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Clinical secure messaging (staff). Flag api.secure_comms (Module 74; default OFF => 404). The role is checked (service.authorize*) BEFORE any header or body
 * is used. Mutations need Idempotency-Key; membership changes and settings need If-Match. Polling: GET conversations / messages answer an ETag and 304 on a
 * matching If-None-Match (no websockets in this phase; push with a generic key tells the app to poll). RFC 9457 errors via EngagementProblemAdvice.
 */
@RestController
@RequestMapping("/api/v1/patient-engagement/clinical-messaging")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalMessagingController extends EngagementApi {
    static final String FLAG = "api.secure_comms";

    public record MemberDto(String actorId, String displayName) {}
    /** {@code breakGlassPurpose}: care_team only - emergency access to an existing care team you were not invited to (10-500 characters; audited, members alerted). */
    public record ConversationRequest(String kind, String title, String facilityId, String patientId, String encounterId, String department, List<MemberDto> members, String breakGlassPurpose) {}
    /** {@code includeHistory}: the invited members also see the messages sent before they joined (default false). */
    public record MembersRequest(List<MemberDto> members, Boolean includeHistory) {}
    public record MuteRequest(boolean muted) {}
    public record ItemDto(String type, String id) {}
    /** {@code attachments}: ids of the caller's own unsent uploads in this conversation (POST .../attachments first). */
    public record SendRequest(String body, String priority, String template, Map<String, String> fields, List<ItemDto> items, String purposeCode, String purposeText, List<String> attachments) {}
    public record ResolutionRequest(String status, String note) {}
    public record DisclosureView(String id, String recipientActor, String recipientRole, String patientId, String itemType, String itemId, String purposeCode, String sharedAt,
                                 String deliveredAt, String firstViewedAt, String acknowledgedAt, String resolutionStatus, String resolvedAt, String resolvedBy) {}
    public record DisclosureList(List<DisclosureView> items) {}
    public record PurposeDto(String code, String label, boolean requiresText, boolean active) {}
    public record PurposesView(List<PurposeDto> purposes, int version, boolean configured) {}
    public record PurposesRequest(List<PurposeDto> purposes) {}
    public record SettingsRequest(Integer urgentEscalateMinutes, Integer statEscalateMinutes, Boolean chatAckCountsAsResultAck) {}
    /** A file in a Health Chat. {@code canShare}: the tenant policy allows a copy outside the app (download / share) for this chat. */
    public record AttachmentView(String id, String conversationId, String messageId, String kind, String contentType, String fileName, int byteSize, Integer width, Integer height,
                                 String uploaderActor, String uploaderName, String uploadedAt, boolean hasThumbnail, boolean canShare) {}
    public record AttachmentPolicyView(int maxBytes, boolean imagesEnabled, boolean documentsEnabled, List<String> imageTypes, List<String> documentTypes, int maxPerMessage,
                                       int maxImageSide, boolean sharePatientData, boolean shareOther, String updatedBy, String updatedAt, int version) {}
    public record AttachmentPolicyRequest(Integer maxBytes, Boolean imagesEnabled, Boolean documentsEnabled, Integer maxPerMessage, Boolean sharePatientData, Boolean shareOther) {}
    /** {@code historyFrom}: null = sees the whole history; otherwise only messages sent from then on. */
    public record MemberView(String actorId, String displayName, String joinedAt, String joinedReason, boolean muted, String historyFrom) {}
    public record OnCallView(String id, String facilityId, String roleLabel, String staffActor, String staffName, String startsAt, String endsAt) {}
    public record ConversationView(String id, String facilityId, String kind, String title, String patientId, String encounterId, String department, String createdBy, String createdAt,
                                   String lastMessageAt, int version, boolean muted, List<MemberView> members, List<OnCallView> routedTo) {}
    public record SummaryView(String id, String kind, String title, String patientId, String department, String lastMessageAt, int unread, int unreadUrgent, boolean muted,
                              String lastSenderName, String lastPriority) {}
    public record SummaryPage(List<SummaryView> items, String nextCursor, int totalUnread) {}
    public record ItemRefView(int position, String label) {}
    public record AckView(String actorId, String name, String ackAt) {}
    public record MessageView(String id, String conversationId, long seq, String senderActor, String senderName, String kind, String body, String priority, String template,
                              Map<String, String> fields, boolean requiresAck, String sentAt, boolean mine, int readCount, List<AckView> acks, String myReadAt, String myAckAt,
                              boolean escalated, String chartedNoteId, String chartedAt, List<ItemRefView> items, List<AttachmentView> attachments,
                              /* acknowledgement response only: the acknowledger's worklist item(s); null for an FYI / plain message and on every other response */
                              String worklistItemId, List<String> worklistItemIds) {
        MessageView withWorklist(List<String> ids) {
            return new MessageView(id, conversationId, seq, senderActor, senderName, kind, body, priority, template, fields, requiresAck, sentAt, mine, readCount, acks, myReadAt, myAckAt,
                    escalated, chartedNoteId, chartedAt, items, attachments, ids.isEmpty() ? null : ids.get(0), ids.isEmpty() ? null : ids);
        }
    }
    public record MessagePageView(List<MessageView> items, Long oldestSeq, Long newestSeq) {}
    public record SettingsView(Integer urgentEscalateMinutes, Integer statEscalateMinutes, String updatedBy, String updatedAt, int version, boolean chatAckCountsAsResultAck) {}

    private final ClinicalMessagingService service;
    private final TenantFeatureFlags flagService;
    private final ChatAttachmentService files;

    public ClinicalMessagingController(ClinicalMessagingService service, TenantFeatureFlags flags) { this(service, flags, null); }

    @org.springframework.beans.factory.annotation.Autowired
    public ClinicalMessagingController(ClinicalMessagingService service, TenantFeatureFlags flags, ChatAttachmentService files) {
        super(flags); this.service = service; this.flagService = flags; this.files = files;
    }

    @Override
    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flagService.isEnabled(ctx, FLAG)) throw new EngagementException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }
    private TenantContext staff() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }
    /** Non-content routes (directory, on-call, item types, settings): staff plus admin. */
    private TenantContext directoryReader() { TenantContext ctx = gate(); service.authorizeDirectory(ctx); return ctx; }
    /** Conversation reads: the service runs the clinical access policy (members; an admin only through break-glass) before anything is read. */
    private TenantContext conversationReader() { return gate(); }

    static String s(java.time.Instant i) { return i == null ? null : i.toString(); }
    static int version(String ifMatch) {
        try { return Integer.parseInt(ifMatch == null ? "" : ifMatch.replace("W/", "").replace("\"", "").strip()); }
        catch (NumberFormatException e) { throw new EngagementException(Kind.INVALID, "If-Match header with the record version is required"); }
    }
    /** Quoted-item position from the path, parsed AFTER the role check; anything but 0-9 is simply not found. */
    static int pos(String p) {
        if (p == null || !p.matches("[0-9]")) throw new EngagementException(Kind.NOT_FOUND, "quoted item not found");
        return Integer.parseInt(p);
    }
    static <T> ResponseEntity<T> etagged(T body, String ifNoneMatch) {
        String tag = "\"" + IdempotencyKeys.sha256(String.valueOf(body)).substring(0, 32) + "\"";
        if (ifNoneMatch != null && ifNoneMatch.contains(tag)) return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(tag).build();
        return ResponseEntity.ok().eTag(tag).header("Cache-Control", "no-store").body(body);
    }
    static OnCallView view(OnCall o) { return new OnCallView(o.id(), o.facilityId(), o.roleLabel(), o.staffActor(), o.staffName(), s(o.startsAt()), s(o.endsAt())); }
    static ConversationView view(Detail d) {
        var c = d.conversation();
        return new ConversationView(c.id(), c.facilityId(), c.kind(), c.title(), c.patientId(), c.encounterId(), c.department(), c.createdBy(), s(c.createdAt()), s(c.lastMessageAt()), c.version(),
                d.muted(), d.members().stream().map(m -> new MemberView(m.actorId(), m.displayName(), s(m.joinedAt()), m.joinedReason(), m.muted(), s(m.historyFrom()))).toList(),
                d.routedTo().stream().map(ClinicalMessagingController::view).toList());
    }
    static MessageView view(ClinicalMessagingService.MessageView v) {
        var m = v.message();
        return new MessageView(m.id(), m.conversationId(), m.seq(), m.senderActor(), m.senderName(), m.kind(), m.body(), m.priority(), m.template(), v.fields(), m.requiresAck(), s(m.sentAt()),
                v.mine(), v.readCount(), v.acks().stream().map(a -> new AckView(a.actorId(), a.name(), s(a.ackAt()))).toList(), s(v.myReadAt()), s(v.myAckAt()), m.escalatedAt() != null,
                m.chartedNoteId(), s(m.chartedAt()), m.items().stream().map(r -> new ItemRefView(r.position(), r.label())).toList(),
                v.attachments() == null ? List.of() : v.attachments().stream().map(ClinicalMessagingController::view).toList(), null, null);
    }
    static AttachmentView view(ChatAttachmentService.View v) {
        var a = v.meta();
        return new AttachmentView(a.id(), a.conversationId(), a.messageId(), a.kind(), a.contentType(), a.fileName(), a.byteSize(), a.width(), a.height(), a.uploaderActor(),
                a.uploaderName(), s(a.uploadedAt()), "image".equals(a.kind()), v.canShare());
    }
    static AttachmentPolicyView view(ChatAttachmentRepository.Policy p) {
        return new AttachmentPolicyView(p.maxBytes(), p.imagesEnabled(), p.documentsEnabled(), ChatAttachmentService.IMAGE_TYPES, ChatAttachmentService.DOCUMENT_TYPES, p.maxPerMessage(),
                ChatFileSanitizer.STORE_SIDE, p.sharePatientData(), p.shareOther(), p.updatedBy(), s(p.updatedAt()), p.version());
    }
    static SettingsView view(ClinicalMessagingRepository.Settings x) { return new SettingsView(x.urgentEscalateMinutes(), x.statEscalateMinutes(), x.updatedBy(), s(x.updatedAt()), x.version(), x.chatAckCountsAsResultAck()); }

    // ---- directory / on-call / item types ----
    @GetMapping("/directory")
    public List<StaffEntry> directory(@RequestParam(required = false) String q, @RequestParam(required = false) String department, @RequestParam(required = false) String title,
                                      @RequestParam(defaultValue = "30") int limit) {
        TenantContext ctx = directoryReader();
        return service.directory(ctx, q, department, title, limit);
    }

    @GetMapping("/on-call")
    public List<OnCallView> onCall(@RequestParam(required = false) String department) {
        TenantContext ctx = directoryReader();
        return service.onCall(ctx, department).stream().map(ClinicalMessagingController::view).toList();
    }

    @GetMapping("/item-types")
    public List<Map<String, Object>> itemTypes() { directoryReader(); return service.quotes().types(false); }

    // ---- conversations ----
    @GetMapping("/conversations")
    public ResponseEntity<SummaryPage> conversations(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit,
                                                     @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        TenantContext ctx = staff();
        var page = service.conversations(ctx, cursor, limit);
        var items = page.items().stream().map(x -> new SummaryView(x.conversation().id(), x.conversation().kind(), x.conversation().title(), x.conversation().patientId(),
                x.conversation().department(), s(x.conversation().lastMessageAt()), x.unread(), x.unreadUrgent(), x.muted(), x.lastSenderName(), x.lastPriority())).toList();
        return etagged(new SummaryPage(items, page.nextCursor(), items.stream().mapToInt(SummaryView::unread).sum()), ifNoneMatch);
    }

    @PostMapping("/conversations")
    public ResponseEntity<ConversationView> create(@RequestBody(required = false) ConversationRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = staff();
        var d = service.create(ctx, in == null ? null : new ConversationInput(in.kind(), in.title(), in.facilityId(), in.patientId(), in.encounterId(), in.department(),
                in.members() == null ? null : in.members().stream().map(m -> m == null ? null : new MemberInput(m.actorId(), m.displayName())).toList(), in.breakGlassPurpose()), key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + d.conversation().version() + "\"").body(view(d));
    }

    @GetMapping("/conversations/{id}")
    public ResponseEntity<ConversationView> conversation(@PathVariable String id) {
        TenantContext ctx = conversationReader();
        var d = service.conversation(ctx, id);
        return ResponseEntity.ok().eTag("\"" + d.conversation().version() + "\"").body(view(d));
    }

    @PostMapping("/conversations/{id}/members")
    public ResponseEntity<ConversationView> addMembers(@PathVariable String id, @RequestBody(required = false) MembersRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = staff();
        int v = version(ifMatch);
        var d = service.addMembers(ctx, id, v, in == null || in.members() == null ? null : in.members().stream().map(m -> m == null ? null : new MemberInput(m.actorId(), m.displayName())).toList(),
                in != null && Boolean.TRUE.equals(in.includeHistory()));
        return ResponseEntity.ok().eTag("\"" + d.conversation().version() + "\"").body(view(d));
    }

    @PutMapping("/conversations/{id}/mute")
    public ConversationView mute(@PathVariable String id, @RequestBody(required = false) MuteRequest in) {
        TenantContext ctx = staff();
        return view(service.mute(ctx, id, in != null && in.muted()));
    }

    @PostMapping("/conversations/{id}/read")
    public Map<String, Integer> read(@PathVariable String id) {
        TenantContext ctx = staff();
        return Map.of("marked", service.markRead(ctx, id));
    }

    // ---- messages ----
    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<MessagePageView> messages(@PathVariable String id, @RequestParam(required = false) Long beforeSeq, @RequestParam(required = false) Long afterSeq,
                                                    @RequestParam(defaultValue = "50") int limit, @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        TenantContext ctx = conversationReader();
        var p = service.messages(ctx, id, beforeSeq, afterSeq, limit);
        return etagged(new MessagePageView(p.items().stream().map(ClinicalMessagingController::view).toList(), p.oldestSeq(), p.newestSeq()), ifNoneMatch);
    }

    @PostMapping("/conversations/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageView send(@PathVariable String id, @RequestBody(required = false) SendRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = staff();
        return view(service.send(ctx, id, in == null ? null : new SendInput(in.body(), in.priority(), in.template(), in.fields(),
                in.items() == null ? null : in.items().stream().map(x -> x == null ? null : new QuotedItems.RefInput(x.type(), x.id())).toList(), in.purposeCode(), in.purposeText(), in.attachments()), key));
    }

    /** The sender or a recipient marks the purpose of a patient-data share resolved (or not needed), optional note. Sender: every recipient row; recipient: their own. */
    @PostMapping("/messages/{id}/disclosures/resolution")
    public DisclosureList resolveDisclosure(@PathVariable String id, @RequestBody(required = false) ResolutionRequest in) {
        TenantContext ctx = staff();
        return new DisclosureList(service.resolveDisclosure(ctx, id, in == null ? null : in.status(), in == null ? null : in.note()).stream()
                .map(d -> new DisclosureView(d.id(), d.recipientActor(), d.recipientRole(), d.patientId(), d.itemType(), d.itemId(), d.purposeCode(), s(d.sharedAt()), s(d.deliveredAt()),
                        s(d.firstViewedAt()), s(d.acknowledgedAt()), d.resolutionStatus(), s(d.resolvedAt()), d.resolvedBy())).toList());
    }

    @GetMapping("/disclosure-purposes")
    public ResponseEntity<PurposesView> purposes() {
        TenantContext ctx = gate(); service.authorizeDirectory(ctx);   // integration: configuration, not content: the admin who edits it reads it too (rbac-tightening DIRECTORY_ROLES)
        var p = service.purposes(ctx);
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").body(view(p));
    }

    @PutMapping("/disclosure-purposes")
    public ResponseEntity<PurposesView> putPurposes(@RequestBody(required = false) PurposesRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizeAdmin(ctx);
        int v = version(ifMatch);
        var p = service.putPurposes(ctx, v, in == null || in.purposes() == null ? null : in.purposes().stream()
                .map(x -> x == null ? null : new com.opeshealth.patient_engagement.application.messaging.ChatDisclosures.Purpose(x.code(), x.label(), x.requiresText(), x.active(), 0)).toList());
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").body(view(p));
    }

    static PurposesView view(ClinicalMessagingService.PurposeList p) {
        return new PurposesView(p.purposes().stream().map(x -> new PurposeDto(x.code(), x.label(), x.requiresText(), x.active())).toList(), p.version(), p.configured());
    }

    @PostMapping("/messages/{id}/acknowledgements")
    public MessageView acknowledge(@PathVariable String id) {
        TenantContext ctx = staff();
        var r = service.acknowledgeWithWorklist(ctx, id);
        return view(r.view()).withWorklist(r.worklistItemIds());
    }

    /** Delete for me: hides the message for the caller; the record is retained (no hard delete). */
    @PostMapping("/messages/{id}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@PathVariable String id) {
        TenantContext ctx = staff();
        service.hide(ctx, id);
    }

    /** Opens a quoted item, re-authorised for the reader by its source module. 200 in both cases; {@code cleared=false} carries only a generic label. */
    @GetMapping("/messages/{id}/items/{position}")
    public ResponseEntity<QuotedItems.Opened> item(@PathVariable String id, @PathVariable String position) {
        TenantContext ctx = staff();
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.openItem(ctx, id, pos(position)));
    }

    @PostMapping("/messages/{id}/chart-entries")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageView saveToChart(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeChart(ctx);
        return view(service.saveToChart(ctx, id, key));
    }

    // ---- file attachments (images / PDF) ----
    private ChatAttachmentService files() {
        if (files == null) throw new EngagementException(Kind.NOT_FOUND, "file attachments are not available");
        return files;
    }

    /** Size and type limits for the app to show (tenant policy or the safe defaults). ETag = version (0 = defaults). */
    @GetMapping("/attachment-policy")
    public ResponseEntity<AttachmentPolicyView> attachmentPolicy() {
        TenantContext ctx = gate(); service.authorizeDirectory(ctx);   // integration: configuration, not content (rbac-tightening DIRECTORY_ROLES)
        var p = files().policy(ctx);
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").header("Cache-Control", "no-store").body(view(p));
    }

    @PutMapping("/attachment-policy")
    public ResponseEntity<AttachmentPolicyView> putAttachmentPolicy(@RequestBody(required = false) AttachmentPolicyRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        files().authorizeAdmin(ctx);
        int v = version(ifMatch);
        var p = files().putPolicy(ctx, v, in == null ? null : in.maxBytes(), in == null ? null : in.imagesEnabled(), in == null ? null : in.documentsEnabled(),
                in == null ? null : in.maxPerMessage(), in == null ? null : in.sharePatientData(), in == null ? null : in.shareOther());
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").body(view(p));
    }

    /**
     * Upload one file (raw body; Content-Type image/jpeg, image/png or application/pdf; optional X-File-Name, percent-encoded UTF-8) into a conversation the caller
     * is a member of. The role is checked first, then at most the tenant limit + 1 byte is read. Send it with POST .../messages {"attachments": [id]}.
     */
    @PostMapping("/conversations/{id}/attachments")
    public ResponseEntity<AttachmentView> upload(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                 @RequestHeader(value = "X-File-Name", required = false) String fileName, jakarta.servlet.http.HttpServletRequest req) {
        TenantContext ctx = staff();
        var f = files();
        int limit = f.readLimit(ctx);
        byte[] body;
        try (java.io.InputStream in = req.getInputStream()) { body = in.readNBytes(limit); }
        catch (java.io.IOException e) { throw new EngagementException(Kind.INVALID, "the file could not be read"); }
        String name = null;
        if (fileName != null) {
            try { name = java.net.URLDecoder.decode(fileName, java.nio.charset.StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { name = null; }
        }
        var v = f.upload(ctx, id, req.getContentType(), name, body, key);
        return ResponseEntity.status(HttpStatus.CREATED).header("Cache-Control", "no-store").body(view(v));
    }

    /** Metadata of a file, re-authorised now (current member, visible history; 404 otherwise). */
    @GetMapping("/attachments/{id}")
    public ResponseEntity<AttachmentView> attachment(@PathVariable String id) {
        TenantContext ctx = staff();
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(view(files().meta(ctx, id)));
    }

    /** The file. {@code download=true}: Content-Disposition attachment, only where the tenant share policy allows (403 otherwise). Audited either way. */
    @GetMapping("/attachments/{id}/content")
    public ResponseEntity<byte[]> attachmentContent(@PathVariable String id, @RequestParam(defaultValue = "false") boolean download) {
        TenantContext ctx = staff();
        return bytes(files().content(ctx, id, download));
    }

    /** JPEG thumbnail (images only; 404 for documents). Re-authorised and audited like the file. */
    @GetMapping("/attachments/{id}/thumbnail")
    public ResponseEntity<byte[]> attachmentThumbnail(@PathVariable String id) {
        TenantContext ctx = staff();
        return bytes(files().thumbnail(ctx, id));
    }

    static ResponseEntity<byte[]> bytes(ChatAttachmentService.Content c) {
        var cd = org.springframework.http.ContentDisposition.builder(c.disposition()).filename(c.meta().fileName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(org.springframework.http.MediaType.parseMediaType(c.contentType()))
                .cacheControl(org.springframework.http.CacheControl.noStore().cachePrivate()).header("Pragma", "no-cache")
                .header("X-Content-Type-Options", "nosniff").header("Content-Disposition", cd.toString())
                .header("Content-Security-Policy", "default-src 'none'; sandbox").body(c.bytes());
    }

    // ---- settings ----
    @GetMapping("/settings")
    public ResponseEntity<SettingsView> settings() {
        TenantContext ctx = directoryReader();
        var x = service.settings(ctx);
        return ResponseEntity.ok().eTag("\"" + x.version() + "\"").body(view(x));
    }

    @PutMapping("/settings")
    public ResponseEntity<SettingsView> putSettings(@RequestBody(required = false) SettingsRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizeAdmin(ctx);
        int v = version(ifMatch);
        var x = service.putSettings(ctx, v, in == null ? null : in.urgentEscalateMinutes(), in == null ? null : in.statEscalateMinutes(), in == null ? null : in.chatAckCountsAsResultAck());
        return ResponseEntity.ok().eTag("\"" + x.version() + "\"").body(view(x));
    }
}
