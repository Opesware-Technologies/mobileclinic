package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.application.News2Service;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * NEWS2 (BR-003): stateless adult scoring with the single-parameter red-score trigger, refused with FEATURE_NOT_ENABLED until the tenant's gate news2_scoring is ON,
 * and the clinic-configurable escalation levels (empty by default). Module flag api.inpatient_acute (default OFF => 404).
 */
@RestController
@RequestMapping("/api/v1/inpatient-acute/news2")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class News2Controller extends InpatientApi {
    public record News2Request(Integer ageYears, Double respiratoryRate, Double spo2Pct, String spo2Scale, Boolean onSupplementalO2, Double systolicBp, Double heartRate,
                               Double temperatureCelsius, String avpu, String pregnancyStatus) {}
    public record EscalationView(String triggerCode, String responder, String responseTime, String signoffReference, String updatedBy, Instant updatedAt, long version, boolean notifyResponsibleClinician) {}
    public record News2Result(int score, String riskLevel, boolean sepsisScreeningRequired, boolean singleParameterRed, List<String> redParameters, Map<String, Integer> parameterScores,
                              String triggerCode, boolean responseConfigured, EscalationView response, String notice, int policyVersion, String policyLabel) {}
    public record EscalationLevelsView(List<EscalationView> items) {}
    public record EscalationRequest(String triggerCode, String responder, String responseTime, String signoffReference, Boolean notifyResponsibleClinician) {}

    private final News2Service service;

    public News2Controller(News2Service service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping("/evaluations")
    public News2Result evaluate(@RequestBody News2Request in) {
        var e = service.evaluate(gate(), new News2Service.Input(in.ageYears(), in.respiratoryRate(), in.spo2Pct(), in.spo2Scale(), in.onSupplementalO2(), in.systolicBp(), in.heartRate(),
                in.temperatureCelsius(), in.avpu(), in.pregnancyStatus()));
        var d = e.detail();
        return new News2Result(d.score(), d.riskLevel().db(), d.sepsisScreeningRequired(), d.singleParameterRed(), d.redParameters(), d.parameterScores(), e.triggerCode(), e.responseConfigured(),
                e.response() == null ? null : view(e.response()), e.notice(), e.policyVersion(), e.policyLabel());
    }

    @GetMapping("/escalation-levels")
    public EscalationLevelsView levels() { return new EscalationLevelsView(service.levels(gate()).stream().map(News2Controller::view).toList()); }

    @PutMapping("/escalation-levels")
    public EscalationView put(@RequestHeader("If-Match") long ifMatch, @RequestBody EscalationRequest in) {
        return view(service.putLevel(gate(), in.triggerCode(), in.responder(), in.responseTime(), in.signoffReference(), Boolean.TRUE.equals(in.notifyResponsibleClinician()), ifMatch));
    }

    private static EscalationView view(News2Service.Level l) {
        return new EscalationView(l.triggerCode(), l.responder(), l.responseTime(), l.signoffReference(), l.updatedBy(), l.updatedAt(), l.version(), l.notifyResponsibleClinician());
    }
}
