# OPES: the questions that are left for you

Updated 2026-11-15. **42 questions**, down from 161. The other 119 are decided by me (listed at the end, with what I decided) or become settings you fill in inside the app.


> **Answering status — 15 November 2026.** These are OPES implementation recommendations, **not signed clinical, legal or clinic declarations**. Answers marked **Pending** must be completed with authentic facts; answers marked **Proposed** are decisions to accept or change. The source document's 119 previous decisions below are preserved as supplied. No named clinician, legal representative or clinic owner has signed anything by virtue of this file.
>
> **Go-live safety gate:** Do not put identifiable patient records into production until identity and tenant-isolation testing, lawful-processing documentation, site-specific operating facts, backup restore, audit controls, approved clinical workflows and accountable incident contacts are verified. Features with unsafe/unvalidated clinical logic stay off.

> **Pricing and commercial configuration policy (binding engineering instruction):** No subscription price, service tariff, bed-day rate, tax rate, discount, salary, transaction fee, currency conversion, trial length, grace period, plan count, billing cycle, plan entitlement, or usage limit may be compiled as a business constant. Store these as tenant-/contract-scoped, permission-controlled, effective-dated configuration; require audit history and approval for changes. Use an explicit **UNCONFIGURED** state instead of inserting a guessed amount. The billing engine must calculate from the approved active price-book version and snapshot exact applied rates, tax basis, discounts, currency and approval references on each finalized invoice so later configuration changes cannot rewrite history. Safety restrictions and legal obligations are distinct from configurable commercial terms.

## How to answer
Write on each `Answer:` line, or reply "same as suggestion". A short answer is enough. Where a question says "Must be signed by", that person has to answer, not me.


---

## Your clinics (facts only you know) (11)

### Q-A1 [TRIAL] Clinic names and legal identity (Noms et identité légale des cliniques)
Why: each clinic becomes one "tenant" (a separate, private space) and needs a short lower-case identifier that can never change.
Suggestion (not applied): identifier = short clinic name in lower case, no spaces, e.g. `clinique-xyz`.
Ask for each clinic: official name, short name, legal owner, RCCM number, NIU (tax number), operating licence number and expiry date, address, region, district, phone, WhatsApp, e-mail.
- Clinic 1 Answer: **PENDING VERIFIED CLINIC FACTS.** Enter full registered name; short name; legal owner; RCCM; NIU; operating permit number and validity; precise facility address, region/district; telephone, WhatsApp and e-mail. **Proposed immutable tenant slug:** normalized lower-case short name with hyphens after uniqueness check. Nothing here authorizes inventing a clinic identity.
- Clinic 2 Answer: **PENDING VERIFIED CLINIC FACTS.** Enter full registered name; short name; legal owner; RCCM; NIU; operating permit number and validity; precise facility address, region/district; telephone, WhatsApp and e-mail. **Proposed immutable tenant slug:** normalized lower-case short name with hyphens after uniqueness check. Nothing here authorizes inventing a clinic identity.
- Clinic 3 Answer: **PENDING VERIFIED CLINIC FACTS.** Enter full registered name; short name; legal owner; RCCM; NIU; operating permit number and validity; precise facility address, region/district; telephone, WhatsApp and e-mail. **Proposed immutable tenant slug:** normalized lower-case short name with hyphens after uniqueness check. Nothing here authorizes inventing a clinic identity.
- Clinic 4 Answer: **PENDING VERIFIED CLINIC FACTS.** Enter full registered name; short name; legal owner; RCCM; NIU; operating permit number and validity; precise facility address, region/district; telephone, WhatsApp and e-mail. **Proposed immutable tenant slug:** normalized lower-case short name with hyphens after uniqueness check. Nothing here authorizes inventing a clinic identity.

### Q-A2 [TRIAL] Facilities and sites per clinic (Sites et établissements de chaque clinique)
Why: the system needs one "facility" row per physical site (main building, annex, mobile unit). Staff only see the facilities they work in. (Engineering key I2.)
Suggestion (not applied): one facility per physical site; a mobile unit counts as its own facility.
Ask: how many sites per clinic; the type of each (hospital, clinic, health centre, pharmacy, laboratory, imaging centre, mobile unit); level in the health pyramid (CSI, CMA, district, regional, central); ownership (public, private, faith-based, NGO).
Answer: **Proposed rule:** Create one facility record for every real physical site, including each mobile unit; restrict access by tenant AND assigned facility. **Pending clinic facts:** four signed site inventories (site name/code, type, health-pyramid level, ownership, postal/location details and service coverage). Do not assume one clinic equals one site.

### Q-A3 [TRIAL] Beds, wards and rooms (Lits, services et salles)
Why: admissions, bed state and bed-day billing need the real list of wards and beds.
Ask per clinic: ward names and type (medical, surgical, maternity, paediatric, isolation, private), number of beds per ward, gender rule if any, daily bed tariff per ward, consultation rooms, theatre/procedure rooms, imaging rooms, number of cash points, pharmacy windows, stores.
Sample values for the answer: "Ward: Maternity, 8 beds, females only, bed-day = ____ XAF".
Answer: **Pending clinic facts:** Obtain a verified ward/room/bed register for each site, including unique bed codes, ward type, bed count, gender policy, XAF bed-day tariff, consulting/procedure/imaging rooms, cashier stations, dispensing windows and stores. Only enable admission and bed billing after the physical census is signed; do not generate fictitious capacities or tariffs. Beds marked occupied, unavailable or out of service must be enforced.

### Q-A4 [TRIAL] Services offered (Services proposés)
Why: modules are switched on per clinic according to the services it really offers.
Ask: tick what each clinic does today: outpatient consultations, emergency, inpatient, maternity, laboratory, radiology/ultrasound, pharmacy, dental, eye care, vaccination, HIV/TB programmes, theatre/surgery, ambulance, telemedicine, home visits.
Answer: **Proposed rule:** Enable only services each clinic currently delivers and whose responsible lead has verified the workflow is ready. **Pending clinic facts:** per-site yes/no/launch-later matrix for outpatient, emergency, inpatient, maternity, laboratory, imaging, pharmacy, dental, eye care, vaccination, HIV/TB, surgery, ambulance, telemedicine and home visits. A software module being present does not establish that a clinic offers that service.

### Q-A5 [TRIAL] Staff roles and numbers (Rôles et effectifs du personnel)
Why: every person who logs in gets a named account with a role (see section E). We need the list of job titles and the number of people in each, per clinic, and which of them work at which site.
Ask: for each clinic, number of: director/administrator, doctors, clinical officers, nurses, midwives, pharmacists/dispensers, laboratory staff, radiology/imaging staff, cashiers/billing, HR/admin, community health agents, other.
Answer: **Pending clinic facts:** Collect actual headcount by clinic, physical site and job title for director/administrator, doctors, clinical officers, nurses, midwives, pharmacists/dispensers, laboratory, radiology, cashier, HR, community health workers and other roles. Distinguish employed staff from active named system users; allow one person to be assigned to multiple sites with role-scoped permissions.

### Q-A6 [TRIAL] Staff who will log in on day one (Personnel connecté dès le premier jour)
Why: each person needs an account before go-live. Shared logins are not allowed.
Ask: for each person: full name, job title, clinic and site(s), mobile phone, e-mail (needed for login and security codes).
Suggestion (not applied): start with 5 to 10 people per clinic, add others after the first week.
Answer: **Proposed rollout:** Start with approximately 5–10 individually approved users per clinic where operationally sufficient, covering registration, clinician, nursing, pharmacy, cashier and local administration as applicable. **Pending:** authorized staff list (name, role, facility, verified phone, e-mail, approver). No shared accounts; require security codes/MFA and disable departed users immediately. Transfer the roster through a restricted onboarding channel, not a public repository.

### Q-A9 [TRIAL] Opening hours and working calendar (Horaires et calendrier)
Why: appointments, shifts and reports use them.
Ask: opening hours, emergency hours, working days, public holidays the clinic observes, time zone (suggestion: Africa/Douala).
Answer: **Proposed default:** `Africa/Douala` (UTC+01:00) for all Cameroon sites; display times in the facility time zone and store event times in UTC. **Pending:** each site’s actual opening days/hours, emergency 24/7 coverage if any, shift calendar and observed national/local holidays. Do not represent an outpatient-only clinic as offering 24-hour emergency care.

### Q-A11 [TRIAL] Existing data to bring over (Données existantes à reprendre)
Why: patient lists, stock and balances can be imported from the old tablets/computers, but the old data may be stale or per-device.
Ask per clinic: which devices hold data today; number of patients, open invoices, stock items; is a physical stock count done and signed before go-live (suggestion: yes, by the pharmacist); date the old device is "frozen".
Answer: **Proposed migration:** Inventory all source devices and systems, count patients/open invoices/stock lines, select a cutover date, run a test import, deduplicate and reconcile totals, then freeze legacy entry before final import. Require signed opening stock (Q-C10) and signed financial opening balances. **Pending:** device list and verified counts by clinic, cutover date and signatories. Keep an encrypted, access-controlled, read-only source archive; do not import stale or test data into live records unnoticed.

### Q-A12 [TRIAL] Internet, power and devices (Internet, électricité et appareils)
Why: decides whether the clinic works offline and how long. (Engineering key O5.)
Ask per clinic: devices available (tablet, laptop, phone), internet type and typical outage length per day, generator/solar, printers, receipt printers, barcode scanners.
Answer: **Pending site survey:** Log tablets/laptops/phones, OS support, connectivity method, measured daily outage durations, grid/generator/solar/UPS, printers, receipt printers and barcode scanners per site. **Deployment decision:** online-only is acceptable only if essential care can safely continue under a documented downtime process. If long outages are confirmed, build, secure and test offline workflows/conflict reconciliation before relying on them with patients; no unprotected full-patient-data cache on staff devices.

### Q-A13 [TRIAL] Clinic lead and support contacts (Responsable de la clinique et contacts d'assistance)
Why: engineering needs a named person per clinic for approvals, and an escalation path for incidents. (Engineering key O4.)
Ask: clinic lead, clinical lead, finance owner, pharmacist in charge, lab lead, nursing lead; who is on call after hours; who OPES calls first when something breaks.
Answer: **Pending named appointments:** For every clinic designate one clinic lead/primary OPES contact plus clinical, nursing, finance, pharmacy and laboratory approvers where these functions exist. Record primary/alternate contact, after-hours escalation, who can authorize changes and which issues require immediate telephone escalation. Do not use placeholder names as real incident contacts.

### Q-A14 [TRIAL] Go-live date and training (Date de démarrage et formation)
Ask per clinic: target go-live date; training days available; who trains the others (training guides exist in French and English).
Answer: **Proposed readiness-based launch:** Agree a date separately with each clinic only after identity, privacy, backups/restore, workflow testing, staff training, documented downtime process and clinical sign-offs pass. Schedule a supervised walkthrough and role-based training (suggested two sessions plus one dry-run) with French/English guides. **Pending:** each clinic’s launch date, availability and local train-the-trainer lead.


---

## For ONE clinician, in one sitting (clinical safety, nobody else may answer) (18)

### Q-C1 [TRIAL] Triage scoring (Score de triage)
In the code today: weights and cut-offs in `TriageScoring.java` (rule BR-001). Quirks kept on purpose: a value of 0 counts as "not recorded"; the emergency override depends on English wording; triage ignores the patient's age (no children's ranges).
Need: written approval of the thresholds, weights and wording, OR the list of changes (actual values per age group).
Must be signed by: clinical lead (and nursing lead).
Answer: **Proposed safety decision, NOT clinical approval:** Do not activate automated triage scoring with the current BR-001 logic. Fix zero-versus-missing handling, replace English-text-dependent emergency overrides with coded conditions, add age-appropriate validated criteria and test bilingual warnings. Staff use the clinic’s signed manual triage protocol until the clinical and nursing leads approve every threshold and age group. **Signatures pending.**

### Q-C2 [TRIAL] Decision-support alerts (Aide à la décision clinique)
In the code today: alert thresholds for sepsis, dehydration, low oxygen, glucose and blood pressure, with advice texts including treatment advice (`ClinicalDecisionSupport.java`, BR-002). The hypertensive-crisis message has a wording slip kept as is.
Need: approve or give the real thresholds and approved advice texts (French and English); say whether treatment advice text should be shown at all.
Must be signed by: clinical lead.
Answer: **Proposed safety decision, NOT clinical approval:** Disable BR-002 clinical decision-support alerts and all autogenerated treatment advice for live care until a clinical lead signs an age/context-specific rule table and approved English/French messages. Correct the hypertensive-crisis wording and use explicit clinician-review wording, not automatic treatment orders. Validate sepsis, dehydration, oxygen, glucose and blood-pressure logic against approved local protocols before release. **Clinical-lead signature pending.**

### Q-C3 [TRIAL] NEWS2 early-warning score (Score d'alerte précoce NEWS2)
In the code today: NEWS2 (`News2.java`, BR-003) lacks the standard rule "any single parameter in the red band triggers escalation". A workflow rule "NEWS2 >= 7 escalation" and "SpO2 < 92%" exist as unreviewed seed data and are not executed by anything.
Need: should the single-parameter rule be added? What happens at each score level (who is called, how fast)? Should nurses' ward rounds calculate it automatically (not wired today)?
Must be signed by: clinical lead and nursing lead.
Answer: **Proposed design, NOT clinical approval:** Add the official NEWS2 single-parameter score-of-3 (red) trigger; use it for eligible adult patients only, with clinically authorized SpO₂ scale selection, validated parameters and no reuse as a paediatric score. Candidate escalation: score 0 routine; 1–4 nurse review; any single 3 urgent clinical review; 5–6 urgent clinician/acute-team review; ≥7 emergency escalation to a clinician/team with critical-care skills. Notifications and acknowledgement must be real, timed and audited; clinical and nursing leads must name responders and response targets per clinic. Calculate automatically during ward rounds only after end-to-end tests and sign-off; do not rely on currently nonexecuting seed rules. **Two signatures pending.**

### Q-C4 [TRIAL] Dosing suggestions (Posologies suggérées)
In the code today: every weight-based regimen, quantity, duration and instruction text is in `src/lib/dosing.ts` and `DosingSuggestions.java` (BR-008). Known problems kept on purpose: the drug is matched by words in its name (any "analgesic" gets the paracetamol regimen; "Torsemide" matches "ors"); quantities are fixed, not computed from dose x frequency x duration; children's dose text scales with weight without any cap; weight is guessed from age and sex when not recorded; "paediatric" means under 12 years or under 40 kg.
Need: approved list of drugs and regimens (or "turn suggestions off"); the weight bands; the real quantity rule; the paediatric definition.
Must be signed by: pharmacist in charge and clinical lead.
Suggestion (not applied): turn dosing suggestions off for the trial and prescribe by hand until the list is signed.
Answer: **Decision proposed: turn dosing suggestions OFF for the entire trial.** Prescribers enter prescriptions manually; a pharmacist verifies before dispensing. Never infer patient weight from age/sex or match drugs by substrings. Future recommendations require drug identifiers, actual measured weight where relevant, formulation/route, adult/paediatric eligibility, signed dose and maximum tables and quantity derived from strength × units per dose × doses per day × days (with explicit rounding/packaging rules). **Pharmacist and clinical-lead signatures pending.**

### Q-C5 [TRIAL] Paediatric dose limits (Limites de dose pédiatrique)
In the code today: `PediatricDose.java` (BR-009) is pure arithmetic with no maximum dose, no minimum weight and no validation of impossible numbers.
Need: maximum single dose, maximum daily dose, minimum weight and age per drug, and what happens at a breach (block or warn).
Must be signed by: pharmacist and clinical lead.
Answer: **Proposed safety decision:** Disable all paediatric auto-dose calculations until a pharmacist and clinical lead approve per-drug minimum age/weight, actual measured weight, maximum single/daily dose, route, contraindications, formulation and rounding. Reject impossible inputs and hard-stop orders outside validated hard safety limits; present discrepancies to a qualified clinician rather than guessing. Use manually verified paediatric prescribing meanwhile. **Two signatures pending.**

### Q-C6 [TRIAL] Prescribing safety checks (Contrôles de sécurité des prescriptions)
In the code today: NO allergy check, no drug-interaction check, no duplicate-treatment check, no kidney-function adjustment, no maximum-daily-dose check anywhere. `PrescribingGuard.java` is an empty placeholder that allows everything and only logs "no guard configured".
Need: which checks you want, the rules for each (interaction list, allergy classes, maximum doses), and whether a breach blocks the prescription or only warns. Until then, the safe-use rule for the trial (for example: pharmacist double-checks every prescription by hand).
Must be signed by: pharmacist in charge and clinical lead.
Answer: **Proposed target controls:** allergy/class and cross-reactivity checks, interaction severity, duplicates/therapeutic overlap, renal function when relevant, dose-range and maximum-daily-dose verification, pregnancy and age considerations, with documented hard-stop versus overridable warning rules. The current permissive placeholder must never be represented as an active safety guard. **Interim trial:** independent documented pharmacist review of every prescription before dispensing; if this cannot be done, do not enable electronic dispensing through this workflow. **Pharmacist and clinical-lead signatures pending.**

### Q-C7 Standalone prescriptions (Ordonnances autonomes)
Today a prescription is part of the consultation record; stock is deducted when the consultation is saved. Nine decisions are listed in `docs/PRESCRIPTIONS_DECISION.md`. Plain version: (1) keep it that way or make prescriptions separate orders; (2) states such as ordered, verified, dispensed, cancelled and who moves them; (3) deduct stock at consultation or at dispensing; (4) separate "prescribed" and "dispensed" quantity, partial dispensing; (5) can a prescription be amended or cancelled and returned to stock; (6) safety checks (see Q-C6); (7) prescriber registration number, signature, controlled drugs, retention under Cameroon rules; (8) does dispensing create an invoice line; (9) what happens to two old generic prescription tables.
Suggestion (not applied): keep prescriptions inside the consultation for the trial.
Must be signed by: pharmacist, clinical lead, finance owner.
Answer: **Proposed trial design:** Prescriptions remain linked to the consultation (no independent standalone prescribing UI initially), but medication orders and dispensing must have separate persisted records and states: `ordered → pharmacist_verified → partially_dispensed / dispensed` or `cancelled`; rejected orders return for clinician correction. **Never deduct stock on consultation save**; deduct only actual quantity at confirmed dispensing, support partial dispensing, and reverse with an audited return transaction (not silent stock editing). Only a licensed prescriber amends orders; pharmacist verifies/dispenses; charge an invoice item for the quantity/services actually supplied and prevent duplicate billing. Store prescriber licence/signature; withhold controlled-drug workflows until legal/clinical approval. Migrate old generic tables only through mapped, tested records with retained provenance. **Clinical, pharmacy and finance signatures pending; this entails code changes.**

### Q-C8 [TRIAL] Stock expiry rule, FEFO (Règle de péremption : premier expiré, premier sorti)
In the code today: lots are only sorted by expiry on screen; dispensing from an expired lot is flagged on the ledger but never blocked.
Need: choose one: (a) display only, (b) warn at dispensing, (c) block dispensing from a lot while a lot that expires earlier is still available.
Suggestion (not applied): (b) warn at dispensing.
Must be signed by: pharmacist in charge.
Answer: **Proposed choice: (c), enforce FEFO**, plus an absolute hard block on expired, recalled or quarantined lots. Recommend the earliest-expiring valid lot automatically; any exception for a different unexpired lot requires pharmacist authorization, recorded reason and audit trace. A missing expiry date should trigger quarantine/review rather than silent use. **Pharmacist signature pending.**

### Q-C9 [TRIAL] Stock shortfalls and reorder level (Ruptures de stock et seuil de réapprovisionnement)
In the code today: when a consultation asks for more than is in stock, a shortfall is recorded and any admin or clinician can resolve it with a note. Low stock means "on hand is less than or equal to the minimum threshold".
Need: which role resolves shortfalls and what counts as an acceptable resolution; confirm the low-stock rule; reorder thresholds per item per clinic.
Suggestion (not applied): the pharmacist resolves, the note is mandatory.
Must be signed by: pharmacist in charge.
Answer: **Proposed choice:** only an authorized pharmacist/stock manager may resolve a shortfall, with mandatory documented resolution (verified receipt, approved substitution with revised order, transfer, or unfulfilled/cancelled request); never allow negative stock or a note-only fictitious receipt. Keep low-stock definition `on_hand <= minimum_threshold`; configure item/site-specific thresholds using verified consumption and lead time. **Pharmacist signature and real item thresholds pending.**

### Q-C10 [TRIAL] Physical stock count before opening balances (Inventaire physique avant ouverture)
Imported stock comes from old browser data that may be wrong. Need: date of a counted and signed stock count per clinic, and who signs.
Suggestion (not applied): count the day before go-live, signed by pharmacist and clinic lead.
Answer: **Same as suggestion, strengthened:** carry out a physical lot-level count the day before each clinic’s go-live, signed by pharmacist and clinic lead (independent second counter where feasible). Capture item, lot, expiration, unit, shelf, quantity and variances; open inventory only from the approved count, not browser cache. **Actual dated signed counts pending.**

### Q-C11 [TRIAL] Laboratory workflow (Flux du laboratoire)
In the code today: orders and results are as in the old app. No lab technician role and no separate "verifier" step; results are final (no amendment); reference ranges are free text typed by the technician (no automatic abnormal flag); critical results only send an internal event with no recipient or escalation. Accession numbers `ACC-YYYY-NNN`, start 81.
Need: who may order, record and verify; may a result be corrected and how it is shown; reference ranges by test (and sex/age); what is a critical value per test; who is phoned, how fast, and how it is recorded; numbering format.
Must be signed by: laboratory lead and clinical lead.
Answer: **Proposed laboratory workflow, NOT clinical approval:** Authorized clinician orders; laboratory staff receive/accession, collect and enter results; an appropriately qualified verifier releases the report (separate from entry where staffing permits). Corrections create a new signed version/addendum, preserving previous values. Reference intervals, units, methods, age/sex applicability and critical limits require per-test laboratory approval. For critical results, require direct call/secure escalation to the treating clinician, read-back/acknowledgement and timestamp; no silent internal event as sole notification. Use unique site-scoped accession IDs (for example `ACC-{SITE}-{YYYY}-{NNNNNN}`) after collision checks; preserve legacy identifiers as legacy. **Lab and clinical-lead signatures pending.**

### Q-C12 Radiology (Radiologie)
In the code today: imaging orders follow the old app. A study imported as completed has no completion time (order time is used as a placeholder) and the radiologist's identity is `legacy-import`. Numbering `RAD-YYYY-NNN`, start 81.
Need: who signs a report; are old completed studies re-read or given a manual completion time.
Must be signed by: radiology lead or doctor in charge.
Answer: **Proposed rule:** Final imaging reports must be signed by an authorized radiologist or clinically permitted responsible doctor. Keep imported studies tagged `legacy-import` with unknown historic completion time and original source, never substitute order time as a proven completion time or fabricate a signer. Where a clinical decision requires confirmation, arrange an explicitly dated re-read by an authorized clinician. Issue new site-unique `RAD` identifiers without colliding with imported records. **Radiology/doctor-in-charge signature pending.**

### Q-C13 Inpatient rules (Règles d'hospitalisation)
In the code today: the old app allowed admitting into an already-occupied bed (now a design question); no nurse or ward-clerk role; no transfers between wards, no bed reservation, no ward capacity limit; no required content for the discharge summary; NEWS2 not linked to ward rounds.
Need: who may admit and discharge; may a patient have two active admissions; may a bed hold two patients (suggestion: no); transfer and reservation rules; capacity limit; required discharge-summary content; a ward-by-ward census before go-live.
Must be signed by: nursing lead and clinical lead.
Answer: **Proposed safety controls:** one active admission per patient within the same clinical encounter/organization (transfers remain linked); one patient per bed at a time; reject occupancy above real ward capacity. Clinician authorizes admission and discharge; designated nurse/ward clerk manages bed assignment and transfer within permissions. Transfers release/occupy beds atomically; any temporary reservation has an expiry and audit. Require discharge diagnosis, course, medication reconciliation, procedures, condition, follow-up, referrals, alerts and clinician signature. A signed ward/bed census is mandatory before launch; ward rounds/NEWS2 remain manual until validated. **Nursing and clinical signatures pending.**

### Q-C14 Consultation records and amendments (Dossiers de consultation et corrections)
In the code today: a consultation record cannot be edited after saving (no addendum); only the role "clinician" can record triage and consultations; no difference between doctor and nurse; follow-up updates allowed to clinician and admin.
Need: may a record be corrected by an addendum, by whom; who may record triage (nurses?), consultations, follow-ups.
Must be signed by: clinical lead.
Answer: **Proposed rule:** Signed consultation notes are immutable; authorized treating clinicians may append timestamped, attributable corrections/addenda with a reason and explicit link to the original. Qualified nurses perform triage and nursing follow-ups within scope; doctors/authorized clinicians create clinical consultations, diagnoses and prescriptions. Administrative users may manage scheduling/demographics but cannot alter clinical judgments. Audit every view, addition and correction of sensitive information. **Clinical-lead signature pending.**

### Q-C15 Pregnancy and HIV programmes (Programmes grossesse et VIH)
In the code today: only enrolment exists. Nothing yet for antenatal visit schedule, risk scoring, due-date calculation, treatment regimen list and eligibility, viral-load and CD4 monitoring, status changes (lost to follow-up, transfer, death), duplicate enrolment. HIV records readable by admin and clinician only; HIV data synced to every device that pulls the stream.
Need: the specification of each of the above, who may read HIV data, whether access is audited, whether consent is recorded, whether pregnancy and HIV data must be separated further, and which devices may hold HIV data.
Must be signed by: clinical lead and privacy officer.
Suggestion (not applied): keep these two programme screens off in the trial; keep the clinic's paper registers.
Answer: **Same as suggestion for the trial: keep pregnancy and HIV programme screens OFF** and use existing approved clinical registers/protocols. Before later enablement, implement clinician-approved antenatal schedule, dating/risk and treatment rules, VL/CD4/eligibility monitoring, duplicate enrolment checks and outcome transitions. Restrict HIV data to explicitly authorized care-team roles; log every access and disclose only minimum data to authorized facilities/devices. **Disable broad HIV offline synchronization immediately**, require lawful basis, purpose-limited consent/notice as applicable, separate highly sensitive data controls and a signed privacy review. **Clinical-lead and privacy-officer signatures pending.**

### Q-C16 Remote consultations (Téléconsultations)
In the code today: any status can follow any status; no routing rule, priority or time limit.
Need: who sees the queue, priority order, escalation of an unanswered emergency request, answer time limit, allowed status changes, who may cancel.
Must be signed by: clinical lead.
Suggestion (not applied): later.
Answer: **Same as suggestion: later; disable remote consultations for the trial.** Do not promise emergency response via an unstaffed queue. Future specification requires clear `requested → triaged → assigned → in_progress → completed/cancelled` transitions, qualified triage owner, priority, booking limits, clinician roster, cancellation rights and response targets. Emergency cases should be directed immediately to the clinic’s real emergency/ambulance pathway, not await an unmonitored teleconsultation. **Clinical-lead signature pending.**

### Q-C20 Clinical forms, terminology and workflow rules (Formulaires cliniques, terminologie et règles)
In the code today: 6 seeded forms (consent, anaesthesia/ASA and others), 34 terminology concepts and a few workflow rules were copied unreviewed; the rules are not executed. Mappings to ICD-10/11, SNOMED, LOINC, ATC and the national essential-medicines list (CENAME) are unvalidated.
Need: approve each form before use; retention period of signed submissions; approve or drop each term and mapping; who may approve a change request (are two admins enough, i.e. separation of duties).
Must be signed by: clinical lead and the person responsible for terminology.
Answer: **Proposed rule:** Treat all six seeded forms, 34 terminology concepts, mappings and nonexecuting workflow rules as **unapproved**. Keep clinical forms/rules disabled until each version is reviewed and signed by a clinical lead and terminology custodian. Store source/version/licence/effective dates for ICD-10/11, SNOMED CT, LOINC, ATC and approved medicines references; reject unverified mappings. Changes require clinical/terminology approval separated from technical deployment (two system admins are not substitutes for clinicians); signed-submission retention follows Q-G2. **Signatures pending.**

### Q-C25 Public-health alerts (Alertes de santé publique)
In the code today: only admin may publish; alerts imported from the old app belong to one facility.
Need: who may publish; should national ministry notices apply to the whole organisation; any ministry feed to connect (DHIS2, weekly disease reports).
Must be signed by: clinical lead.
Answer: **Proposed rule:** Clinical lead or formally delegated public-health officer authors a notice, with second-person verification for organization-wide publication; site notices remain site-scoped. Verified national notices may be broadcast across the organization with source, effective time, expiry, language, audience and acknowledgement trail. Treat ministry/DHIS2/weekly-report links as optional future integrations requiring real endpoint verification, not presumed operational connections. **Clinical-lead signature pending.**


---

## Accounts and keys (only you can create them) (3)

### Q-D11 [TRIAL] Mobile money and payment gateways (Mobile money et passerelles de paiement)
In the code today: nothing is connected. MTN Mobile Money and Orange Money are recorded by hand. The old "connection test" invented a random result and was not copied.
Need: do you want automatic collection and receipt matching (suggestion: later); the business accounts and contracts with MTN and Orange; transaction fees and who bears them; bank accounts for settlement.
Must be signed by: finance owner and legal.
Answer: **Proposed decision for trial:** Keep MTN Mobile Money and Orange Money as **manual, reference-based payment entries**, not automated collection/reconciliation. Cashier records the transaction reference and proof; finance verifies settlement in the official merchant statement before marking it reconciled, with duplicate-reference checks and refunds under dual control. Payment fees, fee bearer, contracts and settlement bank details remain per-clinic finance settings and are **pending authorized account owners**; never store secrets in source control. **Finance and legal signatures pending.**

### Q-F1 [TRIAL] How staff sign in: Firebase or Keycloak (Comment le personnel se connecte)
Plain explanation: the current screens sign people in with Google's Firebase service. The new server only understands tokens from a different tool called Keycloak. Until one of the following is chosen, no real patient data can flow. Four ways to join them:
- **A. Firebase, server checks membership on every request (recommended for the trial).** No new service to run. The sign-in proves who the person is; the server's own list of "who belongs to which clinic with which role" decides everything on every request, so suspending someone takes effect immediately. A stolen sign-in can live up to 1 hour unless the user is suspended.
- **B. Token exchange.** Firebase proves identity, the server hands out its own short (5-minute) pass. One extra secret to guard.
- **C. Keycloak sign-in everywhere.** One standard system for staff, partners and API; the biggest change and a second system to run; weeks of work.
- **A with custom claims.** Needs an extra connection to Firebase's admin tools that is not built.
Suggestion (not applied): option A with membership check for the 3-month, 4-clinic trial; revisit B or C before scaling.
Note: no option has been proven against a real provider yet; engineering will first prove it with a test account in a staging copy. Engineering key I1. Reference: `docs/IDENTITY_BRIDGE_DECISION.md`.
Must be signed by: platform owner and security lead.
Answer: **Proposed selection: Option A, Firebase identity + server-side tenant/facility membership and role checks on EVERY API request** for the four-clinic, three-month trial. Gate production on a staging demonstration of signature/issuer/audience/expiry checks, key rotation, account suspension and revocation, MFA/security-code enrolment, cross-tenant IDOR tests and session expiry. Do not accept Firebase identity as sufficient authorization. If any gate fails, no live patient data. Reevaluate Keycloak or short token exchange before wider rollout. **Platform-owner and security-lead signatures pending.**

### Q-H8 Messaging provider and SMS cost (Fournisseur de messagerie et coût des SMS)
Need: which SMS and WhatsApp provider, who pays the credits, limits per plan (see Q-I).
Answer: **Proposed decision:** SMS and WhatsApp messaging remain OFF throughout the trial, so no provider account, credit purchase or automatic alerts are promised. Critical clinical escalation must use verified on-site/phone procedures. Later select contracted provider(s) after testing Cameroonian delivery rates, consent, privacy and deliverability; tenant bears pass-through messaging charges under a configurable monthly budget and hard usage cap, with plan limits in Q-I. **Provider/account owner and prices pending.**


---

## Legal and privacy (needs your lawyer or the privacy officer) (5)

### Q-G1 [TRIAL] Consent process for the trial (Processus de consentement pour l'essai)
Today there is no consent or e-signature module (module 4), and the legal basis and patient notice under Cameroon data-protection law are not defined.
Need: the interim process (suggestion: paper consent held by the clinic, with a note in the record); the legal text patients see; who is the data-protection contact.
Must be signed by: privacy officer and legal.
Answer: **Proposed interim process, NOT legal approval:** Each clinic remains responsible for giving patients a clear French/English privacy notice identifying controller, purposes, legal bases, recipients, retention and rights. Where consent is legally required, use signed paper consent retained securely at the clinic and record consent status/version/date in the EHR; do not assume consent is the sole lawful basis for necessary clinical care. No unapproved e-signature, partner sharing or research reuse. Appoint a named privacy contact, complete a privacy impact assessment and obtain legal review under Cameroon Law No. 2024/017 and applicable health rules before any real data. **Privacy and legal signatures/contact pending.**

### Q-G2 [TRIAL] Retention periods (Durées de conservation)
Nothing can be purged by the application (the audit trail is append-only on purpose). Need the period for: patient records, archived patients, audit trail, personnel data (licence numbers, phones, salaries), message content, signed form submissions, partner delivery logs, usage records, records of a clinic that leaves, legal hold.
Sample values: "Patient records ___ years after last visit".
Must be signed by: privacy officer, compliance.
Answer: **Decision: do not invent statutory retention years. Approval is a prerequisite to live processing.** Publish a clinic-specific signed retention schedule covering: patient/archived charts (per applicable clinical law), audit/security access records (risk- and law-based minimum), employee identity/HR/payroll (employment/tax rules), SMS (OFF in trial), signed e-forms (OFF; paper retained by clinic), partner logs (OFF), usage analytics (minimize and aggregate), exiting-clinic data (Q-G4), encrypted backups (currently 30-day rotation under Q-H3), and legal holds (preserve until formally released). Apply hold-aware deletion/anonymization and backup expiration; immutable auditing must not become indefinite unlawful retention. **All specific mandatory periods require privacy/compliance sign-off.**

### Q-G4 Data export and leaving (Export des données et départ)
Need: if a clinic leaves, what it gets (full export in which format), by when, how long OPES keeps the data afterwards, how deletion is proven; patients' rights to access their data and how requests are handled; breach notification contact and delay.
Must be signed by: privacy officer and legal.
Answer: **Proposed exit standard, NOT legal approval:** On termination provide an authenticated full tenant export in human-readable PDF plus structured CSV/JSON, with attachments, identifiers, code systems, metadata and an export manifest/checksums (FHIR resources where implemented and validated). Target export within 30 calendar days of a verified request, subject to contract; allow clinic confirmation of completeness. Purge OPES-controlled active copies after a signed handover and lawful retention review; let encrypted backups expire on the documented cycle, issue a deletion attestation listing holds/exceptions. Route verified patient access/correction requests to the clinic controller through a documented workflow; notify the named controller/privacy contact promptly on suspected breach and apply counsel-confirmed statutory notification periods. **Privacy/legal approval pending.**

### Q-G6 Partner and API access to patient data (Accès des partenaires aux données patients)
Nothing is enabled. Need: confirm that no partner gets patient data during the trial (suggestion). If later: the consent model, which events a partner may subscribe to (event names themselves can reveal health facts), data-processing agreement text, partner approval process, certification, API key lifetime (placeholder 90 days, maximum 365) and rotation overlap (7 days), who manages keys, rate limits (placeholder 60 per minute per key, 600 per tenant).
Must be signed by: privacy officer, legal and product owner.
Answer: **Confirm proposal: NO partner or external API access to identifiable patient data or patient-revealing event names during the trial.** Later enable only purpose-specific, approved access with valid lawful basis/consent where applicable, contract/DPA, data minimization, event catalogue, formal clinical/privacy/security approval, audit and immediate revocation. Proposed key policy: 90-day default, never beyond 365 days, <=7-day rotation overlap, stored hashed/managed by security; rate limit 60 requests/min/key and 600/min/tenant initially (tested per use case). No partner key or webhook activated until signed. **Privacy, legal and product signatures pending.**

### Q-G7 Where data may be stored (Lieu de stockage des données)
Need: must patient data stay in Cameroon or CEMAC, or is another region acceptable? Does the regulator or any insurer require it? (See Q-H1.)
Must be signed by: legal.
Answer: **Proposed conservative deployment rule:** Keep identifiable patient data, backups and sensitive telemetry in Cameroon where a qualified provider satisfies security/reliability requirements, pending a documented legal/data-transfer review. Do NOT assume that CEMAC hosting is legally equivalent to in-country hosting or that the 2024 law imposes a universal Cameroon-only rule. If another region is proposed, legal must document the applicable transfer conditions/authorizations, contracts, insurer restrictions and patient notice before production. **Legal signature pending.**


---

## Business and hosting (your choices and your money) (5)

### Q-H1 [TRIAL] Hosting region and provider (Région et hébergeur)
In the code today: the infrastructure files assume Google Cloud and have no region or project defaults. Nothing has been created or tested.
Need: the cloud project, the region (a latency check script exists to compare), and whether in-country hosting is required (see Q-G7).
Suggestion (not applied): the nearest region with acceptable latency to Cameroon that the legal answer in Q-G7 allows.
Must be signed by: platform owner.
Answer: **Proposed infrastructure decision, subject to Q-G7:** Prefer a Cameroon-hosted production environment only if independently validated for security, power, network redundancy, backup/restore and operational support; otherwise choose a lawful approved external region after testing real latency from all four clinics. Do not provision real patient data into the Google Cloud region merely implied by repository defaults. Create separate nonproduction/production projects/accounts (suggested `opes-clinics-trial-staging` and `opes-clinics-trial-prod`), protected secrets, monitoring and 30-day PITR-compatible backups. Provider, exact region, project IDs, costs and platform-owner signature are **pending**.

### Q-H2 [TRIAL] Domain names (Noms de domaine)
Need: the web address for the app (for example `app.______`), for the API, for the staging copy; who owns the domain registration; who manages its DNS; whether each clinic gets its own address or branding.
Answer: **Proposed addresses (not yet verified/provisioned):** `clinics.opeshealthsystems.com` (app), `api.clinics.opeshealthsystems.com` (API), `staging.clinics.opeshealthsystems.com` (test). Use one shared domain with strict tenant separation and clinic branding **inside** the app for the trial; no individual clinic subdomains until requested. Domain ownership, DNS administrator, certificate authority, reserved-name/conflict checks and actual DNS access must be verified with OPES Health Systems before deployment.

### Q-H4 [TRIAL] Who pays (Qui paie)
Need: who pays hosting, SMS, backups, domain and support during the trial; is the 3-month trial free for the 4 clinics; what the clinics pay afterwards.
Answer: **Proposed pilot cost allocation, subject to signed agreement:** OPES Health Systems may cover baseline hosting, backups, core domain and standard remote support; each clinic may cover its own internet, power and devices. Any free-trial eligibility, start/end dates, duration, subscriptions, discounts, payment terms, fees and cost allocation must be **configured per clinic/campaign in administration**, not assumed or embedded in code. Post-trial charges require a versioned, approved quotation and explicit clinic acceptance. **OPES budget approval and clinic agreements pending; no prices authorized here.**

### Q-H5 [TRIAL] Support and incidents (Assistance et incidents)
Need: support hours, on-call person, how a clinic reports a problem (phone, WhatsApp, e-mail), response time targets, status communication.
Answer: **Proposed service model (not a promise until staffed):** standard help desk Monday–Friday 08:00–18:00 Africa/Douala; priority-1 patient-safety, outage or security events require a named 24/7 on-call contact before go-live. Channels: dedicated verified support phone, WhatsApp Business and ticket e-mail (actual details pending). Candidate acknowledgement targets: P1 within 30 minutes, P2 within 4 business hours, P3 next business day; P1 status updates at least hourly. Record ticket owner, incident timeline, clinical downtime fallback, restoration and postmortem. **Assign on-call roster and approve enforceable SLAs first.**

### Q-H9 Shipping devices and equipment (Équipement et appareils)
Deployment and equipment are not included in licence prices (blueprint pricing rule). Need: who buys tablets, printers and routers for the trial clinics.
Answer: **Proposed allocation:** Each pilot clinic procures/owns and maintains its tablets, laptops, routers, UPS, printers, scanners and connectivity unless OPES separately signs an equipment donation/loan agreement. OPES supplies minimum device/security specs, remote configuration and onboarding; field installation, shipping, repairs and replacements require separately agreed budgets. Inventory each issued device and prohibit unmanaged device access to identifiable data.


---

# Decided by me (119). Tell me only if you disagree.

Money values (prices, salaries, plan prices, discounts, tax) are NOT in this list: they are settings you or each clinic edit in the app, with no number fixed in code. Clinical content for the new modules stays an empty placeholder until the clinician in the section above fills it.

- **Q-A7 [TRIAL] Languages**: French and English both on, default = the language the clinic uses with patients most.
- **Q-A8 [TRIAL] Currency and payment methods**: I decided: XAF (FCFA), whole numbers. Each clinic picks its own payment methods in the app settings.
- **Q-A10 [TRIAL] Numbering of patients, invoices and samples**: I decided: patient numbers start with MC (editable by the clinic admin); invoice and sample numbering formats are set in the app settings per clinic.
- **Q-B1 [TRIAL?] Module 4: Consent & e-Signature**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B2 [TRIAL?] Module 6: Clinician Workspace & Task Inbox**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B3 [LATER] Module 13: Anatomic Pathology & Cytology**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B4 [LATER] Module 15: Procedure & Functional Diagnostics**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B5 [TRIAL?] Module 17: Blood Bank & Transfusion**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B6 [TRIAL?] Module 20: Emergency Department**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B7 [TRIAL?] Module 22: Operating Theatre, Anaesthesia & Surgery**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B8 [TRIAL?] Module 24: Paediatrics, Neonatology & NICU**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B9 [TRIAL?] Module 25: Dental & Oral Health**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B10 [TRIAL?] Module 26: Ophthalmology & Optometry**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B11 [LATER] Module 27: ENT & Audiology**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B12 [LATER] Module 28: Oncology, Chemotherapy & Radiation Oncology**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B13 [LATER] Module 29: Nephrology, Urology & Dialysis**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B14 [LATER] Module 30: Cardiology, Pulmonology & Anticoagulation Clinic**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B15 [LATER] Module 31: Neurology, Sleep Medicine & Genetics**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B16 [LATER] Module 32: Behavioural Health & Psychiatry**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B17 [LATER] Module 33: Physiotherapy, Rehabilitation, Prosthetics & Orthotics**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B18 [LATER] Module 34: Clinical Nutrition & Dietetics**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B19 [LATER] Module 35: Dermatology, Burns & Wound Care**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B20 [LATER] Module 36: Fertility, IVF & Reproductive Health**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B21 [LATER] Module 37: Sports Medicine, Pain & Integrative Medicine**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B22 [LATER] Module 38: Transplant Management**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B23 [LATER] Module 39: Home Health, Palliative & Hospice**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B24 [LATER] Module 40: Occupational Health & Corporate Wellness**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B25 [LATER] Module 41: Forensic Medicine & Medico-Legal Unit**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B26 [TRIAL?] Module 43: Immunisation**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B27 [TRIAL?] Module 44: Community Health Worker**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B28 [LATER] Module 49: Contact Centre & Tele-Triage**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B29 [LATER] Module 54: Clinical Coding & Documentation Improvement**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B30 [LATER] Module 56: Budgeting, Treasury & Fixed Assets**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B31 [TRIAL?] Module 57: Charity, Donor & Grant Management**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B32 [LATER] Module 60: Central Sterile Supply**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B33 [LATER] Module 61: Housekeeping & Environmental Services**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B34 [LATER] Module 62: Dietary & Food Services**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B35 [LATER] Module 63: Linen & Laundry**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B36 [LATER] Module 64: Medical Waste Management**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B37 [LATER] Module 65: Mortuary**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B38 [LATER] Module 66: Porter & Internal Patient Transport**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B39 [LATER] Module 67: Ambulance & Fleet**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B40 [LATER] Module 68: Visitor, Security & Parking**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B41 [LATER] Module 69: Facility, Utilities & Emergency Preparedness**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B42 [LATER] Module 72: Staff Learning & Certification**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B43 [LATER] Module 73: Academic & Medical Education**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B44 [TRIAL?] Module 75: Infection Prevention & Control**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B45 [LATER] Module 77: Committees, Policies & Document Control**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B46 [LATER] Module 78: Medico-Legal & Release of Information**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B47 [TRIAL?] Module 79: Health Information Management**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B48 [LATER] Module 80: Patient Relations, Social Work & Chaplaincy**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B49 [LATER] Module 82: Analytics, BI & Population Health**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B50 [LATER] Module 83: Data Warehouse & Master Data**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B51 [TRIAL?] Module 93: Document, Print & Verification Service**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B52 [LATER] Module 96: Long-Term Care & Nursing Homes**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B53 [LATER] Module 97: School Health**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B54 [LATER] Module 98: Correctional**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B55 [LATER] Module 99: Pharmacovigilance & Device Vigilance**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-B56 [LATER] Module 100: Clinical Photography & Media Management**: I decided: built as a configurable shell, switched OFF for each clinic until that clinic says it offers the service. No clinical rule is built in; clinical content waits for the clinician.
- **Q-C17 Duplicate patients and merging**: built as a configurable default; changeable in the app settings.
- **Q-C18 Insurance records**: built as a configurable default; changeable in the app settings.
- **Q-C19 Patient messages and SMS**: messaging off in the trial.
- **Q-C21 Invented default values on the old offline screens**: remove all; show "not recorded".
- **Q-C22 [TRIAL] Old records brought into the new system**: built as a configurable default; changeable in the app settings.
- **Q-C23 [TRIAL] Offline conflict rules**: online-only for the trial unless the clinic has long outages (see Q-A12).
- **Q-C24 Staff shifts**: later.
- **Q-C26 Research and de-identified data**: built as a configurable default; changeable in the app settings.
- **Q-D1 [TRIAL] Price list**: built as a configurable default; changeable in the app settings.
- **Q-D2 [TRIAL] Which price applies to an invoice**: refuse off-list prices, allow a named supervisor to override with a reason.
- **Q-D3 [TRIAL] Overpayment, wrong payments and refunds**: refuse all three; refunds only by a supervisor with a written reason.
- **Q-D4 [TRIAL] Tax, VAT**: built as a configurable default; changeable in the app settings.
- **Q-D5 [TRIAL] Discounts and who may give them**: built as a configurable default; changeable in the app settings.
- **Q-D6 [TRIAL] Invoice and receipt numbering**: built as a configurable default; changeable in the app settings.
- **Q-D7 Inpatient billing**: built as a configurable default; changeable in the app settings.
- **Q-D8 Tariff changes and accounting entries**: built as a configurable default; changeable in the app settings.
- **Q-D9 [TRIAL] Cashier shifts**: built as a configurable default; changeable in the app settings.
- **Q-D10 Insurance and letters of guarantee, PEC**: built as a configurable default; changeable in the app settings.
- **Q-D12 Payroll**: keep payroll off in the trial; payroll stays with the current accountant.
- **Q-D13 Closed payroll periods**: built as a configurable default; changeable in the app settings.
- **Q-D14 Subscription billing of the clinics to OPES**: billing frequency and grace period are **admin-configurable per signed contract**; a suspension never blocks emergency care or access to existing records. No literal billing cycle or grace-period number is a source-code constant.
- **Q-D15 Suspended clinics**: never lock out; read-only after the grace period; emergencies and existing records always accessible.
- **Q-D16 Research data licensing money**: off in the trial.
- **Q-E1 [TRIAL] Interim role mapping for the trial**: as above, with the number of admins kept small.
- **Q-E2 [TRIAL] Cashier / billing role**: built as a configurable default; changeable in the app settings.
- **Q-E3 [TRIAL] Pharmacist role**: built as a configurable default; changeable in the app settings.
- **Q-E4 [TRIAL] Triage nurse and ward nurse roles**: built as a configurable default; changeable in the app settings.
- **Q-E5 Laboratory role**: built as a configurable default; changeable in the app settings.
- **Q-E6 HR and payroll roles**: built as a configurable default; changeable in the app settings.
- **Q-E7 Who may grant roles**: built as a configurable default; changeable in the app settings.
- **Q-E8 Last administrator**: built as a configurable default; changeable in the app settings.
- **Q-E9 HIV data and sensitive reads**: built as a configurable default; changeable in the app settings.
- **Q-E10 Roles with no definition yet**: built as a configurable default; changeable in the app settings.
- **Q-E11 Platform operator role**: built as a configurable default; changeable in the app settings.
- **Q-F2 [TRIAL] Facility identifiers**: built as a configurable default; changeable in the app settings.
- **Q-F3 [TRIAL] First administrator per clinic**: built as a configurable default; changeable in the app settings.
- **Q-F4 [TRIAL] Security codes**: required for everyone.
- **Q-F5 One person, one clinic**: built as a configurable default; changeable in the app settings.
- **Q-F6 Leavers and lost devices**: built as a configurable default; changeable in the app settings.
- **Q-F7 Offline work by a suspended user**: built as a configurable default; changeable in the app settings.
- **Q-F8 Patient portal logins**: disable the old portal for real data; patients get no logins during the trial.
- **Q-F9 Where the SPA and the API are served**: built as a configurable default; changeable in the app settings.
- **Q-G3 [TRIAL] Who may read the audit trail**: built as a configurable default; changeable in the app settings.
- **Q-G5 Reading of patient records is not logged today**: built as a configurable default; changeable in the app settings.
- **Q-G8 Old documents**: built as a configurable default; changeable in the app settings.
- **Q-H3 [TRIAL] Backups and disaster recovery**: daily backups plus continuous point-in-time recovery, 30 days kept, one restore test per quarter.
- **Q-H6 [TRIAL] Switching modules on for the clinics**: built as a configurable default; changeable in the app settings.
- **Q-H7 Monitoring and logs**: built as a configurable default; changeable in the app settings.
- **Q-H10 Developer documentation**: later.
- **Q-I1 [TRIAL] Plan names, targets and prices**: **NO preapproved monetary amounts in this file.** Admins create, name, activate and retire plan tiers and enter prices, billing periods and currencies in the database-backed pricing catalogue. Any example figures in the earlier source are withdrawn as implementation guidance. Publish only approved, effective-dated price versions; do not hardcode monetary values, plan counts, or defaults in application source.
- **Q-I2 Billing unit**: configurable billing model per price-book version (e.g., facility, named user, usage, module, negotiated contract, or combinations). No fixed formula is coded as a product-wide requirement.
- **Q-I3 Modules included in each plan**: configure entitlements and limits via an admin-controlled plan/module matrix; suggested combinations may be templates, **not fixed tier definitions**. Tenant-specific entitlements require an effective-dated approved plan assignment.
- **Q-I4 Limits per plan**: built as a configurable default; changeable in the app settings.
- **Q-I5 Support and service level per plan**: built as a configurable default; changeable in the app settings.
- **Q-I6 Hosting tier**: built as a configurable default; changeable in the app settings.
- **Q-I7 Add-ons**: built as a configurable default; changeable in the app settings.
- **Q-I8 VAT, annual and volume discounts**: configurable, effective-dated tax rates/rules, billing-period discounts, volume tiers, waivers and approvals; tax applicability must be verified with finance/legal and never assumed from a hardcoded percentage.
- **Q-I9 Trial and free tier**: configurable campaign eligibility, trial start/end dates, duration, credits, charges and conversion terms; no fixed free period or price is hardcoded.
- **Q-I10 Policies**: built as a configurable default; changeable in the app settings.
- **Q-I11 API plans and partner terms**: no partner access during the trial.


---

## Approval and release controls (added with these answers)

**Clinical approvers required:** clinical lead and nursing lead for Q-C1/C3/C13; clinical lead for Q-C2/C14/C16/C25; pharmacist and clinical lead for Q-C4/C5/C6; pharmacist, clinical lead and finance owner for Q-C7; pharmacist for Q-C8/C9; laboratory and clinical leads for Q-C11; radiology lead or responsible doctor for Q-C12; clinical lead and privacy officer for Q-C15; clinical lead plus terminology custodian for Q-C20. Q-C10 requires actual signed counts.

**Legal/security approvers required:** finance and legal for Q-D11; platform and security lead for Q-F1; privacy and legal for Q-G1/G4; privacy/compliance for Q-G2; privacy/legal/product for Q-G6; legal for Q-G7; platform owner for Q-H1. These **must not be marked approved** until a named human has signed with date and version of the applicable policy/configuration.

**Trial blockers:** clinic identity and inventories, trained named users, verified tenant boundaries, tested authentication and revocation, clinical sign-offs for enabled rules, controlled dispensing/stock workflows, privacy notice and legal basis, data-residency determination, signed retention schedule, verified backups and one successful restore, and staffed emergency support. **Do not mistake the 119 prior software defaults for evidence of working implementation.**

**External reference checks (guidance, not sign-off):**
- Cameroon Law No. 2024/017 of 23 December 2024 (official listing): https://www.prc.cm/en/news/the-acts/laws/7602 . The law addresses legal basis, sensitive data, retention, authorization and international transfers; Cameroon counsel must interpret deployment obligations.
- Royal College of Physicians, NEWS2 executive summary: https://www.rcplondon.ac.uk/media/ctulqqbn/news2-executive-summary_0.pdf . The standard identifies a single-parameter red score of 3, total 5–6 and total ≥7 triggers; local clinical responders must approve implementation.
