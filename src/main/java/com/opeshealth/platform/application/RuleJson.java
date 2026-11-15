package com.opeshealth.platform.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Strict, path-reporting reader over a parsed JSON object (a {@code Map<String,Object>}), used by every rule family to turn the stored parameters into its typed
 * value object. Unknown keys, missing keys, wrong types and non-finite numbers are refused with the JSON path in the message, so a policy that is saved is a policy the
 * rule can run.
 */
public final class RuleJson {
    /** Thrown for any malformed policy parameters; the message names the offending path. */
    public static class ParamsException extends IllegalArgumentException {
        public ParamsException(String message) { super(message); }
    }

    private final Map<?, ?> map;
    private final String path;

    private RuleJson(Map<?, ?> map, String path) { this.map = map; this.path = path; }

    public static RuleJson root(Map<String, Object> params) {
        if (params == null) throw new ParamsException("params: an object is required");
        return new RuleJson(params, "params");
    }

    private String at(String key) { return path + "." + key; }

    /** Refuses keys that are not in {@code allowed}. */
    public RuleJson only(String... allowed) {
        Set<String> ok = Set.of(allowed);
        for (Object k : map.keySet()) if (!ok.contains(String.valueOf(k))) throw new ParamsException(at(String.valueOf(k)) + ": unknown field");
        return this;
    }

    private Object req(String key) {
        Object v = map.get(key);
        if (v == null) throw new ParamsException(at(key) + ": required");
        return v;
    }

    public boolean has(String key) { return map.get(key) != null; }

    public String str(String key) {
        Object v = req(key);
        if (!(v instanceof String s)) throw new ParamsException(at(key) + ": must be text");
        if (s.length() > 2000) throw new ParamsException(at(key) + ": too long (max 2000)");
        return s;
    }

    public String strOrNull(String key) { return has(key) ? str(key) : null; }

    public double num(String key) {
        Object v = req(key);
        if (!(v instanceof Number n)) throw new ParamsException(at(key) + ": must be a number");
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) throw new ParamsException(at(key) + ": must be a finite number");
        return d;
    }

    public Double numOrNull(String key) { return has(key) ? num(key) : null; }

    public int integer(String key) {
        double d = num(key);
        if (d != Math.rint(d) || Math.abs(d) > 1_000_000_000d) throw new ParamsException(at(key) + ": must be a whole number");
        return (int) d;
    }

    public Boolean boolOrNull(String key) { return has(key) ? bool(key) : null; }

    public Integer integerOrNull(String key) { return has(key) ? integer(key) : null; }

    /** Names of the keys present, in order (for objects keyed by an enum name). */
    public java.util.List<String> keys() { return map.keySet().stream().map(String::valueOf).toList(); }

    public boolean bool(String key) {
        Object v = req(key);
        if (!(v instanceof Boolean b)) throw new ParamsException(at(key) + ": must be true or false");
        return b;
    }

    public RuleJson obj(String key) {
        Object v = req(key);
        if (!(v instanceof Map<?, ?> m)) throw new ParamsException(at(key) + ": must be an object");
        return new RuleJson(m, at(key));
    }

    public RuleJson objOrNull(String key) { return has(key) ? obj(key) : null; }

    public List<RuleJson> list(String key) {
        Object v = req(key);
        if (!(v instanceof List<?> l)) throw new ParamsException(at(key) + ": must be a list");
        if (l.size() > 200) throw new ParamsException(at(key) + ": too many entries (max 200)");
        List<RuleJson> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            if (!(l.get(i) instanceof Map<?, ?> m)) throw new ParamsException(at(key) + "[" + i + "]: must be an object");
            out.add(new RuleJson(m, at(key) + "[" + i + "]"));
        }
        return out;
    }

    public String path() { return path; }

    /** A small ordered-object builder so families can render their defaults/parameters as a plain JSON-compatible map. */
    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** A number rendered without a pointless ".0" (200 not 200.0) so a rendered default reads like the value an admin would type. */
    public static Object n(double d) { return d == Math.rint(d) && Math.abs(d) < 1e15 ? (Object) (long) d : (Object) d; }

    /** Parses an enum constant by its exact name. */
    public <E extends Enum<E>> E enumOf(String key, Class<E> type) {
        String s = str(key);
        try {
            return Enum.valueOf(type, s);
        } catch (IllegalArgumentException e) {
            throw new ParamsException(at(key) + ": must be one of " + java.util.Arrays.toString(type.getEnumConstants()));
        }
    }

    public <E extends Enum<E>> E enumOrNull(String key, Class<E> type) { return has(key) ? enumOf(key, type) : null; }
}
