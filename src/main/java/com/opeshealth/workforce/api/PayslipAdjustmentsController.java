package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.api.WorkforceDtos.*;
import com.opeshealth.workforce.application.PayrollRunService;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.domain.PayrollRuns.AdjustmentKind;
import com.opeshealth.workforce.domain.PayrollRuns.AdjustmentType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Draft adjustment lines on a payslip (V60420): HR adds or removes typed earnings/deductions while the payslip is DRAFT; the payslip is recomputed and every change is audited with
 * the actor and the reason. 409 once the payslip is submitted. If-Match is the PAYSLIP version. Role before headers and body.
 */
@RestController
@RequestMapping("/api/v1/workforce/payslips/{payslipId}/adjustments")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayslipAdjustmentsController extends WorkforceApi {
    private final PayrollRunService service;

    public PayslipAdjustmentsController(PayrollRunService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public AdjustmentList list(@PathVariable String payslipId) {
        return new AdjustmentList(service.adjustments(gate(StaffService.PAYSLIP_READ_ROLES), payslipId).stream().map(WorkforceDtos::view).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdjustmentView add(@PathVariable String payslipId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                              @RequestBody(required = false) String raw) {
        var ctx = gate(StaffService.ROLES);
        long v = PayrollRunsController.version(ifMatch);
        requireKey(key);
        AdjustmentRequest in = read(raw, AdjustmentRequest.class);
        var input = new PayrollRunService.AdjustmentInput(parse(in.kind(), AdjustmentKind::fromDb, "kind"), parse(in.type(), AdjustmentType::fromDb, "type"), in.amountXaf(), in.reason(), in.relatedPayslipId());
        return WorkforceDtos.view(service.addAdjustment(ctx, payslipId, v, input, key));
    }

    @PostMapping("/{adjustmentId}/removal")
    public AdjustmentView remove(@PathVariable String payslipId, @PathVariable String adjustmentId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(StaffService.ROLES);
        long v = PayrollRunsController.version(ifMatch);
        requireKey(key);
        AdjustmentRemovalRequest in = read(raw, AdjustmentRemovalRequest.class);
        return WorkforceDtos.view(service.removeAdjustment(ctx, payslipId, adjustmentId, v, in.reason(), key));
    }
}
