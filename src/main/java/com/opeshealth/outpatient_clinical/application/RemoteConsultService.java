package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Remote consultation requests (TypeScript createRemoteConsultRequest, updateRemoteConsultStatus, getRemoteConsults*, and FollowUpTracker.handleEscalateTeleConsult).
 *
 * <p>Ported exactly: a new request starts QUEUED; any status may follow any other; notes/duration are replaced only when supplied; COMPLETED stamps completedAt.
 * The TypeScript has NO routing rule: no inbox, no automatic assignment and no "Senior Clinician Inbox" text exist in it (D80), so none is invented here; a
 * clinician inbox is simply {@code list(status=queued)}. Deliberate fixes: server-generated ids (TypeScript used {@code rc-<millis>}, which collides),
 * the requester is the authenticated actor when not given (TypeScript fell back to a hard-coded doctor name), the consultant is a required input on
 * escalation (TypeScript hard-coded one), the meeting URL is supplied by the caller (TypeScript hard-coded a host), the clinic number comes from the patient
 * record (TypeScript fell back to the fabricated "MC-FOLLOWUP"), unknown ids are a 404 (TypeScript returned false silently), no hard delete exists.
 */
public class RemoteConsultService {
    public static final Set<String> WRITE_ROLES = Set.of("clinician", "admin");

    public record CreateInput(String patientId, String requestingClinician, String consultantName, RemoteConsult.Priority priority, RemoteConsult.Type consultationType, String reason, String meetingUrl) {}

    public record Escalated(RemoteConsult consult, FollowUp followUp) {}

    private final TenantScopedTransactions tx;
    private final ConsultRepository consults;
    private final OutpatientRepository outpatient;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public RemoteConsultService(TenantScopedTransactions tx, ConsultRepository consults, OutpatientRepository outpatient, PatientDirectory patients, OutpatientEvents events,
                                IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.consults = consults; this.outpatient = outpatient; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Page<RemoteConsult> list(TenantContext ctx, RemoteConsult.Status status, String patientId, String cursor, int limit) {
        requireRole(ctx, TriageService.READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> consults.list(ctx.tenantId(), status, patientId, ctx.allowedFacilityIds(), cursor, l));
    }

    public RemoteConsult get(TenantContext ctx, String id) {
        requireRole(ctx, TriageService.READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public RemoteConsult create(TenantContext ctx, CreateInput in, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (in.priority() == null) throw new OutpatientException(Kind.INVALID, "priority is required");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("remote-consult|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = consults.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            var pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            RemoteConsult c = build(ctx, pt.facilityId(), pt.id(), pt.fullName(), pt.clinicNumber(), in.requestingClinician(), in.consultantName(), in.priority(), in.consultationType(), in.reason(),
                    in.meetingUrl(), null);
            consults.insert(ctx.tenantId(), c, ctx.actorId());
            events.publish(ctx, c.facilityId(), c.id(), "remote_consult", "outpatient_clinical.remote_consult.requested",
                    "{\"consultId\":\"" + c.id() + "\",\"patientId\":\"" + c.patientId() + "\",\"priority\":\"" + c.priority().db() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, c.id());
            return c;
        });
    }

    /** Any status can follow any other (as in TypeScript). Notes and duration replace the stored value only when supplied; COMPLETED (re)stamps completedAt. */
    public RemoteConsult updateStatus(TenantContext ctx, String id, RemoteConsult.Status status, String notes, Integer durationMinutes) {
        requireRole(ctx, WRITE_ROLES);
        if (status == null) throw new OutpatientException(Kind.INVALID, "status is required");
        if (durationMinutes != null && durationMinutes <= 0) throw new OutpatientException(Kind.INVALID, "durationMinutes must be positive");
        return tx.execute(ctx, () -> {
            RemoteConsult cur = load(ctx, id);
            consults.updateStatus(ctx.tenantId(), id, status, notes, durationMinutes, now());
            events.publish(ctx, cur.facilityId(), id, "remote_consult", "outpatient_clinical.remote_consult.status_changed", "{\"consultId\":\"" + id + "\",\"status\":\"" + status.db() + "\"}");
            return load(ctx, id);
        });
    }

    /**
     * FollowUpTracker.handleEscalateTeleConsult: queue a consult for the follow-up's patient (urgent when the follow-up REQUIRES_VISIT, otherwise routine; reason
     * "Follow-Up Review (&lt;due date&gt;): &lt;reason&gt;"; requester = the follow-up's assigned staff; video) and mark the follow-up CONTACTED with the note
     * "Scheduled remote specialist tele-consultation for &lt;reason&gt;", in one transaction.
     */
    public Escalated escalateFollowUp(TenantContext ctx, String followUpId, String consultantName, String meetingUrl, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (consultantName == null || consultantName.isBlank()) throw new OutpatientException(Kind.INVALID, "consultantName is required");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("escalate-follow-up|" + followUpId + "|" + consultantName + "|" + meetingUrl);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = consults.find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return new Escalated(replayed, outpatient.findFollowUp(ctx.tenantId(), followUpId).orElseThrow());
                }
            }
            FollowUp fu = outpatient.findFollowUp(ctx.tenantId(), followUpId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "follow-up not found"));
            if (!ctx.canAccessFacility(fu.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            var pt = patients.find(ctx, fu.patientId()).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            RemoteConsult c = build(ctx, fu.facilityId(), pt.id(), pt.fullName(), pt.clinicNumber(), fu.assignedStaff(), consultantName,
                    fu.status() == FollowUp.Status.REQUIRES_VISIT ? RemoteConsult.Priority.URGENT : RemoteConsult.Priority.ROUTINE, RemoteConsult.Type.VIDEO,
                    "Follow-Up Review (" + fu.dueDate() + "): " + fu.reason(), meetingUrl, fu.id());
            consults.insert(ctx.tenantId(), c, ctx.actorId());
            outpatient.updateFollowUpStatus(ctx.tenantId(), fu.id(), FollowUp.Status.CONTACTED, now(), "Scheduled remote specialist tele-consultation for " + fu.reason(), ctx.actorId());
            events.publish(ctx, c.facilityId(), c.id(), "remote_consult", "outpatient_clinical.remote_consult.requested",
                    "{\"consultId\":\"" + c.id() + "\",\"patientId\":\"" + c.patientId() + "\",\"priority\":\"" + c.priority().db() + "\",\"followUpId\":\"" + fu.id() + "\"}");
            events.publish(ctx, fu.facilityId(), fu.id(), "follow_up", "outpatient_clinical.follow_up.status_changed", "{\"followUpId\":\"" + fu.id() + "\",\"status\":\"contacted\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, c.id());
            return new Escalated(c, outpatient.findFollowUp(ctx.tenantId(), fu.id()).orElseThrow());
        });
    }

    private RemoteConsult build(TenantContext ctx, String facilityId, String patientId, String patientName, String clinicNumber, String requester, String consultant,
                                RemoteConsult.Priority priority, RemoteConsult.Type type, String reason, String meetingUrl, String followUpId) {
        String who = requester == null || requester.isBlank() ? ctx.actorId() : requester.trim();
        try {
            return new RemoteConsult(UUID.randomUUID().toString(), facilityId, patientId, patientName, clinicNumber, who, blank(consultant), priority, RemoteConsult.Status.QUEUED, reason,
                    blank(meetingUrl), type, null, null, followUpId, now(), null, 1);
        } catch (ClinicalValidationException e) {
            throw new OutpatientException(Kind.INVALID, e.getMessage());
        }
    }

    private RemoteConsult load(TenantContext ctx, String id) {
        RemoteConsult c = consults.find(ctx.tenantId(), id).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "remote consult not found"));
        if (!ctx.canAccessFacility(c.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return c;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
