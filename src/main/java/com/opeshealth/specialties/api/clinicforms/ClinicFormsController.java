package com.opeshealth.specialties.api.clinicforms;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.api.clinicforms.ClinicFormDtos.*;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Shared HTTP surface of one specialty clinic-forms module (Pass 11a, D536): list/get/create/update + a count report. Each module subclass
 * carries its own {@code @RequestMapping}; the per-tenant flag of that module (default OFF) answers 404 before anything else.
 */
public abstract class ClinicFormsController {
    private final ClinicFormService service;
    private final TenantFeatureFlags flags;

    protected ClinicFormsController(ClinicFormService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, service.spec().flag())) throw new SpecialtiesException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping("/records")
    public FormPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String formType,
                         @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, formType, cursor, Math.max(1, Math.min(limit, 200)));
        return new FormPage(page.items().stream().map(ClinicFormDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/records/{id}")
    public FormView get(@PathVariable String id) { return ClinicFormDtos.view(service.get(gate(), id)); }

    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public FormView create(@RequestBody(required = false) FormRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (key == null || key.isBlank()) {
            requireWriter(ctx);
            throw new SpecialtiesException(Kind.INVALID, "Idempotency-Key header is required");
        }
        return ClinicFormDtos.view(service.create(ctx, in == null ? null : new ClinicFormService.Input(in.patientId(), in.facilityId(), in.formType(), in.notes(), in.answers()), key));
    }

    @PutMapping("/records/{id}")
    public FormView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) FormUpdateRequest in) {
        var ctx = gate();
        requireWriter(ctx);
        long v;
        try { v = Long.parseLong(ifMatch == null ? "" : ifMatch.replace("\"", "").replace("W/", "").strip()); } catch (NumberFormatException e) { throw new SpecialtiesException(Kind.INVALID, "If-Match header with the record version is required"); }
        return ClinicFormDtos.view(service.update(ctx, id, v, in == null ? null : new ClinicFormService.Update(in.notes(), in.answers())));
    }

    @GetMapping("/reports/record-counts")
    public FormCounts counts(@RequestParam String from, @RequestParam String to) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(service.spec().readRoles()::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");   // role before validation
        Instant f, t;
        try { f = Instant.parse(from); t = Instant.parse(to); } catch (java.time.format.DateTimeParseException e) { throw new SpecialtiesException(Kind.INVALID, "from/to must be ISO-8601 instants"); }
        var counts = service.countsByType(ctx, f, t);
        return new FormCounts(f.toString(), t.toString(), counts.entrySet().stream().map(e -> new TypeCount(e.getKey(), e.getValue())).toList());
    }

    private void requireWriter(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(service.spec().writeRoles()::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
