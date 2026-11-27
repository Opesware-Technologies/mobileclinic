package com.opeshealth.platform.application.push;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Per-user staff notification feed (flag api.mobile_practitioner, checked by the controller). Each user reads and marks read ONLY their own entries (actor from
 * the verified token). Entries carry a generic message key and record ids, never patient names or clinical text. {@link #publish} is the internal producer
 * (no endpoint): it stores the entry and hands the key to the push sender port (a stub by default). The patient-engagement notification endpoints (messages
 * to patients) are unchanged. Roles: every staff login role (placeholders, D37); patient and fhir_partner are refused.
 */
public class StaffNotificationService {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant",
            "research_officer", "saas_admin", "platform_admin");
    public static final Set<String> CATEGORIES = Set.of("result", "medication", "task", "queue", "system");

    public record Entry(String id, String recipientActor, String facilityId, String category, String messageKey, String refType, String refId, Instant createdAt, Instant readAt, long version) {}
    public record Page(List<Entry> items, String nextCursor, long unread) {}

    public interface Repository {
        void insert(String tenantId, Entry e);
        /** Inserts unless (recipient, dedupeKey) already exists; true when inserted. */
        boolean insertDeduped(String tenantId, Entry e, String dedupeKey);
        Optional<Entry> find(String tenantId, String actor, String id);
        boolean markRead(String tenantId, String actor, String id, Instant at, long expectedVersion);
        Page page(String tenantId, String actor, boolean unreadOnly, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final PushDeviceRepository devices;
    private final PushNotificationSender sender;
    private final Clock clock;

    public StaffNotificationService(TenantScopedTransactions tx, Repository repo, PushDeviceRepository devices, PushNotificationSender sender, Clock clock) {
        this.tx = tx; this.repo = repo; this.devices = devices; this.sender = sender; this.clock = clock;
    }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public Page mine(TenantContext ctx, boolean unreadOnly, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), ctx.actorId(), unreadOnly, cursor, Math.max(1, Math.min(limit, 100))));
    }

    /** Idempotent: marking an already-read entry returns it unchanged. If-Match optional; when sent it must equal the current version. */
    public Entry markRead(TenantContext ctx, String id, Long ifMatch) {
        authorize(ctx);
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "notification not found");
        return tx.execute(ctx, () -> {
            Entry e = repo.find(ctx.tenantId(), ctx.actorId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "notification not found"));
            if (ifMatch != null && ifMatch != e.version()) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + e.version());
            if (e.readAt() != null) return e;
            Instant now = now();
            if (!repo.markRead(ctx.tenantId(), ctx.actorId(), id, now, e.version())) throw new Failure(Kind.VERSION_CONFLICT, "notification changed concurrently");
            return new Entry(e.id(), e.recipientActor(), e.facilityId(), e.category(), e.messageKey(), e.refType(), e.refId(), e.createdAt(), now, e.version() + 1);
        });
    }

    /** Internal producer: stores the entry for {@code recipient} in the caller's tenant and pushes the generic key to the recipient's devices. */
    public Entry publish(TenantContext ctx, String recipient, String facilityId, String category, String messageKey, String refType, String refId) {
        if (recipient == null || recipient.isBlank()) throw new Failure(Kind.INVALID, "recipient is required");
        if (!CATEGORIES.contains(category)) throw new Failure(Kind.INVALID, "unknown category");
        if (messageKey == null || !messageKey.matches("^[a-z][a-z0-9_.]{0,79}$")) throw new Failure(Kind.INVALID, "messageKey must be a generic key");
        Entry e = new Entry(UUID.randomUUID().toString(), recipient, facilityId, category, messageKey, refType, refId, now(), null, 1);
        tx.execute(ctx, () -> { repo.insert(ctx.tenantId(), e); return null; });
        push(ctx, List.of(recipient), messageKey);
        return e;
    }

    /**
     * Internal producer for one fact sent to many recipients (e.g. an emergency code): stores one feed entry per recipient in one transaction, then ONE push at
     * {@code severity}. @return the number of entries stored.
     */
    public int publishAll(TenantContext ctx, List<String> recipients, String facilityId, String category, String messageKey, String refType, String refId,
                          PushNotificationSender.Severity severity) {
        if (!CATEGORIES.contains(category)) throw new Failure(Kind.INVALID, "unknown category");
        if (messageKey == null || !messageKey.matches("^[a-z][a-z0-9_.]{0,79}$")) throw new Failure(Kind.INVALID, "messageKey must be a generic key");
        List<String> to = recipients.stream().filter(r -> r != null && !r.isBlank()).distinct().toList();
        if (to.isEmpty()) return 0;
        Instant now = now();
        tx.execute(ctx, () -> {
            for (String r : to) repo.insert(ctx.tenantId(), new Entry(UUID.randomUUID().toString(), r, facilityId, category, messageKey, refType, refId, now, null, 1));
            return null;
        });
        push(ctx, to, messageKey, severity);
        return to.size();
    }

    /** Pushes a generic key to every device of the recipients at the key's default severity ({@link PushNotificationSender#severity}). Never throws. */
    public void push(TenantContext ctx, List<String> recipients, String messageKey) { push(ctx, recipients, messageKey, PushNotificationSender.severity(messageKey)); }

    /** Pushes a generic key at an explicit severity; tokens the provider reports as unregistered are removed. Never throws. */
    public void push(TenantContext ctx, List<String> recipients, String messageKey, PushNotificationSender.Severity severity) {
        try {
            record Target(List<String> tokens, boolean critical) {}
            Target target = tx.execute(ctx, () -> new Target(recipients.stream().distinct().flatMap(r -> devices.list(ctx.tenantId(), r).stream()).map(PushDeviceRepository.Device::pushToken).toList(),
                    severity == PushNotificationSender.Severity.EMERGENCY && devices.iosCriticalAlertsEnabled(ctx.tenantId())));
            List<String> tokens = target.tokens();
            if (tokens.isEmpty()) return;
            var outcome = sender.send(ctx.tenantId(), tokens, messageKey, severity, target.critical());
            if (!outcome.invalidTokens().isEmpty()) tx.execute(ctx, () -> { outcome.invalidTokens().forEach(t -> devices.deleteByToken(ctx.tenantId(), t)); return null; });
        } catch (RuntimeException ex) {
            // delivery is best effort: the feed entry is already stored
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
