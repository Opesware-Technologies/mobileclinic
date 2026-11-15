package com.opeshealth.workforce.application;

import com.opeshealth.workforce.domain.CameroonPayroll;
import java.time.YearMonth;

/** Port: the statutory payroll parameters in force for a pay period (D800). Data, versioned by effective date; never a code literal. Fails closed when none is configured. */
public interface PayrollParameters {
    /** The set whose effective date is on or before the FIRST day of the period; {@link WorkforceException.Kind#INVALID} when there is none. */
    CameroonPayroll.Params effectiveFor(YearMonth period);

    PayrollParameters NOT_CONFIGURED = period -> { throw new WorkforceException(WorkforceException.Kind.INVALID, "statutory payroll parameters are not configured"); };
}
