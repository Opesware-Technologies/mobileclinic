-- Mobile audit C-20: the patient banner shows date of birth (name + DOB is the common two-identifier pair, NPSG.01.01.01). Nullable: existing
-- records hold only an age; the banner says "DOB not recorded" until registration captures it.
ALTER TABLE patient_access.patient ADD COLUMN date_of_birth date;
