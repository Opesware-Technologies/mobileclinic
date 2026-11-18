package com.opeshealth.research_ctms.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Module 86: structural DRY-RUN validation of an inbound FHIR R4 Bundle. Ported from {@code parseFhirR4BundleToIngestions} (clinicalDeidentifierService.ts:3825):
 * same checks, same messages. Pure: it stores nothing, reads nothing clinical beyond counting resource types, and makes no external call.
 */
public final class FhirBundleDryRun {
    public record Result(boolean valid, List<String> errors, int medicationDispenseCount) {}

    private FhirBundleDryRun() {}

    public static Result validate(Object rawPayload) {
        if (!(rawPayload instanceof Map<?, ?> bundle)) {
            return new Result(false, List.of("Payload must be a valid JSON FHIR R4 Bundle object."), 0);
        }
        List<String> errors = new ArrayList<>();
        Object rt = bundle.get("resourceType");
        if (!"Bundle".equals(rt)) {
            errors.add("Expected resourceType 'Bundle', got '" + (rt == null || "".equals(rt) ? "undefined" : String.valueOf(rt)) + "'.");
        }
        if (!(bundle.get("entry") instanceof List<?> entries) || entries.isEmpty()) {
            errors.add("FHIR R4 Bundle must contain a non-empty entry array.");
        }
        if (!errors.isEmpty()) return new Result(false, List.copyOf(errors), 0);
        int dispenses = 0;
        for (Object e : (List<?>) bundle.get("entry")) {
            if (e instanceof Map<?, ?> em && em.get("resource") instanceof Map<?, ?> res && "MedicationDispense".equals(res.get("resourceType"))) dispenses++;
        }
        if (dispenses == 0) return new Result(false, List.of("No MedicationDispense resources found in FHIR R4 Bundle."), 0);
        return new Result(true, List.of(), dispenses);
    }
}
