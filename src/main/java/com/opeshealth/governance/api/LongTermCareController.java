package com.opeshealth.governance.api;

import com.opeshealth.governance.application.longtermcare.LongTermCareService;
import com.opeshealth.governance.domain.longtermcare.LongTermCare;
import com.opeshealth.governance.domain.longtermcare.LongTermCare.*;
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
 * Module 96 Long-Term Care Resident Plan (verification required: US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019). Flag api.long_term_care (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/long-term-care")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LongTermCareController {
    public static final String FLAG = "api.long_term_care";

    public record RecView(String id, String facilityId, String patientId, Map<String, String> values, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecPage(List<RecView> items, String nextCursor) {}
    public record RecList(List<RecView> items) {}

    private final LongTermCareService service;
    private final TenantFeatureFlags flags;

    public LongTermCareController(LongTermCareService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    static RecView view(Rec r) {
        return new RecView(r.id(), r.facilityId(), r.patientId(), r.v(), r.status().db(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @PostMapping("/resident-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public RecView create(@RequestBody(required = false) Map<String, Object> in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        Map<String, Object> rest = in == null ? null : new LinkedHashMap<>(in);
        String facilityId = rest == null ? null : str(rest.remove("facilityId"));
        String patientId = rest == null ? null : str(rest.remove("patientId"));
        return view(service.create(ctx, facilityId, patientId, rest, key));
    }

    @GetMapping("/resident-plans")
    public RecPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new RecPage(p.items().stream().map(LongTermCareController::view).toList(), p.nextCursor());
    }

    @GetMapping("/resident-plans/review-due")
    public RecList reviewDue(@RequestParam(required = false) String asOf) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        LocalDate d;
        try { d = asOf == null ? null : LocalDate.parse(asOf); } catch (DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid asOf"); }
        return new RecList(service.due(ctx, "nextReviewDate", List.of(Status.CARE_PLANNED), d).stream().map(LongTermCareController::view).toList());
    }

    @GetMapping("/resident-plans/{id}")
    public RecView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/resident-plans/{id}/care-plan")
    public RecView carePlan(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "carePlan");
        return view(service.carePlan(ctx, id, ifMatch, in));
    }

    @PostMapping("/resident-plans/{id}/review")
    public RecView review(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "review");
        return view(service.review(ctx, id, ifMatch, in));
    }

    @PostMapping("/resident-plans/{id}/discharge")
    public RecView discharge(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "discharge");
        return view(service.discharge(ctx, id, ifMatch, in));
    }
}
