
## Behaviour quirks frozen by characterization tests (src/db/__tests__/offlineEngineCharacterization.test.ts)
Need clinical/finance decision before the Java services replicate or fix them (Java must NOT silently change them):
- Billing: overpayment accepted, balance clamped to 0 (no refund/credit record).
- Billing: negative payment amounts accepted (increase balanceDue).
- Billing: payment for unknown invoice recorded without referential check.
- Inpatient: admitting to an already-occupied bed is not rejected.

## Sync conflict rules (placeholder)
Per-entity conflict policy for /api/v1/sync is currently reject-on-mismatch; review queue entities configurable via SyncService.DEFAULT_REVIEW_ENTITIES. Clinical owners to confirm which entities are never auto-merged (allergies, results, medication, billing amounts suggested).

## Domain modules (item 10): typed models still to be defined by clinical/finance owners
All module resources currently store free-form JSON (data). Required before enabling any api.<module> flag in a real tenant: typed fields, validation rules, status workflows, medication safety checks (allergy/interaction/dose limits), result critical-value handling, billing amount/tariff/tax/discount rules, insurance coverage rules, bed/ward capacity rules, public-health notification rules. None were invented.

## Pass 3A-1a patient_access placeholders (CONFIGURABLE, need owner confirmation)
- Clinic number: prefix `MC` (owner confirmed, D24) and admin-editable; first value 85 (reproduces legacy `MC-2026-085`) remains a default to confirm.
- Role sets for reading/writing patients (D22).
- Archive reason policy / retention period for archived patients (D20).
- Duplicate-patient detection and merge (checklist 1) are NOT implemented yet (did not exist in TypeScript).

## Pass 3A-1b insurance (BILLING-adjacent; confirm with finance owner)
- Policy status vs `expiryDate`: TypeScript never expires a policy automatically. Decide whether an expired policy must stop counting as active (affects payer split in revenue_cycle).
- Who may use the manual paper-certificate override (currently admin|clinician, reason mandatory, audited with actor).
- Provider list is fixed (7 insurers, DB CHECK); decide whether tenants configure their own insurer list.

## API-as-a-product placeholders (owner/legal; nothing invented)
- Plan names, quotas, rate limits, SLA numbers, response-time targets and prices (sandbox free; paid tiers) - configurable, none hard-coded.
- Minimum deprecation notice period (placeholder in `ApiVersionPolicy`), partner terms and data-processing agreement text, certification test content.
- Consent model for partner access to patient data (what a patient/tenant consents to, withdrawal rules) - needs privacy/legal review before any partner receives production access.
