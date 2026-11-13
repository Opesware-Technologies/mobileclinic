package com.opeshealth.specialties.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.SpecialtiesDtos.*;
import com.opeshealth.specialties.application.ProgramsService;
import com.opeshealth.specialties.domain.Programs.PregnancyStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/specialties/pregnancy-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PregnancyRecordsController extends SpecialtiesApi {
    private final ProgramsService service;

    public PregnancyRecordsController(ProgramsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public PregnancyPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var page = service.pregnancies(gate(), patientId, parse(status, PregnancyStatus::fromDb, "status"), cursor, bounded(limit));
        return new PregnancyPage(page.items().stream().map(SpecialtiesDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PregnancyView get(@PathVariable String id) { return SpecialtiesDtos.view(service.getPregnancy(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PregnancyView enroll(@RequestBody PregnancyRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return SpecialtiesDtos.view(service.enrollPregnancy(ctx, new ProgramsService.PregnancyInput(in.patientId(), date(in.expectedDeliveryDate(), "expectedDeliveryDate"), in.gravidity(), in.parity(),
                parse(in.status(), PregnancyStatus::fromDb, "status"), in.riskFactors()), key));
    }
}
