# Owner questions: what engineering needs from you to finish the platform

Questions du propriétaire : ce dont l'équipe technique a besoin pour terminer la plateforme.

**Status:** draft for the clinic owner. Nothing in this file is decided. Every "Suggestion" is only a proposal from engineering so you have something to react to; it is NOT applied anywhere in the product until you write it in the "Answer" line.

## How to use this document

1. You do not need to understand the technology. Each question says what it is for and what happens if it stays open.
2. For each question, write your answer on the `Answer:` line (or write "ask X", "not now", "same as suggestion"). A short answer is fine.
3. Where the question needs a doctor, pharmacist, accountant or lawyer, the line "Must be signed by" tells you who. Engineering will not guess clinical values, tax rules or legal text.
4. Questions marked **[TRIAL]** block the 3-month trial in the 4 clinics. Questions marked **[LATER]** can wait; the matching feature stays switched off during the trial and the clinic keeps using its current way of working.
5. Question IDs (Q-A1, Q-B7, ...) are stable. Quote them when you reply. The engineering reference (for example "C1", "F2", "I3") points to `docs/LAUNCH_BLOCKERS.md`.
6. Money is whole XAF (FCFA). Dates are day/month/year.

Sections: A) the 4 trial clinics, B) workflows of modules not yet built, C) clinical rules needing sign-off, D) money, E) roles and permissions, F) identity and login, G) data and privacy, H) deployment, I) pricing plan contents. The last section is the order in which to answer.

---

## A. The 4 trial clinics / Les 4 cliniques pilotes

Copy the block for each clinic (Clinic 1, 2, 3, 4). Where the same answer holds for all four, write "same for all".

### Q-A1 [TRIAL] Clinic names and legal identity (Noms et identité légale des cliniques)
Why: each clinic becomes one "tenant" (a separate, private space) and needs a short lower-case identifier that can never change.
Suggestion (not applied): identifier = short clinic name in lower case, no spaces, e.g. `clinique-xyz`.
Ask for each clinic: official name, short name, legal owner, RCCM number, NIU (tax number), operating licence number and expiry date, address, region, district, phone, WhatsApp, e-mail.
- Clinic 1 Answer:
- Clinic 2 Answer:
- Clinic 3 Answer:
- Clinic 4 Answer:

### Q-A2 [TRIAL] Facilities and sites per clinic (Sites et établissements de chaque clinique)
Why: the system needs one "facility" row per physical site (main building, annex, mobile unit). Staff only see the facilities they work in. (Engineering key I2.)
Suggestion (not applied): one facility per physical site; a mobile unit counts as its own facility.
Ask: how many sites per clinic; the type of each (hospital, clinic, health centre, pharmacy, laboratory, imaging centre, mobile unit); level in the health pyramid (CSI, CMA, district, regional, central); ownership (public, private, faith-based, NGO).
Answer:

### Q-A3 [TRIAL] Beds, wards and rooms (Lits, services et salles)
Why: admissions, bed state and bed-day billing need the real list of wards and beds.
Ask per clinic: ward names and type (medical, surgical, maternity, paediatric, isolation, private), number of beds per ward, gender rule if any, daily bed tariff per ward, consultation rooms, theatre/procedure rooms, imaging rooms, number of cash points, pharmacy windows, stores.
Sample values for the answer: "Ward: Maternity, 8 beds, females only, bed-day = ____ XAF".
Answer:

### Q-A4 [TRIAL] Services offered (Services proposés)
Why: modules are switched on per clinic according to the services it really offers.
Ask: tick what each clinic does today: outpatient consultations, emergency, inpatient, maternity, laboratory, radiology/ultrasound, pharmacy, dental, eye care, vaccination, HIV/TB programmes, theatre/surgery, ambulance, telemedicine, home visits.
Answer:

### Q-A5 [TRIAL] Staff roles and numbers (Rôles et effectifs du personnel)
Why: every person who logs in gets a named account with a role (see section E). We need the list of job titles and the number of people in each, per clinic, and which of them work at which site.
Ask: for each clinic, number of: director/administrator, doctors, clinical officers, nurses, midwives, pharmacists/dispensers, laboratory staff, radiology/imaging staff, cashiers/billing, HR/admin, community health agents, other.
Answer:

### Q-A6 [TRIAL] Staff who will log in on day one (Personnel connecté dès le premier jour)
Why: each person needs an account before go-live. Shared logins are not allowed.
Ask: for each person: full name, job title, clinic and site(s), mobile phone, e-mail (needed for login and security codes).
Suggestion (not applied): start with 5 to 10 people per clinic, add others after the first week.
Answer:

### Q-A7 [TRIAL] Languages (Langues)
Why: screens, forms, receipts and SMS exist in French and English (more languages exist on screens only).
Ask per clinic: default language for staff screens; languages for patient documents and SMS; do patients choose their language at registration (the product supports this); any local languages needed on printed material.
Suggestion (not applied): French and English both on, default = the language the clinic uses with patients most.
Answer:

### Q-A8 [TRIAL] Currency and payment methods (Monnaie et moyens de paiement)
Why: receipts, cash reconciliation and the accountant's reports depend on this. Real mobile-money collection is NOT built yet; payments are recorded by hand (engineering key F8).
Ask per clinic: currency (suggestion: XAF only); accepted methods today (cash, MTN Mobile Money, Orange Money, bank transfer, card, cheque, insurance voucher); merchant numbers for MTN MoMo and Orange Money that go on receipts; bank name and account for receipts; do patients pay deposits/advances; are payment plans (instalments) allowed.
Sample value: "MTN MoMo merchant number 6XX XXX XXX".
Answer:

### Q-A9 [TRIAL] Opening hours and working calendar (Horaires et calendrier)
Why: appointments, shifts and reports use them.
Ask: opening hours, emergency hours, working days, public holidays the clinic observes, time zone (suggestion: Africa/Douala).
Answer:

### Q-A10 [TRIAL] Numbering of patients, invoices and samples (Numérotation)
Why: numbers must not collide with the paper registers the clinic still uses. (Engineering key O9.)
Placeholders in the product today: patient number prefix `MC` (confirmed by owner earlier) with first value 85 (giving `MC-2026-085`); invoice start 81, payment start 101, lab accession start 81, radiology study start 81.
Ask per clinic: keep prefix `MC` or a per-clinic prefix; next unused patient number; next unused invoice and receipt number on paper; lab and imaging numbers; does the number restart each year.
Answer:

### Q-A11 [TRIAL] Existing data to bring over (Données existantes à reprendre)
Why: patient lists, stock and balances can be imported from the old tablets/computers, but the old data may be stale or per-device.
Ask per clinic: which devices hold data today; number of patients, open invoices, stock items; is a physical stock count done and signed before go-live (suggestion: yes, by the pharmacist); date the old device is "frozen".
Answer:

### Q-A12 [TRIAL] Internet, power and devices (Internet, électricité et appareils)
Why: decides whether the clinic works offline and how long. (Engineering key O5.)
Ask per clinic: devices available (tablet, laptop, phone), internet type and typical outage length per day, generator/solar, printers, receipt printers, barcode scanners.
Answer:

### Q-A13 [TRIAL] Clinic lead and support contacts (Responsable de la clinique et contacts d'assistance)
Why: engineering needs a named person per clinic for approvals, and an escalation path for incidents. (Engineering key O4.)
Ask: clinic lead, clinical lead, finance owner, pharmacist in charge, lab lead, nursing lead; who is on call after hours; who OPES calls first when something breaks.
Answer:

### Q-A14 [TRIAL] Go-live date and training (Date de démarrage et formation)
Ask per clinic: target go-live date; training days available; who trains the others (training guides exist in French and English).
Answer:

---

## B. Workflows of the modules with no code yet / Flux de travail des modules non encore développés

These 56 modules exist in the master blueprint but have no working code. Engineering will not guess how your clinic works. For each module answer the same six short questions. If a clinic does not offer the service, answer "Not offered" on the first line and skip the rest.
Suggestion for all of them (not applied): **Later** (stay off during the 3-month trial) unless one of the 4 clinics offers the service every week. Modules marked **[TRIAL?]** below are the ones most likely to matter to a clinic and deserve an early answer.

For every module the six lines are:
1. *Wanted?* Trial / Later / Not offered. 2. *Today:* what the clinic does now (paper, Excel, nothing). 3. *Who:* job titles and how many. 4. *Data captured:* the fields you write down. 5. *Forms and reports:* names of the forms, registers, certificates and monthly reports. 6. *Sample values:* 2 or 3 invented but realistic examples (a real patient name is not needed).

### Q-B1 [TRIAL?] Module 4: Consent & e-Signature (Consentement et signature électronique)
Blueprint scope: consent library, digital signature, advance directives / DNR, consent versions and withdrawal.
Flow in the blueprint: a consent form is shown in French/English, explained, signed by patient, guardian and witness, stored, and may be withdrawn.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B2 [TRIAL?] Module 6: Clinician Workspace & Task Inbox (Espace de travail du clinicien et boîte de tâches)
Blueprint scope: daily patient worklist, results to review and sign, co-signature queue, tasks and handoffs.
Flow in the blueprint: items (result, task, message) arrive, are prioritised, acted on and closed; overdue items escalate.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B3 [LATER] Module 13: Anatomic Pathology & Cytology (Anatomopathologie et cytologie)
Blueprint scope: grossing, blocks and slides, histology and cytology reports, frozen sections, cancer reports.
Flow in the blueprint: specimen received, blocks and slides made, microscopy, report signed, archived.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B4 [LATER] Module 15: Procedure & Functional Diagnostics (Explorations fonctionnelles et procédures)
Blueprint scope: ECG, echo, stress test, spirometry, endoscopy, EEG, audiometry and their reports.
Flow in the blueprint: test ordered, done on a device, data imported, interpreted, report signed.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B5 [TRIAL?] Module 17: Blood Bank & Transfusion (Banque de sang et transfusion)
Blueprint scope: donor registration and screening, typing, cross-match, cold-chain issue, transfusion reaction, bag traceability.
Flow in the blueprint: donor screened, blood collected, tested, stored, requested, cross-matched, issued, transfusion monitored.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B6 [TRIAL?] Module 20: Emergency Department (Service des urgences)
Blueprint scope: bay board, fast-track trauma charting, code blue records, mass-casualty mode (triage scoring already exists).
Flow in the blueprint: arrival, triage, bay, treatment, disposition.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B7 [TRIAL?] Module 22: Operating Theatre, Anaesthesia & Surgery (Bloc opératoire, anesthésie et chirurgie)
Blueprint scope: theatre booking, pre-op and safety checklists, anaesthesia record, intra-op notes, recovery room, implant registry.
Flow in the blueprint: booking, pre-op, safety checklist, operation and anaesthesia records, recovery, ward or home.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B8 [TRIAL?] Module 24: Paediatrics, Neonatology & NICU (Pédiatrie, néonatologie et néonat)
Blueprint scope: newborn registered and linked to mother, growth percentiles, NICU flow sheets, phototherapy, kangaroo care.
Flow in the blueprint: newborn registered, assessed, NICU if needed, growth and vaccination, discharge.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B9 [TRIAL?] Module 25: Dental & Oral Health (Santé bucco-dentaire)
Blueprint scope: odontogram, periodontal chart, treatment phases, dental lab cases.
Flow in the blueprint: dental exam, chart, treatment plan, phases, lab case.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B10 [TRIAL?] Module 26: Ophthalmology & Optometry (Ophtalmologie et optométrie)
Blueprint scope: visual acuity, refraction, eye pressure, spectacle prescriptions, retinal imaging.
Flow in the blueprint: eye exam, measurements, spectacle or treatment.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B11 [LATER] Module 27: ENT & Audiology (ORL et audiologie)
Blueprint scope: audiogram, tympanometry, endoscopy, hearing-aid fitting.
Flow in the blueprint: ENT exam, audiogram, procedure, fitting.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B12 [LATER] Module 28: Oncology, Chemotherapy & Radiation Oncology (Oncologie, chimiothérapie et radiothérapie)
Blueprint scope: TNM staging, tumour board, chemotherapy regimens and cycles, body-surface-area dosing, radiotherapy fractions.
Flow in the blueprint: diagnosis, staging, regimen, cycles, follow-up.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B13 [LATER] Module 29: Nephrology, Urology & Dialysis (Néphrologie, urologie et dialyse)
Blueprint scope: dialysis flow sheets, vascular access, dry weight, uroflowmetry.
Flow in the blueprint: dialysis session, flow sheet, access care, review.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B14 [LATER] Module 30: Cardiology, Pulmonology & Anticoagulation Clinic (Cardiologie, pneumologie et clinique des anticoagulants)
Blueprint scope: heart-failure and hypertension clinics, INR monitoring, cardiac rehab, asthma/COPD plans.
Flow in the blueprint: chronic clinic visit, measurements, plan, recall.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B15 [LATER] Module 31: Neurology, Sleep Medicine & Genetics (Neurologie, médecine du sommeil et génétique)
Blueprint scope: stroke pathway, epilepsy diary, sleep study scoring, family pedigree, genetic counselling.
Flow in the blueprint: neuro visit, diary, tests, counselling.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B16 [LATER] Module 32: Behavioural Health & Psychiatry (Santé mentale et psychiatrie)
Blueprint scope: PHQ-9, GAD-7 and other scales, group therapy, separate psychotherapy notes, involuntary admission records.
Flow in the blueprint: assessment with scales, therapy sessions, restricted notes, follow-up.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B17 [LATER] Module 33: Physiotherapy, Rehabilitation, Prosthetics & Orthotics (Kinésithérapie, rééducation, prothèses et orthèses)
Blueprint scope: range-of-motion and strength scores, therapy packages, exercise plans, limb measurement and fitting.
Flow in the blueprint: assessment, package of sessions, exercises, fitting.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B18 [LATER] Module 34: Clinical Nutrition & Dietetics (Nutrition clinique et diététique)
Blueprint scope: malnutrition screening, nutrition assessment, feeding orders, diet orders to the kitchen.
Flow in the blueprint: screening, assessment, diet order, review.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B19 [LATER] Module 35: Dermatology, Burns & Wound Care (Dermatologie, brûlures et plaies)
Blueprint scope: lesion body maps, burn surface area, wound measurements and photos.
Flow in the blueprint: lesion or wound recorded, measured, dressed, reviewed.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B20 [LATER] Module 36: Fertility, IVF & Reproductive Health (Fertilité, FIV et santé reproductive)
Blueprint scope: stimulation and follicle tracking, semen analysis, embryology lab, cryostorage inventory.
Flow in the blueprint: work-up, stimulation, tracking, procedure, storage.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B21 [LATER] Module 37: Sports Medicine, Pain & Integrative Medicine (Médecine du sport, douleur et médecine intégrative)
Blueprint scope: concussion assessment, chronic pain and opioid agreements, chiropractic, acupuncture and herbal records.
Flow in the blueprint: assessment, plan, sessions, review.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B22 [LATER] Module 38: Transplant Management (Gestion des greffes)
Blueprint scope: donor and recipient work-up, compatibility, waiting list, immunosuppression follow-up.
Flow in the blueprint: work-up, matching, waiting list, post-transplant follow-up.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B23 [LATER] Module 39: Home Health, Palliative & Hospice (Soins à domicile, palliatifs et hospice)
Blueprint scope: caregiver check-in with GPS, route planning, task checklists, family sign-off, bereavement follow-up.
Flow in the blueprint: visit planned, route, tasks done, family signs, follow-up.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B24 [LATER] Module 40: Occupational Health & Corporate Wellness (Santé au travail et bien-être en entreprise)
Blueprint scope: pre-employment exams, periodic screening, workplace injury claims, employer health plans.
Flow in the blueprint: employer contract, exam, fitness certificate, claim.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B25 [LATER] Module 41: Forensic Medicine & Medico-Legal Unit (Médecine légale et unité médico-légale)
Blueprint scope: injury and assault reports, sexual-assault examinations, chain of custody, court expert reports.
Flow in the blueprint: case opened, examination, evidence custody, report to court.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B26 [TRIAL?] Module 43: Immunisation (EPI) & Vaccine Cold Chain (Vaccination (PEV) et chaîne du froid)
Blueprint scope: child and adult schedules, defaulter tracing, vaccine stock and wastage, fridge temperature logs.
Flow in the blueprint: child registered, schedule, vaccine given with batch, next date, defaulter reminder, coverage report.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B27 [TRIAL?] Module 44: Community Health Worker (CHW) Mobile (Agent de santé communautaire (mobile))
Blueprint scope: offline household registration, home visits, community case management, referral to the facility.
Flow in the blueprint: household registered offline, visit, treat or refer, sync, feedback to the agent.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B28 [LATER] Module 49: Contact Centre & Tele-Triage (Centre d'appels et télétriage)
Blueprint scope: inbound call log, nurse phone-triage protocols, callback queues, outbound follow-up calls.
Flow in the blueprint: call received, caller identified, triage, advise or book or escalate, callback.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B29 [LATER] Module 54: Clinical Coding & Documentation Improvement (Codage clinique et amélioration documentaire)
Blueprint scope: coder work queues, physician queries, case-mix grouping, pre-bill audit.
Flow in the blueprint: encounter closed, coded or queried, validated, billed.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B30 [LATER] Module 56: Budgeting, Treasury & Fixed Assets (Budget, trésorerie et immobilisations)
Blueprint scope: departmental budgets vs actuals, bank reconciliation, cash-flow forecast, asset register and depreciation.
Flow in the blueprint: budget set, actuals tracked, variance reviewed; asset bought, registered, depreciated, disposed.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B31 [TRIAL?] Module 57: Charity, Donor & Grant Management (Œuvres sociales, donateurs et subventions)
Blueprint scope: indigent fund eligibility, sponsorships, NGO or government grant use and impact reports.
Flow in the blueprint: application, means assessment, approval, cover applied to bill, grant report.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B32 [LATER] Module 60: Central Sterile Supply (CSSD) (Stérilisation centrale)
Blueprint scope: tray barcoding, sterilisation cycles, biological indicators, tray expiry.
Flow in the blueprint: tray used, cleaned, sterilised, indicator checked, stored.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B33 [LATER] Module 61: Housekeeping & Environmental Services (Hygiène et entretien des locaux)
Blueprint scope: cleaning requests, bed turnaround, terminal cleaning sign-off.
Flow in the blueprint: request, cleaning, sign-off, bed ready.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B34 [LATER] Module 62: Dietary & Food Services (Restauration et diététique)
Blueprint scope: meal planning linked to diet orders, kitchen production, tray delivery.
Flow in the blueprint: diet order, meal prepared, delivered.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B35 [LATER] Module 63: Linen & Laundry (Linge et blanchisserie)
Blueprint scope: soiled-to-clean tracking, vendor wash counts, replacement stock.
Flow in the blueprint: linen collected, washed, returned, counted.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B36 [LATER] Module 64: Medical Waste Management (Gestion des déchets médicaux)
Blueprint scope: waste segregation logs, collection, incineration or disposal manifests.
Flow in the blueprint: waste segregated, collected, disposed with manifest.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B37 [LATER] Module 65: Mortuary (Morgue)
Blueprint scope: cold-storage tracking, body release, death certificate workflow.
Flow in the blueprint: body received, stored, identity verified, released, certificate.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B38 [LATER] Module 66: Porter & Internal Patient Transport (Brancardage et transport interne)
Blueprint scope: transport requests, porter dispatch, specimen and patient movement times.
Flow in the blueprint: request, dispatch, pickup, delivery times.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B39 [LATER] Module 67: Ambulance & Fleet (Ambulance et parc de véhicules)
Blueprint scope: dispatch, GPS tracking, paramedic patient care record, fuel, maintenance, driver shifts.
Flow in the blueprint: call, dispatch, transport, hand-over, vehicle upkeep.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B40 [LATER] Module 68: Visitor, Security & Parking (Visiteurs, sécurité et parking)
Blueprint scope: visitor passes, restricted-ward access, security incidents, parking, mortuary release check at exit.
Flow in the blueprint: visitor registered, pass, access, incident log.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B41 [LATER] Module 69: Facility, Utilities & Emergency Preparedness (Installations, utilités et préparation aux urgences)
Blueprint scope: medical gas, water and generator logs, fire safety, drills, disaster plans.
Flow in the blueprint: daily utility logs, inspections, drills, incident plans.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B42 [LATER] Module 72: Staff Learning & Certification (LMS) (Formation et certification du personnel)
Blueprint scope: mandatory training, competency checks, CME credits, link to the DHP certification programme.
Flow in the blueprint: course assigned, completed, assessed, certificate, renewal.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B43 [LATER] Module 73: Academic & Medical Education (Enseignement académique et médical)
Blueprint scope: rotation scheduling for students and residents, procedure logbooks, supervisor co-signing.
Flow in the blueprint: rotation scheduled, activity logged, supervisor co-signs, evaluation.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B44 [TRIAL?] Module 75: Infection Prevention & Control (Prévention et contrôle des infections)
Blueprint scope: hospital-acquired infection tracking, isolation alerts, antibiotic stewardship, culture results, care bundles.
Flow in the blueprint: infection identified, confirmed, isolation, contacts traced, reported, audits.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B45 [LATER] Module 77: Committees, Policies & Document Control (Comités, politiques et gestion documentaire)
Blueprint scope: committee minutes (pharmacy and therapeutics, transfusion, mortality review, ethics), policy and SOP versions with staff read-receipts.
Flow in the blueprint: draft, review, approval, publication, read-receipts, review date.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B46 [LATER] Module 78: Medico-Legal & Release of Information (Médico-légal et communication de dossiers)
Blueprint scope: release requests and fees, subpoenas and court orders, police case documentation, redacted watermarked exports.
Flow in the blueprint: request, identity and authority check, approval, redaction, release, fee, log.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B47 [TRIAL?] Module 79: Health Information Management (Medical Records) (Gestion de l'information de santé (dossiers médicaux))
Blueprint scope: paper chart tracking, scanning and indexing, completeness audit, retention and destruction schedule.
Flow in the blueprint: chart requested, tracked out and in, scanned, audited, retained, destroyed with certificate.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B48 [LATER] Module 80: Patient Relations, Social Work & Chaplaincy (Relations avec les patients, travail social et aumônerie)
Blueprint scope: complaints, social-work assessments, safeguarding referrals, interpreters, pastoral visits.
Flow in the blueprint: complaint received, investigated, answered, closed; social referral, assessment, plan.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B49 [LATER] Module 82: Analytics, BI & Population Health (Analyse, BI et santé des populations)
Blueprint scope: executive dashboards, productivity and utilisation, receivables analytics, quality measures, prediction of no-shows, readmissions and bed demand.
Flow in the blueprint: data to dashboards, drill-down, export.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B50 [LATER] Module 83: Data Warehouse & Master Data (Entrepôt de données et données de référence)
Blueprint scope: central reporting store, master lists of facilities, providers and services, data-quality checks.
Flow in the blueprint: load, quality checks, master lists updated, reports.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B51 [TRIAL?] Module 93: Document, Print & Verification Service (Documents, impression et vérification)
Blueprint scope: templates and letterheads, QR-code verification of certificates, watermarking, label and wristband printing.
Flow in the blueprint: document generated from a template, stamped with QR and watermark, signed, printed, verified by scan.
Suggestion (not applied): ask each clinic; keep the paper process during the trial unless the clinic offers this service weekly.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B52 [LATER] Module 96: Long-Term Care & Nursing Homes (Soins de longue durée et maisons de retraite)
Blueprint scope: resident admission and care plans, daily-living charts, periodic reviews, family communication log, long-stay billing.
Flow in the blueprint: admission, assessment, care plan, daily charting, review, monthly billing.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B53 [LATER] Module 97: School Health (Santé scolaire)
Blueprint scope: student screening, school clinic visit log, vaccination catch-up, health education sessions, parent notifications.
Flow in the blueprint: students enrolled, screened, clinic visits, referrals, parents notified.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B54 [LATER] Module 98: Correctional (Prison) Health (Santé en milieu carcéral)
Blueprint scope: intake screening, sick-call requests, chronic disease follow-up, supervised medication, clearance for transfer or court.
Flow in the blueprint: intake, sick call, treatment, supervised medication, clearance.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B55 [LATER] Module 99: Pharmacovigilance & Device Vigilance (Pharmacovigilance et matériovigilance)
Blueprint scope: adverse drug reaction and device incident capture, causality assessment, report to the national authority, recall tracking.
Flow in the blueprint: event reported, assessed, causality, submitted to authority, recall tracked.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

### Q-B56 [LATER] Module 100: Clinical Photography & Media Management (Photographie et médias cliniques)
Blueprint scope: consent-linked photos and video from phone or tablet, tagged to body site, before/after comparison, access log, nothing stored on personal devices.
Flow in the blueprint: consent checked, photo captured in app, tagged, uploaded encrypted, viewed, access logged.
Suggestion (not applied): Later; keep the current process during the trial.
- Wanted? (Trial / Later / Not offered):
- Today (what the clinic does now):
- Who does it (titles, how many):
- Data captured (fields):
- Forms and reports needed:
- Sample values:
- Answer (anything else):

---
## C. Clinical rules needing clinical sign-off / Règles cliniques à valider

Context: the platform's rules were copied exactly from the old app and are proven to give identical results, but "identical" is not "clinically correct". Engineering will NOT invent or change a clinical value. For each item: the placeholder that is in the code today, what we need from you, and who must sign. Where the code location is given, a developer can show the exact numbers to the signer.

Default for every item in this section (suggestion, not applied): the matching feature stays OFF in the trial unless the signer has signed. Engineering reference: `docs/CLINICAL_REVIEW_TODO.md` and keys C1 to C11 in `docs/LAUNCH_BLOCKERS.md`.

### Q-C1 [TRIAL] Triage scoring (Score de triage)
In the code today: weights and cut-offs in `TriageScoring.java` (rule BR-001). Quirks kept on purpose: a value of 0 counts as "not recorded"; the emergency override depends on English wording; triage ignores the patient's age (no children's ranges).
Need: written approval of the thresholds, weights and wording, OR the list of changes (actual values per age group).
Must be signed by: clinical lead (and nursing lead).
Answer:

### Q-C2 [TRIAL] Decision-support alerts (Aide à la décision clinique)
In the code today: alert thresholds for sepsis, dehydration, low oxygen, glucose and blood pressure, with advice texts including treatment advice (`ClinicalDecisionSupport.java`, BR-002). The hypertensive-crisis message has a wording slip kept as is.
Need: approve or give the real thresholds and approved advice texts (French and English); say whether treatment advice text should be shown at all.
Must be signed by: clinical lead.
Answer:

### Q-C3 [TRIAL] NEWS2 early-warning score (Score d'alerte précoce NEWS2)
In the code today: NEWS2 (`News2.java`, BR-003) lacks the standard rule "any single parameter in the red band triggers escalation". A workflow rule "NEWS2 >= 7 escalation" and "SpO2 < 92%" exist as unreviewed seed data and are not executed by anything.
Need: should the single-parameter rule be added? What happens at each score level (who is called, how fast)? Should nurses' ward rounds calculate it automatically (not wired today)?
Must be signed by: clinical lead and nursing lead.
Answer:

### Q-C4 [TRIAL] Dosing suggestions (Posologies suggérées)
In the code today: every weight-based regimen, quantity, duration and instruction text is in `src/lib/dosing.ts` and `DosingSuggestions.java` (BR-008). Known problems kept on purpose: the drug is matched by words in its name (any "analgesic" gets the paracetamol regimen; "Torsemide" matches "ors"); quantities are fixed, not computed from dose x frequency x duration; children's dose text scales with weight without any cap; weight is guessed from age and sex when not recorded; "paediatric" means under 12 years or under 40 kg.
Need: approved list of drugs and regimens (or "turn suggestions off"); the weight bands; the real quantity rule; the paediatric definition.
Must be signed by: pharmacist in charge and clinical lead.
Suggestion (not applied): turn dosing suggestions off for the trial and prescribe by hand until the list is signed.
Answer:

### Q-C5 [TRIAL] Paediatric dose limits (Limites de dose pédiatrique)
In the code today: `PediatricDose.java` (BR-009) is pure arithmetic with no maximum dose, no minimum weight and no validation of impossible numbers.
Need: maximum single dose, maximum daily dose, minimum weight and age per drug, and what happens at a breach (block or warn).
Must be signed by: pharmacist and clinical lead.
Answer:

### Q-C6 [TRIAL] Prescribing safety checks (Contrôles de sécurité des prescriptions)
In the code today: NO allergy check, no drug-interaction check, no duplicate-treatment check, no kidney-function adjustment, no maximum-daily-dose check anywhere. `PrescribingGuard.java` is an empty placeholder that allows everything and only logs "no guard configured".
Need: which checks you want, the rules for each (interaction list, allergy classes, maximum doses), and whether a breach blocks the prescription or only warns. Until then, the safe-use rule for the trial (for example: pharmacist double-checks every prescription by hand).
Must be signed by: pharmacist in charge and clinical lead.
Answer:

### Q-C7 Standalone prescriptions (Ordonnances autonomes)
Today a prescription is part of the consultation record; stock is deducted when the consultation is saved. Nine decisions are listed in `docs/PRESCRIPTIONS_DECISION.md`. Plain version: (1) keep it that way or make prescriptions separate orders; (2) states such as ordered, verified, dispensed, cancelled and who moves them; (3) deduct stock at consultation or at dispensing; (4) separate "prescribed" and "dispensed" quantity, partial dispensing; (5) can a prescription be amended or cancelled and returned to stock; (6) safety checks (see Q-C6); (7) prescriber registration number, signature, controlled drugs, retention under Cameroon rules; (8) does dispensing create an invoice line; (9) what happens to two old generic prescription tables.
Suggestion (not applied): keep prescriptions inside the consultation for the trial.
Must be signed by: pharmacist, clinical lead, finance owner.
Answer:

### Q-C8 [TRIAL] Stock expiry rule, FEFO (Règle de péremption : premier expiré, premier sorti)
In the code today: lots are only sorted by expiry on screen; dispensing from an expired lot is flagged on the ledger but never blocked.
Need: choose one: (a) display only, (b) warn at dispensing, (c) block dispensing from a lot while a lot that expires earlier is still available.
Suggestion (not applied): (b) warn at dispensing.
Must be signed by: pharmacist in charge.
Answer:

### Q-C9 [TRIAL] Stock shortfalls and reorder level (Ruptures de stock et seuil de réapprovisionnement)
In the code today: when a consultation asks for more than is in stock, a shortfall is recorded and any admin or clinician can resolve it with a note. Low stock means "on hand is less than or equal to the minimum threshold".
Need: which role resolves shortfalls and what counts as an acceptable resolution; confirm the low-stock rule; reorder thresholds per item per clinic.
Suggestion (not applied): the pharmacist resolves, the note is mandatory.
Must be signed by: pharmacist in charge.
Answer:

### Q-C10 [TRIAL] Physical stock count before opening balances (Inventaire physique avant ouverture)
Imported stock comes from old browser data that may be wrong. Need: date of a counted and signed stock count per clinic, and who signs.
Suggestion (not applied): count the day before go-live, signed by pharmacist and clinic lead.
Answer:

### Q-C11 [TRIAL] Laboratory workflow (Flux du laboratoire)
In the code today: orders and results are as in the old app. No lab technician role and no separate "verifier" step; results are final (no amendment); reference ranges are free text typed by the technician (no automatic abnormal flag); critical results only send an internal event with no recipient or escalation. Accession numbers `ACC-YYYY-NNN`, start 81.
Need: who may order, record and verify; may a result be corrected and how it is shown; reference ranges by test (and sex/age); what is a critical value per test; who is phoned, how fast, and how it is recorded; numbering format.
Must be signed by: laboratory lead and clinical lead.
Answer:

### Q-C12 Radiology (Radiologie)
In the code today: imaging orders follow the old app. A study imported as completed has no completion time (order time is used as a placeholder) and the radiologist's identity is `legacy-import`. Numbering `RAD-YYYY-NNN`, start 81.
Need: who signs a report; are old completed studies re-read or given a manual completion time.
Must be signed by: radiology lead or doctor in charge.
Answer:

### Q-C13 Inpatient rules (Règles d'hospitalisation)
In the code today: the old app allowed admitting into an already-occupied bed (now a design question); no nurse or ward-clerk role; no transfers between wards, no bed reservation, no ward capacity limit; no required content for the discharge summary; NEWS2 not linked to ward rounds.
Need: who may admit and discharge; may a patient have two active admissions; may a bed hold two patients (suggestion: no); transfer and reservation rules; capacity limit; required discharge-summary content; a ward-by-ward census before go-live.
Must be signed by: nursing lead and clinical lead.
Answer:

### Q-C14 Consultation records and amendments (Dossiers de consultation et corrections)
In the code today: a consultation record cannot be edited after saving (no addendum); only the role "clinician" can record triage and consultations; no difference between doctor and nurse; follow-up updates allowed to clinician and admin.
Need: may a record be corrected by an addendum, by whom; who may record triage (nurses?), consultations, follow-ups.
Must be signed by: clinical lead.
Answer:

### Q-C15 Pregnancy and HIV programmes (Programmes grossesse et VIH)
In the code today: only enrolment exists. Nothing yet for antenatal visit schedule, risk scoring, due-date calculation, treatment regimen list and eligibility, viral-load and CD4 monitoring, status changes (lost to follow-up, transfer, death), duplicate enrolment. HIV records readable by admin and clinician only; HIV data synced to every device that pulls the stream.
Need: the specification of each of the above, who may read HIV data, whether access is audited, whether consent is recorded, whether pregnancy and HIV data must be separated further, and which devices may hold HIV data.
Must be signed by: clinical lead and privacy officer.
Suggestion (not applied): keep these two programme screens off in the trial; keep the clinic's paper registers.
Answer:

### Q-C16 Remote consultations (Téléconsultations)
In the code today: any status can follow any status; no routing rule, priority or time limit.
Need: who sees the queue, priority order, escalation of an unanswered emergency request, answer time limit, allowed status changes, who may cancel.
Must be signed by: clinical lead.
Suggestion (not applied): later.
Answer:

### Q-C17 Duplicate patients and merging (Doublons et fusion de patients)
In the code today: a possible duplicate is flagged only when the national health id or the phone number is exactly equal. A shared phone (family) is a weak match, so these are suggestions for a human. A merge is NOT executed; approving only records a decision.
Need: matching fields (add name + birth date? ignore spaces or capital letters? similar spellings?); which record's details win in a merge; what happens to the old record's consultations, prescriptions, tests, admissions, invoices, payments, insurance and messages; whether the old clinic number still finds the patient; who may merge, whether a second person must approve; may a merge be undone and for how long.
Must be signed by: clinical lead and privacy officer.
Answer:

### Q-C18 Insurance records (Assurances)
In the code today: a policy never expires by itself even after its expiry date; the list of 7 insurers is fixed; a manual "paper certificate" check can be done by admin or clinician with a reason; no real-time insurer check exists (it answers "error").
Need: does an expired policy stop counting; who may use the manual override; may each clinic keep its own insurer list; the list of insurers each clinic works with.
Must be signed by: finance owner.
Answer:

### Q-C19 Patient messages and SMS (Messages aux patients)
In the code today: 34 ready-made French/English templates (reminders, results, etc.) were copied from the old app and nobody has checked their medical wording or translation. No consent or opt-out for SMS, WhatsApp or e-mail; no quiet hours; message text (with patient names) is kept without a deadline; no real sending provider.
Need: review and approval of each template (or the short list you want); consent and opt-out rule; quiet hours; how long message content is kept; who may send; which provider.
Must be signed by: clinical or communications lead and privacy officer.
Suggestion (not applied): messaging off in the trial.
Answer:

### Q-C20 Clinical forms, terminology and workflow rules (Formulaires cliniques, terminologie et règles)
In the code today: 6 seeded forms (consent, anaesthesia/ASA and others), 34 terminology concepts and a few workflow rules were copied unreviewed; the rules are not executed. Mappings to ICD-10/11, SNOMED, LOINC, ATC and the national essential-medicines list (CENAME) are unvalidated.
Need: approve each form before use; retention period of signed submissions; approve or drop each term and mapping; who may approve a change request (are two admins enough, i.e. separation of duties).
Must be signed by: clinical lead and the person responsible for terminology.
Answer:

### Q-C21 Invented default values on the old offline screens (Valeurs par défaut inventées hors ligne)
In the code today, when working offline the old screens fill blanks with made-up values: vitals 120/80/72/37.0 (and 120/80/76/37.0/98 in ward notes), quick triage (pain score from temperature, respiratory rate 18, weight 65 kg, symptom "Headache", 2 days), default diagnosis "Uncomplicated clinical presentation" with a 2-day duration, and the remote-consult "commit" writing made-up vitals and a fixed follow-up date. The online (new) path refuses all of these.
Need: remove them everywhere, keep some, or replace by "not recorded".
Suggestion (not applied): remove all; show "not recorded".
Must be signed by: clinical lead.
Answer:

### Q-C22 [TRIAL] Old records brought into the new system (Reprise des anciens dossiers)
In the code today: imported records carry the author `legacy-import` and consultation time 00:00 UTC; historical triage levels are kept as stored (not recomputed); consultations imported are history only (no stock deducted); waiting visits already removed cannot be restored and vitals that refer to them are rejected; lab orders completed without results or verifier are not imported; open cashier shifts are rejected; form submissions from the old app all fail the seal check (engineering key M1); the old staff chat is imported by one rule and dropped by another (key M2).
Need: accept the provenance label in writing; should old triage levels be recomputed once Q-C1 is signed; who reviews every rejected record and by what date; forms: keep out, or load as "unverified legacy"; chat: import or drop.
Must be signed by: clinical lead and each clinic lead (forms also privacy officer).
Answer:

### Q-C23 [TRIAL] Offline conflict rules (Conflits lors de la synchronisation hors ligne)
In the code today: when two devices disagree the change is refused (sent to a review list). Suggested never to auto-merge: allergies, results, medication, billing amounts. Offline lab, radiology and ward notes can only be created offline; results and cancellations need internet. The offline rules document is awaiting approval (`docs/SYNC_PROTOCOL.md`).
Need: which record types are never auto-merged; who reviews the queue and how fast; is "create only offline" acceptable for clinics with long outages; maximum time a tablet may work offline before it must sign in again (no limit today).
Must be signed by: clinical lead and finance owner (financial records).
Suggestion (not applied): online-only for the trial unless the clinic has long outages (see Q-A12).
Answer:

### Q-C24 Staff shifts (Gardes et horaires du personnel)
In the code today: shift status changes (scheduled to active or absent, active to completed or absent) are the minimum implied by the old app. No rules for rest time, maximum hours, minimum staffing or leave.
Need: the rules, if shifts should drive staffing decisions.
Must be signed by: operations lead and clinical lead.
Suggestion (not applied): later.
Answer:

### Q-C25 Public-health alerts (Alertes de santé publique)
In the code today: only admin may publish; alerts imported from the old app belong to one facility.
Need: who may publish; should national ministry notices apply to the whole organisation; any ministry feed to connect (DHIS2, weekly disease reports).
Must be signed by: clinical lead.
Answer:

### Q-C26 Research and de-identified data (Recherche et données dé-identifiées)
In the code today: export release is DISABLED. Minimum group size k = 5; patient limit 50,000 per job; the check for personal data is a pattern scan, not a proof; no consent withdrawal path.
Need: do you want any research or data-licensing in the trial (suggestion: no); recipients, who approves each release, how consent is withdrawn.
Must be signed by: privacy officer and legal.
Answer:

---

## D. Money / Argent

Context: whole XAF only. The accountant must validate every figure; engineering supplies none. Engineering reference: keys F1 to F8.

### Q-D1 [TRIAL] Price list (tariffs) per clinic (Tarifs par clinique)
In the code today: no prices are loaded; invoice lines still take whatever price the user types. The old app had hard-coded prices (consultation 2,500 XAF and 1,000 XAF per lab or prescription line) that were NOT copied.
Need: the real price list for each clinic: service, price, whether it is subsidised, the co-pay percentage, and the ledger account.
Sample values: "Consultation, general doctor: ____ XAF; Malaria rapid test: ____ XAF; Bed-day, private ward: ____ XAF".
Must be signed by: finance owner.
Answer:

### Q-D2 [TRIAL] Which price applies to an invoice (Quel prix s'applique à une facture)
Need: must prices come only from the list? If a cashier types a different price: refuse it, or allow and flag it? Who may do that?
Suggestion (not applied): refuse off-list prices, allow a named supervisor to override with a reason.
Must be signed by: finance owner.
Answer:

### Q-D3 [TRIAL] Overpayment, wrong payments and refunds (Trop-perçu, paiements erronés et remboursements)
In the code today: an overpayment is now refused; the old app accepted it and set the balance to zero; negative payments and payments for unknown invoices were accepted in the old app. No void, refund or credit-note flow exists.
Need: the rule for each case; whether a refund or credit note is allowed, by whom, with what proof.
Suggestion (not applied): refuse all three; refunds only by a supervisor with a written reason.
Must be signed by: finance owner.
Answer:

### Q-D4 [TRIAL] Tax, VAT (TVA)
Need: are clinic services VAT-exempt, taxed or mixed; the VAT rate and exemptions to apply (confirm with your accountant); whether shown prices include VAT. Engineering does not assume any rate.
Must be signed by: accountant.
Answer:

### Q-D5 [TRIAL] Discounts and who may give them (Remises et autorité)
Need: types of discount (staff, indigent, charity, negotiated), the maximum percentage, who may approve each, how it is recorded. The insurance co-pay discount is still calculated on the screen from the tier text; it must move to the server or be confirmed by finance before billing is switched on.
Must be signed by: finance owner.
Answer:

### Q-D6 [TRIAL] Invoice and receipt numbering (Numérotation des factures et reçus)
In the code today: placeholders (invoice start 81, payment start 101); no rule for year change.
Need: format (for example `FAC-2026-000081`), restart each year or not, one series per clinic or shared, legal details printed (NIU, RCCM).
Must be signed by: accountant.
Answer:

### Q-D7 Inpatient billing (Facturation des hospitalisations)
In the code today: billing at discharge is refused (the old client prices were removed).
Need: the rule: bed-days per night or per 24 hours, deposits at admission, interim invoices, how drugs, tests and procedures are added.
Must be signed by: finance owner.
Answer:

### Q-D8 Tariff changes and accounting entries (Changements de tarifs et écritures comptables)
In the code today: a price change posts an entry for the size of the change (new minus old, always positive) against account 311000, whether the price rose or fell; entries are numbered `JRN-YYYY-MM-NNN` per month; there is no chart of accounts; the old app's voucher numbers were duplicated so duplicates are rejected on import.
Need: should a rise and a fall use different accounts; do the voucher numbers match the statutory (OHADA / SYSCOHADA) format; the chart of accounts; who re-enters rejected old entries and under what numbers; are subsidised price and co-pay percent independent inputs or computed from each other.
Must be signed by: accountant.
Answer:

### Q-D9 [TRIAL] Cashier shifts (Caisse : ouverture et clôture)
In the code today: cashier shifts open and close with a count; supervisor and variance rules are not defined; only admin can operate them.
Need: must the supervisor differ from the cashier; accepted cash variance (XAF) and what happens above it; float top-up and refund flows.
Must be signed by: finance owner.
Answer:

### Q-D10 Insurance and letters of guarantee, PEC (Assurances et prises en charge)
In the code today: conventions and PEC letters exist; insurance payments do not yet consume a PEC.
Need: for each insurer/mutuelle/employer: name, coverage percent, ceiling per beneficiary per year (XAF), validity dates, who validates, how a PEC applies to invoice lines (covered services only?), co-pay rules, what happens at expiry or exhaustion, claim forms and deadlines, numbering of PEC and conventions. Real-time insurer checks need each insurer's technical contract (not available yet).
Sample values: "Insurer ____, covers ___% up to ______ XAF per year".
Must be signed by: finance owner.
Answer:

### Q-D11 [TRIAL] Mobile money and payment gateways (Mobile money et passerelles de paiement)
In the code today: nothing is connected. MTN Mobile Money and Orange Money are recorded by hand. The old "connection test" invented a random result and was not copied.
Need: do you want automatic collection and receipt matching (suggestion: later); the business accounts and contracts with MTN and Orange; transaction fees and who bears them; bank accounts for settlement.
Must be signed by: finance owner and legal.
Answer:

### Q-D12 Payroll (Paie)
In the code today (placeholders, labelled "simplified" in the old code, NOT validated): social-security ceiling 750,000 XAF; employee pension 4.2%; employer family benefits 7%, employer pension 4.2%, work-injury 1.75%; 30% abatement and a 41,667 XAF deduction; income-tax brackets at 166,667 / 250,000 / 416,667 with rates 10/15/25/35%; local-tax (CAC) 10%; audio-visual levy (CFC) 1%; RAV 750 / 1,950 / 4,550 and TDL 750 / 1,500 thresholds; rounding.
Need: a written confirmation from your payroll or tax specialist of every figure, or the correct table; who approves a payslip; status steps (approved vs paid); where the staff social-security number comes from; how the monthly declaration (DIPE) is handled; payslip numbering; how a payslip becomes a payment (no bank or mobile-money file is produced); may leavers read their own payslips.
Must be signed by: payroll or tax specialist and HR.
Suggestion (not applied): keep payroll off in the trial; payroll stays with the current accountant.
Answer:

### Q-D13 Closed payroll periods (Périodes de paie closes)
In the code today: only draft payslips that match the recomputation are imported; approved or paid old payslips are rejected.
Need: how closed periods are loaded (reviewed back-fill with real approvers) or left out.
Must be signed by: finance owner.
Answer:

### Q-D14 Subscription billing of the clinics to OPES (Facturation des abonnements)
In the code today: no plan price is stored (empty until set); billing cycle, proration, tax, invoicing and collection are undecided. The old screen had fees 950k/550k/450k/250k/0 XAF that were NOT copied. "Monthly recurring revenue" counts every tenant whatever its status.
Need: billing cycle (monthly, annual), prorating on upgrade, VAT on the subscription, invoice details (legal entity, NIU), payment by MTN, Orange, bank, card; grace period; what exactly counts as recurring revenue (suspended? trial? late?).
Suggestion (not applied): monthly billing, 7-day grace period, then read-only (never blocking emergency care or access to existing records).
Answer:

### Q-D15 Suspended clinics (Cliniques suspendues pour impayé)
In the code today: a suspended subscription does NOT lock the clinic out; only a removed (deprovisioned) one is locked out.
Need: confirm that non-payment must never lock clinicians out of patient records; define what suspension does.
Suggestion (not applied): never lock out; read-only after the grace period; emergencies and existing records always accessible.
Answer:

### Q-D16 Research data licensing money (Revenus de licence de données de recherche)
In the code today: compensation values are carried over from the old app and not validated; no payment gateway; the same admin can sign, accrue and pay.
Need: only if you want research licensing: prices, payout process, approval limits, separate approver, withholding tax, re-signing of old agreements (their seals are invalid).
Must be signed by: finance owner and legal.
Suggestion (not applied): off in the trial.
Answer:

---

## E. Roles and permissions / Rôles et permissions

Context: today every module accepts only the placeholder logins `admin` and `clinician` (plus platform staff). Cashier, pharmacist, triage nurse, lab scientist and HR have no real permissions. For the trial the safest simple choice is to give each person one of those two logins and name who gets which. Engineering reference: `docs/ROLE_MIGRATION_PLAN.md`, key I3.

### Q-E1 [TRIAL] Interim role mapping for the trial (Rôles provisoires pour l'essai)
Need: confirm in writing, for each job title, which login it gets. The onboarding checklist proposes: director -> admin; doctor/clinical officer -> clinician; nurse -> clinician (assigned the nurse role); pharmacist -> clinician or admin (owner decides); cashier -> admin (owner decides); lab scientist -> clinician; data entry/HR -> admin (owner decides). Note: giving cashiers `admin` also gives them admin powers.
Suggestion (not applied): as above, with the number of admins kept small.
Must be signed by: clinic lead, clinical lead, finance owner.
Answer:

### Q-E2 [TRIAL] Cashier / billing role (Rôle caissier / facturation)
Need: the permissions: take payment, issue receipt, refund, close the cash session, see other cashiers' totals, change prices.
Must be signed by: finance owner.
Answer:

### Q-E3 [TRIAL] Pharmacist role (Rôle pharmacien)
Today admin and clinician can change stock; a pharmacist-only rule would take that away from them.
Need: who may dispense, adjust stock, receive deliveries, resolve shortfalls; may doctors still change stock.
Must be signed by: pharmacist in charge.
Answer:

### Q-E4 [TRIAL] Triage nurse and ward nurse roles (Rôles infirmier de triage et de service)
Today the nurse role has no permissions; only `clinician` may record triage and ward notes.
Need: may nurses record triage, vitals, nursing notes, admit and discharge, give medication; may nurses see all patients or only their ward.
Must be signed by: nursing lead and clinical lead.
Answer:

### Q-E5 Laboratory role (Rôle laboratoire)
No lab role exists. Need: who orders, enters results, verifies; separate verifier or not (see Q-C11).
Answer:

### Q-E6 HR and payroll roles (Rôles RH et paie)
Today any admin can see personnel files and run payroll.
Need: a separate HR officer; separate payroll approver; who sees salaries; access logging for personnel files; staff who leave keep access to their own payslips or not.
Must be signed by: clinic lead and HR.
Answer:

### Q-E7 Who may grant roles (Qui peut attribuer des rôles)
In the code today: admin only, and only a role the granter already holds (so a facility director cannot create a pharmacist or the top administrator). An admin cannot change their own roles.
Need: confirm or relax; may a clinic define its own custom roles (not built).
Must be signed by: security lead / platform owner.
Answer:

### Q-E8 Last administrator (Dernier administrateur)
Today nothing stops a clinic ending with no active administrator (two admins can suspend each other).
Need: should the system refuse to suspend the last admin? Suggestion (not applied): yes.
Answer:

### Q-E9 HIV data and sensitive reads (Données VIH et lectures sensibles)
Need: may a plain admin (non-clinician) read HIV programme data; is every read of sensitive records logged (the old app never logged reads).
Must be signed by: privacy officer and clinical lead.
Answer:

### Q-E10 Roles with no definition yet (Rôles sans définition)
The research officer and FHIR partner roles exist only as markers; public-health officer, ward matron, community agent are job titles only.
Need: do you want any of these as real roles for the trial (suggestion: no).
Answer:

### Q-E11 Platform operator role (Rôle opérateur de la plateforme)
Need: who at OPES holds `platform_admin` (control plane) and `saas_admin`; whether platform_admin replaces or sits beside saas_admin; MFA rule; two-person approval for switching modules on or off; impersonation ("act as the clinic") limits: read-only or full, does the clinic have to consent or be told, break-glass rule. Placeholders: reason at least 10 characters, 30 minutes by default, 120 maximum.
Must be signed by: platform owner and security lead.
Answer:

---

## F. Identity and login / Identité et connexion

### Q-F1 [TRIAL] How staff sign in: Firebase or Keycloak (Comment le personnel se connecte)
Plain explanation: the current screens sign people in with Google's Firebase service. The new server only understands tokens from a different tool called Keycloak. Until one of the following is chosen, no real patient data can flow. Four ways to join them:
- **A. Firebase, server checks membership on every request (recommended for the trial).** No new service to run. The sign-in proves who the person is; the server's own list of "who belongs to which clinic with which role" decides everything on every request, so suspending someone takes effect immediately. A stolen sign-in can live up to 1 hour unless the user is suspended.
- **B. Token exchange.** Firebase proves identity, the server hands out its own short (5-minute) pass. One extra secret to guard.
- **C. Keycloak sign-in everywhere.** One standard system for staff, partners and API; the biggest change and a second system to run; weeks of work.
- **A with custom claims.** Needs an extra connection to Firebase's admin tools that is not built.
Suggestion (not applied): option A with membership check for the 3-month, 4-clinic trial; revisit B or C before scaling.
Note: no option has been proven against a real provider yet; engineering will first prove it with a test account in a staging copy. Engineering key I1. Reference: `docs/IDENTITY_BRIDGE_DECISION.md`.
Must be signed by: platform owner and security lead.
Answer:

### Q-F2 [TRIAL] Facility identifiers (Identifiants des établissements)
Need: approve the facility id of every site (from Q-A2), and choose: a facility selector on screen, or one fixed facility per user account (suggestion: fixed single facility for each clinic's staff, selector only for multi-site staff).
Sample value: "clinic `clinique-xyz`, facility `clinique-xyz-main`".
Answer:

### Q-F3 [TRIAL] First administrator per clinic (Premier administrateur de chaque clinique)
Today the first admin is created by the platform operator directly in the database, outside the audit trail, and the operator must apply a second-person review.
Need: for each clinic, name, phone and e-mail of the first admin; who at OPES creates it; who reviews; where the ticket is kept; MFA enrolment.
Clinic 1:
Clinic 2:
Clinic 3:
Clinic 4:
Answer:

### Q-F4 [TRIAL] Security codes (MFA) (Codes de sécurité à deux facteurs)
Need: confirm that every staff member must use a second factor (authenticator app or SMS). The server only reads the marker; the sign-in provider must enforce it.
Suggestion (not applied): required for everyone.
Answer:

### Q-F5 One person, one clinic (Une personne, une clinique)
In the code today: one identity belongs to one organisation. Staff who work for two organisations need two accounts.
Need: confirm. Does any person work at two of the 4 clinics (same organisation, two facilities is allowed)?
Answer:

### Q-F6 Leavers and lost devices (Départs et appareils perdus)
Need: confirm: disable the account the same day, never delete. A lost tablet: the account is suspended AND active sessions are revoked, but data already on the device is only protected by the device. Decide: device encryption and screen lock required; maximum offline time before the app locks (none today); wipe on sign-out.
Must be signed by: security lead.
Answer:

### Q-F7 Offline work by a suspended user (Travail hors ligne d'un utilisateur suspendu)
In the code today: work queued on a tablet by a user suspended before reconnecting is refused and kept on the tablet, not applied.
Need: discard it, or let a supervisor review and re-submit, and how this is recorded; may a supervisor push another user's queue on a shared tablet.
Must be signed by: clinical lead and security lead.
Answer:

### Q-F8 Patient portal logins (Connexion des patients au portail)
Today the old portal can expose any patient by name or phone fragment (unsafe). Patient accounts, one-time codes and consent are undecided.
Suggestion (not applied): disable the old portal for real data; patients get no logins during the trial.
Answer:

### Q-F9 Where the SPA and the API are served (Adresse de l'application et de l'API)
Today the browser app and the server must be on the same web address, or a security policy for other addresses must be approved.
Need: confirm a single address per environment (see Q-H2).
Answer:

---

## G. Data and privacy / Données et vie privée

### Q-G1 [TRIAL] Consent process for the trial (Processus de consentement pour l'essai)
Today there is no consent or e-signature module (module 4), and the legal basis and patient notice under Cameroon data-protection law are not defined.
Need: the interim process (suggestion: paper consent held by the clinic, with a note in the record); the legal text patients see; who is the data-protection contact.
Must be signed by: privacy officer and legal.
Answer:

### Q-G2 [TRIAL] Retention periods (Durées de conservation)
Nothing can be purged by the application (the audit trail is append-only on purpose). Need the period for: patient records, archived patients, audit trail, personnel data (licence numbers, phones, salaries), message content, signed form submissions, partner delivery logs, usage records, records of a clinic that leaves, legal hold.
Sample values: "Patient records ___ years after last visit".
Must be signed by: privacy officer, compliance.
Answer:

### Q-G3 [TRIAL] Who may read the audit trail (Qui peut lire le journal d'audit)
Placeholder: clinic admin reads the clinic trail; platform staff read the platform trail. Also decide whether a copy of the trail's fingerprint must be stored outside the database (so even the database owner cannot rewrite history) and how often.
Must be signed by: privacy officer and security lead.
Answer:

### Q-G4 Data export and leaving (Export des données et départ)
Need: if a clinic leaves, what it gets (full export in which format), by when, how long OPES keeps the data afterwards, how deletion is proven; patients' rights to access their data and how requests are handled; breach notification contact and delay.
Must be signed by: privacy officer and legal.
Answer:

### Q-G5 Reading of patient records is not logged today (Lectures de dossiers non journalisées)
Writes are audited; reads of patient records are not. Need: which reads must be logged (all, or only sensitive such as HIV and psychiatry).
Must be signed by: privacy officer.
Answer:

### Q-G6 Partner and API access to patient data (Accès des partenaires aux données patients)
Nothing is enabled. Need: confirm that no partner gets patient data during the trial (suggestion). If later: the consent model, which events a partner may subscribe to (event names themselves can reveal health facts), data-processing agreement text, partner approval process, certification, API key lifetime (placeholder 90 days, maximum 365) and rotation overlap (7 days), who manages keys, rate limits (placeholder 60 per minute per key, 600 per tenant).
Must be signed by: privacy officer, legal and product owner.
Answer:

### Q-G7 Where data may be stored (Lieu de stockage des données)
Need: must patient data stay in Cameroon or CEMAC, or is another region acceptable? Does the regulator or any insurer require it? (See Q-H1.)
Must be signed by: legal.
Answer:

### Q-G8 Old documents (Anciens documents)
Printed certificates and letters made by the old app have no document store. Need: regenerate when asked, or archive; for how long. Raw pharmacy dispensing feeds for research contain patient details; confirm they stay out of the new system.
Answer:

---

## H. Deployment / Déploiement

### Q-H1 [TRIAL] Hosting region and provider (Région et hébergeur)
In the code today: the infrastructure files assume Google Cloud and have no region or project defaults. Nothing has been created or tested.
Need: the cloud project, the region (a latency check script exists to compare), and whether in-country hosting is required (see Q-G7).
Suggestion (not applied): the nearest region with acceptable latency to Cameroon that the legal answer in Q-G7 allows.
Must be signed by: platform owner.
Answer:

### Q-H2 [TRIAL] Domain names (Noms de domaine)
Need: the web address for the app (for example `app.______`), for the API, for the staging copy; who owns the domain registration; who manages its DNS; whether each clinic gets its own address or branding.
Answer:

### Q-H3 [TRIAL] Backups and disaster recovery (Sauvegardes et reprise après sinistre)
Need: how often backups are taken, how long they are kept, how fast the service must come back (hours of data you can afford to lose, hours of downtime you can accept), who does a restore test and how often. A full restore rehearsal on the staging copy is required before go-live.
Suggestion (not applied): daily backups plus continuous point-in-time recovery, 30 days kept, one restore test per quarter.
Must be signed by: platform owner.
Answer:

### Q-H4 [TRIAL] Who pays (Qui paie)
Need: who pays hosting, SMS, backups, domain and support during the trial; is the 3-month trial free for the 4 clinics; what the clinics pay afterwards.
Answer:

### Q-H5 [TRIAL] Support and incidents (Assistance et incidents)
Need: support hours, on-call person, how a clinic reports a problem (phone, WhatsApp, e-mail), response time targets, status communication.
Answer:

### Q-H6 [TRIAL] Switching modules on for the clinics (Activation des modules pour les cliniques)
Today there are 14 module switches, all OFF, changed only by the platform operator in the database. Need: the list of modules each clinic starts with (suggestion: patient registration, consultations and triage, pharmacy stock, billing, and lab if the clinic offers it; the others later), who runs the change, and who checks it.
Answer:

### Q-H7 Monitoring and logs (Surveillance et journaux)
Need: where alerts are sent (phone numbers or e-mail), and whether service-health numbers may be sent to a monitoring service.
Answer:

### Q-H8 Messaging provider and SMS cost (Fournisseur de messagerie et coût des SMS)
Need: which SMS and WhatsApp provider, who pays the credits, limits per plan (see Q-I).
Answer:

### Q-H9 Shipping devices and equipment (Équipement et appareils)
Deployment and equipment are not included in licence prices (blueprint pricing rule). Need: who buys tablets, printers and routers for the trial clinics.
Answer:

### Q-H10 Developer documentation (Documentation pour développeurs)
Need (only if partners come later): languages (French and English required), hosting, status page, FAQ; name and publishing rules for the software kit (`@opeshealth/opes-api-sdk` is a placeholder), licence.
Suggestion (not applied): later.
Answer:

---

## I. Pricing plan contents / Contenu des offres tarifaires

Context: the blueprint's current prices are 4,827 / 28,790 / 93,710 XAF per month (odd amounts, taken as XAF). The brief range is 5,000 to 55,000 XAF per month. No plan is stored in the product; prices are set by the owner only. Agreed rules in the blueprint: Opescare network access is always free; every Opescare feature is free for the first year; the EMR is a separate paid system; deployment and equipment are priced separately; volume discounts apply.

### Q-I1 [TRIAL] Plan names, targets and prices (Noms, cibles et prix des offres)
Suggestion (not applied): three tiers inside the range, for example about 5,000 (pharmacy/small clinic), about 25,000 (clinic/health centre), about 55,000 (hospital), with the exact amounts rounded for easy selling. Confirm or replace; also say whether the odd blueprint amounts are intentional.
Plan 1 name / target / price (XAF per month):
Plan 2 name / target / price:
Plan 3 name / target / price:
Answer:

### Q-I2 Billing unit (Unité de facturation)
Choose: per facility, per user, per bed, or a base fee plus per user.
Suggestion (not applied): base fee per facility plus a user limit per plan.
Answer:

### Q-I3 Modules included in each plan (Modules inclus dans chaque offre)
Use the module numbers (1 to 100) of the master blueprint. Engineering will enforce them on the server. For orientation, modules that exist today: 1, 2, 3, 5, 9, 10, 12, 14, 16, 18, 19, 23, 42, 45, 47, 48, 50 to 53, 55, 70, 71, 74, 84 to 92. Modules not yet built are in section B.
Plan 1 modules:
Plan 2 modules:
Plan 3 modules:
Suggestion (not applied): Plan 1 = patient registration, consultations, pharmacy stock, simple billing; Plan 2 adds laboratory, imaging, inpatient, insurance and cashier; Plan 3 adds multi-facility, payroll, accounting, analytics and the add-ons below.
Answer:

### Q-I4 Limits per plan (Limites par offre)
Ask for each plan: users, facilities, beds, storage, SMS credits per month, price of going over each limit.
Plan 1:
Plan 2:
Plan 3:

### Q-I5 Support and service level per plan (Assistance et niveau de service par offre)
Support hours, response time, uptime target. Plan 1:  Plan 2:  Plan 3:
Answer:

### Q-I6 Hosting tier (Niveau d'hébergement)
Blueprint: pooled for all plans, dedicated database as an add-on for Plan 3.
Answer:

### Q-I7 Add-ons (Options payantes)
Price and availability of: telemedicine, AI scribe, extra SMS bundles, dedicated database, in-country hosting, premium 24/7 support, deployment, equipment, data migration, on-site training, custom work.
Answer:

### Q-I8 VAT, annual and volume discounts (TVA, remise annuelle et volume)
Need: do prices include VAT; annual prepayment discount; discount table for multi-facility customers; special prices for public, faith-based and NGO facilities; the Opescare free-first-year rule applied and separated from the EMR subscription.
Answer:

### Q-I9 Trial and free tier (Essai et offre gratuite)
Need: is the 3-month trial free; free tier or sandbox rules; what happens at the end of the trial.
Answer:

### Q-I10 Policies (Politiques)
Need: price-change notice period and whether existing customers keep their price; refund policy; cancellation with full export; unpaid accounts (see Q-D14, Q-D15).
Answer:

### Q-I11 API plans and partner terms (Offres API et conditions partenaires)
Only if a partner programme is wanted later: plan quotas, rate limits, SLA numbers, sandbox policy, minimum notice before an interface change, partner contract and data-processing agreement, usage-record retention.
Suggestion (not applied): no partner access during the trial.
Answer:

---

## Answer in this order / Ordre de réponse conseillé

These questions unblock the 4-clinic trial first. Do them in this order; everything else can follow.

**Step 1: who and where (one sitting)**
1. Q-A1 clinic names and identities
2. Q-A2 sites / facilities, then Q-F2 facility identifiers
3. Q-A13 contacts and Q-F3 first administrator for each clinic
4. Q-H1 hosting region (with Q-G7 data location) and Q-H2 domain names
5. Q-F1 Firebase vs Keycloak choice (accept the suggestion if unsure)

**Step 2: people and access**
6. Q-A5, Q-A6 staff list
7. Q-E1 interim role mapping, then Q-E2, Q-E3, Q-E4
8. Q-F4 security codes, Q-F6 leavers and lost devices

**Step 3: what the clinics need to start working**
9. Q-A3 beds and wards, Q-A4 services, Q-A8 currency and payment methods, Q-A10 numbering, Q-A12 internet and devices
10. Q-D1 price lists, Q-D2, Q-D3, Q-D4, Q-D6, Q-D9 (billing basics)
11. Q-C10 stock count, Q-C8 and Q-C9 stock rules
12. Q-H6 which modules each clinic starts with

**Step 4: clinical sign-off for what is switched on**
13. Q-C1, Q-C2, Q-C3 (triage, alerts, early-warning score), Q-C4, Q-C5, Q-C6 (dosing and prescribing safety) or the decision to keep them off with a manual rule
14. Q-C11 laboratory and Q-C22 old records, Q-C23 offline conflicts (if offline is used)

**Step 5: privacy and operations before real patient data**
15. Q-G1 consent process, Q-G2 retention, Q-G3 audit-trail readers
16. Q-H3 backups, Q-H4 who pays, Q-H5 support
17. Q-D5 discounts, Q-D11 mobile money (confirm "manual for now")

**Step 6: can wait (features stay off in the trial)**
Q-C7, Q-C12 to Q-C21, Q-C24 to Q-C26, Q-D7, Q-D8, Q-D10, Q-D12 to Q-D16, Q-E5 to Q-E11, Q-F5, Q-F7 to Q-F9, Q-G4 to Q-G8, Q-H7 to Q-H10, all of section I (pricing, needed before the first paying customer), and the module blocks of section B except those you mark "Trial".
