/**
 * "Continue on another device" (flag api.mobile_practitioner). Pairing never signs anyone in: the PC must already be signed in as the same user.
 * Pairing: the PC creates it, the phone claims the code (QR or typed) and confirms the number the PC shows. Transfers move "where I am" across a link.
 * Drafts: server autosave with ETag / If-Match (412 on conflict) and a 60 s editing lease renewed by heartbeat.
 */
import { newIdempotencyKey, type ApiClient } from '../api/client';

const e = encodeURIComponent;
const H = '/api/v1/platform/handoff';
const OC = '/api/v1/outpatient-clinical';
export type ResourceType = 'encounter' | 'treatment' | 'progress_note';
export type Device = 'pc' | 'phone';
const draftBase: Record<ResourceType, string> = { encounter: 'encounters', treatment: 'treatments', progress_note: 'progress-notes' };

export const handoffPaths = {
  pairings: `${H}/pairings`,
  pairing: (id: string) => `${H}/pairings/${e(id)}`,
  claim: `${H}/pairings/claim`,
  approve: (id: string) => `${H}/pairings/${e(id)}/approve`,
  deny: (id: string) => `${H}/pairings/${e(id)}/deny`,
  links: `${H}/links`,
  revoke: (id: string) => `${H}/links/${e(id)}/revocation`,
  revokeAll: `${H}/links/revocation-all`,
  transfers: `${H}/transfers`,
  pending: `${H}/transfers/pending`,
  accept: (id: string) => `${H}/transfers/${e(id)}/acceptance`,
  draft: (type: ResourceType, id: string) => `${OC}/${draftBase[type]}/${e(id)}/draft`,
  lease: (type: ResourceType, id: string) => `${OC}/${draftBase[type]}/${e(id)}/draft/lease`,
} as const;

export interface PcInfo { browser: string; os: string; label: string; ip: string | null; requestedAt: string | null }
export interface Claim { pairingId: string; expiresAt: string; pc: PcInfo; choices: number[] }
export interface DeviceLink {
  linkId: string; pcLabel: string; pcBrowser: string | null; pcOs: string | null; phoneLabel: string | null; createdAt: string; expiresAt: string;
  revokedAt: string | null; currentSession: boolean; version: number;
}
export interface PairingStatus { pairingId: string; status: 'pending' | 'claimed' | 'approved' | 'denied' | 'burned' | 'expired'; expiresAt: string; phoneLabel: string | null; linkId: string | null; version: number }
export interface Transfer {
  transferId: string; linkId: string; target: Device; resource: { type: ResourceType; id: string; version: number }; step: string | null; facilityId: string | null;
  createdAt: string; expiresAt: string; acceptedAt: string | null; version: number;
}
export interface Lease { deviceLinkId: string; device: Device; deviceLabel: string; expiresAt: string }
export interface Draft<F = Record<string, unknown>> {
  kind: ResourceType; id: string; patientId: string; facilityId: string | null; step: string | null; form: F; status: 'open' | 'submitted' | 'discarded';
  updatedAt: string | null; version: number; lease: Lease | null;
}

export function handoffEndpoints(c: ApiClient, key: () => string = newIdempotencyKey) {
  return {
    claim: (code: string, deviceLabel: string) => c.post<Claim>(handoffPaths.claim, { code, deviceLabel }),
    approve: (pairingId: string, number: number) => c.post<DeviceLink>(handoffPaths.approve(pairingId), { number }),
    deny: (pairingId: string) => c.post<PairingStatus>(handoffPaths.deny(pairingId)),
    links: () => c.get<{ items: DeviceLink[] }>(handoffPaths.links),
    revoke: (linkId: string) => c.post<DeviceLink>(handoffPaths.revoke(linkId)),
    revokeAll: () => c.post<{ revoked: number }>(handoffPaths.revokeAll),
    send: (t: { linkId: string; target: Device; resource: { type: ResourceType; id: string; version: number }; step: string | null }, idem: string = key()) =>
      c.post<Transfer>(handoffPaths.transfers, t, { idempotencyKey: idem }),
    pending: (target: Device) => c.get<{ items: Transfer[] }>(handoffPaths.pending, { target }),
    accept: (transferId: string) => c.post<Transfer>(handoffPaths.accept(transferId)),
    getDraft: <F>(type: ResourceType, id: string) => c.get<Draft<F>>(handoffPaths.draft(type, id)),
    /** version undefined only when starting an encounter / treatment draft. */
    putDraft: <F>(type: ResourceType, id: string, body: { patientId?: string; step: string | null; form: F; status?: 'open' | 'submitted' | 'discarded' }, version?: number) =>
      c.put<Draft<F>>(handoffPaths.draft(type, id), body, version),
    lease: (type: ResourceType, id: string, deviceLinkId: string, takeOver = false) =>
      c.post<Lease>(handoffPaths.lease(type, id), { deviceLinkId, device: 'phone', takeOver }),
  };
}
export type HandoffEndpoints = ReturnType<typeof handoffEndpoints>;
