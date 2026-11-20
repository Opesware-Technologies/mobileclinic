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
    public record ItemDto(String type, String id) {}
    public record MessageBody(String subject, String body, java.util.List<ItemDto> items) {}
    public record TriageBody(String status, String priority, String assignedActor, String note) {}

    private final PortalInboxService service;

    public PortalInboxController(PortalInboxService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext patient() { TenantContext ctx = gate(); service.authorizePatient(ctx); return ctx; }
    private TenantContext staff() { TenantContext ctx = gate(); service.authorizeStaff(ctx); return ctx; }
    private static PortalInboxService.SendInput in(MessageBody b) { return b == null ? null : new PortalInboxService.SendInput(b.subject(), b.body()); }
    private static java.util.List<com.opeshealth.patient_engagement.application.messaging.QuotedItems.RefInput> items(MessageBody b) {
        return b == null || b.items() == null ? java.util.List.of() : b.items().stream().map(x -> x == null ? null : new com.opeshealth.patient_engagement.application.messaging.QuotedItems.RefInput(x.type(), x.id())).toList();
    }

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
        return service.send(ctx, patientId, in(b), key, items(b));
    }

    @PostMapping("/portal/patients/{patientId}/messages/{id}/read")
    public Message markRead(@PathVariable String patientId, @PathVariable String id) { return service.markRead(patient(), patientId, id); }

    @GetMapping("/portal-messages")
    public Page<Message> clinicInbox(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) { return service.clinicInbox(staff(), cursor, limit); }

    @PostMapping("/portal-messages/{id}/replies") @ResponseStatus(HttpStatus.CREATED)
    public Message reply(@PathVariable String id, @RequestBody(required = false) MessageBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = staff();
        return service.reply(ctx, id, in(b), key, items(b));
    }

    /** Patient opens a quoted item on one of their messages (re-authorised as the patient; not cleared => generic label only). */
    @GetMapping("/portal/patients/{patientId}/messages/{id}/items/{position}")
    public org.springframework.http.ResponseEntity<com.opeshealth.patient_engagement.application.messaging.QuotedItems.Opened> openAsPatient(@PathVariable String patientId, @PathVariable String id, @PathVariable String position) {
        TenantContext ctx = patient();
        return org.springframework.http.ResponseEntity.ok().header("Cache-Control", "no-store").body(service.openItemAsPatient(ctx, patientId, id, ClinicalMessagingController.pos(position)));
    }

    @GetMapping("/portal-messages/{id}/items/{position}")
    public org.springframework.http.ResponseEntity<com.opeshealth.patient_engagement.application.messaging.QuotedItems.Opened> openAsStaff(@PathVariable String id, @PathVariable String position) {
        TenantContext ctx = staff();
        return org.springframework.http.ResponseEntity.ok().header("Cache-Control", "no-store").body(service.openItemAsStaff(ctx, id, ClinicalMessagingController.pos(position)));
    }

    /** Clinician triage of a patient message. If-Match: the triage version ("0" before the first triage). */
    @PutMapping("/portal-messages/{id}/triage")
    public Message triage(@PathVariable String id, @RequestBody(required = false) TriageBody b, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = staff();
        int v;
        try { v = Integer.parseInt(ifMatch == null ? "" : ifMatch.replace("W/", "").replace("\"", "").strip()); }
        catch (NumberFormatException e) { throw new com.opeshealth.patient_engagement.application.EngagementException(com.opeshealth.patient_engagement.application.EngagementException.Kind.INVALID, "If-Match header with the triage version is required"); }
        return service.triage(ctx, id, v, b == null ? null : new PortalInboxService.TriageInput(b.status(), b.priority(), b.assignedActor(), b.note()));
    }

    /** Item types a patient can quote from their own records. */
    @GetMapping("/portal/patients/{patientId}/message-item-types")
    public java.util.List<java.util.Map<String, Object>> itemTypes(@PathVariable String patientId) { patient(); return service.patientItemTypes(); }
}
