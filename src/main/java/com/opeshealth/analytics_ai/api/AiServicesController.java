package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.AiGovernanceService;
import com.opeshealth.analytics_ai.application.AiGovernanceService.Decision;
import com.opeshealth.analytics_ai.application.AiGovernanceService.Monitoring;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 84 AI services governance (flag api.ai_services, default OFF, 404 when OFF). Records a human's accept / edit / reject of an AI suggestion with a
 * sign-off reference, and clinic-entered model-monitoring metrics. Both logs are insert-only (no PUT/PATCH/DELETE, so no If-Match). No model is called.
 */
@RestController
@RequestMapping("/api/v1/analytics-ai/ai-services")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AiServicesController {
    public record DecisionRequest(String facilityId, String suggestionRef, String decision, String editedText, String reason, String signoffReference) {}
    public record DecisionView(String id, String facilityId, String suggestionRef, String decision, String editedText, String reason, String signoffReference, String decidedBy, String createdAt) {}
    public record DecisionPage(List<DecisionView> items, String nextCursor) {}
    public record MonitoringRequest(String facilityId, String modelName, String modelVersion, String metricName, BigDecimal metricValue, Integer sampleSize, String periodStart, String periodEnd, String notes) {}
    public record MonitoringView(String id, String facilityId, String modelName, String modelVersion, String metricName, BigDecimal metricValue, Integer sampleSize, String periodStart, String periodEnd,
                                 String notes, String recordedBy, String createdAt) {}
    public record MonitoringPage(List<MonitoringView> items, String nextCursor) {}

    private final AiGovernanceService service;

    public AiServicesController(AiGovernanceService service) { this.service = service; }

    private static DecisionView view(Decision d) {
        return new DecisionView(d.id().toString(), d.facilityId(), d.suggestionRef(), d.decision(), d.editedText(), d.reason(), d.signoffReference(), d.decidedBy(), d.createdAt().toString());
    }
    private static MonitoringView view(Monitoring m) {
        return new MonitoringView(m.id().toString(), m.facilityId(), m.modelName(), m.modelVersion(), m.metricName(), m.metricValue(), m.sampleSize(), m.periodStart().toString(), m.periodEnd().toString(), m.notes(), m.recordedBy(), m.createdAt().toString());
    }
    @PostMapping("/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public DecisionView decide(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody DecisionRequest in) {
        return view(service.decide(TenantContextHolder.require(), key, in.facilityId(), in.suggestionRef(), in.decision(), in.editedText(), in.reason(), in.signoffReference()));
    }

    @GetMapping("/decisions")
    public DecisionPage decisions(@RequestParam(required = false) String suggestionRef, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listDecisions(TenantContextHolder.require(), suggestionRef, cursor, limit);
        return new DecisionPage(p.items().stream().map(AiServicesController::view).toList(), p.nextCursor());
    }

    @GetMapping("/decisions/{id}")
    public DecisionView decision(@PathVariable String id) {
        UUID uuid;
        try { uuid = UUID.fromString(id); } catch (IllegalArgumentException e) { throw new DocumentStoreException(Kind.NOT_FOUND, "AI decision not found"); }
        return view(service.getDecision(TenantContextHolder.require(), uuid));
    }

    @PostMapping("/monitoring-records")
    @ResponseStatus(HttpStatus.CREATED)
    public MonitoringView record(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody MonitoringRequest in) {
        var ctx = TenantContextHolder.require();
        return view(service.monitor(ctx, key, in.facilityId(), in.modelName(), in.modelVersion(), in.metricName(), in.metricValue(), in.sampleSize(), in.periodStart(), in.periodEnd(), in.notes()));
    }

    @GetMapping("/monitoring-records")
    public MonitoringPage monitoring(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listMonitoring(TenantContextHolder.require(), cursor, limit);
        return new MonitoringPage(p.items().stream().map(AiServicesController::view).toList(), p.nextCursor());
    }
}
