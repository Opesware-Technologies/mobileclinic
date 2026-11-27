package com.opeshealth.outpatient_clinical.application.flow;

import static com.opeshealth.outpatient_clinical.application.flow.FlowSupport.*;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment.*;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.VisitType;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.WaitlistEntry;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Module 2 Scheduling & Appointments (D1301-D1305), BUILD from the blueprint: typed appointments, visit-type catalogue, recurring series, waitlist, overbooking
 * limit and reminder lead time as clinic settings (UNSET = no overbooking, no reminder event). Roles are placeholders (D37): read/operate
 * admin|clinician|triage_nurse, catalogue and settings admin. Every state change is If-Match guarded and every create is idempotent.
 */
public class SchedulingService {
    public record CreateInput(String facilityId, String patientId, String visitTypeCode, String providerId, String roomId, Instant startsAt, Instant endsAt, Channel channel) {}
    public record SeriesInput(CreateInput first, Integer intervalDays, Integer occurrences) {}
    public record VisitTypeInput(String code, String nameEn, String nameFr, String colour, Integer defaultMinutes, Boolean active) {}
    public record WaitInput(String facilityId, String patientId, String visitTypeCode, String providerId, Instant earliestAt, Instant latestAt) {}

    private final TenantScopedTransactions tx;
    private final SchedulingRepository repo;
    private final FlowSettingsService settings;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;
    private com.opeshealth.outpatient_clinical.application.PortalLinks portal = com.opeshealth.outpatient_clinical.application.PortalLinks.NONE;

    public SchedulingService(TenantScopedTransactions tx, SchedulingRepository repo, FlowSettingsService settings, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.settings = settings; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public SchedulingService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }
    private com.opeshealth.outpatient_clinical.application.ClinicDirectory directory = com.opeshealth.outpatient_clinical.application.ClinicDirectory.NONE;
    public SchedulingService withDirectory(com.opeshealth.outpatient_clinical.application.ClinicDirectory d) { this.directory = java.util.Objects.requireNonNull(d, "directory"); return this; }
    public SchedulingService withPortal(com.opeshealth.outpatient_clinical.application.PortalLinks portal) { this.portal = java.util.Objects.requireNonNull(portal, "portal"); return this; }

    // ---- patient portal (role patient; scoped by the patient_access portal link, D421) ----
    public static final java.util.Set<String> PORTAL_ROLES = java.util.Set.of("patient");
    public record PortalRequestInput(String facilityId, String visitTypeCode, Instant startsAt, Instant endsAt, String reason) {}

    /** What a patient sees of an appointment: no creator/series internals; clinician and room as display names (null when unknown). */
    public record PortalAppointment(String id, String facilityId, String patientId, String visitTypeCode, String providerId, String clinicianName, String roomId, String roomName,
                                    Instant startsAt, Instant endsAt, String status, String channel, String rescheduledTo, String statusReason, Instant createdAt, Instant updatedAt, long version) {}

    private PortalAppointment view(TenantContext ctx, Appointment a) {
        return new PortalAppointment(a.id(), a.facilityId(), a.patientId(), a.visitTypeCode(), a.providerId(), directory.clinicianName(ctx, a.providerId()), a.roomId(), directory.roomName(ctx, a.roomId()),
                a.startsAt(), a.endsAt(), a.status().db(), a.channel().db(), a.rescheduledTo(), a.statusReason(), a.createdAt(), a.updatedAt(), a.version());
    }

    public void authorizePortal(TenantContext ctx) { requireRole(ctx, PORTAL_ROLES); }

    /** The caller's own linked patient's appointments, newest first. Another patient (same tenant) answers 404. */
    public SchedulingRepository.Page<PortalAppointment> portalList(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> {
            portal.requireLinked(ctx, patientId);
            var f = new SchedulingRepository.Filter(patientId, null, null, null, null, null, null);
            var page = repo.page(ctx.tenantId(), f, java.util.Set.of(TenantContext.ALL_FACILITIES), cursor, Math.max(1, Math.min(limit, 200)));
            return new SchedulingRepository.Page<>(page.items().stream().map(a -> view(ctx, a)).toList(), page.nextCursor());
        });
    }

    /** The active visit types the patient can request (the clinic-authored catalogue is tenant-wide). */
    public record PortalVisitType(String code, String nameEn, String nameFr, Integer defaultMinutes) {}

    public List<PortalVisitType> portalVisitTypes(TenantContext ctx, String patientId) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> { portal.requireLinked(ctx, patientId); return repo.visitTypes(ctx.tenantId()).stream().filter(VisitType::active).map(v -> new PortalVisitType(v.code(), v.nameEn(), v.nameFr(), v.defaultMinutes())).toList(); });
    }

    public PortalAppointment portalGet(TenantContext ctx, String patientId, String id) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> view(ctx, loadOwn(ctx, patientId, id)));
    }

    /** A patient asks for a visit: status requested, channel portal; the clinic confirms. Idempotent on the key. */
    public PortalAppointment portalRequest(TenantContext ctx, String patientId, PortalRequestInput in, String key) {
        requireRole(ctx, PORTAL_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        if (in.startsAt() == null || in.endsAt() == null || !in.endsAt().isAfter(in.startsAt())) throw invalid("startsAt and endsAt are required and endsAt must be after startsAt");
        String fac = required(in.facilityId(), 64, "facilityId"), vt = required(in.visitTypeCode(), 40, "visitTypeCode"), why = optional(in.reason(), 300, "reason");
        Instant s = micros(in.startsAt()), e = micros(in.endsAt());
        return tx.execute(ctx, () -> {
            String registered = portal.requireLinkedFacility(ctx, patientId);
            if (!s.isAfter(now())) throw invalid("startsAt must be in the future");
            // a portal request only goes to a facility where the patient is registered or has already been seen (checked-in visit or encounter)
            if (!fac.equals(registered) && !repo.patientSeenAt(ctx.tenantId(), patientId, fac))
                throw new Failure(Kind.UNPROCESSABLE, "FACILITY_NOT_ALLOWED: visits can be requested only at a facility where the patient is registered or has been seen");
            String hash = IdempotencyKeys.sha256("portal-appt|" + patientId + "|" + fac + "|" + vt + "|" + s + "|" + e + "|" + why);
            var prior = replay(idempotency, ctx, key, hash, id -> loadOwn(ctx, patientId, id));
            if (prior.isPresent()) return view(ctx, loadOwn(ctx, patientId, prior.get().id()));
            activeVisitType(ctx, vt);
            Instant now = now();
            Appointment a = new Appointment(UUID.randomUUID().toString(), fac, patientId, vt, null, null, s, e, Status.REQUESTED, Channel.PORTAL, null, null, why, ctx.actorId(), now, now, 1);
            insertChecked(ctx, a);
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, a.id());
            return view(ctx, a);
        });
    }

    /** Cancel with a reason (required). Only from requested/confirmed; If-Match guarded. */
    public PortalAppointment portalCancel(TenantContext ctx, String patientId, String id, String reason, Long ifMatch) {
        requireRole(ctx, PORTAL_ROLES);
        if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match header is required");
        String why = required(reason, 300, "reason");
        return tx.execute(ctx, () -> {
            Appointment cur = loadOwn(ctx, patientId, id);
            if (cur.status() != Status.REQUESTED && cur.status() != Status.CONFIRMED) throw conflict("an appointment in status " + cur.status().db() + " cannot be cancelled");
            checkVersion(cur.version(), ifMatch);
            Appointment n = cur.transition(Status.CANCELLED, why, now());
            if (!repo.update(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "appointment changed concurrently");
            audit.record(ctx, n.facilityId(), "BOOK_RESOURCE", n.id(), "Portal: patient cancelled appointment " + n.id());
            FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "appointment", "cancel", "patientId", n.patientId(), "status", n.status().db());
            return view(ctx, n);
        });
    }

    /** Ask for another time: the old visit becomes rescheduled and a NEW requested visit (channel portal) is created; the clinic confirms it. */
    public PortalAppointment portalReschedule(TenantContext ctx, String patientId, String id, Instant startsAt, Instant endsAt, String reason, Long ifMatch) {
        requireRole(ctx, PORTAL_ROLES);
        if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match header is required");
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) throw invalid("startsAt and endsAt are required and endsAt must be after startsAt");
        String why = optional(reason, 300, "reason");
        return tx.execute(ctx, () -> {
            Appointment cur = loadOwn(ctx, patientId, id);
            if (cur.status() != Status.REQUESTED && cur.status() != Status.CONFIRMED) throw conflict("an appointment in status " + cur.status().db() + " cannot be rescheduled from the portal");
            if (!startsAt.isAfter(now())) throw invalid("startsAt must be in the future");
            checkVersion(cur.version(), ifMatch);
            Instant now = now();
            Appointment next = new Appointment(UUID.randomUUID().toString(), cur.facilityId(), cur.patientId(), cur.visitTypeCode(), cur.providerId(), cur.roomId(),
                    micros(startsAt), micros(endsAt), Status.REQUESTED, Channel.PORTAL, cur.seriesId(), null, null, ctx.actorId(), now, now, 1);
            Appointment old = cur.rescheduledTo(next.id(), now);
            if (!repo.update(ctx.tenantId(), old, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "appointment changed concurrently");
            insertChecked(ctx, next);
            audit.record(ctx, cur.facilityId(), "BOOK_RESOURCE", cur.id(), "Portal: patient rescheduled appointment " + cur.id() + " to " + next.id() + (why == null ? "" : " (" + why + ")"));
            return view(ctx, next);
        });
    }

    private Appointment loadOwn(TenantContext ctx, String patientId, String id) {
        portal.requireLinked(ctx, patientId);
        Appointment a = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "appointment not found"));
        if (!a.patientId().equals(patientId)) throw new Failure(Kind.NOT_FOUND, "appointment not found");
        return a;
    }

    public void authorizeOperate(TenantContext ctx) { requireRole(ctx, OPERATE_ROLES); }
    public void authorizeConfig(TenantContext ctx) { requireRole(ctx, CONFIG_ROLES); }

    // ---- visit-type catalogue (admin) ----
    public List<VisitType> visitTypes(TenantContext ctx) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> repo.visitTypes(ctx.tenantId())); }

    public VisitType createVisitType(TenantContext ctx, VisitTypeInput in, String key) {
        requireRole(ctx, CONFIG_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String code = required(in.code(), 40, "code"), en = required(in.nameEn(), 120, "nameEn"), fr = required(in.nameFr(), 120, "nameFr");
        String colour = optional(in.colour(), 9, "colour");
        if (in.defaultMinutes() != null && (in.defaultMinutes() < 1 || in.defaultMinutes() > 1440)) throw invalid("defaultMinutes must be between 1 and 1440");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("visittype|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> repo.findVisitType(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")));
            if (prior.isPresent()) return prior.get();
            if (repo.findVisitType(ctx.tenantId(), code).isPresent()) throw conflict("visit type code already exists");
            Instant now = now();
            VisitType v = new VisitType(code, en, fr, colour, in.defaultMinutes(), in.active() == null || in.active(), ctx.actorId(), now, now, 1);
            repo.insertVisitType(ctx.tenantId(), v);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", code, "Visit type " + code + " created");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, code);
            return v;
        });
    }

    public VisitType updateVisitType(TenantContext ctx, String code, VisitTypeInput in, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        if (in == null) throw invalid("body is required");
        String en = required(in.nameEn(), 120, "nameEn"), fr = required(in.nameFr(), 120, "nameFr"), colour = optional(in.colour(), 9, "colour");
        if (in.defaultMinutes() != null && (in.defaultMinutes() < 1 || in.defaultMinutes() > 1440)) throw invalid("defaultMinutes must be between 1 and 1440");
        return tx.execute(ctx, () -> {
            VisitType cur = repo.findVisitType(ctx.tenantId(), code).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "visit type not found"));
            checkVersion(cur.version(), ifMatch);
            VisitType n = new VisitType(code, en, fr, colour, in.defaultMinutes(), in.active() == null ? cur.active() : in.active(), cur.createdBy(), cur.createdAt(), now(), cur.version() + 1);
            if (!repo.updateVisitType(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "visit type changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", code, "Visit type " + code + " updated (version " + n.version() + ")");
            return n;
        });
    }

    // ---- appointments ----
    public Appointment create(TenantContext ctx, CreateInput in, String key) {
        requireRole(ctx, OPERATE_ROLES);
        requireKey(key);
        CreateInput c = validate(in);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("appt|" + c);
            var prior = replay(idempotency, ctx, key, hash, id -> loadAllowed(ctx, id));
            if (prior.isPresent()) return prior.get();
            Appointment a = build(ctx, c, UUID.randomUUID().toString(), null, now());
            insertChecked(ctx, a);
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, a.id());
            return a;
        });
    }

    // ---- care plans (module care_plans books "their day" through here, so every slot, overbooking and visit-type rule applies) ----
    /** Who may book for a care plan: the operate roles, or the background generator (role system, tenant job context). */
    public static final java.util.Set<String> CARE_PLAN_ROLES = java.util.Set.of("admin", "clinician", "triage_nurse", "system");
    /** What another module sees of a booked appointment (no domain types cross the module boundary). */
    public record BookedVisit(String id, String facilityId, String patientId, String providerId, Instant startsAt, Instant endsAt, String status, long version) {}

    private static BookedVisit booked(Appointment a) { return new BookedVisit(a.id(), a.facilityId(), a.patientId(), a.providerId(), a.startsAt(), a.endsAt(), a.status().db(), a.version()); }

    /** Same validation, idempotency, facility, patient, visit-type and slot rules as {@link #create}; the channel is DESK. */
    public BookedVisit bookForCarePlan(TenantContext ctx, String facilityId, String patientId, String visitTypeCode, String providerId, Instant startsAt, Instant endsAt, String key) {
        requireRole(ctx, CARE_PLAN_ROLES);
        requireKey(key);
        CreateInput c = validate(new CreateInput(facilityId, patientId, visitTypeCode, providerId, null, startsAt, endsAt, Channel.DESK));
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("appt|" + c);
            var prior = replay(idempotency, ctx, key, hash, id -> loadAllowed(ctx, id));
            if (prior.isPresent()) { Appointment a = prior.get(); if (!ctx.canAccessFacility(a.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not permitted"); return booked(a); }
            Appointment a = build(ctx, c, UUID.randomUUID().toString(), null, now());
            insertChecked(ctx, a);
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, a.id());
            return booked(a);
        });
    }

    /** The current state of a care-plan appointment (facility-checked); empty when it no longer exists. */
    public java.util.Optional<BookedVisit> carePlanVisit(TenantContext ctx, String id) {
        requireRole(ctx, CARE_PLAN_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id).filter(a -> ctx.canAccessFacility(a.facilityId())).map(SchedulingService::booked));
    }

    /** Cancels a still-open care-plan appointment (enrolment withdrawn, paused or discharged); a no-op when it is already closed. */
    public void cancelForCarePlan(TenantContext ctx, String id, String reason) {
        requireRole(ctx, CARE_PLAN_ROLES);
        tx.execute(ctx, () -> {
            var cur = repo.find(ctx.tenantId(), id).filter(a -> ctx.canAccessFacility(a.facilityId()));
            if (cur.isEmpty()) return null;
            Appointment a = cur.get();
            var to = Action.CANCEL.from(a.status());
            if (to.isEmpty()) return null;
            Appointment n = a.transition(to.get(), optional(reason, 300, "reason"), now());
            if (!repo.update(ctx.tenantId(), n, a.version())) throw new Failure(Kind.VERSION_CONFLICT, "appointment changed concurrently");
            audit.record(ctx, n.facilityId(), "BOOK_RESOURCE", n.id(), "Appointment " + n.id() + " " + a.status().db() + " -> " + to.get().db() + " (care plan)");
            FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "appointment", Action.CANCEL.db(), "patientId", n.patientId(), "status", to.get().db());
            return null;
        });
    }

    /** Recurring visits: fixed interval in days, count capped by the clinic setting recurrence_max_occurrences (UNSET = refused). All or none. */
    public List<Appointment> createSeries(TenantContext ctx, SeriesInput in, String key) {
        requireRole(ctx, OPERATE_ROLES);
        requireKey(key);
        if (in == null || in.first() == null) throw invalid("body is required");
        CreateInput first = validate(in.first());
        if (in.intervalDays() == null || in.intervalDays() < 1 || in.intervalDays() > 366) throw invalid("intervalDays must be between 1 and 366");
        if (in.occurrences() == null || in.occurrences() < 2) throw invalid("occurrences must be at least 2");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("series|" + in);
            var prior = replay(idempotency, ctx, key, hash, sid -> { var l = repo.bySeries(ctx.tenantId(), sid); l.forEach(x -> facility(ctx, x.facilityId())); return l; });
            if (prior.isPresent() && !prior.get().isEmpty()) return prior.get();
            int max = settings.intValue(ctx.tenantId(), Key.RECURRENCE_MAX_OCCURRENCES).orElseThrow(() -> conflict("recurrence_max_occurrences is UNSET; a clinic decision is required before recurring visits"));
            if (in.occurrences() > max) throw invalid("occurrences exceeds the clinic limit of " + max);
            String seriesId = UUID.randomUUID().toString();
            List<Appointment> out = new ArrayList<>();
            Instant now = now();
            for (int i = 0; i < in.occurrences(); i++) {
                long shift = (long) i * in.intervalDays();
                CreateInput c = new CreateInput(first.facilityId(), first.patientId(), first.visitTypeCode(), first.providerId(), first.roomId(),
                        first.startsAt().plus(shift, ChronoUnit.DAYS), first.endsAt().plus(shift, ChronoUnit.DAYS), first.channel());
                Appointment a = build(ctx, c, UUID.randomUUID().toString(), seriesId, now);
                insertChecked(ctx, a);
                out.add(a);
            }
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, seriesId);
            return out;
        });
    }

    public Appointment get(TenantContext ctx, String id) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> loadAllowed(ctx, id)); }

    public SchedulingRepository.Page<Appointment> list(TenantContext ctx, SchedulingRepository.Filter f, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public Appointment transition(TenantContext ctx, String id, Action action, String reason, long ifMatch) {
        requireRole(ctx, OPERATE_ROLES);
        if (action == null) throw invalid("action is required");
        String why = optional(reason, 300, "reason");
        return tx.execute(ctx, () -> {
            Appointment cur = loadAllowed(ctx, id);
            Status to = action.from(cur.status()).orElseThrow(() -> conflict("action " + action.db() + " is not allowed from status " + cur.status().db()));
            checkVersion(cur.version(), ifMatch);
            Appointment n = cur.transition(to, why, now());
            if (!repo.update(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "appointment changed concurrently");
            audit.record(ctx, n.facilityId(), "BOOK_RESOURCE", n.id(), "Appointment " + n.id() + " " + cur.status().db() + " -> " + to.db());
            FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "appointment", action.db(), "patientId", n.patientId(), "status", to.db());
            if (to == Status.CONFIRMED) remind(ctx, n);
            return n;
        });
    }

    /** No-show or unconfirmed visit moved to a new slot: the old one becomes rescheduled and points at the new one. */
    public Appointment reschedule(TenantContext ctx, String id, Instant startsAt, Instant endsAt, String providerId, String roomId, long ifMatch) {
        requireRole(ctx, OPERATE_ROLES);
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) throw invalid("startsAt and endsAt are required and endsAt must be after startsAt");
        String prov = optional(providerId, 120, "providerId"), room = optional(roomId, 120, "roomId");
        return tx.execute(ctx, () -> {
            Appointment cur = loadAllowed(ctx, id);
            if (!Appointment.canReschedule(cur.status())) throw conflict("an appointment in status " + cur.status().db() + " cannot be rescheduled");
            checkVersion(cur.version(), ifMatch);
            Instant now = now();
            Appointment next = new Appointment(UUID.randomUUID().toString(), cur.facilityId(), cur.patientId(), cur.visitTypeCode(), prov != null ? prov : cur.providerId(), room != null ? room : cur.roomId(),
                    micros(startsAt), micros(endsAt), Status.REQUESTED, cur.channel(), cur.seriesId(), null, null, ctx.actorId(), now, now, 1);
            Appointment old = cur.rescheduledTo(next.id(), now);
            if (!repo.update(ctx.tenantId(), old, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "appointment changed concurrently");   // frees the old slot first
            insertChecked(ctx, next);
            audit.record(ctx, cur.facilityId(), "BOOK_RESOURCE", cur.id(), "Appointment " + cur.id() + " rescheduled to " + next.id());
            return next;
        });
    }

    // ---- waitlist ----
    public WaitlistEntry addWait(TenantContext ctx, WaitInput in, String key) {
        requireRole(ctx, OPERATE_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String fac = required(in.facilityId(), 64, "facilityId"), pat = required(in.patientId(), 120, "patientId"), vt = required(in.visitTypeCode(), 40, "visitTypeCode");
        String prov = optional(in.providerId(), 120, "providerId");
        if (in.earliestAt() != null && in.latestAt() != null && in.latestAt().isBefore(in.earliestAt())) throw invalid("latestAt must not be before earliestAt");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("wait|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> repo.findWaitlist(ctx.tenantId(), id).map(w -> { facility(ctx, w.facilityId()); return w; })
                    .orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")));
            if (prior.isPresent()) return prior.get();
            facility(ctx, fac);
            patients.find(ctx, pat).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            activeVisitType(ctx, vt);
            Instant now = now();
            WaitlistEntry w = new WaitlistEntry(UUID.randomUUID().toString(), fac, pat, vt, prov, in.earliestAt(), in.latestAt(), WaitlistEntry.Status.WAITING, null, ctx.actorId(), now, now, 1);
            repo.insertWaitlist(ctx.tenantId(), w);
            FlowEvents.publish(events, ctx, fac, w.id(), "appointment_waitlist", "added", "patientId", pat, "status", "waiting");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, w.id());
            return w;
        });
    }

    public SchedulingRepository.Page<WaitlistEntry> waitlist(TenantContext ctx, WaitlistEntry.Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.waitlist(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** book (links an existing appointment of the same patient) or cancel. */
    public WaitlistEntry resolveWait(TenantContext ctx, String id, String action, String appointmentId, long ifMatch) {
        requireRole(ctx, OPERATE_ROLES);
        if (!"book".equals(action) && !"cancel".equals(action)) throw invalid("action must be book or cancel");
        return tx.execute(ctx, () -> {
            WaitlistEntry cur = repo.findWaitlist(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "waitlist entry not found"));
            facility(ctx, cur.facilityId());
            if (cur.status() != WaitlistEntry.Status.WAITING) throw conflict("waitlist entry is already " + cur.status().db());
            checkVersion(cur.version(), ifMatch);
            String apptId = null;
            if (action.equals("book")) {
                apptId = required(appointmentId, 120, "appointmentId");
                Appointment a = loadAllowed(ctx, apptId);
                if (!a.patientId().equals(cur.patientId())) throw conflict("the appointment belongs to another patient");
            }
            WaitlistEntry n = new WaitlistEntry(cur.id(), cur.facilityId(), cur.patientId(), cur.visitTypeCode(), cur.providerId(), cur.earliestAt(), cur.latestAt(),
                    action.equals("book") ? WaitlistEntry.Status.BOOKED : WaitlistEntry.Status.CANCELLED, apptId, cur.createdBy(), cur.createdAt(), now(), cur.version() + 1);
            if (!repo.updateWaitlist(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "waitlist entry changed concurrently");
            FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "appointment_waitlist", action, "patientId", n.patientId(), "status", n.status().db());
            return n;
        });
    }

    // ---- internals ----
    private CreateInput validate(CreateInput in) {
        if (in == null) throw invalid("body is required");
        if (in.startsAt() == null || in.endsAt() == null || !in.endsAt().isAfter(in.startsAt())) throw invalid("startsAt and endsAt are required and endsAt must be after startsAt");
        return new CreateInput(required(in.facilityId(), 64, "facilityId"), required(in.patientId(), 120, "patientId"), required(in.visitTypeCode(), 40, "visitTypeCode"),
                optional(in.providerId(), 120, "providerId"), optional(in.roomId(), 120, "roomId"), micros(in.startsAt()), micros(in.endsAt()), in.channel() == null ? Channel.DESK : in.channel());
    }

    private Appointment build(TenantContext ctx, CreateInput c, String id, String seriesId, Instant now) {
        facility(ctx, c.facilityId());
        patients.find(ctx, c.patientId()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
        activeVisitType(ctx, c.visitTypeCode());
        return new Appointment(id, c.facilityId(), c.patientId(), c.visitTypeCode(), c.providerId(), c.roomId(), c.startsAt(), c.endsAt(), Status.REQUESTED, c.channel(), seriesId, null, null, ctx.actorId(), now, now, 1);
    }

    private void activeVisitType(TenantContext ctx, String code) {
        VisitType v = repo.findVisitType(ctx.tenantId(), code).orElseThrow(() -> invalid("unknown visitTypeCode"));
        if (!v.active()) throw invalid("visit type is inactive");
    }

    /** No double booking: provider and room slots, with the clinic overbooking limit (UNSET = 0 extra). Locks serialise concurrent bookings. */
    private void insertChecked(TenantContext ctx, Appointment a) {
        int limit = settings.intValue(ctx.tenantId(), Key.OVERBOOKING_LIMIT).orElse(0);
        if (a.providerId() != null) slot(ctx, "provider", a.providerId(), a, limit);
        if (a.roomId() != null) slot(ctx, "room", a.roomId(), a, limit);
        repo.insert(ctx.tenantId(), a);
        audit.record(ctx, a.facilityId(), "BOOK_RESOURCE", a.id(), "Appointment " + a.id() + " booked");
        FlowEvents.publish(events, ctx, a.facilityId(), a.id(), "appointment", "created", "patientId", a.patientId(), "status", a.status().db());
    }

    private void slot(TenantContext ctx, String kind, String resourceId, Appointment a, int limit) {
        repo.lock(ctx.tenantId(), kind, resourceId);
        if (repo.countOverlapping(ctx.tenantId(), kind, resourceId, a.startsAt(), a.endsAt(), a.id()) > limit)
            throw conflict("SLOT_FULL: the " + kind + " is already booked for that time (overbooking limit " + limit + ")");
    }

    private void remind(TenantContext ctx, Appointment a) {
        settings.intValue(ctx.tenantId(), Key.REMINDER_LEAD_MINUTES).ifPresent(lead ->
                FlowEvents.publish(events, ctx, a.facilityId(), a.id(), "appointment", "reminder_requested", "patientId", a.patientId(), "remindAt", a.startsAt().minus(lead, ChronoUnit.MINUTES).toString()));
    }

    private Appointment loadAllowed(TenantContext ctx, String id) {
        Appointment a = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "appointment not found"));
        facility(ctx, a.facilityId());
        return a;
    }

    private Instant now() { return micros(Instant.now(clock)); }
}
