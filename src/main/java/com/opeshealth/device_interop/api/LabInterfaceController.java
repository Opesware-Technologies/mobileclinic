package com.opeshealth.device_interop.api;

import com.opeshealth.device_interop.application.DeviceInteropRepository.LabMessage;
import com.opeshealth.device_interop.application.DeviceInteropRepository.OrderResult;
import com.opeshealth.device_interop.application.LabInterfaceService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Lab analyser interface: HL7 v2.5.1 ORU^R01 and ASTM E1394 / LIS2-A2 ingest by an authenticated partner, matched to lab orders by accession number as PRELIMINARY results; a person releases them. */
@RestController
@RequestMapping("/api/v1/device-interop/lab-interface")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LabInterfaceController extends DeviceInteropApi {
    public record MessageView(String id, String standard, String controlId, String sender, int orderCount, int preliminaryCount, int parkedCount, String receivedBy, String receivedAt, String partnerBindingId, long partnerId) {}
    public record OrderResultView(String id, String messageId, String facilityId, String accessionNumber, String accessionSource, JsonNode patientRefs, JsonNode results, String state, String parkReason,
                                  String labOrderId, String resolvedBy, String resolvedAt, String rejectReason, String receivedAt, long version, String releasedBy, String releasedAt) {}
    public record IngestView(MessageView message, List<OrderResultView> orders, boolean replayed) {}
    public record MessagePage(List<MessageView> items, String nextCursor) {}
    public record OrderResultPage(List<OrderResultView> items, String nextCursor) {}

    private final LabInterfaceService service;

    public LabInterfaceController(LabInterfaceService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static MessageView view(LabMessage m) { return new MessageView(m.id(), m.standard(), m.controlId(), m.sender(), m.orderCount(), m.preliminaryCount(), m.parkedCount(), m.receivedBy(), m.receivedAt().toString(), m.partnerBindingId(), m.partnerId()); }

    static OrderResultView view(OrderResult r) {
        return new OrderResultView(r.id(), r.messageId(), r.facilityId(), r.accession(), r.accessionSource(), JSON.readTree(r.patientRefsJson()), JSON.readTree(r.resultsJson()), r.state(), r.parkReason(), r.labOrderId(),
                r.resolvedBy(), r.resolvedAt() == null ? null : r.resolvedAt().toString(), r.rejectReason(), r.receivedAt().toString(), r.version(),
                r.releasedBy(), r.releasedAt() == null ? null : r.releasedAt().toString());
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public IngestView ingest(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = role(gate(), LabInterfaceService.WRITE_ROLES);
        requireKey(key);
        JsonNode b = object(body);
        var o = service.ingest(ctx, str(b, "format"), str(b, "message"), key);
        return new IngestView(view(o.message()), o.orders().stream().map(LabInterfaceController::view).toList(), o.replayed());
    }

    @GetMapping("/messages")
    public MessagePage messages(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.messages(role(gate(), LabInterfaceService.READ_ROLES), cursor, bounded(limit));
        return new MessagePage(p.items().stream().map(LabInterfaceController::view).toList(), p.nextCursor());
    }

    @GetMapping("/order-results")
    public OrderResultPage orderResults(@RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.orderResults(role(gate(), LabInterfaceService.READ_ROLES), state, cursor, bounded(limit));
        return new OrderResultPage(p.items().stream().map(LabInterfaceController::view).toList(), p.nextCursor());
    }

    @GetMapping("/order-results/{id}")
    public OrderResultView get(@PathVariable String id) { return view(service.getOrderResult(role(gate(), LabInterfaceService.READ_ROLES), id)); }

    @PostMapping("/order-results/{id}/assign")
    public OrderResultView assign(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = role(gate(), LabInterfaceService.WRITE_ROLES);
        long v = version(ifMatch);
        return view(service.assign(ctx, id, v, str(object(body), "accessionNumber")));
    }

    @PostMapping("/order-results/{id}/release")
    public OrderResultView release(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = role(gate(), LabInterfaceService.RELEASE_ROLES);
        return view(service.release(ctx, id, version(ifMatch)));
    }

    @PostMapping("/order-results/{id}/reject")
    public OrderResultView reject(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = role(gate(), LabInterfaceService.WRITE_ROLES);
        long v = version(ifMatch);
        return view(service.reject(ctx, id, v, str(object(body), "reason")));
    }
}
