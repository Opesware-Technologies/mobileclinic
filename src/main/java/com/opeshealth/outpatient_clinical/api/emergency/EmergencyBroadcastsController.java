package com.opeshealth.outpatient_clinical.api.emergency;

import com.opeshealth.outpatient_clinical.application.emergency.BroadcastService;
import com.opeshealth.outpatient_clinical.domain.emergency.Broadcast.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 20 emergency broadcast. Flag api.emergency (default OFF => 404), then role (403), then body; Idempotency-Key on trigger, If-Match on stand-down.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyBroadcastsController {
    public static final String FLAG = "api.emergency";

    public record TriggerBody(String facilityId, String code, String title, String location, String wardId, String patientId, String notes) {}
    public record ChecklistBody(Boolean checked) {}
    public record TemplateBody(List<String> items) {}
    public record AckView(String actorId, String role, String acknowledgedAt) {}
    public record ItemView(String id, int position, String label, boolean checked, String checkedBy, String checkedAt) {}
    public record BroadcastView(String id, String facilityId, String code, String title, String location, String wardId, String patientId, String notes, String status, String initiatedBy, String initiatedRole,
                                String initiatedAt, String resolvedBy, String resolvedAt, String updatedAt, long version, List<AckView> acknowledgements, List<ItemView> checklist) {}
    public record BroadcastPage(List<BroadcastView> items, String nextCursor) {}
    public record TemplateView(String code, List<String> items, String updatedBy, String updatedAt, long version) {}
    public record TemplateList(List<TemplateView> items) {}

    private final BroadcastService service;
    private final TenantFeatureFlags flags;

    public EmergencyBroadcastsController(BroadcastService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static BroadcastView view(Header h, List<Ack> acks, List<Item> items) {
        return new BroadcastView(h.id(), h.facilityId(), h.code().db(), h.title(), h.location(), h.wardId(), h.patientId(), h.notes(), h.status().db(), h.initiatedBy(), h.initiatedRole(), s(h.initiatedAt()),
                h.resolvedBy(), s(h.resolvedAt()), s(h.updatedAt()), h.version(), acks.stream().map(a -> new AckView(a.actorId(), a.role(), s(a.acknowledgedAt()))).toList(),
                items.stream().map(i -> new ItemView(i.id(), i.position(), i.label(), i.checked(), i.checkedBy(), s(i.checkedAt()))).toList());
    }

    static BroadcastView view(Detail d) { return view(d.header(), d.acknowledgements(), d.checklist()); }

    static TemplateView view(Template t) { return new TemplateView(t.code().db(), t.items(), t.updatedBy(), s(t.updatedAt()), t.version()); }

    @PostMapping("/emergency-broadcasts")
    @ResponseStatus(HttpStatus.CREATED)
    public BroadcastView trigger(@RequestBody(required = false) TriggerBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeRespond(ctx);
        return view(service.trigger(ctx, in == null ? null : new BroadcastService.TriggerInput(in.facilityId(), parse(in.code(), Code::fromDb, "code"), in.title(), in.location(), in.wardId(), in.patientId(), in.notes()), key));
    }

    @GetMapping("/emergency-broadcasts")
    public BroadcastPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRespond(ctx);
        var p = service.list(ctx, parse(status, Status::fromDb, "status"), cursor, limit);
        return new BroadcastPage(p.items().stream().map(h -> view(h, List.of(), List.of())).toList(), p.nextCursor());
    }

    @GetMapping("/emergency-broadcasts/{id}")
    public BroadcastView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/emergency-broadcasts/{id}/acknowledgements")
    public BroadcastView acknowledge(@PathVariable String id) { return view(service.acknowledge(gate(), id)); }

    @PutMapping("/emergency-broadcasts/{id}/checklist/{itemId}")
    public BroadcastView checklist(@PathVariable String id, @PathVariable String itemId, @RequestBody(required = false) ChecklistBody in) {
        TenantContext ctx = gate();
        service.authorizeRespond(ctx);
        return view(service.setChecklistItem(ctx, id, itemId, in == null ? null : in.checked()));
    }

    @PostMapping("/emergency-broadcasts/{id}/stand-down")
    public BroadcastView standDown(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.standDown(gate(), id, ifMatch)); }

    @GetMapping("/emergency-broadcast-templates")
    public TemplateList templates() { return new TemplateList(service.templates(gate()).stream().map(EmergencyBroadcastsController::view).toList()); }

    @PutMapping("/emergency-broadcast-templates/{code}")
    public TemplateView putTemplate(@PathVariable String code, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) TemplateBody in) {
        TenantContext ctx = gate();
        service.authorizeConfigure(ctx);
        return view(service.putTemplate(ctx, parse(code, Code::fromDb, "code"), ifMatch, in == null ? null : in.items()));
    }
}
