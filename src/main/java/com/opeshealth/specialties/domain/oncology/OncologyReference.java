package com.opeshealth.specialties.domain.oncology;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Module 28 oncology reference logic. NO staging table, grade definition or code list lives here: grouping rows and CTCAE terms are imported by the clinic with their edition.
 *
 * <ul>
 * <li>TNM stage grouping: UICC TNM Classification of Malignant Tumours (8th edition, 2017) and AJCC Cancer Staging Manual (8th edition, 2017; edition recorded per record, 9th edition 2024 also
 *     accepted as an edition label). The stage group is the imported table's row for the T, N and M categories; '*' in a row matches any category, the most specific matching row wins, ties go to the lowest sequence.</li>
 * <li>CTCAE: NCI/NIH/DHHS Common Terminology Criteria for Adverse Events, version 5.0 (27 Nov 2017). Grades 1-5 (5 = death); a term defines only some of them: the grade must be one the imported term lists.</li>
 * <li>ICD-O format: WHO International Classification of Diseases for Oncology, 3rd edition (ICD-O-3, 2000; first revision 2013, 3.2 update 2020). Topography C00-C80 with an optional decimal digit;
 *     morphology four digits, a solidus and a one-digit behaviour code (0, 1, 2, 3, 6, 9) with an optional one-digit grade/differentiation code. FORMAT ONLY: whether the code exists is not checked.</li>
 * </ul>
 * Registered as pending in docs/CERTIFICATION_REGISTER.md (ONC-001..ONC-006).
 */
public final class OncologyReference {
    private OncologyReference() {}

    private static final Pattern CATEGORY = Pattern.compile("^[A-Za-z0-9+]{1,12}$");
    private static final Pattern TOPOGRAPHY = Pattern.compile("^C(\\d{2})(\\.\\d)?$");
    private static final Pattern MORPHOLOGY = Pattern.compile("^\\d{4}/[012369][1-9]?$");

    public record Rule(int seq, String t, String n, String m, String stageGroup) {}

    public static boolean category(String v) { return v != null && CATEGORY.matcher(v).matches(); }

    /** Problem with an imported rule list, or null. */
    public static String validateRules(List<Rule> rules) {
        if (rules == null || rules.isEmpty()) return "at least 1 rule is required";
        if (rules.size() > 5000) return "too many rules (max 5000)";
        for (Rule r : rules) {
            if (!(r.t().equals("*") || category(r.t())) || !(r.n().equals("*") || category(r.n())) || !(r.m().equals("*") || category(r.m()))) return "rule " + r.seq() + ": t, n and m must be 1-12 letters, digits or '+', or '*'";
            if (r.stageGroup() == null || r.stageGroup().isBlank() || r.stageGroup().length() > 40) return "rule " + r.seq() + ": stageGroup is required (max 40)";
        }
        return null;
    }

    /** The stage group of the most specific matching rule, or empty when the imported table has no row for these categories. */
    public static Optional<String> group(List<Rule> rules, String t, String n, String m) {
        Rule best = null;
        int bestSpec = -1;
        for (Rule r : rules) {
            if (!(r.t().equals("*") || r.t().equals(t)) || !(r.n().equals("*") || r.n().equals(n)) || !(r.m().equals("*") || r.m().equals(m))) continue;
            int spec = (r.t().equals("*") ? 0 : 1) + (r.n().equals("*") ? 0 : 1) + (r.m().equals("*") ? 0 : 1);
            if (spec > bestSpec || (spec == bestSpec && r.seq() < best.seq())) { best = r; bestSpec = spec; }
        }
        return best == null ? Optional.empty() : Optional.of(best.stageGroup());
    }

    public record Term(String code, String name, String soc, List<Integer> grades) {}

    /** Parses "1,2,3" into grades 1-5, strictly increasing; null when malformed. */
    public static List<Integer> parseGrades(List<Integer> grades) {
        if (grades == null || grades.isEmpty() || grades.size() > 5) return null;
        int prev = 0;
        List<Integer> out = new ArrayList<>();
        for (Integer g : grades) {
            if (g == null || g < 1 || g > 5 || g <= prev) return null;
            prev = g;
            out.add(g);
        }
        return out;
    }

    public record Check(boolean valid, String reason) {}

    public static Check topography(String v) {
        if (v == null || v.isBlank()) return new Check(true, null);
        var m = TOPOGRAPHY.matcher(v.trim());
        if (!m.matches()) return new Check(false, "topography must look like C50 or C50.9");
        int site = Integer.parseInt(m.group(1));
        if (site > 80) return new Check(false, "topography site must be C00 to C80");
        return new Check(true, null);
    }

    public static Check morphology(String v) {
        if (v == null || v.isBlank()) return new Check(true, null);
        if (!MORPHOLOGY.matcher(v.trim()).matches()) return new Check(false, "morphology must look like 8140/3 (four digits, '/', behaviour 0, 1, 2, 3, 6 or 9, optional grade digit)");
        return new Check(true, null);
    }
}
