/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed adapters for merged revenue and governance backends that had no screen: general ledger, claims register, credit notes
 * (api.general_ledger, api.claims_register, api.credit_notes), subscription payments (api.platform_admin), age-bracket statistics (api.patient_access), e-signature,
 * access review, terminology catalogue and document templates (api.governance). Used ONLY when the tenant flag is ON.
 * Creates carry an Idempotency-Key; changes to an existing record carry If-Match (its version) exactly as the OpenAPI document requires.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type GlAccount = S['GlAccount'];
export type GlAccountRequest = S['GlAccountRequest'];
export type GlEntry = S['GlEntry'];
export type GlEntryRequest = S['GlEntryRequest'];
export type CreditNote = S['CreditNote'];
export type CreditNoteRequest = S['CreditNoteRequest'];
export type Claim = S['Claim'];
export type ClaimRequest = S['ClaimRequest'];
export type ClaimResponseRecord = S['ClaimResponseRecord'];
export type SubscriptionPayment = S['CpSubscriptionPayment'];
export type SubscriptionPaymentRequest = S['CpSubscriptionPaymentRequest'];
export type AgeBracketStats = S['AgeBracketStats'];

export function createLedgerApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle/general-ledger');
  /** The server's entity tag for an entry is the quoted string "<id>:<status>" (also returned as the ETag header), sent back as If-Match. */
  const decide = (e: Pick<GlEntry, 'id' | 'status'>, verb: 'approve' | 'reject', note?: string) =>
    client.call<GlEntry>('POST', `/api/v1/revenue-cycle/general-ledger/entries/${enc(e.id)}/${verb}`, note ? { note } : {}, { 'If-Match': `"${e.id}:${e.status}"` });
  return {
    listAccounts: (o: ListOptions = {}) => m.get<{ items: GlAccount[] }>('/accounts', o),
    createAccount: (input: GlAccountRequest, key?: string) => m.create<GlAccount>('/accounts', input, key),
    listEntries: (o: ListOptions & { status?: string } = {}) => m.get<{ items: GlEntry[] }>('/entries', o),
    createEntry: (input: GlEntryRequest, key?: string) => m.create<GlEntry>('/entries', input, key),
    /** The maker may not decide their own entry (server rule, 409). A rejection needs a reason. */
    approveEntry: (e: Pick<GlEntry, 'id' | 'status'>, note?: string) => decide(e, 'approve', note),
    rejectEntry: (e: Pick<GlEntry, 'id' | 'status'>, note: string) => decide(e, 'reject', note),
  };
}

export function createClaimsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    list: (o: { patientId?: string; limit?: number } = {}) => m.get<Claim[]>('/claims', o),
    create: (input: ClaimRequest, key?: string) => m.create<Claim>('/claims', input, key),
    responses: (id: string) => m.get<ClaimResponseRecord[]>(`/claims/${enc(id)}/responses`),
    submit: (id: string, version: number) => client.call<ClaimResponseRecord>('POST', `/api/v1/revenue-cycle/claims/${enc(id)}/submissions`, undefined, { 'If-Match': String(version) }),
    close: (id: string, version: number, status: 'cancelled' | 'entered-in-error') =>
      client.call<Claim>('POST', `/api/v1/revenue-cycle/claims/${enc(id)}/closure`, { status }, { 'If-Match': String(version) }),
  };
}

export function createCreditNotesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle/credit-notes');
  return {
    list: (o: { invoiceId?: string; status?: string; limit?: number } = {}) => m.get<CreditNote[]>('', o),
    create: (input: CreditNoteRequest, key?: string) => m.create<CreditNote>('', input, key),
    approve: (id: string, note?: string) => m.post<CreditNote>(`/${enc(id)}/approve`, { note: note || null }),
    reject: (id: string, note?: string) => m.post<CreditNote>(`/${enc(id)}/reject`, { note: note || null }),
  };
}

export function createSubscriptionPaymentsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/control-plane');
  return {
    listAll: (limit = 100) => m.get<SubscriptionPayment[]>('/subscription-payments', { limit }),
    record: (tenantId: string, input: SubscriptionPaymentRequest, key?: string) => m.create<SubscriptionPayment>(`/tenants/${enc(tenantId)}/subscription-payments`, input, key),
  };
}

export function createAgeBracketApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/patient-access/patients');
  return { stats: (includeArchived = false) => m.get<AgeBracketStats>('/age-bracket-stats', { includeArchived }) };
}

export type ESignature = S['ESignature'];
export type ESignatureRequest = S['ESignatureRequest'];
export type ESignatureVerification = S['ESignatureVerification'];
export type ESignatureChain = S['ESignatureChainVerification'];
export type AccessReviewReport = S['AccessReviewReport'];
export type AccessReviewAttestation = S['AccessReviewAttestation'];
export type AccessReviewAttestationRequest = S['AccessReviewAttestationRequest'];

export function createESignatureApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance/e-signatures');
  return {
    list: (documentRef?: string) => m.get<{ items: ESignature[] }>('', { documentRef }),
    sign: (input: ESignatureRequest, key?: string) => m.create<ESignature>('', input, key),
    verify: (id: string, documentHash?: string) => m.get<ESignatureVerification>(`/${enc(id)}/verification`, { documentHash }),
    verifyChain: () => m.get<ESignatureChain>('/chain-verification'),
  };
}

export function createAccessReviewApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance/access-reviews');
  return {
    report: () => m.get<AccessReviewReport>('/report'),
    attestations: (o: ListOptions = {}) => m.get<{ items: AccessReviewAttestation[] }>('/attestations', o),
    attest: (input: AccessReviewAttestationRequest, key?: string) => m.create<AccessReviewAttestation>('/attestations', input, key),
  };
}

export type CodeSystem = S['CodeSystem'];
export type CatalogConcept = S['CatalogConcept'];
export type ConceptMap = S['ConceptMap'];
export type ConceptMapElement = S['ConceptMapElement'];

export function createTerminologyCatalogueApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance/terminology');
  return {
    listSystems: (limit = 100) => m.get<{ items: CodeSystem[] }>('/code-systems', { limit }),
    createSystem: (input: S['CodeSystemRequest'], key?: string) => m.create<CodeSystem>('/code-systems', input, key),
    setSystemStatus: (id: string, version: number, status: 'active' | 'retired') =>
      client.call<CodeSystem>('POST', `/api/v1/governance/terminology/code-systems/${enc(id)}/status`, { status }, { 'If-Match': String(version) }),
    addConcept: (systemId: string, input: S['CatalogConceptRequest'], key?: string) => m.create<CatalogConcept>(`/code-systems/${enc(systemId)}/concepts`, input, key),
    search: (q: string, systemId?: string, limit = 25) => m.get<{ items: CatalogConcept[] }>('/concepts/search', { q, systemId, limit }),
    listMaps: (limit = 100) => m.get<{ items: ConceptMap[] }>('/concept-maps', { limit }),
    createMap: (input: S['ConceptMapRequest'], key?: string) => m.create<ConceptMap>('/concept-maps', input, key),
    listElements: (mapId: string, limit = 100) => m.get<{ items: ConceptMapElement[] }>(`/concept-maps/${enc(mapId)}/elements`, { limit }),
    addElement: (mapId: string, input: S['ConceptMapElementRequest'], key?: string) => m.create<ConceptMapElement>(`/concept-maps/${enc(mapId)}/elements`, input, key),
    decideElement: (mapId: string, elementId: string, approve: boolean, note?: string) =>
      m.post<ConceptMapElement>(`/concept-maps/${enc(mapId)}/elements/${enc(elementId)}/decision`, { approve, ...(note ? { note } : {}) }),
  };
}

/** The generated DocumentTemplate schema is the generic entity envelope; the controller's real view is below. */
export interface TemplateView { id: string; facilityId?: string | null; name: string; templateType: string; content: string; status: string; version: number; createdAt: string; createdBy: string; updatedAt: string; updatedBy: string }
export interface TemplateInput { name: string; templateType: string; content: string; status?: string; facilityId?: string }

export function createDocumentTemplatesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/governance/document-templates');
  return {
    list: (o: ListOptions = {}) => m.get<{ items: TemplateView[] }>('', o),
    create: (input: TemplateInput, key?: string) => m.create<TemplateView>('', input, key),
    update: (id: string, version: number, input: TemplateInput) => m.put<TemplateView>(`/${enc(id)}`, input, version),
    versions: (id: string) => m.get<{ items: Array<{ templateId: string; version: number; name: string; status: string; createdAt: string; createdBy: string }> }>(`/${enc(id)}/versions`),
  };
}
