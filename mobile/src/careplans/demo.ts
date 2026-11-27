/** SYNTHETIC care-plan backend for EXPO_PUBLIC_DEMO=1 (screenshots, UI review). Server DTO shapes; every name and number is invented. No clinical target is shown as verified. */
import type { ApiClient } from '../api/client';
import { ApiProblem } from '../api/problem';

const day = (d: number, h = 9) => { const x = new Date(); x.setDate(x.getDate() + d); x.setHours(h, 0, 0, 0); return x.toISOString(); };

export function carePlanDemoData() {
  const rule = { weekday: 'TUESDAY', monthDay: null, time: '09:00', timeZone: 'Africa/Douala' };
  const enrolment = (id: string, patientId: string, status: string, next: number | null) => ({ id, facilityId: 'FAC-DEMO-1', patientId, templateId: 'tpl-demo-1', templateVersionNo: 1, offeringId: 'off-1',
    origin: status === 'pending_acceptance' ? 'self_subscribe' : 'clinician', status, primaryClinicianId: 'demo-user', careTeam: ['demo-nurse'], dayRule: status === 'pending_acceptance' ? null : rule,
    startDate: day(-60).slice(0, 10), endDate: null, nextVisitAt: next === null ? null : day(next), lastVisitAt: day(-7), missedCount: id === 'en2' ? 1 : 0, registryKind: 'ncd', registryRef: 'NCD-DEMO-1', version: 3 });
  const template = { id: 'tpl-demo-1', code: 'DEMO-CHRONIC', nameEn: 'Chronic care follow-up (demo)', nameFr: 'Suivi des maladies chroniques (démo)', conditionTag: 'other', visibility: 'patient_subscribable', status: 'published', publishedVersionNo: 1, version: 2 };
  const visit = (id: string, eid: string, seq: number, d: number, status: string) => ({ id, enrolmentId: eid, seq, plannedAt: day(d), appointmentId: status === 'planned' ? null : `appt-${id}`, status, bookingError: null, escalationStep: status === 'missed' ? 1 : 0, followUpId: null, version: 1 });
  const visits = [visit('v1', 'en1', 1, -14, 'attended'), visit('v2', 'en1', 2, -7, 'attended'), visit('v3', 'en1', 3, 3, 'booked'), visit('v4', 'en1', 4, 10, 'booked')];
  const subscription = { id: 'sub1', enrolmentId: 'en1', status: 'active', amountXaf: 5000, billingPeriod: 'monthly', periodStart: day(-20).slice(0, 10), periodEnd: day(10).slice(0, 10), invoiceId: 'inv1', paidInvoiceId: 'inv1', version: 2 };
  const trend = { code: 'weight', labelEn: 'Weight (example check)', labelFr: 'Poids (contrôle exemple)', kind: 'numeric', unit: 'kg', targetLow: null, targetHigh: null, targetNote: null, verificationRequired: true,
    points: [70.2, 69.8, 69.5, 69.1].map((v, i) => ({ at: day(-28 + i * 7), valueNum: v, valueText: null, source: 'manual' })) };
  return {
    enrolments: [enrolment('en1', 'pp1', 'active', 3), enrolment('en2', 'p2', 'active', 1), enrolment('en3', 'p1', 'pending_acceptance', null)],
    template, visits, subscription,
    progress: { enrolmentId: 'en1', visitsDue: 2, visitsAttended: 2, visitsMissed: 0, attendancePercent: 100, refillsDue: 1, refillsCollected: 1, refillsMissed: 0, refillAdherencePercent: 100, targetsVerified: false, trends: [trend] },
    education: [{ titleEn: 'Taking your medicines every day (demo)', titleFr: 'Prendre vos médicaments chaque jour (démo)', bodyEn: 'Synthetic guidance text for screenshots.', bodyFr: 'Texte de conseil fictif pour captures.' }],
    catalogue: [{ offeringId: 'off-2', templateId: 'tpl-demo-2', nameEn: 'Antenatal follow-up (demo)', nameFr: 'Suivi prénatal (démo)', conditionTag: 'antenatal', priceXaf: null, billingPeriod: null, durationMonths: 9, facilityId: 'FAC-DEMO-1' }],
    chat: [{ id: 'cm1', direction: 'clinic_to_patient', body: 'Hello, this is your care team (demo). Send us your questions about your plan here.', senderActor: 'demo-user', shareKind: null, shareRef: null, sentAt: day(-2, 10), readAt: day(-2, 11) as string | null }],
    reviews: [{ id: 'rv1', enrolmentId: 'en2', period: new Date().toISOString().slice(0, 7), status: 'due', summary: null, decisions: null, followUpId: null, signedBy: null, signedAt: null, version: 1 }],
    missed: [visit('v9', 'en2', 5, -3, 'missed')],
  };
}

export function carePlanDemoClient(): ApiClient {
  const db = carePlanDemoData();
  const wait = <T,>(v: T) => new Promise<T>((r) => setTimeout(() => r(v), 150));
  const nf = () => Promise.reject(new ApiProblem(404, { status: 404, title: 'Not Found' }));
  const chatView = () => ({ enrolmentId: 'en1', open: true, bannerEn: null, bannerFr: null, emergencyNumber: null, replyTimeEn: 'Within 2 working days (demo)', replyTimeFr: 'Sous 2 jours ouvrables (démo)', messages: { items: db.chat, nextCursor: null }, shares: [] });
  const get = (path: string): Promise<unknown> => {
    const p = path.split('?')[0]!;
    if (/\/caseload\/summary$/.test(p)) return wait({ dueToday: 1, overdue: db.missed.length, reviewsDue: db.reviews.length, pendingAcceptance: 1 });
    if (/\/caseload\/due$/.test(p)) return wait({ items: [{ visit: db.visits[2], patientId: 'p2', templateId: 'tpl-demo-1', primaryClinicianId: 'demo-user', enrolmentStatus: 'active' }] });
    if (/\/caseload\/overdue$/.test(p)) return wait({ items: db.missed.map((v) => ({ visit: v, patientId: 'p2', templateId: 'tpl-demo-1', primaryClinicianId: 'demo-user', enrolmentStatus: 'active' })) });
    if (/\/reviews\/due$/.test(p)) return wait({ items: db.reviews });
    if (/\/templates$/.test(p)) return wait({ items: [db.template], nextCursor: null });
    if (/\/catalogue$/.test(p)) return wait({ items: db.catalogue });
    if (/\/progress$/.test(p)) return wait(db.progress);
    if (/\/education$/.test(p)) return wait({ items: db.education });
    if (/\/visits$/.test(p)) return wait({ items: db.visits });
    if (/\/chat(\/messages)?$/.test(p)) return wait(chatView());
    if (/\/portal\/patients\/[^/]+$/.test(p)) {
      const en = db.enrolments[0]!;
      return wait({ items: [{ enrolment: en, template: db.template, subscription: db.subscription, nextVisitAt: en.nextVisitAt, chatOpen: true, patientMayOpenChat: true,
        tasks: [{ kind: 'visit', titleEn: 'Your care-plan visit', titleFr: 'Votre visite du plan de soins', dueAt: en.nextVisitAt }, { kind: 'education', titleEn: "Read your plan's guidance", titleFr: 'Lisez les conseils de votre plan', dueAt: null }] }] });
    }
    const m = /\/enrolments\/([^/]+)$/.exec(p);
    if (m) { const en = db.enrolments.find((x) => x.id === m[1]); return en ? wait({ enrolment: en, visits: db.visits.map((v) => ({ ...v, enrolmentId: en.id })), subscription: null, chatOpen: true }) : nf(); }
    if (/\/enrolments$/.test(p)) return wait({ items: db.enrolments, nextCursor: null });
    return nf();
  };
  const request = (method: string, path: string, opts: { body?: unknown } = {}): Promise<unknown> => {
    if (method === 'GET') return get(path);
    const body = (opts.body ?? {}) as Record<string, unknown>;
    if (/\/chat\/messages$/.test(path)) {
      const x = { id: `cm${Date.now()}`, direction: path.includes('/portal/') ? 'patient_to_clinic' : 'clinic_to_patient', body: String(body.body ?? ''), senderActor: 'demo', shareKind: null, shareRef: null, sentAt: new Date().toISOString(), readAt: null };
      db.chat.push(x);
      return wait(x);
    }
    if (/\/payments$/.test(path)) return wait({ collectionId: 'col-demo', invoiceId: 'inv1', amount: 5000, status: 'pending', paymentUrl: null });
    if (/\/sign$/.test(path)) { const r = { ...db.reviews[0]!, status: 'signed', summary: String(body.summary ?? ''), signedBy: 'demo-user', signedAt: new Date().toISOString(), version: 2 }; db.reviews.length = 0; return wait(r); }
    if (/\/reviews$/.test(path)) return wait(db.reviews[0] ?? nf());
    if (/\/transitions$/.test(path)) return wait({ ...db.missed[0]!, status: String(body.action ?? 'attended'), version: 2 });
    return wait({ enrolment: db.enrolments[0], template: db.template, subscription: null, nextVisitAt: null, tasks: [], chatOpen: false, patientMayOpenChat: false, visits: [] });
  };
  return {
    request: request as ApiClient['request'],
    get: ((p: string) => get(p)) as ApiClient['get'],
    create: ((p: string, b: unknown) => request('POST', p, { body: b })) as ApiClient['create'],
    post: ((p: string, b?: unknown) => request('POST', p, { body: b })) as ApiClient['post'],
    put: ((p: string, b: unknown) => request('PUT', p, { body: b })) as ApiClient['put'],
  };
}
