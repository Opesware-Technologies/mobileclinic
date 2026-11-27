/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for appointments (scheduling), the patient queue and referrals (/api/v1/outpatient-clinical, flag api.outpatient_clinical).
 * The contract types these bodies as open objects (G1Flow*), so the fields the contract DESCRIBES are typed here by hand and every other
 * field is passed through untouched. Capacity, wait targets and overbooking limits are decided by the server (UNSET = not configured).
 */
import { useEffect, useState } from 'react';
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, toProblemInfo } from './apiCommon';
import { useModuleApi } from './moduleSource';

export type AppointmentStatus = 'requested' | 'confirmed' | 'checked_in' | 'no_show' | 'cancelled' | 'rescheduled';
export interface Appointment {
  id: string; patientId?: string; providerId?: string | null; roomId?: string | null; visitTypeCode?: string | null; facilityId?: string;
  status: AppointmentStatus | string; startsAt?: string; endsAt?: string; channel?: string; version?: number; [k: string]: unknown;
}
export interface AppointmentBooking { facilityId: string; patientId: string; visitTypeCode: string; providerId?: string; roomId?: string; startsAt: string; endsAt: string; channel: 'desk' | 'phone' | 'portal' }
export type AppointmentAction = 'confirm' | 'check_in' | 'no_show' | 'cancel';

export type TicketStatus = string;
export interface QueueTicket { id: string; label?: string; token?: string; patientId?: string; servicePointCode?: string; status: TicketStatus; waitMinutes?: number | null; targetState?: 'UNSET' | 'WITHIN' | 'EXCEEDED' | string; version?: number; [k: string]: unknown }
export type TicketAction = 'call' | 'serve' | 'route' | 'exit';
/** A visit-type or service-point catalogue entry. The server answers a PLAIN ARRAY of these (not { items }). */
export interface CatalogueCode { code: string; nameEn?: string | null; nameFr?: string | null; active?: boolean; [k: string]: unknown }
export type VisitType = CatalogueCode;
export type ServicePoint = CatalogueCode;

export type ReferralWorkflowStatus = 'requested' | 'accepted' | 'declined' | 'cancelled' | 'completed';
export interface Referral { id: string; patientId?: string; status?: string; workflowStatus: ReferralWorkflowStatus | string; priority?: string; reason?: string; recipientName?: string | null; directoryId?: string | null; version?: number; [k: string]: unknown }
export interface ReferralRequest { patientId: string; reason: string; directoryId?: string; recipientName?: string; priority?: 'routine' | 'urgent' | 'asap' | 'stat' }
export type ReferralAction = 'accept' | 'complete';

interface Items<T> { items: T[]; nextCursor?: string | null }

export function createSchedulingApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  const ifm = <T>(path: string, body: unknown, version: number) => client.call<T>('POST', `/api/v1/outpatient-clinical${path}`, body, { 'If-Match': String(version) });
  return {
    listAppointments: (o: ListOptions & { patientId?: string; status?: string; from?: string; to?: string; facilityId?: string } = {}) => m.get<Items<Appointment>>('/scheduling/appointments', o),
    bookAppointment: (b: AppointmentBooking, key?: string) => m.create<Appointment>('/scheduling/appointments', b, key),
    transitionAppointment: (id: string, action: AppointmentAction, version: number, reason?: string) => ifm<Appointment>(`/scheduling/appointments/${enc(id)}/transitions`, { action, ...(reason ? { reason } : {}) }, version),
    rescheduleAppointment: (id: string, b: { startsAt: string; endsAt: string; providerId?: string; roomId?: string }, version: number) => ifm<Appointment>(`/scheduling/appointments/${enc(id)}/reschedule`, b, version),
    listVisitTypes: () => m.get<VisitType[]>('/scheduling/visit-types'),
    listTickets: (o: ListOptions & { facilityId?: string; servicePointCode?: string; status?: string; patientId?: string } = {}) => m.get<Items<QueueTicket>>('/patient-queue/tickets', o),
    checkIn: (b: { facilityId: string; patientId: string; servicePointCode: string; appointmentId?: string }, key?: string) => m.create<QueueTicket>('/patient-queue/tickets', b, key),
    transitionTicket: (id: string, b: { action: TicketAction; servicePointCode?: string; reason?: string }, version: number) => ifm<QueueTicket>(`/patient-queue/tickets/${enc(id)}/transitions`, b, version),
    listServicePoints: () => m.get<ServicePoint[]>('/patient-queue/service-points'),
    queueSummary: () => m.get<Items<Record<string, unknown>>>('/patient-queue/tickets/summary'),
    listReferrals: (o: ListOptions & { patientId?: string; workflowStatus?: string } = {}) => m.get<Items<Referral>>('/referrals', o),
    createReferral: (b: ReferralRequest, key?: string) => m.create<Referral>('/referrals', b, key),
    transitionReferral: (id: string, action: ReferralAction, version: number) => ifm<Referral>(`/referrals/${enc(id)}/${action}`, undefined, version),
  };
}
export type SchedulingApi = ReturnType<typeof createSchedulingApi>;

/**
 * Staff directory for assigning work (follow-ups, consult requests, messages): GET /api/v1/workforce/staff-profiles (colleague cards in the
 * caller's facility scope, every staff login role) and GET /staff-profiles/me (the signed-in user's own card, with the licence number when HR
 * recorded one). Flag api.workforce. The admin/HR-only staff-employees list is NOT used here.
 */
export type StaffCard = components['schemas']['StaffProfile'];
export function createStaffDirectoryApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/workforce');
  return {
    listStaffCards: (o: { q?: string; limit?: number } = {}) => m.get<{ items: StaffCard[] }>('/staff-profiles', o),
    myStaffCard: () => m.get<StaffCard>('/staff-profiles/me'),
  };
}
export type StaffDirectoryApi = ReturnType<typeof createStaffDirectoryApi>;

export interface StaffDirectory {
  /** null = workforce API off (device mode): the caller offers only the signed-in user. */
  staff: StaffCard[] | null;
  /** The signed-in user's own staff card (licence number etc.), null when unknown. */
  me: StaffCard | null;
  loadError: string | null;
}

/** Colleague cards + the signed-in user's own card, from the server when api.workforce is ON; nothing is invented when it is OFF. */
export function useStaffDirectory(): StaffDirectory {
  const api = useModuleApi('workforce', createStaffDirectoryApi);
  const [staff, setStaff] = useState<StaffCard[] | null>(null);
  const [me, setMe] = useState<StaffCard | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  useEffect(() => {
    if (!api) { setStaff(null); setMe(null); setLoadError(null); return; }
    let live = true;
    api.listStaffCards({ limit: 200 }).then(
      (r) => { if (live) { setStaff(r.items ?? []); setLoadError(null); } },
      (e) => { if (live) { setStaff([]); setLoadError(toProblemInfo(e).message); } },
    );
    api.myStaffCard().then((r) => { if (live) setMe(r); }, () => { if (live) setMe(null); });
    return () => { live = false; };
  }, [api]);
  return { staff, me, loadError };
}

/** Assignable names: the signed-in user first, then the colleagues the server lists (deduplicated). Never a fixed demo list. */
export function staffNames(signedInName: string | null | undefined, dir: StaffDirectory): string[] {
  const out: string[] = [];
  const add = (n: string | null | undefined) => { const v = (n ?? '').trim(); if (v && !out.includes(v)) out.push(v); };
  add(signedInName);
  add(dir.me?.fullName);
  (dir.staff ?? []).forEach((s) => add(s.fullName));
  return out;
}
