/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the telehealth video sessions (/api/v1/telehealth, flag api.video_consultation, 404 while OFF). Admin or clinician.
 * The server keeps the session record, roster, consent and single-use join tokens; it stores no media. Creates carry an Idempotency-Key,
 * state changes (start / end / cancel) carry If-Match (the session version). A join token is shown ONCE: it is never stored here.
 */
import type { components } from './generated/opes-v1';
import type { ApiModule } from './opesClient';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';
import { useModuleApi } from './moduleSource';

type S = components['schemas'];
export type VideoSession = S['VideoSession'];
export type VideoSessionPage = S['VideoSessionPage'];
export type VideoSessionRequest = S['VideoSessionRequest'];
export type VideoParticipant = S['VideoParticipant'];
export type VideoParticipantRequest = S['VideoParticipantRequest'];
export type VideoConsent = S['VideoConsent'];
export type VideoConsentRequest = S['VideoConsentRequest'];
export type VideoJoinToken = S['VideoJoinToken'];
export type VideoJoin = S['VideoJoin'];

/** The server module flag (api.video_consultation). Not yet in the ApiModule union, so it is named here. */
export const TELEHEALTH_MODULE = 'video_consultation' satisfies ApiModule;

export function createTelehealthApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/telehealth');
  const ifMatch = <T>(path: string, version: number) => client.call<T>('POST', `/api/v1/telehealth${path}`, undefined, { 'If-Match': String(version) });
  return {
    listSessions: (o: ListOptions & { patientId?: string } = {}) => m.get<VideoSessionPage>('/sessions', o),
    getSession: (id: string) => m.get<VideoSession>(`/sessions/${enc(id)}`),
    createSession: (input: VideoSessionRequest, key?: string) => m.create<VideoSession>('/sessions', input, key),
    listParticipants: (id: string) => m.get<VideoParticipant[] | { items: VideoParticipant[] }>(`/sessions/${enc(id)}/participants`),
    addParticipant: (id: string, input: VideoParticipantRequest, key?: string) => m.create<VideoParticipant>(`/sessions/${enc(id)}/participants`, input, key),
    listConsents: (id: string) => m.get<VideoConsent[] | { items: VideoConsent[] }>(`/sessions/${enc(id)}/consents`),
    captureConsent: (id: string, input: VideoConsentRequest, key?: string) => m.create<VideoConsent>(`/sessions/${enc(id)}/consents`, input, key),
    startSession: (id: string, version: number) => ifMatch<VideoSession>(`/sessions/${enc(id)}/start`, version),
    endSession: (id: string, version: number) => ifMatch<VideoSession>(`/sessions/${enc(id)}/end`, version),
    cancelSession: (id: string, version: number) => ifMatch<VideoSession>(`/sessions/${enc(id)}/cancel`, version),
    /** A NEW single-use token on every call (not idempotent by design); show it once, never store it. */
    issueJoinToken: (id: string, participantId: string) => m.post<VideoJoinToken>(`/sessions/${enc(id)}/participants/${enc(participantId)}/join-token`),
  };
}
export type TelehealthApi = ReturnType<typeof createTelehealthApi>;

/** Typed client only when the runtime is configured AND api.video_consultation is ON for the tenant; else null (no video). */
export function useTelehealthApi(): TelehealthApi | null {
  return useModuleApi(TELEHEALTH_MODULE, createTelehealthApi);
}

/** Roster / consent lists: the server answers a plain array (older stubs: { items }). */
export function listOf<T>(r: T[] | { items?: T[] } | null | undefined): T[] {
  return Array.isArray(r) ? r : r?.items ?? [];
}
