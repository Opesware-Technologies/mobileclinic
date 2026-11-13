package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.api.InpatientDtos.*;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient.WardCategory;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.http.HttpStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inpatient-acute/wards")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WardsController extends InpatientApi {
    private final InpatientService service;

    public WardsController(InpatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public WardPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.wards(gate(), cursor, bounded(limit));
        return new WardPage(page.items().stream().map(InpatientDtos::view).toList(), page.nextCursor());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WardView create(@RequestBody WardRequest in) {
        var ctx = gate();
        return InpatientDtos.view(service.createWard(ctx, in.facilityId(), in.name(), parse(in.category(), WardCategory::fromDb, "category"), in.capacity()));
    }

    @PostMapping("/{id}/beds")
    @ResponseStatus(HttpStatus.CREATED)
    public BedView addBed(@PathVariable String id, @RequestBody BedRequest in) { return InpatientDtos.view(service.addBed(gate(), id, in.label())); }
}
