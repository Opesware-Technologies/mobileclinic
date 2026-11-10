# Mobileclinic — Architectural Blueprint & Technical Specifications
**Platform by Opes Health Systems**

A comprehensive, API-First, field-resilient healthcare platform designed for mobile clinic vans, outreach missions, and rural medical teams. It provides dedicated role dashboards for doctors, nurses, and patients, trilingual capability (English, French, Spanish), structured pre-consultation intake, rapid lab tests, pharmacy inventory automation, scheduled follow-up tracking, printable clinical slips, and **100% offline embedded SQL database capability** with cloud PostgreSQL synchronization.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> ### Offline SQL Database Architecture (Answers Your Question Directly)
> **Yes, absolutely!** To guarantee that clinicians can perform consultations, write prescriptions, and run inventory deep in rural areas with **zero internet**, we implement an **Embedded Offline SQL Architecture**:
> 1. **In-Browser SQLite via WebAssembly (Wasm)**:
>    - Standard SQL relational database engine executing directly inside the clinician's browser runtime.
>    - Full relational SQL capabilities: `CREATE TABLE`, `INSERT`, `UPDATE`, `JOIN`, foreign keys, and ACID transactions running locally on the tablet or laptop with no network calls.
>    - Data is persistently saved to local persistent storage (Origin Private File System / OPFS & IndexedDB) so browser refreshes, battery shutdowns, or system restarts never lose data.
> 2. **Offline-to-Online Bi-Directional SQL Sync Engine**:
>    - Operates in **Offline-First Mode**: All clinical writes (patient intake, triage vitals, doctor notes, dispensed pills, follow-up dates) commit immediately to the local offline SQLite database.
>    - Records an append-only transaction sync log (`sync_log` table with timestamps and UUIDs).
>    - When cellular/Wi-Fi connection is detected (or when the van returns to base), the sync engine pushes local transactions to the central **PostgreSQL** server and pulls down updates.
> 3. **Raw SQL Field Export (.sql & .json)**:
>    - Clinicians can click **"Export SQL Backup"** at any moment in the field to download a standard `.sql` schema & data dump file directly onto a USB drive for air-gapped data transfers.
> 4. **Mobile Van Local Server Option (Spring Boot + Embedded SQLite/H2)**:
>    - If the mobile van carries a small mini-PC or laptop acting as a local Wi-Fi hotspot for multiple tablets, Spring Boot runs natively with **embedded SQLite** or **H2 in PostgreSQL mode**, giving the entire team a local multi-device SQL network with zero external internet required.

---

## 1. Offline SQL vs Cloud PostgreSQL Architecture

### Edge-to-Cloud Relational Topology

```
┌──────────────────────────────────────────────────────────────────────────────────┐
│                   IN THE FIELD (100% OFFLINE / ZERO INTERNET)                    │
│                                                                                  │
│  [Doctor Tablet]                 [Nurse Tablet]              [Patient Kiosk]     │
│         │                               │                            │           │
│         └───────────────────────┬───────┴────────────────────────────┘           │
│                                 ▼                                                │
│              EMBEDDED CLIENT SQLITE RELATIONAL ENGINE                            │
│                 (WebAssembly SQL Engine + Local Storage)                         │
│                                                                                  │
│   Tables:                                                                        │
│   - patients            - preconsult_records       - triage_vitals               │
│   - clinical_encounters - lab_tests                - prescriptions               │
│   - inventory_items     - follow_up_records        - sync_changelog              │
│                                                                                  │
│   Features:                                                                      │
│   ✔ Instant sub-millisecond local SQL transactions                               │
│   ✔ Full ACID safety with zero dropped packets                                   │
│   ✔ Downloadable .sql dump & encrypted JSON backup files                         │
└────────────────────────────────────────┬─────────────────────────────────────────┘
                                         │
                                         ▼ [When 4G / Wi-Fi connects]
┌──────────────────────────────────────────────────────────────────────────────────┐
│                         CENTRAL CLOUD / BASE CLINIC                              │
│                                                                                  │
│   REST API Layer (Spring Boot 3.x / Express)                                     │
│   POST /api/v1/sync/push  ◄── Sync changelog transactions                        │
│   GET  /api/v1/sync/pull  ──► Reconcile conflict-free updates                    │
│                                                                                  │
│   Central Relational Database:                                                   │
│   POSTGRESQL (AWS RDS / Cloud SQL / Supabase / Enterprise Cluster)               │
└──────────────────────────────────────────────────────────────────────────────────┘
```

### Offline SQL Schema Definition (SQLite & PostgreSQL Compatible)

```sql
-- 1. Patients Table
CREATE TABLE IF NOT EXISTS patients (
  id TEXT PRIMARY KEY,
  clinic_number TEXT UNIQUE NOT NULL,
  full_name TEXT NOT NULL,
  age INTEGER NOT NULL,
  gender TEXT NOT NULL,
  phone TEXT NOT NULL,
  village TEXT NOT NULL,
  emergency_contact TEXT,
  known_allergies TEXT, -- JSON array of strings
  chronic_conditions TEXT, -- JSON array of strings
  created_at TEXT DEFAULT (datetime('now')),
  sync_status TEXT DEFAULT 'synced' -- 'synced' | 'pending'
);

-- 2. Pre-Consultation Records
CREATE TABLE IF NOT EXISTS preconsult_records (
  id TEXT PRIMARY KEY,
  patient_id TEXT NOT NULL REFERENCES patients(id) ON DELETE CASCADE,
  reason_for_visit TEXT NOT NULL,
  symptoms TEXT NOT NULL,
  duration_value INTEGER NOT NULL,
  duration_unit TEXT NOT NULL, -- 'hours' | 'days' | 'weeks' | 'months'
  took_prior_medication INTEGER NOT NULL DEFAULT 0, -- 0 = No, 1 = Yes
  prior_medication_details TEXT,
  pain_score INTEGER,
  triage_acuity TEXT NOT NULL DEFAULT 'routine', -- 'emergency' | 'urgent' | 'routine'
  created_at TEXT DEFAULT (datetime('now')),
  sync_status TEXT DEFAULT 'pending'
);

-- 3. Triage Vitals
CREATE TABLE IF NOT EXISTS triage_vitals (
  id TEXT PRIMARY KEY,
  patient_id TEXT NOT NULL REFERENCES patients(id) ON DELETE CASCADE,
  preconsult_id TEXT REFERENCES preconsult_records(id) ON DELETE CASCADE,
  systolic_bp INTEGER,
  diastolic_bp INTEGER,
  heart_rate INTEGER,
  respiratory_rate INTEGER,
  temperature_c REAL,
  spo2_percent INTEGER,
  blood_glucose_mgdl INTEGER,
  weight_kg REAL,
  recorded_by TEXT NOT NULL,
  recorded_at TEXT DEFAULT (datetime('now')),
  sync_status TEXT DEFAULT 'pending'
);

-- 4. Clinical Encounters
CREATE TABLE IF NOT EXISTS clinical_encounters (
  id TEXT PRIMARY KEY,
  patient_id TEXT NOT NULL REFERENCES patients(id) ON DELETE CASCADE,
  preconsult_id TEXT REFERENCES preconsult_records(id),
  clinician_name TEXT NOT NULL,
  clinician_role TEXT NOT NULL,
  chief_complaint TEXT NOT NULL,
  examination_notes TEXT NOT NULL,
  primary_diagnosis TEXT NOT NULL,
  secondary_diagnosis TEXT,
  encounter_notes TEXT,
  follow_up_required INTEGER DEFAULT 0,
  follow_up_date TEXT,
  follow_up_reason TEXT,
  created_at TEXT DEFAULT (datetime('now')),
  sync_status TEXT DEFAULT 'pending'
);

-- 5. Pharmacy Inventory Items
CREATE TABLE IF NOT EXISTS inventory_items (
  id TEXT PRIMARY KEY,
  item_name TEXT NOT NULL,
  generic_name TEXT NOT NULL,
  category TEXT NOT NULL,
  form TEXT NOT NULL,
  unit TEXT NOT NULL,
  stock_quantity INTEGER NOT NULL DEFAULT 0,
  min_threshold INTEGER NOT NULL DEFAULT 10,
  batch_number TEXT NOT NULL,
  expiry_date TEXT NOT NULL,
  sync_status TEXT DEFAULT 'synced'
);

-- 6. Prescriptions & Dispensation
CREATE TABLE IF NOT EXISTS prescriptions (
  id TEXT PRIMARY KEY,
  encounter_id TEXT NOT NULL REFERENCES clinical_encounters(id) ON DELETE CASCADE,
  patient_id TEXT NOT NULL REFERENCES patients(id) ON DELETE CASCADE,
  inventory_item_id TEXT REFERENCES inventory_items(id),
  medication_name TEXT NOT NULL,
  dosage TEXT NOT NULL,
  frequency TEXT NOT NULL,
  duration_days INTEGER NOT NULL,
  quantity_dispensed INTEGER NOT NULL,
  dispensed_at TEXT DEFAULT (datetime('now')),
  sync_status TEXT DEFAULT 'pending'
);

-- 7. Follow-Up Records
CREATE TABLE IF NOT EXISTS follow_up_records (
  id TEXT PRIMARY KEY,
  patient_id TEXT NOT NULL REFERENCES patients(id) ON DELETE CASCADE,
  encounter_id TEXT NOT NULL REFERENCES clinical_encounters(id) ON DELETE CASCADE,
  due_date TEXT NOT NULL,
  reason TEXT NOT NULL,
  assigned_staff TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending', -- 'pending' | 'contacted' | 'resolved' | 'requires_visit'
  contact_notes TEXT, -- JSON array of notes
  last_contacted_at TEXT,
  sync_status TEXT DEFAULT 'pending'
);

-- 8. Offline Sync Changelog (Audit & Replication Log)
CREATE TABLE IF NOT EXISTS sync_changelog (
  id TEXT PRIMARY KEY,
  entity_type TEXT NOT NULL, -- 'patient', 'encounter', 'inventory', etc.
  entity_id TEXT NOT NULL,
  action TEXT NOT NULL, -- 'INSERT', 'UPDATE', 'DELETE'
  payload TEXT NOT NULL, -- JSON stringified row
  timestamp TEXT DEFAULT (datetime('now')),
  synced INTEGER DEFAULT 0 -- 0 = local only, 1 = synced to cloud
);
```

---

## 2. Tech Stack: Additions, Subtractions & Sustainability Analysis

| Layer | Technology | Role & Sustainability Justification |
| :--- | :--- | :--- |
| **Offline SQL Engine** | **SQLite (WebAssembly & Local File Engine)** | Full relational SQL database embedded directly in the client app. Allows zero-internet offline consultations and sub-millisecond local queries. |
| **Central Database** | **PostgreSQL** | Enterprise relational database for cloud deployment and multi-clinic synchronization. |
| **Backend REST API** | **Node.js Express & Spring Boot 3.x Blueprint** | Dual-stack approach: Runs smoothly in AI Studio container via Node.js Express, while including complete Java 21 / Spring Boot 3.x JPA code for external enterprise deployment. |
| **Frontend UI** | **React 19 & TypeScript** | Component-driven, rapid rendering on touchscreens, tablets, and laptops. |
| **Styling & Theme** | **Tailwind CSS v4** | Lightweight utility CSS with dark/light mode for outdoor sunlight and night clinics. |
| **Trilingual Engine** | **Reactive Typed i18n** | Instant UI and clinical term translation across English, French, and Spanish. |

---

## 3. UI Specifications & Workflows

### 1. Global Navigation Bar & Network Status Indicator
- **Brand Title**: `Mobileclinic` by Opes Health Systems.
- **Offline / Online SQL Status Badge**:
  - `Offline SQL Active (Local)`: Green database icon indicating all transactions are writing locally to SQLite.
  - `Sync Pending (N changes)`: Shows count of records waiting to push to PostgreSQL once internet is detected.
  - `Export SQL (.sql)` button: One-tap export of the entire local SQL database.
- **Role Switcher**: Toggle between **Clinician Console** (Doctors/Nurses) and **Patient Portal & Kiosk**.
- **Language Switcher**: Single tap between `EN`, `FR`, and `ES`.

### 2. Triage & Pre-Consultation Station
- **Patient Queue Table**: Sorted by acuity (*Emergency / Red*, *Urgent / Yellow*, *Routine / Green*).
- **Intake Questionnaire**:
  1. *What brought you in today?* (Chief complaint / reason for visit)
  2. *What are you feeling?* (Symptom checklist + free description)
  3. *For how long?* (Duration in hours, days, weeks, months)
  4. *Have you taken any medication prior to visit?* (Yes/No toggle)
  5. *What medication, dosage, and when was your last dose?* (Prior remedies)
  6. *Pain score*: 1–10 visual clinical scale.
- **Triage Vitals Form**: BP, Pulse, SpO2, Temp, Glucose, RR, Weight with automated acuity classification.

### 3. Doctor & Nurse Consultation Workstation
- **Pre-Consult Highlights**: Shows triage answers at a glance so doctors do not repeat intake questions.
- **Physical Examination Notes**: HEENT, Chest/Lungs, Heart, Abdomen, Extremities.
- **Rapid Lab Tests**: Order and record results for Malaria RDT, Blood Glucose, Rapid HIV, Urine Dipstick, Hemoglobin.
- **Prescriptions & Inventory Depletion**: Search van pharmacy stock; dispensing automatically deducts quantities in the local SQL database.
- **Revisit Scheduler**: Select follow-up date and clinical reason.

### 4. Patient Follow-Up Suite
- **Action Queue**: Filter by status (*Pending*, *Contacted*, *Resolved*, *Home Visit Needed*).
- **Direct Contact Triggers**: One-tap phone dialer (`tel:`), SMS, and WhatsApp launcher pre-loaded with a trilingual check-in message.
- **Route Calendar**: Visual calendar mapping upcoming patient return dates to mobile van stops.

### 5. Mobile Van Pharmacy & Stock Hub
- Real-time stock levels, batch numbers, expiry dates, and low-stock alerts.
- Quick restock intake modal.

### 6. Patient Portal & Self-Intake Kiosk
- Accessible, large-button touch interface for self-intake pre-consultation.
- View personal care summaries, active prescriptions, and next mobile van visit date.

---

## 4. Document Templates & Exportable Reports

1. **Clinical Encounter & Discharge Slip (`EncounterSlip.tsx`)**:
   - Printable field slip with vitals, pre-consult answers, exam notes, lab results, dispensed medicines with dosing instructions, and doctor signature.
2. **Trilingual Pharmacy Dosing Label**:
   - Pocket-sized medicine label with clear visual dosage timing icons (morning/afternoon/night) in English, French, or Spanish.
3. **Daily Outreach Audit Report (`DailyOutreachReport.tsx`)**:
   - End-of-day summary of total patients, triage breakdown, top diagnoses, total medications dispensed, and follow-ups booked.
4. **Offline SQL Database Dump (`mobileclinic_backup.sql`)**:
   - Standard SQL export file containing all `CREATE TABLE` and `INSERT INTO` statements for air-gapped backup.

---

## 5. Verification & Implementation Roadmap

1. **Phase 1: Offline SQL & Local Storage Layer**:
   - Implement the local relational database repository with SQLite schema and pre-seeded community outreach data.
   - Add `.sql` and JSON backup/export utilities.
   - Configure the trilingual dictionary (EN, FR, ES).
2. **Phase 2: Pre-Consultation & Triage Intake**:
   - Build the 5-question pre-consultation wizard.
   - Build triage vitals recorder with automated Red/Yellow/Green acuity logic.
3. **Phase 3: Doctor Consultation & Pharmacy Dispensing**:
   - Implement consultation sheet with pre-consult card integration.
   - Implement rapid lab test logger.
   - Implement pharmacy prescribing with automatic inventory decrement and stock warnings.
4. **Phase 4: Follow-Up Suite & Patient Kiosk**:
   - Build the operational call queue and route calendar.
   - Build the patient self-intake kiosk and health summary card.
5. **Phase 5: Documents, Slips & Daily Reports**:
   - Build printable clinical encounter discharge slips and daily outreach audit reports.
6. **Phase 6: Spring Boot Blueprint & Build Verification**:
   - Include Java 21 / Spring Boot 3.x JPA entity and REST controller reference code.
   - Co-execute `compile_applet` and `lint_applet` to verify clean compilation.
