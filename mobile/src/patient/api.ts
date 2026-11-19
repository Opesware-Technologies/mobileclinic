/**
 * Typed patient-portal client. Read paths come from the shared portalPaths (src/api/endpoints.ts), bound to the
 * feat/portal-backend controllers. Write paths marked PLANNED are not served by the backend yet: the UI shows the
 * calm "not available" state on 404/501 instead of inventing a result.
 */
import { portalPaths } from '../api/endpoints';
import type { ApiClient } from '../api/client';
import { DEMO } from '../demo/demo';
import { demoData } from './demo';
import type { Appointment, Collection, Contact, Invoice, LabResult, List, Message, MoMoProvider, PortalDocument, Prescription } from './types';

const e = encodeURIComponent;
const P = (pid: string) => `/api/v1/patient-access/portal/patients/${e(pid)}`;
export const patientPaths = {
  ...portalPaths,
  /** PLANNED */ appointmentRequests: (pid: string) => `${P(pid)}/appointment-requests`,
  /** PLANNED */ cancelAppointment: (pid: string, id: string) => `${portalPaths.appointments(pid)}/${e(id)}/cancel`,
  /** PLANNED */ rescheduleAppointment: (pid: string, id: string) => `${portalPaths.appointments(pid)}/${e(id)}/reschedule-request`,
  /** PLANNED */ messages: (pid: string) => `${P(pid)}/messages`,
  /** PLANNED */ contact: (pid: string) => `${P(pid)}/contact`,
  /** Exists (revenue_cycle PaymentCollectionsController) but is admin|cashier-only today; a patient-scoped route is needed. */
  collections: '/api/v1/revenue-cycle/payment-collections',
  collection: (id: string) => `/api/v1/revenue-cycle/payment-collections/${e(id)}`,
};

const num = (v: unknown, d = 0) => (typeof v === 'number' ? v : Number(v ?? d) || d);
export function normInvoice(r: Partial<Invoice> & Record<string, unknown>): Invoice {
  const total = num(r.totalAmount);
  const bal = num(r.balanceDue, total);
  return {
    id: String(r.id), invoiceNumber: String(r.invoiceNumber ?? r.id), status: (r.status ?? (bal <= 0 ? 'paid' : 'issued')) as Invoice['status'],
    totalAmount: total, balanceDue: bal, paidAmount: num(r.paidAmount, total - bal), currency: (r.currency as string) ?? 'XAF',
    issuedAt: (r.issuedAt as string) ?? new Date().toISOString(), dueAt: r.dueAt ?? null, facilityName: r.facilityName ?? null,
    lines: Array.isArray(r.lines) ? r.lines : [], payments: Array.isArray(r.payments) ? r.payments : [],
  };
}
export function normResult(r: Partial<LabResult> & Record<string, unknown>): LabResult {
  return { ...r, id: String(r.id), testName: String(r.testName ?? ''), releasedAt: String(r.releasedAt ?? ''), observations: Array.isArray(r.observations) ? r.observations : [] } as LabResult;
}

const delay = <T,>(v: T) => new Promise<T>((r) => setTimeout(() => r(v), 250));
let demo: ReturnType<typeof demoData> | null = null;
const D = () => (demo ??= demoData());

export function createPatientApi(c: ApiClient) {
  const list = <T,>(p: string) => c.get<List<T>>(p).then((r) => ({ items: r?.items ?? [] }));
  if (DEMO) {
    const d = D();
    return {
      appointments: (_: string) => delay({ items: d.appointments }),
      requestAppointment: (_: string, body: { preferredDate: string; period: string; visitType: string; reason: string }) => delay({ id: `a${Date.now()}`, status: 'requested', ...body }),
      cancelAppointment: (_: string, id: string, reason: string) => { const a = d.appointments.find((x) => x.id === id); if (a) { a.status = 'cancelled'; a.reason = a.reason ?? reason; a.canCancel = false; a.canReschedule = false; } return delay({ id }); },
      rescheduleAppointment: (_: string, id: string, _b: { preferredDate: string; reason: string }) => delay({ id }),
      labResults: (_: string) => delay({ items: d.results }),
      prescriptions: (_: string) => delay({ items: d.prescriptions }),
      invoices: (_: string) => delay({ items: d.invoices }),
      documents: (_: string) => delay({ items: d.documents }),
      messages: (_: string) => delay({ items: d.messages }),
      sendMessage: (_: string, b: { subject: string; body: string }) => { d.messages.unshift({ id: `m${Date.now()}`, from: 'You', sentAt: new Date().toISOString(), read: true, outgoing: true, ...b }); return delay({ id: 'ok' }); },
      contact: (_: string) => delay(d.contact),
      updateContact: (_: string, b: Contact) => { Object.assign(d.contact, b); return delay(d.contact); },
      pay: (b: { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string }) => delay<Collection>({ id: 'col1', invoiceId: b.invoiceId, provider: b.provider, amount: b.amount, currency: 'XAF', status: 'pending' }),
      collection: (id: string) => {
        const inv = d.invoices[0]!;
        return delay<Collection>({ id, invoiceId: inv.id, provider: 'MTN_MOMO', amount: inv.balanceDue, currency: 'XAF', status: 'succeeded', paymentId: 'pay-demo' });
      },
    };
  }
  return {
    appointments: (pid: string) => list<Appointment>(patientPaths.appointments(pid)),
    requestAppointment: (pid: string, body: { preferredDate: string; period: string; visitType: string; reason: string }) => c.create<{ id: string }>(patientPaths.appointmentRequests(pid), body),
    cancelAppointment: (pid: string, id: string, reason: string) => c.create<{ id: string }>(patientPaths.cancelAppointment(pid, id), { reason }),
    rescheduleAppointment: (pid: string, id: string, b: { preferredDate: string; reason: string }) => c.create<{ id: string }>(patientPaths.rescheduleAppointment(pid, id), b),
    labResults: (pid: string) => list<LabResult>(patientPaths.labResults(pid)).then((r) => ({ items: r.items.map((x) => normResult(x as never)) })),
    prescriptions: (pid: string) => list<Prescription>(patientPaths.prescriptions(pid)),
    invoices: (pid: string) => list<Invoice>(patientPaths.invoices(pid)).then((r) => ({ items: r.items.map((x) => normInvoice(x as never)) })),
    documents: (pid: string) => list<PortalDocument>(patientPaths.documents(pid)),
    messages: (pid: string) => list<Message>(patientPaths.messages(pid)),
    sendMessage: (pid: string, b: { subject: string; body: string }) => c.create<{ id: string }>(patientPaths.messages(pid), b),
    contact: (pid: string) => c.get<Contact>(patientPaths.contact(pid)),
    updateContact: (pid: string, b: Contact) => c.put<Contact>(patientPaths.contact(pid), b),
    pay: (b: { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string }) => c.create<Collection>(patientPaths.collections, b),
    collection: (id: string) => c.post<Collection>(`${patientPaths.collection(id)}/refresh`),
  };
}
export type PatientApi = ReturnType<typeof createPatientApi>;
