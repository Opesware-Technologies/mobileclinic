/**
 * Patient queries. All reads go through the shared persisted QueryClient (networkMode offlineFirst, 24 h cache), so
 * every list and the details derived from it stay readable offline. Details are looked up from the list cache.
 */
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, useContext, useMemo, useState, type ReactNode } from 'react';
import { useApp } from '../AppProvider';
import { usePortalPatients } from '../ui/portal';
import type { PortalPatient } from '../api/types';
import { createPatientApi, type PatientApi } from './api';
import type { Appointment, Contact, Invoice, LabResult, Message, MoMoProvider, PortalDocument, Prescription } from './types';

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

function useList<T>(k: string, fn: (api: PatientApi, pid: string) => Promise<{ items: T[] }>) {
  const pid = usePid();
  const papi = usePatientApi();
  return useQuery({ queryKey: ['portal', pid, k], queryFn: () => fn(papi, pid!), enabled: !!pid });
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
  return useQuery({ queryKey: ['portal', pid, 'contact'], queryFn: () => papi.contact(pid!), enabled: !!pid, retry: false });
}

function useInvalidate() {
  const qc = useQueryClient();
  const pid = usePid();
  return (k: string) => qc.invalidateQueries({ queryKey: ['portal', pid, k] });
}

export function useRequestAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { preferredDate: string; period: string; visitType: string; reason: string }) => papi.requestAppointment(pid!, b), onSuccess: () => inv('appointments') });
}
export function useCancelAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (v: { id: string; reason: string }) => papi.cancelAppointment(pid!, v.id, v.reason), onSuccess: () => inv('appointments') });
}
export function useRescheduleAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (v: { id: string; preferredDate: string; reason: string }) => papi.rescheduleAppointment(pid!, v.id, { preferredDate: v.preferredDate, reason: v.reason }), onSuccess: () => inv('appointments') });
}
export function useSendMessage() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { subject: string; body: string }) => papi.sendMessage(pid!, b), onSuccess: () => inv('messages') });
}
export function useUpdateContact() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: Contact) => papi.updateContact(pid!, b), onSuccess: () => inv('contact') });
}
export function usePay() {
  const papi = usePatientApi(); const inv = useInvalidate();
  return {
    start: useMutation({ mutationFn: (b: { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string }) => papi.pay(b) }),
    refresh: (id: string) => papi.collection(id).then((c) => { if (c.status !== 'pending') inv('invoices'); return c; }),
  };
}
