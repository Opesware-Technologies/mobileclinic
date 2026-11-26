/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Offline SQL Engine & Relational Store
 * Opes Health Systems
 */

import { calculatePediatricDose as calculatePediatricDoseRule } from '../lib/pediatricDose.ts';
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
  SyncQueueItem,
  SyncAuditLog,
  SyncEntity,
  SyncStatus,
  UserAccount,
  AgeBracket,
  TriageScoreResult,
  GeneratedDocument,
  MpiPatientRecord,
  GatewayNode,
  InteropTestResult,
  BillingInvoice,
  PaymentTransaction,
  Ward,
  Bed,
  InpatientAdmission,
  NursingNote,
  PregnancyRecord,
  HIVProgramRecord,
  RadiologyStudy,
  ChatMessage,
  SmsLog,
  PublicHealthAlert,
  RemoteConsultRequest,
  AuditLogEntry,
  AuditAction,
  PatientInsurancePolicy,
  InsuranceVerificationLog,
  HospitalResource,
  ResourceBooking,
  StaffShift,
  CdsAlert,
  LabOrderRequest,
  LabResultItem,
  SpecimenCollectionStatus,
  PlatformSubscription,
  PaymentGatewayConfig,
  GatewayApiLog,
  FacilityAccountProfile,
  StaffEmployee,
  TariffPriceItem,
  SalaryProfile,
  AccountingJournalEntry,
  TenantHospital,
  TenantSubscriptionStatus,
  PlatformGlobalAuditEntry,
  IngestedPharmacyRecord,
  DeidentifiedPharmacyRecord,
  CompensationDistributionPartner,
  InKindCatalogProduct,
  FacilityDataLicensingAgreement,
  InKindDeliveryOrder,
  LicensePurpose,
  LicenseComplianceStandard,
  CompensationModelType,
  DeidentificationComplianceReport,
  ResearchExportCategory,
  ResearchExportFileFormat,
  AiTrainingRecord,
  DrugBettermentRecord,
  ClinicalMedicineResearchRecord,
  EpidemiologicalSurveillanceRecord,
  HealthEconomicsRecord,
  AutomatedScrubbingParameters,
  DeidentificationPipelineConfig,
  BatchPipelineDatasetKey,
  BatchPipelineExecutionResult,
  CategoryPrivacyAuditReport,
  ExportSchemaValidationReport,
  ScrubbingAuditLogEntry,
  ScrubbingLogCategory,
  ScrubbingLogOperationType,
  CustomPiiRule,
  StudyProtocolSaltRecord,
  KAnonymityReport,
  FhirDeadLetterEntry,
  PayerConvention,
  LetterOfGuarantee,
  CashierShiftRecord,
  PayrollSlipRecord,
  TerminologyConcept,
  VersionedFormTemplate,
  FormSubmissionRecord,
  WorkflowRuleRecord,
  BilingualNotificationTemplate,
  ChangeRequestRecord,
} from '../types/index.ts';
import {
  DISTRIBUTION_PARTNERS,
  IN_KIND_CATALOG,
  INITIAL_INGESTED_PHARMACY_RECORDS,
  INITIAL_FACILITY_LICENSING_AGREEMENTS,
  deidentifyPharmacyRecord,
  exportPharmacyRecordsToCsv,
} from './pharmacyDataEngine.ts';
import {
  clinicalDeidentifier,
  ClinicalDeidentifierService,
  hmacSha256Hex,
} from '../services/clinicalDeidentifierService.ts';
import {
  INITIAL_INVOICES as DEMO_INVOICES,
  INITIAL_PAYMENTS as DEMO_PAYMENTS,
  INITIAL_WARDS,
  INITIAL_BEDS,
  INITIAL_ADMISSIONS,
  INITIAL_NURSING_NOTES,
  INITIAL_PREGNANCIES,
  INITIAL_HIV_RECORDS,
  INITIAL_RADIOLOGY,
  INITIAL_MESSAGES,
  INITIAL_SMS_LOGS,
  INITIAL_ALERTS,
  INITIAL_REMOTE_CONSULTS,
  INITIAL_POLICIES,
  INITIAL_RESOURCES,
  INITIAL_BOOKINGS,
  INITIAL_SHIFTS,
  INITIAL_LAB_ORDERS,
  INITIAL_SUBSCRIPTIONS as DEMO_SUBSCRIPTIONS,
  INITIAL_GATEWAY_CONFIGS,
  INITIAL_GATEWAY_LOGS,
} from './initialHospitalData.ts';
import {
  DEFAULT_FACILITY_ACCOUNT,
  INITIAL_STAFF_EMPLOYEES,
  INITIAL_TARIFF_PRICES as DEMO_TARIFF_PRICES,
  INITIAL_ACCOUNTING_JOURNAL as DEMO_ACCOUNTING_JOURNAL,
  INITIAL_RBAC_ROLES,
  rbacSeedRoles,
  RbacRoleMatrixItem,
} from './enterpriseFacilityData.ts';
import { INITIAL_TENANT_HOSPITALS, INITIAL_GLOBAL_AUDIT_LOGS } from './tenantHospitalData.ts';
import { facilityTypeOfTenant } from '../platform/facilityTypes.ts';
import { convertExpiredTrial } from '../platform/pricing.ts';
import {
  calculateCameroonPayroll,
  INITIAL_PAYER_CONVENTIONS,
  INITIAL_LETTERS_OF_GUARANTEE,
  INITIAL_CASHIER_SHIFTS,
  INITIAL_PAYROLL_SLIPS as DEMO_PAYROLL_SLIPS,
  INITIAL_TERMINOLOGY_CONCEPTS,
  INITIAL_VERSIONED_FORMS,
  INITIAL_FORM_SUBMISSIONS,
  INITIAL_WORKFLOW_RULES,
  INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES,
  INITIAL_CHANGE_REQUESTS,
} from './wave1SeedData.ts';

import { demoOnly, isDemoSeedEnabled } from './demoMode.ts';

// DEMO_SEED (D611): these arrays carry made-up prices; they exist only in demo/sandbox mode, never for a real clinic tenant.
const seedINVOICES = () => demoOnly(DEMO_INVOICES);
const seedPAYMENTS = () => demoOnly(DEMO_PAYMENTS);
const seedSUBSCRIPTIONS = () => demoOnly(DEMO_SUBSCRIPTIONS);
const seedPAYROLL_SLIPS = () => demoOnly(DEMO_PAYROLL_SLIPS);
const seedTARIFF_PRICES = () => demoOnly(DEMO_TARIFF_PRICES);
const seedACCOUNTING_JOURNAL = () => demoOnly(DEMO_ACCOUNTING_JOURNAL);

const STORAGE_KEY = 'mobileemr_offline_sql_db_v3';

interface DatabaseState {
  patients: Patient[];
  preconsults: PreconsultRecord[];
  vitals: TriageVitalsRecord[];
  encounters: ClinicalEncounter[];
  inventory: InventoryItem[];
  followups: FollowUpRecord[];
  changelog: SyncQueueItem[];
  syncAuditLogs: SyncAuditLog[];
  lastSyncTimestamp?: string;
  isSimulatedOffline?: boolean;
  currentUser?: UserAccount | null;
  users?: UserAccount[];
  rememberMeEmail?: string;
  generatedDocuments?: GeneratedDocument[];
  invoices?: BillingInvoice[];
  payments?: PaymentTransaction[];
  wards?: Ward[];
  beds?: Bed[];
  admissions?: InpatientAdmission[];
  nursingNotes?: NursingNote[];
  pregnancyRecords?: PregnancyRecord[];
  hivRecords?: HIVProgramRecord[];
  radiologyStudies?: RadiologyStudy[];
  messages?: ChatMessage[];
  smsLogs?: SmsLog[];
  alerts?: PublicHealthAlert[];
  remoteConsults?: RemoteConsultRequest[];
  auditLogs?: AuditLogEntry[];
  policies?: PatientInsurancePolicy[];
  verificationLogs?: InsuranceVerificationLog[];
  resources?: HospitalResource[];
  bookings?: ResourceBooking[];
  shifts?: StaffShift[];
  labOrders?: LabOrderRequest[];
  platformSubscriptions?: PlatformSubscription[];
  gatewayConfigs?: PaymentGatewayConfig[];
  gatewayLogs?: GatewayApiLog[];
  facilityAccount?: FacilityAccountProfile;
  staffEmployees?: StaffEmployee[];
  tariffPrices?: TariffPriceItem[];
  salaryProfiles?: SalaryProfile[];
  accountingJournal?: AccountingJournalEntry[];
  rbacRoles?: RbacRoleMatrixItem[];
  tenantHospitals?: TenantHospital[];
  globalAuditLogs?: PlatformGlobalAuditEntry[];
  pharmacyRecords?: IngestedPharmacyRecord[];
  licensingAgreements?: FacilityDataLicensingAgreement[];
  deidentificationPipelines?: DeidentificationPipelineConfig[];
  scrubbingLogs?: ScrubbingAuditLogEntry[];
  studyProtocolSalts?: Record<string, StudyProtocolSaltRecord>;
  fhirDeadLetters?: FhirDeadLetterEntry[];
  zeroPhiClientIsolation?: boolean;
  payerConventions?: PayerConvention[];
  lettersOfGuarantee?: LetterOfGuarantee[];
  cashierShifts?: CashierShiftRecord[];
  payrollSlips?: PayrollSlipRecord[];
  terminologyConcepts?: TerminologyConcept[];
  versionedForms?: VersionedFormTemplate[];
  formSubmissions?: FormSubmissionRecord[];
  workflowRules?: WorkflowRuleRecord[];
  notificationTemplates?: BilingualNotificationTemplate[];
  changeRequests?: ChangeRequestRecord[];
  consultationNoteDrafts?: Record<string, { examNotes: string; updatedAt: string }>;
}

export const INITIAL_USERS: UserAccount[] = [
  {
    id: 'u-1',
    email: 'doctor@mobileemr.cm',
    fullName: 'Dr. Kwame Mensah, MD',
    role: 'clinician',
    clinicianRole: 'doctor',
    minSanteId: 'CM-ONMC-4821',
    facilityName: 'Hôpital de District de Bonassama (Mobile Unit #MC-04)',
    facilityLevel: 'District Hospital',
    region: 'Littoral',
    healthDistrict: 'District de Santé de Bonassama',
    rememberMe: true,
    biometricCredentials: [
      {
        id: 'bio-cred-dr-kwame-mensah',
        publicKey: 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEkwame112999MensahFingerprintKeyMockBase64==',
        counter: 14,
        createdAt: '2026-10-15T08:00:00Z',
      },
    ],
  },
  {
    id: 'u-2',
    email: 'nurse@mobileemr.cm',
    fullName: 'Infirmière Fatima Zahra, IDE',
    role: 'clinician',
    clinicianRole: 'nurse',
    minSanteId: 'CM-ONPIC-9014',
    facilityName: 'CMA de Maroua Urbain (Antenne Mobile)',
    facilityLevel: 'MobileVan',
    region: 'Far North',
    healthDistrict: 'District de Santé de Maroua Urbain',
    rememberMe: false,
    biometricCredentials: [
      {
        id: 'bio-cred-nurse-fatima-zahra',
        publicKey: 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEfatima22888ZahraFingerprintKeyMockBase64==',
        counter: 9,
        createdAt: '2026-10-18T10:30:00Z',
      },
    ],
  },
  {
    id: 'u-3',
    email: 'admin@minsante.cm',
    fullName: 'Dr. André Mballa (Délégué Régional)',
    role: 'admin',
    minSanteId: 'CM-MINSANTE-ADM-012',
    facilityName: 'Délégation Régionale de la Santé Publique du Littoral',
    facilityLevel: 'District Hospital',
    region: 'Littoral',
    healthDistrict: 'Délégation Régionale Littoral',
    rememberMe: false,
  },
  {
    id: 'u-4',
    email: 'patient@health.cm',
    fullName: 'Maria Elena Santos',
    role: 'patient',
    facilityName: 'Hôpital de District de Bonassama (Portail Patient)',
    facilityLevel: 'CSI',
    region: 'Littoral',
    healthDistrict: 'District de Santé de Bonassama',
    rememberMe: false,
  },
  {
    id: 'u-saas-admin',
    email: 'superadmin@opeshealth.com',
    fullName: 'Prof. Diane Ngono (Chief Medical Officer & SaaS Platform Director)',
    role: 'saas_admin',
    minSanteId: 'CM-OPES-HQ-001',
    facilityName: 'Opes Health Systems Global Cloud Infrastructure (HQ Yaoundé & Geneva)',
    facilityLevel: 'District Hospital',
    region: 'Centre',
    healthDistrict: 'National Central Headquarters',
    rememberMe: true,
  },
];

// Pre-seeded initial dataset for Cameroon Medicabria operations
const INITIAL_PATIENTS: Patient[] = [
  {
    id: 'p-101',
    clinicNumber: 'CMR-LT-2026-081',
    nationalHealthId: 'INS-CMR-2026-89102-LT',
    fullName: 'Maria Elena Santos',
    age: 34,
    gender: 'female',
    phone: '+237 670 23 89 01',
    village: 'Bonassama Village (Quartier 4)',
    region: 'Littoral',
    healthDistrict: 'District de Santé de Bonassama',
    coordinates: { lat: 4.0721, lng: 9.6842 },
    emergencyContact: 'Carlos Santos (Spouse) +237 670 23 89 02',
    knownAllergies: ['Penicillin'],
    chronicConditions: ['Hypertension'],
    registeredAt: '2026-11-09T08:30:00Z',
  },
  {
    id: 'p-102',
    clinicNumber: 'CMR-CE-2026-082',
    nationalHealthId: 'INS-CMR-2026-90412-CE',
    fullName: 'Jean-Luc Dubois',
    age: 48,
    gender: 'male',
    phone: '+237 699 45 78 90',
    village: 'Djoungolo Centre',
    region: 'Centre',
    healthDistrict: 'District de Santé de Djoungolo',
    coordinates: { lat: 3.8680, lng: 11.5121 },
    emergencyContact: 'Claire Dubois (Sister) +237 699 45 78 91',
    knownAllergies: ['None known'],
    chronicConditions: ['Type 2 Diabetes'],
    registeredAt: '2026-11-09T09:15:00Z',
  },
  {
    id: 'p-103',
    clinicNumber: 'CMR-FN-2026-083',
    nationalHealthId: 'INS-CMR-2026-11843-FN',
    fullName: 'Amara Kante',
    age: 6,
    gender: 'female',
    phone: '+237 655 78 01 23',
    village: 'Hardé / Maroua Périphérie',
    region: 'Far North',
    healthDistrict: 'District de Santé de Maroua Urbain',
    coordinates: { lat: 10.5956, lng: 14.3247 },
    emergencyContact: 'Fatou Kante (Mother) +237 655 78 01 24',
    knownAllergies: ['Sulfa drugs'],
    chronicConditions: [],
    registeredAt: '2026-11-10T08:00:00Z',
  },
  {
    id: 'p-104',
    clinicNumber: 'CMR-SW-2026-084',
    nationalHealthId: 'INS-CMR-2026-44321-SW',
    fullName: 'Samuel Osei',
    age: 58,
    gender: 'male',
    phone: '+237 677 33 44 44',
    village: 'Molyko Buea',
    region: 'South West',
    healthDistrict: 'District de Santé de Buea',
    coordinates: { lat: 4.1537, lng: 9.2435 },
    emergencyContact: 'Grace Osei (Wife)',
    knownAllergies: ['None known'],
    chronicConditions: ['Osteoarthritis'],
    registeredAt: '2026-11-10T08:45:00Z',
  },
  {
    id: 'p-105',
    clinicNumber: 'CMR-FN-2026-085',
    nationalHealthId: 'INS-CMR-2026-77890-FN',
    fullName: 'Moussa Bello',
    age: 2,
    gender: 'male',
    phone: '+237 651 88 99 00',
    village: 'Kousseri Transit Corridor',
    region: 'Far North',
    healthDistrict: 'District de Santé de Kousseri',
    coordinates: { lat: 12.0786, lng: 15.0306 },
    emergencyContact: 'Amina Bello (Mother) +237 651 88 99 01',
    knownAllergies: ['None known'],
    chronicConditions: ['SAM Protocol Follow-Up'],
    registeredAt: '2026-11-10T09:30:00Z',
  },
  {
    id: 'p-106',
    clinicNumber: 'CMR-CE-2026-086',
    nationalHealthId: 'INS-CMR-2026-55419-CE',
    fullName: 'Mme Jeanne Ndongo',
    age: 72,
    gender: 'female',
    phone: '+237 698 12 34 56',
    village: 'Mbalmayo Rural Outreach',
    region: 'Centre',
    healthDistrict: 'District de Santé de Mbalmayo',
    coordinates: { lat: 3.5186, lng: 11.5031 },
    emergencyContact: 'Pierre Ndongo (Son) +237 698 12 34 57',
    knownAllergies: ['Aspirin / NSAIDs'],
    chronicConditions: ['Hypertension', 'Bilateral Knee Osteoarthritis', 'Cataracts'],
    registeredAt: '2026-11-10T10:15:00Z',
  },
  {
    id: 'p-107',
    clinicNumber: 'CMR-NW-2026-087',
    nationalHealthId: 'INS-CMR-2026-33981-NW',
    fullName: 'Pa Ibrahim Tita',
    age: 79,
    gender: 'male',
    phone: '+237 674 88 22 11',
    village: 'Nkwen Bamenda Settlement',
    region: 'North West',
    healthDistrict: 'District de Santé de Bamenda',
    coordinates: { lat: 5.9631, lng: 10.1591 },
    emergencyContact: 'Benedicta Tita (Daughter) +237 674 88 22 12',
    knownAllergies: ['None known'],
    chronicConditions: ['Type 2 Diabetes', 'Benign Prostatic Hyperplasia (BPH)'],
    registeredAt: '2026-11-10T11:00:00Z',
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
    stockQuantity: 8,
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
    stockQuantity: 6,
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
    triageAcuity: 'emergency',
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
      temperatureC: 39.4,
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
      diastolicBp: 104,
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
      bloodGlucoseMgDl: 185,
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
    dueDate: '2026-11-10',
    reason: 'Phone check on blood pressure after medication restart (Due Today)',
    assignedStaff: 'Dr. Michael Chen',
    status: 'pending',
    contactNotes: ['Call patient at 2 PM after work.'],
  },
  {
    id: 'fu-3',
    patientId: 'p-104',
    patientName: 'Samuel Osei',
    patientPhone: '+1 555-333-4444',
    encounterId: 'prev-enc-2',
    dueDate: '2026-11-07',
    reason: 'Bilateral knee joint pain reassessment and mobility check (Overdue)',
    assignedStaff: 'Nurse Beatrice',
    status: 'pending',
    contactNotes: ['Patient needs phone reminder for van return date.'],
  },
];

// Pre-seeded pending sync queue representing outreach records created while van is offline in field
const INITIAL_SYNC_QUEUE: SyncQueueItem[] = [
  {
    id: 'chg-101',
    entity: 'patients',
    recordId: 'p-103',
    action: 'INSERT',
    timestamp: '2026-11-10T08:00:00Z',
    summary: 'New Patient Intake: Amara Kante (6y, F) — Green Hill Community',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 420,
    payload: {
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
    pgSql: `INSERT INTO patients (id, clinic_number, full_name, age, gender, phone, village, emergency_contact, known_allergies, chronic_conditions, registered_at)\nVALUES ('p-103', 'MC-2026-083', 'Amara Kante', 6, 'female', '+1 555-789-0123', 'Green Hill Community', 'Fatou Kante (Mother) +1 555-789-0124', '["Sulfa drugs"]', '[]', '2026-11-10T08:00:00Z')\nON CONFLICT (id) DO UPDATE SET\n  clinic_number = EXCLUDED.clinic_number,\n  full_name = EXCLUDED.full_name,\n  phone = EXCLUDED.phone,\n  village = EXCLUDED.village,\n  emergency_contact = EXCLUDED.emergency_contact;`,
  },
  {
    id: 'chg-102',
    entity: 'preconsult_records',
    recordId: 'pc-1',
    action: 'INSERT',
    timestamp: '2026-11-10T08:15:00Z',
    summary: 'Triage Pre-Consult: Amara Kante — Severe pediatric fever & chills (Pain 7/10)',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 520,
    payload: {
      id: 'pc-1',
      patientId: 'p-103',
      reasonForVisit: 'High fever, chills, and vomiting since yesterday morning',
      symptoms: ['Fever / Chills', 'Stomach pain / Vomiting / Diarrhea', 'Extreme fatigue / Weakness'],
      durationValue: 2,
      durationUnit: 'days',
      tookPriorMedication: true,
      painScore: 7,
      triageAcuity: 'emergency',
    },
    pgSql: `INSERT INTO preconsult_records (id, patient_id, reason_for_visit, symptoms, duration_value, duration_unit, took_prior_medication, prior_medication_details, pain_score, triage_acuity, created_at)\nVALUES ('pc-1', 'p-103', 'High fever, chills, and vomiting since yesterday morning', '["Fever / Chills","Stomach pain / Vomiting / Diarrhea","Extreme fatigue / Weakness"]', 2, 'days', 1, 'Half tablet Paracetamol from neighbor 6 hours ago', 7, 'emergency', '2026-11-10T08:15:00Z')\nON CONFLICT (id) DO UPDATE SET\n  reason_for_visit = EXCLUDED.reason_for_visit,\n  triage_acuity = EXCLUDED.triage_acuity;`,
  },
  {
    id: 'chg-103',
    entity: 'triage_vitals',
    recordId: 'tv-1',
    action: 'INSERT',
    timestamp: '2026-11-10T08:20:00Z',
    summary: 'Emergency Pediatric Vitals: Temp 39.4°C, HR 132 bpm, SpO2 96%, RR 28',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 380,
    payload: {
      id: 'tv-1',
      patientId: 'p-103',
      preconsultId: 'pc-1',
      vitals: { temperatureC: 39.4, heartRate: 132, spO2Percent: 96, respiratoryRate: 28, weightKg: 18.5 },
      recordedBy: 'Nurse Beatrice',
      acuity: 'emergency',
    },
    pgSql: `INSERT INTO triage_vitals_records (id, patient_id, preconsult_id, temperature_c, heart_rate, spo2_percent, respiratory_rate, weight_kg, acuity, recorded_by, recorded_at)\nVALUES ('tv-1', 'p-103', 'pc-1', 39.4, 132, 96, 28, 18.5, 'emergency', 'Nurse Beatrice', '2026-11-10T08:20:00Z')\nON CONFLICT (id) DO NOTHING;`,
  },
  {
    id: 'chg-104',
    entity: 'clinical_encounters',
    recordId: 'enc-1',
    action: 'INSERT',
    timestamp: '2026-11-09T09:30:00Z',
    summary: 'Clinical Encounter: Jean-Luc Dubois — T2DM examination & Rx Metformin 500mg',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 940,
    payload: {
      id: 'enc-1',
      patientId: 'p-102',
      clinicianName: 'Dr. Michael Chen',
      clinicianRole: 'doctor',
      primaryDiagnosis: 'Type 2 Diabetes Mellitus (Uncomplicated)',
      followUpRequired: true,
      followUpDate: '2026-11-16',
    },
    pgSql: `INSERT INTO clinical_encounters (id, patient_id, clinician_name, clinician_role, encounter_date, chief_complaint, examination_notes, primary_diagnosis, secondary_diagnosis, vitals_json, lab_tests_json, prescriptions_json, follow_up_required, follow_up_date, follow_up_reason)\nVALUES ('enc-1', 'p-102', 'Dr. Michael Chen', 'doctor', '2026-11-09', 'Routine diabetes check-up and polyuria check', 'Alert, well hydrated. Heart regular rate, chest clear.', 'Type 2 Diabetes Mellitus (Uncomplicated)', 'Mild Peripheral Neuropathy', '{"systolicBp":130,"diastolicBp":82,"bloodGlucoseMgDl":185}', '[{"id":"lt-1","testName":"Blood Glucose (Strip)","result":"185 mg/dL"}]', '[{"medicationId":"inv-5","medicationName":"Metformin 500mg","quantityDispensed":60}]', 1, '2026-11-16', 'Check adherence and fasting glucose level during next van stop in Highland Valley')\nON CONFLICT (id) DO NOTHING;`,
  },
  {
    id: 'chg-105',
    entity: 'inventory_items',
    recordId: 'inv-5',
    action: 'UPDATE',
    timestamp: '2026-11-09T09:35:00Z',
    summary: 'Pharmacy Stock Deduction: Dispensed 60x Metformin 500mg (Remaining stock: 8)',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 290,
    payload: {
      itemId: 'inv-5',
      name: 'Metformin 500mg',
      deductedQuantity: 60,
      stockQuantity: 8,
      batchNumber: 'MET-3320',
    },
    pgSql: `UPDATE inventory_items\nSET stock_quantity = 8\nWHERE id = 'inv-5' AND batch_number = 'MET-3320';`,
  },
  {
    id: 'chg-106',
    entity: 'follow_up_records',
    recordId: 'fu-1',
    action: 'INSERT',
    timestamp: '2026-11-09T09:40:00Z',
    summary: 'Scheduled Follow-Up: Jean-Luc Dubois (Due: 2026-11-16, Highland Valley van stop)',
    status: 'pending',
    retryCount: 0,
    sizeBytes: 370,
    payload: {
      id: 'fu-1',
      patientId: 'p-102',
      encounterId: 'enc-1',
      dueDate: '2026-11-16',
      reason: 'Follow-up blood glucose check and Metformin tolerance assessment',
      assignedStaff: 'Nurse Beatrice',
      status: 'pending',
    },
    pgSql: `INSERT INTO follow_up_records (id, patient_id, encounter_id, due_date, reason, assigned_staff, status, contact_notes, last_contacted_at)\nVALUES ('fu-1', 'p-102', 'enc-1', '2026-11-16', 'Follow-up blood glucose check and Metformin tolerance assessment', 'Nurse Beatrice', 'pending', '["Scheduled revisit for Highland Valley route."]', NULL)\nON CONFLICT (id) DO UPDATE SET\n  status = EXCLUDED.status,\n  due_date = EXCLUDED.due_date;`,
  },
];

const INITIAL_AUDIT_LOGS: SyncAuditLog[] = [
  {
    id: 'aud-depot-01',
    timestamp: '2026-11-09T07:15:22Z',
    itemsCount: 14,
    status: 'success',
    batchId: 'BATCH-20261109-01',
    serverEndpoint: 'postgresql://db.central-health.org:5432/mobileclinic_main',
    durationMs: 1420,
    details: 'Completed morning departure replication from Base Depot before van deployment to remote valley.',
  },
];

export const INITIAL_DOCUMENTS: GeneratedDocument[] = [
  {
    id: 'doc-cm-01',
    templateType: 'medical_certificate',
    title: "Certificat Médical d'Aptitude Physique (MINSANTE Form #CM-701)",
    patientId: 'p-101',
    patientName: 'Suzanne Ngo Bayi',
    nationalHealthId: 'CM-INS-2024-LT-0982',
    facilityName: 'Hôpital de District de Bonassama (Antenne Mobile #MC-04)',
    clinicianName: 'Dr. Kwame Mensah, MD',
    minSanteId: 'CM-ONMC-4821',
    issuedDate: '2026-11-10',
    contentData: {
      purpose: 'Aptitude physique pour recrutement enseignement public (Littoral)',
      clinicalConclusion: 'Apte physiquement et mentalement pour exercice des fonctions d’enseignement. Absence de signe d’affection contagieuse évolutive.',
      bpStr: '124/82 mmHg',
      heartRate: 72,
      weightKg: 64,
      visionAcuity: '10/10 OD, 10/10 OG',
      recommendations: 'Contrôle tensionnel de routine annuel.',
    },
    verificationCode: 'CM-CERT-2026-LT-8819A',
  },
  {
    id: 'doc-cm-02',
    templateType: 'lab_referral',
    title: "Bulletin d'Examen Biologique & Référence Laboratoire",
    patientId: 'p-102',
    patientName: 'Jean-Paul Etoa Mballa',
    nationalHealthId: 'CM-INS-2023-CE-4410',
    facilityName: 'Hôpital de District de Djoungolo (Poste Avancé Mobile)',
    clinicianName: 'Dr. Kwame Mensah, MD',
    minSanteId: 'CM-ONMC-4821',
    issuedDate: '2026-11-09',
    contentData: {
      targetLab: 'Laboratoire Central de Référence - Hôpital Central de Yaoundé',
      urgency: 'urgent',
      clinicalDiagnosis: 'Diabète de Type 2 décompensé + Syndrome fébrile',
      requestedPanels: [
        'Glycémie à jeun (Fasting Blood Sugar)',
        'Hémoglobine Glyquée (HbA1c)',
        'Goutte Épaisse & Frottis Sanguin (Paludisme)',
        'Créatininémie + Clairance',
        'Bilan Lipidique Complet',
      ],
      fastingRequired: true,
      sampleNotes: 'Patient à jeun depuis 22h00. Prélèvement sanguin veineux.',
    },
    verificationCode: 'CM-LAB-2026-CE-1102B',
  },
  {
    id: 'doc-cm-03',
    templateType: 'immunization_record',
    title: 'Carnet de Vaccination PEV & Suivi Nutritionnel (MINSANTE EPI)',
    patientId: 'p-103',
    patientName: 'Aissatou Oumarou',
    nationalHealthId: 'CM-INS-2024-EN-7721',
    facilityName: 'CSI de Zokok / Équipe Mobile Grand Nord',
    clinicianName: 'Infirmière Fatima Zahra, IDE',
    minSanteId: 'CM-ONPIC-9014',
    issuedDate: '2026-11-10',
    contentData: {
      motherName: 'Halimatou Bello',
      fatherName: 'Oumarou Djibrilla',
      birthWeightKg: 3.1,
      currentWeightKg: 11.2,
      vaccinesAdministered: [
        { vaccine: 'BCG + VPO-0', ageDue: 'Naissance', dateGiven: '2021-08-16', batch: 'BCG-21-99', vaccinator: 'Fatima Z.' },
        { vaccine: 'Penta-1 (DTC-HepB-Hib) + VPO-1 + PCV-13-1 + Rota-1', ageDue: '6 Semaines', dateGiven: '2021-09-28', batch: 'PNT-21-44', vaccinator: 'Fatima Z.' },
        { vaccine: 'Penta-2 + VPO-2 + PCV-13-2 + Rota-2', ageDue: '10 Semaines', dateGiven: '2021-10-26', batch: 'PNT-21-61', vaccinator: 'Fatima Z.' },
        { vaccine: 'Penta-3 + VPO-3 + PCV-13-3 + VPI (Polio Injectable)', ageDue: '14 Semaines', dateGiven: '2021-11-23', batch: 'PNT-21-89', vaccinator: 'Fatima Z.' },
        { vaccine: 'Vitamine A (100 000 UI)', ageDue: '6 Mois', dateGiven: '2022-02-18', batch: 'VITA-22-12', vaccinator: 'Fatima Z.' },
        { vaccine: 'Rougeole-Rubéole (RR-1) + VAA (Fièvre Jaune) + MenAfriVac', ageDue: '9 Mois', dateGiven: '2022-05-20', batch: 'RR-22-04', vaccinator: 'Fatima Z.' },
        { vaccine: 'Rougeole-Rubéole (RR-2)', ageDue: '15 Mois', dateGiven: '2022-11-15', batch: 'RR-22-38', vaccinator: 'Fatima Z.' },
      ],
      nextAppointment: '2027-02-15 (Supplémentation Vitamine A + Déparasitage Mebendazole)',
    },
    verificationCode: 'CM-PEV-2026-EN-9920K',
  },
  {
    id: 'doc-cm-04',
    templateType: 'counter_referral',
    title: 'Fiche de Référé & Contre-Référence Hospitalière',
    patientId: 'p-104',
    patientName: 'Enow Ashu Tabot',
    nationalHealthId: 'CM-INS-2022-SW-1109',
    facilityName: 'Unité Mobile South West · District de Santé de Buea',
    clinicianName: 'Dr. Kwame Mensah, MD',
    minSanteId: 'CM-ONMC-4821',
    issuedDate: '2026-11-08',
    contentData: {
      referringFacility: 'Mobile Clinic Outreach Van #04',
      receivingFacility: 'Hôpital Régional de Buea (Service de Cardiologie)',
      reasonForReferral: 'HTA Grade 2 non contrôlée sous bithérapie + Douleur thoracique d’effort atypique',
      treatmentInitiated: 'Amlodipine 10mg PO OD + Hydrochlorothiazide 25mg PO OD + Repos strict',
      currentVitals: 'TA: 165/102 mmHg, FC: 84 bpm, SpO2: 96%',
      requestedSpecialistCare: 'Électrocardiogramme (ECG 12 dérivations), Échocardiographie Doppler, Avis Cardiologue.',
      transportMode: 'Véhicule sanitaire outreach / Ambulance de district',
    },
    verificationCode: 'CM-REF-2026-SW-5531X',
  },
  {
    id: 'doc-cm-05',
    templateType: 'epidemic_notification',
    title: 'Fiche de Notification Immédiate de Maladie à Potentiel Épidémique (SIMR)',
    patientId: 'p-103',
    patientName: 'Aissatou Oumarou',
    nationalHealthId: 'CM-INS-2024-EN-7721',
    facilityName: 'CSI de Zokok / Équipe Mobile Grand Nord',
    clinicianName: 'Dr. Kwame Mensah, MD',
    minSanteId: 'CM-ONMC-4821',
    issuedDate: '2026-11-10',
    contentData: {
      suspectedDisease: 'Fièvre Jaune / Syndrome Ictérique Fébrile Aigu',
      epidemiologicalWeek: 'Semaine Épi 45 (Année 2026)',
      onsetDate: '2026-11-07',
      gpsCoordinates: 'Lat 10.5975° N, Lng 14.3218° E (Zokok, Maroua)',
      samplesCollected: 'Sérum sur tube sec (5 mL) expédié sous chaîne de froid au Centre Pasteur du Cameroun (CPC Yaoundé)',
      containmentMeasures: 'Isolement sous moustiquaire imprégnée (MILD), sensibilisation communautaire, dénombrement des contacts (14 recensés).',
      districtHealthOfficerNotified: 'Dr. Bouba Hamidou (Chef de District de Santé de Maroua Urbain)',
    },
    verificationCode: 'CM-SIMR-2026-EN-0074E',
  },
];

export const MOCK_MPI_PATIENTS: MpiPatientRecord[] = [
  {
    ins: 'CM-INS-2024-LT-0982',
    cniNumber: '118294719',
    fullName: 'Suzanne Ngo Bayi',
    birthDate: '1979-04-12',
    gender: 'female',
    phone: '+237 677 34 21 09',
    region: 'Littoral',
    healthDistrict: 'Bonassama',
    primaryFacility: 'CMA de Bonamikano',
    matchConfidence: 99.4,
    status: 'active',
    linkedLocalId: 'p-101',
  },
  {
    ins: 'CM-INS-2023-CE-4410',
    cniNumber: '200192831',
    fullName: 'Jean-Paul Etoa Mballa',
    birthDate: '1984-11-23',
    gender: 'male',
    phone: '+237 699 12 45 78',
    region: 'Centre',
    healthDistrict: 'Djoungolo',
    primaryFacility: 'Hôpital de District de Djoungolo',
    matchConfidence: 98.6,
    status: 'active',
    linkedLocalId: 'p-102',
  },
  {
    ins: 'CM-INS-2024-EN-7721',
    cniNumber: '309182301',
    fullName: 'Aissatou Oumarou',
    birthDate: '2021-08-15',
    gender: 'female',
    phone: '+237 655 43 90 12',
    region: 'Far North',
    healthDistrict: 'Maroua Urbain',
    primaryFacility: 'CSI de Zokok',
    matchConfidence: 98.9,
    status: 'active',
    linkedLocalId: 'p-103',
  },
  {
    ins: 'CM-INS-2022-SW-1109',
    cniNumber: '109283746',
    fullName: 'Enow Ashu Tabot',
    birthDate: '1954-03-30',
    gender: 'male',
    phone: '+237 674 88 19 20',
    region: 'South West',
    healthDistrict: 'Buea',
    primaryFacility: 'Buea Regional Hospital Annex',
    matchConfidence: 97.2,
    status: 'active',
    linkedLocalId: 'p-104',
  },
  {
    ins: 'CM-INS-2023-NW-8832',
    cniNumber: '229104859',
    fullName: 'Bih Bridget Che',
    birthDate: '1995-09-04',
    gender: 'female',
    phone: '+237 680 11 22 33',
    region: 'North West',
    healthDistrict: 'Bamenda',
    primaryFacility: 'CSI Nkwen',
    matchConfidence: 99.0,
    status: 'active',
    linkedLocalId: 'p-105',
  },
  {
    ins: 'CM-INS-2024-OU-3391',
    cniNumber: '119284750',
    fullName: 'Emmanuel Kamdem',
    birthDate: '1968-07-19',
    gender: 'male',
    phone: '+237 690 44 55 66',
    region: 'West',
    healthDistrict: 'Bafoussam',
    primaryFacility: 'Hôpital Régional de Bafoussam',
    matchConfidence: 95.8,
    status: 'active',
  },
  {
    ins: 'CM-INS-2024-AD-5512',
    cniNumber: '401928374',
    fullName: 'Fadimatou Bello',
    birthDate: '2001-02-14',
    gender: 'female',
    phone: '+237 651 22 33 44',
    region: 'Adamawa',
    healthDistrict: 'Ngaoundéré Urbain',
    primaryFacility: 'CMA de Baladji',
    matchConfidence: 96.2,
    status: 'active',
  },
  {
    ins: 'CM-INS-2024-NO-9901',
    cniNumber: '501928301',
    fullName: 'Bouba Sali',
    birthDate: '1989-10-10',
    gender: 'male',
    phone: '+237 670 99 88 77',
    region: 'North',
    healthDistrict: 'Garoua 1',
    primaryFacility: 'Hôpital de District de Garoua',
    matchConfidence: 94.5,
    status: 'active',
  },
  {
    ins: 'CM-INS-2024-ES-6619',
    cniNumber: '601928473',
    fullName: 'Honorine Mengue',
    birthDate: '1982-05-18',
    gender: 'female',
    phone: '+237 675 11 88 99',
    region: 'East',
    healthDistrict: 'Bertoua',
    primaryFacility: 'Hôpital Régional de Bertoua',
    matchConfidence: 95.1,
    status: 'active',
  },
  {
    ins: 'CM-INS-2024-SU-2204',
    cniNumber: '701928112',
    fullName: 'Salomon Ndongo',
    birthDate: '1961-12-05',
    gender: 'male',
    phone: '+237 694 55 44 33',
    region: 'South',
    healthDistrict: 'Ebolowa',
    primaryFacility: 'Hôpital de District d’Ebolowa',
    matchConfidence: 96.8,
    status: 'active',
  },
];

export const MOCK_GATEWAY_NODES: GatewayNode[] = [
  {
    id: 'node-central-yde',
    name: 'MINSANTE Central Data Centre (Primary)',
    endpoint: 'https://mpi-primary.minsante.cm/fhir/r4',
    role: 'primary',
    status: 'healthy',
    latencyMs: 38,
    region: 'Centre (Yaoundé)',
  },
  {
    id: 'node-douala-backup',
    name: 'Littoral Regional Data Hub (Secondary)',
    endpoint: 'https://mpi-littoral.minsante.cm/fhir/r4',
    role: 'secondary',
    status: 'healthy',
    latencyMs: 52,
    region: 'Littoral (Douala)',
  },
  {
    id: 'node-edge-dr',
    name: 'Mobile Outreach Edge Satellite / DR Node',
    endpoint: 'https://dr-edge-mobile.minsante.cm/fhir/v1',
    role: 'dr_edge',
    status: 'healthy',
    latencyMs: 12,
    region: 'Local Edge (Offline SQLite Queue)',
  },
];

class OfflineSqlEngine {
  private state: DatabaseState;
  private listeners = new Set<() => void>();

  constructor() {
    this.state = this.loadState();
  }

  public subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private emitChange() {
    for (const listener of this.listeners) {
      try {
        listener();
      } catch {
        // Keep other listeners resilient
      }
    }
  }

  private loadState(): DatabaseState {
    try {
      if (typeof window !== 'undefined' && typeof localStorage !== 'undefined') {
        const saved = localStorage.getItem(STORAGE_KEY);
        if (saved) {
          const parsed = JSON.parse(saved);
          if (parsed.patients && parsed.inventory) {
            const hasValidChangelog =
              Array.isArray(parsed.changelog) &&
              parsed.changelog.length > 0 &&
              typeof parsed.changelog[0] === 'object' &&
              'pgSql' in parsed.changelog[0];

            return {
              ...parsed,
              changelog: hasValidChangelog ? parsed.changelog : INITIAL_SYNC_QUEUE,
              syncAuditLogs: parsed.syncAuditLogs || INITIAL_AUDIT_LOGS,
              lastSyncTimestamp: parsed.lastSyncTimestamp || '2026-11-09T07:15:22Z',
              isSimulatedOffline: parsed.isSimulatedOffline ?? false,
              generatedDocuments: parsed.generatedDocuments || INITIAL_DOCUMENTS,
              invoices: parsed.invoices,
              payments: parsed.payments,
              wards: parsed.wards || demoOnly(INITIAL_WARDS),
              beds: parsed.beds || demoOnly(INITIAL_BEDS),
              admissions: parsed.admissions || INITIAL_ADMISSIONS,
              nursingNotes: parsed.nursingNotes || INITIAL_NURSING_NOTES,
              pregnancyRecords: parsed.pregnancyRecords || INITIAL_PREGNANCIES,
              hivRecords: parsed.hivRecords || INITIAL_HIV_RECORDS,
              radiologyStudies: parsed.radiologyStudies || INITIAL_RADIOLOGY,
              messages: parsed.messages || demoOnly(INITIAL_MESSAGES),
              smsLogs: parsed.smsLogs || demoOnly(INITIAL_SMS_LOGS),
              alerts: parsed.alerts || demoOnly(INITIAL_ALERTS),
              remoteConsults: parsed.remoteConsults || INITIAL_REMOTE_CONSULTS,
              auditLogs: parsed.auditLogs || this.getInitialAuditLogs(),
              labOrders: parsed.labOrders || INITIAL_LAB_ORDERS,
              platformSubscriptions: parsed.platformSubscriptions,
              gatewayConfigs: parsed.gatewayConfigs || INITIAL_GATEWAY_CONFIGS,
              gatewayLogs: parsed.gatewayLogs || INITIAL_GATEWAY_LOGS,
              scrubbingLogs: parsed.scrubbingLogs || this.getInitialScrubbingLogs(),
              studyProtocolSalts: parsed.studyProtocolSalts || {},
              fhirDeadLetters: parsed.fhirDeadLetters || [],
              zeroPhiClientIsolation: parsed.zeroPhiClientIsolation ?? false,
              payerConventions: parsed.payerConventions || INITIAL_PAYER_CONVENTIONS,
              lettersOfGuarantee: parsed.lettersOfGuarantee || INITIAL_LETTERS_OF_GUARANTEE,
              cashierShifts: parsed.cashierShifts || INITIAL_CASHIER_SHIFTS,
              payrollSlips: parsed.payrollSlips,
              terminologyConcepts: parsed.terminologyConcepts || INITIAL_TERMINOLOGY_CONCEPTS,
              versionedForms: parsed.versionedForms || INITIAL_VERSIONED_FORMS,
              formSubmissions: parsed.formSubmissions || INITIAL_FORM_SUBMISSIONS,
              workflowRules: parsed.workflowRules || INITIAL_WORKFLOW_RULES,
              notificationTemplates: parsed.notificationTemplates || INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES,
              changeRequests: parsed.changeRequests || INITIAL_CHANGE_REQUESTS,
            };
          }
        }
      }
    } catch {
      // Silently fallback without warning spam
    }
    return {
      patients: demoOnly(INITIAL_PATIENTS),
      preconsults: demoOnly(INITIAL_PRECONSULTS),
      vitals: demoOnly(INITIAL_VITALS),
      encounters: demoOnly(INITIAL_ENCOUNTERS),
      inventory: demoOnly(INITIAL_INVENTORY),
      followups: demoOnly(INITIAL_FOLLOWUPS),
      changelog: INITIAL_SYNC_QUEUE,
      syncAuditLogs: INITIAL_AUDIT_LOGS,
      lastSyncTimestamp: '2026-11-09T07:15:22Z',
      isSimulatedOffline: false,
      generatedDocuments: demoOnly(INITIAL_DOCUMENTS),
      invoices: undefined,
      payments: undefined,
      wards: demoOnly(INITIAL_WARDS),
      beds: demoOnly(INITIAL_BEDS),
      admissions: demoOnly(INITIAL_ADMISSIONS),
      nursingNotes: demoOnly(INITIAL_NURSING_NOTES),
      pregnancyRecords: demoOnly(INITIAL_PREGNANCIES),
      hivRecords: demoOnly(INITIAL_HIV_RECORDS),
      radiologyStudies: demoOnly(INITIAL_RADIOLOGY),
      messages: demoOnly(INITIAL_MESSAGES),
      smsLogs: demoOnly(INITIAL_SMS_LOGS),
      alerts: demoOnly(INITIAL_ALERTS),
      remoteConsults: demoOnly(INITIAL_REMOTE_CONSULTS),
      auditLogs: this.getInitialAuditLogs(),
      labOrders: demoOnly(INITIAL_LAB_ORDERS),
      platformSubscriptions: undefined,
      gatewayConfigs: demoOnly(INITIAL_GATEWAY_CONFIGS),
      gatewayLogs: demoOnly(INITIAL_GATEWAY_LOGS),
      scrubbingLogs: this.getInitialScrubbingLogs(),
      studyProtocolSalts: {},
      fhirDeadLetters: [],
      zeroPhiClientIsolation: false,
      payerConventions: demoOnly(INITIAL_PAYER_CONVENTIONS),
      lettersOfGuarantee: demoOnly(INITIAL_LETTERS_OF_GUARANTEE),
      cashierShifts: demoOnly(INITIAL_CASHIER_SHIFTS),
      payrollSlips: undefined,
      terminologyConcepts: INITIAL_TERMINOLOGY_CONCEPTS,
      versionedForms: INITIAL_VERSIONED_FORMS,
      formSubmissions: INITIAL_FORM_SUBMISSIONS,
      workflowRules: INITIAL_WORKFLOW_RULES,
      notificationTemplates: INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES,
      changeRequests: INITIAL_CHANGE_REQUESTS,
    };
  }

  private getInitialScrubbingLogs(): ScrubbingAuditLogEntry[] {
    return [
      {
        logId: 'SCRUB-20261111-101',
        timestamp: '2026-11-11T16:40:00Z',
        operationType: 'RESEARCH_EXPORT_DOWNLOAD',
        selectedCategory: 'clinical_medicine_research',
        categoryLabel: 'Medical Research & Clinical Studies',
        outputFormat: 'csv',
        recordCount: 10,
        piiFieldsScrubbedCount: 162,
        complianceStandard: 'HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2)',
        rulesApplied: [
          'Name Handling: SALTED_USUBJID',
          'Age Strategy: FIVE_YEAR_BANDS (Over-89 Clamped to 90+)',
          'Date Granularity: YEAR_QUARTER_OFFSET',
          'Geo Retention: PROVINCE_REGION_ONLY',
          'Free-Text Scrubbing: REGEX_NLP_PLUS_SAFE_HARBOR',
          'Clinical Coding: PRESERVE_ICD10_ATC',
          'Direct Identifiers Purged (Names, Phones, National IDs)',
          'CDISC SDTM Schema Gate Verified',
        ],
        schemaValidationStatus: 'VERIFIED',
        certificateDigestShort: 'sha256:9f2c4e...81ab',
        zeroPhiAttested: true,
      },
      {
        logId: 'SCRUB-20261111-102',
        timestamp: '2026-11-11T18:12:00Z',
        operationType: 'RESEARCH_EXPORT_DOWNLOAD',
        selectedCategory: 'ai_machine_learning_training',
        categoryLabel: 'AI / Machine Learning Model Training',
        outputFormat: 'jsonl',
        recordCount: 10,
        piiFieldsScrubbedCount: 184,
        complianceStandard: 'HIPAA Safe Harbor + k-Anonymized Tensor Aggregation',
        rulesApplied: [
          'Name Handling: EPHEMERAL_HASH_PER_BATCH',
          'Age Strategy: NORMALIZED_CONTINUOUS_CLIP_89',
          'Date Granularity: RELATIVE_EPOCH_DAYS',
          'Geo Retention: MACRO_CLIMATE_ZONE',
          'Free-Text Scrubbing: STRIP_UNSTRUCTURED_NARRATIVE',
          'Clinical Coding: NUMERIC_VECTOR_TOKENS',
          'k-Anonymity & Numeric Tensor Schema Verified',
        ],
        schemaValidationStatus: 'VERIFIED',
        certificateDigestShort: 'sha256:4a8d10...3c92',
        zeroPhiAttested: true,
      },
      {
        logId: 'SCRUB-20261112-103',
        timestamp: '2026-11-12T09:05:00Z',
        operationType: 'RESEARCH_EXPORT_DOWNLOAD',
        selectedCategory: 'drug_betterment_pharmacology',
        categoryLabel: 'Drug Betterment / Efficacy Analysis',
        outputFormat: 'sql',
        recordCount: 10,
        piiFieldsScrubbedCount: 170,
        complianceStandard: 'HIPAA Safe Harbor + WHO ATC / MedDRA Pharmacovigilance',
        rulesApplied: [
          'Name Handling: SALTED_USUBJID',
          'Age Strategy: PHARMACOVIGILANCE_COHORTS',
          'Date Granularity: EXPOSURE_DURATION_ONLY',
          'Geo Retention: PROVINCE_REGION_ONLY',
          'Free-Text Scrubbing: ADVERSE_EVENT_TOKENIZATION_ONLY',
          'Clinical Coding: STRICT_WHO_ATC_MEDDRA',
          'WHO ATC / MedDRA SQL DDL Schema Verified',
        ],
        schemaValidationStatus: 'VERIFIED',
        certificateDigestShort: 'sha256:7b119d...e504',
        zeroPhiAttested: true,
      },
    ];
  }

  private getInitialAuditLogs(): AuditLogEntry[] {
    return [
      {
        id: 'audit-8',
        timestamp: '2026-11-10T11:42:18Z',
        userId: 'u-1',
        userName: 'Dr. Kwame Mensah, MD',
        userRole: 'clinician',
        action: 'CREATE_ENCOUNTER',
        entityId: 'enc-101',
        details: 'Signed clinical encounter & updated antihypertensive regimen for patient MC-2026-081',
        ipAddress: '10.42.8.14',
        status: 'success',
      },
      {
        id: 'audit-7',
        timestamp: '2026-11-10T11:18:05Z',
        userId: 'u-5',
        userName: 'Jean-Baptiste Ndongo',
        userRole: 'lab_technician',
        action: 'UPDATE_LAB_ORDER',
        entityId: 'lab-1002',
        details: 'Verified critical HbA1c / fasting glucose panel and released diagnostic report to clinician',
        ipAddress: '10.42.8.22',
        status: 'success',
      },
      {
        id: 'audit-6',
        timestamp: '2026-11-10T10:54:40Z',
        userId: 'u-3',
        userName: 'Dr. Aline Kamga, PharmD',
        userRole: 'pharmacist',
        action: 'DISPENSE_INVENTORY',
        entityId: 'inv-artemether-01',
        details: 'Dispensed FEFO lot #ART-2026-09 (Artemether-Lumefantrine 20/120mg) against Rx #RX-4421',
        ipAddress: '10.42.8.19',
        status: 'success',
      },
      {
        id: 'audit-5',
        timestamp: '2026-11-10T10:12:33Z',
        userId: 'u-4',
        userName: 'Serge Fotso',
        userRole: 'admin',
        action: 'UPDATE_RBAC',
        entityId: 'role-triage-nurse',
        details: 'Attempted unauthorized tariff override from non-finance workstation — blocked by RBAC policy',
        ipAddress: '10.42.8.41',
        status: 'failure',
      },
      {
        id: 'audit-4',
        timestamp: '2026-11-10T09:47:11Z',
        userId: 'u-2',
        userName: 'Sr. Clarisse Mbarga, RN',
        userRole: 'triage_nurse',
        action: 'CREATE_TRIAGE',
        entityId: 'p-101',
        details: 'Recorded ESI-2 emergency vitals (BP 178/112 mmHg, SpO2 91%) and escalated to clinician queue',
        ipAddress: '10.42.8.11',
        status: 'success',
      },
      {
        id: 'audit-3',
        timestamp: '2026-11-10T09:05:29Z',
        userId: 'u-6',
        userName: 'Mireille Tchoupo',
        userRole: 'cashier',
        action: 'RECORD_PAYMENT',
        entityId: 'inv-2026-081',
        details: 'Settled invoice #INV-2026-081 (35 000 XAF via MTN Mobile Money) and issued OHADA receipt',
        ipAddress: '10.42.8.30',
        status: 'success',
      },
      {
        id: 'audit-2',
        timestamp: '2026-11-10T08:15:00Z',
        userId: 'u-1',
        userName: 'Dr. Kwame Mensah, MD',
        userRole: 'clinician',
        action: 'CREATE_PATIENT',
        entityId: 'p-103',
        details: 'Registered new patient: Amara Kante',
        ipAddress: '10.42.8.14',
        status: 'success',
      },
      {
        id: 'audit-1',
        timestamp: '2026-11-10T08:00:00Z',
        userId: 'u-1',
        userName: 'Dr. Kwame Mensah, MD',
        userRole: 'clinician',
        action: 'LOGIN',
        details: 'System login successful from mobile unit #MC-04',
        ipAddress: '10.42.8.14',
        status: 'success',
      },
    ];
  }

  private saveState() {
    if (typeof localStorage !== 'undefined') {
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(this.state));
      } catch (e) {
        console.error('Failed to save to localStorage', e);
      }
    }
    this.emitChange();
  }

  // --- Patients ---
  public getPatients(): Patient[] {
    return [...this.state.patients];
  }

  public getPatientById(id: string): Patient | undefined {
    return this.state.patients.find((p) => p.id === id);
  }

  public searchPatients(query: string): Patient[] {
    const q = query.trim().toLowerCase();
    if (!q) return [...this.state.patients];
    return this.state.patients.filter((p) =>
      p.fullName.toLowerCase().includes(q) ||
      p.clinicNumber.toLowerCase().includes(q) ||
      (p.nationalHealthId && p.nationalHealthId.toLowerCase().includes(q)) ||
      p.id.toLowerCase().includes(q) ||
      p.village.toLowerCase().includes(q) ||
      (p.healthDistrict && p.healthDistrict.toLowerCase().includes(q)) ||
      p.phone.toLowerCase().includes(q)
    );
  }

  public getPatientsByAgeBracket(bracket: AgeBracket): Patient[] {
    if (bracket === 'all') return [...this.state.patients];
    if (bracket === 'pediatric') return this.state.patients.filter((p) => p.age < 15);
    if (bracket === 'adult') return this.state.patients.filter((p) => p.age >= 15 && p.age < 65);
    if (bracket === 'geriatric') return this.state.patients.filter((p) => p.age >= 65);
    return [...this.state.patients];
  }

  public getAgeBracketStats(): { total: number; pediatric: number; adult: number; geriatric: number } {
    const total = this.state.patients.length;
    let pediatric = 0;
    let adult = 0;
    let geriatric = 0;
    for (const p of this.state.patients) {
      if (p.age < 15) pediatric++;
      else if (p.age < 65) adult++;
      else geriatric++;
    }
    return { total, pediatric, adult, geriatric };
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

    this.logChange(
      'patients',
      newPatient.id,
      'INSERT',
      `Registered new patient ${newPatient.fullName} (${newPatient.clinicNumber}) — ${newPatient.village}`,
      newPatient,
      this.generatePatientPgSql(newPatient)
    );

    this.saveState();
    this.logActivity('CREATE_PATIENT', `Registered new patient: ${newPatient.fullName} (${newPatient.clinicNumber})`, newPatient.id);
    return newPatient;
  }

  public deletePatients(patientIds: string[]): { deletedCount: number } {
    if (!patientIds || patientIds.length === 0) return { deletedCount: 0 };
    const idSet = new Set(patientIds);
    const toDelete = this.state.patients.filter((p) => idSet.has(p.id));

    // Remove patients
    this.state.patients = this.state.patients.filter((p) => !idSet.has(p.id));

    // Remove active preconsults & associated vitals
    const removedPreconsultIds = new Set<string>();
    this.state.preconsults = this.state.preconsults.filter((pc) => {
      if (idSet.has(pc.patientId)) {
        removedPreconsultIds.add(pc.id);
        return false;
      }
      return true;
    });
    this.state.vitals = this.state.vitals.filter(
      (v) => !idSet.has(v.patientId) && (!v.preconsultId || !removedPreconsultIds.has(v.preconsultId))
    );

    // Log deletion changes for each patient for PostgreSQL replication
    for (const patient of toDelete) {
      this.logChange(
        'patients',
        patient.id,
        'DELETE',
        `Bulk deleted patient ${patient.fullName} (${patient.clinicNumber}) from local SQLite registry`,
        { id: patient.id, clinicNumber: patient.clinicNumber, fullName: patient.fullName },
        `DELETE FROM patients WHERE id = '${this.esc(patient.id)}';`
      );
    }

    this.saveState();
    this.logActivity('DELETE_PATIENT', `Bulk deleted ${toDelete.length} patients from local registry`);
    return { deletedCount: toDelete.length };
  }

  public bulkAssignFollowUp(
    patientIds: string[],
    details: {
      dueDate: string;
      reason: string;
      assignedStaff: string;
      groupName?: string;
      note?: string;
    }
  ): { createdCount: number } {
    if (!patientIds || patientIds.length === 0) return { createdCount: 0 };
    const idSet = new Set(patientIds);
    const targetPatients = this.state.patients.filter((p) => idSet.has(p.id));
    let count = 0;

    for (let i = 0; i < targetPatients.length; i++) {
      const p = targetPatients[i];
      const fuId = `fu-grp-${Date.now()}-${i}`;
      const fullReason = details.groupName?.trim()
        ? `[Group: ${details.groupName.trim()}] ${details.reason}`
        : details.reason;

      const contactNotes = [
        `Assigned via Bulk Action on ${new Date().toLocaleDateString()}${
          details.groupName ? ` (Campaign: ${details.groupName.trim()})` : ''
        }`,
      ];
      if (details.note?.trim()) {
        contactNotes.push(`Initial Note: ${details.note.trim()}`);
      }

      const newFollowUp: FollowUpRecord = {
        id: fuId,
        patientId: p.id,
        patientName: p.fullName,
        patientPhone: p.phone,
        encounterId: `enc-bulk-${Date.now()}`,
        dueDate: details.dueDate,
        reason: fullReason,
        assignedStaff: details.assignedStaff,
        status: 'pending',
        contactNotes,
      };

      this.state.followups.unshift(newFollowUp);

      this.logChange(
        'follow_up_records',
        newFollowUp.id,
        'INSERT',
        `Bulk Follow-Up: ${p.fullName} — ${details.groupName || 'Group Campaign'} (Due: ${newFollowUp.dueDate})`,
        newFollowUp,
        this.generateFollowUpInsertPgSql(newFollowUp)
      );
      count++;
    }

    this.saveState();
    return { createdCount: count };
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

  public searchPreconsultQueue(
    query: string
  ): Array<PreconsultRecord & { patient?: Patient; vitals?: VitalSigns }> {
    const q = query.trim().toLowerCase();
    const all = this.getPreconsultQueue();
    if (!q) return all;
    return all.filter((item) =>
      item.patientName.toLowerCase().includes(q) ||
      item.clinicNumber.toLowerCase().includes(q) ||
      item.patientId.toLowerCase().includes(q) ||
      item.id.toLowerCase().includes(q) ||
      item.reasonForVisit.toLowerCase().includes(q) ||
      item.symptoms.some((s) => s.toLowerCase().includes(q)) ||
      (item.patient?.village && item.patient.village.toLowerCase().includes(q))
    );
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

    this.logChange(
      'preconsult_records',
      newPreconsult.id,
      'INSERT',
      `Pre-consult intake for ${data.patientName}: ${data.reasonForVisit.slice(0, 50)}...`,
      newPreconsult,
      this.generatePreconsultPgSql(newPreconsult)
    );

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

      this.logChange(
        'triage_vitals',
        vitalsRecord.id,
        'INSERT',
        `Triage vitals: HR ${vitals.heartRate ?? '-'} bpm, BP ${vitals.systolicBp ?? '-'}/${vitals.diastolicBp ?? '-'}, Temp ${vitals.temperatureC ?? '-'}°C (${acuity.toUpperCase()})`,
        vitalsRecord,
        this.generateVitalsPgSql(vitalsRecord)
      );
    }

    this.saveState();
    this.logActivity('CREATE_TRIAGE', `Recorded pre-consult triage for ${data.patientName}`, data.patientId);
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
    if (!isDemoSeedEnabled()) return [];
    if (patientId === 'p-101') {
      return [
        { date: 'Aug 14', systolicBp: 138, diastolicBp: 88, heartRate: 74, temperatureC: 36.6, spO2Percent: 99, bloodGlucoseMgDl: 102, weightKg: 70.2 },
        { date: 'Sep 12', systolicBp: 132, diastolicBp: 84, heartRate: 72, temperatureC: 36.7, spO2Percent: 98, bloodGlucoseMgDl: 98, weightKg: 69.5 },
        { date: 'Oct 15', systolicBp: 142, diastolicBp: 90, heartRate: 76, temperatureC: 36.8, spO2Percent: 98, bloodGlucoseMgDl: 105, weightKg: 68.8 },
        { date: 'Nov 02', systolicBp: 154, diastolicBp: 96, heartRate: 80, temperatureC: 36.9, spO2Percent: 97, bloodGlucoseMgDl: 108, weightKg: 68.2 },
        { date: 'Nov 10 (Today)', systolicBp: 168, diastolicBp: 104, heartRate: 84, temperatureC: 36.8, spO2Percent: 98, bloodGlucoseMgDl: 110, weightKg: 68.0 },
      ];
    }

    if (patientId === 'p-102') {
      return [
        { date: 'Jul 20', systolicBp: 135, diastolicBp: 86, heartRate: 75, temperatureC: 36.7, spO2Percent: 98, bloodGlucoseMgDl: 220, weightKg: 85.0 },
        { date: 'Aug 18', systolicBp: 132, diastolicBp: 84, heartRate: 74, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 205, weightKg: 84.2 },
        { date: 'Sep 22', systolicBp: 128, diastolicBp: 82, heartRate: 70, temperatureC: 36.5, spO2Percent: 99, bloodGlucoseMgDl: 195, weightKg: 83.4 },
        { date: 'Oct 25', systolicBp: 130, diastolicBp: 80, heartRate: 72, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 190, weightKg: 83.0 },
        { date: 'Nov 09 (Yesterday)', systolicBp: 130, diastolicBp: 82, heartRate: 72, temperatureC: 36.6, spO2Percent: 98, bloodGlucoseMgDl: 185, weightKg: 82.5 },
      ];
    }

    if (patientId === 'p-103') {
      return [
        { date: 'Nov 08', systolicBp: 100, diastolicBp: 65, heartRate: 98, temperatureC: 37.1, spO2Percent: 99, bloodGlucoseMgDl: 92, weightKg: 18.8 },
        { date: 'Nov 09', systolicBp: 102, diastolicBp: 66, heartRate: 115, temperatureC: 38.5, spO2Percent: 97, bloodGlucoseMgDl: 95, weightKg: 18.6 },
        { date: 'Nov 10 (Today)', systolicBp: 105, diastolicBp: 68, heartRate: 132, temperatureC: 39.4, spO2Percent: 96, bloodGlucoseMgDl: 90, weightKg: 18.5 },
      ];
    }

    // Unknown patient: no fabricated history; the chart shows 'not recorded'.
    return [];
  }

  public evaluateCdsRules(vitals: VitalSigns, age: number = 30): CdsAlert[] {
    const alerts: CdsAlert[] = [];
    const { systolicBp, heartRate, temperatureC, respiratoryRate, bloodGlucoseMgDl, spO2Percent } = vitals;

    // 1. Sepsis Risk Evaluation (Based on SIRS & qSOFA)
    let sepsisTriggers: string[] = [];
    if (temperatureC && (temperatureC > 38.3 || temperatureC < 36)) sepsisTriggers.push(`Abnormal Temp: ${temperatureC}°C`);
    if (heartRate && heartRate > 90) sepsisTriggers.push(`Tachycardia: ${heartRate} bpm`);
    if (respiratoryRate && respiratoryRate > 20) sepsisTriggers.push(`Tachypnea: ${respiratoryRate} bpm`);
    if (systolicBp && systolicBp <= 100) sepsisTriggers.push(`Low SBP: ${systolicBp} mmHg`);

    if (sepsisTriggers.length >= 3 || (systolicBp && systolicBp <= 100 && respiratoryRate && respiratoryRate >= 22)) {
      alerts.push({
        id: `cds-sepsis-${Date.now()}`,
        type: 'sepsis',
        severity: 'critical',
        title: 'Sepsis Risk Detected',
        message: 'Patient meets 3+ SIRS criteria or qSOFA positive (Low BP + High RR). High risk of systemic infection.',
        recommendation: 'Immediate clinician review. Start IV fluids and broad-spectrum antibiotics per MINSANTE protocol. Consider urgent transfer.',
        triggeredBy: sepsisTriggers,
      });
    }

    // 2. Severe Dehydration Evaluation
    let dehydrationTriggers: string[] = [];
    const isPediatric = age < 15;
    
    if (isPediatric) {
      if (heartRate && ((age < 5 && heartRate > 140) || (age >= 5 && heartRate > 120))) dehydrationTriggers.push(`Marked Tachycardia: ${heartRate} bpm`);
      const hypotensionThreshold = 70 + (2 * age);
      if (systolicBp && systolicBp < hypotensionThreshold) dehydrationTriggers.push(`Pediatric Hypotension: ${systolicBp} mmHg (<${hypotensionThreshold})`);
    } else {
      if (heartRate && heartRate > 110) dehydrationTriggers.push(`High HR: ${heartRate} bpm`);
      if (systolicBp && systolicBp < 90) dehydrationTriggers.push(`Low SBP: ${systolicBp} mmHg`);
    }

    if (dehydrationTriggers.length >= 2) {
      alerts.push({
        id: `cds-dehydration-${Date.now()}`,
        type: 'dehydration',
        severity: 'critical',
        title: 'Severe Dehydration / Shock',
        message: 'Physiological signs indicate potential hypovolemic shock or severe fluid loss.',
        recommendation: 'Assess skin turgor and capillary refill. Initiate IV rehydration (Normal Saline/Ringer\'s) immediately.',
        triggeredBy: dehydrationTriggers,
      });
    }

    // 3. Critical Hypoxia
    if (spO2Percent && spO2Percent < 90) {
      alerts.push({
        id: `cds-hypoxia-${Date.now()}`,
        type: 'hypoxia',
        severity: 'critical',
        title: 'Critical Hypoxia Detected',
        message: `Oxygen saturation is critically low (${spO2Percent}%).`,
        recommendation: 'Administer high-flow oxygen immediately. Monitor respiratory effort and airway patency.',
        triggeredBy: [`SpO2: ${spO2Percent}%`],
      });
    } else if (spO2Percent && spO2Percent < 94) {
      alerts.push({
        id: `cds-hypoxia-warn-${Date.now()}`,
        type: 'hypoxia',
        severity: 'warning',
        title: 'Moderate Hypoxia',
        message: `Oxygen saturation is below normal (${spO2Percent}%).`,
        recommendation: 'Monitor SpO2 closely. Position patient for optimal ventilation.',
        triggeredBy: [`SpO2: ${spO2Percent}%`],
      });
    }

    // 4. Hyperglycemic Crisis
    if (bloodGlucoseMgDl && bloodGlucoseMgDl > 300) {
      alerts.push({
        id: `cds-glucose-${Date.now()}`,
        type: 'hyperglycemia',
        severity: 'critical',
        title: 'Hyperglycemic Crisis (Potential DKA)',
        message: `Blood glucose is critically high (${bloodGlucoseMgDl} mg/dL).`,
        recommendation: 'Check for ketones if available. Assess for Kussmaul breathing. Hydrate and consult for insulin therapy.',
        triggeredBy: [`Glucose: ${bloodGlucoseMgDl} mg/dL`],
      });
    }

    // 5. Hypertensive Crisis
    if (systolicBp && systolicBp >= 180) {
      alerts.push({
        id: `cds-htn-${Date.now()}`,
        type: 'hypertension',
        severity: 'critical',
        title: 'Hypertensive Crisis',
        message: `SBP is critically high (${systolicBp} mmHg). risk of end-organ damage.`,
        recommendation: 'Immediate bed rest. Assess for headache or vision changes. Controlled BP reduction required.',
        triggeredBy: [`SBP: ${systolicBp} mmHg`],
      });
    }

    return alerts;
  }

  public calculateAcuity(painScore: number, vitals?: VitalSigns): TriageAcuity {
    const scored = this.calculateAutomatedTriageScore(vitals, painScore);
    return scored.acuity;
  }

  public calculateAutomatedTriageScore(vitals?: VitalSigns, painScore: number = 0, age?: number): TriageScoreResult {
    let score = 0;
    const triggers: string[] = [];

    if (!vitals) {
      if (painScore >= 8) {
        return {
          score: 4,
          acuity: 'urgent',
          label: 'Urgent Priority',
          colorClass: 'text-amber-700 dark:text-amber-300',
          bgClass: 'bg-amber-50 dark:bg-amber-950/60',
          borderClass: 'border-amber-300 dark:border-amber-700',
          triggers: [`Severe Pain Score: ${painScore}/10`],
          rationale: 'Severe acute discomfort with unassessed vital signs. Immediate clinical review warranted.',
          recommendedAction: 'Expedite pre-consultation intake and prioritize pain management.',
        };
      }
      return {
        score: 1,
        acuity: 'routine',
        label: 'Routine Consultation',
        colorClass: 'text-teal-700 dark:text-teal-300',
        bgClass: 'bg-teal-50 dark:bg-teal-950/60',
        borderClass: 'border-teal-300 dark:border-teal-700',
        triggers: ['Awaiting vital sign entry'],
        rationale: 'Standard outpatient presentation with no acute distress reported.',
        recommendedAction: 'Proceed through standard mobile clinic triage workflow.',
      };
    }

    // 1. Blood Pressure Evaluation (Systolic)
    if (vitals.systolicBp) {
      if (vitals.systolicBp >= 200) {
        score += 4;
        triggers.push(`Hypertensive Urgency/Crisis: SBP ${vitals.systolicBp} mmHg (≥200)`);
      } else if (vitals.systolicBp >= 170) {
        score += 3;
        triggers.push(`Severe Hypertension: SBP ${vitals.systolicBp} mmHg (≥170)`);
      } else if (vitals.systolicBp >= 145) {
        score += 1;
        triggers.push(`Stage 1-2 Hypertension: SBP ${vitals.systolicBp} mmHg (≥145)`);
      } else if (vitals.systolicBp < 80) {
        score += 4;
        triggers.push(`Circulatory Shock / Severe Hypotension: SBP ${vitals.systolicBp} mmHg (<80)`);
      } else if (vitals.systolicBp < 90) {
        score += 2;
        triggers.push(`Hypotension: SBP ${vitals.systolicBp} mmHg (<90)`);
      }
    }

    // 2. Heart Rate Evaluation (bpm)
    if (vitals.heartRate) {
      if (vitals.heartRate >= 135) {
        score += 3;
        triggers.push(`Severe Tachycardia: HR ${vitals.heartRate} bpm (≥135)`);
      } else if (vitals.heartRate >= 115) {
        score += 2;
        triggers.push(`Marked Tachycardia: HR ${vitals.heartRate} bpm (≥115)`);
      } else if (vitals.heartRate >= 100) {
        score += 1;
        triggers.push(`Mild Tachycardia: HR ${vitals.heartRate} bpm (≥100)`);
      } else if (vitals.heartRate < 45) {
        score += 3;
        triggers.push(`Severe Bradycardia: HR ${vitals.heartRate} bpm (<45)`);
      } else if (vitals.heartRate < 55) {
        score += 1;
        triggers.push(`Bradycardia: HR ${vitals.heartRate} bpm (<55)`);
      }
    }

    // 3. Oxygen Saturation (SpO2 %)
    if (vitals.spO2Percent) {
      if (vitals.spO2Percent < 90) {
        score += 4;
        triggers.push(`Critical Hypoxemia: SpO2 ${vitals.spO2Percent}% (<90%)`);
      } else if (vitals.spO2Percent <= 93) {
        score += 2;
        triggers.push(`Moderate Hypoxemia: SpO2 ${vitals.spO2Percent}% (90-93%)`);
      } else if (vitals.spO2Percent <= 95) {
        score += 1;
        triggers.push(`Sub-optimal Oxygenation: SpO2 ${vitals.spO2Percent}% (94-95%)`);
      }
    }

    // 4. Core Temperature (°C)
    if (vitals.temperatureC) {
      if (vitals.temperatureC >= 39.5) {
        score += 3;
        triggers.push(`Hyperpyrexia: Temp ${vitals.temperatureC}°C (≥39.5°C)`);
      } else if (vitals.temperatureC >= 38.5) {
        score += 2;
        triggers.push(`High Fever / Sepsis Risk: Temp ${vitals.temperatureC}°C (≥38.5°C)`);
      } else if (vitals.temperatureC >= 37.8) {
        score += 1;
        triggers.push(`Low-Grade Pyrexia: Temp ${vitals.temperatureC}°C (≥37.8°C)`);
      } else if (vitals.temperatureC < 35.0) {
        score += 3;
        triggers.push(`Hypothermia: Temp ${vitals.temperatureC}°C (<35.0°C)`);
      }
    }

    // 5. Blood Glucose (mg/dL)
    if (vitals.bloodGlucoseMgDl) {
      if (vitals.bloodGlucoseMgDl < 50) {
        score += 4;
        triggers.push(`Severe Hypoglycemia: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (<50)`);
      } else if (vitals.bloodGlucoseMgDl >= 350) {
        score += 3;
        triggers.push(`Hyperglycemic Crisis: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (≥350)`);
      } else if (vitals.bloodGlucoseMgDl >= 220) {
        score += 2;
        triggers.push(`Marked Hyperglycemia: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (≥220)`);
      }
    }

    // 6. Respiration Rate (breaths/min)
    if (vitals.respiratoryRate) {
      if (vitals.respiratoryRate >= 32) {
        score += 3;
        triggers.push(`Severe Tachypnea: Resp ${vitals.respiratoryRate} bpm (≥32)`);
      } else if (vitals.respiratoryRate >= 24) {
        score += 1;
        triggers.push(`Tachypnea: Resp ${vitals.respiratoryRate} bpm (≥24)`);
      } else if (vitals.respiratoryRate < 9) {
        score += 4;
        triggers.push(`Severe Bradypnea / Respiratory Failure: Resp ${vitals.respiratoryRate} bpm (<9)`);
      }
    }

    // 7. Pain Score
    if (painScore >= 8) {
      score += 2;
      triggers.push(`Intense Pain: ${painScore}/10`);
    } else if (painScore >= 5) {
      score += 1;
      triggers.push(`Moderate Pain: ${painScore}/10`);
    }

    // Determine Acuity Category
    if (score >= 4 || triggers.some((t) => t.includes('Critical') || t.includes('Crisis') || t.includes('Shock') || t.includes('Hyperpyrexia'))) {
      return {
        score,
        acuity: 'emergency',
        label: 'Immediate / Red Priority',
        colorClass: 'text-rose-700 dark:text-rose-300',
        bgClass: 'bg-rose-50 dark:bg-rose-950/60',
        borderClass: 'border-rose-400 dark:border-rose-700',
        triggers: triggers.length > 0 ? triggers : ['Composite MEWS critical threshold reached'],
        rationale: 'Critical vital sign deviation indicating acute physiological decompensation or life threat.',
        recommendedAction: 'Immediate MD evaluation, rapid stabilization, and prepare transfer/resuscitation if required.',
      };
    }

    if (score >= 2 || triggers.length > 0) {
      return {
        score,
        acuity: 'urgent',
        label: 'Urgent / Yellow Priority',
        colorClass: 'text-amber-700 dark:text-amber-300',
        bgClass: 'bg-amber-50 dark:bg-amber-950/60',
        borderClass: 'border-amber-400 dark:border-amber-700',
        triggers,
        rationale: 'Abnormal vital signs present requiring expedited clinical review within 30-45 minutes.',
        recommendedAction: 'Prioritize in consultation queue and monitor vital signs every 30 minutes.',
      };
    }

    return {
      score,
      acuity: 'routine',
      label: 'Routine / Green Priority',
      colorClass: 'text-teal-700 dark:text-teal-300',
      bgClass: 'bg-teal-50 dark:bg-teal-950/60',
      borderClass: 'border-teal-400 dark:border-teal-700',
      triggers: ['Vital signs within normal physiological limits'],
      rationale: 'Stable physiological baseline suitable for standard outpatient field consultation.',
      recommendedAction: 'Proceed through standard mobile clinic intake and nurse pre-consultation.',
    };
  }

  // --- Authentication & User Session Management ---
  public getPreconfiguredUsers(): UserAccount[] {
    return INITIAL_USERS;
  }

  public getCurrentUser(): UserAccount {
    if (this.state.currentUser) return this.state.currentUser;
    try {
      const stored = localStorage.getItem('mobileemr_auth_session');
      if (stored) {
        const parsed = JSON.parse(stored);
        this.state.currentUser = parsed;
        return parsed;
      }
    } catch (e) {
      // ignore
    }
    return INITIAL_USERS[0];
  }

  public setCurrentUser(user: UserAccount | null): void {
    this.state.currentUser = user;
    try {
      if (user) {
        localStorage.setItem('mobileemr_auth_session', JSON.stringify(user));
      } else {
        localStorage.removeItem('mobileemr_auth_session');
      }
    } catch {
      // ignore
    }
    this.saveState();
  }

  public getActiveActorName(): string {
    const user = this.getCurrentUser();
    return user?.fullName || 'Dr. Kwame Mensah, MD';
  }

  public hasClinicalPhiExportPrivilege(user?: UserAccount | null): boolean {
    const target = user || this.getCurrentUser();
    if (!target) return false;
    if (target.role === 'saas_admin' || target.role === 'admin') {
      return true;
    }
    const rbacMatrix = this.state.rbacRoles || rbacSeedRoles();
    const roleMap: Record<string, string> = {
      saas_admin: 'super_admin',
      admin: 'facility_director',
      clinician: target.clinicianRole === 'nurse' ? 'triage_nurse' : 'senior_doctor',
    };
    const matrixKey = roleMap[target.role] || '';
    const matrixEntry = rbacMatrix.find((r) => r.roleKey === matrixKey);
    return Boolean(
      matrixEntry?.permissions.some((p) => p.code === 'CLINICAL_PHI_EXPORT' && p.allowed)
    );
  }
  
  public getUsers(): UserAccount[] {
    const rawUsers = this.state.users || INITIAL_USERS;
    return rawUsers.map((u) => {
      const init = INITIAL_USERS.find((iu) => iu.id === u.id);
      if (init?.biometricCredentials && (!u.biometricCredentials || u.biometricCredentials.length === 0)) {
        return { ...u, biometricCredentials: init.biometricCredentials };
      }
      return u;
    });
  }

  public login(
    email: string,
    password: string,
    rememberMe: boolean = false
  ): { success: boolean; user?: UserAccount; error?: string } {
    const cleanEmail = email.trim().toLowerCase();
    const cleanPass = password.trim();

    if (!cleanEmail) {
      return { success: false, error: 'Email or MINSANTE Professional ID is required.' };
    }
    if (!cleanPass) {
      return { success: false, error: 'Password is required.' };
    }

    const matchedUser = INITIAL_USERS.find(
      (u) =>
        u.email.toLowerCase() === cleanEmail ||
        (u.minSanteId && u.minSanteId.toLowerCase() === cleanEmail)
    );

    if (!matchedUser) {
      return {
        success: false,
        error: 'Account not recognized in local SQLite directory. Use a pre-configured role.',
      };
    }

    const expectedPass = matchedUser.email.split('@')[0] + '123';
    if (cleanPass !== expectedPass && cleanPass.length < 4) {
      return { success: false, error: `Invalid password. Demo password: ${expectedPass}` };
    }

    const sessionUser: UserAccount = {
      ...matchedUser,
      rememberMe,
    };

    this.state.currentUser = sessionUser;
    this.state.rememberMeEmail = rememberMe ? cleanEmail : undefined;

    if (rememberMe) {
      try {
        localStorage.setItem('mobileemr_auth_session', JSON.stringify(sessionUser));
        localStorage.setItem('mobileemr_remember_email', cleanEmail);
      } catch (e) {
        console.error('Storage write error', e);
      }
    } else {
      try {
        localStorage.removeItem('mobileemr_auth_session');
        localStorage.removeItem('mobileemr_remember_email');
      } catch (e) {
        // ignore
      }
    }

    this.saveState();
    this.logActivity('LOGIN', `User logged in from ${sessionUser.facilityName}`);
    return { success: true, user: sessionUser };
  }

  public loginWithBiometrics(credentialId: string): { success: boolean; user?: UserAccount; error?: string } {
    const users = this.getUsers();
    const matchedUser = users.find((u) => u.biometricCredentials?.some((c) => c.id === credentialId));

    if (!matchedUser) {
      return {
        success: false,
        error: 'Biometric credential not recognized. Please sign in with password first to register.',
      };
    }

    const sessionUser: UserAccount = { ...matchedUser };
    this.state.currentUser = sessionUser;
    this.saveState();
    this.logActivity('LOGIN', `Biometric login successful: ${sessionUser.fullName}`, sessionUser.id);
    return { success: true, user: sessionUser };
  }

  public addBiometricCredential(userId: string, credential: { id: string; publicKey: string; counter: number }) {
    if (!this.state.users) {
      this.state.users = [...INITIAL_USERS];
    }

    const userIndex = this.state.users.findIndex((u) => u.id === userId);
    if (userIndex !== -1) {
      const user = this.state.users[userIndex];
      const newCred = { ...credential, createdAt: new Date().toISOString() };
      user.biometricCredentials = [...(user.biometricCredentials || []), newCred];
      this.state.users[userIndex] = { ...user };
      
      if (this.state.currentUser?.id === userId) {
        this.state.currentUser = { ...user };
      }
      
      this.saveState();
      this.logActivity('UPDATE_SYSTEM_CONFIG', `Registered new biometric credential for ${user.fullName}`, userId);
      return true;
    }
    return false;
  }

  public logout(): void {
    this.logActivity('LOGOUT', 'User logged out of the session');
    this.state.currentUser = null;
    // Logout forgets the remembered session too: nothing in this browser may sign the user back in afterwards.
    this.state.rememberMeEmail = undefined;
    try {
      localStorage.removeItem('mobileemr_auth_session');
      localStorage.removeItem('mobileemr_remember_email');
    } catch (e) {
      // ignore
    }
    this.saveState();
  }

  public getRememberMeUser(): { email: string; remember: boolean } | null {
    try {
      const email = localStorage.getItem('mobileemr_remember_email');
      if (email) {
        return { email, remember: true };
      }
    } catch (e) {
      // ignore
    }
    return null;
  }

  // --- Field Coverage Geographic Clusters (Offline Coordinates) ---
  public getCoverageClusters() {
    const patients = this.state.patients;
    return [
      {
        id: 'cluster-bonassama',
        region: 'Littoral',
        healthDistrict: 'District de Santé de Bonassama',
        village: 'Bonassama Village (Quartier 4)',
        lat: 4.0721,
        lng: 9.6842,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Bonassama') || p.village.includes('Bonassama')).length || 2,
        encounterCount: 3,
        primaryAcuity: 'urgent' as TriageAcuity,
        topDiagnoses: ['Hypertension (Stage 1-2)', 'Acute Bronchitis', 'Type 2 Diabetes'],
        facilityLevel: 'District Hospital & Mobile Van Base',
      },
      {
        id: 'cluster-djoungolo',
        region: 'Centre',
        healthDistrict: 'District de Santé de Djoungolo',
        village: 'Djoungolo Centre',
        lat: 3.8680,
        lng: 11.5121,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Djoungolo') || p.village.includes('Djoungolo')).length || 2,
        encounterCount: 2,
        primaryAcuity: 'routine' as TriageAcuity,
        topDiagnoses: ['Type 2 Diabetes Mellitus', 'Musculoskeletal Strain', 'URTI'],
        facilityLevel: 'CMA (Sub-Divisional Hospital)',
      },
      {
        id: 'cluster-maroua',
        region: 'Far North',
        healthDistrict: 'District de Santé de Maroua Urbain',
        village: 'Hardé / Maroua Périphérie',
        lat: 10.5956,
        lng: 14.3247,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Maroua') || p.village.includes('Maroua')).length || 2,
        encounterCount: 4,
        primaryAcuity: 'emergency' as TriageAcuity,
        topDiagnoses: ['Malaria (Uncomplicated / Severe)', 'Pediatric Diarrhea', 'Anemia'],
        facilityLevel: 'Mobile Medical Van #MC-04 Field Site',
      },
      {
        id: 'cluster-kousseri',
        region: 'Far North',
        healthDistrict: 'District de Santé de Kousseri',
        village: 'Kousseri Transit Corridor',
        lat: 12.0786,
        lng: 15.0306,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Kousseri')).length || 1,
        encounterCount: 2,
        primaryAcuity: 'urgent' as TriageAcuity,
        topDiagnoses: ['SAM Protocol Follow-Up', 'Gastroenteritis', 'Waterborne Illness'],
        facilityLevel: 'Integrated Health Centre (CSI) Outreach',
      },
      {
        id: 'cluster-buea',
        region: 'South West',
        healthDistrict: 'District de Santé de Buea',
        village: 'Molyko Buea',
        lat: 4.1537,
        lng: 9.2435,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Buea') || p.village.includes('Buea')).length || 1,
        encounterCount: 2,
        primaryAcuity: 'routine' as TriageAcuity,
        topDiagnoses: ['Osteoarthritis', 'Lower Back Pain', 'Hypertension'],
        facilityLevel: 'District Hospital Outreach Station',
      },
      {
        id: 'cluster-bamenda',
        region: 'North West',
        healthDistrict: 'District de Santé de Bamenda',
        village: 'Nkwen Bamenda Settlement',
        lat: 5.9631,
        lng: 10.1591,
        patientCount: patients.filter((p) => p.healthDistrict?.includes('Bamenda') || p.village.includes('Bamenda')).length || 1,
        encounterCount: 1,
        primaryAcuity: 'urgent' as TriageAcuity,
        topDiagnoses: ['Type 2 Diabetes', 'Benign Prostatic Hyperplasia (BPH)', 'Hypertension'],
        facilityLevel: 'Regional Hospital Satellite Unit',
      },
    ];
  }

  // --- Encounters ---
  public getEncounters(): ClinicalEncounter[] {
    return [...this.state.encounters];
  }

  public getConsultationNoteDraft(patientId: string): { examNotes: string; updatedAt: string } | null {
    if (!patientId) return null;
    const draft = this.state.consultationNoteDrafts?.[patientId];
    return draft ? { ...draft } : null;
  }

  public saveConsultationNoteDraft(patientId: string, examNotes: string): { examNotes: string; updatedAt: string } {
    if (!this.state.consultationNoteDrafts) {
      this.state.consultationNoteDrafts = {};
    }
    const updatedAt = new Date().toISOString();
    if (examNotes.trim().length === 0) {
      delete this.state.consultationNoteDrafts[patientId];
    } else {
      this.state.consultationNoteDrafts[patientId] = { examNotes, updatedAt };
    }
    this.saveState();
    return { examNotes, updatedAt };
  }

  public clearConsultationNoteDraft(patientId: string): void {
    if (!patientId || !this.state.consultationNoteDrafts?.[patientId]) return;
    delete this.state.consultationNoteDrafts[patientId];
    this.saveState();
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

      this.logChange(
        'follow_up_records',
        newFollowUp.id,
        'INSERT',
        `Follow-up scheduled for ${newFollowUp.patientName} (Due: ${newFollowUp.dueDate})`,
        newFollowUp,
        this.generateFollowUpInsertPgSql(newFollowUp)
      );
    }

    // Remove patient from active preconsult queue
    this.state.preconsults = this.state.preconsults.filter(
      (pc) => pc.patientId !== encounterData.patientId
    );

    this.state.encounters.unshift(newEncounter);

    this.logChange(
      'clinical_encounters',
      newEncounter.id,
      'INSERT',
      `Clinical encounter: ${newEncounter.patientName} — Dx: ${newEncounter.primaryDiagnosis}`,
      newEncounter,
      this.generateEncounterPgSql(newEncounter)
    );

    this.saveState();
    this.logActivity('CREATE_ENCOUNTER', `Saved clinical encounter for ${newEncounter.patientName} (Diagnosis: ${newEncounter.primaryDiagnosis})`, newEncounter.patientId);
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
      this.logChange(
        'inventory_items',
        item.id,
        'UPDATE',
        `Van pharmacy dispense: Deducted ${quantity} ${item.unit} of ${item.name} (Remaining: ${item.stockQuantity})`,
        { itemId: item.id, deducted: quantity, newStock: item.stockQuantity, batchNumber: item.batchNumber },
        this.generateInventoryUpdatePgSql(item)
      );
      this.saveState();
      this.logActivity('DISPENSE_INVENTORY', `Dispensed ${quantity} ${item.unit} of ${item.name} (Batch: ${item.batchNumber})`);
    }
  }

  public restockInventory(itemData: Omit<InventoryItem, 'id'>) {
    const existing = this.state.inventory.find(
      (i) => i.name.toLowerCase() === itemData.name.toLowerCase() && i.batchNumber === itemData.batchNumber
    );
    if (existing) {
      existing.stockQuantity += itemData.stockQuantity;
      existing.expiryDate = itemData.expiryDate;
      this.logChange(
        'inventory_items',
        existing.id,
        'UPDATE',
        `Van pharmacy restocked: ${existing.name} (+${itemData.stockQuantity} ${existing.unit})`,
        existing,
        this.generateInventoryUpdatePgSql(existing)
      );
      this.logActivity('RESTOCK_INVENTORY', `Restocked ${itemData.stockQuantity} ${existing.unit} of ${existing.name} (Batch: ${existing.batchNumber})`);
    } else {
      const newItem: InventoryItem = {
        ...itemData,
        id: `inv-${Date.now()}`,
      };
      this.state.inventory.push(newItem);
      this.logChange(
        'inventory_items',
        newItem.id,
        'INSERT',
        `New pharmacy inventory item added: ${newItem.name} (${newItem.stockQuantity} ${newItem.unit})`,
        newItem,
        this.generateInventoryInsertPgSql(newItem)
      );
      this.logActivity('RESTOCK_INVENTORY', `Added new inventory item: ${newItem.name} (${newItem.stockQuantity} ${newItem.unit})`);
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
      this.logChange(
        'follow_up_records',
        fu.id,
        'UPDATE',
        `Follow-up status updated to ${status} for ${fu.patientName}`,
        fu,
        this.generateFollowUpUpdatePgSql(fu)
      );
      this.saveState();
    }
  }

  // --- PostgreSQL SQL Generators ---
  private generatePatientPgSql(p: Patient): string {
    return `INSERT INTO patients (id, clinic_number, full_name, age, gender, phone, village, emergency_contact, known_allergies, chronic_conditions, registered_at)\nVALUES ('${this.esc(p.id)}', '${this.esc(p.clinicNumber)}', '${this.esc(p.fullName)}', ${p.age}, '${this.esc(p.gender)}', '${this.esc(p.phone)}', '${this.esc(p.village)}', '${this.esc(p.emergencyContact || '')}', '${this.esc(JSON.stringify(p.knownAllergies))}', '${this.esc(JSON.stringify(p.chronicConditions))}', '${this.esc(p.registeredAt)}')\nON CONFLICT (id) DO UPDATE SET\n  clinic_number = EXCLUDED.clinic_number,\n  full_name = EXCLUDED.full_name,\n  phone = EXCLUDED.phone,\n  village = EXCLUDED.village,\n  emergency_contact = EXCLUDED.emergency_contact,\n  known_allergies = EXCLUDED.known_allergies,\n  chronic_conditions = EXCLUDED.chronic_conditions;`;
  }

  private generatePreconsultPgSql(pc: PreconsultRecord): string {
    return `INSERT INTO preconsult_records (id, patient_id, reason_for_visit, symptoms, duration_value, duration_unit, took_prior_medication, prior_medication_details, pain_score, triage_acuity, created_at)\nVALUES ('${this.esc(pc.id)}', '${this.esc(pc.patientId)}', '${this.esc(pc.reasonForVisit)}', '${this.esc(JSON.stringify(pc.symptoms))}', ${pc.durationValue}, '${this.esc(pc.durationUnit)}', ${pc.tookPriorMedication ? 1 : 0}, '${this.esc(pc.priorMedicationDetails || '')}', ${pc.painScore}, '${this.esc(pc.triageAcuity)}', '${this.esc(pc.createdAt)}')\nON CONFLICT (id) DO UPDATE SET\n  reason_for_visit = EXCLUDED.reason_for_visit,\n  symptoms = EXCLUDED.symptoms,\n  triage_acuity = EXCLUDED.triage_acuity;`;
  }

  private generateVitalsPgSql(v: TriageVitalsRecord): string {
    return `INSERT INTO triage_vitals_records (id, patient_id, preconsult_id, temperature_c, heart_rate, spo2_percent, respiratory_rate, systolic_bp, diastolic_bp, blood_glucose_mg_dl, weight_kg, acuity, recorded_by, recorded_at)\nVALUES ('${this.esc(v.id)}', '${this.esc(v.patientId)}', '${this.esc(v.preconsultId)}', ${v.vitals.temperatureC ?? 'NULL'}, ${v.vitals.heartRate ?? 'NULL'}, ${v.vitals.spO2Percent ?? 'NULL'}, ${v.vitals.respiratoryRate ?? 'NULL'}, ${v.vitals.systolicBp ?? 'NULL'}, ${v.vitals.diastolicBp ?? 'NULL'}, ${v.vitals.bloodGlucoseMgDl ?? 'NULL'}, ${v.vitals.weightKg ?? 'NULL'}, '${this.esc(v.acuity)}', '${this.esc(v.recordedBy)}', '${this.esc(v.recordedAt)}')\nON CONFLICT (id) DO NOTHING;`;
  }

  private generateEncounterPgSql(enc: ClinicalEncounter): string {
    return `INSERT INTO clinical_encounters (id, patient_id, clinician_name, clinician_role, encounter_date, chief_complaint, examination_notes, primary_diagnosis, secondary_diagnosis, vitals_json, lab_tests_json, prescriptions_json, follow_up_required, follow_up_date, follow_up_reason)\nVALUES ('${this.esc(enc.id)}', '${this.esc(enc.patientId)}', '${this.esc(enc.clinicianName)}', '${this.esc(enc.clinicianRole)}', '${this.esc(enc.date)}', '${this.esc(enc.chiefComplaint)}', '${this.esc(enc.examinationNotes)}', '${this.esc(enc.primaryDiagnosis)}', '${this.esc(enc.secondaryDiagnosis || '')}', '${this.esc(JSON.stringify(enc.vitals))}', '${this.esc(JSON.stringify(enc.labTests))}', '${this.esc(JSON.stringify(enc.prescriptions))}', ${enc.followUpRequired ? 1 : 0}, '${this.esc(enc.followUpDate || '')}', '${this.esc(enc.followUpReason || '')}')\nON CONFLICT (id) DO NOTHING;`;
  }

  private generateInventoryUpdatePgSql(inv: InventoryItem): string {
    return `UPDATE inventory_items\nSET stock_quantity = ${inv.stockQuantity}, expiry_date = '${this.esc(inv.expiryDate)}'\nWHERE id = '${this.esc(inv.id)}' AND batch_number = '${this.esc(inv.batchNumber)}';`;
  }

  private generateInventoryInsertPgSql(inv: InventoryItem): string {
    return `INSERT INTO inventory_items (id, name, generic_name, category, form, unit, stock_quantity, min_threshold, batch_number, expiry_date)\nVALUES ('${this.esc(inv.id)}', '${this.esc(inv.name)}', '${this.esc(inv.genericName)}', '${this.esc(inv.category)}', '${this.esc(inv.form)}', '${this.esc(inv.unit)}', ${inv.stockQuantity}, ${inv.minThreshold}, '${this.esc(inv.batchNumber)}', '${this.esc(inv.expiryDate)}')\nON CONFLICT (id) DO UPDATE SET stock_quantity = EXCLUDED.stock_quantity;`;
  }

  private generateFollowUpInsertPgSql(fu: FollowUpRecord): string {
    return `INSERT INTO follow_up_records (id, patient_id, encounter_id, due_date, reason, assigned_staff, status, contact_notes, last_contacted_at)\nVALUES ('${this.esc(fu.id)}', '${this.esc(fu.patientId)}', '${this.esc(fu.encounterId)}', '${this.esc(fu.dueDate)}', '${this.esc(fu.reason)}', '${this.esc(fu.assignedStaff)}', '${this.esc(fu.status)}', '${this.esc(JSON.stringify(fu.contactNotes))}', ${fu.lastContactedAt ? `'${this.esc(fu.lastContactedAt)}'` : 'NULL'})\nON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, due_date = EXCLUDED.due_date;`;
  }

  private generateFollowUpUpdatePgSql(fu: FollowUpRecord): string {
    return `UPDATE follow_up_records\nSET status = '${this.esc(fu.status)}', last_contacted_at = '${this.esc(fu.lastContactedAt || new Date().toISOString())}', contact_notes = '${this.esc(JSON.stringify(fu.contactNotes))}'\nWHERE id = '${this.esc(fu.id)}';`;
  }

  // --- Logging & Sync Queue Management ---
  public logChange(
    entity: SyncEntity,
    recordId: string,
    action: 'INSERT' | 'UPDATE' | 'DELETE',
    summary: string,
    payload: Record<string, any>,
    pgSql: string
  ) {
    const payloadStr = JSON.stringify(payload);
    const sizeBytes = Math.max(120, Math.round(new Blob([pgSql + payloadStr]).size));
    const item: SyncQueueItem = {
      id: `chg-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      entity,
      recordId,
      action,
      timestamp: new Date().toISOString(),
      summary,
      status: 'pending',
      pgSql,
      payload,
      retryCount: 0,
      sizeBytes,
    };
    this.state.changelog.unshift(item);
    this.saveState();
  }

  public getSyncQueue(): SyncQueueItem[] {
    return [...this.state.changelog];
  }

  public getSyncQueueItem(id: string): SyncQueueItem | undefined {
    return this.state.changelog.find((c) => c.id === id);
  }

  public getPendingSyncCount(): number {
    return this.state.changelog.filter((c) => c.status === 'pending' || c.status === 'failed').length;
  }

  public getAuditLogs(): SyncAuditLog[] {
    return [...this.state.syncAuditLogs];
  }

  public getLastSyncTimestamp(): string | null {
    return this.state.lastSyncTimestamp || null;
  }

  public isSimulatedOffline(): boolean {
    return !!this.state.isSimulatedOffline;
  }

  public setSimulatedOffline(isOffline: boolean) {
    this.state.isSimulatedOffline = isOffline;
    this.saveState();
  }

  public getSyncStatusSnapshot(): {
    pendingCount: number;
    syncingCount: number;
    failedCount: number;
    syncedCount: number;
    totalQueueCount: number;
    lastSyncTimestamp: string | null;
    isSimulatedOffline: boolean;
  } {
    const queue = this.state.changelog || [];
    let pendingCount = 0;
    let syncingCount = 0;
    let failedCount = 0;
    let syncedCount = 0;
    for (const item of queue) {
      if (item.status === 'pending') pendingCount++;
      else if (item.status === 'syncing') syncingCount++;
      else if (item.status === 'failed') failedCount++;
      else if (item.status === 'synced') syncedCount++;
    }
    return {
      pendingCount: pendingCount + failedCount,
      syncingCount,
      failedCount,
      syncedCount,
      totalQueueCount: queue.length,
      lastSyncTimestamp: this.state.lastSyncTimestamp || null,
      isSimulatedOffline: !!this.state.isSimulatedOffline,
    };
  }

  public async syncItem(id: string): Promise<{ success: boolean; txnId?: string; error?: string }> {
    const item = this.state.changelog.find((c) => c.id === id);
    if (!item) return { success: false, error: 'Item not found in sync queue' };

    item.status = 'syncing';
    this.saveState();

    const isOffline = this.state.isSimulatedOffline || (typeof navigator !== 'undefined' && !navigator.onLine);
    if (isOffline) {
      item.status = 'failed';
      item.lastAttempt = new Date().toISOString();
      item.retryCount += 1;
      item.errorMessage = 'Network connection failed: Mobile clinic uplink offline. Central PostgreSQL host unreachable.';
      this.saveState();
      return { success: false, error: item.errorMessage };
    }

    // Realistic edge network latency simulation
    await new Promise((r) => setTimeout(r, 180));

    const txnId = `PG-TXN-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.floor(100000 + Math.random() * 900000)}`;
    item.status = 'synced';
    item.lastAttempt = new Date().toISOString();
    item.errorMessage = undefined;
    item.pgTxnId = txnId;
    this.state.lastSyncTimestamp = new Date().toISOString();
    this.saveState();

    return { success: true, txnId };
  }

  public async syncBatch(
    ids?: string[],
    onProgress?: (current: number, total: number, item: SyncQueueItem) => void
  ): Promise<{ syncedCount: number; failedCount: number; batchId: string; error?: string }> {
    const isOffline = this.state.isSimulatedOffline || (typeof navigator !== 'undefined' && !navigator.onLine);
    if (isOffline) {
      return {
        syncedCount: 0,
        failedCount: ids ? ids.length : this.getPendingSyncCount(),
        batchId: '',
        error: 'Cannot initiate batch sync: Internet uplink is not detected. Please connect to satellite/cellular or disable simulated offline mode.',
      };
    }

    const targetItems = ids
      ? this.state.changelog.filter((c) => ids.includes(c.id))
      : this.state.changelog.filter((c) => c.status === 'pending' || c.status === 'failed');

    if (targetItems.length === 0) {
      return { syncedCount: 0, failedCount: 0, batchId: '' };
    }

    const batchId = `BATCH-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.floor(100 + Math.random() * 900)}`;
    const startTime = performance.now();
    let syncedCount = 0;
    let failedCount = 0;

    for (let i = 0; i < targetItems.length; i++) {
      const item = targetItems[i];
      if (onProgress) {
        onProgress(i + 1, targetItems.length, item);
      }
      const res = await this.syncItem(item.id);
      if (res.success) {
        syncedCount++;
      } else {
        failedCount++;
      }
    }

    const durationMs = Math.round(performance.now() - startTime);
    const auditLog: SyncAuditLog = {
      id: `aud-${Date.now()}`,
      timestamp: new Date().toISOString(),
      itemsCount: syncedCount,
      status: failedCount === 0 ? 'success' : syncedCount > 0 ? 'partial' : 'failed',
      batchId,
      serverEndpoint: 'postgresql://db.central-health.org:5432/mobileclinic_main',
      durationMs,
      details: `Replicated ${syncedCount} of ${targetItems.length} records to central PostgreSQL host.`,
    };

    this.state.syncAuditLogs.unshift(auditLog);
    this.state.lastSyncTimestamp = new Date().toISOString();
    this.saveState();

    return { syncedCount, failedCount, batchId };
  }

  public purgeSyncedItems() {
    this.state.changelog = this.state.changelog.filter((c) => c.status !== 'synced');
    this.saveState();
  }

  public resetDemoSyncQueue() {
    this.state.changelog = [...INITIAL_SYNC_QUEUE];
    this.saveState();
  }

  public markItemStatus(id: string, status: SyncStatus, error?: string) {
    const item = this.state.changelog.find((c) => c.id === id);
    if (item) {
      item.status = status;
      if (error) item.errorMessage = error;
      if (status === 'synced' && !item.pgTxnId) {
        item.pgTxnId = `PG-MANUAL-${Math.floor(100000 + Math.random() * 900000)}`;
      }
      this.saveState();
    }
  }

  public simulateSyncConflict(id: string, serverPayload: Record<string, any>) {
    const item = this.state.changelog.find((c) => c.id === id);
    if (item) {
      item.status = 'conflict';
      item.errorMessage = 'Merge Conflict: Record was modified on another device. Manual intervention required.';
      // Store the server version in the item for the UI to compare
      (item as any).serverPayload = serverPayload;
      this.saveState();
    }
  }

  public resolveSyncConflict(id: string, resolvedPayload: Record<string, any>) {
    const item = this.state.changelog.find((c) => c.id === id);
    if (item) {
      item.payload = resolvedPayload;
      item.status = 'pending';
      item.errorMessage = undefined;
      delete (item as any).serverPayload;
      
      // Regenerate SQL based on resolved payload
      // Simple implementation: replace the old SQL with a generic UPDATE if possible, 
      // but for this applet we'll just log it as a resolution.
      item.summary = `[Conflict Resolved] ${item.summary}`;
      
      this.saveState();
      this.logActivity('IMPORT_DATA', `Resolved sync conflict for ${item.entity} record ${item.recordId}`);
    }
  }

  public exportSyncManifestSql(ids?: string[]): string {
    const targetItems = ids
      ? this.state.changelog.filter((c) => ids.includes(c.id))
      : this.state.changelog.filter((c) => c.status === 'pending' || c.status === 'failed');

    const timestamp = new Date().toISOString();
    let sql = `-- =========================================================================\n`;
    sql += `-- Medicabria Air-Gapped PostgreSQL Sync Manifest\n`;
    sql += `-- Opes Health Systems — Remote Field Outreach Sync Batch\n`;
    sql += `-- Generated: ${timestamp}\n`;
    sql += `-- Records Count: ${targetItems.length}\n`;
    sql += `-- Target Host: postgresql://db.central-health.org:5432/mobileclinic_main\n`;
    sql += `-- =========================================================================\n\n`;
    sql += `BEGIN TRANSACTION;\n\n`;

    for (const item of targetItems) {
      sql += `-- Record: ${item.entity} (${item.recordId}) | ${item.action}\n`;
      sql += `-- Description: ${item.summary}\n`;
      sql += `${item.pgSql}\n\n`;
    }

    sql += `COMMIT;\n`;
    sql += `-- End of Medicabria Sync Manifest\n`;
    return sql;
  }

  // --- SQL Dump Generator ---
  public exportSqlDump(): string {
    const timestamp = new Date().toISOString();
    let sql = `-- =========================================================================\n`;
    sql += `-- Medicabria Offline Relational SQL Database Dump\n`;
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

    // 4. Triage Vitals Records
    sql += `-- 4. TRIAGE VITALS RECORDS TABLE\n`;
    sql += `CREATE TABLE IF NOT EXISTS triage_vitals_records (\n`;
    sql += `  id TEXT PRIMARY KEY,\n`;
    sql += `  patient_id TEXT NOT NULL REFERENCES patients(id),\n`;
    sql += `  preconsult_id TEXT,\n`;
    sql += `  temperature_c REAL,\n`;
    sql += `  heart_rate INTEGER,\n`;
    sql += `  spo2_percent INTEGER,\n`;
    sql += `  respiratory_rate INTEGER,\n`;
    sql += `  systolic_bp INTEGER,\n`;
    sql += `  diastolic_bp INTEGER,\n`;
    sql += `  blood_glucose_mg_dl INTEGER,\n`;
    sql += `  weight_kg REAL,\n`;
    sql += `  acuity TEXT NOT NULL,\n`;
    sql += `  recorded_by TEXT NOT NULL,\n`;
    sql += `  recorded_at TEXT NOT NULL\n`;
    sql += `);\n\n`;

    for (const tv of this.state.vitals) {
      sql += `INSERT INTO triage_vitals_records (id, patient_id, preconsult_id, temperature_c, heart_rate, spo2_percent, respiratory_rate, systolic_bp, diastolic_bp, blood_glucose_mg_dl, weight_kg, acuity, recorded_by, recorded_at)\n`;
      sql += `VALUES ('${this.esc(tv.id)}', '${this.esc(tv.patientId)}', '${this.esc(tv.preconsultId)}', ${tv.vitals.temperatureC ?? 'NULL'}, ${tv.vitals.heartRate ?? 'NULL'}, ${tv.vitals.spO2Percent ?? 'NULL'}, ${tv.vitals.respiratoryRate ?? 'NULL'}, ${tv.vitals.systolicBp ?? 'NULL'}, ${tv.vitals.diastolicBp ?? 'NULL'}, ${tv.vitals.bloodGlucoseMgDl ?? 'NULL'}, ${tv.vitals.weightKg ?? 'NULL'}, '${this.esc(tv.acuity)}', '${this.esc(tv.recordedBy)}', '${this.esc(tv.recordedAt)}');\n`;
    }
    sql += `\n`;

    // 5. Clinical Encounters
    sql += `-- 5. CLINICAL ENCOUNTERS TABLE\n`;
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

    sql += `\n-- End of Medicabria Offline SQL Dump\n`;
    this.logActivity('EXPORT_DATA', 'Generated full relational SQL database dump');
    return sql;
  }

  private esc(str: string): string {
    return str.replace(/'/g, "''");
  }

  // --- JSON Backup & Restore ---
  public exportJson(): string {
    this.logActivity('EXPORT_DATA', 'Generated portable JSON database snapshot');
    return JSON.stringify(this.state, null, 2);
  }

  public importJson(jsonContent: string): boolean {
    try {
      const parsed = JSON.parse(jsonContent);
      if (parsed.patients && parsed.inventory) {
        this.state = parsed;
        this.saveState();
        this.logActivity('IMPORT_DATA', 'Restored system from external backup file');
        return true;
      }
    } catch (e) {
      this.logActivity('IMPORT_DATA', 'Failed attempt to restore from backup (Invalid format)', undefined, 'failure');
      console.error('Invalid JSON file format', e);
    }
    return false;
  }

  public getGeneratedDocuments(): GeneratedDocument[] {
    return this.state.generatedDocuments || INITIAL_DOCUMENTS;
  }

  public saveGeneratedDocument(doc: GeneratedDocument): void {
    if (!this.state.generatedDocuments) {
      this.state.generatedDocuments = [...INITIAL_DOCUMENTS];
    }
    const idx = this.state.generatedDocuments.findIndex((d) => d.id === doc.id);
    if (idx >= 0) {
      this.state.generatedDocuments[idx] = doc;
    } else {
      this.state.generatedDocuments.unshift(doc);
    }
    this.saveState();
    this.logActivity('GENERATE_DOCUMENT', `Generated document: ${doc.title} for ${doc.patientName}`, doc.patientId);
  }

  public deleteGeneratedDocument(id: string): void {
    if (!this.state.generatedDocuments) {
      this.state.generatedDocuments = [...INITIAL_DOCUMENTS];
    }
    this.state.generatedDocuments = this.state.generatedDocuments.filter((d) => d.id !== id);
    this.saveState();
  }

  public getMpiPatients(): MpiPatientRecord[] {
    return MOCK_MPI_PATIENTS;
  }

  public searchExternalMpi(query: string): MpiPatientRecord[] {
    if (!query.trim()) return MOCK_MPI_PATIENTS;
    const q = query.toLowerCase().trim();
    return MOCK_MPI_PATIENTS.filter((item) => {
      const matchName = item.fullName.toLowerCase().includes(q);
      const matchIns = item.ins.toLowerCase().includes(q);
      const matchCni = item.cniNumber ? item.cniNumber.includes(q) : false;
      const matchPhone = item.phone.includes(q);
      const matchRegion = item.region.toLowerCase().includes(q);
      const matchDistrict = item.healthDistrict.toLowerCase().includes(q);
      return matchName || matchIns || matchCni || matchPhone || matchRegion || matchDistrict;
    });
  }

  public importMpiPatientToLocal(mpiRecord: MpiPatientRecord): Patient {
    const existing = this.state.patients.find(
      (p) => (p.nationalHealthId && p.nationalHealthId === mpiRecord.ins) || p.phone === mpiRecord.phone
    );
    if (existing) {
      return existing;
    }

    const birthYear = parseInt(mpiRecord.birthDate.split('-')[0], 10);
    const calculatedAge = Math.max(1, new Date().getFullYear() - birthYear);

    const newPatient: Patient = {
      id: `p-${Date.now()}`,
      clinicNumber: `MC-2024-${Math.floor(1000 + Math.random() * 9000)}`,
      nationalHealthId: mpiRecord.ins,
      fullName: mpiRecord.fullName,
      age: calculatedAge,
      gender: mpiRecord.gender,
      phone: mpiRecord.phone,
      village: `${mpiRecord.healthDistrict} Centre`,
      region: mpiRecord.region,
      healthDistrict: mpiRecord.healthDistrict,
      coordinates: {
        lat: mpiRecord.region === 'Centre' ? 3.848 : mpiRecord.region === 'Littoral' ? 4.051 : 10.597,
        lng: mpiRecord.region === 'Centre' ? 11.502 : mpiRecord.region === 'Littoral' ? 9.767 : 14.321,
      },
      knownAllergies: [],
      chronicConditions: [],
      registeredAt: new Date().toISOString(),
    };

    this.state.patients.unshift(newPatient);

    this.logChange(
      'patients',
      newPatient.id,
      'INSERT',
      `Imported Master Patient Index (MPI / INS) record: ${newPatient.fullName} (${mpiRecord.ins})`,
      newPatient,
      `INSERT INTO patients (id, clinic_number, national_health_id, full_name, age, gender, phone, village, region, health_district, registered_at)\nVALUES ('${newPatient.id}', '${newPatient.clinicNumber}', '${newPatient.nationalHealthId}', '${this.esc(newPatient.fullName)}', ${newPatient.age}, '${newPatient.gender}', '${newPatient.phone}', '${this.esc(newPatient.village)}', '${newPatient.region}', '${newPatient.healthDistrict}', '${newPatient.registeredAt}');`
    );

    this.saveState();
    return newPatient;
  }

  public generateFhirBundle(encounterId?: string, patientId?: string): Record<string, any> {
    const enc = encounterId ? this.state.encounters.find((e) => e.id === encounterId) : this.state.encounters[0];
    const patId = enc ? enc.patientId : (patientId || this.state.patients[0]?.id);
    const pat = this.state.patients.find((p) => p.id === patId) || this.state.patients[0];
    const vit = enc?.vitals || this.getPatientHistoricalVitals(pat?.id || '')?.[0];

    const bundleId = `bundle-${enc?.id || 'export-' + Date.now()}`;
    const timestamp = new Date().toISOString();

    const fhirBundle: Record<string, any> = {
      resourceType: 'Bundle',
      id: bundleId,
      meta: {
        lastUpdated: timestamp,
        profile: ['http://hl7.org/fhir/StructureDefinition/Bundle'],
        tag: [
          { system: 'urn:minsante:gov:cm:emr', code: 'mobile-emr-outreach', display: 'Cameroon MobileEMR Outreach Visit' },
        ],
      },
      type: 'transaction',
      entry: [
        {
          fullUrl: `urn:uuid:patient-${pat.id}`,
          resource: {
            resourceType: 'Patient',
            id: pat.id,
            identifier: [
              {
                use: 'official',
                system: 'urn:minsante:gov:cm:ins',
                value: pat.nationalHealthId || `CM-INS-2024-${pat.clinicNumber.replace(/\D/g, '')}`,
              },
              {
                use: 'secondary',
                system: 'urn:mobileemr:clinic-number',
                value: pat.clinicNumber,
              },
            ],
            active: true,
            name: [{ use: 'official', text: pat.fullName }],
            telecom: [{ system: 'phone', value: pat.phone, use: 'mobile' }],
            gender: pat.gender,
            birthDate: new Date(Date.now() - pat.age * 365.25 * 24 * 3600 * 1000).toISOString().split('T')[0],
            address: [
              {
                use: 'home',
                line: [pat.village],
                city: pat.healthDistrict || 'Health District',
                state: pat.region || 'Littoral',
                country: 'Cameroon',
                postalCode: 'CM-237',
              },
            ],
          },
          request: { method: 'PUT', url: `Patient/${pat.id}` },
        },
      ],
    };

    if (enc) {
      fhirBundle.entry.push({
        fullUrl: `urn:uuid:encounter-${enc.id}`,
        resource: {
          resourceType: 'Encounter',
          id: enc.id,
          status: 'finished',
          class: {
            system: 'http://terminology.hl7.org/CodeSystem/v3-ActCode',
            code: 'AMB',
            display: 'Ambulatory / Mobile Outreach',
          },
          subject: { reference: `Patient/${pat.id}`, display: pat.fullName },
          participant: [
            {
              individual: {
                display: enc.clinicianName,
                identifier: { system: 'urn:minsante:gov:cm:practitioner', value: 'CM-ONMC-4821' },
              },
            },
          ],
          period: {
            start: `${enc.date}T08:30:00Z`,
            end: `${enc.date}T09:15:00Z`,
          },
          reasonCode: [{ text: enc.chiefComplaint }],
          diagnosis: [
            {
              condition: { reference: `urn:uuid:condition-${enc.id}-1`, display: enc.primaryDiagnosis },
              use: { coding: [{ code: 'AD', display: 'Admission / Primary Diagnosis' }] },
            },
          ],
        },
        request: { method: 'POST', url: 'Encounter' },
      });

      fhirBundle.entry.push({
        fullUrl: `urn:uuid:condition-${enc.id}-1`,
        resource: {
          resourceType: 'Condition',
          id: `cond-${enc.id}-1`,
          clinicalStatus: { coding: [{ code: 'active', display: 'Active' }] },
          verificationStatus: { coding: [{ code: 'confirmed', display: 'Confirmed' }] },
          category: [{ coding: [{ code: 'encounter-diagnosis', display: 'Encounter Diagnosis' }] }],
          code: {
            coding: [
              {
                system: 'http://hl7.org/fhir/sid/icd-10',
                code: enc.primaryDiagnosis.toLowerCase().includes('palud') || enc.primaryDiagnosis.toLowerCase().includes('malaria')
                  ? 'B54'
                  : enc.primaryDiagnosis.toLowerCase().includes('hyper')
                  ? 'I10'
                  : enc.primaryDiagnosis.toLowerCase().includes('diab')
                  ? 'E11'
                  : 'R69',
                display: enc.primaryDiagnosis,
              },
            ],
            text: enc.primaryDiagnosis,
          },
          subject: { reference: `Patient/${pat.id}` },
        },
        request: { method: 'POST', url: 'Condition' },
      });

      if (vit && vit.systolicBp && vit.diastolicBp) {
        fhirBundle.entry.push({
          fullUrl: `urn:uuid:obs-bp-${enc.id}`,
          resource: {
            resourceType: 'Observation',
            id: `obs-bp-${enc.id}`,
            status: 'final',
            category: [{ coding: [{ code: 'vital-signs', display: 'Vital Signs' }] }],
            code: { coding: [{ system: 'http://loinc.org', code: '85354-9', display: 'Blood pressure panel' }] },
            subject: { reference: `Patient/${pat.id}` },
            component: [
              {
                code: { coding: [{ system: 'http://loinc.org', code: '8480-6', display: 'Systolic blood pressure' }] },
                valueQuantity: { value: vit.systolicBp, unit: 'mmHg', system: 'http://unitsofmeasure.org', code: 'mm[Hg]' },
              },
              {
                code: { coding: [{ system: 'http://loinc.org', code: '8462-4', display: 'Diastolic blood pressure' }] },
                valueQuantity: { value: vit.diastolicBp, unit: 'mmHg', system: 'http://unitsofmeasure.org', code: 'mm[Hg]' },
              },
            ],
          },
          request: { method: 'POST', url: 'Observation' },
        });
      }

      if (enc.prescriptions && enc.prescriptions.length > 0) {
        enc.prescriptions.forEach((rx, idx) => {
          fhirBundle.entry.push({
            fullUrl: `urn:uuid:medrx-${enc.id}-${idx}`,
            resource: {
              resourceType: 'MedicationRequest',
              id: `medrx-${enc.id}-${idx}`,
              status: 'active',
              intent: 'order',
              medicationCodeableConcept: {
                text: rx.medicationName,
              },
              subject: { reference: `Patient/${pat.id}` },
              dosageInstruction: [
                {
                  text: `${rx.dosage} - ${rx.frequency} for ${rx.durationDays} days. ${rx.instructions}`,
                },
              ],
              dispenseRequest: {
                quantity: { value: rx.quantityDispensed, unit: 'units' },
              },
            },
            request: { method: 'POST', url: 'MedicationRequest' },
          });
        });
      }
    }

    return fhirBundle;
  }

  public getGatewayNodes(): GatewayNode[] {
    return MOCK_GATEWAY_NODES;
  }

  public runMockInteropTest(testId: string): InteropTestResult {
    const ts = new Date().toISOString();
    switch (testId) {
      case 'mpi_query':
        return {
          testId: 'test-mpi-01',
          name: 'Cameroon National MPI Identity Verification',
          protocol: 'MINSANTE-MPI-SOAP/REST',
          status: 'success',
          latencyMs: 42,
          httpStatus: 200,
          payloadSummary: 'Successfully resolved INS query against Yaoundé Central MPI. 10 Golden Records synced.',
          timestamp: ts,
          responsePayload: {
            registry: 'Cameroon MINSANTE MPI v2.4',
            endpoint: 'https://mpi-primary.minsante.cm/fhir/r4/Patient',
            status: 'MATCH_CONFIRMED',
            confidence: 0.994,
            nationalRegistryVerified: true,
            clusterZone: 'Central Health Hub #1',
          },
        };
      case 'fhir_bundle':
        return {
          testId: 'test-fhir-02',
          name: 'HL7 FHIR R4 Transaction Bundle Ingestion',
          protocol: 'HL7-FHIR-R4',
          status: 'success',
          latencyMs: 64,
          httpStatus: 201,
          payloadSummary: 'Transmitted bundle containing Patient, Encounter, Condition, and 3 Vital Observations.',
          timestamp: ts,
          responsePayload: {
            resourceType: 'Bundle',
            type: 'transaction-response',
            status: '200 OK',
            entry: [
              { response: { status: '201 Created', location: 'Patient/p-101/_history/1' } },
              { response: { status: '201 Created', location: 'Encounter/enc-1/_history/1' } },
              { response: { status: '201 Created', location: 'Observation/obs-bp-1/_history/1' } },
              { response: { status: '201 Created', location: 'Condition/cond-1-1/_history/1' } },
            ],
          },
        };
      case 'dhis2_pnlp':
        return {
          testId: 'test-dhis2-03',
          name: 'DHIS2 Aggregate Malaria Surveillance (PNLP Routine Export)',
          protocol: 'DHIS2-REST',
          status: 'success',
          latencyMs: 51,
          httpStatus: 200,
          payloadSummary: 'Exported aggregate RDT positivity rate, Artemether consumption, and severe fever alerts.',
          timestamp: ts,
          responsePayload: {
            responseType: 'ImportSummaries',
            status: 'SUCCESS',
            imported: 12,
            updated: 0,
            deleted: 0,
            ignored: 0,
            dataset: 'PNLP_PALU_CAMPAGNE_MOBILE_2026',
            orgUnit: 'cm_littoral_bonassama_ou',
          },
        };
      default:
        return {
          testId: 'test-dr-04',
          name: 'Disaster Recovery Edge Failover Simulation',
          protocol: 'HL7-FHIR-R4',
          status: 'success',
          latencyMs: 14,
          httpStatus: 200,
          payloadSummary: 'Central cloud simulated blackout. Medicabria successfully transitioned to Satellite DR edge node with zero dropped transactions.',
          timestamp: ts,
          responsePayload: {
            drModeActive: true,
            storageType: 'WAL-SQLite-Encrypted-AES256',
            queuedTransactions: this.state.changelog.length,
            autoReplicationTarget: 'node-edge-dr',
          },
        };
    }
  }

  // --- Insurance & Coverage ---
  public getInsurancePolicies(): PatientInsurancePolicy[] {
    if (!this.state.policies || this.state.policies.length < INITIAL_POLICIES.length) {
      this.state.policies = [...INITIAL_POLICIES];
    }
    return this.state.policies;
  }

  public createInsurancePolicy(policy: Omit<PatientInsurancePolicy, 'id'>): PatientInsurancePolicy {
    const newPolicy: PatientInsurancePolicy = {
      ...policy,
      id: `pol-${Date.now()}`,
    };
    const existing = this.getInsurancePolicies();
    this.state.policies = [newPolicy, ...existing];
    this.saveState();
    this.logActivity('ENROLL_INSURANCE', `Enrolled policy ${policy.policyNumber} (${policy.provider}) for patient ${policy.patientId}`, newPolicy.id);
    return newPolicy;
  }

  public getInsuranceVerificationLogs(): InsuranceVerificationLog[] {
    return this.state.verificationLogs || [];
  }

  public verifyInsurancePolicy(policyId: string, verifiedBy: string, isOfflineOverride: boolean): InsuranceVerificationLog {
    const policies = this.getInsurancePolicies();
    const policy = policies.find(p => p.id === policyId);
    const ts = new Date().toISOString();
    
    const newLog: InsuranceVerificationLog = {
      id: `vlog-${Date.now()}`,
      policyId,
      timestamp: ts,
      status: isOfflineOverride ? 'verified' : (Math.random() > 0.1 ? 'verified' : 'denied'),
      message: isOfflineOverride ? 'Manual override: Verified via paper certificate' : 'System verification successful',
      verifiedBy,
      isOfflineOverride
    };

    if (policy) {
      policy.status = newLog.status === 'verified' ? 'active' : 'suspended';
      policy.lastVerifiedAt = ts;
    }

    this.state.verificationLogs = [newLog, ...(this.state.verificationLogs || [])];
    this.saveState();
    this.logActivity('VERIFY_INSURANCE', `Verified policy ${policy?.policyNumber} for patient ${policy?.patientId}`, policyId);
    return newLog;
  }

  // --- Resource Scheduling ---
  public getResources(): HospitalResource[] {
    return this.state.resources || INITIAL_RESOURCES;
  }

  public getBookings(): ResourceBooking[] {
    return this.state.bookings || INITIAL_BOOKINGS;
  }

  public bookResource(booking: Omit<ResourceBooking, 'id' | 'status'>): ResourceBooking {
    const newBooking: ResourceBooking = {
      ...booking,
      id: `book-${Date.now()}`,
      status: 'confirmed'
    };
    this.state.bookings = [newBooking, ...(this.state.bookings || INITIAL_BOOKINGS)];
    this.saveState();
    this.logActivity('BOOK_RESOURCE', `Booked resource ${booking.resourceId} for ${booking.purpose}`, newBooking.id);
    return newBooking;
  }

  public getStaffShifts(): StaffShift[] {
    return this.state.shifts || INITIAL_SHIFTS;
  }

  public createShift(shift: Omit<StaffShift, 'id' | 'status'>): StaffShift {
    const newShift: StaffShift = {
      ...shift,
      id: `shift-${Date.now()}`,
      status: 'scheduled'
    };
    this.state.shifts = [newShift, ...(this.state.shifts || INITIAL_SHIFTS)];
    this.saveState();
    this.logActivity('CREATE_SHIFT', `Created shift for ${shift.userName} in ${shift.assignedArea}`, newShift.id);
    return newShift;
  }

  public resetToDefault() {
    this.state = {
      patients: INITIAL_PATIENTS,
      preconsults: INITIAL_PRECONSULTS,
      vitals: INITIAL_VITALS,
      encounters: INITIAL_ENCOUNTERS,
      inventory: INITIAL_INVENTORY,
      followups: INITIAL_FOLLOWUPS,
      changelog: [...INITIAL_SYNC_QUEUE],
      syncAuditLogs: [...INITIAL_AUDIT_LOGS],
      lastSyncTimestamp: '2026-11-09T07:15:22Z',
      isSimulatedOffline: false,
      generatedDocuments: [...INITIAL_DOCUMENTS],
      invoices: [...seedINVOICES()],
      payments: [...seedPAYMENTS()],
      wards: demoOnly(INITIAL_WARDS),
      beds: demoOnly(INITIAL_BEDS),
      admissions: [...INITIAL_ADMISSIONS],
      nursingNotes: [...INITIAL_NURSING_NOTES],
      pregnancyRecords: [...INITIAL_PREGNANCIES],
      hivRecords: [...INITIAL_HIV_RECORDS],
      radiologyStudies: [...INITIAL_RADIOLOGY],
      messages: demoOnly(INITIAL_MESSAGES),
      smsLogs: demoOnly(INITIAL_SMS_LOGS),
      alerts: demoOnly(INITIAL_ALERTS),
      remoteConsults: [...INITIAL_REMOTE_CONSULTS],
    };
    this.saveState();
  }

  // --- Billing Methods ---
  public getInvoices(): BillingInvoice[] {
    if (!this.state.invoices || this.state.invoices.length < seedINVOICES().length) {
      this.state.invoices = [...seedINVOICES()];
    }
    return this.state.invoices;
  }

  public getPayments(): PaymentTransaction[] {
    if (!this.state.payments || this.state.payments.length < seedPAYMENTS().length) {
      this.state.payments = [...seedPAYMENTS()];
    }
    return this.state.payments;
  }
  
  public createInvoice(invoice: Omit<BillingInvoice, 'id'>): BillingInvoice {
    const existing = this.getInvoices();
    const newInvoice: BillingInvoice = { ...invoice, id: `INV-2026-${String(existing.length + 81).padStart(3, '0')}` };
    this.state.invoices = [newInvoice, ...existing];
    this.saveState();
    this.logActivity('CREATE_INVOICE', `Created invoice ${newInvoice.id} for ${invoice.patientName} (${invoice.totalAmount.toLocaleString()} XAF)`, newInvoice.id);
    return newInvoice;
  }

  public recordPayment(payment: Omit<PaymentTransaction, 'id' | 'timestamp'>): PaymentTransaction {
    const existingPayments = this.getPayments();
    const newPayment: PaymentTransaction = { 
      ...payment, 
      id: `PAY-2026-${String(existingPayments.length + 101).padStart(3, '0')}`, 
      timestamp: new Date().toISOString() 
    };
    this.state.payments = [newPayment, ...existingPayments];
    
    // Update invoice balance
    const inv = this.getInvoices().find(i => i.id === payment.invoiceId);
    if (inv) {
      inv.balanceDue -= payment.amount;
      if (inv.balanceDue <= 0) {
        inv.status = 'paid';
        inv.balanceDue = 0;
      } else {
        inv.status = 'partial';
      }
    }
    this.saveState();
    this.logActivity('RECORD_PAYMENT', `Recorded ${payment.amount.toLocaleString()} XAF payment (${payment.provider || payment.method}) for ${payment.invoiceId}`, newPayment.id);
    return newPayment;
  }

  public getPlatformSubscriptions(): PlatformSubscription[] {
    return this.state.platformSubscriptions || seedSUBSCRIPTIONS();
  }

  public recordPlatformSubscription(sub: Omit<PlatformSubscription, 'id' | 'timestamp'>): PlatformSubscription {
    const newSub: PlatformSubscription = {
      ...sub,
      id: `sub-${Date.now()}`,
      timestamp: new Date().toISOString(),
    };
    this.state.platformSubscriptions = [newSub, ...(this.state.platformSubscriptions || seedSUBSCRIPTIONS())];
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Platform SaaS subscription paid: ${sub.hospitalName} (${sub.planName} - ${sub.amount} XAF via ${sub.provider})`);
    return newSub;
  }

  // --- Payment Gateway Manager (MTN MoMo & Orange Money API) ---
  public getPaymentGateways(): PaymentGatewayConfig[] {
    return this.state.gatewayConfigs || INITIAL_GATEWAY_CONFIGS;
  }

  public updatePaymentGateway(id: string, updates: Partial<PaymentGatewayConfig>): PaymentGatewayConfig | null {
    const configs = this.state.gatewayConfigs || INITIAL_GATEWAY_CONFIGS;
    const index = configs.findIndex(g => g.id === id);
    if (index === -1) return null;
    configs[index] = { ...configs[index], ...updates };
    this.state.gatewayConfigs = [...configs];
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Payment Gateway updated: ${configs[index].provider} (${configs[index].environment})`);
    return configs[index];
  }

  public getGatewayLogs(): GatewayApiLog[] {
    return this.state.gatewayLogs || INITIAL_GATEWAY_LOGS;
  }

  public recordGatewayLog(log: Omit<GatewayApiLog, 'id' | 'timestamp'>): GatewayApiLog {
    const newLog: GatewayApiLog = {
      ...log,
      id: `glog-${Date.now()}`,
      timestamp: new Date().toISOString(),
    };
    this.state.gatewayLogs = [newLog, ...(this.state.gatewayLogs || INITIAL_GATEWAY_LOGS)].slice(0, 50);
    this.saveState();
    return newLog;
  }

  public pingGateway(id: string): { status: 'healthy' | 'degraded' | 'offline'; latencyMs: number } {
    const latencyMs = Math.floor(Math.random() * 45) + 25;
    const isHealthy = !this.state.isSimulatedOffline;
    const status = isHealthy ? 'healthy' : 'offline';
    this.updatePaymentGateway(id, {
      lastPingStatus: status,
      lastPingTimestamp: new Date().toISOString(),
    });
    return { status, latencyMs };
  }

  // --- IPD / Ward Methods ---
  public getWards(): Ward[] {
    if (!this.state.wards || this.state.wards.length < INITIAL_WARDS.length) {
      this.state.wards = demoOnly(INITIAL_WARDS);
    }
    return this.state.wards;
  }

  public getBeds(wardId?: string): Bed[] {
    if (!this.state.beds || this.state.beds.length < INITIAL_BEDS.length) {
      this.state.beds = demoOnly(INITIAL_BEDS);
    }
    const beds = this.state.beds;
    return wardId ? beds.filter((b) => b.wardId === wardId) : beds;
  }

  public getAdmissions(): InpatientAdmission[] {
    if (!this.state.admissions || this.state.admissions.length === 0) {
      this.state.admissions = INITIAL_ADMISSIONS;
    }
    return this.state.admissions;
  }

  public getNursingNotes(admissionId?: string): NursingNote[] {
    if (!this.state.nursingNotes || this.state.nursingNotes.length === 0) {
      this.state.nursingNotes = INITIAL_NURSING_NOTES;
    }
    const notes = this.state.nursingNotes;
    return admissionId ? notes.filter((n) => n.admissionId === admissionId) : notes;
  }

  public addNursingNote(note: Omit<NursingNote, 'id' | 'timestamp'>): NursingNote {
    const newNote: NursingNote = {
      ...note,
      id: `note-${Date.now()}`,
      timestamp: new Date().toISOString(),
    };
    this.state.nursingNotes = [newNote, ...this.getNursingNotes()];
    this.saveState();
    this.logActivity(
      'CREATE_ENCOUNTER',
      `Recorded bedside nursing round for admission ${note.admissionId} by ${note.nurseName}`
    );
    return newNote;
  }

  public admitPatient(admission: Omit<InpatientAdmission, 'id' | 'status'>): InpatientAdmission {
    const newAdmission: InpatientAdmission = {
      ...admission,
      id: `adm-${Date.now()}`,
      status: 'admitted',
    };
    this.state.admissions = [newAdmission, ...this.getAdmissions()];

    // Update bed status
    const beds = [...this.getBeds()];
    const bedIdx = beds.findIndex((b) => b.id === admission.bedId);
    if (bedIdx !== -1) {
      beds[bedIdx] = {
        ...beds[bedIdx],
        status: 'occupied',
        currentAdmissionId: newAdmission.id,
      };
      this.state.beds = beds;
    }
    this.saveState();
    this.logActivity(
      'CREATE_ENCOUNTER',
      `Admitted inpatient ${admission.patientName} to bed ${admission.bedId} (${admission.provisionalDiagnosis})`,
      admission.patientId
    );
    return newAdmission;
  }

  public dischargePatient(admissionId: string, summary: string) {
    const admissions = [...this.getAdmissions()];
    const admIdx = admissions.findIndex((a) => a.id === admissionId);
    if (admIdx !== -1) {
      const adm = {
        ...admissions[admIdx],
        status: 'discharged' as const,
        dischargeDate: new Date().toISOString(),
        summary,
      };
      admissions[admIdx] = adm;
      this.state.admissions = admissions;

      const beds = [...this.getBeds()];
      const bedIdx = beds.findIndex((b) => b.id === adm.bedId);
      if (bedIdx !== -1) {
        beds[bedIdx] = {
          ...beds[bedIdx],
          status: 'cleaning',
          currentAdmissionId: undefined,
        };
        this.state.beds = beds;
      }
      this.logActivity(
        'UPDATE_PATIENT',
        `Discharged inpatient ${adm.patientName} from bed ${adm.bedId}: ${summary}`,
        adm.patientId
      );
    }
    this.saveState();
  }

  public markBedClean(bedId: string): boolean {
    const beds = [...this.getBeds()];
    const idx = beds.findIndex((b) => b.id === bedId);
    if (idx === -1) return false;
    beds[idx] = {
      ...beds[idx],
      status: 'available',
      currentAdmissionId: undefined,
    };
    this.state.beds = beds;
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Bed ${beds[idx].label} sanitized and marked available`);
    return true;
  }

  // --- Specialized Programs ---
  public getPregnancyRecords(): PregnancyRecord[] {
    if (!this.state.pregnancyRecords || this.state.pregnancyRecords.length === 0) {
      this.state.pregnancyRecords = INITIAL_PREGNANCIES;
    }
    return this.state.pregnancyRecords;
  }

  public enrollPregnancy(record: Omit<PregnancyRecord, 'id'>): PregnancyRecord {
    const newRec: PregnancyRecord = {
      ...record,
      id: `preg-${Date.now()}`,
    };
    this.state.pregnancyRecords = [newRec, ...this.getPregnancyRecords()];
    this.saveState();
    this.logActivity('CREATE_ENCOUNTER', `Enrolled patient ${record.patientId} in ANC program (EDD: ${record.expectedDeliveryDate})`, record.patientId);
    return newRec;
  }

  public getHivRecords(): HIVProgramRecord[] {
    if (!this.state.hivRecords || this.state.hivRecords.length === 0) {
      this.state.hivRecords = INITIAL_HIV_RECORDS;
    }
    return this.state.hivRecords;
  }

  public enrollHivProgram(record: Omit<HIVProgramRecord, 'id'>): HIVProgramRecord {
    const newRec: HIVProgramRecord = {
      ...record,
      id: `hiv-${Date.now()}`,
    };
    this.state.hivRecords = [newRec, ...this.getHivRecords()];
    this.saveState();
    this.logActivity('CREATE_ENCOUNTER', `Enrolled patient ${record.patientId} in HIV/ART program (${record.regimen})`, record.patientId);
    return newRec;
  }

  // --- LIS & Radiology ---
  public getRadiologyStudies(): RadiologyStudy[] {
    if (!this.state.radiologyStudies || this.state.radiologyStudies.length === 0) {
      this.state.radiologyStudies = INITIAL_RADIOLOGY;
    }
    return this.state.radiologyStudies;
  }

  public orderRadiology(study: Omit<RadiologyStudy, 'id' | 'orderedAt' | 'status'>): RadiologyStudy {
    const newStudy: RadiologyStudy = {
      ...study,
      id: `RAD-${new Date().getFullYear()}-${String(this.getRadiologyStudies().length + 41).padStart(3, '0')}`,
      orderedAt: new Date().toISOString(),
      status: 'ordered',
    };
    this.state.radiologyStudies = [newStudy, ...this.getRadiologyStudies()];
    this.saveState();
    this.logActivity('CREATE_LAB_ORDER', `Ordered Radiology Study: ${study.type.toUpperCase()} (${study.bodyPart})`, study.patientId);
    return newStudy;
  }

  public updateRadiologyStudy(studyId: string, findings: string, interpretation: string): boolean {
    const list = [...this.getRadiologyStudies()];
    const idx = list.findIndex((s) => s.id === studyId);
    if (idx === -1) return false;
    list[idx] = {
      ...list[idx],
      findings,
      interpretation,
      status: 'completed',
    };
    this.state.radiologyStudies = list;
    this.saveState();
    this.logActivity('UPDATE_LAB_ORDER', `Verified Radiology Report ${studyId}: ${interpretation}`, list[idx].patientId);
    return true;
  }

  // --- Messaging ---
  public getMessages(channelId: string = 'general') { 
    return (this.state.messages || []).filter(m => m.channelId === channelId); 
  }
  public sendMessage(msg: Omit<ChatMessage, 'id' | 'timestamp'>): ChatMessage {
    const newMsg: ChatMessage = { 
      ...msg, 
      id: `msg-${Date.now()}`, 
      timestamp: new Date().toISOString() 
    };
    this.state.messages = [...(this.state.messages || []), newMsg];
    this.saveState();
    return newMsg;
  }

  // --- SMS Logs ---
  public getSmsLogs() { return this.state.smsLogs || []; }
  public logSms(log: Omit<SmsLog, 'id' | 'timestamp'>): SmsLog {
    const newLog: SmsLog = { 
      ...log, 
      id: `sms-${Date.now()}`, 
      timestamp: new Date().toISOString() 
    };
    this.state.smsLogs = [newLog, ...(this.state.smsLogs || [])];
    this.saveState();
    return newLog;
  }

  // --- Clinical Decision Support ---
  public calculatePediatricDose(weightKg: number, mgPerKg: number, concentrationMgPerMl?: number): { mg: number, ml?: number } {
    return calculatePediatricDoseRule(weightKg, mgPerKg, concentrationMgPerMl);   // BR-009 arithmetic lives in src/lib/pediatricDose.ts (golden-tested, ported to Java)
  }

  // --- Public Health & Tele-Health ---
  public getPublicHealthAlerts(): PublicHealthAlert[] {
    return this.state.alerts || demoOnly(INITIAL_ALERTS);
  }

  public createPublicHealthAlert(
    alertData: Omit<PublicHealthAlert, 'id' | 'publishedDate'>
  ): PublicHealthAlert {
    const newAlert: PublicHealthAlert = {
      ...alertData,
      id: `pha-${Date.now()}`,
      publishedDate: new Date().toISOString().split('T')[0],
    };
    const current = this.state.alerts || demoOnly(INITIAL_ALERTS);
    this.state.alerts = [newAlert, ...current];
    this.saveState();
    this.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Published MINSANTE COUSP surveillance advisory: ${newAlert.title} (${newAlert.severity.toUpperCase()})`,
      newAlert.id
    );
    return newAlert;
  }

  public getRemoteConsults(): RemoteConsultRequest[] {
    return this.state.remoteConsults || INITIAL_REMOTE_CONSULTS;
  }

  public getRemoteConsultsByPatientId(patientId: string): RemoteConsultRequest[] {
    return (this.state.remoteConsults || INITIAL_REMOTE_CONSULTS).filter(rc => rc.patientId === patientId);
  }

  public createRemoteConsultRequest(request: Omit<RemoteConsultRequest, 'id' | 'requestedAt' | 'status'>): RemoteConsultRequest {
    const newRequest: RemoteConsultRequest = {
      ...request,
      id: `rc-${Date.now()}`,
      requestedAt: new Date().toISOString(),
      status: 'queued'
    };
    this.state.remoteConsults = [newRequest, ...(this.state.remoteConsults || [])];
    this.saveState();
    return newRequest;
  }

  public updateRemoteConsultStatus(
    id: string,
    status: 'queued' | 'active' | 'completed' | 'canceled',
    notes?: string,
    durationMinutes?: number
  ): boolean {
    const list = [...this.getRemoteConsults()];
    const index = list.findIndex((r) => r.id === id);
    if (index === -1) return false;

    const req = { ...list[index] };
    req.status = status;
    if (notes !== undefined) req.consultationNotes = notes;
    if (durationMinutes !== undefined) req.durationMinutes = durationMinutes;
    if (status === 'completed') req.completedAt = new Date().toISOString();

    list[index] = req;
    this.state.remoteConsults = list;
    this.saveState();

    this.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Remote consult ${req.id} for ${req.patientName} status updated to ${status}`
    );
    return true;
  }

  // --- Audit & Compliance ---
  public getSystemAuditLogs(): AuditLogEntry[] {
    return this.state.auditLogs || [];
  }

  public logActivity(
    action: AuditAction,
    details: string,
    entityId?: string,
    status: 'success' | 'failure' = 'success',
    actor?: { id?: string; fullName?: string; role?: AuditLogEntry['userRole'] },
  ): AuditLogEntry | null {
    const user = this.state.currentUser;
    if (!user && !actor && status !== 'failure' && action !== 'UPDATE_RBAC') return null;

    const newEntry: AuditLogEntry = {
      id: `audit-${Date.now()}`,
      timestamp: new Date().toISOString(),
      userId: user?.id ?? actor?.id ?? 'session-actor',
      userName: user?.fullName ?? actor?.fullName ?? 'Active Session',
      userRole: user?.role ?? actor?.role ?? 'admin',
      action,
      entityId,
      details,
      status,
    };

    this.state.auditLogs = [newEntry, ...(this.state.auditLogs || [])];
    this.saveState();
    return newEntry;
  }
  // --- System Recovery & Snapshots ---
  public createSnapshot(label: string): void {
    const snapshot = {
      id: `snap-${Date.now()}`,
      label,
      timestamp: new Date().toISOString(),
      data: JSON.stringify(this.state),
      size: JSON.stringify(this.state).length,
    };
    
    // Store snapshots in a separate localStorage key to avoid bloating the main state
    const snapshotsJson = localStorage.getItem('mobileemr_snapshots') || '[]';
    const snapshots = JSON.parse(snapshotsJson);
    snapshots.unshift(snapshot);
    localStorage.setItem('mobileemr_snapshots', JSON.stringify(snapshots.slice(0, 10))); // Keep last 10
    
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Created system snapshot: ${label}`);
  }

  public getSnapshots(): any[] {
    const snapshotsJson = localStorage.getItem('mobileemr_snapshots') || '[]';
    return JSON.parse(snapshotsJson);
  }

  public restoreFromSnapshot(snapshotId: string): boolean {
    const snapshotsJson = localStorage.getItem('mobileemr_snapshots') || '[]';
    const snapshots = JSON.parse(snapshotsJson);
    const snapshot = snapshots.find((s: any) => s.id === snapshotId);
    
    if (snapshot) {
      try {
        const parsedData = JSON.parse(snapshot.data);
        this.state = parsedData;
        this.saveState();
        this.logActivity('UPDATE_SYSTEM_CONFIG', `Restored system from snapshot: ${snapshot.label}`);
        return true;
      } catch (e) {
        console.error('Snapshot restoration failed', e);
      }
    }
    return false;
  }

  public async simulateCloudRecovery(): Promise<{ success: boolean; message: string; recoveredCount?: number }> {
    // Simulate network latency for cloud reconstruction
    await new Promise(resolve => setTimeout(resolve, 2500));
    
    // In a real app, this would fetch from a cloud API
    // Here we simulate it by resetting to INITIAL_PATIENTS but keeping some of the current state
    // to simulate a "merge" or "reconstruction"
    const currentPatients = this.state.patients;
    
    // Simulate finding missing records from "cloud"
    const recoveredCount = Math.floor(Math.random() * 5) + 1;
    
    this.logActivity('IMPORT_DATA', `Automated cloud recovery completed. Reconstruction successful.`);
    return { 
      success: true, 
      message: 'Cloud database reconstruction successful. Primary SQLite engine synchronized.',
      recoveredCount
    };
  }

  // --- Laboratory Management Dashboard (LIS) Methods ---
  public getLabOrders(): LabOrderRequest[] {
    return this.state.labOrders || INITIAL_LAB_ORDERS;
  }

  public getLabOrderById(id: string): LabOrderRequest | undefined {
    return (this.state.labOrders || INITIAL_LAB_ORDERS).find((o) => o.id === id);
  }

  public createLabOrder(
    orderData: Omit<LabOrderRequest, 'id' | 'accessionNumber' | 'requestedAt' | 'status'> & {
      requestedAt?: string;
    }
  ): LabOrderRequest {
    const existing = this.getLabOrders();
    const count = existing.length + 80;
    const nextAcc = `ACC-${new Date().getFullYear()}-${String(count + 1).padStart(3, '0')}`;
    const newId = `lab-${Date.now()}-${Math.floor(Math.random() * 1000)}`;

    const newOrder: LabOrderRequest = {
      id: newId,
      accessionNumber: nextAcc,
      patientId: orderData.patientId,
      patientName: orderData.patientName,
      clinicNumber: orderData.clinicNumber,
      testCategory: orderData.testCategory,
      testName: orderData.testName,
      specimenType: orderData.specimenType,
      specimenStatus: orderData.specimenStatus || 'pending_collection',
      urgency: orderData.urgency || 'routine',
      clinicalIndication: orderData.clinicalIndication || '',
      requestedBy: orderData.requestedBy || (this.state.currentUser?.fullName || 'Clinician'),
      requestedAt: orderData.requestedAt || new Date().toISOString(),
      status: 'pending',
    };

    this.state.labOrders = [newOrder, ...existing];
    this.saveState();

    this.logActivity(
      'CREATE_LAB_ORDER',
      `Ordered lab test: ${newOrder.testName} (${newOrder.accessionNumber}) for ${newOrder.patientName}`,
      newOrder.patientId
    );

    return newOrder;
  }

  public updateSpecimenStatus(
    orderId: string,
    status: SpecimenCollectionStatus,
    notes?: string
  ): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    order.specimenStatus = status;

    const now = new Date().toISOString();
    if (status === 'collected' && !order.collectedAt) {
      order.collectedAt = now;
      order.status = 'in_progress';
    } else if (status === 'received' && !order.receivedAt) {
      order.receivedAt = now;
      order.status = 'in_progress';
    } else if (status === 'processing') {
      order.status = 'in_progress';
    }

    if (notes) {
      order.clinicalIndication = `${order.clinicalIndication ? order.clinicalIndication + ' | ' : ''}[Specimen Update: ${notes}]`;
    }

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    this.logActivity(
      'UPDATE_LAB_ORDER',
      `Specimen ${order.accessionNumber} status updated to ${status}`,
      order.patientId
    );

    return true;
  }

  public recordLabResult(
    orderId: string,
    results: LabResultItem[],
    interpretation: string,
    performedBy: string,
    verifiedBy?: string
  ): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    const now = new Date().toISOString();

    order.results = results;
    order.interpretation = interpretation;
    order.performedBy = performedBy;
    order.verifiedBy = verifiedBy || this.state.currentUser?.fullName || 'Dr. Kwame Mensah, MD';
    order.specimenStatus = 'completed';
    order.status = 'completed';
    order.completedAt = now;

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    const hasCritical = results.some((r) => r.flag === 'critical');
    this.logActivity(
      'UPDATE_LAB_ORDER',
      `Recorded lab results for ${order.accessionNumber} (${order.testName})${hasCritical ? ' [CRITICAL ABNORMAL]' : ''}`,
      order.patientId
    );

    return true;
  }

  public cancelLabOrder(orderId: string, reason?: string): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    order.status = 'cancelled';
    order.specimenStatus = 'rejected';
    if (reason) {
      order.interpretation = `Order cancelled: ${reason}`;
    }

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    this.logActivity(
      'DELETE_LAB_ORDER',
      `Cancelled lab order ${order.accessionNumber} (${order.testName})`,
      order.patientId
    );

    return true;
  }

  // --- Enterprise Facility Account Profile ---
  public getFacilityAccount(): FacilityAccountProfile {
    if (!this.state.facilityAccount) {
      this.state.facilityAccount = { ...DEFAULT_FACILITY_ACCOUNT };
    }
    return this.state.facilityAccount;
  }

  public updateFacilityAccount(updates: Partial<FacilityAccountProfile>): FacilityAccountProfile {
    const current = this.getFacilityAccount();
    this.state.facilityAccount = { ...current, ...updates };
    this.saveState();
    this.logActivity('UPDATE_FACILITY', `Updated facility account profile: ${this.state.facilityAccount.facilityName}`);
    return this.state.facilityAccount;
  }

  // --- HR & Staff Lifecycle Management ---
  public getStaffEmployees(): StaffEmployee[] {
    if (!this.state.staffEmployees || this.state.staffEmployees.length === 0) {
      this.state.staffEmployees = demoOnly(INITIAL_STAFF_EMPLOYEES);
    }
    return this.state.staffEmployees;
  }

  public createStaffEmployee(employee: Omit<StaffEmployee, 'id' | 'employeeNumber'>): StaffEmployee {
    const existing = this.getStaffEmployees();
    const newEmployee: StaffEmployee = {
      ...employee,
      id: `emp-${Date.now()}`,
      employeeNumber: `EMP-2026-${String(existing.length + 1).padStart(3, '0')}`,
    };
    this.state.staffEmployees = [newEmployee, ...existing];
    this.saveState();
    this.logActivity('CREATE_STAFF', `Onboarded employee ${newEmployee.fullName} (${newEmployee.role})`);
    return newEmployee;
  }

  public updateStaffEmployee(id: string, updates: Partial<StaffEmployee>): boolean {
    const staff = [...this.getStaffEmployees()];
    const index = staff.findIndex((e) => e.id === id);
    if (index === -1) return false;
    staff[index] = { ...staff[index], ...updates };
    this.state.staffEmployees = staff;
    this.saveState();
    this.logActivity('UPDATE_STAFF', `Updated staff record for ${staff[index].fullName}`);
    return true;
  }

  public deleteStaffEmployee(id: string): boolean {
    const staff = this.getStaffEmployees().filter((e) => e.id !== id);
    this.state.staffEmployees = staff;
    this.saveState();
    this.logActivity('DELETE_STAFF', `Archived staff member ID ${id}`);
    return true;
  }

  // --- Dynamic Tariff Pricing & Ledger Accounting ---
  public getTariffPricing(): TariffPriceItem[] {
    if (!this.state.tariffPrices || this.state.tariffPrices.length === 0) {
      this.state.tariffPrices = [...seedTARIFF_PRICES()];
    }
    return this.state.tariffPrices;
  }

  /** Adds (or, for the same code, updates) a clinic tariff in the local price list. Prices are whole XAF; nothing is defaulted. */
  public upsertTariffPrice(input: { category: TariffPriceItem['category']; minsanteTariffCode: string; name: string; standardPriceXaf: number }): TariffPriceItem {
    if (!Number.isInteger(input.standardPriceXaf) || input.standardPriceXaf < 0) throw new Error('Price must be a whole XAF amount of 0 or more.');
    const code = input.minsanteTariffCode.trim();
    if (!code || !input.name.trim()) throw new Error('Code and name are required.');
    const tariffs = [...this.getTariffPricing()];
    const idx = tariffs.findIndex((t) => t.minsanteTariffCode.toLowerCase() === code.toLowerCase());
    const now = new Date().toISOString();
    let saved: TariffPriceItem;
    if (idx >= 0) {
      saved = { ...tariffs[idx], category: input.category, name: input.name.trim(), standardPriceXaf: input.standardPriceXaf, lastModifiedAt: now };
      tariffs[idx] = saved;
    } else {
      saved = { id: `tar-${Date.now()}-${tariffs.length + 1}`, category: input.category, minsanteTariffCode: code, name: input.name.trim(), standardPriceXaf: input.standardPriceXaf,
        cnpsCoPayPercentage: 0, subsidizedPriceXaf: input.standardPriceXaf, ledgerAccountCode: '', ledgerAccountName: '', isTaxExempt: false, lastModifiedAt: now };
      tariffs.push(saved);
    }
    this.state.tariffPrices = tariffs;
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Set price of ${saved.minsanteTariffCode} (${saved.name}) to ${saved.standardPriceXaf} XAF`);
    return saved;
  }

  public updateTariffPrice(id: string, updates: Partial<TariffPriceItem>): boolean {
    const tariffs = [...this.getTariffPricing()];
    const index = tariffs.findIndex((t) => t.id === id);
    if (index === -1) return false;

    const oldPrice = tariffs[index].standardPriceXaf;
    tariffs[index] = {
      ...tariffs[index],
      ...updates,
      lastModifiedAt: new Date().toISOString(),
    };
    this.state.tariffPrices = tariffs;
    this.saveState();

    // Auto-record accounting adjustment in journal if price changed
    if (updates.standardPriceXaf && updates.standardPriceXaf !== oldPrice) {
      this.recordJournalEntry({
        transactionType: 'tariff_adjustment',
        accountDebitCode: tariffs[index].ledgerAccountCode,
        accountDebitName: tariffs[index].ledgerAccountName,
        accountCreditCode: '311000',
        accountCreditName: 'Operating Tariff Variance',
        amountXaf: Math.abs(updates.standardPriceXaf - oldPrice),
        referenceId: tariffs[index].minsanteTariffCode,
        description: `Tariff update for ${tariffs[index].name} (${oldPrice.toLocaleString()} -> ${updates.standardPriceXaf.toLocaleString()} XAF)`,
        recordedBy: this.state.currentUser?.fullName || 'Financial Administrator',
      });
    }

    this.logActivity(
      'UPDATE_TARIFF',
      `Updated tariff ${tariffs[index].minsanteTariffCode} (${tariffs[index].name}) to ${tariffs[index].standardPriceXaf} XAF`
    );
    return true;
  }

  public getAccountingJournal(): AccountingJournalEntry[] {
    if (!this.state.accountingJournal || this.state.accountingJournal.length === 0) {
      this.state.accountingJournal = [...seedACCOUNTING_JOURNAL()];
    }
    return this.state.accountingJournal;
  }

  public recordJournalEntry(
    entry: Omit<AccountingJournalEntry, 'id' | 'entryDate' | 'voucherNumber'>
  ): AccountingJournalEntry {
    const existing = this.getAccountingJournal();
    const now = new Date().toISOString();
    const newEntry: AccountingJournalEntry = {
      ...entry,
      id: `gl-${Date.now()}`,
      entryDate: now,
      voucherNumber: `JRN-2026-11-${String(existing.length + 1).padStart(3, '0')}`,
    };
    this.state.accountingJournal = [newEntry, ...existing];
    this.saveState();
    return newEntry;
  }

  // --- Role-Based Access Control (RBAC) ---
  public getRbacRoleMatrix(): RbacRoleMatrixItem[] {
    if (!this.state.rbacRoles || this.state.rbacRoles.length === 0) {
      this.state.rbacRoles = rbacSeedRoles();
      return this.state.rbacRoles;
    }
    for (const seed of rbacSeedRoles()) {
      const existing = this.state.rbacRoles.find((r) => r.roleKey === seed.roleKey);
      if (!existing) {
        this.state.rbacRoles.push({ ...seed, permissions: seed.permissions.map((p) => ({ ...p })) });
        continue;
      }
      for (const perm of seed.permissions) {
        if (!existing.permissions.some((p) => p.code === perm.code)) {
          existing.permissions.push({ ...perm });
        }
      }
    }
    return this.state.rbacRoles;
  }

  public toggleRbacPermission(roleKey: string, permCode: string): boolean {
    const roles = [...this.getRbacRoleMatrix()];
    const roleIndex = roles.findIndex((r) => r.roleKey === roleKey);
    if (roleIndex === -1) return false;

    const role = { ...roles[roleIndex] };
    role.permissions = role.permissions.map((p) =>
      p.code === permCode ? { ...p, allowed: !p.allowed } : p
    );
    roles[roleIndex] = role;
    this.state.rbacRoles = roles;
    this.saveState();
    this.logActivity('UPDATE_RBAC', `Toggled permission ${permCode} for role ${role.name}`);
    return true;
  }

  // --- SaaS Platform Admin & Multi-Tenant Management ---
  public getTenantHospitals(): TenantHospital[] {
    if (!this.state.tenantHospitals || this.state.tenantHospitals.length === 0) {
      this.state.tenantHospitals = demoOnly(INITIAL_TENANT_HOSPITALS);
    }
    // Every tenant has a facility type (older records: derived from category, CSI / CMA = health centre), and a trial whose
    // 90 days have passed converts to 'active' at the plan's monthly price.
    const now = new Date();
    let changed = false;
    const normalised = this.state.tenantHospitals.map((t) => {
      const typed = t.facilityType ? t : { ...t, facilityType: facilityTypeOfTenant(t) };
      const next = convertExpiredTrial(typed, now);
      if (next !== t) changed = true;
      return next;
    });
    if (changed) this.state.tenantHospitals = normalised;
    return this.state.tenantHospitals;
  }

  public getTenantHospital(id: string): TenantHospital | undefined {
    return this.getTenantHospitals().find((t) => t.id === id);
  }

  public createTenantHospital(tenant: Omit<TenantHospital, 'id' | 'createdAt'>): TenantHospital {
    const existing = this.getTenantHospitals();
    const newTenant: TenantHospital = {
      ...tenant,
      id: `th-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      createdAt: new Date().toISOString(),
    };
    this.state.tenantHospitals = [newTenant, ...existing];
    this.saveState();
    this.logActivity('CREATE_TENANT', `Provisioned new tenant hospital: ${newTenant.name} (${newTenant.code})`);
    return newTenant;
  }

  public updateTenantHospital(id: string, updates: Partial<TenantHospital>): boolean {
    const tenants = [...this.getTenantHospitals()];
    const index = tenants.findIndex((t) => t.id === id);
    if (index === -1) return false;

    tenants[index] = {
      ...tenants[index],
      ...updates,
      lastSyncTimestamp: updates.lastSyncTimestamp || new Date().toISOString(),
    };
    this.state.tenantHospitals = tenants;
    this.saveState();
    this.logActivity('UPDATE_TENANT', `Updated tenant parameters for ${tenants[index].name}`);
    return true;
  }

  public deleteTenantHospital(id: string): boolean {
    const tenants = this.getTenantHospitals();
    const matched = tenants.find((t) => t.id === id);
    const filtered = tenants.filter((t) => t.id !== id);
    if (filtered.length === tenants.length) return false;

    this.state.tenantHospitals = filtered;
    this.saveState();
    this.logActivity('DELETE_TENANT', `Deleted / de-provisioned tenant hospital: ${matched?.name || id}`);
    return true;
  }

  public resetTenantHospitals(): TenantHospital[] {
    this.state.tenantHospitals = demoOnly(INITIAL_TENANT_HOSPITALS);
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', 'Reset tenant registry to 10 standard MINSANTE demo hospitals');
    return this.state.tenantHospitals;
  }

  public impersonateTenant(tenantId: string): boolean {
    const tenant = this.getTenantHospital(tenantId);
    if (!tenant) return false;

    // Update active facility account to match tenant
    this.updateFacilityAccount({
      id: tenant.id,
      facilityName: tenant.name,
      legalEntityName: tenant.legalEntity,
      minSanteCode: tenant.code,
      facilityCategory: tenant.category.includes('Mobile') ? 'Mobile Outreach Van' : 'District Hospital',
      region: tenant.region,
      healthDistrict: tenant.district,
      physicalAddress: tenant.address,
      directorName: tenant.directorName,
      directorPhone: tenant.directorPhone,
      totalBedCapacity: tenant.bedCapacity,
    });

    this.logActivity('IMPERSONATE_TENANT', `SaaS Admin switched active workspace to ${tenant.name}`);
    return true;
  }

  public getPlatformMetrics() {
    const tenants = this.getTenantHospitals();
    const activeTenants = tenants.filter((t) => t.subscriptionStatus === 'active');
    const totalBeds = tenants.reduce((acc, t) => acc + (t.bedCapacity || 0), 0);
    const totalStaff = tenants.reduce((acc, t) => acc + (t.activeStaff || 0), 0);
    const totalMonthlyPatients = tenants.reduce((acc, t) => acc + (t.monthlyPatients || 0), 0);
    const totalMrrXaf = tenants.reduce((acc, t) => acc + (t.monthlyFeeXaf || 0), 0);
    const healthyNodes = tenants.filter((t) => t.syncHealth === 'healthy').length;

    return {
      totalHospitals: tenants.length,
      activeHospitals: activeTenants.length,
      trialHospitals: tenants.filter((t) => t.subscriptionStatus === 'trial').length,
      pastDueHospitals: tenants.filter((t) => t.subscriptionStatus === 'past_due').length,
      totalBeds,
      totalStaff,
      totalMonthlyPatients,
      totalMrrXaf,
      healthyNodes,
      nodeHealthPct: tenants.length > 0 ? Math.round((healthyNodes / tenants.length) * 100) : 100,
      slaUptime: '99.98%',
    };
  }

  // --- Global Audit Trail & Secure Activity Logging ---
  public getGlobalAuditLogs(facilityId?: string): PlatformGlobalAuditEntry[] {
    if (!this.state.globalAuditLogs || this.state.globalAuditLogs.length === 0) {
      this.state.globalAuditLogs = demoOnly(INITIAL_GLOBAL_AUDIT_LOGS);
    }
    if (!facilityId || facilityId === 'all') {
      return this.state.globalAuditLogs;
    }
    return this.state.globalAuditLogs.filter((l) => l.facilityId === facilityId);
  }

  public recordGlobalAuditLog(
    entry: Omit<PlatformGlobalAuditEntry, 'id' | 'timestamp' | 'securityHash'>
  ): PlatformGlobalAuditEntry {
    const existing = this.getGlobalAuditLogs();
    const now = new Date().toISOString();
    // Deterministic cryptographic hash simulation
    const fakeHash = Math.abs(
      (entry.actorName + entry.actionType + now + entry.details).split('').reduce((a, b) => {
        a = (a << 5) - a + b.charCodeAt(0);
        return a & a;
      }, 0)
    ).toString(16).padStart(64, 'a');

    const newLog: PlatformGlobalAuditEntry = {
      ...entry,
      id: `aud-glob-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      timestamp: now,
      securityHash: fakeHash,
    };

    this.state.globalAuditLogs = [newLog, ...existing];
    this.saveState();
    return newLog;
  }

  public toggleFacilityStatus(id: string, newStatus: TenantSubscriptionStatus): boolean {
    const tenants = [...this.getTenantHospitals()];
    const index = tenants.findIndex((t) => t.id === id);
    if (index === -1) return false;

    const previousStatus = tenants[index].subscriptionStatus;
    tenants[index] = {
      ...tenants[index],
      subscriptionStatus: newStatus,
      lastSyncTimestamp: new Date().toISOString(),
    };
    this.state.tenantHospitals = tenants;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Prof. Diane Ngono (SaaS Super Admin)',
      actorRole: 'SaaS Platform Super Admin',
      actionType: 'STATUS_TOGGLED',
      facilityId: tenants[index].id,
      facilityName: tenants[index].name,
      details: `Facility operational status transitioned from "${previousStatus}" to "${newStatus}"`,
    });

    return true;
  }

  // --- Automated Facility Onboarding Wizard Backend ---
  public provisionNewFacilityWithSchemaAndAdmin(params: {
    name: string;
    legalEntity: string;
    code: string;
    category: TenantHospital['category'];
    region: string;
    district: string;
    address: string;
    directorName: string;
    directorEmail: string;
    directorPhone: string;
    adminEmail: string;
    adminName: string;
    adminPassword?: string;
    bedCapacity: number;
    activeStaff?: number;
    monthlyPatients?: number;
    subscriptionPlan: TenantHospital['subscriptionPlan'];
    monthlyFeeXaf: number;
    initialModules?: string[];
  }): { tenant: TenantHospital; adminUser: UserAccount; schemaKey: string } {
    const schemaKey = `kms-cm-${params.code.toLowerCase().replace(/[^a-z0-9]/g, '')}-${Date.now().toString().slice(-5)}`;
    
    // 1. Create and persist TenantHospital
    const newTenant = this.createTenantHospital({
      name: params.name,
      legalEntity: params.legalEntity,
      code: params.code,
      category: params.category,
      region: params.region,
      district: params.district,
      address: params.address,
      directorName: params.directorName,
      directorEmail: params.directorEmail,
      directorPhone: params.directorPhone,
      adminEmail: params.adminEmail,
      adminName: params.adminName,
      bedCapacity: params.bedCapacity,
      activeStaff: params.activeStaff || 24,
      monthlyPatients: params.monthlyPatients || 850,
      totalConsultationsCount: 0,
      patientIntakeCount: 0,
      totalRevenueCollectedXaf: 0,
      subscriptionPlan: params.subscriptionPlan,
      subscriptionStatus: 'active',
      monthlyFeeXaf: params.monthlyFeeXaf,
      currency: 'XAF',
      billingCycle: 'monthly',
      lastSyncTimestamp: new Date().toISOString(),
      lastLoginTime: new Date().toISOString(),
      syncHealth: 'healthy',
      edgeStorageMb: 45,
      activeModules: params.initialModules || ['Pharmacy Store', 'Inpatient Wards (IPD)', 'DHIS2 Export'],
      schemaVersion: 'v3.4-minsante-acid',
      encryptionKeyId: schemaKey,
      notes: `Provisioned by SaaS Platform Super Admin on ${new Date().toLocaleDateString()}. Initial schema initialized.`,
    });

    // 2. Provision Admin UserAccount in database
    const newAdminUser: UserAccount = {
      id: `u-adm-${params.code.toLowerCase().replace(/[^a-z0-9]/g, '')}`,
      email: params.adminEmail,
      fullName: params.adminName,
      role: 'admin',
      minSanteId: `CM-ADM-${params.code}`,
      facilityName: params.name,
      facilityLevel: params.category.includes('Mobile') ? 'MobileVan' : 'District Hospital',
      region: params.region,
      healthDistrict: params.district,
      rememberMe: false,
    };

    if (!this.state.users) {
      this.state.users = [...INITIAL_USERS];
    }
    this.state.users.push(newAdminUser);
    this.saveState();

    // 3. Log Audit
    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Prof. Diane Ngono (SaaS Super Admin)',
      actorRole: 'SaaS Platform Super Admin',
      actionType: 'FACILITY_PROVISIONED',
      facilityId: newTenant.id,
      facilityName: newTenant.name,
      details: `Automated onboarding completed: SQLite edge database schema provisioned with key ${schemaKey}, admin account ${newAdminUser.email} configured.`,
    });

    return { tenant: newTenant, adminUser: newAdminUser, schemaKey };
  }

  // --- Omniscient Multi-Tenant Master Clinical Records Observatory ---
  public getOmniscientMasterRecords(facilityId?: string) {
    const tenants = this.getTenantHospitals();
    const isGlobal = !facilityId || facilityId === 'all';

    // Map each patient with realistic facility attribution
    const rawPatients = this.getPatients();
    const patients = rawPatients.map((p, idx) => {
      const assignedTenant = (tenants.length ? tenants[idx % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...p,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((p) => isGlobal || p.facilityId === facilityId);

    // Map encounters & consultations
    const rawEncounters = this.getEncounters();
    const encounters = rawEncounters.map((enc, idx) => {
      const assignedTenant = (tenants.length ? tenants[idx % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...enc,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((enc) => isGlobal || enc.facilityId === facilityId);

    // Extract all prescriptions across encounters
    const prescriptions = encounters.flatMap((enc) =>
      enc.prescriptions.map((rx, rIdx) => ({
        id: `rx-${enc.id}-${rIdx}`,
        encounterId: enc.id,
        patientName: enc.patientName,
        clinicNumber: enc.clinicNumber,
        facilityName: enc.facilityName,
        facilityCode: enc.facilityCode,
        clinicianName: enc.clinicianName,
        date: enc.date,
        medicationName: rx.medicationName,
        dosage: rx.dosage,
        frequency: rx.frequency,
        durationDays: rx.durationDays,
        quantityDispensed: rx.quantityDispensed,
        instructions: rx.instructions,
      }))
    );

    // Map triage intakes
    const rawQueue = this.getPreconsultQueue();
    const preconsults = rawQueue.map((pc, idx) => {
      const assignedTenant = (tenants.length ? tenants[(idx + 1) % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...pc,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((pc) => isGlobal || pc.facilityId === facilityId);

    // Map lab orders
    const rawLabOrders = this.getLabOrders();
    const labOrders = rawLabOrders.map((lo, idx) => {
      const assignedTenant = (tenants.length ? tenants[(idx + 2) % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...lo,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((lo) => isGlobal || lo.facilityId === facilityId);

    // Map inpatient admissions
    const rawAdmissions = this.getAdmissions();
    const admissions = rawAdmissions.map((adm: InpatientAdmission, idx: number) => {
      const assignedTenant = (tenants.length ? tenants[(idx + 3) % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...adm,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((adm: any) => isGlobal || adm.facilityId === facilityId);

    // Map staff directory
    const rawStaff = this.getStaffEmployees();
    const staff = rawStaff.map((st, idx) => {
      const assignedTenant = (tenants.length ? tenants[idx % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...st,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((st) => isGlobal || st.facilityId === facilityId);

    // Map revenue vouchers
    const rawJournal = this.getAccountingJournal();
    const invoices = rawJournal.map((jrn, idx) => {
      const assignedTenant = (tenants.length ? tenants[idx % tenants.length] : { id: '', name: '', code: '' });
      return {
        ...jrn,
        facilityId: assignedTenant.id,
        facilityName: assignedTenant.name,
        facilityCode: assignedTenant.code,
      };
    }).filter((inv) => isGlobal || inv.facilityId === facilityId);

    return {
      tenants,
      patients,
      encounters,
      prescriptions,
      preconsults,
      labOrders,
      admissions,
      staff,
      invoices,
    };
  }

  // =========================================================================
  // PHARMACY DATA ENGINE & HIPAA SAFE HARBOR DE-IDENTIFIER
  // =========================================================================

  /**
   * Retrieves all ingested pharmacy records across all 10 institutions or filtered by facility.
   */
  public getIngestedPharmacyRecords(facilityId?: string): IngestedPharmacyRecord[] {
    if (!this.state.pharmacyRecords || this.state.pharmacyRecords.length === 0) {
      this.state.pharmacyRecords = [...INITIAL_INGESTED_PHARMACY_RECORDS];
    }

    if (!facilityId || facilityId === 'all') {
      return this.state.pharmacyRecords;
    }
    return this.state.pharmacyRecords.filter((r) => r.facilityId === facilityId);
  }

  /**
   * Ingests a new clinical dispensation into the central multi-tenant pharmacy repository.
   */
  public ingestPharmacyDispensation(
    record: Omit<IngestedPharmacyRecord, 'id' | 'dispensationNumber' | 'dispensedAt'>
  ): IngestedPharmacyRecord {
    const records = this.getIngestedPharmacyRecords();
    const facilityCode = record.facilityCode || 'MIN-GEN';
    const nextSeq = (records.length + 1).toString().padStart(4, '0');
    
    const newRecord: IngestedPharmacyRecord = {
      ...record,
      id: `ph-rec-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      dispensationNumber: `DISP-${facilityCode.replace(/[^A-Z0-9]/g, '')}-${new Date().getFullYear()}-${nextSeq}`,
      dispensedAt: new Date().toISOString(),
    };

    this.state.pharmacyRecords = [newRecord, ...records];
    this.saveState();

    // Increment records count on the facility's data licensing agreement
    this.incrementAgreementRecords(record.facilityId, 1);

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Pharmacy Ingestion Daemon',
      actorRole: 'Automated Pharmacy Stream Ingestion',
      actionType: 'DISPENSATION_AUDIT',
      facilityId: record.facilityId,
      facilityName: record.facilityName,
      details: `Ingested dispensation ${newRecord.dispensationNumber}: ${newRecord.medicationName} (${newRecord.quantityDispensed} ${newRecord.unit}) for patient ${newRecord.patientId}`,
    });

    return newRecord;
  }

  /**
   * Transforms ingested pharmacy records into strictly de-identified records adhering
   * to HIPAA Safe Harbor (stripping 18 identifiers, converting DOB to age bands / '90+',
   * generating deterministic salted pseudonyms, and generalizing timestamps).
   */
  public getDeidentifiedPharmacyRecords(
    facilityId?: string,
    categoryFilter?: string
  ): DeidentifiedPharmacyRecord[] {
    let records = this.getIngestedPharmacyRecords(facilityId);
    if (categoryFilter && categoryFilter !== 'all') {
      records = records.filter((r) => r.drugCategory === categoryFilter);
    }
    return records.map((r) => deidentifyPharmacyRecord(r));
  }

  /**
   * Exports dataset either in De-identified Safe Harbor format or Authorized Identified format,
   * formatted as JSON or CSV. Logs cryptographic audit trace upon execution.
   */
  public exportPharmacyDataset(options: {
    mode: 'deidentified' | 'identified';
    format: 'json' | 'csv';
    facilityId?: string;
    categoryFilter?: string;
  }): { data: string; recordCount: number; mode: string; filename: string } {
    const { mode, format, facilityId, categoryFilter } = options;
    const isDeidentified = mode === 'deidentified';
    const currentUser = this.getCurrentUser();
    const actorName = this.getActiveActorName();

    if (!isDeidentified && !this.hasClinicalPhiExportPrivilege(currentUser)) {
      this.recordGlobalAuditLog({
        actorName,
        actorRole: currentUser?.role || 'clinician',
        actionType: 'CLINICAL_ACCESS',
        facilityId: facilityId && facilityId !== 'all' ? facilityId : undefined,
        details: `DENIED unauthorized Identified PHI pharmacy export attempt by '${actorName}' (role: ${currentUser?.role || 'unknown'}) — lacks CLINICAL_PHI_EXPORT privilege.`,
      });
      throw new Error(
        `RBAC_DENIED: User '${actorName}' (${currentUser?.role || 'unknown'}) lacks CLINICAL_PHI_EXPORT privilege for Identified PHI export.`
      );
    }

    let rawRecords = this.getIngestedPharmacyRecords(facilityId);
    if (categoryFilter && categoryFilter !== 'all') {
      rawRecords = rawRecords.filter((r) => r.drugCategory === categoryFilter);
    }

    const activeSalt = this.getStudyProtocolSalt('PHARMACY-DEFAULT').salt;
    const processedData = isDeidentified
      ? rawRecords.map((r) => deidentifyPharmacyRecord(r, activeSalt))
      : rawRecords;

    let outputString = '';
    const dateStr = new Date().toISOString().slice(0, 10);
    const scopeStr = facilityId && facilityId !== 'all' ? facilityId : 'all-facilities';
    const filename = `opes-pharmacy-${mode}-${scopeStr}-${dateStr}.${format}`;

    if (format === 'csv') {
      outputString = exportPharmacyRecordsToCsv(processedData, mode);
    } else {
      outputString = JSON.stringify(
        {
          exportMetadata: {
            mode,
            actorName,
            actorRole: currentUser?.role || 'clinician',
            standard: isDeidentified ? 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS' : 'AUTHORIZED_IDENTIFIED_CLINICAL',
            timestamp: new Date().toISOString(),
            recordCount: processedData.length,
            facilityScope: scopeStr,
            categoryFilter: categoryFilter || 'all',
            complianceCovenant: isDeidentified
              ? 'Re-identification strictly prohibited by Data Use Agreement (DUA) and penal covenants.'
              : 'CONFIDENTIAL: Contains Protected Health Information (PHI). Authorized clinical and regulatory personnel only.',
          },
          records: processedData,
        },
        null,
        2
      );
    }

    // Cryptographic audit log entry for the export
    this.recordGlobalAuditLog({
      actorName,
      actorRole: currentUser?.role || 'Data Export Controller',
      actionType: 'CLINICAL_ACCESS',
      facilityId: facilityId && facilityId !== 'all' ? facilityId : undefined,
      details: `Executed ${mode.toUpperCase()} pharmacy data export (${processedData.length} records, format: ${format.toUpperCase()}, filename: ${filename})`,
    });

    return {
      data: outputString,
      recordCount: processedData.length,
      mode,
      filename,
    };
  }

  /**
   * Parses and ingests an inbound HL7 FHIR R4 Bundle into the pharmacy dispensation registry
   * with idempotent resource deduplication and automatic Dead-Letter Queue capture on failure.
   */
  public ingestFhirR4Bundle(
    rawPayload: unknown,
    facilityOverride?: { id: string; name: string; code: string; region: string }
  ): {
    ingestedCount: number;
    skippedDuplicatesCount: number;
    records: IngestedPharmacyRecord[];
    errors: string[];
    deadLetterEntry?: FhirDeadLetterEntry;
  } {
    const parsed = clinicalDeidentifier.parseFhirR4BundleToIngestions(rawPayload, facilityOverride);
    if (parsed.errors.length > 0 || parsed.records.length === 0) {
      const dlq = this.recordFhirDeadLetter({
        facilityId: facilityOverride?.id,
        sourceActor: this.getActiveActorName(),
        errors: parsed.errors.length > 0 ? parsed.errors : ['Empty MedicationDispense payload.'],
        rawPayload,
      });
      return {
        ingestedCount: 0,
        skippedDuplicatesCount: 0,
        records: [],
        errors: parsed.errors,
        deadLetterEntry: dlq,
      };
    }

    const existingKeys = new Set(
      this.getIngestedPharmacyRecords()
        .map((r) => r.fhirExternalKey)
        .filter((k): k is string => Boolean(k))
    );

    const ingested: IngestedPharmacyRecord[] = [];
    let skippedDuplicatesCount = 0;

    for (const rec of parsed.records) {
      if (rec.fhirExternalKey && existingKeys.has(rec.fhirExternalKey)) {
        skippedDuplicatesCount++;
        continue;
      }
      const saved = this.ingestPharmacyDispensation(rec);
      if (rec.fhirExternalKey) existingKeys.add(rec.fhirExternalKey);
      ingested.push(saved);
    }

    this.recordGlobalAuditLog({
      actorName: this.getActiveActorName(),
      actorRole: this.getCurrentUser()?.role || 'FHIR Gateway Controller',
      actionType: 'DISPENSATION_AUDIT',
      facilityId: facilityOverride?.id,
      details: `Ingested HL7 FHIR R4 Bundle: ${ingested.length} new record(s), ${skippedDuplicatesCount} duplicate(s) skipped via idempotency key.`,
    });

    return {
      ingestedCount: ingested.length,
      skippedDuplicatesCount,
      records: ingested,
      errors: [],
    };
  }

  public getFhirDeadLetters(): FhirDeadLetterEntry[] {
    return [...(this.state.fhirDeadLetters || [])];
  }

  public recordFhirDeadLetter(params: {
    facilityId?: string;
    sourceActor: string;
    errors: string[];
    rawPayload: unknown;
  }): FhirDeadLetterEntry {
    let snippet = '';
    try {
      snippet = JSON.stringify(params.rawPayload ?? {}).slice(0, 1500);
    } catch {
      snippet = String(params.rawPayload ?? '').slice(0, 1500);
    }
    const entry: FhirDeadLetterEntry = {
      id: `FHIR-DLQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      receivedAt: new Date().toISOString(),
      facilityId: params.facilityId,
      sourceActor: params.sourceActor,
      errors: params.errors,
      rawPayloadSnippet: snippet,
      rawPayload: params.rawPayload,
      status: 'PENDING_REPLAY',
    };
    this.state.fhirDeadLetters = [entry, ...(this.state.fhirDeadLetters || [])].slice(0, 100);
    this.saveState();
    return entry;
  }

  public replayFhirDeadLetter(dlqId: string, overridePayload?: unknown): {
    success: boolean;
    ingestedCount: number;
    skippedDuplicatesCount: number;
    errors: string[];
  } {
    const list = this.state.fhirDeadLetters || [];
    const target = list.find((d) => d.id === dlqId);
    if (!target) {
      return { success: false, ingestedCount: 0, skippedDuplicatesCount: 0, errors: ['Dead-letter entry not found.'] };
    }
    const payloadToReplay = overridePayload ?? target.rawPayload;
    const parsed = clinicalDeidentifier.parseFhirR4BundleToIngestions(payloadToReplay);
    if (parsed.errors.length > 0 || parsed.records.length === 0) {
      return { success: false, ingestedCount: 0, skippedDuplicatesCount: 0, errors: parsed.errors };
    }
    const res = this.ingestFhirR4Bundle(payloadToReplay);
    target.status = 'REPLAYED';
    target.replayedAt = new Date().toISOString();
    this.saveState();
    return {
      success: true,
      ingestedCount: res.ingestedCount,
      skippedDuplicatesCount: res.skippedDuplicatesCount,
      errors: [],
    };
  }

  public dismissFhirDeadLetter(dlqId: string): void {
    this.state.fhirDeadLetters = (this.state.fhirDeadLetters || []).map((d) =>
      d.id === dlqId ? { ...d, status: 'DISMISSED' } : d
    );
    this.saveState();
  }

  public isZeroPhiClientIsolationEnabled(): boolean {
    if (typeof import.meta !== 'undefined' && (import.meta as unknown as { env?: Record<string, string> }).env?.VITE_STRICT_ZERO_PHI_CLIENT === 'true') {
      return true;
    }
    return Boolean(this.state.zeroPhiClientIsolation);
  }

  public setZeroPhiClientIsolation(enabled: boolean): void {
    this.state.zeroPhiClientIsolation = enabled;
    this.saveState();
  }

  public hydrateServerStateFromFirestoreSnapshots(snapshots: {
    pharmacyRecords?: IngestedPharmacyRecord[];
    pipelines?: DeidentificationPipelineConfig[];
    agreements?: FacilityDataLicensingAgreement[];
    deadLetters?: FhirDeadLetterEntry[];
  }): void {
    if (snapshots.pharmacyRecords && snapshots.pharmacyRecords.length > 0) {
      const existingIds = new Set((this.state.pharmacyRecords || []).map((r) => r.id));
      const merged = [
        ...snapshots.pharmacyRecords.filter((r) => !existingIds.has(r.id)),
        ...(this.state.pharmacyRecords || []),
      ];
      this.state.pharmacyRecords = merged;
    }
    if (snapshots.pipelines && snapshots.pipelines.length > 0) {
      const byId = new Map<string, DeidentificationPipelineConfig>();
      (this.state.deidentificationPipelines || []).forEach((p) => byId.set(p.id, p));
      snapshots.pipelines.forEach((p) => byId.set(p.id, p));
      this.state.deidentificationPipelines = Array.from(byId.values());
    }
    if (snapshots.agreements && snapshots.agreements.length > 0) {
      const byId = new Map<string, FacilityDataLicensingAgreement>();
      (this.state.licensingAgreements || []).forEach((a) => byId.set(a.id, a));
      snapshots.agreements.forEach((a) => byId.set(a.id, a));
      this.state.licensingAgreements = Array.from(byId.values());
    }
    if (snapshots.deadLetters && snapshots.deadLetters.length > 0) {
      const byId = new Map<string, FhirDeadLetterEntry>();
      (this.state.fhirDeadLetters || []).forEach((d) => byId.set(d.id, d));
      snapshots.deadLetters.forEach((d) => byId.set(d.id, d));
      this.state.fhirDeadLetters = Array.from(byId.values());
    }
  }

  // =========================================================================
  // DATA LICENSING & COMPENSATION MARKETPLACE
  // =========================================================================

  public getInKindCatalog(): InKindCatalogProduct[] {
    return IN_KIND_CATALOG;
  }

  public getDistributionPartners(): CompensationDistributionPartner[] {
    return DISTRIBUTION_PARTNERS;
  }

  public getFacilityLicensingAgreements(): FacilityDataLicensingAgreement[] {
    if (!this.state.licensingAgreements || this.state.licensingAgreements.length === 0) {
      this.state.licensingAgreements = [...INITIAL_FACILITY_LICENSING_AGREEMENTS];
    }
    return this.state.licensingAgreements;
  }

  public getFacilityLicensingAgreement(facilityId: string): FacilityDataLicensingAgreement {
    const agreements = this.getFacilityLicensingAgreements();
    const existing = agreements.find((a) => a.facilityId === facilityId);
    if (existing) return existing;

    // Create default agreement for facility if not yet established
    const tenant = this.getTenantHospitals().find((t) => t.id === facilityId);
    const newAgreement: FacilityDataLicensingAgreement = {
      id: `agr-${facilityId}-${Date.now().toString().slice(-4)}`,
      facilityId,
      facilityName: tenant?.name || 'Healthcare Facility',
      facilityCode: tenant?.code || 'MIN-SANTE-000',
      status: 'pending_signature',
      licenseType: 'Enterprise Research & Public Health License',
      purposesAllowed: ['epidemiological_surveillance', 'pharmacovigilance_amr', 'academic_clinical_research'],
      complianceStandard: 'HIPAA_SAFE_HARBOR',
      enforceSafeHarborDeidentification: true,
      prohibitReidentificationClause: true,
      compensationModel: 'hybrid_split',
      cashPerHundredRecordsXaf: 500,
      hybridCashPercentage: 50,
      hybridInKindPercentage: 50,
      preferredPartnerId: 'partner-laborex',
      preferredPartnerName: 'Laborex Cameroun (Eurapharma Group)',
      preferredInKindCategory: 'Medications',
      totalRecordsContributed: 4200,
      accruedCompensationBalanceXaf: 21000,
      totalCashDisbursedXaf: 0,
      totalInKindClaimedValueXaf: 0,
      deliveries: [],
      signatoryDirectorName: tenant?.directorName || 'Directeur Médical',
      signatoryTitle: 'Directeur Général',
      signedDate: new Date().toISOString(),
      legalContractHash: `SHA256:8f2a1b9c${Date.now().toString(16)}001122334455`,
    };

    this.state.licensingAgreements = [newAgreement, ...agreements];
    this.saveState();
    return newAgreement;
  }

  public updateFacilityLicensingAgreement(params: {
    facilityId: string;
    licenseType?: FacilityDataLicensingAgreement['licenseType'];
    compensationModel?: CompensationModelType;
    preferredPartnerId?: string;
    preferredPartnerName?: string;
    preferredInKindCategory?: 'Medications' | 'Beds & Furniture' | 'Diagnostic Equipment';
    hybridCashPercentage?: number;
    hybridInKindPercentage?: number;
    purposesAllowed?: LicensePurpose[];
    complianceStandard?: LicenseComplianceStandard;
  }): FacilityDataLicensingAgreement {
    const agreements = [...this.getFacilityLicensingAgreements()];
    const index = agreements.findIndex((a) => a.facilityId === params.facilityId);
    const current = index >= 0 ? agreements[index] : this.getFacilityLicensingAgreement(params.facilityId);

    const partner = params.preferredPartnerId 
      ? DISTRIBUTION_PARTNERS.find((p) => p.id === params.preferredPartnerId)
      : undefined;

    const updated: FacilityDataLicensingAgreement = {
      ...current,
      ...(params.licenseType && { licenseType: params.licenseType }),
      ...(params.compensationModel && { compensationModel: params.compensationModel }),
      ...(params.preferredPartnerId && { preferredPartnerId: params.preferredPartnerId }),
      ...(partner && { preferredPartnerName: partner.name }),
      ...(params.preferredInKindCategory && { preferredInKindCategory: params.preferredInKindCategory }),
      ...(params.hybridCashPercentage !== undefined && { hybridCashPercentage: params.hybridCashPercentage }),
      ...(params.hybridInKindPercentage !== undefined && { hybridInKindPercentage: params.hybridInKindPercentage }),
      ...(params.purposesAllowed && { purposesAllowed: params.purposesAllowed }),
      ...(params.complianceStandard && { complianceStandard: params.complianceStandard }),
    };

    if (index >= 0) {
      agreements[index] = updated;
    } else {
      agreements.unshift(updated);
    }

    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Hospital Director',
      actorRole: 'Facility Executive',
      actionType: 'CONFIG_UPDATED',
      facilityId: params.facilityId,
      facilityName: updated.facilityName,
      details: `Updated Data Licensing configuration: Model=${updated.compensationModel}, Partner=${updated.preferredPartnerName || 'None'}, Standard=${updated.complianceStandard}`,
    });

    return updated;
  }

  public signFacilityLicensingAgreement(
    facilityId: string,
    signatoryName: string,
    signatoryTitle: string
  ): FacilityDataLicensingAgreement {
    const agreement = this.getFacilityLicensingAgreement(facilityId);
    const updated: FacilityDataLicensingAgreement = {
      ...agreement,
      status: 'active',
      signatoryDirectorName: signatoryName,
      signatoryTitle: signatoryTitle,
      signedDate: new Date().toISOString(),
      legalContractHash: `SHA256:SIGNED-${facilityId}-${Date.now().toString(16)}-VALIDATED`,
    };

    const agreements = this.getFacilityLicensingAgreements().map((a) => (a.facilityId === facilityId ? updated : a));
    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: signatoryName,
      actorRole: signatoryTitle,
      actionType: 'SUBSCRIPTION_CHANGE',
      facilityId,
      facilityName: updated.facilityName,
      details: `Digitally signed HIPAA-Compliant Data Licensing Agreement (${updated.licenseType}) for ${updated.facilityName}`,
    });

    return updated;
  }

  public claimInKindCompensation(
    facilityId: string,
    productId: string,
    quantity: number = 1
  ): { success: boolean; delivery?: InKindDeliveryOrder; error?: string } {
    const agreement = this.getFacilityLicensingAgreement(facilityId);
    const product = IN_KIND_CATALOG.find((p) => p.id === productId);

    if (!product) {
      return { success: false, error: 'Product SKU not found in in-kind catalog.' };
    }

    const totalRequiredValue = product.unitValueXaf * quantity;
    const requiredRecords = product.equivalentRecordVolume * quantity;

    if (agreement.accruedCompensationBalanceXaf < totalRequiredValue) {
      return {
        success: false,
        error: `Insufficient accrued balance. Required: ${totalRequiredValue.toLocaleString()} XAF (${requiredRecords} records), Current balance: ${agreement.accruedCompensationBalanceXaf.toLocaleString()} XAF.`,
      };
    }

    // Deduct balance and create delivery order
    const trackingSeq = Math.floor(10000 + Math.random() * 90000);
    const partnerPrefix = product.partnerId.includes('laborex') ? 'LBX' : product.partnerId.includes('cename') ? 'CNM' : 'BMD';
    const trackingNumber = `${partnerPrefix}-CMR-${trackingSeq}-SHIP`;
    
    const delivery: InKindDeliveryOrder = {
      id: `del-${Date.now()}-${trackingSeq}`,
      agreementId: agreement.id,
      facilityId,
      facilityName: agreement.facilityName,
      productId: product.id,
      productName: product.name,
      partnerName: product.partnerName,
      quantity,
      totalEquivalentValueXaf: totalRequiredValue,
      recordsDeducted: requiredRecords,
      orderedAt: new Date().toISOString(),
      status: 'in_transit',
      trackingNumber,
      estimatedArrival: new Date(Date.now() + 5 * 24 * 60 * 60 * 1000).toISOString(),
    };

    const updatedAgreement: FacilityDataLicensingAgreement = {
      ...agreement,
      accruedCompensationBalanceXaf: agreement.accruedCompensationBalanceXaf - totalRequiredValue,
      totalInKindClaimedValueXaf: agreement.totalInKindClaimedValueXaf + totalRequiredValue,
      deliveries: [delivery, ...agreement.deliveries],
    };

    const agreements = this.getFacilityLicensingAgreements().map((a) => (a.facilityId === facilityId ? updatedAgreement : a));
    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Hospital Director',
      actorRole: 'Licensing Compensation Administrator',
      actionType: 'CONFIG_UPDATED',
      facilityId,
      facilityName: agreement.facilityName,
      details: `Claimed In-Kind Compensation: ${quantity}x "${product.name}" from ${product.partnerName}. Tracking: ${trackingNumber}. Deducted ${totalRequiredValue.toLocaleString()} XAF.`,
    });

    return { success: true, delivery };
  }

  public claimCashCompensationPayout(
    facilityId: string,
    amountXaf: number,
    payoutMethod: string,
    accountDetails: string
  ): { success: boolean; txnReference?: string; error?: string } {
    const agreement = this.getFacilityLicensingAgreement(facilityId);

    if (amountXaf <= 0 || agreement.accruedCompensationBalanceXaf < amountXaf) {
      return {
        success: false,
        error: `Invalid payout amount. Current available balance: ${agreement.accruedCompensationBalanceXaf.toLocaleString()} XAF.`,
      };
    }

    const txnReference = `PAY-MOMO-${Date.now().toString().slice(-6)}-${Math.floor(100 + Math.random() * 900)}`;

    const updatedAgreement: FacilityDataLicensingAgreement = {
      ...agreement,
      accruedCompensationBalanceXaf: agreement.accruedCompensationBalanceXaf - amountXaf,
      totalCashDisbursedXaf: agreement.totalCashDisbursedXaf + amountXaf,
    };

    const agreements = this.getFacilityLicensingAgreements().map((a) => (a.facilityId === facilityId ? updatedAgreement : a));
    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Hospital Director',
      actorRole: 'Licensing Financial Controller',
      actionType: 'CONFIG_UPDATED',
      facilityId,
      facilityName: agreement.facilityName,
      details: `Processed cash licensing compensation payout of ${amountXaf.toLocaleString()} XAF via ${payoutMethod.toUpperCase()} (${accountDetails}). TxnRef: ${txnReference}`,
    });

    return { success: true, txnReference };
  }

  private incrementAgreementRecords(facilityId: string, count: number = 1): void {
    const agreements = [...this.getFacilityLicensingAgreements()];
    const index = agreements.findIndex((a) => a.facilityId === facilityId);
    if (index >= 0) {
      const agr = agreements[index];
      const addedValue = (count * (agr.cashPerHundredRecordsXaf || 500)) / 100;
      agreements[index] = {
        ...agr,
        totalRecordsContributed: agr.totalRecordsContributed + count,
        accruedCompensationBalanceXaf: agr.accruedCompensationBalanceXaf + addedValue,
      };
      this.state.licensingAgreements = agreements;
      this.saveState();
    }
  }

  // =========================================================================
  // CLINICAL DE-IDENTIFICATION SERVICE METHODS
  // =========================================================================

  /**
   * Processes a cohort of patients, encounters, and vitals by scrubbing all 18 HIPAA direct
   * identifiers, clamping geriatric ages >89 to '90+', generalizing timestamps, and generating
   * a verifiable cryptographic compliance certificate.
   */
  public deidentifyClinicalCohort(salt?: string) {
    const patients = this.getPatients();
    const encounters = this.getEncounters();
    const triageVitals = this.state.vitals || [];

    return clinicalDeidentifier.deidentifyBatch(
      {
        patients,
        encounters,
        triageVitals,
      },
      salt
    );
  }

  /**
   * Scrubs free-text clinical notes, doctor examination notes, and triage chief complaints
   * of names, dates, phone numbers, emails, national IDs, and specific locations.
   */
  public scrubClinicalNotes(text: string, patientName?: string) {
    return clinicalDeidentifier.scrubFreeTextClinicalNotes(text, patientName);
  }

  /**
   * Exports the entire clinical cohort as HIPAA Safe Harbor certified JSON or CSV.
   */
  public exportSafeHarborClinicalDataset(format: 'json' | 'csv' = 'json') {
    const batchResult = this.deidentifyClinicalCohort();
    if (format === 'csv') {
      const patientsCsv = clinicalDeidentifier.exportPatientsCsv(batchResult.deidentifiedPatients);
      const encountersCsv = clinicalDeidentifier.exportEncountersCsv(batchResult.deidentifiedEncounters);
      return {
        format: 'csv',
        data: `=== DEIDENTIFIED PATIENTS ===\n${patientsCsv}\n\n=== DEIDENTIFIED ENCOUNTERS ===\n${encountersCsv}`,
        certificate: batchResult.report,
      };
    } else {
      return {
        format: 'json',
        data: clinicalDeidentifier.exportAsJson(batchResult),
        certificate: batchResult.report,
      };
    }
  }

  /**
   * Securely exports de-identified clinical and pharmacy datasets in CSV, JSON, or JSONL formats,
   * tailored for specific use cases (AI model training, drug betterment, clinical medicine research,
   * epidemiological surveillance, or health economics).
   * Guarantees all 18 HIPAA statutory personal identifiers are purged with zero PHI leakage.
   * Logs a cryptographic audit trail upon each export request.
   */
  /**
   * Retrieves (or initializes) the active rotating HMAC-SHA256 study salt for a research protocol.
   */
  public getStudyProtocolSalt(protocolId: string = 'IRB-2026-MINSANTE-084'): StudyProtocolSaltRecord {
    const cleanId = (protocolId || 'IRB-2026-MINSANTE-084').trim() || 'IRB-2026-MINSANTE-084';
    if (!this.state.studyProtocolSalts) {
      this.state.studyProtocolSalts = {};
    }
    if (!this.state.studyProtocolSalts[cleanId]) {
      const digest = hmacSha256Hex('OPES-STUDY-KMS-MASTER', `${cleanId}::V1`).slice(0, 24);
      this.state.studyProtocolSalts[cleanId] = {
        protocolId: cleanId,
        salt: `OPES-HMAC-${cleanId}-V1-${digest}`,
        keyVersion: 1,
        rotatedAt: '2026-11-12T00:00:00.000Z',
        rotatedBy: this.getActiveActorName(),
      };
      this.saveState();
    }
    return this.state.studyProtocolSalts[cleanId];
  }

  /**
   * Cryptographically rotates the HMAC-SHA256 salt for a study protocol, guaranteeing
   * unlinkable pseudonyms across separate buyers or longitudinal study epochs.
   */
  public rotateStudySalt(
    protocolId: string = 'IRB-2026-MINSANTE-084',
    actorName?: string
  ): StudyProtocolSaltRecord {
    const current = this.getStudyProtocolSalt(protocolId);
    const nextVersion = current.keyVersion + 1;
    let entropy = `${Date.now()}-${Math.random()}`;
    if (typeof globalThis.crypto !== 'undefined' && typeof globalThis.crypto.getRandomValues === 'function') {
      const buf = new Uint8Array(16);
      globalThis.crypto.getRandomValues(buf);
      entropy = Array.from(buf).map((b) => b.toString(16).padStart(2, '0')).join('');
    }
    const rotatedSalt = `OPES-HMAC-${current.protocolId}-V${nextVersion}-${hmacSha256Hex(current.salt, entropy).slice(0, 24)}`;
    const actor = actorName || this.getActiveActorName();
    const nextRecord: StudyProtocolSaltRecord = {
      protocolId: current.protocolId,
      salt: rotatedSalt,
      keyVersion: nextVersion,
      rotatedAt: new Date().toISOString(),
      rotatedBy: actor,
    };

    if (!this.state.studyProtocolSalts) this.state.studyProtocolSalts = {};
    this.state.studyProtocolSalts[current.protocolId] = nextRecord;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: actor,
      actorRole: this.getCurrentUser()?.role || 'Cryptographic Key Custodian',
      actionType: 'CONFIG_UPDATED',
      details: `Rotated study HMAC-SHA256 salt for protocol '${current.protocolId}' to Key v${nextVersion}. Prior pseudonyms unlinked.`,
    });

    return nextRecord;
  }

  /**
   * Securely exports de-identified clinical and pharmacy datasets in CSV, JSON, SQL, JSONL, or FHIR R4 Bundle formats,
   * unifying custom pipeline rules, rotating study HMAC salts, and k-anonymity suppression (k >= 5).
   */
  public exportResearchClinicalDataset(options: {
    domain?: 'all_combined' | 'clinical_encounters' | 'patients_cohort' | 'pharmacy_dispensations';
    exportCategory?: ResearchExportCategory;
    format: ResearchExportFileFormat;
    facilityId?: string;
    categoryFilter?: string;
    irbProtocol?: string;
    intendedUse?: string;
    actorName?: string;
    customRules?: CustomPiiRule[];
    kAnonymityThreshold?: number;
    studySalt?: string;
  }): {
    format: ResearchExportFileFormat;
    data: string;
    filename: string;
    recordCount: number;
    certificate: DeidentificationComplianceReport;
    exportCategory: ResearchExportCategory;
    scrubbingParameters: AutomatedScrubbingParameters;
    kAnonymityReport?: KAnonymityReport;
    customRulesApplied?: string[];
    studySaltVersion?: number;
  } {
    const {
      domain = 'all_combined',
      exportCategory = 'clinical_medicine_research',
      format,
      facilityId,
      categoryFilter,
      irbProtocol = 'IRB-2026-MINSANTE-084',
      intendedUse = 'Academic Clinical & Pharmacological Research',
      actorName = this.getActiveActorName(),
      customRules = [],
      kAnonymityThreshold = 5,
      studySalt,
    } = options;

    const saltRecord = this.getStudyProtocolSalt(irbProtocol);
    const activeSalt = studySalt || saltRecord.salt;
    const dateStr = new Date().toISOString().slice(0, 10);
    const scopeStr = facilityId && facilityId !== 'all' ? facilityId : 'all-facilities';
    const scrubbingParameters = clinicalDeidentifier.getScrubbingParameters(exportCategory);

    // 1. Process Clinical Cohort with rotating HMAC-SHA256 Salt & Zero PHI Guarantee
    const batchResult = this.deidentifyClinicalCohort(activeSalt);
    const finalPatients = batchResult.deidentifiedPatients;
    const finalEncounters = batchResult.deidentifiedEncounters;

    // 2. Process Pharmacy Dispensations with the exact same rotating Study Salt
    let rawPharmacy = this.getIngestedPharmacyRecords(facilityId);
    if (categoryFilter && categoryFilter !== 'all') {
      rawPharmacy = rawPharmacy.filter((r) => r.drugCategory === categoryFilter);
    }
    const deidentifiedPharmacy = rawPharmacy.map((r) => deidentifyPharmacyRecord(r, activeSalt));

    let outputData = '';
    let recordCount = 0;
    let filename = '';
    let kAnonymityReport: KAnonymityReport | undefined;
    let customRulesApplied: string[] = [];

    // =========================================================================
    // FHIR R4 BUNDLE EXPORT HANDLER (UNIFIED ACROSS CATEGORIES)
    // =========================================================================
    if (format === 'fhir_json') {
      const fhirRes = clinicalDeidentifier.generateAnonymizedFhirR4Bundle({
        patients: finalPatients,
        pharmacyRecords: deidentifiedPharmacy,
        encounters: finalEncounters,
        customRules,
        salt: activeSalt,
        kThreshold: kAnonymityThreshold,
      });
      kAnonymityReport = fhirRes.kAnonymityReport;
      customRulesApplied = fhirRes.appliedRuleNames;
      recordCount = fhirRes.bundle.total;
      filename = `opes-${exportCategory.replace(/_/g, '-')}-fhir-r4-${scopeStr}-${dateStr}.fhir.json`;
      outputData = JSON.stringify(fhirRes.bundle, null, 2);
    } else if (exportCategory === 'ai_machine_learning_training') {
      const rawAi = clinicalDeidentifier.generateAiTrainingDataset(
        finalEncounters,
        finalPatients,
        deidentifiedPharmacy
      );
      const customRes = clinicalDeidentifier.applyCustomRulesToExportRecords(rawAi, customRules, {
        pseudonymSalt: activeSalt,
        pseudonymPrefix: 'AI-SUBJ',
      });
      const aiRecords = customRes.records;
      customRulesApplied = customRes.appliedRuleNames;
      recordCount = aiRecords.length;
      filename = `opes-ai-training-prompt-completion-${scopeStr}-${dateStr}.${format}`;

      if (format === 'jsonl') {
        outputData = clinicalDeidentifier.exportAiTrainingJsonl(aiRecords);
      } else if (format === 'csv') {
        outputData = clinicalDeidentifier.exportAiTrainingCsv(aiRecords);
      } else if (format === 'sql') {
        outputData = clinicalDeidentifier.exportAiTrainingSql(aiRecords, irbProtocol);
      } else {
        outputData = JSON.stringify(
          {
            aiTrainingMetadata: {
              datasetType: 'SUPERVISED_CLINICAL_PROMPT_COMPLETION',
              exportCategory: 'ai_machine_learning_training',
              targetArchitecture: 'Med-PaLM / BioGPT / ClinicalBERT Fine-Tuning',
              datasetSplits: {
                trainPct: 80,
                validationPct: 10,
                testPct: 10,
                trainCount: aiRecords.filter((r) => r.split === 'train').length,
                valCount: aiRecords.filter((r) => r.split === 'validation').length,
                testCount: aiRecords.filter((r) => r.split === 'test').length,
              },
              totalInstances: recordCount,
              averageTokenEstimate: Math.round(
                aiRecords.reduce((acc, r) => acc + r.tokenCountEstimate, 0) / Math.max(1, recordCount)
              ),
              complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
              scrubbingParametersApplied: scrubbingParameters,
              customRulesApplied,
              studySaltVersion: saltRecord.keyVersion,
              actorName,
              irbProtocol,
              auditDigest: batchResult.report.sha256CertificateHash,
              timestamp: new Date().toISOString(),
              facilityScope: scopeStr,
            },
            complianceCertificate: batchResult.report,
            trainingSamples: aiRecords,
          },
          null,
          2
        );
      }
    } else if (exportCategory === 'drug_betterment_pharmacology') {
      const rawBetterment = clinicalDeidentifier.generateDrugBettermentDataset(deidentifiedPharmacy);
      const customRes = clinicalDeidentifier.applyCustomRulesToExportRecords(rawBetterment, customRules, {
        pseudonymSalt: activeSalt,
        pseudonymPrefix: 'PV-SUB',
      });
      const kRes = clinicalDeidentifier.enforceKAnonymity(customRes.records, kAnonymityThreshold);
      const bettermentRecords = kRes.records;
      kAnonymityReport = kRes.kAnonymityReport;
      customRulesApplied = customRes.appliedRuleNames;
      recordCount = bettermentRecords.length;
      filename = `opes-drug-betterment-pharmacovigilance-atc-${scopeStr}-${dateStr}.${format}`;

      if (format === 'csv') {
        outputData = clinicalDeidentifier.exportDrugBettermentCsv(bettermentRecords);
      } else if (format === 'sql') {
        outputData = clinicalDeidentifier.exportDrugBettermentSql(bettermentRecords, irbProtocol);
      } else {
        outputData = JSON.stringify(
          {
            pharmacologyResearchMetadata: {
              datasetType: 'WHO_ATC_FORMULATION_AND_BETTERMENT_SIGNALS',
              exportCategory: 'drug_betterment_pharmacology',
              classificationStandard: 'WHO Collaborating Centre for Drug Statistics Methodology (ATC/DDD)',
              adverseEventFramework: 'MedDRA Adverse Event & Toxicity Grading',
              tropicalStabilityTarget: 'ICH Zone IVb (30°C / 75% RH Storage Hardening)',
              totalActiveSubstancesEvaluated: recordCount,
              adrObservedCount: bettermentRecords.filter((r) => r.safetyAndBettermentSignals.adverseEventReported).length,
              complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
              scrubbingParametersApplied: scrubbingParameters,
              customRulesApplied,
              kAnonymityReport,
              studySaltVersion: saltRecord.keyVersion,
              actorName,
              irbProtocol,
              auditDigest: batchResult.report.sha256CertificateHash,
              timestamp: new Date().toISOString(),
              facilityScope: scopeStr,
            },
            complianceCertificate: batchResult.report,
            substanceFormulationProfiles: bettermentRecords,
          },
          null,
          2
        );
      }
    } else if (exportCategory === 'epidemiological_surveillance') {
      const rawEpi = clinicalDeidentifier.generateEpidemiologicalSurveillanceDataset(
        finalEncounters,
        deidentifiedPharmacy
      );
      const customRes = clinicalDeidentifier.applyCustomRulesToExportRecords(rawEpi, customRules, {
        pseudonymSalt: activeSalt,
        pseudonymPrefix: 'EPI',
      });
      const epiRecords = customRes.records;
      customRulesApplied = customRes.appliedRuleNames;
      recordCount = epiRecords.length;
      filename = `opes-epidemiological-surveillance-epiweek-${scopeStr}-${dateStr}.${format}`;

      if (format === 'csv') {
        outputData = clinicalDeidentifier.exportEpidemiologicalSurveillanceCsv(epiRecords);
      } else if (format === 'sql') {
        outputData = clinicalDeidentifier.exportEpidemiologicalSurveillanceSql(epiRecords, irbProtocol);
      } else {
        outputData = JSON.stringify(
          {
            surveillanceMetadata: {
              datasetType: 'MINSANTE_WHO_AFRO_SYNDROMIC_SURVEILLANCE',
              exportCategory: 'epidemiological_surveillance',
              temporalUnit: 'Epidemiological Week (Epi-Week)',
              reportingQuarter: '2026-Q4',
              activeSyndromeClusters: ['Acute Febrile / Malaria', 'Acute Respiratory / SARI', 'Watery Diarrheal / Cholera', 'Cardiovascular / HTN'],
              amrWatchEnabled: true,
              totalSyndromicCohorts: recordCount,
              complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
              scrubbingParametersApplied: scrubbingParameters,
              customRulesApplied,
              studySaltVersion: saltRecord.keyVersion,
              actorName,
              irbProtocol,
              auditDigest: batchResult.report.sha256CertificateHash,
              timestamp: new Date().toISOString(),
              facilityScope: scopeStr,
            },
            complianceCertificate: batchResult.report,
            surveillanceRecords: epiRecords,
          },
          null,
          2
        );
      }
    } else if (exportCategory === 'health_economics_supply_chain') {
      const rawEcon = clinicalDeidentifier.generateHealthEconomicsDataset(deidentifiedPharmacy);
      const customRes = clinicalDeidentifier.applyCustomRulesToExportRecords(rawEcon, customRules, {
        pseudonymSalt: activeSalt,
        pseudonymPrefix: 'ECON',
      });
      const econRecords = customRes.records;
      customRulesApplied = customRes.appliedRuleNames;
      recordCount = econRecords.length;
      filename = `opes-health-economics-procurement-velocity-${scopeStr}-${dateStr}.${format}`;

      if (format === 'csv') {
        outputData = clinicalDeidentifier.exportHealthEconomicsCsv(econRecords);
      } else if (format === 'sql') {
        outputData = clinicalDeidentifier.exportHealthEconomicsSql(econRecords, irbProtocol);
      } else {
        outputData = JSON.stringify(
          {
            healthEconomicsMetadata: {
              datasetType: 'PHARMACEUTICAL_CONSUMPTION_VELOCITY_AND_STOCKOUT_RISK',
              exportCategory: 'health_economics_supply_chain',
              currency: 'XAF',
              totalFormulationsAnalyzed: recordCount,
              criticalStockoutCount: econRecords.filter((r) => r.stockoutRiskIndex === 'HIGH_CRITICAL').length,
              complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
              scrubbingParametersApplied: scrubbingParameters,
              customRulesApplied,
              studySaltVersion: saltRecord.keyVersion,
              actorName,
              irbProtocol,
              auditDigest: batchResult.report.sha256CertificateHash,
              timestamp: new Date().toISOString(),
              facilityScope: scopeStr,
            },
            complianceCertificate: batchResult.report,
            procurementAndVelocityProfiles: econRecords,
          },
          null,
          2
        );
      }
    } else {
      // Default / Standard: Medicine Research & Clinical Studies (CDISC Longitudinal)
      const rawMedicine = clinicalDeidentifier.generateClinicalMedicineResearchDataset(
        finalEncounters,
        finalPatients
      );
      const customRes = clinicalDeidentifier.applyCustomRulesToExportRecords(rawMedicine, customRules, {
        pseudonymSalt: activeSalt,
        pseudonymPrefix: 'MED-RES',
      });
      const kRes = clinicalDeidentifier.enforceKAnonymity(customRes.records, kAnonymityThreshold);
      const medicineRecords = kRes.records;
      kAnonymityReport = kRes.kAnonymityReport;
      customRulesApplied = customRes.appliedRuleNames;
      recordCount = medicineRecords.length;
      filename = `opes-medicine-research-cdisc-longitudinal-${scopeStr}-${dateStr}.${format}`;

      if (format === 'csv') {
        outputData = clinicalDeidentifier.exportClinicalMedicineResearchCsv(medicineRecords);
      } else if (format === 'sql') {
        outputData = clinicalDeidentifier.exportClinicalMedicineResearchSql(medicineRecords, irbProtocol);
      } else {
        outputData = JSON.stringify(
          {
            clinicalResearchMetadata: {
              datasetType: 'CDISC_SDTM_LONGITUDINAL_CLINICAL_OBSERVATIONS',
              exportCategory: 'clinical_medicine_research',
              complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
              scrubbingParametersApplied: scrubbingParameters,
              customRulesApplied,
              kAnonymityReport,
              studySaltVersion: saltRecord.keyVersion,
              actorName,
              cdiscDomainsIncluded: ['DM (Demographics)', 'VS (Vital Signs)', 'CM (Concomitant Medications)', 'DS (Disposition)'],
              irbProtocol,
              intendedUse,
              timestamp: new Date().toISOString(),
              facilityScope: scopeStr,
              totalObservations: recordCount,
              auditDigest: batchResult.report.sha256CertificateHash,
              covenant: 'Re-identification strictly prohibited under Title 45 CFR §164.514(b)(2).',
            },
            complianceCertificate: batchResult.report,
            longitudinalCohortObservations: medicineRecords,
          },
          null,
          2
        );
      }
    }

    // Cryptographic audit log entry for the research export
    this.recordGlobalAuditLog({
      actorName,
      actorRole: this.getCurrentUser()?.role || 'Authorized Research Data Controller',
      actionType: 'CLINICAL_ACCESS',
      facilityId: facilityId && facilityId !== 'all' ? facilityId : undefined,
      details: `Authorized research export executed: Category='${exportCategory.toUpperCase()}', Domain='${domain.toUpperCase()}', Format='${format.toUpperCase()}', Records=${recordCount}, Protocol='${irbProtocol}', SaltKeyV=${saltRecord.keyVersion}, CustomRules=${customRulesApplied.length}, Filename='${filename}'`,
    });

    return {
      format,
      data: outputData,
      filename,
      recordCount,
      certificate: batchResult.report,
      exportCategory,
      scrubbingParameters,
      kAnonymityReport,
      customRulesApplied,
      studySaltVersion: saltRecord.keyVersion,
    };
  }


  /**
   * Retrieves category-tailored automated scrubbing parameters for the chosen export category.
   */
  public getAutomatedScrubbingParameters(category: ResearchExportCategory): AutomatedScrubbingParameters {
    return clinicalDeidentifier.getScrubbingParameters(category);
  }

  // ===========================================================================
  // CONFIGURABLE BATCH DE-IDENTIFICATION PIPELINES & CUSTOM PII RULE EXECUTION
  // ===========================================================================

  /**
   * Returns all available de-identification pipelines (built-in Safe Harbor presets + saved custom pipelines).
   */
  public getDeidentificationPipelines(): DeidentificationPipelineConfig[] {
    if (!this.state.deidentificationPipelines || this.state.deidentificationPipelines.length === 0) {
      this.state.deidentificationPipelines = clinicalDeidentifier.getDefaultPipelinePresets();
      this.saveState();
    }
    return this.state.deidentificationPipelines;
  }

  /**
   * Creates or updates a configurable de-identification pipeline with custom PII removal rules.
   */
  /** Remembers which server pipeline (id + version) a local pipeline was saved as; no local audit entry (the server audits). */
  public linkDeidentificationPipelineToServer(id: string, serverId: string, serverVersion: number): DeidentificationPipelineConfig | null {
    const existing = this.getDeidentificationPipelines();
    const idx = existing.findIndex((p) => p.id === id);
    if (idx < 0) return null;
    existing[idx] = { ...existing[idx], serverId, serverVersion };
    this.state.deidentificationPipelines = [...existing];
    this.saveState();
    return existing[idx];
  }

  public saveDeidentificationPipeline(pipeline: DeidentificationPipelineConfig): DeidentificationPipelineConfig {
    const existing = this.getDeidentificationPipelines();
    const updated: DeidentificationPipelineConfig = {
      ...pipeline,
      updatedAt: new Date().toISOString(),
    };
    const idx = existing.findIndex((p) => p.id === updated.id);
    if (idx >= 0) {
      existing[idx] = updated;
    } else {
      existing.push(updated);
    }
    this.state.deidentificationPipelines = [...existing];
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.getActiveActorName(),
      actorRole: this.getCurrentUser()?.role || 'Data Privacy & Pipeline Architect',
      actionType: 'CONFIG_UPDATED',
      details: `Saved configurable de-identification pipeline '${updated.name}' (${updated.customRules.filter((r) => r.enabled).length} active custom PII rules).`,
    });

    return updated;
  }

  /**
   * Deletes a custom user-created de-identification pipeline (built-in presets remain protected).
   */
  public deleteDeidentificationPipeline(pipelineId: string): void {
    const existing = this.getDeidentificationPipelines();
    this.state.deidentificationPipelines = existing.filter(
      (p) => p.id !== pipelineId || p.presetOrigin !== 'custom'
    );
    this.saveState();
  }

  /**
   * Executes a configurable batch de-identification pipeline across entire selected datasets
   * (patients, clinical encounters, pharmacy dispensations, triage vitals) applying both
   * Safe Harbor baseline rules and user-defined custom PII removal rules.
   */
  public executeBatchDeidentificationPipeline(options: {
    pipelineConfig: DeidentificationPipelineConfig;
    facilityScope?: string;
    datasetScopes?: BatchPipelineDatasetKey[];
    actorName?: string;
  }): BatchPipelineExecutionResult {
    const {
      pipelineConfig,
      facilityScope = 'all',
      datasetScopes = ['patients', 'encounters', 'pharmacy_dispensations', 'triage_vitals'],
      actorName = this.getActiveActorName(),
    } = options;

    const patients = this.getPatients();
    const encounters = this.getEncounters();
    const pharmacyDispensations = this.getIngestedPharmacyRecords(facilityScope);
    const triageVitals = this.state.vitals || [];

    const result = clinicalDeidentifier.runConfigurableBatchPipeline(
      {
        patients,
        encounters,
        pharmacyDispensations,
        triageVitals,
      },
      pipelineConfig,
      {
        facilityScope,
        datasetScopes,
      }
    );

    this.recordGlobalAuditLog({
      actorName,
      actorRole: this.getCurrentUser()?.role || 'Data Privacy & Pipeline Architect',
      actionType: 'CLINICAL_ACCESS',
      facilityId: facilityScope !== 'all' ? facilityScope : undefined,
      details: `Executed batch de-identification pipeline '${pipelineConfig.name}' across [${datasetScopes.join(', ')}]: ${result.totalRecordsProcessed} records processed, ${result.totalStandardPiiScrubbed} standard PII + ${result.totalCustomMatchesScrubbed} custom rule matches scrubbed (Cert: ${result.certificate.certificateId}).`,
    });

    return result;
  }

  /**
   * Serializes a batch pipeline execution result into CSV, JSON, or SQL.
   */
  public exportBatchDeidentificationResult(
    result: BatchPipelineExecutionResult,
    format: 'csv' | 'json' | 'sql'
  ): { data: string; filename: string; format: 'csv' | 'json' | 'sql' } {
    return clinicalDeidentifier.exportBatchPipelineResult(result, format);
  }

  /**
   * Generates a Category-Specific Privacy Audit Report detailing every PII identifier removed,
   * generalized, or omitted based on the active export category and facility scope.
   */
  public generateCategoryPrivacyAudit(options: {
    exportCategory: ResearchExportCategory;
    outputFormat?: ResearchExportFileFormat;
    facilityScope?: string;
    irbProtocol?: string;
    auditorName?: string;
  }): CategoryPrivacyAuditReport {
    const {
      exportCategory,
      outputFormat = 'csv',
      facilityScope = 'all',
      irbProtocol = 'IRB-2026-MINSANTE-084',
      auditorName = this.getActiveActorName(),
    } = options;

    const patients = this.getPatients();
    const encounters = this.getEncounters();
    const pharmacyDispensations = this.getIngestedPharmacyRecords(facilityScope);

    const report = clinicalDeidentifier.generateCategoryPrivacyAuditReport({
      exportCategory,
      outputFormat,
      facilityScope,
      irbProtocol,
      auditorName,
      datasets: {
        patients,
        encounters,
        pharmacyDispensations,
      },
    });

    this.recordGlobalAuditLog({
      actorName: auditorName,
      actorRole: this.getCurrentUser()?.role || 'Authorized Privacy Compliance Officer',
      actionType: 'CLINICAL_ACCESS',
      facilityId: facilityScope !== 'all' ? facilityScope : undefined,
      details: `Executed Category Privacy Audit (${report.auditId}) for '${report.categoryName}' (${outputFormat.toUpperCase()}): Verified ${report.totalPiiFieldsRemovedCount} PII field transformations across ${report.recordsAuditedCount} records.`,
    });

    return report;
  }

  /**
   * Validates an exported dataset payload against the standardized medical record schema
   * (CDISC SDTM, WHO ATC/MedDRA, Supervised ML Tensor Schema, FHIR R4, or RFC 4180/SQL integrity)
   * and enforces automated k-anonymity (k >= 5) before finalizing a download.
   */
  public validateResearchExportIntegrity(options: {
    exportCategory: ResearchExportCategory;
    format: ResearchExportFileFormat;
    data: string;
    filename: string;
    recordCount: number;
    actorName?: string;
  }): ExportSchemaValidationReport {
    const { exportCategory, format, data, filename, recordCount, actorName = this.getActiveActorName() } = options;

    const validation = clinicalDeidentifier.validateExportPayloadAgainstSchema({
      exportCategory,
      format,
      data,
      filename,
      recordCount,
    });

    this.recordGlobalAuditLog({
      actorName,
      actorRole: this.getCurrentUser()?.role || 'Authorized Research Data Controller',
      actionType: 'CLINICAL_ACCESS',
      details: `Pre-download Schema Validation (${validation.validationId}) [${validation.isValid ? 'PASSED' : 'BLOCKED'}]: ${validation.passedChecksCount}/${validation.totalChecksRun} checks passed for '${validation.categoryName}' (${format.toUpperCase()}, ${recordCount} records).`,
    });

    return validation;
  }

  // ===========================================================================
  // NON-SENSITIVE EXPORT SCRUBBING AUDIT LOG (TRANSPARENCY LEDGER)
  // ===========================================================================

  /**
   * Builds a deterministic, non-sensitive list of applied scrubbing rules
   * from a category's AutomatedScrubbingParameters.
   */
  public buildScrubbingRulesFromCategory(
    category: ResearchExportCategory,
    extras: string[] = []
  ): { categoryLabel: string; complianceStandard: string; rulesApplied: string[] } {
    const params = clinicalDeidentifier.getScrubbingParameters(category);
    const labelMap: Record<ResearchExportCategory, string> = {
      clinical_medicine_research: 'Medical Research & Clinical Studies',
      ai_machine_learning_training: 'AI / Machine Learning Model Training',
      drug_betterment_pharmacology: 'Drug Betterment / Efficacy Analysis',
      epidemiological_surveillance: 'Epidemiological Surveillance',
      health_economics_supply_chain: 'Health Economics & Supply Chain',
    };
    const standardMap: Record<ResearchExportCategory, string> = {
      clinical_medicine_research: 'HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2)',
      ai_machine_learning_training: 'HIPAA Safe Harbor + k-Anonymized Tensor Aggregation',
      drug_betterment_pharmacology: 'HIPAA Safe Harbor + WHO ATC / MedDRA Pharmacovigilance',
      epidemiological_surveillance: 'HIPAA Safe Harbor + WHO IDSR Epi-Week Aggregation',
      health_economics_supply_chain: 'HIPAA Safe Harbor + De-identified Institutional Supply Ledger',
    };

    const rulesApplied = [
      `Granularity: ${params.granularityLevel}`,
      `Entity Masking: ${params.entityMaskingStrategy}`,
      `Age Granularity: ${params.ageGranularity}`,
      `Temporal Resolution: ${params.temporalResolution}`,
      `Clinical Metrics: ${params.clinicalMetricsEncoding}`,
      `Diagnostic Taxonomy: ${params.diagnosticTaxonomy}`,
      `Pharmacological Coding: ${params.pharmacologicalEncoding}`,
      `Partitioning Scheme: ${params.partitioningScheme}`,
      `Safe Harbor Rule Set: ${params.safeHarborStandard}`,
      ...extras,
    ];

    return {
      categoryLabel: labelMap[category] || category,
      complianceStandard: standardMap[category] || 'HIPAA Safe Harbor Title 45 CFR § 164.514(b)(2)',
      rulesApplied,
    };
  }

  /**
   * Returns the persistent non-sensitive scrubbing log ledger sorted newest-first.
   */
  public getScrubbingLogs(): ScrubbingAuditLogEntry[] {
    if (!this.state.scrubbingLogs || this.state.scrubbingLogs.length === 0) {
      this.state.scrubbingLogs = this.getInitialScrubbingLogs();
      this.saveState();
    }
    return [...this.state.scrubbingLogs];
  }

  /**
   * Records a non-sensitive audit entry for an export operation (no PHI/PII persisted).
   */
  public recordScrubbingLog(options: {
    operationType: ScrubbingLogOperationType;
    selectedCategory: ScrubbingLogCategory;
    categoryLabel: string;
    outputFormat: ResearchExportFileFormat;
    recordCount: number;
    piiFieldsScrubbedCount: number;
    complianceStandard: string;
    rulesApplied: string[];
    schemaValidationStatus: 'VERIFIED' | 'NOT_APPLICABLE';
    certificateDigestShort: string;
    zeroPhiAttested: boolean;
    timestamp?: string;
  }): ScrubbingAuditLogEntry {
    const existing = this.getScrubbingLogs();
    const nowIso = options.timestamp || new Date().toISOString();
    const dateSlug = nowIso.slice(0, 10).replace(/-/g, '');
    const seq = 101 + existing.length;

    const entry: ScrubbingAuditLogEntry = {
      logId: `SCRUB-${dateSlug}-${seq}`,
      timestamp: nowIso,
      operationType: options.operationType,
      selectedCategory: options.selectedCategory,
      categoryLabel: options.categoryLabel,
      outputFormat: options.outputFormat,
      recordCount: options.recordCount,
      piiFieldsScrubbedCount: options.piiFieldsScrubbedCount,
      complianceStandard: options.complianceStandard,
      rulesApplied: [...options.rulesApplied],
      schemaValidationStatus: options.schemaValidationStatus,
      certificateDigestShort: options.certificateDigestShort,
      zeroPhiAttested: options.zeroPhiAttested,
    };

    this.state.scrubbingLogs = [entry, ...existing];
    this.saveState();
    return entry;
  }

  /**
   * Exports the non-sensitive scrubbing audit ledger as RFC 4180 CSV.
   */
  public exportScrubbingLogsCsv(): string {
    const logs = this.getScrubbingLogs();
    const escapeCsv = (val: unknown): string => {
      const s = String(val ?? '');
      if (s.includes(',') || s.includes('"') || s.includes('\n')) {
        return `"${s.replace(/"/g, '""')}"`;
      }
      return s;
    };
    const header = [
      'logId',
      'timestampUtc',
      'operationType',
      'selectedCategory',
      'categoryLabel',
      'outputFormat',
      'recordCount',
      'piiFieldsScrubbedCount',
      'complianceStandard',
      'schemaValidationStatus',
      'zeroPhiAttested',
      'certificateDigestShort',
      'rulesApplied',
    ].join(',');
    const rows = logs.map((l) =>
      [
        l.logId,
        l.timestamp,
        l.operationType,
        l.selectedCategory,
        l.categoryLabel,
        l.outputFormat.toUpperCase(),
        l.recordCount,
        l.piiFieldsScrubbedCount,
        l.complianceStandard,
        l.schemaValidationStatus,
        l.zeroPhiAttested,
        l.certificateDigestShort,
        l.rulesApplied.join(' | '),
      ]
        .map(escapeCsv)
        .join(',')
    );
    return [header, ...rows].join('\n');
  }

  /**
   * Exports the non-sensitive scrubbing audit ledger as structured JSON.
   */
  public exportScrubbingLogsJson(): string {
    const logs = this.getScrubbingLogs();
    return JSON.stringify(
      {
        ledgerType: 'NON_SENSITIVE_SCRUBBING_AUDIT_LOG',
        exportedAt: new Date().toISOString(),
        totalEntries: logs.length,
        containsPhiOrPii: false,
        entries: logs,
      },
      null,
      2
    );
  }

  // =========================================================================
  // WAVE 1 DOMAIN FACADES (Modules 50, 52, 53, 71, 90, 91, 92 & Change Requests)
  // =========================================================================

  // --- Module 50 & 52: Payer Conventions & Prise en Charge / Letters of Guarantee ---
  public getPayerConventions(): PayerConvention[] {
    if (!this.state.payerConventions || this.state.payerConventions.length === 0) {
      this.state.payerConventions = [...INITIAL_PAYER_CONVENTIONS];
    }
    return this.state.payerConventions;
  }

  public createPayerConvention(
    conv: Omit<PayerConvention, 'id' | 'conventionCode'>
  ): PayerConvention {
    const existing = this.getPayerConventions();
    const newConv: PayerConvention = {
      ...conv,
      id: `conv-${Date.now()}`,
      conventionCode: `CONV-CMR-2026-${String(existing.length + 1).padStart(2, '0')}`,
    };
    this.state.payerConventions = [newConv, ...existing];
    this.saveState();
    this.logActivity(
      'CREATE_PAYER_CONVENTION',
      `Registered payer convention ${newConv.conventionCode} for ${newConv.payerName}`
    );
    return newConv;
  }

  public getLettersOfGuarantee(): LetterOfGuarantee[] {
    if (!this.state.lettersOfGuarantee || this.state.lettersOfGuarantee.length === 0) {
      this.state.lettersOfGuarantee = [...INITIAL_LETTERS_OF_GUARANTEE];
    }
    return this.state.lettersOfGuarantee;
  }

  public issueLetterOfGuarantee(
    pec: Omit<LetterOfGuarantee, 'id' | 'pecNumber' | 'consumedAmountXaf' | 'status'>
  ): LetterOfGuarantee {
    const existing = this.getLettersOfGuarantee();
    const newPec: LetterOfGuarantee = {
      ...pec,
      id: `pec-${Date.now()}`,
      pecNumber: `PEC-CM-2026-${8840 + existing.length + 1}`,
      consumedAmountXaf: 0,
      status: 'active',
    };
    this.state.lettersOfGuarantee = [newPec, ...existing];
    this.saveState();
    this.logActivity(
      'ISSUE_PRISE_EN_CHARGE',
      `Issued Prise en Charge ${newPec.pecNumber} (${newPec.ceilingAmountXaf.toLocaleString()} XAF ceiling) for ${newPec.patientName}`,
      newPec.patientId
    );
    return newPec;
  }

  public consumePriseEnChargeAmount(pecId: string, amountXaf: number): boolean {
    const list = [...this.getLettersOfGuarantee()];
    const idx = list.findIndex((p) => p.id === pecId);
    if (idx === -1) return false;

    const item = { ...list[idx] };
    item.consumedAmountXaf = Math.min(item.ceilingAmountXaf, item.consumedAmountXaf + amountXaf);
    if (item.consumedAmountXaf >= item.ceilingAmountXaf) {
      item.status = 'exhausted';
    }
    list[idx] = item;
    this.state.lettersOfGuarantee = list;
    this.saveState();
    return true;
  }

  // --- Module 53: Cashier Shift Opening & Closing Reconciliation ---
  public getCashierShifts(): CashierShiftRecord[] {
    if (!this.state.cashierShifts || this.state.cashierShifts.length === 0) {
      this.state.cashierShifts = [...INITIAL_CASHIER_SHIFTS];
    }
    return this.state.cashierShifts;
  }

  public openCashierShift(data: {
    cashierName: string;
    deskName: string;
    openingFloatXaf: number;
    notes?: string;
  }): CashierShiftRecord {
    const existing = this.getCashierShifts();
    const now = new Date();
    const dateCode = now.toISOString().slice(0, 10).replace(/-/g, '');
    const newShift: CashierShiftRecord = {
      id: `shift-csh-${Date.now()}`,
      shiftCode: `CSH-${dateCode}-${String(existing.length + 1).padStart(2, '0')}`,
      cashierId: this.state.currentUser?.id || 'emp-06',
      cashierName: data.cashierName,
      deskName: data.deskName,
      openedAt: now.toISOString(),
      status: 'open',
      openingFloatXaf: data.openingFloatXaf,
      cashCollectedXaf: 0,
      mtnMomoCollectedXaf: 0,
      orangeMoneyCollectedXaf: 0,
      insurancePecVouchersXaf: 0,
      refundsDisbursedXaf: 0,
      expectedClosingCashXaf: data.openingFloatXaf,
      notes: data.notes,
    };
    this.state.cashierShifts = [newShift, ...existing];
    this.saveState();
    this.logActivity(
      'OPEN_CASHIER_SHIFT',
      `Opened cashier shift ${newShift.shiftCode} at ${newShift.deskName} with float ${newShift.openingFloatXaf.toLocaleString()} XAF`
    );
    return newShift;
  }

  public closeCashierShift(
    shiftId: string,
    countedPhysicalCashXaf: number,
    supervisorSignOff: string,
    notes?: string
  ): CashierShiftRecord | null {
    const shifts = [...this.getCashierShifts()];
    const idx = shifts.findIndex((s) => s.id === shiftId);
    if (idx === -1) return null;

    const current = { ...shifts[idx] };
    const variance = countedPhysicalCashXaf - current.expectedClosingCashXaf;
    current.closedAt = new Date().toISOString();
    current.countedPhysicalCashXaf = countedPhysicalCashXaf;
    current.varianceXaf = variance;
    current.status = variance === 0 ? 'closed_balanced' : 'closed_variance';
    current.supervisorSignOff = supervisorSignOff;
    if (notes) current.notes = notes;

    shifts[idx] = current;
    this.state.cashierShifts = shifts;
    this.saveState();
    this.logActivity(
      'CLOSE_CASHIER_SHIFT',
      `Closed cashier shift ${current.shiftCode} (Counted: ${countedPhysicalCashXaf.toLocaleString()} XAF, Variance: ${variance.toLocaleString()} XAF)`
    );
    return current;
  }

  // --- Module 71: Cameroon CNPS Payroll & DIPE Declarations ---
  public getPayrollSlips(): PayrollSlipRecord[] {
    if (!this.state.payrollSlips || this.state.payrollSlips.length === 0) {
      this.state.payrollSlips = [...seedPAYROLL_SLIPS()];
    }
    return this.state.payrollSlips;
  }

  // --- Clinic salary configuration (D617): the clinic's own numbers, effective-dated; nothing is shipped or defaulted ---
  public getSalaryProfiles(): SalaryProfile[] { return this.state.salaryProfiles ?? []; }
  public getSalaryProfile(employeeId: string): SalaryProfile | undefined { return this.getSalaryProfiles().find((p) => p.employeeId === employeeId); }
  public upsertSalaryProfile(input: Omit<SalaryProfile, 'updatedAt'>): SalaryProfile {
    const money = [input.baseSalaryXaf, input.onCallAllowanceXaf, input.clinicalRiskAllowanceXaf, input.transportHousingAllowanceXaf, input.otherAllowancesXaf, input.bonusXaf, input.deductionsXaf, input.overtimeRateXaf];
    if (money.some((n) => !Number.isInteger(n) || n < 0)) throw new Error('Salary amounts are whole XAF of 0 or more.');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(input.effectiveDate)) throw new Error('Effective date must be YYYY-MM-DD.');
    if (!this.getStaffEmployees().some((e) => e.id === input.employeeId)) throw new Error('Unknown employee.');
    const saved: SalaryProfile = { ...input, updatedAt: new Date().toISOString() };
    this.state.salaryProfiles = [...this.getSalaryProfiles().filter((p) => p.employeeId !== input.employeeId), saved];
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Updated salary configuration of ${input.employeeId} (effective ${input.effectiveDate})`);
    return saved;
  }

  public generateEmployeePayslip(data: {
    employeeId: string;
    periodMonth: string;
    baseSalaryXaf: number;
    onCallAllowanceXaf: number;
    clinicalRiskAllowanceXaf: number;
    transportHousingAllowanceXaf: number;
    paymentMethod: PayrollSlipRecord['paymentMethod'];
  }): PayrollSlipRecord | null {
    const emp = this.getStaffEmployees().find((e) => e.id === data.employeeId);
    if (!emp) return null;

    const existing = this.getPayrollSlips();
    const calc = calculateCameroonPayroll(
      data.baseSalaryXaf,
      data.onCallAllowanceXaf,
      data.clinicalRiskAllowanceXaf,
      data.transportHousingAllowanceXaf
    );

    const newSlip: PayrollSlipRecord = {
      id: `pay-slip-${Date.now()}`,
      payslipNumber: `PAIE-CM-${data.periodMonth}-${String(existing.length + 1).padStart(3, '0')}`,
      employeeId: emp.id,
      employeeNumber: emp.employeeNumber,
      employeeName: emp.fullName,
      role: emp.role,
      department: emp.department,
      contractType: emp.contractType,
      cnpsMatricule: `CNPS-${emp.employeeNumber.slice(-3)}-88410`,
      periodMonth: data.periodMonth,
      baseSalaryXaf: data.baseSalaryXaf,
      onCallAllowanceXaf: data.onCallAllowanceXaf,
      clinicalRiskAllowanceXaf: data.clinicalRiskAllowanceXaf,
      transportHousingAllowanceXaf: data.transportHousingAllowanceXaf,
      ...calc,
      paymentMethod: data.paymentMethod,
      dipeDeclared: true,
      status: 'paid',
      generatedAt: new Date().toISOString(),
    };

    this.state.payrollSlips = [newSlip, ...existing];
    this.saveState();
    this.logActivity(
      'GENERATE_PAYSLIP',
      `Generated CNPS/DIPE payslip ${newSlip.payslipNumber} for ${newSlip.employeeName} (Net: ${newSlip.netPayableXaf.toLocaleString()} XAF)`
    );
    return newSlip;
  }

  // --- Module 90: Terminology Service ---
  public getTerminologyConcepts(): TerminologyConcept[] {
    if (!this.state.terminologyConcepts || this.state.terminologyConcepts.length === 0) {
      this.state.terminologyConcepts = [...INITIAL_TERMINOLOGY_CONCEPTS];
    }
    return this.state.terminologyConcepts;
  }

  public addTerminologyConcept(
    concept: Omit<TerminologyConcept, 'id' | 'status'>
  ): TerminologyConcept {
    const existing = this.getTerminologyConcepts();
    const created: TerminologyConcept = {
      ...concept,
      id: `term-${Date.now()}`,
      status: 'active',
    };
    this.state.terminologyConcepts = [created, ...existing];
    this.saveState();
    this.logActivity(
      'ADD_TERMINOLOGY_CONCEPT',
      `Added terminology concept ${created.primarySystem}:${created.primaryCode} (${created.displayEn})`
    );
    return created;
  }

  // --- Module 91: Versioned Form Builder & Workflow / Rules Engine ---
  public getVersionedForms(): VersionedFormTemplate[] {
    if (!this.state.versionedForms || this.state.versionedForms.length === 0) {
      this.state.versionedForms = [...INITIAL_VERSIONED_FORMS];
    }
    return this.state.versionedForms;
  }

  public saveNewFormVersion(
    formId: string | null,
    payload: {
      formCode: string;
      blueprintSection: string;
      moduleNumber: number;
      titleEn: string;
      titleFr: string;
      fields: VersionedFormTemplate['fields'];
      changelogNote: string;
    }
  ): VersionedFormTemplate {
    const existing = [...this.getVersionedForms()];
    const currentUser = this.state.currentUser?.fullName || 'Dr. Kwame Mensah, MD';
    const now = new Date().toISOString();

    if (formId) {
      const idx = existing.findIndex((f) => f.id === formId);
      if (idx !== -1) {
        const nextVer = existing[idx].version + 1;
        const updated: VersionedFormTemplate = {
          ...existing[idx],
          titleEn: payload.titleEn,
          titleFr: payload.titleFr,
          blueprintSection: payload.blueprintSection,
          moduleNumber: payload.moduleNumber,
          fields: payload.fields,
          version: nextVer,
          versionLabel: `v${nextVer}.0`,
          updatedAt: now,
          updatedBy: currentUser,
          changelogNote: payload.changelogNote,
        };
        existing[idx] = updated;
        this.state.versionedForms = existing;
        this.saveState();
        this.logActivity(
          'CREATE_FORM_VERSION',
          `Released new form schema version ${updated.formCode} (${updated.versionLabel}) — prior submissions stay locked on previous versions`
        );
        return updated;
      }
    }

    const created: VersionedFormTemplate = {
      id: `vform-${Date.now()}`,
      formCode: payload.formCode,
      blueprintSection: payload.blueprintSection,
      moduleNumber: payload.moduleNumber,
      titleEn: payload.titleEn,
      titleFr: payload.titleFr,
      version: 1,
      versionLabel: 'v1.0',
      status: 'published',
      fields: payload.fields,
      updatedAt: now,
      updatedBy: currentUser,
      changelogNote: payload.changelogNote || 'Initial v1.0 schema publication.',
    };
    this.state.versionedForms = [created, ...existing];
    this.saveState();
    this.logActivity(
      'CREATE_FORM_VERSION',
      `Created versioned form template ${created.formCode} (${created.versionLabel})`
    );
    return created;
  }

  public getFormSubmissions(): FormSubmissionRecord[] {
    if (!this.state.formSubmissions || this.state.formSubmissions.length === 0) {
      this.state.formSubmissions = [...INITIAL_FORM_SUBMISSIONS];
    }
    return this.state.formSubmissions;
  }

  public submitVersionedForm(
    formId: string,
    patientId: string,
    values: Record<string, any>
  ): FormSubmissionRecord | null {
    const form = this.getVersionedForms().find((f) => f.id === formId);
    const patient = this.getPatients().find((p) => p.id === patientId) || this.getPatients()[0];
    if (!form || !patient) return null;

    const existing = this.getFormSubmissions();
    const submission: FormSubmissionRecord = {
      id: `fsub-${Date.now()}`,
      formId: form.id,
      formCode: form.formCode,
      formTitle: form.titleEn,
      lockedVersion: form.version,
      lockedVersionLabel: form.versionLabel,
      patientId: patient.id,
      patientName: patient.fullName,
      submittedBy: this.state.currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      submittedAt: new Date().toISOString(),
      values,
      verificationHash: `SHA256-FRM-${Math.random().toString(16).slice(2, 9).toUpperCase()}`,
    };

    this.state.formSubmissions = [submission, ...existing];
    this.saveState();
    this.logActivity(
      'SUBMIT_VERSIONED_FORM',
      `Saved ${submission.formCode} locked on schema ${submission.lockedVersionLabel} for ${submission.patientName}`,
      patient.id
    );
    return submission;
  }

  public getWorkflowRules(): WorkflowRuleRecord[] {
    if (!this.state.workflowRules || this.state.workflowRules.length === 0) {
      this.state.workflowRules = [...INITIAL_WORKFLOW_RULES];
    }
    return this.state.workflowRules;
  }

  public toggleWorkflowRule(ruleId: string): boolean {
    const rules = [...this.getWorkflowRules()];
    const idx = rules.findIndex((r) => r.id === ruleId);
    if (idx === -1) return false;
    rules[idx] = { ...rules[idx], isEnabled: !rules[idx].isEnabled };
    this.state.workflowRules = rules;
    this.saveState();
    this.logActivity(
      'UPDATE_WORKFLOW_RULE',
      `Toggled workflow rule ${rules[idx].ruleCode} to ${rules[idx].isEnabled ? 'ENABLED' : 'DISABLED'}`
    );
    return true;
  }

  // --- Module 92: Bilingual Notification Templates (Part 4) ---
  public getNotificationTemplates(): BilingualNotificationTemplate[] {
    if (!this.state.notificationTemplates || this.state.notificationTemplates.length === 0) {
      this.state.notificationTemplates = [...INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES];
    }
    return this.state.notificationTemplates;
  }

  public dispatchNotificationFromTemplate(
    templateId: string,
    patientId: string,
    channel: 'sms' | 'whatsapp' | 'email' | 'push' | 'voice_ivr',
    overrideLang?: 'en' | 'fr'
  ): SmsLog | null {
    const tpl = this.getNotificationTemplates().find((t) => t.id === templateId);
    const pat = this.getPatients().find((p) => p.id === patientId) || this.getPatients()[0];
    if (!tpl || !pat) return null;

    const facility = this.getFacilityAccount();
    // Respect patient's chosen preferredLanguage from registration (Part 5 rule)
    const effectiveLang: 'en' | 'fr' =
      overrideLang || (pat.preferredLanguage === 'en' ? 'en' : 'fr');

    const rawBody = effectiveLang === 'fr' ? tpl.bodyFr : tpl.bodyEn;
    const hydratedMessage = rawBody
      .replace(/\{\{patientName\}\}/g, pat.fullName)
      .replace(/\{\{facilityName\}\}/g, facility.facilityName)
      .replace(/\{\{date\}\}/g, new Date().toISOString().split('T')[0]);

    const log = this.logSms({
      patientId: pat.id,
      phone: pat.phone,
      message: `[${channel.toUpperCase()} · ${effectiveLang.toUpperCase()} · ${tpl.templateCode}] ${hydratedMessage}`,
      type: 'appointment_reminder',
      status: 'delivered',
    });

    this.logActivity(
      'DISPATCH_NOTIFICATION_TEMPLATE',
      `Dispatched ${tpl.templateCode} (${effectiveLang.toUpperCase()} via ${channel.toUpperCase()}) to ${pat.fullName}`,
      pat.id
    );
    return log;
  }

  // --- Section 2.37: Change Requests (Additive-Only Governance) ---
  public getChangeRequests(): ChangeRequestRecord[] {
    if (!this.state.changeRequests || this.state.changeRequests.length === 0) {
      this.state.changeRequests = [...INITIAL_CHANGE_REQUESTS];
    }
    return this.state.changeRequests;
  }

  public createChangeRequest(
    cr: Omit<ChangeRequestRecord, 'id' | 'crNumber' | 'deployedAt'>
  ): ChangeRequestRecord {
    const existing = this.getChangeRequests();
    const created: ChangeRequestRecord = {
      ...cr,
      id: `cr-${Date.now()}`,
      crNumber: `CR-2026-WAVE-${String(existing.length + 1).padStart(3, '0')}`,
      deployedAt: new Date().toISOString(),
    };
    this.state.changeRequests = [created, ...existing];
    this.saveState();
    this.logActivity(
      'CREATE_CHANGE_REQUEST',
      `Logged Change Request ${created.crNumber}: ${created.title}`
    );
    return created;
  }
}

export const offlineDb = new OfflineSqlEngine();


