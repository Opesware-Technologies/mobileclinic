# Care Plans and Facility-Type Workspaces: Plan (PLANNING ONLY)

Source read: /home/user/wt-int (Medicabria integration). Nothing was modified. Paths below are relative to /home/user/wt-int unless absolute.
Conventions held throughout: hexagonal modules (api/application/domain/infrastructure), forced RLS (`platform.enable_tenant_rls`), role checked before any
header or body is read, Idempotency-Key on creates, If-Match (version) on state changes, audit trail + transactional outbox, flag `api.<module>` default OFF (404),
and no clinical numbers in code: every clinical target, cadence default or check list is tenant configuration marked **verification required**.

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 1. Current state (with file references)

### 1.1 Care-plan building blocks that already exist

| Need | What exists today | File(s) | Reuse verdict |
|---|---|---|---|
| Follow-ups (due date, status, assigned staff, notes) | `outpatient_clinical.follow_up` + `follow_up_note` (origin `encounter`/`bulk`, status pending/contacted/resolved/requires_visit, version) ; `GET/POST /api/v1/outpatient-clinical/follow-ups`, `/{id}/status`, `/bulk` | `src/main/resources/db/migration/outpatient_clinical/V3100__outpatient_typed.sql` l.127-160; `src/main/java/com/opeshealth/outpatient_clinical/api/FollowUpsController.java`; `application/FollowUpService` | **Reuse** for missed-visit escalation and the monthly review task: add origin `care_plan` and a nullable `care_plan_enrolment_id` (CHECK widened). Note: `/{id}/status` takes no If-Match today (any→any): care-plan follow-ups must go through the new module's If-Match path or this endpoint gets If-Match first. |
| Appointments, visit types, recurring series | Module 2 scheduling: typed appointments, visit-type catalogue, `POST /appointments/series` (fixed `intervalDays`, count capped by clinic setting `recurrence_max_occurrences`, UNSET = refused), waitlist, reminder lead time setting, If-Match + Idempotency-Key | `src/main/java/com/opeshealth/outpatient_clinical/application/flow/SchedulingService.java` (l.26, l.224-255); `api/flow/SchedulingController.java` (`/api/v1/outpatient-clinical/scheduling`); `api/flow/PortalAppointmentsController.java` (patient-side list/book/cancel/reschedule) | **Reuse** as the booking engine for "their day". Series today = N days interval only; care plans need weekday/monthly-nth-weekday rules → extend with a rolling generator (horizon N weeks) owned by care_plans that calls `SchedulingService.create` per slot (does not touch series semantics). |
| NCD register (hypertension, diabetes) | `public_health.phs_record` module `ncd_register` (+ malaria_register, disease_surveillance, immunisation); per-tenant versioned overrides in `phs_config`; WHO STEPS/PEN standard class | `public_health/V39500__phs_standards_registers.sql`; `public_health/domain/NcdStandard.java`; `public_health/api/StdControllers.java` l.218 (`/api/v1/ncd-register`) | **Link, don't duplicate**: enrolment in a diabetes/HTN plan may reference the patient's NCD register record (`registry_ref`), and an option "also register in NCD register" writes through the existing endpoint. Register = epidemiology/reporting; care plan = the patient's management programme. |
| HIV / pregnancy programme records | `specialties.hiv_program_record`, `specialties.pregnancy_record`, TB DOTS | `specialties/V7100__programs_typed.sql`, `V7200__tb_dots_record.sql`, `V37420__maternity_form_record.sql` | **Link** via `registry_ref` (kind + id). Antenatal/HIV care plans schedule and track; clinical content stays in the programme record. |
| "population_health registrations" | No backend `population_health` module. Closest: `analytics_ai` population read model (`api/PopulationController.java`, `infrastructure/JdbcPopulationReadModel.java`) – read-only cohorts | as listed | Use for caseload analytics only; no write reuse. |
| Long-term-care resident plan | governance LTC resident plan (care-home residents) | `governance/V52050__ltc_resident_plan.sql`, `governance/domain/longtermcare/LongTermCare.java` | Different domain (residential). Do not merge; borrow review-cycle pattern only. |
| Patient↔clinician messaging | **Two separate channels**: (a) Portal inbox: patient sends to the clinic, staff (admin/clinician) reply from a shared `portal-messages` inbox; flag `api.patient_engagement`. (b) Clinical messaging (Module 74, V60610): **staff-only** conversations of kind direct/group/care_team/department/consult, a `care_team` conversation must carry `patient_id` but the patient is never a member; break-glass audited; flag `api.secure_comms`. | `patient_engagement/api/PortalInboxController.java`; `api/ClinicalMessagingController.java`; `patient_engagement/V60610__clinical_messaging.sql`; mobile `mobile/src/messaging/*`, `mobile/src/patient/screens/Messages.tsx` | **No private patient↔named-clinician channel exists today.** Proposal §2.6: a "Health Chat" is a portal thread scoped to an enrolment and addressed to the plan's care team, not a new messaging stack. |
| Payments / mobile money | MoMo/Orange collections via provider adapter; `POST /api/v1/revenue-cycle/payment-collections` roles **admin|cashier only**, flag `api.provider_adapters`; invoices in revenue_cycle; patient app has `Bills.tsx` | `revenue_cycle/api/PaymentCollectionsController.java`; `infrastructure/payments/MtnMomoCollectionProvider.java` | **Reuse**; needs a patient-initiated path (patient may pay only an invoice for their own linked patient id) – new portal endpoint delegating to `CollectionService`. |
| "Portal subscriptions" | None for patients. `cp_subscriptions` is the **tenant's** SaaS subscription (control plane). | `platform/V1070__control_plane.sql`, `V37700__subscription_payment.sql` | Not reusable for patients; care-plan subscription is new (in care_plans). |
| Reminders / push | engagement notification templates, delivery job, opt-outs; staff push devices; scheduling reminder lead time | `patient_engagement/application/DeliveryService.java`, `OptOutService`, `platform/V60444__staff_notification.sql` | **Reuse**: care-plan reminders = outbox events consumed by engagement (patient SMS/push, opt-out honoured) and staff_notification (category `task`). |
| Consent | `patient_access` consent record, flag `api.consent` | `patient_access/V20011__consent_record.sql`, `platform/V20010__flag_consent.sql` | **Reuse**: consent purpose `care_plan_programme` and `care_plan_messaging`. |
| Practitioner dashboard | `PractitionerService` tiles (DASHBOARD_ROLES admin, clinician, triage_nurse, pharmacist, lab_technician), mobile `home/plan.ts` maps tiles to sections | `outpatient_clinical/application/mobile/PractitionerService.java` l.36-110; `mobile/src/home/plan.ts` | Add tiles `careplan_due_today`, `careplan_overdue`, `careplan_reviews_due`. |

### 1.2 Facility type today

- **Web only.** `src/platform/facilityTypes.ts` defines `FacilityType = hospital | health_centre | clinic | pharmacy | laboratory | imaging_centre` (type in `src/types/index.ts` l.815), `SCOPED_SCREENS` (null = full hospital scope), `FACILITY_ROLES`, `FACILITY_ADMIN_MENU`, `facilityLandingTab`, and `facilityTypeOfTenant()` which **derives the type from the tenant `category` string / name by regex** when absent. `src/navigation/permissions.ts` `canSeeTab` intersects role permissions with `screensFor(type)`; `src/navigation/tabs.ts` l.46 registers per-type dashboards (`dash-pharmacy`, `dash-imaging`, `dash-laboratory`). Same on origin/main.
- Pricing per type is a **front-end constant**: `src/platform/pricing.ts` l.29-39 (plan-health-centre … plan-hospital, XAF fees in code).
- Signup: `src/platform/signup.ts` captures `facilityType` but in server mode **posts nothing** (no public self-registration); a platform admin provisions.
- **Backend has no facility type at all.** `platform.facilities` (V1001) has only `facility_level varchar(40)` (free text). `platform.cp_tenant_profiles.category` (V1070 l.43) CHECK allows only hospital-ish categories – **'Clinic', 'Pharmacy', 'Imaging Centre', 'Laboratory' are rejected by the DB** although the web type allows them. `cp_plans` seeds 5 legacy tier names, not the 6 per-type plans. `cp_provision` takes `p_modules text[]` (`active_modules`) but that is informational; real gating is `platform.tenant_feature_flags` (V1003) **per tenant, not per facility**.
- `user_memberships.facility_ids text[]` (V1088) scopes users to facilities; roles are realm roles (tenant-wide), not per facility.
- `ApiProducts`/`ApiModules` (`platform/domain/ApiProducts.java`) map path prefixes to API products for API clients; no facility-type notion.
- **Mobile has no facility type.** `mobile/src/auth/roles.ts` `staffTabsFor(roles)` l.151 and `workQueuesFor`, `SCREEN_ROLES`, and `mobile/src/home/plan.ts` `PLAN` are role-only. A pharmacist at a standalone pharmacy and at a hospital get the same app.
- Desktop/web is the source of truth today; backend and mobile are blind → the 3 surfaces can disagree, and a pharmacy tenant still reaches ward APIs if a flag is on.

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 2. Target design – A. CARE PLANS

### 2.1 Module
New hexagonal module `com.opeshealth.care_plans` (schema `care_plans`), flag **`api.care_plans`** (default OFF). Patient-facing paths additionally require `api.patient_engagement`; paid subscription requires `api.provider_adapters`. Registered in `ApiProducts` under `clinical-records`. Ports (application layer) to: `SchedulingPort` (outpatient_clinical SchedulingService), `FollowUpPort`, `RegistryLinkPort` (ncd/hiv/pregnancy read), `BillingPort` (revenue_cycle invoice + CollectionService), `ConsentPort`, `NotifyPort` (outbox only), `ObservationsPort` (vitals/labs read for trends).

### 2.2 Data model (all tables: tenant_id first PK column, `facility_id` NOT NULL except template library, version bigint, forced RLS, tenant-first indexes)

- `care_plans.template` – id, facility_id (NULL = tenant-wide library), code, name_en/name_fr, condition_tag (`diabetes|hypertension|hiv|antenatal|asthma|ckd|other`, a label only), status `draft|published|retired`, visibility `staff_only|patient_subscribable`, version, published_at/by. Immutable once published → edits create new `template_version`.
- `care_plans.template_version` – template_id, version_no, cadence jsonb {kind: weekly|monthly_day|monthly_nth_weekday|every_n_days, value, visit_type_code, slot_minutes}, duration_months (nullable = open-ended), review_every_n_visits/monthly flag, missed_grace_days, escalation_steps jsonb [{after_days, action: notify_clinician|create_follow_up|notify_supervisor}], refill_rhythm jsonb {every_days, sync_with_visit bool}, education_refs jsonb (ids of governance document templates / attachments), team jsonb (default team id or role), **`verification_status` `unverified|verified` + verified_by/at** (publish of a plan with clinical checks requires `verified` by a clinician-with-admin, see D3).
- `care_plans.check_def` – template_version_id, seq, code, label_en/fr, kind `numeric|coded|boolean|free_text|lab_order`, unit, loinc/local code (optional), source `vitals|lab|manual`, `target_low/target_high` nullable **with `target_note` and flag `verification_required` always true until a clinician verifies**; no seed values.
- `care_plans.offering` – template_id, facility_id, price_xaf bigint NULL (NULL = free), billing_period `monthly|quarterly|programme`, catalogue_item_id (revenue_cycle price catalogue), published bool, capacity int NULL.
- `care_plans.enrolment` – id, facility_id, patient_id, template_version_id, origin `clinician|self_subscribe`, status `pending_consent|pending_payment|active|paused|completed|withdrawn|discharged`, primary_clinician_id, team_id, day_rule jsonb (resolved "their day": e.g. {weekday: TUE, time: 09:00} or {month_day: 12}), start_date, end_date, registry_ref {kind, id} nullable, consent_id, subscription_id nullable, next_visit_at, last_visit_at, missed_count, version.
- `care_plans.enrolment_visit` – enrolment_id, seq, planned_date, appointment_id (outpatient_clinical), encounter_id nullable, status `planned|booked|attended|missed|excused|cancelled`, checks_completed int, checks_required int.
- `care_plans.check_result` – enrolment_visit_id, check_def_id, value_num/value_code/value_text, source_ref (vitals/lab id), recorded_by/at. (Values are copied references for trends; the clinical source of truth stays vitals/lab/encounter.)
- `care_plans.adherence_event` – enrolment_id, kind `refill_due|refill_collected|refill_missed|self_report`, at, ref (dispense id).
- `care_plans.review` – enrolment_id, period (yyyy-mm), status `due|in_progress|signed`, summary, decisions jsonb, signed_by/at, follow_up_id (outpatient follow_up).
- `care_plans.subscription` – enrolment_id, offering_id, status `pending|active|past_due|cancelled`, current_period_start/end, invoice_id, collection_id, auto_renew bool (default false, see D6).
- `care_plans.team` / `team_member` – facility-scoped care team (clinician ids + role).
- `care_plans.chat_link` – enrolment_id, portal_thread_id, opened_by/at, closed_at (see 2.6).
- Audit: platform `audit_log_entries` for every mutation and for sensitive reads (V36810 pattern) – caseload lists, chat open, trend read. Outbox events: `CarePlanEnrolled`, `CarePlanVisitDue`, `CarePlanVisitMissed`, `CarePlanEscalated`, `CarePlanReviewDue`, `CarePlanSubscriptionChanged`, `CarePlanRefillDue`.
- Settings (scheduling flow-settings pattern, UNSET = refused): `careplan.generation_horizon_weeks`, `careplan.missed_grace_days_default`, `careplan.reminder_lead_hours_patient`, `careplan.reminder_lead_hours_staff`, `careplan.max_caseload_per_clinician`.

### 2.3 Endpoints (base `/api/v1/care-plans`; role checked before body; creates need Idempotency-Key; state changes need If-Match)

Staff – templates
| Method | Path | Roles |
|---|---|---|
| GET | /templates | admin, clinician, triage_nurse |
| POST | /templates | admin |
| GET | /templates/{id} | admin, clinician, triage_nurse |
| POST | /templates/{id}/versions | admin |
| POST | /templates/{id}/versions/{v}/verification | clinician (+admin membership, see D3) |
| POST | /templates/{id}/publish , /retire | admin |
| PUT | /templates/{id}/offering | admin (price via catalogue, accountant read) |

Staff – enrolments & caseload
| GET | /enrolments?status&clinician=me&facility | admin, clinician, triage_nurse |
| POST | /enrolments | clinician, admin |
| GET | /enrolments/{id} | admin, clinician, triage_nurse (care team or facility membership; else break-glass) |
| POST | /enrolments/{id}/transitions (pause/resume/withdraw/discharge/complete) | clinician, admin |
| PUT | /enrolments/{id}/day | clinician, admin, triage_nurse |
| GET | /enrolments/{id}/visits ; POST /visits/{vid}/transitions (attended/missed/excused) | clinician, triage_nurse |
| POST | /enrolments/{id}/visits/{vid}/checks | clinician, triage_nurse |
| GET | /enrolments/{id}/progress (trends, adherence, attendance) | clinician, triage_nurse, admin |
| GET | /caseload/due?date ; /caseload/overdue ; /reviews/due | clinician, triage_nurse, admin |
| POST | /enrolments/{id}/reviews ; POST /reviews/{rid}/sign | clinician |
| POST | /enrolments/{id}/chat | clinician (opens Health Chat) |
| GET | /settings ; PUT /settings/{key} | admin |

Patient (portal; role `patient`, own linked patient only, pattern of `PortalAppointmentsController`)
| GET | /portal/patients/{pid}/care-plans (enrolments + next visit + tasks) | patient |
| GET | /portal/patients/{pid}/care-plans/catalogue (published, subscribable offerings of facilities the patient is linked to) | patient |
| POST | /portal/patients/{pid}/care-plans/subscriptions | patient |
| POST | /portal/patients/{pid}/care-plans/subscriptions/{id}/cancel | patient |
| POST | /portal/patients/{pid}/care-plans/{eid}/consent | patient |
| GET | /portal/patients/{pid}/care-plans/{eid}/progress , /education | patient |
| POST | /portal/patients/{pid}/care-plans/{eid}/self-reports (e.g. home BP – optional, D8) | patient |
| POST | /api/v1/revenue-cycle/portal/patients/{pid}/payment-collections (new, revenue_cycle) | patient – own invoice only, delegates to CollectionService |

All go into `openapi/opes-v1.json` and `src/test/resources/authz/expected-roles.json`.

### 2.4 Flows
- **Clinician enrolment**: pick template → consent captured (ConsentPort) → resolve day rule → generator books first N weeks via SchedulingPort (idempotent per visit seq) → patient + clinician notified (outbox).
- **Self-subscribe**: patient sees catalogue → POST subscription → enrolment `pending_consent` → consent → if priced: invoice (revenue_cycle) + MoMo collection → on collection confirmed (existing callback) → `active` → **clinician triage step** (D5: default the enrolment is `pending_review` until a clinician accepts and assigns the day; avoids unscreened patients on a clinical programme).
- **Their day**: day rule stored on enrolment; nightly job extends booked appointments to the horizon; appears on scheduling list (provider = primary clinician), on the doctor worklist (hospital_operations worklist item kind `care_plan_visit`) and as dashboard tiles.
- **Missed visits**: job at `planned_date + grace` marks `missed`, increments `missed_count`, executes `escalation_steps` (staff notification → follow_up `origin=care_plan` → supervisor). Patient gets a reschedule link (portal reschedule endpoint exists).
- **Monthly review**: job creates `review` (status due) per active enrolment per month; appears in `/reviews/due`; signing writes summary and optionally a follow-up.
- **Refills**: refill rhythm creates `refill_due` events; links to orders_medication repeat prescription where present; dispense events (outbox from pharmacy) mark collected. At a standalone pharmacy (other tenant) nothing is assumed.

### 2.5 Progress tracking
Trends of each configured check (from `check_result`, fed by vitals/labs ObservationsPort when recorded at the visit encounter), attendance % (attended / due), refill adherence % (collected on time / due). Targets drawn only if configured and `verified`; otherwise the trend shows values with no band and a "targets not configured – verification required" label.

### 2.6 Health Chat (private follow-up channel)
Finding: portal inbox is patient↔clinic (shared inbox), clinical messaging is staff-only. Proposal – **no new transport**:
- Extend portal messages with `thread_scope = care_plan` + `enrolment_id`; routing = the enrolment's care team (primary clinician + team), not the shared portal inbox. Stored in patient_engagement (owner of messaging); care_plans owns only `chat_link`.
- Opened only by a clinician (or by the patient if the template allows, D7), requires active enrolment + consent purpose `care_plan_messaging`; closes automatically when enrolment ends.
- Facility rules (settings): office hours text, expected response time, auto-reply "not for emergencies" (mandatory banner), attachments on/off, max message length. Never ad-hoc phone numbers.
- Logging: every message is part of the patient record (exportable), read receipts, audit on open/read by staff; staff outside the team need break-glass (reuse V60610 break-glass audit pattern). Staff side: a linked `care_team` clinical-messaging conversation for internal discussion (patient not a member) – existing feature.
- Push uses generic keys (no PHI in notification body), as clinical messaging already does.

### 2.7 Consent, RBAC, audit, multi-facility, offline
- Consent: enrolment and messaging purposes; withdrawal → enrolment `withdrawn`, future appointments cancelled, chat closed (history retained).
- RBAC: as table; caseload `clinician=me` default; triage_nurse can record checks and mark attendance, not enrol or sign reviews; pharmacist read-only adherence (D9); cashier only invoices.
- Multi-facility: enrolment belongs to one facility; `allowedFacilityIds()` enforced (as SchedulingService). Transfer = withdraw + re-enrol (keeps history link `transferred_from`). Template library tenant-wide, offerings per facility.
- Offline: mobile caches caseload/due list and enrolment summary read-only (offline store pattern in `mobile/src/offline`); check recording and attendance queue offline with Idempotency-Key and If-Match, conflicts surface in sync review (V1760). Enrol, subscribe, pay, sign review, chat = online only.

### 2.8 Mobile screens (Expo)
Patient: Home card "My care plans" → list → plan detail (next visit, "your day", tasks: visit/refill/education/self-report, progress charts, education, Health Chat, unsubscribe) → catalogue → subscribe (consent → price → MoMo pay → pending) → payments history (Bills.tsx reuse).
Staff: Home sections `s_carePlanDue`, `s_carePlanOverdue`, `s_reviewsDue` (plan.ts); Tasks tab gets "Care plans" queue; screens: caseload, enrolment detail (visits, record checks, trends), enrol wizard (patient → template → day → consent), monthly review form, Health Chat. Routes under `mobile/app/(staff)/care-plans/*` and `(patient)/care-plans/*`. `SCREEN_ROLES` gains `carePlans`, `carePlanEnrol`, `carePlanReview`.

### 2.9 Web needs (desktop's work)
Template builder (cadence, checks with verification step, education, team, offering/price), caseload + due/overdue boards, enrolment page, monthly review, scheduling view showing care-plan slots, facility settings for care plans and Health Chat, reports (attendance, adherence) – tab `care-plans` in `src/navigation/tabs.ts` with flag `care_plans`.

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 3. Target design – B. FACILITY-TYPE WORKSPACES

### 3.1 Facility types (full list)
Existing six: `hospital`, `health_centre`, `clinic`, `pharmacy`, `laboratory`, `imaging_centre`. Proposed addition: **`diagnostic_centre`** (lab + imaging combined; the owner's term) – or model as lab/imaging with both services (D1). Candidates for later, not now: `dental_clinic`, `maternity_home`, `mobile_outreach` (category "Mobile Outreach Fleet" exists), `chw_post`. Recommend: keep type small and use **services** to add capabilities.

### 3.2 Data model (backend becomes source of truth)
- `platform.facilities` + `facility_type varchar(30) NOT NULL DEFAULT 'hospital'` CHECK in list, + `services text[]` (e.g. `{inpatient, theatre, emar, pharmacy_retail, lab, imaging, outpatient, maternity, care_plans}`), + `version`. Backfill from `cp_tenant_profiles.category` with the same mapping as `facilityTypeOfTenant()`.
- Widen `cp_tenant_profiles.category` CHECK to include 'Clinic', 'Pharmacy', 'Imaging Centre', 'Laboratory' (fixes current DB/web mismatch) – category stays the regulatory classification, type drives the workspace.
- `platform.workspace_profile` – (profile_id, facility_type, version, definition jsonb, published) – the **default** per type shipped by migration (data, not code).
- `platform.workspace_override` – (tenant_id, facility_id NULL = all of tenant's facilities of that type, facility_type, patch jsonb, version, updated_by) forced RLS.
- `platform.facility_type_change` – audit/history (from, to, services diff, requested_by, approved_by, at).
- `cp_plans`: add `facility_type` + seed the six per-type plan ids now hard-coded in `src/platform/pricing.ts`, fee NULL (owner sets).
- Module flags stay per tenant (`tenant_feature_flags`), plus **per-facility module enablement derived**: effective = tenant flag ON AND module ∈ workspace(facility).modules. Enforced in a request filter beside `TrialScopeRoutes` (path prefix → module) so a pharmacy facility gets 404 on `/inpatient-acute/*` even if the tenant flag is on (hospital group case).

Workspace definition (jsonb, same schema for web and mobile):
```
{ type, modules:[api module names], roles:[allowed app roles],
  web:{ screens:[tab ids], menu:[{section, tabs}], landing:{role: tabId} },
  mobile:{ tabs:{role:[home,patients,tasks,inbox,more]}, home:{role:[section ids]}, queues:{role:[workQueue]} , screens:[ScreenId] },
  hidden:[explicit denies], labels:{ e.g. patient→"customer" for pharmacy } }
```

### 3.3 Endpoints
| Method | Path | Roles |
|---|---|---|
| GET | /api/v1/platform/workspace?facilityId= | any authenticated staff with membership of that facility (resolved + merged with role filter; ETag) |
| GET | /api/v1/platform/workspace/profiles | admin |
| PUT | /api/v1/platform/workspace/overrides/{facilityType} (If-Match) | admin (only narrowing or adding modules the plan includes, D11) |
| POST | /api/v1/platform/facilities/{id}/type-change (Idempotency-Key) | admin requests; platform_admin approves when plan changes |
| GET/PUT | /api/v1/platform/control-plane/workspace-profiles/{type} | platform_admin |
| cp_provision | add `p_facility_type`, `p_services` | platform_admin |
Response is role-resolved for the caller (`tabs`, `home`, `queues`, `screens`) so clients do no intersection logic. Cached on device with ETag; offline uses the last copy; on a first run with no network (or flag OFF → 404) the client falls back to today's role-only behaviour.

### 3.4 How type combines with role
Effective screens = role permissions ∩ workspace(facility type + services + override). Roles are realm-wide today; the workspace adds: (1) allowed roles per type (a `ward nurse` role does not exist at a pharmacy), (2) per-type role landing and home. Example: `pharmacist` at a hospital → home = verify STAT orders, inpatient dispensing, eMAR-linked queue; `pharmacist` at a standalone pharmacy → home = counter sales, e-prescriptions received, refills due, expiries. A standalone pharmacy **owner** = `admin` with pharmacy dashboard; **cashier** = POS/MoMo sales only. Proposed new role `pharmacy_assistant` (dispense under supervision, no controlled drugs) – D10.

### 3.5 Multi-facility, mixed types
Workspace follows the facility selected in the facility switcher (web header switcher; mobile needs one – today mobile uses membership facility implicitly). Switching re-fetches `/workspace?facilityId=` and resets navigation stack. Server enforces per request using the `X-Facility-Id`/context facility, not the client. Cross-facility views (group admin, reports) use a "Group" pseudo-workspace for admins with ≥2 facilities.

### 3.6 Mobile and dashboard reading the type
- `mobile/src/auth/roles.ts`: `staffTabsFor(roles)` → `staffTabsFor(roles, workspace)`; `canOpen` also checks `workspace.mobile.screens`; `workQueuesFor` filtered by `workspace.mobile.queues`. Shipping as OTA (JS only); fallback when endpoint 404s (flag off) = current behaviour.
- `mobile/src/home/plan.ts`: `PLAN[role]` becomes default; server `home[role]` order wins when present.
- `PractitionerService.dashboard`: computes only tiles whose module is in the facility's workspace (no ward/eMAR tiles at a pharmacy) and adds pharmacy-retail tiles (sales today, expiring stock, e-Rx received, refills due) and diagnostic tiles (samples to collect, results to release, referrals in). Add `cashier` to DASHBOARD_ROLES for pharmacy/diagnostic types.
- Web: `src/platform/facilityTypes.ts` becomes a client of the endpoint (keeps current constants as offline fallback and as the seed for the migration JSON so nothing drifts) – desktop's work.

### 3.7 Onboarding
Capture: facility type, services offered (checkboxes, pre-filled by type), licence number + regulator (pharmacy council / lab accreditation), beds (hospital only), opening hours, mobile-money merchant numbers, whether it dispenses controlled drugs, whether it accepts e-prescriptions/referrals from other tenants, care plans offered (clinic/hospital), first admin. Self-signup stays a request (server posts nothing today) → platform admin provisions with `cp_provision(p_facility_type, p_services)`; which seeds tenant flags from the profile's modules.
Type change / adding services: admin request → impact preview (modules added/removed, users whose roles become invalid, open records in removed modules e.g. active admissions) → platform approval if plan changes → applied with history row; removed modules become **read-only** (never deleting data) for a retention window; users with invalid roles are suspended for that facility, not deleted. Adding a service (e.g. a clinic adds a lab) is just `services` + flags, no type change.

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 4. Workspace matrix (defaults; overridable per tenant)

Legend W = web, M = mobile. "—" = not present / must not appear.

| Type | Default modules | Roles that exist | Must NOT appear |
|---|---|---|---|
| Hospital | everything licensed: outpatient, triage, inpatient/wards, beds, theatre, eMAR, pharmacy (inpatient + OPD), lab, imaging, maternity, care plans, billing, HR | all hospital roles | — (full) |
| Health centre | outpatient, triage, maternity/ANC, immunisation, NCD/malaria/HIV registers, care plans, pharmacy store, basic lab, CHW, billing | admin, clinician, triage_nurse, pharmacist, lab_technician, cashier, accountant, (chw) | theatre, imaging (unless service), ICU |
| Clinic | outpatient consult, triage, prescriptions, follow-ups, care plans, telehealth, small lab (service), billing | admin, clinician, triage_nurse, cashier, accountant, (pharmacist/lab if service) | wards, admissions, beds, eMAR, theatre |
| Pharmacy | POS/dispensing, stock & expiry, e-Rx received, purchase orders, suppliers, customers, refills (care-plan refill reminders if linked), MoMo sales, insurance claims, reports | admin(owner), pharmacist, pharmacy_assistant (D10), cashier, accountant | wards, admissions, eMAR, consult notes, triage, lab, imaging, prescribing |
| Laboratory | test orders & referrals in, registration, sample collection, worklist, QC, results release, referring-doctor portal, billing | admin, lab_technician, (lab_reception), cashier, accountant | wards, prescribing, eMAR, consult |
| Imaging centre | referrals in, registration, modality worklist, reporting radiologist, results release, referring-doctor portal, billing | admin, radiographer, clinician(radiologist), cashier, accountant | wards, prescribing, eMAR |
| Diagnostic centre (new, D1) | union of laboratory + imaging | union | wards, prescribing, eMAR |

Role × type home ("first glance") – web landing / mobile Home sections / mobile bottom tabs:

| Role \ Type | Hospital | Clinic / Health centre | Pharmacy | Lab / Imaging / Diagnostic |
|---|---|---|---|---|
| admin | W dash-admin; M Home: queues, beds, revenue; tabs home·patients·tasks·inbox·more | W dash-admin (clinic scope); M Home: today's visits, care plans overdue, revenue | W dash-pharmacy; M Home: sales today, low stock, expiring, e-Rx waiting; tabs home·sales·stock·more | W dash-laboratory/imaging; M Home: samples pending, TAT breaches, results to release, revenue |
| clinician | W dash-clinician; M: critical results, deteriorating, my patients, to sign | W dash-clinician; M: today's clinic, care-plan visits due, reviews due, to sign, Health Chats | — (role absent) | imaging only (radiologist): W radiology worklist; M: reports to sign |
| triage_nurse | queue, vitals due, eMAR doses | queue, vitals due, care-plan checks to record | — | — |
| pharmacist | W dash-pharmacist; M: verify STAT, dispense queue (inpatient + OPD) | dispense queue, refills due | W desk-pharmacy; M: e-Rx to fill, refills due, counter queue, controlled-drug register | — |
| pharmacy_assistant | — | — | M: counter queue, stock count tasks | — |
| lab_technician / radiographer | lab/imaging worklist, critical results to phone | basic lab worklist (if service) | — | worklist, sample collection, QC, release |
| cashier | W desk-cashier; M (new): bills to collect, MoMo pending | same | W POS; M: POS / MoMo sale, day close | W desk-cashier; M: registrations to bill |
| accountant / hr_payroll | finance / HR dashboards (web only) | same | same | same |

Mobile bottom tabs stay ≤5 (`staffTabsFor`); per type the *contents* of Tasks change (pharmacy: Sales/e-Rx/Stock; lab: Samples/Worklist/Release).

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 5. Phased roadmap

Tags: [BE] backend, [OTA] mobile JS over-the-air, [NAT] native build needed, [WEB] desktop session.

**Phase 0 – foundations (workspace first, it gates care plans' visibility)**
1. [BE] V60700 facility_type/services on facilities, widen category CHECK, backfill. 2. [BE] V60701 workspace_profile seeded (JSON from today's `facilityTypes.ts`), V60702 overrides, V60703 type-change history, V60704 cp_plans per-type seed (fees NULL). 3. [BE] `GET /platform/workspace` + facility module filter (default: filter in *report-only* mode logging would-be 404s, then enforce – D12). 4. [BE] cp_provision params. 5. [OTA] mobile reads workspace (staffTabsFor/plan.ts/canOpen) with fallback. 6. [WEB] facilityTypes.ts consumes endpoint; onboarding form captures services.
**Phase 1 – workspace per type**
7. [BE] PractitionerService tiles per type + pharmacy/diagnostic tiles; cashier dashboard. 8. [OTA] pharmacy and diagnostic Home/Tasks variants, facility switcher on mobile. 9. [BE] type-change request/approve flow. 10. [WEB] type-change UI, override editor. 11. [BE] `pharmacy_assistant` role if D10 yes (+ expected-roles.json, Keycloak realm).
**Phase 2 – care plans core (clinician enrolment)**
12. [BE] V60680-V60686 schema; templates + verification + publish. 13. [BE] enrolments, day rule generator over SchedulingService, worklist item kind, tiles. 14. [BE] jobs: missed/escalation → follow_up origin `care_plan` (V60687 alters outpatient follow_up), monthly review. 15. [BE] reminders via engagement outbox. 16. [OTA] staff caseload, enrol wizard, record checks (offline queue), review. 17. [WEB] template builder, caseload boards, review.
**Phase 3 – patient side + payments**
18. [BE] portal care-plan endpoints, consent purposes. 19. [BE] patient-initiated MoMo collection (revenue_cycle). 20. [BE] subscription lifecycle (renewal reminders, past_due → paused). 21. [OTA] My care plans, catalogue, subscribe, pay, progress, education. 22. [NAT] only if the payment flow needs a native wallet SDK / deep-link scheme change (MoMo USSD push works without) – expect none.
**Phase 4 – Health Chat, adherence, trends**
23. [BE] portal thread scope `care_plan` (patient_engagement migration in care-plan block), routing to team, settings, audit. 24. [BE] refill/adherence from dispense events; trends endpoint. 25. [OTA] Health Chat both sides, charts. 26. [WEB] chat inbox per team, adherence reports. 27. [BE] optional patient self-reports (D8).

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 6. Flyway block suggestion

Highest existing: V60610 (patient_engagement clinical messaging), V60600-04. Free blocks confirmed.

Care plans V60680-V60699
- V60680 `care_plans/…__care_plans_schema_roles.sql` (schema, grants)
- V60681 template, template_version, check_def (+ RLS)
- V60682 offering, team, team_member
- V60683 enrolment, enrolment_visit, check_result
- V60684 adherence_event, review
- V60685 subscription, chat_link
- V60686 indexes (tenant-first: caseload by clinician/status/next_visit_at; due by planned_date)
- V60687 `outpatient_clinical` follow_up: origin `care_plan` + `care_plan_enrolment_id` (CHECK rewrite, NOT VALID then validate – V60593 pattern)
- V60688 `patient_engagement` portal message `thread_scope`, `enrolment_id`
- V60689 `revenue_cycle` patient-initiated collection columns (initiated_by_subject) if needed
- V60690 consent purposes `care_plan_programme`, `care_plan_messaging`
- V60691 flag registration `api.care_plans` (default OFF) + whitelist union
- V60692 settings keys (UNSET) for care plans
- V60693 hospital_operations worklist item kind `care_plan_visit`
- V60694 staff_notification category additions if needed
- V60695-99 reserve
Workspaces V60700-V60709
- V60700 facilities.facility_type, services, version + backfill; widen cp_tenant_profiles.category
- V60701 workspace_profile + seed (six/seven types)
- V60702 workspace_override (RLS)
- V60703 facility_type_change history
- V60704 cp_plans.facility_type + per-type plan rows (fee NULL)
- V60705 cp_provision / cp_list functions with type & services (new signatures, old ones kept)
- V60706 module→path registry for the facility filter (if table-driven)
- V60707 pharmacy_assistant login role (if D10)
- V60708-09 reserve

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 7. Decisions for the owner (recommended default in bold)

| # | Decision | Recommendation |
|---|---|---|
| D1 | Diagnostic centre: new type or lab/imaging + services | **New type `diagnostic_centre` = lab ∪ imaging**; keep lab and imaging types |
| D2 | Workspace override power for tenant admins | **Narrow only + toggle modules already in plan**; widening needs platform admin |
| D3 | Who verifies clinical checks/targets in a template | **A clinician with admin rights at that facility; publish blocked until verified**; targets optional |
| D4 | Template scope | **Tenant library + per-facility offering** |
| D5 | Self-subscription | **Allowed only for templates marked subscribable; enrolment waits for clinician acceptance** |
| D6 | Subscription renewal | **Manual renewal with reminders (no auto-debit)** in v1 |
| D7 | Can the patient open a Health Chat? | **Clinician opens; patient replies; template may allow patient-initiated** |
| D8 | Patient self-reported values (home BP/glucose) | **Phase 4, shown as "patient-reported", never used for alerts** |
| D9 | Pharmacist access to care-plan adherence | **Read-only refill view at the same tenant** |
| D10 | New role `pharmacy_assistant` | **Yes**, plus optional `lab_reception` later |
| D11 | Per-facility module enforcement on the server | **Yes, after a report-only fortnight** |
| D12 | Type change for a facility with live data | **Allowed with read-only retention of removed modules; platform approval when plan changes** |
| D13 | Price per type (now in pricing.ts) | **Move to cp_plans, fees NULL until owner sets** |
| D14 | Missed-visit grace and escalation defaults | **UNSET; facility must configure before activation** |
| D15 | Care-plan visit cadence on non-working days | **Shift to next working day per facility calendar** |

---------------------------------------------------------------------------------------------------------------------------------------------------------

## 8. Risks

1. **Three sources of truth for facility type** (web constants, DB category, mobile none) – drift. Mitigation: seed migration JSON generated from `facilityTypes.ts`, contract test comparing both.
2. **DB category CHECK rejects non-hospital categories** – provisioning a pharmacy fails server-side today; must fix before any onboarding work.
3. **Turning on server-side per-facility enforcement** can 404 screens real users use (hospital groups with mixed types). Report-only phase first.
4. **Clinical safety**: plan targets/checks entered from memory. Mitigation: no seeds, verification gate, "verification required" labels, audit of who verified.
5. **Recurring booking volume** (open-ended plans × patients) – rolling horizon, not full series; capacity checks with overbooking setting.
6. **Health Chat liability**: patients using chat for emergencies, after-hours expectations. Mandatory banner, response-time setting, auto-close, audit.
7. **Payments**: patient-initiated MoMo widens revenue_cycle attack surface (pay someone else's invoice, phone spoofing). Own-invoice check, amount = invoice balance, idempotency, provider callback is the only success.
8. **Follow-up endpoint has no If-Match** (any→any status) – concurrent edits on care-plan follow-ups; fix or route through care_plans.
9. **Roles are tenant-wide realm roles**: a user who is pharmacist at the hospital and owner at the group pharmacy needs per-facility roles eventually; v1 workspace filters by facility but cannot grant different roles per facility (document limitation; later: roles in user_memberships per facility).
10. **Offline**: stale workspace after a type change; ETag + forced refresh on facility switch; offline-queued checks against a withdrawn enrolment → sync conflict.
11. **Scope creep** with existing registers (NCD/HIV/ANC) – link only; reporting stays in registers.
12. **Mobile native**: if facility switcher or new routes need native modules → none expected; keep within OTA.
