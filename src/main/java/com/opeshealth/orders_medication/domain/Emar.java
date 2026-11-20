package com.opeshealth.orders_medication.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.Set;

/** eMAR value types (module 19). Pure domain: no framework or I/O. */
public final class Emar {
    private Emar() {}

    /** Reason codes for hold / refuse / omit (clinic-visible fixed vocabulary; free text goes in the note). */
    public static final Set<String> REASONS = Set.of("clinical_hold", "patient_npo", "adverse_reaction_suspected", "patient_refused", "drug_unavailable", "patient_off_unit", "other");
    public static final Set<String> NOT_GIVEN = Set.of("held", "refused", "omitted");
    /** Defaults when a clinic has not configured windows: CMS 42 CFR 482.23(c) / ISMP timing guidelines: 60 min, time-critical 30 min. */
    public static final int DEFAULT_WINDOW_MIN = 60;
    public static final int DEFAULT_TIME_CRITICAL_WINDOW_MIN = 30;

    /** ISMP List of High-Alert Medications in Acute Care Settings (2024), drug CLASS level. Importable into the clinic's data; the clinic may add or remove entries. */
    public static final String ISMP_SOURCE = "ISMP List of High-Alert Medications in Acute Care Settings (2024)";
    public static final List<String> ISMP_CLASSES = List.of("adrenergic agonists, IV", "adrenergic antagonists, IV", "anesthetic agents, general, inhaled and IV", "antiarrhythmics, IV", "antithrombotic agents",
            "cardioplegic solutions", "chemotherapeutic agents, parenteral and oral", "dextrose, hypertonic (>=20%)", "dialysis solutions", "epidural or intrathecal medications", "inotropic medications, IV",
            "insulin, subcutaneous and IV", "liposomal forms of drugs", "moderate sedation agents, IV", "moderate sedation agents, oral, for children", "narcotics/opioids", "neuromuscular blocking agents",
            "parenteral nutrition preparations", "radiocontrast agents, IV", "sodium chloride for injection, hypertonic (>0.9%)", "sterile water for injection, inhalation and irrigation (>=100 mL)",
            "sulfonylurea hypoglycemics, oral", "magnesium sulfate injection", "potassium chloride for injection concentrate", "potassium phosphates injection", "oxytocin, IV", "methotrexate, oral, non-oncologic use",
            "promethazine, IV", "vasopressin, IV or intraosseous", "colchicine injection", "epinephrine, subcutaneous", "nitroprusside sodium for injection", "heparin", "warfarin");

    public record Config(long version, int windowMinutes, int timeCriticalWindowMinutes, boolean configured, String updatedBy, Instant updatedAt) {}

    public record HighAlert(String drugKey, String label, String source, String createdBy, Instant createdAt) {}

    public record Order(String id, String facilityId, String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, String orderedBy, Instant createdAt, boolean prn, Integer prnMinIntervalMinutes) {
        public Order(String id, String facilityId, String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, String orderedBy, Instant createdAt) {
            this(id, facilityId, patientId, drugCode, drugName, drugClass, doseValue, doseUnit, route, timeCritical, orderedBy, createdAt, false, null);
        }
    }

    public record Administration(String id, String orderId, String facilityId, String patientId, Instant scheduledAt, String status, String reasonCode, String reasonNote,
                                 Instant administeredAt, String administeredBy, String secondChecker, Boolean withinWindow, String lateReason) {}

    /** Product barcode -> drug mapping (C-01). barcode is the GS1 GTIN-14 when the pack carries one, otherwise the clinic's own unit-dose code. */
    public record ProductBarcode(String id, String barcode, String drugCode, String label, String lotNumber, LocalDate expiry, String createdBy, Instant createdAt) {}

    /** What a scanned code says: the lookup key (GTIN-14 or the raw code), and the lot / expiry when the GS1 element string carries them (AI 10 / AI 17). */
    public record Scanned(String key, String lot, LocalDate expiry) {}

    private static final char GS = '\u001d';

    /**
     * Parses a scanned medication code. GS1 element strings are read in bracketed form ("(01)...(17)...(10)...") or raw form (FNC1 = GS separator,
     * optional "]d2"/"]C1"/"]Q3" symbology prefix); only AIs 01 (GTIN, fixed 14), 17 (expiry YYMMDD, fixed 6), 10 (lot, variable) and 21 (serial, variable,
     * ignored) are used. Anything else (a plain unit-dose code, an EAN-13/UPC-A) is used as the key itself; EAN-13/UPC-A/GTIN-8 are left-padded to GTIN-14
     * so a pack scanned in either form finds the same mapping.
     */
    public static Scanned parseScan(String raw) {
        if (raw == null) return new Scanned("", null, null);
        String s = raw.trim();
        if (s.startsWith("]")) s = s.length() > 3 ? s.substring(3) : "";
        if (s.startsWith("(")) s = s.replaceAll("\\((\\d{2,4})\\)", GS + "$1").replaceFirst("^" + GS, "");
        if (s.matches("^01\\d{14}.*")) {
            String gtin = s.substring(2, 16), lot = null; LocalDate exp = null;
            String rest = s.substring(16);
            while (!rest.isEmpty()) {
                if (rest.charAt(0) == GS) { rest = rest.substring(1); continue; }
                if (rest.startsWith("17") && rest.length() >= 8 && rest.substring(2, 8).matches("\\d{6}")) { exp = gs1Date(rest.substring(2, 8)); rest = rest.substring(8); continue; }
                if (rest.startsWith("10") || rest.startsWith("21")) {
                    int end = rest.indexOf(GS, 2);
                    String v = end < 0 ? rest.substring(2) : rest.substring(2, end);
                    if (rest.startsWith("10")) lot = v.isBlank() ? null : v.trim();
                    rest = end < 0 ? "" : rest.substring(end + 1);
                    continue;
                }
                break;   // an AI we do not use: stop (its length is not known here)
            }
            return new Scanned(gtin, lot, exp);
        }
        String plain = s.replace(String.valueOf(GS), "").trim();
        if (plain.matches("\\d{8}|\\d{12}|\\d{13}")) plain = "0".repeat(14 - plain.length()) + plain;
        return new Scanned(plain, null, null);
    }

    private static LocalDate gs1Date(String yymmdd) {
        int yy = Integer.parseInt(yymmdd.substring(0, 2)), mm = Integer.parseInt(yymmdd.substring(2, 4)), dd = Integer.parseInt(yymmdd.substring(4, 6));
        if (mm < 1 || mm > 12) return null;
        LocalDate first = LocalDate.of(2000 + yy, mm, 1);
        // GS1 General Specifications: day 00 means the last day of the month
        return dd == 0 ? first.withDayOfMonth(first.lengthOfMonth()) : (dd > first.lengthOfMonth() ? null : first.withDayOfMonth(dd));
    }

    /** Result of the administration-time allergy check (C-04). level: none | warning (override reason required) | stop (hard stop). */
    public record AllergyCheck(String level, List<String> matches) {
        public static final AllergyCheck NONE = new AllergyCheck("none", List.of());
    }

    /**
     * Compares the ordered drug (name, code, class) with the patient's recorded allergy entries (free text). Rule (verification required, clinic
     * pharmacy to confirm): an allergy entry naming the drug itself (name or code) is a HARD STOP; an entry naming the drug's class is a WARNING that needs an
     * override reason, upgraded to a hard stop when the entry records a severe reaction ("anaphyla", "severe", "angioedema", "stevens-johnson", "SJS", "TEN").
     * Entries of "none"/"NKA"/"NKDA" are ignored. Matching is case-insensitive whole-word containment, minimum 3 characters.
     */
    public static AllergyCheck checkAllergies(List<String> allergies, String drugName, String drugCode, String drugClass) {
        if (allergies == null || allergies.isEmpty()) return AllergyCheck.NONE;
        String level = "none";
        List<String> hits = new ArrayList<>();
        for (String raw : allergies) {
            if (raw == null) continue;
            String a = raw.trim().toLowerCase(Locale.ROOT);
            if (a.length() < 3 || a.equals("none") || a.equals("nka") || a.equals("nkda") || a.startsWith("no known")) continue;
            boolean direct = mentions(a, drugName) || mentions(a, drugCode) || mentions(norm(drugName), a);
            boolean cls = !direct && drugClass != null && (mentions(a, drugClass) || mentions(norm(drugClass), firstWord(a)));
            if (!direct && !cls) continue;
            hits.add(raw.trim());
            boolean severe = a.matches(".*(anaphyla|severe|angioedema|stevens.johnson|\\bsjs\\b|\\bten\\b).*");
            if (direct || severe) level = "stop";
            else if (!level.equals("stop")) level = "warning";
        }
        return hits.isEmpty() ? AllergyCheck.NONE : new AllergyCheck(level, List.copyOf(hits));
    }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }
    private static String firstWord(String a) { String w = a.split("[\\s,;:(]+")[0]; return w.length() < 3 ? "\u0000" : w; }

    /** True when {@code needle} (>= 3 chars) occurs in {@code hay} as a whole word or word prefix run. */
    private static boolean mentions(String hay, String needle) {
        String n = norm(needle);
        if (n.length() < 3 || hay == null) return false;
        return java.util.regex.Pattern.compile("(^|[^a-z0-9])" + java.util.regex.Pattern.quote(n) + "([^a-z0-9]|s\\b|$)").matcher(hay).find();
    }
}
