import { describeClient, type Row } from './apiHarness';
import { createEmarApi } from '../api/clinicalWiringApi';

type A = ReturnType<typeof createEmarApi>;
const B = '/api/v1/orders-medication/emar';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listAdministrations', call: (a) => a.listAdministrations({ patientId: 'p1', status: 'scheduled', limit: 5 }), method: 'GET', path: `${B}/administrations?patientId=p1&status=scheduled&limit=5`, idem: false },
  { name: 'administer', call: (a) => a.administer('t1', body), method: 'POST', path: `${B}/administrations/t1/administer`, idem: true, body: { x: 1 } },
  { name: 'notGiven', call: (a) => a.notGiven('t1', body), method: 'POST', path: `${B}/administrations/t1/not-given`, idem: true, body: { x: 1 } },
  { name: 'safetyCheck', call: (a) => a.safetyCheck('t1'), method: 'GET', path: `${B}/administrations/t1/safety-check`, idem: false },
  { name: 'witness', call: (a) => a.witness('t1', { witnessUserId: 'u2', pin: '123456' }), method: 'POST', path: `${B}/administrations/t1/witness`, idem: true, body: { witnessUserId: 'u2', pin: '123456' } },
  { name: 'listPrnOrders', call: (a) => a.listPrnOrders('p1'), method: 'GET', path: `${B}/orders?patientId=p1&prn=true&limit=200`, idem: false },
  { name: 'givePrn', call: (a) => a.givePrn('o1', body), method: 'POST', path: `${B}/orders/o1/prn-administrations`, idem: true, body: { x: 1 } },
  { name: 'prnSafetyCheck', call: (a) => a.prnSafetyCheck('o1'), method: 'GET', path: `${B}/orders/o1/safety-check`, idem: false },
  { name: 'prnWitness', call: (a) => a.prnWitness('o1', { witnessUserId: 'u2', pin: '123456' }), method: 'POST', path: `${B}/orders/o1/witness`, idem: true, body: { witnessUserId: 'u2', pin: '123456' } },
  { name: 'setWitnessPin', call: (a) => a.setWitnessPin({ pin: '123456', currentPin: null }), method: 'PUT', path: `${B}/witness-pin`, idem: false, body: { pin: '123456', currentPin: null } },
];
describeClient('emar', (c) => createEmarApi(c), rows, { idemRetry: (a, k) => a.administer('t1', body, k) });
