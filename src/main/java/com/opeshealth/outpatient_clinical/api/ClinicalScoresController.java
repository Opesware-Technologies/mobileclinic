package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.ClinicalScoreService;
import com.opeshealth.outpatient_clinical.domain.scores.ClinicalScores.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Stateless published-score calculators (GCS, qSOFA, CURB-65, SOFA, APACHE II, Cockcroft-Gault, CKD-EPI 2021). Nothing is stored. Order: flag {@code api.outpatient_clinical} (404 when off),
 * role (admin, clinician), gate {@code clinical_scores} (403 FEATURE_NOT_ENABLED when off, default), then the body. CLINICAL-RISK: every answer says clinician review required.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/clinical-scores")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalScoresController extends OutpatientApi {
    private final ClinicalScoreService service;

    public ClinicalScoresController(ClinicalScoreService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    public record GcsRequest(Integer eye, Integer verbal, Integer motor) {}
    public record QsofaRequest(Double respiratoryRate, Double systolicBp, Integer gcsTotal, Boolean alteredMentation) {}
    public record Curb65Request(Boolean confusion, Double ureaMmolL, Double respiratoryRate, Double systolicBp, Double diastolicBp, Integer ageYears) {}
    public record CockcroftGaultRequest(Integer ageYears, Double weightKg, Double creatinineMgDl, Boolean female) {}
    public record CkdEpiRequest(Integer ageYears, Double creatinineMgDl, Boolean female) {}

    private static <T> T req(T v, String n) { if (v == null) throw new IllegalArgumentException(n + " is required"); return v; }

    @PostMapping("/gcs")
    public Result gcs(@RequestBody GcsRequest in) { return service.gcs(gate(), in.eye(), in.verbal(), in.motor()); }

    @PostMapping("/qsofa")
    public Result qsofa(@RequestBody QsofaRequest in) {
        var ctx = gate();
        service.authorize(ctx);
        return service.qsofa(ctx, req(in.respiratoryRate(), "respiratoryRate"), req(in.systolicBp(), "systolicBp"), in.gcsTotal(), in.alteredMentation());
    }

    @PostMapping("/curb-65")
    public Result curb65(@RequestBody Curb65Request in) {
        var ctx = gate();
        service.authorize(ctx);
        return service.curb65(ctx, req(in.confusion(), "confusion"), req(in.ureaMmolL(), "ureaMmolL"), req(in.respiratoryRate(), "respiratoryRate"),
                req(in.systolicBp(), "systolicBp"), req(in.diastolicBp(), "diastolicBp"), req(in.ageYears(), "ageYears"));
    }

    @PostMapping("/sofa")
    public Result sofa(@RequestBody SofaInput in) { return service.sofa(gate(), in); }

    @PostMapping("/apache-ii")
    public Result apacheII(@RequestBody ApacheInput in) { return service.apacheII(gate(), in); }

    @PostMapping("/egfr/cockcroft-gault")
    public RenalResult cockcroftGault(@RequestBody CockcroftGaultRequest in) {
        var ctx = gate();
        service.authorize(ctx);
        return service.cockcroftGault(ctx, req(in.ageYears(), "ageYears"), req(in.weightKg(), "weightKg"), req(in.creatinineMgDl(), "creatinineMgDl"), req(in.female(), "female"));
    }

    @PostMapping("/egfr/ckd-epi-2021")
    public RenalResult ckdEpi(@RequestBody CkdEpiRequest in) {
        var ctx = gate();
        service.authorize(ctx);
        return service.ckdEpi2021(ctx, req(in.ageYears(), "ageYears"), req(in.creatinineMgDl(), "creatinineMgDl"), req(in.female(), "female"));
    }
}
