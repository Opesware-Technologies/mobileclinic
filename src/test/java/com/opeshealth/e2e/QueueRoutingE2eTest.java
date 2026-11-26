package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * Journey step 2 over HTTP: check-in -> triage stop -> route to a consultation room found by its KIND (not its name) with a named clinician, every transition
 * guarded by If-Match; assignment is refused off a consultation/procedure point, for a non-staff subject and on a non-route action.
 */
class QueueRoutingE2eTest extends E2eBase {
    private static final String Q = "/api/v1/outpatient-clinical/patient-queue";
    private final RequestPostProcessor admin = login(A, "admin");
    private final RequestPostProcessor nurse = login(A, "triage_nurse");

    private JsonNode transition(String id, long version, String body) throws Exception {
        return json(sendMatch("POST", Q + "/tickets/" + id + "/transitions", nurse, body, null, version).andExpect(status().isOk()));
    }

    @Test
    void routesByKindToANamedClinicianWithIfMatch() throws Exception {
        OWNER.update("insert into platform.user_memberships (tenant_id, subject_id, display_name, facility_ids, login_roles, created_at, created_by, updated_at, updated_by) "
                + "values ('ten_a', 'qr-doc-1', 'Synthetic Doctor', '{fac_a}', '{clinician}', now(), 'test', now(), 'test') on conflict do nothing");
        JsonNode tri = json(post(Q + "/service-points", admin, "{\"code\":\"QR-TRI\",\"nameEn\":\"Front bench\",\"nameFr\":\"Banc\",\"kind\":\"triage\"}", "qr-sp-1").andExpect(status().isCreated()));
        assertThat(tri.get("kind").asString()).isEqualTo("triage");
        JsonNode room = json(post(Q + "/service-points", admin, "{\"code\":\"QR-R2\",\"nameEn\":\"Room 2\",\"nameFr\":\"Salle 2\",\"kind\":\"consultation\"}", "qr-sp-2").andExpect(status().isCreated()));
        post(Q + "/service-points", admin, "{\"code\":\"QR-PH\",\"nameEn\":\"Window\",\"nameFr\":\"Guichet\",\"kind\":\"pharmacy\"}", "qr-sp-3").andExpect(status().isCreated());
        post(Q + "/service-points", admin, "{\"code\":\"QR-BAD\",\"nameEn\":\"x\",\"nameFr\":\"x\",\"kind\":\"canteen\"}", "qr-sp-4").andExpect(status().isBadRequest());
        // kind can be set later; omitted kind on update keeps it
        JsonNode upd = json(sendMatch("PUT", Q + "/service-points/QR-R2", admin, "{\"nameEn\":\"Room 2B\",\"nameFr\":\"Salle 2B\"}", null, room.get("version").asLong()).andExpect(status().isOk()));
        assertThat(upd.get("kind").asString()).isEqualTo("consultation");

        String pid = json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"Synthetic Queue\",\"age\":40,\"gender\":\"male\",\"phone\":\"+237600000977\",\"village\":\"V\",\"preferredLanguage\":\"fr\"}", "qr-pt-1")
                .andExpect(status().isCreated())).get("id").asString();
        JsonNode t = json(post(Q + "/tickets", nurse, "{\"facilityId\":\"fac_a\",\"patientId\":\"" + pid + "\",\"servicePointCode\":\"QR-TRI\"}", "qr-tk-1").andExpect(status().isCreated()));
        String id = t.at("/ticket/id").asString();
        long v = t.at("/ticket/version").asLong();

        // assignment is only for ROUTE
        sendMatch("POST", Q + "/tickets/" + id + "/transitions", nurse, "{\"action\":\"call\",\"assignedClinicianId\":\"qr-doc-1\"}", null, v).andExpect(status().isBadRequest());
        v = transition(id, v, "{\"action\":\"call\"}").at("/ticket/version").asLong();
        // a stale If-Match is refused and changes nothing
        sendMatch("POST", Q + "/tickets/" + id + "/transitions", nurse, "{\"action\":\"serve\"}", null, v - 1).andExpect(r -> assertThat(r.getResponse().getStatus()).isIn(409, 412));
        v = transition(id, v, "{\"action\":\"serve\"}").at("/ticket/version").asLong();
        // refused: a clinician named for a pharmacy stop, or someone who is not staff of the facility
        sendMatch("POST", Q + "/tickets/" + id + "/transitions", nurse, "{\"action\":\"route\",\"servicePointCode\":\"QR-PH\",\"assignedClinicianId\":\"qr-doc-1\"}", null, v).andExpect(status().isBadRequest());
        sendMatch("POST", Q + "/tickets/" + id + "/transitions", nurse, "{\"action\":\"route\",\"servicePointCode\":\"QR-R2\",\"assignedClinicianId\":\"nobody\"}", null, v).andExpect(status().isBadRequest());
        JsonNode routed = transition(id, v, "{\"action\":\"route\",\"servicePointCode\":\"QR-R2\",\"assignedClinicianId\":\"qr-doc-1\",\"reason\":\"triage done\"}");
        assertThat(routed.at("/ticket/status").asString()).isEqualToIgnoringCase("waiting");
        assertThat(routed.at("/ticket/servicePointCode").asString()).isEqualTo("QR-R2");
        assertThat(routed.at("/ticket/assignedClinicianId").asString()).isEqualTo("qr-doc-1");
        assertThat(routed.at("/ticket/movements")).hasSize(2);
        assertThat(owned("select count(*) from outpatient_clinical.queue_ticket where tenant_id = 'ten_a' and id = ? and assigned_clinician_id = 'qr-doc-1'", id)).isEqualTo(1);
        assertThat(OWNER.queryForObject("select payload::text from platform.outbox_events where tenant_id = 'ten_a' and aggregate_id = ? order by occurred_at desc limit 1", String.class, id))
                .contains("assignedClinicianId");
        // consultation done -> pharmacy: routing on without a clinician clears the assignment
        v = routed.at("/ticket/version").asLong();
        v = transition(id, v, "{\"action\":\"call\"}").at("/ticket/version").asLong();
        v = transition(id, v, "{\"action\":\"serve\"}").at("/ticket/version").asLong();
        JsonNode toPharmacy = transition(id, v, "{\"action\":\"route\",\"servicePointCode\":\"QR-PH\"}");
        assertThat(toPharmacy.at("/ticket/assignedClinicianId").isNull() || toPharmacy.at("/ticket/assignedClinicianId").isMissingNode()).isTrue();
    }
}
