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
    /** Platform operations that carry their own flag; everything else under /platform has none. */
    private static String flagOf(String path, JsonNode op) {
        String tag = op.get("tags").get(0).asString();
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
                if (op.has("requestBody")) r.contentType(MediaType.APPLICATION_JSON).content("{}");
                r.with(login(B, "admin"));
                MockHttpServletResponse res = mvc.perform(r).andReturn().getResponse();
                swept.add(method.toUpperCase() + " " + path.getKey());
                if (res.getStatus() != 404) failures.put(method.toUpperCase() + " " + path.getKey(), res.getStatus() + " " + res.getContentAsString());
                else if (!res.getContentAsString().contains("not enabled")) failures.put(method.toUpperCase() + " " + path.getKey(), "404 without the flag-off problem (route missing?): " + res.getContentAsString());
            }
        }
        assertThat(swept.size()).as("operations swept").isGreaterThan(150);
        assertThat(failures).as("operations that are not 404 'module API not enabled' for a tenant with the flag OFF").isEmpty();
    }
}
