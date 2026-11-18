package com.opeshealth.operations_pack.domain;

import com.opeshealth.operations_pack.domain.OperationsPack.Evaluation;
import com.opeshealth.operations_pack.domain.OperationsPack.NotConfigured;
import com.opeshealth.operations_pack.domain.OperationsPack.Rule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Published rules of modules 60-69, 72, 73 and 75, written from memory of the cited standards (docs/CERTIFICATION_REGISTER.md: all 'pending', verification required). Each rule cites standard and edition.
 * Structure (what is checked) comes from the standard; every numeric limit the standard leaves to the facility is a CLINIC PARAMETER read through {@link Params} (never a built-in default).
 * Inputs are validated (type, range, unknown keys refused) before a rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class OperationsRules {
    private OperationsRules() {}

    /** The clinic's configured parameters of one rule. A missing required parameter throws {@link NotConfigured}. */
    public record Params(Map<String, String> values) {
        public BigDecimal num(String k) {
            String v = values.get(k);
            if (v == null) throw new NotConfigured(k);
            try { return new BigDecimal(v.trim()); } catch (NumberFormatException e) { throw new NotConfigured(k + " (not a number)"); }
        }
        public String text(String k) {
            String v = values.get(k);
            if (v == null || v.isBlank()) throw new NotConfigured(k);
            return v.trim();
        }
        public int integer(String k) {
            try { return num(k).intValueExact(); } catch (ArithmeticException e) { throw new NotConfigured(k + " (must be a whole number)"); }
        }
        public boolean flag(String k) { return num(k).signum() != 0; }
    }

    public record RuleDef(Rule rule, Set<String> textParams, BiFunction<Map<String, Object>, Params, Evaluation> fn) {
        public Evaluation evaluate(Map<String, Object> in, Params p) {
            if (in == null) throw new IllegalArgumentException("inputs are required");
            for (String k : in.keySet()) if (!rule.inputs().contains(k)) throw new IllegalArgumentException("unknown input: " + k);
            return fn.apply(in, p);
        }
    }

    public static final Map<String, RuleDef> ALL = new LinkedHashMap<>();

    private static void reg(String module, String code, String title, String standard, String edition, String citation, List<String> inputs, List<String> params, Set<String> textParams,
                            BiFunction<Map<String, Object>, Params, Evaluation> fn) {
        ALL.put(code, new RuleDef(new Rule(module, code, title, standard, edition, citation, List.copyOf(inputs), List.copyOf(params)), Set.copyOf(textParams), fn));
    }

    public static List<RuleDef> forModule(String module) { return ALL.values().stream().filter(r -> r.rule().module().equals(module)).toList(); }

    // ---- input helpers -------------------------------------------------------------------------------------------------------------
    static BigDecimal dec(Map<String, Object> in, String k, double min, double max) {
        Object v = in.get(k);
        if (!(v instanceof Number n)) throw new IllegalArgumentException(k + " must be a number");
        BigDecimal b = new BigDecimal(n.toString());
        if (b.doubleValue() < min || b.doubleValue() > max) throw new IllegalArgumentException(k + " must be between " + min + " and " + max);
        return b;
    }

    static BigDecimal decOpt(Map<String, Object> in, String k, double min, double max) { return in.get(k) == null ? null : dec(in, k, min, max); }

    static int integer(Map<String, Object> in, String k, int min, int max) {
        Object v = in.get(k);
        if (!(v instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) throw new IllegalArgumentException(k + " must be a whole number");
        if (n.intValue() < min || n.intValue() > max) throw new IllegalArgumentException(k + " must be between " + min + " and " + max);
        return n.intValue();
    }

    static boolean bool(Map<String, Object> in, String k) {
        if (!(in.get(k) instanceof Boolean b)) throw new IllegalArgumentException(k + " must be true or false");
        return b;
    }

    static boolean boolOpt(Map<String, Object> in, String k) { return in.get(k) != null && bool(in, k); }

    static String choice(Map<String, Object> in, String k, Set<String> allowed) {
        if (!(in.get(k) instanceof String s) || !allowed.contains(s)) throw new IllegalArgumentException(k + " must be one of " + new java.util.TreeSet<>(allowed));
        return s;
    }

    static String text(Map<String, Object> in, String k, int max) {
        if (!(in.get(k) instanceof String s) || s.isBlank() || s.length() > max) throw new IllegalArgumentException(k + " must be text of 1 to " + max + " characters");
        return s;
    }

    static LocalDate date(Map<String, Object> in, String k) {
        if (!(in.get(k) instanceof String s)) throw new IllegalArgumentException(k + " must be a date (yyyy-MM-dd)");
        try { return LocalDate.parse(s); } catch (RuntimeException e) { throw new IllegalArgumentException(k + " must be a date (yyyy-MM-dd)"); }
    }

    static LocalDate dateOpt(Map<String, Object> in, String k) { return in.get(k) == null ? null : date(in, k); }

    private static Evaluation ev(BigDecimal score, String band, List<String> flags, Map<String, Object> details) { return new Evaluation(score, band, List.copyOf(flags), details); }

    private static Map<String, Object> det(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static {
        // ---- 60 CSSD: steam sterilisation cycle ---------------------------------------------------------------------------------------
        // ISO 17665-1:2006 (moist heat, requirements for development, validation and routine control) and EN 285:2015+A1:2021 (large steam sterilizers). Which exposure (temperature/time) a load needs, and
        // the permitted temperature band above it, are validated per sterilizer by the facility, so they are clinic parameters. EN 285 and ISO 17665 require chemical and biological indicators (ISO 11140-1, ISO 11138-1).
        reg("cssd", "cssd_steam_cycle", "Steam sterilisation cycle record", "ISO 17665-1 / EN 285 (moist heat sterilisation)", "ISO 17665-1:2006; EN 285:2015+A1:2021",
                "ISO 17665-1:2006 cl. 8-10 (routine control, release); EN 285:2015+A1:2021 cl. 8 (performance); indicators ISO 11138-1, ISO 11140-1",
                List.of("holdTempC", "holdMinutes", "peakTempC", "bowieDick", "chemicalIndicator", "biologicalIndicator"),
                List.of("minHoldTempC", "minHoldMinutes", "maxTempBandC", "requireBiologicalBeforeRelease"), Set.of(), (in, p) -> {
                    BigDecimal temp = dec(in, "holdTempC", 0, 200), mins = dec(in, "holdMinutes", 0, 600), peak = dec(in, "peakTempC", 0, 200);
                    String bd = choice(in, "bowieDick", Set.of("pass", "fail", "not_done")), ci = choice(in, "chemicalIndicator", Set.of("pass", "fail"));
                    String bi = choice(in, "biologicalIndicator", Set.of("pass", "fail", "not_done"));
                    BigDecimal minT = p.num("minHoldTempC"), minM = p.num("minHoldMinutes"), band = p.num("maxTempBandC");
                    boolean needBi = p.flag("requireBiologicalBeforeRelease");
                    List<String> f = new ArrayList<>();
                    if (temp.compareTo(minT) < 0) f.add("hold_temperature_below_minimum");
                    if (mins.compareTo(minM) < 0) f.add("hold_time_below_minimum");
                    if (peak.compareTo(minT.add(band)) > 0) f.add("temperature_above_permitted_band");
                    if (peak.compareTo(temp) < 0) f.add("peak_below_hold_temperature_check_sensor");
                    if (ci.equals("fail")) f.add("chemical_indicator_failed");
                    if (bd.equals("fail")) f.add("bowie_dick_failed");
                    if (bi.equals("fail")) f.add("biological_indicator_failed_recall_load");
                    String result = !f.isEmpty() ? "reject" : needBi && bi.equals("not_done") ? "hold_pending_biological_result" : "release";
                    return ev(mins, result, f, det("holdTempC", temp, "holdMinutes", mins, "minHoldTempC", minT, "minHoldMinutes", minM));
                });

        // ---- 64 Medical waste: WHO classification ------------------------------------------------------------------------------------
        // WHO, Safe management of wastes from health-care activities, 2nd ed. (2014), ch. 3 classification and ch. 4 segregation/containers. Container colours vary by country: clinic parameters.
        List<String> wasteCats = List.of("infectious", "pathological", "sharps", "pharmaceutical", "genotoxic", "chemical", "radioactive", "heavy_metal", "pressurized", "general");
        List<String> wasteParams = new ArrayList<>();
        for (String c : wasteCats) wasteParams.add("colour_" + c);
        reg("medical_waste", "who_waste_segregation", "Health-care waste segregation record", "WHO health-care waste classification", "WHO Safe management of wastes from health-care activities, 2nd ed., 2014",
                "WHO (Chartier et al.) 2014, ch. 3 (categories: infectious, pathological, sharps, pharmaceutical, genotoxic, chemical, radioactive, heavy metals, pressurized containers, general) and ch. 4 (segregation at source)",
                List.of("wasteCategory", "containerType", "containerColour", "weightKg", "sealedAndLabelled", "mixedWithOtherCategory"), wasteParams, Set.copyOf(wasteParams), (in, p) -> {
                    String cat = choice(in, "wasteCategory", Set.copyOf(wasteCats));
                    String ct = choice(in, "containerType", Set.of("plastic_bag", "rigid_leakproof_container", "puncture_resistant_container", "lead_shielded_container", "pressure_return_container", "general_bin"));
                    String colour = text(in, "containerColour", 30).trim().toLowerCase(java.util.Locale.ROOT);
                    BigDecimal kg = dec(in, "weightKg", 0, 5000);
                    boolean sealed = bool(in, "sealedAndLabelled"), mixed = bool(in, "mixedWithOtherCategory");
                    String want = p.text("colour_" + cat).toLowerCase(java.util.Locale.ROOT);
                    Set<String> okTypes = switch (cat) {
                        case "sharps" -> Set.of("puncture_resistant_container");
                        case "radioactive" -> Set.of("lead_shielded_container");
                        case "pressurized" -> Set.of("pressure_return_container");
                        case "general" -> Set.of("general_bin", "plastic_bag");
                        case "chemical", "pharmaceutical", "genotoxic", "heavy_metal" -> Set.of("rigid_leakproof_container", "puncture_resistant_container");
                        default -> Set.of("plastic_bag", "rigid_leakproof_container");
                    };
                    List<String> f = new ArrayList<>();
                    if (!okTypes.contains(ct)) f.add("container_type_not_suitable_for_category");
                    if (!colour.equals(want)) f.add("container_colour_differs_from_clinic_scheme");
                    if (!sealed) f.add("not_sealed_or_labelled");
                    if (mixed) f.add("segregation_at_source_failed");
                    if (cat.equals("radioactive") || cat.equals("genotoxic")) f.add("special_handling_category");
                    boolean ok = f.stream().allMatch(x -> x.equals("special_handling_category"));
                    return ev(kg, ok ? "compliant" : "non_compliant", f, det("wasteCategory", cat, "expectedColour", want));
                });

        // ---- 75 IPC: NHSN surveillance definitions -----------------------------------------------------------------------------------
        // CDC/NHSN Patient Safety Component Manual, Ch. 4 (CLABSI, LCBI criteria 1 and 2) and Ch. 7 (CAUTI); January 2024 edition. Day counts follow the NHSN calendar-day convention (day of insertion = day 1).
        // The numeric thresholds are clinic parameters (defaults of the manual are NOT built in).
        reg("infection_control", "nhsn_clabsi", "CLABSI case definition (surveillance)", "CDC/NHSN Patient Safety Component Manual", "NHSN PSC Manual, Ch. 4, January 2024",
                "NHSN BSI event: LCBI 1 (recognised pathogen, 1+ blood culture) and LCBI 2 (common commensal, 2+ cultures on separate occasions plus fever, chills or hypotension); central line >2 consecutive days; HAI = date of event on or after hospital day 3",
                List.of("admissionDate", "eventDate", "centralLineInsertDate", "centralLineRemoveDate", "organismKind", "positiveBloodCultureOccasions", "feverCelsius", "chills", "hypotension", "secondaryToOtherSite"),
                List.of("minHospitalDay", "minLineDaysExclusive", "commensalMinOccasions", "feverThresholdCelsius"), Set.of(), (in, p) -> {
                    LocalDate adm = date(in, "admissionDate"), evd = date(in, "eventDate"), ins = date(in, "centralLineInsertDate"), rem = dateOpt(in, "centralLineRemoveDate");
                    String org = choice(in, "organismKind", Set.of("recognised_pathogen", "common_commensal"));
                    int occ = integer(in, "positiveBloodCultureOccasions", 0, 10);
                    BigDecimal fever = decOpt(in, "feverCelsius", 25, 45);
                    boolean chills = boolOpt(in, "chills"), hypo = boolOpt(in, "hypotension"), secondary = bool(in, "secondaryToOtherSite");
                    if (evd.isBefore(adm)) throw new IllegalArgumentException("eventDate is before admissionDate");
                    if (ins.isAfter(evd)) throw new IllegalArgumentException("centralLineInsertDate is after eventDate");
                    if (rem != null && rem.isBefore(ins)) throw new IllegalArgumentException("centralLineRemoveDate is before centralLineInsertDate");
                    int minDay = p.integer("minHospitalDay"), minLine = p.integer("minLineDaysExclusive"), comm = p.integer("commensalMinOccasions");
                    BigDecimal ft = p.num("feverThresholdCelsius");
                    long hospitalDay = ChronoUnit.DAYS.between(adm, evd) + 1;
                    LocalDate lineEnd = rem == null || rem.isAfter(evd) ? evd : rem;
                    long lineDays = ChronoUnit.DAYS.between(ins, lineEnd) + 1;
                    boolean inPlaceOnEventOrDayBefore = rem == null || !rem.isBefore(evd.minusDays(1));
                    boolean symptom = (fever != null && fever.compareTo(ft) > 0) || chills || hypo;
                    String criterion = org.equals("recognised_pathogen") ? (occ >= 1 ? "LCBI_1" : null) : (occ >= comm && symptom ? "LCBI_2" : null);
                    List<String> f = new ArrayList<>();
                    if (hospitalDay < minDay) f.add("present_on_admission_not_hai");
                    if (lineDays <= minLine || !inPlaceOnEventOrDayBefore) f.add("central_line_eligibility_not_met");
                    if (secondary) f.add("secondary_bsi_attributed_to_other_site");
                    if (criterion == null) f.add("lcbi_criteria_not_met");
                    boolean meets = f.isEmpty();
                    return ev(BigDecimal.valueOf(lineDays), meets ? "meets_clabsi_definition" : "does_not_meet_definition", f,
                            det("hospitalDay", hospitalDay, "centralLineDays", lineDays, "criterion", criterion == null ? "none" : criterion));
                });

        reg("infection_control", "nhsn_cauti", "CAUTI case definition (surveillance)", "CDC/NHSN Patient Safety Component Manual", "NHSN PSC Manual, Ch. 7, January 2024",
                "NHSN UTI/CAUTI: indwelling catheter >2 consecutive days and in place on the date of event or the day before; fever, suprapubic tenderness or CVA pain, or (catheter removed) urgency/frequency/dysuria; urine culture at or above the threshold with at most two species",
                List.of("admissionDate", "eventDate", "catheterInsertDate", "catheterRemoveDate", "urineCultureCfuPerMl", "organismSpeciesCount", "feverCelsius", "suprapubicTenderness", "cvaPain", "urgency", "frequency", "dysuria"),
                List.of("minHospitalDay", "minCatheterDaysExclusive", "minCfuPerMl", "maxOrganismSpecies", "feverThresholdCelsius"), Set.of(), (in, p) -> {
                    LocalDate adm = date(in, "admissionDate"), evd = date(in, "eventDate"), ins = date(in, "catheterInsertDate"), rem = dateOpt(in, "catheterRemoveDate");
                    BigDecimal cfu = dec(in, "urineCultureCfuPerMl", 0, 1e12);
                    int species = integer(in, "organismSpeciesCount", 0, 10);
                    BigDecimal fever = decOpt(in, "feverCelsius", 25, 45);
                    boolean supra = boolOpt(in, "suprapubicTenderness"), cva = boolOpt(in, "cvaPain"), urg = boolOpt(in, "urgency"), freq = boolOpt(in, "frequency"), dys = boolOpt(in, "dysuria");
                    if (evd.isBefore(adm)) throw new IllegalArgumentException("eventDate is before admissionDate");
                    if (ins.isAfter(evd)) throw new IllegalArgumentException("catheterInsertDate is after eventDate");
                    if (rem != null && rem.isBefore(ins)) throw new IllegalArgumentException("catheterRemoveDate is before catheterInsertDate");
                    int minDay = p.integer("minHospitalDay"), minCath = p.integer("minCatheterDaysExclusive"), maxSp = p.integer("maxOrganismSpecies");
                    BigDecimal minCfu = p.num("minCfuPerMl"), ft = p.num("feverThresholdCelsius");
                    long hospitalDay = ChronoUnit.DAYS.between(adm, evd) + 1;
                    LocalDate end = rem == null || rem.isAfter(evd) ? evd : rem;
                    long cathDays = ChronoUnit.DAYS.between(ins, end) + 1;
                    boolean inPlaceOnEventOrDayBefore = rem == null || !rem.isBefore(evd.minusDays(1));
                    boolean removedByEvent = rem != null && !rem.isAfter(evd);
                    boolean sign = (fever != null && fever.compareTo(ft) > 0) || supra || cva || (removedByEvent && (urg || freq || dys));
                    List<String> f = new ArrayList<>();
                    if (hospitalDay < minDay) f.add("present_on_admission_not_hai");
                    if (cathDays <= minCath || !inPlaceOnEventOrDayBefore) f.add("catheter_eligibility_not_met");
                    if (!sign) f.add("no_qualifying_sign_or_symptom");
                    if (cfu.compareTo(minCfu) < 0 || species < 1 || species > maxSp) f.add("urine_culture_criterion_not_met");
                    return ev(BigDecimal.valueOf(cathDays), f.isEmpty() ? "meets_cauti_definition" : "does_not_meet_definition", f, det("hospitalDay", hospitalDay, "catheterDays", cathDays));
                });

        // ---- 65 Mortuary chain of custody -------------------------------------------------------------------------------------------
        // Principles of ICRC/WHO/PAHO/IFRC, Management of Dead Bodies after Disasters: A Field Manual for First Responders (2nd ed. 2016): unique identification tag, documented hand-over between named parties,
        // sealed/intact at transfer, release only against written authority. How many identifiers and the cold-storage limit are facility policy: clinic parameters.
        reg("mortuary", "mortuary_custody_transfer", "Mortuary chain-of-custody transfer", "ICRC/WHO/PAHO/IFRC dead-body management (custody and identification)", "Management of Dead Bodies after Disasters, 2nd ed., 2016",
                "ICRC et al. 2016, identification and documentation sections: unique tag, named hand-over, verification by a second person, release only with authority",
                List.of("caseRef", "purpose", "fromParty", "toParty", "identifiersChecked", "tagMatchesRecord", "sealIntact", "secondVerifier", "storageTempC", "releaseAuthorityRef"),
                List.of("minIdentifiersChecked", "requireSecondVerifier", "maxStorageTempC"), Set.of(), (in, p) -> {
                    text(in, "caseRef", 120);
                    String purpose = choice(in, "purpose", Set.of("receipt", "internal_move", "autopsy", "release_to_family", "release_to_authority"));
                    String from = text(in, "fromParty", 200), to = text(in, "toParty", 200);
                    int ids = integer(in, "identifiersChecked", 0, 20);
                    boolean tag = bool(in, "tagMatchesRecord"), seal = bool(in, "sealIntact");
                    String second = in.get("secondVerifier") == null ? null : text(in, "secondVerifier", 200);
                    BigDecimal temp = decOpt(in, "storageTempC", -80, 60);
                    String auth = in.get("releaseAuthorityRef") == null ? null : text(in, "releaseAuthorityRef", 200);
                    int minIds = p.integer("minIdentifiersChecked");
                    boolean needSecond = p.flag("requireSecondVerifier");
                    List<String> f = new ArrayList<>();
                    if (from.equalsIgnoreCase(to)) f.add("from_and_to_party_identical");
                    if (ids < minIds) f.add("identifiers_checked_below_clinic_minimum");
                    if (!tag) f.add("tag_does_not_match_record");
                    if (!seal) f.add("seal_not_intact");
                    if (needSecond && (second == null || second.equalsIgnoreCase(from) || second.equalsIgnoreCase(to))) f.add("independent_second_verifier_missing");
                    if (purpose.startsWith("release") && auth == null) f.add("release_authority_missing");
                    if (temp != null && p.values().containsKey("maxStorageTempC") && temp.compareTo(p.num("maxStorageTempC")) > 0) f.add("storage_temperature_above_limit");
                    return ev(BigDecimal.valueOf(ids), f.isEmpty() ? "custody_verified" : "discrepancy", f, det("purpose", purpose));
                });

        // ---- 63 Linen: thermal disinfection --------------------------------------------------------------------------------------------
        // Time-at-temperature thermal disinfection of laundry (UK Department of Health, HTM 01-04, Decontamination of linen for health and social care, 2016, Part A/B). The exposure pair is a clinic parameter.
        reg("linen_laundry", "linen_thermal_disinfection", "Linen wash thermal disinfection record", "HTM 01-04 linen decontamination", "HTM 01-04, 2016 (Department of Health, England)",
                "HTM 01-04 (2016) Part B: laundry process, thermal disinfection by time at temperature; infected/soiled linen processed separately",
                List.of("loadKind", "washTempC", "holdMinutes"), List.of("minWashTempC", "minHoldMinutes"), Set.of(), (in, p) -> {
                    String kind = choice(in, "loadKind", Set.of("infected", "soiled", "clean_return"));
                    BigDecimal t = dec(in, "washTempC", 0, 120), m = dec(in, "holdMinutes", 0, 600);
                    List<String> f = new ArrayList<>();
                    if (t.compareTo(p.num("minWashTempC")) < 0) f.add("wash_temperature_below_minimum");
                    if (m.compareTo(p.num("minHoldMinutes")) < 0) f.add("hold_time_below_minimum");
                    return ev(m, f.isEmpty() ? "disinfected" : "not_disinfected_rewash", f, det("loadKind", kind, "washTempC", t));
                });

        // ---- 61 Housekeeping: terminal clean verification ----------------------------------------------------------------------------
        // CDC, Guidelines for Environmental Infection Control in Health-Care Facilities (2003, last update July 2019): high-touch surfaces cleaned; ATP bioluminescence monitoring as an optional objective check.
        reg("housekeeping", "terminal_clean_verification", "Terminal clean verification", "CDC environmental infection control guideline", "CDC Guidelines for Environmental Infection Control in Health-Care Facilities, 2003 (update 2019)",
                "CDC 2003/2019, Environmental Services: cleaning and disinfection of high-touch surfaces; monitoring of cleaning performance",
                List.of("areaKind", "highTouchSurfacesTotal", "highTouchSurfacesCleaned", "atpReadingRlu"), List.of("minCleanedPercent", "maxAtpRlu"), Set.of(), (in, p) -> {
                    String area = choice(in, "areaKind", Set.of("operating_theatre", "isolation_room", "ward", "other"));
                    int total = integer(in, "highTouchSurfacesTotal", 1, 1000), done = integer(in, "highTouchSurfacesCleaned", 0, 1000);
                    if (done > total) throw new IllegalArgumentException("highTouchSurfacesCleaned exceeds highTouchSurfacesTotal");
                    BigDecimal atp = decOpt(in, "atpReadingRlu", 0, 1e7);
                    BigDecimal pct = BigDecimal.valueOf(done * 100.0).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
                    List<String> f = new ArrayList<>();
                    if (pct.compareTo(p.num("minCleanedPercent")) < 0) f.add("cleaned_percentage_below_minimum");
                    if (atp != null && atp.compareTo(p.num("maxAtpRlu")) > 0) f.add("atp_reading_above_limit");
                    return ev(pct, f.isEmpty() ? "pass" : "re_clean_required", f, det("areaKind", area));
                });

        // ---- 62 Dietary: hot/cold holding ---------------------------------------------------------------------------------------------
        // Codex Alimentarius, General Principles of Food Hygiene, CXC 1-1969, Rev. 2020 (HACCP annex: critical limits and monitoring). Hot-hold minimum, cold-hold maximum and tolerated time are clinic parameters.
        reg("dietary_food_services", "food_holding_temperature", "Food hot/cold holding temperature check", "Codex Alimentarius general principles of food hygiene (HACCP)", "Codex CXC 1-1969, Rev. 2020",
                "Codex CXC 1-1969 (Rev. 2020), Annex HACCP: monitoring of critical limits; corrective action on deviation",
                List.of("holdKind", "probeTempC", "minutesOutsideRange"), List.of("minHotHoldTempC", "maxColdHoldTempC", "maxMinutesOutsideRange"), Set.of(), (in, p) -> {
                    String kind = choice(in, "holdKind", Set.of("hot", "cold"));
                    BigDecimal t = dec(in, "probeTempC", -40, 200), out = dec(in, "minutesOutsideRange", 0, 1440);
                    boolean bad = kind.equals("hot") ? t.compareTo(p.num("minHotHoldTempC")) < 0 : t.compareTo(p.num("maxColdHoldTempC")) > 0;
                    List<String> f = new ArrayList<>();
                    if (bad) f.add(kind + "_hold_limit_breached");
                    if (bad && out.compareTo(p.num("maxMinutesOutsideRange")) > 0) f.add("time_outside_range_exceeds_tolerance_discard");
                    return ev(t, !bad ? "within_critical_limit" : f.size() > 1 ? "discard" : "corrective_action", f, det("holdKind", kind));
                });

        // ---- 66 Patient transport ---------------------------------------------------------------------------------------------------
        // Warren J et al., Guidelines for the inter- and intrahospital transport of critically ill patients, Crit Care Med 2004;32(1):256-262 (ACCM): escort by trained personnel, continuous monitoring for the critically ill.
        // Escort numbers per dependency level are clinic policy.
        reg("patient_transport", "transport_escort_requirement", "Patient transport escort and monitoring check", "ACCM guidelines for intra-hospital transport of critically ill patients", "Crit Care Med 2004;32(1):256-262",
                "Warren et al. 2004: pre-transport coordination, qualified escort, monitoring during transport",
                List.of("dependency", "oxygenInUse", "monitoringApplied", "escortsAssigned"),
                List.of("minEscorts_independent", "minEscorts_assisted", "minEscorts_bedbound", "minEscorts_critical"), Set.of(), (in, p) -> {
                    String dep = choice(in, "dependency", Set.of("independent", "assisted", "bedbound", "critical"));
                    boolean o2 = bool(in, "oxygenInUse"), mon = bool(in, "monitoringApplied");
                    int esc = integer(in, "escortsAssigned", 0, 20);
                    int need = p.integer("minEscorts_" + dep);
                    List<String> f = new ArrayList<>();
                    if (esc < need) f.add("escorts_below_clinic_requirement");
                    if (dep.equals("critical") && !mon) f.add("monitoring_required_for_critical_patient");
                    if (o2 && esc < 1) f.add("oxygen_in_use_without_escort");
                    return ev(BigDecimal.valueOf(esc), f.isEmpty() ? "transport_cleared" : "hold_transport", f, det("dependency", dep, "required", need));
                });

        // ---- 67 Ambulance fleet ----------------------------------------------------------------------------------------------------
        // EN 1789:2020, Medical vehicles and their equipment - Road ambulances (equipment and roadworthiness for ambulance types; routine checks are the operator's). Limits are clinic parameters.
        reg("ambulance_fleet", "ambulance_readiness_check", "Ambulance vehicle readiness check", "EN 1789 road ambulances", "EN 1789:2020",
                "EN 1789:2020 (vehicle and equipment requirements); readiness thresholds are operator policy",
                List.of("oxygenCylinderBar", "daysSinceService", "kmSinceService", "defibrillatorChecked", "fuelPercent"),
                List.of("minOxygenBar", "maxDaysSinceService", "maxKmSinceService", "minFuelPercent"), Set.of(), (in, p) -> {
                    BigDecimal o2 = dec(in, "oxygenCylinderBar", 0, 400), km = dec(in, "kmSinceService", 0, 1e6), fuel = dec(in, "fuelPercent", 0, 100);
                    int days = integer(in, "daysSinceService", 0, 5000);
                    boolean defib = bool(in, "defibrillatorChecked");
                    List<String> f = new ArrayList<>();
                    if (o2.compareTo(p.num("minOxygenBar")) < 0) f.add("oxygen_below_minimum");
                    if (days > p.integer("maxDaysSinceService")) f.add("service_interval_days_exceeded");
                    if (km.compareTo(p.num("maxKmSinceService")) > 0) f.add("service_interval_km_exceeded");
                    if (fuel.compareTo(p.num("minFuelPercent")) < 0) f.add("fuel_below_minimum");
                    if (!defib) f.add("defibrillator_check_missing");
                    return ev(o2, f.isEmpty() ? "ready" : "not_ready", f, det("daysSinceService", days));
                });

        // ---- 68 Visitor / security ---------------------------------------------------------------------------------------------------
        // ISO/IEC 27001:2022 Annex A 7.2 (physical entry) for identity-checked access; WHO Standard precautions in health care (2007) for PPE where isolation applies. Limits and hours are clinic policy.
        reg("visitor_security", "visitor_access_check", "Visitor access check", "ISO/IEC 27001 physical entry controls; WHO standard precautions", "ISO/IEC 27001:2022 Annex A 7.2; WHO Standard precautions in health care, 2007",
                "ISO/IEC 27001:2022 A.7.2 (entry control), WHO 2007 (personal protective equipment for isolation)",
                List.of("arrivalTime", "visitorsAtBedside", "idVerified", "isolationPrecautions", "ppeIssued"),
                List.of("maxVisitorsAtBedside", "visitingStart", "visitingEnd", "requirePpeInIsolation"), Set.of("visitingStart", "visitingEnd"), (in, p) -> {
                    LocalTime at;
                    try { at = LocalTime.parse(text(in, "arrivalTime", 5)); } catch (RuntimeException e) { throw new IllegalArgumentException("arrivalTime must be HH:mm"); }
                    int n = integer(in, "visitorsAtBedside", 1, 50);
                    boolean id = bool(in, "idVerified"), iso = bool(in, "isolationPrecautions"), ppe = bool(in, "ppeIssued");
                    LocalTime start, end;
                    try { start = LocalTime.parse(p.text("visitingStart")); end = LocalTime.parse(p.text("visitingEnd")); } catch (java.time.format.DateTimeParseException e) { throw new NotConfigured("visitingStart/visitingEnd (HH:mm)"); }
                    List<String> f = new ArrayList<>();
                    if (at.isBefore(start) || at.isAfter(end)) f.add("outside_visiting_hours");
                    if (n > p.integer("maxVisitorsAtBedside")) f.add("visitor_limit_exceeded");
                    if (!id) f.add("identity_not_verified");
                    if (iso && p.flag("requirePpeInIsolation") && !ppe) f.add("ppe_required_for_isolation");
                    return ev(BigDecimal.valueOf(n), f.isEmpty() ? "admit" : "refuse_or_escalate", f, det("arrivalTime", at.toString()));
                });

        // ---- 69 Facility readiness ---------------------------------------------------------------------------------------------------
        // WHO, Legionella and the prevention of legionellosis (2007) for water temperatures; NFPA 110 (2022) Standard for Emergency and Standby Power Systems for generator exercise run time. Limits: clinic parameters.
        reg("facility_preparedness", "facility_environment_reading", "Facility environment reading", "WHO Legionella prevention; NFPA 110 standby power", "WHO Legionella and the prevention of legionellosis, 2007; NFPA 110, 2022",
                "WHO 2007 ch. 5-6 (temperature control of water systems); NFPA 110 (2022) ch. 8 (routine maintenance and operational testing)",
                List.of("readingKind", "measuredValue"),
                List.of("hotWaterMinC", "coldWaterMaxC", "generatorMinRunMinutes", "wardTempMinC", "wardTempMaxC"), Set.of(), (in, p) -> {
                    String kind = choice(in, "readingKind", Set.of("hot_water_c", "cold_water_c", "generator_run_minutes", "ward_temperature_c"));
                    BigDecimal v = dec(in, "measuredValue", -50, 100000);
                    List<String> f = new ArrayList<>();
                    switch (kind) {
                        case "hot_water_c" -> { if (v.compareTo(p.num("hotWaterMinC")) < 0) f.add("hot_water_below_minimum"); }
                        case "cold_water_c" -> { if (v.compareTo(p.num("coldWaterMaxC")) > 0) f.add("cold_water_above_maximum"); }
                        case "generator_run_minutes" -> { if (v.compareTo(p.num("generatorMinRunMinutes")) < 0) f.add("generator_run_below_minimum"); }
                        default -> {
                            if (v.compareTo(p.num("wardTempMinC")) < 0) f.add("ward_temperature_below_minimum");
                            if (v.compareTo(p.num("wardTempMaxC")) > 0) f.add("ward_temperature_above_maximum");
                        }
                    }
                    return ev(v, f.isEmpty() ? "within_limit" : "out_of_limit", f, det("readingKind", kind));
                });

        // ---- 72 Staff learning ---------------------------------------------------------------------------------------------------------
        // ISO 9001:2015 cl. 7.2 (competence) and 7.5 (documented information): training evidence is current within the validity period the clinic sets for the course.
        reg("staff_learning", "training_currency", "Mandatory training currency", "ISO 9001 competence", "ISO 9001:2015 cl. 7.2",
                "ISO 9001:2015 cl. 7.2 (competence: evidence of training) and 7.5 (documented information)",
                List.of("courseCode", "completedOn", "checkedOn"), List.of("validityMonths"), Set.of(), (in, p) -> {
                    text(in, "courseCode", 80);
                    LocalDate done = date(in, "completedOn"), on = date(in, "checkedOn");
                    if (done.isAfter(on)) throw new IllegalArgumentException("completedOn is after checkedOn");
                    LocalDate due = done.plusMonths(p.integer("validityMonths"));
                    long left = ChronoUnit.DAYS.between(on, due);
                    List<String> f = new ArrayList<>();
                    if (left < 0) f.add("training_expired");
                    return ev(BigDecimal.valueOf(left), left < 0 ? "expired" : "current", f, det("dueOn", due.toString()));
                });

        // ---- 73 Medical education ------------------------------------------------------------------------------------------------------
        // ACGME Common Program Requirements (Residency), Section VI.F (clinical experience and education): weekly hours averaged over four weeks and days free of duty. The limits are clinic parameters.
        reg("medical_education", "duty_hours_compliance", "Trainee duty-hours compliance (4-week average)", "ACGME Common Program Requirements (Residency) duty hours", "ACGME CPR (Residency), Section VI.F, 2023",
                "ACGME CPR (Residency) VI.F.1 (clinical and educational work hours averaged over a four-week period) and VI.F.2 (one day in seven free of duty, averaged)",
                List.of("hoursWeek1", "hoursWeek2", "hoursWeek3", "hoursWeek4", "daysFreeOfDuty"), List.of("maxAverageWeeklyHours", "minDaysFreeInFourWeeks"), Set.of(), (in, p) -> {
                    BigDecimal sum = BigDecimal.ZERO;
                    for (int i = 1; i <= 4; i++) sum = sum.add(dec(in, "hoursWeek" + i, 0, 168));
                    BigDecimal avg = sum.divide(BigDecimal.valueOf(4), 1, RoundingMode.HALF_UP);
                    int free = integer(in, "daysFreeOfDuty", 0, 28);
                    List<String> f = new ArrayList<>();
                    if (avg.compareTo(p.num("maxAverageWeeklyHours")) > 0) f.add("average_weekly_hours_exceeded");
                    if (free < p.integer("minDaysFreeInFourWeeks")) f.add("days_free_of_duty_below_minimum");
                    return ev(avg, f.isEmpty() ? "compliant" : "non_compliant", f, det("averageWeeklyHours", avg));
                });
    }
}
