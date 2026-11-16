package com.opeshealth.public_health.domain;

import com.opeshealth.public_health.domain.StdFields.Invalid;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Disease surveillance (blueprint module 45) on the WHO / WHO-AFRO Integrated Disease Surveillance and Response (IDSR) Technical Guidelines, 3rd edition (2019).
 * Case classes are the IDSR suspected / probable / confirmed classes; the definitions below are a condensed transcription of the IDSR 3rd-edition standard case
 * definitions (priority diseases) and are shipped as a VERSIONED catalogue ({@link #CATALOGUE_VERSION}); the verbatim-text check against the printed edition is a
 * certification step recorded in docs/CERTIFICATION_REGISTER.md (status pending). Weeks are ISO 8601 weeks (Monday start) as used for IDSR weekly reporting;
 * the weekly aggregate splits cases and deaths into the IDSR weekly-report age bands under 5 years / 5 years and over.
 * Threshold approaches (IDSR 3rd ed., "alert and epidemic thresholds"): (a) a fixed number of cases in a period (a single suspected case for the immediate-notification
 * diseases); (b) historical: alert = third quartile (Excel QUARTILE.INC / linear interpolation) and epidemic = mean + 2 sample standard deviations of the same
 * epidemiological week in previous years; (c) incidence per 100,000 per week for meningitis (alert 3, epidemic 10 for populations 30,000-100,000; for populations
 * under 30,000: alert 2 cases in a week, epidemic 5 cases in a week) per the WHO meningitis epidemic guidance referenced by IDSR. Every number is configurable per tenant.
 */
public final class IdsrStandard {
    private IdsrStandard() {}

    public static final String STANDARD = "WHO IDSR Technical Guidelines, 3rd edition (2019)";
    public static final String CATALOGUE_VERSION = "WHO-IDSR-3rd-2019.1";
    public static final Set<String> CLASSES = Set.of("suspected", "probable", "confirmed");
    public static final Set<String> OUTCOMES = Set.of("alive", "dead", "unknown");
    public static final Set<String> SEXES = Set.of("female", "male", "unknown");
    public static final Set<String> AGE_BANDS = Set.of("under5", "over5");
    public static final int AGE_BAND_CUTOFF_YEARS = 5;

    public record Disease(String code, String name, boolean immediateNotification, List<String> classes, String suspected, String probable, String confirmed, Threshold defaultThreshold) {}

    /** method FIXED_COUNT | HISTORICAL | INCIDENCE_PER_100K. */
    public record Threshold(String method, Double alertCount, Double epidemicCount, int windowWeeks, int historyYears, Double alertPer100k, Double epidemicPer100k, Long population) {
        public Threshold {
            if (!Set.of("FIXED_COUNT", "HISTORICAL", "INCIDENCE_PER_100K").contains(method)) throw new Invalid("threshold method must be FIXED_COUNT, HISTORICAL or INCIDENCE_PER_100K");
            if (windowWeeks < 1 || windowWeeks > 52) throw new Invalid("windowWeeks must be 1-52");
            if (historyYears < 1 || historyYears > 20) throw new Invalid("historyYears must be 1-20");
            if (alertCount != null && alertCount < 0 || epidemicCount != null && epidemicCount < 0) throw new Invalid("counts cannot be negative");
            if (population != null && population < 1) throw new Invalid("population must be positive");
        }
    }

    static Threshold single() { return new Threshold("FIXED_COUNT", 1.0, null, 1, 5, null, null, null); }
    static Threshold historical() { return new Threshold("HISTORICAL", null, null, 1, 5, null, null, null); }

    private static Disease d(String code, String name, boolean imm, List<String> classes, String s, String p, String c, Threshold t) { return new Disease(code, name, imm, classes, s, p, c, t); }

    public static final List<Disease> CATALOGUE = List.of(
            d("cholera", "Cholera", true, List.of("suspected", "confirmed"),
                    "In an area with no known outbreak: any person aged 2 years or more with acute watery diarrhoea and severe dehydration or dying from acute watery diarrhoea. In an area with a cholera outbreak: any person with acute watery diarrhoea (with or without vomiting).",
                    null, "A suspected case in whom Vibrio cholerae O1 or O139 has been isolated in the stool.", single()),
            d("measles", "Measles", true, List.of("suspected", "confirmed"),
                    "Any person with fever and maculopapular (non-vesicular) rash and cough, coryza or conjunctivitis, or any person in whom a clinician suspects measles.",
                    null, "A suspected case with laboratory confirmation (measles IgM positive) or epidemiologically linked to a laboratory-confirmed case.", historical()),
            d("acute_flaccid_paralysis", "Acute flaccid paralysis (polio)", true, List.of("suspected", "confirmed"),
                    "Any child under 15 years of age with acute flaccid paralysis, or any person of any age with paralytic illness in whom a clinician suspects poliomyelitis.",
                    null, "A suspected case with wild poliovirus or vaccine-derived poliovirus isolated from stool.", single()),
            d("meningitis", "Meningitis (meningococcal)", true, List.of("suspected", "probable", "confirmed"),
                    "Any person with sudden onset of fever (above 38.5 C rectal or 38.0 C axillary) and one of: neck stiffness, altered consciousness, or other meningeal sign.",
                    "A suspected case with turbid cerebrospinal fluid, or CSF with white-cell count above 100 per mm3, or 10-100 per mm3 with protein above 100 mg/dl or glucose below 40 mg/dl, or Gram-negative diplococci on CSF microscopy.",
                    "A suspected or probable case with Neisseria meningitidis, Streptococcus pneumoniae or Haemophilus influenzae type b identified in CSF or blood by culture, antigen detection or PCR.",
                    new Threshold("INCIDENCE_PER_100K", 2.0, 5.0, 1, 5, 3.0, 10.0, null)),
            d("yellow_fever", "Yellow fever", true, List.of("suspected", "probable", "confirmed"),
                    "Any person with acute onset of fever followed by jaundice within 14 days of onset of the first symptoms.",
                    "A suspected case that is IgM positive, or epidemiologically linked to a confirmed case or outbreak.",
                    "A suspected case confirmed by detection of yellow fever virus (PCR or isolation) or a four-fold rise in antibody titre, with no recent vaccination.", single()),
            d("viral_haemorrhagic_fever", "Viral haemorrhagic fever (Ebola, Marburg, Lassa, CCHF)", true, List.of("suspected", "probable", "confirmed"),
                    "Illness with sudden onset of high fever and no response to treatment of the usual causes of fever in the area, with at least one of: bloody diarrhoea, bleeding from gums, bleeding into skin, bleeding into eyes or urine; or any sudden unexplained death.",
                    "A suspected case epidemiologically linked to a confirmed case, or a deceased suspected case with no laboratory specimen taken.",
                    "A suspected case with a positive laboratory result (PCR or virus isolation) for the virus.", single()),
            d("plague", "Plague", true, List.of("suspected", "confirmed"),
                    "Any person with sudden onset of fever, chills, headache, severe malaise and either a painful swollen lymph node (bubonic) or cough with bloody sputum, chest pain and difficulty breathing (pneumonic).",
                    null, "A suspected case with Yersinia pestis isolated, or positive F1 antigen / PCR.", single()),
            d("anthrax", "Anthrax", true, List.of("suspected", "confirmed"),
                    "Any person with a skin lesion evolving over 1-6 days from a papular through a vesicular stage to a depressed black eschar with surrounding oedema, or acute illness with fever and respiratory or gastro-intestinal features after exposure to infected animals or products.",
                    null, "A suspected case with Bacillus anthracis isolated or demonstrated by PCR or antigen.", single()),
            d("neonatal_tetanus", "Neonatal tetanus", true, List.of("suspected", "confirmed"),
                    "Any neonate with a normal ability to suck and cry during the first 2 days of life who, between day 3 and day 28, cannot suck normally and becomes stiff or has convulsions, or both.",
                    null, "A suspected case confirmed clinically by a health worker (no laboratory test is required).", single()),
            d("dengue", "Dengue", false, List.of("suspected", "probable", "confirmed"),
                    "Fever with at least two of: nausea or vomiting, rash, aches and pains, positive tourniquet test, leukopenia, or any warning sign (WHO 2009 dengue case definition).",
                    "A suspected case with a positive IgM serological test or epidemiologically linked to a confirmed case.",
                    "A suspected case confirmed by NS1 antigen, PCR, virus isolation or IgM seroconversion.", historical()),
            d("malaria", "Malaria", false, List.of("suspected", "confirmed"),
                    "Any person with fever or history of fever in the last 48 hours, with or without other symptoms, in a malaria-risk area.",
                    null, "A suspected case with a positive malaria rapid diagnostic test or parasites seen on a blood film.", historical()));

    public static Optional<Disease> disease(String code) { return CATALOGUE.stream().filter(x -> x.code().equals(code)).findFirst(); }

    public static Set<String> codes() { return CATALOGUE.stream().map(Disease::code).collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)); }

    // ---- case report validation --------------------------------------------------------------------------------------------
    public static Validated validateCase(Map<String, Object> in) {
        Map<String, Object> m = StdFields.copy(in);
        String code = StdFields.oneOf(m, "diseaseCode", codes(), true);
        Disease dis = disease(code).orElseThrow();
        String cls = StdFields.oneOf(m, "classification", CLASSES, true);
        if (!dis.classes().contains(cls)) throw new Invalid("classification " + cls + " is not defined for this disease in " + CATALOGUE_VERSION + "; allowed " + dis.classes());
        LocalDate onset = StdFields.date(m, "onsetDate", true);
        LocalDate reported = StdFields.date(m, "reportDate", false);
        if (reported != null && reported.isBefore(onset)) throw new Invalid("reportDate cannot be before onsetDate");
        Integer age = StdFields.integer(m, "ageYears", 0, 120, true);
        String sex = StdFields.oneOf(m, "sex", SEXES, false);
        String outcome = StdFields.oneOf(m, "outcome", OUTCOMES, false);
        Boolean lab = StdFields.bool(m, "labConfirmed");
        if ("confirmed".equals(cls) && Boolean.FALSE.equals(lab) && dis.confirmed() != null && !"neonatal_tetanus".equals(code)) throw new Invalid("labConfirmed cannot be false for a confirmed case of this disease");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("diseaseCode", code);
        out.put("classification", cls);
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("onsetDate", onset.toString());
        if (reported != null) out.put("reportDate", reported.toString());
        out.put("ageYears", age);
        out.put("sex", sex == null ? "unknown" : sex);
        out.put("outcome", outcome == null ? "unknown" : outcome);
        if (lab != null) out.put("labConfirmed", lab);
        String district = StdFields.str(m, "district", 120, false);
        if (district != null) out.put("district", district);
        return new Validated(code, onset, cls, outcome == null ? "unknown" : outcome, out);
    }

    public static String ageBand(int ageYears) { return ageYears < AGE_BAND_CUTOFF_YEARS ? "under5" : "over5"; }

    public static int isoYear(LocalDate d) { return d.get(IsoFields.WEEK_BASED_YEAR); }

    public static int isoWeek(LocalDate d) { return d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR); }

    // ---- weekly aggregate ----------------------------------------------------------------------------------------------------
    public record CaseLine(String diseaseCode, String classification, int ageYears, String outcome) {}

    public record WeeklyRow(String diseaseCode, String ageBand, long suspected, long probable, long confirmed, long cases, long deaths) {}

    /** Counts by disease and IDSR age band; cases = suspected + probable + confirmed (every reported case counts once); deaths = cases with outcome dead. Rows for every catalogue disease x band (zero-filled), as the IDSR weekly form requires. */
    public static List<WeeklyRow> weekly(List<CaseLine> lines) {
        Map<String, long[]> acc = new TreeMap<>();
        for (Disease d : CATALOGUE) for (String b : List.of("under5", "over5")) acc.put(d.code() + "|" + b, new long[4]);
        for (CaseLine l : lines) {
            long[] a = acc.get(l.diseaseCode() + "|" + ageBand(l.ageYears()));
            if (a == null) continue;
            switch (l.classification()) { case "suspected" -> a[0]++; case "probable" -> a[1]++; case "confirmed" -> a[2]++; default -> { } }
            if ("dead".equals(l.outcome())) a[3]++;
        }
        List<WeeklyRow> rows = new ArrayList<>();
        for (Disease d : CATALOGUE) for (String b : List.of("under5", "over5")) {
            long[] a = acc.get(d.code() + "|" + b);
            rows.add(new WeeklyRow(d.code(), b, a[0], a[1], a[2], a[0] + a[1] + a[2], a[3]));
        }
        return rows;
    }

    // ---- thresholds ------------------------------------------------------------------------------------------------------------
    public record Evaluation(String diseaseCode, int isoYear, int isoWeek, long cases, String status, String method, Double alertThreshold, Double epidemicThreshold, String note) {}

    /** Third quartile with linear interpolation between order statistics (Hyndman-Fan type 7; Excel QUARTILE.INC). */
    public static double thirdQuartile(List<? extends Number> values) {
        double[] v = values.stream().mapToDouble(Number::doubleValue).sorted().toArray();
        if (v.length == 0) throw new Invalid("no history");
        double pos = (v.length - 1) * 0.75;
        int lo = (int) Math.floor(pos);
        int hi = Math.min(lo + 1, v.length - 1);
        return v[lo] + (pos - lo) * (v[hi] - v[lo]);
    }

    public static double mean(List<? extends Number> values) { return values.stream().mapToDouble(Number::doubleValue).average().orElseThrow(); }

    /** Sample standard deviation (n - 1). */
    public static double sampleSd(List<? extends Number> values) {
        if (values.size() < 2) throw new Invalid("at least two history points are required");
        double mu = mean(values);
        double ss = values.stream().mapToDouble(x -> (x.doubleValue() - mu) * (x.doubleValue() - mu)).sum();
        return Math.sqrt(ss / (values.size() - 1));
    }

    public static final int MIN_HISTORY_POINTS = 3;

    /**
     * @param windowCases cases in the evaluated window (windowWeeks ending at the week)
     * @param history the same week's count in each of the previous years (HISTORICAL only)
     * @param weekCases cases in the single evaluated week (INCIDENCE_PER_100K only)
     */
    public static Evaluation evaluate(String code, int isoYear, int isoWeek, Threshold t, long windowCases, long weekCases, List<Long> history) {
        switch (t.method()) {
            case "FIXED_COUNT" -> {
                String st = t.epidemicCount() != null && windowCases >= t.epidemicCount() ? "EPIDEMIC" : t.alertCount() != null && windowCases >= t.alertCount() ? "ALERT" : "NORMAL";
                return new Evaluation(code, isoYear, isoWeek, windowCases, st, t.method(), t.alertCount(), t.epidemicCount(), t.epidemicCount() == null ? "no epidemic threshold configured: an epidemic is declared by the health authority" : null);
            }
            case "HISTORICAL" -> {
                if (history == null || history.size() < MIN_HISTORY_POINTS || history.stream().allMatch(x -> x == 0)) return new Evaluation(code, isoYear, isoWeek, windowCases, "INSUFFICIENT_DATA", t.method(), null, null, "need at least " + MIN_HISTORY_POINTS + " prior years with recorded cases for this week (no history is not the same as zero cases)");
                double alert = thirdQuartile(history);
                double epi = mean(history) + 2 * sampleSd(history);
                String st = windowCases > epi ? "EPIDEMIC" : windowCases > alert ? "ALERT" : "NORMAL";
                return new Evaluation(code, isoYear, isoWeek, windowCases, st, t.method(), alert, epi, null);
            }
            default -> {
                if (t.population() == null) return new Evaluation(code, isoYear, isoWeek, weekCases, "INSUFFICIENT_DATA", t.method(), null, null, "catchment population is not configured");
                if (t.population() < 30_000) {
                    Double a = t.alertCount(), e = t.epidemicCount();
                    String st = e != null && weekCases >= e ? "EPIDEMIC" : a != null && weekCases >= a ? "ALERT" : "NORMAL";
                    return new Evaluation(code, isoYear, isoWeek, weekCases, st, t.method(), a, e, "population under 30,000: case-count rule");
                }
                double per100k = weekCases * 100_000.0 / t.population();
                Double a = t.alertPer100k(), e = t.epidemicPer100k();
                String st = e != null && per100k >= e ? "EPIDEMIC" : a != null && per100k >= a ? "ALERT" : "NORMAL";
                return new Evaluation(code, isoYear, isoWeek, weekCases, st, t.method(), a, e, "incidence " + Math.round(per100k * 100) / 100.0 + " per 100,000 per week");
            }
        }
    }

    /** Thresholds from a stored override map (keys as in {@link Threshold}); unknown keys are rejected. */
    public static Threshold thresholdFrom(Map<String, Object> m, Threshold base) {
        Set<String> known = Set.of("method", "alertCount", "epidemicCount", "windowWeeks", "historyYears", "alertPer100k", "epidemicPer100k", "population");
        for (String k : m.keySet()) if (!known.contains(k)) throw new Invalid("unknown threshold field " + k);
        String method = m.containsKey("method") ? StdFields.str(m, "method", 30, true) : base.method();
        Double ac = m.containsKey("alertCount") ? num(m, "alertCount") : base.alertCount();
        Double ec = m.containsKey("epidemicCount") ? num(m, "epidemicCount") : base.epidemicCount();
        int ww = m.containsKey("windowWeeks") ? StdFields.integer(m, "windowWeeks", 1, 52, true) : base.windowWeeks();
        int hy = m.containsKey("historyYears") ? StdFields.integer(m, "historyYears", 1, 20, true) : base.historyYears();
        Double ap = m.containsKey("alertPer100k") ? num(m, "alertPer100k") : base.alertPer100k();
        Double ep = m.containsKey("epidemicPer100k") ? num(m, "epidemicPer100k") : base.epidemicPer100k();
        Long pop = m.containsKey("population") ? Long.valueOf(StdFields.integer(m, "population", 1, 2_000_000_000, true)) : base.population();
        return new Threshold(method, ac, ec, ww, hy, ap, ep, pop);
    }

    private static Double num(Map<String, Object> m, String k) {
        var d = StdFields.dec(m, k, 0, 1_000_000_000, false);
        return d == null ? null : d.doubleValue();
    }

    public static List<String> weekLabelRange(int year, int week) { return Arrays.asList(year + "-W" + String.format("%02d", week)); }
}
