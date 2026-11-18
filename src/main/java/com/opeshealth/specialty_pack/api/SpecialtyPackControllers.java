package com.opeshealth.specialty_pack.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialty_pack.application.SpecialtyPackService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * One thin controller per module (path + flag only); the behaviour is {@link SpecialtyPackController}. Diagnostics modules live under /api/v1/diagnostics/standards/..., the others under
 * /api/v1/specialties/standards/..., beside the module's own generic form-record routes.
 */
public final class SpecialtyPackControllers {
    private SpecialtyPackControllers() {}

    @RestController @RequestMapping("/api/v1/diagnostics/standards/anatomic-pathology") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class AnatomicPathology extends SpecialtyPackController { public AnatomicPathology(SpecialtyPackService s, TenantFeatureFlags f) { super("anatomic_pathology", s, f); }
        @PutMapping("/checklists/{code}")
        public ChecklistDetail importChecklist(@PathVariable String code, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) Map<String, Object> definition) {
            return super.importChecklist(code, ifMatch, definition);
        }
    }

    @RestController @RequestMapping("/api/v1/diagnostics/standards/procedure-diagnostics") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ProcedureDiagnostics extends SpecialtyPackController { public ProcedureDiagnostics(SpecialtyPackService s, TenantFeatureFlags f) { super("procedure_diagnostics", s, f); } }

    @RestController @RequestMapping("/api/v1/specialties/standards/dental") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Dental extends SpecialtyPackController { public Dental(SpecialtyPackService s, TenantFeatureFlags f) { super("dental", s, f); } }

    @RestController @RequestMapping("/api/v1/specialties/standards/ophthalmology") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Ophthalmology extends SpecialtyPackController { public Ophthalmology(SpecialtyPackService s, TenantFeatureFlags f) { super("ophthalmology", s, f); } }

    @RestController @RequestMapping("/api/v1/specialties/standards/ent") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Ent extends SpecialtyPackController { public Ent(SpecialtyPackService s, TenantFeatureFlags f) { super("ent", s, f); } }

    @RestController @RequestMapping("/api/v1/specialties/standards/cardiology") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Cardiology extends SpecialtyPackController { public Cardiology(SpecialtyPackService s, TenantFeatureFlags f) { super("cardiology", s, f); } }

    @RestController @RequestMapping("/api/v1/specialties/standards/neurology") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Neurology extends SpecialtyPackController { public Neurology(SpecialtyPackService s, TenantFeatureFlags f) { super("neurology", s, f); } }
}
