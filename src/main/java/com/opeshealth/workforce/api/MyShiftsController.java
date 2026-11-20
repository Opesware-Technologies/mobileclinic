package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.MyShiftsService;
import com.opeshealth.workforce.application.MyShiftsService.ShiftDetail;
import com.opeshealth.workforce.application.SelfServiceRepository;
import com.opeshealth.workforce.application.SelfServiceRepository.When;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.SelfService.*;
import com.opeshealth.workforce.domain.Shifts.Shift;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Staff self-service on the roster ("My shifts", mobile). Flag api.workforce (default OFF => 404). Every staff login role, own records only; approvals admin or
 * hr_payroll. The role is checked BEFORE any header, query or body is read. Writes: Idempotency-Key required; transitions: If-Match required (409 on mismatch).
 */
@RestController
@RequestMapping("/api/v1/workforce")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MyShiftsController extends WorkforceApi {
    private final MyShiftsService service;

    public MyShiftsController(MyShiftsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    // ---- views ------------------------------------------------------------------------------------------------------------------
    public record AttendanceView(String clockInDeviceAt, String clockInServerAt, String clockOutDeviceAt, String clockOutServerAt) {}
    public record FlagsView(Boolean late, Integer lateMinutes, Boolean earlyLeave, Integer earlyLeaveMinutes) {}
    public record MyShiftView(String id, String facilityId, String startTime, String endTime, String role, String assignedArea, String status, long version) {}
    public record MyShiftPage(List<MyShiftView> items, String nextCursor) {}
    public record MyShiftDetailView(MyShiftView shift, AttendanceView attendance, FlagsView flags, List<String> colleagues, boolean clockEnabled, boolean canClockIn, boolean canClockOut) {}
    public record TodayView(MyShiftDetailView shift) {}
    public record HoursView(String from, String to, long scheduledMinutes, long workedMinutes, int shiftCount) {}
    public record ClockRequest(String deviceTime) {}
    public record ColleagueShiftView(String id, String startTime, String endTime, String assignedArea) {}
    public record ColleagueView(String userId, String name, List<ColleagueShiftView> shifts) {}
    public record SwapOptionsView(List<ColleagueView> colleagues) {}
    public record SwapRequestBody(String kind, String targetUserId, String targetShiftId, String reason) {}
    public record SwapView(String id, String facilityId, String kind, String requesterShiftId, String requesterName, String targetUserName, String targetShiftId, String reason, String status,
                           String respondedAt, String decidedAt, String decisionNote, String createdAt, long version) {}
    public record SwapPage(List<SwapView> items, String nextCursor) {}
    public record DecisionBody(String note) {}
    public record TimeOffBody(String startDate, String endDate, String reason) {}
    public record TimeOffView(String id, String requesterName, String startDate, String endDate, String reason, String status, String decidedAt, String decisionNote, String createdAt, long version) {}
    public record TimeOffPage(List<TimeOffView> items, String nextCursor) {}
    public record UnavailabilityBody(String day, String note) {}
    public record UnavailabilityView(String id, String name, String day, String note, String status, String createdAt, long version) {}
    public record UnavailabilityList(List<UnavailabilityView> items) {}
    public record ConfigBody(Boolean clockEnabled, Integer clockInOpensMinutes, Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes, Integer reminderLeadMinutes) {}
    public record ConfigView(boolean clockEnabled, Integer clockInOpensMinutes, Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes, Integer reminderLeadMinutes, String updatedAt, long version) {}

    private static String s(Object o) { return o == null ? null : o.toString(); }
    static MyShiftView view(Shift x) { return new MyShiftView(x.id(), x.facilityId(), s(x.startTime()), s(x.endTime()), x.role(), x.assignedArea(), x.status().db(), x.version()); }
    static MyShiftDetailView view(ShiftDetail d) {
        var a = d.attendance();
        var f = d.flags();
        return new MyShiftDetailView(view(d.shift()), a == null ? null : new AttendanceView(s(a.clockInDeviceAt()), s(a.clockInServerAt()), s(a.clockOutDeviceAt()), s(a.clockOutServerAt())),
                new FlagsView(f.late(), f.lateMinutes(), f.earlyLeave(), f.earlyLeaveMinutes()), d.colleagues(), d.clockEnabled(), d.canClockIn(), d.canClockOut());
    }
    static SwapView view(SwapRequest r) {
        return new SwapView(r.id(), r.facilityId(), r.kind(), r.requesterShiftId(), r.requesterName(), r.targetUserName(), r.targetShiftId(), r.reason(), r.status(), s(r.respondedAt()), s(r.decidedAt()), r.decisionNote(), s(r.createdAt()), r.version());
    }
    static TimeOffView view(TimeOff t) { return new TimeOffView(t.id(), t.requesterName(), s(t.startDate()), s(t.endDate()), t.reason(), t.status(), s(t.decidedAt()), t.decisionNote(), s(t.createdAt()), t.version()); }
    static UnavailabilityView view(Unavailability u) { return new UnavailabilityView(u.id(), u.actorName(), s(u.day()), u.note(), u.status(), s(u.createdAt()), u.version()); }
    static ConfigView view(Config c) { return new ConfigView(c.clockEnabled(), c.clockInOpensMinutes(), c.lateGraceMinutes(), c.earlyLeaveGraceMinutes(), c.reminderLeadMinutes(), s(c.updatedAt()), c.version()); }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------
    private TenantContext self() { return gate(MyShiftsService.SELF_ROLES); }
    private TenantContext approver() { return gate(MyShiftsService.APPROVER_ROLES); }

    private static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new WorkforceException(Kind.INVALID, "invalid " + what + " (expected an ISO-8601 instant)"); }
    }

    static long ifMatch(String v) {
        if (v == null || v.isBlank()) throw new WorkforceException(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(v.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "invalid If-Match"); }
    }

    private static int lim(String v, int dflt) {
        if (v == null) return dflt;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "invalid limit"); }
    }

    private static Instant deviceTime(String raw) {
        if (raw == null || raw.isBlank()) return null;   // the device clock is optional; the server time is always recorded
        return instant(read(raw, ClockRequest.class).deviceTime(), "deviceTime");
    }

    // ---- my shifts --------------------------------------------------------------------------------------------------------------
    @GetMapping("/my-shifts")
    public MyShiftPage myShifts(@RequestParam(required = false) String when, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        var ctx = self();
        When w = parse(when == null ? "upcoming" : when, x -> When.valueOf(x.toUpperCase()), "when");
        var p = service.myShifts(ctx, w, instant(from, "from"), instant(to, "to"), cursor, lim(limit, 50));
        return new MyShiftPage(p.items().stream().map(MyShiftsController::view).toList(), p.nextCursor());
    }

    @GetMapping("/my-shifts/today")
    public TodayView today(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        var ctx = self();
        return new TodayView(service.today(ctx, instant(from, "from"), instant(to, "to")).map(MyShiftsController::view).orElse(null));
    }

    @GetMapping("/my-shifts/hours")
    public HoursView hours(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        var ctx = self();
        var h = service.hours(ctx, instant(from, "from"), instant(to, "to"));
        return new HoursView(h.from().toString(), h.to().toString(), h.scheduledMinutes(), h.workedMinutes(), h.shiftCount());
    }

    @GetMapping("/my-shifts/{id}")
    public MyShiftDetailView shift(@PathVariable String id) { var ctx = self(); return view(service.detail(ctx, id)); }

    @PostMapping("/my-shifts/{id}/clock-in")
    public MyShiftDetailView clockIn(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody(required = false) String raw) {
        var ctx = self();
        long v = ifMatch(ifm);
        requireKey(key);
        return view(service.clockIn(ctx, id, deviceTime(raw), v, key));
    }

    @PostMapping("/my-shifts/{id}/clock-out")
    public MyShiftDetailView clockOut(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody(required = false) String raw) {
        var ctx = self();
        long v = ifMatch(ifm);
        requireKey(key);
        return view(service.clockOut(ctx, id, deviceTime(raw), v, key));
    }

    @GetMapping("/my-shifts/{id}/swap-options")
    public SwapOptionsView swapOptions(@PathVariable String id) {
        var ctx = self();
        List<SelfServiceRepository.Colleague> cs = service.swapOptions(ctx, id);
        return new SwapOptionsView(cs.stream().map(c -> new ColleagueView(c.userId(), c.name(), c.shifts().stream().map(x -> new ColleagueShiftView(x.id(), s(x.startTime()), s(x.endTime()), x.assignedArea())).toList())).toList());
    }

    @PostMapping("/my-shifts/{id}/swap-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public SwapView requestSwap(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = self();
        requireKey(key);
        SwapRequestBody b = read(raw, SwapRequestBody.class);
        return view(service.requestSwap(ctx, id, b.kind(), b.targetUserId(), b.targetShiftId(), b.reason(), key));
    }

    // ---- swap requests ------------------------------------------------------------------------------------------------------------
    @GetMapping("/shift-swaps")
    public SwapPage swaps(@RequestParam(required = false) String box, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        var ctx = "approvals".equals(box) ? approver() : self();
        var p = service.swaps(ctx, box == null ? "mine" : box, status, cursor, lim(limit, 50));
        return new SwapPage(p.items().stream().map(MyShiftsController::view).toList(), p.nextCursor());
    }

    @GetMapping("/shift-swaps/{id}")
    public SwapView swap(@PathVariable String id) { var ctx = self(); return view(service.getSwap(ctx, id)); }

    @PostMapping("/shift-swaps/{id}/acceptance")
    public SwapView accept(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = self(); long v = ifMatch(ifm); requireKey(key);
        return view(service.respondSwap(ctx, id, true, v, key));
    }

    @PostMapping("/shift-swaps/{id}/declination")
    public SwapView decline(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = self(); long v = ifMatch(ifm); requireKey(key);
        return view(service.respondSwap(ctx, id, false, v, key));
    }

    @PostMapping("/shift-swaps/{id}/cancellation")
    public SwapView cancel(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = self(); long v = ifMatch(ifm); requireKey(key);
        return view(service.cancelSwap(ctx, id, v, key));
    }

    @PostMapping("/shift-swaps/{id}/approval")
    public SwapView approve(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                            @RequestBody(required = false) String raw) {
        var ctx = approver(); long v = ifMatch(ifm); requireKey(key);
        String note = raw == null || raw.isBlank() ? null : read(raw, DecisionBody.class).note();
        return view(service.decideSwap(ctx, id, true, note, v, key));
    }

    @PostMapping("/shift-swaps/{id}/rejection")
    public SwapView reject(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                           @RequestBody(required = false) String raw) {
        var ctx = approver(); long v = ifMatch(ifm); requireKey(key);
        return view(service.decideSwap(ctx, id, false, read(raw, DecisionBody.class).note(), v, key));
    }

    // ---- time off -----------------------------------------------------------------------------------------------------------------
    @GetMapping("/my-time-off")
    public TimeOffPage myTimeOff(@RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        var ctx = self();
        var p = service.myTimeOff(ctx, cursor, lim(limit, 50));
        return new TimeOffPage(p.items().stream().map(MyShiftsController::view).toList(), p.nextCursor());
    }

    @PostMapping("/my-time-off")
    @ResponseStatus(HttpStatus.CREATED)
    public TimeOffView requestTimeOff(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = self();
        requireKey(key);
        TimeOffBody b = read(raw, TimeOffBody.class);
        return view(service.requestTimeOff(ctx, date(b.startDate(), "startDate"), date(b.endDate(), "endDate"), b.reason(), key));
    }

    @PostMapping("/my-time-off/{id}/cancellation")
    public TimeOffView cancelTimeOff(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = self(); long v = ifMatch(ifm); requireKey(key);
        return view(service.cancelTimeOff(ctx, id, v, key));
    }

    @GetMapping("/time-off-requests")
    public TimeOffPage timeOffRequests(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        var ctx = approver();
        var p = service.timeOffRequests(ctx, status, cursor, lim(limit, 50));
        return new TimeOffPage(p.items().stream().map(MyShiftsController::view).toList(), p.nextCursor());
    }

    @PostMapping("/time-off-requests/{id}/approval")
    public TimeOffView approveTimeOff(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody(required = false) String raw) {
        var ctx = approver(); long v = ifMatch(ifm); requireKey(key);
        String note = raw == null || raw.isBlank() ? null : read(raw, DecisionBody.class).note();
        return view(service.decideTimeOff(ctx, id, true, note, v, key));
    }

    @PostMapping("/time-off-requests/{id}/rejection")
    public TimeOffView rejectTimeOff(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody(required = false) String raw) {
        var ctx = approver(); long v = ifMatch(ifm); requireKey(key);
        return view(service.decideTimeOff(ctx, id, false, read(raw, DecisionBody.class).note(), v, key));
    }

    // ---- unavailability ------------------------------------------------------------------------------------------------------------
    @GetMapping("/my-unavailability")
    public UnavailabilityList myUnavailability(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        var ctx = self();
        return new UnavailabilityList(service.myUnavailability(ctx, date(from, "from"), date(to, "to")).stream().map(MyShiftsController::view).toList());
    }

    @PostMapping("/my-unavailability")
    @ResponseStatus(HttpStatus.CREATED)
    public UnavailabilityView markUnavailable(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = self();
        requireKey(key);
        UnavailabilityBody b = read(raw, UnavailabilityBody.class);
        return view(service.markUnavailable(ctx, date(b.day(), "day"), b.note(), key));
    }

    @PostMapping("/my-unavailability/{id}/withdrawal")
    public UnavailabilityView withdraw(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = self(); long v = ifMatch(ifm); requireKey(key);
        return view(service.withdrawUnavailable(ctx, id, v, key));
    }

    @GetMapping("/staff-unavailability")
    public UnavailabilityList staffUnavailability(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        var ctx = approver();
        return new UnavailabilityList(service.staffUnavailability(ctx, date(from, "from"), date(to, "to")).stream().map(MyShiftsController::view).toList());
    }

    // ---- tenant settings -----------------------------------------------------------------------------------------------------------
    @GetMapping("/shift-self-service-config")
    public ConfigView config() { var ctx = self(); return view(service.config(ctx)); }

    @PutMapping("/shift-self-service-config")
    public ConfigView setConfig(@RequestHeader(value = "If-Match", required = false) String ifm, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = approver(); long v = ifMatch(ifm); requireKey(key);
        ConfigBody b = read(raw, ConfigBody.class);
        return view(service.setConfig(ctx, new MyShiftsService.ConfigInput(Boolean.TRUE.equals(b.clockEnabled()), b.clockInOpensMinutes(), b.lateGraceMinutes(), b.earlyLeaveGraceMinutes(), b.reminderLeadMinutes()), v, key));
    }
}
