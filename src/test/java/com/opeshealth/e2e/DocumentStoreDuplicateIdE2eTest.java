package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * D291 (found by the authorization matrix sweep, D290): creating a document-store record with a client-supplied id that already exists was an unhandled
 * DuplicateKeyException, i.e. HTTP 500 (and, in MockMvc, an exception out of the servlet). It must be a clean 409 problem that changes nothing.
 */
class DocumentStoreDuplicateIdE2eTest extends E2eBase {
    @Test
    void creatingTheSameClientIdTwiceIs409NotA500() throws Exception {
        String body = "{\"id\":\"dup-id-1\",\"facilityId\":\"fac_a\",\"data\":{\"note\":\"synthetic\"}}";
        post("/api/v1/patient-access/appointments", login(A, "admin"), body, "dup-key-1");
        MockHttpServletResponse second;
        try {
            second = post("/api/v1/patient-access/appointments", login(A, "admin"), body.replace("synthetic", "other"), "dup-key-2").andReturn().getResponse();
        } catch (Exception e) {
            throw new AssertionError("duplicate id escaped as an exception (HTTP 500): " + e.getMessage(), e);
        }
        assertThat(second.getStatus()).isEqualTo(409);
        assertThat(second.getContentAsString()).doesNotContain("appointments_pkey").doesNotContain("SQL");
        assertThat(owned("select count(*) from patient_access.appointments where tenant_id = 'ten_a' and id = 'dup-id-1'")).isEqualTo(1);
    }

    /** D291 too: any other unique-constraint violation (here a bed label twice in a ward) is a 409 problem with no SQL, not a 500. */
    @Test
    void aSecondBedWithTheSameLabelIs409NotA500() throws Exception {
        String ward = json(post("/api/v1/inpatient-acute/wards", login(A, "admin"), "{\"facilityId\":\"fac_a\",\"name\":\"Dup Ward\",\"category\":\"general\",\"capacity\":2}", null)).get("id").asString();
        post("/api/v1/inpatient-acute/wards/" + ward + "/beds", login(A, "admin"), "{\"label\":\"DUP-1\"}", null);
        MockHttpServletResponse second;
        try {
            second = post("/api/v1/inpatient-acute/wards/" + ward + "/beds", login(A, "admin"), "{\"label\":\"DUP-1\"}", null).andReturn().getResponse();
        } catch (Exception e) {
            throw new AssertionError("duplicate bed label escaped as an exception (HTTP 500): " + e.getMessage(), e);
        }
        assertThat(second.getStatus()).isEqualTo(409);
        assertThat(second.getContentAsString()).doesNotContain("bed_label_uq").doesNotContain("SQL");
    }
}
