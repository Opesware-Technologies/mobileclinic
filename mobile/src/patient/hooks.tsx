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

/** The facility a portal request goes to: the patient's most recent visit, else the login's first facility. */
export function useRequestFacility(): string | null {
  const { user } = useApp();
  const q = useAppointments();
  const latest = [...(q.data?.items ?? [])].sort((x, y) => y.startsAt.localeCompare(x.startsAt)).find((x) => x.facilityId);
  return latest?.facilityId ?? user?.facilityIds?.find((f) => f !== '*') ?? null;
}
export function useRequestAppointment() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { facilityId: string; visitTypeCode: string; preferredDate: string; period: string }) => papi.requestAppointment(pid!, b), onSuccess: () => inv('appointments') });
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
  const q = useQuery({ queryKey: ['portal', pid, 'invoices', id], queryFn: () => papi.invoice(pid!, id!), enabled: !!pid && !!id, placeholderData: row, retry: false });
  const data = q.data ?? row;
  return { data, error: data ? null : q.error ?? list.error, isPending: !data && (q.isPending || list.isPending), refetch: () => { list.refetch(); return q.refetch(); }, missing: list.data !== undefined && !row };
}

export function useSendMessage() {
  const papi = usePatientApi(); const pid = usePid(); const inv = useInvalidate();
  return useMutation({ mutationFn: (b: { subject: string; body: string }) => papi.sendMessage(pid!, b), onSuccess: () => inv('messages') });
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
 * Mobile money: POST starts a 'pending' collection; the payment exists only after the provider confirms (callback on the server).
 * There is no patient route for the collection status, so `check` re-reads the invoice and reports success once its balance drops.
 */
export function usePay() {
  const papi = usePatientApi(); const pid = usePid(); const qc = useQueryClient();
  return {
    start: useMutation({ mutationFn: (b: { invoiceId: string; amount: number; provider: MoMoProvider; payerPhone: string }) => papi.pay(pid!, b) }),
    check: async (invoiceId: string, balanceBefore: number) => {
      const inv = await papi.invoice(pid!, invoiceId).catch(async () => (await papi.invoices(pid!)).items.find((x) => x.id === invoiceId)!);
      const paid = !!inv && inv.balanceDue < balanceBefore;
      if (paid) { qc.invalidateQueries({ queryKey: ['portal', pid, 'invoices'] }); }
      return paid;
    },
  };
}
