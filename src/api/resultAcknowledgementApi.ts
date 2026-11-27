/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the closed-loop lab result acknowledgement (/api/v1/outpatient-clinical/lab-results/{labOrderId}/...).
 * Server flag api.mobile_practitioner (default OFF => 404).
 *  - GET  .../acknowledgements  admin|clinician: who acknowledged, newest first.
 *  - POST .../acknowledgements  clinician only: acknowledges a COMPLETED result at the reviewed lab order version
 *                               (If-Match = that version, 412 when the result changed; Idempotency-Key required; 409 when already done).
 *  - GET  .../loop              admin|clinician: ordering clinician, covers, acknowledgements, whether the caller may acknowledge,
 *                               critical-call log and escalation trail.
 * The server decides who may acknowledge (ordering clinician or an active cover/delegate) and what is critical; the client only shows it.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, newIdempotencyKey } from './apiCommon';
import type { AppRole } from '../types/index';

type S = components['schemas'];
export type ResultAcknowledgement = S['ResultAcknowledgement'];
export type ResultAcknowledgementRequest = S['ResultAcknowledgementRequest'];
export type ResultLoop = S['ResultLoop'];

const BASE = '/api/v1/outpatient-clinical/lab-results';

/** Mirrors expected-roles.json: only a clinician acknowledges; admin and clinician read the loop and the acknowledgements. */
export const RESULT_ACK_ROLES: readonly AppRole[] = ['clinician'];
export const RESULT_LOOP_READ_ROLES: readonly AppRole[] = ['admin', 'clinician'];

export function createResultAcknowledgementApi(client: Client) {
  const c = client.call;
  const p = (labOrderId: string, tail: string) => `${BASE}/${enc(labOrderId)}${tail}`;
  return {
    listAcknowledgements: (labOrderId: string) => c<{ items: ResultAcknowledgement[] }>('GET', p(labOrderId, '/acknowledgements')),
    /** `orderVersion` is the lab order version the clinician reviewed (If-Match). Reuse `key` when retrying the same acknowledgement. */
    acknowledge: (labOrderId: string, orderVersion: number, input: ResultAcknowledgementRequest = {}, key: string = newIdempotencyKey()) =>
      c<ResultAcknowledgement>('POST', p(labOrderId, '/acknowledgements'), input, {
        'If-Match': String(orderVersion),
        'Idempotency-Key': key,
      }),
    loop: (labOrderId: string) => c<ResultLoop>('GET', p(labOrderId, '/loop')),
  };
}

export type ResultAcknowledgementApi = ReturnType<typeof createResultAcknowledgementApi>;
