/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Wave 2 Seed Data — Clinician Workspace (#6), Blood Bank (#17), Nursing & eMAR (#19),
 * Emergency Department (#20), ICU/HDU (#21), Operating Theatre (#22) & NICU (#24)
 */

export interface ClinicianInboxTask {
  id: string;
  taskCode: string;
  taskType: 'result_sign_off' | 'resident_cosign' | 'verbal_order' | 'shift_handoff';
  priority: 'critical' | 'high' | 'routine';
  patientId: string;
  patientName: string;
  assignedClinician: string;
  summaryEn: string;
  summaryFr: string;
  status: 'pending' | 'signed' | 'escalated';
  signedBy?: string;
  signedAt?: string;
  createdAt: string;
}

export interface EmergencyBayRecord {
  id: string;
  bayCode: string;
  patientId: string;
  patientName: string;
  acuityLevel: 1 | 2 | 3 | 4 | 5;
  news2Score: number;
  sepsisScreeningPositive: boolean;
  chiefComplaint: string;
  assignedNurse: string;
  codeBlueActive: boolean;
  status: 'occupied' | 'resuscitation' | 'ready_for_transfer';
  updatedAt: string;
}

export interface IcuNicuFlowsheetRecord {
  id: string;
  unitType: 'ICU' | 'HDU' | 'NICU';
  bedCode: string;
  patientId: string;
  patientName: string;
  sofaScore: number;
  apacheIiScore: number;
  rassSedationScore: number;
  ventilatorMode: 'SIMV' | 'CPAP' | 'HFNC' | 'ROOM_AIR';
  fio2Pct: number;
  peepCmH2o: number;
  nicuPhototherapyActive: boolean;
  kangarooMotherCare: boolean;
  fluidBalanceMl24h: number;
  recordedAt: string;
}

export interface SurgicalTheatreCaseRecord {
  id: string;
  caseCode: string;
  theatreRoom: string;
  patientId: string;
  patientName: string;
  procedureName: string;
  leadSurgeon: string;
  anaesthetist: string;
  asaClass: 'ASA I' | 'ASA II' | 'ASA III' | 'ASA IV';
  whoSignInVerified: boolean;
  whoTimeOutVerified: boolean;
  whoSignOutVerified: boolean;
  aldretePacuScore: number;
  implantSerialNumber?: string;
  status: 'pre_op' | 'intra_op' | 'pacu_recovery' | 'completed';
  scheduledAt: string;
}

export interface BloodBankUnitRecord {
  id: string;
  bagSerialNumber: string;
  aboRhGroup: 'O+' | 'O-' | 'A+' | 'A-' | 'B+' | 'B-' | 'AB+' | 'AB-';
  componentType: 'PACKED_RBC' | 'FRESH_FROZEN_PLASMA' | 'PLATELETS' | 'WHOLE_BLOOD';
  donorScreeningStatus: 'NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA' | 'QUARANTINED';
  crossMatchPatientId?: string;
  crossMatchPatientName?: string;
  storageTempCelsius: number;
  status: 'available_cold_chain' | 'cross_matched' | 'transfused' | 'reaction_quarantined';
  transfusionReactionNote?: string;
  updatedAt: string;
}

export const INITIAL_CLINICIAN_INBOX_TASKS: ClinicianInboxTask[] = [
  {
    id: 'tsk-w2-01',
    taskCode: 'INB-2026-901',
    taskType: 'result_sign_off',
    priority: 'critical',
    patientId: 'p-103',
    patientName: 'Amara Kante',
    assignedClinician: 'Dr. Kwame Mensah, MD',
    summaryEn: 'Critical Malaria Parasitemia (8.4% P. falciparum trophozoites) — Sign & confirm IV Artesunate',
    summaryFr: 'Parasitémie critique (8,4 % P. falciparum) — Signer et confirmer Artésunate IV',
    status: 'pending',
    createdAt: '2026-11-12T08:15:00Z',
  },
  {
    id: 'tsk-w2-02',
    taskCode: 'INB-2026-902',
    taskType: 'resident_cosign',
    priority: 'high',
    patientId: 'p-101',
    patientName: 'Maria Elena Santos',
    assignedClinician: 'Dr. Kwame Mensah, MD',
    summaryEn: 'Co-sign Resident Admission Order & Antihypertensive IV Nicardipine Titration',
    summaryFr: 'Contresigner l\'ordonnance d\'admission du résident et titration Nicardipine IV',
    status: 'pending',
    createdAt: '2026-11-12T09:05:00Z',
  },
  {
    id: 'tsk-w2-03',
    taskCode: 'INB-2026-903',
    taskType: 'verbal_order',
    priority: 'high',
    patientId: 'p-104',
    patientName: 'Samuel Osei',
    assignedClinician: 'Dr. Kwame Mensah, MD',
    summaryEn: 'Co-sign emergency verbal order: Morphine 4mg IV stat in ED Bay 4',
    summaryFr: 'Contresigner ordre verbal d\'urgence : Morphine 4mg IV stat au Box Urgences 4',
    status: 'pending',
    createdAt: '2026-11-12T09:40:00Z',
  },
];

export const INITIAL_EMERGENCY_BAYS: EmergencyBayRecord[] = [
  {
    id: 'ed-bay-01',
    bayCode: 'ED-RESUS-01',
    patientId: 'p-103',
    patientName: 'Amara Kante',
    acuityLevel: 1,
    news2Score: 8,
    sepsisScreeningPositive: true,
    chiefComplaint: 'Severe Cerebral Malaria, Hyperpyrexia 39.8°C & Obtundation',
    assignedNurse: 'RN Marie-Claire Ngo',
    codeBlueActive: false,
    status: 'resuscitation',
    updatedAt: '2026-11-12T10:00:00Z',
  },
  {
    id: 'ed-bay-02',
    bayCode: 'ED-BAY-04',
    patientId: 'p-101',
    patientName: 'Maria Elena Santos',
    acuityLevel: 2,
    news2Score: 5,
    sepsisScreeningPositive: false,
    chiefComplaint: 'Hypertensive Emergency BP 186/114 mmHg with Retinal Blur',
    assignedNurse: 'RN Paul Biyong',
    codeBlueActive: false,
    status: 'occupied',
    updatedAt: '2026-11-12T10:15:00Z',
  },
];

export const INITIAL_ICU_NICU_FLOWSHEETS: IcuNicuFlowsheetRecord[] = [
  {
    id: 'icu-flw-01',
    unitType: 'ICU',
    bedCode: 'ICU-BED-02',
    patientId: 'p-103',
    patientName: 'Amara Kante',
    sofaScore: 6,
    apacheIiScore: 14,
    rassSedationScore: -1,
    ventilatorMode: 'CPAP',
    fio2Pct: 45,
    peepCmH2o: 6.0,
    nicuPhototherapyActive: false,
    kangarooMotherCare: false,
    fluidBalanceMl24h: -180,
    recordedAt: '2026-11-12T10:30:00Z',
  },
  {
    id: 'nicu-flw-01',
    unitType: 'NICU',
    bedCode: 'NICU-INC-01',
    patientId: 'p-neo-01',
    patientName: 'Nouveau-né de Fatou Kante (J3)',
    sofaScore: 2,
    apacheIiScore: 5,
    rassSedationScore: 0,
    ventilatorMode: 'HFNC',
    fio2Pct: 30,
    peepCmH2o: 4.0,
    nicuPhototherapyActive: true,
    kangarooMotherCare: true,
    fluidBalanceMl24h: 45,
    recordedAt: '2026-11-12T10:45:00Z',
  },
];

export const INITIAL_SURGICAL_THEATRE_CASES: SurgicalTheatreCaseRecord[] = [
  {
    id: 'ot-case-01',
    caseCode: 'SURG-CM-2026-401',
    theatreRoom: 'BLOC-OP-01 (Orthopédie)',
    patientId: 'p-104',
    patientName: 'Samuel Osei',
    procedureName: 'Total Knee Arthroplasty (Right) + Cemented Tibial Prosthesis',
    leadSurgeon: 'Prof. Henri Essomba',
    anaesthetist: 'Dr. Alain Ndi',
    asaClass: 'ASA II',
    whoSignInVerified: true,
    whoTimeOutVerified: true,
    whoSignOutVerified: true,
    aldretePacuScore: 9,
    implantSerialNumber: 'IMPL-ZIMMER-CM-2026-9921',
    status: 'pacu_recovery',
    scheduledAt: '2026-11-12T07:30:00Z',
  },
];

export const INITIAL_BLOOD_BANK_UNITS: BloodBankUnitRecord[] = [
  {
    id: 'bb-unit-01',
    bagSerialNumber: 'CNTS-CM-2026-O-POS-441',
    aboRhGroup: 'O+',
    componentType: 'PACKED_RBC',
    donorScreeningStatus: 'NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA',
    crossMatchPatientId: 'p-103',
    crossMatchPatientName: 'Amara Kante',
    storageTempCelsius: 4.1,
    status: 'cross_matched',
    transfusionReactionNote: 'Major & minor cross-match compatible; zero hemolysis',
    updatedAt: '2026-11-12T08:50:00Z',
  },
  {
    id: 'bb-unit-02',
    bagSerialNumber: 'CNTS-CM-2026-O-NEG-112',
    aboRhGroup: 'O-',
    componentType: 'PACKED_RBC',
    donorScreeningStatus: 'NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA',
    storageTempCelsius: 3.8,
    status: 'available_cold_chain',
    transfusionReactionNote: 'Universal emergency trauma O-Negative unit ready in Blood Bank Fridge #1',
    updatedAt: '2026-11-12T09:00:00Z',
  },
];
