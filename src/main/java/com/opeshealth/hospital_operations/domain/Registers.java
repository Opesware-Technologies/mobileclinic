package com.opeshealth.hospital_operations.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Configurable operational registers (D600): one engine, one descriptor per blueprint module. The blueprint names the states of each flow and
 * nothing else, so the ONLY fixed content here is that vocabulary; every record type (catalogue item), its form fields, its flow (an ordered
 * subset of the module's states) and any numeric range limit are clinic configuration. No clinical rule, dose, threshold or tariff is defined here.
 */
public final class Registers {
    private Registers() {}

    public static class RegisterValidationException extends RuntimeException {
        public RegisterValidationException(String m) { super(m); }
    }

    /** A state named by the blueprint flow; {@code optional} states ("autopsy if needed") may be skipped. */
    public record State(String name, boolean optional) {}

    /** One blueprint module: its flag/tag key, its flow vocabulary and its placeholder roles. */
    public record Module(String key, int number, List<State> states) {
        public List<String> stateNames() { return states.stream().map(State::name).toList(); }
        public boolean isOptional(String s) { return states.stream().anyMatch(x -> x.name().equals(s) && x.optional()); }
    }

    private static State s(String n) { return new State(n, false); }

    /** Vocabularies copied from the blueprint flow table (Part 3 "module flows"); order = order of the blueprint arrows. */
    public static final Map<String, Module> MODULES;
    static {
        Map<String, Module> m = new LinkedHashMap<>();
        m.put("medical_waste", new Module("medical_waste", 64, List.of(s("segregated"), s("collected"), s("stored"), s("disposed"), s("manifest_signed"))));
        m.put("facility_preparedness", new Module("facility_preparedness", 69, List.of(s("check_scheduled"), s("reading_recorded"), s("drill_planned"), s("drill_done"), s("report_filed"))));
        m.put("staff_learning", new Module("staff_learning", 72, List.of(s("course_assigned"), s("completed"), s("assessed"), s("certified"), s("renewal_due"))));
        m.put("medical_education", new Module("medical_education", 73, List.of(s("rotation_scheduled"), s("activity_logged"), s("cosigned"), s("evaluated"))));
        m.put("patient_transport", new Module("patient_transport", 66, List.of(s("requested"), s("dispatched"), s("picked_up"), s("delivered"), s("completed"))));
        m.put("ambulance_fleet", new Module("ambulance_fleet", 67, List.of(s("call_received"), s("dispatched"), s("tracking"), s("on_scene"), s("transporting"), s("handed_over"))));
        m.put("mortuary", new Module("mortuary", 65, List.of(s("received"), s("stored"), new State("autopsy", true), s("release_verified"), s("handed_over"))));
        m.put("visitor_security", new Module("visitor_security", 68, List.of(s("registered"), s("pass_issued"), s("access_checked"), s("exited"))));
        m.put("retention_policy", new Module("retention_policy", 87, List.of(s("drafted"), s("clinic_entered"), s("approved"), s("in_force"), s("retired"))));
        m.put("partner_ecosystem", new Module("partner_ecosystem", 89, List.of(s("registered"), s("reviewed"), s("enabled"), s("suspended"))));
        MODULES = java.util.Collections.unmodifiableMap(m);
    }

    public static Module moduleOf(String key) {
        Module m = MODULES.get(key);
        if (m == null) throw new IllegalArgumentException("unknown module");
        return m;
    }

    public static final Set<String> FIELD_TYPES = Set.of("text", "number", "date", "boolean", "choice");
    private static final Pattern CODE = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,59}$");
    private static final Pattern FIELD_NAME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]{0,39}$");

    /** A form field the clinic defines for a record type (blueprint lists none; D600). */
    public record FieldDef(String name, String type, boolean required, List<String> choices) {
        public FieldDef {
            if (name == null || !FIELD_NAME.matcher(name).matches()) throw new RegisterValidationException("invalid field name");
            if (type == null || !FIELD_TYPES.contains(type)) throw new RegisterValidationException("field type must be one of " + new java.util.TreeSet<>(FIELD_TYPES));
            choices = choices == null ? List.of() : List.copyOf(choices);
            if (type.equals("choice") && choices.isEmpty()) throw new RegisterValidationException("a choice field needs choices");
            if (!type.equals("choice") && !choices.isEmpty()) throw new RegisterValidationException("only a choice field has choices");
        }
    }

    /** A clinic-defined record type of one module. {@code flow} is an ordered subset of the module's states; min/max are optional limits on a record's quantity (null = none). */
    public record CatalogueItem(String id, String module, String code, String name, boolean active, List<String> flow, List<FieldDef> fields, BigDecimal minValue, BigDecimal maxValue,
                                boolean requiresReleaseCheck, String createdByActor, Instant createdAt, Instant updatedAt, long version) {
        public CatalogueItem {
            Module m = moduleOf(module);
            if (code == null || !CODE.matcher(code).matches()) throw new RegisterValidationException("code must be lowercase letters, digits, - or _ (max 60)");
            if (name == null || name.isBlank() || name.length() > 200) throw new RegisterValidationException("name is required (max 200)");
            flow = flow == null || flow.isEmpty() ? m.stateNames() : List.copyOf(flow);
            int last = -1;
            List<String> vocab = m.stateNames();
            for (String f : flow) {
                int i = vocab.indexOf(f);
                if (i < 0) throw new RegisterValidationException("unknown state '" + f + "' for this module");
                if (i <= last) throw new RegisterValidationException("flow must list states in the blueprint order, without repeats");
                last = i;
            }
            fields = fields == null ? List.of() : List.copyOf(fields);
            if (fields.size() > 50) throw new RegisterValidationException("at most 50 fields");
            if (fields.stream().map(FieldDef::name).distinct().count() != fields.size()) throw new RegisterValidationException("duplicate field name");
            if (minValue != null && maxValue != null && minValue.compareTo(maxValue) > 0) throw new RegisterValidationException("minValue must not exceed maxValue");
        }

        public String initialStatus() { return flow.get(0); }
        public String finalStatus() { return flow.get(flow.size() - 1); }
    }

    /** A register record. {@code flagged} = its quantity is outside the limits configured on its type (a flag, never a clinical judgement). */
    public record RegisterRecord(String id, String facilityId, String module, String kind, String status, String title, String subjectRef, Instant occurredAt, BigDecimal quantity, String unit,
                         Map<String, Object> payload, boolean flagged, String linkedRecordId, String createdByActor, Instant createdAt, Instant updatedAt, long version) {
        public RegisterRecord {
            moduleOf(module);
            if (title == null || title.isBlank() || title.length() > 300) throw new RegisterValidationException("title is required (max 300)");
            if (subjectRef != null && subjectRef.length() > 200) throw new RegisterValidationException("subjectRef too long (max 200)");
            if (unit != null && unit.length() > 30) throw new RegisterValidationException("unit too long (max 30)");
            if (quantity != null && (unit == null || unit.isBlank())) throw new RegisterValidationException("a quantity needs its unit");
            if (occurredAt == null) throw new RegisterValidationException("occurredAt is required");
            payload = payload == null ? Map.of() : payload;
        }
    }

    public record StatusEvent(String id, String recordId, String fromStatus, String toStatus, Instant at, String actor, String note) {}

    /** True when the quantity breaches a configured limit (no limit configured = never). */
    public static boolean outOfRange(CatalogueItem item, BigDecimal quantity) {
        if (quantity == null) return false;
        return (item.minValue() != null && quantity.compareTo(item.minValue()) < 0) || (item.maxValue() != null && quantity.compareTo(item.maxValue()) > 0);
    }

    /** Validates a payload against the clinic's field definitions: unknown fields, wrong types, missing required fields and bad choices are refused. */
    public static void validatePayload(CatalogueItem item, Map<String, Object> payload) {
        Map<String, Object> p = payload == null ? Map.of() : payload;
        Map<String, FieldDef> defs = new LinkedHashMap<>();
        item.fields().forEach(f -> defs.put(f.name(), f));
        for (String k : p.keySet()) if (!defs.containsKey(k)) throw new RegisterValidationException("unknown field '" + k + "' for record type " + item.code());
        for (FieldDef d : defs.values()) {
            Object v = p.get(d.name());
            if (v == null) {
                if (d.required()) throw new RegisterValidationException("field '" + d.name() + "' is required");
                continue;
            }
            boolean ok = switch (d.type()) {
                case "text" -> v instanceof String t && t.length() <= 2000;
                case "number" -> v instanceof Number;
                case "boolean" -> v instanceof Boolean;
                case "date" -> v instanceof String t && validDate(t);
                case "choice" -> v instanceof String t && d.choices().contains(t);
                default -> false;
            };
            if (!ok) throw new RegisterValidationException("field '" + d.name() + "' is not a valid " + d.type());
        }
    }

    private static boolean validDate(String s) {
        try { java.time.LocalDate.parse(s); return true; } catch (java.time.format.DateTimeParseException e) { return false; }
    }

    /** The next status allowed from {@code from} to {@code to} inside the type's flow: any later state whose skipped states are all optional. */
    public static void checkTransition(Module m, CatalogueItem item, String from, String to) {
        List<String> flow = item.flow();
        int a = flow.indexOf(from), b = flow.indexOf(to);
        if (b < 0) throw new RegisterValidationException("'" + to + "' is not a state of this record type's flow");
        if (a < 0 || b <= a) throw new RegisterValidationException("cannot move from '" + from + "' to '" + to + "'");
        List<String> skipped = new ArrayList<>(flow.subList(a + 1, b));
        for (String sk : skipped) if (!m.isOptional(sk)) throw new RegisterValidationException("state '" + sk + "' cannot be skipped");
    }
}
