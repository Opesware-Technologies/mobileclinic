package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.*;
import com.opeshealth.revenue_cycle.application.CashService;
import com.opeshealth.revenue_cycle.domain.Cash.ShiftStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/cashier-shifts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CashierShiftsController extends RevenueApi {
    private final CashService service;

    public CashierShiftsController(CashService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ShiftPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.shifts(gate(), parse(status, ShiftStatus::fromDb, "status"), cursor, bounded(limit));
        return new ShiftPage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    /** id "current" = the signed-in user's own open shift (404 when none is open); a cashier reads only their own shifts. */
    @GetMapping("/{id}")
    public ShiftView get(@PathVariable String id) { return RevenueDtos.view(service.getShift(gate(), id)); }

    /** Opens the calling cashier's shift (admin or the cashier themself; the shift's cashier is always the signed-in user); payments they record while it is open are attributed to it. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftView open(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(CashService.SHIFT_WRITE_ROLES);
        requireKey(key);
        ShiftRequest in = read(raw, ShiftRequest.class);
        return RevenueDtos.view(service.openShift(ctx, new CashService.ShiftInput(in.facilityId(), in.cashierName(), in.deskName(), in.openingFloatXaf(), in.notes()), key));
    }

    @PostMapping("/{id}/close")
    public ShiftView close(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate(CashService.SHIFT_WRITE_ROLES);
        CloseShiftRequest in = read(raw, CloseShiftRequest.class);
        return RevenueDtos.view(service.closeShift(ctx, id, in.countedPhysicalCashXaf(), in.supervisorSignOff(), in.notes()));
    }
}
