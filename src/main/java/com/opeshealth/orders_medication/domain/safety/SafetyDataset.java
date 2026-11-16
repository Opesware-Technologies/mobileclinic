package com.opeshealth.orders_medication.domain.safety;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Clinic-imported medication safety dataset, in a standard interchange shape (schema {@code opes.medication-safety.dataset/1}). NO pharmacology data lives in this
 * code base: every interaction, cross-reactivity, therapeutic class, maximum dose and renal rule comes from a dataset the clinic imports from a licensed publisher.
 * Codes use published code systems: RxNorm (RXCUI, NLM), ATC (WHO Collaborating Centre for Drug Statistics Methodology, prefix matching by level), UNII (FDA) and SNOMED CT.
 * Interaction severity levels: contraindicated, major, moderate, minor (the four-level scale used in FDA drug-interaction labelling and common compendia); an optional
 * {@code harmCategory} A-I follows the NCC MERP Index for Categorizing Medication Errors (2001).
 */
public final class SafetyDataset {
    public static final String SCHEMA = "opes.medication-safety.dataset/1";
    public static final Set<String> SYSTEMS = Set.of("RxNorm", "ATC", "UNII", "SNOMEDCT");
    public static final Set<String> SEVERITIES = Set.of("contraindicated", "major", "moderate", "minor");
    public static final Set<String> POPULATIONS = Set.of("any", "adult", "paediatric");
    public static final Set<String> RENAL_ACTIONS = Set.of("avoid", "reduce", "review");
    private static final Pattern RXNORM = Pattern.compile("\\d{1,9}");
    private static final Pattern ATC = Pattern.compile("[A-Z](\\d{2}([A-Z]([A-Z](\\d{2})?)?)?)?");
    private static final Pattern UNII = Pattern.compile("[A-Z0-9]{10}");
    private static final Pattern SNOMED = Pattern.compile("\\d{6,18}");
    private static final Pattern UNIT = Pattern.compile("[A-Za-z0-9/%.\\[\\]]{1,20}");
    public static final int MAX_ENTRIES = 200_000;

    public record Code(String system, String code) {
        public boolean matches(Code o) {
            if (!system.equals(o.system)) return false;
            return system.equals("ATC") ? o.code.startsWith(code) || code.startsWith(o.code) : code.equals(o.code);
        }
        /** True when this code (a class-level ATC prefix or the same code) covers the drug. */
        public boolean covers(Code drug) { return system.equals(drug.system) && (system.equals("ATC") ? drug.code.startsWith(code) : code.equals(drug.code)); }
        @Override public String toString() { return system + ":" + code; }
    }
    public record Interaction(Code a, Code b, String severity, String harmCategory, String mechanism, String management, String evidenceRef) {}
    public record AllergyGroup(Code allergen, List<Code> crossReactive, String reaction) {}
    public record TherapeuticClass(String id, String name, List<Code> members) {}
    public record MaxDailyDose(Code drug, String unit, double maxPerDay, String population) {}
    public record RenalRule(Code drug, double egfrBelow, String action, String note) {}

    public record Parsed(String source, String sourceVersion, String licence, List<Interaction> interactions, List<AllergyGroup> allergyGroups,
                         List<TherapeuticClass> classes, List<MaxDailyDose> maxDailyDoses, List<RenalRule> renalRules) {
        public int entryCount() { return interactions.size() + allergyGroups.size() + classes.size() + maxDailyDoses.size() + renalRules.size(); }
    }

    public static final class Invalid extends RuntimeException {
        private final List<String> errors;
        Invalid(List<String> errors) { super(errors.size() + " validation error(s): " + String.join("; ", errors.subList(0, Math.min(5, errors.size())))); this.errors = List.copyOf(errors); }
        public List<String> errors() { return errors; }
    }

    private SafetyDataset() {}

    /** Validates and parses; collects every error (up to 50) before refusing. Nothing is defaulted. */
    public static Parsed parse(JsonNode root) {
        var err = new ArrayList<String>();
        if (root == null || !root.isObject()) throw new Invalid(List.of("body must be a JSON object"));
        if (!SCHEMA.equals(str(root, "schema"))) err.add("schema must be " + SCHEMA);
        String source = str(root, "source"), sourceVersion = str(root, "sourceVersion"), licence = str(root, "licence");
        if (source == null || source.isBlank()) err.add("source (publisher) is required");
        if (sourceVersion == null || sourceVersion.isBlank()) err.add("sourceVersion is required");
        if (licence == null || licence.isBlank()) err.add("licence is required (the clinic must hold the right to use the data)");
        var interactions = new ArrayList<Interaction>(); var groups = new ArrayList<AllergyGroup>(); var classes = new ArrayList<TherapeuticClass>();
        var doses = new ArrayList<MaxDailyDose>(); var renal = new ArrayList<RenalRule>();
        for (String k : List.of("interactions", "allergyGroups", "therapeuticClasses", "maxDailyDoses", "renalRules"))
            if (root.has(k) && !root.get(k).isArray()) err.add(k + " must be an array");
        int total = 0; for (String k : List.of("interactions", "allergyGroups", "therapeuticClasses", "maxDailyDoses", "renalRules")) if (root.get(k) != null && root.get(k).isArray()) total += root.get(k).size();
        if (total > MAX_ENTRIES) err.add("too many entries (limit " + MAX_ENTRIES + ")");
        if (total == 0 && err.isEmpty()) err.add("the dataset has no entries");
        if (err.isEmpty() || total <= MAX_ENTRIES) {
            int i = 0;
            for (JsonNode n : arr(root, "interactions")) {
                String at = "interactions[" + i++ + "]";
                Code a = code(n.get("a"), at + ".a", err), b = code(n.get("b"), at + ".b", err);
                String sev = str(n, "severity");
                if (sev == null || !SEVERITIES.contains(sev)) err.add(at + ".severity must be one of " + new java.util.TreeSet<>(SEVERITIES));
                String harm = str(n, "harmCategory");
                if (harm != null && !harm.matches("[A-I]")) err.add(at + ".harmCategory must be A-I (NCC MERP)");
                if (a != null && b != null && a.equals(b)) err.add(at + ": a and b are the same code");
                if (a != null && b != null && sev != null && SEVERITIES.contains(sev)) interactions.add(new Interaction(a, b, sev, harm, str(n, "mechanism"), str(n, "management"), str(n, "evidenceRef")));
            }
            i = 0;
            for (JsonNode n : arr(root, "allergyGroups")) {
                String at = "allergyGroups[" + i++ + "]";
                Code al = code(n.get("allergen"), at + ".allergen", err);
                var cr = new ArrayList<Code>();
                if (!n.has("crossReactive") || !n.get("crossReactive").isArray() || n.get("crossReactive").isEmpty()) err.add(at + ".crossReactive must be a non-empty array");
                else { int j = 0; for (JsonNode c : n.get("crossReactive")) { Code x = code(c, at + ".crossReactive[" + j++ + "]", err); if (x != null) cr.add(x); } }
                if (al != null) groups.add(new AllergyGroup(al, cr, str(n, "reaction")));
            }
            i = 0;
            for (JsonNode n : arr(root, "therapeuticClasses")) {
                String at = "therapeuticClasses[" + i++ + "]";
                String id = str(n, "id");
                if (id == null || id.isBlank()) err.add(at + ".id is required");
                var mem = new ArrayList<Code>();
                if (!n.has("members") || !n.get("members").isArray() || n.get("members").size() < 2) err.add(at + ".members needs at least 2 codes");
                else { int j = 0; for (JsonNode c : n.get("members")) { Code x = code(c, at + ".members[" + j++ + "]", err); if (x != null) mem.add(x); } }
                if (id != null && !id.isBlank()) classes.add(new TherapeuticClass(id, str(n, "name"), mem));
            }
            i = 0;
            for (JsonNode n : arr(root, "maxDailyDoses")) {
                String at = "maxDailyDoses[" + i++ + "]";
                Code d = code(n.get("drug"), at + ".drug", err);
                String unit = str(n, "unit");
                if (unit == null || !UNIT.matcher(unit).matches()) err.add(at + ".unit is required (UCUM style, e.g. mg)");
                JsonNode m = n.get("maxPerDay");
                if (m == null || !m.isNumber() || !(m.asDouble() > 0) || Double.isInfinite(m.asDouble())) err.add(at + ".maxPerDay must be a positive number");
                String pop = n.has("population") ? str(n, "population") : "any";
                if (pop == null || !POPULATIONS.contains(pop)) err.add(at + ".population must be any, adult or paediatric");
                if (d != null && unit != null && UNIT.matcher(unit).matches() && m != null && m.isNumber() && m.asDouble() > 0 && pop != null && POPULATIONS.contains(pop)) doses.add(new MaxDailyDose(d, unit, m.asDouble(), pop));
            }
            i = 0;
            for (JsonNode n : arr(root, "renalRules")) {
                String at = "renalRules[" + i++ + "]";
                Code d = code(n.get("drug"), at + ".drug", err);
                JsonNode e = n.get("egfrBelow");
                if (e == null || !e.isNumber() || !(e.asDouble() > 0) || e.asDouble() > 200) err.add(at + ".egfrBelow must be a number between 0 and 200 (mL/min/1.73 m2)");
                String act = str(n, "action");
                if (act == null || !RENAL_ACTIONS.contains(act)) err.add(at + ".action must be avoid, reduce or review");
                if (d != null && e != null && e.isNumber() && e.asDouble() > 0 && e.asDouble() <= 200 && act != null && RENAL_ACTIONS.contains(act)) renal.add(new RenalRule(d, e.asDouble(), act, str(n, "note")));
            }
        }
        if (!err.isEmpty()) throw new Invalid(err.size() > 50 ? err.subList(0, 50) : err);
        return new Parsed(source, sourceVersion, licence, List.copyOf(interactions), List.copyOf(groups), List.copyOf(classes), List.copyOf(doses), List.copyOf(renal));
    }

    private static Iterable<JsonNode> arr(JsonNode root, String k) { var n = root.get(k); return n != null && n.isArray() ? n : List.<JsonNode>of(); }
    private static String str(JsonNode n, String k) { var v = n == null ? null : n.get(k); return v != null && v.isString() ? v.asString() : null; }

    /** Parses one code reference {@code {system, code}}; adds an error and returns null when malformed. */
    public static Code code(JsonNode n, String at, List<String> err) {
        String s = str(n, "system"), c = str(n, "code");
        if (s == null || !SYSTEMS.contains(s)) { err.add(at + ".system must be one of " + new java.util.TreeSet<>(SYSTEMS)); return null; }
        if (c == null) { err.add(at + ".code is required"); return null; }
        boolean ok = switch (s) { case "RxNorm" -> RXNORM.matcher(c).matches(); case "ATC" -> ATC.matcher(c).matches(); case "UNII" -> UNII.matcher(c).matches(); default -> SNOMED.matcher(c).matches(); };
        if (!ok) { err.add(at + ".code is not a valid " + s + " code"); return null; }
        return new Code(s, c);
    }
}
