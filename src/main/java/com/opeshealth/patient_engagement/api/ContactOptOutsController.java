package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.OptOutService;
import com.opeshealth.patient_engagement.domain.ContactOptOut;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Contact opt-out register (module 48). Flag api.patient_engagement (default OFF => 404); roles are checked in the service before the body is validated. */
@RestController
@RequestMapping("/api/v1/patient-engagement/contact-opt-outs")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ContactOptOutsController extends EngagementApi {
    public record OptOutRequest(String patientId, String channel, String reason) {}
    public record OptOutView(String id, String facilityId, String patientId, String channel, String reason, String recordedBy, String optedOutAt, boolean active, String revokedBy, String revokedAt) {}
    public record OptOutPage(List<OptOutView> items, String nextCursor) {}

    private final OptOutService service;

    public ContactOptOutsController(OptOutService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static OptOutView view(ContactOptOut o) {
        return new OptOutView(o.id(), o.facilityId(), o.patientId(), o.channel().db(), o.reason(), o.recordedBy(), o.optedOutAt().toString(), o.active(), o.revokedBy(), o.revokedAt() == null ? null : o.revokedAt().toString());
    }

    @GetMapping
    public OptOutPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) Boolean active, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, active, cursor, bounded(limit));
        return new OptOutPage(page.items().stream().map(ContactOptOutsController::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public OptOutView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OptOutView record(@RequestBody OptOutRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return view(service.record(ctx, in.patientId(), parse(in.channel(), Channel::fromDb, "channel"), in.reason(), key));
    }

    @PostMapping("/{id}/revocations")
    public OptOutView revoke(@PathVariable String id) { return view(service.revoke(gate(), id)); }
}
