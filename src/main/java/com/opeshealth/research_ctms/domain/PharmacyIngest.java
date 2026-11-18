package com.opeshealth.research_ctms.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * Module 81 pharmacy dispensation ingest (D1610): the records of an HL7 FHIR R4 MedicationDispense bundle and their idempotent de-duplication. The bundle is read by {@link FhirDispenseIngest#parse}, the one strict
 * FHIR R4 parser (owner decision 2026-11-16, D1658): this class only maps its validated dispensations to the module 81 record and adds the configured price.
 *
 * <p>Nothing is invented. Not ported from the TypeScript ({@code clinicalDeidentifier.parseFhirR4BundleToIngestions}): the default gateway facility, the generated patient id, the default medication, quantity, duration,
 * dosage, unit and birth date, ICD-10 R69, the fixed formulation 'tablet', frequency 'BID', prescriber, expiry date and payment method, the 250 XAF unit cost (D1613: the cost comes from a configured price, otherwise it
 * and the total stay null), and the identified demographics (name, phone, address lines, national id), which are not read. Nothing here licenses, sells or pays out data (research_data stays locked off).
 */
public final class PharmacyIngest {
    private PharmacyIngest() {}

    /** {@code durationDays}, {@code dosage}, {@code unit} and {@code indicationIcd10} are null when the bundle does not state them; costs are null unless a price is configured. */
    public record Record(String facilityId, String patientId, String medicationName, String genericName, String atcCode, String drugCategory, String dosage, Integer durationDays, double quantityDispensed, String unit,
                         String indicationIcd10, String indicationDescription, BigDecimal unitCost, BigDecimal totalCost, String fhirExternalKey) {}

    public record Parsed(List<Record> records, List<String> errors) {}

    public record Result(int ingestedCount, int skippedDuplicatesCount, List<Record> accepted, List<String> errors, boolean deadLettered) {}

    /** {@code facilityId} is required (there is no default facility). unitPrice is a configured price (null = none configured, costs stay null). */
    public static Parsed parse(JsonNode payload, String facilityId, BigDecimal unitPrice) {
        var parsed = FhirDispenseIngest.parse(payload, facilityId, null);
        if (!parsed.errors().isEmpty()) return new Parsed(List.of(), parsed.errors());
        List<Record> out = new ArrayList<>();
        for (FhirDispenseIngest.Dispense d : parsed.records()) {
            BigDecimal total = unitPrice == null ? null : unitPrice.multiply(BigDecimal.valueOf(d.quantity()));
            out.add(new Record(facilityId, d.patientRef(), d.medicationName(), d.genericName(), d.atcCode(), d.drugCategory(), d.dosageText(), d.daysSupply(), d.quantity(), d.unit(), d.indicationIcd10(), d.indicationDescription(),
                    unitPrice, total, d.externalKey()));
        }
        return new Parsed(List.copyOf(out), List.of());
    }

    /** Idempotent ingest: a record whose fhirExternalKey is already known (stored or earlier in the same bundle) is skipped. A parse failure dead-letters the payload and ingests nothing. */
    public static Result ingest(Parsed parsed, Set<String> existingKeys) {
        if (!parsed.errors().isEmpty() || parsed.records().isEmpty()) return new Result(0, 0, List.of(), parsed.errors().isEmpty() ? List.of("Empty MedicationDispense payload.") : parsed.errors(), true);
        Set<String> seen = new HashSet<>(existingKeys);
        List<Record> accepted = new ArrayList<>();
        int skipped = 0;
        for (Record r : parsed.records()) {
            if (r.fhirExternalKey() != null && seen.contains(r.fhirExternalKey())) { skipped++; continue; }
            if (r.fhirExternalKey() != null) seen.add(r.fhirExternalKey());
            accepted.add(r);
        }
        return new Result(accepted.size(), skipped, accepted, List.of(), false);
    }
}
