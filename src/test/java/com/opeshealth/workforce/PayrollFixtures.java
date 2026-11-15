package com.opeshealth.workforce;

import com.opeshealth.workforce.application.PayrollParameters;
import com.opeshealth.workforce.domain.CameroonPayroll.Bracket;
import com.opeshealth.workforce.domain.CameroonPayroll.Params;
import com.opeshealth.workforce.domain.CameroonPayroll.Tier;
import java.util.List;

/**
 * TEST FIXTURE ONLY: the unconfirmed values ported from the TypeScript engine, equal to the seed row of V34600 (PayrollParametersDataTest proves they are equal).
 * Production code has no such literal: it reads platform.statutory_parameter_set.
 */
public final class PayrollFixtures {
    private PayrollFixtures() {}

    public static Params ported() {
        return new Params(1, 750000, 0.042, 0.07, 0.042, 0.0175, 0.7, 41667, 62000,
                List.of(new Bracket(0, 166667.0, 0, 0.1), new Bracket(166667, 250000.0, 16667, 0.15), new Bracket(250000, 416667.0, 29167, 0.25), new Bracket(416667, null, 70834, 0.35)),
                0.1, 0.01, 750, List.of(new Tier(300000, 4550), new Tier(100000, 1950)), 750, List.of(new Tier(300000, 1500)));
    }

    public static PayrollParameters port() { return period -> ported(); }
}
