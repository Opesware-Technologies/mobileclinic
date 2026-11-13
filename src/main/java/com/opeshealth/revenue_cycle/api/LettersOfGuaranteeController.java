package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.*;
import com.opeshealth.revenue_cycle.application.CashService;
import com.opeshealth.revenue_cycle.domain.Cash.LetterStatus;
import com.opeshealth.revenue_cycle.domain.Cash.Service;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/letters-of-guarantee")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LettersOfGuaranteeController extends RevenueApi {
    private final CashService service;

    public LettersOfGuaranteeController(CashService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public LetterPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                           @RequestParam(defaultValue = "50") int limit) {
        var page = service.letters(gate(), patientId, parse(status, LetterStatus::fromDb, "status"), cursor, bounded(limit));
        return new LetterPage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public LetterView get(@PathVariable String id) { return RevenueDtos.view(service.getLetter(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LetterView issue(@RequestBody LetterRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        List<Service> services = in.coveredServices() == null ? List.of() : in.coveredServices().stream().map(s -> parse(s, Service::fromDb, "coveredServices")).toList();
        return RevenueDtos.view(service.issueLetter(ctx, new CashService.LetterInput(in.patientId(), in.conventionId(), in.coveragePct(), in.ceilingAmountXaf(), services, date(in.issuedAt(), "issuedAt"),
                date(in.expiresAt(), "expiresAt"), in.diagnosisCode(), in.notes()), key));
    }

    /** CLINICAL-RISK (billing). Consumes part of the ceiling; an excess is rejected (TypeScript silently clamped it). */
    @PostMapping("/{id}/consumptions")
    public LetterView consume(@PathVariable String id, @RequestBody ConsumeRequest in) { return RevenueDtos.view(service.consume(gate(), id, in.amountXaf(), in.reference())); }
}
