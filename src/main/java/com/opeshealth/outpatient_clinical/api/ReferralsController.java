package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.ReferralService;
import com.opeshealth.outpatient_clinical.application.ReferralService.*;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Referrals (module 7), HL7 FHIR R4 ServiceRequest status/intent/priority. Flag api.referrals (default OFF => 404); role checked before the body; Idempotency-Key on creates, If-Match on transitions. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ReferralsController {
    public record ReferralRequest(String patientId, String intent, String priority, String reason, String directoryId, String recipientName, String targetFacilityId, String targetService, String externalPhysicianId) {}
    public record ReferralView(String id, String facilityId, String patientId, String status, String intent, String priority, String workflowStatus, String reason, String directoryId, String recipientName,
                               String requestedBy, String decisionReason, String decidedBy, String decidedAt, long version, String createdAt, String targetFacilityId, String targetService, String externalPhysicianId) {}
    public record EventView(String id, int seq, String eventType, String fromStatus, String toStatus, String reason, String actorId, String source, String occurredAt) {}
    public record CounterReferralRequest(String noteType, String body) {}
    public record CounterReferralView(String id, String referralId, String noteType, String body, String authorId, String facilityId, String createdAt) {}
    public record WorklistView(List<ReferralView> items, String nextCursor) {}
    public record ExternalPhysicianRequest(String displayName, String specialty, String organization, String licenseNumber, String phone, String email, Boolean active) {}
    public record ExternalPhysicianView(String id, String displayName, String specialty, String organization, String licenseNumber, String phone, String email, boolean active, long version) {}
    public record SettingsRequest(Integer acceptanceTargetHours, Boolean counterReferralRequired, Boolean requireDirectoryEntry, String defaultPriority) {}
    public record SettingsView(Integer acceptanceTargetHours, Boolean counterReferralRequired, Boolean requireDirectoryEntry, String defaultPriority, long version, boolean configured, String updatedBy, String updatedAt) {}
    public record TransitionRequest(String reason) {}
    public record DirectoryRequest(String name, String specialty, String phone, String email, String address) {}
    public record DirectoryView(String id, String name, String specialty, String phone, String email, String address, boolean active) {}
    public record ActiveRequest(Boolean active) {}

    private final ReferralService service;
    private final TenantFeatureFlags flags;

    public ReferralsController(ReferralService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.referrals")) throw new OutpatientException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static void key(String k) { if (k == null || k.isBlank()) throw new OutpatientException(Kind.INVALID, "Idempotency-Key header is required"); }

    static ReferralView view(Referral r) {
        return new ReferralView(r.id(), r.facilityId(), r.patientId(), r.fhirStatus(), r.intent(), r.priority(), r.workflowStatus(), r.reason(), r.directoryId(), r.recipientName(), r.requestedBy(), r.decisionReason(), r.decidedBy(),
                r.decidedAt() == null ? null : r.decidedAt().toString(), r.version(), r.createdAt().toString(), r.targetFacilityId(), r.targetService(), r.externalPhysicianId());
    }

    static DirectoryView view(DirectoryEntry d) { return new DirectoryView(d.id(), d.name(), d.specialty(), d.phone(), d.email(), d.address(), d.active()); }

    @PostMapping("/referrals")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferralView create(@RequestBody ReferralRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        return view(service.create(ctx, in.patientId(), in.intent(), in.priority(), in.reason(), in.directoryId(), in.recipientName(), in.targetFacilityId(), in.targetService(), in.externalPhysicianId(), k));
    }

    @GetMapping("/referrals")
    public List<ReferralView> list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String workflowStatus, @RequestParam(defaultValue = "50") int limit) {
        return service.list(gate(), patientId, workflowStatus, limit).stream().map(ReferralsController::view).toList();
    }

    @GetMapping("/referrals/{id}")
    public ReferralView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/referrals/{id}/accept")
    public ReferralView accept(@PathVariable String id, @RequestHeader("If-Match") long v) { return view(service.transition(gate(), id, v, "accept", null)); }

    @PostMapping("/referrals/{id}/decline")
    public ReferralView decline(@PathVariable String id, @RequestHeader("If-Match") long v, @RequestBody TransitionRequest in) { return view(service.transition(gate(), id, v, "decline", in.reason())); }

    @PostMapping("/referrals/{id}/cancel")
    public ReferralView cancel(@PathVariable String id, @RequestHeader("If-Match") long v, @RequestBody TransitionRequest in) { return view(service.transition(gate(), id, v, "cancel", in.reason())); }

    @PostMapping("/referrals/{id}/complete")
    public ReferralView complete(@PathVariable String id, @RequestHeader("If-Match") long v, @RequestBody(required = false) TransitionRequest in) { return view(service.transition(gate(), id, v, "complete", in == null ? null : in.reason())); }

    @GetMapping("/referral-directory")
    public List<DirectoryView> directory(@RequestParam(required = false) Boolean active, @RequestParam(defaultValue = "50") int limit) { return service.directory(gate(), active, limit).stream().map(ReferralsController::view).toList(); }

    @PostMapping("/referral-directory")
    @ResponseStatus(HttpStatus.CREATED)
    public DirectoryView addDirectory(@RequestBody DirectoryRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        return view(service.addDirectoryEntry(ctx, in.name(), in.specialty(), in.phone(), in.email(), in.address()));
    }

    @PutMapping("/referral-directory/{id}/active")
    public DirectoryView setActive(@PathVariable String id, @RequestBody ActiveRequest in) {
        var ctx = gate();
        if (in.active() == null) { service.directory(ctx, null, 1); throw new OutpatientException(Kind.INVALID, "active is required"); }
        return view(service.setDirectoryActive(ctx, id, in.active()));
    }

    // ---- extras: event history, counter-referral, worklist, external physicians, settings ----
    @GetMapping("/referrals/{id}/events")
    public List<EventView> events(@PathVariable String id) {
        return service.events(gate(), id).stream().map(e -> new EventView(e.id(), e.seq(), e.eventType(), e.fromStatus(), e.toStatus(), e.reason(), e.actorId(), e.source(), e.occurredAt().toString())).toList();
    }

    static CounterReferralView view(CounterNote n) { return new CounterReferralView(n.id(), n.referralId(), n.noteType(), n.body(), n.authorId(), n.facilityId(), n.createdAt().toString()); }

    @PostMapping("/referrals/{id}/counter-referral")
    @ResponseStatus(HttpStatus.CREATED)
    public CounterReferralView counterReferral(@PathVariable String id, @RequestBody CounterReferralRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(ReferralService.ROLES::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        key(k);
        return view(service.addCounterReferral(ctx, id, in == null ? null : in.noteType(), in == null ? null : in.body(), k));
    }

    @GetMapping("/referrals/{id}/counter-referral")
    public List<CounterReferralView> counterReferrals(@PathVariable String id) { return service.counterReferrals(gate(), id).stream().map(ReferralsController::view).toList(); }

    @GetMapping("/referrals/worklist")
    public WorklistView worklist(@RequestParam(required = false) String facilityId, @RequestParam(required = false) String service, @RequestParam(required = false) String workflowStatus,
                                 @RequestParam(required = false) String priority, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = this.service.worklist(gate(), facilityId, service, workflowStatus, priority, cursor, limit);
        return new WorklistView(page.items().stream().map(ReferralsController::view).toList(), page.nextCursor());
    }

    static ExternalPhysicianView view(ExternalPhysician p) { return new ExternalPhysicianView(p.id(), p.displayName(), p.specialty(), p.organization(), p.licenseNumber(), p.phone(), p.email(), p.active(), p.version()); }

    @GetMapping("/external-physicians")
    public List<ExternalPhysicianView> externalPhysicians(@RequestParam(required = false) Boolean active, @RequestParam(defaultValue = "50") int limit) {
        return service.externalPhysicians(gate(), active, limit).stream().map(ReferralsController::view).toList();
    }

    @PostMapping("/external-physicians")
    @ResponseStatus(HttpStatus.CREATED)
    public ExternalPhysicianView addExternalPhysician(@RequestBody ExternalPhysicianRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(ReferralService.ADMIN::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        key(k);
        return view(service.addExternalPhysician(ctx, in.displayName(), in.specialty(), in.organization(), in.licenseNumber(), in.phone(), in.email(), k));
    }

    @PutMapping("/external-physicians/{id}")
    public ExternalPhysicianView updateExternalPhysician(@PathVariable String id, @RequestBody ExternalPhysicianRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(ReferralService.ADMIN::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        return view(service.updateExternalPhysician(ctx, id, ifMatch, in.displayName(), in.specialty(), in.organization(), in.licenseNumber(), in.phone(), in.email(), in.active()));
    }

    static SettingsView view(Settings s) { return new SettingsView(s.acceptanceTargetHours(), s.counterReferralRequired(), s.requireDirectoryEntry(), s.defaultPriority(), s.version(), s.version() > 0, s.updatedBy(), s.updatedAt() == null ? null : s.updatedAt().toString()); }

    @GetMapping("/referral-settings")
    public SettingsView settings() { return view(service.settings(gate())); }

    @PutMapping("/referral-settings")
    public SettingsView putSettings(@RequestBody SettingsRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(ReferralService.ADMIN::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        return view(service.putSettings(ctx, ifMatch, in.acceptanceTargetHours(), in.counterReferralRequired(), in.requireDirectoryEntry(), in.defaultPriority()));
    }
}
