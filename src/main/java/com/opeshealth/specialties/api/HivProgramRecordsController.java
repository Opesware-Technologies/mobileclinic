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
    private final com.opeshealth.platform.application.SensitiveReadAudit readAudit;

    public HivProgramRecordsController(ProgramsService service, TenantFeatureFlags flags, com.opeshealth.platform.application.SensitiveReadAudit readAudit) {
        super(flags);
        this.service = service;
        this.readAudit = readAudit;
    }

    @GetMapping
    public HivPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                        @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var page = service.hivRecords(ctx, patientId, parse(status, HivStatus::fromDb, "status"), cursor, bounded(limit));
        var views = page.items().stream().map(SpecialtiesDtos::view).toList();
        readAudit.recordReads(ctx, null, "hiv_program_record", views.stream().map(SpecialtiesDtos.HivView::id).toList(), views.stream().map(SpecialtiesDtos.HivView::patientId).toList(), true);   // W4: who listed which records
        return new HivPage(views, page.nextCursor());
    }

    @GetMapping("/{id}")
    public HivView get(@PathVariable String id) {
        var ctx = gate();
        var v = SpecialtiesDtos.view(service.getHiv(ctx, id));
        readAudit.recordReads(ctx, v.facilityId(), "hiv_program_record", java.util.List.of(v.id()), java.util.List.of(v.patientId()), false);   // W4: who viewed this record
        return v;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HivView enroll(@RequestBody HivRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return SpecialtiesDtos.view(service.enrollHiv(ctx, new ProgramsService.HivInput(in.patientId(), date(in.enrollmentDate(), "enrollmentDate"), in.artStartDate() == null ? null : date(in.artStartDate(), "artStartDate"),
                in.regimen(), in.latestViralLoad(), in.latestCd4(), parse(in.status(), HivStatus::fromDb, "status")), key));
    }
}
