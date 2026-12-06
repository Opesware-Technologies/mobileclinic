/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria — Field Health Platform by Opes Health Systems
 */

export type Language = 'en' | 'fr' | 'es' | 'pidgin' | 'fulfulde';
/** UI roles: the server realm roles (see src/test/resources/authz/expected-roles.json) (accountant is a server realm role: read-only finance). */
export type AppRole =
  | 'clinician'
  | 'admin'
  | 'patient'
  | 'saas_admin'
  | 'platform_admin'
  | 'triage_nurse'
  | 'ward_nurse'
  | 'unassigned' // Local display state only; never accepted as a server role.
  | 'pharmacist'
  | 'cashier'
  | 'lab_technician'
  | 'radiographer'
  | 'hr_payroll'
  | 'research_officer'
  | 'fhir_partner'
  | 'accountant';

export type AgeBracket = 'all' | 'pediatric' | 'adult' | 'geriatric';

export type TriageAcuity = 'emergency' | 'urgent' | 'routine';

export type FollowUpStatus = 'pending' | 'contacted' | 'resolved' | 'requires_visit';

export interface UserAccount {
  id: string;
  email: string;
  fullName: string;
  role: AppRole;
  /** Every UI role the account holds (role is the primary one). */
  roles?: AppRole[];
  clinicianRole?: 'doctor' | 'nurse';
  minSanteId?: string; // MINSANTE professional registration ID
  facilityName: string; // e.g. Hôpital de District de Deido / Mobile Clinic Unit
  facilityLevel: 'District Hospital' | 'CMA' | 'CSI' | 'MobileVan';
  /** Kind of facility the account works in (src/platform/facilityTypes.ts); absent = 'hospital' (full scope). */
  facilityType?: FacilityType;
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
  preferredLanguage?: Language;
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
  | 'UPDATE_FACILITY' | 'CREATE_STAFF' | 'UPDATE_STAFF' | 'DELETE_STAFF' | 'UPDATE_TARIFF' | 'UPDATE_RBAC'
  | 'CREATE_TENANT' | 'UPDATE_TENANT' | 'DELETE_TENANT' | 'IMPERSONATE_TENANT'
  | 'ISSUE_PRISE_EN_CHARGE' | 'CREATE_PAYER_CONVENTION'
  | 'OPEN_CASHIER_SHIFT' | 'CLOSE_CASHIER_SHIFT'
  | 'GENERATE_PAYSLIP' | 'DECLARE_CNPS_DIPE'
  | 'CREATE_FORM_VERSION' | 'SUBMIT_VERSIONED_FORM' | 'UPDATE_WORKFLOW_RULE'
  | 'ADD_TERMINOLOGY_CONCEPT' | 'DISPATCH_NOTIFICATION_TEMPLATE' | 'CREATE_CHANGE_REQUEST'
  | 'RETRY_SYNC_OPERATION' | 'DISCARD_SYNC_OPERATION'
  | 'SUBMIT_PAYSLIP' | 'APPROVE_PAYSLIP' | 'REJECT_PAYSLIP' | 'PAY_PAYSLIP';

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
  | 'view_ipd' | 'edit_ipd'
  | 'can_print';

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

export interface CriticalLabFinding {
  parameter: string;
  value: string;
  unit: string;
  referenceRange: string;
}

export interface CriticalLabAlertEvent {
  eventId: string;
  orderId: string;
  accessionNumber: string;
  patientId: string;
  patientName: string;
  clinicNumber?: string;
  testName: string;
  testCategory?: LabTestCategory;
  criticalFindings: CriticalLabFinding[];
  interpretation?: string;
  finalizedBy: string;
  finalizedAt: string;
  facilityLocation?: string;
}

export interface EmergencyBroadcast {
  id: string;
  codeType: EmergencyCode;
  priority?: 'standard' | 'critical_lab';
  sourceModule?: 'emergency_console' | 'laboratory';
  labAlertMeta?: {
    orderId: string;
    accessionNumber: string;
    testName: string;
    criticalFindings: CriticalLabFinding[];
    finalizedBy: string;
    finalizedAt: string;
  };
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

/** A clinic's own salary configuration for one employee (D617). Every number is entered by the clinic; none is shipped. Whole XAF. */
export interface SalaryProfile {
  employeeId: string;
  grade: string;
  baseSalaryXaf: number;
  onCallAllowanceXaf: number;
  clinicalRiskAllowanceXaf: number;
  transportHousingAllowanceXaf: number;
  otherAllowancesXaf: number;
  bonusXaf: number;
  /** Fixed monthly deductions agreed with the employee (statutory CNPS / tax are computed elsewhere). */
  deductionsXaf: number;
  /** Overtime pay per hour. */
  overtimeRateXaf: number;
  /** YYYY-MM-DD from which this configuration applies. */
  effectiveDate: string;
  updatedAt: string;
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

// --- SaaS Company Multi-Tenant Architecture ---
export type TenantSubscriptionPlan = 
  | 'Enterprise Health System'
  | 'Regional Network Tier'
  | 'District Hospital Tier'
  | 'Standard Clinic Tier'
  | 'Mobile Outreach Free'
  // Per-facility plans (src/platform/pricing.ts).
  | 'Health centre plan' | 'Pharmacy plan' | 'Laboratory plan' | 'Imaging centre plan' | 'Clinic plan' | 'Hospital plan';

/** Kind of facility a tenant is; decides its screens, roles, landing dashboard and plan (src/platform/facilityTypes.ts). */
export type FacilityType = 'hospital' | 'health_centre' | 'clinic' | 'pharmacy' | 'imaging_centre' | 'laboratory';

export type TenantSubscriptionStatus = 'active' | 'suspended' | 'pending' | 'trial' | 'past_due';

export interface TenantHospital {
  id: string;
  name: string;
  legalEntity: string;
  code: string; // MINSANTE code
  /** Public facility ID <TYPE>-<CC>-<CODE> (e.g. PHA-CM-1HSMN4), assigned by the server, immutable; absent in local-only data. */
  publicId?: string;
  category: 'National Referral' | 'Regional Hospital' | 'District Hospital' | 'Sub-Divisional (CMA)' | 'Integrated Health Centre (CSI)' | 'Mobile Outreach Fleet' | 'Faith-Based Mission' | 'Clinic' | 'Pharmacy' | 'Imaging Centre' | 'Laboratory';
  region: string;
  district: string;
  address: string;
  directorName: string;
  directorEmail: string;
  directorPhone: string;
  adminEmail?: string;
  adminName?: string;
  bedCapacity: number;
  activeStaff: number;
  monthlyPatients: number;
  totalConsultationsCount?: number;
  patientIntakeCount?: number;
  totalRevenueCollectedXaf?: number;
  subscriptionPlan: TenantSubscriptionPlan;
  subscriptionStatus: TenantSubscriptionStatus;
  /** Facility kind; absent on older records = derived from category (facilityTypeOfTenant). */
  facilityType?: FacilityType;
  /** ISO date the free trial ends (status 'trial'); after it the plan's monthly price applies. */
  trialEndsAt?: string;
  monthlyFeeXaf: number;
  currency: 'XAF';
  billingCycle: 'monthly' | 'annual';
  lastSyncTimestamp: string;
  lastLoginTime?: string;
  syncHealth: 'healthy' | 'degraded' | 'offline';
  edgeStorageMb: number;
  activeModules: string[];
  createdAt: string;
  schemaVersion?: string;
  encryptionKeyId?: string;
  notes?: string;
}

export interface PlatformGlobalAuditEntry {
  id: string;
  timestamp: string;
  actorName: string;
  actorRole: string;
  actionType: 'FACILITY_PROVISIONED' | 'CONFIG_UPDATED' | 'ADMIN_LOGIN' | 'SUBSCRIPTION_CHANGE' | 'STATUS_TOGGLED' | 'CLINICAL_ACCESS' | 'SCHEMA_MIGRATION' | 'DISPENSATION_AUDIT';
  facilityId?: string;
  facilityName?: string;
  details: string;
  ipAddress?: string;
  securityHash: string; // SHA-256 integrity hash simulation
}

// --- Pharmacy Data Engine & HIPAA De-identification ---
export type DrugCategory = 
  | 'antimalarial'
  | 'antibiotic'
  | 'antiretroviral'
  | 'antihypertensive'
  | 'antidiabetic'
  | 'analgesic'
  | 'maternal_health'
  | 'respiratory'
  | 'vaccine'
  | 'anesthetic';

export interface IngestedPharmacyRecord {
  id: string;
  dispensationNumber: string;
  facilityId: string;
  facilityName: string;
  facilityCode: string;
  facilityRegion: string;
  // Identified Patient Demographics (Raw)
  patientId: string;
  patientName: string;
  dateOfBirth: string; // ISO date YYYY-MM-DD
  gender: 'male' | 'female' | 'other';
  phone: string;
  nationalHealthId: string;
  clinicNumber: string;
  village: string;
  healthDistrict: string;
  allergies: string[];
  // Clinical Encounter & Prescriber Info
  encounterId: string;
  prescriberId: string;
  prescriberName: string;
  prescriberRole: 'doctor' | 'nurse' | 'pharmacist' | 'clinical_officer';
  // Medication Details
  medicationName: string;
  genericName: string;
  atcCode: string;
  drugCategory: DrugCategory;
  formulation: 'tablet' | 'syrup' | 'injection' | 'inhaler' | 'suspension' | 'cream';
  dosage: string;
  frequency: string;
  durationDays: number;
  quantityDispensed: number;
  unit: string;
  batchNumber: string;
  expiryDate: string;
  // Clinical Indication & Pharmacovigilance
  indicationIcd10: string; // e.g. B50.9, J18.9, I10
  indicationDescription: string;
  adverseReactionObserved: boolean;
  adverseReactionDetails?: string;
  therapeuticOutcome?: 'recovered' | 'improving' | 'refractory' | 'ongoing';
  // Financial & Dispensation Timestamps
  dispensedAt: string; // ISO timestamp
  unitCostXaf: number;
  totalCostXaf: number;
  paymentMethod: 'cash' | 'cnps_insurance' | 'momo' | 'free_national_program';
  fhirExternalKey?: string;
}

export interface DeidentifiedPharmacyRecord {
  recordToken: string; // Deterministic SHA-256 hash token
  facilityGeneralTier: string; // e.g. "Level 4 District Hospital"
  facilityRegion: string; // Broad administrative region only
  pseudonymPatientToken: string; // Salted cryptographic patient pseudonym
  ageBand: string; // e.g. "30-34", "35-39", or "90+"
  gender: 'male' | 'female' | 'other';
  patientRegion: string; // State/Region level only, no village/district/street
  pseudonymPrescriberToken: string;
  prescriberSpecialty: string;
  // Retained Pharmacological & Epidemiological Signals
  medicationName: string;
  genericName: string;
  atcCode: string;
  drugCategory: DrugCategory;
  formulation: string;
  dosage: string;
  frequency: string;
  durationDays: number;
  quantityDispensed: number;
  unit: string;
  // Indication & Safety Monitoring
  indicationIcd10: string;
  indicationDescription: string;
  adverseReactionObserved: boolean;
  adverseReactionCategory?: string;
  therapeuticOutcome?: string;
  // Generalized Time & Financial Metrics
  dispensationYear: number;
  dispensationQuarter: string; // e.g. "2026-Q1"
  relativeDayOffset: number; // anonymized day offset relative to cohort baseline
  unitCostXaf: number;
  totalCostXaf: number;
  paymentMethod: string;
  // Compliance Metadata
  complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS' | 'AU_DATA_PROTECTION';
  deidentifiedAt: string;
}

// --- Data Licensing & Value Exchange Marketplace ---
export type LicensePurpose = 
  | 'epidemiological_surveillance'
  | 'pharmacovigilance_amr'
  | 'academic_clinical_research'
  | 'supply_chain_logistics'
  | 'commercial_ai_training';

export type LicenseComplianceStandard = 
  | 'HIPAA_SAFE_HARBOR'
  | 'AU_DATA_CONVENTION_MINSANTE'
  | 'GDPR_HEALTH_COMPLIANT';

export type CompensationModelType = 
  | 'cash_xaf'
  | 'medication_shipment'
  | 'hospital_beds'
  | 'diagnostic_equipment'
  | 'hybrid_split';

export interface CompensationDistributionPartner {
  id: string;
  name: string;
  category: 'Pharmaceutical Distributor' | 'Medical Equipment Manufacturer' | 'Global Health Consortium';
  country: string;
  logoBadge: string;
  catalogItemsCount: number;
  deliveryLeadDays: number;
  contactRepresentative: string;
}

export interface InKindCatalogProduct {
  id: string;
  partnerId: string;
  partnerName: string;
  name: string;
  category: 'Medications' | 'Beds & Furniture' | 'Diagnostic Equipment';
  sku: string;
  unitValueXaf: number;
  equivalentRecordVolume: number; // How many de-identified records needed to claim this unit
  specifications: string;
  inStock: boolean;
}

export interface InKindDeliveryOrder {
  id: string;
  agreementId: string;
  facilityId: string;
  facilityName: string;
  productId: string;
  productName: string;
  partnerName: string;
  quantity: number;
  totalEquivalentValueXaf: number;
  recordsDeducted: number;
  orderedAt: string;
  status: 'pending_dispatch' | 'in_transit' | 'delivered';
  trackingNumber: string;
  estimatedArrival: string;
}

export interface FacilityDataLicensingAgreement {
  id: string;
  facilityId: string;
  facilityName: string;
  facilityCode: string;
  status: 'active' | 'pending_signature' | 'suspended';
  // License Scope & Covenants
  licenseType:
    | 'Academic & Clinical Research License'
    | 'Public Health & Epidemiological Surveillance License'
    | 'Commercial Life Sciences & AI Training License'
    | 'Enterprise Research & Public Health License'
    | 'Academic Non-Profit Grant'
    | 'Restricted Surveillance Only';
  purposesAllowed: LicensePurpose[];
  complianceStandard: LicenseComplianceStandard;
  enforceSafeHarborDeidentification: boolean;
  prohibitReidentificationClause: boolean;
  // Compensation Configuration
  compensationModel: CompensationModelType;
  cashPerHundredRecordsXaf: number; // e.g. 500 XAF per 100 records
  hybridCashPercentage?: number; // e.g. 50%
  hybridInKindPercentage?: number; // e.g. 50%
  preferredPartnerId?: string;
  preferredPartnerName?: string;
  preferredInKindCategory?: 'Medications' | 'Beds & Furniture' | 'Diagnostic Equipment';
  // Accrued Balances & Statistics
  totalRecordsContributed: number;
  accruedCompensationBalanceXaf: number;
  totalCashDisbursedXaf: number;
  totalInKindClaimedValueXaf: number;
  deliveries: InKindDeliveryOrder[];
  // Legal Signing Metadata
  signatoryDirectorName: string;
  signatoryTitle: string;
  signedDate: string;
  legalContractHash: string; // Cryptographic SHA-256 seal of the DUA & BAA agreement
}

// --- Comprehensive Clinical De-identification Service Types ---
export interface DeidentifiedPatient {
  researchSubjectToken: string;
  ageBand: string; // e.g. "30-34" or "90+"
  gender: 'male' | 'female' | 'other';
  region: string; // State/Administrative Region only
  knownAllergies: string[];
  chronicConditions: string[];
  cohortRegistrationYear: number;
  complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS';
}

export interface DeidentifiedClinicalEncounter {
  researchEncounterToken: string;
  researchSubjectToken: string;
  encounterYear: number;
  encounterQuarter: string; // e.g. "2026-Q1"
  relativeStudyDayOffset: number;
  clinicianSpecialtyToken: string;
  scrubbedChiefComplaint: string;
  scrubbedExaminationNotes: string;
  primaryDiagnosisIcd10: string;
  secondaryDiagnosisIcd10?: string;
  vitals: VitalSigns;
  prescriptions: Array<{
    medicationName: string;
    dosage: string;
    frequency: string;
    durationDays: number;
    quantityDispensed: number;
  }>;
  labTestsConductedCount: number;
  followUpRequired: boolean;
  complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS';
}

export interface DeidentifiedTriageVitals {
  researchTriageToken: string;
  researchSubjectToken: string;
  triageYear: number;
  triageQuarter: string;
  vitals: VitalSigns;
  acuity: TriageAcuity;
  scrubbedRecordedByToken: string;
}

export interface DeidentificationComplianceReport {
  certificateId: string;
  timestamp: string;
  validatorName: string;
  framework: 'HIPAA Privacy Rule 45 CFR § 164.514(b)(2) Safe Harbor';
  totalEntitiesProcessed: number;
  totalPiiFieldsScrubbed: number;
  redactionBreakdown: {
    namesScrubbed: number;
    datesGeneralized: number;
    phoneNumbersPurged: number;
    nationalIdsPurged: number;
    addressesPurged: number;
    notesPiiRedacted: number;
    agesOver89Clamped: number;
  };
  reidentificationRiskEstimate: '0.00% (Certified Safe Harbor)';
  sha256CertificateHash: string;
  status: 'COMPLIANT_ZERO_PHI';
}

// --- Specialized & Categorized Clinical Data Export Types ---
export type ResearchExportCategory = 
  | 'clinical_medicine_research'     // Longitudinal CDISC/OMOP records for biostatistics & academic trials
  | 'ai_machine_learning_training'    // Supervised prompt-completion pairs (JSONL) & normalized feature tensors
  | 'drug_betterment_pharmacology'    // WHO ATC 5-level chemical hierarchy, API efficacy & MedDRA ADR signals
  | 'epidemiological_surveillance'    // Syndromic indicators, Epi-weeks & regional attack rate trends for MINSANTE/WHO
  | 'health_economics_supply_chain';  // Velocity, stockout risk indices, unit cost in XAF & reimbursement channels

export type ResearchExportFileFormat = 'json' | 'csv' | 'sql' | 'jsonl' | 'fhir_json';

// --- Automated De-identification & Scrubbing Parameters Configuration ---
export interface AutomatedScrubbingParameters {
  categoryName: string;
  categoryKey: ResearchExportCategory;
  granularityLevel: 'High Granularity (Individual Longitudinal Cohort)' | 'Anonymized Aggregation & Normalized Tensors' | 'Taxonomic & Pharmacovigilance Hierarchy';
  ageGranularity: string;
  temporalResolution: string;
  clinicalMetricsEncoding: string;
  diagnosticTaxonomy: string;
  pharmacologicalEncoding: string;
  entityMaskingStrategy: string;
  partitioningScheme: string;
  safeHarborStandard: string;
  reidentificationRisk: string;
  primaryExportFormats: string[];
  scientificPurpose: string;
}

// 1. AI & Machine Learning Model Training Schema
export interface AiTrainingRecord {
  id: string;
  split: 'train' | 'validation' | 'test';
  instruction: string;
  input: string;
  output: string;
  normalizedFeatures: {
    ageNormalized: number; // 0.0 - 1.0 (clamped at 90+)
    systolicBpNormalized: number;
    diastolicBpNormalized: number;
    heartRateNormalized: number;
    temperatureNormalized: number;
    spO2Normalized: number;
    oneHotDrugClass: Record<string, number>;
    targetIcd10Label: string;
  };
  tokenCountEstimate: number;
  entityTags: string[];
}

// 2. Drug Betterment, Pharmacovigilance & Formulation R&D Schema
export interface DrugBettermentRecord {
  substanceId: string;
  activePharmaceuticalIngredient: string;
  atcHierarchy: {
    level1_anatomical: string; // e.g. "J - ANTIINFECTIVES FOR SYSTEMIC USE"
    level2_therapeutic: string; // e.g. "J01 - ANTIBACTERIALS FOR SYSTEMIC USE"
    level3_pharmacological: string; // e.g. "J01C - BETA-LACTAM ANTIBACTERIALS, PENICILLINS"
    level4_chemical: string; // e.g. "J01CR - COMBINATIONS OF PENICILLINS"
    level5_substance: string; // e.g. "J01CR02 - AMOXICILLIN AND BETA-LACTAMASE INHIBITOR"
  };
  formulationBio: {
    dosageForm: string;
    standardStrength: string;
    route: string;
    bioavailabilityTier: string;
    courseDurationDays: number;
  };
  safetyAndBettermentSignals: {
    adverseEventReported: boolean;
    adverseReactionCategory: string;
    toxicitySeverityGrade: 'Grade 0 (None)' | 'Grade 1 (Mild)' | 'Grade 2 (Moderate)' | 'Grade 3 (Severe)' | 'Grade 4 (Life-threatening)';
    suspectedDrugInteraction: string;
    therapeuticResponseRate: string;
    reformulationRecommendation: string;
  };
  clinicalContext: {
    ageBand: string;
    gender: string;
    indicationIcd10: string;
    totalPatientsObserved: number;
  };
}

// 3. Medicine Research & Clinical Studies Schema (CDISC / Tidy Longitudinal)
export interface ClinicalMedicineResearchRecord {
  usubjid: string; // CDISC Unique Subject Identifier
  studyVisitIndex: number;
  studyDayOffset: number;
  ageBand: string;
  sexAtBirth: string;
  cohortRegion: string;
  vitalsObserved: {
    systolicBpMmHg: number;
    diastolicBpMmHg: number;
    heartRateBpm: number;
    temperatureCelsius: number;
    spO2Percent: number;
    bloodGlucoseMgDl: number;
  };
  primaryDiagnosisIcd10: string;
  secondaryDiagnosisIcd10?: string;
  medicationAtcCode: string;
  medicationGeneric: string;
  treatmentCourseDays: number;
  clinicalOutcome: 'recovered' | 'improving' | 'refractory' | 'ongoing';
  cdiscDomain: 'DM' | 'VS' | 'CM' | 'DS'; // Demographics, Vitals, Concomitant Meds, Disposition
}

// 4. Public Health & Epidemiological Surveillance Schema
export interface EpidemiologicalSurveillanceRecord {
  syndromeCluster: 'Acute Febrile / Malaria' | 'Acute Respiratory / SARI' | 'Watery Diarrheal / Cholera' | 'Cardiovascular / HTN';
  epiWeek: number;
  epiQuarter: string;
  reportingRegion: string;
  facilityGeneralTier: string;
  ageStratification: string;
  casesDetectedCount: number;
  adverseEventsReportedCount: number;
  firstLineAntibioticPrescriptionRate: number;
  alertLevel: 'GREEN_NORMAL' | 'AMBER_WATCH' | 'RED_OUTBREAK_WARNING';
  attackRatePerThousand: number;
}

// 5. Health Economics, Logistics & Supply Chain Optimization Schema
export interface HealthEconomicsRecord {
  medicationName: string;
  drugCategory: DrugCategory;
  atcCode: string;
  dispensationsCount: number;
  weeklyConsumptionVelocity: number;
  averageUnitCostXaf: number;
  totalExpenditureXaf: number;
  stockoutRiskIndex: 'LOW_STABLE' | 'MODERATE_RESTOCK' | 'HIGH_CRITICAL';
  bufferDaysRemaining: number;
  paymentDistribution: {
    cashPercent: number;
    insurancePercent: number;
    mobileMoneyPercent: number;
    freeProgramPercent: number;
  };
}

// --- Configurable Batch De-identification Pipelines & Custom PII Rules ---
export type CustomPiiRuleType = 'regex' | 'keyword_list' | 'field_suppress' | 'hash_pseudonymize';

export type CustomPiiRuleScope = 'free_text' | 'structured_fields' | 'all';

export interface CustomPiiRule {
  id: string;
  name: string;
  description?: string;
  ruleType: CustomPiiRuleType;
  pattern: string; // RegExp pattern string, comma-separated keywords, or field name
  replacement: string; // Mask token e.g. '[EMPLOYER_REDACTED]'
  scope: CustomPiiRuleScope;
  caseSensitive: boolean;
  enabled: boolean;
  createdAt: string;
}

export type DeidentificationAgeStrategy =
  | 'safe_harbor_5yr_90plus'
  | 'decade_10yr_90plus'
  | 'broad_lifecycle_strata'
  | 'suppress_age';

export type DeidentificationTemporalStrategy =
  | 'year_quarter_offset'
  | 'year_only'
  | 'epi_week'
  | 'redact_all_dates';

export type DeidentificationGeoStrategy =
  | 'region_only'
  | 'country_only'
  | 'redact_all_geo';

export interface DeidentificationPipelineConfig {
  id: string;
  name: string;
  description: string;
  presetOrigin: 'hipaa_safe_harbor' | 'strict_ai_corpus' | 'pharmacovigilance_regional' | 'custom';
  pseudonymSalt: string;
  pseudonymPrefix: string;
  ageStrategy: DeidentificationAgeStrategy;
  temporalStrategy: DeidentificationTemporalStrategy;
  geoStrategy: DeidentificationGeoStrategy;
  standardRules: {
    scrubNames: boolean;
    scrubPhones: boolean;
    scrubEmails: boolean;
    scrubDates: boolean;
    scrubNationalIds: boolean;
    scrubLocations: boolean;
    clampOver89: boolean;
  };
  customRules: CustomPiiRule[];
  /** Java pipeline this local pipeline is saved as (api.research_ctms), and the server version for If-Match. */
  serverId?: string;
  serverVersion?: number;
  createdAt: string;
  updatedAt: string;
}

export type BatchPipelineDatasetKey =
  | 'patients'
  | 'encounters'
  | 'pharmacy_dispensations'
  | 'triage_vitals';

export interface BatchPipelineRuleHit {
  ruleId: string;
  ruleName: string;
  ruleKind: 'standard' | 'custom';
  matchCount: number;
}

export interface BatchPipelineBeforeAfterSample {
  dataset: BatchPipelineDatasetKey;
  recordId: string;
  beforeSummary: Record<string, unknown>;
  afterSummary: Record<string, unknown>;
  rulesTriggered: string[];
}

export interface BatchPipelineExecutionResult {
  executionId: string;
  pipelineId: string;
  pipelineName: string;
  executedAt: string;
  facilityScope: string;
  datasetScopes: BatchPipelineDatasetKey[];
  totalRecordsProcessed: number;
  totalStandardPiiScrubbed: number;
  totalCustomMatchesScrubbed: number;
  totalFieldsSuppressedOrHashed: number;
  ruleHits: BatchPipelineRuleHit[];
  processedPatients: Array<Record<string, unknown>>;
  processedEncounters: Array<Record<string, unknown>>;
  processedPharmacy: Array<Record<string, unknown>>;
  processedTriage: Array<Record<string, unknown>>;
  beforeAfterSamples: BatchPipelineBeforeAfterSample[];
  certificate: DeidentificationComplianceReport;
}

// --- Category-Specific Privacy Audit Summary Report ---
export interface CategoryPrivacyAuditFieldEntry {
  hipaaIdentifierCategory: string;
  rawPiiFields: string[];
  scrubbingMethod: string;
  removalAction: 'PURGED' | 'GENERALIZED' | 'PSEUDONYMIZED' | 'OMITTED_AT_SOURCE' | 'CLAMPED_90_PLUS';
  recordsAffectedCount: number;
  beforeExample: string;
  afterExample: string;
}

export interface CategoryPrivacyAuditReport {
  auditId: string;
  generatedAt: string;
  auditorName: string;
  exportCategory: ResearchExportCategory;
  categoryName: string;
  granularityLevel: string;
  outputFormat: ResearchExportFileFormat;
  facilityScope: string;
  irbProtocol: string;
  recordsAuditedCount: number;
  totalPiiFieldsRemovedCount: number;
  complianceStandard: string;
  residualReidentificationRisk: string;
  auditVerdict: 'PASS_COMPLIANT_ZERO_PHI';
  sha256AuditDigest: string;
  categorySummaryNote: string;
  piiFieldsRemoved: CategoryPrivacyAuditFieldEntry[];
}

// --- Pre-Download Standardized Medical Record Schema Integrity Validation ---
export interface SchemaValidationRuleCheck {
  checkId: string;
  schemaStandard: string;
  ruleName: string;
  fieldOrPath: string;
  expectedConstraint: string;
  observedSummary: string;
  passed: boolean;
  severity: 'error' | 'warning';
  errorDetail?: string;
}

export interface ExportSchemaValidationReport {
  validationId: string;
  validatedAt: string;
  exportCategory: ResearchExportCategory;
  categoryName: string;
  format: ResearchExportFileFormat;
  filename: string;
  recordCount: number;
  payloadBytes: number;
  schemaStandardName: string;
  isValid: boolean;
  totalChecksRun: number;
  passedChecksCount: number;
  errorsCount: number;
  warningsCount: number;
  zeroPhiLeakageVerified: boolean;
  checks: SchemaValidationRuleCheck[];
  sha256PayloadChecksum: string;
  kAnonymityReport?: KAnonymityReport;
}

// --- Non-Sensitive Export Scrubbing Audit Trail ---
export type ScrubbingLogCategory =
  | ResearchExportCategory
  | 'pharmacy_safe_harbor'
  | 'pharmacy_authorized_identified'
  | 'batch_custom_pipeline';

export type ScrubbingLogOperationType =
  | 'RESEARCH_EXPORT_DOWNLOAD'
  | 'RESEARCH_EXPORT_CLIPBOARD'
  | 'PHARMACY_DATASET_DOWNLOAD'
  | 'BATCH_PIPELINE_DOWNLOAD';

export interface ScrubbingAuditLogEntry {
  logId: string;
  timestamp: string;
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
}

// --- Rotating Study Protocol Salts, k-Anonymity, Hybrid NER & FHIR R4 Types ---
export interface StudyProtocolSaltRecord {
  protocolId: string;
  salt: string;
  keyVersion: number;
  rotatedAt: string;
  rotatedBy: string;
}

export interface KAnonymityEquivalenceClass {
  equivalenceKey: string;
  count: number;
  wasSuppressed: boolean;
}

export interface KAnonymityReport {
  kThreshold: number;
  totalRecordsEvaluated: number;
  distinctEquivalenceClasses: number;
  smallCellsDetected: number;
  smallCellsSuppressed: number;
  kAnonymitySatisfied: boolean;
  quasiIdentifiersEvaluated: string[];
  smallCellSamples: KAnonymityEquivalenceClass[];
}

export interface HybridNerDetectedEntity {
  text: string;
  category: 'NAME' | 'PHONE' | 'EMAIL' | 'DATE' | 'NATIONAL_ID' | 'LOCATION' | 'EMPLOYER' | 'RELATIVE_TIME' | 'INDIRECT_IDENTIFIER';
  source: 'regex' | 'gemini_ner';
}

export interface HybridNerScrubResult {
  scrubbedText: string;
  regexRedactionCount: number;
  nerRedactionCount: number;
  totalRedactionCount: number;
  engineMode: 'hybrid_regex_gemini' | 'regex_fallback';
  modelUsed?: string;
  detectedEntities: HybridNerDetectedEntity[];
}

export interface FhirR4ResourceEntry {
  fullUrl: string;
  resource: Record<string, unknown>;
}

export interface FhirR4Bundle {
  resourceType: 'Bundle';
  id: string;
  type: 'collection';
  timestamp: string;
  meta: {
    profile: string[];
    security: Array<{ system: string; code: string; display: string }>;
  };
  total: number;
  entry: FhirR4ResourceEntry[];
}

// --- Production Security & Operations Types (Step-Up MFA, FHIR DLQ, Async Bulk Export) ---
export interface StepUpMfaSession {
  token: string;
  actorEmail: string;
  actorRole: AppRole;
  verifiedAt: string;
  expiresAt: string;
  scope: 'CLINICAL_PHI_EXPORT';
}

export interface FhirDeadLetterEntry {
  id: string;
  receivedAt: string;
  facilityId?: string;
  sourceActor: string;
  errors: string[];
  rawPayloadSnippet: string;
  rawPayload?: unknown;
  status: 'PENDING_REPLAY' | 'REPLAYED' | 'DISMISSED';
  replayedAt?: string;
}

export interface ExportJobRecord {
  jobId: string;
  status: 'queued' | 'running' | 'completed' | 'failed';
  exportCategory: ResearchExportCategory;
  format: ResearchExportFileFormat;
  domain: string;
  irbProtocol: string;
  actorUid: string;
  actorName: string;
  createdAt: string;
  completedAt?: string;
  recordCount?: number;
  studySaltVersion?: number;
  downloadToken?: string;
  downloadUrl?: string;
  kAnonymitySatisfied?: boolean;
  errorMessage?: string;
}

// --- Wave 1 Core Platform Multipliers & Cameroon/CEMAC Localisation Types ---
export interface PayerConvention {
  id: string;
  conventionCode: string;
  payerName: string;
  payerType: 'national_social_security' | 'private_insurer' | 'mutuelle_de_sante' | 'csu_uhc' | 'ngo_sponsor';
  negotiatedDiscountPct: number;
  defaultCoPayPct: number;
  annualCeilingPerBeneficiaryXaf: number;
  claimSubmissionChannel: 'API_REST' | 'EDI_837' | 'PAPER_BORDEREAU' | 'PORTAL';
  paymentTermsDays: number;
  validFrom: string;
  validUntil: string;
  status: 'active' | 'pending' | 'suspended' | 'expired';
  contactPerson: string;
  contactPhone: string;
}

export interface LetterOfGuarantee {
  id: string;
  pecNumber: string;
  patientId: string;
  patientName: string;
  payerName: string;
  conventionId: string;
  coveragePct: number;
  ceilingAmountXaf: number;
  consumedAmountXaf: number;
  coveredServices: Array<'consultation' | 'laboratory' | 'pharmacy' | 'inpatient_bed' | 'procedure' | 'imaging'>;
  issuedAt: string;
  expiresAt: string;
  authorizedBy: string;
  diagnosisCode?: string;
  status: 'active' | 'exhausted' | 'expired' | 'revoked';
  notes?: string;
}

export interface CashierShiftRecord {
  id: string;
  shiftCode: string;
  cashierId: string;
  cashierName: string;
  deskName: string;
  openedAt: string;
  closedAt?: string;
  status: 'open' | 'closed_balanced' | 'closed_variance';
  openingFloatXaf: number;
  cashCollectedXaf: number;
  mtnMomoCollectedXaf: number;
  orangeMoneyCollectedXaf: number;
  insurancePecVouchersXaf: number;
  refundsDisbursedXaf: number;
  expectedClosingCashXaf: number;
  countedPhysicalCashXaf?: number;
  varianceXaf?: number;
  supervisorSignOff?: string;
  notes?: string;
}

export interface PayrollSlipRecord {
  id: string;
  payslipNumber: string;
  employeeId: string;
  employeeNumber: string;
  employeeName: string;
  role: string;
  department: string;
  contractType: string;
  cnpsMatricule: string;
  periodMonth: string;
  baseSalaryXaf: number;
  onCallAllowanceXaf: number;
  clinicalRiskAllowanceXaf: number;
  transportHousingAllowanceXaf: number;
  grossSalaryXaf: number;
  cnpsPvidEmployeeXaf: number;
  irppTaxXaf: number;
  cacSurtaxXaf: number;
  creditFoncierEmployeeXaf: number;
  ravTaxXaf: number;
  tdlTaxXaf: number;
  totalEmployeeDeductionsXaf: number;
  cnpsFamilyAllowanceEmployerXaf: number;
  cnpsPvidEmployerXaf: number;
  cnpsWorkInjuryEmployerXaf: number;
  totalEmployerCnpsXaf: number;
  netPayableXaf: number;
  paymentMethod: string;
  dipeDeclared: boolean;
  status: 'draft' | 'submitted' | 'approved' | 'paid';
  generatedAt: string;
}

export type TerminologySystem = 'ICD-10' | 'ICD-11' | 'SNOMED-CT' | 'LOINC' | 'ATC' | 'CENAME-EML';

export interface TerminologyMapping {
  system: TerminologySystem;
  code: string;
  display: string;
  equivalence: 'exact' | 'narrower' | 'wider' | 'related';
}

export interface TerminologyConcept {
  id: string;
  domain: 'diagnosis' | 'laboratory' | 'medication' | 'procedure';
  primaryCode: string;
  primarySystem: TerminologySystem;
  displayEn: string;
  displayFr: string;
  minsanteCategory: string;
  status: 'active' | 'deprecated';
  mappings: TerminologyMapping[];
}

export interface FormFieldDefinition {
  id: string;
  key: string;
  labelEn: string;
  labelFr: string;
  type: 'text' | 'number' | 'select' | 'checkbox' | 'textarea' | 'date' | 'score_scale';
  required: boolean;
  options?: string[];
  terminologyBinding?: string;
  conditionalOnFieldKey?: string;
  conditionalEqualsValue?: string;
}

export interface VersionedFormTemplate {
  id: string;
  formCode: string;
  blueprintSection: string;
  moduleNumber: number;
  titleEn: string;
  titleFr: string;
  version: number;
  versionLabel: string;
  status: 'draft' | 'published' | 'archived';
  updatedAt: string;
  updatedBy: string;
  changelogNote: string;
  fields: FormFieldDefinition[];
}

export interface FormSubmissionRecord {
  id: string;
  formId: string;
  formCode: string;
  formTitle: string;
  lockedVersion: number;
  lockedVersionLabel: string;
  patientId: string;
  patientName: string;
  submittedBy: string;
  submittedAt: string;
  values: Record<string, any>;
  verificationHash: string;
}

export interface WorkflowRuleRecord {
  id: string;
  ruleCode: string;
  nameEn: string;
  nameFr: string;
  moduleNumber: number;
  triggerEvent: string;
  conditionExpression: string;
  actionType: string;
  actionTarget: string;
  isEnabled: boolean;
  lastTriggeredAt?: string;
  triggerCount: number;
}

export type NotificationCategory =
  | 'Appointments'
  | 'Before & after care'
  | 'Results & medicines'
  | 'Prevention'
  | 'Billing'
  | 'Feedback'
  | 'Account & security'
  | 'Staff-facing';

export type NotificationChannel = 'sms' | 'whatsapp' | 'email' | 'push' | 'voice_ivr';

export interface BilingualNotificationTemplate {
  id: string;
  templateCode: string;
  category: NotificationCategory;
  nameEn: string;
  nameFr: string;
  channels: NotificationChannel[];
  subjectEn: string;
  subjectFr: string;
  bodyEn: string;
  bodyFr: string;
  variables: string[];
  isVerifiedBilingual: boolean;
  isActive: boolean;
}

export interface ChangeRequestRecord {
  id: string;
  crNumber: string;
  title: string;
  waveOrPhase: string;
  modulesAffected: number[];
  additiveOnlyVerified: boolean;
  backupSnapshotId: string;
  featureFlagKey: string;
  pilotTenantId: string;
  rollbackPlan: string;
  status: 'draft' | 'pending_approval' | 'approved_deployed' | 'rolled_back';
  requestedBy: string;
  approvedBy: string;
  deployedAt: string;
}



