package com.opeshealth.master_catalogue.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The platform master catalogue (drugs, lab tests, imaging procedures, services) and its matching engine. Pure: no I/O.
 *
 * <p>Matching = normalise (case, accents, punctuation, units "500mg" = "500 mg" = "0.5 g" is NOT converted, decimal comma, FR/EN dosage forms "cp" = "comprimé" =
 * "tab" = "tablet"), split the query into base name + strength + form, then score each master entry: identical base = 1.0 (exact on the name, 0.98 on a
 * synonym / brand / local name), otherwise character-trigram Dice similarity (max of name and synonyms, also token-set so word order does not matter). A
 * strength that differs multiplies by 0.75, a missing strength by 0.97, a different form by 0.85. Action: link when the best score is at least
 * {@link #LINK_THRESHOLD} and the runner-up is at least {@link #LINK_MARGIN} behind; review from {@link #REVIEW_THRESHOLD}; else new.
 */
public final class MasterCatalogue {
    private MasterCatalogue() {}

    public static final double LINK_THRESHOLD = 0.92;
    public static final double LINK_MARGIN = 0.03;
    public static final double REVIEW_THRESHOLD = 0.60;

    public static class ValidationException extends RuntimeException {
        public ValidationException(String m) { super(m); }
    }

    public enum Type { DRUG, LAB_TEST, IMAGING, SERVICE;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Type fromDb(String s) { return valueOf(s.trim().toUpperCase(Locale.ROOT)); }

        /** Tenant catalogue kind -> master type (bed and package have no master type: null). */
        public static Type ofKind(String kind) {
            if (kind == null) return null;
            return switch (kind.trim().toLowerCase(Locale.ROOT)) {
                case "medication", "drug" -> DRUG;
                case "lab_test" -> LAB_TEST;
                case "imaging" -> IMAGING;
                case "service" -> SERVICE;
                default -> null;
            };
        }

        public String kind() { return this == DRUG ? "medication" : db(); }
    }

    public enum Status { ACTIVE, DEPRECATED, MERGED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.trim().toUpperCase(Locale.ROOT)); }
    }

    /** Canonical fields; which ones apply depends on the type (drug: strength/form/route/ATC; lab: LOINC/specimen/unit/range; imaging: modality/body part; service: category). */
    public record Fields(String name, String strength, String form, String route, String atcCode, String loincCode, String specimen, String unit, String referenceRange,
                         String modality, String bodyPart, String category, List<String> synonyms) {
        public Fields {
            name = trim(name);
            if (name == null) throw new ValidationException("name is required");
            if (name.length() > 300) throw new ValidationException("name is too long");
            strength = trim(strength); form = trim(form); route = trim(route); atcCode = trim(atcCode); loincCode = trim(loincCode); specimen = trim(specimen);
            unit = trim(unit); referenceRange = trim(referenceRange); modality = trim(modality); bodyPart = trim(bodyPart); category = trim(category);
            if (atcCode != null && !atcCode.matches("[A-Za-z][0-9]{2}[A-Za-z]{0,2}[0-9]{0,2}")) throw new ValidationException("atcCode is not an ATC code");
            if (loincCode != null && !loincCode.matches("[0-9]{1,7}-[0-9]")) throw new ValidationException("loincCode is not a LOINC code");
            for (String[] f : new String[][] {{"strength", strength}, {"form", form}, {"route", route}, {"specimen", specimen}, {"unit", unit}, {"referenceRange", referenceRange},
                    {"modality", modality}, {"bodyPart", bodyPart}, {"category", category}})
                if (f[1] != null && f[1].length() > 120) throw new ValidationException(f[0] + " is too long");
            LinkedHashSet<String> syn = new LinkedHashSet<>();
            if (synonyms != null) for (String s : synonyms) { String t = trim(s); if (t != null && !t.contains("\n") && t.length() <= 200 && !t.equalsIgnoreCase(name)) syn.add(t); }
            if (syn.size() > 50) throw new ValidationException("at most 50 synonyms");
            synonyms = List.copyOf(syn);
        }

        public Fields withSynonyms(List<String> more) {
            List<String> all = new ArrayList<>(synonyms);
            all.addAll(more);
            return new Fields(name, strength, form, route, atcCode, loincCode, specimen, unit, referenceRange, modality, bodyPart, category, all);
        }
    }

    public record Item(String id, Type type, Fields fields, Status status, String mergedInto, long version, String createdBy, Instant createdAt, String updatedBy, Instant updatedAt) {
        public String name() { return fields.name(); }
        /** Normalised identity used by the platform-level unique index: base name | strength | form. */
        public String nameKey() { return key(type, fields); }
    }

    public static String key(Type type, Fields f) {
        Parsed p = parse(f.name() + (f.strength() == null ? "" : " " + f.strength()) + (f.form() == null ? "" : " " + f.form()));
        return p.base() + "|" + p.strength() + "|" + p.form();
    }

    // ---------------------------------------------------------------------------------------------------------------------------------- normalisation
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern STRENGTH = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(mg|g|mcg|µg|ug|ml|l|iu|ui|meq|mmol|%)(?:\\s*/\\s*(\\d+(?:\\.\\d+)?)?\\s*(ml|l|g|dose))?(?![a-z])");
    private static final Map<String, String> FORMS = Map.ofEntries(
            Map.entry("tab", "tablet"), Map.entry("tabs", "tablet"), Map.entry("tablet", "tablet"), Map.entry("tablets", "tablet"), Map.entry("cp", "tablet"), Map.entry("cpr", "tablet"),
            Map.entry("comp", "tablet"), Map.entry("comprime", "tablet"), Map.entry("comprimes", "tablet"),
            Map.entry("cap", "capsule"), Map.entry("caps", "capsule"), Map.entry("capsule", "capsule"), Map.entry("capsules", "capsule"), Map.entry("gelule", "capsule"), Map.entry("gelules", "capsule"),
            Map.entry("inj", "injection"), Map.entry("injection", "injection"), Map.entry("injectable", "injection"), Map.entry("inject", "injection"),
            Map.entry("amp", "ampoule"), Map.entry("ampoule", "ampoule"), Map.entry("ampoules", "ampoule"), Map.entry("vial", "vial"), Map.entry("flacon", "vial"),
            Map.entry("susp", "suspension"), Map.entry("suspension", "suspension"), Map.entry("syr", "syrup"), Map.entry("syrup", "syrup"), Map.entry("sirop", "syrup"),
            Map.entry("supp", "suppository"), Map.entry("suppository", "suppository"), Map.entry("suppositoire", "suppository"), Map.entry("suppo", "suppository"),
            Map.entry("cream", "cream"), Map.entry("creme", "cream"), Map.entry("ointment", "ointment"), Map.entry("pommade", "ointment"),
            Map.entry("drops", "drops"), Map.entry("gouttes", "drops"), Map.entry("collyre", "eye_drops"), Map.entry("sachet", "sachet"), Map.entry("sachets", "sachet"),
            Map.entry("perfusion", "infusion"), Map.entry("infusion", "infusion"));
    private static final Map<String, String> UNITS = Map.of("µg", "mcg", "ug", "mcg", "ui", "iu", "l", "l");
    /** Filler words dropped from the base name (FR/EN). */
    private static final Set<String> STOP = Set.of("de", "du", "des", "la", "le", "les", "of", "the", "and", "et", "a", "en", "pour", "for", "oral", "orale", "solution", "sol");

    /** Lower case, accents removed, decimal comma -> dot, punctuation -> space, single spaces. */
    public static String normalize(String s) {
        if (s == null) return "";
        String t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        t = ACCENTS.matcher(t).replaceAll("").toLowerCase(Locale.ROOT);
        t = t.replaceAll("(\\d),(\\d)", "$1.$2");
        t = t.replaceAll("[^a-z0-9µ%./]+", " ").replaceAll("(?<![0-9])\\.|\\.(?![0-9])", " ").replace("/", " / ");
        return t.replaceAll("\\s+", " ").trim();
    }

    /** A free-text name split into base words, normalised strength ("500 mg", "250 mg/5 ml") and canonical form. */
    public record Parsed(String base, String strength, String form) {}

    public static Parsed parse(String raw) {
        String n = normalize(raw);
        List<String> strengths = new ArrayList<>();
        Matcher m = STRENGTH.matcher(n);
        StringBuilder rest = new StringBuilder();
        while (m.find()) {
            String unit = UNITS.getOrDefault(m.group(2), m.group(2));
            String s = num(m.group(1)) + " " + unit;
            if (m.group(4) != null) s += "/" + (m.group(3) == null ? "" : num(m.group(3)) + " ") + m.group(4);
            strengths.add(s);
            m.appendReplacement(rest, " ");
        }
        m.appendTail(rest);
        String form = "";
        List<String> words = new ArrayList<>();
        for (String w : rest.toString().trim().split("\\s+")) {
            if (w.isEmpty() || w.equals("/")) continue;
            String f = FORMS.get(w);
            if (f != null) { if (form.isEmpty()) form = f; continue; }
            if (STOP.contains(w)) continue;
            words.add(w);
        }
        return new Parsed(String.join(" ", words), String.join(" + ", strengths), form);
    }

    private static String num(String v) {
        String s = new java.math.BigDecimal(v).stripTrailingZeros().toPlainString();
        return s;
    }

    // ---------------------------------------------------------------------------------------------------------------------------------- scoring
    public enum MatchedOn { EXACT, SYNONYM, FUZZY;
        public String db() { return name().toLowerCase(Locale.ROOT); }
    }

    public record Candidate(Item item, double score, MatchedOn matchedOn, String matchedText) {}

    public enum Action { LINK, REVIEW, NEW;
        public String db() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Pre-parsed master entry (name and every synonym), built once per cache load. */
    public record Indexed(Item item, List<String> texts, List<Parsed> parsed) {
        public static Indexed of(Item i) {
            List<String> texts = new ArrayList<>();
            List<Parsed> parsed = new ArrayList<>();
            Fields f = i.fields();
            texts.add(f.name());
            parsed.add(parse(f.name() + (f.strength() == null ? "" : " " + f.strength()) + (f.form() == null ? "" : " " + f.form())));
            for (String s : f.synonyms()) {
                texts.add(s);
                Parsed p = parse(s);
                // a synonym without its own strength/form inherits the entry's (a brand name "Doliprane" of "Paracetamol 500 mg tablet")
                parsed.add(new Parsed(p.base(), p.strength().isEmpty() ? parsed.get(0).strength() : p.strength(), p.form().isEmpty() ? parsed.get(0).form() : p.form()));
            }
            return new Indexed(i, List.copyOf(texts), List.copyOf(parsed));
        }
    }

    public static Candidate score(Parsed q, Indexed e) {
        double best = -1;
        MatchedOn on = MatchedOn.FUZZY;
        String text = e.texts().get(0);
        for (int k = 0; k < e.parsed().size(); k++) {
            Parsed p = e.parsed().get(k);
            if (p.base().isEmpty()) continue;
            double s;
            MatchedOn how;
            if (p.base().equals(q.base())) { s = k == 0 ? 1.0 : 0.98; how = k == 0 ? MatchedOn.EXACT : MatchedOn.SYNONYM; }
            else { s = Math.max(dice(q.base(), p.base()), tokenSet(q.base(), p.base())) * 0.95; how = MatchedOn.FUZZY; }
            if (!q.strength().isEmpty() && !p.strength().isEmpty() && !q.strength().equals(p.strength())) s *= 0.75;
            else if (q.strength().isEmpty() && !p.strength().isEmpty()) s *= 0.97;
            if (!q.form().isEmpty() && !p.form().isEmpty() && !q.form().equals(p.form())) s *= 0.85;
            if (s > best) { best = s; on = how; text = e.texts().get(k); }
        }
        return new Candidate(e.item(), Math.round(Math.max(best, 0) * 1000) / 1000.0, on, text);
    }

    /** Best candidates (score >= 0.35, best first, at most {@code max}); merged entries are never offered. */
    public static List<Candidate> rank(String query, List<Indexed> entries, int max) {
        Parsed q = parse(query);
        if (q.base().isEmpty()) return List.of();
        List<Candidate> out = new ArrayList<>();
        for (Indexed e : entries) {
            if (e.item().status() == Status.MERGED) continue;
            Candidate c = score(q, e);
            if (c.score() >= 0.35) out.add(c);
        }
        out.sort(Comparator.comparingDouble(Candidate::score).reversed().thenComparing(c -> c.item().status() == Status.ACTIVE ? 0 : 1).thenComparing(c -> c.item().name()));
        return out.size() > max ? List.copyOf(out.subList(0, max)) : List.copyOf(out);
    }

    public static Action action(List<Candidate> ranked) {
        if (ranked.isEmpty()) return Action.NEW;
        double top = ranked.get(0).score();
        double second = ranked.size() > 1 ? ranked.get(1).score() : 0;
        if (top >= LINK_THRESHOLD && top - second >= LINK_MARGIN && ranked.get(0).item().status() == Status.ACTIVE) return Action.LINK;
        return top >= REVIEW_THRESHOLD ? Action.REVIEW : Action.NEW;
    }

    /** Sørensen-Dice over padded character trigrams. */
    public static double dice(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        List<String> x = grams(a), y = grams(b);
        List<String> pool = new ArrayList<>(y);
        int hit = 0;
        for (String g : x) if (pool.remove(g)) hit++;
        return 2.0 * hit / (x.size() + y.size());
    }

    /** Word-order-insensitive: Dice of the sorted unique words. */
    static double tokenSet(String a, String b) {
        return dice(sorted(a), sorted(b));
    }

    private static String sorted(String s) {
        String[] w = new HashSet<>(Arrays.asList(s.split(" "))).toArray(new String[0]);
        Arrays.sort(w);
        return String.join(" ", w);
    }

    private static List<String> grams(String s) {
        String p = "  " + s + " ";
        List<String> g = new ArrayList<>();
        for (int i = 0; i + 3 <= p.length(); i++) g.add(p.substring(i, i + 3));
        return g;
    }

    private static String trim(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
