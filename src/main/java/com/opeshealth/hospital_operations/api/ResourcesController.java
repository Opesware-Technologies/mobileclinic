package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.api.OperationsDtos.*;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.domain.Operations.Category;
import com.opeshealth.hospital_operations.domain.Operations.ResourceStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/hospital-operations/resources")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ResourcesController extends OperationsApi {
    private final OperationsService service;

    public ResourcesController(OperationsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ResourcePage list(@RequestParam(required = false) String category, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.resources(gate(), parse(category, Category::fromDb, "category"), parse(status, ResourceStatus::fromDb, "status"), cursor, bounded(limit));
        return new ResourcePage(page.items().stream().map(OperationsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ResourceView get(@PathVariable String id) { return OperationsDtos.view(service.getResource(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResourceView create(@RequestBody ResourceRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return OperationsDtos.view(service.createResource(ctx, new OperationsService.ResourceInput(in.facilityId(), in.name(), parse(in.category(), Category::fromDb, "category"), in.description(),
                parse(in.status(), ResourceStatus::fromDb, "status"), in.location()), key));
    }

    /** Edits description, location and availability; existing bookings are kept but no new booking is accepted while the resource is not available. */
    @PutMapping("/{id}")
    public ResourceView update(@PathVariable String id, @RequestBody ResourceUpdate in) {
        return OperationsDtos.view(service.updateResource(gate(), id, in.description(), in.location(), parse(in.status(), ResourceStatus::fromDb, "status")));
    }
}
