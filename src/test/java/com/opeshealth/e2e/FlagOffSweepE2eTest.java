package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/**
 * Scenario 7: for EVERY operation in openapi/opes-v1.json that belongs to a flag-gated module, a tenant with that module flag OFF gets 404 from the real
 * application (real security, real database). A route added to a module without the flag gate, or a spec operation that no controller implements,
 * fails the build here. The flag-free platform surface (sync, roles, api-flags) is excluded by name and listed.
 */
class FlagOffSweepE2eTest extends E2eBase {
    // W1/W4: the trial gates are default OFF per tenant; this test exercises flag and importer behaviour, not the gates. Enabled for this class only and removed afterwards
    // (the database is shared across test classes; ClinicalGatesE2eTest asserts tenant B has every gate OFF).
    @org.junit.jupiter.api.BeforeAll static void gatesOnForB() { enableClinicalGates(B); }
    @org.junit.jupiter.api.AfterAll static void gatesOffForB() { OWNER.update("delete from platform.clinical_gate where tenant_id = ?", B); }
    /** Platform operations that carry their own flag; everything else under /platform has none. */
    private static String flagOf(String path, JsonNode op) {
        String tag = op.get("tags").get(0).asString();
        if ("telehealth".equals(tag)) return "api.video_consultation";   // module 47: the telehealth tag is gated by api.video_consultation (VideoConsultService.FLAG)
        if (!"platform".equals(tag)) return "api." + tag;
        if (path.startsWith("/api/v1/platform/webhooks")) return "api.webhooks";
        if (path.startsWith("/api/v1/platform/api-clients") || path.startsWith("/api/v1/platform/api-keys") || path.startsWith("/api/v1/platform/api-usage")) return "api.keys";
        return null;   // sync, roles, api-flags: no per-tenant module flag
    }

    private static JsonNode resolve(JsonNode spec, JsonNode param) {
        if (param.has("$ref")) {
            String ref = param.get("$ref").asString();
            return spec.at("/" + ref.substring(2));
        }
        return param;
    }

    /** A body that binds: every property of the operation's schema filled with a type-correct placeholder (first enum value, 1, false, "x", [], nested objects). */
    private static JsonNode sample(JsonNode spec, JsonNode schema, int depth) {
        var f = JSON.getNodeFactory();
        if (schema == null || schema.isMissingNode()) return f.objectNode();
        if (schema.has("$ref")) return sample(spec, spec.at("/" + schema.get("$ref").asString().substring(2)), depth);
        if (schema.has("enum")) return schema.get("enum").get(0);
        if (schema.has("allOf")) return sample(spec, schema.get("allOf").get(0), depth);
        if (schema.has("oneOf")) return sample(spec, schema.get("oneOf").get(0), depth);
        if (schema.has("anyOf")) {
            for (JsonNode alt : schema.get("anyOf")) if (!"null".equals(alt.path("type").asString(""))) return sample(spec, alt, depth);
            return f.nullNode();
        }
        JsonNode t = schema.path("type");
        String type = "object";
        if (t.isArray()) { for (JsonNode x : t) if (!"null".equals(x.asString())) { type = x.asString(); break; } }
        else if (t.isString()) type = t.asString();
        switch (type) {
            case "integer": return f.numberNode(Math.max(1, schema.path("minimum").asInt(1)));
            case "number": return f.numberNode(Math.max(1, schema.path("minimum").asInt(1)));
            case "boolean": return f.booleanNode(false);
            case "string":
                return f.stringNode(switch (schema.path("format").asString("")) {
                    case "date-time" -> "2030-01-01T00:00:00Z";
                    case "date" -> "2030-01-01";
                    case "uuid" -> "00000000-0000-0000-0000-000000000000";
                    default -> "x";
                });
            case "array": return f.arrayNode();
            default:
                var o = f.objectNode();
                if (depth < 3 && schema.has("properties")) for (var e : schema.get("properties").properties()) o.set(e.getKey(), sample(spec, e.getValue(), depth + 1));
                return o;
        }
    }

    /** Operations the spec declares but no controller implements: they must stay plain 404s for everyone. None today (the research export-jobs placeholder was removed from the spec, D235). */
    private static boolean specOnly(String path) { return false; }

    @Test
    void everyFlagGatedOperationIs404ForATenantWithTheFlagOff() throws Exception {
        JsonNode spec = JSON.readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Map<String, String> failures = new TreeMap<>();
        List<String> swept = new ArrayList<>();
        int n = 0;
        for (var path : spec.get("paths").properties()) {
            for (var opEntry : path.getValue().properties()) {
                String method = opEntry.getKey();
                if (!List.of("get", "post", "put", "patch", "delete").contains(method)) continue;
                JsonNode op = opEntry.getValue();
                String flag = flagOf(path.getKey(), op);
                if (flag == null) continue;
                assertThat(MODULE_FLAGS).as("flag " + flag + " of " + method + " " + path.getKey() + " must be one the sweep tenant A enables").contains(flag);
                String url = path.getKey().replaceAll("\\{[^}]+}", "00000000-0000-0000-0000-000000000000");
                MockHttpServletRequestBuilder r = MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method.toUpperCase()), url);
                if (op.has("parameters")) {
                    for (JsonNode raw : op.get("parameters")) {
                        JsonNode p = resolve(spec, raw);
                        if ("query".equals(p.path("in").asString("")) && p.path("required").asBoolean(false)) r.param(p.get("name").asString(), "x");
                    }
                }
                r.header("Idempotency-Key", "sweep-" + (n++)).header("If-Match", "1");
                String sent = "";
                if (op.has("requestBody")) {
                    sent = JSON.writeValueAsString(sample(spec, op.at("/requestBody/content/application~1json/schema"), 0));
                    r.contentType(MediaType.APPLICATION_JSON).content(sent);
                }
                r.with(login(B, "admin"));
                var mr = mvc.perform(r).andReturn();
                MockHttpServletResponse res = mr.getResponse();
                swept.add(method.toUpperCase() + " " + path.getKey());
                if (res.getStatus() != 404) failures.put(method.toUpperCase() + " " + path.getKey(), res.getStatus() + " " + res.getContentAsString() + " body=" + sent + " ex=" + mr.getResolvedException());
                else if (!specOnly(path.getKey()) && !res.getContentAsString().contains("not enabled")) failures.put(method.toUpperCase() + " " + path.getKey(), "404 without the flag-off problem (route missing?): " + res.getContentAsString());
            }
        }
        assertThat(swept.size()).as("operations swept").isGreaterThan(150);
        assertThat(failures).as("operations that are not 404 'module API not enabled' for a tenant with the flag OFF").isEmpty();
    }
}
