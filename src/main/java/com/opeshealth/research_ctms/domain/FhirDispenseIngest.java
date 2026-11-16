package com.opeshealth.research_ctms.domain;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Module 86 FHIR R4 ingest (BR-021): parses an inbound Bundle into normalised MedicationDispense rows. Port of {@code clinicalDeidentifier.parseFhirR4BundleToIngestions} (clinicalDeidentifierService.ts:3825): the
 * Bundle-level checks and messages, the Patient / Condition linking by {@code subject.reference} (with the first Patient / Condition as fallback when the dispense names no subject), the ATC to drug-category
 * inference and the external key {@code facility::id} used for idempotent de-duplication are identical.
 *
 * <p>Differences from the TypeScript (each an invented value there, D1650): a missing patient id, medication code or name, quantity or birth date is NEVER replaced by a made-up default ('fhir-pt-&lt;clock&gt;',
 * 'N02BE01' paracetamol, 'Essential Medicine', 10 units, 1990-01-01); a dispense that lacks the fields a de-identified record needs is an ERROR (the whole bundle goes to the dead-letter queue, as in the TypeScript for
 * any error). Identified demographics (name, phone, address lines) are not read at all: nothing downstream needs them. Pure: no clock, no random, no I/O.
 */
public final class FhirDispenseIngest {
    private FhirDispenseIngest() {}

    /** One normalised dispensation. {@code externalKey} is null when the dispense has neither id nor identifier (it is then never de-duplicated, as in the TypeScript). */
    public record Dispense(String externalKey, String patientRef, String dateOfBirth, String gender, String region, String medicationName, String genericName, String atcCode, String drugCategory,
                           String dosageText, double quantity, String unit, Integer daysSupply, String indicationIcd10, String indicationDescription) {}

    public record Parsed(List<Dispense> records, List<String> errors) {}

    public static String drugCategory(String atc) { return FhirDispenseBundle.drugCategory(atc); }

    /** No linked Condition: ICD-10 R69 ("illness, unspecified"), as the TypeScript and its golden vectors (fhir-export-vectors.json). It states that the indication is unknown; it is not a diagnosis. */
    static final String UNSPECIFIED_INDICATION_ICD10 = "R69";
    static final String UNSPECIFIED_INDICATION_TEXT = "FHIR Imported Clinical Indication";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static Parsed parse(Object rawPayload, String facilityId) {
        if (facilityId == null || facilityId.isBlank()) throw new IllegalArgumentException("facilityId is required");
        return parse(rawPayload, facilityId, null);
    }

    /** {@code rawPayload} is the JSON tree as plain Java (Map / List / scalars) or a {@link JsonNode}. Bundle reading is {@link FhirDispenseBundle#parse}, shared with {@link PharmacyIngest}; this applies the strict policy. */
    public static Parsed parse(Object rawPayload, String facilityId, String facilityRegion) {
        JsonNode tree = rawPayload instanceof JsonNode n ? n : rawPayload == null ? null : JSON.valueToTree(rawPayload);
        var bundle = FhirDispenseBundle.parse(tree, FhirDispenseBundle.Dialect.JS_TRUTHY);
        if (!bundle.errors().isEmpty()) return new Parsed(List.of(), bundle.errors());
        List<String> errors = new ArrayList<>();
        List<Dispense> out = new ArrayList<>();
        for (FhirDispenseBundle.Row row : bundle.rows()) {
            String where = "MedicationDispense[" + row.index() + "]: ";
            String patientRef = row.patientId();
            String atc = row.atcCode();
            String medName = row.medicationText() != null ? row.medicationText() : row.medicationDisplay();
            Double qv = row.quantity();
            boolean badQuantity = qv == null || qv <= 0 || qv.isInfinite();
            if (patientRef == null) errors.add(where + "subject must resolve to a Patient with an id.");
            if (atc == null) errors.add(where + "medicationCodeableConcept.coding[0].code (ATC) is required.");
            if (medName == null) errors.add(where + "medication text or coding display is required.");
            if (badQuantity) errors.add(where + "quantity.value must be a positive number.");
            if (patientRef == null || atc == null || medName == null || badQuantity) continue;

            String gRaw = row.gender() == null ? "other" : row.gender();
            String gender = gRaw.equals("male") || gRaw.equals("female") ? gRaw : "other";
            Double d = row.daysSupply();
            out.add(new Dispense(row.externalId().isEmpty() ? null : facilityId + "::" + row.externalId(), patientRef, row.birthDate(), gender, row.addressState() != null ? row.addressState() : facilityRegion, medName,
                    row.medicationDisplay() != null ? row.medicationDisplay() : medName, atc, drugCategory(atc), row.dosageText(), qv, row.unit(), d == null ? null : (int) Math.round(d), row.indicationCode() != null ? row.indicationCode() : UNSPECIFIED_INDICATION_ICD10, row.indicationDisplay() != null ? row.indicationDisplay() : UNSPECIFIED_INDICATION_TEXT));
        }
        return errors.isEmpty() ? new Parsed(List.copyOf(out), List.of()) : new Parsed(List.of(), List.copyOf(errors));
    }
}
