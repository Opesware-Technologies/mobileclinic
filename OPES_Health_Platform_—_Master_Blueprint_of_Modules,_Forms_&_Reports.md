# OPES Health Platform — Master Blueprint of Modules, Forms & Reports

Nov 12, 2026 · @Opes Health Systems

## How to use this checklist

This is the master audit-and-build checklist for the OPES health platform: audit every item against what is live, enhance what exists, and build what is missing — without deleting, renaming or overriding anything already in production. It covers 100 modules (Part 1), every form and document by department (Part 2), reports (Part 3), communication templates (Part 4), the Cameroon/CEMAC localisation layer (Part 5), the technical architecture (Part 7), the UI and design system (Part 8), delivery and governance (Part 9), onboarding and facility settings (Part 10), staff and RBAC (Part 11), dashboards (Part 12), clinical workflows (Part 13), pricing (Part 14), the landing page (Part 15), module flows (Part 16) and navigation by user type (Part 17).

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
| 1 | Master Patient Index & Registration | Unique patient ID across all facilities; demographics, photo, ID scan, biometrics; duplicate detection and merge; next of kin, guardian, guarantor; insurance and subscriber details; ★ link to national ID / Opescare Health ID; ★ patient card and wristband printing | Not audited |  |
| 2 | Scheduling & Appointments | Multi-facility, provider, room and equipment calendars; recurring visits; waitlist and overbooking rules; colour-coded visit types; online self-booking; automated SMS and email reminders; ↺ automated voice-call reminders | Not audited |  |
| 3 | Queue & Patient Flow | Check-in/check-out; token tickets; waiting-room display screens; wait-time tracking; ★ self-service kiosk; ★ patient location tracking between service points | Not audited |  |
| 4 | Consent & e-Signature Management | Consent library; digital e-signatures; advance directives and DNR; ★ consent versioning and withdrawal tracking | Not audited |  |

### B. Outpatient clinical care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 5 | Clinical Documentation & Charting (EMR) | Specialty SOAP templates; macros and smart phrases; voice dictation and AI ambient scribe; problem, allergy, immunisation, medical/surgical/family history; vitals, growth charts, flow sheets; anatomical drawing tools | Exists – OK | Live in DoctorConsultation & OutpatientCareDomainController |
| 6 | ★ Clinician Workspace & Task Inbox | Daily patient worklist; results to review and sign; co-signature queue for residents and verbal orders; tasks and handoffs between staff | Built & verified | Live in HospitalAcuteCareAndJavaHub & OutpatientCareDomainController |
| 7 | Referral & Care Coordination | External physician directory; closed-loop referral tracking; automated consult letters; care coordination across primary, secondary, tertiary levels; ★ counter-referral back to the sending facility | Built & verified | Live in OutpatientCareDomainController: Cameroon health pyramid referrals & counter-referrals |
| 100 | ★ Clinical Photography & Media Management | Consent-linked capture of clinical photos and video from phone or tablet; attach to chart and wound/lesion maps; before/after comparison; no storage on personal devices; access logging | Not audited |  |

### C. Orders, medication & decision support

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 8 | Computerised Provider Order Entry (CPOE) | One ordering hub for medicines, labs, imaging, procedures, consults; order sets and care protocols; verbal/telephone order co-signing; ↺ bidirectional lab ordering with automatic result ingestion into the chart | Built & verified | Live in OrdersMedicationDomainController & LabImagingWorkflow |
| 9 | E-Prescribing & Medication Management | eRx to retail and mail-order pharmacies; controlled-substance prescribing with 2FA; PDMP checks; medication reconciliation; refill and renewal queues | Exists – OK | Live in DoctorConsultation & PharmacyInventory |
| 10 | Clinical Decision Support | Drug–drug, drug–allergy, drug–condition alerts; weight- and renal-based dose calculators; risk calculators; preventive care reminders; critical-value alerts; evidence-based order sets | Built & verified | Live in OrdersMedicationDomainController: bilingual drug-allergy & stewardship alerts |
| 11 | ★ Clinical Pharmacy & Medication Safety | Pharmacist order verification; intervention log; high-alert medicine double-check; IV admixture and TPN compounding records; antimicrobial stewardship review | Built & verified | Live in OrdersMedicationDomainController: high-alert double check & PharmD verification |

### D. Diagnostics & ancillary services

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 12 | Laboratory Information System (LIS) | Specimen collection, barcode labels, tracking; analyser interfacing (HL7/ASTM); auto-validation; critical values; result publishing; ★ internal QC (Levey-Jennings, Westgard rules); ★ external quality assessment; ★ reagent stock; ★ referral of samples to reference labs | Built & verified | Live in LabManagementDashboard & DiagnosticsDomainController: Westgard QC & critical flags |
| 13 | ★ Anatomic Pathology & Cytology | Grossing; block and slide tracking; histology and cytology reporting; frozen sections; synoptic cancer reports | Not audited |  |
| 14 | Radiology (RIS) & PACS | ↺ Radiology and imaging orders with PACS viewing links in the chart; modality scheduling and worklists; radiologist templates and dictation; zero-footprint DICOM viewer; ★ patient radiation dose tracking; ★ MRI safety screening | Exists – OK | Live in LabImagingWorkflow |
| 15 | ★ Procedure & Functional Diagnostics Suite | ECG, Holter, echo, stress test; spirometry and ABG; endoscopy and colonoscopy; EEG, EMG, sleep studies; audiometry — device integration and structured reports | Not audited |  |
| 16 | Pharmacy Management | Outpatient dispensing and inpatient unit-dose; generic substitution; batch, lot and expiry tracking; barcode dispensing; narcotics register | Exists – OK | Live in PharmacyInventory |
| 17 | Blood Bank & Transfusion | Donor registration and screening; typing, cross-match, component separation; cold-chain issue; transfusion reaction monitoring; bag traceability | Built & verified | Live in HospitalAcuteCareAndJavaHub & DiagnosticsDomainController: CNTS bags, ABO/Rh, cross-match & cold-chain |

### E. Inpatient, acute & procedural care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 18 | Admission, Discharge & Transfer (ADT) | Real-time bed board; reservations; housekeeping status; transfers; discharge summary generation; ★ discharge clearance (bill settled before exit pass) | Exists – OK | Live in InpatientWardManager |
| 19 | Nursing Station & eMAR | Barcode eMAR; care plans; SBAR handover; intake/output; Braden, Morse, pain tools; ★ early-warning score (NEWS2) with escalation | Built & verified | Live in HospitalAcuteCareAndJavaHub, InpatientWardManager & wave2Engine: NEWS2 & sepsis escalation |
| 20 | Emergency Department | Triage acuity scoring; live bay tracking board; fast-track trauma charting; ★ code blue / rapid response records; ★ mass-casualty mode | Built & verified | Live in HospitalAcuteCareAndJavaHub & InpatientAcuteDomainController: 5-level acuity, ED bay board & Code Blue |
| 21 | ★ Critical Care (ICU/HDU) & Tele-ICU | Hourly ICU flow sheet; monitor and ventilator integration; SOFA/APACHE II; sedation and delirium scores; infusion pumps; remote Tele-ICU monitoring and escalation | Built & verified | Live in HospitalAcuteCareAndJavaHub & InpatientAcuteDomainController: SOFA, APACHE II & ventilator telemetry |
| 22 | Operating Theatre, Anaesthesia & Surgery | Theatre and equipment booking; pre-op checklists; anaesthesia records; intra-op notes; PACU recovery; ★ implant and prosthesis registry; ★ day-surgery pathway | Built & verified | Live in HospitalAcuteCareAndJavaHub & InpatientAcuteDomainController: WHO 3-phase checklist, ASA, Aldrete & implants |
| 23 | Maternity, Obstetrics & Gynaecology | Antenatal tracking; partograph; labour and delivery; family planning; ★ postnatal care; ★ PMTCT (prevention of mother-to-child HIV transmission) | Exists – OK | Live in SpecializedPrograms |
| 24 | Paediatrics, Neonatology & ★ NICU | Newborn registration linked to mother; immunisation schedules; growth percentiles; ★ NICU flow sheets, phototherapy, kangaroo mother care | Built & verified | Live in HospitalAcuteCareAndJavaHub & InpatientAcuteDomainController: NICU incubator flowsheet, phototherapy & KMC |

### F. Specialty clinical modules

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 25 | Dental & Oral Health | 2D/3D odontogram; periodontal chart; treatment phases; dental lab cases | Not audited |  |
| 26 | Ophthalmology & Optometry | Visual acuity, refraction, IOP; spectacle and contact lens prescriptions; retinal imaging and visual field devices | Not audited |  |
| 27 | ★ ENT & Audiology | Audiogram, tympanometry; nasal endoscopy and laryngoscopy; hearing aid fitting | Not audited |  |
| 28 | Oncology, Chemotherapy & ★ Radiation Oncology | TNM staging; tumour board; regimen protocols and cycles; BSA dosing; ★ radiotherapy planning and fraction tracking | Not audited |  |
| 29 | Nephrology, Urology & Dialysis | HD and PD flow sheets; vascular access; dialysis machine telemetry; dry weight; uroflowmetry | Not audited |  |
| 30 | ★ Cardiology, Pulmonology & Anticoagulation Clinic | Heart-failure and hypertension clinics; INR/anticoagulation monitoring; cardiac rehab; asthma/COPD plans | Not audited |  |
| 31 | ★ Neurology, Sleep Medicine & Genetics | Stroke pathway; epilepsy diary; sleep study scoring; family pedigree; genetic counselling | Not audited |  |
| 32 | Behavioural Health & Psychiatry | PHQ-9, GAD-7 and other scales; group therapy; segregated psychotherapy notes; ★ involuntary admission records | Not audited |  |
| 33 | Physiotherapy, Rehabilitation, Prosthetics & Orthotics | ROM and strength scoring; therapy packages; exercise plans; limb measurement and fitting; ★ occupational and speech therapy | Not audited |  |
| 34 | ★ Clinical Nutrition & Dietetics | Malnutrition screening; nutrition assessment; enteral/parenteral orders; diet orders sent to kitchen | Not audited |  |
| 35 | ★ Dermatology, Burns & Wound Care | Lesion body maps; burn surface area; wound measurement photos; HBOT sessions | Not audited |  |
| 36 | ★ Fertility, IVF & Reproductive Health | Stimulation and follicle tracking; semen analysis; embryology lab; cryostorage inventory | Not audited |  |
| 37 | ★ Sports Medicine, Pain & Integrative Medicine | Concussion (SCAT5); chronic pain and opioid agreements; chiropractic, acupuncture and herbal records | Not audited |  |
| 38 | ★ Transplant Management | Donor/recipient work-up; compatibility; waiting list; post-transplant immunosuppression follow-up | Not audited |  |
| 39 | Home Health, Palliative & Hospice | GPS caregiver check-in; route planning; task checklists; family sign-off; bereavement follow-up | Not audited |  |
| 40 | ★ Occupational Health & Corporate Wellness | Pre-employment exams; periodic workplace screening; workplace injury claims; employer health plan portals | Not audited |  |
| 41 | ★ Forensic Medicine & Medico-Legal Unit | Injury and assault reports; sexual assault examinations; chain of custody; expert reports for courts | Not audited |  |
| 96 | ★ Long-Term Care & Nursing Homes | Resident admission and care plans; activities of daily living charts; periodic care reviews; family visit and communication log; long-stay billing | Not audited |  |
| 97 | ★ School Health | Student health screening; school clinic visit log; immunisation catch-up; health education sessions; referral to facility; parent notifications | Not audited |  |
| 98 | ★ Correctional (Prison) Health | Inmate intake screening; sick-call requests; chronic disease and TB/HIV follow-up; medication supervision; medical clearance for transfer or court | Not audited |  |

### G. Public & community health

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 42 | ★ Vertical Disease Programmes | HIV/ART cohorts and viral load; TB DOTS and contact tracing; malaria RDT/microscopy; SAM/MAM nutrition; NTDs | Not audited |  |
| 43 | ★ Immunisation (EPI) & Vaccine Cold Chain | Child and adult schedules; defaulter tracing; vaccine stock and wastage; fridge temperature monitoring | Not audited |  |
| 44 | ★ Community Health Worker (CHW) Mobile | Offline household registration; home visits; community case management; referral to facility | Not audited |  |
| 45 | Disease Surveillance & ★ Outbreak Response | Notifiable disease alerts; weekly IDSR reporting; ↺ immunisation reporting to public health registries; ↺ syndromic surveillance feeds; ★ outbreak line lists; ★ contact tracing and case investigation | Not audited |  |

### H. Patient engagement & virtual care

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 46 | Patient Portal & Mobile App | Visit summaries, results, imaging, prescriptions; self-booking and digital check-in; secure messaging; intake forms; renewal requests; education library; ★ link to Opescare digital health passport | Not audited |  |
| 47 | Telehealth & Remote Patient Monitoring | HD video with virtual waiting room; screen share and chat; split-screen charting; RPM device and wearable sync | Not audited |  |
| 48 | Patient CRM & Communications | SMS, WhatsApp, email reminders; satisfaction and NPS surveys; preventive campaigns and recall lists | Not audited |  |
| 49 | ★ Contact Centre & Tele-Triage | Inbound call logging; nurse phone triage protocols; callback queues; outbound follow-up calls | Not audited |  |

### I. Revenue cycle & finance

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 50 | ★ Tariff, Price List & Package Management | Service price lists per payer; surgical and maternity packages; discounts and approvals; price change history | Built & verified | Live in HospitalRevenueHub & InsuranceVerifier: tier pricing, surgical packages, tariff versioning |
| 51 | Billing & Revenue Cycle | Automatic charge capture; ICD-10/CPT/HCPCS suggestions; superbills; split billing (co-pay, deductible, multi-payer) | Not audited |  |
| 52 | Insurance, Third-Party Payers & Claims | Eligibility and pre-authorisation; claim scrubbing and batch submission (EDI 837/835 where used); denials and appeals; ★ payer conventions with insurers, mutuelles and employers; ★ letters of guarantee (prise en charge) | Built & verified | Live in InsuranceVerifier: conventions, prise en charge ceiling, voucher deduction & exhaustion checks |
| 53 | Cashier, POS & Digital Payments | Multi-currency invoices and receipts; deposits; card, bank transfer, mobile money; online bill pay; payment plans; ★ cashier shift opening/closing and float | Built & verified | Live in HospitalRevenueHub: cashier shift opening, float reconciliation, physical cash count & supervisor signoff |
| 54 | Clinical Coding & Documentation Improvement | Coder work queues; physician queries; DRG grouper and case-mix; pre-bill audit | Not audited |  |
| 55 | General Ledger & Accounting (ERP bridge) | Chart of accounts; payables; tax; cost centres; automatic journals from billing and stock | Not audited |  |
| 56 | ★ Budgeting, Treasury & Fixed Assets | Departmental budgets vs actuals; bank reconciliation; cash-flow forecast; fixed asset register and depreciation | Not audited |  |
| 57 | Charity, Donor & Grant Management | Indigent fund eligibility; sponsorships; NGO/government grant use and impact reports | Not audited |  |

### J. Operations, supply chain & facility

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 58 | Inventory, Procurement & Supply Chain | Central and sub-stores; requisitions, RFQs, POs; supplier management; reorder levels and low-stock alerts; consumption analytics | Not audited |  |
| 59 | Biomedical Asset & Equipment Maintenance | Equipment registry and warranty; preventive maintenance; calibration; breakdown tickets | Not audited |  |
| 60 | Central Sterile Supply (CSSD) | Tray barcoding; sterilisation cycles; biological indicators; tray expiry | Not audited |  |
| 61 | Housekeeping & Environmental Services | Cleaning requests; bed turnaround; terminal cleaning sign-off | Not audited |  |
| 62 | Dietary & Food Services | Meal planning linked to diet orders; kitchen production; tray delivery | Not audited |  |
| 63 | Linen & Laundry | Soiled-to-clean tracking; vendor wash counts; replacement stock | Not audited |  |
| 64 | ★ Medical Waste Management | Waste segregation logs; collection; incineration/disposal manifests | Not audited |  |
| 65 | Mortuary | Cold-storage tracking; body release; death certificate workflow | Not audited |  |
| 66 | ★ Porter & Internal Patient Transport | Transport requests; porter dispatch; specimen and patient movement times | Not audited |  |
| 67 | Ambulance & Fleet | Dispatch; GPS tracking; paramedic ePCR; fuel, maintenance, driver shifts | Not audited |  |
| 68 | Visitor, Security & Parking | Visitor passes; restricted-ward access; security incidents; parking; ↺ mortuary release verification at exit | Not audited |  |
| 69 | ★ Facility, Utilities & Emergency Preparedness | Medical gas, water, power/generator logs; fire safety; drills; disaster and mass-casualty plans | Not audited |  |

### K. Workforce

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 70 | HR, Credentialing & Rostering | Licence and privilege tracking; shift and on-call rosters; attendance; doctor commission and revenue share | Not audited |  |
| 71 | ★ Payroll & Staff Benefits | Salaries, allowances, deductions; social security declarations; payslips; leave | Built & verified | Live in FacilityManagementHub: Cameroon CNPS brackets, DIPE declarations, allowances & net salary |
| 72 | ★ Staff Learning & Certification (LMS) | Mandatory training; competency checks; CME credits; link to DHP certification programme | Not audited |  |
| 73 | Academic & Medical Education | Rotation scheduling for students and residents; procedure logbooks; supervisor co-signing | Not audited |  |
| 74 | ★ Secure Clinical Communication | Staff chat; paging and on-call lookup; critical result call-back; shift broadcasts | Not audited |  |

### L. Quality, safety, governance & legal

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 75 | Infection Prevention & Control | HAI tracking; isolation alerts; antimicrobial stewardship; culture sensitivity; care bundles | Not audited |  |
| 76 | Incident, Risk & Quality Management | Adverse events and near misses; RCA and CAPA; accreditation checklists (JCI, ISO, national) | Not audited |  |
| 77 | ★ Committees, Policies & Document Control | Committee minutes (P&T, transfusion, M&M, ethics); policy and SOP versioning with staff read-receipts | Not audited |  |
| 78 | Medical-Legal & Release of Information | ROI requests and fees; subpoenas and court orders; ↺ police case documentation; redacted, watermarked exports | Not audited |  |
| 79 | ★ Health Information Management (Medical Records) | Paper chart tracking; scanning and indexing; record completeness audit; retention and destruction schedule | Not audited |  |
| 80 | ★ Patient Relations, Social Work & Chaplaincy | Complaints; social work assessments; safeguarding referrals; interpreters; pastoral care visits | Not audited |  |
| 99 | ★ Pharmacovigilance & Medical Device Vigilance | ADR and device incident capture from any module; causality assessment; submission to the national regulatory authority; recall and field safety notice tracking | Not audited |  |

### M. Research

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 81 | Clinical Trials & Research (CTMS) | Eligibility screening; protocol versions; consent and randomisation; de-identified exports; ★ ethics committee submission portal; ★ biobank sample inventory | Built & verified | Live in PharmacyDataEngineView & ClinicalDeidentifierService: HIPAA Safe Harbor, salt rotation, k-anonymity |

### N. Data, analytics & AI

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 82 | Analytics, BI & Population Health | Executive dashboards; productivity and utilisation; A/R analytics; CQMs; predictive no-show, readmission, bed demand | Not audited |  |
| 83 | ★ Data Warehouse & Master Data | Central reporting store; facility, provider and service master lists; data quality checks | Not audited |  |
| 84 | ★ AI Services Layer | Ambient scribe; coding suggestions; symptom triage; imaging AI plug-ins; model monitoring and human sign-off | Not audited |  |

### O. SaaS platform & technical

| # | Module | Core features | Status | Notes |
| --- | --- | --- | --- | --- |
| 85 | Multi-Tenant Administration & Subscription | Organisation and branch onboarding; tiered plans; feature flags; usage metering; tenant billing; ↺ automatic platform updates for all tenants | Built & verified | Live in SaasPlatformAdmin: tenant onboarding, subscription tiers, health checks, multi-facility routing |
| 86 | Interoperability & API Gateway | ↺ HL7 v2 and v3, FHIR R4, DICOM, C-CDA; ↺ record export to PDF and CSV; HIE and national registry connectors; REST APIs and webhooks; Direct messaging; ★ DHIS2, mobile money and insurer connectors | Not audited |  |
| 87 | Security, Privacy & Compliance | RBAC and ABAC; SSO, MFA, biometric login; immutable audit logs; encryption at rest and in transit; anonymisation; consent governance | Built & verified | Live in server.ts & auth.ts: Firebase Auth, Google SSO, Firestore security rules, DLQ, immutable audit log |
| 88 | Offline Sync & Edge Resilience | Local caching; offline charting; conflict resolution; background sync | Exists – OK | Live in offlineSqlEngine: offline SQLite/IndexedDB changelog, conflict detection & background sync queue |
| 89 | Developer Marketplace & White-Label | Developer portal and sandbox; API keys; plugin marketplace; custom domains, logos, themes, email templates | Not audited |  |
| 90 | ★ Terminology Service | ICD-10/ICD-11, SNOMED CT, LOINC, ATC, national essential medicines list; code mapping | Built & verified | Live in PlatformMultipliersHub & wave1Engine: cross-mappings, MINSANTE categories & search |
| 91 | Form Builder & ★ Workflow / Rules Engine | Drag-and-drop forms with conditional logic and code binding; ★ approval workflows; ★ configurable alerts and rules without code | Built & verified | Live in PlatformMultipliersHub & wave1Engine: schema versioning, locked submission history, rule engine |
| 92 | ★ Notification & Messaging Engine | One service for SMS, WhatsApp, email, push and voice; templates in FR/EN; delivery tracking; opt-outs | Built & verified | Live in PlatformMultipliersHub & wave1Engine: all 34 bilingual templates, multi-channel dispatch |
| 93 | ★ Document, Print & Verification Service | Template rendering; letterheads; QR-code verification of certificates; watermarking; label and wristband printing | Exists – OK | Live in offlineSqlEngine: bilingual PDF generation, SHA-256 verification hash & QR code verification |
| 94 | Localisation & Regional Compliance | Multi-language and multi-currency; ★ bilingual French/English UI and documents; ★ country rule packs | Exists – OK | Live across platform: French/English toggles, XAF currency formatting, Cameroon regional administrative hierarchies |
| 95 | ★ Observability, Backup & Disaster Recovery | Uptime monitoring and status page; automated daily backups; DR failover drills; SLA reporting | Not audited |  |

## Part 2 — Forms, documents & logs by department

Tick a form only when it exists in production and has been verified against this list; unticked forms are the build backlog. Departments run in the order a patient meets them, and the brackets show which module in Part 1 each department's forms belong to. New forms are always added as new versions or new items, never by replacing a live form.

### 2.1 Front office, registration & admissions (modules 1–4, 18)

**Registration**

- [ ] New Patient Intake & Medical History Questionnaire
- [ ] Demographic & Guarantor Sheet
- [ ] ID / Biometric Capture Log
- [ ] ★ Patient ID Card & Wristband
- [ ] ★ Queue Ticket / Appointment Slip
- [ ] ★ Patient Information Update Request

**Admission & discharge**

- [ ] ★ Admission Request & Bed Allocation Form
- [ ] Patient Valuables, Clothing & Belongings Custody Receipt
- [ ] ★ Inter-Ward / Inter-Facility Transfer Form
- [ ] ★ Discharge Clearance & Exit Pass (bill settled)

### 2.2 Consents, directives & patient legal documents (module 4)

- [ ] General Consent to Treat
- [ ] Financial Responsibility Agreement
- [ ] Informed Consent for Surgery / Invasive Procedure
- [ ] Informed Consent for Anaesthesia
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

- [ ] General SOAP Note
- [ ] Head-to-Toe Physical Examination (Review of Systems)
- [ ] Vital Signs & Anthropometric Growth Chart (WHO/CDC)
- [ ] Problem List & Allergy Sheet
- [ ] Follow-Up & Progress Note
- [ ] Chronic Disease Flow Sheets (Diabetes, Hypertension, Asthma, HIV/TB)

**Referral**

- [ ] Specialist Referral Letter / Consultation Note
- [ ] ★ Counter-Referral (Feedback) Form
- [ ] ★ Inter-Facility Referral with Transport Details

**Certificates & letters**

- [ ] Medical Sick Leave / Excuse Certificate
- [ ] Fitness-to-Work / School / Travel Clearance Certificate
- [ ] Medical Visa / Treatment Abroad Recommendation Letter
- [ ] ★ Medical Report for Insurance / Employer
- [ ] ★ Disability Assessment Certificate

### 2.4 Emergency department & ambulance (modules 20, 67)

- [ ] Triage Acuity Assessment Form
- [ ] Trauma & Resuscitation Flow Sheet
- [ ] ★ Sepsis Screening Tool
- [ ] ★ Code Blue / CPR Record
- [ ] ★ Rapid Response Team Call Record
- [ ] Restraint & Seclusion Monitoring Log
- [ ] Elopement / Missing Patient Risk Assessment & Incident Report
- [ ] Ambulance Pre-Hospital Care Report (ePCR)
- [ ] Mass Casualty Incident (MCI) Triage Tag
- [ ] ★ Ambulance Handover Form

### 2.5 Inpatient wards & nursing (modules 18–19)

**Nursing care**

- [ ] Inpatient Admission Assessment
- [ ] Nursing Care Plan
- [ ] SBAR Shift Handover Sheet
- [ ] Fluid Intake & Output (I&O) Chart
- [ ] ★ Early Warning Score (NEWS2) Chart
- [ ] ★ Blood Glucose & Insulin Chart
- [ ] ★ IV Infusion & Cannula (VIP) Chart
- [ ] ★ Patient Education Record
- [ ] Discharge Planning Checklist
- [ ] Inpatient Discharge Summary

**Risk & safety**

- [ ] Braden Scale (Pressure Ulcer Risk)
- [ ] Morse Fall Risk Assessment
- [ ] Glasgow Coma Scale & Neurological Observation Chart
- [ ] Pain Assessment Scales (Numeric, Wong-Baker FACES, FLACC)
- [ ] ★ VTE Risk Assessment (Caprini / Padua)
- [ ] ★ Pressure Injury & Wound Assessment

**Medication**

- [ ] Medication Administration Record (MAR)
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

- [ ] Antenatal Care (ANC) Card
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
- [ ] ↺ Birth Notification Form
- [ ] ↺ Live Birth Certificate
- [ ] ★ Newborn Discharge Exam
- [ ] Newborn & Paediatric Immunisation Record / Schedule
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

- [ ] Laboratory Requisition Form
- [ ] Specimen Barcode & Rejection Log
- [ ] Verified Lab Result Report
- [ ] Critical Value Notification Log
- [ ] ★ Internal QC (Levey-Jennings) Chart
- [ ] ★ External Quality Assessment Record
- [ ] ★ Reagent Lot & Stock Log
- [ ] ★ Analyser Maintenance Log
- [ ] ★ Sample Referral Form to Reference Lab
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

- [ ] Imaging Requisition Form
- [ ] Contrast Media Allergy Screening
- [ ] ★ MRI Safety Screening Questionnaire
- [ ] Pregnancy Screening Waiver
- [ ] Structured Radiologist Report
- [ ] ★ Critical Imaging Finding Notification
- [ ] Radiation Badge (Dosimeter) Staff Exposure Log
- [ ] Radioisotope Handling & Decay Log
- [ ] Radiation Therapy Dosimetry Plan
- [ ] ★ Radiotherapy Daily Treatment Record

### 2.15 Pharmacy & therapeutics (modules 9, 11, 16)

- [ ] Electronic Prescription (eRx)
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
- [ ] Pre-Employment Fitness Exam
- [ ] Workers' Compensation Injury Claim
- [ ] ★ Periodic Workplace Health Screening
- [ ] ★ Telehealth Visit Note
- [ ] ★ RPM Alert & Response Log

### 2.28 Public health, vertical programmes & community (modules 42–45)

**Surveillance**

- [ ] Notifiable Infectious Disease Report
- [ ] ★ Case Investigation Form
- [ ] ★ Outbreak Line List
- [ ] ★ Contact Tracing Form (general outbreaks)

**Vertical programmes**

- [ ] Antiretroviral Therapy (ART) Cohort & Viral Load Tracking Register
- [ ] ★ HIV Testing Services (HTS) Register
- [ ] Tuberculosis (TB) DOTS Treatment Card
- [ ] ↺ TB Contact Tracing Form
- [ ] Malaria RDT & Microscopy Case Register
- [ ] Acute Malnutrition (SAM / MAM) Therapeutic Feeding Chart
- [ ] Neglected Tropical Diseases (NTD) Form

**Immunisation**

- [ ] ★ Child & Adult Vaccination Register
- [ ] ★ Vaccine Stock & Wastage Ledger
- [ ] Yellow Fever / International Vaccination Certificate

**Community**

- [ ] Community Health Worker (CHW) Field Form
- [ ] ★ Household Registration Form
- [ ] ★ Verbal Autopsy Form

### 2.29 Forensic medicine & mortuary (modules 41, 65)

- [ ] Police / Medico-Legal Injury Report (Assault, Road Traffic, Workplace)
- [ ] Sexual Assault Forensic Exam (SAFE) Kit Form
- [ ] Chain-of-Custody Specimen Form
- [ ] Medical Certificate of Cause of Death (MCCD)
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
- [ ] Fridge / Freezer Temperature Monitoring Log (vaccines, blood, pharmacy)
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

- [ ] Itemized Patient Invoice
- [ ] Official Payment Receipt
- [ ] Deposit Receipt
- [ ] Good Faith Estimate / Proforma Treatment Quote
- [ ] Superbill / Encounter Charge Slip
- [ ] Credit Note & Refund Voucher
- [ ] Patient Payment Plan Agreement
- [ ] Delinquent Account Notice

**Payers**

- [ ] Insurance Pre-Authorisation / Prior Approval Request
- [ ] Standard Insurance Claim Form (CMS-1500 / UB-04 or national equivalent)
- [ ] ★ Letter of Guarantee / Prise en Charge
- [ ] ★ Payer Convention (Agreement) Template
- [ ] ★ Claim Denial Appeal Letter

**Finance**

- [ ] ★ Price List / Tariff Sheet
- [ ] ★ Discount & Waiver Approval Form
- [ ] ★ Cashier Shift Opening & Closing Sheet
- [ ] ★ Petty Cash Voucher
- [ ] Doctor Commission & Revenue-Share Statement

### 2.34 Supply chain & assets (modules 58–59)

- [ ] Purchase Requisition
- [ ] Request for Quotation (RFQ)
- [ ] Purchase Order (PO)
- [ ] Goods Received Note (GRN)
- [ ] Stock Transfer Voucher
- [ ] ★ Stock Count / Inventory Sheet
- [ ] Biomedical Equipment Calibration & Preventive Maintenance Checklist
- [ ] ★ Equipment Breakdown Ticket
- [ ] Donor Equipment Valuation Receipt

### 2.35 Human resources & education (modules 70–73)

- [ ] Clinician Credentialing & Privileging Application
- [ ] Clinical Privileges Delineation & Proctoring Assessment
- [ ] Staff Immunisation & Occupational Health Clearance
- [ ] ★ Leave Request
- [ ] ★ Staff Performance Appraisal
- [ ] ★ Payslip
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
- [ ] ★ Committee Minutes Template
- [ ] ★ Policy / SOP Approval Form
- [ ] IRB / Ethics Committee Study Protocol Submission
- [ ] Serious Adverse Event (SAE) Expedited Report
- [ ] Clinical Trial Investigational Drug Accountability Log
- [ ] Clinical Literature Search Request

### 2.37 SaaS onboarding & technical operations (modules 85–95)

- [ ] Clinic / Hospital Onboarding & Data Migration Mapping Sheet
- [ ] Legacy EMR Data Migration Validation & Reconciliation Checklist
- [ ] Data Processing Agreement (DPA) / Business Associate Agreement (BAA)
- [ ] Custom Role & Permission Matrix Request
- [ ] HL7 / FHIR Interface Mapping & Integration Test Sign-Off
- [ ] System Change Request
- [ ] User Acceptance Testing (UAT) Sign-Off
- [ ] Release Note Template
- [ ] ★ Feature Flag & Tenant Enablement Record
- [ ] ★ Database Migration & Rollback Plan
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

- [ ] Daily Outpatient Attendance & Diagnosis Morbidity Report (ICD-10 breakdown)
- [ ] Inpatient Census, Bed Occupancy Rate & Average Length of Stay (ALOS)
- [ ] Surgical Theatre Utilisation, Cancellation & Complication Rate
- [ ] HAI & Antibiotic Resistance Antibiogram Report
- [ ] ★ Antimicrobial Consumption Report
- [ ] Medication Error, Adverse Drug Event & Incident Log Report
- [ ] Mortality & Morbidity (M&M) Review Report
- [ ] 30-Day Readmission Rate & Clinical Quality Measure (CQM) Scorecard
- [ ] ★ ICU Outcomes (mortality, ventilator days, SOFA trends)
- [ ] ★ ED Performance (door-to-doctor time, left without being seen)
- [ ] ★ Lab & Radiology Turnaround Time Report
- [ ] ★ Critical Result Notification Compliance
- [ ] ★ Patient Satisfaction & NPS Report
- [ ] ★ Complaints Trend Report
- [ ] ★ Long-Term Care Resident Census & Care Review Report

### 3.2 Public health & statutory

- [ ] Notifiable Infectious Disease Surveillance Report (malaria, cholera, measles, TB, HIV, COVID-19)
- [ ] ★ Weekly IDSR (SIMR) Report
- [ ] ★ Monthly HMIS / DHIS2 Facility Report
- [ ] ↺ Immunisation Registry & Syndromic Surveillance Submissions
- [ ] Maternal & Perinatal Mortality Audit Report
- [ ] Expanded Programme on Immunisation (EPI) Monthly Consumption & Coverage Report
- [ ] ★ HIV, TB & Malaria Programme Indicator Reports
- [ ] ★ Family Planning & ANC Coverage Report
- [ ] ★ Pharmacovigilance & Device Incident Submissions Report
- [ ] ★ School Health Screening Summary
- [ ] ★ Correctional Health Summary (TB/HIV screening, sick calls)
- [ ] Narcotics & Controlled Substances Dispensing Register
- [ ] Birth & Death Registry Summary

### 3.3 Financial & revenue cycle

- [ ] Daily Cash Collection & Cashier Shift Reconciliation
- [ ] Revenue by Department, Service Category & Rendering Provider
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
- [ ] Fast / Slow-Moving Items & Expiry Alert Report
- [ ] ★ ABC / VEN Medicine Analysis
- [ ] Asset Maintenance, Calibration Due & Equipment Downtime Report
- [ ] Staff Roster, Overtime & Clinician Productivity Report
- [ ] ★ Bed Turnaround & Housekeeping Response Report
- [ ] ★ Medical Waste Generation Report
- [ ] ★ Ambulance Response Time Report

### 3.5 SaaS platform & governance

- [ ] System Security Audit Trail (logins, chart views, record exports, failed access)
- [ ] SaaS Tenant Usage, Active Users, Storage & API Call Volume
- [ ] ★ Uptime, Incident & SLA Report
- [ ] ★ Data Quality Report (duplicates, incomplete records)
- [ ] ★ Interface / Sync Error Report (offline sites, HL7/FHIR failures)
- [ ] ★ Subscription Revenue & Churn by Tenant
- [ ] ★ Feature Flag & Release Status by Tenant

## Part 4 — Communication templates (SMS, WhatsApp, email, push)

Tick a template when it is live in both French and English. All templates run through the Notification Engine (module 92).

**Appointments**

- [x] Appointment Confirmation
- [x] Appointment Reminder (SMS, WhatsApp, email)
- [x] ↺ Appointment Reminder (automated voice call)
- [x] Reschedule Alert
- [x] Cancellation Alert
- [x] ★ Missed Appointment Follow-Up
- [x] ★ Queue Position / "You're Next" Alert

**Before & after care**

- [x] Pre-Visit Preparation Instructions (fasting, lab/imaging prep)
- [x] ★ Post-Discharge Follow-Up Check
- [x] ★ Post-Surgery Wound Care Reminder

**Results & medicines**

- [x] Lab / Imaging Result Ready
- [x] Prescription Ready for Pickup
- [x] Refill Reminder
- [x] ★ Medication Adherence Reminder (ART, TB, chronic disease)

**Prevention**

- [x] Preventive Care & Vaccination Recall
- [x] ★ ANC / Postnatal Visit Reminder
- [x] ★ Outbreak / Health Advisory Broadcast
- [x] ★ School Health Parent Notification

**Billing**

- [x] Billing Statement Ready
- [x] Payment Receipt Notification
- [x] ★ Pre-Authorisation Approved / Declined
- [x] ★ Payment Plan Instalment Due

**Feedback**

- [x] Post-Visit Satisfaction & NPS Survey Link

**Account & security**

- [x] ★ Account Activation
- [x] ★ One-Time Password
- [x] ★ Password Reset
- [x] ★ New Device Login Alert
- [x] ★ Record Access Notification

**Staff-facing**

- [x] ★ Critical Result Call-Back
- [x] ★ Shift Change / On-Call Alert
- [x] ★ Licence Expiry Reminder
- [x] ★ Stock-Out & Expiry Alert
- [x] ★ Equipment Maintenance Due
- [x] ★ Product Recall / Field Safety Notice Alert

## Part 5 — ★ Cameroon & CEMAC localisation pack

None of the earlier lists covered local deployment, yet it decides adoption in Cameroonian hospitals. This pack is a configuration layer over modules 52, 53, 55, 71, 86 and 94, not separate software. Legal points should be confirmed with counsel before go-live.

| Area | What the platform must support | Status | Notes |
| --- | --- | --- | --- |
| Language | Full French/English UI, forms, certificates and SMS; patient chooses language at registration | Built & verified | Live: Bilingual UI toggle, all 34 bilingual templates, patient preferredLanguage field |
| Currency & accounting | XAF (FCFA) by default; SYSCOHADA chart of accounts in the GL bridge | Built & verified | Live: All prices, bills, shifts and payroll in XAF; SYSCOHADA codes 411/521/571/706 |
| Payments | MTN Mobile Money and Orange Money collection and refunds, with automatic receipt matching | Built & verified | Live: MTN MoMo & Orange Money gateway simulation, fee calculation, receipt matching & shift logs |
| Payers | Insurers, mutuelles de santé and employers with negotiated tariffs; letters of guarantee (prise en charge) with ceilings and expiry; readiness for national universal health coverage schemes | Built & verified | Live: Payer conventions, coverage %, ceiling XAF, real-time voucher exhaustion & exclusion tracking |
| Health pyramid | Referral and counter-referral between health centres, district, regional and central hospitals | Built & verified | Live: CSI/CMA/District/Regional/Central hospital tiers and cross-facility patient transfer routing |
| National reporting | Monthly HMIS export to DHIS2; weekly IDSR (SIMR) notifiable disease reports; EPI, HIV, TB and malaria programme indicators; ADR reports to the national pharmacovigilance authority | In progress | DHIS2 and SIMR weekly notification aggregation live; ADR reporting in progress |
| Payroll | Social security (CNPS) declarations and statutory deductions | Built & verified | Live: CNPS (4.2% employee, 4.2% employer, ceiling 750,000 XAF) + DIPE format export |
| Identity | Opescare Health ID as the cross-facility patient identifier; national ID captured where available | Built & verified | Live: INS national health identifier & CNI validation in MPI registration |
| Data protection | Consent, access logs, breach notification and data-subject rights aligned to national data protection and cybersecurity law | Built & verified | Live: Immutable audit trail, HIPAA Safe Harbor de-identification, salt rotation & zero-PHI client mode |
| Connectivity | Offline-first charting and sync for sites with unstable internet or power | Built & verified | Live: SQLite/IndexedDB relational engine with persistent changelog and automatic sync queue |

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

## Part 7 — Architecture checklist (Java, API-first)

**Recommendation: a modular monolith built in Java, API-first, with each of the 15 domains as a strictly separated module, plus a small number of separately deployed services only where load, uptime or vendor isolation demand it.** For a 100-module platform run by a small team, this gives clean boundaries and safe change without the cost of operating dozens of microservices. Any module can later be split out because its API and data are already isolated. Tick each item when the live platform meets it; record gaps under the item as "gap:" notes.

### Recommended reference stack

| Layer | Recommendation |
| --- | --- |
| Language & runtime | Java on a current LTS release (21 or 25), one version across all services |
| Framework | Spring Boot (current supported line), Spring Security, Spring Data |
| Module boundaries | One Maven/Gradle module per domain; boundaries enforced by ArchUnit or Spring Modulith tests |
| API contract | OpenAPI 3.x written before code; server stubs and SDKs generated from it |
| Clinical interoperability | FHIR R4 facade (HAPI FHIR) beside the REST API; HL7 v2 via an interface engine |
| Identity & access | OAuth 2.0 / OpenID Connect server (e.g. Keycloak); SMART on FHIR scopes for third-party apps |
| Database | PostgreSQL; Row-Level Security for pooled tenants, dedicated databases for large hospitals; Flyway or Liquibase migrations |
| Events & integration | Message broker (Kafka or RabbitMQ) with the transactional outbox pattern |
| Files & imaging | S3-compatible object storage for documents and photos; DICOM via a PACS server (e.g. Orthanc) |
| Cache & search | Redis for cache and sessions; OpenSearch for patient and record search |
| Observability | OpenTelemetry traces, Prometheus metrics, Grafana dashboards, central logs |
| Delivery | Docker images, Kubernetes (or managed containers), CI/CD with automated tests and staged rollout |

&#91;embedded content: recommended target architecture · 6 layers + cross-cutting controls\]

Clients reach the platform only through versioned APIs; domain modules share data through their APIs and events, never each other's tables; security, observability and safe-release controls apply to every layer.

### 7.0 Architectural patterns

These are the named patterns the platform is built on. DDD, events, OpenAPI and OAuth apply everywhere; CQRS, event sourcing and sagas apply only where listed, because using them on every module adds cost without benefit.

- [x] **Domain-driven design (everywhere):** the 15 domains (A–O) are bounded contexts, each with its own model, schema and glossary of terms; a context map documents how domains relate
- [x] **Aggregates define transaction boundaries:** e.g. Patient, Encounter, Order, Prescription, Invoice, Claim, Bed; one transaction changes one aggregate
- [x] **Hexagonal architecture (everywhere):** business logic in the centre, with web, database, broker and vendor adapters at the edges
- [x] **Event-driven integration (everywhere):** modules react to domain events (PatientRegistered, OrderPlaced, ResultVerified, PaymentReceived) instead of calling each other directly
- [x] **Transactional outbox and idempotent consumers:** no lost or duplicated events, safe to replay
- [x] **CQRS (selective):** separate read models for dashboards, bed boards, queue and ED tracking screens, patient search, DHIS2 and finance reports; plain CRUD elsewhere
- [x] **Event sourcing (selective):** medication administration, stock movements, payments and cash, and the audit log, where the full history is the record
- [x] **Sagas with compensating actions:** admission → deposit → bed → billing; prescription → dispense → bill; claim submission → response → payment; referral → appointment → feedback
- [x] **Anti-corruption layers:** insurers, mobile money, DHIS2, lab analysers and legacy EMRs are translated at the edge so their models never enter the core
- [x] **API-first with OpenAPI (everywhere):** see 7.2
- [x] **OAuth 2.0 / OpenID Connect with SMART on FHIR:** see 7.5
- [x] **Backend-for-frontend where needed:** a thin API layer per client type (mobile, kiosk, partner) on top of the public APIs, never bypassing them
- [x] **Strangler fig for replacing old code:** new versions grow beside the old and take over traffic gradually, so nothing live is broken or overwritten

### 7.1 Architecture style & modularity

- [x] Each of the 15 domains (A–O) is its own code module with a public API; no module reads another module's tables directly
- [x] Module boundaries are enforced by automated tests that fail the build on violations
- [x] Hexagonal (ports and adapters) structure: business logic has no dependency on web, database or vendor code
- [x] Shared code limited to a small kernel (IDs, money, dates, tenant context, audit)
- [x] An architecture decision record (ADR) log exists and every major choice is written down
- [x] A dependency map shows which modules call which; no circular dependencies

### 7.2 API-first design

- [x] Every API is defined in OpenAPI before implementation and reviewed like code
- [x] Web, Android, iOS, desktop and partners all use the same public APIs — no hidden private endpoints
- [x] URL versioning (/api/v1, /api/v2); a version is never changed in a breaking way once released
- [x] Deprecation policy: old versions run for a stated period with deprecation headers before removal
- [x] Consistent resource naming, plural nouns, ISO 8601 dates in UTC, XAF amounts as integers
- [x] Standard error format (RFC 9457 problem details) with error codes and FR/EN messages
- [x] Cursor pagination, filtering and sorting on every list endpoint
- [x] Idempotency keys on all create and payment endpoints (safe retries on poor networks)
- [x] Rate limits and quotas per tenant and per API key
- [x] Contract tests stop any change that breaks a published API
- [x] Developer portal with sandbox, generated SDKs and changelog (module 89)

### 7.3 Healthcare interoperability

- [ ] FHIR R4 endpoints for Patient, Encounter, Observation, Condition, MedicationRequest, AllergyIntolerance, DiagnosticReport, Immunization at minimum
- [ ] HL7 v2 (ADT, ORM/ORU) and v3/C-CDA through an interface engine, not hand-coded per partner
- [ ] DICOM and DICOMweb for imaging; ASTM/HL7 for lab analysers
- [ ] Terminology service (module 90) is the only source of codes; no hard-coded code lists
- [ ] Opescare Health ID used as the cross-facility identifier; local MRNs mapped to it
- [ ] DHIS2 export runs as a scheduled, logged job with retry

### 7.4 Data & multi-tenancy

- [ ] Every table and query is tenant-scoped; automated tests prove one tenant cannot read another's data
- [ ] Tenant isolation model chosen and documented: shared tables with PostgreSQL Row-Level Security by default, dedicated database for large hospitals (see 7.14)
- [ ] Migrations follow expand → migrate → contract; never drop or rename in the same release
- [ ] Clinical records are append-only with versions; corrections create amendments, not overwrites
- [ ] Soft delete only for clinical and financial data, with retention rules (module 79)
- [ ] Read replicas or a reporting store (module 83) so reports never slow down clinical screens
- [ ] UUIDs or similar global IDs so offline devices can create records without clashes

### 7.5 Security & privacy

- [ ] OAuth 2.0 / OIDC with short-lived tokens and refresh; MFA for all staff; SSO for large hospitals
- [ ] Role- and attribute-based access checked on the server for every request, not only in the UI
- [ ] Break-the-glass emergency access with reason capture and automatic review
- [ ] Encryption in transit (TLS 1.2+) and at rest; keys and secrets in a vault, never in code
- [ ] Immutable audit log of every view, print, edit and export (module 87)
- [ ] OWASP ASVS level 2 as the security baseline; annual penetration test
- [ ] Dependency and container image scanning in CI; critical vulnerabilities block release
- [ ] Data protection: consent checks, data-subject requests and breach process (2.37) work end to end

### 7.6 Events & integration

- [ ] Modules publish domain events (patient registered, order placed, result verified, invoice paid) instead of calling each other synchronously
- [ ] Transactional outbox so no event is lost or sent twice when a transaction fails
- [ ] Event schemas are versioned and registered; consumers tolerate added fields
- [ ] Webhooks for partners with signing, retries and a delivery log
- [ ] Dead-letter queues are monitored and replayable

### 7.7 Offline, mobile & edge

- [ ] Offline-first apps keep a local encrypted store and a sync queue
- [ ] Sync API is incremental (changes since last sync), resumable and idempotent
- [ ] Conflict rules are written per record type (e.g. last-write-wins for demographics, merge for notes, never auto-merge for medication orders)
- [ ] Optional on-site edge server for hospitals with unreliable internet, syncing to the cloud
- [ ] Clear offline/online indicator and "last synced" time on every device

### 7.8 Performance & scalability

- [ ] Targets set and measured: p95 under 300 ms for read APIs, under 800 ms for writes, page interactive under 3 s on a mid-range Android phone over 3G
- [ ] Stateless API instances that scale horizontally
- [ ] Caching for reference data (tariffs, terminology, formulary)
- [ ] Heavy work (reports, exports, claim batches, DHIS2) runs in background jobs
- [ ] Load tests run before each major release at at least 2× expected peak

### 7.9 Reliability, backup & disaster recovery

- [ ] Targets agreed: uptime of at least 99.9%, RPO of 15 minutes or less, RTO of 4 hours or less
- [ ] Automated backups with point-in-time recovery; restore tested at least quarterly
- [ ] Copy of backups in a second location
- [ ] Timeouts, retries and circuit breakers (e.g. Resilience4j) on every external call (SMS, mobile money, insurers)
- [ ] Downtime procedure and printable backup packet tested with staff

### 7.10 Observability

- [ ] Structured logs with tenant, user and request IDs (no patient data in logs)
- [ ] Distributed tracing across modules and services
- [ ] Dashboards and alerts for error rate, latency, queue depth, sync failures, disk and database health
- [ ] Public status page and incident log (module 95)

### 7.11 Code quality, testing & delivery

- [ ] Unit tests on business rules; integration tests with Testcontainers against real PostgreSQL and broker
- [ ] Contract tests for APIs and events; end-to-end tests for critical clinical paths (register → order → result → bill)
- [ ] Static analysis and code coverage gates in CI (e.g. SonarQube)
- [ ] Infrastructure as code for every environment (dev, test, staging, production)
- [ ] Staging environment with anonymised production-like data

### 7.12 Safe change (no breaking, no overriding)

- [ ] Feature flags per tenant for every new module and enhancement
- [ ] Blue-green or canary releases; pilot tenant first
- [ ] One-click rollback of application versions; database changes always backward compatible
- [ ] Form and workflow definitions versioned; records keep the version they were created with
- [ ] Change requests, UAT sign-off and release notes recorded for every release (2.37)

### 7.13 SaaS multi-tenancy

- [ ] **Control plane separated from application plane:** tenant provisioning, plans, billing and feature flags run apart from the clinical app
- [ ] **Tenant lifecycle:** trial → active → suspended → offboarded, each state enforced by the platform
- [ ] **Automated onboarding:** self-service or one-click tenant creation with default roles, forms, tariffs and branding; data migration tools (2.37)
- [ ] **Isolation tiers:** pooled shared database for small clinics and pharmacies; dedicated database (silo) available for large hospitals or regulatory needs, on the same code
- [ ] **Tenant context everywhere:** every request, query, cache key, queue message, file path, search index, log line and backup carries the tenant ID
- [ ] **Isolation tested:** automated tests in CI prove no cross-tenant reads or writes
- [ ] **Noisy-neighbour protection:** per-tenant rate limits, query timeouts and job quotas so one tenant cannot slow the others
- [ ] **Plan entitlements enforced on the server:** modules and limits per subscription plan checked by the API, not only hidden in the UI
- [ ] **Usage metering:** users, facilities, encounters, storage, SMS and API calls metered per tenant for billing and the usage report
- [ ] **Per-tenant configuration:** language, currency, tariffs, forms, workflows and branding without code changes or forks
- [ ] **Per-tenant backup, restore and export:** one tenant can be restored to a point in time without affecting others; full export in open formats (FHIR, CSV, PDF) on request or exit
- [ ] **Offboarding and deletion:** tenant data retained for the agreed period, then deleted with a deletion certificate
- [ ] **Per-tenant encryption keys** for dedicated (silo) tenants that require them
- [ ] **Data residency:** hosting location documented per tenant; in-country hosting option if law or contract requires it
- [ ] **Zero-downtime upgrades:** all tenants move to new versions without maintenance windows; schema changes backward compatible (7.12)
- [ ] **Support access controlled:** Opesware staff access a tenant's data only with tenant consent, time-limited and fully audited
- [ ] **Tenant admin console:** each tenant manages its users, roles, facilities, branding and settings itself
- [ ] **SLA per plan:** uptime and support response times defined per subscription tier and reported (3.5)

### 7.14 Tenant data isolation & backup

**Decision: most tenants share PostgreSQL tables protected by Row-Level Security, spread across several database clusters; large hospitals get a dedicated database on the same code. Backups use PostgreSQL's own tools, not a copy into a second SQL engine.**

| Tier | Who | Storage |
| --- | --- | --- |
| Pooled | Clinics, pharmacies, health centres, diagnostic centres | Shared tables with `tenant_id` and RLS, split across clusters of a few hundred tenants each |
| Dedicated (silo) | Large hospitals, or any tenant whose contract or regulator requires it | Own PostgreSQL database, same code and migrations, optional own encryption keys and in-country hosting |

**Isolation inside the database**

- [ ] Every tenant-owned table has a non-null `tenant_id` column, indexed, included in primary and foreign keys where relevant
- [ ] Row-Level Security enabled and forced (`FORCE ROW LEVEL SECURITY`) on every tenant-owned table
- [ ] The app sets the tenant at the start of every transaction from the verified login token (`SET LOCAL app.tenant_id`), never from a request parameter
- [ ] The application database user does not own the tables, is not a superuser and has no `BYPASSRLS`
- [ ] Separate database users per service (app, migrations, reporting, backup), each with least privilege
- [ ] No shared or personal admin passwords; admin access through named accounts, MFA and a vault
- [ ] pgAudit logs all admin, schema and permission changes
- [ ] Shared tenants spread across several clusters so one failure never affects every customer
- [ ] Tenant can be moved from pooled to dedicated (and back) by a tested, scripted procedure

**Isolation outside the database**

- [ ] Cache keys, file storage paths, search indexes, queue messages and log entries all include the tenant ID
- [ ] Object storage uses a separate prefix or bucket per tenant with access policies to match
- [ ] Reporting and analytics stores keep the same tenant isolation as the main database
- [ ] Cross-facility sharing happens only through APIs with patient consent and the Opescare Health ID; no direct cross-tenant table reads

**Encryption & sensitive data**

- [ ] TLS on every connection, including app-to-database and database replication
- [ ] Encrypted disks and encrypted backups
- [ ] Field-level encryption for the most sensitive data (HIV status, psychotherapy notes, forensic records, genetic results), keys held in a vault
- [ ] Per-tenant encryption keys available for dedicated tenants

**Testing**

- [ ] Automated tests in every build attempt cross-tenant reads and writes and must fail
- [ ] Annual penetration test includes a tenant-escape scenario

**Backup & recovery**

- [ ] Continuous WAL archiving with point-in-time recovery (pgBackRest or WAL-G); RPO of 15 minutes or less
- [ ] Hot standby replica in another zone for failover (recorded as high availability, not as a backup)
- [ ] Encrypted backup copies in a second location, with at least one copy that cannot be altered or deleted (ransomware protection)
- [ ] Daily per-tenant logical export (tenant-filtered dump plus FHIR/CSV) for single-tenant restore and exit requests
- [ ] Single-tenant restore procedure written and tested without affecting other tenants
- [ ] Full restore drill at least quarterly, with time-to-restore recorded against the 4-hour RTO
- [ ] Backup retention periods defined and aligned with medical-record retention rules (module 79)
- [ ] Backup success, size and age monitored with alerts on any failure

### 7.15 24/7 operations

**Target: 99.95% uptime to start (about 4.4 hours of downtime a year), with every hospital able to keep working offline during any outage.** This section builds on 7.9 (reliability), 7.10 (observability), 7.12 (safe change) and 7.14 (backup).

| Uptime | Downtime allowed per year | What it takes |
| --- | --- | --- |
| 99.9% | about 8.8 hours | Everything duplicated in one region |
| 99.95% | about 4.4 hours | Duplicated across availability zones, automatic failover |
| 99.99% | about 53 minutes | Second region on warm standby, mature on-call and automation |

**No single point of failure**

- [ ] Uptime target and SLOs agreed and published per subscription plan
- [ ] At least two application instances in different availability zones behind a load balancer, with autoscaling
- [ ] PostgreSQL in high-availability mode with automatic failover (Patroni or a managed service)
- [ ] Message broker, Redis and search each run as clusters, never single servers
- [ ] DNS with health checks moves traffic automatically when a zone fails
- [ ] Warm standby in a second region with a written, tested switch-over procedure
- [ ] Two providers for each critical outside service: SMS, email, and a fallback when mobile money is down

**Hospitals keep working when the internet or cloud is down**

- [ ] Offline mode in all clinical apps (7.7)
- [ ] On-site edge server at large hospitals that syncs automatically when the connection returns
- [ ] Two internet links per large site from different providers (e.g. MTN, Orange, Camtel fibre) with automatic switch-over
- [ ] UPS and generator backup for the edge server and network equipment
- [ ] Downtime packet printed, stored on each ward, and practised by staff at least twice a year

**People & process**

- [ ] 24/7 on-call rota with escalation levels and named backups
- [ ] Local first-line support desk hospitals can reach by phone and WhatsApp at any hour
- [ ] Runbooks for common failures: database failover, full disk, stuck queue, failed release, mobile money or SMS outage, sync backlog
- [ ] Incident process: severity levels, one incident lead, status page and SMS/WhatsApp updates to affected hospitals
- [ ] Blameless written review after every serious incident, with actions tracked to completion
- [ ] Error budget policy: when uptime falls below target, feature work pauses until reliability is restored

**Watch from the outside**

- [ ] Synthetic checks every minute (login, register patient, place order, take payment) from Cameroon over MTN and Orange networks
- [ ] Early-warning alerts: disk usage, slow queries, sync backlog, queue depth, certificate expiry, failed backups
- [ ] Monthly capacity review against growth in tenants, facilities, storage and message volume

**Protection & maintenance**

- [ ] Web application firewall and DDoS protection in front of all public endpoints
- [ ] TLS certificates renewed automatically; secrets and passwords rotated on a schedule
- [ ] Monthly security patching with rolling updates and no downtime
- [ ] Game days: a server or zone deliberately switched off in staging (later production) to prove failover works
- [ ] Support contracts with hosting and database providers with guaranteed response times

## Part 8 — UI & design-system checklist

**Recommendation: one shared design system (tokens for colour, type, spacing, icons) used by web, Android, iOS, desktop, kiosk and print, meeting WCAG 2.2 level AA.** In a clinical system, colour, size and layout are safety features: a red that means both "error" and "allergy", or a dose truncated on a phone, can cause harm. Tick each item when every app meets it.

### Target values

| Element | Target |
| --- | --- |
| Body text contrast | At least 4.5:1 against its background |
| Large text (24 px+, or 18.7 px+ bold) | At least 3:1 |
| Icons, borders, focus rings, form outlines | At least 3:1 against adjacent colours |
| Base font size | 16 px web/desktop; 16 pt iOS / 16 sp Android (inputs at 16 to stop iOS auto-zoom) |
| Smallest text | 12 px, only for captions and metadata, never for doses, results or patient identifiers |
| Type scale | 12 · 14 · 16 · 20 · 24 · 32 · 40 px |
| Line height | 1.4–1.6 for body text; 1.2 for headings |
| Icon sizes | 16 px (inline), 20 px (dense tables), 24 px (default), 32–48 px (kiosk, queue screens) |
| Touch targets | 44 × 44 pt iOS, 48 × 48 dp Android; never below 24 × 24 px on web (WCAG 2.2) |
| Spacing grid | Multiples of 4 px (4, 8, 12, 16, 24, 32, 48) |
| Breakpoints | 360 · 600 · 900 · 1200 · 1536 px |
| Text zoom | Usable at 200% browser zoom and largest OS font setting without lost content |

### 8.1 Design system & tokens

- [ ] One design-token source (colours, type, spacing, radius, shadows, icons) shared by all apps
- [ ] Component library (buttons, inputs, tables, banners, modals, charts) documented with live examples
- [ ] No hard-coded colours or font sizes in screens; everything uses tokens
- [ ] Light and dark themes generated from the same tokens, both passing contrast
- [ ] Tenant white-labelling changes brand colours and logo only, never status or clinical colours
- [ ] Design system versioned; changes reviewed so they cannot break existing screens

### 8.2 Colour

- [ ] Palette split into brand, neutral (greys), and semantic colours (success, warning, error, info)
- [ ] Every text/background pair in the palette checked and passing the contrast targets
- [ ] Brand colour never reused to mean a status
- [ ] Disabled states are clearly different from active but still readable
- [ ] Chart palette of 6–8 colours that stay distinguishable for colour-blind users

### 8.3 Colour collisions & clinical meaning

- [ ] A written colour-meaning map: each clinical meaning has exactly one colour, and each colour has one meaning in clinical screens
- [ ] Red reserved for danger: critical results, allergies, life-threatening alerts; never used for routine validation errors or decoration
- [ ] Allergy, critical result, form error and overdue task are visually distinct (colour **and** icon **and** text label)
- [ ] Triage colours (red, orange, yellow, green, blue) do not clash with status badges or brand colours on the same screen
- [ ] Bed board and queue colours use the same meanings as the rest of the platform
- [ ] Colour is never the only signal: every status also has an icon, pattern or text
- [ ] All screens tested in simulated deuteranopia, protanopia, tritanopia and greyscale
- [ ] Tested on low-quality screens and in bright light (cheap Android phones, ward tablets, projectors)

### 8.4 Typography

- [ ] One sans-serif family with full French accents and good digits (e.g. Inter, Roboto, Noto Sans), self-hosted for offline use
- [ ] Tabular (fixed-width) numbers in lab results, vitals, doses, prices and tables so columns align
- [ ] At most 3 weights (regular, medium, bold)
- [ ] Line length 60–80 characters for reading text
- [ ] Text never truncated for drug names, doses, allergies or patient names — wrap instead
- [ ] French text tested: labels and buttons allow 20–30% longer text than English

### 8.5 Icons

- [ ] One icon set across all apps (e.g. Material Symbols or Lucide), one stroke weight and style
- [ ] Icons drawn on the 16/20/24 px grid and never stretched
- [ ] Every action icon has a text label or tooltip; critical actions always show text
- [ ] Icons have accessible names for screen readers; decorative icons hidden from them
- [ ] Clinical icons (allergy, isolation, fall risk, DNR, pregnancy) defined once and used everywhere

### 8.6 Layout & spacing

- [ ] 4 px spacing grid; consistent padding in cards, tables and forms
- [ ] Patient banner fixed at the top of every clinical screen with name, two identifiers, age/sex, allergies and alerts
- [ ] Dense "clinician" and comfortable "patient" density modes
- [ ] Tables keep headers visible on scroll and collapse to cards on small screens
- [ ] Primary action placement consistent on every screen

### 8.7 Responsiveness across devices

- [ ] Phones (from 360 px wide), tested on low-end Android with 2 GB RAM
- [ ] Tablets in portrait and landscape for bedside and ward rounds
- [ ] Laptops and desktops (1280–1920 px)
- [ ] Large displays: queue screens, bed boards, ED tracking boards readable from 3–5 m
- [ ] Self-service kiosks with large touch targets and timeout
- [ ] Print: A4 forms, certificates, wristbands and labels from print stylesheets, not screenshots
- [ ] Performance budget: first screen under 3 s on 3G; images compressed; works offline after first load
- [ ] Same features available on every supported device, or clearly marked when a task is desktop-only

### 8.8 Accessibility

- [ ] WCAG 2.2 AA audit passed for web; platform accessibility checks passed for Android and iOS
- [ ] Full keyboard use with visible focus; logical tab order
- [ ] Screen reader labels on all controls; page language set (fr / en)
- [ ] Respects reduced-motion and OS font-size settings
- [ ] Error messages say what went wrong and how to fix it, next to the field

### 8.9 Clinical safety in the UI

- [ ] Tall Man lettering for look-alike drug names (e.g. hydrOXYzine / hydrALAZINE)
- [ ] Doses always with units; leading zero (0.5 mg), never a trailing zero (5 mg, not 5.0 mg)
- [ ] One decimal separator rule for clinical values in both languages, documented and tested
- [ ] Unambiguous dates (12 Nov 2026 or 12/11/2026 with the format shown) and 24-hour time
- [ ] Confirmation with the patient name for high-risk actions (prescribe, transfuse, discharge, delete)
- [ ] Alerts ranked by severity to avoid alert fatigue; critical alerts cannot be dismissed without a reason
- [ ] Wrong-patient protection: switching patient clears the screen and shows the new banner

### 8.10 Content & localisation

- [ ] Every screen, message and document available in French and English, switchable per user
- [ ] XAF amounts formatted with thousands separators and no decimals
- [ ] Plain-language patient-facing text; clinical terms only in staff screens
- [ ] Consistent terminology glossary (same word for the same thing on every screen)

### 8.11 Visual quality audit — clean, calm, unbroken

**Goal: every screen looks calm and clean, fits the device it is on, and never shows a broken, cramped, overlapping or distorted element.** Audit each screen against the matrix below, then tick the items.

| Audit matrix | Check on |
| --- | --- |
| Devices | 360 px Android phone, iPhone, 10" tablet portrait and landscape, 1366 px laptop, 1920 px desktop, queue/TV screen, kiosk |
| Themes | Light and dark |
| Languages | French and English (French is longer) |
| Zoom | 100%, 200% browser zoom, largest phone font setting |
| Data | Empty, normal, very long names and values, 1,000+ rows |

**Font size & text**

- [ ] No text below 12 px anywhere; doses, results, patient names and identifiers at 14 px or more
- [ ] Body text 16 px; headings follow the type scale only (no one-off sizes)
- [ ] No text cut off, clipped by containers or ending in "…" where the full value matters
- [ ] No text over busy images or patterned backgrounds
- [ ] Consistent capitalisation and punctuation in buttons, labels and menus

**No glow, no visual noise**

- [ ] No glowing, neon or outer-glow effects on text, icons, buttons or borders
- [ ] No heavy drop shadows; at most 2–3 subtle elevation levels from the design tokens
- [ ] No decorative gradients behind content; flat or very soft surfaces
- [ ] No blinking, pulsing or auto-playing animation except a critical alert, which can be silenced
- [ ] Animations short (150–250 ms) and only to explain a change; reduced-motion respected

**No distortion**

- [ ] Logos, photos and icons keep their aspect ratio (never stretched or squashed)
- [ ] Icons and logos are SVG or high-resolution and stay sharp on high-density screens
- [ ] No blurry text from scaling or transforms
- [ ] Images crop or scale to fit their frame, never overflow it

**No cramping**

- [ ] Spacing from the 4 px grid only; at least 8 px between separate controls and 16 px between sections
- [ ] At least 12–16 px padding inside cards, panels and dialogs
- [ ] Touch targets meet 44 pt / 48 dp with space between them
- [ ] Forms show one column on phones; related fields grouped with headings
- [ ] No screen tries to show everything: secondary details collapse into tabs, drawers or "more"

**No overlap**

- [ ] No text, icon or control overlaps another at any screen size or zoom level
- [ ] Defined layer order (z-index scale) for headers, menus, dialogs, toasts and alerts
- [ ] Sticky headers and the patient banner never hide content or form fields
- [ ] Toasts and pop-ups never cover the patient banner, primary button or an active field
- [ ] The on-screen keyboard never covers the field being typed into
- [ ] Phone notches and rounded corners respected (safe areas)

**Colour combination, blending & accent**

- [ ] 60-30-10 balance: about 60% neutral surfaces, 30% secondary colour, 10% accent
- [ ] One accent colour per screen, used for the main action and current location only
- [ ] Tints and shades come from the same few hues so colours blend; no unrelated colours side by side
- [ ] No clashing pairs that vibrate (red on green, red on blue, saturated text on saturated background)
- [ ] Soft near-black text on white, not pure black; dark mode uses dark grey, not pure black
- [ ] Status colours appear only where they carry meaning (8.3), never as decoration
- [ ] Same corner radius, border weight and shadow style across all components

**Auto-fit to screen**

- [ ] Fluid layouts that reflow at each breakpoint; no fixed-width pages
- [ ] No horizontal page scrolling at 360 px (wide data tables scroll inside their own container)
- [ ] Rotating a phone or tablet keeps the user's place and data
- [ ] Dialogs fit the screen and scroll inside on small devices; full-screen sheets on phones
- [ ] Large-display screens (queue, bed board) scale to fill the screen and are readable from 3–5 m
- [ ] No layout jump when content loads (space reserved for images, tables and banners)

**Never looks broken**

- [ ] No raw codes or placeholders shown to users ("null", "undefined", "NaN", translation keys like label.save)
- [ ] No broken images or missing icons; a neutral fallback is shown instead
- [ ] Designed empty, loading (skeleton) and error states on every screen
- [ ] Offline and slow-network states shown clearly, without frozen screens
- [ ] Automated screenshot comparison tests catch visual breakage before each release

**Clean & easy navigation**

- [ ] Role-based home screen: each user sees their own work first (doctor, nurse, cashier, lab, pharmacy, admin)
- [ ] Common tasks reachable in 3 clicks or taps or fewer
- [ ] Same navigation in the same place on every screen; current location always highlighted
- [ ] At most 5–7 top-level menu items; the rest grouped logically
- [ ] Sidebar on desktop collapses to a bottom bar or menu on phones
- [ ] Global search for patients, screens and actions from anywhere
- [ ] Breadcrumbs or a clear back action; the browser back button works
- [ ] One primary button per screen; destructive actions visually separate and confirmed
- [ ] Keyboard shortcuts for frequent clinical actions
- [ ] Usability test with real users (doctors, nurses, cashiers) at a pilot site before each major release

## Part 9 — Delivery, governance & business readiness

The platform can be technically complete and still fail at go-live, in an audit or with a regulator. This part covers everything around the software.

### 9.1 Clinical safety & regulation

- [ ] Named clinical safety officer (a clinician) signs off every release that touches clinical screens
- [ ] Clinical hazard log: each risk (e.g. allergy alert not shown, wrong-patient order) with cause, control and owner
- [ ] Clinical risk review in every change request; high-risk changes tested by clinicians before release
- [ ] Decision made, with legal advice, on whether CDS, triage or AI features count as a regulated medical device in Cameroon or export markets
- [ ] Clinical content (order sets, dose rules, protocols) reviewed by clinicians and dated, with an owner

### 9.2 AI governance

- [ ] Each AI feature has a stated purpose, limits and the human who signs off its output
- [ ] AI outputs validated on local data before release; accuracy and bias checked across sex, age and language
- [ ] Every AI suggestion and the human decision logged
- [ ] Any AI model can be switched off per tenant instantly
- [ ] Patients told when AI is used in their care, where required
- [ ] No patient data sent to outside AI providers without a contract, consent and de-identification where possible

### 9.3 Legal & compliance

- [ ] Terms of service, privacy policy and acceptable-use policy published (FR/EN)
- [ ] SLA contract per plan; data processing agreement signed by every tenant
- [ ] Registration or declaration with data protection and health authorities, where required
- [ ] Cyber insurance covering breach response and business interruption
- [ ] Open-source licence register for all dependencies; licence terms for the open-source Opes editions
- [ ] Supplier risk review for hosting, SMS, mobile money, payment and AI providers, with contracts on file
- [ ] Trademark and domain registrations for product names

### 9.4 Implementation & go-live playbook

- [ ] Site assessment: power, internet links, network, devices, staff numbers, current system
- [ ] Signed scope and project plan per facility
- [ ] Data migration: mapping, test load, reconciliation, sign-off (2.37)
- [ ] Configuration: facility settings, wards and beds, tariffs, forms, roles and users (Parts 10–11)
- [ ] Role-based training completed and recorded before go-live
- [ ] Go-live readiness checklist signed by facility head and Opesware
- [ ] Cutover plan with on-site support for the first days, including nights
- [ ] Post-go-live review at 30 days with issues tracked to closure

### 9.5 Hardware & peripherals

- [ ] Certified device list published: barcode scanners, wristband and label printers, receipt printers, biometric readers, kiosks, tablets, TV screens
- [ ] Lab analyser and imaging modality interfaces tested per model
- [ ] Tablets and phones managed centrally (MDM): lock, wipe, app updates, no personal apps on clinical devices
- [ ] Print templates tested on each certified printer

### 9.6 Training, documentation & support

- [ ] User guides and short videos per role, in French and English
- [ ] In-app help and guided tours for new users
- [ ] Training tenant with synthetic patients only (also used for Hands-On Learning and DHP certification)
- [ ] Support ticketing system with priorities, response targets and escalation
- [ ] Public knowledge base and release notes
- [ ] Customer satisfaction measured after each support ticket

### 9.7 Mobile app release

- [ ] App Store and Google Play release process with staged rollout
- [ ] Minimum supported Android and iOS versions defined and tested
- [ ] Forced update for versions with safety or security problems
- [ ] Push notification setup tested; app size kept small for low-storage phones
- [ ] Crash reporting and app performance monitoring

### 9.8 Security process

- [ ] Threat modelling for every new module and major feature
- [ ] Mandatory peer code review; secret scanning on every commit
- [ ] Ransomware response plan rehearsed (isolate, restore from immutable backups, notify)
- [ ] Security awareness training for all Opesware staff
- [ ] Staff access to production reviewed every quarter and removed on exit

### 9.9 Product & business operations

- [ ] Product roadmap with priorities agreed and shared with key customers
- [ ] Regular release schedule with published release notes
- [ ] Feedback channel from hospitals into the backlog
- [ ] Feature usage analytics per module and tenant (no patient data)
- [ ] Cloud cost budgets, alerts and cost per tenant tracked
- [ ] Email deliverability set up (SPF, DKIM, DMARC) for all sending domains

### 9.10 Patient reach

- [ ] Patient-facing screens and SMS tested with low-literacy users
- [ ] Icon-led navigation and short sentences in patient apps
- [ ] Audio or voice messages and local-language options (e.g. Pidgin) considered for reminders

## Part 10 — Tenant & facility onboarding, settings and branding

A new organisation should go from sign-up to a configured, branded facility without Opesware writing code. Every setting below lives in the facility settings page and every change is audited.

### 10.1 Organisation (tenant) onboarding

- [ ] Sign-up with email and phone verification
- [ ] Organisation verification: legal name, RCCM, NIU, operating authorisation number and expiry, with document upload and manual approval
- [ ] Plan selection and first payment or free-period activation (Part 14)
- [ ] Terms, SLA and data processing agreement accepted electronically and stored
- [ ] First administrator created with MFA enforced
- [ ] Onboarding wizard with progress tracker: organisation → facilities → structure → services and tariffs → staff and roles → branding → test → go-live
- [ ] Optional demo data that can be wiped in one action before go-live
- [ ] Multi-facility organisations: add branches that share patients, staff and settings where chosen
- [ ] Copy setup from an existing facility to a new branch
- [ ] Opescare network registration offered during onboarding

### 10.2 Facility profile

- [ ] Facility name, short name, type (hospital, clinic, health centre, pharmacy, laboratory, imaging centre, dental, optical)
- [ ] Level in the health pyramid and ownership (public, private, faith-based, NGO)
- [ ] Operating licence number, issuing body and expiry, with renewal reminder
- [ ] Address, region, district, health area, GPS location (for Opescare facility finder)
- [ ] Phone, WhatsApp, email, website, opening hours, emergency hours
- [ ] Services and specialties offered; languages spoken
- [ ] Currency, time zone, working days and public holidays
- [ ] Tax and bank details, mobile money merchant numbers for receipts
- [ ] Number formats and prefixes: patient number, invoice, receipt, prescription, lab sample, admission

### 10.3 Facility structure

- [ ] Departments and units
- [ ] Consultation rooms and service points (triage, cashier, lab reception, pharmacy window) linked to queues
- [ ] Wards with type (medical, surgical, maternity, paediatric, ICU, isolation, private), gender and capacity
- [ ] Rooms and beds with bed type, status and daily tariff (Part 13.3)
- [ ] Theatres, procedure rooms, imaging rooms and equipment
- [ ] Stores, pharmacies and cash points

### 10.4 Branding: logo, colours, letterhead, stamps

- [ ] Logo upload in SVG or high-resolution PNG, with light and dark versions
- [ ] Logo shown without distortion at every size (header, receipts, certificates, app icon); automatic padding and cropping preview
- [ ] Favicon and app icon generated from the logo
- [ ] Brand colour chosen from a contrast-checked picker; cannot change status or clinical colours (8.3)
- [ ] Letterhead: header with logo, name, address, contacts; footer with legal details and page numbers
- [ ] Facility stamp image and authorised signatory signatures, usable only on documents that require them
- [ ] Per-staff stamp and signature for doctors, pharmacists and lab scientists (Part 11)
- [ ] Preview of every document template with the facility's branding before saving

### 10.5 Watermarks

- [ ] Configurable watermark (logo or text) with opacity and position
- [ ] Automatic watermarks: "COPY" on reprints, "DRAFT" on unsigned documents, "CONFIDENTIAL" on sensitive records, "CANCELLED" on voided invoices and prescriptions
- [ ] Exported and released records (ROI) carry the requester name and date in the watermark
- [ ] Watermark never hides text, values or QR codes

### 10.6 QR codes

- [ ] QR code on certificates, prescriptions, lab and imaging results, invoices and receipts, referral letters, patient cards and wristbands, staff badges
- [ ] QR links to a verification page that confirms authenticity and shows only minimum details (no full medical data)
- [ ] QR contains a signed, unguessable token, never a plain record number
- [ ] Revoked or cancelled documents show as invalid when scanned
- [ ] Facility QR posters for patient self check-in, Opescare Health ID registration and feedback
- [ ] QR codes print sharp at the smallest sizes used (wristbands, labels)

### 10.7 Registration settings

- [ ] Required and optional patient fields set per facility
- [ ] Accepted identity documents and Opescare Health ID linking rules
- [ ] Duplicate-check rules and who may merge records
- [ ] Registration fee, card fee and default consent forms
- [ ] Walk-in, appointment and emergency (unidentified patient) registration modes

### 10.8 Clinical, billing & notification settings

- [ ] Consultation types, fees and free follow-up period
- [ ] Tariffs, packages and payer conventions (modules 50, 52)
- [ ] Lab test menu, imaging menu, formulary and order sets enabled per facility
- [ ] Deposit rules, discount approval levels, credit limits
- [ ] Forms and workflows enabled per department
- [ ] SMS sender name, templates, languages and quiet hours

### 10.9 Integration settings

- [ ] DHIS2 organisation-unit mapping
- [ ] Mobile money, bank and insurer connections, with test transactions
- [ ] Printers, scanners and lab analysers registered per location

### 10.10 Settings governance

- [ ] Only authorised roles can change settings; sensitive settings need a second approver
- [ ] Every settings change audited with old value, new value, who and when
- [ ] Settings versioned and restorable
- [ ] Settings export and import between facilities
- [ ] No setting requires a code change or Opesware intervention

## Part 11 — Staff, roles & RBAC

**Rule: every person sees and does only what their role, facility and care relationship allow; every profile statistic is counted from the actions their role permits.** Permissions are always checked on the server, deny by default.

### 11.1 Role catalogue & role-based profile statistics

| Role | Main permissions | Profile statistics (counted from their own signed actions) |
| --- | --- | --- |
| Platform super admin (Opesware) | Tenants, plans, platform settings; no patient data without consent (7.13) | Tenants onboarded, tickets resolved |
| Tenant / facility admin | Users, roles, settings, branding | Users managed, settings changes |
| Medical director | All clinical views in facility, approvals, quality reports | Approvals given, reviews completed |
| Doctor (general) | Consult, order, prescribe, admit, discharge, refer, certify | Consultations, patients seen, prescriptions written, admissions, referrals, certificates issued, average consultation time |
| Specialist / consultant | As doctor, plus specialty forms and procedures | As doctor, plus procedures performed |
| Surgeon / anaesthetist | Theatre booking, operative and anaesthesia records | Operations as primary surgeon, as assistant, anaesthetics given |
| Resident / intern / student | As supervised; orders need co-signature | Cases logged, procedures under supervision, co-signatures pending |
| Nurse | Triage, vitals, MAR, care plans, handover | Patients triaged, vitals recorded, doses administered, handovers completed |
| Midwife | ANC, partograph, delivery, postnatal | ANC visits, deliveries attended, newborns registered |
| Ward manager / matron | Bed board, staff allocation, nursing quality | Bed turnover, incidents reviewed |
| Pharmacist | Verify, dispense, interventions, controlled drugs | Prescriptions dispensed, items dispensed, interventions logged, controlled-drug entries |
| Pharmacy technician | Dispense under supervision, stock | Items dispensed, stock counts |
| Lab scientist / technician | Sample receipt, results, validation, QC | Samples processed, results validated, critical values reported, average turnaround |
| Radiographer / radiologist | Exams, reports | Exams performed, reports signed, turnaround |
| Dentist / optometrist / physiotherapist / nutritionist | Specialty charting and procedures | Patients seen, procedures or sessions completed |
| Receptionist / records officer | Register, book, check in, file tracking | Registrations, appointments booked, check-ins |
| Cashier | Invoices, receipts, deposits, refunds requested | Receipts issued, amount collected, shift balance, voids requested |
| Billing / insurance officer | Claims, pre-authorisations, payer conventions | Claims submitted, approved, rejected, amount recovered |
| Accountant / finance | Ledger, reports, reconciliation | Reconciliations completed |
| Store / procurement officer | Requisitions, POs, receiving, stock | POs raised, goods received, stock counts |
| HR officer | Staff records, rosters, leave, credentials | Staff onboarded, licences verified |
| Social worker / chaplain | Assessments, referrals, visits | Assessments completed, visits made |
| Community health worker | Household visits, referrals (mobile) | Households visited, referrals made |
| Quality / infection control officer | Incidents, audits, surveillance | Incidents reviewed, audits completed |
| Auditor (read-only) | Time-limited read access to chosen modules | None |

### 11.2 RBAC model

- [ ] Permissions defined per module and action: view, create, edit, sign, approve, void, export, print
- [ ] Roles are bundles of permissions; tenants can clone a template role and adjust it, never edit the platform templates
- [ ] Attribute rules on top of roles: facility, department, ward and care relationship (only patients under the user's care)
- [ ] Break-the-glass access to other patients with reason, time limit and automatic review (7.5)
- [ ] Extra permission required for sensitive records: psychotherapy notes, HIV, forensic, genetic, VIP patients
- [ ] Separation of duties: prescriber cannot dispense alone; cashier cannot approve own discount or refund; PO creator cannot approve it
- [ ] Users can hold several roles and switch role without logging out
- [ ] Time-limited access for locums, students, auditors and acting roles, ending automatically
- [ ] Supervised roles: student and intern actions held for co-signature (module 6)
- [ ] Permission matrix viewable and exportable for audit
- [ ] Every role, permission and assignment change audited; quarterly access review per facility
- [ ] Same rules apply on web, mobile, offline and API

### 11.3 Staff account lifecycle

- [ ] Invite by email or SMS; account activation with MFA
- [ ] Staff onboarding checklist: profile, licence check, role, training, signature and stamp
- [ ] Clinical privileges automatically suspended when a licence expires, with warnings at 90, 30 and 7 days
- [ ] Inactive accounts locked after a set period
- [ ] Offboarding removes all access immediately, keeps all records and authorship
- [ ] Password and session policies (timeouts, device limits)

### 11.4 Staff profile information

- [ ] Identity: name, photo, gender, phone, email, staff ID, emergency contact
- [ ] Employment: job title, cadre, departments, facilities, employment type (permanent, contract, locum, volunteer, student), start date
- [ ] Professional council registration and licence number, issuing body, issue and expiry dates, document upload, verification status
- [ ] Specialty and sub-specialty; clinical privileges (procedures allowed)
- [ ] Qualifications and institutions; certifications (BLS, ACLS, DHP certification)
- [ ] Years of experience calculated from first practice date; previous positions
- [ ] Languages spoken
- [ ] CME credits (module 72)
- [ ] Schedule, availability and on-call (module 70)
- [ ] Digital signature and professional stamp for signed documents
- [ ] Consultation fee and telemedicine availability, where applicable
- [ ] Optional public profile for the Opescare directory, with the staff member's consent and only public fields
- [ ] HR-only fields (salary, contracts, disciplinary) visible to HR only

### 11.5 Profile statistics rules

- [ ] Statistics defined per role (11.1) and counted only from actions that role is permitted to perform
- [ ] Counted from signed source records, never typed in, never editable
- [ ] Each action counted once (no double counting across modules or edits)
- [ ] Period and facility filters (today, week, month, year, custom)
- [ ] Every number drills down to the records behind it
- [ ] Visible to the staff member, their supervisor and authorised admins only; never shown to patients
- [ ] Statistics for users with several roles shown per role
- [ ] Rules for using statistics in appraisal or commission (module 70) written and agreed with staff

## Part 12 — Dashboards by role

Each role lands on its own dashboard, showing only data its permissions allow (Part 11). Set each dashboard's status once it is live, matches its widget list and passes the quality rules in 12.2.

### 12.1 Dashboard catalogue

| Dashboard | Audience | Key widgets | Status |
| --- | --- | --- | --- |
| Platform operations | Opesware | Active tenants, plans, MRR, churn, uptime, incidents, sync errors, support backlog | Not audited |
| Organisation executive | Owners, group directors | Revenue, collections, patient volumes, occupancy, top diagnoses, by facility | Not audited |
| Facility director | Medical director, administrator | Today's attendance, admissions, discharges, occupancy, theatre use, revenue, incidents, stock-outs | Not audited |
| My day (doctor) | Doctors, specialists | Today's patients and queue, results to review, co-signatures, tasks, follow-ups due | Not audited |
| Ward / nursing | Nurses, ward managers | Patients by bed, due medications, overdue vitals, NEWS2 alerts, pending discharges | Not audited |
| Bed board | Admissions, ward managers | Every bed: occupied, free, cleaning, reserved, blocked; by ward and gender | Not audited |
| Emergency tracking board | ED staff | Patients by bay, triage level, time waiting, pending results, disposition | Not audited |
| Theatre | Surgeons, theatre nurses | Today's list, status per case, delays, cancellations, PACU | Not audited |
| Maternity | Midwives, obstetricians | Women in labour with partograph alerts, deliveries today, ANC due | Not audited |
| Laboratory | Lab staff | Samples waiting, in progress, overdue, critical values, QC status, analyser status | Not audited |
| Radiology | Radiographers, radiologists | Worklist, unreported exams, turnaround | Not audited |
| Pharmacy & stock | Pharmacists, store | Prescriptions waiting, stock-outs, low stock, expiring items, controlled-drug balance | Not audited |
| Cashier | Cashiers | Shift total by payment method, pending invoices, deposits, voids awaiting approval | Not audited |
| Finance & revenue | Finance, owners | Revenue by department and payer, collections, A/R aging, discounts, budget vs actual | Not audited |
| Insurance & claims | Billing officers | Claims to submit, pending, rejected, amounts outstanding by payer | Not audited |
| Reception & queue | Receptionists | Queue by service point, waiting times, appointments, no-shows | Not audited |
| Workforce | HR, managers | Staff on duty, rosters, licences expiring, leave, overtime | Not audited |
| Quality & infection control | Quality officers | Incidents, HAI rates, hand-hygiene audits, readmissions, mortality | Not audited |
| Public health | Surveillance focal points | Notifiable cases, IDSR status, EPI coverage, programme indicators | Not audited |
| Community health | CHW supervisors | Households visited, referrals, defaulters traced | Not audited |
| My profile | Every staff member | Own role-based statistics (11.1), licence status, CME, schedule | Not audited |
| Patient home | Patients (portal / app) | Next appointment, results, prescriptions, bills, reminders | Not audited |

### 12.2 Dashboard quality rules

- [ ] Each dashboard shows only data the viewer's role, facility and care relationship allow
- [ ] No more than about 8 key figures per screen; detail one click away
- [ ] Every number drills down to the records behind it
- [ ] Period filter and "as of" time on every dashboard; refresh rate stated
- [ ] Metric dictionary: each figure has one definition used on every dashboard and report
- [ ] Targets and thresholds shown; colours follow the clinical colour rules (8.3)
- [ ] Loads in under 3 seconds from read models, never slowing clinical screens (7.0 CQRS)
- [ ] Works on phone, tablet and large screens; wall-display mode for boards
- [ ] Offline shows last-synced data with its time, never blank
- [ ] Designed empty states for new facilities with no data yet
- [ ] Export to PDF and Excel/CSV, respecting permissions and watermark rules (10.5)
- [ ] Users can pin or hide widgets without changing what data they are allowed to see

## Part 13 — Clinical & operational workflows

Each workflow below is listed as the steps it must support, in order. Tick a step when it works end to end in the live platform. A workflow passes only when no patient can get lost between steps and every step shows who is responsible.

### 13.0 Rules for every workflow

- [ ] Every workflow has defined statuses, a responsible role at each step and a timestamp on each change
- [ ] Current status visible to everyone involved; nothing waits silently (overdue steps raise a task or alert)
- [ ] Configurable per facility through the workflow engine (module 91), without code
- [ ] Emergency override: urgent care is never blocked by payment or paperwork; billing catches up afterwards
- [ ] Cancellation, no-show, transfer and reversal paths defined, not only the happy path
- [ ] Works offline at the steps that must continue during an outage
- [ ] Turnaround between steps measured and reported (Part 3)

### 13.1 Outpatient consultation

- [ ] Appointment booked or walk-in arrival
- [ ] Patient found or registered; Opescare Health ID linked; duplicate check
- [ ] Payment or insurance/guarantee check for the consultation, by facility rule
- [ ] Added to the right queue; called by number or name
- [ ] Triage: vitals, chief complaint, urgency level
- [ ] Consultation: history, examination, diagnosis (coded), notes
- [ ] Orders: lab, imaging, procedures, prescriptions; charges created automatically
- [ ] Patient pays for orders (or covered by payer) and is directed to the next service point
- [ ] Results return to the same doctor's inbox and to the open visit
- [ ] Review of results and final plan in the same visit or a return visit
- [ ] Prescription sent to pharmacy; dispensing confirmed
- [ ] Follow-up booked; certificates or referral letters issued if needed
- [ ] Visit closed; summary available to the patient (portal / SMS)

### 13.2 Emergency

- [ ] Arrival by ambulance or walk-in; unidentified patient registration possible
- [ ] Immediate triage with acuity level; placed in a bay on the tracking board
- [ ] Treatment starts before payment; charges captured in the background
- [ ] Resuscitation and code records
- [ ] Rapid orders and results with priority flags
- [ ] Disposition: discharge, admit, theatre, transfer or death, with time recorded

### 13.3 Admission, rooms & beds

- [ ] Decision to admit with reason, ward type and urgency
- [ ] Admission request visible to the bed manager
- [ ] Bed search by ward, room type, gender, isolation need and price category
- [ ] Bed reserved, then assigned; patient wristband printed
- [ ] Deposit taken or insurer / employer guarantee recorded, by facility rule
- [ ] Attending physician and care team assigned (13.4)
- [ ] Nursing admission assessment, risk scores and care plan
- [ ] Admission orders and medication chart; eMAR active
- [ ] Daily ward rounds recorded; progress notes and orders updated
- [ ] Daily bed and service charges posted automatically
- [ ] Transfers between beds, wards, ICU or facilities, with handover and history kept
- [ ] Discharge decision, discharge summary and discharge medications
- [ ] Bill finalised, payer share and patient share settled; exit pass issued
- [ ] Bed set to cleaning, then available; turnaround time recorded
- [ ] Bed states defined and used everywhere: available, reserved, occupied, cleaning, blocked for maintenance, isolation
- [ ] Room and bed types with tariffs (general ward, semi-private, private, VIP, ICU, isolation, cot, incubator)
- [ ] Full bed history: who occupied which bed, when (needed for infection tracing)

### 13.4 Attending physician & care team

- [ ] Every admitted patient has one attending physician of record at all times
- [ ] Care team visible on the patient banner: attending, consultants, assigned nurse per shift
- [ ] Handover of attending (shift, weekend, leave) recorded with time and acceptance
- [ ] Consultation requests to other specialties tracked from request to response
- [ ] On-call doctor found automatically for alerts and night calls
- [ ] Each doctor's patient list built from their attending and consulting assignments
- [ ] Student and intern entries co-signed by the supervising doctor

### 13.5 Surgery

- [ ] Decision for surgery and booking in the theatre schedule
- [ ] Pre-operative assessment, consent, anaesthesia review, tests
- [ ] Pre-op checklist and site marking on the day
- [ ] WHO surgical safety checklist: sign-in, time-out, sign-out
- [ ] Anaesthesia record, operative notes, counts, implants used
- [ ] Recovery (PACU) and transfer to ward or discharge (day surgery)
- [ ] Theatre consumables and fees charged automatically

### 13.6 Maternity

- [ ] ANC registration and visits with risk flags
- [ ] Admission in labour; partograph with alert and action lines
- [ ] Delivery record; newborn registered and linked to the mother
- [ ] Postnatal care for mother and baby; birth notification issued
- [ ] Referral or transfer for complications

### 13.7 Laboratory

- [ ] Order received with clinical details and priority
- [ ] Sample collected and barcode-labelled; collection time recorded
- [ ] Sample received or rejected in the lab, with reason
- [ ] Analysis on analyser or manually; QC passed
- [ ] Result validated by an authorised scientist
- [ ] Critical values phoned or alerted to the clinician and acknowledgement recorded
- [ ] Result published to the chart, the doctor's inbox and the patient portal (when released)

### 13.8 Imaging

- [ ] Request with clinical details; safety screening (pregnancy, contrast, MRI)
- [ ] Exam scheduled and performed; images stored in PACS
- [ ] Report written and signed; critical findings communicated
- [ ] Images and report viewable from the chart

### 13.9 Pharmacy

- [ ] Prescription received electronically (outpatient) or from the medication chart (inpatient)
- [ ] Pharmacist verification: interactions, allergies, doses, stock
- [ ] Payment or payer approval checked
- [ ] Dispensed with batch and expiry recorded; labels printed; counselling noted
- [ ] Stock updated; low stock and expiry alerts raised
- [ ] Returns, substitutions and controlled-drug register entries handled

### 13.10 Billing & payment

- [ ] Charges captured automatically from every service step
- [ ] Payer split applied (patient, insurer, mutuelle, employer, charity)
- [ ] Invoice, receipt and deposit handling; mobile money and card payments
- [ ] Discounts and waivers through approval rules
- [ ] Claims prepared and submitted; rejections handled
- [ ] Cashier shift closed and reconciled

### 13.11 Referral

- [ ] Referral created with reason, urgency and summary
- [ ] Sent to the receiving facility through the platform where possible
- [ ] Receiving facility accepts and books
- [ ] Counter-referral (feedback) returned to the sending facility

### 13.12 Death

- [ ] Death recorded with time and certifying doctor
- [ ] Cause-of-death certificate (MCCD) issued
- [ ] Mortuary admission, storage and release to family
- [ ] Notifications: birth and death registry, maternal or perinatal review where applicable
- [ ] Open orders, appointments and reminders cancelled automatically

### 13.13 Telehealth

- [ ] Booking and payment for a virtual visit
- [ ] Consent and identity check; virtual waiting room
- [ ] Video consultation with charting; e-prescription to a registered pharmacy
- [ ] Visit summary and follow-up

## Part 14 — Pricing & subscription

**Current SaaS prices: 4,827, 28,790 and 93,710 per month (taken as XAF).** The plan names, what each includes and the billing unit are still to be defined; the table below is the template to complete. Agreed pricing rules: Opescare network access is always free and every Opescare feature is free for the first year; the EMR is a separate paid system; deployment and equipment are not included in licence prices and are offered as a separate service by OPES or HEKATE Systems; volume discounts apply when a customer states how many facilities they want.

### 14.1 Plan definition

|  | Plan 1 | Plan 2 | Plan 3 |
| --- | --- | --- | --- |
| Monthly price (XAF) | 4,827 | 28,790 | 93,710 |
| 12 months at monthly price (XAF) | 57,924 | 345,480 | 1,124,520 |
| Plan name | To define | To define | To define |
| Target customer | To define (e.g. pharmacy, small clinic) | To define (e.g. clinic, health centre) | To define (e.g. hospital) |
| Billing unit | Per facility / per user / per bed — to define | To define | To define |
| Modules included (Part 1 numbers) | To define | To define | To define |
| Limits (users, facilities, beds, storage, SMS) | To define | To define | To define |
| Support hours and SLA | To define | To define | To define |
| Hosting tier (7.14) | Pooled | Pooled | Pooled, dedicated as add-on |

### 14.2 Pricing decisions

- [ ] Plan names and target customers agreed
- [ ] Billing unit chosen (per facility, per user, per bed, or a base fee plus per-user)
- [ ] Modules per plan mapped to Part 1 module numbers and enforced as entitlements (module 85)
- [ ] Limits per plan and the price for going over them (extra users, SMS credits, storage, facilities)
- [ ] Whether prices include VAT decided and shown clearly (confirm the current Cameroon VAT rate with the accountant)
- [ ] Odd amounts (4,827 / 28,790 / 93,710) confirmed as intentional, or rounded for easier selling and invoicing
- [ ] Annual prepayment option and its discount
- [ ] Volume discount table for multi-facility customers
- [ ] Opescare free-first-year rule implemented and clearly separated from the paid EMR subscription
- [ ] Separate price list for deployment, equipment, data migration, on-site training and custom work (OPES or HEKATE)
- [ ] Add-ons priced: telemedicine, AI scribe, extra SMS bundles, dedicated database, in-country hosting, premium 24/7 support
- [ ] Special pricing rules for public, faith-based and NGO facilities, if any
- [ ] Unit economics checked per plan: hosting, SMS, support and payment fees per tenant stay below the price (especially for the 4,827 plan)
- [ ] Price-change policy: notice period and whether existing customers keep their price
- [ ] Trial or free tier rules, if offered

### 14.3 Subscription billing in the platform

- [ ] Plan catalogue and prices managed in the control plane, never hard-coded
- [ ] Entitlements and limits checked on the server (7.13)
- [ ] Upgrade and downgrade at any time with prorated charges
- [ ] Tenant invoices with Opesware legal details, NIU, VAT and sequential numbering
- [ ] Payment by MTN Mobile Money, Orange Money, bank transfer and card, matched automatically
- [ ] Renewal reminders at 7, 3 and 1 day before due date by SMS, WhatsApp and email
- [ ] Grace period, then read-only mode for unpaid accounts
- [ ] Suspension never blocks emergency care or access to existing patient records
- [ ] Instant reactivation on payment
- [ ] Cancellation with full data export (7.13) and the agreed retention period
- [ ] Refund policy written and applied consistently
- [ ] Usage and billing page in the tenant admin console
- [ ] Partner and Health ID registration commissions calculated and paid from the same system
- [ ] MRR, churn and collections on the platform operations dashboard (Part 12)
- [ ] Tax reports for Opesware's own filings

## Part 15 — Landing page

**Goal: a hospital owner, clinic manager or pharmacist understands in under 10 seconds what the platform does for them, trusts it, and books a demo or signs up.** The landing page follows the same design system (Part 8) and visual audit (8.11) as the platform.

### 15.1 Content & structure (top to bottom)

- [ ] Hero: one clear sentence on what the platform does and for whom, one primary action (book a demo or start), one secondary action
- [ ] Real product screenshots or short video using synthetic data only, never real patients
- [ ] Who it is for: hospitals, clinics, health centres, pharmacies, laboratories, imaging centres, each with its own short section or page
- [ ] Key modules and benefits in plain language, not a list of 100 modules
- [ ] Opescare network and Health ID explained, with the free-access rules (Part 14)
- [ ] How onboarding works in 3–4 steps (Part 10)
- [ ] Offline and mobile working highlighted, with app store links
- [ ] Security and data protection: where data is hosted, backups, encryption, access control (7.14)
- [ ] Pricing section matching Part 14 exactly, with VAT shown and what is not included (deployment, equipment)
- [ ] Customer and partner logos and testimonials used only with written permission; every number shown is real and verifiable
- [ ] Training and certification section (DHP, Hands-On Learning) linking to its own page
- [ ] FAQ (FR/EN): data ownership, offline, migration from another system, payment methods, support hours
- [ ] Contact: phone, WhatsApp, email, office address, map
- [ ] Footer: terms, privacy policy, cookie policy, company legal details, status page link

### 15.2 Conversion

- [ ] Short demo form (name, facility, type, phone, city) with clear consent text
- [ ] WhatsApp click-to-chat on every page
- [ ] Sign-up leads straight into the onboarding wizard (10.1)
- [ ] Leads saved to the CRM and followed up by SMS/WhatsApp and email within one working day
- [ ] Thank-you page that says what happens next
- [ ] One clear call to action per section, same wording throughout

### 15.3 Design, speed & devices

- [ ] Same colours, fonts, icons and spacing as the platform (Part 8); passes the visual audit (8.11)
- [ ] Mobile-first: most visitors arrive on phones
- [ ] Main content visible in under 2.5 seconds on a mid-range phone over 4G; page weight kept small
- [ ] Images in modern compressed formats, sized for each screen, loaded lazily
- [ ] French and English versions with a visible switch
- [ ] WCAG 2.2 AA accessibility

### 15.4 Search & sharing

- [ ] Page titles and descriptions in French and English for each page
- [ ] Search terms used by Cameroonian buyers (e.g. "logiciel de gestion hospitalière Cameroun", "hospital software Cameroon")
- [ ] Structured data for the organisation and software product
- [ ] Sitemap, robots file, clean URLs, language tags (hreflang)
- [ ] Social sharing image and text for WhatsApp, Facebook and LinkedIn
- [ ] Google Business Profile for the Douala office
- [ ] Privacy-respecting analytics with conversion tracking

### 15.5 Trust, legal & technical

- [ ] HTTPS everywhere; security headers set
- [ ] Cookie consent where tracking is used
- [ ] Forms collect contact details only, never medical information
- [ ] Spam protection on forms
- [ ] Hosted separately from the clinical platform so a marketing-site problem never affects hospitals
- [ ] Uptime monitoring and alerts
- [ ] Email sending domain set up with SPF, DKIM and DMARC (9.9)
- [ ] Content reviewed and updated at least every quarter (prices, features, screenshots)

## Part 16 — Module flow audit

**Every one of the 100 modules has one main flow, from the event that starts it to the state that ends it, and hands its result to named modules.** Walk each flow end to end in the live platform with a real user of that role, then set its status. Clinical flows that cross many modules are detailed step by step in Part 13.

### 16.0 What every module flow must have

- [ ] A clear start trigger and a clear end state
- [ ] Defined statuses with a timestamp and responsible role at each step
- [ ] Permission checked at every step (Part 11)
- [ ] Hand-offs to other modules through APIs or events (7.0), never by re-typing data
- [ ] Cancel, reject, error and undo paths, not only the happy path
- [ ] Notifications to the next person at each hand-off
- [ ] Audit log of every action
- [ ] Works offline where the flow must continue during outages
- [ ] Time between steps measured
- [ ] An automated end-to-end test of the main flow
- [ ] A one-page flow diagram in the user guide

### Domains A–E: access, outpatient, orders, diagnostics, inpatient

| # | Module | Main flow (start → end) | Hands off to | Status |
| --- | --- | --- | --- | --- |
| 1 | Master Patient Index & Registration | Patient arrives → search by name, phone, Health ID or biometrics → match or create → duplicate check → capture ID, photo, insurance → print card or wristband → patient active | 2, 3, 51 | Not audited |
| 2 | Scheduling & Appointments | Request (desk, phone, portal) → choose service, provider, slot → confirm → reminders → check-in, or no-show → reschedule or cancel | 3, 48, 92 | Not audited |
| 3 | Queue & Patient Flow | Check-in → ticket → queue per service point → called → served → routed to next point → exit; waits logged | 5, 53 | Not audited |
| 4 | Consent & e-Signature | Order or procedure needs consent → form shown (FR/EN) → explained → signed by patient, guardian, witness → version stored → withdrawal possible | 22, 78, 81 | Not audited |
| 5 | Clinical Documentation | Encounter opened → history and exam → coded diagnoses → plan → note signed → later changes only as addenda | 8, 51, 54 | Not audited |
| 6 | Clinician Workspace & Inbox | Item arrives (result, co-signature, task, message) → prioritised → acknowledged and acted on → closed; overdue items escalate | 5, 8, 74 | Not audited |
| 7 | Referral & Care Coordination | Referral created → facility or specialist chosen → sent → accepted and booked → patient seen → counter-referral returned → closed | 2, 86 | Not audited |
| 100 | Clinical Photography & Media | Consent checked → photo or video captured in app → tagged to body site and encounter → encrypted upload → viewed and compared in chart → access logged | 4, 35 | Not audited |
| 8 | CPOE | Order or order set chosen → CDS checks → signed (co-signed if needed) → routed to lab, imaging, pharmacy or procedure → status tracked → completed → charged | 10, 12, 14, 16, 51 | Not audited |
| 9 | E-Prescribing & Medication Management | Prescribe → interaction and allergy checks → internal or external pharmacy chosen → sent → dispensing confirmed → refills and renewals → reconciliation at admission and discharge | 16, 46 | Not audited |
| 10 | Clinical Decision Support | Trigger (order, result, vitals) → rule evaluated → alert ranked by severity → accepted or overridden with reason → logged | 8, 19 | Not audited |
| 11 | Clinical Pharmacy & Medication Safety | Order arrives → pharmacist verifies → intervene or approve → high-alert double-check → compounding record → released | 16, 19 | Not audited |
| 12 | Laboratory (LIS) | Order → sample collected and labelled → received or rejected → analysed with QC → validated → critical value alerted → published → charged | 6, 46, 51 | Not audited |
| 13 | Anatomic Pathology | Specimen received → grossing → blocks and slides → microscopy → report signed → archived | 6, 28 | Not audited |
| 14 | Radiology & PACS | Request → safety screening → scheduled → performed → images to PACS → reported → critical finding alerted → published | 6, 51 | Not audited |
| 15 | Procedure & Functional Diagnostics | Order → test on device (ECG, echo, endoscopy, EEG, spirometry) → data imported → interpreted → report signed | 6, 51 | Not audited |
| 16 | Pharmacy Management | Prescription → verified → payment checked → dispensed with batch and expiry → labelled and counselled → stock updated → reorder alert | 51, 58 | Not audited |
| 17 | Blood Bank & Transfusion | Donor registered → screened → collected → tested and processed → stored in cold chain → request → cross-match → issued → transfusion monitored → reaction reported | 19, 76 | Not audited |
| 18 | ADT & Bed Management | Decision to admit → bed assigned → admitted → transfers → discharge → bill clearance → bed to cleaning (13.3) | 19, 51, 61 | Not audited |
| 19 | Nursing Station & eMAR | Shift start → handover → patient list → due medicines scanned and given → vitals and NEWS2 → care plan updated → handover | 10, 74 | Not audited |
| 20 | Emergency Department | Arrival → triage → bay → treatment and orders → disposition (13.2) | 18, 22 | Not audited |
| 21 | Critical Care & Tele-ICU | ICU admission → devices connected → hourly flow sheet → scores → escalation or tele-ICU review → step-down, transfer or death | 18, 19 | Not audited |
| 22 | Operating Theatre & Surgery | Booking → pre-op → safety checklist → operation and anaesthesia records → PACU → ward or home (13.5) | 18, 51, 60 | Not audited |
| 23 | Maternity | ANC → labour admission → partograph → delivery → newborn linked → postnatal care (13.6) | 1, 24 | Not audited |
| 24 | Paediatrics, Neonatology & NICU | Newborn registered and linked to mother → assessment → NICU admission if needed → growth and immunisation → discharge | 43, 18 | Not audited |

### Domains F–H: specialties, public health, engagement

| # | Module | Main flow (start → end) | Hands off to | Status |
| --- | --- | --- | --- | --- |
| 25 | Dental & Oral Health | Booking → odontogram and periodontal chart → phased treatment plan with quote → procedures per tooth → lab work order → recall | 51, 2 | Not audited |
| 26 | Ophthalmology & Optometry | Visual acuity → refraction and IOP → slit-lamp and imaging → diagnosis → spectacle prescription or surgery → follow-up | 22, 51 | Not audited |
| 27 | ENT & Audiology | Assessment → audiogram or endoscopy → diagnosis → treatment or hearing-aid fitting → follow-up | 15, 51 | Not audited |
| 28 | Oncology & Radiation Oncology | Pathology-confirmed diagnosis → staging → tumour board → regimen chosen → cycles scheduled → pre-cycle checks and BSA dose → administered → toxicity graded → response reviewed; radiotherapy plan → daily fractions | 13, 16, 51 | Not audited |
| 29 | Nephrology, Urology & Dialysis | Session booked → pre-weight and vitals → machine settings → session flow sheet → post-weight → next session; access site logged | 2, 51 | Not audited |
| 30 | Cardiology, Pulmonology & Anticoagulation | Enrolled in clinic → INR, BP or spirometry measured → dose adjusted → next visit booked | 9, 2 | Not audited |
| 31 | Neurology, Sleep & Genetics | Referral → assessment and scales → test (EEG, sleep study, sequencing with consent) → report → counselling → plan | 15, 4 | Not audited |
| 32 | Behavioural Health & Psychiatry | Intake → rating scales → diagnosis → therapy plan → sessions with restricted notes → risk review → discharge | 9, 80 | Not audited |
| 33 | Rehabilitation & Prosthetics | Referral → assessment (ROM, FIM) → goals → session package → progress → discharge; prosthesis measured → fitted → delivered | 51, 2 | Not audited |
| 34 | Clinical Nutrition | Screening (MUST) → assessment → diet or TPN order → kitchen or pharmacy → weight monitored | 62, 16 | Not audited |
| 35 | Dermatology, Burns & Wound Care | Assessment and body map → photos → treatment and dressing plan → dressing changes → healing tracked | 100, 19 | Not audited |
| 36 | Fertility & IVF | Couple registered → work-up → stimulation and monitoring → retrieval → lab fertilisation and grading → transfer or cryostorage → pregnancy test → outcome | 12, 51 | Not audited |
| 37 | Sports, Pain & Integrative Medicine | Assessment and scores → plan → sessions or agreements → review | 9, 51 | Not audited |
| 38 | Transplant Management | Referral → donor and recipient work-up → compatibility → waiting list → transplant → immunosuppression follow-up | 22, 12 | Not audited |
| 39 | Home Health, Palliative & Hospice | Referral → care plan → visits scheduled and routed → GPS check-in → tasks done → family sign-off → review or bereavement follow-up | 51, 88 | Not audited |
| 40 | Occupational Health | Employer request → examination → fitness certificate → periodic screening → injury claim if needed | 93, 52 | Not audited |
| 41 | Forensic Medicine | Police or court request → consent → examination and samples with chain of custody → report signed → released through ROI | 12, 78 | Not audited |
| 96 | Long-Term Care | Resident admitted → assessment → care plan → daily ADL charting → periodic review → family updates → monthly billing | 19, 51 | Not audited |
| 97 | School Health | Students enrolled → screening → clinic visits → referrals → parent notified → summary report | 7, 92 | Not audited |
| 98 | Correctional Health | Intake screening → sick call → treatment → supervised medication → clearance for transfer or court | 9, 93 | Not audited |
| 42 | Vertical Disease Programmes | Test and diagnose → enrol → treatment start → follow-up visits → adherence and defaulter tracing → outcome → programme report | 44, 86 | Not audited |
| 43 | Immunisation & Cold Chain | Child registered → schedule generated → vaccine given with batch → next due date → defaulter SMS or CHW visit → coverage report; stock and fridge temperatures logged | 44, 92, 86 | Not audited |
| 44 | Community Health Worker | Household registered offline → visit → screen, treat or refer → sync → facility receives referral → feedback to CHW | 7, 88 | Not audited |
| 45 | Disease Surveillance & Outbreak | Case diagnosed → notifiable rule triggers → case form → line list → weekly IDSR → outbreak alert → contact tracing | 86, 92 | Not audited |
| 46 | Patient Portal & App | Sign-up and Health ID link → identity verified → view records, book, pay, message → notifications | 2, 53, 92 | Not audited |
| 47 | Telehealth & RPM | Booking and payment → consent → virtual waiting room → video visit with charting → e-prescription → summary; RPM reading → threshold alert → response | 9, 5 | Not audited |
| 48 | Patient CRM | Campaign or reminder defined → audience selected → sent → responses tracked → survey and NPS | 92 | Not audited |
| 49 | Contact Centre & Tele-Triage | Call received → caller identified → triage protocol → advise, book or escalate → callback → logged | 2, 20 | Not audited |

### Domains I–L: finance, operations, workforce, governance

| # | Module | Main flow (start → end) | Hands off to | Status |
| --- | --- | --- | --- | --- |
| 50 | Tariffs, Price Lists & Packages | Price created or changed → approved → effective date set → applied to new charges only → history kept | 51, 52 | Not audited |
| 51 | Billing & Revenue Cycle | Service delivered → charge captured → payer split → invoice → payment or claim → closed | 52, 53, 55 | Not audited |
| 52 | Insurance & Claims | Eligibility checked → pre-authorisation → service → claim built and checked → submitted → response → paid or appealed → reconciled | 55, 82 | Not audited |
| 53 | Cashier, POS & Payments | Shift opened with float → payments taken → receipts → refunds and voids by approval → shift closed → reconciled → bank deposit | 55 | Not audited |
| 54 | Clinical Coding & CDI | Encounter closed → coder queue → coded or physician queried → validated → billed or claimed | 51, 52 | Not audited |
| 55 | General Ledger & Accounting | Transactions from billing, stock and payroll → journal entries → reconciled → period closed → SYSCOHADA statements | 82 | Not audited |
| 56 | Budgeting, Treasury & Fixed Assets | Budget set → actuals tracked → variance reviewed; asset bought → registered → depreciated → disposed | 55, 59 | Not audited |
| 57 | Charity, Donor & Grants | Application → means assessment → approval → cover applied to bill → grant use reported | 51, 82 | Not audited |
| 58 | Inventory & Procurement | Requisition → approval → quotes → PO → goods received → stored → issued or transferred → counted → reorder | 16, 55 | Not audited |
| 59 | Biomedical Equipment | Equipment registered → maintenance schedule → maintenance done → breakdown ticket → repaired → back in service | 56, 69 | Not audited |
| 60 | Central Sterile Supply | Used tray returned → cleaned → packed → sterilised with cycle and indicator → stored → issued to theatre → traced to patient | 22, 75 | Not audited |
| 61 | Housekeeping | Request (discharge, spill, terminal clean) → assigned → cleaned → inspected → bed or room available | 18 | Not audited |
| 62 | Dietary & Food Services | Diet order → meal plan → production → delivered to bed → intake noted | 34, 19 | Not audited |
| 63 | Linen & Laundry | Soiled linen collected → counted → washed → returned → stock updated | 58 | Not audited |
| 64 | Medical Waste | Segregated at source → collected and weighed → stored → disposed or incinerated → manifest signed | 69, 82 | Not audited |
| 65 | Mortuary | Body received and tagged → stored → autopsy if needed → release verified → handed to family | 68, 93 | Not audited |
| 66 | Porter & Patient Transport | Request → dispatched → picked up → delivered → completed with times | 18, 12 | Not audited |
| 67 | Ambulance & Fleet | Call → nearest unit dispatched → GPS tracking → ePCR on scene → transport → handover at ED | 20 | Not audited |
| 68 | Visitor, Security & Parking | Visitor registers → pass issued → ward access checked → exit; incidents logged; mortuary release verified at exit | 76 | Not audited |
| 69 | Facility & Emergency Preparedness | Utility checks scheduled → readings recorded → out-of-range alert → drill planned → drill done → report | 76, 95 | Not audited |
| 70 | HR, Credentialing & Rostering | Hire → credentials checked → privileges granted → rostered → attendance → leave → exit and access removed | 71, 87 | Not audited |
| 71 | Payroll & Benefits | Attendance and allowances → payroll run → approved → payslips → payments → CNPS declaration | 55 | Not audited |
| 72 | Staff Learning & Certification | Course assigned → completed → assessed → certificate and CME → renewal due | 70 | Not audited |
| 73 | Academic & Medical Education | Rotation scheduled → student activity logged → supervisor co-signs → evaluation | 6, 72 | Not audited |
| 74 | Secure Clinical Communication | Message or page sent → delivered → acknowledged → escalated if not acknowledged | 6 | Not audited |
| 75 | Infection Prevention & Control | Infection identified → case confirmed → isolation alert → contacts traced through bed history → reported → bundle audits | 18, 45 | Not audited |
| 76 | Incident, Risk & Quality | Incident reported (anonymous allowed) → severity triaged → investigated (RCA) → actions (CAPA) → closed → lessons shared | 77 | Not audited |
| 77 | Committees & Policies | Draft → review → approved → published → staff read-receipts → review date | 72 | Not audited |
| 78 | Medical-Legal & ROI | Request → identity and authority checked → approved → redacted → released with watermark → fee → logged | 93, 51 | Not audited |
| 79 | Health Information Management | Chart requested → tracked out and in → scanned and indexed → completeness audit → retention → destruction certificate | 93 | Not audited |
| 80 | Patient Relations & Social Work | Complaint received → acknowledged → investigated → response → closed; social work referral → assessment → plan | 76, 57 | Not audited |
| 99 | Pharmacovigilance & Device Vigilance | Event reported from any module → assessed → causality → submitted to authority → recall or safety notice tracked | 16, 59, 86 | Not audited |

### Domains M–O: research, data, platform

| # | Module | Main flow (start → end) | Hands off to | Status |
| --- | --- | --- | --- | --- |
| 81 | Clinical Trials & Research | Protocol approved by ethics → patients screened → consented → randomised → study visits → adverse events reported → de-identified export | 4, 99 | Not audited |
| 82 | Analytics, BI & Population Health | Data from read models → dashboards → drill-down → export | Part 12 | Not audited |
| 83 | Data Warehouse & Master Data | Load (streaming or nightly) → quality checks → master lists updated → available to reports | 82 | Not audited |
| 84 | AI Services | Input → model → suggestion shown with confidence → human accepts, edits or rejects → logged → monitored for drift | 5, 54 | Not audited |
| 85 | Tenant Administration & Subscription | Sign-up → verified → plan chosen → tenant provisioned → configured → go-live → renewals → offboarding | Part 10, Part 14 | Not audited |
| 86 | Interoperability & API Gateway | Message or API call in → validated → codes mapped → processed → acknowledged; failures to error queue with retry | 90 | Not audited |
| 87 | Security, Privacy & Compliance | Login → MFA → token issued → permission checked on each request → audit logged → session expiry | All | Not audited |
| 88 | Offline Sync & Edge | Work offline → local queue → reconnect → changes pushed and pulled → conflicts resolved → confirmed | All | Not audited |
| 89 | Developer Marketplace & White-Label | Developer registers → sandbox → app reviewed → published → tenant installs with chosen scopes → access revocable | 86, 87 | Not audited |
| 90 | Terminology Service | Code set released → loaded → mapped → validated → new version published | 5, 54, 86 | Not audited |
| 91 | Form Builder & Workflow Engine | Form or workflow drafted → tested → approved → published as a version → used → retired (records keep their version) | All | Not audited |
| 92 | Notification & Messaging | Event → template in patient's language → sent by channel → delivery status → retry or fallback channel | 46, 48 | Not audited |
| 93 | Document, Print & Verification | Generated from template → branding, watermark and QR added → signed → printed or sent → verified by QR scan | Part 10 | Not audited |
| 94 | Localisation & Regional Compliance | Text keys → French and English reviewed → country rule pack applied per tenant | All | Not audited |
| 95 | Observability, Backup & DR | Alert → on-call → incident → resolved → review; backup → verified → restore drill | 7.15 | Not audited |

## Part 17 — Navigation by user type: sidebar, quick actions, quick views

**Each user sees a sidebar, quick actions and quick views built from their role and daily work, so their five most common tasks are never more than three clicks away.** The sidebar is generated from permissions (Part 11): an item appears only if the user may use it. Quick views are small live panels; full dashboards are in Part 12.

### 17.1 Navigation rules

- [ ] Sidebar built from the user's permissions; no dead links, no "access denied" pages reached from the menu
- [ ] Items ordered by how often that role uses them; at most 8–10 top-level items, grouped and collapsible
- [ ] Icon plus text label on every item; collapsed state remembered
- [ ] Badge counts (inbox, due medicines, queue) accurate, updated live, hidden at zero
- [ ] Current page highlighted; breadcrumbs on deeper pages
- [ ] Role switcher for users with several roles; facility switcher for multi-facility users
- [ ] Global search (patients, screens, actions) and keyboard shortcut available everywhere
- [ ] At most 5 quick actions per role, configurable by the facility admin
- [ ] At most 4–6 quick views per role; each number drills down
- [ ] Phones: bottom bar with the role's top 4–5 items plus "More"
- [ ] Users may pin, reorder or hide items, but never gain access by doing so
- [ ] Same structure on web, desktop and mobile; French and English labels
- [ ] Tested with real users of each role: top 5 tasks completed in 3 clicks or fewer

### 17.2 Navigation by role

| Role | Sidebar (top to bottom) | Quick actions | Quick views | Status |
| --- | --- | --- | --- | --- |
| Platform super admin | Overview, Tenants, Plans & billing, Feature flags, Releases, Support, Monitoring, Audit logs, Settings | Create tenant, Toggle feature, Open incident | Uptime, MRR, open tickets, failing syncs | Not audited |
| Tenant / facility admin | Dashboard, Facilities, Staff & roles, Services & tariffs, Forms & workflows, Branding & documents, Integrations, Subscription, Audit log, Settings | Invite staff, Add ward or bed, Edit tariff | Active users, licences expiring, onboarding progress, subscription status | Not audited |
| Medical director | Dashboard, Patients, Approvals, Clinical quality, Incidents, Staff, Committees, Reports | Approve request, Review incident | Occupancy, mortality, open incidents, pending approvals | Not audited |
| Doctor | My day, My patients & queue, Patient search, Inbox, Appointments, Admitted patients, Referrals, Telehealth, My profile | Start consultation, Prescribe, Order lab or imaging, Admit, Refer or certify | Next patient, results to review (abnormal first), today's appointments, follow-ups due | Not audited |
| Specialist | As doctor, plus the specialty module (e.g. dental chart, eye exam, dialysis) | As doctor, plus the main specialty form | As doctor, plus specialty worklist | Not audited |
| Surgeon / anaesthetist | Theatre list, My patients, Pre-op, Post-op, Inbox, My profile | Book theatre, Write operative note, Anaesthesia record | Today's cases and status, delays | Not audited |
| Ward nurse | Ward board, My patients, Medicines due, Observations, Tasks, Handover, Admissions & discharges | Record vitals, Give medicine (scan), Write handover, Raise alert | Due and overdue medicines, high NEWS2 scores, pending admissions | Not audited |
| Triage nurse | Triage queue, Patient search, Vitals | Start triage, Register patient | Patients waiting, longest wait | Not audited |
| Midwife | Labour ward, ANC, Deliveries, Postnatal, Newborns | Open partograph, Record delivery, Register newborn | Women in labour with alerts, ANC due today | Not audited |
| Emergency staff | Tracking board, Triage, My patients, Results, Resuscitation | Register unknown patient, Code blue record, Admit | Bays occupied, waiting times, pending results | Not audited |
| Pharmacist | Prescription queue, Dispensing, Verification, Stock, Controlled drugs, Returns, Reports | Dispense next, Record intervention, Receive stock | Prescriptions waiting, stock-outs, items expiring in 90 days | Not audited |
| Lab scientist | Sample reception, Worklist, Validation, Critical values, QC, Reagents, Reports | Receive sample, Enter results, Validate | Overdue samples, unacknowledged critical values, QC failures | Not audited |
| Radiographer / radiologist | Worklist, Schedule, Reporting, Image viewer | Start exam, Write report | Unreported exams, today's schedule | Not audited |
| Receptionist | Registration, Patient search, Appointments, Queue, Check-in, Record requests | Register patient, Book appointment, Check in, Print card | Today's appointments, queue lengths, no-shows | Not audited |
| Cashier | Payments, Pending invoices, Deposits, Receipts, Refund & void requests, My shift | Take payment, Print receipt, Close shift | Shift total by method, bills waiting | Not audited |
| Billing / insurance officer | Claims, Pre-authorisations, Payers & conventions, Rejections, Reports | Submit claim batch, Request pre-authorisation | Claims to submit, rejected, outstanding by payer | Not audited |
| Accountant | Ledger, Journals, Reconciliation, Budgets, Assets, Reports | Post journal, Reconcile account | Cash position, receivables | Not audited |
| Store / procurement | Requisitions, Purchase orders, Receiving, Stock, Suppliers, Stock counts | Create PO, Receive goods | Low stock, approvals pending | Not audited |
| HR officer | Staff, Credentials, Rosters, Leave, Payroll, Training | Add staff, Approve leave | Licences expiring, staff on duty today | Not audited |
| Quality / infection control | Incidents, Audits, Infections, Committees, Policies | Log incident, Start audit | Open incidents by severity, infection alerts | Not audited |
| Community health worker (mobile) | Households, Visits today, Referrals, Sync | New household, Record visit, Refer | Visits due, unsynced records | Not audited |
| Patient (app / portal) | Home, Appointments, Records, Prescriptions, Payments, Messages, Health ID | Book, Pay, Message care team | Next appointment, new results, amount due | Not audited |

### 17.3 Inside a patient record

- [ ] Patient banner always on top: name, photo, two identifiers, age and sex, allergies, alerts, attending doctor, location
- [ ] Same patient tabs for every role, filtered by permission: Summary, Notes, Orders, Results, Medicines, Vitals, Documents, Billing, Timeline
- [ ] Each role opens on the tab it uses most (doctor: Summary; nurse: Medicines; cashier: Billing)
- [ ] Quick actions inside the record follow the role (17.2)
- [ ] Closing or switching patient is always one click, with the new banner shown clearly
