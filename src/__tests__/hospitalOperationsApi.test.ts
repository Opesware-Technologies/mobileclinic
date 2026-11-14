import { describeClient, type Row } from './apiHarness';
import { createHospitalOperationsApi } from '../api/hospitalOperationsApi';

type A = ReturnType<typeof createHospitalOperationsApi>;
const B = '/api/v1/hospital-operations';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listHospitalResources', call: (a) => a.listHospitalResources({ category: 'room', status: 'available' }), method: 'GET', path: `${B}/resources?category=room&status=available`, idem: false },
  { name: 'createHospitalResource', call: (a) => a.createHospitalResource(body), method: 'POST', path: `${B}/resources`, idem: true, body: { x: 1 } },
  { name: 'getHospitalResource', call: (a) => a.getHospitalResource('r1'), method: 'GET', path: `${B}/resources/r1`, idem: false },
  { name: 'updateHospitalResource', call: (a) => a.updateHospitalResource('r1', body), method: 'PUT', path: `${B}/resources/r1`, idem: false, body: { x: 1 } },
  { name: 'listResourceBookings', call: (a) => a.listResourceBookings({ resourceId: 'r1', from: '2026-11-01T00:00:00Z' }), method: 'GET', path: `${B}/bookings?resourceId=r1&from=2026-11-01T00%3A00%3A00Z`, idem: false },
  { name: 'bookResource', call: (a) => a.bookResource(body), method: 'POST', path: `${B}/bookings`, idem: true, body: { x: 1 } },
  { name: 'getResourceBooking', call: (a) => a.getResourceBooking('b1'), method: 'GET', path: `${B}/bookings/b1`, idem: false },
  { name: 'cancelResourceBooking', call: (a) => a.cancelResourceBooking('b1', body), method: 'POST', path: `${B}/bookings/b1/cancel`, idem: false, body: { x: 1 } },
];
describeClient('hospital operations', (c) => createHospitalOperationsApi(c), rows, { idemRetry: (a, k) => a.bookResource(body, k) });
