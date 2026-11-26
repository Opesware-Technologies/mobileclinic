package com.opeshealth.outpatient_clinical.application.flow;

import static com.opeshealth.outpatient_clinical.application.flow.FlowSupport.*;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket.*;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ServicePoint;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Module 3 Queue & Patient Flow (D1306-D1309), BUILD from the blueprint: check-in token, per-service-point queue, called, served, routed, exit, location trail
 * and derived waits. The wait target is a clinic setting (UNSET = no target state is reported); the token day uses the clinic time zone setting, UTC while UNSET.
 */
public class QueueService {
    public record CheckInInput(String facilityId, String patientId, String servicePointCode, String appointmentId) {}
    public record ServicePointInput(String code, String nameEn, String nameFr, Boolean active, String kind) {
        public ServicePointInput(String code, String nameEn, String nameFr, Boolean active) { this(code, nameEn, nameFr, active, null); }
    }
    /** A ticket with derived wait figures: {@code targetState} is UNSET, WITHIN or EXCEEDED. */
    public record TicketView(QueueTicket ticket, long currentWaitMinutes, Integer targetMinutes, String targetState) {}
    /** Patient-free board row for a waiting-room display. */
    public record BoardRow(String tokenLabel, String status) {}

    private final TenantScopedTransactions tx;
    private final QueueRepository repo;
    private final FlowSettingsService settings;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public QueueService(TenantScopedTransactions tx, QueueRepository repo, FlowSettingsService settings, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.settings = settings; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public QueueService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeOperate(TenantContext ctx) { requireRole(ctx, OPERATE_ROLES); }

    // ---- service points (admin) ----
    public List<ServicePoint> servicePoints(TenantContext ctx) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> repo.servicePoints(ctx.tenantId())); }

    public ServicePoint createServicePoint(TenantContext ctx, ServicePointInput in, String key) {
        requireRole(ctx, CONFIG_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String code = required(in.code(), 40, "code"), en = required(in.nameEn(), 120, "nameEn"), fr = required(in.nameFr(), 120, "nameFr");
        String kind = kind(in.kind());
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("sp|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> repo.findServicePoint(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")));
            if (prior.isPresent()) return prior.get();
            if (repo.findServicePoint(ctx.tenantId(), code).isPresent()) throw conflict("service point code already exists");
            Instant now = now();
            ServicePoint p = new ServicePoint(code, en, fr, in.active() == null || in.active(), ctx.actorId(), now, now, 1, kind);
            repo.insertServicePoint(ctx.tenantId(), p);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", code, "Queue service point " + code + " created");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, code);
            return p;
        });
    }

    public ServicePoint updateServicePoint(TenantContext ctx, String code, ServicePointInput in, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        if (in == null) throw invalid("body is required");
        String en = required(in.nameEn(), 120, "nameEn"), fr = required(in.nameFr(), 120, "nameFr");
        String kind = kind(in.kind());
        return tx.execute(ctx, () -> {
            ServicePoint cur = repo.findServicePoint(ctx.tenantId(), code).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "service point not found"));
            checkVersion(cur.version(), ifMatch);
            ServicePoint n = new ServicePoint(code, en, fr, in.active() == null ? cur.active() : in.active(), cur.createdBy(), cur.createdAt(), now(), cur.version() + 1, kind == null ? cur.kind() : kind);
            if (!repo.updateServicePoint(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "service point changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", code, "Queue service point " + code + " updated (version " + n.version() + ")");
            return n;
        });
    }

    // ---- tickets ----
    public TicketView checkIn(TenantContext ctx, CheckInInput in, String key) {
        requireRole(ctx, OPERATE_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String fac = required(in.facilityId(), 64, "facilityId"), pat = required(in.patientId(), 120, "patientId"), sp = required(in.servicePointCode(), 40, "servicePointCode");
        String appt = optional(in.appointmentId(), 120, "appointmentId");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("ticket|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> view(ctx, loadAllowed(ctx, id)));
            if (prior.isPresent()) return prior.get();
            facility(ctx, fac);
            patients.find(ctx, pat).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            activePoint(ctx, sp);
            Instant now = now();
            LocalDate day = now.atZone(zone(ctx)).toLocalDate();
            int n = repo.nextToken(ctx.tenantId(), fac, sp, day);
            QueueTicket t = new QueueTicket(UUID.randomUUID().toString(), fac, pat, appt, String.format("%s-%03d", sp, n), sp, Status.WAITING, now, null, null, ctx.actorId(), now, 1, List.of());
            repo.insert(ctx.tenantId(), t);
            repo.insertMovement(ctx.tenantId(), t.id(), new Movement(1, sp, now, null, null, null));
            FlowEvents.publish(events, ctx, fac, t.id(), "queue_ticket", "checked_in", "patientId", pat, "servicePoint", sp, "status", "waiting");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, t.id());
            return view(ctx, repo.find(ctx.tenantId(), t.id()).orElseThrow());
        });
    }

    public TicketView get(TenantContext ctx, String id) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> view(ctx, loadAllowed(ctx, id))); }

    public List<TicketView> list(TenantContext ctx, QueueRepository.Filter f, String cursor, int limit, String[] nextCursor) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            var p = repo.page(ctx.tenantId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200)));
            nextCursor[0] = p.nextCursor();
            return p.items().stream().map(t -> view(ctx, t)).toList();
        });
    }

    public List<QueueRepository.Count> counts(TenantContext ctx) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> repo.counts(ctx.tenantId(), ctx.allowedFacilityIds())); }

    /** Waiting-room display feed: token labels and status only, no patient data. */
    public List<BoardRow> board(TenantContext ctx, String facilityId, String servicePointCode) {
        requireRole(ctx, READ_ROLES);
        String fac = required(facilityId, 64, "facilityId");
        return tx.execute(ctx, () -> {
            facility(ctx, fac);
            return repo.board(ctx.tenantId(), fac, servicePointCode).stream().map(t -> new BoardRow(t.tokenLabel(), t.status().db())).toList();
        });
    }

    public TicketView transition(TenantContext ctx, String id, Action action, String nextServicePoint, String reason, long ifMatch) {
        return transition(ctx, id, action, nextServicePoint, reason, null, ifMatch);
    }

    /**
     * A ticket transition. On ROUTE, {@code assignedClinicianId} optionally names the clinician who will see the patient: only when the next stop is a
     * consultation or procedure room (by kind), and the clinician must be active staff of the ticket's facility. Routing without one clears the assignment.
     */
    public TicketView transition(TenantContext ctx, String id, Action action, String nextServicePoint, String reason, String assignedClinicianId, long ifMatch) {
        requireRole(ctx, OPERATE_ROLES);
        String clinician = optional(assignedClinicianId, 120, "assignedClinicianId");
        if (clinician != null && action != Action.ROUTE) throw invalid("assignedClinicianId is only set when routing the ticket");
        if (action == null) throw invalid("action is required");
        String next = optional(nextServicePoint, 40, "servicePointCode"), why = optional(reason, 300, "reason");
        if (action == Action.ROUTE && next == null) throw invalid("servicePointCode (the next service point) is required to route");
        return tx.execute(ctx, () -> {
            QueueTicket cur = loadAllowed(ctx, id);
            Status to = action.from(cur.status()).orElseThrow(() -> conflict("action " + action.db() + " is not allowed from status " + cur.status().db()));
            checkVersion(cur.version(), ifMatch);
            Instant now = now();
            Movement last = cur.movements().get(cur.movements().size() - 1);
            String point = cur.servicePointCode();
            String assigned = cur.assignedClinicianId();
            switch (action) {
                case CALL -> repo.updateMovement(ctx.tenantId(), id, new Movement(last.seq(), last.servicePointCode(), last.enteredAt(), now, null, null));
                case SERVE -> repo.updateMovement(ctx.tenantId(), id, new Movement(last.seq(), last.servicePointCode(), last.enteredAt(), last.calledAt(), now, null));
                case ROUTE -> {
                    ServicePoint target = activePoint(ctx, next);
                    if (clinician != null) {
                        if (!"consultation".equals(target.kind()) && !"procedure".equals(target.kind()))
                            throw invalid("a clinician is assigned only when routing to a consultation or procedure service point (kind)");
                        if (staff != null && !staff.isActiveStaff(ctx.tenantId(), clinician, cur.facilityId()))
                            throw invalid("assignedClinicianId is not an active staff member of this facility");
                    }
                    assigned = clinician;
                    repo.updateMovement(ctx.tenantId(), id, new Movement(last.seq(), last.servicePointCode(), last.enteredAt(), last.calledAt(), last.servedAt(), now));
                    repo.insertMovement(ctx.tenantId(), id, new Movement(last.seq() + 1, next, now, null, null, null));
                    point = next;
                }
                case EXIT -> repo.updateMovement(ctx.tenantId(), id, new Movement(last.seq(), last.servicePointCode(), last.enteredAt(), last.calledAt(), last.servedAt(), now));
            }
            QueueTicket n = new QueueTicket(cur.id(), cur.facilityId(), cur.patientId(), cur.appointmentId(), cur.tokenLabel(), point, to, cur.checkedInAt(),
                    to == Status.EXITED ? now : null, to == Status.EXITED ? why : null, cur.createdBy(), now, cur.version() + 1, List.of(), assigned);
            if (!repo.update(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "ticket changed concurrently");
            if (assigned != null && action == Action.ROUTE)
                FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "queue_ticket", action.db(), "patientId", n.patientId(), "servicePoint", point, "status", to.db(), "assignedClinicianId", assigned);
            else
                FlowEvents.publish(events, ctx, n.facilityId(), n.id(), "queue_ticket", action.db(), "patientId", n.patientId(), "servicePoint", point, "status", to.db());
            return view(ctx, repo.find(ctx.tenantId(), id).orElseThrow());
        });
    }

    // ---- internals ----
    private TicketView view(TenantContext ctx, QueueTicket t) {
        Instant now = now();
        Movement last = t.movements().isEmpty() ? null : t.movements().get(t.movements().size() - 1);
        long wait = last == null ? 0 : last.waitMinutes(now);
        Integer target = settings.intValue(ctx.tenantId(), Key.WAIT_TARGET_MINUTES).orElse(null);
        String state = target == null ? "UNSET" : (wait > target ? "EXCEEDED" : "WITHIN");
        return new TicketView(t, wait, target, state);
    }

    private ZoneId zone(TenantContext ctx) { return settings.value(ctx.tenantId(), Key.QUEUE_TIMEZONE).map(ZoneId::of).orElse(ZoneId.of("UTC")); }

    private ServicePoint activePoint(TenantContext ctx, String code) {
        ServicePoint p = repo.findServicePoint(ctx.tenantId(), code).orElseThrow(() -> invalid("unknown servicePointCode"));
        if (!p.active()) throw invalid("service point is inactive");
        return p;
    }

    private static String kind(String k) {
        if (k == null || k.isBlank()) return null;
        String v = k.trim().toLowerCase(java.util.Locale.ROOT);
        if (!ServicePoint.KINDS.contains(v)) throw invalid("kind must be one of " + new java.util.TreeSet<>(ServicePoint.KINDS));
        return v;
    }

    /** Is a subject an active staff member of a facility (named-clinician assignment)? Not wired = not checked. */
    public interface StaffDirectory { boolean isActiveStaff(String tenantId, String subjectId, String facilityId); }
    private StaffDirectory staff;
    public QueueService withStaff(StaffDirectory staff) { this.staff = staff; return this; }

    private QueueTicket loadAllowed(TenantContext ctx, String id) {
        QueueTicket t = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "ticket not found"));
        facility(ctx, t.facilityId());
        return t;
    }

    private Instant now() { return micros(Instant.now(clock)); }
}
