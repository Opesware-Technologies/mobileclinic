package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.api.InpatientDtos.*;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Critical-care (ICU/HDU/NICU) flowsheets typed from the TypeScript IcuNicuFlowsheetRecord (D420). Flag api.inpatient_acute (default OFF => 404). Append-only. */
@RestController
@RequestMapping("/api/v1/inpatient-acute/icu-flowsheets")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class IcuFlowsheetsController extends InpatientApi {
    private final InpatientService service;

    public IcuFlowsheetsController(InpatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public FlowsheetPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String unitType, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var page = service.flowsheets(gate(), patientId, unitType, cursor, bounded(limit));
        return new FlowsheetPage(page.items().stream().map(InpatientDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public FlowsheetView get(@PathVariable String id) { return InpatientDtos.view(service.getFlowsheet(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FlowsheetView record(@RequestBody FlowsheetRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return InpatientDtos.view(service.recordFlowsheet(ctx, new InpatientService.FlowsheetInput(in.unitType(), in.bedCode(), in.patientId(), in.sofaScore(), in.apacheIiScore(), in.rassSedationScore(),
                in.ventilatorMode(), in.fio2Pct(), in.peepCmH2o(), in.nicuPhototherapyActive(), in.kangarooMotherCare(), in.fluidBalanceMl24h()), key));
    }
}
