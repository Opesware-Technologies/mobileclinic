package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.api.InpatientDtos.*;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient.BedStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inpatient-acute/beds")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BedsController extends InpatientApi {
    private final InpatientService service;

    public BedsController(InpatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public BedPage list(@RequestParam(required = false) String wardId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.beds(gate(), wardId, parse(status, BedStatus::fromDb, "status"), cursor, bounded(limit));
        return new BedPage(page.items().stream().map(InpatientDtos::view).toList(), page.nextCursor());
    }

    /** Sanitised: cleaning/reserved/available -> available. An occupied bed is rejected. */
    @PostMapping("/{id}/clean")
    public BedView clean(@PathVariable String id) { return InpatientDtos.view(service.markBedClean(gate(), id)); }
}
