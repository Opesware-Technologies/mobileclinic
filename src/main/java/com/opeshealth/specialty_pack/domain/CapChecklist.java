package com.opeshealth.specialty_pack.domain;

import com.opeshealth.specialty_pack.domain.SpecialtyPack.Evaluation;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Synoptic reporting against an IMPORTED College of American Pathologists (CAP) cancer protocol checklist (module 13). Nothing of a CAP protocol is shipped here: the CAP protocols and electronic Cancer Checklists (eCC) are
 * copyrighted and versioned (each protocol has a version such as 4.9.0.0), so the clinic imports the definition it is licensed to use, converted to the JSON shape below, and every report records the checklist code and the
 * protocol version it was validated against.
 *
 * <pre>
 * { "protocol": "Invasive Carcinoma of the Breast", "version": "4.9.0.0",
 *   "sections": [ { "id": "s1", "title": "Specimen", "questions": [
 *       { "id": "q1", "text": "Procedure", "type": "single|multi|text|number", "required": true,
 *         "choices": ["Lumpectomy", "Mastectomy"], "allowOther": true,
 *         "requiredWhen": { "id": "q0", "equals": "Mastectomy" }, "min": 0, "max": 500 } ] } ] }
 * </pre>
 * Structure follows the CAP "required (REQUIRED) / conditional (CONDITIONAL on an earlier answer)" element convention of the protocols (CAP Cancer Protocol Templates, Cancer Reporting Guidelines; eCC format). An answer to a
 * 'single' or 'multi' question must be one of its choices (or begin with "other:" when allowOther is true). Missing required elements are flagged on the report, never silently accepted.
 * Written from memory of the protocol conventions: verification required (docs/CERTIFICATION_REGISTER.md).
 */
public final class CapChecklist {
    private CapChecklist() {}

    public static final int MAX_QUESTIONS = 1500;
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_.-]{0,59}$");
    private static final java.util.Set<String> TYPES = java.util.Set.of("single", "multi", "text", "number");

    public record Question(String id, String text, String type, boolean required, List<String> choices, boolean allowOther, String whenId, Object whenEquals, BigDecimal min, BigDecimal max) {}

    public record Parsed(String protocol, String version, Map<String, Question> questions) {
        public int questionCount() { return questions.size(); }
    }

    private static String str(Object o, String what, int max) {
        if (!(o instanceof String s) || s.isBlank() || s.length() > max) throw new IllegalArgumentException(what + " must be text of 1 to " + max + " characters");
        return s;
    }

    private static BigDecimal numOpt(Object o, String what) {
        if (o == null) return null;
        if (!(o instanceof Number n)) throw new IllegalArgumentException(what + " must be a number");
        return new BigDecimal(n.toString());
    }

    /** Structural validation of an imported definition; throws {@link IllegalArgumentException} naming the first defect. */
    public static Parsed validate(Map<String, Object> def) {
        if (def == null) throw new IllegalArgumentException("a checklist definition is required");
        for (String k : def.keySet()) if (!List.of("protocol", "version", "sections").contains(k)) throw new IllegalArgumentException("unknown definition key: " + k);
        String protocol = str(def.get("protocol"), "protocol", 200);
        String version = str(def.get("version"), "version", 80);
        if (!(def.get("sections") instanceof List<?> sections) || sections.isEmpty()) throw new IllegalArgumentException("sections must be a non-empty list");
        Map<String, Question> qs = new LinkedHashMap<>();
        List<Object[]> whens = new ArrayList<>();
        for (Object so : sections) {
            if (!(so instanceof Map<?, ?> sec)) throw new IllegalArgumentException("each section must be an object");
            if (!(sec.get("questions") instanceof List<?> list)) throw new IllegalArgumentException("each section needs a questions list");
            for (Object qo : list) {
                if (!(qo instanceof Map<?, ?> q)) throw new IllegalArgumentException("each question must be an object");
                String id = str(q.get("id"), "question id", 60);
                if (!ID.matcher(id).matches()) throw new IllegalArgumentException("invalid question id: " + id);
                if (qs.containsKey(id)) throw new IllegalArgumentException("duplicate question id: " + id);
                if (qs.size() >= MAX_QUESTIONS) throw new IllegalArgumentException("too many questions (max " + MAX_QUESTIONS + ")");
                String type = str(q.get("type"), "type of " + id, 20);
                if (!TYPES.contains(type)) throw new IllegalArgumentException("type of " + id + " must be one of " + new java.util.TreeSet<>(TYPES));
                List<String> choices = List.of();
                if (type.equals("single") || type.equals("multi")) {
                    if (!(q.get("choices") instanceof List<?> cl) || cl.isEmpty() || cl.size() > 500) throw new IllegalArgumentException(id + " needs 1 to 500 choices");
                    List<String> cs = new ArrayList<>();
                    for (Object c : cl) cs.add(str(c, "choice of " + id, 300));
                    choices = List.copyOf(cs);
                } else if (q.get("choices") != null) throw new IllegalArgumentException(id + " must not list choices");
                Object req = q.get("required");
                if (req != null && !(req instanceof Boolean)) throw new IllegalArgumentException("required of " + id + " must be true or false");
                Object ao = q.get("allowOther");
                if (ao != null && !(ao instanceof Boolean)) throw new IllegalArgumentException("allowOther of " + id + " must be true or false");
                String whenId = null; Object whenEq = null;
                if (q.get("requiredWhen") != null) {
                    if (!(q.get("requiredWhen") instanceof Map<?, ?> w) || !(w.get("id") instanceof String wi) || !(w.get("equals") instanceof String we)) throw new IllegalArgumentException("requiredWhen of " + id + " needs id and equals (text)");
                    whenId = wi; whenEq = we;
                    whens.add(new Object[] {id, wi});
                }
                BigDecimal min = numOpt(q.get("min"), "min of " + id), max = numOpt(q.get("max"), "max of " + id);
                if (min != null && max != null && min.compareTo(max) > 0) throw new IllegalArgumentException("min exceeds max for " + id);
                qs.put(id, new Question(id, str(q.get("text"), "text of " + id, 1000), type, Boolean.TRUE.equals(req), choices, Boolean.TRUE.equals(ao), whenId, whenEq, min, max));
            }
        }
        if (qs.isEmpty()) throw new IllegalArgumentException("a checklist needs at least one question");
        for (Object[] w : whens) if (!qs.containsKey((String) w[1])) throw new IllegalArgumentException("requiredWhen of " + w[0] + " refers to unknown question " + w[1]);
        return new Parsed(protocol, version, qs);
    }

    /** Validates the answers against the imported definition and reports completeness. Unknown ids and invalid answers are refused (IllegalArgumentException); missing required elements are flagged. */
    public static Evaluation evaluate(Map<String, Object> definition, Map<String, Object> answers) {
        Parsed p = validate(definition);
        if (answers == null) throw new IllegalArgumentException("answers are required");
        for (var e : answers.entrySet()) {
            Question q = p.questions().get(e.getKey());
            if (q == null) throw new IllegalArgumentException("unknown question: " + e.getKey());
            check(q, e.getValue());
        }
        List<String> flags = new ArrayList<>();
        int required = 0, answered = 0;
        for (Question q : p.questions().values()) {
            boolean needed = q.required();
            if (!needed && q.whenId() != null) {
                Object w = answers.get(q.whenId());
                needed = w instanceof String s ? s.equals(q.whenEquals()) : w instanceof List<?> l && l.contains(q.whenEquals());
            }
            Object given = answers.get(q.id());
            boolean has = given != null && !(given instanceof String s && s.isBlank());             // a blank or whitespace-only answer is a missing answer
            if (has) answered++;
            if (needed) {
                required++;
                if (!has) flags.add("missing_required:" + q.id());
            }
        }
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("protocol", p.protocol()); det.put("protocolVersion", p.version()); det.put("questionCount", p.questionCount()); det.put("requiredCount", required); det.put("answeredCount", answered);
        String edition = "CAP checklist " + p.protocol() + " " + p.version();
        return new Evaluation(BigDecimal.valueOf(answered), flags.isEmpty() ? "complete" : "incomplete", flags, det, edition.length() > 160 ? edition.substring(0, 160) : edition);
    }

    private static void check(Question q, Object v) {
        if (v == null) return;
        switch (q.type()) {
            case "single" -> {
                if (!(v instanceof String s) || !choiceOk(q, s)) throw new IllegalArgumentException(q.id() + " must be one of its choices");
            }
            case "multi" -> {
                if (!(v instanceof List<?> l) || l.isEmpty() || l.size() > 200) throw new IllegalArgumentException(q.id() + " must be a non-empty list of choices");
                for (Object o : l) if (!(o instanceof String s) || !choiceOk(q, s)) throw new IllegalArgumentException(q.id() + " must be a list of its choices");
            }
            case "text" -> {
                if (!(v instanceof String s) || s.length() > 2000) throw new IllegalArgumentException(q.id() + " must be text (max 2000)");
            }
            default -> {
                if (!(v instanceof Number n)) throw new IllegalArgumentException(q.id() + " must be a number");
                BigDecimal b = new BigDecimal(n.toString());
                if (q.min() != null && b.compareTo(q.min()) < 0 || q.max() != null && b.compareTo(q.max()) > 0) throw new IllegalArgumentException(q.id() + " is outside the checklist range");
            }
        }
    }

    private static boolean choiceOk(Question q, String s) {
        return q.choices().contains(s) || q.allowOther() && s.startsWith("other:") && s.length() > 6 && s.length() <= 300;
    }
}
