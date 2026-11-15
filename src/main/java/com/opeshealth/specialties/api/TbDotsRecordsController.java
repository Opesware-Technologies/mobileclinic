package com.opeshealth.specialties.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.TbDotsDtos.*;
import com.opeshealth.specialties.application.TbDotsService;
import com.opeshealth.specialties.domain.TbDots;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** TB DOTS enrolments (flag api.specialties, default OFF => 404). CLINICAL-RISK: roles are placeholders (D480). */
@RestController
@RequestMapping("/api/v1/specialties/tb-dots-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TbDotsRecordsController extends SpecialtiesApi {
    private final TbDotsService service;

    public TbDotsRecordsController(TbDotsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public TbDotsPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                           @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, parse(status, TbDots.Status::fromDb, "status"), cursor, bounded(limit));
        return new TbDotsPage(page.items().stream().map(TbDotsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public TbDotsView get(@PathVariable String id) { return TbDotsDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TbDotsView enroll(@RequestBody TbDotsRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return TbDotsDtos.view(service.enroll(ctx, new TbDotsService.Input(in.patientId(), date(in.enrollmentDate(), "enrollmentDate"), required(in.phase(), TbDots.Phase::fromWire, "phase"),
                required(in.geneXpertStatus(), TbDots.GeneXpert::fromWire, "geneXpertStatus"), in.adherencePct(), parse(in.status(), TbDots.Status::fromDb, "status")), key));
    }

    private static <E> E required(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) throw new com.opeshealth.specialties.application.SpecialtiesException(com.opeshealth.specialties.application.SpecialtiesException.Kind.INVALID, what + " is required");
        return parse(v, f, what);
    }
}
