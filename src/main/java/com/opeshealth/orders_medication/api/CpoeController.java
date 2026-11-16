package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.CpoeService;
import com.opeshealth.orders_medication.application.CpoeService.ItemInput;
import com.opeshealth.orders_medication.application.CpoeService.VerbalResult;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering.Item;
import com.opeshealth.orders_medication.domain.Ordering.OrderSet;
import com.opeshealth.orders_medication.domain.Ordering.Setting;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 8, CPOE (D1330-D1337): order-set catalogue, verbal / telephone orders with co-signature, and the ordering settings. Flag api.orders_medication (default OFF => 404). Roles are checked
 * before the body; writes need Idempotency-Key (creates) or If-Match (changes).
 */
@RestController
@RequestMapping("/api/v1/orders-medication")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CpoeController {
    public record ItemRequest(String kind, String reference, String label, String note) {}
    public record OrderSetRequest(String facilityId, String name, String description, List<ItemRequest> items) {}
    public record OrderSetView(String id, String facilityId, String name, String description, String status, List<Item> items, int contentRev, String createdBy, String updatedBy, Instant createdAt, Instant updatedAt, long version) {}
    public record OrderSetPage(List<OrderSetView> items, String nextCursor) {}
    public record VerbalRequest(String facilityId, String patientId, String encounterId, String channel, String orderText, String prescriberId, Boolean readBack) {}
    public record ReasonRequest(String reason) {}
    public record VerbalView(String id, String facilityId, String patientId, String encounterId, String channel, String orderText, String prescriberId, String recordedBy, boolean readBack, String state,
                             String decidedBy, Instant decidedAt, String rejectReason, Boolean overdue, Instant createdAt, Instant updatedAt, long version) {}
    public record VerbalPageView(List<VerbalView> items, String nextCursor) {}
    public record SettingRequest(Integer value) {}
    public record SettingView(String key, int value, String setBy, Instant updatedAt, long version) {}
    public record SettingsView(List<SettingView> items) {}

    private final CpoeService service;
    private final TenantFeatureFlags flags;

    public CpoeController(CpoeService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    // ---- order sets ----
    @PostMapping("/order-sets")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderSetView createOrderSet(@RequestBody OrderSetRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.createOrderSet(gate(), new CpoeService.OrderSetInput(in.facilityId(), in.name(), in.description(), items(in.items())), key));
    }

    @GetMapping("/order-sets")
    public OrderSetPage listOrderSets(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listOrderSets(gate(), status, cursor, limit);
        return new OrderSetPage(p.items().stream().map(CpoeController::view).toList(), p.nextCursor());
    }

    @GetMapping("/order-sets/{id}")
    public OrderSetView getOrderSet(@PathVariable String id) { return view(service.getOrderSet(gate(), id)); }

    @PutMapping("/order-sets/{id}")
    public OrderSetView updateOrderSet(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody OrderSetRequest in) {
        return view(service.updateOrderSet(gate(), id, ifMatch, new CpoeService.OrderSetInput(in.facilityId(), in.name(), in.description(), items(in.items()))));
    }

    @PostMapping("/order-sets/{id}/activation")
    public OrderSetView activateOrderSet(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.activateOrderSet(gate(), id, ifMatch)); }

    @PostMapping("/order-sets/{id}/retirement")
    public OrderSetView retireOrderSet(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.retireOrderSet(gate(), id, ifMatch)); }

    // ---- verbal / telephone orders ----
    @PostMapping("/verbal-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public VerbalView recordVerbal(@RequestBody VerbalRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.recordVerbal(gate(), new CpoeService.VerbalInput(in.facilityId(), in.patientId(), in.encounterId(), in.channel(), in.orderText(), in.prescriberId(), in.readBack()), key));
    }

    @GetMapping("/verbal-orders")
    public VerbalPageView listVerbal(@RequestParam(required = false) String patientId, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listVerbal(gate(), patientId, state, cursor, limit);
        return new VerbalPageView(p.items().stream().map(CpoeController::view).toList(), p.nextCursor());
    }

    @GetMapping("/verbal-orders/{id}")
    public VerbalView getVerbal(@PathVariable String id) { return view(service.getVerbal(gate(), id)); }

    @PostMapping("/verbal-orders/{id}/cosignature")
    public VerbalView cosign(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.cosign(gate(), id, ifMatch)); }

    @PostMapping("/verbal-orders/{id}/rejection")
    public VerbalView rejectVerbal(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ReasonRequest in) { return view(service.rejectVerbal(gate(), id, ifMatch, in.reason())); }

    // ---- settings ----
    @GetMapping("/ordering-settings")
    public SettingsView settings() { return new SettingsView(service.settings(gate()).stream().map(CpoeController::view).toList()); }

    @PutMapping("/ordering-settings/{key}")
    public SettingView putSetting(@PathVariable String key, @RequestHeader("If-Match") long ifMatch, @RequestBody SettingRequest in) { return view(service.putSetting(gate(), key, ifMatch, in.value())); }

    private static List<ItemInput> items(List<ItemRequest> in) { return in == null ? null : in.stream().map(i -> i == null ? null : new ItemInput(i.kind(), i.reference(), i.label(), i.note())).toList(); }

    static OrderSetView view(OrderSet o) {
        return new OrderSetView(o.id(), o.facilityId(), o.name(), o.description(), o.status(), o.items(), o.contentRev(), o.createdBy(), o.updatedBy(), o.createdAt(), o.updatedAt(), o.version());
    }

    static VerbalView view(VerbalResult r) {
        var o = r.order();
        return new VerbalView(o.id(), o.facilityId(), o.patientId(), o.encounterId(), o.channel(), o.orderText(), o.prescriberId(), o.recordedBy(), o.readBack(), o.state(), o.decidedBy(), o.decidedAt(), o.rejectReason(),
                r.overdue(), o.createdAt(), o.updatedAt(), o.version());
    }

    static SettingView view(Setting s) { return new SettingView(s.key(), s.valueInt(), s.setBy(), s.updatedAt(), s.version()); }
}
