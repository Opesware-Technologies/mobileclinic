import { 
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
  RemoteConsultRequest
} from '../types/index.ts';

export const INITIAL_INVOICES: BillingInvoice[] = [
  {
    id: 'inv-1',
    patientId: 'p-101',
    patientName: 'Suzanne Ngo Bayi',
    issuedAt: '2026-11-10T10:00:00Z',
    dueDate: '2026-11-24',
    status: 'partial',
    lines: [
      { id: 'l-1', description: 'Consultation Générale', quantity: 1, unitPrice: 5000, total: 5000, category: 'consultation' },
      { id: 'l-2', description: 'TDR Paludisme', quantity: 1, unitPrice: 2500, total: 2500, category: 'lab' },
      { id: 'l-3', description: 'Artemether/Lumefantrine 80/480', quantity: 1, unitPrice: 3500, total: 3500, category: 'pharmacy' }
    ],
    subtotal: 11000,
    tax: 0,
    discount: 1000,
    totalAmount: 10000,
    balanceDue: 5000,
  }
];

export const INITIAL_PAYMENTS: PaymentTransaction[] = [
  {
    id: 'pay-1',
    invoiceId: 'inv-1',
    amount: 5000,
    method: 'mobile_money',
    provider: 'MTN MoMo',
    reference: 'MTN-88219-X',
    timestamp: '2026-11-10T10:15:00Z',
    recordedBy: 'Accounting Clerk',
  }
];

export const INITIAL_WARDS: Ward[] = [
  { id: 'ward-1', name: 'Salle de Médecine Hommes', category: 'general', capacity: 10, facilityId: 'fac-1' },
  { id: 'ward-2', name: 'Maternité / Salle d’Accouchement', category: 'maternity', capacity: 6, facilityId: 'fac-1' },
  { id: 'ward-3', name: 'Pédiatrie', category: 'pediatric', capacity: 8, facilityId: 'fac-1' },
];

export const INITIAL_BEDS: Bed[] = [
  { id: 'bed-1-1', wardId: 'ward-1', label: 'LIT-01', status: 'occupied', currentAdmissionId: 'adm-1' },
  { id: 'bed-1-2', wardId: 'ward-1', label: 'LIT-02', status: 'available' },
  { id: 'bed-2-1', wardId: 'ward-2', label: 'MAT-01', status: 'available' },
];

export const INITIAL_ADMISSIONS: InpatientAdmission[] = [
  {
    id: 'adm-1',
    patientId: 'p-104',
    patientName: 'Enow Ashu Tabot',
    wardId: 'ward-1',
    bedId: 'bed-1-1',
    admittedAt: '2026-11-08T14:20:00Z',
    admittedBy: 'Dr. Kwame Mensah',
    provisionalDiagnosis: 'Hypertension Sévère non contrôlée',
    status: 'admitted',
  }
];

export const INITIAL_NURSING_NOTES: NursingNote[] = [
  {
    id: 'note-1',
    admissionId: 'adm-1',
    timestamp: '2026-11-10T08:00:00Z',
    nurseName: 'Infirmière Fatima',
    vitals: { systolicBp: 155, diastolicBp: 98, heartRate: 82 },
    observation: 'Patient stable mais TA reste élevée malgré traitement.',
    interventions: 'Administration Amlodipine 10mg. Repos strict au lit.',
  }
];

export const INITIAL_PREGNANCIES: PregnancyRecord[] = [
  {
    id: 'preg-1',
    patientId: 'p-101',
    expectedDeliveryDate: '2027-04-15',
    gravidity: 3,
    parity: 2,
    status: 'active',
    riskFactors: ['Antécédent de pré-éclampsie'],
  }
];

export const INITIAL_HIV_RECORDS: HIVProgramRecord[] = [
  {
    id: 'hiv-1',
    patientId: 'p-102',
    enrollmentDate: '2023-01-15',
    artStartDate: '2023-01-30',
    regimen: 'TDF/3TC/DTG (TLD)',
    latestViralLoad: 20,
    latestCD4: 450,
    status: 'active',
  }
];

export const INITIAL_RADIOLOGY: RadiologyStudy[] = [
  {
    id: 'rad-1',
    patientId: 'p-104',
    type: 'xray',
    bodyPart: 'Chest / Thorax',
    orderedAt: '2026-11-09T09:00:00Z',
    status: 'completed',
    findings: 'Cardiomégalie modérée. Pas de foyer infectieux.',
    interpretation: 'Consistent with hypertensive heart disease.',
  }
];

export const INITIAL_MESSAGES: ChatMessage[] = [
  { id: 'msg-1', senderId: 'u-2', senderName: 'Fatima Zahra', text: 'Dr. Kwame, j’ai un patient avec une SpO2 à 91% en zone mobile.', timestamp: '2026-11-10T17:15:00Z', channelId: 'general' },
  { id: 'msg-2', senderId: 'u-1', senderName: 'Dr. Kwame', text: 'Oxygène immédiat et prépare le transfert vers le district.', timestamp: '2026-11-10T17:16:30Z', channelId: 'general' },
];

export const INITIAL_SMS_LOGS: SmsLog[] = [
  { id: 'sms-1', patientId: 'p-101', phone: '+237 677342109', message: 'Rappel: Votre prochain rendez-vous ANC est le 15/12/2026.', type: 'appointment_reminder', status: 'delivered', timestamp: '2026-11-10T08:00:00Z' }
];

export const INITIAL_ALERTS: PublicHealthAlert[] = [
  {
    id: 'alt-1',
    title: 'Vaccination Campaign: Polio Phase 2',
    category: 'vaccination',
    severity: 'high',
    publishedDate: '2026-11-05',
    description: 'National synchronized polio vaccination campaign for children aged 0-5 years starting across all regions.',
    region: 'All Regions',
    actionRequired: 'Ensure all eligible children in mobile outreach zones are reached and documented in EPI records.'
  },
  {
    id: 'alt-2',
    title: 'Epidemic Alert: Cholera Outbreak (Littoral)',
    category: 'epidemic',
    severity: 'critical',
    publishedDate: '2026-11-09',
    description: 'Confirmed cases of Cholera reported in Douala IV and V health districts. High transmission risk due to recent floods.',
    region: 'Littoral',
    actionRequired: 'Screen all acute diarrhea cases. Report suspected cases immediately via SIMR/IDSR module.'
  },
  {
    id: 'alt-3',
    title: 'MINSANTE: New Malaria Treatment Guidelines',
    category: 'ministry_notice',
    severity: 'medium',
    publishedDate: '2026-10-25',
    description: 'Updated protocols for severe malaria management in pediatric wards issued by PNLP.',
    actionRequired: 'Review updated dose-loading charts in the Clinical Protocols section.'
  }
];

export const INITIAL_REMOTE_CONSULTS: RemoteConsultRequest[] = [
  {
    id: 'rc-1',
    patientId: 'p-101',
    patientName: 'Suzanne Ngo Bayi',
    requestingClinician: 'Nurse Fatima Zahra',
    consultantName: 'Dr. Kwame Mensah',
    priority: 'urgent',
    requestedAt: '2026-11-10T16:00:00Z',
    status: 'queued',
    reason: 'Obstetric review required for persistent hypertension at 28 weeks.',
    meetingUrl: 'https://telehealth.mobileemr.cm/room/rc-1'
  },
  {
    id: 'rc-2',
    patientId: 'p-104',
    patientName: 'Enow Ashu Tabot',
    requestingClinician: 'Dr. Kwame Mensah',
    priority: 'routine',
    requestedAt: '2026-11-10T14:30:00Z',
    status: 'completed',
    reason: 'Cardiology specialist consultation for heart failure medication optimization.'
  }
];

