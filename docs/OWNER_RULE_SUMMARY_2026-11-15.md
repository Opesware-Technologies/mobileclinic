# Owner-confirmed plain-language rules (2026-11-15)

The owner reviewed these plain-language descriptions of the safety-and-control PRs, called them "the exact answers", and asked that the platform follow the highest industry standards (see the references R1-R18 in `docs/OWNER_SIGNOFF_BASELINE_2026-11-15.json`: WHO SMART/DAK, RCP NEWS2, ISO 15189, DICOM, HL7 FHIR R4, ISO/IEC 27001 and 27701, OWASP ASVS 5.0, NIST SP 800-63-4, IEC 81001-5-1, WCAG 2.2, ISO 14971). Where this summary and a standard differ, the stricter rule applies and the difference is logged for the owner.

## Money rules (PR #196)
- A price that is not on the clinic price list can be charged only after a supervisor override with a written reason; every override is logged.
- A payment cannot exceed what is owed and cannot be applied to the wrong invoice.
- A refund needs two people: one requests, a different admin approves with a reason.
- A mobile-money payment (MTN, Orange) records its transaction reference; finance later checks it against the provider statement, and the checker is a different person from the one who entered it.
- No price is fixed in code; the clinic sets prices.

## Sensitive-read audit (PR #193)
- Every view of a sensitive record (HIV, pregnancy, and any record type an admin marks sensitive) stores who, which record and when.
- HIV records do not sync to staff devices offline.

## Billing grace period (PR #198)
- Owner contracts: grace period 1 month (30 days). It is a per-contract setting, never a constant in code.
- After the grace period the contract says either "send a notice only" or "read-only". Read-only never blocks emergency care, patient registration or existing records.

## Lab and radiology (PR #197)
- Lab: one person enters a result, a different person releases it; corrections are new signed versions, old versions stay visible; each test carries its own clinic-entered reference ranges and critical limits; a critical result needs a recorded call (who was called, read-back confirmed); accession numbers are ACC-{SITE}-{YEAR}-{NUMBER}.
- Radiology: the final report is signed by an authorised radiologist or responsible doctor; imported old studies keep a blank completion time; new numbers are RAD-{SITE}-{YEAR}-{NUMBER}.

## Inpatient (PR #199)
- Readmission is always allowed. Active admissions per patient at once is a facility setting (starting value 1).
- One patient per bed; ward capacity cannot be exceeded; transfers are one atomic step; bed reservations always expire.
- Discharge requires diagnosis, course, medications, follow-up and a clinician signature.
- The ward and bed census must be signed before any admission.

## Consultations (PR #200)
- A signed note cannot be edited; fixes are dated addenda with a reason, linked to the original, which stays visible.
- Only doctors do consultations, diagnoses and prescriptions; nurses do triage and nursing follow-ups; administrators cannot change clinical content.
- Every view, addition and correction of a patient record is logged.
