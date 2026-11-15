package com.opeshealth.outpatient_clinical.api.flow;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Response mapping for the G1 flow controllers: records become JSON maps, enums their lowercase {@code db()} value, instants ISO-8601 strings. */
final class FlowViews {
    private FlowViews() {}

    static Object of(Object o) {
        if (o == null || o instanceof String || o instanceof Number || o instanceof Boolean) return o;
        if (o instanceof Instant i) return i.toString();
        if (o instanceof Enum<?> e) return e.name().toLowerCase();
        if (o instanceof Iterable<?> it) { List<Object> l = new ArrayList<>(); for (Object x : it) l.add(of(x)); return l; }
        if (o instanceof Map<?, ?> m) { Map<String, Object> r = new LinkedHashMap<>(); m.forEach((k, v) -> r.put(String.valueOf(k), of(v))); return r; }
        if (o.getClass().isRecord()) {
            Map<String, Object> r = new LinkedHashMap<>();
            for (RecordComponent c : o.getClass().getRecordComponents()) {
                try { var acc = c.getAccessor(); acc.setAccessible(true); r.put(c.getName(), of(acc.invoke(o))); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
            return r;
        }
        return o;
    }
}
