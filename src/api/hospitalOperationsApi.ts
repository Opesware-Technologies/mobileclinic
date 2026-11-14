/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the hospital_operations module (/api/v1/hospital-operations: resources and bookings). Inventory items are still a
 * generic placeholder in the spec and have no typed client yet. NOT wired into any screen: components keep using the offline store
 * until api.hospital_operations is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type HospitalResource = S['HospitalResource'];
export type HospitalResourcePage = S['HospitalResourcePage'];
export type HospitalResourceRequest = S['HospitalResourceRequest'];
export type HospitalResourceUpdate = S['HospitalResourceUpdate'];
export type ResourceBooking = S['ResourceBooking'];
export type ResourceBookingPage = S['ResourceBookingPage'];
export type ResourceBookingRequest = S['ResourceBookingRequest'];
export type BookingCancelRequest = S['BookingCancelRequest'];

export function createHospitalOperationsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/hospital-operations');
  return {
    listHospitalResources: (o: ListOptions & { category?: string; status?: string } = {}) => m.get<HospitalResourcePage>('/resources', o),
    createHospitalResource: (input: HospitalResourceRequest, key?: string) => m.create<HospitalResource>('/resources', input, key),
    getHospitalResource: (id: string) => m.get<HospitalResource>(`/resources/${enc(id)}`),
    updateHospitalResource: (id: string, input: HospitalResourceUpdate) => m.put<HospitalResource>(`/resources/${enc(id)}`, input),
    listResourceBookings: (o: ListOptions & { resourceId?: string; patientId?: string; status?: string; from?: string; to?: string } = {}) =>
      m.get<ResourceBookingPage>('/bookings', o),
    /** The server rejects overlapping bookings of one resource with 409; surface that to the user, never retry with a different slot silently. */
    bookResource: (input: ResourceBookingRequest, key?: string) => m.create<ResourceBooking>('/bookings', input, key),
    getResourceBooking: (id: string) => m.get<ResourceBooking>(`/bookings/${enc(id)}`),
    cancelResourceBooking: (id: string, input: BookingCancelRequest) => m.post<ResourceBooking>(`/bookings/${enc(id)}/cancel`, input),
  };
}
