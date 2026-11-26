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
  { name: 'transferAdmission', call: (a) => a.transferAdmission('a1', { toBedId: 'b2', reason: 'isolation' }, 4, 'k-transfer-1'), method: 'POST', path: `${B}/admissions/a1/transfer`, idem: true, ifMatch: '4', body: { toBedId: 'b2', reason: 'isolation' } },
  { name: 'listTransfers', call: (a) => a.listTransfers('a1'), method: 'GET', path: `${B}/admissions/a1/transfers`, idem: false },
  { name: 'evaluateNews2', call: (a) => a.evaluateNews2(body), method: 'POST', path: `${B}/news2/evaluations`, idem: false, body: { x: 1 } },
  { name: 'listNursingForms', call: (a) => a.listNursingForms({ kind: 'intake_output_chart', patientId: 'p1' }), method: 'GET', path: `${B}/nursing/form-records?kind=intake_output_chart&patientId=p1`, idem: false },
  { name: 'createNursingForm', call: (a) => a.createNursingForm(body), method: 'POST', path: `${B}/nursing/form-records`, idem: true, body: { x: 1 } },
  { name: 'updateNursingForm', call: (a) => a.updateNursingForm('r1', body, 3), method: 'PUT', path: `${B}/nursing/form-records/r1`, idem: false, ifMatch: '3', body: { x: 1 } },
];
describeClient('inpatient', (c) => createInpatientApi(c), rows, { idemRetry: (a, k) => a.admitPatient(body, k) });
