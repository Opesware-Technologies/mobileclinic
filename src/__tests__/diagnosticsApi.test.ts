import { describeClient, type Row } from './apiHarness';
import { createDiagnosticsApi } from '../api/diagnosticsApi';

type A = ReturnType<typeof createDiagnosticsApi>;
const B = '/api/v1/diagnostics';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listLabOrders', call: (a) => a.listLabOrders({ patientId: 'p', status: 'ordered', urgency: 'stat' }), method: 'GET', path: `${B}/lab-orders?patientId=p&status=ordered&urgency=stat`, idem: false },
  { name: 'orderLabTest', call: (a) => a.orderLabTest(body), method: 'POST', path: `${B}/lab-orders`, idem: true, body: { x: 1 } },
  { name: 'getLabOrder', call: (a) => a.getLabOrder('o1'), method: 'GET', path: `${B}/lab-orders/o1`, idem: false },
  { name: 'updateLabSpecimen', call: (a) => a.updateLabSpecimen('o1', body), method: 'POST', path: `${B}/lab-orders/o1/specimen`, idem: false, body: { x: 1 } },
  { name: 'recordLabResults', call: (a) => a.recordLabResults('o1', body), method: 'POST', path: `${B}/lab-orders/o1/results`, idem: false, body: { x: 1 } },
  { name: 'cancelLabOrder', call: (a) => a.cancelLabOrder('o1', body), method: 'POST', path: `${B}/lab-orders/o1/cancel`, idem: false, body: { x: 1 } },
  { name: 'listRadiologyStudies', call: (a) => a.listRadiologyStudies({ patientId: 'p' }), method: 'GET', path: `${B}/radiology-studies?patientId=p`, idem: false },
  { name: 'orderRadiologyStudy', call: (a) => a.orderRadiologyStudy(body), method: 'POST', path: `${B}/radiology-studies`, idem: true, body: { x: 1 } },
  { name: 'getRadiologyStudy', call: (a) => a.getRadiologyStudy('r1'), method: 'GET', path: `${B}/radiology-studies/r1`, idem: false },
  { name: 'completeRadiologyStudy', call: (a) => a.completeRadiologyStudy('r1', body), method: 'POST', path: `${B}/radiology-studies/r1/complete`, idem: false, body: { x: 1 } },
];
describeClient('diagnostics', (c) => createDiagnosticsApi(c), rows, { idemRetry: (a, k) => a.orderLabTest(body, k) });
