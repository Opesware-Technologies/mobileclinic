/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for staff self-service on the roster ("My shifts", /api/v1/workforce/my-*). Server rules: flag api.workforce (OFF => 404),
 * every staff login role, own records only. Writes carry an Idempotency-Key; transitions (clock in / out, cancel, withdraw) carry
 * If-Match = the record's version. Clock in / out is refused with 409 when the organisation does not use it.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls, newIdempotencyKey } from './apiCommon';

type S = components['schemas'];
export type MyShift = S['MyShift'];
export type MyShiftPage = S['MyShiftPage'];
export type MyShiftDetail = S['MyShiftDetail'];
export type MyShiftToday = S['MyShiftToday'];
export type MyShiftHours = S['MyShiftHours'];
export type SwapOptions = S['SwapOptions'];
export type ShiftSwapRequestBody = S['ShiftSwapRequestBody'];
export type ShiftSwap = S['ShiftSwap'];
export type TimeOffRequest = S['TimeOffRequest'];
export type TimeOffRequestPage = S['TimeOffRequestPage'];
export type TimeOffRequestBody = S['TimeOffRequestBody'];
export type Unavailability = S['Unavailability'];
export type UnavailabilityList = S['UnavailabilityList'];
export type UnavailabilityBody = S['UnavailabilityBody'];

const B = '/api/v1/workforce';

export function createWorkforceSelfApi(client: Client, now: () => Date = () => new Date()) {
  const m = moduleCalls(client, B);
  const step = <T>(path: string, version: number, key?: string, body?: unknown) =>
    client.call<T>('POST', `${B}${path}`, body, { 'If-Match': String(version), 'Idempotency-Key': key ?? newIdempotencyKey() });
  return {
    listMyShifts: (o: ListOptions & { when?: 'upcoming' | 'past' | 'range'; from?: string; to?: string } = {}) => m.get<MyShiftPage>('/my-shifts', o),
    /** The in-progress or next shift overlapping [from, to) (pass the device's local day). */
    today: (from: string, to: string) => m.get<MyShiftToday>('/my-shifts/today', { from, to }),
    hours: (from: string, to: string) => m.get<MyShiftHours>('/my-shifts/hours', { from, to }),
    getMyShift: (id: string) => m.get<MyShiftDetail>(`/my-shifts/${enc(id)}`),
    clockIn: (s: Pick<MyShift, 'id' | 'version'>, key?: string) => step<MyShiftDetail>(`/my-shifts/${enc(s.id)}/clock-in`, s.version, key, { deviceTime: now().toISOString() }),
    clockOut: (s: Pick<MyShift, 'id' | 'version'>, key?: string) => step<MyShiftDetail>(`/my-shifts/${enc(s.id)}/clock-out`, s.version, key, { deviceTime: now().toISOString() }),
    swapOptions: (id: string) => m.get<SwapOptions>(`/my-shifts/${enc(id)}/swap-options`),
    requestSwap: (id: string, body: ShiftSwapRequestBody, key?: string) => m.create<ShiftSwap>(`/my-shifts/${enc(id)}/swap-requests`, body, key),
    listMyTimeOff: (o: ListOptions = {}) => m.get<TimeOffRequestPage>('/my-time-off', o),
    requestTimeOff: (body: TimeOffRequestBody, key?: string) => m.create<TimeOffRequest>('/my-time-off', body, key),
    cancelTimeOff: (t: Pick<TimeOffRequest, 'id' | 'version'>, key?: string) => step<TimeOffRequest>(`/my-time-off/${enc(t.id)}/cancellation`, t.version, key),
    /** Active unavailable days in [from, to] (YYYY-MM-DD, at most 92 days). */
    listMyUnavailability: (from: string, to: string) => m.get<UnavailabilityList>('/my-unavailability', { from, to }),
    markUnavailable: (body: UnavailabilityBody, key?: string) => m.create<Unavailability>('/my-unavailability', body, key),
    withdrawUnavailable: (u: Pick<Unavailability, 'id' | 'version'>, key?: string) => step<Unavailability>(`/my-unavailability/${enc(u.id)}/withdrawal`, u.version, key),
  };
}
export type WorkforceSelfApi = ReturnType<typeof createWorkforceSelfApi>;
