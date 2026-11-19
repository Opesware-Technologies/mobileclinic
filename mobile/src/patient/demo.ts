/**
 * SYNTHETIC patient-portal backend for EXPO_PUBLIC_DEMO=1 (screenshots, UI review). It answers in the SERVER's DTO shapes
 * (feat/portal-backend controllers) so demo mode exercises the same normalisers as production. Every name and number is invented.
 */
import type { ApiClient } from '../api/client';
import { ApiProblem } from '../api/problem';

const at = (days: number, h = 9, m = 30) => { const d = new Date(); d.setDate(d.getDate() + days); d.setHours(h, m, 0, 0); return d.toISOString(); };
const plus = (iso: string, min: number) => new Date(new Date(iso).getTime() + min * 60_000).toISOString();

export function demoServer() {
  const appt = (id: string, days: number, h: number, vt: string, status: string, reason: string | null = null) => {
    const s = at(days, h, h === 9 ? 30 : 0);
    return { id, facilityId: 'FAC-DEMO-1', patientId: 'pp1', visitTypeCode: vt, providerId: null, roomId: null, startsAt: s, endsAt: plus(s, 30), status, channel: 'portal', seriesId: null, rescheduledTo: null, statusReason: reason, createdBy: 'demo', createdAt: at(-20), updatedAt: at(-20), version: 1 };
  };
  return {
    contact: { patientId: 'pp1', phone: '+237600000001', village: 'Sampleville', region: 'Centre', emergencyContact: 'Example Relative · +237600000009', preferredLanguage: 'en', version: 3 },
    appointments: [
      appt('a1', 3, 9, 'FOLLOW_UP', 'confirmed'),
      appt('a2', 17, 14, 'VACCINATION', 'requested'),
      appt('a3', -12, 11, 'GENERAL_CONSULTATION', 'checked_in'),
      appt('a4', -40, 8, 'FOLLOW_UP', 'cancelled', 'Travelling'),
    ],
    labResults: [
      { id: 'r1', accessionNumber: 'ACC-DEMO-31', testName: 'Full blood count', testCategory: 'haematology', requestedAt: at(-2), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-1, 15),
        interpretation: 'Your haemoglobin is slightly low, which can cause tiredness. Your clinician will discuss iron-rich foods or supplements at your next visit.',
        results: [
          { parameter: 'Haemoglobin', value: '10.9', unit: 'g/dL', referenceRange: '12-16', flag: 'low' },
          { parameter: 'White cells', value: '6.2', unit: '×10⁹/L', referenceRange: '4-11', flag: 'normal' },
          { parameter: 'Platelets', value: '245', unit: '×10⁹/L', referenceRange: '150-400', flag: 'normal' },
          { parameter: 'MCV', value: '76', unit: 'fL', referenceRange: '80-100', flag: 'low' },
        ] },
      { id: 'r2', accessionNumber: 'ACC-DEMO-32', testName: 'Fasting glucose', testCategory: 'chemistry', requestedAt: at(-2), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-1, 15), interpretation: null,
        results: [{ parameter: 'Glucose (fasting)', value: '6.4', unit: 'mmol/L', referenceRange: '3.9-5.6', flag: null }] },
      { id: 'r3', accessionNumber: 'ACC-DEMO-20', testName: 'Malaria rapid test', testCategory: 'parasitology', requestedAt: at(-12), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-12, 13),
        interpretation: 'No malaria parasites were found.', results: [{ parameter: 'P. falciparum antigen', value: 'Negative', unit: '', referenceRange: 'Negative', flag: 'normal' }] },
    ],
    imagingResults: [
      { id: 'i1', studyNumber: 'IMG-DEMO-7', studyType: 'Chest X-ray', bodyPart: 'Chest', orderedAt: at(-12), findings: 'Clear lung fields. Normal heart size.', interpretation: 'Normal chest X-ray.', signedAt: at(-11, 10) },
    ],
    prescriptions: [
      { id: 'rx1', facilityId: 'FAC-DEMO-1', encounterId: 'e1', state: 'pharmacist_verified', createdAt: at(-12), verifiedAt: at(-12), lines: [
        { lineNo: 1, medicationName: 'Amlodipine (demo) 5 mg tablet', dosage: '1 tablet', frequency: 'Once daily, morning', durationDays: 30, quantityOrdered: 30, quantityDispensed: 30, instructions: 'Take with water, with or without food.' },
        { lineNo: 2, medicationName: 'Ferrous sulfate (demo) 200 mg', dosage: '1 tablet', frequency: 'Twice daily', durationDays: 90, quantityOrdered: 180, quantityDispensed: 60, instructions: 'Take after meals. Stools may turn dark.' },
      ] },
    ],
    invoices: [
      { id: 'v1', facilityId: 'FAC-DEMO-1', invoiceNumber: 'INV-DEMO-0142', issuedAt: at(-12), dueDate: at(18).slice(0, 10), status: 'partially_paid', subtotal: 27500, tax: 0, discount: 0, totalAmount: 27500, balanceDue: 17500,
        lines: [
          { description: 'Consultation — general practitioner', quantity: 1, unitPrice: 5000, amount: 5000 },
          { description: 'Full blood count', quantity: 1, unitPrice: 7500, amount: 7500 },
          { description: 'Fasting glucose', quantity: 1, unitPrice: 3000, amount: 3000 },
          { description: 'Amlodipine 5 mg × 30', quantity: 1, unitPrice: 12000, amount: 12000 },
        ] },
      { id: 'v2', facilityId: 'FAC-DEMO-1', invoiceNumber: 'INV-DEMO-0098', issuedAt: at(-40), dueDate: null, status: 'paid', subtotal: 8500, tax: 0, discount: 0, totalAmount: 8500, balanceDue: 0 },
    ],
    payments: [
      { id: 'pay1', invoiceId: 'v1', invoiceNumber: 'INV-DEMO-0142', paymentNumber: 'RCT-DEMO-0911', amount: 10000, method: 'cash', provider: null, paidAt: at(-12, 12) },
      { id: 'pay2', invoiceId: 'v2', invoiceNumber: 'INV-DEMO-0098', paymentNumber: 'RCT-DEMO-0577', amount: 8500, method: 'mobile_money', provider: 'MTN MoMo', paidAt: at(-40, 10) },
    ],
    documents: [
      { id: 'd1', templateType: 'clinical_summary', title: 'Consultation summary', issuedDate: at(-12).slice(0, 10), facilityName: 'Demo Health Centre', clinicianName: 'Dr Demo Clinician', verificationCode: 'MB7Q-K2DX-49TA', createdAt: at(-12) },
      { id: 'd2', templateType: 'medical_certificate', title: 'Medical certificate — fit to work', issuedDate: at(-11).slice(0, 10), facilityName: 'Demo Health Centre', clinicianName: 'Dr Demo Clinician', verificationCode: 'MB3H-PZ8W-1CLE', createdAt: at(-11) },
      { id: 'd3', templateType: 'lab_report', title: 'Laboratory report — full blood count', issuedDate: at(-1).slice(0, 10), facilityName: 'Demo Laboratory', clinicianName: null, verificationCode: 'MB9R-T4VN-77QS', createdAt: at(-1) },
    ],
    messages: [
      { id: 'm1', patientId: 'pp1', direction: 'clinic_to_patient', subject: 'Your results are ready', body: 'Hello, your blood test results are now in the app. Nothing urgent — we will go through them at your visit on Thursday. Please bring your medicines.', inReplyTo: null, sentAt: at(-1, 16), readAt: null },
      { id: 'm2', patientId: 'pp1', direction: 'clinic_to_patient', subject: 'Appointment reminder', body: 'Reminder: follow-up visit this week. Arrive 15 minutes early and bring your clinic card.', inReplyTo: null, sentAt: at(-2, 8), readAt: at(-2, 9) },
      { id: 'm3', patientId: 'pp1', direction: 'patient_to_clinic', subject: 'Question about my tablets', body: 'Can I take the amlodipine in the evening instead?', inReplyTo: null, sentAt: at(-5, 19), readAt: null },
    ],
    notifications: [{ id: 'n1', type: 'appointment_reminder', channel: 'sms', message: 'Reminder: follow-up visit in 3 days', status: 'sent', createdAt: at(-1) }],
  };
}

/** An ApiClient-compatible fake answering the portal paths from an in-memory demoServer(). */
export function demoClient(): ApiClient {
  const db = demoServer();
  const page = (items: unknown[]) => ({ items, nextCursor: null });
  const wait = <T,>(v: T) => new Promise<T>((r) => setTimeout(() => r(v), 200));
  const nf = () => Promise.reject(new ApiProblem(404, { status: 404, title: 'Not Found', type: 'about:blank#not-found' }));
  const get = (path: string): Promise<unknown> => {
    const p = path.split('?')[0]!;
    const one = (re: RegExp, list: { id: string }[]) => { const m = re.exec(p); return m ? (list.find((x) => x.id === m[1]) ?? null) : undefined; };
    if (/\/appointments$/.test(p)) return wait(page(db.appointments));
    const a = one(/\/appointments\/([^/]+)$/, db.appointments); if (a !== undefined) return a ? wait(a) : nf();
    if (/\/lab-results$/.test(p)) return wait(page(db.labResults));
    if (/\/imaging-results$/.test(p)) return wait(page(db.imagingResults));
    if (/\/prescriptions$/.test(p)) return wait(page(db.prescriptions));
    if (/\/invoices$/.test(p)) return wait(page(db.invoices.map(({ lines: _l, ...rest }) => rest)));
    const i = one(/\/invoices\/([^/]+)$/, db.invoices); if (i !== undefined) return i ? wait(i) : nf();
    if (/\/payments$/.test(p)) return wait(page(db.payments));
    if (/\/documents$/.test(p)) return wait(page(db.documents));
    if (/\/messages$/.test(p)) return wait(page(db.messages));
    if (/\/notifications$/.test(p)) return wait(page(db.notifications));
    if (/\/contact$/.test(p)) return wait(db.contact);
    return nf();
  };
  const post = (path: string, body: Record<string, unknown> = {}): Promise<unknown> => {
    let m = /\/appointments\/([^/]+)\/cancel$/.exec(path);
    if (m) { const a = db.appointments.find((x) => x.id === m![1])!; a.status = 'cancelled'; a.statusReason = String(body.reason ?? ''); a.version += 1; return wait(a); }
    m = /\/appointments\/([^/]+)\/reschedule$/.exec(path);
    if (m) {
      const a = db.appointments.find((x) => x.id === m![1])!; a.status = 'rescheduled'; a.version += 1;
      const n = { ...a, id: `a${Date.now()}`, status: 'requested', startsAt: String(body.startsAt), endsAt: String(body.endsAt), version: 1 }; db.appointments.push(n); return wait(n);
    }
    if (/\/appointments$/.test(path)) { const n = { ...db.appointments[0]!, id: `a${Date.now()}`, status: 'requested', visitTypeCode: String(body.visitTypeCode), startsAt: String(body.startsAt), endsAt: String(body.endsAt), statusReason: null, version: 1 }; db.appointments.push(n); return wait(n); }
    m = /\/messages\/([^/]+)\/read$/.exec(path);
    if (m) { const x = db.messages.find((y) => y.id === m![1])!; x.readAt = new Date().toISOString(); return wait(x); }
    if (/\/messages$/.test(path)) { const x = { id: `m${Date.now()}`, patientId: 'pp1', direction: 'patient_to_clinic', subject: String(body.subject), body: String(body.body), inReplyTo: null, sentAt: new Date().toISOString(), readAt: null }; db.messages.unshift(x); return wait(x); }
    m = /\/invoices\/([^/]+)\/mobile-money-payments$/.exec(path);
    if (m) {
      const inv = db.invoices.find((x) => x.id === m![1])!; const amount = Number(body.amount);
      // the demo provider "confirms" immediately: the next invoice read shows the lower balance
      inv.balanceDue -= amount; inv.status = inv.balanceDue <= 0 ? 'paid' : 'partially_paid';
      db.payments.unshift({ id: `pay${Date.now()}`, invoiceId: inv.id, invoiceNumber: inv.invoiceNumber, paymentNumber: `RCT-DEMO-${String(Date.now()).slice(-4)}`, amount, method: 'mobile_money', provider: String(body.provider), paidAt: new Date().toISOString() });
      return wait({ id: 'col-demo', invoiceId: inv.id, provider: body.provider, amount, currency: 'XAF', status: 'pending', paymentUrl: null });
    }
    return nf();
  };
  const c = {
    request: (<T,>(method: string, path: string, opts: { body?: unknown } = {}) => (method === 'GET' ? get(path) : method === 'PUT' ? put(path, opts.body) : post(path, opts.body as Record<string, unknown>)) as Promise<T>),
    get: <T,>(path: string) => get(path) as Promise<T>,
    create: <T,>(path: string, body: unknown) => post(path, body as Record<string, unknown>) as Promise<T>,
    post: <T,>(path: string, body?: unknown) => post(path, body as Record<string, unknown>) as Promise<T>,
    put: <T,>(path: string, body: unknown) => put(path, body) as Promise<T>,
  };
  function put(path: string, body: unknown) {
    if (/\/contact$/.test(path)) { Object.assign(db.contact, body as object, { version: db.contact.version + 1 }); return wait(db.contact); }
    return nf();
  }
  return c as unknown as ApiClient;
}
