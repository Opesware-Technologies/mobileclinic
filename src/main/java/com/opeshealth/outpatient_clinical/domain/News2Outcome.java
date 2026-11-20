package com.opeshealth.outpatient_clinical.domain;

import java.util.List;

/**
 * The NEWS2 evaluation computed server-side when a triage vitals set was saved, stored with it (C-10). {@code status}: computed, not_enabled, not_applicable,
 * not_configured or not_requested; when not computed every score field is null and {@code reason} says why. {@code responder}/{@code responseTime} are the clinic's
 * configured escalation response for the trigger (null = UNSET, never invented). {@code notified}: the responsible clinician was notified (clinic-configured per trigger).
 */
public record News2Outcome(String status, String reason, Integer score, String riskLevel, String triggerCode, List<String> redParameters, String responder, String responseTime,
                           boolean notified, Integer policyVersion, String policyLabel) {
    public News2Outcome { redParameters = redParameters == null ? List.of() : List.copyOf(redParameters); }

    public boolean computed() { return "computed".equals(status); }

    public static News2Outcome notComputed(String status, String reason) { return new News2Outcome(status, reason, null, null, null, List.of(), null, null, false, null, null); }
}
