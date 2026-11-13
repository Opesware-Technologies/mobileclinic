package com.opeshealth.workforce.domain;

/**
 * Cameroon statutory payroll calculation (CNPS + IRPP + CAC + CFC + RAV + TDL), BR-017: an EXACT port of {@code calculateCameroonPayroll}
 * (src/db/wave1SeedData.ts:23-93), proven by golden vectors generated from the real TypeScript (src/db/__tests__/payrollGolden.test.ts).
 *
 * <p>The TypeScript comments call it "simplified": every rate, ceiling, bracket and fixed tax below is carried over UNCHANGED and is NOT validated against
 * the current statute (docs/CLINICAL_REVIEW_TODO.md). Arithmetic is IEEE double exactly as JavaScript, and {@link Math#round} has the same
 * ties-toward-positive-infinity rule as {@code Math.round}. Amounts in and out are XAF; the REST API accepts whole XAF only.
 */
public final class CameroonPayroll {
    private CameroonPayroll() {}

    public record Result(double grossSalaryXaf, double cnpsPvidEmployeeXaf, double irppTaxXaf, double cacSurtaxXaf, double creditFoncierEmployeeXaf, double ravTaxXaf, double tdlTaxXaf,
                         double totalEmployeeDeductionsXaf, double cnpsFamilyAllowanceEmployerXaf, double cnpsPvidEmployerXaf, double cnpsWorkInjuryEmployerXaf, double totalEmployerCnpsXaf,
                         double netPayableXaf) {}

    private static double round(double x) { return (double) Math.round(x); }

    public static Result calculate(double baseSalaryXaf, double onCallAllowanceXaf, double clinicalRiskAllowanceXaf, double transportHousingAllowanceXaf) {
        double gross = baseSalaryXaf + onCallAllowanceXaf + clinicalRiskAllowanceXaf + transportHousingAllowanceXaf;

        // CNPS ceiling: 750,000 XAF / month
        double cnpsPensionableBase = Math.min(gross, 750000);
        double cnpsPvidEmployee = round(cnpsPensionableBase * 0.042);

        // employer CNPS: 7.0% family allowances (capped) + 4.2% PVID (capped) + 1.75% work injury (uncapped)
        double familyEmployer = round(cnpsPensionableBase * 0.07);
        double pvidEmployer = round(cnpsPensionableBase * 0.042);
        double workInjuryEmployer = round(gross * 0.0175);
        double totalEmployerCnps = familyEmployer + pvidEmployer + workInjuryEmployer;

        // progressive IRPP (simplified monthly brackets after 30% abatement and CNPS deduction)
        double taxable = Math.max(0, gross * 0.7 - cnpsPvidEmployee - 41667);
        double irpp = 0;
        if (gross > 62000) {
            if (taxable <= 166667) irpp = round(taxable * 0.1);
            else if (taxable <= 250000) irpp = round(16667 + (taxable - 166667) * 0.15);
            else if (taxable <= 416667) irpp = round(29167 + (taxable - 250000) * 0.25);
            else irpp = round(70834 + (taxable - 416667) * 0.35);
        }
        double cac = round(irpp * 0.1);                       // 10% communal additional centimes
        double cfc = round(gross * 0.01);                     // 1% credit foncier
        double rav = gross >= 300000 ? 4550 : gross >= 100000 ? 1950 : 750;
        double tdl = gross >= 300000 ? 1500 : 750;

        double totalDeductions = cnpsPvidEmployee + irpp + cac + cfc + rav + tdl;
        double net = Math.max(0, gross - totalDeductions);

        return new Result(gross, cnpsPvidEmployee, irpp, cac, cfc, rav, tdl, totalDeductions, familyEmployer, pvidEmployer, workInjuryEmployer, totalEmployerCnps, net);
    }
}
