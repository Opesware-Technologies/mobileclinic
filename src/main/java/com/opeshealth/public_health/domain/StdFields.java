package com.opeshealth.public_health.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Field extraction/validation helpers for the published-standard registers. Messages name the field only, never the value (no patient data in errors). */
public final class StdFields {
    private StdFields() {}

    public static final class Invalid extends RuntimeException {
        public Invalid(String m) { super(m); }
    }

    public static String str(Map<String, Object> m, String k, int max, boolean required) {
        Object v = m.get(k);
        String t = v == null ? "" : String.valueOf(v).trim();
        if (t.isEmpty()) { if (required) throw new Invalid(k + " is required"); return null; }
        if (t.length() > max) throw new Invalid(k + " is too long");
        return t;
    }

    public static String oneOf(Map<String, Object> m, String k, Set<String> allowed, boolean required) {
        String t = str(m, k, 60, required);
        if (t == null) return null;
        if (!allowed.contains(t)) throw new Invalid(k + " must be one of " + new java.util.TreeSet<>(allowed));
        return t;
    }

    public static LocalDate date(Map<String, Object> m, String k, boolean required) {
        String t = str(m, k, 10, required);
        if (t == null) return null;
        try { return LocalDate.parse(t); } catch (RuntimeException e) { throw new Invalid(k + " must be an ISO date (yyyy-MM-dd)"); }
    }

    public static BigDecimal dec(Map<String, Object> m, String k, double min, double max, boolean required) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) { if (required) throw new Invalid(k + " is required"); return null; }
        BigDecimal d;
        try { d = new BigDecimal(String.valueOf(v).trim()); } catch (RuntimeException e) { throw new Invalid(k + " must be a number"); }
        if (d.doubleValue() < min || d.doubleValue() > max) throw new Invalid(k + " is out of range");
        return d;
    }

    public static Integer integer(Map<String, Object> m, String k, int min, int max, boolean required) {
        BigDecimal d = dec(m, k, min, max, required);
        if (d == null) return null;
        if (d.stripTrailingZeros().scale() > 0) throw new Invalid(k + " must be a whole number");
        return d.intValueExact();
    }

    public static Boolean bool(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        throw new Invalid(k + " must be true or false");
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        if (v instanceof Map<?, ?> x) return (Map<String, Object>) x;
        throw new Invalid(k + " must be an object");
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Map<String, Object> m, String k, int max) {
        Object v = m.get(k);
        if (v == null) return List.of();
        if (!(v instanceof List<?> l)) throw new Invalid(k + " must be a list");
        if (l.size() > max) throw new Invalid(k + " has too many entries");
        return new ArrayList<>((List<Object>) l);
    }

    public static List<String> enumList(Map<String, Object> m, String k, Set<String> allowed) {
        List<String> out = new ArrayList<>();
        for (Object o : list(m, k, 50)) {
            String s = String.valueOf(o);
            if (!allowed.contains(s)) throw new Invalid(k + " contains a value outside " + new java.util.TreeSet<>(allowed));
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    public static Map<String, Object> copy(Map<String, Object> m) { return new LinkedHashMap<>(m == null ? Map.of() : m); }

    /** The outcome of validating one record: normalised data plus the columns that are indexed. */
    public record Validated(String code, LocalDate eventDate, String classification, String status, Map<String, Object> data) {}
}
