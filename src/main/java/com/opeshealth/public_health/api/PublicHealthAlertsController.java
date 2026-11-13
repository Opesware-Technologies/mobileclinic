package com.opeshealth.public_health.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.public_health.api.PublicHealthDtos.*;
import com.opeshealth.public_health.application.AlertService;
import com.opeshealth.public_health.domain.Alert;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/public-health/public-health-alerts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicHealthAlertsController extends PublicHealthApi {
    private final AlertService service;

    public PublicHealthAlertsController(AlertService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public AlertPage list(@RequestParam(required = false) String category, @RequestParam(required = false) String severity, @RequestParam(required = false) String region,
                          @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), parse(category, Alert.Category::fromDb, "category"), parse(severity, Alert.Severity::fromDb, "severity"), region, cursor, bounded(limit));
        return new AlertPage(page.items().stream().map(PublicHealthDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public AlertView get(@PathVariable String id) { return PublicHealthDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AlertView publish(@RequestBody AlertRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return PublicHealthDtos.view(service.publish(ctx, new AlertService.AlertInput(in.title(), parse(in.category(), Alert.Category::fromDb, "category"), parse(in.severity(), Alert.Severity::fromDb, "severity"),
                in.description(), in.region(), in.actionRequired(), in.facilityId()), key));
    }
}
