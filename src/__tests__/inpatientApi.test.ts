import { describeClient, type Row } from './apiHarness';
import { createInpatientApi } from '../api/inpatientApi';

type A = ReturnType<typeof createInpatientApi>;
const B = '/api/v1/inpatient-acute';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listWards', call: (a) => a.listWards({ limit: 3 }), method: 'GET', path: `${B}/wards?limit=3`, idem: false },
  { name: 'createWard', call: (a) => a.createWard(body), method: 'POST', path: `${B}/wards`, idem: false, body: { x: 1 } },
  { name: 'addBed', call: (a) => a.addBed('w1', body), method: 'POST', path: `${B}/wards/w1/beds`, idem: false, body: { x: 1 } },
  { name: 'listBeds', call: (a) => a.listBeds({ wardId: 'w1', status: 'free' }), method: 'GET', path: `${B}/beds?wardId=w1&status=free`, idem: false },
  { name: 'markBedClean', call: (a) => a.markBedClean('b1'), method: 'POST', path: `${B}/beds/b1/clean`, idem: false },
  { name: 'listAdmissions', call: (a) => a.listAdmissions({ patientId: 'p1' }), method: 'GET', path: `${B}/admissions?patientId=p1`, idem: false },
  { name: 'admitPatient', call: (a) => a.admitPatient(body), method: 'POST', path: `${B}/admissions`, idem: true, body: { x: 1 } },
  { name: 'getAdmission', call: (a) => a.getAdmission('a1'), method: 'GET', path: `${B}/admissions/a1`, idem: false },
  { name: 'dischargePatient', call: (a) => a.dischargePatient('a1', body), method: 'POST', path: `${B}/admissions/a1/discharge`, idem: false, body: { x: 1 } },
  { name: 'listNursingNotes', call: (a) => a.listNursingNotes('a1'), method: 'GET', path: `${B}/admissions/a1/nursing-notes`, idem: false },
  { name: 'addNursingNote', call: (a) => a.addNursingNote('a1', body), method: 'POST', path: `${B}/admissions/a1/nursing-notes`, idem: false, body: { x: 1 } },
];
describeClient('inpatient', (c) => createInpatientApi(c), rows, { idemRetry: (a, k) => a.admitPatient(body, k) });
