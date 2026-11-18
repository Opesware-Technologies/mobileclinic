package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.api.EngagementDtos.*;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.patient_engagement.domain.Engagement.LogStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Dispatch renders a template for a patient and queues it; nothing is sent until a messaging provider adapter exists (D41). */
@RestController
@RequestMapping("/api/v1/patient-engagement/notifications")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NotificationsController extends EngagementApi {
    private final EngagementService service;
    private final com.opeshealth.patient_engagement.application.DeliveryService delivery;

    public NotificationsController(EngagementService service, TenantFeatureFlags flags) { this(service, null, flags); }

    @org.springframework.beans.factory.annotation.Autowired
    public NotificationsController(EngagementService service, com.opeshealth.patient_engagement.application.DeliveryService delivery, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
        this.delivery = delivery;
    }

    /** Delivery state of a dispatch (queued / sent / failed, attempts, next attempt). Admin only; never 'delivered' without a provider receipt. */
    @GetMapping("/{id}/delivery")
    public DeliveryView delivery(@PathVariable String id) { return EngagementDtos.view(delivery.state(gate(), id)); }

    /** Provider delivery receipt (sent -> delivered | failed), D1480. Admin or system; the receipt must quote the provider reference stored at send time. Idempotent per outcome. */
    @PostMapping("/{id}/receipt")
    public DeliveryView receipt(@PathVariable String id, @RequestBody ReceiptRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return EngagementDtos.view(delivery.receipt(ctx, id, in.providerRef(), parse(in.outcome(), com.opeshealth.patient_engagement.domain.Delivery.ReceiptOutcome::fromDb, "outcome"), in.reason()));
    }

    @GetMapping
    public NotificationLogPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                                    @RequestParam(defaultValue = "50") int limit) {
        var page = service.logs(gate(), patientId, parse(status, LogStatus::fromDb, "status"), cursor, bounded(limit));
        return new NotificationLogPage(page.items().stream().map(EngagementDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public NotificationLogView get(@PathVariable String id) { return EngagementDtos.view(service.getLog(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotificationLogView dispatch(@RequestBody DispatchRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return EngagementDtos.view(service.dispatch(ctx, new EngagementService.DispatchInput(in.templateId(), in.patientId(), parse(in.channel(), Channel::fromDb, "channel"), in.overrideLanguage(), in.facilityName(), instant(in.scheduledFor())), key));
    }

    private static java.time.Instant instant(String v) {
        if (v == null) return null;
        try { return java.time.Instant.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new com.opeshealth.patient_engagement.application.EngagementException(com.opeshealth.patient_engagement.application.EngagementException.Kind.INVALID, "invalid scheduledFor"); }
    }
}
