package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.api.EmergencyDtos.*;
import com.opeshealth.hospital_operations.application.EmergencyService;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.Emergency.Code;
import com.opeshealth.hospital_operations.domain.Emergency.Status;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Emergency broadcasts (flag api.hospital_operations, default OFF => 404). Delivery is always {@code queued}: no live push exists (D484). */
@RestController
@RequestMapping("/api/v1/hospital-operations/emergency-broadcasts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyBroadcastsController extends OperationsApi {
    private final EmergencyService service;

    public EmergencyBroadcastsController(EmergencyService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public BroadcastPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String codeType, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), parse(status, Status::fromDb, "status"), parse(codeType, Code::fromDb, "codeType"), cursor, bounded(limit));
        return new BroadcastPage(page.items().stream().map(EmergencyDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public BroadcastView get(@PathVariable String id) { return EmergencyDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BroadcastView trigger(@RequestBody TriggerRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        if (in.codeType() == null) throw new OperationsException(Kind.INVALID, "codeType is required");
        return EmergencyDtos.view(service.trigger(ctx, new EmergencyService.TriggerInput(in.facilityId(), parse(in.codeType(), Code::fromDb, "codeType"), in.title(), in.location(), in.wardId(), in.patientId(), in.patientName(),
                in.initiatorName(), in.initiatorRole(), in.notes()), key));
    }

    @PostMapping("/{id}/acknowledge")
    public BroadcastView acknowledge(@PathVariable String id, @RequestBody AcknowledgeRequest in) { return EmergencyDtos.view(service.acknowledge(gate(), id, in.responderName(), in.role())); }

    @PostMapping("/{id}/checklist/{itemId}/toggle")
    public BroadcastView toggle(@PathVariable String id, @PathVariable String itemId, @RequestBody ToggleRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return EmergencyDtos.view(service.toggleChecklist(ctx, id, itemId, in.responderName(), key));
    }

    @PostMapping("/{id}/stand-down")
    public BroadcastView standDown(@PathVariable String id, @RequestBody StandDownRequest in) { return EmergencyDtos.view(service.standDown(gate(), id, in.resolverName())); }
}
