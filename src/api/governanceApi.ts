/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the governance module (/api/v1/governance: versioned forms and submissions, terminology, workflow-rule registry,
 * change requests, audit log read). NOT wired into any screen: components keep using the offline store until api.governance is ON
 * for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type Form = S['Form'];
export type FormPage = S['FormPage'];
export type FormRequest = S['FormRequest'];
export type FormVersionList = S['FormVersionList'];
export type FormSubmission = S['FormSubmission'];
export type FormSubmissionPage = S['FormSubmissionPage'];
export type FormSubmissionRequest = S['FormSubmissionRequest'];
export type TerminologyConcept = S['TerminologyConcept'];
export type TerminologyConceptPage = S['TerminologyConceptPage'];
export type TerminologyConceptRequest = S['TerminologyConceptRequest'];
export type WorkflowRule = S['WorkflowRule'];
export type WorkflowRulePage = S['WorkflowRulePage'];
export type WorkflowRuleRequest = S['WorkflowRuleRequest'];
export type ChangeRequest = S['ChangeRequest'];
export type ChangeRequestPage = S['ChangeRequestPage'];
export type ChangeRequestRequest = S['ChangeRequestRequest'];
export type ChangeRequestTransition = S['ChangeRequestTransition'];
export type AuditEntry = S['AuditEntry'];
export type AuditEntryPage = S['AuditEntryPage'];
export type AuditChainVerification = S['AuditChainVerification'];
/** Kept for callers of the earlier generic names. */
export type AuditLogEntry = AuditEntry;
export type AuditLogEntryPage = AuditEntryPage;

export function createGovernanceApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance');
  return {
    listForms: (o: ListOptions & { status?: string } = {}) => m.get<FormPage>('/forms', o),
    createForm: (input: FormRequest, key?: string) => m.create<Form>('/forms', input, key),
    getForm: (id: string) => m.get<Form>(`/forms/${enc(id)}`),
    listFormVersions: (id: string, o: ListOptions = {}) => m.get<FormVersionList>(`/forms/${enc(id)}/versions`, o),
    /** Published versions are immutable; a revision creates a new version. */
    reviseForm: (id: string, input: FormRequest) => m.post<Form>(`/forms/${enc(id)}/versions`, input),
    listFormSubmissions: (formId: string, o: ListOptions & { patientId?: string } = {}) => m.get<FormSubmissionPage>(`/forms/${enc(formId)}/submissions`, o),
    submitForm: (formId: string, input: FormSubmissionRequest, key?: string) => m.create<FormSubmission>(`/forms/${enc(formId)}/submissions`, input, key),
    getFormSubmission: (id: string) => m.get<FormSubmission>(`/form-submissions/${enc(id)}`),
    listTerminologyConcepts: (o: ListOptions & { domain?: string; system?: string; q?: string } = {}) => m.get<TerminologyConceptPage>('/terminology-concepts', o),
    addTerminologyConcept: (input: TerminologyConceptRequest, key?: string) => m.create<TerminologyConcept>('/terminology-concepts', input, key),
    getTerminologyConcept: (id: string) => m.get<TerminologyConcept>(`/terminology-concepts/${enc(id)}`),
    listWorkflowRules: (o: ListOptions & { enabled?: boolean } = {}) => m.get<WorkflowRulePage>('/workflow-rules', o),
    registerWorkflowRule: (input: WorkflowRuleRequest, key?: string) => m.create<WorkflowRule>('/workflow-rules', input, key),
    getWorkflowRule: (id: string) => m.get<WorkflowRule>(`/workflow-rules/${enc(id)}`),
    toggleWorkflowRule: (id: string) => m.post<WorkflowRule>(`/workflow-rules/${enc(id)}/toggle`),
    listChangeRequests: (o: ListOptions & { status?: string } = {}) => m.get<ChangeRequestPage>('/change-requests', o),
    logChangeRequest: (input: ChangeRequestRequest, key?: string) => m.create<ChangeRequest>('/change-requests', input, key),
    getChangeRequest: (id: string) => m.get<ChangeRequest>(`/change-requests/${enc(id)}`),
    transitionChangeRequest: (id: string, input: ChangeRequestTransition) => m.post<ChangeRequest>(`/change-requests/${enc(id)}/transitions`, input),
    /** Read-only. The audit trail is append-only and hash-chained on the server (tenant chain: admin only). */
    listAuditLogEntries: (o: ListOptions = {}) => m.get<AuditEntryPage>('/audit-log-entries', o),
    getAuditLogEntry: (id: string) => m.get<AuditEntry>(`/audit-log-entries/${enc(id)}`),
    /** Recomputes the tenant chain; writes nothing. */
    verifyAuditChain: () => m.post<AuditChainVerification>('/audit-log-entries/verifications'),
    /** Platform chain: platform staff (saas_admin) only. */
    listPlatformAuditEntries: (o: ListOptions = {}) => m.get<AuditEntryPage>('/platform-audit-entries', o),
    getPlatformAuditEntry: (id: string) => m.get<AuditEntry>(`/platform-audit-entries/${enc(id)}`),
    verifyPlatformAuditChain: () => m.post<AuditChainVerification>('/platform-audit-entries/verifications'),
  };
}
