package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.ProductIdentifierRepository.Identifier;
import com.opeshealth.orders_medication.application.ProductIdentifierService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * C-14: product barcode -> stock item and drug codes (ATC / SNOMED CT) of stock items, entered by the clinic. Flag api.orders_medication (404 when off), then the role (before the body).
 * Register: admin|pharmacist, Idempotency-Key. Barcode lookup: admin|clinician|triage_nurse|pharmacist, facility-scoped.
 */
@RestController
@RequestMapping("/api/v1/orders-medication/product-identifiers")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ProductIdentifierController {
    public record RegisterRequest(String facilityId, String itemName, String kind, String value) {}
    public record IdentifierView(String id, String facilityId, String itemName, String kind, String value, String createdBy, Instant createdAt) {}

    private final ProductIdentifierService service;
    private final TenantFeatureFlags flags;

    public ProductIdentifierController(ProductIdentifierService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IdentifierView register(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody RegisterRequest in) {
        var ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.register(ctx, in == null ? null : new ProductIdentifierService.Input(in.facilityId(), in.itemName(), in.kind(), in.value()), key));
    }

    @GetMapping("/barcodes/{code}")
    public IdentifierView byBarcode(@PathVariable String code) {
        var ctx = gate();
        return view(service.byBarcode(ctx, code));
    }

    private static IdentifierView view(Identifier i) { return new IdentifierView(i.id(), i.facilityId(), i.itemName(), i.kind(), i.value(), i.createdBy(), i.createdAt()); }
}
