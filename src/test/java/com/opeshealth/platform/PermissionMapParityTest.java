package com.opeshealth.platform;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.platform.domain.PermissionMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class PermissionMapParityTest {
    @Test void matchesBr023Exactly() {
        assertEquals(List.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "ROTATE_STUDY_SALT", "FHIR_INGEST"), PermissionMap.permissionsOf("saas_admin"));
        assertEquals(List.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "FHIR_INGEST"), PermissionMap.permissionsOf("admin"));
        assertEquals(List.of("RESEARCH_DEID_EXPORT"), PermissionMap.permissionsOf("clinician"));
        assertEquals(List.of(), PermissionMap.permissionsOf("patient"));
        assertEquals(List.of("FHIR_INGEST"), PermissionMap.permissionsOf("fhir_partner"));
        assertEquals(5, PermissionMap.roles().size());
        assertTrue(PermissionMap.permissionsOf("unknown").isEmpty());
        assertFalse(PermissionMap.has("admin", "ROTATE_STUDY_SALT"));
    }
}
