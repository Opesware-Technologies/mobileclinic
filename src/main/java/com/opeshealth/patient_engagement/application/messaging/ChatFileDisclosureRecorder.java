package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Writes Health Chat file views and downloads (patient chats only) into the #356 disclosure log (patient_engagement.chat_disclosure), inside the caller's
 * tenant-scoped transaction. One row per viewer per file per access kind:
 * <ul>
 * <li>{@code item_type} {@value #VIEWED} (opened in the app) or {@value #DOWNLOADED} (a copy that may leave the app), {@code item_id} = the attachment id.
 *     The log is append-only with one row per recipient per item, so a repeat view of the same file by the same person adds no row (the audit trail still
 *     records every access); a later download is a separate row.</li>
 * <li>Discloser = the sender of the file (the original share of that message, else the uploader); recipient = the viewer, with their roles.</li>
 * <li>Purpose: an explicit code when the caller supplied a valid one; otherwise the purpose the file was shared under (#356 requires one on every patient
 *     message), the viewer's own share row first; a message from before #356 with no share row falls back to {@code other} with a stated reason.</li>
 * <li>delivered_at and first_viewed_at are the access time; the row resolves with the message's other disclosures.</li>
 * </ul>
 * Not recorded: thumbnails (loaded automatically with the message list; the message share row already covers them), unsent files (only the uploader can
 * open those) and the uploader opening their own file (not a disclosure).
 */
public class ChatFileDisclosureRecorder implements MessagingPorts.Disclosure {
    public static final String VIEWED = "chat_file_viewed", DOWNLOADED = "chat_file_downloaded";
    public static final String FALLBACK_PURPOSE = "other", FALLBACK_TEXT = "Health Chat file opened; no purpose was recorded when it was shared";
    private static final Pattern CODE = Pattern.compile("^[a-z_]{2,40}$");

    private final ChatDisclosures log;
    private final Clock clock;

    public ChatFileDisclosureRecorder(ChatDisclosures log, Clock clock) { this.log = Objects.requireNonNull(log); this.clock = Objects.requireNonNull(clock); }

    @Override
    public void disclosed(TenantContext ctx, ChatAttachmentRepository.Attachment f, String how, String purpose) {
        if (f == null || f.patientId() == null || f.messageId() == null || f.facilityId() == null) return;
        String itemType = switch (how == null ? "" : how) {
            case "viewed" -> VIEWED;
            case "downloaded" -> DOWNLOADED;
            default -> null;
        };
        if (itemType == null || ctx.actorId().equals(f.uploaderActor())) return;
        List<ChatDisclosures.Disclosure> shares = log.forMessage(ctx.tenantId(), f.messageId()).stream()
                .filter(d -> !d.itemType().equals(VIEWED) && !d.itemType().equals(DOWNLOADED)).toList();
        ChatDisclosures.Disclosure share = shares.stream().filter(d -> d.recipientActor().equals(ctx.actorId())).findFirst()
                .orElse(shares.stream().min(Comparator.comparing(ChatDisclosures.Disclosure::sharedAt)).orElse(null));
        String code, text;
        if (purpose != null && CODE.matcher(purpose).matches()) { code = purpose; text = null; }
        else if (share != null) { code = share.purposeCode(); text = share.purposeText(); }
        else { code = FALLBACK_PURPOSE; text = FALLBACK_TEXT; }
        String discloser = share == null ? f.uploaderActor() : share.discloserActor();
        String discloserRole = share == null ? "health_chat_member" : share.discloserRole();
        String roles = String.join(",", new TreeSet<>(ctx.roles()));
        Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        log.insert(ctx.tenantId(), new ChatDisclosures.Disclosure(UUID.randomUUID().toString(), f.facilityId(), f.conversationId(), f.messageId(), discloser, discloserRole,
                ctx.actorId(), roles.isEmpty() ? null : roles.length() > 120 ? roles.substring(0, 120) : roles, f.patientId(), itemType, f.id(), code, text,
                at, at, at, null, "open", null, null, null));
    }
}
