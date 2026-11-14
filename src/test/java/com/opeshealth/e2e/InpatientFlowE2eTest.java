package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Scenario 2: admit -> nursing note -> discharge over HTTP; the bed is occupied exactly while the admission is open and stays consistent with the ward and the events. */
class InpatientFlowE2eTest extends E2eBase {
    private final RequestPostProcessor admin = login(A, "admin");
    private final RequestPostProcessor clinician = login(A, "clinician");

    private JsonNode bed(String id) throws Exception {
        for (JsonNode b : json(get("/api/v1/inpatient-acute/beds", clinician).andExpect(status().isOk())).get("items")) if (id.equals(b.get("id").asString())) return b;
        throw new AssertionError("bed not listed: " + id);
    }

    @Test
    void admitNoteDischargeKeepsBedOccupancyConsistent() throws Exception {
        String pid = json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"Synthetic Inpatient\",\"age\":50,\"gender\":\"male\",\"phone\":\"+237600000102\",\"village\":\"V\"}", "e2e-ip-pt").andExpect(status().isCreated())).get("id").asString();
        String pid2 = json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"Synthetic Second\",\"age\":51,\"gender\":\"male\",\"phone\":\"+237600000103\",\"village\":\"V\"}", "e2e-ip-pt2").andExpect(status().isCreated())).get("id").asString();
        String ward = json(post("/api/v1/inpatient-acute/wards", admin, "{\"facilityId\":\"fac_a\",\"name\":\"E2E Ward\",\"category\":\"general\",\"capacity\":2}", null).andExpect(status().isCreated())).get("id").asString();
        String bedId = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"E2E-01\"}", null).andExpect(status().isCreated())).get("id").asString();
        assertThat(bed(bedId).get("status").asString()).isEqualTo("available");

        JsonNode adm = json(post("/api/v1/inpatient-acute/admissions", clinician,
                "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bedId + "\",\"provisionalDiagnosis\":\"Malaria\"}", "e2e-adm-1").andExpect(status().isCreated()));
        String admId = adm.get("id").asString();
        assertThat(adm.get("status").asString()).isEqualTo("admitted");
        assertThat(bed(bedId).get("status").asString()).isEqualTo("occupied");
        assertThat(bed(bedId).get("currentAdmissionId").asString()).isEqualTo(admId);
        // the replay is the same admission, and the bed cannot be given to a second patient
        assertThat(json(post("/api/v1/inpatient-acute/admissions", clinician, "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bedId + "\",\"provisionalDiagnosis\":\"Malaria\"}", "e2e-adm-1")).get("id").asString()).isEqualTo(admId);
        int taken = post("/api/v1/inpatient-acute/admissions", clinician, "{\"patientId\":\"" + pid2 + "\",\"bedId\":\"" + bedId + "\",\"provisionalDiagnosis\":\"X\"}", "e2e-adm-2").andReturn().getResponse().getStatus();
        assertThat(taken).isIn(400, 409);
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = 'ten_a' and bed_id = ? and status = 'admitted'", bedId)).isEqualTo(1);
        post("/api/v1/inpatient-acute/beds/" + bedId + "/clean", clinician, null, null).andExpect(status().is4xxClientError());   // an occupied bed is not cleaned

        post("/api/v1/inpatient-acute/admissions/" + admId + "/nursing-notes", clinician, "{\"vitals\":{\"heartRate\":90},\"observation\":\"stable\",\"interventions\":\"fluids\"}", null).andExpect(status().isCreated());
        assertThat(json(get("/api/v1/inpatient-acute/admissions/" + admId + "/nursing-notes", clinician)).get("items")).hasSize(1);

        post("/api/v1/inpatient-acute/admissions/" + admId + "/discharge", clinician, "{\"summary\":\"well\"}", null).andExpect(status().isOk());
        assertThat(bed(bedId).get("status").asString()).isEqualTo("cleaning");
        assertThat(bed(bedId).get("currentAdmissionId").isNull()).isTrue();
        post("/api/v1/inpatient-acute/admissions/" + admId + "/discharge", clinician, "{\"summary\":\"again\"}", null).andExpect(status().is4xxClientError());   // not twice
        post("/api/v1/inpatient-acute/beds/" + bedId + "/clean", clinician, null, null).andExpect(status().isOk());
        assertThat(bed(bedId).get("status").asString()).isEqualTo("available");
        // the freed bed can be used again
        String nextAdmId = json(post("/api/v1/inpatient-acute/admissions", clinician, "{\"patientId\":\"" + pid2 + "\",\"bedId\":\"" + bedId + "\",\"provisionalDiagnosis\":\"Next\"}", "e2e-adm-3").andExpect(status().isCreated())).get("id").asString();
        assertThat(bed(bedId).get("status").asString()).isEqualTo("occupied");

        List<String> events = OWNER.queryForList("select event_type from platform.outbox_events where tenant_id = 'ten_a' and event_type like 'inpatient_acute.%' and aggregate_id in (?, ?)", String.class, admId, nextAdmId);   // only THIS test's admissions: other e2e classes share tenant ten_a and its outbox
        assertThat(events).containsExactlyInAnyOrder("inpatient_acute.admission.admitted", "inpatient_acute.admission.discharged", "inpatient_acute.admission.admitted");
        // tenant B sees nothing of it
        get("/api/v1/inpatient-acute/admissions/" + admId, login(B, "clinician")).andExpect(status().isNotFound());
        get("/api/v1/inpatient-acute/beds", login(B, "clinician")).andExpect(status().isNotFound());
    }
}
