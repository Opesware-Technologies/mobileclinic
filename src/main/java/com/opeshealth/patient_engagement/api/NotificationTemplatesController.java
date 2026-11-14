package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.api.EngagementDtos.*;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.domain.Engagement.Category;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/patient-engagement/notification-templates")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NotificationTemplatesController extends EngagementApi {
    private final EngagementService service;

    public NotificationTemplatesController(EngagementService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public TemplatePage list(@RequestParam(required = false) String category, @RequestParam(required = false) Boolean active, @RequestParam(required = false) String cursor,
                             @RequestParam(defaultValue = "50") int limit) {
        var page = service.templates(gate(), parse(category, Category::fromDb, "category"), active, cursor, bounded(limit));
        return new TemplatePage(page.items().stream().map(EngagementDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public TemplateView get(@PathVariable String id) { return EngagementDtos.view(service.getTemplate(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TemplateView register(@RequestBody TemplateRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        List<Channel> channels = in.channels() == null ? List.of() : in.channels().stream().map(c -> parse(c, Channel::fromDb, "channels")).toList();
        return EngagementDtos.view(service.registerTemplate(ctx, new EngagementService.TemplateInput(in.templateCode(), parse(in.category(), Category::fromDb, "category"), in.nameEn(), in.nameFr(), channels,
                in.subjectEn(), in.subjectFr(), in.bodyEn(), in.bodyFr(), in.variables(), Boolean.TRUE.equals(in.isVerifiedBilingual()), in.isActive() == null || in.isActive()), key));
    }
}
