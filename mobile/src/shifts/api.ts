/**
 * "My shifts": staff self-service on the roster (workforce module, flag api.workforce). Every staff role, own records only; approvals admin | hr_payroll.
 * Writes carry an Idempotency-Key; transitions an If-Match version.
 */
import { newIdempotencyKey, type ApiClient } from '../api/client';

const e = encodeURIComponent;
const B = '/api/v1/workforce';
export const shiftPaths = {
  myShifts: `${B}/my-shifts`,
  today: `${B}/my-shifts/today`,
  hours: `${B}/my-shifts/hours`,
  shift: (id: string) => `${B}/my-shifts/${e(id)}`,
  clockIn: (id: string) => `${B}/my-shifts/${e(id)}/clock-in`,
  clockOut: (id: string) => `${B}/my-shifts/${e(id)}/clock-out`,
  swapOptions: (id: string) => `${B}/my-shifts/${e(id)}/swap-options`,
  swapRequests: (id: string) => `${B}/my-shifts/${e(id)}/swap-requests`,
  swaps: `${B}/shift-swaps`,
  swapAction: (id: string, a: SwapAction) => `${B}/shift-swaps/${e(id)}/${a}`,
  myTimeOff: `${B}/my-time-off`,
  cancelTimeOff: (id: string) => `${B}/my-time-off/${e(id)}/cancellation`,
  myUnavailability: `${B}/my-unavailability`,
  withdrawUnavailability: (id: string) => `${B}/my-unavailability/${e(id)}/withdrawal`,
  config: `${B}/shift-self-service-config`,
} as const;

export type ShiftStatus = 'scheduled' | 'active' | 'completed' | 'absent' | 'reassigned';
export interface MyShift { id: string; facilityId: string | null; startTime: string; endTime: string; role: string; assignedArea: string; status: ShiftStatus; version: number }
export interface Attendance { clockInDeviceAt: string | null; clockInServerAt: string | null; clockOutDeviceAt: string | null; clockOutServerAt: string | null }
export interface Flags { late: boolean | null; lateMinutes: number | null; earlyLeave: boolean | null; earlyLeaveMinutes: number | null }
export interface MyShiftDetail { shift: MyShift; attendance: Attendance | null; flags: Flags; colleagues: string[]; clockEnabled: boolean; canClockIn: boolean; canClockOut: boolean }
export interface Hours { from: string; to: string; scheduledMinutes: number; workedMinutes: number; shiftCount: number }
export interface SwapOptions { colleagues: { userId: string; name: string; shifts: { id: string; startTime: string; endTime: string; assignedArea: string }[] }[] }
export type SwapStatus = 'pending_colleague' | 'pending_approval' | 'approved' | 'rejected' | 'declined' | 'cancelled';
export type SwapAction = 'acceptance' | 'declination' | 'cancellation' | 'approval' | 'rejection';
export interface ShiftSwap {
  id: string; facilityId: string | null; kind: 'swap' | 'cover'; requesterShiftId: string; requesterName: string; targetUserName: string; targetShiftId: string | null;
  reason: string | null; status: SwapStatus; respondedAt: string | null; decidedAt: string | null; decisionNote: string | null; createdAt: string; version: number;
}
export interface TimeOff { id: string; requesterName: string | null; startDate: string; endDate: string; reason: string | null; status: 'pending' | 'approved' | 'rejected' | 'cancelled'; decisionNote: string | null; createdAt: string; version: number }
export interface Unavailable { id: string; day: string; note: string | null; status: 'active' | 'withdrawn'; version: number }
export interface ShiftConfig { clockEnabled: boolean; lateGraceMinutes: number | null; earlyLeaveGraceMinutes: number | null; reminderLeadMinutes: number | null; version: number }
type Page<T> = { items: T[]; nextCursor: string | null };

export function shiftEndpoints(c: ApiClient, key: () => string = newIdempotencyKey) {
  return {
    myShifts: (q: { when: 'upcoming' | 'past' | 'range'; from?: string; to?: string; cursor?: string }) =>
      c.get<Page<MyShift>>(shiftPaths.myShifts, { when: q.when, from: q.from, to: q.to, cursor: q.cursor, limit: q.when === 'range' ? 200 : 30 }),
    today: (from: string, to: string) => c.get<{ shift: MyShiftDetail | null }>(shiftPaths.today, { from, to }),
    hours: (from: string, to: string) => c.get<Hours>(shiftPaths.hours, { from, to }),
    shift: (id: string) => c.get<MyShiftDetail>(shiftPaths.shift(id)),
    clockIn: (s: MyShift) => c.request<MyShiftDetail>('POST', shiftPaths.clockIn(s.id), { body: { deviceTime: new Date().toISOString() }, ifMatch: s.version, idempotencyKey: key() }),
    clockOut: (s: MyShift) => c.request<MyShiftDetail>('POST', shiftPaths.clockOut(s.id), { body: { deviceTime: new Date().toISOString() }, ifMatch: s.version, idempotencyKey: key() }),
    swapOptions: (id: string) => c.get<SwapOptions>(shiftPaths.swapOptions(id)),
    requestSwap: (id: string, body: { kind: 'swap' | 'cover'; targetUserId: string; targetShiftId?: string | null; reason?: string | null }) =>
      c.request<ShiftSwap>('POST', shiftPaths.swapRequests(id), { body, idempotencyKey: key() }),
    swaps: (box: 'mine' | 'incoming' | 'approvals') => c.get<Page<ShiftSwap>>(shiftPaths.swaps, { box, limit: 50 }),
    swapAction: (s: ShiftSwap, a: SwapAction, note?: string) =>
      c.request<ShiftSwap>('POST', shiftPaths.swapAction(s.id, a), { body: a === 'approval' || a === 'rejection' ? { note: note ?? null } : undefined, ifMatch: s.version, idempotencyKey: key() }),
    myTimeOff: () => c.get<Page<TimeOff>>(shiftPaths.myTimeOff, { limit: 50 }),
    requestTimeOff: (body: { startDate: string; endDate: string; reason?: string | null }) => c.request<TimeOff>('POST', shiftPaths.myTimeOff, { body, idempotencyKey: key() }),
    cancelTimeOff: (t: TimeOff) => c.request<TimeOff>('POST', shiftPaths.cancelTimeOff(t.id), { ifMatch: t.version, idempotencyKey: key() }),
    myUnavailability: (from: string, to: string) => c.get<{ items: Unavailable[] }>(shiftPaths.myUnavailability, { from, to }),
    markUnavailable: (day: string, note?: string | null) => c.request<Unavailable>('POST', shiftPaths.myUnavailability, { body: { day, note: note ?? null }, idempotencyKey: key() }),
    withdrawUnavailable: (u: Unavailable) => c.request<Unavailable>('POST', shiftPaths.withdrawUnavailability(u.id), { ifMatch: u.version, idempotencyKey: key() }),
    config: () => c.get<ShiftConfig>(shiftPaths.config),
  };
}
export type ShiftEndpoints = ReturnType<typeof shiftEndpoints>;
