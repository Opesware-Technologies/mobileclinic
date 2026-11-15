# Rule configurability audit (D1200)

Owner instruction (2026-11-15): every rule is configurable (versioned, audited, admin-editable data) so the evaluation period can compare policy versions. Framework: `platform.rule_policy_version` (V37000), `GET/POST /api/v1/platform/rule-policies/...`, maker-checker. Default (version 0) = legacy-ported values, label `legacy-ported, owner-provisional`. Gates stay default OFF; nothing here switches anything on.

| Family key | Rule | What is now data | PR | Status |
|---|---|---|---|---|
| `triage_scoring` | BR-001 | band thresholds, points, trigger texts, cut-offs, outcome texts | 1 | done |
| `decision_support_alerts` | BR-002 | alert thresholds, age bands, formula, texts | 2 | done |
| `news2_scoring` | BR-003 | NEWS2 bands, scores, cut-offs (scale 1; scale 2 stays UNSET) | 2 | done |
| `dosing_suggestions` | BR-008, BR-009 | regimens, weight bands, quantities, texts, paediatric patient definition | 3 | done |
| billing / stock | | numeric cashier/billing and reorder rules | 4 | planned |

Kept in code on purpose (safety/legal invariants): a coded critical triage condition always forces EMERGENCY; emergency care is never blocked; audit; tenant isolation; role checks; maker != checker.
