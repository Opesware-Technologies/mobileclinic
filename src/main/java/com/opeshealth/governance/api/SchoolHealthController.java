package com.opeshealth.governance.api;

import com.opeshealth.governance.application.schoolhealth.SchoolHealthService;
import com.opeshealth.governance.domain.schoolhealth.SchoolHealth;
import com.opeshealth.governance.domain.schoolhealth.SchoolHealth.*;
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
 * Module 97 School Health Screening and Parent Notification (verification required: WHO and UNESCO Global standards for health-promoting schools (2021)). Flag api.school_health (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/school-screening")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SchoolHealthController {
    public static final String FLAG = "api.school_health";

    public record RecView(String id, String facilityId, String patientId, Map<String, String> values, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecPage(List<RecView> items, String nextCursor) {}
    public record RecList(List<RecView> items) {}

    private final SchoolHealthService service;
    private final TenantFeatureFlags flags;

    public SchoolHealthController(SchoolHealthService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    static RecView view(Rec r) {
        return new RecView(r.id(), r.facilityId(), r.patientId(), r.v(), r.status().db(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @PostMapping("/screenings")
    @ResponseStatus(HttpStatus.CREATED)
    public RecView create(@RequestBody(required = false) Map<String, Object> in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        Map<String, Object> rest = in == null ? null : new LinkedHashMap<>(in);
        String facilityId = rest == null ? null : str(rest.remove("facilityId"));
        String patientId = rest == null ? null : str(rest.remove("patientId"));
        return view(service.create(ctx, facilityId, patientId, rest, key));
    }

    @GetMapping("/screenings")
    public RecPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new RecPage(p.items().stream().map(SchoolHealthController::view).toList(), p.nextCursor());
    }

    @GetMapping("/screenings/{id}")
    public RecView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/screenings/{id}/assessment")
    public RecView assessment(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "assessment");
        return view(service.assessment(ctx, id, ifMatch, in));
    }

    @PostMapping("/screenings/{id}/parent-notification")
    public RecView parentNotification(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "parentNotification");
        return view(service.parentNotification(ctx, id, ifMatch, in));
    }

    @PostMapping("/screenings/{id}/referral")
    public RecView referral(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "referral");
        return view(service.referral(ctx, id, ifMatch, in));
    }

    @PostMapping("/screenings/{id}/closure")
    public RecView closure(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "closure");
        return view(service.closure(ctx, id, ifMatch, in));
    }
}
