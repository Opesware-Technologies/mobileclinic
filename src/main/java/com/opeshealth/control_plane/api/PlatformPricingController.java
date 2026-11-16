package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.PlatformPricingService;
import com.opeshealth.control_plane.application.PlatformPricingService.*;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Platform price catalogue for the SaaS administrator (D850-D869). Product "platform": no API key can reach it. Flag {@code api.platform_admin} on the CALLER's tenant (default
 * OFF => 404), then the platform_admin role (403) BEFORE any body is read, then the service rules. Bodies are optional at the binding level so a refused role never sees a 400.
 */
@RestController
@RequestMapping("/api/v1/platform/control-plane")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformPricingController {
    public record PriceRequest(String kind, String code, String unit, Long amount, String currency, String effectiveFrom, Boolean active, String note) {}

    public record ItemRequest(String kind, String code, Long quantity, String effectiveFrom, String note) {}

    public record PriceCsvRequest(String csv, Boolean dryRun) {}

    private final PlatformPricingService service;
    private final TenantFeatureFlags flags;

    public PlatformPricingController(PlatformPricingService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new ControlPlaneException(Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        return ctx;
    }

    @GetMapping("/price-catalogue")
    public CatalogueView catalogue(@RequestParam(required = false) String kind, @RequestParam(required = false) String asOf) { return service.catalogue(gate(), kind, asOf); }

    @GetMapping("/price-catalogue/history")
    public List<PriceVersion> history(@RequestParam(required = false) String kind, @RequestParam(required = false) String code) { return service.history(gate(), kind, code); }

    /** Proposes a price (maker-checker, D1100): nothing is priced from it until a DIFFERENT platform_admin approves it at /changes/{id}/approve. */
    @PostMapping("/price-catalogue/items")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public com.opeshealth.control_plane.application.PlatformApprovalService.ChangeView addPrice(@RequestBody(required = false) PriceRequest r) {
        var ctx = gate();
        return service.addPrice(ctx, r == null ? null : new PriceInput(null, r.kind(), r.code(), r.unit(), r.amount(), r.currency(), r.effectiveFrom(), r.active(), r.note()));
    }

    @GetMapping(value = "/price-catalogue/export", produces = "text/csv")
    public ResponseEntity<String> export() {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).header("Content-Disposition", "attachment; filename=\"platform-price-list.csv\"").body(service.exportCsv(gate()));
    }

    @PostMapping("/price-catalogue/import")
    public ImportResult importCsv(@RequestBody(required = false) PriceCsvRequest r) {
        var ctx = gate();
        return service.importCsv(ctx, r == null ? null : r.csv(), r != null && Boolean.TRUE.equals(r.dryRun()));
    }

    @GetMapping("/price-readiness")
    public Readiness readiness() { return service.readiness(gate()); }

    @GetMapping("/tenants/{id}/price-overrides")
    public List<PriceVersion> overrides(@PathVariable String id) { return service.overrides(gate(), id); }

    @PostMapping("/tenants/{id}/price-overrides")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public com.opeshealth.control_plane.application.PlatformApprovalService.ChangeView addOverride(@PathVariable String id, @RequestBody(required = false) PriceRequest r) {
        var ctx = gate();
        return service.addOverride(ctx, id, r == null ? null : new PriceInput(id, r.kind(), r.code(), r.unit(), r.amount(), r.currency(), r.effectiveFrom(), r.active(), r.note()));
    }

    @GetMapping("/tenants/{id}/items")
    public List<ItemUseView> items(@PathVariable String id) { return service.items(gate(), id); }

    @PostMapping("/tenants/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemUseView addItem(@PathVariable String id, @RequestBody(required = false) ItemRequest r) {
        var ctx = gate();
        return service.addItem(ctx, id, r == null ? null : new ItemInput(r.kind(), r.code(), r.quantity(), r.effectiveFrom(), r.note()));
    }
}
