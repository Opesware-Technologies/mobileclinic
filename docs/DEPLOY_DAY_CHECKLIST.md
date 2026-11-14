# Deploy day checklist (single page, in order)

Links: [GO_LIVE_RUNBOOK](GO_LIVE_RUNBOOK.md) | [CLINIC_ONBOARDING_CHECKLIST](CLINIC_ONBOARDING_CHECKLIST.md) | [LAUNCH_BLOCKERS](LAUNCH_BLOCKERS.md) | [RELEASE_AND_ROLLBACK](RELEASE_AND_ROLLBACK.md) | [INFRA_REVIEW](INFRA_REVIEW.md)

Blocker keys are the rows of LAUNCH_BLOCKERS. "Close before N" means the blocker is closed (or accepted in writing by the named role) before step N starts. Nothing here is decided by this page; every number and rule stays the owner's. Never put real patient or staff data into staging.

| # | Step | Owner / role | Close before this step | Reference |
|---|---|---|---|---|
| 1 | Choose project and region; review INFRA_REVIEW defects D1-D8; `terraform validate` and `plan` in a safe project; create secrets and set values out-of-band (names in INFRA_REVIEW section 3) | Platform owner | O1 | Runbook 1, 4 |
| 2 | CI green on the release commit (`ci-full.yml`); optional manual `build-image.yml` container smoke; one image path chosen | Engineering lead | O6, O7 | Runbook 2 |
| 3 | Preflight `scripts/preflight-check.sh --env-file <file>` shows `0 FAIL`; security defaults confirmed | Security lead | S1, S2, S3, S4, S5, S6 | Runbook 5 |
| 4 | Keycloak realm imported; issuer URL known; identity bridge option chosen and proven on staging | Platform owner + security lead | I1 (choice and staging proof) | Runbook 6, 6b |
| 5 | Backup marker, then Flyway as the OWNER role on staging, then production; runtime login role joined to `opes_app` | DBA | O2 | Runbook 3; Release step 1-2 |
| 6 | Deploy app with jobs OFF, all flags OFF | Engineering lead | steps 3, 5 done | Release step 3 |
| 7 | `scripts/staging-smoke.sh` all PASS; two-tenant isolation check | QA | - | Runbook 9; Release step 4 |
| 8 | Per clinic: tenant and facility rows, numbering, first admin (two-person review), staff accounts and roles | Platform owner + clinic lead | I2, I3, O8, O9, P1, P4, C7 | Onboarding 0-4 |
| 9 | Support and incident contacts filled in; offline devices and training scheduled | Operations lead + clinic lead | O4 (and O5 if offline devices) | Onboarding 8-10 |
| 10 | Legacy data import dry run, reconciliation accepted, then real import (M1, M3 only if those data are imported) | Clinical lead + clinic lead | M1/M3 if applicable | Runbook 7.1, 7.2 |
| 11 | Enable `api.patient_access` for ONE tenant; smoke; then the other three tenants one at a time | Platform owner | steps 7-10, I1, I2, I3 | Runbook 7 row 1 |
| 12 | Enable remaining flags in the documented order, only when their blockers are closed: orders_medication C2, C3, O3; outpatient_clinical C1; diagnostics C4, C5; inpatient_acute C6; revenue_cycle F1-F4, F6; governance C11 | Platform owner + module leads | the C/F blockers shown | Runbook 7 table |
| 13 | Enable jobs on ONE instance | Platform owner | O3 and step 12 row 2 done | Runbook 8; Release step 6 |
| 14 | Clinic cutover day and training | Clinic lead + support | steps 9-11 | Onboarding 10 |
| 15 | Trial monitoring started (daily readiness, 5xx, backup check) | Operations lead | step 14 | Runbook 11 |

Stays OFF at launch (Runbook 10): jobs until step 13, `api.workforce` (F5), `api.patient_engagement` (P2), `api.specialties` (P3), `api.keys`, `api.webhooks`, `api.research_ctms`, `api.analytics_ai`, `api.platform_admin` on clinic tenants, offline sync (M4, C8, O5).

Abort rule: any failed check stops the sequence. Roll back the latest step only, per RELEASE_AND_ROLLBACK, and record it. First incident action is always "switch the module flag OFF for the tenant".
