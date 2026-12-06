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

/**
 * Per-module server role sets (the same lists as src/test/resources/authz/expected-roles.json, asserted by standardsRoles.test.ts):
 * read = GET .../standards and .../assessments, write = POST .../assessments, review = POST .../assessments/{id}/review,
 * config = PUT .../rule-config/{ruleCode} (only the packs that have clinic rule parameters).
 */
export interface StandardsRoleSet { read: readonly string[]; write: readonly string[]; review: readonly string[]; config: readonly string[] }
const ACS = ['admin', 'clinician', 'saas_admin'] as const;
const AC = ['admin', 'clinician'] as const;
const ACN = ['admin', 'clinician', 'triage_nurse'] as const;
const CN = ['clinician', 'triage_nurse'] as const;
const C = ['clinician'] as const;
const A = ['admin'] as const;
/** Diagnostics, operations-pack and specialty standards: admin/clinician/saas_admin read, admin/clinician write and review, admin configures. */
const CLINICAL_PACK: StandardsRoleSet = { read: ACS, write: AC, review: AC, config: A };
/** Clinical "standards-pack" modules recorded by the clinician only (admin reads). */
const CLINICIAN_PACK: StandardsRoleSet = { read: AC, write: C, review: C, config: [] };
/** Community and nursing packs: the nurse reads and records; the clinician reviews. */
const NURSING_PACK: StandardsRoleSet = { read: ACN, write: CN, review: C, config: [] };
export const STANDARDS_ROLES: Readonly<Record<string, StandardsRoleSet>> = {
  anatomic_pathology: CLINICAL_PACK, procedure_diagnostics: CLINICAL_PACK,
  ambulance_fleet: CLINICAL_PACK, cssd: CLINICAL_PACK, dietary_food_services: CLINICAL_PACK, facility_preparedness: CLINICAL_PACK,
  housekeeping: CLINICAL_PACK, infection_control: CLINICAL_PACK, linen_laundry: CLINICAL_PACK, medical_education: CLINICAL_PACK,
  medical_waste: CLINICAL_PACK, mortuary: CLINICAL_PACK, patient_transport: CLINICAL_PACK, staff_learning: CLINICAL_PACK, visitor_security: CLINICAL_PACK,
  cardiology: CLINICAL_PACK, dental: CLINICAL_PACK, ent: CLINICAL_PACK, neurology: CLINICAL_PACK, ophthalmology: CLINICAL_PACK,
  behavioural_health: { read: C, write: C, review: C, config: [] },
  budgeting_treasury_assets: { read: A, write: A, review: A, config: [] },
  charity_donor_grants: { read: A, write: A, review: A, config: [] },
  clinical_coding_cdi: { read: AC, write: AC, review: AC, config: [] },
  chw_mobile: NURSING_PACK, home_health_palliative: NURSING_PACK,
  dermatology_wound_care: {
    ...NURSING_PACK,
    read: [...ACN, 'ward_nurse'],
    write: [...CN, 'ward_nurse'],
  },
  contact_centre: { read: ACN, write: CN, review: CN, config: [] },
  clinical_nutrition: CLINICIAN_PACK, fertility_ivf: CLINICIAN_PACK, forensic_medico_legal: CLINICIAN_PACK, occupational_health: CLINICIAN_PACK,
  rehabilitation: CLINICIAN_PACK, sports_pain_integrative: CLINICIAN_PACK, transplant_management: CLINICIAN_PACK,
};
const EMPTY_SET: StandardsRoleSet = { read: [], write: [], review: [], config: [] };
export const standardsRoles = (module: string): StandardsRoleSet => STANDARDS_ROLES[module] ?? EMPTY_SET;
const has = (list: readonly string[], roles: string | readonly string[]) => (typeof roles === 'string' ? [roles] : roles).some((r) => list.includes(r));
export const canReadStandardsModule = (module: string, roles: string | readonly string[]) => has(standardsRoles(module).read, roles);
export const canWriteStandardsModule = (module: string, roles: string | readonly string[]) => has(standardsRoles(module).write, roles);
export const canReviewStandardsModule = (module: string, roles: string | readonly string[]) => has(standardsRoles(module).review, roles);
export const canConfigureStandardsModule = (module: string, roles: string | readonly string[]) => has(standardsRoles(module).config, roles);

/** @deprecated Module-blind; use canWriteStandardsModule. Kept for backward compatibility (true when the role may write ANY pack). */
export const canWriteStandards = (role: string) => Object.values(STANDARDS_ROLES).some((s) => s.write.includes(role));
/** @deprecated Module-blind; use canConfigureStandardsModule. */
export const canConfigureStandards = (role: string) => role === 'admin';
/** @deprecated Module-blind; use canReadStandardsModule. True when the role may read ANY pack. */
export const canReadStandards = (role: string) => Object.values(STANDARDS_ROLES).some((s) => s.read.includes(role));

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
