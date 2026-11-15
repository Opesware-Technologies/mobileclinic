package com.opeshealth.specialties.api.forms;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.api.forms.SpecialtyFormsDtos.*;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Shared handlers of a specialty clinic module (Pass 11a). Each module subclasses this with its own {@code @RequestMapping}
 * ({@code /api/v1/specialties/<key>}) and its own flag {@code api.<key>} (default OFF => 404, checked before anything else).
 */
public abstract class SpecialtyFormsController {
    private final SpecialtyFormsService service;
    private final TenantFeatureFlags flags;

    protected SpecialtyFormsController(SpecialtyFormsService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    protected TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, service.module().flag())) throw new SpecialtiesException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping("/records")
    public FormPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String formType, @RequestParam(required = false) String cursor,
                         @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, formType, cursor, limit);
        return new FormPage(page.items().stream().map(SpecialtyFormsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/records/{id}")
    public FormView get(@PathVariable String id) { return SpecialtyFormsDtos.view(service.get(gate(), id)); }

    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public FormView create(@RequestBody(required = false) FormRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var input = in == null ? null : new SpecialtyFormsService.FormInput(in.patientId(), in.facilityId(), in.formType(), in.notes(), in.answers(), in.regimenId());
        return SpecialtyFormsDtos.view(service.create(ctx, input, key));
    }

    @PutMapping("/records/{id}")
    public FormView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) RevisionRequest in) {
        var ctx = gate();
        Long version = ifMatchVersion(ifMatch);
        return SpecialtyFormsDtos.view(service.update(ctx, id, version, in == null ? null : new SpecialtyFormsService.Revision(in.notes(), in.answers(), in.regimenId())));
    }

    @GetMapping("/reports/activity")
    public ActivityView activity(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return SpecialtyFormsDtos.view(from, to, service.activity(gate(), from, to));
    }

    /** Null when absent (the service refuses it AFTER the role check); a malformed value is -1, which never matches a stored version (=> 412). */
    public static Long ifMatchVersion(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) return null;
        String v = ifMatch.strip();
        if (v.startsWith("W/")) v = v.substring(2);
        v = v.replace("\"", "");
        try { return Long.parseLong(v); } catch (NumberFormatException e) { return -1L; }
    }
}
