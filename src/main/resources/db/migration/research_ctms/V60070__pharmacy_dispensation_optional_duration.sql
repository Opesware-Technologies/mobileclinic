-- Module 81 (D1658, owner decision 2026-11-16: FHIR R4 strict validation). MedicationDispense.daysSupply is optional (0..1) in FHIR R4. The parser used to store an invented 5 days when it was absent;
-- it now stores nothing, so the column must accept NULL. Existing rows are unchanged (no data is rewritten); the CHECK (duration_days >= 0) stays.
ALTER TABLE research_ctms.pharmacy_dispensation ALTER COLUMN duration_days DROP NOT NULL;
