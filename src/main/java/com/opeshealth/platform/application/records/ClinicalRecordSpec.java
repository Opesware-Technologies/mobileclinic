package com.opeshealth.platform.application.records;

import java.util.List;
import java.util.Set;

/**
 * Configuration of one generic clinical record table (Pass 11a, D512). Used for blueprint forms whose fields the blueprint does not list: the record keeps
 * id/patient/facility/kind/notes/timestamps plus a JSON object {@code answers} validated for shape only. No clinical rule, score or threshold lives here.
 *
 * @param table           schema-qualified table, e.g. {@code diagnostics.blood_bank_form_record}
 * @param aggregateType   outbox aggregate type and idempotency-key namespace
 * @param eventPrefix     outbox event type prefix ({@code .created}, {@code .updated}, {@code .transitioned})
 * @param kinds           allowed record kinds (the blueprint form names, as snake_case codes)
 * @param patientRequired whether a patient must be named (false: facility-level register, e.g. blood units)
 * @param referenceRequired whether {@code reference} (e.g. a unit number) is mandatory
 * @param linkedPatientAllowed whether a second patient may be linked (newborn to mother)
 * @param states          ordered workflow states exactly as the blueprint lists them; empty = no status machine
 * @param outcomes        outcome codes required when entering the last state (blueprint-listed); empty = none
 * @param readRoles       placeholder roles (D37) allowed to read
 * @param writeRoles      placeholder roles (D37) allowed to create/update/transition
 * @param createAuditAction TypeScript AuditAction written on create, or null when none genuinely fits
 */
public record ClinicalRecordSpec(String table, String aggregateType, String eventPrefix, Set<String> kinds, boolean patientRequired, boolean referenceRequired,
                                 boolean linkedPatientAllowed, List<String> states, Set<String> outcomes, Set<String> readRoles, Set<String> writeRoles, String createAuditAction) {
    public ClinicalRecordSpec {
        if (table == null || !table.matches("[a-z_]+\\.[a-z_]+")) throw new IllegalArgumentException("table must be schema.table");
        kinds = Set.copyOf(kinds);
        states = List.copyOf(states);
        outcomes = Set.copyOf(outcomes);
        readRoles = Set.copyOf(readRoles);
        writeRoles = Set.copyOf(writeRoles);
    }

    public boolean hasWorkflow() { return !states.isEmpty(); }
}
