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
    public record OrderRequest(String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, Boolean timeCritical, List<String> scheduledTimes, Boolean prn, Integer prnMinIntervalMinutes) {}
    /** lastGivenAt / nextDoseAllowedAt: PRN dosing state (null on a non-PRN order; nextDoseAllowedAt null = nothing restricts the next dose). */
    public record OrderView(String id, String facilityId, String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, String orderedBy, String createdAt, boolean prn, Integer prnMinIntervalMinutes,
                            String lastGivenAt, String nextDoseAllowedAt) {}
    public record TaskView(String id, String orderId, String facilityId, String patientId, String scheduledAt, String status, String reasonCode, String reasonNote, String administeredAt, String administeredBy, String secondChecker, Boolean withinWindow, String lateReason) {}
    public record OrderWithTasksView(OrderView order, List<TaskView> tasks) {}
    public record AdministerRequest(String identificationMethod, String wristbandCode, String patientId, String identificationOverrideReason, Boolean identityConfirmed,
                                    String productBarcode, String productOverrideReason, String drugCode, BigDecimal doseValue, String doseUnit, String route,
                                    String witnessToken, String lateReason, String allergyOverrideReason, String givenAt, String deviceSentAt, Boolean recordedOffline,
                                    OfflineWitness offlineWitness) {}
    /** A PRN dose given now (online only): the bedside evidence of a scheduled dose without timing, late reason or offline witness. */
    public record PrnAdministerRequest(String identificationMethod, String wristbandCode, String patientId, String identificationOverrideReason, Boolean identityConfirmed,
                                       String productBarcode, String productOverrideReason, String drugCode, BigDecimal doseValue, String doseUnit, String route,
                                       String witnessToken, String allergyOverrideReason) {}
    /** Offline high-alert double check (owner decision): the second checker typed their PIN on the giver's device at the bedside; verified by the server at sync. */
    public record OfflineWitness(String witnessUserId, String pin, String witnessedAt) {}
    public record WitnessRequest(String witnessUserId, String pin) {}
    public record WitnessView(String witnessToken, String witnessUserId, String expiresAt) {}
    public record WitnessPinRequest(String pin, String currentPin) {}
    public record ProductBarcodeRequest(String barcode, String drugCode, String label, String lotNumber, String expiry) {}
    public record ProductBarcodeView(String id, String barcode, String drugCode, String label, String lotNumber, String expiry, String createdBy, String createdAt) {}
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

    static OrderView view(Order o) { return view(EmarService.state(o, null)); }

    static OrderView view(OrderState s) {
        Order o = s.order();
        return new OrderView(o.id(), o.facilityId(), o.patientId(), o.drugCode(), o.drugName(), o.drugClass(), o.doseValue(), o.doseUnit(), o.route(), o.timeCritical(), o.orderedBy(), o.createdAt().toString(), o.prn(), o.prnMinIntervalMinutes(),
                s.lastGivenAt() == null ? null : s.lastGivenAt().toString(), s.nextDoseAllowedAt() == null ? null : s.nextDoseAllowedAt().toString());
    }

    /** The order view with its PRN state computed from its own tasks. */
    private static OrderWithTasksView view(OrderWithTasks r) {
        Instant last = r.tasks().stream().filter(a -> "given".equals(a.status()) && a.administeredAt() != null).map(Administration::administeredAt).max(Instant::compareTo).orElse(null);
        return new OrderWithTasksView(view(EmarService.state(r.order(), last)), r.tasks().stream().map(EmarController::view).toList());
    }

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
        return view(service.createOrder(ctx, new OrderInput(in.patientId(), in.drugCode(), in.drugName(), in.drugClass(), in.doseValue(), in.doseUnit(), in.route(), Boolean.TRUE.equals(in.timeCritical()), times, Boolean.TRUE.equals(in.prn()), in.prnMinIntervalMinutes()), k));
    }

    /** prn=true: PRN orders only (with last given / next allowed), prn=false: scheduled orders only, absent: all. */
    @GetMapping("/orders")
    public List<OrderView> orders(@RequestParam(required = false) String patientId, @RequestParam(required = false) Boolean prn, @RequestParam(defaultValue = "50") int limit) {
        return service.orderStates(gate(), patientId, prn, limit).stream().map(EmarController::view).toList();
    }

    @GetMapping("/orders/{id}")
    public OrderWithTasksView order(@PathVariable String id) { return view(service.order(gate(), id)); }

    /** PRN dose given now: same bedside checks as a scheduled dose; 409 on a non-PRN order, 422 inside the prescriber's minimum interval (names the next allowed time). */
    @PostMapping("/orders/{id}/prn-administrations")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskView administerPrn(@PathVariable String id, @RequestBody(required = false) PrnAdministerRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        service.authorize(ctx, EmarService.GIVE_ROLES);
        key(k);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        return view(service.administerPrn(ctx, id, new Presented(in.identificationMethod(), in.wristbandCode(), in.patientId(), in.identificationOverrideReason(), Boolean.TRUE.equals(in.identityConfirmed()),
                in.productBarcode(), in.productOverrideReason(), in.drugCode(), in.doseValue(), in.doseUnit(), in.route(), in.witnessToken(), null, in.allergyOverrideReason()), k));
    }

    @GetMapping("/orders/{id}/safety-check")
    public PrnSafetyCheck prnSafety(@PathVariable String id) { return service.prnSafety(gate(), id); }

    @PostMapping("/orders/{id}/witness")
    public WitnessView witnessPrn(@PathVariable String id, @RequestBody(required = false) WitnessRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        service.authorize(ctx, EmarService.GIVE_ROLES);
        key(k);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        var g = service.witnessPrn(ctx, id, in.witnessUserId(), in.pin());
        return new WitnessView(g.witnessToken(), g.witnessUserId(), g.expiresAt().toString());
    }

    @GetMapping("/administrations")
    public List<TaskView> tasks(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String dueBefore, @RequestParam(defaultValue = "50") int limit) {
        Instant due;
        try { due = dueBefore == null ? null : Instant.parse(dueBefore); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, "dueBefore must be an ISO-8601 instant"); }
        return service.tasks(gate(), patientId, status, due, limit).stream().map(EmarController::view).toList();
    }

    @PostMapping("/administrations/{id}/administer")
    public TaskView administer(@PathVariable String id, @RequestBody AdministerRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        service.authorize(ctx, EmarService.GIVE_ROLES);
        key(k);
        var timing = new Timing(instant(in.givenAt(), "givenAt"), instant(in.deviceSentAt(), "deviceSentAt"), Boolean.TRUE.equals(in.recordedOffline()));
        var ow = in.offlineWitness() == null ? null : new EmarService.OfflineWitness(in.offlineWitness().witnessUserId(), in.offlineWitness().pin(), instant(in.offlineWitness().witnessedAt(), "offlineWitness.witnessedAt"));
        return view(service.administer(ctx, id, new Presented(in.identificationMethod(), in.wristbandCode(), in.patientId(), in.identificationOverrideReason(), Boolean.TRUE.equals(in.identityConfirmed()),
                in.productBarcode(), in.productOverrideReason(), in.drugCode(), in.doseValue(), in.doseUnit(), in.route(), in.witnessToken(), in.lateReason(), in.allergyOverrideReason()), k, timing, ow));
    }

    @GetMapping("/administrations/{id}/safety-check")
    public SafetyCheck safety(@PathVariable String id) { return service.safety(gate(), id); }

    @PostMapping("/administrations/{id}/witness")
    public WitnessView witness(@PathVariable String id, @RequestBody(required = false) WitnessRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        service.authorize(ctx, EmarService.GIVE_ROLES);
        key(k);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        var g = service.witness(ctx, id, in.witnessUserId(), in.pin());
        return new WitnessView(g.witnessToken(), g.witnessUserId(), g.expiresAt().toString());
    }

    @PutMapping("/witness-pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setWitnessPin(@RequestBody(required = false) WitnessPinRequest in) {
        var ctx = gate();
        service.authorize(ctx, EmarService.WITNESS_ROLES);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        service.setWitnessPin(ctx, in.pin(), in.currentPin());
    }

    @DeleteMapping("/witness-pins/{subjectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetWitnessPin(@PathVariable String subjectId) { service.resetWitnessPin(gate(), subjectId); }

    private static ProductBarcodeView view(ProductBarcode b) {
        return new ProductBarcodeView(b.id(), b.barcode(), b.drugCode(), b.label(), b.lotNumber(), b.expiry() == null ? null : b.expiry().toString(), b.createdBy(), b.createdAt().toString());
    }

    @GetMapping("/product-barcodes")
    public List<ProductBarcodeView> productBarcodes(@RequestParam(required = false) String drugCode, @RequestParam(defaultValue = "50") int limit) {
        return service.productBarcodes(gate(), drugCode, limit).stream().map(EmarController::view).toList();
    }

    @PostMapping("/product-barcodes")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductBarcodeView addProductBarcode(@RequestBody(required = false) ProductBarcodeRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate();
        service.authorize(ctx, EmarService.BARCODE_ROLES);
        key(k);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        java.time.LocalDate exp;
        try { exp = in.expiry() == null || in.expiry().isBlank() ? null : java.time.LocalDate.parse(in.expiry()); } catch (java.time.format.DateTimeParseException e) { throw new StockException(Kind.INVALID, "expiry must be YYYY-MM-DD"); }
        return view(service.addProductBarcode(ctx, in.barcode(), in.drugCode(), in.label(), in.lotNumber(), exp));
    }

    @DeleteMapping("/product-barcodes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeProductBarcode(@PathVariable String id) { service.removeProductBarcode(gate(), id); }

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
