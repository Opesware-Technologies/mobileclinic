package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsuranceVerification.Result;

/**
 * Anti-corruption port to insurers' eligibility services (CNPS, AXA, ...). The TypeScript app SIMULATED this call
 * ({@code Math.random() > 0.1} => verified); no insurer is ever contacted. Real adapters are added per insurer once
 * contracts/credentials exist (docs/BLOCKERS.md). The default adapter never invents a result.
 */
public interface InsurerEligibilityPort {
    record Outcome(Result result, String message) {}

    Outcome check(InsurancePolicy policy);

    /** Default: no insurer integration configured -> ERROR, never VERIFIED. */
    static InsurerEligibilityPort unconfigured() {
        return p -> new Outcome(Result.ERROR, "Insurer eligibility service is not configured for " + p.provider().label()
                + "; use manual verification with the paper certificate");
    }
}
