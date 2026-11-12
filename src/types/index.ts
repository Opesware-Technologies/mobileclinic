/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic — Field Health Platform by Opes Health Systems
 */

export type Language = 'en' | 'fr' | 'es' | 'pidgin' | 'fulfulde';
export type AppRole = 'clinician' | 'admin' | 'patient';

export type AgeBracket = 'all' | 'pediatric' | 'adult' | 'geriatric';

export type TriageAcuity = 'emergency' | 'urgent' | 'routine';

export type FollowUpStatus = 'pending' | 'contacted' | 'resolved' | 'requires_visit';

export interface UserAccount {
  id: string;
  email: string;
  fullName: string;
  role: AppRole;
  clinicianRole?: 'doctor' | 'nurse';
  minSanteId?: string; // MINSANTE professional registration ID
  facilityName: string; // e.g. Hôpital de District de Deido / Mobile Clinic Unit
  facilityLevel: 'District Hospital' | 'CMA' | 'CSI' | 'MobileVan';
  region: string;
  healthDistrict: string;
  rememberMe?: boolean;
  biometricCredentials?: Array<{
    id: string;
    publicKey: string;
    counter: number;
    createdAt: string;
  }>;
}

export interface Patient {
  id: string;
  clinicNumber: string;
  nationalHealthId?: string; // Cameroon INS (Identifiant National de Santé - MINSANTE)
  fullName: string;
  age: number;
  gender: 'male' | 'female' | 'other';
  phone: string;
  village: string;
  region?: string;
  healthDistrict?: string;
  coordinates?: { lat: number; lng: number };
  emergencyContact?: string;
  knownAllergies: string[];
  chronicConditions: string[];
  registeredAt: string;
}

export interface TriageScoreResult {
  score: number; // 0-10 Modified Early Warning Score / ETAT
  acuity: TriageAcuity;
  label: string;
  colorClass: string;
  bgClass: string;
  borderClass: string;
  triggers: string[];
  rationale: string;
  recommendedAction: string;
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

export type SyncStatus = 'pending' | 'syncing' | 'synced' | 'failed' | 'conflict';

export type SyncEntity =
  | 'patients'
  | 'preconsult_records'
  | 'triage_vitals'
  | 'clinical_encounters'
  | 'inventory_items'
  | 'follow_up_records';

export interface SyncQueueItem {
  id: string;
  entity: SyncEntity;
  recordId: string;
  action: 'INSERT' | 'UPDATE' | 'DELETE';
  timestamp: string;
  summary: string;
  status: SyncStatus;
  pgSql: string;
  payload: Record<string, any>;
  retryCount: number;
  sizeBytes: number;
  lastAttempt?: string;
  errorMessage?: string;
  pgTxnId?: string;
}

export interface SyncAuditLog {
  id: string;
  timestamp: string;
  itemsCount: number;
  status: 'success' | 'partial' | 'failed';
  batchId: string;
  serverEndpoint: string;
  durationMs: number;
  details: string;
}

export type DocumentTemplateType =
  | 'medical_certificate'
  | 'lab_referral'
  | 'immunization_record'
  | 'counter_referral'
  | 'epidemic_notification'
  | 'birth_notification'
  | 'death_certificate'
  | 'surgical_consent'
  | 'admission_form'
  | 'discharge_summary'
  | 'prescription_official'
  | 'anc_followup_detailed'
  | 'lab_results_report'
  | 'radiology_report'
  | 'treatment_sheet'
  | 'consultation_form'
  | 'inventory_requisition'
  | 'staff_schedule_official';

export interface GeneratedDocument {
  id: string;
  templateType: DocumentTemplateType;
  title: string;
  patientId: string;
  patientName: string;
  nationalHealthId?: string;
  facilityName: string;
  clinicianName: string;
  minSanteId?: string;
  issuedDate: string;
  contentData: Record<string, any>;
  verificationCode: string;
}

// --- Insurance & Coverage ---
export type InsuranceProvider = 'CNPS' | 'AXA Mansard' | 'Orange Assurance' | 'MTN Save' | 'Allianz' | 'NSIA' | 'Chanas';

export interface PatientInsurancePolicy {
  id: string;
  patientId: string;
  provider: InsuranceProvider;
  policyNumber: string;
  groupNumber?: string;
  expiryDate: string;
  coverageLevel: 'Standard' | 'Premium' | 'VIP';
  status: 'active' | 'expired' | 'suspended' | 'pending_verification';
  lastVerifiedAt?: string;
}

export interface InsuranceVerificationLog {
  id: string;
  policyId: string;
  timestamp: string;
  status: 'verified' | 'denied' | 'error';
  message: string;
  verifiedBy: string;
  isOfflineOverride: boolean;
}

// --- Resource Scheduling ---
export type ResourceCategory = 'room' | 'equipment' | 'vehicle';

export interface HospitalResource {
  id: string;
  name: string;
  category: ResourceCategory;
  description: string;
  status: 'available' | 'maintenance' | 'out_of_service';
  location: string;
}

export interface ResourceBooking {
  id: string;
  resourceId: string;
  purpose: string;
  patientId?: string;
  startTime: string;
  endTime: string;
  bookedBy: string;
  status: 'confirmed' | 'pending' | 'cancelled';
}

export interface StaffShift {
  id: string;
  userId: string;
  userName: string;
  startTime: string;
  endTime: string;
  role: string;
  assignedArea: string;
  status: 'scheduled' | 'active' | 'completed' | 'absent';
}

// --- Audit & Compliance ---
export type AuditAction = 
  | 'LOGIN' | 'LOGOUT' 
  | 'CREATE_PATIENT' | 'UPDATE_PATIENT' | 'DELETE_PATIENT'
  | 'GENERATE_DOCUMENT' | 'CREATE_ENCOUNTER' | 'CREATE_TRIAGE'
  | 'EXPORT_DATA' | 'IMPORT_DATA' | 'UPDATE_SYSTEM_CONFIG'
  | 'RESTOCK_INVENTORY' | 'DISPENSE_INVENTORY'
  | 'VERIFY_INSURANCE' | 'ENROLL_INSURANCE' | 'BOOK_RESOURCE' | 'CREATE_SHIFT'
  | 'CREATE_LAB_ORDER' | 'UPDATE_LAB_ORDER' | 'DELETE_LAB_ORDER'
  | 'CREATE_INVOICE' | 'RECORD_PAYMENT'
  | 'UPDATE_FACILITY' | 'CREATE_STAFF' | 'UPDATE_STAFF' | 'DELETE_STAFF' | 'UPDATE_TARIFF' | 'UPDATE_RBAC';

export interface MpiPatientRecord {
  ins: string; // Cameroon National Health ID
  cniNumber?: string; // Carte Nationale d'Identité
  fullName: string;
  birthDate: string;
  gender: 'male' | 'female' | 'other';
  phone: string;
  region: string;
  healthDistrict: string;
  primaryFacility: string;
  matchConfidence: number; // e.g. 98.5%
  status: 'active' | 'merged' | 'flagged';
  linkedLocalId?: string;
}

export interface GatewayNode {
  id: string;
  name: string;
  endpoint: string;
  role: 'primary' | 'secondary' | 'dr_edge';
  status: 'healthy' | 'degraded' | 'offline';
  latencyMs: number;
  region: string;
}

export interface InteropTestResult {
  testId: string;
  name: string;
  protocol: 'HL7-FHIR-R4' | 'DHIS2-REST' | 'MINSANTE-MPI-SOAP/REST';
  status: 'success' | 'warning' | 'error';
  latencyMs: number;
  httpStatus: number;
  payloadSummary: string;
  timestamp: string;
  responsePayload: Record<string, any>;
}

// --- Hospital SaaS: Revenue Cycle ---
export type PaymentMethod = 'cash' | 'mobile_money' | 'insurance' | 'bank_transfer';
export type InvoiceStatus = 'draft' | 'unpaid' | 'partial' | 'paid' | 'void';

export interface InvoiceLine {
  id: string;
  description: string;
  quantity: number;
  unitPrice: number;
  total: number;
  category: 'consultation' | 'lab' | 'pharmacy' | 'ward' | 'bed' | 'procedure';
}

export type BillingLineItem = InvoiceLine;

export interface BillingInvoice {
  id: string;
  patientId: string;
  patientName: string;
  issuedAt: string;
  dueDate: string;
  status: InvoiceStatus;
  lines: InvoiceLine[];
  subtotal: number;
  tax: number;
  discount: number;
  totalAmount: number;
  balanceDue: number;
  insurancePolicyId?: string;
}

export interface PaymentTransaction {
  id: string;
  invoiceId: string;
  amount: number;
  method: PaymentMethod;
  provider?: string; // MTN, Orange, AXA, CNPS
  reference: string;
  timestamp: string;
  recordedBy: string;
}

// --- Hospital SaaS: Inpatient (IPD) ---
export interface Ward {
  id: string;
  name: string;
  category: 'general' | 'pediatric' | 'maternity' | 'surgical' | 'icu';
  capacity: number;
  facilityId: string;
}

export interface Bed {
  id: string;
  wardId: string;
  label: string; // e.g. "BED-01"
  status: 'available' | 'occupied' | 'reserved' | 'cleaning';
  currentAdmissionId?: string;
}

export interface InpatientAdmission {
  id: string;
  patientId: string;
  patientName: string;
  wardId: string;
  bedId: string;
  admittedAt: string;
  admittedBy: string;
  provisionalDiagnosis: string;
  status: 'admitted' | 'discharged' | 'transferred';
  dischargeDate?: string;
  summary?: string;
}

export interface NursingNote {
  id: string;
  admissionId: string;
  timestamp: string;
  nurseName: string;
  vitals?: VitalSigns;
  observation: string;
  interventions: string;
}

// --- Specialized Clinical Programs ---
export interface PregnancyRecord {
  id: string;
  patientId: string;
  expectedDeliveryDate: string;
  gravidity: number;
  parity: number;
  status: 'active' | 'completed' | 'terminated';
  riskFactors: string[];
}

export interface HIVProgramRecord {
  id: string;
  patientId: string;
  enrollmentDate: string;
  artStartDate?: string;
  regimen: string;
  latestViralLoad?: number;
  latestCD4?: number;
  status: 'active' | 'lost_to_followup' | 'transferred' | 'deceased';
}

// --- LIS & Radiology ---
export interface LabSpecimen {
  id: string;
  encounterId: string;
  type: 'blood' | 'urine' | 'sputum' | 'swab';
  collectedAt: string;
  status: 'collected' | 'received' | 'processing' | 'completed';
}

export interface RadiologyStudy {
  id: string;
  patientId: string;
  type: 'xray' | 'ultrasound' | 'ct' | 'mri';
  bodyPart: string;
  orderedAt: string;
  status: 'ordered' | 'performed' | 'interpreted' | 'completed' | 'rejected';
  findings?: string;
  interpretation?: string;
  imageUrl?: string; // Placeholder for DICOM viewer integration
}

// --- Communication & Messaging ---
export interface ChatMessage {
  id: string;
  senderId: string;
  senderName: string;
  text: string;
  timestamp: string;
  channelId: string; // facility-wide or private
}

export interface SmsLog {
  id: string;
  patientId: string;
  phone: string;
  message: string;
  type: 'appointment_reminder' | 'lab_ready' | 'medication_alert';
  status: 'sent' | 'delivered' | 'failed';
  timestamp: string;
}

// --- Technical: Multi-Tenancy & RBAC ---
export type Permission = 
  | 'view_clinical' | 'edit_clinical' 
  | 'view_billing' | 'edit_billing'
  | 'manage_users' | 'view_reports' 
  | 'view_ipd' | 'edit_ipd';

export interface UserRole {
  id: string;
  name: string;
  permissions: Permission[];
}

export interface FacilityConfig {
  id: string;
  name: string;
  modulesEnabled: string[]; // e.g. ["billing", "ipd", "anc"]
  dhis2Endpoint?: string;
}

// --- Public Health & Tele-Health ---
export interface PublicHealthAlert {
  id: string;
  title: string;
  category: 'epidemic' | 'vaccination' | 'ministry_notice';
  severity: 'low' | 'medium' | 'high' | 'critical';
  publishedDate: string;
  description: string;
  region?: string;
  actionRequired?: string;
}

export interface RemoteConsultRequest {
  id: string;
  patientId: string;
  patientName: string;
  requestingClinician: string;
  consultantName?: string;
  priority: 'routine' | 'urgent' | 'emergency';
  requestedAt: string;
  status: 'queued' | 'active' | 'completed' | 'canceled';
  reason: string;
  meetingUrl?: string;
  consultationType?: 'video' | 'audio';
  durationMinutes?: number;
  consultationNotes?: string;
  completedAt?: string;
  clinicNumber?: string;
}

export interface AuditLogEntry {
  id: string;
  timestamp: string;
  userId: string;
  userName: string;
  userRole: AppRole;
  action: AuditAction;
  entityId?: string; // ID of the affected patient, encounter, etc.
  details: string;
  ipAddress?: string; // Simulated
  status: 'success' | 'failure';
}





export interface CdsAlert {
  id: string;
  type: 'sepsis' | 'dehydration' | 'hypoxia' | 'hyperglycemia' | 'hypertension';
  severity: 'warning' | 'critical';
  title: string;
  message: string;
  recommendation: string;
  triggeredBy: string[]; // e.g. ["High HR", "Low BP"]
}

// --- Emergency Broadcast System ---
export type EmergencyCode = 'code_blue' | 'code_red' | 'code_yellow' | 'code_black' | 'code_pink' | 'trauma';

export interface EmergencyBroadcast {
  id: string;
  codeType: EmergencyCode;
  title: string;
  location: string;
  wardId?: string;
  patientName?: string;
  patientId?: string;
  initiatorName: string;
  initiatorRole: string;
  initiatedAt: string;
  notes?: string;
  status: 'active' | 'resolved' | 'acknowledged';
  acknowledgedBy: Array<{ name: string; role: string; timestamp: string }>;
  checklist: Array<{ id: string; label: string; checked: boolean; checkedBy?: string; checkedAt?: string }>;
  resolvedAt?: string;
  resolvedBy?: string;
}

// --- Lab Management Dashboard (LIS) ---
export type LabTestCategory = 'hematology' | 'parasitology' | 'biochemistry' | 'microbiology' | 'serology' | 'urinalysis';
export type SpecimenCollectionStatus = 'pending_collection' | 'collected' | 'received' | 'processing' | 'completed' | 'rejected';
export type LabUrgency = 'routine' | 'urgent' | 'stat_emergency';

export interface LabResultItem {
  parameter: string;
  value: string;
  unit: string;
  referenceRange: string;
  flag?: 'normal' | 'high' | 'low' | 'critical';
}

export interface LabOrderRequest {
  id: string;
  accessionNumber: string;
  patientId: string;
  patientName: string;
  clinicNumber: string;
  testCategory: LabTestCategory;
  testName: string;
  specimenType: 'blood' | 'serum' | 'urine' | 'sputum' | 'swab' | 'stool' | 'csf';
  specimenStatus: SpecimenCollectionStatus;
  urgency: LabUrgency;
  clinicalIndication: string;
  requestedBy: string;
  requestedAt: string;
  collectedAt?: string;
  receivedAt?: string;
  completedAt?: string;
  status: 'pending' | 'in_progress' | 'completed' | 'cancelled';
  results?: LabResultItem[];
  interpretation?: string;
  performedBy?: string;
  verifiedBy?: string;
}

export interface PlatformSubscription {
  id: string;
  hospitalName: string;
  planName: 'District Hospital Tier' | 'Mobile Van Tier' | 'Regional Referral Tier';
  amount: number;
  provider: 'MTN MoMo' | 'Orange Money';
  reference: string;
  status: 'successful' | 'pending' | 'failed';
  timestamp: string;
  billingCycle: 'monthly' | 'annual';
}

export type MobileMoneyProvider = 'MTN MoMo' | 'Orange Money';
export type PaymentScope = 'hospital_collection' | 'platform_subscription';

export interface PaymentGatewayConfig {
  id: string;
  provider: MobileMoneyProvider;
  environment: 'sandbox' | 'production';
  apiEndpoint: string;
  primaryKeyMasked: string;
  secondaryKeyMasked: string;
  merchantCode: string;
  callbackWebhookUrl: string;
  currency: 'XAF';
  scope: PaymentScope[];
  isActive: boolean;
  lastPingStatus: 'healthy' | 'degraded' | 'offline';
  lastPingTimestamp?: string;
  disbursementEnabled: boolean;
}

export interface GatewayApiLog {
  id: string;
  timestamp: string;
  provider: MobileMoneyProvider;
  scope: PaymentScope;
  endpoint: string;
  httpStatus: number;
  phone: string;
  amount: number;
  reference: string;
  transactionStatus: 'SUCCESSFUL' | 'PENDING' | 'FAILED';
  rawResponseSnippet: string;
}

// --- Facility Profile & Onboarding ---
export interface FacilityAccountProfile {
  id: string;
  facilityName: string;
  legalEntityName: string;
  minSanteCode: string;
  facilityCategory: 'District Hospital' | 'Sub-Divisional Hospital (CMA)' | 'Integrated Health Centre (CSI)' | 'Mobile Outreach Van';
  region: string;
  healthDistrict: string;
  physicalAddress: string;
  gpsCoordinates: { lat: number; lng: number };
  directorName: string;
  directorPhone: string;
  emergencyHotline: string;
  operatingHours: string;
  totalBedCapacity: number;
  activeAmbulances: number;
  licenseNumber: string;
  licenseValidUntil: string;
  dhis2OrgUnitCode: string;
  syncIntervalMinutes: number;
  currency: 'XAF';
  onboardingStatus: 'completed' | 'in_progress' | 'pending_verification';
}

// --- HR & Employee Lifecycle Management ---
export type EmployeeLifecycleStage = 'onboarding' | 'active' | 'leave' | 'appraisal' | 'offboarded';

export interface StaffEmployee {
  id: string;
  employeeNumber: string;
  fullName: string;
  role: 'Medical Director' | 'Senior Clinician' | 'Triage Nurse' | 'Head Pharmacist' | 'Lab Scientist' | 'Billing & Cashier' | 'Ward Matron' | 'Community Agent';
  systemAppRole: AppRole;
  department: 'Clinical OPD' | 'Inpatient IPD' | 'Pharmacy' | 'Laboratory' | 'Revenue & Administration' | 'Outreach Van';
  contractType: 'Permanent (CDI)' | 'Fixed-Term (CDD)' | 'Ministry Civil Servant' | 'Community Volunteer';
  onmcLicenseNumber: string; // National Medical/Nursing Council registration
  licenseExpiryDate: string;
  hireDate: string;
  phone: string;
  email: string;
  status: EmployeeLifecycleStage;
  emergencyContact: string;
  lastAppraisalScore?: number; // Out of 100
  annualLeaveDaysRemaining: number;
  assignedWard?: string;
}

// --- Dynamic Tariff Pricing & General Ledger Accounting ---
export interface TariffPriceItem {
  id: string;
  category: 'consultation' | 'laboratory' | 'pharmacy' | 'inpatient_bed' | 'procedure';
  minsanteTariffCode: string;
  name: string;
  standardPriceXaf: number;
  cnpsCoPayPercentage: number;
  subsidizedPriceXaf: number;
  ledgerAccountCode: string; // e.g. 7061, 7062, 7071
  ledgerAccountName: string; // e.g. "Medical Consultation Revenue", "Clinical Lab Revenue"
  isTaxExempt: boolean;
  lastModifiedAt: string;
}

export interface AccountingJournalEntry {
  id: string;
  entryDate: string;
  voucherNumber: string;
  transactionType: 'patient_billing' | 'momo_collection' | 'tariff_adjustment' | 'cnps_subsidy';
  accountDebitCode: string;
  accountDebitName: string;
  accountCreditCode: string;
  accountCreditName: string;
  amountXaf: number;
  referenceId: string; // Invoice ID, Payment ID, or Tariff ID
  description: string;
  recordedBy: string;
}


