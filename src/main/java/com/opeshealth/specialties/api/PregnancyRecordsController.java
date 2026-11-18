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
    private final com.opeshealth.platform.application.SensitiveReadAudit readAudit;

    public PregnancyRecordsController(ProgramsService service, TenantFeatureFlags flags, com.opeshealth.platform.application.SensitiveReadAudit readAudit) {
        super(flags);
        this.service = service;
        this.readAudit = readAudit;
    }

    @GetMapping
    public PregnancyPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var page = service.pregnancies(ctx, patientId, parse(status, PregnancyStatus::fromDb, "status"), cursor, bounded(limit));
        var views = page.items().stream().map(SpecialtiesDtos::view).toList();
        readAudit.recordReads(ctx, null, "pregnancy_record", views.stream().map(SpecialtiesDtos.PregnancyView::id).toList(), views.stream().map(SpecialtiesDtos.PregnancyView::patientId).toList(), true);   // W4: who listed which records
        return new PregnancyPage(views, page.nextCursor());
    }

    @GetMapping("/{id}")
    public PregnancyView get(@PathVariable String id) {
        var ctx = gate();
        var v = SpecialtiesDtos.view(service.getPregnancy(ctx, id));
        readAudit.recordReads(ctx, v.facilityId(), "pregnancy_record", java.util.List.of(v.id()), java.util.List.of(v.patientId()), false);   // W4: who viewed this record
        return v;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PregnancyView enroll(@RequestBody PregnancyRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return SpecialtiesDtos.view(service.enrollPregnancy(ctx, new ProgramsService.PregnancyInput(in.patientId(), date(in.expectedDeliveryDate(), "expectedDeliveryDate"), in.gravidity(), in.parity(),
                parse(in.status(), PregnancyStatus::fromDb, "status"), in.riskFactors()), key));
    }
}
