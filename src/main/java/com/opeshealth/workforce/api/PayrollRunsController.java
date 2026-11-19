package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.api.WorkforceDtos.*;
import com.opeshealth.workforce.application.PayrollRunService;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Staff.PayslipStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Payroll runs (V60420): HR prepares and submits the run of a period; admin or accountant who neither prepared nor submitted it approves, rejects or pays the whole run at once.
 * The role is checked BEFORE any header or body is read (403 first); every write needs Idempotency-Key, and transitions need If-Match (the run version).
 */
@RestController
@RequestMapping("/api/v1/workforce/payroll-runs")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayrollRunsController extends WorkforceApi {
    private final PayrollRunService service;

    public PayrollRunsController(PayrollRunService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public PayrollRunPage list(@RequestParam(required = false) String periodMonth, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate(StaffService.PAYSLIP_READ_ROLES);
        var p = service.list(ctx, periodMonth, parse(status, PayslipStatus::fromDb, "status"), cursor, bounded(limit));
        return new PayrollRunPage(p.items().stream().map(WorkforceDtos::view).toList(), p.nextCursor());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PayrollRunView create(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(StaffService.ROLES);
        requireKey(key);
        PayrollRunRequest in = read(raw, PayrollRunRequest.class);
        return WorkforceDtos.view(service.create(ctx, new PayrollRunService.RunInput(in.periodMonth(), in.facilityId()), key));
    }

    @GetMapping("/{id}")
    public PayrollRunView get(@PathVariable String id) { return WorkforceDtos.view(service.get(gate(StaffService.PAYSLIP_READ_ROLES), id)); }

    /** The run's payslips (amount projection for an accountant-only reader, as on the payslip list). */
    @GetMapping("/{id}/payslips")
    public PayslipPage payslips(@PathVariable String id) {
        TenantContext ctx = gate(StaffService.PAYSLIP_READ_ROLES);
        boolean ids = StaffService.seesPayslipIdentifiers(ctx);
        return new PayslipPage(service.payslips(ctx, id).stream().map(p -> WorkforceDtos.view(p, ids)).toList(), null);
    }

    @PostMapping("/{id}/submission")
    public PayrollRunView submit(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(StaffService.ROLES);
        return WorkforceDtos.view(service.submit(ctx, id, version(ifMatch), requireKey(key)));
    }

    @PostMapping("/{id}/approval")
    public PayrollRunView approve(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(StaffService.APPROVE_PAY_ROLES);
        return WorkforceDtos.view(service.approve(ctx, id, version(ifMatch), requireKey(key)));
    }

    @PostMapping("/{id}/rejection")
    public PayrollRunView reject(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                 @RequestBody(required = false) String raw) {
        var ctx = gate(StaffService.APPROVE_PAY_ROLES);
        long v = version(ifMatch);
        requireKey(key);
        PayrollRunRejectionRequest in = read(raw, PayrollRunRejectionRequest.class);
        if (in.reason() == null || in.reason().isBlank()) throw new WorkforceException(Kind.INVALID, "reason is required");
        return WorkforceDtos.view(service.reject(ctx, id, v, in.reason(), key));
    }

    @PostMapping("/{id}/payment")
    public PayrollRunView pay(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(StaffService.APPROVE_PAY_ROLES);
        return WorkforceDtos.view(service.markPaid(ctx, id, version(ifMatch), requireKey(key)));
    }

    static long version(String h) {
        if (h == null || h.isBlank()) throw new WorkforceException(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(h.replace("\"", "").replace("W/", "").trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "invalid If-Match"); }
    }
}
