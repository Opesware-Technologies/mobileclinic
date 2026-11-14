package com.opeshealth.governance.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Versioned forms and hash-sealed submissions (BR: form builder, wave 1 module 91). Ports saveNewFormVersion / submitVersionedForm / buildNextFormVersion /
 * createFormSubmissionRecord (offlineSqlEngine.ts:6124-6232, wave1Engine.ts:246-294). Differences are listed in D42.
 */
public final class Forms {
    private Forms() {}

    public static class FormValidationException extends RuntimeException {
        public FormValidationException(String m) { super(m); }
    }

    public enum FieldType { TEXT, NUMBER, SELECT, CHECKBOX, TEXTAREA, DATE, SCORE_SCALE;
        public String db() { return name().toLowerCase(); }
        public static FieldType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { DRAFT, PUBLISHED, ARCHIVED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Field(String id, String key, String labelEn, String labelFr, FieldType type, boolean required, List<String> options, String terminologyBinding, String conditionalOnFieldKey,
                        String conditionalEqualsValue) {
        public Field {
            if (key == null || key.isBlank()) throw new FormValidationException("field key is required");
            if (type == null) throw new FormValidationException("field type is required for " + key);
            if (labelEn == null || labelEn.isBlank() || labelFr == null || labelFr.isBlank()) throw new FormValidationException("English and French labels are required for " + key);
            options = options == null ? List.of() : List.copyOf(options);
            if (type == FieldType.SELECT && options.isEmpty()) throw new FormValidationException("a select field needs options: " + key);
        }
    }

    public record Version(int version, String versionLabel, String blueprintSection, int moduleNumber, String titleEn, String titleFr, List<Field> fields, String changelogNote, String updatedByActor, Instant updatedAt) {
        public Version {
            if (titleEn == null || titleEn.isBlank() || titleFr == null || titleFr.isBlank()) throw new FormValidationException("English and French titles are required");
            if (fields == null || fields.isEmpty()) throw new FormValidationException("a form needs at least one field");
            fields = List.copyOf(fields);
            if (fields.stream().map(Field::key).distinct().count() != fields.size()) throw new FormValidationException("field keys must be unique");
            for (Field f : fields) {
                if (f.conditionalOnFieldKey() != null && fields.stream().noneMatch(o -> o.key().equals(f.conditionalOnFieldKey()))) throw new FormValidationException("unknown conditional field for " + f.key());
            }
        }

        public static String label(int v) { return "v" + v + ".0"; }
    }

    public record Template(String id, String formCode, int currentVersion, Status status, String createdByActor, Instant createdAt, long version) {}

    public record Submission(String id, String facilityId, String formId, String formCode, String formTitle, int lockedVersion, String lockedVersionLabel, String patientId, String patientName,
                             String submittedByActor, Instant submittedAt, Map<String, Object> values, String verificationHash) {}

    /**
     * Checks submitted values against the LOCKED version's fields (TypeScript stored anything): unknown keys are rejected; a required field must be present
     * (unless it is conditional and its condition is not met); a number must be numeric, a checkbox boolean, a date ISO yyyy-MM-dd, a select one of its options.
     */
    public static void validate(Version v, Map<String, Object> values) {
        Map<String, Field> byKey = new TreeMap<>();
        for (Field f : v.fields()) byKey.put(f.key(), f);
        for (String k : values.keySet()) if (!byKey.containsKey(k)) throw new FormValidationException("unknown field: " + k);
        List<String> problems = new ArrayList<>();
        for (Field f : v.fields()) {
            Object val = values.get(f.key());
            boolean applies = f.conditionalOnFieldKey() == null || String.valueOf(values.get(f.conditionalOnFieldKey())).equals(f.conditionalEqualsValue());
            if (val == null || val instanceof String s && s.isBlank() && f.type() != FieldType.CHECKBOX) {
                if (f.required() && applies) problems.add(f.key() + " is required");
                continue;
            }
            switch (f.type()) {
                case NUMBER, SCORE_SCALE -> { if (!(val instanceof Number)) problems.add(f.key() + " must be a number"); }
                case CHECKBOX -> { if (!(val instanceof Boolean)) problems.add(f.key() + " must be true or false"); }
                case DATE -> {
                    try { LocalDate.parse(String.valueOf(val)); } catch (DateTimeParseException e) { problems.add(f.key() + " must be a date (yyyy-MM-dd)"); }
                }
                case SELECT -> { if (!f.options().contains(String.valueOf(val))) problems.add(f.key() + " must be one of the options"); }
                default -> { if (!(val instanceof String)) problems.add(f.key() + " must be text"); }
            }
        }
        if (!problems.isEmpty()) throw new FormValidationException(String.join("; ", problems));
    }

    /**
     * Tamper-evidence seal: SHA-256 over form code, locked version, patient, submitter, time and the values in canonical (key-sorted) form. TypeScript produced
     * "SHA256-FRM-" followed by random characters, which proved nothing.
     */
    public static String seal(String formCode, int lockedVersion, String patientId, String actor, Instant at, Map<String, Object> values) {
        String canonical = formCode + "|" + lockedVersion + "|" + patientId + "|" + actor + "|" + at + "|" + canonicalJson(values);
        try {
            return "SHA256-" + HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    static String canonicalJson(Object o) {
        if (o instanceof Map<?, ?> m) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (var e : new TreeMap<>((Map<String, Object>) m).entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(e.getKey().replace("\\", "\\\\").replace("\"", "\\\"")).append("\":").append(canonicalJson(e.getValue()));
            }
            return sb.append('}').toString();
        }
        if (o instanceof List<?> l) {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(','); sb.append(canonicalJson(l.get(i))); }
            return sb.append(']').toString();
        }
        if (o instanceof String s) return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        return String.valueOf(o);
    }
}
