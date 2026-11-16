/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for appointments (scheduling), the patient queue and referrals (/api/v1/outpatient-clinical, flag api.outpatient_clinical).
 * The contract types these bodies as open objects (G1Flow*), so the fields the contract DESCRIBES are typed here by hand and every other
 * field is passed through untouched. Capacity, wait targets and overbooking limits are decided by the server (UNSET = not configured).
 */
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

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
export interface ServicePoint { code: string; name?: string; [k: string]: unknown }

export type ReferralStatus = 'created' | 'sent' | 'accepted' | 'seen' | 'counter_referred' | 'closed';
export interface Referral { id: string; patientId?: string; status: ReferralStatus | string; careLevel?: string; reasonText?: string; destinationFacilityName?: string | null; version?: number; [k: string]: unknown }
export interface ReferralRequest { patientId: string; externalPhysicianId?: string; destinationFacilityName?: string; careLevel: string; reasonText: string; transportRequired: boolean; transportDetails?: string }
export type ReferralAction = 'send' | 'accept' | 'seen' | 'close';

interface Items<T> { items: T[]; nextCursor?: string | null }

export function createSchedulingApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  const ifm = <T>(path: string, body: unknown, version: number) => client.call<T>('POST', `/api/v1/outpatient-clinical${path}`, body, { 'If-Match': String(version) });
  return {
    listAppointments: (o: ListOptions & { patientId?: string; status?: string; from?: string; to?: string; facilityId?: string } = {}) => m.get<Items<Appointment>>('/scheduling/appointments', o),
    bookAppointment: (b: AppointmentBooking, key?: string) => m.create<Appointment>('/scheduling/appointments', b, key),
    transitionAppointment: (id: string, action: AppointmentAction, version: number, reason?: string) => ifm<Appointment>(`/scheduling/appointments/${enc(id)}/transitions`, { action, ...(reason ? { reason } : {}) }, version),
    rescheduleAppointment: (id: string, b: { startsAt: string; endsAt: string; providerId?: string; roomId?: string }, version: number) => ifm<Appointment>(`/scheduling/appointments/${enc(id)}/reschedule`, b, version),
    listVisitTypes: () => m.get<Items<{ code: string; name?: string }>>('/scheduling/visit-types'),
    listTickets: (o: ListOptions & { facilityId?: string; servicePointCode?: string; status?: string; patientId?: string } = {}) => m.get<Items<QueueTicket>>('/patient-queue/tickets', o),
    checkIn: (b: { facilityId: string; patientId: string; servicePointCode: string; appointmentId?: string }, key?: string) => m.create<QueueTicket>('/patient-queue/tickets', b, key),
    transitionTicket: (id: string, b: { action: TicketAction; servicePointCode?: string; reason?: string }, version: number) => ifm<QueueTicket>(`/patient-queue/tickets/${enc(id)}/transitions`, b, version),
    listServicePoints: () => m.get<Items<ServicePoint>>('/patient-queue/service-points'),
    queueSummary: () => m.get<Items<Record<string, unknown>>>('/patient-queue/tickets/summary'),
    listReferrals: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<Items<Referral>>('/referrals', o),
    referralWorklist: (limit = 50) => m.get<Items<Referral>>('/referrals/worklist', { limit }),
    createReferral: (b: ReferralRequest, key?: string) => m.create<Referral>('/referrals', b, key),
    transitionReferral: (id: string, action: ReferralAction, version: number, note?: string) => ifm<Referral>(`/referrals/${enc(id)}/transitions`, { action, ...(note ? { note } : {}) }, version),
  };
}
export type SchedulingApi = ReturnType<typeof createSchedulingApi>;
