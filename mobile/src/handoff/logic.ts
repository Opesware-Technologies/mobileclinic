/** Pure helpers of "Continue on another device" (no React, no network): unit-tested in __tests__/handoff.test.ts. */
import { ApiProblem } from '../api/problem';
import type { Draft, Lease, ResourceType, Transfer } from './api';

export const CROCKFORD = /^[0-9A-HJKMNP-TV-Z]{8}$/;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Crockford base32 as the server reads it: case-insensitive, spaces / hyphens ignored, O->0, I/L->1. Null when not an 8-character code. */
export function normalizeCode(raw: string | null | undefined): string | null {
  if (!raw || raw.length > 32) return null;
  const c = raw.toUpperCase().replace(/[\s-]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');
  return CROCKFORD.test(c) ? c : null;
}

/** "ABCD-EFGH" for display and reading aloud. */
export const formatCode = (c: string) => (c.length === 8 ? `${c.slice(0, 4)}-${c.slice(4)}` : c);

/**
 * What a scanned QR / opened deep link carries: medicabria://pair?p=<pairingId>&c=<code>. A bare 8-character code (typed into a QR by hand) is accepted
 * too. Anything else (a wristband, a document code, another app's link) is null: the phone never sends it anywhere.
 */
export function parsePairLink(text: string | null | undefined): { pairingId: string | null; code: string } | null {
  if (!text) return null;
  const t = text.trim();
  const bare = normalizeCode(t);
  if (bare && !t.includes(':')) return { pairingId: null, code: bare };
  const m = /^medicabria:\/\/\/?pair\?(.*)$/i.exec(t);
  if (!m) return null;
  const q = new Map<string, string>();
  for (const part of m[1]!.split('&')) {
    const [k, v = ''] = part.split('=');
    if (k) { try { q.set(k, decodeURIComponent(v)); } catch { return null; } }
  }
  const code = normalizeCode(q.get('c'));
  if (!code) return null;
  const p = q.get('p') ?? null;
  return { pairingId: p && UUID.test(p) ? p.toLowerCase() : null, code };
}

/** Whose turn it is to edit: nobody holds a live lease, this phone (this link's phone end) does, or another device does. */
export function leaseState(lease: Lease | null | undefined, myLinkId: string | null, nowMs: number): 'none' | 'mine' | 'other' {
  if (!lease || Date.parse(lease.expiresAt) <= nowMs) return 'none';
  return lease.device === 'phone' && lease.deviceLinkId === myLinkId ? 'mine' : 'other';
}

/** Where an accepted transfer opens on the phone; null when the item can only be continued on a PC (no mobile form for it yet). */
export function transferRoute(t: Pick<Transfer, 'resource' | 'step'>): { pathname: string; params: Record<string, string> } | null {
  switch (t.resource.type) {
    case 'progress_note': return { pathname: '/(staff)/progress-note', params: { noteId: t.resource.id, ...(t.step ? { step: t.step } : {}) } };
    case 'encounter': return { pathname: '/(staff)/encounter/[id]', params: { id: t.resource.id } };
    default: return null;
  }
}

/** The newest still-active link (the PC most recently paired) is the default target. */
export function defaultLink<L extends { linkId: string; createdAt: string; expiresAt: string; revokedAt: string | null }>(links: L[], nowMs: number): L | null {
  return links.filter((l) => !l.revokedAt && Date.parse(l.expiresAt) > nowMs).sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))[0] ?? null;
}

export type SaveOutcome<F> =
  | { kind: 'saved'; draft: Draft<F> }
  | { kind: 'offline' }
  | { kind: 'conflict' }
  | { kind: 'error'; error: unknown };

/**
 * One server autosave: PUT with If-Match = the version this device last saw. 412 = someone saved on another device since (the screen offers to reload,
 * the local encrypted draft is kept); a network failure = keep it locally and push again on reconnect.
 */
export async function saveDraftOnce<F>(put: (version: number | undefined) => Promise<Draft<F>>, version: number | undefined): Promise<SaveOutcome<F>> {
  try {
    return { kind: 'saved', draft: await put(version) };
  } catch (e) {
    if (e instanceof ApiProblem && e.status === 412) return { kind: 'conflict' };
    if (e instanceof ApiProblem) return { kind: 'error', error: e };
    return { kind: 'offline' };
  }
}

export const RESOURCE_TYPES: ResourceType[] = ['encounter', 'treatment', 'progress_note'];
