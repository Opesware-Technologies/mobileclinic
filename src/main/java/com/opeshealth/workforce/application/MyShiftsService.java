package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.SelfServiceRepository.When;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.SelfService;
import com.opeshealth.workforce.domain.SelfService.*;
import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Staff self-service on the roster ("My shifts"). Every staff login role reads and acts on ITS OWN shifts only: "me" is the verified actor plus the employee linked
 * to it (workforce.employee_login_link); another person's shift answers 404. Clock in/out is off unless the tenant enables it; late / early-leave flags only appear
 * when the tenant set a grace period. Swap and cover requests: requester -> colleague of the same role accepts -> admin or hr_payroll approves (maker-checker: never
 * the requester or the colleague). Approval keeps both original shifts (status reassigned) and creates the colleague's new shift(s); the database refuses overlaps.
 * Time off is stored for HR approval (no leave module exists). Unavailable days are planning input. Every write: Idempotency-Key, If-Match on transitions, audit, outbox.
 */
public class MyShiftsService {
    /** The staff self-service set shared with pay slips and the staff profile (#337): accountant and research_officer have no roster self-service. */
    public static final Set<String> SELF_ROLES = PayConfigService.SELF_ROLES;
    public static final Set<String> APPROVER_ROLES = Set.of("admin", "hr_payroll");

    public record ShiftDetail(Shift shift, Attendance attendance, Flags flags, List<String> colleagues, boolean clockEnabled, boolean canClockIn, boolean canClockOut) {}
    public record Hours(Instant from, Instant to, long scheduledMinutes, long workedMinutes, int shiftCount) {}
    public record ConfigInput(boolean clockEnabled, Integer clockInOpensMinutes, Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes, Integer reminderLeadMinutes) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository roster;
    private final SelfServiceRepository repo;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public MyShiftsService(TenantScopedTransactions tx, WorkforceRepository roster, SelfServiceRepository repo, WorkforceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.roster = roster; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public MyShiftsService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit, "audit"); return this; }

    // ---- roles ----------------------------------------------------------------------------------------------------------------
    public static void requireSelf(TenantContext ctx) { requireRole(ctx, SELF_ROLES); }
    public static void requireApprover(TenantContext ctx) { requireRole(ctx, APPROVER_ROLES); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }

    // ---- settings -------------------------------------------------------------------------------------------------------------
    public Config config(TenantContext ctx) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> repo.config(ctx.tenantId()).orElse(Config.OFF));
    }

    public Config setConfig(TenantContext ctx, ConfigInput in, long ifMatch, String key) {
        requireApprover(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "config|" + in, () -> {
            Config cur = repo.config(ctx.tenantId()).orElse(Config.OFF);
            if (cur.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            Config next = valid(() -> new Config(in.clockEnabled(), in.clockInOpensMinutes(), in.lateGraceMinutes(), in.earlyLeaveGraceMinutes(), in.reminderLeadMinutes(), ctx.actorId(), now(), cur.version() + 1));
            if (!repo.saveConfig(ctx.tenantId(), next, cur.version())) throw new WorkforceException(Kind.VERSION_CONFLICT, "settings changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "shift-self-service", "Updated shift self-service settings to version " + next.version());
            return "config";
        }, id -> repo.config(ctx.tenantId()).orElse(Config.OFF)));
    }

    // ---- reading my shifts ----------------------------------------------------------------------------------------------------
    public Page<Shift> myShifts(TenantContext ctx, When when, Instant from, Instant to, String cursor, int limit) {
        requireSelf(ctx);
        if (when == When.RANGE) {
            if (from == null || to == null || !to.isAfter(from)) throw new WorkforceException(Kind.INVALID, "from and to are required for a range (to after from)");
            if (Duration.between(from, to).toDays() > 62) throw new WorkforceException(Kind.INVALID, "a range covers at most 62 days");
        }
        return tx.execute(ctx, () -> repo.myShifts(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId()), when, now(), from, to, cursor, Math.max(1, Math.min(limit, 200))));
    }

    public ShiftDetail detail(TenantContext ctx, String id) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> detailOf(ctx, mine(ctx, id, false)));
    }

    /** The current or next shift overlapping [from, to) (the caller's local day), or empty. */
    public Optional<ShiftDetail> today(TenantContext ctx, Instant from, Instant to) {
        requireSelf(ctx);
        if (from == null || to == null || !to.isAfter(from) || Duration.between(from, to).toHours() > 48) throw new WorkforceException(Kind.INVALID, "from and to are required (at most 48 hours apart)");
        return tx.execute(ctx, () -> {
            Set<String> ids = repo.selfIds(ctx.tenantId(), ctx.actorId());
            Instant now = now();
            List<Shift> day = repo.shiftsOverlapping(ctx.tenantId(), ids, from, to);
            Optional<Shift> pick = day.stream().filter(s -> s.status() == ShiftStatus.ACTIVE).findFirst()
                    .or(() -> day.stream().filter(s -> s.endTime().isAfter(now)).findFirst())
                    .or(() -> day.isEmpty() ? Optional.empty() : Optional.of(day.get(day.size() - 1)));
            return pick.map(s -> detailOf(ctx, s));
        });
    }

    public Hours hours(TenantContext ctx, Instant from, Instant to) {
        requireSelf(ctx);
        if (from == null || to == null || !to.isAfter(from) || Duration.between(from, to).toDays() > 62) throw new WorkforceException(Kind.INVALID, "from and to are required (at most 62 days apart)");
        return tx.execute(ctx, () -> {
            List<Shift> shifts = repo.shiftsOverlapping(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId()), from, to);
            Map<String, Attendance> att = repo.attendances(ctx.tenantId(), shifts.stream().map(Shift::id).toList()).stream().collect(Collectors.toMap(Attendance::shiftId, a -> a));
            long sched = 0, worked = 0;
            for (Shift s : shifts) {
                sched += clip(s.startTime(), s.endTime(), from, to);
                Attendance a = att.get(s.id());
                if (a != null && a.clockOutServerAt() != null) worked += clip(a.clockInServerAt(), a.clockOutServerAt(), from, to);
            }
            return new Hours(from, to, sched, worked, shifts.size());
        });
    }

    private static long clip(Instant a, Instant b, Instant from, Instant to) {
        Instant s = a.isBefore(from) ? from : a, e = b.isAfter(to) ? to : b;
        return e.isAfter(s) ? Duration.between(s, e).toMinutes() : 0;
    }

    private Shift mine(TenantContext ctx, String id, boolean forUpdate) {
        Shift s = roster.findShift(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "shift not found"));
        if (!repo.selfIds(ctx.tenantId(), ctx.actorId()).contains(s.userId())) throw new WorkforceException(Kind.NOT_FOUND, "shift not found");   // never reveal another person's shift
        return s;
    }

    private ShiftDetail detailOf(TenantContext ctx, Shift s) {
        Config c = repo.config(ctx.tenantId()).orElse(Config.OFF);
        Attendance a = repo.attendance(ctx.tenantId(), s.id()).orElse(null);
        Instant now = now();
        boolean canIn = c.clockEnabled() && a == null && s.status() == ShiftStatus.SCHEDULED && now.isBefore(s.endTime())
                && (c.clockInOpensMinutes() == null || !now.isBefore(s.startTime().minus(c.clockInOpensMinutes(), ChronoUnit.MINUTES)));
        boolean canOut = c.clockEnabled() && a != null && a.clockOutServerAt() == null && s.status() == ShiftStatus.ACTIVE;
        return new ShiftDetail(s, a, Flags.of(c, s.startTime(), s.endTime(), a), repo.colleagues(ctx.tenantId(), s), c.clockEnabled(), canIn, canOut);
    }

    // ---- clock in / out ---------------------------------------------------------------------------------------------------------
    public ShiftDetail clockIn(TenantContext ctx, String id, Instant deviceAt, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "clock-in|" + id + "|" + deviceAt, () -> {
            Config c = repo.config(ctx.tenantId()).orElse(Config.OFF);
            if (!c.clockEnabled()) throw new WorkforceException(Kind.STATE_CONFLICT, "clock in / out is not enabled for this organisation");
            Shift s = mine(ctx, id, true);
            if (s.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + s.version());
            if (s.status() != ShiftStatus.SCHEDULED || repo.attendance(ctx.tenantId(), id).isPresent()) throw new WorkforceException(Kind.STATE_CONFLICT, "this shift is already started or closed");
            Instant now = now();
            if (!now.isBefore(s.endTime())) throw new WorkforceException(Kind.STATE_CONFLICT, "this shift has already ended");
            if (c.clockInOpensMinutes() != null && now.isBefore(s.startTime().minus(c.clockInOpensMinutes(), ChronoUnit.MINUTES))) throw new WorkforceException(Kind.STATE_CONFLICT, "clock-in is not open yet for this shift");
            repo.insertAttendance(ctx.tenantId(), new Attendance(id, ctx.actorId(), deviceAt, now, null, null, 1));
            if (!roster.saveShift(ctx.tenantId(), s, s.moveTo(ShiftStatus.ACTIVE))) throw new WorkforceException(Kind.VERSION_CONFLICT, "shift changed concurrently");
            events.publish(ctx, s.facilityId(), id, "staff_shift", "workforce.shift.clocked_in", "{\"shiftId\":\"" + id + "\"}");
            audit.record(ctx, s.facilityId(), "CLOCK_IN_SHIFT", id, "Clocked in to shift " + id + " (server " + now + ", device " + deviceAt + ")");
            return id;
        }, x -> detailOf(ctx, mine(ctx, x, false))));
    }

    public ShiftDetail clockOut(TenantContext ctx, String id, Instant deviceAt, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "clock-out|" + id + "|" + deviceAt, () -> {
            Config c = repo.config(ctx.tenantId()).orElse(Config.OFF);
            if (!c.clockEnabled()) throw new WorkforceException(Kind.STATE_CONFLICT, "clock in / out is not enabled for this organisation");
            Shift s = mine(ctx, id, true);
            if (s.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + s.version());
            Attendance a = repo.attendance(ctx.tenantId(), id).orElseThrow(() -> new WorkforceException(Kind.STATE_CONFLICT, "clock in first"));
            if (s.status() != ShiftStatus.ACTIVE || a.clockOutServerAt() != null) throw new WorkforceException(Kind.STATE_CONFLICT, "this shift is not in progress");
            Instant now = now();
            if (!repo.clockOut(ctx.tenantId(), id, deviceAt, now, a.version())) throw new WorkforceException(Kind.VERSION_CONFLICT, "attendance changed concurrently");
            if (!roster.saveShift(ctx.tenantId(), s, s.moveTo(ShiftStatus.COMPLETED))) throw new WorkforceException(Kind.VERSION_CONFLICT, "shift changed concurrently");
            events.publish(ctx, s.facilityId(), id, "staff_shift", "workforce.shift.clocked_out", "{\"shiftId\":\"" + id + "\"}");
            audit.record(ctx, s.facilityId(), "CLOCK_OUT_SHIFT", id, "Clocked out of shift " + id + " (server " + now + ", device " + deviceAt + ")");
            return id;
        }, x -> detailOf(ctx, mine(ctx, x, false))));
    }

    // ---- swap / cover ------------------------------------------------------------------------------------------------------------
    /** Colleagues of the same role (facility of the shift) with their scheduled shifts within 14 days either side, for choosing a swap or a cover. Names only. */
    public List<SelfServiceRepository.Colleague> swapOptions(TenantContext ctx, String shiftId) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> {
            Shift s = mine(ctx, shiftId, false);
            return repo.sameRoleColleagues(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId()), s.role(), s.facilityId(), later(now(), s.startTime().minus(14, ChronoUnit.DAYS)), s.endTime().plus(14, ChronoUnit.DAYS));
        });
    }

    public SwapRequest requestSwap(TenantContext ctx, String shiftId, String kind, String targetUserId, String targetShiftId, String reason, String key) {
        requireSelf(ctx);
        if (kind == null || !SelfService.SWAP_KINDS.contains(kind)) throw new WorkforceException(Kind.INVALID, "kind must be swap or cover");
        if (targetUserId == null || targetUserId.isBlank()) throw new WorkforceException(Kind.INVALID, "targetUserId is required");
        if (kind.equals("swap") == (targetShiftId == null || targetShiftId.isBlank())) throw new WorkforceException(Kind.INVALID, "a swap names the colleague's shift (targetShiftId); a cover does not");
        if (reason != null && reason.length() > 500) throw new WorkforceException(Kind.INVALID, "reason is limited to 500 characters");
        return tx.execute(ctx, () -> idem(ctx, key, "swap|" + shiftId + "|" + kind + "|" + targetUserId + "|" + targetShiftId + "|" + reason, () -> {
            Shift mine = mine(ctx, shiftId, false);
            Set<String> me = repo.selfIds(ctx.tenantId(), ctx.actorId());
            if (mine.status() != ShiftStatus.SCHEDULED || !mine.startTime().isAfter(now())) throw new WorkforceException(Kind.STATE_CONFLICT, "only an upcoming scheduled shift can be swapped or covered");
            if (me.contains(targetUserId)) throw new WorkforceException(Kind.INVALID, "choose a colleague, not yourself");
            String targetName;
            if (kind.equals("swap")) {
                Shift theirs = roster.findShift(ctx.tenantId(), targetShiftId, false).orElseThrow(() -> new WorkforceException(Kind.INVALID, "the colleague's shift was not found"));
                if (!theirs.userId().equals(targetUserId) || theirs.status() != ShiftStatus.SCHEDULED || !theirs.startTime().isAfter(now()))
                    throw new WorkforceException(Kind.INVALID, "the colleague's shift must be an upcoming scheduled shift of that colleague");
                if (!theirs.role().equals(mine.role())) throw new WorkforceException(Kind.INVALID, "a swap is only between people of the same role on shift");
                targetName = theirs.userName();
            } else {
                targetName = repo.nameOfRosterUserWithRole(ctx.tenantId(), targetUserId, mine.role()).orElseThrow(() -> new WorkforceException(Kind.INVALID, "a cover is only by a colleague of the same role on shift"));
            }
            SwapRequest r = new SwapRequest(UUID.randomUUID().toString(), mine.facilityId(), kind, mine.id(), mine.userId(), ctx.actorId(), mine.userName(), targetUserId, targetName,
                    kind.equals("swap") ? targetShiftId : null, blankToNull(reason), "pending_colleague", null, null, null, null, null, now(), 1);
            try {
                repo.insertSwap(ctx.tenantId(), r);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new WorkforceException(Kind.STATE_CONFLICT, "this shift already has an open swap or cover request");
            }
            swapEvent(ctx, r, "requested");
            audit.record(ctx, r.facilityId(), "REQUEST_SHIFT_SWAP", r.id(), "Requested " + kind + " of shift " + mine.id());
            return r.id();
        }, x -> visibleSwap(ctx, x)));
    }

    public Page<SwapRequest> swaps(TenantContext ctx, String box, String status, String cursor, int limit) {
        if ("approvals".equals(box)) requireApprover(ctx); else requireSelf(ctx);
        if (!Set.of("mine", "incoming", "approvals").contains(box)) throw new WorkforceException(Kind.INVALID, "box must be mine, incoming or approvals");
        if (status != null && !SelfService.SWAP_STATUSES.contains(status)) throw new WorkforceException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> repo.swaps(ctx.tenantId(), box.equals("approvals") ? "all" : box, repo.selfIds(ctx.tenantId(), ctx.actorId()),
                box.equals("approvals") && status == null ? "pending_approval" : status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 100))));
    }

    public SwapRequest getSwap(TenantContext ctx, String id) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> visibleSwap(ctx, id));
    }

    /** A party to the request, or an approver whose facilities include it; otherwise 404. Also the replay loader. */
    private SwapRequest visibleSwap(TenantContext ctx, String id) {
        {
            SwapRequest r = repo.findSwap(ctx.tenantId(), id, false).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "request not found"));
            Set<String> me = repo.selfIds(ctx.tenantId(), ctx.actorId());
            boolean party = me.contains(r.requesterUserId()) || me.contains(r.targetUserId());
            boolean approver = ctx.roles().stream().anyMatch(APPROVER_ROLES::contains) && (r.facilityId() == null || ctx.canAccessFacility(r.facilityId()));
            if (!party && !approver) throw new WorkforceException(Kind.NOT_FOUND, "request not found");
            return r;
        }
    }

    /** The colleague accepts (-> pending_approval) or declines. */
    public SwapRequest respondSwap(TenantContext ctx, String id, boolean accept, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "swap-respond|" + id + "|" + accept, () -> {
            SwapRequest r = loadSwap(ctx, id, ifMatch);
            if (!repo.selfIds(ctx.tenantId(), ctx.actorId()).contains(r.targetUserId())) throw new WorkforceException(Kind.NOT_FOUND, "request not found");
            if (!r.status().equals("pending_colleague")) throw new WorkforceException(Kind.STATE_CONFLICT, "this request is no longer waiting for you");
            SwapRequest next = r.with(accept ? "pending_approval" : "declined", ctx.actorId(), now(), null, null, null);
            save(ctx, r, next);
            swapEvent(ctx, next, accept ? "accepted" : "declined");
            audit.record(ctx, r.facilityId(), "RESPOND_SHIFT_SWAP", id, (accept ? "Accepted" : "Declined") + " " + r.kind() + " request " + id);
            return id;
        }, x -> visibleSwap(ctx, x)));
    }

    public SwapRequest cancelSwap(TenantContext ctx, String id, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "swap-cancel|" + id, () -> {
            SwapRequest r = loadSwap(ctx, id, ifMatch);
            if (!repo.selfIds(ctx.tenantId(), ctx.actorId()).contains(r.requesterUserId())) throw new WorkforceException(Kind.NOT_FOUND, "request not found");
            if (!r.open()) throw new WorkforceException(Kind.STATE_CONFLICT, "this request is already closed");
            SwapRequest next = r.with("cancelled", r.respondedByActor(), r.respondedAt(), null, null, null);
            save(ctx, r, next);
            audit.record(ctx, r.facilityId(), "CANCEL_SHIFT_SWAP", id, "Cancelled " + r.kind() + " request " + id);
            return id;
        }, x -> visibleSwap(ctx, x)));
    }

    /** HR / manager decision. Approve: both original shifts become reassigned and the colleague's new shift(s) are created (same times, area and role). */
    public SwapRequest decideSwap(TenantContext ctx, String id, boolean approve, String note, long ifMatch, String key) {
        requireApprover(ctx);
        if (note != null && note.length() > 500) throw new WorkforceException(Kind.INVALID, "note is limited to 500 characters");
        if (!approve && (note == null || note.isBlank())) throw new WorkforceException(Kind.INVALID, "a rejection needs a note");
        return tx.execute(ctx, () -> idem(ctx, key, "swap-decide|" + id + "|" + approve + "|" + note, () -> {
            SwapRequest r = loadSwap(ctx, id, ifMatch);
            if (r.facilityId() != null && !ctx.canAccessFacility(r.facilityId())) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!r.status().equals("pending_approval")) throw new WorkforceException(Kind.STATE_CONFLICT, "this request is not waiting for approval");
            Set<String> me = repo.selfIds(ctx.tenantId(), ctx.actorId());
            if (ctx.actorId().equals(r.requestedByActor()) || ctx.actorId().equals(r.respondedByActor()) || me.contains(r.requesterUserId()) || me.contains(r.targetUserId()))
                throw new WorkforceException(Kind.SEPARATION_OF_DUTIES, "a party to the request cannot decide it");
            if (approve) reassign(ctx, r);
            SwapRequest next = r.with(approve ? "approved" : "rejected", r.respondedByActor(), r.respondedAt(), ctx.actorId(), now(), blankToNull(note));
            save(ctx, r, next);
            swapEvent(ctx, next, approve ? "approved" : "rejected");
            audit.record(ctx, r.facilityId(), approve ? "APPROVE_SHIFT_SWAP" : "REJECT_SHIFT_SWAP", id, (approve ? "Approved " : "Rejected ") + r.kind() + " request " + id);
            return id;
        }, x -> visibleSwap(ctx, x)));
    }

    private void reassign(TenantContext ctx, SwapRequest r) {
        Shift a = roster.findShift(ctx.tenantId(), r.requesterShiftId(), true).orElseThrow();
        if (a.status() != ShiftStatus.SCHEDULED) throw new WorkforceException(Kind.STATE_CONFLICT, "the requester's shift is no longer scheduled");
        Shift b = null;
        if (r.targetShiftId() != null) {
            b = roster.findShift(ctx.tenantId(), r.targetShiftId(), true).orElseThrow();
            if (b.status() != ShiftStatus.SCHEDULED) throw new WorkforceException(Kind.STATE_CONFLICT, "the colleague's shift is no longer scheduled");
        }
        if (!roster.saveShift(ctx.tenantId(), a, a.moveTo(ShiftStatus.REASSIGNED))) throw new WorkforceException(Kind.VERSION_CONFLICT, "shift changed concurrently");
        if (b != null && !roster.saveShift(ctx.tenantId(), b, b.moveTo(ShiftStatus.REASSIGNED))) throw new WorkforceException(Kind.VERSION_CONFLICT, "shift changed concurrently");
        List<Shift> created = new ArrayList<>();
        created.add(copy(ctx, a, r.targetUserId(), r.targetUserName()));
        if (b != null) created.add(copy(ctx, b, r.requesterUserId(), r.requesterName()));
        for (Shift s : created) {
            if (roster.overlappingShiftExists(ctx.tenantId(), s.userId(), s.startTime(), s.endTime())) throw new WorkforceException(Kind.SHIFT_OVERLAP, "the new shift would overlap another shift of the same person");
            try {
                roster.insertShift(ctx.tenantId(), s);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new WorkforceException(Kind.SHIFT_OVERLAP, "the new shift would overlap another shift of the same person");
            }
            events.publish(ctx, s.facilityId(), s.id(), "staff_shift", "workforce.shift.scheduled", "{\"shiftId\":\"" + s.id() + "\",\"swapRequestId\":\"" + r.id() + "\"}");
            audit.record(ctx, s.facilityId(), "CREATE_SHIFT", s.id(), "Created shift " + s.id() + " from approved " + r.kind() + " request " + r.id());
        }
    }

    private Shift copy(TenantContext ctx, Shift from, String userId, String userName) {
        return new Shift(UUID.randomUUID().toString(), from.facilityId(), userId, userName, from.startTime(), from.endTime(), from.role(), from.assignedArea(), ShiftStatus.SCHEDULED, ctx.actorId(), now(), 1);
    }

    private SwapRequest loadSwap(TenantContext ctx, String id, long ifMatch) {
        SwapRequest r = repo.findSwap(ctx.tenantId(), id, true).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "request not found"));
        if (r.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + r.version());
        return r;
    }

    private void save(TenantContext ctx, SwapRequest before, SwapRequest after) {
        if (!repo.saveSwap(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "request changed concurrently");
    }

    private void swapEvent(TenantContext ctx, SwapRequest r, String what) {
        events.publish(ctx, r.facilityId(), r.id(), "shift_swap_request", "workforce.shift_swap." + what, "{\"swapRequestId\":\"" + r.id() + "\",\"actor\":\"" + json(ctx.actorId()) + "\"}");
    }

    // ---- time off -------------------------------------------------------------------------------------------------------------------
    public TimeOff requestTimeOff(TenantContext ctx, LocalDate start, LocalDate end, String reason, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "time-off|" + start + "|" + end + "|" + reason, () -> {
            String name = repo.rosterName(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId())).orElse(null);
            String fac = requesterFacility(ctx);
            TimeOff t = valid(() -> new TimeOff(UUID.randomUUID().toString(), fac, ctx.actorId(), name, start, end, blankToNull(reason), "pending", null, null, null, now(), 1));
            repo.insertTimeOff(ctx.tenantId(), t);
            events.publish(ctx, t.facilityId(), t.id(), "time_off_request", "workforce.time_off.requested", "{\"timeOffRequestId\":\"" + t.id() + "\",\"actor\":\"" + json(ctx.actorId()) + "\"}");
            audit.record(ctx, t.facilityId(), "REQUEST_TIME_OFF", t.id(), "Requested time off " + start + " to " + end);
            return t.id();
        }, x -> repo.findTimeOff(ctx.tenantId(), x, false).orElseThrow()));
    }

    public Page<TimeOff> myTimeOff(TenantContext ctx, String cursor, int limit) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> repo.timeOff(ctx.tenantId(), ctx.actorId(), null, null, cursor, Math.max(1, Math.min(limit, 100))));
    }

    public Page<TimeOff> timeOffRequests(TenantContext ctx, String status, String cursor, int limit) {
        requireApprover(ctx);
        if (status != null && !SelfService.TIME_OFF_STATUSES.contains(status)) throw new WorkforceException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> repo.timeOff(ctx.tenantId(), null, status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 100))));
    }

    public TimeOff cancelTimeOff(TenantContext ctx, String id, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "time-off-cancel|" + id, () -> {
            TimeOff t = loadTimeOff(ctx, id, ifMatch);
            if (!t.requestedByActor().equals(ctx.actorId())) throw new WorkforceException(Kind.NOT_FOUND, "request not found");
            if (!t.status().equals("pending")) throw new WorkforceException(Kind.STATE_CONFLICT, "only a pending request can be cancelled");
            saveTimeOff(ctx, t, "cancelled", null, null, null);
            audit.record(ctx, t.facilityId(), "CANCEL_TIME_OFF", id, "Cancelled time-off request " + id);
            return id;
        }, x -> repo.findTimeOff(ctx.tenantId(), x, false).orElseThrow()));
    }

    public TimeOff decideTimeOff(TenantContext ctx, String id, boolean approve, String note, long ifMatch, String key) {
        requireApprover(ctx);
        if (note != null && note.length() > 500) throw new WorkforceException(Kind.INVALID, "note is limited to 500 characters");
        if (!approve && (note == null || note.isBlank())) throw new WorkforceException(Kind.INVALID, "a rejection needs a note");
        return tx.execute(ctx, () -> idem(ctx, key, "time-off-decide|" + id + "|" + approve + "|" + note, () -> {
            TimeOff t = loadTimeOff(ctx, id, ifMatch);
            if (!ctx.canAccessFacility(t.facilityId())) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!t.status().equals("pending")) throw new WorkforceException(Kind.STATE_CONFLICT, "this request is already decided");
            if (t.requestedByActor().equals(ctx.actorId())) throw new WorkforceException(Kind.SEPARATION_OF_DUTIES, "you cannot decide your own request");
            saveTimeOff(ctx, t, approve ? "approved" : "rejected", ctx.actorId(), now(), blankToNull(note));
            events.publish(ctx, t.facilityId(), id, "time_off_request", "workforce.time_off." + (approve ? "approved" : "rejected"), "{\"timeOffRequestId\":\"" + id + "\",\"actor\":\"" + json(ctx.actorId()) + "\"}");
            audit.record(ctx, t.facilityId(), "DECIDE_TIME_OFF", id, (approve ? "Approved" : "Rejected") + " time-off request " + id);
            return id;
        }, x -> repo.findTimeOff(ctx.tenantId(), x, false).orElseThrow()));
    }

    /**
     * The facility a time-off request / unavailable day belongs to, so HR and admins only see and decide their own facilities' requests (like swaps):
     * the requester's single assigned facility when the token names exactly one, else the facility of their most recent roster shift, else organisation-wide (null).
     */
    private String requesterFacility(TenantContext ctx) {
        Set<String> f = ctx.allowedFacilityIds();
        if (f.size() == 1 && !f.contains(TenantContext.ALL_FACILITIES)) return f.iterator().next();
        return repo.rosterFacility(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId())).orElse(null);
    }

    private TimeOff loadTimeOff(TenantContext ctx, String id, long ifMatch) {
        TimeOff t = repo.findTimeOff(ctx.tenantId(), id, true).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "request not found"));
        if (t.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + t.version());
        return t;
    }

    private void saveTimeOff(TenantContext ctx, TimeOff t, String status, String decider, Instant at, String note) {
        TimeOff a = new TimeOff(t.id(), t.facilityId(), t.requestedByActor(), t.requesterName(), t.startDate(), t.endDate(), t.reason(), status, decider, at, note, t.createdAt(), t.version());
        if (!repo.saveTimeOff(ctx.tenantId(), t, a)) throw new WorkforceException(Kind.VERSION_CONFLICT, "request changed concurrently");
    }

    // ---- unavailable days -----------------------------------------------------------------------------------------------------------
    public Unavailability markUnavailable(TenantContext ctx, LocalDate day, String note, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "unavailable|" + day + "|" + note, () -> {
            if (day == null) throw new WorkforceException(Kind.INVALID, "day is required");
            if (repo.activeUnavailabilityExists(ctx.tenantId(), ctx.actorId(), day)) throw new WorkforceException(Kind.STATE_CONFLICT, "this day is already marked unavailable");
            String name = repo.rosterName(ctx.tenantId(), repo.selfIds(ctx.tenantId(), ctx.actorId())).orElse(null);
            Unavailability u = valid(() -> new Unavailability(UUID.randomUUID().toString(), requesterFacility(ctx), ctx.actorId(), name, day, blankToNull(note), "active", now(), null, 1));
            repo.insertUnavailability(ctx.tenantId(), u);
            audit.record(ctx, u.facilityId(), "RECORD_UNAVAILABILITY", u.id(), "Marked " + day + " unavailable");
            return u.id();
        }, x -> repo.findUnavailability(ctx.tenantId(), x, false).orElseThrow()));
    }

    public Unavailability withdrawUnavailable(TenantContext ctx, String id, long ifMatch, String key) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> idem(ctx, key, "unavailable-withdraw|" + id, () -> {
            Unavailability u = repo.findUnavailability(ctx.tenantId(), id, true).filter(x -> x.actorId().equals(ctx.actorId())).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "day not found"));
            if (u.version() != ifMatch) throw new WorkforceException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + u.version());
            if (!u.status().equals("active")) throw new WorkforceException(Kind.STATE_CONFLICT, "already withdrawn");
            if (!repo.withdrawUnavailability(ctx.tenantId(), id, now(), u.version())) throw new WorkforceException(Kind.VERSION_CONFLICT, "changed concurrently");
            audit.record(ctx, u.facilityId(), "WITHDRAW_UNAVAILABILITY", id, "Withdrew unavailable day " + u.day());
            return id;
        }, x -> repo.findUnavailability(ctx.tenantId(), x, false).orElseThrow()));
    }

    public List<Unavailability> myUnavailability(TenantContext ctx, LocalDate from, LocalDate to) {
        requireSelf(ctx);
        checkDays(from, to);
        return tx.execute(ctx, () -> repo.unavailability(ctx.tenantId(), ctx.actorId(), null, from, to));
    }

    public List<Unavailability> staffUnavailability(TenantContext ctx, LocalDate from, LocalDate to) {
        requireApprover(ctx);
        checkDays(from, to);
        return tx.execute(ctx, () -> repo.unavailability(ctx.tenantId(), null, ctx.allowedFacilityIds(), from, to));
    }

    private static void checkDays(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || to.toEpochDay() - from.toEpochDay() > 92) throw new WorkforceException(Kind.INVALID, "from and to are required (at most 92 days apart)");
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------------
    /** Runs {@code work} once per Idempotency-Key (inside the caller's transaction); a replay with the same request returns {@code load(resultId)}. */
    private <T> T idem(TenantContext ctx, String key, String material, Supplier<String> work, Function<String, T> load) {
        String hash = IdempotencyKeys.sha256("my-shifts|" + ctx.actorId() + "|" + material);
        if (key != null && idempotency != null) {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load.apply(prior.get().resultId());
            }
        }
        String id = work.get();
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, id);
        return load.apply(id);
    }

    private static <T> T valid(Supplier<T> s) {
        try {
            return s.get();
        } catch (SelfServiceValidationException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
    }

    private static Instant later(Instant a, Instant b) { return a.isAfter(b) ? a : b; }
    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String json(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
