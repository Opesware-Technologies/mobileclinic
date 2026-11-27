package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentRepository.Attachment;
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentRepository.Policy;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository.Conversation;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository.Member;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository.Message;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Health Chat file attachments (images and PDFs), upload-then-send:
 * <ul>
 * <li>Upload: a current member uploads ONE file into ONE conversation (raw body, Idempotency-Key). The file is validated and cleaned by {@link ChatFileSanitizer}
 *     (magic bytes, tenant size / type policy, images re-encoded: EXIF/GPS dropped, pixel cap) BEFORE any write, then stored bound to tenant + facility +
 *     conversation + uploader. Until it is sent only the uploader (still a member) can open it.</li>
 * <li>Send: {@link ClinicalMessagingService#send} binds the uploader's own unsent files of the same conversation to the new message (at most the tenant's
 *     per-message limit); the message is stamped with the sender's identity as every message is.</li>
 * <li>Read / thumbnail / download: re-authorised at READ time - the caller must be a CURRENT member of the conversation, inside its facility scope, and the
 *     message must be inside the caller's visible history (members invited without history do not see earlier files). Anything else is 404 (no existence leak).
 *     Download (a copy that may leave the app) additionally needs the tenant share policy (default: never for chats with a patient, never for others).</li>
 * <li>Every upload, view, thumbnail and download is audited; for a chat with a patient each view / download also goes to the disclosure port
 *     ({@link MessagingPorts.Disclosure}; no-op until the audit-trail disclosure log, PR #356, is on main). Purpose of use is not required yet: the #358/#356
 *     purpose semantics are not on main (noted in the PR; the port already carries a purpose argument).</li>
 * </ul>
 * Audit actions use the existing vocabulary (IMPORT_DATA for an upload, EXPORT_DATA for a view / download; the details say which) until the audit wave adds
 * dedicated chat actions.
 */
public class ChatAttachmentService {
    public static final int HARD_MAX_BYTES = 25 * 1024 * 1024, DEFAULT_MAX_BYTES = 10 * 1024 * 1024, MIN_MAX_BYTES = 100 * 1024;
    public static final int DEFAULT_PER_MESSAGE = 5, HARD_PER_MESSAGE = 10;
    public static final List<String> IMAGE_TYPES = List.of(ChatFileSanitizer.JPEG, ChatFileSanitizer.PNG), DOCUMENT_TYPES = List.of(ChatFileSanitizer.PDF);

    /** Bytes plus what the controller needs for the headers. */
    public record Content(Attachment meta, byte[] bytes, String contentType, String disposition) {}
    /** An attachment with the caller's share permission (download / share outside the app). */
    public record View(Attachment meta, boolean canShare) {}

    private final TenantScopedTransactions tx;
    private final ClinicalMessagingRepository repo;
    private final ChatAttachmentRepository files;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;
    private MessagingPorts.Disclosure disclosure = MessagingPorts.Disclosure.NONE;

    public ChatAttachmentService(TenantScopedTransactions tx, ClinicalMessagingRepository repo, ChatAttachmentRepository files, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.files = files; this.idempotency = idempotency; this.clock = clock;
    }

    public ChatAttachmentService withAudit(AuditRecorder a) { this.audit = Objects.requireNonNull(a); return this; }
    public ChatAttachmentService withDisclosure(MessagingPorts.Disclosure d) { this.disclosure = d == null ? MessagingPorts.Disclosure.NONE : d; return this; }

    public void authorize(TenantContext ctx) { role(ctx, ClinicalMessagingService.STAFF_ROLES); }
    public void authorizeAdmin(TenantContext ctx) { role(ctx, ClinicalMessagingService.ADMIN_ROLES); }

    public static Policy defaults() { return new Policy(DEFAULT_MAX_BYTES, true, true, DEFAULT_PER_MESSAGE, false, false, null, null, 0); }

    // ---- policy ----
    public Policy policy(TenantContext ctx) {
        role(ctx, ClinicalMessagingService.DIRECTORY_ROLES);   // configuration, not content: the messaging staff plus the admin who edits it
        return tx.execute(ctx, () -> current(ctx));
    }

    private Policy current(TenantContext ctx) { return files.policy(ctx.tenantId()).orElse(defaults()); }

    /** Bytes the controller may read for an upload (the tenant cap + 1, so "too large" is detected without buffering more). Call after the role check. */
    public int readLimit(TenantContext ctx) { return tx.execute(ctx, () -> current(ctx).maxBytes()) + 1; }

    public Policy putPolicy(TenantContext ctx, int version, Integer maxBytes, Boolean images, Boolean documents, Integer perMessage, Boolean sharePatient, Boolean shareOther) {
        authorizeAdmin(ctx);
        return tx.execute(ctx, () -> {
            Policy cur = current(ctx);
            if (cur.version() != version) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            int max = maxBytes == null ? cur.maxBytes() : maxBytes;
            int per = perMessage == null ? cur.maxPerMessage() : perMessage;
            if (max < MIN_MAX_BYTES || max > HARD_MAX_BYTES) throw invalid("maxBytes must be " + MIN_MAX_BYTES + "-" + HARD_MAX_BYTES);
            if (per < 1 || per > HARD_PER_MESSAGE) throw invalid("maxPerMessage must be 1-" + HARD_PER_MESSAGE);
            Policy p = new Policy(max, images == null ? cur.imagesEnabled() : images, documents == null ? cur.documentsEnabled() : documents, per,
                    sharePatient == null ? cur.sharePatientData() : sharePatient, shareOther == null ? cur.shareOther() : shareOther, ctx.actorId(), now(), version + 1);
            files.upsertPolicy(ctx.tenantId(), p);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "clinical-messaging-attachment-policy", "Health Chat attachment policy: maxBytes=" + p.maxBytes() + " images=" + p.imagesEnabled()
                    + " documents=" + p.documentsEnabled() + " perMessage=" + p.maxPerMessage() + " sharePatientData=" + p.sharePatientData() + " shareOther=" + p.shareOther());
            return p;
        });
    }

    // ---- upload ----
    public View upload(TenantContext ctx, String conversationId, String contentType, String rawName, byte[] bytes, String key) {
        authorize(ctx);
        if (key == null || key.isBlank() || key.length() > 200) throw invalid("Idempotency-Key header is required");
        if (rawName != null && rawName.length() > 300) throw invalid("file name is too long");
        // membership first: a conversation the caller cannot see is 404 whatever the file is (no existence leak)
        Policy policy = tx.execute(ctx, () -> { conversationAsMember(ctx, conversationId); return current(ctx); });
        ChatFileSanitizer.Clean clean;
        try { clean = ChatFileSanitizer.sanitize(contentType, bytes, policy.maxBytes(), policy.imagesEnabled(), policy.documentsEnabled()); }
        catch (ChatFileSanitizer.Rejected e) {
            throw new EngagementException("size".equals(e.code()) ? Kind.PAYLOAD_TOO_LARGE : Kind.UNSUPPORTED_MEDIA_TYPE, e.getMessage());
        }
        String name = ChatFileSanitizer.fileName(rawName, clean.contentType());
        String sha = sha256Hex(clean.bytes());
        String hash = IdempotencyKeys.sha256("cm-file|" + ctx.actorId() + "|" + conversationId + "|" + sha256Hex(bytes) + "|" + name + "|" + clean.contentType());
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Attachment a = files.find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                return new View(visible(ctx, a).meta(), share(policy, a));
            }
            Conversation c = conversationAsMember(ctx, conversationId);
            Instant at = now();
            Attachment a = new Attachment(UUID.randomUUID().toString(), c.id(), c.facilityId(), c.patientId(), ctx.actorId(), memberName(ctx, c.id()), null, clean.kind(),
                    clean.contentType(), name, clean.bytes().length, sha, clean.width(), clean.height(), at);
            files.insert(ctx.tenantId(), a, clean.bytes(), clean.thumbnail());
            idempotency.remember(ctx.tenantId(), key, hash, a.id());
            audit.record(ctx, c.facilityId(), "IMPORT_DATA", a.id(), "Health Chat file uploaded " + a.id() + " (" + a.contentType() + ", " + a.byteSize() + " bytes"
                    + (clean.kind().equals("image") ? ", re-encoded, metadata removed" : "") + ") into conversation " + c.id());
            return new View(a, share(policy, a));
        });
    }

    // ---- read ----
    public View meta(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Attachment a = files.find(ctx.tenantId(), id).orElseThrow(ChatAttachmentService::notFound);
            visible(ctx, a);
            return new View(a, share(current(ctx), a));
        });
    }

    /** {@code download} false = view inline in the app; true = a copy that may leave the app (share policy). Both re-authorised and audited. */
    public Content content(TenantContext ctx, String id, boolean download) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Attachment a = files.find(ctx.tenantId(), id).orElseThrow(ChatAttachmentService::notFound);
            visible(ctx, a);
            if (download && !share(current(ctx), a)) {
                audit.record(ctx, a.facilityId(), "EXPORT_DATA", a.id(), "Refused: Health Chat file download not allowed by the organisation's share policy " + a.id());
                throw new EngagementException(Kind.FORBIDDEN, "downloading or sharing this file outside the app is not allowed by your organisation's policy");
            }
            byte[] b = files.bytes(ctx.tenantId(), id).orElseThrow(ChatAttachmentService::notFound);
            String how = download ? "downloaded" : "viewed";
            audit.record(ctx, a.facilityId(), "EXPORT_DATA", a.id(), "Health Chat file " + how + " " + a.id() + " (" + a.contentType() + ") in conversation " + a.conversationId()
                    + (a.patientId() == null ? "" : " for patient " + a.patientId()));
            if (a.patientId() != null) disclosure.disclosed(ctx, a.patientId(), a.facilityId(), a.id(), how, null);
            return new Content(a, b, a.contentType(), download ? "attachment" : "inline");
        });
    }

    public Content thumbnail(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Attachment a = files.find(ctx.tenantId(), id).orElseThrow(ChatAttachmentService::notFound);
            visible(ctx, a);
            byte[] b = files.thumbnail(ctx.tenantId(), id).orElseThrow(ChatAttachmentService::notFound);
            audit.record(ctx, a.facilityId(), "EXPORT_DATA", a.id(), "Health Chat file thumbnail viewed " + a.id() + " in conversation " + a.conversationId()
                    + (a.patientId() == null ? "" : " for patient " + a.patientId()));
            if (a.patientId() != null) disclosure.disclosed(ctx, a.patientId(), a.facilityId(), a.id(), "thumbnail", null);
            return new Content(a, b, ChatFileSanitizer.JPEG, "inline");
        });
    }

    // ---- used by ClinicalMessagingService inside its transaction ----
    /** The caller's own unsent files of conversation {@code c}, validated for sending (else 400). */
    List<Attachment> claimForSend(TenantContext ctx, Conversation c, List<String> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String id : ids) { if (id == null || id.isBlank() || id.length() > 120) throw invalid("attachment id is required"); unique.add(id.trim()); }
        int max = current(ctx).maxPerMessage();
        if (unique.size() > max) throw invalid("at most " + max + " files per message");
        List<Attachment> out = new ArrayList<>();
        for (String id : unique) {
            Attachment a = files.find(ctx.tenantId(), id).orElse(null);
            if (a == null || !a.conversationId().equals(c.id()) || !a.uploaderActor().equals(ctx.actorId())) throw invalid("attachment " + id + " is not one of your uploads in this conversation");
            if (a.messageId() != null) throw invalid("attachment " + id + " was already sent");
            out.add(a);
        }
        return out;
    }

    void bind(TenantContext ctx, List<Attachment> list, String messageId, Instant at) {
        if (list.isEmpty()) return;
        if (files.bind(ctx.tenantId(), list.stream().map(Attachment::id).toList(), messageId, at) != list.size())
            throw new EngagementException(Kind.CONFLICT, "an attachment was sent concurrently");
    }

    /** Attachments of the given messages with the caller's share permission (caller already authorised for these messages). */
    Map<String, List<View>> forMessages(TenantContext ctx, List<String> messageIds) {
        Policy p = current(ctx);
        Map<String, List<View>> out = new java.util.LinkedHashMap<>();
        files.byMessages(ctx.tenantId(), messageIds).forEach((k, v) -> out.put(k, v.stream().map(a -> new View(a, share(p, a))).toList()));
        return out;
    }

    // ---- helpers ----
    private static boolean share(Policy p, Attachment a) { return a.patientId() != null ? p.sharePatientData() : p.shareOther(); }

    /** Read-time re-authorisation: current member, facility in scope, message inside the visible history (or own unsent upload); else 404. */
    private View visible(TenantContext ctx, Attachment a) {
        Conversation c = repo.findConversation(ctx.tenantId(), a.conversationId()).orElseThrow(ChatAttachmentService::notFound);
        if (c.facilityId() != null && !ctx.canAccessFacility(c.facilityId())) throw notFound();
        Member me = repo.members(ctx.tenantId(), c.id()).stream().filter(m -> m.actorId().equals(ctx.actorId())).findFirst().orElseThrow(ChatAttachmentService::notFound);
        if (a.messageId() == null) {
            if (!a.uploaderActor().equals(ctx.actorId())) throw notFound();
        } else {
            Message m = repo.findMessage(ctx.tenantId(), a.messageId()).orElseThrow(ChatAttachmentService::notFound);
            if (!me.sees(m)) throw notFound();
        }
        return new View(a, false);
    }

    private Conversation conversationAsMember(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new EngagementException(Kind.NOT_FOUND, "conversation not found");
        Conversation c = repo.findConversation(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "conversation not found"));
        if (c.facilityId() != null && !ctx.canAccessFacility(c.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (repo.members(ctx.tenantId(), id).stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) throw new EngagementException(Kind.NOT_FOUND, "conversation not found");
        return c;
    }

    private String memberName(TenantContext ctx, String conversationId) {
        return repo.members(ctx.tenantId(), conversationId).stream().filter(m -> m.actorId().equals(ctx.actorId())).map(Member::displayName).findFirst().orElse(ctx.actorId());
    }

    static String sha256Hex(byte[] b) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static EngagementException notFound() { return new EngagementException(Kind.NOT_FOUND, "attachment not found"); }
    private static EngagementException invalid(String m) { return new EngagementException(Kind.INVALID, m); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void role(TenantContext ctx, java.util.Set<String> roles) { if (ctx.roles().stream().noneMatch(roles::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted"); }
}
