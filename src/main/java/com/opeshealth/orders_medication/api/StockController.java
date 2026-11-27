package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.api.StockDtos.*;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Pharmacy stock API (flag api.orders_medication, default OFF => 404). */
@RestController
@RequestMapping("/api/v1/orders-medication")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StockController {
    static final String FLAG = "api.orders_medication";
    private final StockService service;
    private final TenantFeatureFlags flags;

    public StockController(StockService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }

    @GetMapping("/stock-lots")
    public LotPage list(@RequestParam(required = false) String q, @RequestParam(required = false) String category, @RequestParam(defaultValue = "name") String sort,
                        @RequestParam(defaultValue = "false") boolean lowOnly, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        StockLot.Category cat;
        try {
            cat = category == null ? null : StockLot.Category.fromDb(category);
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid category");
        }
        if (!sort.equals("name") && !sort.equals("fefo")) throw new StockException(Kind.INVALID, "sort must be name or fefo");
        var page = service.list(ctx, q, cat, sort.equals("fefo"), lowOnly, cursor, bounded(limit));
        return new LotPage(page.items().stream().map(StockDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/stock-lots/{id}")
    public LotView get(@PathVariable String id) { return StockDtos.view(service.get(gate(), id)); }

    @PostMapping("/stock-lots")
    @ResponseStatus(HttpStatus.CREATED)
    public LotView receive(@RequestBody ReceiveRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (key == null || key.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        return StockDtos.view(service.receive(ctx, StockDtos.receive(in), key));
    }

    @PostMapping("/stock-lots/{id}/decrements")
    public LotView decrement(@PathVariable String id, @RequestBody DecrementRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (in == null || in.quantity() == null) throw new StockException(Kind.INVALID, "quantity is required");
        return StockDtos.view(service.decrement(ctx, id, in.quantity(), key));
    }

    @GetMapping("/stock-lots/{id}/fefo-recommendation")
    public FefoRecommendationView recommendation(@PathVariable String id) { return StockDtos.view(service.recommend(gate(), id)); }

    @PostMapping("/stock-lots/{id}/status-transitions")
    public LotView changeStatus(@PathVariable String id, @RequestBody StatusChangeRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requirePharmacist(ctx);   // the role check runs before any body validation
        StockLot.Status to;
        java.time.LocalDate expiry;
        try {
            to = in.status() == null ? null : StockLot.Status.fromDb(in.status());
            expiry = in.expiryDate() == null || in.expiryDate().isBlank() ? null : java.time.LocalDate.parse(in.expiryDate());
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new StockException(Kind.INVALID, "invalid status or expiryDate");
        }
        return StockDtos.view(service.changeStatus(ctx, id, to, in.reason(), expiry, in.expectedVersion(), key));
    }

    @PostMapping("/stock-dispenses")
    public DispenseView dispense(@RequestBody DispenseRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requirePharmacist(ctx);
        if (in.quantity() == null) throw new StockException(Kind.INVALID, "quantity is required");
        var d = service.dispenseOnRequest(ctx, in.facilityId(), in.medicationRef(), in.quantity(), in.chosenLotId(), in.overrideReason(), key);
        return StockDtos.view(d, d.lotId() == null ? null : service.sellingPrice(ctx, d.lotId()));
    }

    @GetMapping("/stock-lots/{id}/movements")
    public MovementPage movements(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.movements(gate(), id, cursor, bounded(limit));
        return new MovementPage(page.items().stream().map(StockDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/stock-summaries/{id}")
    public SummaryView summary(@PathVariable String id) {
        var ctx = gate();   // the flag gate comes first, like every other route
        if (!"current".equals(id)) throw new StockException(Kind.NOT_FOUND, "unknown summary");
        var s = service.summary(ctx);
        return new SummaryView(s.lots(), s.totalUnits(), s.lowStockLots());
    }

    @GetMapping("/stock-shortfalls")
    public ShortfallPage shortfalls(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        Shortfall.Status st;
        try {
            st = status == null ? null : Shortfall.Status.fromDb(status);
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid status");
        }
        var page = service.shortfalls(gate(), st, cursor, bounded(limit));
        return new ShortfallPage(page.items().stream().map(StockDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/stock-shortfalls/{id}")
    public ShortfallView shortfall(@PathVariable String id) { return StockDtos.view(service.shortfall(gate(), id)); }

    @PostMapping("/stock-shortfalls/{id}/resolutions")
    public ShortfallView resolveTyped(@PathVariable String id, @RequestBody ResolutionRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requirePharmacist(ctx);
        return StockDtos.view(service.resolveShortfallTyped(ctx, id, StockDtos.resolution(in), key));
    }

    @PostMapping("/stock-item-thresholds")
    public ThresholdView setThreshold(@RequestBody ThresholdRequest in) {
        var ctx = gate();
        service.requirePharmacist(ctx);
        return StockDtos.view(service.setThreshold(ctx, in.facilityId(), in.itemName(), in.minThreshold()));
    }

    private static java.time.LocalDate day(String s) {
        try { return s == null ? null : java.time.LocalDate.parse(s); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, "invalid date"); }
    }

    @PostMapping("/stock-counts")
    @ResponseStatus(HttpStatus.CREATED)
    public CountView createCount(@RequestBody CountRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requirePharmacist(ctx);
        try {
            var lines = in.lines() == null ? null : in.lines().stream().map(l -> l == null ? null : new StockService.CountLineInput(l.itemName(), l.genericName(), l.category() == null ? null : StockLot.Category.fromDb(l.category()),
                    l.form() == null ? null : StockLot.Form.fromDb(l.form()), l.unit(), l.batchNumber(), l.expiryDate() == null || l.expiryDate().isBlank() ? null : day(l.expiryDate()), l.shelf(), l.countedQuantity())).toList();
            return StockDtos.view(service.createCount(ctx, in.facilityId(), day(in.countedOn()), lines, key));
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid category or form");
        }
    }

    @GetMapping("/stock-counts")
    public CountPage counts(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.counts(gate(), cursor, bounded(limit));
        return new CountPage(page.items().stream().map(StockDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/stock-counts/{id}")
    public CountView count(@PathVariable String id) { return StockDtos.view(service.getCount(gate(), id)); }

    @PostMapping("/stock-counts/{id}/signatures")
    public CountView sign(@PathVariable String id, @RequestBody CountSignRequest in) {
        var ctx = gate();
        service.requireAny(ctx, StockService.COUNT_ROLES);
        try {
            return StockDtos.view(service.signCount(ctx, id, in.signerRole() == null ? null : com.opeshealth.orders_medication.domain.StockCount.SignerRole.fromDb(in.signerRole())));
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid signerRole");
        }
    }

    @PostMapping("/stock-counts/{id}/applications")
    public CountView apply(@PathVariable String id) {
        var ctx = gate();
        service.requirePharmacist(ctx);
        return StockDtos.view(service.applyCount(ctx, id));
    }

    @PostMapping("/stock-shortfalls/{id}/resolve")
    public ShortfallView resolve(@PathVariable String id, @RequestBody ResolveRequest in) { return StockDtos.view(service.resolveShortfall(gate(), id, in.resolution())); }
}
