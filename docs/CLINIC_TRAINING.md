# Medicabria: quick reference for clinic staff

This guide describes what the screens do **today**. It contains no clinical rules: triage scores, doses, prices and diagnoses come from your clinic's own protocols and from the people named in `docs/LAUNCH_BLOCKERS.md`. Screenshots in `docs/img/` were produced from **synthetic** test data.

French version: [CLINIC_TRAINING_FR.md](CLINIC_TRAINING_FR.md).

---

## 1. Two ways the app can work: offline or server ("flag ON / OFF")

Each part of the app (patients, triage and consultation, pharmacy stock, laboratory, wards, billing, ...) is either:

| State | What it means for you |
|---|---|
| **Flag OFF** (default) | The screen works exactly as before, on the data stored **on this device**. Nothing is sent to the central server from that screen. |
| **Flag ON** | The screen reads and saves on the **central server**. Other devices of your clinic see the same records. |

Your administrator switches a module ON per clinic. You do not choose it on your device. To see what is ON for your clinic, an administrator opens **Go-live Status** (section 9).

When a module is ON:
- **Saving never falls back to the device.** If the server refuses or cannot be reached, you see a **red message** and *nothing is saved*. Correct the problem or try again; pressing the same button again is safe (the server recognises the repeated request and does not save it twice).
- **Reading can fall back.** If the server cannot be reached, a **yellow message** says so and the screen shows the copy stored on this device, which may be out of date.
- Some actions that have no server version yet are **refused with a message** instead of being done on the device (for example mobile-money gateway settings).

## 2. Messages you may see

| Message | Meaning | What to do |
|---|---|---|
| Yellow: "Could not load ... from the server. Showing the offline copy" | Server not reachable for reading | Continue reading with care; the list may be old. Tell your administrator if it persists. |
| Red: "... not saved / not created / not recorded: (reason)" | The server refused the save, with its reason | Read the reason, correct the form, press the button again. Nothing was saved. |
| Red banner at the top: **"Signed out: the server no longer accepts your session"** (401) | Your login expired or was revoked | Sign in again. The last action was **not** saved. |
| Amber banner at the top: **"Access refused (403) ..."** | Your role is not allowed to do this action | Ask your administrator; do not try another way. Nothing was changed. |
| "... is not available in server mode / not connected to the server API" | That action has no server version yet | Use the screen named in the message, or wait for the feature. |

![Signed-out banner (synthetic data)](img/signed-out-banner.png)

## 3. Working offline

- With all flags OFF the app keeps working without internet on the device's own data, as it always has.
- With a module ON and no connection: reading shows the offline copy with a yellow message; **saving is refused** with a red message. Write the information on paper and enter it when the connection returns, or ask your administrator whether that module should stay ON at your site.

## 4. Triage and consultation (module: outpatient)

- **Triage & Pre-Consult**: choose the patient, enter the reason for the visit and the vital signs you measured, then **Complete Triage & Send to Doctor**. With the flag ON, the acuity shown afterwards is calculated by the server; the screen does not change it.
- **Mobile App (quick triage)**: with the flag ON you must enter the **symptom duration** and a **pain score (0-10)** yourself; only the vital signs you typed are sent.
- **Clinical Intake** (wizard): with the flag ON, chief complaint, examination notes, primary diagnosis and symptom duration are **required** (nothing is filled in for you). Saving runs in steps (triage, encounter, then the optional admission). If a step fails, the message tells you what was already saved; pressing save again **continues from the failed step** and does not create a duplicate.
- **Doctor Consultation**: **Save Encounter** records the encounter on the server. Automatic billing from this screen is not available in server mode (create the invoice in billing). **Send to Central LIS** creates the laboratory order when the laboratory module is ON.

## 5. Pharmacy stock (module: orders / medication)

- With the flag ON, the stock list, lots and movements come from the server.
- **Add stock / Restock** sends a receipt to the server. You must give the facility of the lot.
- **Deducting stock is not done from this screen** in server mode: the server deducts automatically when the dispensing recorded in the encounter is processed. The screen tells you so if you try.

## 6. Laboratory and radiology (module: diagnostics)

- With the flag ON, orders and results are read from and saved to the server. Errors are shown in red and nothing is saved locally.

## 7. Wards / inpatient (module: inpatient)

- With the flag ON, the bed board, admissions, nursing notes and discharges go through the server.
- Click a **free bed** to admit, then **Confirm Bed Assignment**. If the bed is taken in the meantime, the server refuses and the reason is shown.
- **Discharge** does not create an invoice in server mode: create the inpatient invoice in billing.

## 8. Billing and cashier (module: revenue)

- **Create Itemized Invoice** then **Issue Itemized Invoice** creates the invoice on the server.
- **Settle Bill**: choose the channel and the amount (whole XAF only; a decimal amount is refused before anything is sent). A payment **larger than the balance due is refused** by the server and the reason is shown; nothing is recorded. Mobile-money and voucher payments need a **reference**.
- Mobile-money gateway configuration is not connected to the server and is refused in server mode.

## 8b. The clinic desks and the catalogue (modules: hospital operations and revenue)

When your administrator switches these modules ON, the menu shows a **Clinic workflow** section: one screen per desk (**Triage, Doctor, Pharmacy, Laboratory, Imaging, Admission, Cashier**) and the **Clinic catalogue**. With the flags OFF these entries are absent and nothing changes.

- **Each desk** lists the patients waiting at that desk for **your facility**. The list refreshes by itself (the line under the title says how often). If the server has problems the delay grows, and a yellow message says the list may be out of date. **Refresh** forces an update. **Access refused (403)** means your role cannot see or do this; nothing was changed.
- **Buttons you cannot use are hidden.** Only the administrator and clinician roles can act on a desk; other roles see the list read-only.
- **Triage:** *Check in a returning patient* puts a known patient back in the triage queue. **Doctor:** *Record treatment / service* records a treatment, procedure, service or medication given and **adds the charge to the open invoice** at the clinic tariff; *Request admission* sends the patient to the Admission desk. **Lab / Imaging / Admission:** *Mark done* (or *Mark admitted*) closes the item; bed assignment itself stays in Inpatient Wards.
- **Pharmacy:** *Dispense* deducts stock and adds the charge. The result is shown **exactly as the server returned it**: if there was not enough stock you see *Stock shortfall: dispensed 4 of 10*, and if nothing could be dispensed the item **stays open**. Success is never shown unless stock really moved.
- **Cashier:** shows the patient's open invoice. A line with **UNPRICED** (0 XAF) means the clinic has not set a price for that medication or service: **ask the clinic to price it in the Clinic catalogue** before the invoice is final. The screen never invents a price.
- **Clinic catalogue (administrator):** tabs for medications, lab tests, imaging, services, beds and tariffs. *Add* and *Edit* save on the server (a repeated click is safe). Link an item to a **tariff code** so its charges are priced; items without one show **UNPRICED**. Prices are whole XAF.
- **Import:** paste CSV (header `kind,code,name,tariffCode,active`) or a JSON array, or choose a file. **Preview (dry run)** first shows what would be created, updated or unchanged, and rows that must be fixed; **Import for real** stays disabled until you previewed exactly this data. The server has no dry-run, so the preview is computed on your screen from the current catalogue; the server result after the real import is authoritative. The import is all or nothing and an identical second import changes nothing.

## 9. For administrators

### Go-live Status
Shows, for your clinic, which modules are ON or OFF and, next to each, the open launch blockers that apply when it is ON. It changes nothing: decisions belong to the people named in each blocker.

![Go-live Status (synthetic data)](img/go-live-status.png)

### Patient duplicates (Patient Registry, module: patient access)
- The panel lists pairs of patients with the **same national health ID or phone number** (found by the server).
- **Request merge review** needs a reason. An administrator other than the requester approves or rejects, with a note.
- **Approving only records the decision. Patient records are NOT merged** (merging is not implemented).

![Patient registry from the server (synthetic data)](img/patient-directory-server.png)

### Legacy Data Import (clinic onboarding)
1. Choose the importer and the facility, then load this device's offline export or upload the export file.
2. Press **Dry run** first. The **Import for real** button stays disabled until a dry run succeeds on *exactly* this data; changing anything requires a new dry run.
3. Read the report: counts, every **rejected** record with its reason, checksums and warnings. Records are never dropped silently.
4. Press **Import for real**. If it fails, pressing it again is safe.
The table at the top shows whether each module is ON; an importer whose module is OFF cannot run.

![Data import after a dry run (synthetic data)](img/data-import-dry-run.png)

### API keys and webhooks, research exports, tenant flags
- A new API key or webhook secret is shown **once**. Copy it immediately; it is not stored on the device and cannot be shown again.
- Research de-identified exports show only counts and a checksum; there is no download.
- Tenant module flags (platform administrators only) change **one flag at a time after a confirmation**; every change is recorded in the platform audit trail.

### Tenant onboarding (platform administrators only; sidebar "Tenant Onboarding")
Four steps: **1 Provision** (plan, status Trial, monthly fee). The allowed price band and the trial length are shown at the top; the fee must stay inside the band, and a plan without a configured price needs the fee typed explicitly. **2 Module flags**: "Apply plan entitlements" switches ON the modules the plan includes; failures are listed per module, and each flag can also be switched ON or OFF by itself. **3 First administrator**: enter the administrator's identity-provider subject (uid) and a reason; the account must already exist there. No password or token is ever typed in this screen. **4 Invoice preview**: shows one billing period for a chosen cycle; nothing is invoiced. If something fails halfway, use "Resume with an existing tenant". Every refusal (403 role, 409 already exists, 422 refused data) is shown in red with the server's reason.

### User memberships (administrators; sidebar "User Memberships")
Lists the people who may sign in to your clinic. You can create a membership, suspend or reactivate it, set its facilities and its login roles (the complete set, with a reason). **Warning shown on the screen:** the triage nurse, pharmacist and cashier roles have no login role yet, so those users are denied by default and an administrator cannot grant them; this is pending an owner decision. If another administrator changed the same person first you see a "Conflict" message: reload and repeat.

### Sync review queue (administrators; sidebar "Sync Review Queue")
Offline changes that conflicted with the server are parked here. Open an item, read the parked change (shown as plain text), then choose keep the server version, re-apply the client change, or reject it. An item can be resolved only once. If the server has synchronisation switched off the screen says it was not found.

### Facility selector (optional)
When your administrator enables it, a bar above the screens lists the facilities the server allows for your account (or "Whole tenant"), plus the tenant status and any warnings from the server. Your choice is only remembered for this browser tab.

## 10. Who to contact

- Login, roles, "Access refused": your clinic administrator.
- A module that should or should not be ON: your clinic administrator (Go-live Status).
- Clinical content (scores, doses, protocols): your clinical lead. The app does not decide these.

## 11. More modules (registers)
When your administrator switches a module ON, it appears in the sidebar under **More modules** (cleaning, linen, medical waste, mortuary, infection control, school health, and so on). A module that is OFF is not listed.
- **Records**: the list shows title, form kind, status, subject and version. Filter by form kind and status; press **Load more** for the next page. **New record** asks for a form kind and a title. The **Fields** are free-form: add the names and values your clinic needs (**Add field**). If your clinic defined typed fields for a record type, you fill those instead.
- **Status**: a button such as "Move to stored" appears only for the next step of the flow the server offers. You cannot skip or go back. **History** (where the module keeps one) is read-only.
- **Counts**: totals per form kind and status, computed by the server.
- **Catalogue** (administrators only): the options and record types your clinic defines, with the status flow and typed fields. To get field-name suggestions for a form, add catalogue entries with the key `fields.<form kind>`.
- **Roles**: administrators and clinicians can write; platform administrators can only read. If a role is refused you see "Access refused (403)" and nothing changes. "Conflict (409)" or "changed by someone else": reload and repeat. "Not accepted (422)": read the server's reason and correct the input.
- Nothing is saved on the device for these modules. If the server cannot be reached the screen says so, and pressing the button again is safe (the same request is recognised, never duplicated).

## 12. Clinical modules (patient forms)
When your administrator switches a clinical module ON it appears in the sidebar under **Clinical modules**: consent, clinician inbox, anatomic pathology, procedure diagnostics, blood bank, emergency department, operating theatre, neonatal, dental, ophthalmology, ENT, oncology, nephrology and dialysis, cardiology, neurology, behavioural health, rehabilitation. A module that is OFF, or that your role may not read, is not listed. Platform administrators do not see clinical modules.
- **Patient**: type a name or clinic number and press **Search patients**, then pick the patient. The list then shows that patient's records and **New record** is pre-filled with the patient. Without a pick the list shows every record you are allowed to see. If patient search is not enabled for your clinic, type the patient ID. A form is recorded against ONE patient, except the facility logs the server allows without one (blood unit register and blood-bank logs, endoscope reprocessing log, chemotherapy spill clean-up, dialysis water quality): for those type the facility ID.
- **Records**: filter by form kind and status, **Load more** for the next page. **New record**: choose the form kind, then **Answers**: add the names and values your clinic needs (**Add field**). The blueprint lists no fields for these forms, so the server only checks that the answers are well formed: nothing is scored, totalled or interpreted.
- **Status steps**: only where the server has a flow. Theatre case: booked, pre-op, safety checklist, operation, PACU, transferred (outcome ward or home on the last step). ED visit: arrival, triage, bay, treatment, disposition (outcome discharge, admit, theatre, transfer or death). Consent: shown, explained, signed (name at least one signatory: patient, guardian or witness); a signed consent cannot be edited and can be **withdrawn** once (kept with who and when). Pathology and procedure diagnostics follow their blueprint stages. Clinician inbox: **Sign** a pending or escalated task. Only the NEXT step is offered; you cannot skip or go back. Forms without a flow have no status button.
- **Edit**: you edit the version you saw. If someone else changed it, you see "The record was changed by someone else": reload the list and repeat.
- **Counts**: the server's own counts (per form kind, per stage or task type; activity reports also give distinct patients for the dates you choose). Blood bank, emergency, theatre and neonatal have no report in the contract, so none is shown.
- **Blood unit register** (blood bank): one row per unit number; the unit number must be unique. Records only: no compatibility, cross-match or expiry rule is computed.
- **Regimen catalogue** (oncology): the clinic's own list, empty until an administrator adds entries; clinicians read it and can choose a regimen on an oncology form. A regimen is a reference only: no dose, cycle or body-surface figure is computed.
- **Roles**: administrators and clinicians read; mostly clinicians write (consent and the blood unit register: administrators too; the regimen catalogue: administrators only). Buttons your role cannot use are hidden. "Access refused (403)", "Conflict (409)", "Not accepted (422)": read the server's reason and correct the input.
- Nothing is saved on the device for these modules. If the server cannot be reached the screen says so and pressing the button again is safe (the same request is recognised, never duplicated).
