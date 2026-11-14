package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.domain.Engagement.EngagementValidationException;
import com.opeshealth.patient_engagement.domain.Engagement.Message;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy staff chat ({@code state.chatMessages}, TypeScript {@code ChatMessage}). Admin only; one tenant-scoped transaction; idempotent (an existing id
 * is skipped, never overwritten); validating; reconciled through {@link Reconciliation}; a dry run walks exactly the same checks as a real run.
 *
 * <p>A message body may contain PHI: it is never logged, never put in a rejection reason or event, and enters the checksum only as part of a SHA-256 input. Every
 * rejection reason is a fixed text naming the field, never its value. Mapping: id, channelId (blank = the TypeScript default {@code general}, as the live
 * service does), senderName, text and timestamp are kept; the legacy state stores no token identity, so {@code sender_actor} is {@value #LEGACY_ACTOR} and
 * {@code senderId} is not stored; the legacy message has no facility, so every message goes to the run's facility. No domain event is raised per record.
 */
public class ChatMigrationService {
    public static final String MODULE = "patient_engagement";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyChatMessage(String id, String senderId, String senderName, String text, String timestamp, String channelId) {}
    /** The part of the legacy DatabaseState this importer reads ({@code chatMessages}); every other key is ignored. */
    public record LegacyExport(List<LegacyChatMessage> chatMessages) {}

    private final TenantScopedTransactions tx;
    private final EngagementRepository repo;
    private final EngagementEvents events;
    private final MigrationRuns runs;

    public ChatMigrationService(TenantScopedTransactions tx, EngagementRepository repo, EngagementEvents events, MigrationRuns runs) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new EngagementException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyChatMessage> src = nz(export == null ? null : export.chatMessages());
        try {
            Reconciliation.checkSizes(src);
        } catch (IllegalArgumentException e) {
            throw new EngagementException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            EntityRun er = new EntityRun("chatMessages", src.size());
            Set<String> ids = new HashSet<>();
            for (LegacyChatMessage lm : src) {
                String id = lm == null ? null : lm.id();
                try {
                    if (lm == null) throw new IllegalArgumentException("empty record");
                    validId(lm.id());
                    if (ids.contains(lm.id())) { er.skip(identity(lm.id(), lm.timestamp()), identity(lm.id(), lm.timestamp())); continue; }
                    Optional<Message> existing = repo.findMessage(ctx.tenantId(), lm.id());
                    if (existing.isPresent()) { ids.add(lm.id()); er.skip(identity(lm.id(), lm.timestamp()), identity(existing.get().id(), existing.get().sentAt().toString())); continue; }
                    Message m = toMessage(lm, facilityId);
                    ids.add(m.id());
                    if (dryRun) { er.imported(line(m), line(m)); continue; }
                    repo.insertMessage(ctx.tenantId(), m);
                    er.imported(line(m), line(repo.findMessage(ctx.tenantId(), m.id()).orElseThrow()));
                } catch (IllegalArgumentException | EngagementValidationException e) {
                    er.reject(id, e.getMessage());          // every message here is a fixed text without field values (no PHI)
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "patient_engagement.migration.completed", "{\"runId\":\"" + runId + "\",\"chatMessages\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private static Message toMessage(LegacyChatMessage lm, String facility) {
        required(lm.senderName(), "senderName");
        len(lm.senderName(), 200, "senderName");
        len(lm.channelId(), 120, "channelId");
        if (lm.text() == null || lm.text().isBlank()) throw new IllegalArgumentException("text is required");
        if (lm.text().length() > 4000) throw new IllegalArgumentException("text is longer than 4000 characters");
        return new Message(lm.id(), facility, blank(lm.channelId()), LEGACY_ACTOR, lm.senderName(), lm.text(), instant(lm.timestamp()));
    }

    private static Instant instant(String s) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("timestamp is required");
        try {
            return Instant.parse(s.trim()).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid timestamp");
        }
    }

    static String line(Message m) {
        return String.join("|", "CHAT", m.id(), m.facilityId(), m.channelId(), m.senderActor(), m.senderName(), m.text(), String.valueOf(m.sentAt()));
    }

    /** Skipped messages compare id and time only; the body never enters an identity line. */
    static String identity(String id, String timestamp) {
        String t;
        try { t = Instant.parse(timestamp.trim()).truncatedTo(ChronoUnit.MICROS).toString(); } catch (RuntimeException e) { t = String.valueOf(timestamp); }
        return String.join("|", "CHAT-ID", id, t);
    }
}
