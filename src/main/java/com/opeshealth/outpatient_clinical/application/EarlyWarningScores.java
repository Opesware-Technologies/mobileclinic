package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.domain.News2Observations;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;

/**
 * Port (C-10): scores a just-recorded vitals set with NEWS2. The adapter delegates to inpatient-acute's NEWS2 service (its rule policy, its clinical gate and its
 * clinic-configured escalation levels); no threshold lives in this module. The caller has already authorised the write.
 */
public interface EarlyWarningScores {
    record Request(int ageYears, VitalSigns vitals, News2Observations observations) {}

    record Score(String status, String reason, Integer score, String riskLevel, String triggerCode, List<String> redParameters, boolean responseConfigured, String responder,
                 String responseTime, boolean notifyResponsibleClinician, Integer policyVersion, String policyLabel) {}

    Score score(TenantContext ctx, Request request);

    /** No scorer wired (a test building the service by hand): nothing is computed and the reason says so. */
    EarlyWarningScores NONE = (ctx, r) -> new Score("not_enabled", "NEWS2 scoring is not available in this deployment", null, null, null, List.of(), false, null, null, false, null, null);
}
