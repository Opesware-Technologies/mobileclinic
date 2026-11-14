# Clinic onboarding checklist (one copy per clinic; 4 clinics in the 3-month trial)

Use with `docs/GO_LIVE_RUNBOOK.md` (technical steps and rollback) and `docs/LAUNCH_BLOCKERS.md` (keys in brackets, e.g. [I1]). Tick each box with initials and date. Contact names, phone numbers, role titles and thresholds below are PLACEHOLDERS to be filled by the owner: none is decided here. Use synthetic data in training; real data only after the blockers marked launch-critical are closed.

Clinic: `<name>` | Tenant id: `<tenant_id>` | Facility id(s): `<facility_id>` | Go-live date: `<date>` | Clinic lead: `<name>` | Platform operator: `<name>`

## 0. Gate before anything is created
- [ ] Platform-level launch-critical blockers closed or accepted in writing: [I1] [I2] [I3] [C7] [P1] [P4] [S1-S6] [O1] [O2] [O4] [O6-O9]
- [ ] `scripts/preflight-check.sh --env-file <env>` shows 0 FAIL for the environment this clinic will use
- [ ] The runbook was rehearsed end to end on staging with synthetic data, including one rollback

## 1. Tenant provisioning (owner SQL for the trial; the control plane waits for [I6]; flags are always owner SQL: [O8])
- [ ] Tenant id agreed (lower-case, no spaces; becomes the Keycloak `tenant_id` claim exactly). Written down: `<tenant_id>`
- [ ] Owner-role SQL run for `platform.tenants` (`is_demo=false`, `ai_enabled=false`) per runbook section 6; second person reviewed the statement before it ran
- [ ] All flags verified OFF: `GET /api/v1/platform/api-flags` returns 14 `false` values
- [ ] Record kept: who ran it, when, ticket number

## 2. Facility ids [I2]
- [ ] One row per site in `platform.facilities`: `facility_id`, display name, level (hospital, CMA, mobile unit, ...). Mobile units get their own facility id
- [ ] The id list is given to the Keycloak administrator and to the clinic lead; users receive only the facilities they work in (`allowed_facility_ids`)
- [ ] Decision recorded for the SPA facility selector or single-facility account ([I2])

## 3. Staff accounts and roles (placeholder roles) [I3]
Role mapping table (owner to confirm; today server modules accept `admin` and `clinician` only):
| Clinic position | Keycloak realm role (placeholder) | Catalogue role assigned in DB (placeholder) | MFA |
|---|---|---|---|
| Clinic director / administrator | `admin` | `facility_director` | required |
| Doctor / clinical officer | `clinician` | `senior_doctor` | required |
| Nurse | `clinician` | `triage_nurse` (grant via the roles API) | required |
| Pharmacist | `clinician` or `admin` (owner to decide) | `pharmacist` | required |
| Cashier / billing | `admin` (owner to decide) | `cashier` (no permissions defined yet [F3]) | required |
| Laboratory scientist | `clinician` (no lab role exists [C4]) | none | required |
| Data entry / HR | `admin` (owner to decide) | none | required |
- [ ] Each person has a named individual account (no shared logins); the legacy "any 4+ character password" login is retired for them
- [ ] Attributes `tenant_id` and `allowed_facility_ids` set; TOTP enrolled; first login tested by the person
- [ ] A list of everyone with `admin` is signed off by the clinic lead (admins can change numbering, tariffs, flags-related operations and import data)
- [ ] Leavers procedure: disable the Keycloak user the same day, never delete

## 4. Clinic numbering [O9]
- [ ] Patient clinic number: prefix `MC` (owner-confirmed) and first value set via `PUT /api/v1/patient-access/numbering/{id}` (default first value 85 reproduces `MC-2026-085`; confirm or change)
- [ ] Invoice and payment numbering start values (`opes.revenue.invoice-start`, `payment-start`) and lab/radiology accession and study starts (`opes.diagnostics.accession-start`, `study-start`) agreed with the clinic so they do not collide with paper or legacy numbers
- [ ] Numbering must never be derived from list length; confirm no manual numbering is used in parallel

## 5. Tariffs [F2]
- [ ] Price list supplied by the clinic's finance owner (nothing is defaulted or invented); loaded through `POST /api/v1/revenue-cycle/tariff-prices` by an admin
- [ ] Subsidised price and CNPS co-pay percentage values supplied as inputs (they are stored, not computed)
- [ ] Who may change prices (admin only today) and who approves, recorded; changes post automatic journal entries
- [ ] Insurer/payer conventions and letters of guarantee list confirmed (import or manual)

## 6. Stock lots [C3] [O3]
- [ ] Physical stock count performed by the pharmacist and signed (legacy browser stock may be stale or per-device)
- [ ] Lots loaded via `POST /api/v1/orders-medication/stock-lots` (or the stock migration) with facility id, expiry, quantity, reorder threshold (`on hand <= threshold` = low stock)
- [ ] Reorder thresholds confirmed; FEFO policy chosen; shortfall resolver named
- [ ] `opes.jobs.enabled` decision recorded before `api.orders_medication` is turned on ([O3])

## 7. Legacy data import (per runbook sections 7.1 and 7.2)
- [ ] Legacy device frozen at `<time>`; export file produced from the clinic's device; file stored encrypted, restricted access, deleted after sign-off
- [ ] Import order followed; each module dry run read and accepted by its owner (clinical lead, lab lead, nursing lead, finance owner)
- [ ] Reconciliation JSON reports filed (`reconciled=true`, matching checksums) and 10-record spot checks done per entity
- [ ] Rejections list has an owner and a due date for each rejected record

## 8. Offline devices and sync [O5] [C8]
- [ ] Decision recorded: this clinic works online-only on the typed path, OR sync protocol approved and `opes.sync.enabled` on
- [ ] If sync: device inventory (device id, user, facility), batch size, expected offline duration, who reads the sync review queue (`platform.sync_review_queue`) and how often
- [ ] Offline-created lab/radiology orders and nursing notes are create-only: results and completion need an online connection; staff briefed
- [ ] Devices that may read HIV programme data identified before `hiv_program_record` sync is allowed ([P3])
- [ ] First sync tested with a synthetic patient in staging; conflict outcome shown to staff (`CONFLICT`, `REVIEW_QUEUED`, `REJECTED`)

## 9. Support and incident contacts (placeholders) [O4]
| Role | Name | Phone | Hours | Escalation after |
|---|---|---|---|---|
| Clinic lead | `<name>` | `<phone>` | `<hours>` | n/a |
| Clinic super-user (first line) | `<name>` | `<phone>` | `<hours>` | `<minutes>` |
| Platform operator on call | `<name>` | `<phone>` | `<hours>` | `<minutes>` |
| Engineering on call | `<name>` | `<phone>` | `<hours>` | `<minutes>` |
| Data protection / privacy officer | `<name>` | `<phone>` | `<hours>` | immediate for any suspected data exposure |
| Clinical safety contact | `<name>` | `<phone>` | `<hours>` | immediate for any wrong clinical output |
- [ ] Downtime procedure printed at the clinic: first action is the module flag OFF (clinic continues on the legacy path); paper fallback forms available
- [ ] Incident classes and response targets filled in by the owner (none are decided here)

## 10. Training and cutover day
- [ ] Training done with SYNTHETIC patients only, per role: registration, triage, consultation, pharmacy, lab, billing/cashier, inpatient (if on), admin. Attendance list kept
- [ ] Training covers: refused-in-API-mode actions (stock dispense button, free-text SMS, discharge auto-billing, shifts, protocol acknowledgement), retry behaviour (same Idempotency-Key, never re-key a payment), what a visible server error means, never falling back to paper silently
- [ ] Cutover day runbook: freeze legacy at `<time>` -> final export -> dry run -> accept -> real import -> reconcile -> enable flag(s) in the order of runbook section 7 -> smoke checks (runbook section 9) -> first live patient with the platform operator present
- [ ] Go / no-go meeting held with clinic lead, clinical lead, finance owner, platform operator; decision and time recorded
- [ ] Hypercare: platform operator reachable for the first 5 working days; daily 15-minute review of problems
- [ ] Rollback authority named (who may say "switch it off"): `<name>`

## 11. Trial success metrics (targets are PLACEHOLDERS for the owner; none decided)
Measure per clinic, weekly, over the 3 months, against the legacy baseline captured before go-live.
| Area | Metric | Target |
|---|---|---|
| Adoption | share of patient registrations and encounters entered in the platform rather than on paper | `<x %>` |
| Data quality | import rejection count resolved; duplicate patients found per week; records missing facility id | `<x>` |
| Speed | median time registration -> triage -> consultation; page error rate seen by staff | `<x>` |
| Reliability | platform availability during clinic hours; number and duration of incidents; time to flag-off in an incident | `<x>` |
| Pharmacy | stock count variance at month-end; shortfalls open more than `<n>` days; expired-lot dispenses | `<x>` |
| Revenue | invoices reconciled to cashier shift totals; open variances; payments without invoice | `<x>` |
| Safety | clinical safety reports linked to the platform; critical results acknowledged within `<n>` minutes | `<x>` |
| Sync (if used) | conflicts and review-queue items per 100 changes; age of oldest open item | `<x>` |
| Satisfaction | staff survey at weeks 2, 6, 12 | `<x>` |
- [ ] Exit criteria and decision date (extend, expand, stop) agreed with the owner: `<date>`
- [ ] At the end: export, retention and deletion plan for the clinic's data agreed ([P4])
