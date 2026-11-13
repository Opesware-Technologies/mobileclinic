package com.opeshealth.specialties.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.SpecialtiesDtos.*;
import com.opeshealth.specialties.application.ProgramsService;
import com.opeshealth.specialties.domain.Programs.HivStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** CLINICAL-RISK and highly confidential: read access excludes platform staff (D38). */
@RestController
@RequestMapping("/api/v1/specialties/hiv-program-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class HivProgramRecordsController extends SpecialtiesApi {
    private final ProgramsService service;

    public HivProgramRecordsController(ProgramsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public HivPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                        @RequestParam(defaultValue = "50") int limit) {
        var page = service.hivRecords(gate(), patientId, parse(status, HivStatus::fromDb, "status"), cursor, bounded(limit));
        return new HivPage(page.items().stream().map(SpecialtiesDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public HivView get(@PathVariable String id) { return SpecialtiesDtos.view(service.getHiv(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HivView enroll(@RequestBody HivRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return SpecialtiesDtos.view(service.enrollHiv(ctx, new ProgramsService.HivInput(in.patientId(), date(in.enrollmentDate(), "enrollmentDate"), in.artStartDate() == null ? null : date(in.artStartDate(), "artStartDate"),
                in.regimen(), in.latestViralLoad(), in.latestCd4(), parse(in.status(), HivStatus::fromDb, "status")), key));
    }
}
