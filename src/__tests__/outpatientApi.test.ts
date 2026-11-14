import { describeClient, type Row } from './apiHarness';
import { createOutpatientApi } from '../api/outpatientApi';

type A = ReturnType<typeof createOutpatientApi>;
const B = '/api/v1/outpatient-clinical';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listWaitingPreconsults', call: (a) => a.listWaitingPreconsults({ q: 'a b', limit: 5 }), method: 'GET', path: `${B}/preconsults?q=a%20b&limit=5`, idem: false },
  { name: 'recordTriage', call: (a) => a.recordTriage(body), method: 'POST', path: `${B}/preconsults`, idem: true, body: { x: 1 } },
  { name: 'evaluateClinicalAlerts', call: (a) => a.evaluateClinicalAlerts(body), method: 'POST', path: `${B}/decision-support/alerts`, idem: false, body: { x: 1 } },
  { name: 'listPatientEncounters', call: (a) => a.listPatientEncounters({ patientId: 'p1', cursor: 'c1' }), method: 'GET', path: `${B}/encounters?patientId=p1&cursor=c1`, idem: false },
  { name: 'recordEncounter', call: (a) => a.recordEncounter(body), method: 'POST', path: `${B}/encounters`, idem: true, body: { x: 1 } },
  { name: 'getEncounter', call: (a) => a.getEncounter('e/1'), method: 'GET', path: `${B}/encounters/e%2F1`, idem: false },
  { name: 'listFollowUps', call: (a) => a.listFollowUps({ status: 'pending' }), method: 'GET', path: `${B}/follow-ups?status=pending`, idem: false },
  { name: 'getFollowUp', call: (a) => a.getFollowUp('f1'), method: 'GET', path: `${B}/follow-ups/f1`, idem: false },
  { name: 'updateFollowUpStatus', call: (a) => a.updateFollowUpStatus('f1', body), method: 'POST', path: `${B}/follow-ups/f1/status`, idem: false, body: { x: 1 } },
  { name: 'bulkAssignFollowUps', call: (a) => a.bulkAssignFollowUps(body), method: 'POST', path: `${B}/follow-ups/bulk`, idem: false, body: { x: 1 } },
];
describeClient('outpatient', (c) => createOutpatientApi(c), rows, { idemRetry: (a, k) => a.recordTriage(body, k) });
