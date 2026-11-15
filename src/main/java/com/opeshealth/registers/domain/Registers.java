package com.opeshealth.registers.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Configurable blueprint registers (D650). Each module is a code-level catalogue of the forms the blueprint names; a record stores the form's data as a
 * JSON object (the blueprint lists form NAMES only, no fields, so no field rules are invented). A status flow exists ONLY where the blueprint states the
 * states in the module's flow line; every other form is a plain register whose status is always {@code recorded}.
 */
public final class Registers {
    private Registers() {}

    public static final String PLAIN_STATUS = "recorded";

    /** {@code flow} = the blueprint's stated states in order, or null for a plain register. */
    public record Form(String key, String titleEn, List<String> flow) {
        public String initialStatus() { return flow == null ? PLAIN_STATUS : flow.get(0); }
        public List<String> statuses() { return flow == null ? List.of(PLAIN_STATUS) : flow; }
        /** The only legal successor (forward-only, no skipping), or empty. */
        public Optional<String> next(String current) {
            if (flow == null) return Optional.empty();
            int i = flow.indexOf(current);
            return i >= 0 && i + 1 < flow.size() ? Optional.of(flow.get(i + 1)) : Optional.empty();
        }
    }

    public record RegisterModule(String key, int number, String nameEn, String product, List<Form> forms) {
        public String path() { return key.replace('_', '-'); }
        public String flag() { return "api." + key; }
        public Optional<Form> form(String formKey) { return forms.stream().filter(f -> f.key().equals(formKey)).findFirst(); }
    }

    public static Form plain(String key, String title) { return new Form(key, title, null); }

    public static Form flow(String key, String title, String... states) { return new Form(key, title, List.of(states)); }

    public record RegisterRecord(String id, String module, String formKey, String facilityId, String title, String subjectRef, Map<String, Object> data, String status, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record CatalogueEntry(String id, String module, String catalogueKey, String code, String labelEn, String labelFr, boolean active, String createdBy, Instant createdAt) {}

    public record Count(String formKey, String status, long count) {}

    public static class ValidationException extends RuntimeException {
        public ValidationException(String m) { super(m); }
    }

    public static String text(String v, String what, int max, boolean required) {
        String t = v == null ? "" : v.trim();
        if (t.isEmpty()) {
            if (required) throw new ValidationException(what + " is required");
            return null;
        }
        if (t.length() > max) throw new ValidationException(what + " is too long");
        return t;
    }
}
