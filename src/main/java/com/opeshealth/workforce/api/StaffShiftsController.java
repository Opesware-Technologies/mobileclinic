package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.api.WorkforceDtos.*;
import com.opeshealth.workforce.application.ShiftService;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Typed staff shift roster (replaces the generic scaffold). Gated by property opes.api.v1.enabled and per-tenant flag api.workforce. */
@RestController
@RequestMapping("/api/v1/workforce/staff-shifts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StaffShiftsController extends WorkforceApi {
    private final ShiftService service;

    public StaffShiftsController(ShiftService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new WorkforceException(Kind.INVALID, "invalid " + what + " (expected an ISO-8601 instant)"); }
    }

    @GetMapping
    public ShiftPage list(@RequestParam(required = false) String userId, @RequestParam(required = false) String status, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                          @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), userId, parse(status, ShiftStatus::fromDb, "status"), instant(from, "from"), instant(to, "to"), cursor, bounded(limit));
        return new ShiftPage(page.items().stream().map(WorkforceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ShiftView get(@PathVariable String id) { return WorkforceDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftView schedule(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(ShiftService.MANAGE_ROLES);
        requireKey(key);
        ShiftRequest in = read(raw, ShiftRequest.class);
        return WorkforceDtos.view(service.schedule(ctx, new ShiftService.ShiftInput(in.facilityId(), in.userId(), in.userName(), instant(in.startTime(), "startTime"), instant(in.endTime(), "endTime"), in.role(), in.assignedArea()), key));
    }

    /** scheduled -> active. */
    @PostMapping("/{id}/start")
    public ShiftView start(@PathVariable String id) { return WorkforceDtos.view(service.start(gate(), id)); }

    /** active -> completed. */
    @PostMapping("/{id}/completion")
    public ShiftView complete(@PathVariable String id) { return WorkforceDtos.view(service.complete(gate(), id)); }

    /** scheduled or active -> absent; replaces deletion (the shift is kept and frees the person's slot). */
    @PostMapping("/{id}/absence")
    public ShiftView absent(@PathVariable String id) { return WorkforceDtos.view(service.markAbsent(gate(), id)); }
}
