package com.opeshealth.public_health.domain;

import com.opeshealth.public_health.domain.StdFields.Invalid;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Malaria register (blueprint module 42) on the WHO Guidelines for malaria (current edition, WHO/UCN/GMP) and the WHO "Malaria surveillance, monitoring and evaluation:
 * a reference manual" (2018). Case classes: suspected (clinical, or tested without a positive result), uncomplicated and severe (both PARASITOLOGICALLY CONFIRMED by rapid
 * diagnostic test or microscopy, as WHO requires parasitological confirmation before treatment), not_malaria (tested negative). Severe malaria criteria are the WHO list of
 * clinical and laboratory features of severe falciparum malaria. Species are the five human Plasmodium species plus mixed. Case origin follows the WHO surveillance
 * manual classes. Treatment is recorded as DATA FIELDS ONLY (drug, regimen name, prescriber-entered dose text, start date, outcome): no dose is computed or suggested here;
 * the regimen itself is chosen by the prescriber from the national guideline that adopts the WHO guidelines.
 */
public final class MalariaStandard {
    private MalariaStandard() {}

    public static final String STANDARD = "WHO Guidelines for malaria; WHO Malaria surveillance, monitoring and evaluation: a reference manual (2018)";
    public static final String CATALOGUE_VERSION = "WHO-Malaria-GL-2023.1";
    public static final Set<String> TEST_METHODS = Set.of("rdt", "microscopy", "none");
    public static final Set<String> TEST_RESULTS = Set.of("positive", "negative", "not_done");
    public static final Set<String> SPECIES = Set.of("p_falciparum", "p_vivax", "p_malariae", "p_ovale", "p_knowlesi", "mixed", "unspecified");
    public static final Set<String> SEVERITY = Set.of("uncomplicated", "severe");
    public static final Set<String> SEVERE_CRITERIA = Set.of("impaired_consciousness", "prostration", "multiple_convulsions", "acidosis", "hypoglycaemia", "severe_anaemia",
            "renal_impairment", "jaundice", "pulmonary_oedema", "significant_bleeding", "shock", "hyperparasitaemia");
    public static final Set<String> ORIGINS = Set.of("indigenous", "introduced", "imported", "induced", "relapsing", "recrudescent", "unknown");
    public static final Set<String> PREGNANCY = Set.of("not_pregnant", "trimester_1", "trimester_2", "trimester_3", "unknown");
    public static final Set<String> OUTCOMES = Set.of("recovered", "treatment_failure", "referred", "died", "unknown");
    public static final Set<String> TREATMENT_FIELDS = Set.of("drug", "regimenName", "doseText", "startDate", "daysPrescribed", "firstDoseObserved", "weightKg", "route", "adverseEvent");

    public static Validated validate(Map<String, Object> in) {
        Map<String, Object> m = StdFields.copy(in);
        LocalDate seen = StdFields.date(m, "visitDate", true);
        Integer age = StdFields.integer(m, "ageYears", 0, 120, true);
        String sex = StdFields.oneOf(m, "sex", Set.of("female", "male", "unknown"), false);
        String method = StdFields.oneOf(m, "testMethod", TEST_METHODS, true);
        String result = StdFields.oneOf(m, "testResult", TEST_RESULTS, true);
        if ("none".equals(method) != "not_done".equals(result)) throw new Invalid("testMethod none and testResult not_done go together");
        String species = StdFields.oneOf(m, "species", SPECIES, false);
        BigDecimal density = StdFields.dec(m, "parasiteDensityPerUl", 0, 10_000_000, false);
        String severity = StdFields.oneOf(m, "severity", SEVERITY, false);
        List<String> criteria = StdFields.enumList(m, "severeCriteria", SEVERE_CRITERIA);
        boolean positive = "positive".equals(result);
        if (!positive && (species != null || density != null)) throw new Invalid("species and parasiteDensityPerUl apply only to a positive test");
        if (positive && species == null) throw new Invalid("species is required for a confirmed case (use unspecified when a rapid test cannot name it)");
        if ("rdt".equals(method) && density != null) throw new Invalid("parasiteDensityPerUl applies to microscopy only");
        String cls;
        if (!positive) {
            if (severity != null || !criteria.isEmpty()) throw new Invalid("severity and severeCriteria require a positive test (parasitological confirmation)");
            cls = "negative".equals(result) ? "not_malaria" : "suspected";
        } else {
            if (severity == null) severity = criteria.isEmpty() ? "uncomplicated" : "severe";
            if ("severe".equals(severity) && criteria.isEmpty()) throw new Invalid("severe malaria needs at least one severeCriteria value");
            if ("uncomplicated".equals(severity) && !criteria.isEmpty()) throw new Invalid("uncomplicated malaria cannot carry severe criteria");
            cls = severity;
        }
        String origin = StdFields.oneOf(m, "origin", ORIGINS, false);
        String preg = StdFields.oneOf(m, "pregnancy", PREGNANCY, false);
        if (preg != null && !"not_pregnant".equals(preg) && !"unknown".equals(preg) && "male".equals(sex)) throw new Invalid("pregnancy is not valid for a male patient");
        String outcome = StdFields.oneOf(m, "outcome", OUTCOMES, false);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("visitDate", seen.toString());
        out.put("ageYears", age);
        out.put("sex", sex == null ? "unknown" : sex);
        out.put("testMethod", method);
        out.put("testResult", result);
        if (species != null) out.put("species", species);
        if (density != null) out.put("parasiteDensityPerUl", density);
        out.put("confirmed", positive);
        out.put("severeCriteria", criteria);
        out.put("origin", origin == null ? "unknown" : origin);
        out.put("pregnancy", preg == null ? "unknown" : preg);
        if (outcome != null) out.put("outcome", outcome);
        Map<String, Object> tr = StdFields.obj(m, "treatment");
        if (tr != null) {
            for (String k : tr.keySet()) if (!TREATMENT_FIELDS.contains(k)) throw new Invalid("unknown treatment field " + k);
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("drug", StdFields.str(tr, "drug", 120, true));
            String reg = StdFields.str(tr, "regimenName", 200, false); if (reg != null) t.put("regimenName", reg);
            String dose = StdFields.str(tr, "doseText", 300, false); if (dose != null) t.put("doseText", dose);
            LocalDate start = StdFields.date(tr, "startDate", true);
            if (start.isBefore(seen)) throw new Invalid("treatment.startDate cannot be before visitDate");
            t.put("startDate", start.toString());
            Integer days = StdFields.integer(tr, "daysPrescribed", 1, 60, false); if (days != null) t.put("daysPrescribed", days);
            Boolean obs = StdFields.bool(tr, "firstDoseObserved"); if (obs != null) t.put("firstDoseObserved", obs);
            BigDecimal w = StdFields.dec(tr, "weightKg", 0.3, 400, false); if (w != null) t.put("weightKg", w);
            String route = StdFields.oneOf(tr, "route", Set.of("oral", "intravenous", "intramuscular", "rectal"), false); if (route != null) t.put("route", route);
            Boolean ae = StdFields.bool(tr, "adverseEvent"); if (ae != null) t.put("adverseEvent", ae);
            if (!positive) throw new Invalid("treatment is recorded here for confirmed cases only");
            out.put("treatment", t);
        }
        return new Validated(species == null ? "none" : species, seen, cls, outcome == null ? "unknown" : outcome, out);
    }

    public record Line(String classification, String species, String testMethod, String testResult, int ageYears, String origin, String pregnancy, String outcome) {}

    public record Summary(String month, long seen, long tested, long confirmed, BigDecimal testPositivityRate, long uncomplicated, long severe, long deaths, Map<String, Long> bySpecies,
                          Map<String, Long> byTestMethod, Map<String, Long> byAgeBand, Map<String, Long> byOrigin, long pregnantConfirmed) {}

    /** Test positivity rate = confirmed / tested (WHO surveillance manual), 4 decimals, null when nothing was tested. */
    public static Summary summarise(YearMonth month, List<Line> lines) {
        long tested = 0, confirmed = 0, unc = 0, sev = 0, deaths = 0, preg = 0;
        Map<String, Long> species = new TreeMap<>(), method = new TreeMap<>(), band = new TreeMap<>(), origin = new TreeMap<>();
        for (Line l : lines) {
            boolean pos = "positive".equals(l.testResult());
            if (pos || "negative".equals(l.testResult())) tested++;
            if (pos) {
                confirmed++;
                species.merge(l.species(), 1L, Long::sum);
                method.merge(l.testMethod(), 1L, Long::sum);
                band.merge(l.ageYears() < 5 ? "under5" : "over5", 1L, Long::sum);
                origin.merge(l.origin(), 1L, Long::sum);
                if ("severe".equals(l.classification())) sev++; else unc++;
                if (l.pregnancy() != null && l.pregnancy().startsWith("trimester_")) preg++;
            }
            if ("died".equals(l.outcome())) deaths++;
        }
        BigDecimal tpr = tested == 0 ? null : BigDecimal.valueOf(confirmed).divide(BigDecimal.valueOf(tested), 4, RoundingMode.HALF_UP);
        return new Summary(month.toString(), lines.size(), tested, confirmed, tpr, unc, sev, deaths, species, method, band, origin, preg);
    }
}
