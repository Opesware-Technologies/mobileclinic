# Standalone prescriptions / medication orders: what exists, and what the owner must decide (D84)

No aggregate was designed. This note records what the TypeScript really does, so the owner can decide whether a standalone prescription/medication-order aggregate is needed at all.

## What the TypeScript really has
1. **A prescription is not an entity.** It is `PrescribedItem` (`src/types/index.ts`): `medicationId, medicationName, dosage, frequency, durationDays, quantityDispensed, instructions`. It has no id, no status, no prescriber of its own, no patient of its own and no timestamps. It exists only inside `ClinicalEncounter.prescriptions[]` (stored as `prescriptions_json` in the offline SQL mirror).
2. **Creating a prescription = recording an encounter.** `OfflineSqlEngine.createEncounter` loops over `prescriptions` and calls `decrementInventory(medicationId, quantityDispensed)` immediately; the same call closes the patient's waiting visit and may schedule a follow-up. There is no ordering step, no pharmacist verification, no approval, no "pending / dispensed / cancelled" lifecycle.
3. **Dispensation is a stock event, not a document.** `decrementInventory` clamps stock and logs `DISPENSE_INVENTORY` ("Dispensed N unit of X (Batch: B)"). `quantityDispensed` is therefore both the quantity ordered and the quantity dispensed.
4. **The reporting records are a different thing.** `IngestedPharmacyRecord` (dispensation number, facility, patient demographics, financial timestamps) is an aggregate-reporting/ingestion shape for the national data flow, not an operational order.
5. **Editing or cancelling a prescription does not exist.** Encounters are immutable in the app; there is no refill, renewal, substitution, return-to-stock or void.

## What the Java side already covers
- `outpatient_clinical.encounter_prescription` (typed, immutable) holds the prescriptions of a recorded encounter, with the same seven fields.
- `EncounterService` publishes `outpatient_clinical.encounter.recorded` with the prescribed items; `orders_medication` consumes it (`DispenseConsumer`) and deducts stock lot by lot (FEFO), recording shortfalls instead of silently clamping (D-stock decisions).
- `orders_medication.prescriptions` and `medication_orders` exist only as the generic JSON-document resources (`PrescriptionsController`, `MedicationOrdersController`); nothing in the TypeScript backs them with typed behaviour, so they are placeholders.

## Owner decisions needed before any standalone aggregate
1. **Is it wanted?** Keep "prescription = part of the encounter" (current behaviour, zero new code), or introduce a separately ordered, separately dispensed medication order?
2. **Lifecycle.** If standalone: which states (e.g. ordered / verified / dispensed / cancelled), who may move between them, and may a pharmacist refuse or substitute? None of this exists in TypeScript.
3. **Dispense trigger.** Today stock is deducted when the encounter is recorded. Should it instead be deducted when a pharmacist dispenses? This changes stock numbers and the existing `encounter.recorded` consumer.
4. **Quantity semantics.** Separate "quantity prescribed" from "quantity dispensed" (today one field)? Partial dispensing?
5. **Amendment and cancellation.** Allowed after recording? By whom? Return to stock?
6. **Safety checks.** Maximum dose, minimum weight, allergy, interaction, renal adjustment: the TypeScript has none (see `PrescribingGuard` placeholder, D83, and `docs/CLINICAL_REVIEW_TODO.md`). A clinical owner must specify them before an order can be "verified".
7. **Prescriber identity and legal requirements.** Prescriber registration number, signature, controlled-substance handling, retention period: none exist in the TypeScript; Cameroon regulatory requirements must come from the owner.
8. **Billing link.** Whether a dispensed order creates an invoice line automatically (today billing is separate and no prescription-to-invoice rule exists in the TypeScript).
9. **Migration of the two generic JSON-document resources** (`prescriptions`, `medication_orders`): keep, deprecate or replace.
