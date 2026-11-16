import { describeClient, type Row } from './apiHarness';
import { createQualityIncidentsApi } from '../api/qualityIncidentsApi';
import { createSecureCommsApi } from '../api/secureCommsApi';
import { createInteropPartnersApi } from '../api/interopPartnersApi';

const body = { x: 1 } as never;
const G = '/api/v1/governance';
type Q = ReturnType<typeof createQualityIncidentsApi>;
const q: Row<Q>[] = [
  { name: 'listSeverityLevels', call: (a) => a.listSeverityLevels(), method: 'GET', path: `${G}/quality-severity-levels`, idem: false },
  { name: 'reportIncident', call: (a) => a.reportIncident(body), method: 'POST', path: `${G}/quality-incidents`, idem: true, body: { x: 1 } },
  { name: 'listIncidents', call: (a) => a.listIncidents({ status: 'open', type: 'fall' }), method: 'GET', path: `${G}/quality-incidents?status=open&type=fall`, idem: false },
  { name: 'getIncident', call: (a) => a.getIncident('i1'), method: 'GET', path: `${G}/quality-incidents/i1`, idem: false },
  { name: 'triageIncident', call: (a) => a.triageIncident('i1', 3, body), method: 'POST', path: `${G}/quality-incidents/i1/triage`, idem: false, body: { x: 1 }, ifMatch: '3' },
  { name: 'startInvestigation', call: (a) => a.startInvestigation('i1', 4), method: 'POST', path: `${G}/quality-incidents/i1/investigation`, idem: false, ifMatch: '4' },
  { name: 'getRca', call: (a) => a.getRca('i1'), method: 'GET', path: `${G}/quality-incidents/i1/rca`, idem: false },
  { name: 'saveRca', call: (a) => a.saveRca('i1', body), method: 'PUT', path: `${G}/quality-incidents/i1/rca`, idem: false, body: { x: 1 } },
  { name: 'listCapas', call: (a) => a.listCapas('i1'), method: 'GET', path: `${G}/quality-incidents/i1/capas`, idem: false },
  { name: 'addCapa', call: (a) => a.addCapa('i1', body), method: 'POST', path: `${G}/quality-incidents/i1/capas`, idem: true, body: { x: 1 } },
  { name: 'closeIncident', call: (a) => a.closeIncident('i1', 5, body), method: 'POST', path: `${G}/quality-incidents/i1/closure`, idem: false, body: { x: 1 }, ifMatch: '5' },
  { name: 'shareLessons', call: (a) => a.shareLessons('i1', 6, body), method: 'POST', path: `${G}/quality-incidents/i1/lessons`, idem: false, body: { x: 1 }, ifMatch: '6' },
];
describeClient('quality incidents', (c) => createQualityIncidentsApi(c), q, { idemRetry: (a, k) => a.reportIncident(body, k) });

const S = '/api/v1/patient-engagement/secure-comms';
type C = ReturnType<typeof createSecureCommsApi>;
const c: Row<C>[] = [
  { name: 'listThreads', call: (a) => a.listThreads({ limit: 10 }), method: 'GET', path: `${S}/threads?limit=10`, idem: false },
  { name: 'createThread', call: (a) => a.createThread(body), method: 'POST', path: `${S}/threads`, idem: true, body: { x: 1 } },
  { name: 'getThread', call: (a) => a.getThread('t1'), method: 'GET', path: `${S}/threads/t1`, idem: false },
  { name: 'closeThread', call: (a) => a.closeThread('t1', 2), method: 'POST', path: `${S}/threads/t1/closures`, idem: false, ifMatch: '2' },
  { name: 'listPosts', call: (a) => a.listPosts('t1'), method: 'GET', path: `${S}/threads/t1/messages`, idem: false },
  { name: 'postMessage', call: (a) => a.postMessage('t1', body), method: 'POST', path: `${S}/threads/t1/messages`, idem: true, body: { x: 1 } },
  { name: 'lookupOnCall', call: (a) => a.lookupOnCall({ roleLabel: 'surgeon' }), method: 'GET', path: `${S}/on-call?roleLabel=surgeon`, idem: false },
  { name: 'addOnCall', call: (a) => a.addOnCall(body), method: 'POST', path: `${S}/on-call`, idem: true, body: { x: 1 } },
  { name: 'retireOnCall', call: (a) => a.retireOnCall('o1'), method: 'POST', path: `${S}/on-call/o1/retirements`, idem: false },
  { name: 'listEscalations', call: (a) => a.listEscalations({ acknowledged: false }), method: 'GET', path: `${S}/escalations?acknowledged=false`, idem: false },
  { name: 'recordEscalation', call: (a) => a.recordEscalation(body), method: 'POST', path: `${S}/escalations`, idem: true, body: { x: 1 } },
  { name: 'getEscalation', call: (a) => a.getEscalation('e1'), method: 'GET', path: `${S}/escalations/e1`, idem: false },
  { name: 'acknowledgeEscalation', call: (a) => a.acknowledgeEscalation('e1', 7, body), method: 'POST', path: `${S}/escalations/e1/acknowledgements`, idem: false, body: { x: 1 }, ifMatch: '7' },
];
describeClient('secure comms', (x) => createSecureCommsApi(x), c, { idemRetry: (a, k) => a.createThread(body, k) });

const I = '/api/v1/research-ctms/interop-partners';
type P = ReturnType<typeof createInteropPartnersApi>;
const p: Row<P>[] = [
  { name: 'listPartners', call: (a) => a.listPartners(), method: 'GET', path: I, idem: false },
  { name: 'createPartner', call: (a) => a.createPartner(body), method: 'POST', path: I, idem: true, body: { x: 1 } },
  { name: 'getPartner', call: (a) => a.getPartner('p1'), method: 'GET', path: `${I}/p1`, idem: false },
  { name: 'updatePartner', call: (a) => a.updatePartner('p1', 2, body), method: 'PUT', path: `${I}/p1`, idem: false, body: { x: 1 }, ifMatch: '2' },
  { name: 'fhirDryRun', call: (a) => a.fhirDryRun({ resourceType: 'Bundle' }), method: 'POST', path: `${I}/fhir-dry-run`, idem: false, body: { resourceType: 'Bundle' } },
];
describeClient('interop partners', (x) => createInteropPartnersApi(x), p, { idemRetry: (a, k) => a.createPartner(body, k) });
