package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.application.InteropPartnerRepository.Partner;
import com.opeshealth.research_ctms.application.InteropPartnerService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.FhirBundleDryRun;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Module 86: interop partner endpoint registry and FHIR dry-run. Flag {@code api.interop_partners} (default OFF => 404). Admin only; nothing is called or stored beyond the registry. */
@RestController
@RequestMapping("/api/v1/research-ctms/interop-partners")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InteropPartnersController {
    static final String FLAG = "api.interop_partners";

    /** Create requires protocol; update treats a missing protocol as "unchanged". */
    public record PartnerRequest(String name, String protocol, String baseUrl, Boolean active) {}
    public record PartnerView(String id, String name, String protocol, String baseUrl, boolean active, int version, String createdBy, Instant createdAt, Instant updatedAt) {}
    public record PartnerPage(List<PartnerView> items, String nextCursor) {}
    public record DryRunView(boolean valid, List<String> errors, int medicationDispenseCount) {}

    private final InteropPartnerService service;
    private final TenantFeatureFlags flags;

    public InteropPartnersController(InteropPartnerService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private com.opeshealth.platform.domain.TenantContext gate() {
        var ctx = com.opeshealth.platform.application.TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new ResearchException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        InteropPartnerService.requireRole(ctx); // role check BEFORE any id/cursor/header lookup or parse
        return ctx;
    }

    static PartnerView view(Partner p) { return new PartnerView(String.valueOf(p.id()), p.name(), p.protocol(), p.baseUrl(), p.active(), p.version(), p.createdBy(), p.createdAt(), p.updatedAt()); }

    private static long id(String v) {
        try { return Long.parseLong(v); } catch (NumberFormatException e) { throw new ResearchException(Kind.NOT_FOUND, "partner endpoint not found"); }
    }

    @GetMapping
    public PartnerPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        int n = Math.max(1, Math.min(limit, 200));
        var items = service.list(ctx, cursor == null ? 0 : id(cursor), n + 1);
        boolean more = items.size() > n;
        var page = more ? items.subList(0, n) : items;
        return new PartnerPage(page.stream().map(InteropPartnersController::view).toList(), more ? String.valueOf(page.get(page.size() - 1).id()) : null);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PartnerView> get(@PathVariable String id) {
        var ctx = gate();
        Partner p = service.get(ctx, id(id));
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").body(view(p));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerView create(@RequestBody PartnerRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.create(gate(), in.name(), in.protocol(), in.baseUrl(), in.active(), key));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartnerView> update(@PathVariable String id, @RequestBody PartnerRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        if (ifMatch == null || ifMatch.isBlank()) throw new ResearchException(Kind.INVALID, "If-Match header is required");
        int v;
        try { v = Integer.parseInt(ifMatch.replace("\"", "").trim()); } catch (NumberFormatException e) { throw new ResearchException(Kind.INVALID, "invalid If-Match"); }
        Partner p = service.update(ctx, id(id), v, in.name(), in.protocol(), in.baseUrl(), in.active() == null || in.active());
        return ResponseEntity.ok().eTag("\"" + p.version() + "\"").body(view(p));
    }

    /** DRY RUN: validates the structure of a FHIR R4 Bundle. Stores nothing, calls nothing. */
    @PostMapping("/fhir-dry-run")
    public DryRunView dryRun(@RequestBody Object bundle) {
        FhirBundleDryRun.Result r = service.dryRun(gate(), bundle);
        return new DryRunView(r.valid(), r.errors(), r.medicationDispenseCount());
    }
}
