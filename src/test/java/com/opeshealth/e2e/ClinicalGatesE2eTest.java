package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * W1 over real HTTP, real security chain, PostgreSQL as the NOBYPASSRLS role, in a tenant of its own (ten_gate) whose module flags are ON but whose clinical gates are all OFF (the default):
 * every gated rule answers an RFC 9457 problem FEATURE_NOT_ENABLED (never a silent default value) and stores nothing; a clinician cannot turn a gate ON; an admin does it with a sign-off reference
 * and a policy version; only then the rule runs, and only the gate that was turned on. Another tenant is not affected. All data is synthetic.
 */
class ClinicalGatesE2eTest extends E2eBase {
    static final String T = "ten_gate";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_gate', 'Tenant Gate') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_gate', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor admin = login(T, "admin");
    private final RequestPostProcessor clinician = login(T, "clinician");

    private String patient() throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"Gate Patient\",\"age\":40,\"gender\":\"female\",\"phone\":\"+237600000777\",\"village\":\"V\",\"preferredLanguage\":\"fr\"}", "gate-p")
                .andExpect(status().isCreated())).get("id").asString();
    }

    private static final String ALERT = "{\"vitals\":{\"spO2Percent\":85},\"age\":30}";
    private static final String NEWS2 = "{\"ageYears\":40,\"respiratoryRate\":25,\"spo2Pct\":98,\"spo2Scale\":\"SCALE_1\",\"onSupplementalO2\":false,\"systolicBp\":120,\"heartRate\":70,\"temperatureCelsius\":36.8,\"avpu\":\"A\",\"pregnancyStatus\":\"NOT_PREGNANT\"}";
    private static final String DOSE = "{\"weightKg\":12,\"mgPerKg\":15,\"concentrationMgPerMl\":24}";
    private static final String SUGGEST = "{\"drugId\":\"d1\",\"weightKg\":70,\"ageYears\":40,\"form\":\"tablet\",\"unit\":\"strips\",\"freqTds\":\"3 times a day\",\"contraindicatedChild\":\"not for children\"}";

    private void assertFeatureOff(org.springframework.test.web.servlet.ResultActions r, String gate) throws Exception {
        r.andExpect(status().isForbidden());
        JsonNode p = json(r);
        assertThat(p.get("title").asString()).isEqualTo("FEATURE_NOT_ENABLED");
        assertThat(p.get("code").asString()).isEqualTo("FEATURE_NOT_ENABLED");
        assertThat(p.get("gate").asString()).isEqualTo(gate);
        assertThat(p.get("type").asString()).endsWith("/feature-not-enabled");
    }

    @Test
    void everyGateIsOffByDefaultRefusesWithAProblemAndOnlyASignedAdminTurnsItOn() throws Exception {
        String pid = patient();
        String triage = "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}";
        // the UI can read the state: five gates, all OFF
        JsonNode gates = json(get("/api/v1/platform/clinical-gates", clinician).andExpect(status().isOk())).get("gates");
        assertThat(gates).hasSize(com.opeshealth.platform.domain.ClinicalGate.values().length);
        for (JsonNode g : gates) { assertThat(g.get("enabled").asBoolean()).isFalse(); assertThat(g.get("version").asLong()).isZero(); }
        // every gated rule refuses, and nothing was stored
        assertFeatureOff(post("/api/v1/outpatient-clinical/preconsults", clinician, triage, "g-tri-0"), "triage_scoring");
        assertThat(owned("select count(*) from outpatient_clinical.preconsult where tenant_id = ?", T)).isZero();
        assertFeatureOff(post("/api/v1/outpatient-clinical/decision-support/alerts", clinician, ALERT, null), "decision_support_alerts");
        assertFeatureOff(post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2, null), "news2_scoring");
        assertFeatureOff(post("/api/v1/orders-medication/dosing/suggestions", clinician, SUGGEST, null), "dosing_suggestions");
        assertFeatureOff(post("/api/v1/orders-medication/dosing/paediatric-doses", clinician, DOSE, null), "paediatric_auto_dose");
        // a clinician cannot turn a gate ON (403, role before body), and ON without a sign-off reference is refused
        sendMatch("PUT", "/api/v1/platform/clinical-gates", clinician, "{\"gate\":\"triage_scoring\",\"enabled\":true,\"signoffReference\":\"S\",\"policyVersion\":\"p\"}", "g-c-0", 0).andExpect(status().isForbidden());
        sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"triage_scoring\",\"enabled\":true}", "g-a-0", 0).andExpect(status().isBadRequest());
        assertFeatureOff(post("/api/v1/outpatient-clinical/preconsults", clinician, triage, "g-tri-1"), "triage_scoring");
        // the admin signs: triage turns ON (with the reference and policy version), alerts stay OFF
        JsonNode on = json(sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"triage_scoring\",\"enabled\":true,\"signoffReference\":\"SIGNED 2026-11-15 clinical lead\",\"policyVersion\":\"policy-1\"}", "g-a-1", 0)
                .andExpect(status().isOk()));
        assertThat(on.get("enabled").asBoolean()).isTrue();
        assertThat(on.get("signoffReference").asString()).isEqualTo("SIGNED 2026-11-15 clinical lead");
        assertThat(on.get("policyVersion").asString()).isEqualTo("policy-1");
        assertThat(on.get("version").asLong()).isEqualTo(1);
        assertThat(json(sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"triage_scoring\",\"enabled\":true,\"signoffReference\":\"SIGNED 2026-11-15 clinical lead\",\"policyVersion\":\"policy-1\"}", "g-a-1", 0)
                .andExpect(status().isOk())).get("version").asLong()).isEqualTo(1);                                                  // idempotent replay
        sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"triage_scoring\",\"enabled\":false}", "g-a-2", 0).andExpect(status().isPreconditionFailed());   // stale If-Match
        JsonNode out = json(post("/api/v1/outpatient-clinical/preconsults", clinician, triage, "g-tri-2").andExpect(status().isCreated()));
        assertThat(out.at("/score/acuity").asString()).isEqualTo("urgent");
        assertThat(out.get("alertsEnabled").asBoolean()).isFalse();
        assertThat(out.get("alerts")).isEmpty();                                                                                      // alerts did not run: their gate is still OFF
        assertFeatureOff(post("/api/v1/outpatient-clinical/decision-support/alerts", clinician, ALERT, null), "decision_support_alerts");
        // the history and the audit trail record who, when, from/to and the reference
        JsonNode hist = json(get("/api/v1/platform/clinical-gates/history", admin).andExpect(status().isOk())).get("items");
        assertThat(hist).hasSize(1);
        assertThat(hist.get(0).get("toEnabled").asBoolean()).isTrue();
        assertThat(hist.get(0).get("changedBy").asString()).isEqualTo("u-admin-" + T);
        get("/api/v1/platform/clinical-gates/history", clinician).andExpect(status().isForbidden());
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'UPDATE_SYSTEM_CONFIG' and entity_id = 'triage_scoring' and details like '%SIGNED 2026-11-15 clinical lead%' and details like '%policy-1%'", T)).isEqualTo(1);
        // turn on alerts and NEWS2: the rules now run (red score: one parameter alone scores 3)
        sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"decision_support_alerts\",\"enabled\":true,\"signoffReference\":\"S-2\",\"policyVersion\":\"p-2\"}", "g-a-3", 0).andExpect(status().isOk());
        sendMatch("PUT", "/api/v1/platform/clinical-gates", admin, "{\"gate\":\"news2_scoring\",\"enabled\":true,\"signoffReference\":\"S-3\",\"policyVersion\":\"p-3\"}", "g-a-4", 0).andExpect(status().isOk());
        JsonNode alerts = json(post("/api/v1/outpatient-clinical/decision-support/alerts", clinician, ALERT, null).andExpect(status().isOk())).get("alerts");
        assertThat(alerts.get(0).get("type").asString()).isEqualTo("hypoxia");
        assertThat(alerts.get(0).get("notice").asString()).startsWith("Clinician review required");
        post("/api/v1/outpatient-clinical/decision-support/alerts", clinician, "{\"vitals\":{\"spO2Percent\":85}}", null).andExpect(status().isBadRequest());   // the age is never assumed
        JsonNode n2 = json(post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2, null).andExpect(status().isOk()));
        assertThat(n2.get("score").asInt()).isEqualTo(3);
        assertThat(n2.get("singleParameterRed").asBoolean()).isTrue();
        assertThat(n2.get("triggerCode").asString()).isEqualTo("RED_SINGLE_PARAMETER");
        assertThat(n2.get("responseConfigured").asBoolean()).isFalse();                                                              // UNSET until the clinical lead fills it
        post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2.replace("\"ageYears\":40", "\"ageYears\":9"), null).andExpect(status().isBadRequest());             // adults only
        post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2.replace("NOT_PREGNANT", "PREGNANT"), null).andExpect(status().isBadRequest());                         // pregnancy excluded
        post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2.replace(",\"pregnancyStatus\":\"NOT_PREGNANT\"", ""), null).andExpect(status().isBadRequest());        // never inferred
        post("/api/v1/inpatient-acute/news2/evaluations", clinician, NEWS2.replace("SCALE_1", "SCALE_2"), null).andExpect(status().isUnprocessableEntity());                      // scale 2 not configured
        // dosing stays OFF; another tenant is not affected by any of this
        assertFeatureOff(post("/api/v1/orders-medication/dosing/suggestions", clinician, SUGGEST, null), "dosing_suggestions");
        JsonNode other = json(get("/api/v1/platform/clinical-gates", login(A, "clinician")).andExpect(status().isOk())).get("gates");
        assertThat(other.get(0).get("enabled").asBoolean() || other.get(2).get("enabled").asBoolean()).as("tenant A turned its gates on in E2eBase, tenant gate's own switches are separate").isTrue();
        assertThat(json(get("/api/v1/platform/clinical-gates", login(B, "clinician")).andExpect(status().isOk())).get("gates").get(0).get("enabled").asBoolean()).isFalse();
    }
}
