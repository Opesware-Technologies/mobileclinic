import { describeClient, type Row } from './apiHarness';
import { createGovernanceApi } from '../api/governanceApi';

type A = ReturnType<typeof createGovernanceApi>;
const B = '/api/v1/governance';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listForms', call: (a) => a.listForms({ status: 'published' }), method: 'GET', path: `${B}/forms?status=published`, idem: false },
  { name: 'createForm', call: (a) => a.createForm(body), method: 'POST', path: `${B}/forms`, idem: true, body: { x: 1 } },
  { name: 'getForm', call: (a) => a.getForm('f1'), method: 'GET', path: `${B}/forms/f1`, idem: false },
  { name: 'listFormVersions', call: (a) => a.listFormVersions('f1'), method: 'GET', path: `${B}/forms/f1/versions`, idem: false },
  { name: 'reviseForm', call: (a) => a.reviseForm('f1', body), method: 'POST', path: `${B}/forms/f1/versions`, idem: false, body: { x: 1 } },
  { name: 'listFormSubmissions', call: (a) => a.listFormSubmissions('f1', { patientId: 'p' }), method: 'GET', path: `${B}/forms/f1/submissions?patientId=p`, idem: false },
  { name: 'submitForm', call: (a) => a.submitForm('f1', body), method: 'POST', path: `${B}/forms/f1/submissions`, idem: true, body: { x: 1 } },
  { name: 'getFormSubmission', call: (a) => a.getFormSubmission('s1'), method: 'GET', path: `${B}/form-submissions/s1`, idem: false },
  { name: 'listTerminologyConcepts', call: (a) => a.listTerminologyConcepts({ domain: 'd', system: 's', q: 'x' }), method: 'GET', path: `${B}/terminology-concepts?domain=d&system=s&q=x`, idem: false },
  { name: 'addTerminologyConcept', call: (a) => a.addTerminologyConcept(body), method: 'POST', path: `${B}/terminology-concepts`, idem: true, body: { x: 1 } },
  { name: 'getTerminologyConcept', call: (a) => a.getTerminologyConcept('t1'), method: 'GET', path: `${B}/terminology-concepts/t1`, idem: false },
  { name: 'listWorkflowRules', call: (a) => a.listWorkflowRules({ enabled: true }), method: 'GET', path: `${B}/workflow-rules?enabled=true`, idem: false },
  { name: 'registerWorkflowRule', call: (a) => a.registerWorkflowRule(body), method: 'POST', path: `${B}/workflow-rules`, idem: true, body: { x: 1 } },
  { name: 'getWorkflowRule', call: (a) => a.getWorkflowRule('w1'), method: 'GET', path: `${B}/workflow-rules/w1`, idem: false },
  { name: 'toggleWorkflowRule', call: (a) => a.toggleWorkflowRule('w1'), method: 'POST', path: `${B}/workflow-rules/w1/toggle`, idem: false },
  { name: 'listChangeRequests', call: (a) => a.listChangeRequests({ status: 'logged' }), method: 'GET', path: `${B}/change-requests?status=logged`, idem: false },
  { name: 'logChangeRequest', call: (a) => a.logChangeRequest(body), method: 'POST', path: `${B}/change-requests`, idem: true, body: { x: 1 } },
  { name: 'getChangeRequest', call: (a) => a.getChangeRequest('c1'), method: 'GET', path: `${B}/change-requests/c1`, idem: false },
  { name: 'transitionChangeRequest', call: (a) => a.transitionChangeRequest('c1', body), method: 'POST', path: `${B}/change-requests/c1/transitions`, idem: false, body: { x: 1 } },
  { name: 'listAuditLogEntries', call: (a) => a.listAuditLogEntries({ limit: 20 }), method: 'GET', path: `${B}/audit-log-entries?limit=20`, idem: false },
  { name: 'getAuditLogEntry', call: (a) => a.getAuditLogEntry('e1'), method: 'GET', path: `${B}/audit-log-entries/e1`, idem: false },
  { name: 'verifyAuditChain', call: (a) => a.verifyAuditChain(), method: 'POST', path: `${B}/audit-log-entries/verifications`, idem: false },
  { name: 'listPlatformAuditEntries', call: (a) => a.listPlatformAuditEntries({ limit: 5 }), method: 'GET', path: `${B}/platform-audit-entries?limit=5`, idem: false },
  { name: 'getPlatformAuditEntry', call: (a) => a.getPlatformAuditEntry('p1'), method: 'GET', path: `${B}/platform-audit-entries/p1`, idem: false },
  { name: 'verifyPlatformAuditChain', call: (a) => a.verifyPlatformAuditChain(), method: 'POST', path: `${B}/platform-audit-entries/verifications`, idem: false },
];
describeClient('governance', (c) => createGovernanceApi(c), rows, { idemRetry: (a, k) => a.createForm(body, k) });
