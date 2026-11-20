package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.inpatient_acute.application.News2Service;
import com.opeshealth.outpatient_clinical.application.EarlyWarningScores;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter of {@link EarlyWarningScores} over inpatient-acute's public NEWS2 service (application API only, per the module boundaries). */
public class News2EarlyWarningScores implements EarlyWarningScores {
    private final News2Service news2;

    public News2EarlyWarningScores(News2Service news2) { this.news2 = news2; }

    @Override
    public Score score(TenantContext ctx, Request r) {
        var v = r.vitals();
        var o = r.observations();
        var s = news2.scoreRecordedVitals(ctx, new News2Service.Input(r.ageYears(), v.respiratoryRate(), v.spO2Percent(), o.spo2Scale(), o.onSupplementalO2(), v.systolicBp(), v.heartRate(),
                v.temperatureC(), o.consciousness(), o.pregnancyStatus()));
        return new Score(s.status(), s.reason(), s.score(), s.riskLevel(), s.triggerCode(), s.redParameters(), s.responseConfigured(), s.responder(), s.responseTime(),
                s.notifyResponsibleClinician(), s.policyVersion(), s.policyLabel());
    }
}
