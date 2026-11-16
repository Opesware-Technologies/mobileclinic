package com.opeshealth.governance.api;

import com.opeshealth.governance.application.socialwork.SocialWorkService;
import com.opeshealth.governance.domain.socialwork.SocialWork;
import com.opeshealth.governance.domain.socialwork.SocialWork.*;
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
 * Module 80 Social Work Case Flow (verification required: NASW Standards for Social Work Practice in Health Care Settings (2016)). Flag api.patient_relations (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/patient-relations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SocialWorkController {
    public static final String FLAG = "api.patient_relations";

    public record RecView(String id, String facilityId, String patientId, Map<String, String> values, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecPage(List<RecView> items, String nextCursor) {}
    public record RecList(List<RecView> items) {}

    private final SocialWorkService service;
    private final TenantFeatureFlags flags;

    public SocialWorkController(SocialWorkService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    static RecView view(Rec r) {
        return new RecView(r.id(), r.facilityId(), r.patientId(), r.v(), r.status().db(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @PostMapping("/social-work-cases")
    @ResponseStatus(HttpStatus.CREATED)
    public RecView create(@RequestBody(required = false) Map<String, Object> in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        Map<String, Object> rest = in == null ? null : new LinkedHashMap<>(in);
        String facilityId = rest == null ? null : str(rest.remove("facilityId"));
        String patientId = rest == null ? null : str(rest.remove("patientId"));
        return view(service.create(ctx, facilityId, patientId, rest, key));
    }

    @GetMapping("/social-work-cases")
    public RecPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new RecPage(p.items().stream().map(SocialWorkController::view).toList(), p.nextCursor());
    }

    @GetMapping("/social-work-cases/plan-review-due")
    public RecList planReviewDue(@RequestParam(required = false) String asOf) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        LocalDate d;
        try { d = asOf == null ? null : LocalDate.parse(asOf); } catch (DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid asOf"); }
        return new RecList(service.due(ctx, "planReviewDate", List.of(Status.PLANNED), d).stream().map(SocialWorkController::view).toList());
    }

    @GetMapping("/social-work-cases/{id}")
    public RecView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/social-work-cases/{id}/assessment")
    public RecView assessment(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "assessment");
        return view(service.assessment(ctx, id, ifMatch, in));
    }

    @PostMapping("/social-work-cases/{id}/plan")
    public RecView plan(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "plan");
        return view(service.plan(ctx, id, ifMatch, in));
    }

    @PostMapping("/social-work-cases/{id}/closure")
    public RecView closure(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "closure");
        return view(service.closure(ctx, id, ifMatch, in));
    }
}
