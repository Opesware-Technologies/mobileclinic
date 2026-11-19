/** SYNTHETIC patient-portal fixtures for EXPO_PUBLIC_DEMO=1 screenshots and UI review. Every name and number is invented. */
import type { Appointment, Invoice, LabResult, Message, PortalDocument, Prescription, Contact } from './types';

const at = (days: number, h = 9, m = 30) => { const d = new Date(); d.setDate(d.getDate() + days); d.setHours(h, m, 0, 0); return d.toISOString(); };

export const demoData = () => ({
  contact: { phone: '+237 6 00 00 00 01', email: 'demo.patient@example.org', address: 'Rue Exemple 12, Sampleville' } as Contact,
  appointments: [
    { id: 'a1', startsAt: at(3, 9, 30), endsAt: at(3, 10), visitType: 'Follow-up', providerName: 'Dr Demo Clinician', location: 'Outpatient clinic · Room 4', status: 'booked', reason: 'Blood pressure review', canCancel: true, canReschedule: true },
    { id: 'a2', startsAt: at(17, 14, 0), visitType: 'Vaccination', providerName: 'Nurse Example', location: 'Immunisation room', status: 'requested', reason: 'Tetanus booster', canCancel: true, canReschedule: false },
    { id: 'a3', startsAt: at(-12, 11, 0), visitType: 'General consultation', providerName: 'Dr Demo Clinician', location: 'Outpatient clinic · Room 2', status: 'completed', reason: 'Fever for 3 days' },
    { id: 'a4', startsAt: at(-40, 8, 30), visitType: 'Follow-up', providerName: 'Dr Sample', location: 'Outpatient clinic', status: 'cancelled' },
  ] as Appointment[],
  results: [
    { id: 'r1', testName: 'Full blood count', releasedAt: at(-1, 15), orderedBy: 'Dr Demo Clinician', seen: false,
      note: 'Your haemoglobin is slightly low, which can cause tiredness. Your clinician will discuss iron-rich foods or supplements at your next visit.',
      observations: [
        { name: 'Haemoglobin', value: '10.9', unit: 'g/dL', refLow: 12, refHigh: 16 },
        { name: 'White cells', value: '6.2', unit: '×10⁹/L', refLow: 4, refHigh: 11 },
        { name: 'Platelets', value: '245', unit: '×10⁹/L', refLow: 150, refHigh: 400 },
        { name: 'MCV', value: '76', unit: 'fL', refLow: 80, refHigh: 100 },
      ] },
    { id: 'r2', testName: 'Fasting glucose', releasedAt: at(-1, 15), orderedBy: 'Dr Demo Clinician', seen: false,
      observations: [{ name: 'Glucose (fasting)', value: '6.4', unit: 'mmol/L', refLow: 3.9, refHigh: 5.6 }] },
    { id: 'r3', testName: 'Malaria rapid test', releasedAt: at(-12, 13), orderedBy: 'Dr Demo Clinician', seen: true,
      note: 'No malaria parasites were found.', observations: [{ name: 'P. falciparum antigen', value: 'Negative', refText: 'Negative' }] },
  ] as LabResult[],
  prescriptions: [
    { id: 'rx1', drugName: 'Amlodipine (demo) 5 mg tablet', dose: '1 tablet', frequency: 'Once daily, morning', duration: '30 days', instructions: 'Take with water, with or without food.', status: 'active', prescriber: 'Dr Demo Clinician', createdAt: at(-12), refillsRemaining: 2 },
    { id: 'rx2', drugName: 'Ferrous sulfate (demo) 200 mg', dose: '1 tablet', frequency: 'Twice daily', duration: '3 months', instructions: 'Take after meals. Stools may turn dark.', status: 'active', prescriber: 'Dr Demo Clinician', createdAt: at(-1), refillsRemaining: 0 },
    { id: 'rx3', drugName: 'Artemether-lumefantrine (demo)', dose: '4 tablets', frequency: 'Twice daily', duration: '3 days', status: 'completed', prescriber: 'Dr Sample', createdAt: at(-60) },
  ] as Prescription[],
  invoices: [
    { id: 'v1', invoiceNumber: 'INV-DEMO-0142', status: 'partially_paid', totalAmount: 27500, paidAmount: 10000, balanceDue: 17500, currency: 'XAF', issuedAt: at(-12), dueAt: at(18), facilityName: 'Demo Health Centre',
      lines: [
        { description: 'Consultation — general practitioner', quantity: 1, unitPrice: 5000, amount: 5000 },
        { description: 'Full blood count', quantity: 1, unitPrice: 7500, amount: 7500 },
        { description: 'Fasting glucose', quantity: 1, unitPrice: 3000, amount: 3000 },
        { description: 'Amlodipine 5 mg × 30', quantity: 1, unitPrice: 12000, amount: 12000 },
      ],
      payments: [{ id: 'pay1', amount: 10000, method: 'Cash', paidAt: at(-12, 12), receiptNumber: 'RCT-DEMO-0911' }] },
    { id: 'v2', invoiceNumber: 'INV-DEMO-0098', status: 'paid', totalAmount: 8500, paidAmount: 8500, balanceDue: 0, currency: 'XAF', issuedAt: at(-40), facilityName: 'Demo Health Centre',
      lines: [{ description: 'Consultation — general practitioner', quantity: 1, unitPrice: 5000, amount: 5000 }, { description: 'Malaria rapid test', quantity: 1, unitPrice: 3500, amount: 3500 }],
      payments: [{ id: 'pay2', amount: 8500, method: 'MTN MoMo', paidAt: at(-40, 10), receiptNumber: 'RCT-DEMO-0577' }] },
  ] as Invoice[],
  documents: [
    { id: 'd1', title: 'Consultation summary', kind: 'Clinical summary', issuedAt: at(-12), issuedBy: 'Dr Demo Clinician', verificationCode: 'MB7Q-K2DX-49TA' },
    { id: 'd2', title: 'Medical certificate — fit to work', kind: 'Certificate', issuedAt: at(-11), issuedBy: 'Dr Demo Clinician', verificationCode: 'MB3H-PZ8W-1CLE' },
    { id: 'd3', title: 'Laboratory report — full blood count', kind: 'Lab report', issuedAt: at(-1), issuedBy: 'Demo Laboratory', verificationCode: 'MB9R-T4VN-77QS' },
  ] as PortalDocument[],
  messages: [
    { id: 'm1', subject: 'Your results are ready', from: 'Dr Demo Clinician', sentAt: at(-1, 16), read: false, body: 'Hello, your blood test results are now in the app. Nothing urgent — we will go through them at your visit on Thursday. Please bring your medicines.' },
    { id: 'm2', subject: 'Appointment reminder', from: 'Demo Health Centre', sentAt: at(-2, 8), read: true, body: 'Reminder: follow-up visit this week. Arrive 15 minutes early and bring your clinic card.' },
    { id: 'm3', subject: 'Question about my tablets', from: 'You', sentAt: at(-5, 19), read: true, outgoing: true, body: 'Can I take the amlodipine in the evening instead?' },
  ] as Message[],
});
