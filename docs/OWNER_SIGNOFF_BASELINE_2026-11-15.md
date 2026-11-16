# Owner sign-off baseline (2026-11-15) - engineering reading

Source: `docs/OWNER_SIGNOFF_BASELINE_2026-11-15.json` (decision `CONDITIONAL_ENGINEERING_DESIGN_BASELINE_ACCEPTED_NO_GO_LIVE`). It contains **no signatures** (`clinical_or_legal_signature_provided: false`, `ready_for_real_patient_use: false`). Every one of the 40 items has `activation_approved: false` and its gate stays OFF. It is a design baseline only: engineering may build to these policies, nothing may be switched on for real patients.

## Rules that change or confirm what is built
- Items 1,2: no legacy weights or thresholds are activated by inheritance; versioned, clinician-reviewed logic only.
- Item 3 (NEWS2): adults 16+ only; children and pregnancy excluded; SpO2 scale 2 is a documented clinician choice; single-parameter 3 is "urgent review", distinct from aggregate 5+.
- Item 4,5: dosing off by default; paediatric auto-dose DISABLED until per-drug rules are validated.
- Item 7: states prescribed, verified, dispensed, administered, stopped, cancelled; FHIR MedicationRequest/Dispense/Administration mapping.
- Item 11 (inpatient): historical readmissions are allowed; constrain overlapping ACTIVE admissions by facility policy and overlapping bed allocations (NOT a lifetime one-admission-per-patient rule).
- Item 14: HIV segmentation, sensitive-read audit, no offline sync by default.
- Item 29: XAF only; multi-currency stays OFF until an FX policy is signed.
- Items 21, 31, 36: AI, research data licensing, partner API are LOCKED OFF.
- Item 38 (identity): Keycloak OIDC is the recommended primary broker (subject to architecture validation); MFA for privileged and clinical-sensitive roles. Firebase is no longer the preferred option.
- Item 39: the 30-day backup default is a proposal, not a legal retention period; RPO/RTO must be signed; off-site immutable copy and a restore rehearsal are required.
- Items 27, 20: no default numeric tolerances or statutory hours.
- `institution_data_required: true`: clinic-specific data must still be supplied.
