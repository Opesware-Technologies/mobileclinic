/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Offline SQL Engine & Relational Store
 * Opes Health Systems
 */

import {
  Patient,
  PreconsultRecord,
  TriageVitalsRecord,
  ClinicalEncounter,
  InventoryItem,
  PrescribedItem,
  FollowUpRecord,
  TriageAcuity,
  FollowUpStatus,
  VitalSigns,
} from '../types/index.ts';

const STORAGE_KEY = 'mobileclinic_offline_sql_db_v1';

interface DatabaseState {
  patients: Patient[];
  preconsults: PreconsultRecord[];
  vitals: TriageVitalsRecord[];
  encounters: ClinicalEncounter[];
  inventory: InventoryItem[];
  followups: FollowUpRecord[];
  changelog: Array<{
    id: string;
    entity: string;
    action: string;
    timestamp: string;
  }>;
}

// Pre-seeded initial dataset for outreach operations
const INITIAL_PATIENTS: Patient[] = [
  {
    id: 'p-101',
    clinicNumber: 'MC-2026-081',
    fullName: 'Maria Elena Santos',
    age: 34,
    gender: 'female',
    phone: '+1 555-234-8901',
    village: 'Pine River Outpost',
    emergencyContact: 'Carlos Santos (Spouse) +1 555-234-8902',
    knownAllergies: ['Penicillin'],
    chronicConditions: ['Hypertension'],
    registeredAt: '2026-11-09T08:30:00Z',
  },
  {
    id: 'p-102',
    clinicNumber: 'MC-2026-082',
    fullName: 'Jean-Luc Dubois',
    age: 48,
    gender: 'male',
    phone: '+1 555-456-7890',
    village: 'Highland Valley',
    emergencyContact: 'Claire Dubois (Sister) +1 555-456-7891',
    knownAllergies: ['None known'],
    chronicConditions: ['Type 2 Diabetes'],
    registeredAt: '2026-11-09T09:15:00Z',
  },
  {
    id: 'p-103',
    clinicNumber: 'MC-2026-083',
    fullName: 'Amara Kante',
    age: 6,
    gender: 'female',
    phone: '+1 555-789-0123',
    village: 'Green Hill Community',
    emergencyContact: 'Fatou Kante (Mother) +1 555-789-0124',
    knownAllergies: ['Sulfa drugs'],
    chronicConditions: [],
    registeredAt: '2026-11-10T08:00:00Z',
  },
  {
    id: 'p-104',
    clinicNumber: 'MC-2026-084',
    fullName: 'Samuel Osei',
    age: 58,
    gender: 'male',
    phone: '+1 555-333-4444',
    village: 'Riverbend Settlement',
    emergencyContact: 'Grace Osei (Wife)',
    knownAllergies: ['None known'],
    chronicConditions: ['Osteoarthritis'],
    registeredAt: '2026-11-10T08:45:00Z',
  },
];

const INITIAL_INVENTORY: InventoryItem[] = [
  {
    id: 'inv-1',
    name: 'Artemether + Lumefantrine (Coartem)',
    genericName: 'Artemether/Lumefantrine 20/120mg',
    category: 'antimalarial',
    form: 'tablet',
    unit: 'strips',
    stockQuantity: 45,
    minThreshold: 15,
    batchNumber: 'CO-9921',
    expiryDate: '2027-08-30',
  },
  {
    id: 'inv-2',
    name: 'Amoxicillin 500mg',
    genericName: 'Amoxicillin Trihydrate',
    category: 'antibiotic',
    form: 'tablet',
    unit: 'boxes',
    stockQuantity: 12,
    minThreshold: 10,
    batchNumber: 'AMX-4402',
    expiryDate: '2027-04-15',
  },
  {
    id: 'inv-3',
    name: 'Paracetamol 500mg',
    genericName: 'Acetaminophen',
    category: 'analgesic',
    form: 'tablet',
    unit: 'bottles (100 tabs)',
    stockQuantity: 28,
    minThreshold: 8,
    batchNumber: 'PCM-1109',
    expiryDate: '2028-01-20',
  },
  {
    id: 'inv-4',
    name: 'Oral Rehydration Salts (ORS)',
    genericName: 'WHO Standard Glucose-Electrolytes',
    category: 'supplies',
    form: 'solution',
    unit: 'sachets',
    stockQuantity: 120,
    minThreshold: 30,
    batchNumber: 'ORS-7731',
    expiryDate: '2027-12-10',
  },
  {
    id: 'inv-5',
    name: 'Metformin 500mg',
    genericName: 'Metformin Hydrochloride',
    category: 'antidiabetic',
    form: 'tablet',
    unit: 'strips (10 tabs)',
    stockQuantity: 8, // Near low threshold
    minThreshold: 10,
    batchNumber: 'MET-3320',
    expiryDate: '2026-12-30',
  },
  {
    id: 'inv-6',
    name: 'Amlodipine 5mg',
    genericName: 'Amlodipine Besylate',
    category: 'antihypertensive',
    form: 'tablet',
    unit: 'strips (10 tabs)',
    stockQuantity: 34,
    minThreshold: 12,
    batchNumber: 'AML-8821',
    expiryDate: '2027-09-15',
  },
  {
    id: 'inv-7',
    name: 'Salbutamol Inhaler 100mcg',
    genericName: 'Albuterol Sulfate Inhaler',
    category: 'respiratory',
    form: 'solution',
    unit: 'canisters',
    stockQuantity: 6, // Low stock
    minThreshold: 8,
    batchNumber: 'SAL-6604',
    expiryDate: '2027-03-31',
  },
];

const INITIAL_PRECONSULTS: PreconsultRecord[] = [
  {
    id: 'pc-1',
    patientId: 'p-103',
    patientName: 'Amara Kante',
    clinicNumber: 'MC-2026-083',
    reasonForVisit: 'High fever, chills, and vomiting since yesterday morning',
    symptoms: ['Fever / Chills', 'Stomach pain / Vomiting / Diarrhea', 'Extreme fatigue / Weakness'],
    symptomNotes: 'Child has refused food, very warm to touch, vomiting after fluids',
    durationValue: 2,
    durationUnit: 'days',
    tookPriorMedication: true,
    priorMedicationDetails: 'Half tablet Paracetamol from neighbor 6 hours ago',
    painScore: 7,
    triageAcuity: 'emergency', // High pediatric fever
    createdAt: '2026-11-10T08:15:00Z',
  },
  {
    id: 'pc-2',
    patientId: 'p-101',
    patientName: 'Maria Elena Santos',
    clinicNumber: 'MC-2026-081',
    reasonForVisit: 'Throbbing headache and dizziness, ran out of blood pressure medicine 5 days ago',
    symptoms: ['Headache / Dizziness', 'Extreme fatigue / Weakness'],
    durationValue: 5,
    durationUnit: 'days',
    tookPriorMedication: false,
    painScore: 5,
    triageAcuity: 'urgent',
    createdAt: '2026-11-10T08:50:00Z',
  },
  {
    id: 'pc-3',
    patientId: 'p-104',
    patientName: 'Samuel Osei',
    clinicNumber: 'MC-2026-084',
    reasonForVisit: 'Chronic bilateral knee aching, stiff upon waking in the morning',
    symptoms: ['Body aches / Joint pain'],
    durationValue: 3,
    durationUnit: 'weeks',
    tookPriorMedication: true,
    priorMedicationDetails: 'Ibuprofen when pain is bad, last taken 2 days ago',
    painScore: 4,
    triageAcuity: 'routine',
    createdAt: '2026-11-10T09:05:00Z',
  },
];

const INITIAL_VITALS: TriageVitalsRecord[] = [
  {
    id: 'tv-1',
    patientId: 'p-103',
    preconsultId: 'pc-1',
    vitals: {
      temperatureC: 39.4, // Alert high
      heartRate: 132,
      spO2Percent: 96,
      respiratoryRate: 28,
      weightKg: 18.5,
    },
    recordedBy: 'Nurse Beatrice',
    recordedAt: '2026-11-10T08:20:00Z',
    acuity: 'emergency',
  },
  {
    id: 'tv-2',
    patientId: 'p-101',
    preconsultId: 'pc-2',
    vitals: {
      systolicBp: 168,
      diastolicBp: 104, // Elevated
      heartRate: 84,
      temperatureC: 36.8,
      spO2Percent: 98,
      bloodGlucoseMgDl: 110,
      weightKg: 68.0,
    },
    recordedBy: 'Nurse Beatrice',
    recordedAt: '2026-11-10T08:55:00Z',
    acuity: 'urgent',
  },
];

const INITIAL_ENCOUNTERS: ClinicalEncounter[] = [
  {
    id: 'enc-1',
    patientId: 'p-102',
    patientName: 'Jean-Luc Dubois',
    clinicNumber: 'MC-2026-082',
    clinicianName: 'Dr. Michael Chen',
    clinicianRole: 'doctor',
    date: '2026-11-09',
    chiefComplaint: 'Routine diabetes check-up and polyuria check',
    examinationNotes: 'Alert, well hydrated. Heart regular rate, chest clear, distal pulses palpable, no foot ulcers detected.',
    primaryDiagnosis: 'Type 2 Diabetes Mellitus (Uncomplicated)',
    secondaryDiagnosis: 'Mild Peripheral Neuropathy',
    vitals: {
      systolicBp: 130,
      diastolicBp: 82,
      heartRate: 72,
      bloodGlucoseMgDl: 185, // Elevated
      weightKg: 82.5,
    },
    labTests: [
      {
        id: 'lt-1',
        testName: 'Blood Glucose (Strip)',
        result: '185 mg/dL (Elevated Post-Prandial)',
        conductedAt: '2026-11-09T09:30:00Z',
      },
    ],
    prescriptions: [
      {
        medicationId: 'inv-5',
        medicationName: 'Metformin 500mg',
        dosage: '500mg',
        frequency: '2 times a day (BD)',
        durationDays: 30,
        quantityDispensed: 60,
        instructions: 'Take 1 tablet with morning meal and 1 tablet with evening meal.',
      },
    ],
    followUpRequired: true,
    followUpDate: '2026-11-16',
    followUpReason: 'Check adherence and fasting glucose level during next van stop in Highland Valley',
    encounterNotes: 'Patient advised on diet control and foot self-inspection.',
  },
];

const INITIAL_FOLLOWUPS: FollowUpRecord[] = [
  {
    id: 'fu-1',
    patientId: 'p-102',
    patientName: 'Jean-Luc Dubois',
    patientPhone: '+1 555-456-7890',
    encounterId: 'enc-1',
    dueDate: '2026-11-16',
    reason: 'Follow-up blood glucose check and Metformin tolerance assessment',
    assignedStaff: 'Nurse Beatrice',
    status: 'pending',
    contactNotes: ['Scheduled revisit for Highland Valley route.'],
  },
  {
    id: 'fu-2',
    patientId: 'p-101',
    patientName: 'Maria Elena Santos',
    patientPhone: '+1 555-234-8901',
    encounterId: 'prev-enc',
    dueDate: '2026-11-12',
    reason: 'Phone check on blood pressure after medication restart',
    assignedStaff: 'Dr. Michael Chen',
    status: 'pending',
    contactNotes: ['Call patient at 2 PM after work.'],
  },
];

class OfflineSqlEngine {
  private state: DatabaseState;

  constructor() {
    this.state = this.loadState();
  }

  private loadState(): DatabaseState {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) {
        return JSON.parse(saved);
      }
    } catch (e) {
      console.warn('Could not read from localStorage, using initial memory seed', e);
    }
    return {
      patients: INITIAL_PATIENTS,
      preconsults: INITIAL_PRECONSULTS,
      vitals: INITIAL_VITALS,
      encounters: INITIAL_ENCOUNTERS,
      inventory: INITIAL_INVENTORY,
      followups: INITIAL_FOLLOWUPS,
      changelog: [],
    };
  }

  private saveState() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(this.state));
    } catch (e) {
      console.error('Failed to save to localStorage', e);
    }
  }

  // --- Patients ---
  public getPatients(): Patient[] {
    return [...this.state.patients];
  }

  public getPatientById(id: string): Patient | undefined {
    return this.state.patients.find((p) => p.id === id);
  }

  public createPatient(patientData: Omit<Patient, 'id' | 'clinicNumber' | 'registeredAt'>): Patient {
    const nextNumber = this.state.patients.length + 85;
    const newPatient: Patient = {
      ...patientData,
      id: `p-${Date.now()}`,
      clinicNumber: `MC-2026-0${nextNumber}`,
      registeredAt: new Date().toISOString(),
    };
    this.state.patients.unshift(newPatient);
    this.logChange('patients', newPatient.id, 'INSERT');
    this.saveState();
    return newPatient;
  }

  // --- Preconsults & Triage ---
  public getPreconsultQueue(): Array<PreconsultRecord & { patient?: Patient; vitals?: VitalSigns }> {
    return this.state.preconsults.map((pc) => {
      const patient = this.state.patients.find((p) => p.id === pc.patientId);
      const vitalRecord = this.state.vitals.find((v) => v.preconsultId === pc.id);
      return {
        ...pc,
        patient,
        vitals: vitalRecord?.vitals,
      };
    });
  }

  public createPreconsult(
    data: Omit<PreconsultRecord, 'id' | 'createdAt' | 'triageAcuity'>,
    vitals?: VitalSigns,
    staffName: string = 'Nurse Beatrice'
  ): PreconsultRecord {
    const acuity = this.calculateAcuity(data.painScore, vitals);
    const newPreconsult: PreconsultRecord = {
      ...data,
      id: `pc-${Date.now()}`,
      triageAcuity: acuity,
      createdAt: new Date().toISOString(),
    };
    this.state.preconsults.unshift(newPreconsult);

    if (vitals) {
      const vitalsRecord: TriageVitalsRecord = {
        id: `tv-${Date.now()}`,
        patientId: data.patientId,
        preconsultId: newPreconsult.id,
        vitals,
        recordedBy: staffName,
        recordedAt: new Date().toISOString(),
        acuity,
      };
      this.state.vitals.unshift(vitalsRecord);
    }

    this.logChange('preconsult_records', newPreconsult.id, 'INSERT');
    this.saveState();
    return newPreconsult;
  }

  // --- Historical Vitals Progression ---
  public getPatientHistoricalVitals(patientId: string): Array<{
    date: string;
    systolicBp?: number;
    diastolicBp?: number;
    heartRate?: number;
    temperatureC?: number;
    spO2Percent?: number;
    bloodGlucoseMgDl?: number;
    weightKg?: number;
  }> {
    const historicalData: Array<{
      date: string;
      systolicBp?: number;
      diastolicBp?: number;
      heartRate?: number;
      temperatureC?: number;
      spO2Percent?: number;
      bloodGlucoseMgDl?: number;
      weightKg?: number;
    }> = [];

    // Pre-populate realistic multi-visit timeline for key demo patients
    if (patientId === 'p-101') {
      // Maria Elena Santos (Hypertension tracking)
      return [
        { date: 'Aug 14', systolicBp: 138, diastolicBp: 88, heartRate: 74, temperatureC: 36.6, spO2Percent: 99, bloodGlucoseMgDl: 102, weightKg: 70.2 },
        { date: 'Sep 12', systolicBp: 132, diastolicBp: 84, heartRate: 72, temperatureC: 36.7, spO2Percent: 98, bloodGlucoseMgDl: 98, weightKg: 69.5 },
        { date: 'Oct 15', systolicBp: 142, diastolicBp: 90, heartRate: 76, temperatureC: 36.8, spO2Percent: 98, bloodGlucoseMgDl: 105, weightKg: 68.8 },
        { date: 'Nov 02', systolicBp: 154, diastolicBp: 96, heartRate: 80, temperatureC: 36.9, spO2Percent: 97, bloodGlucoseMgDl: 108, weightKg: 68.2 },
        { date: 'Nov 10 (Today)', systolicBp: 168, diastolicBp: 104, heartRate: 84, temperatureC: 36.8, spO2Percent: 98, bloodGlucoseMgDl: 110, weightKg: 68.0 },
      ];
    }

    if (patientId === 'p-102') {
      // Jean-Luc Dubois (Diabetes & Weight tracking)
      return [
        { date: 'Jul 20', systolicBp: 135, diastolicBp: 86, heartRate: 75, temperatureC: 36.7, spO2Percent: 98, bloodGlucoseMgDl: 220, weightKg: 85.0 },
        { date: 'Aug 18', systolicBp: 132, diastolicBp: 84, heartRate: 74, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 205, weightKg: 84.2 },
        { date: 'Sep 22', systolicBp: 128, diastolicBp: 82, heartRate: 70, temperatureC: 36.5, spO2Percent: 99, bloodGlucoseMgDl: 195, weightKg: 83.4 },
        { date: 'Oct 25', systolicBp: 130, diastolicBp: 80, heartRate: 72, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 190, weightKg: 83.0 },
        { date: 'Nov 09 (Yesterday)', systolicBp: 130, diastolicBp: 82, heartRate: 72, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 185, weightKg: 82.5 },
      ];
    }

    if (patientId === 'p-103') {
      // Amara Kante (Pediatric Fever & SpO2 tracking)
      return [
        { date: 'Nov 08', systolicBp: 100, diastolicBp: 65, heartRate: 98, temperatureC: 37.1, spO2Percent: 99, bloodGlucoseMgDl: 92, weightKg: 18.8 },
        { date: 'Nov 09', systolicBp: 102, diastolicBp: 66, heartRate: 115, temperatureC: 38.5, spO2Percent: 97, bloodGlucoseMgDl: 95, weightKg: 18.6 },
        { date: 'Nov 10 (Today)', systolicBp: 105, diastolicBp: 68, heartRate: 132, temperatureC: 39.4, spO2Percent: 96, bloodGlucoseMgDl: 90, weightKg: 18.5 },
      ];
    }

    // Default dynamic historical points
    return [
      { date: '3 Mos Ago', systolicBp: 124, diastolicBp: 80, heartRate: 72, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 100, weightKg: 65.0 },
      { date: '1 Mo Ago', systolicBp: 122, diastolicBp: 78, heartRate: 70, temperatureC: 36.7, spO2Percent: 99, bloodGlucoseMgDl: 98, weightKg: 65.5 },
      { date: 'Today', systolicBp: 120, diastolicBp: 80, heartRate: 72, temperatureC: 36.8, spO2Percent: 98, bloodGlucoseMgDl: 95, weightKg: 65.2 },
    ];
  }

  public calculateAcuity(painScore: number, vitals?: VitalSigns): TriageAcuity {
    if (!vitals) {
      return painScore >= 7 ? 'urgent' : 'routine';
    }
    // High alert conditions
    if (
      (vitals.temperatureC && vitals.temperatureC >= 39.2) ||
      (vitals.spO2Percent && vitals.spO2Percent < 92) ||
      (vitals.systolicBp && vitals.systolicBp >= 180) ||
      (vitals.diastolicBp && vitals.diastolicBp >= 115) ||
      (vitals.heartRate && vitals.heartRate >= 130)
    ) {
      return 'emergency';
    }
    // Urgent conditions
    if (
      painScore >= 7 ||
      (vitals.temperatureC && vitals.temperatureC >= 38.3) ||
      (vitals.systolicBp && vitals.systolicBp >= 150) ||
      (vitals.bloodGlucoseMgDl && vitals.bloodGlucoseMgDl >= 220) ||
      (vitals.spO2Percent && vitals.spO2Percent <= 94)
    ) {
      return 'urgent';
    }
    return 'routine';
  }

  // --- Encounters ---
  public getEncounters(): ClinicalEncounter[] {
    return [...this.state.encounters];
  }

  public createEncounter(
    encounterData: Omit<ClinicalEncounter, 'id' | 'date'>
  ): ClinicalEncounter {
    const newEncounter: ClinicalEncounter = {
      ...encounterData,
      id: `enc-${Date.now()}`,
      date: new Date().toISOString().split('T')[0],
    };

    // Auto decrement inventory items
    for (const rx of encounterData.prescriptions) {
      if (rx.medicationId) {
        this.decrementInventory(rx.medicationId, rx.quantityDispensed);
      }
    }

    // Auto schedule follow up if required
    if (encounterData.followUpRequired && encounterData.followUpDate) {
      const patient = this.state.patients.find((p) => p.id === encounterData.patientId);
      const newFollowUp: FollowUpRecord = {
        id: `fu-${Date.now()}`,
        patientId: encounterData.patientId,
        patientName: encounterData.patientName,
        patientPhone: patient?.phone || '',
        encounterId: newEncounter.id,
        dueDate: encounterData.followUpDate,
        reason: encounterData.followUpReason || 'Routine clinical follow-up',
        assignedStaff: encounterData.clinicianName,
        status: 'pending',
        contactNotes: ['Scheduled during encounter'],
      };
      this.state.followups.unshift(newFollowUp);
    }

    // Remove patient from active preconsult queue
    this.state.preconsults = this.state.preconsults.filter(
      (pc) => pc.patientId !== encounterData.patientId
    );

    this.state.encounters.unshift(newEncounter);
    this.logChange('clinical_encounters', newEncounter.id, 'INSERT');
    this.saveState();
    return newEncounter;
  }

  // --- Inventory ---
  public getInventory(): InventoryItem[] {
    return [...this.state.inventory];
  }

  public decrementInventory(itemId: string, quantity: number) {
    const item = this.state.inventory.find((i) => i.id === itemId);
    if (item) {
      item.stockQuantity = Math.max(0, item.stockQuantity - quantity);
      this.logChange('inventory_items', item.id, 'UPDATE');
      this.saveState();
    }
  }

  public restockInventory(itemData: Omit<InventoryItem, 'id'>) {
    const existing = this.state.inventory.find(
      (i) => i.name.toLowerCase() === itemData.name.toLowerCase() && i.batchNumber === itemData.batchNumber
    );
    if (existing) {
      existing.stockQuantity += itemData.stockQuantity;
      existing.expiryDate = itemData.expiryDate;
      this.logChange('inventory_items', existing.id, 'UPDATE');
    } else {
      const newItem: InventoryItem = {
        ...itemData,
        id: `inv-${Date.now()}`,
      };
      this.state.inventory.push(newItem);
      this.logChange('inventory_items', newItem.id, 'INSERT');
    }
    this.saveState();
  }

  // --- Follow Ups ---
  public getFollowUps(): FollowUpRecord[] {
    return [...this.state.followups];
  }

  public updateFollowUpStatus(id: string, status: FollowUpStatus, note?: string) {
    const fu = this.state.followups.find((f) => f.id === id);
    if (fu) {
      fu.status = status;
      fu.lastContactedAt = new Date().toISOString();
      if (note) {
        fu.contactNotes.push(`${new Date().toLocaleDateString()}: ${note}`);
      }
      this.logChange('follow_up_records', fu.id, 'UPDATE');
      this.saveState();
    }
  }

  // --- Logging & Sync ---
  private logChange(entity: string, id: string, action: string) {
    this.state.changelog.unshift({
      id: `chg-${Date.now()}`,
      entity,
      action,
      timestamp: new Date().toISOString(),
    });
  }

  public getPendingSyncCount(): number {
    return this.state.changelog.length;
  }

  // --- SQL Dump Generator ---
  public exportSqlDump(): string {
    const timestamp = new Date().toISOString();
    let sql = `-- =========================================================================\n`;
    sql += `-- Mobileclinic Offline Relational SQL Database Dump\n`;
    sql += `-- Developed by Opes Health Systems\n`;
    sql += `-- Dump Created: ${timestamp}\n`;
    sql += `-- Compatible with SQLite 3 & PostgreSQL 14+\n`;
    sql += `-- =========================================================================\n\n`;

    // 1. Patients
    sql += `-- 1. PATIENTS TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS patients (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  clinic_number TEXT UNIQUE NOT NULL,\n`;
    sql += `  full_name TEXT NOT NULL,\n`;
    sql += `  age INTEGER NOT NULL,\n`;
    sql += `  gender TEXT NOT NULL,\n`;
    sql += `  phone TEXT NOT NULL,\n`;
    sql += `  village TEXT NOT NULL,\n`;
    sql += `  emergency_contact TEXT,\n`;
    sql += `  known_allergies TEXT,\n`;
    sql += `  chronic_conditions TEXT,\n`;
    sql += `  registered_at TEXT\n`;
    sql += `);\n\n`;

    for (const p of this.state.patients) {
      sql += `INSERT INTO patients (id, clinic_number, full_name, age, gender, phone, village, emergency_contact, known_allergies, chronic_conditions, registered_at)\n`;
      sql += `VALUES ('${this.esc(p.id)}', '${this.esc(p.clinicNumber)}', '${this.esc(p.fullName)}', ${p.age}, '${this.esc(p.gender)}', '${this.esc(p.phone)}', '${this.esc(p.village)}', '${this.esc(p.emergencyContact || '')}', '${this.esc(JSON.stringify(p.knownAllergies))}', '${this.esc(JSON.stringify(p.chronicConditions))}', '${this.esc(p.registeredAt)}');\n`;
    }
    sql += `\n`;

    // 2. Inventory
    sql += `-- 2. INVENTORY ITEMS TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS inventory_items (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  name TEXT NOT NULL,\n`;
    sql += `  generic_name TEXT NOT NULL,\n`;
    sql += `  category TEXT NOT NULL,\n`;
    sql += `  form TEXT NOT NULL,\n`;
    sql += `  unit TEXT NOT NULL,\n`;
    sql += `  stock_quantity INTEGER NOT NULL,\n`;
    sql += `  min_threshold INTEGER NOT NULL,\n`;
    sql += `  batch_number TEXT NOT NULL,\n`;
    sql += `  expiry_date TEXT NOT NULL\n`;
    sql += `);\n\n`;

    for (const inv of this.state.inventory) {
      sql += `INSERT INTO inventory_items (id, name, generic_name, category, form, unit, stock_quantity, min_threshold, batch_number, expiry_date)\n`;
      sql += `VALUES ('${this.esc(inv.id)}', '${this.esc(inv.name)}', '${this.esc(inv.genericName)}', '${this.esc(inv.category)}', '${this.esc(inv.form)}', '${this.esc(inv.unit)}', ${inv.stockQuantity}, ${inv.minThreshold}, '${this.esc(inv.batchNumber)}', '${this.esc(inv.expiryDate)}');\n`;
    }
    sql += `\n`;

    // 3. Preconsults
    sql += `-- 3. PRE-CONSULTATION INTAKE TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS preconsult_records (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  patient_id TEXT NOT NULL REFERENCES patients(id),\n`;
    sql += `  reason_for_visit TEXT NOT NULL,\n`;
    sql += `  symptoms TEXT NOT NULL,\n`;
    sql += `  duration_value INTEGER NOT NULL,\n`;
    sql += `  duration_unit TEXT NOT NULL,\n`;
    sql += `  took_prior_medication INTEGER NOT NULL,\n`;
    sql += `  prior_medication_details TEXT,\n`;
    sql += `  pain_score INTEGER,\n`;
    sql += `  triage_acuity TEXT NOT NULL,\n`;
    sql += `  created_at TEXT\n`;
    sql += `);\n\n`;

    for (const pc of this.state.preconsults) {
      sql += `INSERT INTO preconsult_records (id, patient_id, reason_for_visit, symptoms, duration_value, duration_unit, took_prior_medication, prior_medication_details, pain_score, triage_acuity, created_at)\n`;
      sql += `VALUES ('${this.esc(pc.id)}', '${this.esc(pc.patientId)}', '${this.esc(pc.reasonForVisit)}', '${this.esc(JSON.stringify(pc.symptoms))}', ${pc.durationValue}, '${this.esc(pc.durationUnit)}', ${pc.tookPriorMedication ? 1 : 0}, '${this.esc(pc.priorMedicationDetails || '')}', ${pc.painScore}, '${this.esc(pc.triageAcuity)}', '${this.esc(pc.createdAt)}');\n`;
    }
    sql += `\n`;

    // 4. Clinical Encounters
    sql += `-- 4. CLINICAL ENCOUNTERS TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS clinical_encounters (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  patient_id TEXT NOT NULL REFERENCES patients(id),\n`;
    sql += `  clinician_name TEXT NOT NULL,\n`;
    sql += `  clinician_role TEXT NOT NULL,\n`;
    sql += `  encounter_date TEXT NOT NULL,\n`;
    sql += `  chief_complaint TEXT NOT NULL,\n`;
    sql += `  examination_notes TEXT NOT NULL,\n`;
    sql += `  primary_diagnosis TEXT NOT NULL,\n`;
    sql += `  secondary_diagnosis TEXT,\n`;
    sql += `  vitals_json TEXT,\n`;
    sql += `  lab_tests_json TEXT,\n`;
    sql += `  prescriptions_json TEXT,\n`;
    sql += `  follow_up_required INTEGER DEFAULT 0,\n`;
    sql += `  follow_up_date TEXT,\n`;
    sql += `  follow_up_reason TEXT\n`;
    sql += `);\n\n`;

    for (const enc of this.state.encounters) {
      sql += `INSERT INTO clinical_encounters (id, patient_id, clinician_name, clinician_role, encounter_date, chief_complaint, examination_notes, primary_diagnosis, secondary_diagnosis, vitals_json, lab_tests_json, prescriptions_json, follow_up_required, follow_up_date, follow_up_reason)\n`;
      sql += `VALUES ('${this.esc(enc.id)}', '${this.esc(enc.patientId)}', '${this.esc(enc.clinicianName)}', '${this.esc(enc.clinicianRole)}', '${this.esc(enc.date)}', '${this.esc(enc.chiefComplaint)}', '${this.esc(enc.examinationNotes)}', '${this.esc(enc.primaryDiagnosis)}', '${this.esc(enc.secondaryDiagnosis || '')}', '${this.esc(JSON.stringify(enc.vitals))}', '${this.esc(JSON.stringify(enc.labTests))}', '${this.esc(JSON.stringify(enc.prescriptions))}', ${enc.followUpRequired ? 1 : 0}, '${this.esc(enc.followUpDate || '')}', '${this.esc(enc.followUpReason || '')}');\n`;
    }
    sql += `\n`;

    // 5. Follow-ups
    sql += `-- 5. PATIENT FOLLOW-UP RECORDS TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS follow_up_records (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  patient_id TEXT NOT NULL REFERENCES patients(id),\n`;
    sql += `  encounter_id TEXT NOT NULL,\n`;
    sql += `  due_date TEXT NOT NULL,\n`;
    sql += `  reason TEXT NOT NULL,\n`;
    sql += `  assigned_staff TEXT NOT NULL,\n`;
    sql += `  status TEXT NOT NULL,\n`;
    sql += `  contact_notes TEXT,\n`;
    sql += `  last_contacted_at TEXT\n`;
    sql += `);\n\n`;

    for (const fu of this.state.followups) {
      sql += `INSERT INTO follow_up_records (id, patient_id, encounter_id, due_date, reason, assigned_staff, status, contact_notes, last_contacted_at)\n`;
      sql += `VALUES ('${this.esc(fu.id)}', '${this.esc(fu.patientId)}', '${this.esc(fu.encounterId)}', '${this.esc(fu.dueDate)}', '${this.esc(fu.reason)}', '${this.esc(fu.assignedStaff)}', '${this.esc(fu.status)}', '${this.esc(JSON.stringify(fu.contactNotes))}', '${this.esc(fu.lastContactedAt || '')}');\n`;
    }

    sql += `\n-- End of Mobileclinic Offline SQL Dump\n`;
    return sql;
  }

  private esc(str: string): string {
    return str.replace(/'/g, "''");
  }

  // --- JSON Backup & Restore ---
  public exportJson(): string {
    return JSON.stringify(this.state, null, 2);
  }

  public importJson(jsonContent: string): boolean {
    try {
      const parsed = JSON.parse(jsonContent);
      if (parsed.patients && parsed.inventory) {
        this.state = parsed;
        this.saveState();
        return true;
      }
    } catch (e) {
      console.error('Invalid JSON file format', e);
    }
    return false;
  }

  public resetToDefault() {
    this.state = {
      patients: INITIAL_PATIENTS,
      preconsults: INITIAL_PRECONSULTS,
      vitals: INITIAL_VITALS,
      encounters: INITIAL_ENCOUNTERS,
      inventory: INITIAL_INVENTORY,
      followups: INITIAL_FOLLOWUPS,
      changelog: [],
    };
    this.saveState();
  }
}

export const offlineDb = new OfflineSqlEngine();
