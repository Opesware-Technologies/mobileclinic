package com.opeshealth.governance.api;

import com.opeshealth.governance.application.vigilance.VigilanceService;
import com.opeshealth.governance.domain.vigilance.Vigilance;
import com.opeshealth.governance.domain.vigilance.Vigilance.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 99 Adverse Drug Reaction Reports (verification required: WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report). Flag api.vigilance (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/adr-reporting")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class VigilanceController {
    public static final String FLAG = "api.vigilance";

    public record RecView(String id, String facilityId, String patientId, Map<String, String> values, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecPage(List<RecView> items, String nextCursor) {}
    public record RecList(List<RecView> items) {}

    private final VigilanceService service;
    private final TenantFeatureFlags flags;

    public VigilanceController(VigilanceService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    static RecView view(Rec r) {
        return new RecView(r.id(), r.facilityId(), r.patientId(), r.v(), r.status().db(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @PostMapping("/adr-reports")
    @ResponseStatus(HttpStatus.CREATED)
    public RecView create(@RequestBody(required = false) Map<String, Object> in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        Map<String, Object> rest = in == null ? null : new LinkedHashMap<>(in);
        String facilityId = rest == null ? null : str(rest.remove("facilityId"));
        String patientId = rest == null ? null : str(rest.remove("patientId"));
        return view(service.create(ctx, facilityId, patientId, rest, key));
    }

    @GetMapping("/adr-reports")
    public RecPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new RecPage(p.items().stream().map(VigilanceController::view).toList(), p.nextCursor());
    }

    @GetMapping("/adr-reports/{id}")
    public RecView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/adr-reports/{id}/causality-assessment")
    public RecView causalityAssessment(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "causalityAssessment");
        return view(service.causalityAssessment(ctx, id, ifMatch, in));
    }

    @PostMapping("/adr-reports/{id}/regulator-submission")
    public RecView regulatorSubmission(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "regulatorSubmission");
        return view(service.regulatorSubmission(ctx, id, ifMatch, in));
    }

    @PostMapping("/adr-reports/{id}/closure")
    public RecView closure(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "closure");
        return view(service.closure(ctx, id, ifMatch, in));
    }
}
