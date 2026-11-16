package com.opeshealth.governance.api;

import com.opeshealth.governance.application.him.HimService;
import com.opeshealth.governance.domain.him.Him.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 79 chart tracking and retention schedules (verification required: ISO 15489-1:2016). Flag api.health_information_mgmt (default OFF => 404). The role is checked in the service before any body
 * or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/health-information-mgmt")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class HimController {
    public static final String FLAG = "api.health_information_mgmt";

    public record RuleBody(String labelEn, String labelFr, Integer retentionYears, String authorityRef, Boolean active) {}
    public record RegisterBody(String facilityId, String patientId, String recordClass, String closedOn, String location) {}
    public record CheckOutBody(String borrower, String reason) {}
    public record CheckInBody(String location) {}
    public record DestroyBody(String authorisedBy, String certificateRef) {}
    public record RuleView(String recordClass, String labelEn, String labelFr, int retentionYears, String authorityRef, boolean active, String updatedBy, String updatedAt, long version) {}
    public record RuleList(List<RuleView> items) {}
    public record ChartView(String id, String facilityId, String patientId, String recordClass, String closedOn, String retentionDue, long ruleVersion, String location, String status, String destroyedAt,
                            String destroyedBy, String authorisedBy, String certificateRef, String createdBy, String createdAt, String updatedAt, long version) {}
    public record ChartPage(List<ChartView> items, String nextCursor) {}
    public record ChartList(List<ChartView> items) {}
    public record MovementView(String id, String chartId, String movement, String party, String reason, String movedBy, String movedAt) {}
    public record MovementList(List<MovementView> items) {}

    private final HimService service;
    private final TenantFeatureFlags flags;

    public HimController(HimService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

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

    static RuleView view(Rule r) { return new RuleView(r.recordClass(), r.labelEn(), r.labelFr(), r.retentionYears(), r.authorityRef(), r.active(), r.updatedBy(), s(r.updatedAt()), r.version()); }

    static ChartView view(Chart c) {
        return new ChartView(c.id(), c.facilityId(), c.patientId(), c.recordClass(), s(c.closedOn()), s(c.retentionDue()), c.ruleVersion(), c.location(), c.status().db(), s(c.destroyedAt()), c.destroyedBy(),
                c.authorisedBy(), c.certificateRef(), c.createdBy(), s(c.createdAt()), s(c.updatedAt()), c.version());
    }

    @GetMapping("/retention-rules")
    public RuleList rules() { return new RuleList(service.rules(gate()).stream().map(HimController::view).toList()); }

    @PutMapping("/retention-rules/{recordClass}")
    public RuleView putRule(@PathVariable String recordClass, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) RuleBody in) {
        TenantContext ctx = gate();
        return view(service.putRule(ctx, recordClass, ifMatch, in == null ? null : new HimService.RuleInput(in.labelEn(), in.labelFr(), in.retentionYears(), in.authorityRef(), in.active())));
    }

    @PostMapping("/charts")
    @ResponseStatus(HttpStatus.CREATED)
    public ChartView register(@RequestBody(required = false) RegisterBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeTrack(ctx);
        return view(service.register(ctx, in == null ? null : new HimService.RegisterInput(in.facilityId(), in.patientId(), in.recordClass(), parse(in.closedOn(), LocalDate::parse, "closedOn"), in.location()), key));
    }

    @GetMapping("/charts")
    public ChartPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeTrack(ctx);
        var p = service.list(ctx, parse(status, Status::fromDb, "status"), cursor, limit);
        return new ChartPage(p.items().stream().map(HimController::view).toList(), p.nextCursor());
    }

    @GetMapping("/charts/destruction-due")
    public ChartList destructionDue(@RequestParam(required = false) String asOf) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return new ChartList(service.destructionDue(ctx, parse(asOf, LocalDate::parse, "asOf")).stream().map(HimController::view).toList());
    }

    @GetMapping("/charts/{id}")
    public ChartView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @GetMapping("/charts/{id}/movements")
    public MovementList movements(@PathVariable String id) {
        return new MovementList(service.movements(gate(), id).stream().map(m -> new MovementView(m.id(), m.chartId(), m.movement(), m.party(), m.reason(), m.movedBy(), s(m.movedAt()))).toList());
    }

    @PostMapping("/charts/{id}/check-out")
    public ChartView checkOut(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) CheckOutBody in) {
        TenantContext ctx = gate();
        service.authorizeTrack(ctx);
        return view(service.checkOut(ctx, id, ifMatch, in == null ? null : in.borrower(), in == null ? null : in.reason()));
    }

    @PostMapping("/charts/{id}/check-in")
    public ChartView checkIn(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) CheckInBody in) {
        TenantContext ctx = gate();
        service.authorizeTrack(ctx);
        return view(service.checkIn(ctx, id, ifMatch, in == null ? null : in.location()));
    }

    @PostMapping("/charts/{id}/destruction")
    public ChartView destroy(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) DestroyBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.destroy(ctx, id, ifMatch, in == null ? null : new HimService.DestroyInput(in.authorisedBy(), in.certificateRef())));
    }
}
