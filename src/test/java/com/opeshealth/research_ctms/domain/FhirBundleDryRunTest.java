package com.opeshealth.research_ctms.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FhirBundleDryRunTest {
    @Test void rejectsNonObject() { assertEquals(List.of("Payload must be a valid JSON FHIR R4 Bundle object."), FhirBundleDryRun.validate("x").errors()); }
    @Test void rejectsWrongTypeAndEmptyEntry() {
        var r = FhirBundleDryRun.validate(Map.of("resourceType", "Patient"));
        assertFalse(r.valid());
        assertEquals(2, r.errors().size());
        assertEquals("Expected resourceType 'Bundle', got 'Patient'.", r.errors().get(0));
    }
    @Test void rejectsNoDispense() {
        var r = FhirBundleDryRun.validate(Map.of("resourceType", "Bundle", "entry", List.of(Map.of("resource", Map.of("resourceType", "Patient")))));
        assertEquals(List.of("No MedicationDispense resources found in FHIR R4 Bundle."), r.errors());
    }
    @Test void acceptsAndCounts() {
        var r = FhirBundleDryRun.validate(Map.of("resourceType", "Bundle", "entry", List.of(Map.of("resource", Map.of("resourceType", "MedicationDispense")))));
        assertTrue(r.valid());
        assertEquals(1, r.medicationDispenseCount());
    }
}
