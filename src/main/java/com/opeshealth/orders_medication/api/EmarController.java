package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.EmarService;
import com.opeshealth.orders_medication.application.EmarService.*;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Emar;
import com.opeshealth.orders_medication.domain.Emar.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Typed eMAR (module 19). Flag api.emar (default OFF => 404); roles are checked in the service before the body is validated. Idempotency-Key on POSTs, If-Match on the configuration. */
@RestController
@RequestMapping("/api/v1/orders-medication/emar")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmarController {
    public record OrderRequest(String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, Boolean timeCritical, List<String> scheduledTimes) {}
    public record OrderView(String id, String facilityId, String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, String orderedBy, String createdAt) {}
    public record TaskView(String id, String orderId, String facilityId, String patientId, String scheduledAt, String status, String reasonCode, String reasonNote, String administeredAt, String administeredBy, String secondChecker, Boolean withinWindow, String lateReason) {}
    public record OrderWithTasksView(OrderView order, List<TaskView> tasks) {}
    /** givenAt = bedside event time captured on the device; deviceSentAt = device clock at send (skew check); recordedOffline = replayed from the offline queue (C-05). */
    public record AdministerRequest(String patientId, String drugCode, BigDecimal doseValue, String doseUnit, String route, String secondCheckerId, String lateReason, String givenAt, String deviceSentAt, Boolean recordedOffline) {}
    /** status is optional: the server derives it from reasonCode (C-08). */
    public record NotGivenRequest(String status, String reasonCode, String note, String recordedAt, String deviceSentAt, Boolean recordedOffline) {}
    public record ReceiptView(String receivedAt, boolean recordedOffline, Long deviceClockSkewSeconds, boolean clockSkewFlagged) {}
    public record OfflineReviewRequest(String taskId, String writeKind, String idempotencyKey, Integer errorStatus, String errorDetail, String resolution, String note, String eventAt) {}
    public record OfflineReviewView(String id, String taskId, String writeKind, String resolution, String reportedBy, String reportedAt) {}
    public record ConfigRequest(Integer windowMinutes, Integer timeCriticalWindowMinutes) {}
    public record ConfigView(long version, int windowMinutes, int timeCriticalWindowMinutes, boolean configured, String source) {}
    public record HighAlertRequest(String drugKey, String label, String source) {}
    public record HighAlertView(String drugKey, String label, String source) {}
    public record Imported(int added, String source) {}

    private static final String FLAG = "api.emar";
    private final EmarService service;
    private final TenantFeatureFlags flags;

    public EmarController(EmarService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static Instant instant(String v, String name) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, name + " must be an ISO-8601 instant"); }
    }

    private static String key(String k) { if (k == null || k.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required"); return k; }

    static OrderView view(Order o) { return new OrderView(o.id(), o.facilityId(), o.patientId(), o.drugCode(), o.drugName(), o.drugClass(), o.doseValue(), o.doseUnit(), o.route(), o.timeCritical(), o.orderedBy(), o.createdAt().toString()); }

    static TaskView view(Administration a) {
        return new TaskView(a.id(), a.orderId(), a.facilityId(), a.patientId(), a.scheduledAt().toString(), a.status(), a.reasonCode(), a.reasonNote(), a.administeredAt() == null ? null : a.administeredAt().toString(), a.administeredBy(), a.secondChecker(), a.withinWindow(), a.lateReason());
    }

    private static ConfigView view(Config c) { return new ConfigView(c.version(), c.windowMinutes(), c.timeCriticalWindowMinutes(), c.configured(), c.configured() ? "clinic" : "default: CMS 42 CFR 482.23(c) / ISMP timing guidelines"); }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderWithTasksView createOrder(@RequestBody OrderRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        List<Instant> times;
        try { times = in.scheduledTimes() == null ? null : in.scheduledTimes().stream().map(Instant::parse).toList(); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, "scheduledTimes must be ISO-8601 instants"); }
        var r = service.createOrder(ctx, new OrderInput(in.patientId(), in.drugCode(), in.drugName(), in.drugClass(), in.doseValue(), in.doseUnit(), in.route(), Boolean.TRUE.equals(in.timeCritical()), times), k);
        return new OrderWithTasksView(view(r.order()), r.tasks().stream().map(EmarController::view).toList());
    }

    @GetMapping("/orders")
    public List<OrderView> orders(@RequestParam(required = false) String patientId, @RequestParam(defaultValue = "50") int limit) { return service.orders(gate(), patientId, limit).stream().map(EmarController::view).toList(); }

    @GetMapping("/orders/{id}")
    public OrderWithTasksView order(@PathVariable String id) { var r = service.order(gate(), id); return new OrderWithTasksView(view(r.order()), r.tasks().stream().map(EmarController::view).toList()); }

    @GetMapping("/administrations")
    public List<TaskView> tasks(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String dueBefore, @RequestParam(defaultValue = "50") int limit) {
        Instant due;
        try { due = dueBefore == null ? null : Instant.parse(dueBefore); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, "dueBefore must be an ISO-8601 instant"); }
        return service.tasks(gate(), patientId, status, due, limit).stream().map(EmarController::view).toList();
    }

    @PostMapping("/administrations/{id}/administer")
    public TaskView administer(@PathVariable String id, @RequestBody AdministerRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        service.requireGiver(ctx);
        var timing = new Timing(instant(in.givenAt(), "givenAt"), instant(in.deviceSentAt(), "deviceSentAt"), Boolean.TRUE.equals(in.recordedOffline()));
        return view(service.administer(ctx, id, new Presented(in.patientId(), in.drugCode(), in.doseValue(), in.doseUnit(), in.route(), in.secondCheckerId(), in.lateReason()), k, timing));
    }

    @PostMapping("/administrations/{id}/not-given")
    public TaskView notGiven(@PathVariable String id, @RequestBody NotGivenRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        service.requireGiver(ctx);
        var timing = new Timing(instant(in.recordedAt(), "recordedAt"), instant(in.deviceSentAt(), "deviceSentAt"), Boolean.TRUE.equals(in.recordedOffline()));
        return view(service.notGiven(ctx, id, in.status(), in.reasonCode(), in.note(), k, timing));
    }

    @GetMapping("/administrations/{id}/receipt")
    public ReceiptView receipt(@PathVariable String id) {
        var r = service.receipt(gate(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "no receipt recorded for this administration"));
        return new ReceiptView(r.receivedAt().toString(), r.recordedOffline(), r.deviceClockSkewSeconds(), r.clockSkewFlagged());
    }

    @PostMapping("/offline-reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public OfflineReviewView offlineReview(@RequestBody OfflineReviewRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        service.requireGiver(ctx);
        var r = service.reportOfflineReview(ctx, new OfflineReviewInput(in.taskId(), in.writeKind(), in.idempotencyKey(), in.errorStatus(), in.errorDetail(), in.resolution(), in.note(), instant(in.eventAt(), "eventAt")));
        return new OfflineReviewView(r.id(), r.taskId(), r.writeKind(), r.resolution(), r.reportedBy(), r.reportedAt().toString());
    }

    @GetMapping("/config")
    public ConfigView config() { return view(service.config(gate())); }

    @PutMapping("/config")
    public ConfigView putConfig(@RequestHeader("If-Match") long ifMatch, @RequestBody ConfigRequest in) {
        var ctx = gate();
        if (in.windowMinutes() == null || in.timeCriticalWindowMinutes() == null) { service.config(ctx); throw new StockException(Kind.INVALID, "windowMinutes and timeCriticalWindowMinutes are required"); }
        return view(service.putConfig(ctx, ifMatch, in.windowMinutes(), in.timeCriticalWindowMinutes()));
    }

    @GetMapping("/high-alert-drugs")
    public List<HighAlertView> highAlerts() { return service.highAlerts(gate()).stream().map(h -> new HighAlertView(h.drugKey(), h.label(), h.source())).toList(); }

    @PostMapping("/high-alert-drugs")
    @ResponseStatus(HttpStatus.CREATED)
    public HighAlertView addHighAlert(@RequestBody HighAlertRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        var h = service.addHighAlert(ctx, in.drugKey(), in.label(), in.source());
        return new HighAlertView(h.drugKey(), h.label(), h.source());
    }

    @PostMapping("/high-alert-drugs/ismp-import")
    public Imported importIsmp(@RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        key(k);
        return new Imported(service.importIsmp(ctx), Emar.ISMP_SOURCE);
    }

    @DeleteMapping("/high-alert-drugs/{drugKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeHighAlert(@PathVariable String drugKey) { service.removeHighAlert(gate(), drugKey); }
}
