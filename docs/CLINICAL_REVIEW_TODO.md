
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

## Pass 2 findings needing clinical / financial / security review (no code changed)
- CLINICAL-RISK BR-001/BR-002: triage scores, CDS thresholds (sepsis/dehydration/hypoxia/glucose/BP) - confirm with clinical lead before porting; port exactly first.
- CLINICAL-RISK BR-003: NEWS2 lacks the "any single parameter = 3" escalation of the RCP specification.
- CLINICAL-RISK BR-008/BR-009: all weight-based dosing regimens are in `PrescriptionHelper.tsx`; need pharmacist sign-off; add configurable max-dose guards as placeholders.
- CLINICAL-RISK: there is NO allergy check, drug interaction check, duplicate therapy check, or FEFO/expiry enforcement anywhere (BR-006/007).
- CLINICAL-RISK BR-011: beds can be double-booked; discharge has no clearance.
- BILLING BR-010/015/016: payment/overpayment behaviour, payer split (coveragePct unused), cashier totals not linked; need finance owner decisions.
- BILLING BR-017: Cameroon payroll rates are hard-coded and labelled "simplified"; needs payroll/legal validation and configurable rate tables.
- SECURITY: BR-018 login accepts any 4+ char password (demo only); BR-023 hard-coded fallback secret in auth.ts; WF-17 patient portal exposes any patient by name/phone substring; Clinician menu exposes SaaS admin/payroll/licensing screens.
