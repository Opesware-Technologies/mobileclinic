/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ONE typed client for every "standards pack" module (same wire shape, different base path and a few field names). The module list comes from
 * openapi/opes-v1.json via standardsModules.generated.ts (scripts/generate-standards-modules.py). The client never computes a score or band:
 * the server owns them. Creates carry an Idempotency-Key; review and rule-config carry If-Match (the version the user saw).
 */
import { type Client, enc, moduleCalls, newIdempotencyKey } from './apiCommon';
import type { ApiModule } from './opesClient';
import { GENERATED_STANDARDS_MODULES, type GeneratedStandardsModule } from './standardsModules.generated';

export interface StandardsModuleDef extends Omit<GeneratedStandardsModule, 'module'> { module: ApiModule }
export const STANDARDS_MODULES: StandardsModuleDef[] = GENERATED_STANDARDS_MODULES.map((m) => ({ ...m, module: m.module as ApiModule }));
export const getStandardsModule = (module: string): StandardsModuleDef | undefined => STANDARDS_MODULES.find((m) => m.module === module);

export type InputValue = number | boolean | string;
export interface StandardsRule { code: string; title: string; standard: string; edition: string; citation: string; inputs: string[]; params?: string[] }
export interface RuleConfig { ruleCode: string; params: Record<string, string>; version: number; updatedBy?: string; updatedAt?: string }
export interface StandardsPack { banner: string; items: StandardsRule[]; configs?: RuleConfig[] }
export interface Assessment {
  id: string; facilityId: string; inputs: Record<string, unknown>; paramsUsed?: Record<string, string>; score?: number | null; band: string; flags: string[];
  details?: Record<string, unknown>; ruleEdition: string; status: string; recordedBy?: string; reviewedBy?: string | null; version: number;
  /** One of these carries the rule code depending on the pack family (def.ruleField). */
  ruleCode?: string; instrument?: string; subjectRef?: string | null; patientId?: string | null;
}
export interface AssessmentPage { items: Assessment[]; nextCursor?: string | null }
export interface AssessmentFilters { rule?: string; status?: string }
export interface AssessmentInput { facilityId: string; rule: string; subject?: string; inputs: Record<string, InputValue> }

export const ruleOf = (def: StandardsModuleDef, a: Assessment): string => (def.ruleField === 'instrument' ? a.instrument : a.ruleCode) ?? '';
export const canWriteStandards = (role: string) => role === 'admin' || role === 'clinician';
export const canConfigureStandards = (role: string) => role === 'admin';
export const canReadStandards = (role: string) => role === 'admin' || role === 'clinician' || role === 'saas_admin';

export function createStandardsApi(client: Client, def: StandardsModuleDef) {
  const m = moduleCalls(client, def.basePath);
  return {
    standards: () => m.get<StandardsPack>('/standards'),
    list: (f: AssessmentFilters = {}, o: { cursor?: string; limit?: number } = {}) =>
      m.get<AssessmentPage>('/assessments', { [def.ruleField]: f.rule, status: f.status, cursor: o.cursor, limit: o.limit ?? 50 }),
    get: (id: string) => m.get<Assessment>(`/assessments/${enc(id)}`),
    create: (input: AssessmentInput, key: string = newIdempotencyKey()) => {
      const body: Record<string, unknown> = { facilityId: input.facilityId, [def.ruleField]: input.rule, inputs: input.inputs };
      if (def.subjectField && input.subject) body[def.subjectField] = input.subject;
      return m.create<Assessment>('/assessments', body, key);
    },
    review: (id: string, version: number, note?: string) =>
      client.call<Assessment>('POST', `${def.basePath}/assessments/${enc(id)}/review`, note ? { note } : {}, { 'If-Match': String(version) }),
    setRuleConfig: (ruleCode: string, version: number, params: Record<string, string>) =>
      m.put<RuleConfig>(`/rule-config/${enc(ruleCode)}`, { params }, version),
  };
}
export type StandardsApi = ReturnType<typeof createStandardsApi>;
