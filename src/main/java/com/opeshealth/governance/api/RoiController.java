package com.opeshealth.governance.api;

import com.opeshealth.governance.application.roi.RoiService;
import com.opeshealth.governance.domain.roi.Roi.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 78 release of information (verification required: HIPAA Privacy Rule 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b)). Flag api.medico_legal_roi (default OFF => 404). The role is checked in the
 * service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/release-of-information")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RoiController {
    public static final String FLAG = "api.medico_legal_roi";

    public record CreateBody(String facilityId, String patientId, String requesterName, String requesterKind, String purpose) {}
    public record AuthorityBody(String authorityBasis) {}
    public record RedactionBody(String itemRef, String reason) {}
    public record DenyBody(String reason) {}
    public record ReleaseBody(String recipientName, String recipientAddress, String description) {}
    public record RequestView(String id, String facilityId, String patientId, String requesterName, String requesterKind, String purpose, String status, String authorityBasis, String authorityCheckedBy,
                              String authorityCheckedAt, String decidedBy, String decidedAt, String denialReason, String releasedBy, String releasedAt, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RequestPage(List<RequestView> items, String nextCursor) {}
    public record RedactionView(String id, String requestId, String itemRef, String reason, String createdBy, String createdAt) {}
    public record RedactionList(List<RedactionView> items) {}
    public record DisclosureView(String id, String facilityId, String patientId, String requestId, String disclosedAt, String recipientName, String recipientAddress, String description, String purpose, String disclosedBy) {}
    public record DisclosureList(List<DisclosureView> items) {}

    private final RoiService service;
    private final TenantFeatureFlags flags;

    public RoiController(RoiService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException | DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static RequestView view(Request r) {
        return new RequestView(r.id(), r.facilityId(), r.patientId(), r.requesterName(), r.requesterKind().db(), r.purpose(), r.status().db(), r.authorityBasis(), r.authorityCheckedBy(), s(r.authorityCheckedAt()),
                r.decidedBy(), s(r.decidedAt()), r.denialReason(), r.releasedBy(), s(r.releasedAt()), r.createdBy(), s(r.createdAt()), s(r.updatedAt()), r.version());
    }

    static DisclosureView view(Disclosure d) {
        return new DisclosureView(d.id(), d.facilityId(), d.patientId(), d.requestId(), s(d.disclosedAt()), d.recipientName(), d.recipientAddress(), d.description(), d.purpose(), d.disclosedBy());
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView create(@RequestBody(required = false) CreateBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeRequest(ctx);
        return view(service.create(ctx, in == null ? null : new RoiService.CreateInput(in.facilityId(), in.patientId(), in.requesterName(), parse(in.requesterKind(), RequesterKind::fromDb, "requesterKind"), in.purpose()), key));
    }

    @GetMapping("/requests")
    public RequestPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        var p = service.list(ctx, parse(status, Status::fromDb, "status"), cursor, limit);
        return new RequestPage(p.items().stream().map(RoiController::view).toList(), p.nextCursor());
    }

    @GetMapping("/requests/{id}")
    public RequestView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/requests/{id}/authority-check")
    public RequestView authority(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) AuthorityBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.checkAuthority(ctx, id, ifMatch, in == null ? null : in.authorityBasis()));
    }

    @PostMapping("/requests/{id}/redactions")
    @ResponseStatus(HttpStatus.CREATED)
    public RedactionView redact(@PathVariable String id, @RequestBody(required = false) RedactionBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        Redaction r = service.addRedaction(ctx, id, in == null ? null : in.itemRef(), in == null ? null : in.reason());
        return new RedactionView(r.id(), r.requestId(), r.itemRef(), r.reason(), r.createdBy(), s(r.createdAt()));
    }

    @GetMapping("/requests/{id}/redactions")
    public RedactionList redactions(@PathVariable String id) {
        return new RedactionList(service.redactions(gate(), id).stream().map(r -> new RedactionView(r.id(), r.requestId(), r.itemRef(), r.reason(), r.createdBy(), s(r.createdAt()))).toList());
    }

    @PostMapping("/requests/{id}/approval")
    public RequestView approve(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.approve(gate(), id, ifMatch)); }

    @PostMapping("/requests/{id}/denial")
    public RequestView deny(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) DenyBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.deny(ctx, id, ifMatch, in == null ? null : in.reason()));
    }

    @PostMapping("/requests/{id}/release")
    public DisclosureView release(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) ReleaseBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.release(ctx, id, ifMatch, in == null ? null : new RoiService.ReleaseInput(in.recipientName(), in.recipientAddress(), in.description())));
    }

    @GetMapping("/disclosure-accounting")
    public DisclosureList accounting(@RequestParam(required = false) String patientId, @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return new DisclosureList(service.accounting(ctx, patientId, parse(from, Instant::parse, "from"), parse(to, Instant::parse, "to")).stream().map(RoiController::view).toList());
    }
}
