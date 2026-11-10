/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic — Field Health Platform by Opes Health Systems
 */

export type Language = 'en' | 'fr' | 'es';
export type AppRole = 'clinician' | 'patient';

export type TriageAcuity = 'emergency' | 'urgent' | 'routine';

export type FollowUpStatus = 'pending' | 'contacted' | 'resolved' | 'requires_visit';

export interface Patient {
  id: string;
  clinicNumber: string;
  fullName: string;
  age: number;
  gender: 'male' | 'female' | 'other';
  phone: string;
  village: string;
  emergencyContact?: string;
  knownAllergies: string[];
  chronicConditions: string[];
  registeredAt: string;
}

export interface PreconsultRecord {
  id: string;
  patientId: string;
  patientName: string;
  clinicNumber: string;
  reasonForVisit: string;
  symptoms: string[];
  symptomNotes?: string;
  durationValue: number;
  durationUnit: 'hours' | 'days' | 'weeks' | 'months';
  tookPriorMedication: boolean;
  priorMedicationDetails?: string;
  painScore: number; // 1-10
  triageAcuity: TriageAcuity;
  createdAt: string;
}

export interface VitalSigns {
  systolicBp?: number;
  diastolicBp?: number;
  heartRate?: number;
  respiratoryRate?: number;
  temperatureC?: number;
  spO2Percent?: number;
  bloodGlucoseMgDl?: number;
  weightKg?: number;
}

export interface TriageVitalsRecord {
  id: string;
  patientId: string;
  preconsultId: string;
  vitals: VitalSigns;
  recordedBy: string;
  recordedAt: string;
  acuity: TriageAcuity;
}

export interface LabTestOrder {
  id: string;
  testName: string;
  result: string; // 'Positive' | 'Negative' | 'Reactive' | 'Non-Reactive' | numerical
  conductedAt: string;
  notes?: string;
}

export interface PrescribedItem {
  medicationId: string;
  medicationName: string;
  dosage: string;
  frequency: string;
  durationDays: number;
  quantityDispensed: number;
  instructions: string;
}

export interface ClinicalEncounter {
  id: string;
  patientId: string;
  patientName: string;
  clinicNumber: string;
  preconsultId?: string;
  clinicianName: string;
  clinicianRole: 'doctor' | 'nurse';
  date: string;
  chiefComplaint: string;
  examinationNotes: string;
  primaryDiagnosis: string;
  secondaryDiagnosis?: string;
  vitals: VitalSigns;
  labTests: LabTestOrder[];
  prescriptions: PrescribedItem[];
  followUpRequired: boolean;
  followUpDate?: string;
  followUpReason?: string;
  encounterNotes?: string;
}

export interface FollowUpRecord {
  id: string;
  patientId: string;
  patientName: string;
  patientPhone: string;
  encounterId: string;
  dueDate: string;
  reason: string;
  assignedStaff: string;
  status: FollowUpStatus;
  contactNotes: string[];
  lastContactedAt?: string;
}

export interface InventoryItem {
  id: string;
  name: string;
  genericName: string;
  category: 'antibiotic' | 'analgesic' | 'antimalarial' | 'antidiabetic' | 'antihypertensive' | 'respiratory' | 'supplies';
  form: 'tablet' | 'syrup' | 'injection' | 'cream' | 'solution' | 'kit';
  unit: string;
  stockQuantity: number;
  minThreshold: number;
  batchNumber: string;
  expiryDate: string;
}
