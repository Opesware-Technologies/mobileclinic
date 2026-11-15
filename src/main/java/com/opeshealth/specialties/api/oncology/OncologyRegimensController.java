package com.opeshealth.specialties.api.oncology;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.oncology.OncologyModule;
import com.opeshealth.specialties.application.oncology.RegimenCatalogueService;
import com.opeshealth.specialties.domain.oncology.Regimens.Regimen;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** The clinic's oncology regimen catalogue (empty by default; nothing seeded); flag {@code api.oncology}. */
@RestController
@RequestMapping("/api/v1/specialties/oncology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OncologyRegimensController {
    public record RegimenRequest(String name, String description, Boolean active) {}
    public record RegimenView(String id, String name, String description, boolean active, String createdBy, String createdAt, String updatedBy, String updatedAt, long version) {}
    public record RegimenPage(List<RegimenView> items, String nextCursor) {}

    private final RegimenCatalogueService service;
    private final TenantFeatureFlags flags;

    public OncologyRegimensController(RegimenCatalogueService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, OncologyModule.SPEC.flag())) throw new SpecialtiesException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static RegimenView view(Regimen r) {
        return new RegimenView(r.id(), r.name(), r.description(), r.active(), r.createdByActor(), r.createdAt().toString(), r.updatedByActor(), r.updatedAt().toString(), r.version());
    }

    @GetMapping("/regimens")
    public RegimenPage list(@RequestParam(required = false) Boolean active, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), active, cursor, limit);
        return new RegimenPage(page.items().stream().map(OncologyRegimensController::view).toList(), page.nextCursor());
    }

    @GetMapping("/regimens/{id}")
    public RegimenView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/regimens")
    @ResponseStatus(HttpStatus.CREATED)
    public RegimenView create(@RequestBody(required = false) RegimenRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.create(ctx, in == null ? null : new RegimenCatalogueService.RegimenInput(in.name(), in.description(), in.active()), key));
    }

    @PutMapping("/regimens/{id}")
    public RegimenView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) RegimenRequest in) {
        var ctx = gate();
        return view(service.update(ctx, id, com.opeshealth.specialties.api.forms.SpecialtyFormsController.ifMatchVersion(ifMatch), in == null ? null : new RegimenCatalogueService.RegimenInput(in.name(), in.description(), in.active())));
    }
}
