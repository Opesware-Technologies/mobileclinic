package com.opeshealth.workforce.domain;

/**
 * Cameroon statutory payroll calculation (CNPS + IRPP + CAC + CFC + RAV + TDL), BR-017: an EXACT port of {@code calculateCameroonPayroll}
 * (src/db/wave1SeedData.ts:23-93), proven by golden vectors generated from the real TypeScript (src/db/__tests__/payrollGolden.test.ts).
 *
 * <p>The TypeScript comments call it "simplified": every rate, ceiling, bracket and fixed tax is carried over UNCHANGED into the seeded parameter set (V34600) and is NOT validated against
 * the current statute (docs/CLINICAL_REVIEW_TODO.md). Arithmetic is IEEE double exactly as JavaScript, and {@link Math#round} has the same
 * ties-toward-positive-infinity rule as {@code Math.round}. Amounts in and out are XAF; the REST API accepts whole XAF only.
 */
public final class CameroonPayroll {
    private CameroonPayroll() {}

    public record Result(double grossSalaryXaf, double cnpsPvidEmployeeXaf, double irppTaxXaf, double cacSurtaxXaf, double creditFoncierEmployeeXaf, double ravTaxXaf, double tdlTaxXaf,
                         double totalEmployeeDeductionsXaf, double cnpsFamilyAllowanceEmployerXaf, double cnpsPvidEmployerXaf, double cnpsWorkInjuryEmployerXaf, double totalEmployerCnpsXaf,
                         double netPayableXaf) {}

    private static double round(double x) { return (double) Math.round(x); }

    /** One IRPP bracket: tax = base + (taxable - from) x rate while taxable <= upTo (null = no upper bound). */
    public record Bracket(double fromXaf, Double upToXaf, double baseXaf, double rate) {}
    /** A tiered fixed amount: the first tier (list order) whose minimum the gross reaches applies, else the default. */
    public record Tier(double minGrossXaf, double amountXaf) {}

    /**
     * Statutory parameters (D800). Every rate, ceiling, bracket and fixed tax is DATA read from {@code platform.statutory_parameter_set} (versioned by effective date, edited only by the platform admin);
     * there is no literal in this class. {@code setId} names the set that was used so a payslip can record it.
     */
    public record Params(long setId, double pensionCeilingXaf, double employeePvidRate, double employerFamilyAllowanceRate, double employerPvidRate, double employerWorkInjuryRate, double irppAbatementRate,
                         double irppMonthlyAllowanceXaf, double irppMinGrossXaf, java.util.List<Bracket> irppBrackets, double cacRateOnIrpp, double creditFoncierRate, double ravDefaultXaf,
                         java.util.List<Tier> ravTiers, double tdlDefaultXaf, java.util.List<Tier> tdlTiers) {
        public Params {
            irppBrackets = java.util.List.copyOf(irppBrackets);
            ravTiers = java.util.List.copyOf(ravTiers);
            tdlTiers = java.util.List.copyOf(tdlTiers);
            if (irppBrackets.isEmpty()) throw new IllegalArgumentException("at least one IRPP bracket is required");
        }
    }

    private static double tier(java.util.List<Tier> tiers, double dflt, double gross) {
        for (Tier t : tiers) if (gross >= t.minGrossXaf()) return t.amountXaf();
        return dflt;
    }

    public static Result calculate(Params p, double baseSalaryXaf, double onCallAllowanceXaf, double clinicalRiskAllowanceXaf, double transportHousingAllowanceXaf) {
        double gross = baseSalaryXaf + onCallAllowanceXaf + clinicalRiskAllowanceXaf + transportHousingAllowanceXaf;

        double cnpsPensionableBase = Math.min(gross, p.pensionCeilingXaf());
        double cnpsPvidEmployee = round(cnpsPensionableBase * p.employeePvidRate());

        double familyEmployer = round(cnpsPensionableBase * p.employerFamilyAllowanceRate());
        double pvidEmployer = round(cnpsPensionableBase * p.employerPvidRate());
        double workInjuryEmployer = round(gross * p.employerWorkInjuryRate());
        double totalEmployerCnps = familyEmployer + pvidEmployer + workInjuryEmployer;

        double taxable = Math.max(0, gross * p.irppAbatementRate() - cnpsPvidEmployee - p.irppMonthlyAllowanceXaf());
        double irpp = 0;
        if (gross > p.irppMinGrossXaf()) {
            for (Bracket b : p.irppBrackets()) {
                if (b.upToXaf() == null || taxable <= b.upToXaf()) { irpp = round(b.baseXaf() + (taxable - b.fromXaf()) * b.rate()); break; }
            }
        }
        double cac = round(irpp * p.cacRateOnIrpp());
        double cfc = round(gross * p.creditFoncierRate());
        double rav = tier(p.ravTiers(), p.ravDefaultXaf(), gross);
        double tdl = tier(p.tdlTiers(), p.tdlDefaultXaf(), gross);

        double totalDeductions = cnpsPvidEmployee + irpp + cac + cfc + rav + tdl;
        double net = Math.max(0, gross - totalDeductions);

        return new Result(gross, cnpsPvidEmployee, irpp, cac, cfc, rav, tdl, totalDeductions, familyEmployer, pvidEmployer, workInjuryEmployer, totalEmployerCnps, net);
    }
}
