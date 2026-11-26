# Nurse account audit (`triage_nurse`), 2026-11-26

Scope: the nurse's landing dashboard and the 10 screens in the nurse menu (`src/navigation/menus.ts:64-67`). I read the frontend and the
Java role checks, then ran the web app headless as a nurse with the server modules ON (mock API) and OFF (device only).
Screenshots are in `docs/audits/img/`.

The question was whether a nurse can do a full shift on the web. **The answer is no.** The device-only (offline) mode mostly works, but it
relies on demo defaults. With the server modules switched on, which is how real hospitals will run, the server refuses the nurse's core
actions with 403.

Severity: **B** = blocker (the workflow can't be finished, or the data is wrong), **M** = major gap or misleading, **m** = polish.

---

## 1. Cross-cutting root causes (fix these first)

| # | Sev | Finding | Evidence |
|---|---|---|---|
| X1 | B | **The server role lists leave out `triage_nurse` on the routes the nurse UI calls.** Affected: the triage queue read and save, the patient read, and the inpatient wards, beds, admissions and nursing notes. The nurse gets 403 and the screens quietly fall back to stale device data. | `TriageService.java:67-68` (READ = admin, clinician, saas_admin; WRITE = clinician). `InpatientService.java:46-47`. `PatientService.java:34` |
| X2 | B | **The frontend role checks don't match the server.** Some UI hides actions the server allows: the triage desk check-in and complete (`DeskQueue.tsx:27` vs `WorkflowService.java:37-39`) and Standards (`standardsApi.ts:31-33`). Other UI shows actions the server refuses: Referrals, Admit, Discharge, Mark clean, and the eMAR new-order form. | see sections 3-6 |
| X3 | B | **Nurse-specific server routes exist but nothing on the web calls them.** These are `POST /nursing/preconsults`, handovers, my-shifts, my-notifications, bed transfer and census sign-off. | `ConsultationControlsController.java:73-81`, `MobileNotesService:37`, `InpatientControlsController:53-112` |
| X4 | B | **Demo values are saved as real clinical data.** Pre-filled vitals (BP 128/82, HR 78…), substituted defaults when fields are empty, and fixed author names ("Nurse Beatrice", "Infirmière Fatima Zahra", "Dr. Kwame Mensah") all end up in the record. | `InpatientWardManager.tsx:84,91-95,246,249-253`. `TriageStation.tsx:316`. `ClinicalIntakeWizard.tsx:270,304,306` |
| X5 | B | **The nurse cannot find a patient on the server.** The `directory` tab and `GET /patient-access/patients` exclude the nurse. The top-bar search and quick view only read the device copy, so on a fresh device the nurse finds nobody. "Register new patient" sends the nurse to the directory, which the nurse cannot open. | `tabs.ts:62`. `TopBar.tsx:173-186`. `QuickViewDrawer.tsx:143`. `TriageStation.tsx:220` |
| X6 | M | **Many places are English only.** The intake wizard has no `language` prop at all (`App.tsx:629`). The emergency broadcast modal ignores its language. TopBar labels are untranslated. Español, Pidgin and Fulfulde are offered but these screens don't translate into them. | sections below |

## 2. Nurse dashboard (`dashboards/clinical.tsx:303-566`)

| Sev | Finding |
|---|---|
| B | **The KPI tiles and the widgets disagree on the same screen.** The tiles, gauge, acuity bars and 7-day chart read only the device store (`:431-443`). The widgets below them read the server. In the screenshot the tiles say "1 pending, 2 emergency" while every widget says "0, Nothing waiting". |
| M | **Three widgets show the same list.** "Patients waiting triage", "Vitals due" and "Pending triage tasks" are all "preconsults with no vitals" (`queueSpec(false)`, `vitalsDueSpec`, `pendingTriageTasksSpec`). "Clinical alerts" repeats the "Emergency & urgent" tile. |
| M | **The eMAR widgets are invented or unreadable.** Offline, "overdue" is a guess from a regex over nursing-note text (`:327-343`). On the server, the rows show the raw `patientId` (`:317`). Both link to `ipd` rather than to a medication record. |
| M | **The "Patient Health Summary" quick action opens an arbitrary patient.** It opens `queue[0]` or the first patient in the database (`:443`). |
| M | **The "Encounters today" tile opens Clinical intake** (`:478`), which is a doctor workflow (see 4). |
| M | **Nurse essentials are missing.** There is no handover, no NEWS2 or deteriorating patients, no "my shift / my ward", no notifications, and no "start triage" call to action on a waiting patient. |
| m | The acuity bars map emergency/urgent/routine onto ESI 1-2 / 3 / 4-5, but the triage form doesn't use ESI. The offline labels "Overdue" and "Due next hr" are English only (`:340`). The KPI grid leaves an empty column at 1366 px. |
| m | **The phone layout is broken in places.** The top bar overlaps the logo and clips the language select. The bottom bar shows two identical truncated labels, "Triage …" and "Triage …", for *Triage queue* and *Triage and vitals*. |
| m | **The desktop top bar overlaps itself** at 1366 px. The tab strip runs under the search box ("Triage and vitals" collides with "Search patients"). |

![desktop](img/nurse-dashboard-desktop.png)

## 3. Triage and vitals (`TriageStation.tsx`)

- **B: saving triage returns 403.** The save goes to `POST /preconsults` (clinician only). It should go to `/nursing/preconsults`. The queue read and patient read also return 403 and fall back to the device copy (X1).
- **M: the queue's "Consult" button is a dead end for a nurse.** It only shows a "restricted to clinicians" toast (`:482`, `App.tsx:233`).
- **M: the nurse can't set or override acuity or choose where the patient goes** (doctor, ED or admission). After saving, the screen doesn't say where the patient went.
- **M: "Early warning score" is a home-made heuristic, not NEWS2** (`offlineSqlEngine.ts:1857`). There is no AVPU or supplemental-oxygen input. The server already computes NEWS2.
- **M: offline mode saves fake data.** It creates a random fake National Health ID, stores a missing phone as `'N/A'`, and fixes the recorder name.
- **m: smaller issues.**
  - The pain slider's minimum is 1, so 0 can't be recorded (`:609`).
  - There is English-only text and placeholders such as "+1 555".
  - Symptoms are stored as translated labels.
  - "No patients waiting" shows while the queue is still loading.

## 4. Clinical intake (`ClinicalIntakeWizard.tsx`)

- **B: this is a doctor workflow sitting in the nurse menu.** It covers ICD-10, drug treatment plans, the encounter and the admission. All of these return 403 for a nurse.
  - Proposal: remove it for nurses, or cut it down to patient + vitals + handoff.
- **B: an offline save invents clinical content.** The exam defaults to "Alert, oriented…", the diagnosis to "Uncomplicated clinical presentation", the duration to 2 days, and the walk-in form is pre-filled with Douala data.
- **M: the screen is not bilingual.** There is no `language` prop.
- **M: vitals are not validated.** A cleared field is saved as 0. The "MEWS/ETAT n/10" label doesn't match the scoring code.
- **m: design and access.**
  - It uses raw Tailwind instead of the `ui/` primitives, and labels have no `htmlFor`.
  - The 5-step stepper is cramped on phones.
  - The footer is hard-coded to "MINSANTE SIG-P v2.0".
  - The tab is not wrapped in `RoleGuard`.

## 5. Wards and admissions + eMAR (`InpatientWardManager.tsx`, `EmarPanel.tsx`)

- **B: every inpatient read and write returns 403 for a nurse** (X1). The nursing round can't be saved.
- **B: the web eMAR can't give high-alert drugs.** It sends the deprecated `secondCheckerId`. It has no witness step (`POST …/witness`), no safety check and no allergy-override reason. Mobile already has all of these.
- **M: eMAR is hard to find and hard to read.**
  - It sits inside the ward page and only appears when `api.emar` is on.
  - It lists every patient's doses together, showing raw patient IDs and ISO times.
  - It has no overdue highlight and no history of doses already given.
  - One set of wristband fields is shared by all rows, and the "not given" reasons show as raw codes.
- **M: nurses see buttons the server will refuse.** These are the "New medication order" form, Admit, Discharge and Mark clean.
- **M: a single click on a "cleaning" bed marks it clean**, with no confirmation. The bed card is a `div` that can't be reached by keyboard (`:549-558`).
- **M: the server takes the note author's name from the request body** instead of the signed-in user (`InpatientService.java:218`).
- **M: the round form can't support NEWS2.** It has no respiratory rate, AVPU or pain fields. The rounds counter is always 0 in server mode.
- **m: smaller issues.**
  - The common diagnoses and the discharge summary template are French only.
  - The Paediatrics and Oncology panels are stacked on top of the ward page.
  - The eMAR table overflows on phones.

## 6. Other screens in the nurse menu

| Screen | Sev | Finding |
|---|---|---|
| Triage queue (`DeskQueue`) | B | **The screen shows the nurse as "Read-only"**, but the server allows check-in and complete. There is no "Start triage" action on a row. |
| Admission desk | B | **Always 403.** The server gives nurses only the TRIAGE queue (`WorkflowService.java:34`). Remove it from the menu, or grant access on the server. |
| Standards | B | **The page is blank or says "role cannot open"** even though it is in the nurse menu. The server allows nurse read and POST for 4 modules. ![](img/nurse-standards-blank.png) |
| Appointments & referrals | B | **The Referrals tab is shown, with create, accept and complete, but the server is admin/clinician only.** |
| Appointments & referrals | M | **Every form asks for raw IDs.** Patient, facility, visit type, provider and room are free text, and the facility isn't taken from the session. Statuses show as raw codes. There is no loading state. |
| ED board | M | **It is read-only and has no triage colour.** It reads `t.priority`, which is not a field on the queue ticket. ED patients are found by guessing service-point codes. Rows can't be clicked. |
| Facility overview | M | **Tiles link to `scheduling`, `consult` and `alerts`**, so the nurse lands on "Not authorised". Most numbers come from the device only. "Visits today" falls back to *all* encounters when there are none today. |
| Cold chain | M | **A nurse's fridge readings stay on the device.** The server path is admin/clinician only. `recordedBy` is never saved. |
| Emergency broadcast | M | **The modal is English only and uses invented data.** Its locations are made up ("Mobile Van Surgical Pod") and the initiator is hard-coded ("Charge Nurse"). |
| Quick view | M | **Two buttons go to the same screen, and one is mislabelled.** "Open Patient Directory" actually goes to triage. The "Lab" link is forbidden for a nurse. |
| Standards, Scheduling, eMAR, desks | m | **They don't use the shared `ui/` components.** They use `wiring/kit` or `wiringUi` with indigo or teal ad-hoc styles, so they look different from the ED board and Cold chain. |

## 7. Missing nurse features (backend status)

| Feature | Web | Backend |
|---|---|---|
| Per-patient MAR + dose history | partial | yes |
| High-alert witness / safety check / witness PIN | none | yes (mobile has it) |
| Shift handover (SBAR) | none | yes, nurse allowed (mobile has it) |
| NEWS2 / deterioration alerts | none | yes, but nurse excluded (`News2Service:23`) |
| Inpatient observation chart / vitals trend | none | yes (`vitals-history`, `PatientVitalsTrend` exists) |
| Fluid balance, care plan, Braden, Morse falls, wound care, IV, glucose, transfusion, discharge checklist | none | yes (nursing form records), but nurse excluded as writer |
| Bed transfer, reservations, census sign-off | none | yes, nurse allowed |
| My shifts / leave / unavailability | none | yes, nurse allowed |
| Notifications bell | none | yes, nurse allowed |
| Internal messaging, follow-ups, maternity/immunisation programmes | not allowed (STAFF = admin, clinician) | review |

## 8. Proposed order of work for this PR

1. **Roles.** Align server and UI role lists for the nurse in one place: the triage, patient read/search, inpatient read and notes, NEWS2, nursing form records, standards, desks and cold chain. Then add the cases to the authorization-matrix e2e (`AuthorizationMatrixE2eTest`, `expected-roles.json`).
2. **Triage flow.** Save through `/nursing/preconsults`, add a nurse patient search, replace "Consult" with "Re-triage", add an acuity override and destination, and show NEWS2 from the server.
3. **Demo data.** Remove every demo default and fake author. Required fields stay empty, and the author comes from the session.
4. **Dashboard.** Make the dashboard read one source. Merge the three duplicate widgets. Add NEWS2/deteriorating, handover and my-shift widgets. Fix patient names in eMAR.
5. **eMAR.** Build a per-patient MAR from the bed card, port the witness, safety-check and allergy-override flow from mobile, and hide the ordering form.
6. **Ward nursing.** Add handover (SBAR), an observation chart, fluid balance and care-plan forms on the existing backend, plus bed transfer.
7. **Menu cleanup.** Drop or fix Clinical intake and the Admission desk for nurses, hide Referrals, and guard the Facility overview links.
8. **Account.** Add "My shifts" and a notification bell.
9. **Polish.** Fix the top bar overlap (desktop and phone) and the bottom-bar labels. Move the screens to the `ui/` components. Finish i18n (intake, emergency modal, TopBar) and hide the untranslated languages.
