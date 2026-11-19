package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.application.CredentialService;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Credentials.Credential;
import com.opeshealth.workforce.domain.Credentials.Status;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Staff licence and credential register (module 70, D1390). Flag api.workforce (default OFF => 404). Role is checked before the raw body is read (then again in the service). */
@RestController
@RequestMapping("/api/v1/workforce/staff-credentials")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StaffCredentialsController extends WorkforceApi {
    public record CredentialRequest(String facilityId, String staffId, String kind, String number, String issuer, String issuedOn, String expiresOn, String note) {}
    public record StatusRequest(String status) {}
    public record RenewRequest(String expiresOn) {}
    public record CredentialView(String id, String facilityId, String staffId, String kind, String number, String issuer, String issuedOn, String expiresOn, String status, String note, String createdAt, String updatedAt, long version) {}
    public record CredentialPage(List<CredentialView> items, String nextCursor) {}

    private final CredentialService service;

    public StaffCredentialsController(CredentialService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static CredentialView view(Credential c) {
        return new CredentialView(c.id(), c.facilityId(), c.staffId(), c.kind(), c.number(), c.issuer(), c.issuedOn().toString(), c.expiresOn() == null ? null : c.expiresOn().toString(), c.status().db(), c.note(), c.createdAt().toString(), c.updatedAt().toString(), c.version());
    }

    static long ifMatch(String h) {
        if (h == null || h.isBlank()) throw new WorkforceException(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(h.replace("\"", "").replace("W/", "").trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "invalid If-Match"); }
    }

    private static CredentialPage page(com.opeshealth.workforce.application.WorkforceRepository.Page<Credential> p) { return new CredentialPage(p.items().stream().map(StaffCredentialsController::view).toList(), p.nextCursor()); }

    @GetMapping
    public CredentialPage list(@RequestParam(required = false) String staffId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return page(service.list(gate(), staffId, parse(status, Status::fromDb, "status"), cursor, bounded(limit)));
    }

    /** Active credentials expiring on or before today + withinDays (optional, caller-supplied, no default: when absent every credential with an expiry date is listed). */
    @GetMapping("/expiring")
    public CredentialPage expiring(@RequestParam(required = false) String withinDays, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return page(service.expiring(gate(), withinDays, cursor, bounded(limit)));
    }

    @GetMapping("/{id}")
    public CredentialView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CredentialView register(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(CredentialService.MANAGE_ROLES);
        requireKey(key);
        CredentialRequest in = read(raw, CredentialRequest.class);
        return view(service.register(ctx, new CredentialService.CredentialInput(in.facilityId(), in.staffId(), in.kind(), in.number(), in.issuer(), date(in.issuedOn(), "issuedOn"), date(in.expiresOn(), "expiresOn"), in.note()), key));
    }

    @PostMapping("/{id}/status")
    public CredentialView status(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate(CredentialService.MANAGE_ROLES);
        StatusRequest in = read(raw, StatusRequest.class);
        return view(service.changeStatus(ctx, id, parse(in.status(), Status::fromDb, "status"), ifMatch(ifMatch)));
    }

    @PostMapping("/{id}/renewal")
    public CredentialView renew(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate(CredentialService.MANAGE_ROLES);
        RenewRequest in = read(raw, RenewRequest.class);
        return view(service.renew(ctx, id, date(in.expiresOn(), "expiresOn"), ifMatch(ifMatch)));
    }
}
