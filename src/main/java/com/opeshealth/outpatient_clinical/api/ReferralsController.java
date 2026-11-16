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
    public record ReferralRequest(String patientId, String intent, String priority, String reason, String directoryId, String recipientName) {}
    public record ReferralView(String id, String facilityId, String patientId, String status, String intent, String priority, String workflowStatus, String reason, String directoryId, String recipientName,
                               String requestedBy, String decisionReason, String decidedBy, String decidedAt, long version, String createdAt) {}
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
                r.decidedAt() == null ? null : r.decidedAt().toString(), r.version(), r.createdAt().toString());
    }

    static DirectoryView view(DirectoryEntry d) { return new DirectoryView(d.id(), d.name(), d.specialty(), d.phone(), d.email(), d.address(), d.active()); }

    @PostMapping("/referrals")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferralView create(@RequestBody ReferralRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        return view(service.create(ctx, in.patientId(), in.intent(), in.priority(), in.reason(), in.directoryId(), in.recipientName(), k));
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
}
