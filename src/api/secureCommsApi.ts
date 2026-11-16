/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for module 74 secure clinical communication (/api/v1/patient-engagement/secure-comms, flag api.secure_comms):
 * threads + posts, on-call roster, escalations. Used ONLY when the tenant flag is ON; the server stamps the sender.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type SecureThread = S['SecureThread'];
export type SecureThreadPage = S['SecureThreadPage'];
export type SecureThreadRequest = S['SecureThreadRequest'];
export type SecureThreadPost = S['SecureThreadPost'];
export type SecureThreadPostPage = S['SecureThreadPostPage'];
export type SecureThreadPostRequest = S['SecureThreadPostRequest'];
export type OnCallEntry = S['OnCallEntry'];
export type OnCallRequest = S['OnCallRequest'];
export type OnCallLookup = S['OnCallLookup'];
export type Escalation = S['Escalation'];
export type EscalationPage = S['EscalationPage'];
export type EscalationRequest = S['EscalationRequest'];
export type AcknowledgeRequest = S['AcknowledgeRequest'];

export function createSecureCommsApi(client: Client) {
  const base = '/api/v1/patient-engagement/secure-comms';
  const m = moduleCalls(client, base);
  const thread = (id: string) => `/threads/${enc(id)}`;
  return {
    listThreads: (o: ListOptions = {}) => m.get<SecureThreadPage>('/threads', o),
    createThread: (input: SecureThreadRequest, key?: string) => m.create<SecureThread>('/threads', input, key),
    getThread: (id: string) => m.get<SecureThread>(thread(id)),
    closeThread: (id: string, version: number) =>
      client.call<SecureThread>('POST', `${base}${thread(id)}/closures`, undefined, { 'If-Match': String(version) }),
    listPosts: (id: string, o: ListOptions = {}) => m.get<SecureThreadPostPage>(`${thread(id)}/messages`, o),
    postMessage: (id: string, input: SecureThreadPostRequest, key?: string) => m.create<SecureThreadPost>(`${thread(id)}/messages`, input, key),
    lookupOnCall: (o: { at?: string; roleLabel?: string } = {}) => m.get<OnCallLookup>('/on-call', o),
    addOnCall: (input: OnCallRequest, key?: string) => m.create<OnCallEntry>('/on-call', input, key),
    retireOnCall: (id: string) => m.post<OnCallEntry>(`/on-call/${enc(id)}/retirements`),
    listEscalations: (o: ListOptions & { acknowledged?: boolean; pagedActor?: string } = {}) => m.get<EscalationPage>('/escalations', o),
    recordEscalation: (input: EscalationRequest, key?: string) => m.create<Escalation>('/escalations', input, key),
    getEscalation: (id: string) => m.get<Escalation>(`/escalations/${enc(id)}`),
    acknowledgeEscalation: (id: string, version: number, input: AcknowledgeRequest) =>
      client.call<Escalation>('POST', `${base}/escalations/${enc(id)}/acknowledgements`, input, { 'If-Match': String(version) }),
  };
}
