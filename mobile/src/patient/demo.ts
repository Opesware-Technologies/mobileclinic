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
    return { id, facilityId: 'FAC-DEMO-1', patientId: 'pp1', visitTypeCode: vt, providerId: 'u-demo', roomId: 'room-4', clinicianName: vt === 'VACCINATION' ? 'Nurse Example' : 'Dr Demo Clinician', roomName: vt === 'VACCINATION' ? 'Immunisation room' : 'Outpatient clinic · Room 4', startsAt: s, endsAt: plus(s, 30), status, channel: 'portal', seriesId: null, rescheduledTo: null, statusReason: reason, createdBy: 'demo', createdAt: at(-20), updatedAt: at(-20), version: 1 };
  };
  return {
    visitTypes: [
      { code: 'GENERAL_CONSULTATION', nameEn: 'General consultation', nameFr: 'Consultation générale', defaultMinutes: 20 },
      { code: 'FOLLOW_UP', nameEn: 'Follow-up', nameFr: 'Suivi', defaultMinutes: 15 },
      { code: 'ANC', nameEn: 'Antenatal care', nameFr: 'Consultation prénatale', defaultMinutes: 30 },
      { code: 'IMMUNISATION', nameEn: 'Vaccination', nameFr: 'Vaccination', defaultMinutes: 10 },
    ],
    contact: { patientId: 'pp1', phone: '+237600000001', village: 'Sampleville', region: 'Centre', emergencyContact: 'Example Relative · +237600000009', preferredLanguage: 'en', version: 3 },
    appointments: [
      appt('a1', 3, 9, 'FOLLOW_UP', 'confirmed'),
      appt('a2', 17, 14, 'VACCINATION', 'requested'),
      appt('a3', -12, 11, 'GENERAL_CONSULTATION', 'checked_in'),
      appt('a4', -40, 8, 'FOLLOW_UP', 'cancelled', 'Travelling'),
    ],
    labResults: [
      { id: 'r1', accessionNumber: 'ACC-DEMO-31', testName: 'Full blood count', testCategory: 'haematology', requestedAt: at(-2), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-1, 15), seen: false, seenAt: null,
        note: 'Your haemoglobin is slightly low, which can cause tiredness. Your clinician will discuss iron-rich foods or supplements at your next visit.',
        observations: [
          { name: 'Haemoglobin', value: '10.9', unit: 'g/dL', referenceRange: '12–16', refLow: 12, refHigh: 16, flag: 'LOW' },
          { name: 'White cells', value: '6.2', unit: '×10⁹/L', referenceRange: '4–11', refLow: 4, refHigh: 11, flag: 'NORMAL' },
          { name: 'Platelets', value: '245', unit: '×10⁹/L', referenceRange: '150–400', refLow: 150, refHigh: 400, flag: 'NORMAL' },
          { name: 'MCV', value: '76', unit: 'fL', referenceRange: '80–100', refLow: 80, refHigh: 100, flag: 'LOW' },
        ] },
      { id: 'r2', accessionNumber: 'ACC-DEMO-32', testName: 'Fasting glucose', testCategory: 'chemistry', requestedAt: at(-2), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-1, 15), seen: false, seenAt: null, note: null,
        observations: [{ name: 'Glucose (fasting)', value: '6.4', unit: 'mmol/L', referenceRange: '3.9–5.6', refLow: 3.9, refHigh: 5.6, flag: null }] },
      { id: 'r3', accessionNumber: 'ACC-DEMO-20', testName: 'Malaria rapid test', testCategory: 'parasitology', requestedAt: at(-12), versionNo: 1, kind: 'final', hasCritical: false, releasedAt: at(-12, 13), seen: true, seenAt: at(-12, 14),
        note: 'No malaria parasites were found.', observations: [{ name: 'P. falciparum antigen', value: 'Negative', unit: null, referenceRange: 'Negative', refLow: null, refHigh: null, flag: 'NORMAL' }] },
    ],
    imagingResults: [
      { id: 'i1', studyNumber: 'IMG-DEMO-7', studyType: 'Chest X-ray', bodyPart: 'Chest', orderedAt: at(-12), findings: 'Clear lung fields. Normal heart size.', note: 'Normal chest X-ray.', signedAt: at(-11, 10), seen: false, seenAt: null },
    ],
    prescriptions: [
      { id: 'rx1', facilityId: 'FAC-DEMO-1', encounterId: 'e1', prescriberName: 'Dr Demo Clinician', state: 'pharmacist_verified', createdAt: at(-12), verifiedAt: at(-12), lines: [
        { lineNo: 1, medicationName: 'Amlodipine (demo) 5 mg tablet', dosage: '1 tablet', frequency: 'Once daily, morning', durationDays: 30, quantityOrdered: 30, quantityDispensed: 30, instructions: 'Take with water, with or without food.' },
        { lineNo: 2, medicationName: 'Ferrous sulfate (demo) 200 mg', dosage: '1 tablet', frequency: 'Twice daily', durationDays: 90, quantityOrdered: 180, quantityDispensed: 60, instructions: 'Take after meals. Stools may turn dark.' },
      ] },
    ],
    invoices: [
      { id: 'v1', facilityId: 'FAC-DEMO-1', invoiceNumber: 'INV-DEMO-0142', issuedAt: at(-12), dueDate: at(18).slice(0, 10), status: 'partially_paid', subtotal: 27500, tax: 0, discount: 0, totalAmount: 27500, balanceDue: 17500,
        lines: [
          { position: 0, description: 'Consultation — general practitioner', quantity: 1, unitPrice: 5000, total: 5000, category: 'service' },
          { position: 0, description: 'Full blood count', quantity: 1, unitPrice: 7500, total: 7500, category: 'service' },
          { position: 0, description: 'Fasting glucose', quantity: 1, unitPrice: 3000, total: 3000, category: 'service' },
          { position: 0, description: 'Amlodipine 5 mg × 30', quantity: 1, unitPrice: 12000, total: 12000, category: 'service' },
        ] },
      { id: 'v2', facilityId: 'FAC-DEMO-1', invoiceNumber: 'INV-DEMO-0098', issuedAt: at(-40), dueDate: null, status: 'paid', subtotal: 8500, tax: 0, discount: 0, totalAmount: 8500, balanceDue: 0, lines: [{ position: 1, description: 'Consultation — general practitioner', quantity: 1, unitPrice: 5000, total: 5000, category: 'consultation' }, { position: 2, description: 'Malaria rapid test', quantity: 1, unitPrice: 3500, total: 3500, category: 'lab' }] },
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
      { id: 'm1', patientId: 'pp1', direction: 'clinic_to_patient', subject: 'Your results are ready', body: 'Hello, your blood test results are now in the app. Nothing urgent — we will go through them at your visit on Thursday. Please bring your medicines.', inReplyTo: null, sentAt: at(-1, 16), readAt: null, items: [{ position: 0, label: 'Lab result' }] },
      { id: 'm2', patientId: 'pp1', direction: 'clinic_to_patient', subject: 'Appointment reminder', body: 'Reminder: follow-up visit this week. Arrive 15 minutes early and bring your clinic card.', inReplyTo: null, sentAt: at(-2, 8), readAt: at(-2, 9) },
      { id: 'm3', patientId: 'pp1', direction: 'patient_to_clinic', subject: 'Question about my tablets', body: 'Can I take the amlodipine in the evening instead?', inReplyTo: null, sentAt: at(-5, 19), readAt: null },
    ],
    notifications: [{ id: 'n1', type: 'appointment_reminder', channel: 'sms', message: 'Reminder: follow-up visit in 3 days', status: 'sent', createdAt: at(-1) }],
  };
}

/** An ApiClient-compatible fake answering the portal paths from an in-memory demoServer(). */
export function demoClient(): ApiClient {
  const db = demoServer();
  const cols = new Map<string, { id: string; invoiceId: string; provider: string; amount: number; currency: string; status: string; paymentUrl: null; polls: number }>();
  const page = (items: unknown[]) => ({ items, nextCursor: null });
  const wait = <T,>(v: T) => new Promise<T>((r) => setTimeout(() => r(v), 200));
  const nf = () => Promise.reject(new ApiProblem(404, { status: 404, title: 'Not Found', type: 'about:blank#not-found' }));
  const get = (path: string): Promise<unknown> => {
    const p = path.split('?')[0]!;
    const one = (re: RegExp, list: { id: string }[]) => { const m = re.exec(p); return m ? (list.find((x) => x.id === m[1]) ?? null) : undefined; };
    if (/\/visit-types$/.test(p)) return wait(db.visitTypes);
    if (/\/appointments$/.test(p)) return wait(page(db.appointments));
    const a = one(/\/appointments\/([^/]+)$/, db.appointments); if (a !== undefined) return a ? wait(a) : nf();
    if (/\/lab-results$/.test(p)) return wait(page(db.labResults));
    if (/\/imaging-results$/.test(p)) return wait(page(db.imagingResults));
    if (/\/prescriptions$/.test(p)) return wait(page(db.prescriptions));
    if (/\/invoices$/.test(p)) return wait(page(db.invoices.map(({ lines: _l, ...rest }) => rest)));
    const col = /\/mobile-money-payments\/([^/]+)$/.exec(p);
    if (col) { const c0 = cols.get(col[1]!); return c0 ? wait({ ...c0, status: (c0.polls += 1) >= 2 ? 'successful' : 'pending' }) : nf(); }
    const i = one(/\/invoices\/([^/]+)$/, db.invoices);
    if (i !== undefined) return i ? wait({ ...i, payments: db.payments.filter((x) => x.invoiceId === i.id) }) : nf();
    if (/\/payments$/.test(p)) return wait(page(db.payments));
    if (/\/documents$/.test(p)) return wait(page(db.documents));
    if (/\/messages$/.test(p)) return wait(page(db.messages));
    if (/\/messages\/[^/]+\/items\/\d+$/.test(p)) return wait({ cleared: true, type: 'lab_result', label: 'Lab result', id: 'r1', quotedVersion: '1', currentVersion: '1', changedSinceQuoted: false, title: 'Full blood count (demo)', content: { testName: 'Full blood count (demo)', note: 'Synthetic demo result' } });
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
    if (/\/appointments$/.test(path)) { const n = { ...db.appointments[0]!, id: `a${Date.now()}`, status: 'requested', visitTypeCode: String(body.visitTypeCode), startsAt: String(body.startsAt), endsAt: String(body.endsAt), statusReason: (body.reason as string) ?? null, version: 1 }; db.appointments.push(n); return wait(n); }
    m = /\/(lab|imaging)-results\/([^/]+)\/seen$/.exec(path);
    if (m) { const list = (m[1] === 'lab' ? db.labResults : db.imagingResults) as { id: string; seen: boolean; seenAt: string | null }[]; const x = list.find((y) => y.id === m![2]); if (x) { x.seen = true; x.seenAt = new Date().toISOString(); } return wait({ resultId: m[2], kind: m[1], seenAt: new Date().toISOString() }); }
    m = /\/messages\/([^/]+)\/read$/.exec(path);
    if (m) { const x = db.messages.find((y) => y.id === m![1])!; x.readAt = new Date().toISOString(); return wait(x); }
    if (/\/messages$/.test(path)) { const x = { id: `m${Date.now()}`, patientId: 'pp1', direction: 'patient_to_clinic', subject: String(body.subject), body: String(body.body), inReplyTo: null, sentAt: new Date().toISOString(), readAt: null, items: ((body.items as { type: string }[] | undefined) ?? []).map((it, i) => ({ position: i, label: it.type })) }; db.messages.unshift(x as (typeof db.messages)[number]); return wait(x); }
    m = /\/invoices\/([^/]+)\/mobile-money-payments$/.exec(path);
    if (m) {
      const inv = db.invoices.find((x) => x.id === m![1])!; const amount = Number(body.amount);
      // the demo provider "confirms" immediately: the next invoice read shows the lower balance
      inv.balanceDue -= amount; inv.status = inv.balanceDue <= 0 ? 'paid' : 'partially_paid';
      db.payments.unshift({ id: `pay${Date.now()}`, invoiceId: inv.id, invoiceNumber: inv.invoiceNumber, paymentNumber: `RCT-DEMO-${String(Date.now()).slice(-4)}`, amount, method: 'mobile_money', provider: String(body.provider), paidAt: new Date().toISOString() });
      const id = `col${Date.now()}`;
      cols.set(id, { id, invoiceId: inv.id, provider: String(body.provider), amount, currency: 'XAF', status: 'pending', paymentUrl: null, polls: 0 });
      return wait({ id, invoiceId: inv.id, provider: body.provider, amount, currency: 'XAF', status: 'pending', paymentUrl: null });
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
