# Doctor account audit (`clinician`), 2026-11-26

Scope: the doctor's dashboard and every screen in the doctor menu (`src/navigation/menus.ts`). This covers consultations, the doctor
queue, orders and results, the patient chart, follow-ups, referrals, telehealth, wards, medication orders, the ED and theatre boards,
specialised programmes and paediatrics.

Method: I read the code and compared every action the screens offer with the server role lists
(`src/test/resources/authz/expected-roles.json`). The format is the same as the [nurse audit](NURSE_ACCOUNT_AUDIT.md).

**Answer: a doctor can't run a clinic day on the web yet.** Unlike the nurse, the server already lets the doctor do most of the work:
encounters, prescriptions, lab orders, referrals, admission requests and telehealth. The blockers are in the web app:

- the consultation screen loses its draft;
- demo text is saved as clinical notes;
- there's no allergy check when prescribing;
- the doctor queue can't open a consultation;
- discharge and bed transfer can't both work;
- paediatric dosing invents a weight when none is recorded.

Severity: **B** = blocker, **M** = major, **m** = polish.

## 1. Cross-cutting

| # | Sev | Finding | Evidence |
|---|---|---|---|
| C1 | B | **Discharge and bed transfer can't both work.** Both depend on the per-hospital `inpatient_bed_controls` setting. With it on, the server refuses the plain discharge and requires a structured discharge, which no web screen offers. With it off, bed transfer is refused (403). | `InpatientService.java:166`, `InpatientControlsController.java:16,76`, `TransferBedDialog.tsx:46` |
| C2 | B | **Demo text is saved as clinical data.** Examples: exam notes "Patient examined, findings consistent…", complaint "Medical consultation", follow-up on at +7 days, every drug "500mg", fake signers "Dr. Kwame Mensah / CM-ONMC-4821", ANC values (EDD 2027-05-15, G2P1), HIV values (VL 20, CD4 520), and fallbacks `\|\|1/20/500`. | `DoctorConsultation.tsx:202-215,356-357,456-457,502-503`, `DocumentTemplates.tsx:107-108`, `LabManagementDashboard.tsx:539,1050`, `SpecializedClinics.tsx:176-183,265-274`, `ClinicianCommunication.tsx:100`, `OutreachReports.tsx:316`, `ResourcePlanner.tsx:47,69` |
| C3 | B | **Patient lookups read the device copy in server mode.** This affects the quick view, the top-bar search, the consultation picker, the chart, programmes and telehealth. An ED row or server widget can't open the patient. | `QuickViewDrawer.tsx:144`, `TopBar.tsx:190`, `DoctorConsultation.tsx:149`, `PatientDirectory.tsx:57-59`, `SpecializedClinics.tsx:142`, `RemoteConsult.tsx:125` |
| C4 | M | **Screens offer actions the server refuses.** Public-health alert creation is admin only. Roster editing in the resource planner is admin/HR only. Lab "bench" actions are shown to the doctor. Follow-up SMS and video buttons are shown in server mode. | `PublicHealthAlerts.tsx:105`, `ResourcePlanner.tsx`, `LabManagementDashboard.tsx`, `FollowUpTracker.tsx:296` |

## 2. Consultation (`DoctorConsultation.tsx`)

- **B: the consultation reloads itself and loses the draft.** The modal is keyed on `dataVersion` (`App.tsx:474`). "Send to laboratory" wipes the diagnosis and prescriptions.
- **B: a failed prescription order is never shown.** `sendRxOrder` runs after the screen has already reloaded (`:469-477`), so the error and the retry button are lost. The doctor believes the pharmacy has the order.
- **B: no allergy or interaction check when prescribing** (`:346`). The server's `medication-safety/checks` route allows the doctor.
- **M: weak data entry.**
  - There's no chief-complaint field.
  - The diagnosis is free text (no ICD-10), and the quick-pick list is English only.
- **M: the consultation doesn't show enough of the patient.**
  - There's no NEWS2, respiratory rate, past visits or chronic conditions.
  - The decision-support alerts are computed on the device even in server mode.
- **M: ordering is limited.**
  - Imaging, admission and discharge can't be ordered from the consultation.
  - Lab orders have no urgency.
- **M: after saving, the same patient stays open.** The slip is headed "Mobile Medical Van Unit #MC-04", and the prescription panel mentions "van stock".
- **m: text and accessibility.**
  - Labels, placeholders and helper messages are English only.
  - The modal has no Escape key and no focus trap.
  - The header uses an emoji instead of an icon.

## 3. Doctor queue and dashboard

- **B: the doctor queue is a dead end.** There is no "Open consultation". "Mark done" closes the queue item without an encounter (`DeskQueue.tsx:216-218`).
- **B: the dashboard tiles read the device and the widgets read the server** (`clinical.tsx:704-718`). This is the same split we fixed for the nurse.
- **M: "Next patient" can be an arbitrary patient.** It falls back to the first patient on the device (`:719`), and the QR lookup only reads the device.
- **M: widgets mislead.**
  - Referrals link to telehealth.
  - Prescription rows show raw IDs.
  - The lab widgets filter only page 1 of the lab orders.
  - There's no critical-result acknowledgement.

## 4. Orders, results, chart, follow-ups, telehealth

- **B: Directory "Schedule follow-up" always writes to the device**, using an invented encounter ID. Staff names are hard-coded, and "today" is fixed at `'2026-11-10'` (`PatientDirectory.tsx:277,612-635`).
- **M: the ordering desk asks for raw IDs.** The doctor types encounter, medication, facility and prescriber IDs, and the screen says there's no allergy check.
- **M: lab and radiology.**
  - The report shows a fake signer.
  - The doctor has no acknowledgement or sign-off.
  - Imaging orders need a typed patient ID; the device default is `p-101`.
- **M: follow-ups.**
  - "Escalate to consult" isn't wired, although the server route exists.
  - On the device, SMS is logged as "delivered" though nothing is sent.
- **M: telehealth is simulated.**
  - It uses a list of 6 fake specialists and a fake meeting URL.
  - The server's `telehealth/sessions` and join-token routes are never called.
  - The screen is mostly English.

## 5. Wards, medication orders, ED, theatre

- **B: there's no doctor's ward-round or progress note.** "Rounds" is the nursing round and requires every vital sign. The server has `progress-notes` with signing, but nothing calls it.
- **B: "Request admission" goes nowhere.** Nothing on the web lists admission requests or assigns a bed. The consultation and the ED can't admit.
- **B: a medication-round order schedules one dose** (`MedicationRounds.tsx:472`). The server accepts up to 200 times plus PRN. Ordering is free text, with no formulary or allergy check, and is separate from consult prescriptions.
- **B: the ED and theatre boards are read-only.**
  - The doctor can't create a visit or set the triage colour, the assignment, the next step or the disposition.
  - The generic key/value editor is the only way in.
- **M: server features with no screen:** ICU flowsheets, census sign-off, bed reservations, and the discharge summary (which needs a typed admission ID). There's no ordering from the bed card.
- **m: admission form.** Admission uses a `<select>` of every patient. "Admitted by" is free text.

## 6. Paediatrics and specialised programmes

- **B: weight-based dosing invents a weight.**
  - It uses 8 kg for any child of 1 year or under (neonates included), or 10 kg when the field is cleared, and doesn't say so (`lib/dosing.ts:30-36`).
  - The dose tables are English only and live in the browser.
  - The server's `dosing/paediatric-doses` route is never called.
- **B: offline TB records are seeded demo data kept in localStorage** (`SpecializedClinics.tsx:50-69`).
- **M: there's no paediatrics screen.**
  - The panel is collapsed at the bottom of the ward page and needs a typed patient ID.
  - Z-scores are shown as raw key/values, never saved or plotted.
  - There's no vaccination history or due vaccines, although the server has both.
- **M: IMCI, growth and milestone forms exist only as generic key/value form kinds.** The ward page points to a paediatric early-warning chart that doesn't exist.
- **M: programmes cover only ANC, HIV and TB.** There's no paediatric programme, and the patients come from the device only.

## 7. Server features with no web screen

These need no backend work, just UI:
- structured discharge;
- progress notes (sign);
- lab-result acknowledgement / closed loop;
- encounter addenda and signature;
- clinician inbox tasks;
- radiology final report;
- admission request → bed assignment;
- ICU flowsheet;
- census sign-off;
- ED visit create/transition;
- theatre steps;
- multi-dose/PRN medication orders;
- paediatric dosing;
- vaccination history and due vaccines;
- telehealth sessions;
- follow-up escalation;
- refill approve/deny.

These need the server and the UI:
- a paediatric early-warning score (PEWS);
- a paediatric programme.

## 8. Proposed order of work

1. **Consultation.** Make it safe:
   - keep the draft;
   - show order errors;
   - remove the demo defaults and require complaint and exam notes;
   - add the allergy/interaction check, an ICD-10 picker, the patient history and NEWS2;
   - after saving, move to the next patient;
   - use the facility letterhead.
2. **Doctor queue.** Add "Open consultation" from the queue, and confirm before "Mark done". Make the dashboard read one data source.
3. **Admission and discharge.**
   - From the consultation or ED, a doctor requests admission, and the ward assigns a bed.
   - Add a structured discharge dialog.
   - Fix the bed-controls setting conflict.
   - Add the doctor's progress note.
4. **Medication orders.**
   - Add frequency, duration and PRN.
   - Turn the inpatient prescription into medication-round doses.
   - Add a formulary picker and the safety check.
5. **Results.** Lab-result acknowledgement and sign-off, the radiology final report, and remove the fake signers.
6. **ED and theatre boards.** Make them working boards: new visit, triage colour, assign, next step, disposition.
7. **Paediatrics.**
   - Add a Paediatrics screen: patient picker, measured weight required, server dosing, a saved and plotted growth chart, vaccination history and due vaccines.
   - Add structured IMCI and growth forms.
   - Add PEWS.
8. **Chart, follow-ups and telehealth.** Use the server routes, and remove the fake specialists, URLs, staff and SMS.
9. **Polish.** Remove the remaining device-only patient lookups. Hide actions the server refuses. Translate the English-only text, use the shared `ui/` components, and fix modal accessibility.
