package com.opeshealth.outpatient_clinical.api.flow;

import static com.opeshealth.outpatient_clinical.api.flow.FlowGate.*;

import com.opeshealth.outpatient_clinical.application.flow.SchedulingRepository;
import com.opeshealth.outpatient_clinical.application.flow.SchedulingService;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Patient portal: the caller's OWN appointments (role patient only; scoped by the patient_access portal link, D421). Flag api.outpatient_clinical (default OFF => 404).
 * The role is checked before any header or body is used; another patient's id answers 404 exactly like an unknown one.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PortalAppointmentsController {
    public record PortalRequestBody(String facilityId, String visitTypeCode, String startsAt, String endsAt, String reason) {}
    public record CancelBody(String reason) {}
    public record RescheduleBody(String startsAt, String endsAt, String reason) {}

    private final SchedulingService service;
    private final TenantFeatureFlags flags;

    public PortalAppointmentsController(SchedulingService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext portalGate() { TenantContext ctx = gate(flags); service.authorizePortal(ctx); return ctx; }

    @GetMapping("/appointments")
    public SchedulingRepository.Page<SchedulingService.PortalAppointment> list(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.portalList(portalGate(), patientId, cursor, limit);
    }

    @GetMapping("/visit-types")
    public java.util.List<SchedulingService.PortalVisitType> visitTypes(@PathVariable String patientId) { return service.portalVisitTypes(portalGate(), patientId); }

    @GetMapping("/appointments/{id}")
    public SchedulingService.PortalAppointment get(@PathVariable String patientId, @PathVariable String id) { return service.portalGet(portalGate(), patientId, id); }

    @PostMapping("/appointments") @ResponseStatus(HttpStatus.CREATED)
    public SchedulingService.PortalAppointment request(@PathVariable String patientId, @RequestBody(required = false) PortalRequestBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = portalGate();
        var in = b == null ? null : new SchedulingService.PortalRequestInput(b.facilityId(), b.visitTypeCode(), instant(b.startsAt(), "startsAt"), instant(b.endsAt(), "endsAt"), b.reason());
        return service.portalRequest(ctx, patientId, in, key);
    }

    @PostMapping("/appointments/{id}/cancel")
    public SchedulingService.PortalAppointment cancel(@PathVariable String patientId, @PathVariable String id, @RequestBody(required = false) CancelBody b, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = portalGate();
        return service.portalCancel(ctx, patientId, id, b == null ? null : b.reason(), version(ifMatch));
    }

    @PostMapping("/appointments/{id}/reschedule")
    public SchedulingService.PortalAppointment reschedule(@PathVariable String patientId, @PathVariable String id, @RequestBody(required = false) RescheduleBody b, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = portalGate();
        if (b == null) throw new com.opeshealth.platform.application.forms.FormRegister.Failure(com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.INVALID, "body is required");
        return service.portalReschedule(ctx, patientId, id, instant(b.startsAt(), "startsAt"), instant(b.endsAt(), "endsAt"), b.reason(), version(ifMatch));
    }

    private static Long version(String v) {
        if (v == null || v.isBlank()) return null;
        try { return Long.parseLong(v.replace("\"", "").replace("W/", "").trim()); }
        catch (NumberFormatException e) { throw new com.opeshealth.platform.application.forms.FormRegister.Failure(com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.INVALID, "invalid If-Match"); }
    }
}
