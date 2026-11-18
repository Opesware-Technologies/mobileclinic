package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** W4 (D1105-D1109): the sensitive-read audit and the online-only HIV entity, on real PostgreSQL as the NOBYPASSRLS role. Synthetic data only. */
class SensitiveReadAuditE2eTest extends E2eBase {
    static final String T1 = "ten_sr1", T2 = "ten_sr2";

    static {
        for (String t : List.of(T1, T2)) {
            OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, ?) on conflict do nothing", t, "Tenant " + t);
            for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true) on conflict (tenant_id, flag) do update set enabled = true", t, f);
            enableClinicalGates(t);   // W4: hiv_programme and pregnancy_programme trial gates are default OFF; this test exercises the read audit, not the gates
        }
    }

    private String patient(org.springframework.test.web.servlet.request.RequestPostProcessor admin, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"Test Person\",\"age\":30,\"gender\":\"female\",\"phone\":\"+237600000404\",\"village\":\"V\",\"preferredLanguage\":\"fr\"}", key)
                .andExpect(status().isCreated())).get("id").asString();
    }

    @Test
    void hivAndPregnancyReadsAreAuditedAndHivNeverSyncsOffline() throws Exception {
        var admin = login(T1, "admin");
        var clin = login(T1, "clinician");
        String pid = patient(admin, "sr-p1");
        String hiv = json(post("/api/v1/specialties/hiv-program-records", clin, "{\"patientId\":\"" + pid + "\",\"enrollmentDate\":\"2026-01-05\",\"regimen\":\"TEST-REGIMEN\",\"status\":\"active\"}", "sr-hiv1").andExpect(status().isCreated())).get("id").asString();
        String preg = json(post("/api/v1/specialties/pregnancy-records", clin, "{\"patientId\":\"" + pid + "\",\"expectedDeliveryDate\":\"2026-09-01\",\"gravidity\":1,\"parity\":0,\"status\":\"active\"}", "sr-preg1").andExpect(status().isCreated())).get("id").asString();
        assertThat(owned("select count(*) from platform.sensitive_read_log where tenant_id = ?", T1)).isZero();    // creating is not a read

        get("/api/v1/specialties/hiv-program-records/" + hiv, clin).andExpect(status().isOk());
        get("/api/v1/specialties/hiv-program-records", clin).andExpect(status().isOk());
        get("/api/v1/specialties/pregnancy-records/" + preg, clin).andExpect(status().isOk());

        JsonNode log = json(get("/api/v1/platform/sensitive-reads?patientId=" + pid, admin).andExpect(status().isOk()));
        assertThat(log.get("items")).hasSize(3);
        assertThat(log.get("items").get(0).get("actorId").asString()).isEqualTo("u-clinician-" + T1);
        assertThat(log.toString()).contains("\"category\":\"hiv\"").contains("\"category\":\"pregnancy\"").contains(hiv).contains(preg).contains("\"access\":\"list\"").contains("\"access\":\"view\"");
        get("/api/v1/platform/sensitive-reads", clin).andExpect(status().isForbidden());                 // role first
        assertThat(json(get("/api/v1/platform/sensitive-reads", login(T2, "admin"))).get("items")).isEmpty();   // another tenant sees nothing

        // categories are data: an extra record kind is audited once configured; the built-in kinds cannot be switched off
        send("PUT", "/api/v1/platform/sensitive-categories", clin, "{\"recordKind\":\"x_kind\",\"category\":\"mental_health\",\"enabled\":true}", "sr-c0").andExpect(status().isForbidden());
        send("PUT", "/api/v1/platform/sensitive-categories", admin, "{\"recordKind\":\"x_kind\",\"category\":\"mental_health\",\"enabled\":true}", null).andExpect(status().isBadRequest());
        send("PUT", "/api/v1/platform/sensitive-categories", admin, "{\"recordKind\":\"x_kind\",\"category\":\"mental_health\",\"enabled\":true}", "sr-c1").andExpect(status().isOk());
        send("PUT", "/api/v1/platform/sensitive-categories", admin, "{\"recordKind\":\"x_kind\",\"category\":\"mental_health\",\"enabled\":true}", "sr-c1").andExpect(status().isOk());   // replay
        send("PUT", "/api/v1/platform/sensitive-categories", admin, "{\"recordKind\":\"x_kind\",\"category\":\"other\",\"enabled\":true}", "sr-c1").andExpect(status().isConflict());
        send("PUT", "/api/v1/platform/sensitive-categories", admin, "{\"recordKind\":\"hiv_program_record\",\"category\":\"hiv\",\"enabled\":false}", "sr-c2").andExpect(status().isBadRequest());
        assertThat(json(get("/api/v1/platform/sensitive-categories", admin)).get("categories")).hasSize(1);

        // the log is append-only for the application role
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> OWNER.getDataSource().getConnection().createStatement().execute("set role opes_app; delete from platform.sensitive_read_log")).isInstanceOf(Exception.class);

        // HIV is online-only: a push is refused, a pull never returns it
        String push = "{\"changes\":[{\"opId\":\"sr-op1\",\"entity\":\"hiv_program_record\",\"recordId\":\"sr-r1\",\"facilityId\":\"fac_a\",\"baseVersion\":0,\"action\":\"UPSERT\",\"payload\":{\"patientId\":\"" + pid + "\"}}]}";
        assertThat(json(post("/api/v1/sync/push", clin, push, null)).get(0).get("status").asString()).isEqualTo("REJECTED");
        OWNER.update("insert into platform.sync_records (tenant_id, facility_id, entity, record_id, version, payload, deleted) values (?, 'fac_a', 'hiv_program_record', 'sr-r2', 1, '{}'::jsonb, false)", T1);
        assertThat(json(get("/api/v1/sync/pull?cursor=0", clin).andExpect(status().isOk())).toString()).doesNotContain("hiv_program_record");
    }
}
