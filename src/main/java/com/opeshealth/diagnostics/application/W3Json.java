package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.domain.LabOrder;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** Result lines as stored in {@code diagnostics.lab_result_version.results}. */
public final class W3Json {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private W3Json() {}

    public static String results(List<LabOrder.Result> rs) {
        ArrayNode a = JSON.createArrayNode();
        for (var r : rs) {
            var o = a.addObject();
            o.put("parameter", r.parameter());
            o.put("value", r.value());
            o.put("unit", r.unit());
            o.put("referenceRange", r.referenceRange());
            if (r.flag() == null) o.putNull("flag"); else o.put("flag", r.flag().db());
        }
        return a.toString();
    }

    public static List<LabOrder.Result> results(String json) {
        List<LabOrder.Result> out = new ArrayList<>();
        JsonNode a = JSON.readTree(json);
        for (JsonNode n : a) {
            JsonNode f = n.get("flag");
            out.add(new LabOrder.Result(n.get("parameter").asString(), n.get("value").asString(), n.get("unit").asString(), n.get("referenceRange").asString(),
                    f == null || f.isNull() ? null : LabOrder.Flag.fromDb(f.asString())));
        }
        return out;
    }
}
