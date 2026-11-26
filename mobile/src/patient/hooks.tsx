/**
 * Patient queries. All reads go through the shared persisted QueryClient (networkMode offlineFirst, 24 h cache), so
 * every list and the details derived from it stay readable offline. Details are looked up from the list cache.
 */
import { ApiProblem } from '../api/problem';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, useContext, useMemo, useState, type ReactNode } from 'react';
import { useApp } from '../AppProvider';
import { useI18n } from '../i18n';
import { usePortalPatients } from '../ui/portal';
import type { PortalPatient } from '../api/types';
import { createPatientApi, type PatientApi } from './api';
import type { Appointment, Contact, ImagingResult, Invoice, LabResult, Message, MoMoProvider, PortalDocument, Prescription } from './types';

export function usePatientApi(): PatientApi {
  const { api } = useApp();
  return useMemo(() => createPatientApi(api), [api]);
}

interface Sel { patient: PortalPatient | null; patients: PortalPatient[]; select: (id: string) => void; q: ReturnType<typeof usePortalPatients> }
const SelCtx = createContext<Sel | null>(null);

/** The record being viewed (a parent may hold several children's records). */
export function PatientSelectionProvider({ children }: { children: ReactNode }) {
  const q = usePortalPatients();
  const [id, setId] = useState<string | null>(null);
  const patients = q.data?.items ?? [];
  const patient = patients.find((p) => p.id === id) ?? patients[0] ?? null;
  return <SelCtx.Provider value={{ patient, patients, select: setId, q }}>{children}</SelCtx.Provider>;
}
export function useSelection(): Sel {
  const s = useContext(SelCtx);
  if (!s) throw new Error('useSelection outside PatientSelectionProvider');
  return s;
}
export const usePid = () => useSelection().patient?.id ?? null;

/**
 * A pid-gated query never runs when no linked patient could be selected (portal API off, or no link): without this it stays
 * "pending" forever (endless skeleton). Surface the selection's own error instead (or a calm "not available" 404 when there is none).
 */
export function useSelGate<Q extends { isPending: boolean; error: unknown }>(q: Q): Q {
  const sel = useSelection();
  if (sel.patient || sel.q.isPending) return q;
  return { ...q, isPending: false, error: sel.q.error ?? new ApiProblem(404, { status: 404 }) };
}

function useList<T>(k: string, fn: (api: PatientApi, pid: string) => Promise<{ items: T[] }>) {
  const pid = usePid();
  const papi = usePatientApi();
  return useSelGate(useQuery({ queryKey: ['portal', pid, k], queryFn: () => fn(papi, pid!), enabled: !!pid }));
}
export const useAppointments = () => useList<Appointment>('appointments', (a, p) => a.appointments(p));
export const useResults = () => useList<LabResult>('labResults', (a, p) => a.labResults(p));
export const usePrescriptions = () => useList<Prescription>('prescriptions', (a, p) => a.prescriptions(p));
export const useInvoices = () => useList<Invoice>('invoices', (a, p) => a.invoices(p));
export const useDocuments = () => useList<PortalDocument>('documents', (a, p) => a.documents(p));
export const useMessages = () => useList<Message>('messages', (a, p) => a.messages(p));

/** A list query narrowed to one item; `missing` when the list loaded but the id is not in it. */
export function useItem<T extends { id: string }>(q: { data?: { items: T[] }; error: unknown; isPending: boolean; refetch: () => unknown; fetchStatus?: string }, id: string | undefined) {
  const item = q.data?.items.find((x) => x.id === id);
  return { ...q, data: item, missing: q.data !== undefined && !item };
}

export function useContact() {
  const pid = usePid();
  const papi = usePatientApi();
  return useSelGate(useQuery({ queryKey: ['portal', pid, 'contact'], queryFn: () => papi.contact(pid!), enabled: !!pid, retry: false }));
}

function useInvalidate() {
  const qc = useQueryClient();
  const pid = usePid();
  return (k: string) => qc.invalidateQueries({ queryKey: ['portal', pid, k] });
}

/** The facility a portal request goes to: the patient's most recent visit, else the login's first facility. */
export function useRequestFacility(): string | null {
  const { user } = useApp();
  const q = useAppointments();
  const latest = [...(q.data?.items ?? [])].sort((x, y) => y.startsAt.localeCompare(x.startsAt)).find((x) => x.facilityId);
  return latest?.facilityId ?? user?.facilityIds?.find((f) => f !== '*') ?? null;
}
export function useVisitTypes() {
  const pid = usePid(); const papi = usePatientApi();
  return useSelGate(useQuery({ queryKey: ['portal', pid, 'visitTypes'], queryFn: () => papi.visitTypes(pid!), enabled: !!pid, staleTime: 3600_000 }));
}
/** Visit-type display name in the app language (catalogue from the server), falling back to the humanised code. */
export function useVisitTypeName() {
  const { lang } = useI18n();
  const q = useVisitTypes();
  return (a: Appointment) => {
    const v = q.data?.find((x) => x.code === a.visitTypeCode);
    return v ? (lang === 'fr' ? v.nameFr || v.nameEn : v.nameEn || v.nameFr) : a.visitType;
  };
}
/** Records the patient's read receipt once, then refreshes the list so the "New" chip clears. */
export function useMarkSeen(kind: 'lab' | 'imaging') {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (id: string) => papi.markSeen(pid!, kind, id), onSuccess: () => inv(kind === 'lab' ? 'labResults' : 'imagingResults') });
}
export function useRequestAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { facilityId: string; visitTypeCode: string; preferredDate: string; period: string; minutes?: number | null; reason?: string }) => papi.requestAppointment(pid!, b), onSuccess: () => inv('appointments') });
}
export function useCancelAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (v: { appt: Appointment; reason: string }) => papi.cancelAppointment(pid!, v.appt, v.reason), onSettled: () => inv('appointments') });
}
export function useRescheduleAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (v: { appt: Appointment; preferredDate: string; reason: string }) => papi.rescheduleAppointment(pid!, v.appt, { preferredDate: v.preferredDate, reason: v.reason }), onSettled: () => inv('appointments') });
}
export const useImaging = () => useList<ImagingResult>('imagingResults', (a, p) => a.imagingResults(p));

/** Invoice detail (adds lines[]); shows the list row at once and falls back to it if the detail call fails. */
export function useInvoice(id: string | undefined) {
  const pid = usePid(); const papi = usePatientApi();
  const list = useInvoices();
  const row = list.data?.items.find((x) => x.id === id);
  const q = useSelGate(useQuery({ queryKey: ['portal', pid, 'invoices', id], queryFn: () => papi.invoice(pid!, id!), enabled: !!pid && !!id, placeholderData: row, retry: false }));
  const data = q.data ?? row;
  return { data, error: data ? null : q.error ?? list.error, isPending: !data && ((q.isPending && q.fetchStatus !== 'idle') || list.isPending), /* idle = no id or pid: never loads */ refetch: () => { list.refetch(); return q.refetch(); }, missing: list.data !== undefined && !row };
}

export function useSendMessage() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { subject: string; body: string; items?: { type: string; id: string }[] }) => papi.sendMessage(pid!, b), onSuccess: () => inv('messages') });
}
export function useMarkRead() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (id: string) => papi.markRead(pid!, id), onSuccess: () => inv('messages') });
}
export function useUpdateContact() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: Contact) => papi.updateContact(pid!, b), onSettled: () => inv('contact') });
}
/**
 * Mobile money: POST starts a 'pending' collection; the payment exists only after the provider confirms (server callback).
 * `status` reads the patient's own collection (RC …/invoices/{id}/mobile-money-payments/{cid}); on a terminal state the invoices refresh.
 */
export function usePay() {
  const papi = usePatientApi(); const pid = usePid(); const qc = useQueryClient();
  return {
    start: useMutation({ mutationFn: (b: { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string }) => papi.pay(pid!, b) }),
    status: async (invoiceId: string, collectionId: string): Promise<'pending' | 'paid' | 'failed'> => {
      const c = await papi.paymentStatus(pid!, invoiceId, collectionId);
      const st = String(c.status).toLowerCase();
      const out = st === 'successful' || st === 'succeeded' ? 'paid' : st === 'failed' ? 'failed' : 'pending';
      if (out !== 'pending') qc.invalidateQueries({ queryKey: ['portal', pid, 'invoices'] });
      return out;
    },
  };
}
