package com.opeshealth.specialty_pack.domain;

import com.opeshealth.specialty_pack.domain.SpecialtyPack.Evaluation;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.NotConfigured;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Rule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Published rules of modules 13, 15, 25, 26, 27, 30 and 31, written from memory of the cited standards (docs/CERTIFICATION_REGISTER.md: all 'pending', VERIFICATION REQUIRED against the printed text).
 * Each rule cites standard and edition. Structure and thresholds that the publication itself defines are built in; every limit that the publication leaves to the clinic or laboratory
 * (reference ranges, alert limits, the ratio cut-off, the air-bone gap criterion, the QT correction formula) is a CLINIC PARAMETER read through {@link Params}, never a built-in default.
 * Inputs are validated (type, range, unknown keys refused) before a rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class SpecialtyRules {
    private SpecialtyRules() {}

    /** The clinic's configured parameters of one rule (and, for the CAP synoptic rule, the imported checklist definition). A missing required parameter throws {@link NotConfigured}. */
    public record Params(Map<String, String> values, Map<String, Object> definition) {
        public Params(Map<String, String> values) { this(values, null); }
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
    }

    public record RuleDef(Rule rule, Set<String> textParams, boolean checklist, BiFunction<Map<String, Object>, Params, Evaluation> fn) {
        public Evaluation evaluate(Map<String, Object> in, Params p) {
            if (in == null) throw new IllegalArgumentException("inputs are required");
            for (String k : in.keySet()) if (!rule.inputs().contains(k)) throw new IllegalArgumentException("unknown input: " + k);
            return fn.apply(in, p);
        }
    }

    public static final Map<String, RuleDef> ALL = new LinkedHashMap<>();

    private static void reg(String module, String code, String title, String standard, String edition, String citation, List<String> inputs, List<String> params, Set<String> textParams,
                            BiFunction<Map<String, Object>, Params, Evaluation> fn) {
        ALL.put(code, new RuleDef(new Rule(module, code, title, standard, edition, citation, List.copyOf(inputs), List.copyOf(params)), Set.copyOf(textParams), false, fn));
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
        if (!(v instanceof Number n)) throw new IllegalArgumentException(k + " must be a whole number");
        BigDecimal b;                                                                              // the value as sent: never narrowed before the checks (4294967296 would wrap to 0 as an int)
        try { b = new BigDecimal(n.toString()); } catch (NumberFormatException ex) { throw new IllegalArgumentException(k + " must be a whole number"); }   // NaN, Infinity
        if (b.signum() != 0 && b.stripTrailingZeros().scale() > 0) throw new IllegalArgumentException(k + " must be a whole number");
        if (b.compareTo(BigDecimal.valueOf(min)) < 0 || b.compareTo(BigDecimal.valueOf(max)) > 0) throw new IllegalArgumentException(k + " must be between " + min + " and " + max);
        return b.intValueExact();
    }

    static boolean bool(Map<String, Object> in, String k) {
        if (!(in.get(k) instanceof Boolean b)) throw new IllegalArgumentException(k + " must be true or false");
        return b;
    }

    static String choice(Map<String, Object> in, String k, Set<String> allowed) {
        if (!(in.get(k) instanceof String s) || !allowed.contains(s)) throw new IllegalArgumentException(k + " must be one of " + new java.util.TreeSet<>(allowed));
        return s;
    }

    static String choiceOpt(Map<String, Object> in, String k, Set<String> allowed) { return in.get(k) == null ? null : choice(in, k, allowed); }

    static String text(Map<String, Object> in, String k, int max) {
        if (!(in.get(k) instanceof String s) || s.isBlank() || s.length() > max) throw new IllegalArgumentException(k + " must be text of 1 to " + max + " characters");
        return s;
    }

    /** A list of exactly n numbers within [min, max]. */
    static List<BigDecimal> numbers(Map<String, Object> in, String k, int n, double min, double max) {
        if (!(in.get(k) instanceof List<?> l) || l.size() != n) throw new IllegalArgumentException(k + " must be a list of " + n + " numbers");
        List<BigDecimal> out = new ArrayList<>();
        for (Object o : l) {
            if (!(o instanceof Number x)) throw new IllegalArgumentException(k + " must contain only numbers");
            BigDecimal b = new BigDecimal(x.toString());
            if (b.doubleValue() < min || b.doubleValue() > max) throw new IllegalArgumentException(k + " values must be between " + min + " and " + max);
            out.add(b);
        }
        return out;
    }

    static BigDecimal r(double v, int scale) { return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP); }

    private static Evaluation ev(BigDecimal score, String band, List<String> flags, Map<String, Object> details) { return new Evaluation(score, band, List.copyOf(flags), details); }

    private static Evaluation ev(int score, String band, List<String> flags, Map<String, Object> details) { return ev(BigDecimal.valueOf(score), band, flags, details); }

    private static Map<String, Object> det(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static final Set<String> EARS = Set.of("right", "left");

    static {
        // ---- 13 Anatomic pathology: CAP cancer protocol synoptic report ------------------------------------------------------------------
        // College of American Pathologists, Cancer Protocol Templates / electronic Cancer Checklists (eCC): definitions are IMPORTED by the clinic ({@link CapChecklist}); the protocol version is recorded on every report.
        ALL.put("cap_synoptic", new RuleDef(new Rule("anatomic_pathology", "cap_synoptic", "CAP cancer protocol synoptic report", "CAP Cancer Protocol Templates / electronic Cancer Checklists (imported by the clinic)",
                "edition = the imported protocol version, recorded per report", "College of American Pathologists, Cancer Reporting Tools (cap.org/protocols-and-guidelines); definition shape per CapChecklist",
                List.of("checklistCode", "answers"), List.of()), Set.of(), true, (in, p) -> {
            if (p.definition() == null) throw new NotConfigured("checklist definition");
            if (!(in.get("answers") instanceof Map<?, ?> a)) throw new IllegalArgumentException("answers must be an object");
            @SuppressWarnings("unchecked") Map<String, Object> answers = (Map<String, Object>) a;
            return CapChecklist.evaluate(p.definition(), answers);
        }));

        // ---- 15 Procedure / functional diagnostics ---------------------------------------------------------------------------------------
        // 12-lead ECG intervals. Rautaharju PM, Surawicz B, Gettes LS. AHA/ACCF/HRS recommendations for the standardization and interpretation of the ECG, part IV. J Am Coll Cardiol 2009;53(11):982-991.
        // QT correction: Bazett HC, Heart 1920;7:353-370 (QT / sqrt(RR)); Fridericia LS, Acta Med Scand 1920;53:469-486 (QT / cbrt(RR)). Reference ranges are the CLINIC's: nothing is built in.
        reg("procedure_diagnostics", "ecg_intervals", "ECG interval validation against clinic reference ranges", "AHA/ACCF/HRS ECG standardization and interpretation, Part IV (intervals); Bazett 1920; Fridericia 1920",
                "AHA/ACCF/HRS 2009; Bazett 1920; Fridericia 1920", "Rautaharju PM et al. J Am Coll Cardiol 2009;53(11):982-991; Bazett HC. Heart 1920;7:353-370; Fridericia LS. Acta Med Scand 1920;53:469-486",
                List.of("heartRateBpm", "prMs", "qrsMs", "qtMs", "sex"), List.of("heartRateMinBpm", "heartRateMaxBpm", "prMinMs", "prMaxMs", "qrsMaxMs", "qtcMaxMsMale", "qtcMaxMsFemale", "qtcFormula"), Set.of("qtcFormula"), (in, p) -> {
                    BigDecimal hr = dec(in, "heartRateBpm", 20, 300), pr = dec(in, "prMs", 40, 600), qrs = dec(in, "qrsMs", 40, 400), qt = dec(in, "qtMs", 200, 900);
                    String sex = choice(in, "sex", Set.of("male", "female"));
                    String formula = p.text("qtcFormula");
                    if (!Set.of("bazett", "fridericia").contains(formula)) throw new NotConfigured("qtcFormula (bazett or fridericia)");
                    BigDecimal hrMin = p.num("heartRateMinBpm"), hrMax = p.num("heartRateMaxBpm"), prMin = p.num("prMinMs"), prMax = p.num("prMaxMs"), qrsMax = p.num("qrsMaxMs");
                    BigDecimal qtcMax = p.num(sex.equals("male") ? "qtcMaxMsMale" : "qtcMaxMsFemale");
                    double rr = 60.0 / hr.doubleValue();
                    BigDecimal qtc = r(formula.equals("bazett") ? qt.doubleValue() / Math.sqrt(rr) : qt.doubleValue() / Math.cbrt(rr), 1);
                    List<String> f = new ArrayList<>();
                    if (hr.compareTo(hrMin) < 0) f.add("heart_rate_below_clinic_range");
                    if (hr.compareTo(hrMax) > 0) f.add("heart_rate_above_clinic_range");
                    if (pr.compareTo(prMin) < 0) f.add("pr_below_clinic_range");
                    if (pr.compareTo(prMax) > 0) f.add("pr_above_clinic_range");
                    if (qrs.compareTo(qrsMax) > 0) f.add("qrs_above_clinic_range");
                    if (qtc.compareTo(qtcMax) > 0) f.add("qtc_above_clinic_range");
                    return ev(qtc, f.isEmpty() ? "within_clinic_ranges" : "outside_clinic_ranges", f, det("qtcMs", qtc, "qtcFormula", formula, "rrSeconds", r(rr, 3), "qtcLimitMs", qtcMax));
                });

        // Spirometry. Graham BL et al. Standardization of Spirometry 2019 Update: an Official ATS/ERS Technical Statement. Am J Respir Crit Care Med 2019;200(8):e70-e88: at least three acceptable manoeuvres; the two largest
        // FVC values, and the two largest FEV1 values, agree within 0.150 L (0.100 L when FVC is 1.0 L or less). Interpretation: Stanojevic S et al. ERS/ATS technical standard on interpretive strategies for routine lung function
        // tests. Eur Respir J 2022;60:2101499 (obstruction when FEV1/FVC is below the lower limit of normal; severity by FEV1 z-score). The LLN comes from the lab's reference equation (an input); where the lab uses a fixed ratio instead,
        // the cut-off is a CLINIC PARAMETER.
        reg("procedure_diagnostics", "spirometry_ats_ers_2019", "Spirometry quality and pattern (ATS/ERS 2019)", "ATS/ERS Standardization of Spirometry 2019 update; ERS/ATS interpretive strategies 2022",
                "ATS/ERS 2019; ERS/ATS 2022", "Graham BL et al. Am J Respir Crit Care Med 2019;200(8):e70-e88; Stanojevic S et al. Eur Respir J 2022;60:2101499",
                List.of("acceptableManoeuvres", "fvcLargestL", "fvcSecondLargestL", "fev1LargestL", "fev1SecondLargestL", "fev1FvcLln", "fvcLln", "fev1ZScore"), List.of("fixedRatioCutoff"), Set.of(), (in, p) -> {
                    int n = integer(in, "acceptableManoeuvres", 0, 20);
                    BigDecimal fvc = dec(in, "fvcLargestL", 0.1, 12), fvc2 = dec(in, "fvcSecondLargestL", 0.1, 12), fev1 = dec(in, "fev1LargestL", 0.1, 12), fev12 = dec(in, "fev1SecondLargestL", 0.1, 12);
                    if (fvc2.compareTo(fvc) > 0 || fev12.compareTo(fev1) > 0) throw new IllegalArgumentException("the second largest value cannot exceed the largest");
                    if (fev1.compareTo(fvc) > 0 && fev1.subtract(fvc).doubleValue() > 0.15) throw new IllegalArgumentException("FEV1 cannot exceed FVC (check the units)");
                    BigDecimal lln = decOpt(in, "fev1FvcLln", 0.3, 1.0), fvcLln = decOpt(in, "fvcLln", 0.1, 12), z = decOpt(in, "fev1ZScore", -10, 10);
                    List<String> f = new ArrayList<>();
                    double tol = fvc.doubleValue() <= 1.0 ? 0.100 : 0.150;
                    if (n < 3) f.add("fewer_than_three_acceptable_manoeuvres");
                    if (fvc.subtract(fvc2).doubleValue() > tol + 1e-9) f.add("fvc_repeatability_not_met");
                    if (fev1.subtract(fev12).doubleValue() > tol + 1e-9) f.add("fev1_repeatability_not_met");
                    BigDecimal ratio = fev1.divide(fvc, 3, RoundingMode.HALF_UP);
                    if (!f.isEmpty()) return ev(ratio, "quality_not_acceptable", f, det("repeatabilityToleranceL", tol, "fev1FvcRatio", ratio));
                    BigDecimal cutoff = lln != null ? lln : p.num("fixedRatioCutoff");
                    String band; Map<String, Object> d = det("repeatabilityToleranceL", tol, "fev1FvcRatio", ratio, "ratioLimit", cutoff, "limitSource", lln != null ? "lower_limit_of_normal" : "clinic_fixed_ratio");
                    if (fev1.compareTo(fvc.multiply(cutoff)) < 0) {                                  // exact FEV1/FVC < limit; the 3-decimal ratio is only the reported value
                        band = "obstructive_pattern";
                        if (z != null) d.put("fev1Severity", z.doubleValue() > -2.5 ? "mild" : z.doubleValue() >= -4.0 ? "moderate" : "severe");
                    } else if (fvcLln != null && fvc.compareTo(fvcLln) < 0) {
                        band = "possible_restriction_confirm_with_lung_volumes";
                    } else band = "normal_pattern";
                    return ev(ratio, band, band.equals("normal_pattern") ? List.of() : List.of(band), d);
                });

        // ---- 25 Dental --------------------------------------------------------------------------------------------------------------------
        // FDI two-digit notation: ISO 3950:2016 Dentistry - Designation system for teeth and areas of the oral cavity. First digit = quadrant (1 upper right, 2 upper left, 3 lower left, 4 lower right for permanent teeth;
        // 5, 6, 7, 8 for the same quadrants of primary teeth); second digit = tooth position from the midline (permanent 1-8, primary 1-5).
        reg("dental", "dental_tooth_record", "Tooth record with FDI notation validation", "ISO 3950:2016 (FDI two-digit tooth designation)", "ISO 3950:2016",
                "ISO 3950:2016 Dentistry - Designation system for teeth and areas of the oral cavity; surface letters M, D, O (posterior), I (anterior), B, L per common charting convention",
                List.of("tooth", "condition", "surfaces"), List.of(), Set.of(), (in, p) -> {
                    String tooth = text(in, "tooth", 2);
                    Tooth t = Tooth.parse(tooth);
                    String cond = choice(in, "condition", Set.of("sound", "caries", "restored", "crown", "bridge_abutment", "implant", "root_canal_treated", "fractured", "impacted", "missing"));
                    String surfaces = in.get("surfaces") == null ? "" : text(in, "surfaces", 5);
                    java.util.Set<Character> seen = new java.util.HashSet<>();
                    for (char c : surfaces.toCharArray()) {
                        if ("MDOIBL".indexOf(c) < 0) throw new IllegalArgumentException("surfaces may only contain M, D, O, I, B, L");
                        if (!seen.add(c)) throw new IllegalArgumentException("a surface is listed twice");
                        if (c == 'O' && t.anterior()) throw new IllegalArgumentException("occlusal surface does not exist on an anterior tooth (use I for incisal)");
                        if (c == 'I' && !t.anterior()) throw new IllegalArgumentException("incisal edge does not exist on a posterior tooth (use O for occlusal)");
                    }
                    if (!surfaces.isEmpty() && (cond.equals("missing") || cond.equals("implant"))) throw new IllegalArgumentException("surfaces do not apply to a missing tooth or an implant");
                    List<String> f = new ArrayList<>();
                    if (t.primary()) f.add("primary_tooth");
                    if (cond.equals("caries")) f.add("caries_needs_treatment_plan");
                    if (cond.equals("fractured")) f.add("fractured_tooth_assess");
                    return ev(BigDecimal.valueOf(Integer.parseInt(tooth)), cond, f, det("quadrant", t.quadrant(), "position", t.position(), "dentition", t.primary() ? "primary" : "permanent", "toothType", t.type(), "surfaces", surfaces));
                });

        // Periodontal probing, six sites per tooth (mesio-buccal, buccal, disto-buccal, mesio-lingual, lingual, disto-lingual). Clinical attachment loss = probing depth + gingival recession (recession positive when the margin is apical
        // to the cemento-enamel junction). Armitage GC. Development of a classification system for periodontal diseases and conditions. Ann Periodontol 1999;4(1):1-6; Caton JG et al. A new classification scheme for periodontal and
        // peri-implant diseases and conditions. J Periodontol 2018;89(Suppl 1):S1-S8 (2017 World Workshop). The alert depth and bleeding percentage are CLINIC PARAMETERS.
        reg("dental", "periodontal_probing", "Periodontal probing record (six sites per tooth)", "Periodontal probing / clinical attachment loss; 2017 World Workshop classification", "Armitage 1999; Caton 2018 (2017 World Workshop)",
                "Armitage GC. Ann Periodontol 1999;4(1):1-6; Caton JG et al. J Periodontol 2018;89(Suppl 1):S1-S8",
                List.of("tooth", "probingDepthsMm", "recessionMm", "bleedingOnProbing"), List.of("pocketAlertMm", "bleedingAlertPercent"), Set.of(), (in, p) -> {
                    String tooth = text(in, "tooth", 2);
                    Tooth t = Tooth.parse(tooth);
                    List<BigDecimal> pd = numbers(in, "probingDepthsMm", 6, 0, 15), rec = numbers(in, "recessionMm", 6, -10, 15);
                    if (!(in.get("bleedingOnProbing") instanceof List<?> bl) || bl.size() != 6 || bl.stream().anyMatch(o -> !(o instanceof Boolean))) throw new IllegalArgumentException("bleedingOnProbing must be a list of 6 true/false values");
                    BigDecimal alert = p.num("pocketAlertMm"), bopAlert = p.num("bleedingAlertPercent");
                    BigDecimal maxPd = pd.stream().max(BigDecimal::compareTo).orElseThrow(), maxCal = BigDecimal.ZERO;
                    int sitesAlert = 0, bop = 0;
                    for (int i = 0; i < 6; i++) {
                        BigDecimal cal = pd.get(i).add(rec.get(i)).max(BigDecimal.ZERO);
                        if (cal.compareTo(maxCal) > 0) maxCal = cal;
                        if (pd.get(i).compareTo(alert) >= 0) sitesAlert++;
                        if (Boolean.TRUE.equals(bl.get(i))) bop++;
                    }
                    BigDecimal bopPct = r(bop * 100.0 / 6, 1);
                    List<String> f = new ArrayList<>();
                    if (sitesAlert > 0) f.add("probing_depth_at_or_above_clinic_alert");
                    if (bopPct.compareTo(bopAlert) >= 0) f.add("bleeding_at_or_above_clinic_alert");
                    return ev(maxCal, f.isEmpty() ? "within_clinic_limits" : "periodontal_alert", f, det("tooth", tooth, "maxProbingDepthMm", maxPd, "maxClinicalAttachmentLossMm", maxCal, "sitesAtOrAboveAlert", sitesAlert, "bleedingSites", bop, "bleedingPercent", bopPct, "dentition", t.primary() ? "primary" : "permanent"));
                });

        // ---- 26 Ophthalmology -------------------------------------------------------------------------------------------------------------
        // Visual acuity: logMAR = log10(MAR) where MAR = denominator / numerator of the Snellen fraction (Bailey IL, Lovie JE. Am J Optom Physiol Opt 1976;53:740-745; Holladay JT. J Cataract Refract Surg 2004;30:287-290; ISO 8596:2017).
        // Vision impairment categories by visual acuity in the better eye: WHO ICD-11 (2019/2021) 9D90: mild worse than 6/12, moderate worse than 6/18, severe worse than 6/60, blindness worse than 3/60.
        // Qualitative acuities: logMAR equivalents of Schulze-Bonsel K et al. Invest Ophthalmol Vis Sci 2006;47(3):1236-1240 (counting fingers 1.85, hand motion 2.30, light perception 2.70, no light perception 3.00).
        reg("ophthalmology", "visual_acuity", "Visual acuity: Snellen / decimal / logMAR conversion", "ISO 8596:2017; Holladay 2004; WHO ICD-11 vision impairment categories", "ISO 8596:2017; ICD-11 (2019/2021)",
                "Bailey IL, Lovie JE. Am J Optom Physiol Opt 1976;53:740-745; Holladay JT. J Cataract Refract Surg 2004;30:287-290; Schulze-Bonsel K et al. IOVS 2006;47(3):1236-1240; WHO ICD-11 9D90",
                List.of("eye", "correction", "snellenNumerator", "snellenDenominator", "logmar", "qualitative"), List.of(), Set.of(), (in, p) -> {
                    String eye = choice(in, "eye", Set.of("right", "left", "both")), corr = choice(in, "correction", Set.of("unaided", "spectacles", "pinhole", "best_corrected"));
                    boolean snellen = in.get("snellenNumerator") != null || in.get("snellenDenominator") != null, lm = in.get("logmar") != null, ql = in.get("qualitative") != null;
                    if ((snellen ? 1 : 0) + (lm ? 1 : 0) + (ql ? 1 : 0) != 1) throw new IllegalArgumentException("give exactly one of snellenNumerator+snellenDenominator, logmar or qualitative");
                    double logmar; BigDecimal score; List<String> f = new ArrayList<>(); Map<String, Object> d = det("eye", eye, "correction", corr);
                    if (ql) {
                        String q = choice(in, "qualitative", Set.of("counting_fingers", "hand_motion", "light_perception", "no_light_perception"));
                        logmar = switch (q) { case "counting_fingers" -> 1.85; case "hand_motion" -> 2.30; case "light_perception" -> 2.70; default -> 3.00; };
                        score = null; f.add("qualitative_acuity_logmar_equivalent_only"); d.put("logMarEquivalent", r(logmar, 2));
                    } else {
                        if (snellen) {
                            BigDecimal num = dec(in, "snellenNumerator", 0.5, 100), den = dec(in, "snellenDenominator", 0.5, 5000);
                            logmar = Math.log10(den.doubleValue() / num.doubleValue());
                            d.put("decimal", r(num.doubleValue() / den.doubleValue(), 3));
                        } else {
                            logmar = dec(in, "logmar", -0.5, 3.0).doubleValue();
                            d.put("decimal", r(Math.pow(10, -logmar), 3));
                        }
                        score = r(logmar, 2);
                        d.put("snellen6m", "6/" + Math.round(6 * Math.pow(10, logmar))); d.put("snellen20ft", "20/" + Math.round(20 * Math.pow(10, logmar)));
                    }
                    double eps = 1e-6;
                    String cat = logmar <= Math.log10(12.0 / 6) + eps ? "no_impairment" : logmar <= Math.log10(18.0 / 6) + eps ? "mild_impairment" : logmar <= Math.log10(60.0 / 6) + eps ? "moderate_impairment"
                            : logmar <= Math.log10(60.0 / 3) + eps ? "severe_impairment" : "blindness";
                    d.put("icd11Category", cat); d.put("categoryBasis", "defined for the better eye; presenting acuity unless best_corrected is stated");
                    if (cat.equals("blindness")) f.add("blindness_category");
                    return ev(score, cat, f, d);
                });

        // Intraocular pressure. Goldmann H, Schmidt T. Ophthalmologica 1957;134:221-242 (applanation tonometry). European Glaucoma Society Terminology and Guidelines for Glaucoma, 5th edition. Br J Ophthalmol 2021;105(Suppl 1):1-169:
        // no universal normal limit; the target is individual, so every alert limit here is a CLINIC PARAMETER.
        reg("ophthalmology", "intraocular_pressure", "Intraocular pressure record", "Goldmann applanation tonometry; EGS Guidelines 5th ed.", "EGS 5th ed. 2021",
                "Goldmann H, Schmidt T. Ophthalmologica 1957;134:221-242; Br J Ophthalmol 2021;105(Suppl 1):1-169",
                List.of("eye", "iopMmHg", "method", "otherEyeIopMmHg"), List.of("iopHighMmHg", "iopCriticalMmHg", "interEyeDifferenceMmHg"), Set.of(), (in, p) -> {
                    String eye = choice(in, "eye", EARS), method = choice(in, "method", Set.of("goldmann_applanation", "rebound", "non_contact", "tonopen", "other"));
                    BigDecimal iop = dec(in, "iopMmHg", 1, 80), other = decOpt(in, "otherEyeIopMmHg", 1, 80);
                    BigDecimal hi = p.num("iopHighMmHg"), crit = p.num("iopCriticalMmHg"), diff = p.num("interEyeDifferenceMmHg");
                    if (crit.compareTo(hi) < 0) throw new NotConfigured("iopCriticalMmHg (must not be below iopHighMmHg)");
                    List<String> f = new ArrayList<>();
                    String band = "within_clinic_limit";
                    if (iop.compareTo(hi) > 0) { band = "above_clinic_high_limit"; f.add("iop_above_clinic_high_limit"); }
                    if (iop.compareTo(crit) >= 0) { band = "at_or_above_clinic_critical_limit"; f.add("iop_critical_review_now"); }
                    if (other != null && iop.subtract(other).abs().compareTo(diff) > 0) f.add("inter_eye_difference_above_clinic_limit");
                    return ev(iop, band, f, det("eye", eye, "method", method, "highLimit", hi, "criticalLimit", crit));
                });

        // ---- 27 ENT audiometry ------------------------------------------------------------------------------------------------------------
        // Pure-tone audiometry per ISO 8253-1:2010 (air and bone conduction thresholds, dB HL at 500, 1000, 2000, 4000 Hz). Hearing loss grades: World Report on Hearing (WHO, 2021) based on Olusanya BO, Davis AC, Hoffman HJ.
        // Hearing loss grades and the International classification of functioning, disability and health. Bull World Health Organ 2019;97(10):725-728, using the better-ear average of 0.5, 1, 2, 4 kHz:
        // normal under 20 dB, mild 20 to under 35, moderate 35 to under 50, moderately severe 50 to under 65, severe 65 to under 80, profound 80 to under 95, complete or total loss 95 or more; unilateral when the better ear is
        // under 20 dB and the poorer ear is 35 dB or more. The air-bone gap that defines a conductive component is a CLINIC PARAMETER.
        List<String> pta = new ArrayList<>();
        for (String s : List.of("R", "L")) for (String t : List.of("ac", "bc")) for (int hz : new int[] {500, 1000, 2000, 4000}) pta.add(t + s + hz);
        reg("ent", "pure_tone_audiometry", "Pure-tone audiometry and WHO hearing loss grade", "ISO 8253-1:2010; WHO World Report on Hearing 2021 (hearing loss grades)", "ISO 8253-1:2010; WHO 2021",
                "ISO 8253-1:2010; World Report on Hearing, WHO 2021; Olusanya BO et al. Bull World Health Organ 2019;97(10):725-728",
                pta, List.of("airBoneGapDb"), Set.of(), (in, p) -> {
                    BigDecimal[] acPta = new BigDecimal[2], bcPta = new BigDecimal[2];
                    String[] side = {"R", "L"};
                    for (int s = 0; s < 2; s++) {
                        BigDecimal ac = BigDecimal.ZERO;
                        for (int hz : new int[] {500, 1000, 2000, 4000}) ac = ac.add(dec(in, "ac" + side[s] + hz, -10, 120));
                        acPta[s] = ac.divide(BigDecimal.valueOf(4), 1, RoundingMode.HALF_UP);
                        int given = 0;
                        for (int hz : new int[] {500, 1000, 2000, 4000}) if (in.get("bc" + side[s] + hz) != null) given++;
                        if (given != 0 && given != 4) throw new IllegalArgumentException("bone conduction needs all four frequencies for an ear, or none");
                        if (given == 4) {
                            BigDecimal bc = BigDecimal.ZERO;
                            for (int hz : new int[] {500, 1000, 2000, 4000}) bc = bc.add(dec(in, "bc" + side[s] + hz, -10, 80));
                            bcPta[s] = bc.divide(BigDecimal.valueOf(4), 1, RoundingMode.HALF_UP);
                        }
                    }
                    BigDecimal better = acPta[0].min(acPta[1]), worse = acPta[0].max(acPta[1]);
                    List<String> f = new ArrayList<>();
                    if (better.doubleValue() < 20 && worse.doubleValue() >= 35) f.add("unilateral_hearing_loss");
                    Map<String, Object> d = det("ptaRightDb", acPta[0], "ptaLeftDb", acPta[1], "betterEarDb", better, "rightGrade", grade(acPta[0]), "leftGrade", grade(acPta[1]));
                    for (int s = 0; s < 2; s++) {
                        String ear = s == 0 ? "right" : "left";
                        if (bcPta[s] == null) continue;
                        BigDecimal gap = acPta[s].subtract(bcPta[s]);
                        d.put(ear + "AirBoneGapDb", gap);
                        String type;
                        if (acPta[s].doubleValue() < 20) type = "normal_thresholds";
                        else if (gap.compareTo(p.num("airBoneGapDb")) >= 0) type = bcPta[s].doubleValue() < 20 ? "conductive" : "mixed";
                        else type = "sensorineural";
                        d.put(ear + "Type", type);
                    }
                    return ev(better, grade(better), f, d);
                });

        // ---- 30 Cardiology ----------------------------------------------------------------------------------------------------------------
        // CHA2DS2-VASc: Lip GYH et al. Chest 2010;137(2):263-272. Anticoagulation thresholds: 2020 ESC Guidelines for the diagnosis and management of atrial fibrillation, Hindricks G et al. Eur Heart J 2021;42(5):373-498
        // (recommended at 2 or more for men and 3 or more for women; to be considered at 1 for men and 2 for women).
        reg("cardiology", "cha2ds2_vasc", "CHA2DS2-VASc stroke risk in atrial fibrillation", "CHA2DS2-VASc (Lip 2010); ESC AF guidelines 2020", "Lip 2010; ESC 2020", "Lip GYH et al. Chest 2010;137(2):263-272; Hindricks G et al. Eur Heart J 2021;42(5):373-498",
                List.of("age", "sex", "heartFailure", "hypertension", "diabetes", "priorStrokeTiaOrThromboembolism", "vascularDisease"), List.of(), Set.of(), (in, p) -> {
                    int age = integer(in, "age", 0, 120);
                    String sex = choice(in, "sex", Set.of("male", "female"));
                    int s = (bool(in, "heartFailure") ? 1 : 0) + (bool(in, "hypertension") ? 1 : 0) + (bool(in, "diabetes") ? 1 : 0) + (bool(in, "priorStrokeTiaOrThromboembolism") ? 2 : 0) + (bool(in, "vascularDisease") ? 1 : 0)
                            + (age >= 75 ? 2 : age >= 65 ? 1 : 0) + (sex.equals("female") ? 1 : 0);
                    int offset = sex.equals("female") ? 1 : 0;                 // the sex-category point is not itself an indication
                    List<String> f = new ArrayList<>();
                    String band;
                    if (s - offset >= 2) { band = "high_risk"; f.add("guideline_oral_anticoagulation_recommended"); }
                    else if (s - offset == 1) { band = "intermediate_risk"; f.add("guideline_oral_anticoagulation_to_be_considered"); }
                    else band = "low_risk";
                    return ev(s, band, f, det("maxScore", 9));
                });

        // HEART score: Six AJ, Backus BE, Kelder JC. Chest pain in the emergency room: value of the HEART score. Neth Heart J 2008;16(6):191-196; Backus BE et al. Int J Cardiol 2013;168(3):2153-2158.
        // History, ECG, Age, Risk factors, Troponin, each 0-2. Risk factors: 0 none, 1 for one or two, 2 for three or more or a history of atherosclerotic disease. Troponin: 0 up to the normal limit, 1 to three times, 2 above three times.
        reg("cardiology", "heart_score", "HEART score for chest pain", "HEART score (Six 2008; Backus 2013)", "Six 2008; Backus 2013", "Six AJ et al. Neth Heart J 2008;16(6):191-196; Backus BE et al. Int J Cardiol 2013;168(3):2153-2158",
                List.of("history", "ecg", "age", "riskFactorCount", "atheroscleroticDisease", "troponinTimesUpperLimit"), List.of(), Set.of(), (in, p) -> {
                    int h = integer(in, "history", 0, 2), e = integer(in, "ecg", 0, 2), age = integer(in, "age", 0, 120), rfc = integer(in, "riskFactorCount", 0, 10);
                    boolean ath = bool(in, "atheroscleroticDisease");
                    double tn = dec(in, "troponinTimesUpperLimit", 0, 100000).doubleValue();
                    int a = age < 45 ? 0 : age < 65 ? 1 : 2, rf = ath || rfc >= 3 ? 2 : rfc >= 1 ? 1 : 0, t = tn <= 1 ? 0 : tn <= 3 ? 1 : 2;
                    int s = h + e + a + rf + t;
                    String band = s <= 3 ? "low" : s <= 6 ? "moderate" : "high";
                    return ev(s, band, band.equals("high") ? List.of("high_score_band") : List.of(), det("history", h, "ecg", e, "age", a, "riskFactors", rf, "troponin", t, "maxScore", 10));
                });

        // NYHA functional classification: The Criteria Committee of the New York Heart Association. Nomenclature and Criteria for Diagnosis of Diseases of the Heart and Great Vessels, 9th ed. Boston: Little, Brown; 1994.
        reg("cardiology", "nyha_class", "NYHA functional class", "NYHA functional classification, Criteria Committee", "NYHA 9th ed. 1994", "Criteria Committee, New York Heart Association. Nomenclature and Criteria for Diagnosis of Diseases of the Heart and Great Vessels, 9th ed., 1994",
                List.of("nyhaClass"), List.of(), Set.of(), (in, p) -> {
                    String c = choice(in, "nyhaClass", Set.of("I", "II", "III", "IV"));
                    String def = switch (c) {
                        case "I" -> "No limitation of physical activity. Ordinary physical activity does not cause undue fatigue, palpitation or dyspnoea.";
                        case "II" -> "Slight limitation of physical activity. Comfortable at rest. Ordinary physical activity results in fatigue, palpitation or dyspnoea.";
                        case "III" -> "Marked limitation of physical activity. Comfortable at rest. Less than ordinary activity causes fatigue, palpitation or dyspnoea.";
                        default -> "Unable to carry on any physical activity without discomfort. Symptoms of heart failure at rest. If any physical activity is undertaken, discomfort increases.";
                    };
                    return ev("I".equals(c) ? 1 : "II".equals(c) ? 2 : "III".equals(c) ? 3 : 4, "class_" + c, c.equals("IV") ? List.of("symptoms_at_rest") : List.of(), det("definition", def));
                });

        // ---- 31 Neurology -----------------------------------------------------------------------------------------------------------------
        // NIH Stroke Scale: Brott T et al. Measurements of acute cerebral infarction: a clinical examination scale. Stroke 1989;20(7):864-870; NINDS NIHSS 2003 form. Fifteen items, total 0-42.
        List<String> nih = List.of("levelOfConsciousness", "locQuestions", "locCommands", "bestGaze", "visual", "facialPalsy", "motorArmLeft", "motorArmRight", "motorLegLeft", "motorLegRight", "limbAtaxia", "sensory", "bestLanguage", "dysarthria", "extinctionInattention");
        int[] nihMax = {3, 2, 2, 2, 3, 3, 4, 4, 4, 4, 2, 2, 3, 2, 2};
        reg("neurology", "nihss", "NIH Stroke Scale", "NIH Stroke Scale (NINDS)", "Brott 1989; NINDS NIHSS 2003", "Brott T et al. Stroke 1989;20(7):864-870", nih, List.of(), Set.of(), (in, p) -> {
            int t = 0;
            for (int i = 0; i < nih.size(); i++) t += integer(in, nih.get(i), 0, nihMax[i]);
            String band = t == 0 ? "no_stroke_symptoms" : t <= 4 ? "minor_stroke" : t <= 15 ? "moderate_stroke" : t <= 20 ? "moderate_to_severe_stroke" : "severe_stroke";
            return ev(t, band, t >= 21 ? List.of("severe_score_21_or_more") : List.of(), det("maxScore", 42, "note", "untestable items (amputation, joint fusion) are not modelled: record 0 and document in the clinical note"));
        });

        // Glasgow Coma Scale: Teasdale G, Jennett B. Lancet 1974;2(7872):81-84; Teasdale G et al. The Glasgow Coma Scale at 40 years: standing the test of time. Lancet Neurol 2014;13(8):844-854 (components reported separately).
        reg("neurology", "glasgow_coma_scale", "Glasgow Coma Scale", "Glasgow Coma Scale (Teasdale and Jennett)", "Teasdale 1974; Teasdale 2014", "Teasdale G, Jennett B. Lancet 1974;2(7872):81-84; Teasdale G et al. Lancet Neurol 2014;13(8):844-854",
                List.of("eye", "verbal", "motor"), List.of(), Set.of(), (in, p) -> {
                    int e = integer(in, "eye", 1, 4), v = integer(in, "verbal", 1, 5), m = integer(in, "motor", 1, 6), t = e + v + m;
                    String band = t >= 13 ? "mild" : t >= 9 ? "moderate" : "severe";
                    return ev(t, band, t <= 8 ? List.of("gcs_8_or_less") : List.of(), det("components", "E" + e + "V" + v + "M" + m, "maxScore", 15));
                });

        // Modified Rankin Scale: van Swieten JC et al. Interobserver agreement for the assessment of handicap in stroke patients. Stroke 1988;19(5):604-607; Wilson JTL et al. Stroke 2002;33(9):2243-2246 (structured interview).
        reg("neurology", "modified_rankin_scale", "Modified Rankin Scale", "Modified Rankin Scale (van Swieten)", "van Swieten 1988; Wilson 2002", "van Swieten JC et al. Stroke 1988;19(5):604-607; Wilson JTL et al. Stroke 2002;33(9):2243-2246",
                List.of("grade"), List.of(), Set.of(), (in, p) -> {
                    int g = integer(in, "grade", 0, 6);
                    String[] defs = {"No symptoms.", "No significant disability despite symptoms; able to carry out all usual duties and activities.",
                            "Slight disability; unable to carry out all previous activities but able to look after own affairs without assistance.", "Moderate disability; requiring some help, but able to walk without assistance.",
                            "Moderately severe disability; unable to walk without assistance and unable to attend to own bodily needs without assistance.", "Severe disability; bedridden, incontinent and requiring constant nursing care and attention.", "Dead."};
                    return ev(g, g <= 2 ? "independent" : g <= 5 ? "dependent" : "dead", g == 6 ? List.of("dead") : List.of(), det("definition", defs[g]));
                });
    }

    private static String grade(BigDecimal pta) {
        double v = pta.doubleValue();
        return v < 20 ? "normal_hearing" : v < 35 ? "mild" : v < 50 ? "moderate" : v < 65 ? "moderately_severe" : v < 80 ? "severe" : v < 95 ? "profound" : "complete_or_total";
    }

    /** A tooth in FDI two-digit notation (ISO 3950:2016). */
    public record Tooth(int quadrant, int position, boolean primary) {
        public static Tooth parse(String s) {
            if (s == null || !s.matches("[1-8][1-8]")) throw new IllegalArgumentException("tooth must be FDI two-digit notation (ISO 3950), e.g. 16 or 75");
            int q = s.charAt(0) - '0', p = s.charAt(1) - '0';
            boolean primary = q >= 5;
            if (q >= 9 || p > (primary ? 5 : 8)) throw new IllegalArgumentException("tooth position " + p + " does not exist in quadrant " + q + (primary ? " (primary teeth 1-5)" : " (permanent teeth 1-8)"));
            return new Tooth(primary ? q - 4 : q, p, primary);
        }

        public boolean anterior() { return position <= 3; }

        public String type() {
            return primary ? List.of("central_incisor", "lateral_incisor", "canine", "first_molar", "second_molar").get(position - 1)
                    : List.of("central_incisor", "lateral_incisor", "canine", "first_premolar", "second_premolar", "first_molar", "second_molar", "third_molar").get(position - 1);
        }
    }
}
