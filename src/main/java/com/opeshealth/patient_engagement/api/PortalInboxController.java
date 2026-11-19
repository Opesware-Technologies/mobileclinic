package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.PortalInboxService;
import com.opeshealth.patient_engagement.application.PortalInboxService.Message;
import com.opeshealth.patient_engagement.application.PortalInboxService.Notification;
import com.opeshealth.patient_engagement.application.PortalInboxService.Page;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Patient portal inbox: notifications and secure messages (patient side, role patient, own linked patient only) and the clinic's portal-message inbox (admin,
 * clinician). Role checked before any header or body is used. Flag api.patient_engagement (default OFF => 404).
 */
@RestController
@RequestMapping("/api/v1/patient-engagement")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PortalInboxController extends EngagementApi {
    public record MessageBody(String subject, String body) {}

    private final PortalInboxService service;

    public PortalInboxController(PortalInboxService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext patient() { TenantContext ctx = gate(); service.authorizePatient(ctx); return ctx; }
    private TenantContext staff() { TenantContext ctx = gate(); service.authorizeStaff(ctx); return ctx; }
    private static PortalInboxService.SendInput in(MessageBody b) { return b == null ? null : new PortalInboxService.SendInput(b.subject(), b.body()); }

    @GetMapping("/portal/patients/{patientId}/notifications")
    public Page<Notification> notifications(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.notifications(patient(), patientId, cursor, limit);
    }

    @GetMapping("/portal/patients/{patientId}/messages")
    public Page<Message> messages(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.messages(patient(), patientId, cursor, limit);
    }

    @PostMapping("/portal/patients/{patientId}/messages") @ResponseStatus(HttpStatus.CREATED)
    public Message send(@PathVariable String patientId, @RequestBody(required = false) MessageBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = patient();
        return service.send(ctx, patientId, in(b), key);
    }

    @PostMapping("/portal/patients/{patientId}/messages/{id}/read")
    public Message markRead(@PathVariable String patientId, @PathVariable String id) { return service.markRead(patient(), patientId, id); }

    @GetMapping("/portal-messages")
    public Page<Message> clinicInbox(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) { return service.clinicInbox(staff(), cursor, limit); }

    @PostMapping("/portal-messages/{id}/replies") @ResponseStatus(HttpStatus.CREATED)
    public Message reply(@PathVariable String id, @RequestBody(required = false) MessageBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = staff();
        return service.reply(ctx, id, in(b), key);
    }
}
