# Care plans: web spec (desktop session)

Backend: branch `feat/care-plans`, module `care_plans`, flag `api.care_plans` (default OFF; 404 when off). Patient paths also need `api.patient_engagement`; payment also `api.provider_adapters`.
Base path `/api/v1/care-plans`. All writes: `Idempotency-Key` on creates/actions, `If-Match: <version>` on state changes (409 on mismatch). Errors are RFC 9457 (`title` = kind:
`NOT_FOUND`, `FORBIDDEN`, `FACILITY_FORBIDDEN`, `INVALID`, `VERSION_CONFLICT`, `IDEMPOTENCY_CONFLICT`, `STATE_CONFLICT`, `NOT_CONFIGURED`). The OpenAPI (`openapi/opes-v1.json`, tag
`care_plans`) and `src/api/generated/opes-v1.d.ts` are regenerated on the branch. Add a tab `care-plans` in `src/navigation/tabs.ts`, gated by flag `care_plans` and roles below.

No clinical number may be pre-filled by the web: every check, target, cadence, grace period and escalation step is entered by the facility. Show "verification required" wherever a
version is unverified.

## 1. Template builder (admin)
- List: `GET /templates?status=draft|published|retired` (cursor). Columns: code, name (EN/FR), condition tag, visibility, status, current version, published version.
- Create: `POST /templates` body `{code, nameEn, nameFr, conditionTag (diabetes|hypertension|hiv|antenatal|asthma|ckd|tb|other — a label only), visibility (staff_only|patient_subscribable), definition, checks[]}`.
  - `definition`: `{cadence:{kind: weekly|every_n_days|monthly_day, value}, durationMonths|null, monthlyReview: bool, refillEveryDays|null, allowPatientChat: bool, education:[{titleEn,titleFr,bodyEn,bodyFr}]}`.
  - `checks[]`: `{code (a-z0-9_), labelEn, labelFr, kind: numeric|coded|boolean|free_text, unit, source: vitals|lab|manual, targetLow?, targetHigh?, targetNote?}` — targets numeric only, optional, never defaulted.
- Edit = new version: `POST /templates/{id}/versions` (If-Match = template version) with `{definition, checks}`. Versions are immutable; show a version history (from `GET /templates/{id}` → `versions[]`).
- UI: cadence picker, duration, monthly review toggle, refill rhythm, education editor (EN+FR), check table with a per-row "verification required" chip, patient-chat toggle (D7).

## 2. Verification and publishing (D3)
- `POST /templates/{id}/versions/{versionNo}/verification` body `{note}` — only a user holding BOTH `clinician` and `admin`; anyone else gets 403 ("clinician who also holds admin rights").
  Show verifier + time + note on the version.
- `POST /templates/{id}/transitions` body `{action: publish|retire}` (If-Match). Publish fails with 409 `VERIFICATION_REQUIRED` when the current version is unverified: disable the
  button and explain. Retire stops new enrolments only.

## 3. Facility offerings and pricing (admin)
- `GET /templates/{id}/offerings` (one per facility).
- `PUT /templates/{id}/offering` (If-Match 0 creates, else the offering version) body `{facilityId, priceXaf|null (null = not charged; leave blank until the facility decides), billingPeriod
  (monthly|quarterly|programme; required with a price), visitTypeCode (scheduling visit type), slotMinutes, missedGraceDays, escalationSteps:[{afterDays, action: notify_clinician|create_follow_up|notify_supervisor}], capacity}`.
- `POST /offerings/{id}/transitions` `{action: activate|deactivate}`. Activation returns 409 `NOT_CONFIGURED` until visit type, grace days, escalation steps AND the facility setting
  `generation_horizon_weeks` are set (D14: no defaults). Show a checklist of what is missing.
- Facility settings: `GET /settings?facilityId=`; `PUT /settings/{key}?facilityId=` body `{value|null}` (If-Match 0 when never set). Keys: `generation_horizon_weeks` (1–26),
  `chat_banner_en`, `chat_banner_fr` (non-emergency banner text), `emergency_number`, `reply_time_en`, `reply_time_fr` (expected reply time shown to patients), `renewal_reminder_days`.
  All blank until set; the apps always show their own "not for emergencies" notice in addition.

## 4. Caseload and boards (admin, clinician, triage_nurse)
- Enrolments: `GET /enrolments?status&mine=true|false&patientId` (cursor; non-admins always see their own care-team caseload).
- Boards: `GET /caseload/due?from&to&all` (≤31 days), `GET /caseload/overdue` (missed visits), `GET /caseload/summary` (counts), `GET /reviews/due`.
- Enrolment page `GET /enrolments/{id}` → `{enrolment, visits, subscription, chatOpen}`; progress `GET /enrolments/{id}/progress` (trends per configured check; target band only when
  `verificationRequired=false`; attendance %, refill adherence %; `registryKind/registryRef` = link to the NCD/HIV/pregnancy/TB register record — open the register page, do not copy).
- Enrol: `POST /enrolments` `{patientId, templateId, facilityId, primaryClinicianId?, careTeam[], dayRule:{weekday|monthDay, time "HH:mm", timeZone IANA}, startDate?, registryKind?, registryRef?}`
  (clinician, admin). Visits are booked through outpatient scheduling: a full slot leaves the visit `planned` with `bookingError` — show it and let staff rebook via the schedule.
- Self-subscriptions to accept (`status=pending_acceptance`): `POST /enrolments/{id}/acceptance` (clinician; If-Match) `{dayRule, primaryClinicianId?, careTeam?, startDate?}`.
- Transitions: `POST /enrolments/{id}/transitions` `{action: pause|resume|withdraw|discharge|complete|decline, reason}`; change day `PUT /enrolments/{id}/day` `{dayRule, from?}`.
- Visits: `POST /enrolments/{id}/visits/{visitId}/transitions` `{action: attended|missed|excused}` (clinician, triage_nurse). Checks: `POST /enrolments/{id}/checks` `{visitId?, values:[{code, valueNum|valueText, source, sourceRef}]}`.
- Refills: `GET /enrolments/{id}/refills` (pharmacist read-only too, D9); `POST /enrolments/{id}/refills/{refillId}/collection` `{dispenseRef}`.
- Scheduling view: care-plan appointments are ordinary appointments (provider = primary clinician, channel desk); no change needed beyond optionally labelling them from `care_plans.visit.booked` events.
- Missed-visit escalations create outpatient follow-ups with `origin = care_plan`; the follow-ups board should show that origin. Their status endpoint now REQUIRES `If-Match` for
  care-plan follow-ups (optional for the old origins): send the follow-up `version`.

## 5. Monthly review (clinician)
- `POST /enrolments/{id}/reviews` `{period?}` opens/returns the month's review; `GET /enrolments/{id}/reviews`.
- `POST /reviews/{reviewId}/sign` (If-Match) `{summary, decisions?, followUpDue?, followUpReason?}` — the follow-up pair raises one outpatient follow-up.

## 6. Health Chat inbox (care team)
- `POST /enrolments/{id}/chat` (clinician on the team) opens it; `GET /enrolments/{id}/chat/messages` (cursor) returns the thread, banner/emergency number/reply time and `shares[]`
  (the disclosure log of results the patient shared: recipient, item, first viewed); reading stamps `first_viewed_at`. `POST /enrolments/{id}/chat/messages` `{body}` (Idempotency-Key).
- These threads are NOT in the shared portal inbox any more (`thread_scope = care_plan` is filtered out of `/patient-engagement/portal-messages`). Staff-internal discussion stays in secure comms.

## 7. Billing (cashier, admin)
- `GET /subscriptions?status` (cursor): no clinical content. Invoices are ordinary revenue-cycle invoices (one per period, issued when the patient pays); renewal is manual (D6).

## 8. Reports (later)
- Attendance and refill adherence per plan/facility from the progress endpoint; outbox events `care_plans.*` (see `docs/events/domain-events-v1.json`).
