package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.*;
import com.opeshealth.revenue_cycle.application.CashService;
import com.opeshealth.revenue_cycle.domain.Cash.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/payer-conventions")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayerConventionsController extends RevenueApi {
    private final CashService service;

    public PayerConventionsController(CashService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ConventionPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.conventions(gate(), parse(status, ConventionStatus::fromDb, "status"), cursor, bounded(limit));
        return new ConventionPage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ConventionView get(@PathVariable String id) { return RevenueDtos.view(service.getConvention(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConventionView register(@RequestBody ConventionRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return RevenueDtos.view(service.registerConvention(ctx, new CashService.ConventionInput(in.payerName(), parse(in.payerType(), PayerType::fromDb, "payerType"), in.negotiatedDiscountPct(), in.defaultCoPayPct(),
                in.annualCeilingPerBeneficiaryXaf(), parse(in.claimSubmissionChannel(), Channel::fromDb, "claimSubmissionChannel"), in.paymentTermsDays(), date(in.validFrom(), "validFrom"), date(in.validUntil(), "validUntil"),
                parse(in.status(), ConventionStatus::fromDb, "status"), in.contactPerson(), in.contactPhone()), key));
    }
}
