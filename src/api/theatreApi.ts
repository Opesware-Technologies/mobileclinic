/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed theatre-case actions for the operating theatre board (module 22, /api/v1/inpatient-acute/theatre/cases). A thin layer over the
 * generic clinical client (clinicalApi.ts), so the stored shape stays the one the generic module screen edits and the board reads:
 *  - a case is a `theatre_case` record whose free JSON `answers` carry patientName, procedure, surgeon (+surgeonId), anaesthetist, room and
 *    scheduledAt (ISO planned start); a cancelled booking carries cancelled=true, cancelledAt and cancelReason (the server has no cancel step);
 *  - the status flow is the server's: booked -> pre_op -> safety_checklist -> operation -> pacu -> transferred (forward only, one step at a
 *    time); entering `transferred` needs the outcome ward | home, and the server records its time.
 * Server rules mirrored here (src/test/resources/authz/expected-roles.json): read admin | clinician; book, edit and transition clinician only.
 * Creates send an Idempotency-Key; edits and steps send the version the user saw (If-Match).
 */
import type { Client } from './apiCommon';
import { newIdempotencyKey } from './apiCommon';
import { createClinicalApi, getClinicalModule, offeredStep, type ClinicalRow } from './clinicalApi';

export const theatreModule = getClinicalModule('theatre');
export const THEATRE_CASES = theatreModule?.collections.find((c) => c.id === 'cases');

export const THEATRE_STEPS: readonly string[] = THEATRE_CASES?.statuses ?? ['booked', 'pre_op', 'safety_checklist', 'operation', 'pacu', 'transferred'];
export const THEATRE_OUTCOMES: readonly string[] = THEATRE_CASES?.outcomes ?? ['ward', 'home'];

export const THEATRE_READ_ROLES: readonly string[] = THEATRE_CASES?.read ?? ['admin', 'clinician'];
export const THEATRE_WRITE_ROLES: readonly string[] = THEATRE_CASES?.write ?? ['clinician'];
export const THEATRE_STEP_ROLES: readonly string[] = THEATRE_CASES?.stepRoles ?? ['clinician'];
export const canWriteTheatre = (roles: readonly string[]) => roles.some((r) => THEATRE_WRITE_ROLES.includes(r));
export const canStepTheatre = (roles: readonly string[]) => roles.some((r) => THEATRE_STEP_ROLES.includes(r));

/** The next server step for a case, or null at the end of the flow. */
export const nextTheatreStep = (row: ClinicalRow): string | null => (THEATRE_CASES ? offeredStep(THEATRE_CASES, row) : null);
export const stepIsTransfer = (to: string | null) => !!to && to === THEATRE_STEPS[THEATRE_STEPS.length - 1];
/** A booking may be cancelled until the patient enters the operation. */
export const cancellable = (row: ClinicalRow) => row.status === 'booked' || row.status === 'pre_op';

export interface NewTheatreCase {
  patientId: string;
  patientName?: string;
  procedure: string;
  surgeon: { id?: string; name: string };
  anaesthetist?: string;
  room: string;
  /** ISO planned start. */
  scheduledAt: string;
  notes?: string;
}

export function createTheatreApi(client: Client) {
  if (!theatreModule || !THEATRE_CASES) throw new Error('The theatre module is not in the contract.');
  const api = createClinicalApi(client, theatreModule);
  return {
    list: api.list,

    /** POST a new case (state `booked`). Pass the same key when the same submission is retried. */
    book: (c: NewTheatreCase, key: string = newIdempotencyKey()) => {
      const answers: Record<string, unknown> = {
        procedure: c.procedure.trim(),
        surgeon: c.surgeon.name.trim(),
        room: c.room.trim(),
        scheduledAt: c.scheduledAt,
      };
      if (c.surgeon.id) answers.surgeonId = c.surgeon.id;
      if (c.anaesthetist?.trim()) answers.anaesthetist = c.anaesthetist.trim();
      if (c.patientName) answers.patientName = c.patientName;
      return api.create('cases', { kind: 'theatre_case', patientId: c.patientId, answers, notes: c.notes?.trim() || undefined }, key);
    },

    /** One step forward on the server's flow (never to `transferred`: that needs `transfer`). */
    advance: (row: ClinicalRow, to: string) => api.step('cases', row, to),

    /** Enters `transferred` with its outcome (ward | home); the server stamps the time. */
    transfer: (row: ClinicalRow, outcome: string) => api.step('cases', row, THEATRE_STEPS[THEATRE_STEPS.length - 1], { outcome }),

    /** Marks a booking cancelled (answers only: the server flow has no cancel state). */
    cancel: (row: ClinicalRow, reason: string, at: string = new Date().toISOString()) =>
      api.update('cases', row, { answers: { ...(row.answers ?? {}), cancelled: true, cancelledAt: at, cancelReason: reason.trim() } }),
  };
}
export type TheatreApi = ReturnType<typeof createTheatreApi>;
