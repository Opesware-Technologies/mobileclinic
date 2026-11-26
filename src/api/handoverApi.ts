/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the SBAR shift handover (/api/v1/outpatient-clinical/handovers). Server rules: roles clinician | triage_nurse,
 * flag api.mobile_practitioner (OFF => 404), facility-scoped list, Idempotency-Key on write, If-Match = handover version on acknowledge
 * (409 already acknowledged, 412 stale version, 422 when the writer tries to acknowledge their own handover).
 */
import type { components } from './generated/opes-v1';
import type { ApiModule } from './opesClient';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ShiftHandover = S['ShiftHandover'];
export type ShiftHandoverPage = S['ShiftHandoverPage'];
export type ShiftHandoverRequest = S['ShiftHandoverRequest'];
export type HandoverStatus = ShiftHandover['status'];

/**
 * The server switch the handover routes check. It is not in the generated ApiModule union yet (the flag resolver keeps any key the
 * server sends, so the cast is safe at runtime).
 */
export const HANDOVER_FLAG = 'mobile_practitioner' satisfies ApiModule;

const B = '/api/v1/outpatient-clinical';

export function createHandoverApi(client: Client) {
  const m = moduleCalls(client, B);
  return {
    list: (o: ListOptions & { facilityId?: string; status?: HandoverStatus } = {}) => m.get<ShiftHandoverPage>('/handovers', o),
    get: (id: string) => m.get<ShiftHandover>(`/handovers/${enc(id)}`),
    /** The outgoing nurse or clinician writes Situation, Background, Assessment and Recommendation for one patient. */
    write: (input: ShiftHandoverRequest, key?: string) => m.create<ShiftHandover>('/handovers', input, key),
    /** The incoming nurse or clinician acknowledges receipt, once. */
    acknowledge: (id: string, version: number) =>
      client.call<ShiftHandover>('POST', `${B}/handovers/${enc(id)}/acknowledge`, undefined, { 'If-Match': String(version) }),
  };
}
export type HandoverApi = ReturnType<typeof createHandoverApi>;
