/**
 * Typed patient-portal client bound to the feat/portal-backend controllers:
 *  outpatient-clinical PortalAppointmentsController · diagnostics DiagnosticsPortalController · orders-medication MedicationPortalController ·
 *  revenue-cycle BillingPortalController · governance DocumentsPortalController · patient-engagement PortalInboxController ·
 *  patient-access PortalController (contact). Lists are {items, nextCursor}; we follow the cursor (bounded) so the cache holds the full list.
 * Server DTOs are normalised into the UI shapes in ./types here, so screens never see wire formats.
 */
import { newIdempotencyKey, type ApiClient } from '../api/client';
import { isDemo } from '../demo/demo';
import { demoClient } from './demo';
import { flagOf } from './format';
import type {
  Appointment, AppointmentStatus, Collection, Contact, Flag, ImagingResult, Invoice, InvoiceStatus, LabResult, Message, MoMoProvider, Observation, Payment,
  PortalDocument, Prescription,
} from './types';

const e = encodeURIComponent;
const pp = (mod: string, pid: string) => `/api/v1/${mod}/portal/patients/${e(pid)}`;
export const patientPaths = {
  appointments: (pid: string) => `${pp('outpatient-clinical', pid)}/appointments`,
  visitTypes: (pid: string) => `${pp('outpatient-clinical', pid)}/visit-types`,
  appointment: (pid: string, id: string) => `${pp('outpatient-clinical', pid)}/appointments/${e(id)}`,
  cancelAppointment: (pid: string, id: string) => `${pp('outpatient-clinical', pid)}/appointments/${e(id)}/cancel`,
  rescheduleAppointment: (pid: string, id: string) => `${pp('outpatient-clinical', pid)}/appointments/${e(id)}/reschedule`,
  labResults: (pid: string) => `${pp('diagnostics', pid)}/lab-results`,
  imagingResults: (pid: string) => `${pp('diagnostics', pid)}/imaging-results`,
  seen: (pid: string, kind: 'lab' | 'imaging', id: string) => `${pp('diagnostics', pid)}/${kind === 'lab' ? 'lab-results' : 'imaging-results'}/${e(id)}/seen`,
  prescriptions: (pid: string) => `${pp('orders-medication', pid)}/prescriptions`,
  invoices: (pid: string) => `${pp('revenue-cycle', pid)}/invoices`,
  invoice: (pid: string, id: string) => `${pp('revenue-cycle', pid)}/invoices/${e(id)}`,
  payments: (pid: string) => `${pp('revenue-cycle', pid)}/payments`,
  mobileMoney: (pid: string, invoiceId: string) => `${pp('revenue-cycle', pid)}/invoices/${e(invoiceId)}/mobile-money-payments`,
  mobileMoneyStatus: (pid: string, invoiceId: string, id: string) => `${pp('revenue-cycle', pid)}/invoices/${e(invoiceId)}/mobile-money-payments/${e(id)}`,
  documents: (pid: string) => `${pp('governance', pid)}/documents`,
  notifications: (pid: string) => `${pp('patient-engagement', pid)}/notifications`,
  messages: (pid: string) => `${pp('patient-engagement', pid)}/messages`,
  markRead: (pid: string, id: string) => `${pp('patient-engagement', pid)}/messages/${e(id)}/read`,
  contact: (pid: string) => `${pp('patient-access', pid)}/contact`,
};

type Raw = Record<string, unknown>;
const str = (v: unknown) => (v === null || v === undefined ? null : String(v));
const num = (v: unknown, d = 0) => (typeof v === 'number' ? v : Number(v ?? d) || d);
const humanise = (code: string) => code.toLowerCase().replace(/_/g, ' ').replace(/^\w/, (c) => c.toUpperCase());

const APPT: Record<string, AppointmentStatus> = { requested: 'requested', confirmed: 'booked', checked_in: 'checked_in', no_show: 'no_show', cancelled: 'cancelled', rescheduled: 'rescheduled', completed: 'completed' };
export function normAppointment(r: Raw): Appointment {
  const status = APPT[String(r.status ?? '').toLowerCase()] ?? 'requested';
  const startsAt = String(r.startsAt);
  const future = new Date(startsAt).getTime() > Date.now();
  const live = status === 'requested' || status === 'booked';
  return {
    id: String(r.id), startsAt, endsAt: str(r.endsAt), visitTypeCode: String(r.visitTypeCode ?? ''), visitType: humanise(String(r.visitTypeCode ?? r.visitType ?? '')),
    providerName: str(r.clinicianName ?? r.providerName), location: str(r.roomName ?? r.location), status, reason: str(r.statusReason ?? r.reason),
    facilityId: str(r.facilityId), version: num(r.version, 0), canCancel: live && future, canReschedule: live && future,
  };
}

/** "12-16", "12 – 16", "<5", "≤ 5", ">1", "Negative" → numeric bounds where possible, text kept for display. */
export function parseRange(s: string | null): Pick<Observation, 'refLow' | 'refHigh' | 'refText'> {
  if (!s) return { refText: null };
  const t = s.replace(',', '.').trim();
  let m = /^(-?\d+(?:\.\d+)?)\s*[-–—]\s*(-?\d+(?:\.\d+)?)$/.exec(t);
  if (m) return { refLow: Number(m[1]), refHigh: Number(m[2]) };
  m = /^[<≤]\s*=?\s*(-?\d+(?:\.\d+)?)$/.exec(t); if (m) return { refHigh: Number(m[1]) };
  m = /^[>≥]\s*=?\s*(-?\d+(?:\.\d+)?)$/.exec(t); if (m) return { refLow: Number(m[1]) };
  return { refText: s };
}
function normObservation(r: Raw): Observation {
  const o: Observation = { name: String(r.parameter ?? r.name ?? ''), value: String(r.value ?? ''), unit: str(r.unit) || null, ...parseRange(str(r.referenceRange ?? r.range)) };
  if (r.refLow != null) o.refLow = num(r.refLow);
  if (r.refHigh != null) o.refHigh = num(r.refHigh);
  if (r.refLow != null || r.refHigh != null) o.refText = null;
  const f = String(r.flag ?? '').toLowerCase();
  const derived = flagOf({ ...o, flag: null });
  const map: Record<string, Flag> = { high: 'H', low: 'L', normal: 'N', h: 'H', l: 'L', n: 'N', hh: 'HH', ll: 'LL' };
  o.flag = f === 'critical' ? (derived === 'L' ? 'LL' : 'HH') : map[f] ?? null;
  return o;
}
const NEW_DAYS = 7;
export function normResult(r: Raw): LabResult {
  const res = r.results;
  const arr = Array.isArray(r.observations) ? r.observations : Array.isArray(res) ? res : res && typeof res === 'object' && Array.isArray((res as Raw).items) ? (res as Raw).items as unknown[] : [];
  const releasedAt = String(r.releasedAt ?? r.requestedAt ?? '');
  return {
    id: String(r.id), testName: String(r.testName ?? ''), releasedAt, orderedBy: str(r.orderedBy), observations: arr.map((x) => normObservation(x as Raw)),
    results: typeof res === 'string' ? res : null, note: str(r.note ?? r.interpretation), hasCriticalResult: !!(r.hasCritical ?? r.hasCriticalResult),
    // server read receipt; older servers without it: released in the last week counts as new
    seen: typeof r.seen === 'boolean' ? r.seen : Date.now() - new Date(releasedAt).getTime() > NEW_DAYS * 86_400_000,
  };
}
export function normImaging(r: Raw): ImagingResult {
  return { id: String(r.id), studyType: String(r.studyType ?? ''), bodyPart: str(r.bodyPart), findings: str(r.findings), interpretation: str(r.note ?? r.interpretation), signedAt: String(r.signedAt ?? r.orderedAt ?? ''), seen: r.seen !== false };
}
const RX: Record<string, Prescription['status']> = { ordered: 'active', pharmacist_verified: 'active', partially_dispensed: 'active', dispensed: 'dispensed', completed: 'completed', cancelled: 'stopped', stopped: 'stopped' };
/** One card per medication line. */
export function normPrescriptions(r: Raw): Prescription[] {
  const lines = Array.isArray(r.lines) ? (r.lines as Raw[]) : [];
  const status = RX[String(r.state ?? '').toLowerCase()] ?? 'active';
  return lines.map((l) => ({
    // prescriberName may arrive per prescription or per line
    id: `${r.id}:${l.lineNo}`, drugName: String(l.medicationName ?? ''), dose: str(l.dosage), frequency: str(l.frequency),
    duration: l.durationDays ? `${l.durationDays} d` : null, instructions: str(l.instructions), status: num(l.quantityDispensed) >= num(l.quantityOrdered, 1) && status === 'active' ? 'dispensed' : status,
    prescriber: str(l.prescriberName ?? r.prescriberName), createdAt: String(r.createdAt ?? ''), refillsRemaining: null,
  }));
}
const METHOD: Record<string, string> = { cash: 'Cash', mobile_money: 'Mobile money', card: 'Card', insurance: 'Insurance', bank_transfer: 'Bank transfer' };
export function normPayment(r: Raw): Payment & { invoiceId: string } {
  const m = String(r.method ?? '');
  return { id: String(r.id), invoiceId: String(r.invoiceId ?? ''), amount: num(r.amount), method: str(r.provider) ?? METHOD[m] ?? humanise(m), paidAt: String(r.paidAt ?? ''), receiptNumber: String(r.paymentNumber ?? r.receiptNumber ?? r.id) };
}
export function normInvoice(r: Raw, payments: (Payment & { invoiceId: string })[] = []): Invoice {
  const total = num(r.totalAmount);
  const bal = num(r.balanceDue, total);
  const due = str(r.dueDate ?? r.dueAt);
  let status = String(r.status ?? (bal <= 0 ? 'paid' : 'issued')).toLowerCase() as InvoiceStatus;
  if (bal > 0 && due && new Date(due).getTime() < Date.now() - 86_400_000) status = 'overdue';
  const own = Array.isArray(r.payments) ? (r.payments as Raw[]).map(normPayment) : payments.filter((p) => p.invoiceId === String(r.id));
  return {
    id: String(r.id), invoiceNumber: String(r.invoiceNumber ?? r.id), status, totalAmount: total, balanceDue: bal, paidAmount: num(r.paidAmount, total - bal),
    currency: String(r.currency ?? 'XAF'), issuedAt: String(r.issuedAt ?? ''), dueAt: due, facilityName: str(r.facilityName),
    lines: Array.isArray(r.lines) ? (r.lines as Raw[]).map((l) => ({ description: String(l.description ?? ''), quantity: num(l.quantity, 1), unitPrice: num(l.unitPrice), amount: num(l.total ?? l.amount ?? l.lineTotal) })) : [],
    payments: own.map(({ invoiceId: _i, ...p }) => p),
  };
}
export function normDocument(r: Raw): PortalDocument {
  return { id: String(r.id), title: String(r.title ?? ''), kind: r.templateType ? humanise(String(r.templateType)) : null, issuedAt: String(r.issuedDate ?? r.createdAt ?? ''), issuedBy: str(r.clinicianName ?? r.facilityName), facilityName: str(r.facilityName), verificationCode: String(r.verificationCode ?? '') };
}
export function normMessage(r: Raw): Message {
  const outgoing = r.direction === 'patient_to_clinic';
  return { id: String(r.id), subject: String(r.subject ?? ''), body: String(r.body ?? ''), sentAt: String(r.sentAt ?? ''), outgoing, from: outgoing ? 'You' : 'Care team', read: outgoing || !!r.readAt, inReplyTo: str(r.inReplyTo),
    items: Array.isArray(r.items) ? (r.items as Raw[]).map((x) => ({ position: num(x.position, 0), label: String(x.label ?? '') })) : [] };
}
export function normContact(r: Raw): Contact {
  return { phone: str(r.phone), village: str(r.village), region: str(r.region), emergencyContact: str(r.emergencyContact), preferredLanguage: str(r.preferredLanguage), version: num(r.version, 0) };
}

export interface VisitType { code: string; nameEn: string; nameFr: string; defaultMinutes?: number | null }
const SLOT: Record<string, [number, number]> = { morning: [9, 0], afternoon: [14, 0], any: [10, 0] };
/** Preferred date + time of day → the [startsAt, endsAt) the server requires (30 min; the clinic confirms the exact slot). */
export function slot(date: string, period: string, minutes = 30): { startsAt: string; endsAt: string } {
  const [h, m] = SLOT[period] ?? SLOT.any!;
  const s = new Date(`${date}T00:00:00`); s.setHours(h, m, 0, 0);
  return { startsAt: s.toISOString(), endsAt: new Date(s.getTime() + minutes * 60_000).toISOString() };
}

/**
 * S-06: one Idempotency-Key per payment ATTEMPT (patient + invoice + amount + provider + phone), persisted until the attempt is resolved, so a retry after
 * a timeout / 503 re-sends the SAME key and the server returns the same collection instead of starting a second USSD prompt. Resolved = the server
 * answered a terminal status (successful/failed/expired/review) or refused the request outright (4xx other than 408/429). Entries older than a day are
 * ignored. Only random keys and ids are stored, never PHI.
 */
export interface PayIntentStorage { getItem(k: string): Promise<string | null>; setItem(k: string, v: string): Promise<void>; removeItem(k: string): Promise<void> }
const PAY_INTENT_TTL_MS = 24 * 60 * 60 * 1000;
const PAY_INTENT_PREFIX = 'mb.payintent.';
function memoryPayStorage(): PayIntentStorage {
  const m = new Map<string, string>();
  return { getItem: async (k) => m.get(k) ?? null, setItem: async (k, v) => { m.set(k, v); }, removeItem: async (k) => { m.delete(k); } };
}
function defaultPayStorage(): PayIntentStorage {
  try {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const mod = require('@react-native-async-storage/async-storage') as { default?: PayIntentStorage };
    if (mod?.default?.getItem) return mod.default;
  } catch { /* not available (tests / web): memory */ }
  return memoryPayStorage();
}
type PayBody = { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string };
const TERMINAL = new Set(['successful', 'succeeded', 'failed', 'expired', 'review']);
export function payIntentKey(pid: string, b: PayBody): string {
  return PAY_INTENT_PREFIX + [pid, b.invoiceId, String(b.amount), b.provider, b.payerPhone.replace(/[^0-9]/g, '')].map(encodeURIComponent).join('|');
}

const MAX_PAGES = 10;
export function createPatientApi(real: ApiClient, payStore: PayIntentStorage = defaultPayStorage()) {
  // a demo can start or end at runtime (login screen): pick the synthetic client per call, never the network while a demo is active
  let demo: ApiClient | null = null;
  const pick = (): ApiClient => (isDemo() ? (demo ??= demoClient()) : real);
  const c = new Proxy({} as ApiClient, { get: (_t, k) => { const v = (pick() as unknown as Record<PropertyKey, unknown>)[k]; return typeof v === 'function' ? (v as (...a: unknown[]) => unknown).bind(pick()) : v; } });
  async function all(path: string): Promise<Raw[]> {
    const out: Raw[] = [];
    let cursor: string | null = null;
    for (let i = 0; i < MAX_PAGES; i++) {
      const page: { items?: Raw[]; nextCursor?: string | null } = await c.get(path, cursor ? { cursor, limit: 50 } : { limit: 50 });
      out.push(...(page?.items ?? []));
      cursor = page?.nextCursor ?? null;
      if (!cursor) break;
    }
    return out;
  }
  const payments = (pid: string) => all(patientPaths.payments(pid)).then((x) => x.map(normPayment)).catch(() => []);
  return {
    appointments: async (pid: string) => ({ items: (await all(patientPaths.appointments(pid))).map(normAppointment) }),
    visitTypes: (pid: string) => c.get<VisitType[] | { items: VisitType[] }>(patientPaths.visitTypes(pid)).then((r) => (Array.isArray(r) ? r : r?.items ?? [])),
    requestAppointment: (pid: string, b: { facilityId: string; visitTypeCode: string; preferredDate: string; period: string; minutes?: number | null; reason?: string }) =>
      c.create<Raw>(patientPaths.appointments(pid), {
        facilityId: b.facilityId, visitTypeCode: b.visitTypeCode, ...slot(b.preferredDate, b.period, b.minutes ?? 30), ...(b.reason?.trim() ? { reason: b.reason.trim().slice(0, 300) } : {}),
      }).then(normAppointment),
    cancelAppointment: (pid: string, a: Pick<Appointment, 'id' | 'version'>, reason: string) =>
      c.post<Raw>(patientPaths.cancelAppointment(pid, a.id), { reason }, { ifMatch: a.version }).then(normAppointment),
    rescheduleAppointment: (pid: string, a: Pick<Appointment, 'id' | 'version'>, b: { preferredDate: string; period?: string; reason: string }) =>
      c.post<Raw>(patientPaths.rescheduleAppointment(pid, a.id), { ...slot(b.preferredDate, b.period ?? 'any'), reason: b.reason }, { ifMatch: a.version }).then(normAppointment),
    labResults: async (pid: string) => ({ items: (await all(patientPaths.labResults(pid))).map(normResult).sort((x, y) => y.releasedAt.localeCompare(x.releasedAt)) }),
    imagingResults: async (pid: string) => ({ items: (await all(patientPaths.imagingResults(pid))).map(normImaging) }),
    prescriptions: async (pid: string) => ({ items: (await all(patientPaths.prescriptions(pid))).flatMap(normPrescriptions) }),
    invoices: async (pid: string) => {
      const [inv, pay] = await Promise.all([all(patientPaths.invoices(pid)), payments(pid)]);
      return { items: inv.map((r) => normInvoice(r, pay)) };
    },
    /** Detail adds lines[] (and payments[] when the server embeds them). */
    invoice: async (pid: string, id: string) => {
      const [r, pay] = await Promise.all([c.get<Raw>(patientPaths.invoice(pid, id)), payments(pid)]);
      return normInvoice(r, pay);
    },
    markSeen: (pid: string, kind: 'lab' | 'imaging', id: string) => c.post<unknown>(patientPaths.seen(pid, kind, id)),
    documents: async (pid: string) => ({ items: (await all(patientPaths.documents(pid))).map(normDocument) }),
    notifications: async (pid: string) => ({ items: await all(patientPaths.notifications(pid)) }),
    messages: async (pid: string) => ({ items: (await all(patientPaths.messages(pid))).map(normMessage).sort((x, y) => y.sentAt.localeCompare(x.sentAt)) }),
    sendMessage: (pid: string, b: { subject: string; body: string; items?: { type: string; id: string }[] }) => c.create<Raw>(patientPaths.messages(pid), b).then(normMessage),
    /** Opens a quoted item of one of the patient's own messages (re-authorised on the server: own released data only). */
    openItem: (pid: string, mid: string, pos: number) => c.get<import('../messaging/api').OpenedItem>(`${patientPaths.messages(pid)}/${encodeURIComponent(mid)}/items/${pos}`),
    markRead: (pid: string, id: string) => c.post<Raw>(patientPaths.markRead(pid, id)).then(normMessage),
    contact: (pid: string) => c.get<Raw>(patientPaths.contact(pid)).then(normContact),
    updateContact: (pid: string, b: Contact) => {
      const { version, ...body } = b;
      return c.put<Raw>(patientPaths.contact(pid), body, version).then(normContact);
    },
    pay: async (pid: string, b: PayBody): Promise<Collection> => {
      const slot = payIntentKey(pid, b);
      let key: string | null = null;
      try {
        const saved = await payStore.getItem(slot);
        const parsed = saved ? (JSON.parse(saved) as { key?: string; at?: number }) : null;
        if (parsed?.key && typeof parsed.at === 'number' && Date.now() - parsed.at < PAY_INTENT_TTL_MS) key = parsed.key;
      } catch { /* unreadable entry: start a new attempt */ }
      if (!key) {
        key = newIdempotencyKey();
        try { await payStore.setItem(slot, JSON.stringify({ key, at: Date.now() })); } catch { /* still sent with this key */ }
      }
      try {
        const col = await c.create<Collection>(patientPaths.mobileMoney(pid, b.invoiceId), { amount: b.amount, provider: b.provider, payerPhone: b.payerPhone }, key);
        if (TERMINAL.has(String(col?.status ?? '').toLowerCase())) await payStore.removeItem(slot).catch(() => undefined);
        else if (col?.id) await payStore.setItem(`${PAY_INTENT_PREFIX}col.${col.id}`, slot).catch(() => undefined);
        return col;
      } catch (err) {
        const status = (err as { status?: number })?.status;
        // a definitive refusal ends the attempt; network errors, 408, 429 and 5xx keep the key for the retry
        if (typeof status === 'number' && status >= 400 && status < 500 && status !== 408 && status !== 429) await payStore.removeItem(slot).catch(() => undefined);
        throw err;
      }
    },
    paymentStatus: async (pid: string, invoiceId: string, id: string): Promise<Collection> => {
      const col = await c.get<Collection>(patientPaths.mobileMoneyStatus(pid, invoiceId, id));
      if (TERMINAL.has(String(col?.status ?? '').toLowerCase())) {
        // the attempt is resolved: the next payment of this invoice starts with a fresh key
        const idx = `${PAY_INTENT_PREFIX}col.${id}`;
        const slot = await payStore.getItem(idx).catch(() => null);
        if (slot) await payStore.removeItem(slot).catch(() => undefined);
        await payStore.removeItem(idx).catch(() => undefined);
      }
      return col;
    },
  };
}
export type PatientApi = ReturnType<typeof createPatientApi>;
