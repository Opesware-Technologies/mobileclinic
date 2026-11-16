package com.opeshealth.outpatient_clinical.api.flow;

import static com.opeshealth.outpatient_clinical.api.flow.FlowGate.*;

import com.opeshealth.outpatient_clinical.application.flow.*;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Scope;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.VisitType;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.WaitlistEntry;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 2 Scheduling & Appointments (D1301-D1305). Flag api.outpatient_clinical (default OFF => 404); role check before the body. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/scheduling")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SchedulingController {
    public record AppointmentBody(String facilityId, String patientId, String visitTypeCode, String providerId, String roomId, String startsAt, String endsAt, String channel) {}
    public record SeriesBody(AppointmentBody first, Integer intervalDays, Integer occurrences) {}
    public record TransitionBody(String action, String reason) {}
    public record RescheduleBody(String startsAt, String endsAt, String providerId, String roomId) {}
    public record WaitBody(String facilityId, String patientId, String visitTypeCode, String providerId, String earliestAt, String latestAt) {}
    public record WaitResolveBody(String action, String appointmentId) {}
    public record SettingBody(String value, String decisionReference) {}

    private final SchedulingService service;
    private final FlowSettingsService settings;
    private final TenantFeatureFlags flags;

    public SchedulingController(SchedulingService service, FlowSettingsService settings, TenantFeatureFlags flags) { this.service = service; this.settings = settings; this.flags = flags; }

    private SchedulingService.CreateInput in(AppointmentBody b) {
        return b == null ? null : new SchedulingService.CreateInput(b.facilityId(), b.patientId(), b.visitTypeCode(), b.providerId(), b.roomId(), instant(b.startsAt(), "startsAt"), instant(b.endsAt(), "endsAt"),
                parse(b.channel(), Appointment.Channel::fromDb, "channel"));
    }

    @GetMapping("/settings") public List<FlowSettingsService.Item> settings() { return settings.list(gate(flags), Scope.SCHEDULING, java.util.Set.of("admin", "clinician", "triage_nurse")); }

    @PutMapping("/settings/{key}")
    public FlowSettingsService.Item putSetting(@PathVariable String key, @RequestBody(required = false) SettingBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags);
        settings.authorizeConfig(ctx);
        Key k = parse(key, Key::fromDb, "setting key");
        return settings.put(ctx, Scope.SCHEDULING, k, b == null ? null : b.value(), b == null ? null : b.decisionReference(), ifMatch);
    }

    @GetMapping("/visit-types") public List<VisitType> visitTypes() { return service.visitTypes(gate(flags)); }

    @PostMapping("/visit-types") @ResponseStatus(HttpStatus.CREATED)
    public VisitType createVisitType(@RequestBody(required = false) SchedulingService.VisitTypeInput b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeConfig(ctx); return service.createVisitType(ctx, b, key);
    }

    @PutMapping("/visit-types/{code}")
    public VisitType updateVisitType(@PathVariable String code, @RequestBody(required = false) SchedulingService.VisitTypeInput b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeConfig(ctx); return service.updateVisitType(ctx, code, b, ifMatch);
    }

    @GetMapping("/appointments")
    public SchedulingRepository.Page<Appointment> list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String providerId, @RequestParam(required = false) String roomId,
                                                       @RequestParam(required = false) String facilityId, @RequestParam(required = false) String status, @RequestParam(required = false) String from,
                                                       @RequestParam(required = false) String to, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate(flags);
        return service.list(ctx, new SchedulingRepository.Filter(patientId, providerId, roomId, parse(status, Appointment.Status::fromDb, "status"), instant(from, "from"), instant(to, "to"), facilityId), cursor, limit);
    }

    @GetMapping("/appointments/{id}") public Appointment get(@PathVariable String id) { return service.get(gate(flags), id); }

    @PostMapping("/appointments") @ResponseStatus(HttpStatus.CREATED)
    public Appointment create(@RequestBody(required = false) AppointmentBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx); return service.create(ctx, in(b), key);
    }

    @PostMapping("/appointments/series") @ResponseStatus(HttpStatus.CREATED)
    public List<Appointment> series(@RequestBody(required = false) SeriesBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        return service.createSeries(ctx, b == null ? null : new SchedulingService.SeriesInput(in(b.first()), b.intervalDays(), b.occurrences()), key);
    }

    @PostMapping("/appointments/{id}/transitions")
    public Appointment transition(@PathVariable String id, @RequestBody(required = false) TransitionBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        return service.transition(ctx, id, b == null ? null : parse(b.action(), Appointment.Action::fromDb, "action"), b == null ? null : b.reason(), ifMatch);
    }

    @PostMapping("/appointments/{id}/reschedule")
    public Appointment reschedule(@PathVariable String id, @RequestBody(required = false) RescheduleBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        if (b == null) throw new com.opeshealth.platform.application.forms.FormRegister.Failure(com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.INVALID, "body is required");
        return service.reschedule(ctx, id, instant(b.startsAt(), "startsAt"), instant(b.endsAt(), "endsAt"), b.providerId(), b.roomId(), ifMatch);
    }

    @GetMapping("/waitlist")
    public SchedulingRepository.Page<WaitlistEntry> waitlist(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.waitlist(gate(flags), parse(status, WaitlistEntry.Status::fromDb, "status"), cursor, limit);
    }

    @PostMapping("/waitlist") @ResponseStatus(HttpStatus.CREATED)
    public WaitlistEntry addWait(@RequestBody(required = false) WaitBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        return service.addWait(ctx, b == null ? null : new SchedulingService.WaitInput(b.facilityId(), b.patientId(), b.visitTypeCode(), b.providerId(), instant(b.earliestAt(), "earliestAt"), instant(b.latestAt(), "latestAt")), key);
    }

    @PostMapping("/waitlist/{id}/resolutions")
    public WaitlistEntry resolve(@PathVariable String id, @RequestBody(required = false) WaitResolveBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        return service.resolveWait(ctx, id, b == null ? null : b.action(), b == null ? null : b.appointmentId(), ifMatch);
    }
}
