/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for versioned, effective-dated, maker-checker rule policies (/api/v1/platform/rule-policies, flag api.platform_admin).
 * Propose = DRAFT; a DIFFERENT admin approves or rejects. If-Match carries the version number the caller saw (412 on mismatch).
 * The client defines no rule value: the parameter set is exactly what the server returned or what the admin typed.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type RulePolicyFamily = S['RulePolicyFamily'];
export type RulePolicy = S['RulePolicy'];
export type RulePolicyVersion = S['RulePolicyVersion'];
export type RulePolicyVersionPage = S['RulePolicyVersionPage'];
export type RulePolicyProposeRequest = S['RulePolicyProposeRequest'];
export type RulePolicyDecisionRequest = S['RulePolicyDecisionRequest'];

export function createRulePoliciesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/rule-policies');
  const base = '/api/v1/platform/rule-policies';
  const write = <T>(path: string, body: unknown, ifMatch: number, key?: string) =>
    client.call<T>('POST', `${base}${path}`, body, { 'If-Match': String(ifMatch), 'Idempotency-Key': key ?? crypto.randomUUID() });
  return {
    listFamilies: () => m.get<{ items: RulePolicyFamily[] }>(''),
    getPolicy: (family: string) => m.get<RulePolicy>(`/${enc(family)}`),
    listVersions: (family: string, o: ListOptions = {}) => m.get<RulePolicyVersionPage>(`/${enc(family)}/versions`, o),
    /** ifMatch = the family's latest version number the admin saw (0 = none yet). */
    propose: (family: string, input: RulePolicyProposeRequest, latestVersionNo: number, key?: string) => write<RulePolicyVersion>(`/${enc(family)}/versions`, input, latestVersionNo, key),
    /** ifMatch = the proposal's own version number. */
    approve: (family: string, id: string, versionNo: number, note?: string | null, key?: string) => write<RulePolicyVersion>(`/${enc(family)}/versions/${enc(id)}/approve`, { note: note ?? null }, versionNo, key),
    reject: (family: string, id: string, versionNo: number, note?: string | null, key?: string) => write<RulePolicyVersion>(`/${enc(family)}/versions/${enc(id)}/reject`, { note: note ?? null }, versionNo, key),
  };
}
export type RulePoliciesApi = ReturnType<typeof createRulePoliciesApi>;
