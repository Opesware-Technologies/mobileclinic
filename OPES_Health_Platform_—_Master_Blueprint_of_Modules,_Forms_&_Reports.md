# OPES Health Platform — Master Blueprint of Modules, Forms & Reports

Nov 12, 2026 · @Opes Health Systems

## How to use this checklist

This is the master audit-and-build checklist for the OPES health platform: audit every item against what is live, enhance what exists, and build what is missing — without deleting, renaming or overriding anything already in production. It covers 100 modules (Part 1), every form and document by department (Part 2), reports (Part 3), communication templates (Part 4) and the Cameroon/CEMAC localisation layer (Part 5).

### Audit workflow

1. **Modules (Parts 1 and 5):** set each row's Status and write in Notes what exists today, its version, and the gaps found.
2. **Forms, reports and templates (Parts 2–4):** tick an item only when it exists in production and has been verified. Unticked items are the build backlog; add "enhance:" notes under an item when it exists but falls short.
3. **Prioritise:** build in module-number order within each phase you choose, and log every change through a Change Request (2.37).

### Status values

| Status | Meaning | Next action |
| --- | --- | --- |
| Not audited | Not yet checked against the live platform | Audit it |
| Exists – OK | Live and complete for its listed features | None; re-audit each release |
| Exists – enhance | Live but missing listed features | Add the missing features only |
| Not built | Does not exist | Build as a new module |
| In progress | Being built or enhanced | Finish, test, release |
| Built & verified | Released after testing and UAT sign-off | Monitor |

### Build-safety rules (apply to every item)

- **Additive only.** No existing module, database table, field, API, form or report is deleted, renamed or overwritten. Retire things by marking them deprecated, never by removing them.
- **Numbers are permanent.** Module and section numbers never change; new items take the next free number (modules 96–100 were added this way).
- **Feature flags.** Every new module or enhancement ships switched off and is enabled per tenant, starting with one pilot facility.
- **Safe database changes.** New columns are nullable or have defaults; no drop or rename in the same release; a backup is taken before every migration.
- **Versioned APIs.** Changes go into a new API version; old versions keep working until every tenant and mobile app has moved.
- **Versioned forms.** Editing a form creates a new version; saved records keep the version they were filled on.
- **Test before release.** Regression tests, offline-sync tests and UAT on a staging copy with anonymised data; a written rollback plan for every release.

**Legend:** ★ = not in the original lists (gap filled) · ↺ = restored from the original lists after the first audit.

## Part 1 — Platform modules (95 modules, 15 domains)

The platform has 100 modules in 15 domains, ordered A to O along the patient journey and then the back office. Modules 1–95 keep their original numbers; 96–100 were added after the first audit and sit in their domains with new numbers. A ★ in the module name marks a module that was not in the original lists; a ★ or ↺ in the features column marks a feature added or restored.

### A. Patient access & front office

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 1 | Master Patient Index & Registration | Unique patient ID across all facilities; demographics, photo, ID scan, biometrics; duplicate detection and merge; next of kin, guardian, guarantor; insurance and subscriber details; ★ link to national ID / Opescare Health ID; ★ patient card and wristband printing | Exists – enhance | Live in `PatientDirectory.tsx`, `ClinicalIntakeWizard.tsx`, `PatientQRCodeModal.tsx` & `IntegrationGateway.tsx` (v3.0): Cameroon INS (`INS-CMR-...`), CNI lookup, MPI confidence matching, QR Health Pass & optical scanner (`QRScannerModal.tsx`). **Gaps:** Duplicate merge wizard UI, photo/ID document scan attachment, formal guarantor/subscriber fields, dedicated wristband label format. |
| 2 | Scheduling & Appointments | Multi-facility, provider, room and equipment calendars; recurring visits; waitlist and overbooking rules; colour-coded visit types; online self-booking; automated SMS and email reminders; ↺ automated voice-call reminders | Exists – enhance | Live in `ResourcePlanner.tsx` & `FollowUpTracker.tsx` (v3.0): Room, equipment & mobile van slot booking, patient follow-up calendar, SMPP SMS reminder dispatch, and self-service booking in `PatientPortal.tsx`. **Gaps:** Multi-facility provider calendar grid, recurring visit series, waitlist/overbooking rules, email & automated voice-call (IVR) reminders. |
| 3 | Queue & Patient Flow | Check-in/check-out; token tickets; waiting-room display screens; wait-time tracking; ★ self-service kiosk; ★ patient location tracking between service points | Exists – enhance | Live in `TriageStation.tsx`, `PatientPortal.tsx` & `FacilityOverview.tsx` (v3.0): Acuity-sorted triage & pre-consult queue, self-service patient intake kiosk (`PatientPortal.tsx`), fast-track transfer to consult/IPD. **Gaps:** Token ticket printing, public waiting-room TV display view, timestamped wait-time analytics, real-time inter-department patient location tracking. |
| 4 | Consent & e-Signature Management | Consent library; digital e-signatures; advance directives and DNR; ★ consent versioning and withdrawal tracking | Exists – enhance | Live in `DocumentTemplates.tsx` (`surgical_consent` MINSANTE template with QR verification). **Gaps:** Standalone Consent Library module, touch/stylus digital e-signature pad, DNR/advance directive registry, consent versioning & withdrawal workflow. |

### B. Outpatient clinical care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 5 | Clinical Documentation & Charting (EMR) | Specialty SOAP templates; macros and smart phrases; voice dictation and AI ambient scribe; problem, allergy, immunisation, medical/surgical/family history; vitals, growth charts, flow sheets; anatomical drawing tools | Exists – enhance | Live in `DoctorConsultation.tsx`, `ClinicalIntakeWizard.tsx`, `PatientVitalsTrend.tsx` & `VitalsTrendChart.tsx` (v3.0): Structured SOAP charting, ICD-10 quick presets, known allergies/chronic conditions, longitudinal vitals graphing. **Gaps:** Specialty SOAP macros/smart phrases, voice dictation / AI ambient scribe, WHO/CDC growth chart percentiles, interactive anatomical drawing canvas. |
| 6 | ★ Clinician Workspace & Task Inbox | Daily patient worklist; results to review and sign; co-signature queue for residents and verbal orders; tasks and handoffs between staff | Exists – enhance | Partial worklists exist in `TriageStation.tsx`, `DoctorConsultation.tsx` & `FacilityOverview.tsx`. **Gaps:** Unified Clinician Inbox view aggregating unsigned lab/imaging results, resident/verbal order co-signature queue, and structured staff task handoffs. |
| 7 | Referral & Care Coordination | External physician directory; closed-loop referral tracking; automated consult letters; care coordination across primary, secondary, tertiary levels; ★ counter-referral back to the sending facility | Exists – enhance | Live in `DocumentTemplates.tsx` (`counter_referral` & `lab_referral` MINSANTE forms) and `RemoteConsult.tsx` (specialist tele-consult escalation). **Gaps:** External physician/facility directory table, closed-loop referral status tracker (sent → received → counter-referred) across CSI / CMA / District / Regional pyramid. |
| 100 | ★ Clinical Photography & Media Management | Consent-linked capture of clinical photos and video from phone or tablet; attach to chart and wound/lesion maps; before/after comparison; no storage on personal devices; access logging | Not built | Camera access exists only for QR/barcode scanning (`CameraBarcodeScannerModal.tsx`, `QRScannerModal.tsx`). Needs consent-linked clinical photo/video capture, lesion map attachment, before/after comparison slider, and media access audit log. |

### C. Orders, medication & decision support

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 8 | Computerised Provider Order Entry (CPOE) | One ordering hub for medicines, labs, imaging, procedures, consults; order sets and care protocols; verbal/telephone order co-signing; ↺ bidirectional lab ordering with automatic result ingestion into the chart | Exists – enhance | Live in `DoctorConsultation.tsx`, `LabImagingWorkflow.tsx` & `LabManagementDashboard.tsx` (v3.0): Integrated ordering for labs, radiology studies, and prescriptions during consultation with SQLite persistence. **Gaps:** Unified CPOE order sets/care protocols, procedure/consult orders in one hub, verbal/telephone order co-signing, automatic bidirectional lab result push notifications into active chart. |
| 9 | E-Prescribing & Medication Management | eRx to retail and mail-order pharmacies; controlled-substance prescribing with 2FA; PDMP checks; medication reconciliation; refill and renewal queues | Exists – enhance | Live in `DoctorConsultation.tsx`, `PrescriptionHelper.tsx`, `DocumentTemplates.tsx` (`prescription_official`) & `PatientPortal.tsx` (v3.0): Formulary-linked e-prescribing, dosing helper, printable bilingual prescriptions, patient refill requests. **Gaps:** Controlled-substance 2FA signing, formal medication reconciliation workflow on admission/transfer/discharge, external retail pharmacy eRx dispatch. |
| 10 | Clinical Decision Support | Drug–drug, drug–allergy, drug–condition alerts; weight- and renal-based dose calculators; risk calculators; preventive care reminders; critical-value alerts; evidence-based order sets | Exists – enhance | Live in `offlineSqlEngine.ts` (`evaluateCdsAlerts`), `TriageStation.tsx`, `ClinicalIntakeWizard.tsx` & `DoctorConsultation.tsx` (v3.0): Real-time MEWS/ETAT scoring and automated CDS alerts for Sepsis, Hypoxia, Dehydration, Hyperglycemia & Hypertensive Crisis. **Gaps:** Automated drug–drug / drug–allergy / renal eGFR interaction engine during prescribing, weight-based paediatric calculator, preventive care recall rules. |
| 11 | ★ Clinical Pharmacy & Medication Safety | Pharmacist order verification; intervention log; high-alert medicine double-check; IV admixture and TPN compounding records; antimicrobial stewardship review | Not built | Dispensing exists in `PharmacyInventory.tsx`, but clinical pharmacist verification queue, pharmacist intervention log, high-alert dual-signoff, IV/TPN compounding, and antimicrobial stewardship review are not yet built. |

### D. Diagnostics & ancillary services

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 12 | Laboratory Information System (LIS) | Specimen collection, barcode labels, tracking; analyser interfacing (HL7/ASTM); auto-validation; critical values; result publishing; ★ internal QC (Levey-Jennings, Westgard rules); ★ external quality assessment; ★ reagent stock; ★ referral of samples to reference labs | Exists – enhance | Live in `LabManagementDashboard.tsx`, `LabImagingWorkflow.tsx` & `DocumentTemplates.tsx` (`lab_referral`, `lab_results_report`) (v3.0): Accession numbers, specimen barcode collection, 8 MINSANTE test panels, reference range & critical panic flags, verified result printing, reference lab referral form. **Gaps:** HL7/ASTM analyser interface simulator, Levey-Jennings / Westgard internal QC charts, EQA logs, dedicated lab reagent lot stock tracking. |
| 13 | ★ Anatomic Pathology & Cytology | Grossing; block and slide tracking; histology and cytology reporting; frozen sections; synoptic cancer reports | Not built | Not present in current codebase. |
| 14 | Radiology (RIS) & PACS | ↺ Radiology and imaging orders with PACS viewing links in the chart; modality scheduling and worklists; radiologist templates and dictation; zero-footprint DICOM viewer; ★ patient radiation dose tracking; ★ MRI safety screening | Exists – enhance | Live in `LabManagementDashboard.tsx` (Radiology tab), `LabImagingWorkflow.tsx` & `DocumentTemplates.tsx` (`radiology_report`) (v3.0): X-Ray, Ultrasound, CT & MRI ordering, status tracking, findings/interpretation entry, and official MINSANTE radiology report print. **Gaps:** Interactive zero-footprint DICOM viewer, modality worklist scheduling, cumulative patient radiation dose tracker (mSv), MRI safety screening checklist. |
| 15 | ★ Procedure & Functional Diagnostics Suite | ECG, Holter, echo, stress test; spirometry and ABG; endoscopy and colonoscopy; EEG, EMG, sleep studies; audiometry — device integration and structured reports | Not built | Not present in current codebase. |
| 16 | Pharmacy Management | Outpatient dispensing and inpatient unit-dose; generic substitution; batch, lot and expiry tracking; barcode dispensing; narcotics register | Exists – enhance | Live in `PharmacyInventory.tsx`, `SmartInventoryDashboard.tsx`, `PharmacyLabelModal.tsx`, `RestockManifestModal.tsx` & `CameraBarcodeScannerModal.tsx` (v3.0): FEFO batch/expiry sorting, CENAME cold-chain inspection (`2°C–8°C` / `15°C–25°C`), barcode scanner, trilingual visual dosing labels, emergency lot replenishment. **Gaps:** Inpatient unit-dose cart dispensing, generic substitution workflow, dedicated locked Narcotics & Controlled Substances register. |
| 17 | Blood Bank & Transfusion | Donor registration and screening; typing, cross-match, component separation; cold-chain issue; transfusion reaction monitoring; bag traceability | Not built | Not present in current codebase. |

### E. Inpatient, acute & procedural care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 18 | Admission, Discharge & Transfer (ADT) | Real-time bed board; reservations; housekeeping status; transfers; discharge summary generation; ★ discharge clearance (bill settled before exit pass) | Exists – enhance | Live in `InpatientWardManager.tsx`, `ClinicalIntakeWizard.tsx` & `DocumentTemplates.tsx` (`admission_form`, `discharge_summary`) (v3.0): Real-time ward/bed board (Available, Occupied, Reserved, Cleaning), 1-click IPD admission, discharge summary generation, and automated Discharge-to-Billing invoice creation. **Gaps:** Formal inter-ward/inter-facility bed transfer wizard, hard billing clearance gate + printable Exit Pass (`Discharge Clearance & Exit Pass`) before bed release. |
| 19 | Nursing Station & eMAR | Barcode eMAR; care plans; SBAR handover; intake/output; Braden, Morse, pain tools; ★ early-warning score (NEWS2) with escalation | Exists – enhance | Live in `InpatientWardManager.tsx` & `DocumentTemplates.tsx` (`treatment_sheet`) (v3.0): Electronic bedside nursing rounds with vitals, observations & interventions. **Gaps:** Scheduled barcode eMAR administration grid, structured Nursing Care Plans, SBAR shift handover tool, fluid I&O balance sheet, Braden/Morse risk calculators, and inpatient NEWS2 auto-escalation. |
| 20 | Emergency Department | Triage acuity scoring; live bay tracking board; fast-track trauma charting; ★ code blue / rapid response records; ★ mass-casualty mode | Exists – enhance | Live in `TriageStation.tsx`, `EmergencyBroadcastBanner.tsx` & `TriggerEmergencyModal.tsx` (v3.0): MEWS/ETAT acuity triage queue, real-time Code Blue / Code Red / Trauma broadcast bus with response checklist & clinician acknowledgment. **Gaps:** Dedicated ED resuscitation bay board, trauma flow sheet, formal Code Blue CPR timestamped medication/defibrillation log, Mass Casualty Incident (MCI) surge mode. |
| 21 | ★ Critical Care (ICU/HDU) & Tele-ICU | Hourly ICU flow sheet; monitor and ventilator integration; SOFA/APACHE II; sedation and delirium scores; infusion pumps; remote Tele-ICU monitoring and escalation | Exists – enhance | ICU ward category exists in `InpatientWardManager.tsx` (`category: 'icu'`). **Gaps:** Dedicated ICU/HDU module with 24-hour hourly flow sheet, ventilator parameters, SOFA/APACHE II & RASS/CAM-ICU calculators, infusion pump tracking, and Tele-ICU escalation view. |
| 22 | Operating Theatre, Anaesthesia & Surgery | Theatre and equipment booking; pre-op checklists; anaesthesia records; intra-op notes; PACU recovery; ★ implant and prosthesis registry; ★ day-surgery pathway | Exists – enhance | Operating room slot booking exists in `ResourcePlanner.tsx` and pre-op surgical/anaesthesia consent in `DocumentTemplates.tsx` (`surgical_consent`). **Gaps:** End-to-end OT module with WHO Surgical Safety Checklist (Sign-In/Time-Out/Sign-Out), intra-op anaesthesia flow chart, sponge/instrument counts, PACU Aldrete score, implant registry, and day-surgery pathway. |
| 23 | Maternity, Obstetrics & Gynaecology | Antenatal tracking; partograph; labour and delivery; family planning; ★ postnatal care; ★ PMTCT (prevention of mother-to-child HIV transmission) | Exists – enhance | Live in `SpecializedClinics.tsx` (ANC/CPN cohort with EDD, gravidity/parity, TPI-SP & PTME checkpoints, longitudinal Maternal Health Passport) & `DocumentTemplates.tsx` (`anc_followup_detailed`, `birth_notification`). **Gaps:** Interactive digital WHO Partograph, structured Labour & Delivery record, Postnatal Care (PNC) mother/infant flow, Family Planning procedure log, and PMTCT Mother–Infant Pair register. |
| 24 | Paediatrics, Neonatology & ★ NICU | Newborn registration linked to mother; immunisation schedules; growth percentiles; ★ NICU flow sheets, phototherapy, kangaroo mother care | Exists – enhance | Live in `TriageStation.tsx` (ETAT paediatric triage), `DocumentTemplates.tsx` (`immunization_record`, `birth_notification`) & Paediatric Ward in `InpatientWardManager.tsx`. **Gaps:** Mother-linked newborn registration, APGAR calculator, interactive WHO child growth curves, IMCI sick-child workflow, and NICU flow sheet (phototherapy/bilirubin, KMC, neonatal feeding). |

### F. Specialty clinical modules

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 25 | Dental & Oral Health | 2D/3D odontogram; periodontal chart; treatment phases; dental lab cases | Not built | Not present in current codebase. |
| 26 | Ophthalmology & Optometry | Visual acuity, refraction, IOP; spectacle and contact lens prescriptions; retinal imaging and visual field devices | Not built | Visual acuity field exists on medical fitness certificate (`DocumentTemplates.tsx`), but no Ophthalmology/Optometry module exists. |
| 27 | ★ ENT & Audiology | Audiogram, tympanometry; nasal endoscopy and laryngoscopy; hearing aid fitting | Not built | Not present in current codebase. |
| 28 | Oncology, Chemotherapy & ★ Radiation Oncology | TNM staging; tumour board; regimen protocols and cycles; BSA dosing; ★ radiotherapy planning and fraction tracking | Not built | Not present in current codebase. |
| 29 | Nephrology, Urology & Dialysis | HD and PD flow sheets; vascular access; dialysis machine telemetry; dry weight; uroflowmetry | Not built | Renal function lab panel exists in `LabManagementDashboard.tsx`, but no Nephrology/Dialysis clinical module exists. |
| 30 | ★ Cardiology, Pulmonology & Anticoagulation Clinic | Heart-failure and hypertension clinics; INR/anticoagulation monitoring; cardiac rehab; asthma/COPD plans | Exists – enhance | Hypertension & chronic NCD tracking exists in `SpecializedClinics.tsx` and BP/HR trends in `VitalsTrendChart.tsx`. **Gaps:** Dedicated Cardiology/Pulmonology module with ECG/Echo/Spirometry reports, INR anticoagulation dosing chart, cardiac rehab, and asthma/COPD action plans. |
| 31 | ★ Neurology, Sleep Medicine & Genetics | Stroke pathway; epilepsy diary; sleep study scoring; family pedigree; genetic counselling | Not built | Not present in current codebase. |
| 32 | Behavioural Health & Psychiatry | PHQ-9, GAD-7 and other scales; group therapy; segregated psychotherapy notes; ★ involuntary admission records | Not built | Not present in current codebase. |
| 33 | Physiotherapy, Rehabilitation, Prosthetics & Orthotics | ROM and strength scoring; therapy packages; exercise plans; limb measurement and fitting; ★ occupational and speech therapy | Not built | Not present in current codebase. |
| 34 | ★ Clinical Nutrition & Dietetics | Malnutrition screening; nutrition assessment; enteral/parenteral orders; diet orders sent to kitchen | Not built | Weight/BMI & paediatric weight tracking exist in vitals/EPI templates, but no Clinical Nutrition & Dietetics module exists. |
| 35 | ★ Dermatology, Burns & Wound Care | Lesion body maps; burn surface area; wound measurement photos; HBOT sessions | Not built | Not present in current codebase. |
| 36 | ★ Fertility, IVF & Reproductive Health | Stimulation and follicle tracking; semen analysis; embryology lab; cryostorage inventory | Not built | Not present in current codebase. |
| 37 | ★ Sports Medicine, Pain & Integrative Medicine | Concussion (SCAT5); chronic pain and opioid agreements; chiropractic, acupuncture and herbal records | Not built | 1–10 pain scale exists in `ClinicalIntakeWizard.tsx`, but no Sports/Pain/Integrative Medicine module exists. |
| 38 | ★ Transplant Management | Donor/recipient work-up; compatibility; waiting list; post-transplant immunosuppression follow-up | Not built | Not present in current codebase. |
| 39 | Home Health, Palliative & Hospice | GPS caregiver check-in; route planning; task checklists; family sign-off; bereavement follow-up | Exists – enhance | Community follow-up queue & mobile outreach van itinerary exist in `FollowUpTracker.tsx` & `FieldCoverageMap.tsx`. **Gaps:** Home health caregiver GPS check-in, bedside caregiver task checklist with family sign-off, hospice palliative care plans, and bereavement follow-up. |
| 40 | ★ Occupational Health & Corporate Wellness | Pre-employment exams; periodic workplace screening; workplace injury claims; employer health plan portals | Exists – enhance | Medical fitness-to-work certificate exists in `DocumentTemplates.tsx` (`medical_certificate`). **Gaps:** Dedicated Occupational Health module for pre-employment/periodic screening cohorts, workplace injury claims, and corporate employer portals. |
| 41 | ★ Forensic Medicine & Medico-Legal Unit | Injury and assault reports; sexual assault examinations; chain of custody; expert reports for courts | Not built | Not present in current codebase. |
| 96 | ★ Long-Term Care & Nursing Homes | Resident admission and care plans; activities of daily living charts; periodic care reviews; family visit and communication log; long-stay billing | Not built | Not present in current codebase. |
| 97 | ★ School Health | Student health screening; school clinic visit log; immunisation catch-up; health education sessions; referral to facility; parent notifications | Not built | Not present in current codebase. |
| 98 | ★ Correctional (Prison) Health | Inmate intake screening; sick-call requests; chronic disease and TB/HIV follow-up; medication supervision; medical clearance for transfer or court | Not built | Not present in current codebase. |

### G. Public & community health

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 42 | ★ Vertical Disease Programmes | HIV/ART cohorts and viral load; TB DOTS and contact tracing; malaria RDT/microscopy; SAM/MAM nutrition; NTDs | Exists – enhance | Live in `SpecializedClinics.tsx` (CNLS HIV/ART cohort with TLD regimen, viral load & CD4; PNLT TB DOTS with GeneXpert & 2HRZE/4HR adherence; printable Longitudinal Health Passports) & Malaria RDT/GE in `LabManagementDashboard.tsx`. **Gaps:** Dedicated TB contact tracing register, SAM/MAM therapeutic feeding cohort chart, and NTD programme registry. |
| 43 | ★ Immunisation (EPI) & Vaccine Cold Chain | Child and adult schedules; defaulter tracing; vaccine stock and wastage; fridge temperature monitoring | Exists – enhance | Live in `DocumentTemplates.tsx` (`immunization_record` MINSANTE PEV carnet), `PublicHealthAlerts.tsx` (PEV campaign strip), `MinistryExportHub.tsx` (BCG, Pentavalent, Measles-Rubella, Yellow Fever coverage & cold-chain status) & `PharmacyInventory.tsx` (`2°C–8°C` cold-chain check). **Gaps:** Dedicated interactive EPI Immunization & Cold-Chain module with child/adult schedule tracker, automated defaulter tracing queue, vaccine stock/wastage ledger, and continuous fridge temperature log. |
| 44 | ★ Community Health Worker (CHW) Mobile | Offline household registration; home visits; community case management; referral to facility | Exists – enhance | Live in `MobileAppSimulator.tsx`, `FieldCoverageMap.tsx` & `FollowUpTracker.tsx` (v3.0): Mobile field simulator, village GPS population registry, outreach van deployment, and community revisit tracking. **Gaps:** Structured CHW Household Registration form, iCCM (integrated community case management) decision tree, and verbal autopsy capture. |
| 45 | Disease Surveillance & ★ Outbreak Response | Notifiable disease alerts; weekly IDSR reporting; ↺ immunisation reporting to public health registries; ↺ syndromic surveillance feeds; ★ outbreak line lists; ★ contact tracing and case investigation | Exists – enhance | Live in `PublicHealthAlerts.tsx` (MINSANTE COUSP epidemic hub, IDSR/SIMR v3.0 case definitions, Centre Pasteur protocols, clinician acknowledgment), `DocumentTemplates.tsx` (`epidemic_notification`), and `MinistryExportHub.tsx` (DHIS2 SNIS export). **Gaps:** Structured patient-level Outbreak Line List table, Case Investigation form, and multi-contact tracing relationship graph. |

### H. Patient engagement & virtual care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 46 | Patient Portal & Mobile App | Visit summaries, results, imaging, prescriptions; self-booking and digital check-in; secure messaging; intake forms; renewal requests; education library; ★ link to Opescare digital health passport | Exists – enhance | Live in `PatientPortal.tsx`, `PatientQRCodeModal.tsx` & `PatientHistoryPdfModal.tsx` (v3.0): Self-intake kiosk, visual sun/sunset/moon dosing schedule, refill & follow-up requests, CNPS policy viewer, MTN/Orange MoMo bill payment, printable statements, and QR Health Pass. **Gaps:** Lab/imaging result viewer inside patient portal, direct patient-to-clinician secure messaging thread, and patient health education library. |
| 47 | Telehealth & Remote Patient Monitoring | HD video with virtual waiting room; screen share and chat; split-screen charting; RPM device and wearable sync | Exists – enhance | Live in `RemoteConsult.tsx`, `TelehealthHistory.tsx` & `ClinicianCommunication.tsx` (v3.0): Specialist tele-consultation queue, priority sorting, simulated video/audio call room, and 1-click Specialist Note commit to SOAP encounter. **Gaps:** Virtual waiting room patient view, screen-sharing controls, and Remote Patient Monitoring (RPM) wearable/home device telemetry sync & alert log. |
| 48 | Patient CRM & Communications | SMS, WhatsApp, email reminders; satisfaction and NPS surveys; preventive campaigns and recall lists | Exists – enhance | Live in `ClinicianCommunication.tsx` & `FollowUpTracker.tsx` (v3.0): SMPP patient SMS dispatcher for appointment reminders, lab ready alerts, and medication alerts. **Gaps:** WhatsApp & email channel templates, post-visit NPS/satisfaction survey engine, and automated preventive care recall campaign lists. |
| 49 | ★ Contact Centre & Tele-Triage | Inbound call logging; nurse phone triage protocols; callback queues; outbound follow-up calls | Not built | Outbound follow-up list exists in `FollowUpTracker.tsx`, but no inbound Contact Centre & Nurse Phone Tele-Triage protocol module exists. |

### I. Revenue cycle & finance

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 50 | ★ Tariff, Price List & Package Management | Service price lists per payer; surgical and maternity packages; discounts and approvals; price change history | Exists – OK | Live in `FacilityManagementHub.tsx`, `InsuranceVerifier.tsx`, `enterpriseFacilityData.ts` & `wave1SeedData.ts` (Wave 1): MINSANTE tariff code registry (`TAR-CONS-...`), multi-payer conventions (`PayerConvention` for CNPS, AXA, Activa, Mutuelle BEAC, SNH Corporate, CSU), bundled surgical/maternity packages, and automatic SYSCOHADA journal logging. |
| 51 | Billing & Revenue Cycle | Automatic charge capture; ICD-10/CPT/HCPCS suggestions; superbills; split billing (co-pay, deductible, multi-payer) | Exists – enhance | Live in `HospitalRevenueHub.tsx`, `DoctorConsultation.tsx` & `InpatientWardManager.tsx` (v3.0): Automated Consultation-to-Billing and IPD Discharge-to-Billing charge capture, multi-line MINSANTE invoice builder, and automatic insurance co-pay deduction. **Gaps:** CPT/HCPCS procedure coding suggestions, formal proforma/Good Faith Estimate quotes, credit notes/refund vouchers, and multi-payer split billing (deductibles + secondary insurer). |
| 52 | Insurance, Third-Party Payers & Claims | Eligibility and pre-authorisation; claim scrubbing and batch submission (EDI 837/835 where used); denials and appeals; ★ payer conventions with insurers, mutuelles and employers; ★ letters of guarantee (prise en charge) | Exists – OK | Live in `InsuranceVerifier.tsx`, `PlatformMultipliersHub.tsx` & `wave1SeedData.ts` (Wave 1): Eligibility verification, negotiated Payer Conventions registry (insurers, mutuelles, corporate employers, CSU), interactive Letters of Guarantee (*Prise en Charge* — `LetterOfGuarantee`) with ceiling utilization bars & expiry dates, and versioned Pre-Authorisation Request form (`FORM-233-PREAUTH`). |
| 53 | Cashier, POS & Digital Payments | Multi-currency invoices and receipts; deposits; card, bank transfer, mobile money; online bill pay; payment plans; ★ cashier shift opening/closing and float | Exists – OK | Live in `HospitalRevenueHub.tsx` (Cashier Shift & Float tab), `PaymentGatewayManager.tsx` & `PatientPortal.tsx` (Wave 1): Cash, Bank Transfer, Insurance, MTN MoMo (`*126#`) / Orange Money (`*150#`) USSD push collections, printable official receipts, and Cashier Shift Opening/Closing Float Reconciliation (`CashierShiftRecord`, Form 2.33 & Report 3.3) with physical cash count, variance computation, and supervisor sign-off. |
| 54 | Clinical Coding & Documentation Improvement | Coder work queues; physician queries; DRG grouper and case-mix; pre-bill audit | Not built | Clinicians select ICD-10 codes in `DoctorConsultation.tsx` & `ClinicalIntakeWizard.tsx`, but no dedicated Medical Coder CDI work queue, physician query workflow, or DRG grouper exists. |
| 55 | General Ledger & Accounting (ERP bridge) | Chart of accounts; payables; tax; cost centres; automatic journals from billing and stock | Exists – enhance | Live in `FacilityManagementHub.tsx` (Tariffs & Accounting tab) & `enterpriseFacilityData.ts` (v3.0): SYSCOHADA-aligned double-entry accounting journal (`7061`, `7062`, `5211`, `4111`, etc.) with automatic journal entries from billing and mobile money collections. **Gaps:** Full Chart of Accounts tree browser, accounts payable (supplier invoices), cost-centre P&L allocation, and automated stock-movement journal entries. |
| 56 | ★ Budgeting, Treasury & Fixed Assets | Departmental budgets vs actuals; bank reconciliation; cash-flow forecast; fixed asset register and depreciation | Not built | Not present in current codebase. |
| 57 | Charity, Donor & Grant Management | Indigent fund eligibility; sponsorships; NGO/government grant use and impact reports | Not built | Not present in current codebase. |

### J. Operations, supply chain & facility

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 58 | Inventory, Procurement & Supply Chain | Central and sub-stores; requisitions, RFQs, POs; supplier management; reorder levels and low-stock alerts; consumption analytics | Exists – enhance | Live in `PharmacyInventory.tsx`, `SmartInventoryDashboard.tsx`, `RestockManifestModal.tsx` & `DocumentTemplates.tsx` (`inventory_requisition`) (v3.0): FEFO stock tracking, reorder threshold alerts, 1-click CENAME emergency restock manifest & official requisition form. **Gaps:** Multi-store transfers (Central Store ↔ Sub-stores/Vans), supplier directory, full RFQ → PO → Goods Received Note (GRN) procurement pipeline, and ABC/VEN consumption analytics. |
| 59 | Biomedical Asset & Equipment Maintenance | Equipment registry and warranty; preventive maintenance; calibration; breakdown tickets | Exists – enhance | Diagnostic equipment registry & status (`available`, `maintenance`, `out_of_service`) exist in `ResourcePlanner.tsx`. **Gaps:** Full Biomedical Asset Management module with serial/warranty tracking, preventive maintenance & calibration schedules, and breakdown repair tickets. |
| 60 | Central Sterile Supply (CSSD) | Tray barcoding; sterilisation cycles; biological indicators; tray expiry | Not built | Not present in current codebase. |
| 61 | Housekeeping & Environmental Services | Cleaning requests; bed turnaround; terminal cleaning sign-off | Exists – enhance | Bed `'cleaning'` status exists in `InpatientWardManager.tsx`. **Gaps:** Dedicated Housekeeping dispatch queue, bed turnaround timer, and terminal cleaning checklist sign-off. |
| 62 | Dietary & Food Services | Meal planning linked to diet orders; kitchen production; tray delivery | Not built | Not present in current codebase. |
| 63 | Linen & Laundry | Soiled-to-clean tracking; vendor wash counts; replacement stock | Not built | Not present in current codebase. |
| 64 | ★ Medical Waste Management | Waste segregation logs; collection; incineration/disposal manifests | Not built | Not present in current codebase. |
| 65 | Mortuary | Cold-storage tracking; body release; death certificate workflow | Exists – enhance | Official MINSANTE Medical Certificate of Cause of Death (`death_certificate`, Form #CM-904) exists in `DocumentTemplates.tsx`. **Gaps:** Mortuary module with cold-storage cabinet occupancy, body tagging/valuables inventory, autopsy log, and next-of-kin body release pass. |
| 66 | ★ Porter & Internal Patient Transport | Transport requests; porter dispatch; specimen and patient movement times | Not built | Not present in current codebase. |
| 67 | Ambulance & Fleet | Dispatch; GPS tracking; paramedic ePCR; fuel, maintenance, driver shifts | Exists – enhance | Mobile clinic van & ambulance booking exists in `ResourcePlanner.tsx` and geospatial deployment in `FieldCoverageMap.tsx`. **Gaps:** Real-time emergency ambulance dispatch console, paramedic pre-hospital care report (ePCR), ambulance handover form, and vehicle fuel/maintenance logs. |
| 68 | Visitor, Security & Parking | Visitor passes; restricted-ward access; security incidents; parking; ↺ mortuary release verification at exit | Not built | Not present in current codebase. |
| 69 | ★ Facility, Utilities & Emergency Preparedness | Medical gas, water, power/generator logs; fire safety; drills; disaster and mass-casualty plans | Exists – enhance | Emergency code broadcast bus (Code Blue, Code Red Fire, Code Yellow Disaster, etc.) exists in `EmergencyBroadcastBanner.tsx` & `TriggerEmergencyModal.tsx`. **Gaps:** Facility utilities monitoring logs (medical gas manifold pressure, generator/power fuel, water quality/Legionella) and fire drill/evacuation records. |

### K. Workforce

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 70 | HR, Credentialing & Rostering | Licence and privilege tracking; shift and on-call rosters; attendance; doctor commission and revenue share | Exists – enhance | Live in `FacilityManagementHub.tsx` (HR & Staff tab) & `ResourcePlanner.tsx` (24h Shift Roster) & `DocumentTemplates.tsx` (`staff_schedule_official`) (v3.0): Employee directory, ONMC/ONNO council license & expiry tracking, contract types, appraisal scores, leave balances, and shift scheduling. **Gaps:** Clinical privileging/proctoring delineation, attendance clock-in/out, and automated doctor commission/revenue-share calculator. |
| 71 | ★ Payroll & Staff Benefits | Salaries, allowances, deductions; social security declarations; payslips; leave | Exists – OK | Built & verified in `FacilityManagementHub.tsx` (CNPS Payroll & DIPE tab) & `wave1SeedData.ts` (Wave 1): Full Cameroon statutory payroll calculator (`calculateCameroonPayroll`) computing Gross Salary, Employee CNPS PVID (4.2% capped at 750,000 XAF), Employer CNPS (7.0% Family Allowance + 4.2% PVID + 1.75% AT/MP = 12.95%), DGI taxes (IRPP, 10% CAC, 1% CFC, RAV, TDL), monthly DIPE summary, and printable bilingual *Bulletins de Paie* (Form 2.35). |
| 72 | ★ Staff Learning & Certification (LMS) | Mandatory training; competency checks; CME credits; link to DHP certification programme | Not built | Not present in current codebase. |
| 73 | Academic & Medical Education | Rotation scheduling for students and residents; procedure logbooks; supervisor co-signing | Not built | Not present in current codebase. |
| 74 | ★ Secure Clinical Communication | Staff chat; paging and on-call lookup; critical result call-back; shift broadcasts | Exists – enhance | Live in `ClinicianCommunication.tsx` & `EmergencyBroadcastBanner.tsx` (v3.0): Encrypted `#general` & `#incidents` team chat channels, emergency paging broadcasts, and embedded tele-consult. **Gaps:** Direct on-call directory lookup & 1-click paging, structured Critical Result Call-Back read-back log, and shift handover broadcast templates. |

### L. Quality, safety, governance & legal

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 75 | Infection Prevention & Control | HAI tracking; isolation alerts; antimicrobial stewardship; culture sensitivity; care bundles | Not built | Not present in current codebase. |
| 76 | Incident, Risk & Quality Management | Adverse events and near misses; RCA and CAPA; accreditation checklists (JCI, ISO, national) | Not built | `#incidents` chat channel exists in `ClinicianCommunication.tsx`, but no structured Adverse Event / Incident Report, RCA/CAPA tracker, or accreditation checklist module exists. |
| 77 | ★ Committees, Policies & Document Control | Committee minutes (P&T, transfusion, M&M, ethics); policy and SOP versioning with staff read-receipts | Not built | Clinical protocol reference cards exist in `SpecializedClinics.tsx` & `PublicHealthAlerts.tsx`, but no hospital Policy/SOP version control or Committee Minutes module exists. |
| 78 | Medical-Legal & Release of Information | ROI requests and fees; subpoenas and court orders; ↺ police case documentation; redacted, watermarked exports | Exists – enhance | Watermarked/QR-verified clinical dossier PDF export exists in `PatientHistoryPdfModal.tsx` & `DocumentTemplates.tsx`. **Gaps:** Dedicated Release of Information (ROI) request & fee log, subpoena/court order register, police medico-legal case log, and field-level redaction tool. |
| 79 | ★ Health Information Management (Medical Records) | Paper chart tracking; scanning and indexing; record completeness audit; retention and destruction schedule | Not built | Digital document archive exists in `DocumentTemplates.tsx`, but paper chart tracer card tracking, external document scanning/indexing, chart delinquency audits, and retention/destruction schedules are not built. |
| 80 | ★ Patient Relations, Social Work & Chaplaincy | Complaints; social work assessments; safeguarding referrals; interpreters; pastoral care visits | Not built | Not present in current codebase. |
| 99 | ★ Pharmacovigilance & Medical Device Vigilance | ADR and device incident capture from any module; causality assessment; submission to the national regulatory authority; recall and field safety notice tracking | Exists – enhance | Versioned Pharmacovigilance ADR & Medical Device Incident Form (`FORM-236-ADR`, Section 2.13/2.36) and workflow rule (`RULE-004` serious ADR escalation to DPML) built in `PlatformMultipliersHub.tsx` (Wave 1). **Gaps:** Dedicated standalone Module 99 causality assessment dashboard and recall/field safety notice tracker. |

### M. Research

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 81 | Clinical Trials & Research (CTMS) | Eligibility screening; protocol versions; consent and randomisation; de-identified exports; ★ ethics committee submission portal; ★ biobank sample inventory | Not built | Not present in current codebase. |

### N. Data, analytics & AI

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 82 | Analytics, BI & Population Health | Executive dashboards; productivity and utilisation; A/R analytics; CQMs; predictive no-show, readmission, bed demand | Exists – enhance | Live in `FacilityOverview.tsx`, `OutreachReports.tsx`, `HospitalRevenueHub.tsx` & `FieldCoverageMap.tsx` (v3.0): Executive KPI command center, ward occupancy breakdowns, morbidity distribution, rural geo-cluster mapping, and revenue/channel charts. **Gaps:** A/R aging buckets (30/60/90/120+ days), 30-day readmission & CQM scorecards, clinician productivity analytics, and predictive no-show/bed-demand models. |
| 83 | ★ Data Warehouse & Master Data | Central reporting store; facility, provider and service master lists; data quality checks | Exists – enhance | Master lists for facility, staff, tariffs, formulary & MPI exist in `offlineSqlEngine.ts`, `FacilityManagementHub.tsx` & `SaasProgressAuditor.tsx`. **Gaps:** Dedicated Master Data Management (MDM) data quality inspector (duplicate/incomplete record scanner) and cross-tenant analytical warehouse view. |
| 84 | ★ AI Services Layer | Ambient scribe; coding suggestions; symptom triage; imaging AI plug-ins; model monitoring and human sign-off | Exists – enhance | Algorithmic MEWS/ETAT triage & CDS sepsis/hypoxia rules exist in `offlineSqlEngine.ts` and ICD-10 protocol presets in `ClinicalIntakeWizard.tsx`. **Gaps:** Dedicated AI Services Layer with ambient voice-to-SOAP scribe, automated ICD-10/CPT coding suggestions from free text, imaging AI abnormality flags, and human-in-the-loop sign-off audit log. |

### O. SaaS platform & technical

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 85 | Multi-Tenant Administration & Subscription | Organisation and branch onboarding; tiered plans; feature flags; usage metering; tenant billing; ↺ automatic platform updates for all tenants | Exists – OK | Live in `SystemAdminHub.tsx`, `FacilityManagementHub.tsx`, `HospitalRevenueHub.tsx` & `SaasProgressAuditor.tsx` (v3.0): Multi-tenant facility provisioning, 5-step facility onboarding wizard, per-tenant module feature flag toggles, SaaS subscription tiers (Mobile Van, District Hospital, Regional Referral) with MoMo billing, and release readiness auditor. |
| 86 | Interoperability & API Gateway | ↺ HL7 v2 and v3, FHIR R4, DICOM, C-CDA; ↺ record export to PDF and CSV; HIE and national registry connectors; REST APIs and webhooks; Direct messaging; ★ DHIS2, mobile money and insurer connectors | Exists – enhance | Live in `IntegrationGateway.tsx`, `MinistryExportHub.tsx`, `PaymentGatewayManager.tsx` & `OutreachReports.tsx` (v3.0): HL7 FHIR R4 Patient/Encounter bundle generator, DHIS2 v2.38 SNIS JSON/XML exporter, MINSANTE MPI connector, MTN/Orange MoMo webhook/API manager, P2P mesh discovery, and PDF/CSV/JSON/SQL exports. **Gaps:** HL7 v2/v3 & C-CDA document transformers, Direct secure messaging protocol, and automated insurer EDI 837/835 claim connectors. |
| 87 | Security, Privacy & Compliance | RBAC and ABAC; SSO, MFA, biometric login; immutable audit logs; encryption at rest and in transit; anonymisation; consent governance | Exists – enhance | Live in `LoginView.tsx`, `SystemAdminHub.tsx`, `FacilityManagementHub.tsx` (RBAC matrix), `AuditLogModule.tsx` & `biometricService.ts` (v3.0): Role-based access control matrix, WebAuthn FIDO2 biometric passkey login, and immutable SHA-256 hash-chained forensic audit ledger with CSV/JSON export. **Gaps:** Attribute-Based Access Control (ABAC) break-glass emergency chart access, SSO (OIDC/SAML), de-identification/anonymisation pipeline for exports, and patient data-subject request (DSR) workflow. |
| 88 | Offline Sync & Edge Resilience | Local caching; offline charting; conflict resolution; background sync | Exists – OK | Live in `offlineSqlEngine.ts`, `SyncQueueDashboard.tsx` & `SyncHealthMonitor.tsx` (v3.0): 100% offline-first relational engine, deterministic SQLite-to-PostgreSQL delta queue, interactive 2-way conflict resolution wizard, latency/signal telemetry, and transactional rollback. |
| 89 | Developer Marketplace & White-Label | Developer portal and sandbox; API keys; plugin marketplace; custom domains, logos, themes, email templates | Not built | API key masking exists for MoMo gateways in `PaymentGatewayManager.tsx`, but no Developer Sandbox Portal, API Key management console, Plugin Marketplace, or White-Label branding configurator exists. |
| 90 | ★ Terminology Service | ICD-10/ICD-11, SNOMED CT, LOINC, ATC, national essential medicines list; code mapping | Exists – OK | Built & verified in `PlatformMultipliersHub.tsx` & `wave1SeedData.ts` (Wave 1): Centralized Terminology Service cross-mapping ICD-10 ↔ ICD-11, SNOMED-CT, LOINC (laboratory), ATC (pharmacology), and Cameroon CENAME National Essential Medicines List with bilingual FR/EN display and custom concept registration. |
| 91 | Form Builder & ★ Workflow / Rules Engine | Drag-and-drop forms with conditional logic and code binding; ★ approval workflows; ★ configurable alerts and rules without code | Exists – OK | Built & verified in `PlatformMultipliersHub.tsx` & `offlineSqlEngine.ts` (Wave 1): Dynamic Versioned Form Builder & Runner with terminology code binding (`ICD-10`, `SNOMED-CT`, `LOINC`, `ATC`, `CENAME`), conditional visibility logic, strict version locking (`saveNewFormVersion` increments `v1.0` → `v2.0` while past submissions remain locked on their filled version), and no-code Workflow/Rules Engine (`WorkflowRuleRecord`). |
| 92 | ★ Notification & Messaging Engine | One service for SMS, WhatsApp, email, push and voice; templates in FR/EN; delivery tracking; opt-outs | Exists – OK | Built & verified in `PlatformMultipliersHub.tsx`, `ClinicianCommunication.tsx` & `wave1SeedData.ts` (Wave 1): Unified omnichannel Notification Engine housing all 34 Part 4 bilingual FR/EN templates across SMS, WhatsApp, Email, Push & Automated Voice Call (IVR), automatically selecting French or English based on the patient's registration `preferredLanguage`. |
| 93 | ★ Document, Print & Verification Service | Template rendering; letterheads; QR-code verification of certificates; watermarking; label and wristband printing | Exists – enhance | Live in `DocumentTemplates.tsx`, `EncounterSlipModal.tsx`, `PatientHistoryPdfModal.tsx`, `PharmacyLabelModal.tsx` & `PatientQRCodeModal.tsx` (v3.0): Bilingual Republic of Cameroon / MINSANTE A4 letterheads, cryptographic `CM-AUTH` QR verification stamps, pharmacy dosing pouch labels, and QR Health Pass cards. **Gaps:** Public QR verification lookup validator modal/page, custom watermark overlays, and dedicated thermal wristband print layout. |
| 94 | Localisation & Regional Compliance | Multi-language and multi-currency; ★ bilingual French/English UI and documents; ★ country rule packs | Exists – OK | Live in `i18n/translations.ts`, `TopBar.tsx`, `DocumentTemplates.tsx`, `ClinicalIntakeWizard.tsx` & `PlatformMultipliersHub.tsx` (Wave 1): 5-language support (`en`, `fr`, `es`, `pidgin`, `fulfulde`), patient `preferredLanguage` captured at registration, bilingual FR/EN official MINSANTE A4 documents & 34 notification templates, XAF (FCFA) currency formatting, and Cameroon regional/district/CNPS/SYSCOHADA rule packs. |
| 95 | ★ Observability, Backup & Disaster Recovery | Uptime monitoring and status page; automated daily backups; DR failover drills; SLA reporting | Exists – enhance | Live in `SystemRecoveryModule.tsx`, `SyncHealthMonitor.tsx` & `SaasProgressAuditor.tsx` (v3.0): Point-in-time database snapshots, SHA-256 integrity checksum verification, 1-click SQL/JSON backup export & restore, and edge reconstruction from cloud. **Gaps:** Automated scheduled backup cron policy, formal DR Failover Drill logger, and tenant SLA/uptime historical reporting. |

## Part 2 — Forms, documents & logs by department

Tick a form only when it exists in production and has been verified against this list; unticked forms are the build backlog. Departments run in the order a patient meets them, and the brackets show which module in Part 1 each department's forms belong to. New forms are always added as new versions or new items, never by replacing a live form.

### 2.1 Front office, registration & admissions (modules 1–4, 18)

**Registration**

- [x] New Patient Intake & Medical History Questionnaire
  - *Verified in `ClinicalIntakeWizard.tsx` (5-step walk-in intake capturing demographics, allergies, chronic conditions, vitals, pain score & initial complaint).*
- [ ] Demographic & Guarantor Sheet
  - *enhance: Patient demographics & emergency contact exist in `PatientDirectory.tsx` & `ClinicalIntakeWizard.tsx`; add dedicated Guarantor / Subscriber financial responsibility section.*
- [ ] ID / Biometric Capture Log
  - *enhance: Staff WebAuthn FIDO2 biometric log exists in `SystemAdminHub.tsx`; add patient ID scan & biometric capture log.*
- [x] ★ Patient ID Card & Wristband
  - *Verified in `PatientQRCodeModal.tsx` (printable Cameroon INS / QR Health Pass Card). enhance: add thermal inpatient wristband print mode.*
- [ ] ★ Queue Ticket / Appointment Slip
  - *enhance: Triage queue exists in `TriageStation.tsx` and encounter slip in `EncounterSlipModal.tsx`; add printable numbered Queue Token / Appointment Slip.*
- [ ] ★ Patient Information Update Request

**Admission & discharge**

- [x] ★ Admission Request & Bed Allocation Form
  - *Verified in `DocumentTemplates.tsx` (`admission_form` — Fiche d'Admission Hospitalière IPD) and interactive bed allocation in `InpatientWardManager.tsx`.*
- [ ] Patient Valuables, Clothing & Belongings Custody Receipt
- [ ] ★ Inter-Ward / Inter-Facility Transfer Form
  - *enhance: Inter-facility referral exists (`counter_referral`); add dedicated inpatient Inter-Ward / Inter-Facility Transfer Form.*
- [ ] ★ Discharge Clearance & Exit Pass (bill settled)
  - *enhance: Automated discharge-to-billing exists in `InpatientWardManager.tsx`; add printable Discharge Clearance & Security Exit Pass gated on zero invoice balance.*

### 2.2 Consents, directives & patient legal documents (module 4)

- [ ] General Consent to Treat
- [ ] Financial Responsibility Agreement
- [x] Informed Consent for Surgery / Invasive Procedure
  - *Verified in `DocumentTemplates.tsx` (`surgical_consent` — Formulaire de Consentement Éclairé Pré-Opératoire & Anesthésie).*
- [x] Informed Consent for Anaesthesia
  - *Verified in `DocumentTemplates.tsx` (`surgical_consent` combined surgical & anaesthesia consent). enhance: allow standalone anaesthesia consent option.*
- [ ] Informed Consent for Blood Transfusion
- [ ] Contrast Media Consent
- [ ] Consent for Telehealth / Virtual Consultation
- [ ] HIV Testing Consent
- [ ] Genetic Testing Consent
- [ ] Cosmetic Before/After Photo Consent
- [ ] Authorization for Release of Medical Information (ROI / HIPAA / GDPR / national law)
- [ ] Leaving Against Medical Advice (AMA) Waiver
- [ ] ★ Refusal of Treatment / Procedure Form
- [ ] Advance Directive & Living Will
- [ ] Do Not Resuscitate (DNR) Order
- [ ] Organ & Tissue Donation Consent
- [ ] ★ Consent for Use of Data in Research / Teaching
- [ ] ★ Consent Withdrawal Form
- [ ] ★ Minor / Guardian Proxy Consent
- [ ] ★ Clinical Photography Consent

### 2.3 Outpatient & primary care (modules 5–7)

**Charting**

- [x] General SOAP Note
  - *Verified in `DoctorConsultation.tsx`, `EncounterSlipModal.tsx` & `DocumentTemplates.tsx` (`consultation_form` — Fiche de Consultation Médicale Générale & Spécialisée).*
- [ ] Head-to-Toe Physical Examination (Review of Systems)
  - *enhance: Examination notes exist in `DoctorConsultation.tsx`; add structured system-by-system ROS & physical exam checklist.*
- [ ] Vital Signs & Anthropometric Growth Chart (WHO/CDC)
  - *enhance: Longitudinal vitals chart exists in `VitalsTrendChart.tsx`; add WHO/CDC Z-score & percentile growth curves (weight-for-age, height-for-age, MUAC).*
- [x] Problem List & Allergy Sheet
  - *Verified in `PatientOverview.tsx`, `PatientDirectory.tsx` & `PatientHistoryPdfModal.tsx` (chronic conditions & known allergies badges/lists).*
- [x] Follow-Up & Progress Note
  - *Verified in `FollowUpTracker.tsx` & `DoctorConsultation.tsx`.*
- [x] Chronic Disease Flow Sheets (Diabetes, Hypertension, Asthma, HIV/TB)
  - *Verified in `SpecializedClinics.tsx` (HIV/ART CNLS & TB DOTS PNLT longitudinal passports) and `VitalsTrendChart.tsx` (BP & Blood Glucose trends). enhance: add dedicated Asthma peak-flow sheet.*

**Referral**

- [x] Specialist Referral Letter / Consultation Note
  - *Verified in `DocumentTemplates.tsx` (`counter_referral` — Fiche de Référé & Contre-Référence Hospitalière).*
- [x] ★ Counter-Referral (Feedback) Form
  - *Verified in `DocumentTemplates.tsx` (`counter_referral`).*
- [ ] ★ Inter-Facility Referral with Transport Details
  - *enhance: Add ambulance/transport crew, en-route vitals & receiving clinician handover fields to the referral form.*

**Certificates & letters**

- [x] Medical Sick Leave / Excuse Certificate
  - *Verified in `DocumentTemplates.tsx` (`medical_certificate` with `temporary_leave` status and configurable sick leave days).*
- [x] Fitness-to-Work / School / Travel Clearance Certificate
  - *Verified in `DocumentTemplates.tsx` (`medical_certificate` — Certificat Médical d'Aptitude Physique MINSANTE Form #CM-701).*
- [ ] Medical Visa / Treatment Abroad Recommendation Letter
- [ ] ★ Medical Report for Insurance / Employer
- [ ] ★ Disability Assessment Certificate

### 2.4 Emergency department & ambulance (modules 20, 67)

- [x] Triage Acuity Assessment Form
  - *Verified in `TriageStation.tsx` & `ClinicalIntakeWizard.tsx` (MEWS/ETAT algorithmic acuity scoring & vitals record).*
- [ ] Trauma & Resuscitation Flow Sheet
- [x] ★ Sepsis Screening Tool
  - *Verified in `offlineSqlEngine.ts` (`evaluateCdsAlerts`), `TriageStation.tsx` & `ClinicalIntakeWizard.tsx` (automated SIRS/qSOFA sepsis screening & alert).*
- [ ] ★ Code Blue / CPR Record
  - *enhance: Real-time Code Blue broadcast & response checklist exist in `EmergencyBroadcastBanner.tsx` & `TriggerEmergencyModal.tsx`; add timestamped CPR cycle, rhythm & epinephrine/shock log.*
- [ ] ★ Rapid Response Team Call Record
  - *enhance: Emergency broadcast log exists; add dedicated RRT clinical trigger & outcome form.*
- [ ] Restraint & Seclusion Monitoring Log
- [ ] Elopement / Missing Patient Risk Assessment & Incident Report
- [ ] Ambulance Pre-Hospital Care Report (ePCR)
- [ ] Mass Casualty Incident (MCI) Triage Tag
- [ ] ★ Ambulance Handover Form

### 2.5 Inpatient wards & nursing (modules 18–19)

**Nursing care**

- [x] Inpatient Admission Assessment
  - *Verified in `InpatientWardManager.tsx` & `DocumentTemplates.tsx` (`admission_form`).*
- [ ] Nursing Care Plan
- [ ] SBAR Shift Handover Sheet
- [ ] Fluid Intake & Output (I&O) Chart
- [ ] ★ Early Warning Score (NEWS2) Chart
  - *enhance: MEWS/ETAT is live in `TriageStation.tsx`; add longitudinal inpatient NEWS2 bedside chart in `InpatientWardManager.tsx`.*
- [ ] ★ Blood Glucose & Insulin Chart
- [ ] ★ IV Infusion & Cannula (VIP) Chart
- [ ] ★ Patient Education Record
- [ ] Discharge Planning Checklist
- [x] Inpatient Discharge Summary
  - *Verified in `InpatientWardManager.tsx` & `DocumentTemplates.tsx` (`discharge_summary` — Compte Rendu d'Hospitalisation & Billet de Sortie).*

**Risk & safety**

- [ ] Braden Scale (Pressure Ulcer Risk)
- [ ] Morse Fall Risk Assessment
- [ ] Glasgow Coma Scale & Neurological Observation Chart
- [ ] Pain Assessment Scales (Numeric, Wong-Baker FACES, FLACC)
  - *enhance: 1–10 numeric pain scale exists in `ClinicalIntakeWizard.tsx`; add Wong-Baker FACES & paediatric FLACC scales.*
- [ ] ★ VTE Risk Assessment (Caprini / Padua)
- [ ] ★ Pressure Injury & Wound Assessment

**Medication**

- [x] Medication Administration Record (MAR)
  - *Verified in `DocumentTemplates.tsx` (`treatment_sheet` — Feuille de Surveillance Clinique & Administration Thérapeutique) and nursing rounds in `InpatientWardManager.tsx`. enhance: add interactive hourly barcode eMAR grid.*
- [ ] Controlled Substance Shift Count Log
- [ ] ★ High-Alert Medicine Double-Check Record
- [ ] Blood Transfusion Monitoring Form

### 2.6 ★ Critical care — ICU, HDU & NICU (modules 21, 24)

- [ ] ★ 24-Hour ICU Flow Sheet
- [ ] ★ SOFA / APACHE II Score Sheet
- [ ] ★ Sedation & Delirium (RASS / CAM-ICU) Chart
- [ ] Mechanical Ventilator Settings & Weaning Flow Sheet
- [ ] Arterial Blood Gas (ABG) Log
- [ ] ★ Central Line & Arterial Line Record
- [ ] Tele-ICU Remote Monitoring & Escalation Log
- [ ] ★ ICU Admission / Discharge Criteria Checklist
- [ ] ★ NICU Flow Sheet
- [ ] ★ Phototherapy & Bilirubin Chart
- [ ] ★ Kangaroo Mother Care Log
- [ ] ★ Neonatal Feeding Chart

### 2.7 Operating theatre & anaesthesia (module 22)

- [ ] Pre-Operative Anaesthesia Evaluation & Airway Assessment
- [ ] ★ Pre-Op Nursing Checklist
- [ ] ★ Surgical Site Marking Record
- [ ] WHO Surgical Safety Checklist (Sign-In, Time-Out, Sign-Out)
- [ ] ★ Intra-Operative Anaesthesia Chart
- [ ] Intra-Operative Nursing & Sponge/Instrument Count Sheet
- [ ] Operative / Surgical Procedure Report
- [ ] ★ Implant & Prosthesis Log
- [ ] PACU Aldrete Recovery Score Sheet
- [ ] ★ Day-Surgery Discharge Criteria & Instructions

### 2.8 Maternity, obstetrics & gynaecology (module 23)

- [x] Antenatal Care (ANC) Card
  - *Verified in `SpecializedClinics.tsx` (ANC/CPN cohort & printable Maternal Health Passport) and `DocumentTemplates.tsx` (`anc_followup_detailed` — Fiche de Suivi de Consultation Prénatale CPN Recentrée).*
- [ ] ★ Birth Preparedness Plan
- [ ] Partograph
- [ ] Labour & Delivery Record
- [ ] ★ Caesarean Section Checklist
- [ ] ★ Postnatal Care Record (mother)
- [ ] ★ PMTCT Mother–Infant Pair Register
- [ ] Family Planning / Contraceptive Counselling & Procedure Log (IUD / Implant)
- [ ] ★ Cervical Cancer Screening (VIA / Pap) Form
- [ ] ★ Maternal Death Notification Form

### 2.9 Paediatrics & neonatology (module 24)

- [ ] Newborn Assessment (APGAR Score)
- [x] ↺ Birth Notification Form
  - *Verified in `DocumentTemplates.tsx` (`birth_notification` — Déclaration Officielle de Naissance / Avis Civil MINSANTE).*
- [ ] ↺ Live Birth Certificate
  - *enhance: `birth_notification` exists; add distinct civil-registry Live Birth Certificate template.*
- [ ] ★ Newborn Discharge Exam
- [x] Newborn & Paediatric Immunisation Record / Schedule
  - *Verified in `DocumentTemplates.tsx` (`immunization_record` — Carnet de Vaccination PEV & Suivi Nutritionnel MINSANTE EPI).*
- [ ] WHO / CDC Growth Curves
- [ ] ★ Developmental Milestones Checklist
- [ ] ★ IMCI Sick Child Form
- [ ] ★ Perinatal Death Notification Form

### 2.10 Fertility, IVF & reproductive health (module 36)

- [ ] Ovarian Stimulation & Follicle Tracking Sheet
- [ ] Semen Analysis Report
- [ ] Embryo Grading, Fertilisation & Transfer Record
- [ ] Cryopreservation Storage Consent
- [ ] ★ Gamete / Embryo Disposal Consent

### 2.11 Laboratory medicine (module 12)

- [x] Laboratory Requisition Form
  - *Verified in `LabManagementDashboard.tsx` & `DocumentTemplates.tsx` (`lab_referral` — Bulletin d'Examen Biologique & Référence Laboratoire).*
- [x] Specimen Barcode & Rejection Log
  - *Verified in `LabManagementDashboard.tsx` (accession barcode collection, specimen status tracking including `'rejected'`).*
- [x] Verified Lab Result Report
  - *Verified in `LabManagementDashboard.tsx` (printable official lab result modal) & `DocumentTemplates.tsx` (`lab_results_report` — Bulletin Officiel de Validation des Résultats Biologiques).*
- [ ] Critical Value Notification Log
  - *enhance: Critical result flags (`flag: 'critical'`) exist in `LabManagementDashboard.tsx`; add formal timestamped clinician read-back notification log.*
- [ ] ★ Internal QC (Levey-Jennings) Chart
- [ ] ★ External Quality Assessment Record
- [ ] ★ Reagent Lot & Stock Log
- [ ] ★ Analyser Maintenance Log
- [x] ★ Sample Referral Form to Reference Lab
  - *Verified in `DocumentTemplates.tsx` (`lab_referral` targeting reference labs such as Centre Pasteur / Hôpital Laquintinie).*
- [ ] Chain-of-Custody Toxicology Specimen Form

### 2.12 Anatomic pathology (module 13)

- [ ] Histopathology / Cytology Biopsy Requisition
- [ ] Microscopic Pathology Report
- [ ] ★ Grossing Worksheet
- [ ] ★ Block & Slide Archive Log
- [ ] ★ Frozen Section Report

### 2.13 Blood bank & transfusion (module 17)

- [ ] Blood Donor Health History & Screening Questionnaire
- [ ] ★ Donor Deferral Notice
- [ ] Blood Group & Cross-Match Compatibility Slip
- [ ] Blood Component Cold-Chain Issue Voucher
- [ ] Transfusion Reaction Investigation Form
- [ ] ★ Blood Unit Discard Log

### 2.14 Radiology, nuclear medicine & radiation oncology (modules 14, 28)

- [x] Imaging Requisition Form
  - *Verified in `LabManagementDashboard.tsx` (Radiology study order modal) & `LabImagingWorkflow.tsx`.*
- [ ] Contrast Media Allergy Screening
- [ ] ★ MRI Safety Screening Questionnaire
- [ ] Pregnancy Screening Waiver
- [x] Structured Radiologist Report
  - *Verified in `LabManagementDashboard.tsx` & `DocumentTemplates.tsx` (`radiology_report` — Compte Rendu d'Imagerie Médicale & Radiodiagnostic).*
- [ ] ★ Critical Imaging Finding Notification
- [ ] Radiation Badge (Dosimeter) Staff Exposure Log
- [ ] Radioisotope Handling & Decay Log
- [ ] Radiation Therapy Dosimetry Plan
- [ ] ★ Radiotherapy Daily Treatment Record

### 2.15 Pharmacy & therapeutics (modules 9, 11, 16)

- [x] Electronic Prescription (eRx)
  - *Verified in `DoctorConsultation.tsx`, `EncounterSlipModal.tsx`, `PharmacyLabelModal.tsx` & `DocumentTemplates.tsx` (`prescription_official` — Ordonnance Médicale Officielle MINSANTE).*
- [ ] Controlled Substance Prescription
- [ ] Medication Reconciliation Form
- [ ] Adverse Drug Reaction (ADR) Report (internal)
- [ ] ★ ADR Notification to National Pharmacovigilance Authority
- [ ] ★ Pharmacist Intervention Log
- [ ] ★ Compounding / TPN Preparation Record
- [ ] Narcotics & Controlled Substances Register
- [ ] ★ Narcotics Destruction Witness Form
- [ ] P&T Formulary Addition Request
- [ ] Expired / Damaged Drug Disposal Certificate
- [ ] ★ Product Recall & Quarantine Record

### 2.16 Cardiology & pulmonology (modules 15, 30)

- [ ] ECG / Holter Monitor Interpretation Form
- [ ] Echocardiogram & Stress Test Report
- [ ] Spirometry (PFT) Report
- [ ] ★ Anticoagulation (INR) Monitoring Chart
- [ ] ★ Cardiac Rehabilitation Session Log
- [ ] ★ Cardiac Catheterisation Report

### 2.17 Gastroenterology & endoscopy (module 15)

- [ ] Endoscopy / Colonoscopy Procedure & Sedation Record
- [ ] Bowel Preparation Instructions & Consent
- [ ] Liver Biopsy & Paracentesis Procedure Note
- [ ] ★ Endoscope Reprocessing Log

### 2.18 Nephrology, urology, dialysis & transplant (modules 29, 38)

- [ ] Haemodialysis & Peritoneal Dialysis Session Flow Sheet
- [ ] Vascular Access Log
- [ ] ★ Dialysis Water Quality Log
- [ ] Uroflowmetry & Post-Void Residual Log
- [ ] Urinary Catheter (CAUTI) Bundle Checklist
- [ ] Kidney Transplant Donor/Recipient Compatibility Checklist
- [ ] ★ Post-Transplant Follow-Up Sheet

### 2.19 Oncology & chemotherapy (module 28)

- [ ] TNM Cancer Staging Form
- [ ] Tumour Board Case Summary
- [ ] BSA Chemotherapy Dosing & Administration Protocol
- [ ] ★ Chemotherapy Toxicity Grading (CTCAE) Sheet
- [ ] Chemotherapy Spill Cleanup Checklist

### 2.20 Neurology, sleep medicine & genetics (module 31)

- [ ] EEG Interpretation Report
- [ ] EMG / Nerve Conduction Report
- [ ] Polysomnography (Sleep Study) Scoring & CPAP Titration Report
- [ ] Epworth Sleepiness Scale
- [ ] Insomnia Severity Index
- [ ] ★ NIH Stroke Scale (NIHSS)
- [ ] ★ Seizure Chart
- [ ] Multi-Generation Family Pedigree Chart
- [ ] Genetic Counselling & Whole-Genome Sequencing Consent

### 2.21 Behavioural health & psychiatry (module 32)

- [ ] Psychiatric Intake Evaluation
- [ ] Standardised Rating Scales (PHQ-9, GAD-7, MMSE)
- [ ] Suicide Risk Assessment
- [ ] Group Therapy Attendance Note
- [ ] Segregated Psychotherapy Note
- [ ] ★ Involuntary Admission / Detention Form
- [ ] ★ Mental State Examination
- [ ] ★ Safety Plan

### 2.22 Dental & oral health (module 25)

- [ ] 2D / 3D Dental Odontogram
- [ ] Periodontal Chart
- [ ] Endodontic Treatment Form
- [ ] Dental Lab Crown / Prosthetic Work Order
- [ ] ★ Orthodontic Treatment Plan

### 2.23 Eye care & ENT (modules 26–27)

- [ ] Visual Acuity & Refraction Exam Form
- [ ] Intraocular Pressure (IOP) Log
- [ ] Slit-Lamp Exam Sheet
- [ ] Eyeglass / Contact Lens Prescription
- [ ] ★ Cataract Surgery Biometry Sheet
- [ ] Pure-Tone Audiogram & Tympanometry Chart
- [ ] Nasal Endoscopy & Laryngoscopy Exam Form
- [ ] ★ Hearing Aid Fitting Record

### 2.24 Dermatology, plastic surgery, burns & wound care (module 35)

- [ ] Body Map Lesion & Mole Diagram
- [ ] Burn Surface Area (Rule of Nines / Lund-Browder) Chart
- [ ] Wound Care Dressing Chart
- [ ] Hyperbaric Oxygen Therapy (HBOT) Dive & Pressure Log

### 2.25 Rehabilitation, physiotherapy, prosthetics & nutrition (modules 33–34)

- [ ] Range-of-Motion (ROM) & Muscle Strength Chart
- [ ] ★ Functional Independence Measure (FIM)
- [ ] Rehabilitation Progress Form
- [ ] Biomechanical Limb Measurement & Casting Form
- [ ] Prosthetic Fitting & Delivery Sign-Off
- [ ] Malnutrition Screening Tool (MUST) & Nutritional Assessment
- [ ] Enteral (Tube Feeding) & Parenteral (TPN) Order Sheet
- [ ] ★ Diet Order to Kitchen
- [ ] Swallowing / Dysphagia Bedside Evaluation
- [ ] ★ Speech & Language Assessment
- [ ] ★ Occupational Therapy Assessment

### 2.26 Sports medicine, pain & integrative care (module 37)

- [ ] Concussion Baseline & Return-to-Play Assessment (SCAT5)
- [ ] Diabetic Foot, Neuropathy & Vascular Screening Sheet
- [ ] Spinal Alignment & Musculoskeletal Manipulation Record
- [ ] Chronic Pain Body Diagram
- [ ] Opioid Risk Tool (ORT) Agreement
- [ ] Acupuncture Meridian & Needle Count Chart
- [ ] Herbal / Naturopathic Formulation Sheet

### 2.27 Home care, palliative, occupational health & telehealth (modules 39–40, 47)

- [ ] Home Health Caregiver Visit & GPS Check-In Log
- [ ] Caregiver Task Checklist & Family Sign-Off
- [ ] Hospice Palliative Care Plan
- [ ] ★ Bereavement Follow-Up Record
- [x] Pre-Employment Fitness Exam
  - *Verified in `DocumentTemplates.tsx` (`medical_certificate` — Certificat Médical d'Aptitude Physique pour recrutement).*
- [ ] Workers' Compensation Injury Claim
- [ ] ★ Periodic Workplace Health Screening
- [x] ★ Telehealth Visit Note
  - *Verified in `RemoteConsult.tsx`, `TelehealthHistory.tsx` & `ClinicianCommunication.tsx` (specialist tele-consultation note with 1-click SOAP commit).*
- [ ] ★ RPM Alert & Response Log

### 2.28 Public health, vertical programmes & community (modules 42–45)

**Surveillance**

- [x] Notifiable Infectious Disease Report
  - *Verified in `DocumentTemplates.tsx` (`epidemic_notification` — Fiche de Notification Immédiate de Maladie à Potentiel Épidémique SIMR) & `PublicHealthAlerts.tsx`.*
- [ ] ★ Case Investigation Form
- [ ] ★ Outbreak Line List
- [ ] ★ Contact Tracing Form (general outbreaks)

**Vertical programmes**

- [x] Antiretroviral Therapy (ART) Cohort & Viral Load Tracking Register
  - *Verified in `SpecializedClinics.tsx` (CNLS HIV/ART registry & printable Longitudinal Health Passport).*
- [ ] ★ HIV Testing Services (HTS) Register
- [x] Tuberculosis (TB) DOTS Treatment Card
  - *Verified in `SpecializedClinics.tsx` (PNLT TB DOTS registry & printable Treatment Dossier).*
- [ ] ↺ TB Contact Tracing Form
- [x] Malaria RDT & Microscopy Case Register
  - *Verified in `LabManagementDashboard.tsx` (GE / TDR Palu parasitology test orders & results) and `MinistryExportHub.tsx`.*
- [ ] Acute Malnutrition (SAM / MAM) Therapeutic Feeding Chart
- [ ] Neglected Tropical Diseases (NTD) Form

**Immunisation**

- [x] ★ Child & Adult Vaccination Register
  - *Verified in `DocumentTemplates.tsx` (`immunization_record` — Carnet de Vaccination PEV).*
- [ ] ★ Vaccine Stock & Wastage Ledger
  - *enhance: Cold-chain status & vaccine stockout flags exist in `MinistryExportHub.tsx` & `PharmacyInventory.tsx`; add dedicated vial wastage & dose ledger.*
- [ ] Yellow Fever / International Vaccination Certificate

**Community**

- [ ] Community Health Worker (CHW) Field Form
  - *enhance: Field triage & mobile outreach capture exist in `MobileAppSimulator.tsx` & `FollowUpTracker.tsx`; add dedicated CHW iCCM field form.*
- [ ] ★ Household Registration Form
- [ ] ★ Verbal Autopsy Form

### 2.29 Forensic medicine & mortuary (modules 41, 65)

- [ ] Police / Medico-Legal Injury Report (Assault, Road Traffic, Workplace)
- [ ] Sexual Assault Forensic Exam (SAFE) Kit Form
- [ ] Chain-of-Custody Specimen Form
- [x] Medical Certificate of Cause of Death (MCCD)
  - *Verified in `DocumentTemplates.tsx` (`death_certificate` — Certificat Médical de Constat de Décès MINSANTE Form #CM-904).*
- [ ] Autopsy / Post-Mortem Consent & Findings Report
- [ ] Body Tagging, Valuables Inventory & Next-of-Kin Release Form
- [ ] Mortuary Cold-Storage & Body Release Pass

### 2.30 Infection control, CSSD, environment & facility (modules 60–64, 69, 75)

**Infection prevention**

- [ ] Hospital-Acquired Infection (HAI) Log
- [ ] Central Line (CLABSI) Insertion & Maintenance Bundle Checklist
- [ ] ★ Surgical Site Infection Surveillance Form
- [ ] Hand Hygiene & PPE Compliance Audit
- [ ] Needle-Stick & Sharps Injury Exposure Report
- [ ] Isolation Room Precaution Signage & Entry Log

**Sterilisation & cleaning**

- [ ] Autoclave Sterilisation Cycle & Biological Spore Test Log
- [ ] Surgical Instrument Tray Count & Defect Tag
- [ ] Operating Theatre & Isolation Ward Terminal Cleaning Sign-Off
- [ ] Linen Soiled / Clean Count Sheet

**Waste, hazards & equipment safety**

- [ ] Regulated Medical Waste Manifest & Disposal Log
- [ ] Hazardous Chemical Spill Incident & Cleanup Checklist
- [x] Fridge / Freezer Temperature Monitoring Log (vaccines, blood, pharmacy)
  - *Verified in `PharmacyInventory.tsx` (CENAME Lot Quality & Cold-Chain Storage `2°C–8°C` / `15°C–25°C` verification log).*
- [ ] ★ Medical Device Incident Report

**Facility & emergency preparedness**

- [ ] Water Quality / Legionella Testing Log
- [ ] Medical Gas Manifold Pressure Log
- [ ] ★ Generator & Power Log
- [ ] Fire Drill & Evacuation Record

### 2.31 Patient relations, social work & chaplaincy (module 80)

- [ ] Patient Grievance, Complaint & Feedback Form
- [ ] Interpreter / Language Assistance Request & Refusal Form
- [ ] Indigent / Charity Care Financial Assistance Application
- [ ] Safeguarding Report (domestic violence, child abuse, vulnerable adult)
- [ ] Social Work Discharge & Home Care Placement Assessment
- [ ] ★ Chaplaincy / Pastoral Visit Request

### 2.32 ★ Medical records & release of information (modules 78–79)

- [ ] ★ Medical Record Request & Chart Tracer Card
- [ ] ★ Record Correction / Amendment Request
- [ ] Release of Information Request & Fee Invoice
- [ ] Subpoena / Court Order Log
- [ ] ↺ Police Case Documentation Record
- [ ] Medical Record Completeness & Delinquency Audit Checklist
- [ ] ★ Record Retention & Destruction Certificate

### 2.33 Billing, insurance & finance (modules 50–57)

**Patient billing**

- [x] Itemized Patient Invoice
  - *Verified in `HospitalRevenueHub.tsx` & `PatientPortal.tsx` (multi-line MINSANTE tariff invoice with insurance co-pay deduction).*
- [x] Official Payment Receipt
  - *Verified in `HospitalRevenueHub.tsx` & `PatientPortal.tsx` (printable Official Hospital & Mobile Money Receipt).*
- [ ] Deposit Receipt
- [ ] Good Faith Estimate / Proforma Treatment Quote
- [x] Superbill / Encounter Charge Slip
  - *Verified in `EncounterSlipModal.tsx` & automated consultation-to-billing pipeline in `DoctorConsultation.tsx`.*
- [ ] Credit Note & Refund Voucher
- [ ] Patient Payment Plan Agreement
- [ ] Delinquent Account Notice

**Payers**

- [x] Insurance Pre-Authorisation / Prior Approval Request
  - *Built & verified in `PlatformMultipliersHub.tsx` (`FORM-233-PREAUTH` — Versioned Insurance Pre-Authorisation Request).*
- [ ] Standard Insurance Claim Form (CMS-1500 / UB-04 or national equivalent)
- [x] ★ Letter of Guarantee / Prise en Charge
  - *Built & verified in `InsuranceVerifier.tsx` (`LetterOfGuarantee` ceiling/expiry tracker & issue modal).*
- [x] ★ Payer Convention (Agreement) Template
  - *Built & verified in `InsuranceVerifier.tsx` (`PayerConvention` negotiated convention registry for insurers, mutuelles, employers & CSU).*
- [ ] ★ Claim Denial Appeal Letter

**Finance**

- [x] ★ Price List / Tariff Sheet
  - *Verified in `FacilityManagementHub.tsx` (Tariffs & Accounting tab — MINSANTE Tariff Code & CNPS Co-Pay schedule).*
- [ ] ★ Discount & Waiver Approval Form
- [x] ★ Cashier Shift Opening & Closing Sheet
  - *Built & verified in `HospitalRevenueHub.tsx` (`CashierShiftRecord` opening float, cash/MoMo reconciliation, physical cash count, variance & supervisor sign-off).*
- [ ] ★ Petty Cash Voucher
- [ ] Doctor Commission & Revenue-Share Statement

### 2.34 Supply chain & assets (modules 58–59)

- [x] Purchase Requisition
  - *Verified in `DocumentTemplates.tsx` (`inventory_requisition` — Bon de Commande & Réquisition CENAME) and `RestockManifestModal.tsx`.*
- [ ] Request for Quotation (RFQ)
- [x] Purchase Order (PO)
  - *Verified in `RestockManifestModal.tsx` (automated CENAME restock PO manifest generator).*
- [ ] Goods Received Note (GRN)
  - *enhance: Lot quality & cold-chain inspection modal exists in `PharmacyInventory.tsx`; add formal printable Goods Received Note (GRN).*
- [ ] Stock Transfer Voucher
- [x] ★ Stock Count / Inventory Sheet
  - *Verified in `PharmacyInventory.tsx` & `SmartInventoryDashboard.tsx`.*
- [ ] Biomedical Equipment Calibration & Preventive Maintenance Checklist
- [ ] ★ Equipment Breakdown Ticket
- [ ] Donor Equipment Valuation Receipt

### 2.35 Human resources & education (modules 70–73)

- [x] Clinician Credentialing & Privileging Application
  - *Verified in `FacilityManagementHub.tsx` (HR & Staff modal capturing ONMC/ONNO/ONPC council license numbers, expiry dates, contract types & department assignment).*
- [ ] Clinical Privileges Delineation & Proctoring Assessment
- [ ] Staff Immunisation & Occupational Health Clearance
- [ ] ★ Leave Request
  - *enhance: Annual leave balance tracking exists in `FacilityManagementHub.tsx`; add staff Leave Request & approval form.*
- [ ] ★ Staff Performance Appraisal
  - *enhance: Appraisal score (`lastAppraisalScore`) is tracked in `FacilityManagementHub.tsx`; add structured performance appraisal evaluation form.*
- [x] ★ Payslip
  - *Built & verified in `FacilityManagementHub.tsx` (CNPS Payroll & DIPE tab — printable bilingual Official Cameroon Payslip / Bulletin de Paie with CNPS 4.2%/12.95% & IRPP/CAC/CFC/RAV/TDL breakdown).*
- [ ] Student / Resident Clinical Rotation Evaluation
- [ ] Procedure Logbook
- [ ] Continuing Medical Education (CME) Credit Record

### 2.36 Quality, governance & research (modules 76–77, 81)

- [ ] Adverse Event / Incident Report
- [ ] Medication Error Report
- [ ] Root Cause Analysis (RCA) & CAPA Form
- [ ] Physician Peer Review & Case Audit Evaluation
- [ ] Mortality & Morbidity Review Form
- [ ] Blood Utilisation & Transfusion Committee Review Sheet
- [ ] Accreditation Compliance Checklist (JCI, ISO, national)
  - *enhance: MINSANTE / ISO certification readiness checklist exists in `SaasProgressAuditor.tsx`; add clinical facility JCI/ISO/MINSANTE inspection checklist.*
- [ ] ★ Committee Minutes Template
- [ ] ★ Policy / SOP Approval Form
- [ ] IRB / Ethics Committee Study Protocol Submission
- [ ] Serious Adverse Event (SAE) Expedited Report
- [ ] Clinical Trial Investigational Drug Accountability Log
- [ ] Clinical Literature Search Request

### 2.37 SaaS onboarding & technical operations (modules 85–95)

- [x] Clinic / Hospital Onboarding & Data Migration Mapping Sheet
  - *Verified in `FacilityManagementHub.tsx` (5-step Facility Onboarding Wizard).*
- [ ] Legacy EMR Data Migration Validation & Reconciliation Checklist
- [ ] Data Processing Agreement (DPA) / Business Associate Agreement (BAA)
- [x] Custom Role & Permission Matrix Request
  - *Verified in `FacilityManagementHub.tsx` (interactive RBAC Role & Permission Matrix).*
- [x] HL7 / FHIR Interface Mapping & Integration Test Sign-Off
  - *Verified in `IntegrationGateway.tsx` (live HL7 FHIR R4, DHIS2 REST & MINSANTE MPI integration test runner with HTTP status & payload inspection).*
- [x] System Change Request
  - *Built & verified in `PlatformMultipliersHub.tsx` (`ChangeRequestRecord` governance ledger logging `CR-2026-WAVE-001` with backup snapshot, feature flag & rollback plan).*
- [x] User Acceptance Testing (UAT) Sign-Off
  - *Verified in `SaasProgressAuditor.tsx` (12-Phase SaaS EMR Master Certification Console & printable Certificate).*
- [ ] Release Note Template
- [x] ★ Feature Flag & Tenant Enablement Record
  - *Verified in `SystemAdminHub.tsx` (SaaS Multi-Tenant Partitioning tab with per-tenant module toggles) & `PlatformMultipliersHub.tsx`.*
- [x] ★ Database Migration & Rollback Plan
  - *Verified in `SystemRecoveryModule.tsx` & `SyncQueueDashboard.tsx` (point-in-time snapshots, SHA-256 checksum verifier & cryptographic transaction rollback).*
- [ ] Disaster Recovery & Business Continuity Failover Drill Log
- [ ] Downtime Manual Backup Charting Packet
- [ ] ★ User Access Request / Revocation Form
- [ ] ★ Data Breach Notification Form
- [ ] ★ Data Subject Request (access, correction, erasure)

### 2.38 ★ Long-term care & nursing homes (module 96)

- [ ] ★ Resident Admission Assessment
- [ ] ★ Resident Care Plan & Periodic Review
- [ ] ★ Activities of Daily Living (ADL) Chart
- [ ] ★ Family Visit & Communication Log

### 2.39 ★ School health (module 97)

- [ ] ★ Student Health Screening Form
- [ ] ★ School Clinic Visit Log
- [ ] ★ Student Immunisation Record
- [ ] ★ Parent Notification & Referral Letter

### 2.40 ★ Correctional (prison) health (module 98)

- [ ] ★ Inmate Intake Health Screening
- [ ] ★ Sick-Call Request Form
- [ ] ★ Supervised Medication Log
- [ ] ★ Medical Clearance for Transfer / Court Appearance

### 2.41 ★ Clinical photography & media (module 100)

- [ ] ★ Clinical Photo / Video Capture Log
- [ ] ★ Media Access & Disclosure Log

## Part 3 — Reports

Tick a report when it runs in production with verified figures. Reports are grouped by who reads them: clinicians and quality teams, public health authorities, finance, operations, and platform owners.

### 3.1 Clinical & quality

- [x] Daily Outpatient Attendance & Diagnosis Morbidity Report (ICD-10 breakdown)
  - *Verified in `OutreachReports.tsx` (daily encounters, diagnosis frequency breakdown, CSV/JSON/Print export) & `FacilityOverview.tsx`.*
- [x] Inpatient Census, Bed Occupancy Rate & Average Length of Stay (ALOS)
  - *Verified in `InpatientWardManager.tsx` & `FacilityOverview.tsx` (live ward occupancy bars, active inpatients, bed status counts). enhance: add calculated ALOS metric card.*
- [ ] Surgical Theatre Utilisation, Cancellation & Complication Rate
- [ ] HAI & Antibiotic Resistance Antibiogram Report
- [ ] ★ Antimicrobial Consumption Report
- [ ] Medication Error, Adverse Drug Event & Incident Log Report
- [ ] Mortality & Morbidity (M&M) Review Report
- [ ] 30-Day Readmission Rate & Clinical Quality Measure (CQM) Scorecard
- [ ] ★ ICU Outcomes (mortality, ventilator days, SOFA trends)
- [ ] ★ ED Performance (door-to-doctor time, left without being seen)
- [ ] ★ Lab & Radiology Turnaround Time Report
  - *enhance: Lab order timestamps (`requestedAt`, `collectedAt`, `completedAt`) exist in `LabManagementDashboard.tsx`; add aggregated TAT analytics report.*
- [ ] ★ Critical Result Notification Compliance
- [ ] ★ Patient Satisfaction & NPS Report
- [ ] ★ Complaints Trend Report
- [ ] ★ Long-Term Care Resident Census & Care Review Report

### 3.2 Public health & statutory

- [x] Notifiable Infectious Disease Surveillance Report (malaria, cholera, measles, TB, HIV, COVID-19)
  - *Verified in `PublicHealthAlerts.tsx` (COUSP IDSR/SIMR surveillance hub) & `MinistryExportHub.tsx`.*
- [x] ★ Weekly IDSR (SIMR) Report
  - *Verified in `PublicHealthAlerts.tsx` & `DocumentTemplates.tsx` (`epidemic_notification`).*
- [x] ★ Monthly HMIS / DHIS2 Facility Report
  - *Verified in `MinistryExportHub.tsx` (DHIS2 v2.38 SNIS Monthly DataValueSet JSON/XML payload generator & indicator inspector).*
- [x] ↺ Immunisation Registry & Syndromic Surveillance Submissions
  - *Verified in `MinistryExportHub.tsx` & `IntegrationGateway.tsx`.*
- [ ] Maternal & Perinatal Mortality Audit Report
- [x] Expanded Programme on Immunisation (EPI) Monthly Consumption & Coverage Report
  - *Verified in `MinistryExportHub.tsx` (BCG, Pentavalent, Measles-Rubella, Yellow Fever coverage & cold-chain report).*
- [x] ★ HIV, TB & Malaria Programme Indicator Reports
  - *Verified in `SpecializedClinics.tsx` & `MinistryExportHub.tsx` (CNLS HIV/ART, PNLT TB DOTS & PNLP Malaria aggregates).*
- [x] ★ Family Planning & ANC Coverage Report
  - *Verified in `SpecializedClinics.tsx` & `MinistryExportHub.tsx` (ANC/CPN cohort & IPTp-SP indicators). enhance: add contraceptive method mix breakdown.*
- [ ] ★ Pharmacovigilance & Device Incident Submissions Report
- [ ] ★ School Health Screening Summary
- [ ] ★ Correctional Health Summary (TB/HIV screening, sick calls)
- [ ] Narcotics & Controlled Substances Dispensing Register
- [ ] Birth & Death Registry Summary
  - *enhance: Birth (`birth_notification`) and Death (`death_certificate`) records are archived in `DocumentTemplates.tsx`; add aggregated civil registry summary report.*

### 3.3 Financial & revenue cycle

- [x] Daily Cash Collection & Cashier Shift Reconciliation
  - *Verified in `HospitalRevenueHub.tsx` (daily volume & payment channel distribution charts + Wave 1 Cashier Shift Opening/Closing Float & Physical Cash Reconciliation tab).*
- [x] Revenue by Department, Service Category & Rendering Provider
  - *Verified in `HospitalRevenueHub.tsx` & `FacilityManagementHub.tsx` (SYSCOHADA revenue journal by consultation, lab, pharmacy, inpatient bed & procedure).*
- [ ] Accounts Receivable Aging Report (30/60/90/120+ days)
- [ ] ★ A/R by Payer (insurer, mutuelle, employer)
- [ ] Insurance Claim Submission, Approval & Denial Analysis
- [ ] Doctor Commission & Revenue-Share Payout Statement
- [ ] Profit & Loss by Cost Center
- [ ] Tax / VAT Summary Report
- [ ] ★ Discounts, Waivers & Write-Offs Report
- [ ] ★ Charity Care & Grant Utilisation Report
- [ ] ★ Budget vs Actual by Department

### 3.4 Operational, supply & workforce

- [ ] Appointment No-Show, Cancellation & Average Wait-Time Report
- [ ] Pharmacy & Warehouse Stock Valuation
- [x] Fast / Slow-Moving Items & Expiry Alert Report
  - *Verified in `PharmacyInventory.tsx` & `SmartInventoryDashboard.tsx` (FEFO expiry alerts & low-stock threshold report).*
- [ ] ★ ABC / VEN Medicine Analysis
- [ ] Asset Maintenance, Calibration Due & Equipment Downtime Report
- [x] Staff Roster, Overtime & Clinician Productivity Report
  - *Verified in `ResourcePlanner.tsx` & `DocumentTemplates.tsx` (`staff_schedule_official` — Tableau Officiel de Garde & Permanence Médicale).*
- [ ] ★ Bed Turnaround & Housekeeping Response Report
- [ ] ★ Medical Waste Generation Report
- [ ] ★ Ambulance Response Time Report

### 3.5 SaaS platform & governance

- [x] System Security Audit Trail (logins, chart views, record exports, failed access)
  - *Verified in `AuditLogModule.tsx` (SHA-256 hash-chained forensic audit ledger with action filters & CSV/JSON export).*
- [x] SaaS Tenant Usage, Active Users, Storage & API Call Volume
  - *Verified in `SaasProgressAuditor.tsx`, `SystemAdminHub.tsx` & `PaymentGatewayManager.tsx`.*
- [ ] ★ Uptime, Incident & SLA Report
- [ ] ★ Data Quality Report (duplicates, incomplete records)
- [x] ★ Interface / Sync Error Report (offline sites, HL7/FHIR failures)
  - *Verified in `SyncQueueDashboard.tsx`, `SyncHealthMonitor.tsx` & `IntegrationGateway.tsx`.*
- [x] ★ Subscription Revenue & Churn by Tenant
  - *Verified in `HospitalRevenueHub.tsx` (Platform SaaS Subscriptions tab with MRR/ARR & tenant tier breakdown).*
- [x] ★ Feature Flag & Release Status by Tenant
  - *Verified in `SystemAdminHub.tsx` (per-tenant module enablement matrix) & `SaasProgressAuditor.tsx`.*

## Part 4 — Communication templates (SMS, WhatsApp, email, push)

Tick a template when it is live in both French and English. All templates run through the Notification Engine (module 92).

**Appointments**

- [x] Appointment Confirmation
  - *Built & verified in `PlatformMultipliersHub.tsx` & `wave1SeedData.ts` (`TPL-4.1-APPT-CONF` in FR/EN).*
- [x] Appointment Reminder (SMS, WhatsApp, email)
  - *Built & verified in `PlatformMultipliersHub.tsx`, `ClinicianCommunication.tsx` & `FollowUpTracker.tsx` (`TPL-4.1-APPT-REM` in FR/EN across SMS, WhatsApp & Email).*
- [x] ↺ Appointment Reminder (automated voice call)
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.1-APPT-VOICE` bilingual FR/EN IVR script).*
- [x] Reschedule Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.1-APPT-RESCHED` in FR/EN).*
- [x] Cancellation Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.1-APPT-CANCEL` in FR/EN).*
- [x] ★ Missed Appointment Follow-Up
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.1-APPT-MISSED` in FR/EN).*
- [x] ★ Queue Position / "You're Next" Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.1-QUEUE-NEXT` in FR/EN).*

**Before & after care**

- [x] Pre-Visit Preparation Instructions (fasting, lab/imaging prep)
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.2-PRE-VISIT` in FR/EN).*
- [x] ★ Post-Discharge Follow-Up Check
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.2-POST-DISCH` in FR/EN).*
- [x] ★ Post-Surgery Wound Care Reminder
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.2-WOUND-CARE` in FR/EN).*

**Results & medicines**

- [x] Lab / Imaging Result Ready
  - *Built & verified in `PlatformMultipliersHub.tsx` & `ClinicianCommunication.tsx` (`TPL-4.3-LAB-READY` in FR/EN).*
- [x] Prescription Ready for Pickup
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.3-RX-READY` in FR/EN).*
- [x] Refill Reminder
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.3-RX-REFILL` in FR/EN).*
- [x] ★ Medication Adherence Reminder (ART, TB, chronic disease)
  - *Built & verified in `PlatformMultipliersHub.tsx` & `ClinicianCommunication.tsx` (`TPL-4.3-MED-ADHERE` in FR/EN).*

**Prevention**

- [x] Preventive Care & Vaccination Recall
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.4-EPI-RECALL` in FR/EN).*
- [x] ★ ANC / Postnatal Visit Reminder
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.4-ANC-PNC` in FR/EN).*
- [x] ★ Outbreak / Health Advisory Broadcast
  - *Built & verified in `PlatformMultipliersHub.tsx` & `PublicHealthAlerts.tsx` (`TPL-4.4-OUTBREAK` in FR/EN).*
- [x] ★ School Health Parent Notification
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.4-SCHOOL-PAR` in FR/EN).*

**Billing**

- [x] Billing Statement Ready
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.5-BILL-READY` in FR/EN).*
- [x] Payment Receipt Notification
  - *Built & verified in `PlatformMultipliersHub.tsx`, `HospitalRevenueHub.tsx` & `PaymentGatewayManager.tsx` (`TPL-4.5-PAY-RECEIPT` in FR/EN).*
- [x] ★ Pre-Authorisation Approved / Declined
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.5-PREAUTH-STATUS` in FR/EN).*
- [x] ★ Payment Plan Instalment Due
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.5-INSTAL-DUE` in FR/EN).*

**Feedback**

- [x] Post-Visit Satisfaction & NPS Survey Link
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.6-NPS-SURVEY` in FR/EN).*

**Account & security**

- [x] ★ Account Activation
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.7-ACCT-ACT` in FR/EN).*
- [x] ★ One-Time Password
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.7-OTP-CODE` in FR/EN).*
- [x] ★ Password Reset
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.7-PWD-RESET` in FR/EN).*
- [x] ★ New Device Login Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.7-NEW-DEVICE` in FR/EN).*
- [x] ★ Record Access Notification
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.7-REC-ACCESS` in FR/EN).*

**Staff-facing**

- [x] ★ Critical Result Call-Back
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-CRIT-LAB` in FR/EN).*
- [x] ★ Shift Change / On-Call Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-SHIFT-ALERT` in FR/EN).*
- [x] ★ Licence Expiry Reminder
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-LIC-EXPIRY` in FR/EN).*
- [x] ★ Stock-Out & Expiry Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-STOCK-ALERT` in FR/EN).*
- [x] ★ Equipment Maintenance Due
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-EQUIP-MAINT` in FR/EN).*
- [x] ★ Product Recall / Field Safety Notice Alert
  - *Built & verified in `PlatformMultipliersHub.tsx` (`TPL-4.8-PROD-RECALL` in FR/EN).*

## Part 5 — ★ Cameroon & CEMAC localisation pack

None of the earlier lists covered local deployment, yet it decides adoption in Cameroonian hospitals. This pack is a configuration layer over modules 52, 53, 55, 71, 86 and 94, not separate software. Legal points should be confirmed with counsel before go-live.

| Area | What the platform must support | Status | Notes |
| --- | --- | --- | --- |
| Language | Full French/English UI, forms, certificates and SMS; patient chooses language at registration | Exists – OK | Built & verified in `i18n/translations.ts`, `TopBar.tsx`, `DocumentTemplates.tsx`, `ClinicalIntakeWizard.tsx` & `PlatformMultipliersHub.tsx` (Wave 1): 5 languages (`en`, `fr`, `es`, `pidgin`, `fulfulde`), patient `preferredLanguage` captured at registration and automatically respected by the Module 92 Notification Engine across all 34 bilingual FR/EN templates. |
| Currency & accounting | XAF (FCFA) by default; SYSCOHADA chart of accounts in the GL bridge | Exists – OK | Live in `FacilityManagementHub.tsx`, `HospitalRevenueHub.tsx` & `enterpriseFacilityData.ts` (v3.0): `XAF` (FCFA) is the default currency across all invoices, tariffs & gateways; accounting journal uses SYSCOHADA account codes (`7061`, `7062`, `7071`, `5211`, `4111`). |
| Payments | MTN Mobile Money and Orange Money collection and refunds, with automatic receipt matching | Exists – OK | Live in `PaymentGatewayManager.tsx`, `HospitalRevenueHub.tsx` (including Wave 1 Cashier Shift & Float Reconciliation) & `PatientPortal.tsx`: Dual-scope MTN MoMo (`*126#`) and Orange Money (`*150#`) USSD push collection, webhook logs, automatic invoice receipt matching, and cashier shift refund/variance reconciliation. |
| Payers | Insurers, mutuelles de santé and employers with negotiated tariffs; letters of guarantee (prise en charge) with ceilings and expiry; readiness for national universal health coverage schemes | Exists – OK | Built & verified in `InsuranceVerifier.tsx` & `wave1SeedData.ts` (Wave 1): Negotiated `PayerConvention` registry for insurers (AXA, Activa), mutuelles (Mutuelle BEAC), corporate employers (SNH), and Cameroon CSU (Couverture Santé Universelle Phase I), plus interactive `LetterOfGuarantee` (*Prise en Charge*) ceiling & expiry tracking. |
| Health pyramid | Referral and counter-referral between health centres, district, regional and central hospitals | Exists – OK | Live in `types/index.ts`, `FacilityManagementHub.tsx` & `DocumentTemplates.tsx` (`counter_referral`) (v3.0): Supports MINSANTE pyramid levels (`MobileVan`, `CSI`, `CMA`, `District Hospital`, `Regional Referral`) and official Referral / Counter-Referral forms. |
| National reporting | Monthly HMIS export to DHIS2; weekly IDSR (SIMR) notifiable disease reports; EPI, HIV, TB and malaria programme indicators; ADR reports to the national pharmacovigilance authority | Exists – OK | Live in `MinistryExportHub.tsx`, `PublicHealthAlerts.tsx`, `SpecializedClinics.tsx`, `DocumentTemplates.tsx` & `PlatformMultipliersHub.tsx` (Wave 1): DHIS2 v2.38 SNIS export, COUSP weekly IDSR/SIMR alerts, PEV/EPI, CNLS HIV/ART, PNLT TB DOTS & PNLP Malaria indicators, plus versioned DPML Pharmacovigilance ADR & Medical Device Incident reporting (`FORM-236-ADR` & `RULE-004`). |
| Payroll | Social security (CNPS) declarations and statutory deductions | Exists – OK | Built & verified in `FacilityManagementHub.tsx` (CNPS Payroll & DIPE tab) & `wave1SeedData.ts` (Wave 1): Full Cameroon statutory payroll engine (`calculateCameroonPayroll`) computing Employee CNPS PVID (4.2% capped at 750,000 XAF), Employer CNPS (7.0% Family Allowance + 4.2% PVID + 1.75% AT/MP = 12.95%), DGI taxes (IRPP, 10% CAC, 1% CFC, RAV, TDL), DIPE declarations, and printable *Bulletins de Paie* (Form 2.35). |
| Identity | Opescare Health ID as the cross-facility patient identifier; national ID captured where available | Exists – OK | Live in `PatientDirectory.tsx`, `ClinicalIntakeWizard.tsx`, `PatientQRCodeModal.tsx` & `IntegrationGateway.tsx` (v3.0): Auto-generates Cameroon National Health ID (`INS-CMR-2026-...` / `CM-INS-...`), captures `cniNumber` (Carte Nationale d'Identité) in MPI, and prints optical QR Health Pass cards. |
| Data protection | Consent, access logs, breach notification and data-subject rights aligned to national data protection and cybersecurity law | Exists – enhance | Live in `AuditLogModule.tsx` & `SystemAdminHub.tsx` (v3.0): Immutable SHA-256 hash-chained access/mutation audit ledger, RBAC matrix, and WebAuthn FIDO2 authentication. **Gaps:** Add Data Breach Notification workflow and patient Data Subject Request (access/correction/erasure) register aligned with Cameroon Law No. 2010/012 & Law No. 2024/017 on Personal Data Protection. |
| Connectivity | Offline-first charting and sync for sites with unstable internet or power | Exists – OK | Live in `offlineSqlEngine.ts`, `SyncQueueDashboard.tsx`, `SyncHealthMonitor.tsx` & `SystemRecoveryModule.tsx` (v3.0): 100% offline-first SQLite relational store, deterministic PostgreSQL delta sync queue, 2-way conflict resolution wizard, and local snapshot recovery. |

## Part 6 — The biggest gaps filled

The earlier lists were strong on specialty forms but had structural holes. The ten that matter most:

1. **No critical care module.** ICU, HDU and NICU had a few forms but no home (modules 21, 24).
2. **Forms with no module.** IVF, ENT, pathology, functional diagnostics, waste, nutrition, forensics and vertical programmes had forms but nothing to run them (modules 13, 15, 27, 34–36, 41–42, 64).
3. **No price list or payer-convention engine.** Billing cannot work without tariffs per payer and letters of guarantee (modules 50, 52).
4. **No clinician inbox.** Results to sign, co-signatures and tasks had nowhere to land (module 6).
5. **No medical records department.** Paper chart tracking, scanning, amendments and retention were missing (module 79).
6. **No community or immunisation module.** CHW home visits, EPI defaulter tracing and cold chain were only report lines (modules 43–44).
7. **No payroll, LMS or staff messaging.** HR stopped at rosters (modules 71–72, 74).
8. **No shared platform services.** Terminology, notifications, document printing with QR verification, and workflow rules were assumed but never listed (modules 90–93).
9. **Thin safety forms.** Early warning scores, sepsis screening, code blue, VTE risk and high-alert medicine checks were absent (Part 2.4–2.5).
10. **No local fit.** Bilingual FR/EN, XAF, SYSCOHADA, mobile money, DHIS2/IDSR and CNPS were not covered (Part 5).

**Second audit (this revision):** restored the details that were compressed in the first merge (marked ↺): voice reminders, bidirectional lab ordering, PACS links, immunisation and syndromic surveillance reporting, PDF/CSV export, HL7 v3, automatic updates, police case documentation, mortuary release verification, separate Birth Notification and Live Birth Certificate, and the TB contact tracing form. Added modules 96–100 (long-term care, school health, correctional health, pharmacovigilance and device vigilance, clinical photography) with their forms in 2.38–2.41 and related reports and templates.

Even with these filled, each new hospital will bring forms of its own. The form builder and workflow engine (module 91) are what keep the platform complete after launch.
