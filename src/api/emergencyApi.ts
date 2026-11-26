/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed ED-visit actions for the emergency tracking board (module 20, /api/v1/outpatient-clinical/emergency/visits). A thin layer over the
 * generic clinical client (clinicalApi.ts), so the stored shape stays the one the generic module screen edits and the board reads:
 *  - a visit is a `emergency_visit` record whose free JSON `answers` carry patientName, arrivedAt, arrivalMode, chiefComplaint,
 *    triageColour (red/orange/yellow/green/blue), triagedAt, assignedClinician(+Id) and bay;
 *  - when a record already holds one of the alias keys the board reads (e.g. `triageCategory`, `clinician`), the value is written to THAT
 *    key so the board keeps reading the new value; otherwise the canonical key is used;
 *  - the status flow is the server's: arrival -> triage -> bay -> treatment -> disposition (forward only, one step at a time); entering
 *    disposition needs an outcome (discharge | admit | theatre | transfer | death) and the server records its time.
 * Server rules mirrored here (src/test/resources/authz/expected-roles.json): read admin | clinician | triage_nurse; create, edit and
 * transition clinician only. Creates send an Idempotency-Key; edits and steps send the version the user saw (If-Match).
 */
import type { Client } from './apiCommon';
import { newIdempotencyKey } from './apiCommon';
import { createClinicalApi, getClinicalModule, offeredStep, type ClinicalRow } from './clinicalApi';

export const emergencyModule = getClinicalModule('emergency');
export const ED_VISITS = emergencyModule?.collections.find((c) => c.id === 'visits');

/** The server's visit flow and disposition codes (generated from the contract; never invented here). */
export const ED_STEPS: readonly string[] = ED_VISITS?.statuses ?? ['arrival', 'triage', 'bay', 'treatment', 'disposition'];
export const ED_DISPOSITIONS: readonly string[] = ED_VISITS?.outcomes ?? ['discharge', 'admit', 'theatre', 'transfer', 'death'];

/** The five triage colours the board shows (the stored value is the colour word, which the board maps onto its scale). */
export const TRIAGE_COLOURS = ['red', 'orange', 'yellow', 'green', 'blue'] as const;
export type TriageColour = (typeof TRIAGE_COLOURS)[number];

/** How the patient arrived (a fixed code list; stored as the code). */
export const ARRIVAL_MODES = ['walk_in', 'ambulance', 'referral', 'transfer_in', 'police', 'other'] as const;
export type ArrivalMode = (typeof ARRIVAL_MODES)[number];

/**
 * Answer keys in the order the board reads them (first present value wins). Writes go to the first key already present, else to the
 * canonical key (which the board reads before any key a write could leave behind).
 */
export const TRIAGE_KEYS = ['triageCategory', 'triage_category', 'triageLevel', 'triage_level', 'triageColour', 'triageColor', 'acuity', 'acuityLevel', 'triageAcuity'];
export const TRIAGE_KEY = 'triageColour';
/** The board also falls back to a nurse key; an assignment never writes into it. */
export const CLINICIAN_KEYS = ['clinician', 'assignedClinician', 'assigned_clinician', 'doctor', 'attendingClinician'];
export const CLINICIAN_READ_KEYS = [...CLINICIAN_KEYS, 'nurse', 'assignedNurse'];
export const CLINICIAN_KEY = 'assignedClinician';
export const LOCATION_KEYS = ['bay', 'bayCode', 'bed', 'bedCode', 'location', 'area'];
export const LOCATION_KEY = 'bay';
export const PATIENT_NAME_KEYS = ['patientName', 'patient_name', 'name'];
export const ARRIVED_KEYS = ['arrivedAt', 'arrived_at', 'arrivalTime', 'arrival_time', 'arrivalAt'];
export const COMPLAINT_KEYS = ['chiefComplaint', 'chief_complaint', 'complaint', 'presentingComplaint', 'reason'];
export const ARRIVAL_MODE_KEYS = ['arrivalMode', 'arrival_mode', 'modeOfArrival'];

/** Server roles (expected-roles.json): the triage nurse reads the board but writes nothing on an ED visit. */
export const ED_READ_ROLES: readonly string[] = Array.from(new Set([...(ED_VISITS?.read ?? []), 'triage_nurse']));
export const ED_WRITE_ROLES: readonly string[] = ED_VISITS?.write ?? ['clinician'];
export const ED_STEP_ROLES: readonly string[] = ED_VISITS?.stepRoles ?? ['clinician'];
export const canWriteEd = (roles: readonly string[]) => roles.some((r) => ED_WRITE_ROLES.includes(r));
export const canStepEd = (roles: readonly string[]) => roles.some((r) => ED_STEP_ROLES.includes(r));

const present = (v: unknown) => v !== undefined && v !== null && v !== '';

/**
 * Returns a copy of `answers` with `value` written under the key the board reads: the first alias already holding a value (so the board's
 * first-match read sees the new value), else the canonical key. `null` clears that key.
 */
export function withAnswer(answers: Record<string, unknown>, keys: readonly string[], canonical: string, value: unknown): Record<string, unknown> {
  const key = keys.find((k) => present(answers[k])) ?? canonical;
  const next = { ...answers };
  if (value === null || value === undefined || value === '') delete next[key];
  else next[key] = value;
  return next;
}

/** The next server step for a visit, or null at the end of the flow. */
export const nextEdStep = (row: ClinicalRow): string | null => (ED_VISITS ? offeredStep(ED_VISITS, row) : null);
/** Entering the last step (disposition) needs an outcome. */
export const stepIsDisposition = (to: string | null) => !!to && to === ED_STEPS[ED_STEPS.length - 1];

export interface NewEdVisit {
  patientId: string;
  patientName?: string;
  arrivalMode: ArrivalMode | string;
  chiefComplaint: string;
  /** ISO time of arrival; defaults to now. */
  arrivedAt?: string;
  triageColour?: TriageColour | null;
  clinician?: { id?: string; name: string } | null;
}

export interface Assignee { id?: string; name: string }

export function createEmergencyApi(client: Client) {
  if (!emergencyModule || !ED_VISITS) throw new Error('The emergency module is not in the contract.');
  const api = createClinicalApi(client, emergencyModule);

  /** Edits answers of a visit (PUT with If-Match = the version the user saw). */
  const patch = (row: ClinicalRow, answers: Record<string, unknown>) => api.update('visits', row, { answers });

  return {
    list: api.list,

    /** POST a new visit (state `arrival`). Pass the same key when the same submission is retried. */
    openVisit: (v: NewEdVisit, key: string = newIdempotencyKey()) => {
      const answers: Record<string, unknown> = {
        arrivedAt: v.arrivedAt ?? new Date().toISOString(),
        arrivalMode: v.arrivalMode,
        chiefComplaint: v.chiefComplaint.trim(),
      };
      if (v.patientName) answers.patientName = v.patientName;
      if (v.triageColour) { answers.triageColour = v.triageColour; answers.triagedAt = answers.arrivedAt; }
      if (v.clinician?.name) { answers.assignedClinician = v.clinician.name; if (v.clinician.id) answers.assignedClinicianId = v.clinician.id; }
      return api.create('visits', { kind: 'emergency_visit', patientId: v.patientId, answers }, key);
    },

    /** Records the triage colour (and when). */
    setTriage: (row: ClinicalRow, colour: TriageColour, at: string = new Date().toISOString()) =>
      patch(row, { ...withAnswer(row.answers ?? {}, TRIAGE_KEYS, TRIAGE_KEY, colour), triagedAt: at }),

    /** Assigns (or, with null, unassigns) the responsible clinician. */
    assign: (row: ClinicalRow, who: Assignee | null) => {
      const a = withAnswer(row.answers ?? {}, CLINICIAN_KEYS, CLINICIAN_KEY, who?.name ?? null);
      if (who?.id) a.assignedClinicianId = who.id; else delete a.assignedClinicianId;
      return patch(row, a);
    },

    /** Records the bay / location. */
    setLocation: (row: ClinicalRow, location: string) => patch(row, withAnswer(row.answers ?? {}, LOCATION_KEYS, LOCATION_KEY, location.trim() || null)),

    /** One step forward on the server's flow (never to disposition: that needs `dispose`). */
    advance: (row: ClinicalRow, to: string) => api.step('visits', row, to),

    /** Enters disposition with its outcome code; the server stamps the time. */
    dispose: (row: ClinicalRow, outcome: string) => api.step('visits', row, ED_STEPS[ED_STEPS.length - 1], { outcome }),
  };
}
export type EmergencyApi = ReturnType<typeof createEmergencyApi>;
