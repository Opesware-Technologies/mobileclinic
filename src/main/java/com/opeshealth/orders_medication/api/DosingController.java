package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.DosingService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Regimen;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Dosing suggestions (BR-008) and paediatric dose arithmetic (BR-009). Both are refused with FEATURE_NOT_ENABLED until the tenant's clinical gate is turned ON with a
 * sign-off. Module flag api.orders_medication (default OFF => 404). Results are decision support for a clinician, never an order.
 */
@RestController
@RequestMapping("/api/v1/orders-medication/dosing")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DosingController {
    public record SuggestionRequest(String drugId, Double weightKg, Integer ageYears, String form, String unit, String freqTds, String contraindicatedChild) {}
    public record SuggestionView(boolean suitable, String dosage, String frequency, int durationDays, int quantityDispensed, String instructions, String formulaReason, String warningNote,
                                 boolean pediatricRegimen, String regimen, boolean pediatric, String guard, String notice, int policyVersion, String policyLabel) {}
    public record PaediatricDoseRequest(Double weightKg, Double mgPerKg, Double concentrationMgPerMl) {}
    public record PaediatricDoseView(double mg, Double ml, String guard, String notice) {}
    public record RegimenMapRequest(String regimen, String signoffReference) {}
    public record RegimenMapView(String drugId, String regimen, String signoffReference, String updatedBy, Instant updatedAt, long version) {}
    public record RegimenMapPage(List<RegimenMapView> items, String nextCursor) {}

    private final DosingService service;
    private final TenantFeatureFlags flags;

    public DosingController(DosingService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping("/suggestions")
    public SuggestionView suggest(@RequestBody SuggestionRequest in) {
        var r = service.suggest(gate(), new DosingService.SuggestInput(in.drugId(), in.weightKg(), in.ageYears(), in.form(), in.unit(), in.freqTds(), in.contraindicatedChild()));
        var s = r.suggestion();
        return new SuggestionView(s.suitable(), s.dosage(), s.frequency(), s.durationDays(), s.quantityDispensed(), s.instructions(), s.formulaReason(), s.warningNote(), s.pediatricRegimen(),
                r.regimen().name(), r.pediatric(), r.guard(), r.notice(), r.policyVersion(), r.policyLabel());
    }

    @PostMapping("/paediatric-doses")
    public PaediatricDoseView paediatricDose(@RequestBody PaediatricDoseRequest in) {
        var r = service.paediatricDose(gate(), in.weightKg(), in.mgPerKg(), in.concentrationMgPerMl());
        return new PaediatricDoseView(r.dose().mg(), r.dose().ml(), r.guard(), r.notice());
    }

    @GetMapping("/regimen-map")
    public RegimenMapPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), cursor, limit);
        return new RegimenMapPage(p.items().stream().map(DosingController::view).toList(), p.nextCursor());
    }

    @PutMapping("/regimen-map/{drugId}")
    public RegimenMapView put(@PathVariable String drugId, @RequestHeader("If-Match") long ifMatch, @RequestBody RegimenMapRequest in) {
        var ctx = gate();
        Regimen r;
        try {
            r = in.regimen() == null ? null : Regimen.valueOf(in.regimen());
        } catch (IllegalArgumentException e) {
            r = null;
        }
        return view(service.put(ctx, drugId, r, in.signoffReference(), ifMatch));
    }

    private static RegimenMapView view(DosingService.MapEntry e) {
        return new RegimenMapView(e.drugId(), e.regimen().name(), e.signoffReference(), e.updatedBy(), e.updatedAt(), e.version());
    }
}
