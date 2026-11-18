-- D1659 (owner decision 2026-11-16, FHIR R4: nothing invented). Gender is stored as the HL7 FHIR administrative-gender code: male | female | other | unknown.
-- An absent gender and FHIR "unknown" are stored as 'unknown' (they were folded into 'other'). Widening only: every value the old CHECK allowed is still allowed; no row is rewritten.
ALTER TABLE research_ctms.fhir_dispensation DROP CONSTRAINT fhir_dispensation_gender_check;
ALTER TABLE research_ctms.fhir_dispensation ADD CONSTRAINT fhir_dispensation_gender_check CHECK (gender IN ('male', 'female', 'other', 'unknown'));
