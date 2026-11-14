package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Clinics configure their own medication / lab / imaging / service / bed catalogues and tariffs through the API; nothing is seeded; JSON and CSV import (D372). */
class CatalogueE2eTest extends E2eBase {
    static final String W = "ten_wf";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_wf', 'Tenant WF') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_wf', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor admin = login(W, "admin");
    private final RequestPostProcessor clinician = login(W, "clinician");

    @Test
    void createEditDeactivateImportIsolationAndFlags() throws Exception {
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where code like 'CAT-E2E%'")).isZero();   // nothing is seeded
        JsonNode item = json(post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"imaging\",\"code\":\"CAT-E2E-XR\",\"name\":\"Chest X-ray\",\"tariffCode\":\"T-X\"}", "cat-1").andExpect(status().isCreated()));
        assertThat(json(post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"imaging\",\"code\":\"CAT-E2E-XR\",\"name\":\"Chest X-ray\",\"tariffCode\":\"T-X\"}", "cat-1")).get("id").asString()).isEqualTo(item.get("id").asString());   // replay
        post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"imaging\",\"code\":\"cat-e2e-xr\",\"name\":\"dup\"}", "cat-dup").andExpect(status().isBadRequest());      // code unique per kind, case-insensitive
        post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"banana\",\"code\":\"X\",\"name\":\"n\"}", "cat-bad").andExpect(status().isBadRequest());
        post("/api/v1/revenue-cycle/catalogue-items", clinician, "{\"kind\":\"bed\",\"code\":\"CAT-E2E-B\",\"name\":\"n\"}", "cat-role").andExpect(status().isForbidden());           // write = admin
        assertThat(json(get("/api/v1/revenue-cycle/catalogue-items?kind=imaging", clinician).andExpect(status().isOk())).get("items").size()).isGreaterThanOrEqualTo(1);

        String id = item.get("id").asString();
        JsonNode up = json(send("PUT", "/api/v1/revenue-cycle/catalogue-items/" + id, admin, "{\"version\":1,\"name\":\"Chest X-ray PA\",\"active\":false}", null).andExpect(status().isOk()));
        assertThat(up.get("active").asBoolean()).isFalse();
        assertThat(up.get("version").asLong()).isEqualTo(2);
        send("PUT", "/api/v1/revenue-cycle/catalogue-items/" + id, admin, "{\"version\":1,\"name\":\"stale\"}", null).andExpect(status().isConflict());

        // JSON import: upsert by (kind, code); a second identical import changes nothing
        String body = "{\"items\":[{\"kind\":\"medication\",\"code\":\"CAT-E2E-M1\",\"name\":\"Synthetic drug\",\"tariffCode\":\"T-M\"},{\"kind\":\"lab_test\",\"code\":\"CAT-E2E-L1\",\"name\":\"Synthetic lab\"}]}";
        JsonNode r1 = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, body, null).andExpect(status().isOk()));
        assertThat(r1.get("created").asInt()).isEqualTo(2);
        JsonNode r2 = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, body, null).andExpect(status().isOk()));
        assertThat(r2.get("created").asInt()).isZero();
        assertThat(r2.get("unchanged").asInt()).isEqualTo(2);
        // CSV import (also the path for catalogue data exported from the TypeScript app), update by code
        JsonNode r3 = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"csv\":\"kind,code,name,tariffCode\\nmedication,CAT-E2E-M1,Renamed drug,T-M2\\nservice,CAT-E2E-S1,Dressing,\\n\"}", null).andExpect(status().isOk()));
        assertThat(r3.get("created").asInt()).isEqualTo(1);
        assertThat(r3.get("updated").asInt()).isEqualTo(1);
        // all-or-nothing: one bad row rejects the whole file
        int before = owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = 'ten_wf'");
        post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"items\":[{\"kind\":\"bed\",\"code\":\"CAT-E2E-OK\",\"name\":\"ok\"},{\"kind\":\"bed\",\"code\":\"\",\"name\":\"bad\"}]}", null).andExpect(status().isBadRequest());
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = 'ten_wf'")).isEqualTo(before);
        post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{}", null).andExpect(status().isBadRequest());

        // tenant B: flag OFF => 404; flag ON => RLS shows none of A's items
        RequestPostProcessor bAdmin = login(B, "admin");
        get("/api/v1/revenue-cycle/catalogue-items", bAdmin).andExpect(status().isNotFound());
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_b','api.revenue_cycle',true) on conflict (tenant_id, flag) do update set enabled = true");
        try {
            assertThat(json(get("/api/v1/revenue-cycle/catalogue-items", bAdmin).andExpect(status().isOk())).get("items")).isEmpty();
            get("/api/v1/revenue-cycle/catalogue-items/" + id, bAdmin).andExpect(status().isNotFound());
        } finally {
            OWNER.update("delete from platform.tenant_feature_flags where tenant_id = 'ten_b' and flag = 'api.revenue_cycle'");
        }
        // a deactivated catalogue item is not used for pricing; tariffs (own catalogue) are edited through the existing tariff API
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = 'ten_wf' and id = ? and active", id)).isZero();
    }
}
