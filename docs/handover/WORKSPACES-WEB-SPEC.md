# Workspaces: web spec (desktop session)

Backend branch: feat/workspaces. Owner approach: SERVICES-BASED, HIDE, NEVER BLOCK. The server never blocks by type or services; RBAC and
module flags stay the enforcement. Services only decide what is SHOWN.

## 1. Server contract
- `GET /api/v1/platform/workspace?facilityId=` (every staff role; ETag, `If-None-Match` -> 304). Response `Workspace`:
  `facilityId, facilityType, services[] (enabled optional), commonServices[], roles[], modules[], web{screens[], landing}, mobile{tabs, screens, queues},
  home[{id, route}], quickActions[{id, route}], catalogueVersion`.
  - `web.screens` is filtered by SERVICES ONLY (not by role): the web still intersects with its permission system (`canSeeTab`).
  - `web.landing` = per-type landing for the caller's primary role (pharmacy admin -> dash-pharmacy, imaging/diagnostic clinician -> radiology), or null.
  - Type dashboards (dash-pharmacy, dash-laboratory, dash-imaging) are only listed for their type.
- `GET /api/v1/platform/facilities/{id}/services` (admin): `facilityType, services, commonServices, typeDefaults, available[{key, common, labelEn, labelFr}], version`; ETag = version.
- `PUT /api/v1/platform/facilities/{id}/services` (admin): body `{services[], facilityType?, reason?}`, headers `If-Match: <version>` and `Idempotency-Key` (both required).
  412 on stale version, 409 on key reuse with another body, 400 on an unknown service. Common services are ignored (always on). Audited, outbox event.
- Provisioning `POST /api/v1/platform/control-plane/tenants` accepts `facilityType` (hospital, health_centre, clinic, pharmacy, laboratory,
  imaging_centre, diagnostic_centre) and `services[]`; defaults: type from category, services from the type. Categories now include
  Clinic, Pharmacy, Laboratory, Imaging Centre, Diagnostic Centre (the DB used to reject them).
- Services: common = patient_directory, staff_hr, billing, health_chats, settings, reports, notifications, profile. Optional = consultation, triage,
  emergency, pharmacy_dispensing, laboratory, imaging, inpatient, theatre, maternity, immunisation, care_plans, telehealth, community_outreach.
  Type defaults: hospital = all; health_centre = consultation, triage, pharmacy_dispensing, laboratory, maternity, immunisation, care_plans,
  community_outreach; clinic = consultation, triage, laboratory, care_plans, telehealth; pharmacy = pharmacy_dispensing; laboratory = laboratory;
  imaging_centre = imaging; diagnostic_centre = laboratory, imaging. Existing facilities were backfilled with ALL services.

## 2. src/platform/facilityTypes.ts reads the server workspace
- Add `diagnostic_centre` to `FacilityType`, `FACILITY_TYPES`, labels (EN "Diagnostic centre", FR "Centre de diagnostic"), `FACILITY_ROLES`
  (lab ∪ imaging), `FACILITY_ADMIN_MENU` (lab + imaging today sections), `CATEGORY_FOR_TYPE` ('Diagnostic Centre'), and the inference regex /diagnostic/i
  (before imaging/lab, as the server does).
- New `useWorkspace(facilityId)` (react-query, keyed by facility from the header switcher; send If-None-Match with the cached ETag). On 404/403 or offline
  with no cache, fall back to today's constants (`SCOPED_SCREENS` etc. stay as the offline fallback; do not delete them).
- `canSeeTab` (src/navigation/permissions.ts) = role permission AND (workspace ? `web.screens` includes tab (or a dynamic reg-/clin- id whose module is in
  `modules`) : `facilityIncludesTab(type)`). `landingTab` uses `web.landing` first. `menuFor` drops tabs not in `web.screens`.
- Switching facility refetches and resets navigation to the new landing.
- Add `pharmacy_assistant` to `AppRole`, role labels (EN "Pharmacy assistant", FR "Aide en pharmacie"), `FACILITY_ROLES.pharmacy`, and the user-membership
  role picker (grantable by a tenant admin). Its screens: desk-pharmacy (counter), pharmacy stock read, directory; never the verify action.

## 3. Onboarding services step
- In the tenant-onboarding wizard (and signup request form), after the facility type: a "Services" step with checkboxes from
  `available` (optional ones), pre-ticked with the type's defaults (`typeDefaults` or the table above); common services shown as always-on (disabled, ticked).
- Post `facilityType` + `services` with the provisioning body. Category select gains the 5 new categories.

## 4. Settings: enable / disable services
- New screen under facility-settings (admin): per facility (switcher), list optional services with toggles, labels EN/FR from `available`, and the
  type select. Save = PUT with `If-Match` = version and a fresh `Idempotency-Key`; on 412 reload and show "changed by someone else".
- Copy must say: "Turning a service off hides it from menus and home screens. No data is deleted and you can turn it back on at any time."
  FR: "Désactiver un service le masque des menus et des écrans d’accueil. Aucune donnée n’est supprimée et vous pouvez le réactiver à tout moment."

## 5. Pricing per type moves to the server (D7)
- V60706 adds `cp_plans.facility_type` and the plans `plan-health-centre, plan-pharmacy, plan-laboratory, plan-imaging-centre, plan-diagnostic-centre,
  plan-clinic, plan-hospital` with `monthly_fee_xaf = NULL` (no price shipped).
- `src/platform/pricing.ts`: in server mode read prices from `GET /platform/control-plane/plans` by plan id (same ids); a NULL fee shows "price not set"
  (do not fall back to the hard-coded XAF numbers in server mode); the platform admin sets them with `PUT /plans/{id}/price`. Keep the constants only for
  offline/demo mode. Add the diagnostic-centre plan.
- Follow-up (backend, not done): expose `facilityType` on the plans list response; until then map by plan id.

## 6. Not in this phase
- Tenant override editor (table platform.workspace_override exists, narrow-only per D2; no endpoint yet).
- Server-side per-facility blocking (D11) is explicitly OFF per the owner.
