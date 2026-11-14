package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.api.WorkforceDtos.*;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.domain.Staff.PayslipStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** FINANCE/LEGAL-RISK: amounts come from the ported statutory rule (golden-vector parity) whose figures are NOT validated against current law (D39/D43). */
@RestController
@RequestMapping("/api/v1/workforce/payslips")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayslipsController extends WorkforceApi {
    private final StaffService service;

    public PayslipsController(StaffService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static long zero(Long v) { return v == null ? 0 : v; }

    @GetMapping
    public PayslipPage list(@RequestParam(required = false) String employeeId, @RequestParam(required = false) String periodMonth, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        var page = service.payslips(gate(), employeeId, periodMonth, parse(status, PayslipStatus::fromDb, "status"), cursor, bounded(limit));
        return new PayslipPage(page.items().stream().map(WorkforceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PayslipView get(@PathVariable String id) { return WorkforceDtos.view(service.getPayslip(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PayslipView generate(@RequestBody PayslipRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        if (in.baseSalaryXaf() == null) throw new com.opeshealth.workforce.application.WorkforceException(com.opeshealth.workforce.application.WorkforceException.Kind.INVALID, "baseSalaryXaf is required");
        return WorkforceDtos.view(service.generate(ctx, new StaffService.PayslipInput(in.employeeId(), in.periodMonth(), in.baseSalaryXaf(), zero(in.onCallAllowanceXaf()), zero(in.clinicalRiskAllowanceXaf()),
                zero(in.transportHousingAllowanceXaf()), in.paymentMethod()), key));
    }

    /** draft -> approved, by someone other than the generator. */
    @PostMapping("/{id}/approval")
    public PayslipView approve(@PathVariable String id) { return WorkforceDtos.view(service.approve(gate(), id)); }

    /** approved -> paid. */
    @PostMapping("/{id}/payment")
    public PayslipView pay(@PathVariable String id) { return WorkforceDtos.view(service.markPaid(gate(), id)); }

    /** Records the CNPS DIPE declaration (approved or paid slips only). */
    @PostMapping("/{id}/dipe-declaration")
    public PayslipView declare(@PathVariable String id) { return WorkforceDtos.view(service.declareDipe(gate(), id)); }
}
