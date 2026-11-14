import { describeClient, type Row } from './apiHarness';
import { createSpecialtiesApi } from '../api/specialtiesApi';

type A = ReturnType<typeof createSpecialtiesApi>;
const B = '/api/v1/specialties';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listPregnancyRecords', call: (a) => a.listPregnancyRecords({ patientId: 'p', status: 'active' }), method: 'GET', path: `${B}/pregnancy-records?patientId=p&status=active`, idem: false },
  { name: 'createPregnancyRecord', call: (a) => a.createPregnancyRecord(body), method: 'POST', path: `${B}/pregnancy-records`, idem: true, body: { x: 1 } },
  { name: 'getPregnancyRecord', call: (a) => a.getPregnancyRecord('r1'), method: 'GET', path: `${B}/pregnancy-records/r1`, idem: false },
  { name: 'listHivProgramRecords', call: (a) => a.listHivProgramRecords({ patientId: 'p' }), method: 'GET', path: `${B}/hiv-program-records?patientId=p`, idem: false },
  { name: 'createHivProgramRecord', call: (a) => a.createHivProgramRecord(body), method: 'POST', path: `${B}/hiv-program-records`, idem: true, body: { x: 1 } },
  { name: 'getHivProgramRecord', call: (a) => a.getHivProgramRecord('h1'), method: 'GET', path: `${B}/hiv-program-records/h1`, idem: false },
];
describeClient('specialties', (c) => createSpecialtiesApi(c), rows, { idemRetry: (a, k) => a.createPregnancyRecord(body, k) });
