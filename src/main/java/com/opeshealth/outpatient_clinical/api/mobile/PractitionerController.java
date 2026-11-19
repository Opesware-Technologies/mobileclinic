package com.opeshealth.outpatient_clinical.api.mobile;

import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Acknowledgement;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Mobile practitioner app: role home dashboard and lab-result acknowledgement. Flag api.mobile_practitioner (default OFF => 404). Headers and body are read
 * only after the role check, so a refused role always gets 403 first.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PractitionerController {
    public static final String FLAG = "api.mobile_practitioner";

    public record TileView(String key, String role, Long count, String status, String note) {}
    public record DashboardView(String generatedAt, String facilityId, List<String> roles, Integer emarWindowMinutes, List<TileView> tiles) {}
    public record AckView(String id, String labOrderId, long orderVersion, String facilityId, String patientId, String acknowledgedBy, String acknowledgedAt, String note) {}
    public record AckList(List<AckView> items) {}

    private final PractitionerService service;
    private final TenantFeatureFlags flags;

    public PractitionerController(PractitionerService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Body {"note": string|null}, optional; parsed only after the role check. */
    static String note(String raw) {
        if (raw == null || raw.isBlank()) return null;
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || b.isNull()) return null;
        if (!b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        JsonNode n = b.get("note");
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, "note must be a string");
        return n.asString();
    }

    static AckView view(Acknowledgement a) {
        return new AckView(a.id(), a.labOrderId(), a.orderVersion(), a.facilityId(), a.patientId(), a.acknowledgedBy(), a.acknowledgedAt().toString(), a.note());
    }

    @GetMapping("/practitioner-dashboard")
    public DashboardView dashboard(@RequestParam(required = false) String facilityId) {
        TenantContext ctx = gate();
        service.authorizeDashboard(ctx);
        var d = service.dashboard(ctx, facilityId);
        return new DashboardView(d.generatedAt().toString(), d.facilityId(), d.roles(), d.emarWindowMinutes(),
                d.tiles().stream().map(t -> new TileView(t.key(), t.role(), t.count(), t.status().db(), t.note())).toList());
    }

    @PostMapping("/lab-results/{labOrderId}/acknowledgements")
    @ResponseStatus(HttpStatus.CREATED)
    public AckView acknowledge(@PathVariable String labOrderId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                               @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeAcknowledge(ctx);
        return view(service.acknowledge(ctx, labOrderId, ifMatch, key, note(body)));
    }

    @GetMapping("/lab-results/{labOrderId}/acknowledgements")
    public AckList acknowledgements(@PathVariable String labOrderId) {
        return new AckList(service.acknowledgements(gate(), labOrderId).stream().map(PractitionerController::view).toList());
    }
}
