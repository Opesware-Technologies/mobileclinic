# Rule configurability audit (D1200)

Owner instruction (2026-11-15): every rule is configurable (versioned, audited, admin-editable data) so the evaluation period can compare policy versions. Framework: `platform.rule_policy_version` (V37000), `GET/POST /api/v1/platform/rule-policies/...`, maker-checker. Default (version 0) = legacy-ported values, label `legacy-ported, owner-provisional`. Gates stay default OFF; nothing here switches anything on.

| Family key | Rule | What is now data | PR | Status |
|---|---|---|---|---|
| `triage_scoring` | BR-001 | band thresholds, points, trigger texts, cut-offs, outcome texts | 1 | done |
| `decision_support_alerts` | BR-002 | alert thresholds, age bands, formula, texts | 2 | done |
| `news2_scoring` | BR-003 | NEWS2 bands, scores, cut-offs (scale 1; scale 2 stays UNSET) | 2 | done |
| `dosing_suggestions` | BR-008, BR-009 | regimens, weight bands, quantities, texts, paediatric patient definition | 3 | done |
| `operational_defaults` | | PEC sequence start, TB DOTS default adherence | 4 | done |
| billing amounts / co-pay / prices | | already data (tariffs, conventions, W5 maker-checker) | - | no code change needed |
| stock reorder thresholds | | already per item and site data, UNSET by default (W2) | - | no code change needed |

Kept in code on purpose (safety/legal invariants): a coded critical triage condition always forces EMERGENCY; emergency care is never blocked; audit; tenant isolation; role checks; maker != checker.

## Still compiled (deliberately or not yet)
- Safety/legal invariants: coded critical triage condition forces EMERGENCY; clinician-review notice on alerts and doses; guard NOT_CONFIGURED; NEWS2 adults only and explicit SpO2 scale; emergency care never blocked; audit; tenant isolation; role checks; maker != checker; `KAnonymity.MIN_K = 5` (privacy floor).
- Not yet data: `TriageService`/`News2Service` role sets and the 18-year NEWS2 adult age; input validation bounds (weight 0-500 kg, age 0-150, percentages 0-100); report period cap 366 days; other sequence starts are deployment properties (invoiceStart, paymentStart, accession, study), not per-tenant versioned policies; frontend (TypeScript) copies of the rules were not touched.
- NEWS2 SpO2 scale 2: thresholds were never supplied, so it stays NOT_CONFIGURED (nothing invented).
