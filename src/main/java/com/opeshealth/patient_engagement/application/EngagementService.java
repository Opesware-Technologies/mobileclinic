package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.domain.Engagement;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Staff chat, notification templates and template dispatch. A dispatch renders the template and logs it as QUEUED: no messaging gateway exists yet and the TypeScript
 * logged every dispatch as 'delivered' without sending anything (D41). Roles are placeholders: chat and dispatch = admin|clinician; templates register = admin, read = admin|clinician;
 * dispatch log read = admin.
 */
public class EngagementService {
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician");
    public static final Set<String> ADMIN_ROLES = Set.of("admin");

    public record TemplateInput(String code, Category category, String nameEn, String nameFr, List<Channel> channels, String subjectEn, String subjectFr, String bodyEn, String bodyFr,
                                List<String> variables, boolean verifiedBilingual, boolean active) {}
    /** {@code scheduledFor}: optional, not in the past; the delivery engine does not send before it (D442). */
    public record DispatchInput(String templateId, String patientId, Channel channel, String overrideLanguage, String facilityName, Instant scheduledFor) {
        public DispatchInput(String templateId, String patientId, Channel channel, String overrideLanguage, String facilityName) { this(templateId, patientId, channel, overrideLanguage, facilityName, null); }
    }

    private final TenantScopedTransactions tx;
    private final EngagementRepository repo;
    private final PatientDirectory patients;
    private final EngagementEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final DeliveryRepository delivery;

    public EngagementService(TenantScopedTransactions tx, EngagementRepository repo, PatientDirectory patients, EngagementEvents events, IdempotencyKeys idempotency, Clock clock) {
        this(tx, repo, patients, events, idempotency, clock, null);
    }

    /** With a delivery repository every dispatch also gets its delivery row (scheduling needs it). */
    public EngagementService(TenantScopedTransactions tx, EngagementRepository repo, PatientDirectory patients, EngagementEvents events, IdempotencyKeys idempotency, Clock clock, DeliveryRepository delivery) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock; this.delivery = delivery;
    }

    private OptOutRepository optOuts;

    /** Dispatch refuses a channel the patient has opted out of (module 48). */
    public EngagementService withOptOuts(OptOutRepository optOuts) { this.optOuts = optOuts; return this; }

    // ---- chat -------------------------------------------------------------------------------------------------------------
    public Message sendMessage(TenantContext ctx, String facilityId, String channelId, String text, String senderName) {
        requireRole(ctx, STAFF_ROLES);
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            Message m = valid(() -> new Message(UUID.randomUUID().toString(), facilityId, blank(channelId), ctx.actorId(), blank(senderName) == null ? ctx.actorId() : senderName.trim(), text, now()));
            repo.insertMessage(ctx.tenantId(), m);
            return m;
        });
    }

    public Page<Message> messages(TenantContext ctx, String channelId, String cursor, int limit) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> repo.messages(ctx.tenantId(), blank(channelId) == null ? "general" : channelId, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- templates --------------------------------------------------------------------------------------------------------
    public Template registerTemplate(TenantContext ctx, TemplateInput in, String key) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("template|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.findTemplate(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                }
            }
            Template t = valid(() -> new Template(UUID.randomUUID().toString(), in.code(), in.category(), in.nameEn(), in.nameFr(), in.channels(), in.subjectEn(), in.subjectFr(), in.bodyEn(), in.bodyFr(),
                    in.variables(), in.verifiedBilingual(), in.active(), ctx.actorId(), now(), 1));
            if (repo.templateCodeExists(ctx.tenantId(), t.code())) throw new EngagementException(Kind.INVALID, "a template with this code already exists");
            repo.insertTemplate(ctx.tenantId(), t);
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, t.id());
            return t;
        });
    }

    public Template getTemplate(TenantContext ctx, String id) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> repo.findTemplate(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "template not found")));
    }

    public Page<Template> templates(TenantContext ctx, Category category, Boolean active, String cursor, int limit) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> repo.templates(ctx.tenantId(), category, active, cursor, bounded(limit)));
    }

    // ---- dispatch ---------------------------------------------------------------------------------------------------------
    public SmsLog dispatch(TenantContext ctx, DispatchInput in, String key) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("dispatch|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findLog(ctx.tenantId(), prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Template t = repo.findTemplate(ctx.tenantId(), in.templateId()).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "template not found"));
            if (!t.active()) throw new EngagementException(Kind.INVALID, "the template is not active");
            if (in.channel() == null || !t.channels().contains(in.channel())) throw new EngagementException(Kind.INVALID, "the template does not support this channel");
            if (blank(in.facilityName()) == null) throw new EngagementException(Kind.INVALID, "facilityName is required");
            if (in.overrideLanguage() != null && !Set.of("en", "fr").contains(in.overrideLanguage())) throw new EngagementException(Kind.INVALID, "overrideLanguage must be en or fr");
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "patient not found"));
            if (optOuts != null && optOuts.findActive(ctx.tenantId(), pt.id(), in.channel()).isPresent()) throw new EngagementException(Kind.INVALID, "the patient has opted out of this channel");
            boolean phoneChannel = in.channel() == Channel.SMS || in.channel() == Channel.WHATSAPP || in.channel() == Channel.VOICE_IVR;
            if (phoneChannel && blank(pt.phone()) == null) throw new EngagementException(Kind.INVALID, "the patient has no phone number");
            Instant now = now();
            if (in.scheduledFor() != null) {
                if (delivery == null) throw new EngagementException(Kind.INVALID, "scheduling is not available");
                if (in.scheduledFor().isBefore(now)) throw new EngagementException(Kind.INVALID, "scheduledFor must not be in the past");
            }
            String language = in.overrideLanguage() != null ? in.overrideLanguage() : pt.preferredLanguage();
            Rendered r = render(() -> Engagement.render(t, language, pt.fullName(), in.facilityName().trim(), in.channel(), now.atZone(ZoneOffset.UTC).toLocalDate()));
            SmsLog log = new SmsLog(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), pt.phone() == null ? "" : pt.phone(), r.message(), r.type(), in.channel(), t.code(), LogStatus.QUEUED, ctx.actorId(), now);
            repo.insertLog(ctx.tenantId(), log);
            if (delivery != null) delivery.insert(ctx.tenantId(), log.id(), in.scheduledFor(), now);
            events.publish(ctx, log.facilityId(), log.id(), "notification", "patient_engagement.notification.queued", "{\"logId\":\"" + log.id() + "\",\"channel\":\"" + log.channel().db() + "\",\"template\":\"" + t.code() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, log.id());
            return log;
        });
    }

    public SmsLog getLog(TenantContext ctx, String id) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            SmsLog l = repo.findLog(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "log entry not found"));
            if (!ctx.canAccessFacility(l.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return l;
        });
    }

    public Page<SmsLog> logs(TenantContext ctx, String patientId, LogStatus status, String cursor, int limit) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> repo.logs(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    private static Rendered render(java.util.function.Supplier<Rendered> s) { return s.get(); }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (EngagementValidationException e) {
            throw new EngagementException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
    }
}
