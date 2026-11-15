package com.opeshealth.platform;

import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.domain.ClinicalGate;
import java.util.Set;

/** Test helper: in-memory clinical gates for tests that build a service by hand. The listed gates are ON for every tenant; everything else is OFF (the production default). */
public final class TestGates {
    private TestGates() {}

    public static ClinicalGates on(ClinicalGate... gates) {
        Set<ClinicalGate> on = Set.of(gates);
        return (ctx, gate) -> on.contains(gate);
    }

    public static ClinicalGates all() { return on(ClinicalGate.values()); }
}
