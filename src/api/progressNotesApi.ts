/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the doctor's progress notes (/api/v1/outpatient-clinical, flag api.mobile_practitioner, default OFF => 404):
 * write a structured note as a draft (clinician only, Idempotency-Key), sign it (the author only, If-Match = note version; a signed note is final),
 * and list a patient's notes (clinician or nurse, newest first, at most 100). There is no device store: without the server nothing is saved.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ProgressNote = S['ProgressNote'];
export type ProgressNoteList = S['ProgressNoteList'];
export type ProgressNoteRequest = S['ProgressNoteRequest'];
export type ProgressNoteTemplate = ProgressNoteRequest['template'];

const BASE = '/api/v1/outpatient-clinical';

/** At least one S/O/A/P section with text (the server rule). Returns the request with blank sections sent as null. */
export function progressNoteBody(patientId: string, template: ProgressNoteTemplate, s: { subjective?: string; objective?: string; assessment?: string; plan?: string }): ProgressNoteRequest | null {
  const clean = (v?: string) => (v && v.trim() ? v.trim() : null);
  const body: ProgressNoteRequest = { patientId, template, subjective: clean(s.subjective), objective: clean(s.objective), assessment: clean(s.assessment), plan: clean(s.plan) };
  return body.subjective || body.objective || body.assessment || body.plan ? body : null;
}

export function createProgressNotesApi(client: Client) {
  const m = moduleCalls(client, BASE);
  return {
    listProgressNotes: (patientId: string) => m.get<ProgressNoteList>(`/patients/${enc(patientId)}/progress-notes`),
    /** Saved as a draft. Pass the same key on retry. */
    writeProgressNote: (input: ProgressNoteRequest, key?: string) => m.create<ProgressNote>('/progress-notes', input, key),
    /** The author signs their own draft (422 otherwise, 409 when already signed, 412 on a stale version). */
    signProgressNote: (id: string, version: number) =>
      client.call<ProgressNote>('POST', `${BASE}/progress-notes/${enc(id)}/sign`, undefined, { 'If-Match': String(version) }),
  };
}
export type ProgressNotesApi = ReturnType<typeof createProgressNotesApi>;
