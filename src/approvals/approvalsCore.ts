/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Approvals (maker-checker): one list of pending drafts from several sources (clinic tariffs, pay changes, platform changes).
 * A source is an object with list/approve/reject; the screen knows nothing about URLs. The real sources are added after the server
 * PRs merge (TODO: #187 tariff-changes, #188 pay, #195 platform); until then `unavailableSource` says so, nothing is invented.
 */
import { ApiProblem } from '../api/opesClient';
import { toProblemInfo } from '../api/apiCommon';

export type ApprovalKind = 'tariff' | 'pay' | 'platform';
export interface PendingDraft {
  id: string; kind: ApprovalKind; subject: string; summary: string; madeBy: string; madeAt?: string;
}
export interface ApprovalSource {
  kind: ApprovalKind;
  /** false = the server endpoint is not available (flag OFF or not yet merged). */
  available: boolean;
  list(): Promise<PendingDraft[]>;
  approve(id: string): Promise<void>;
  reject(id: string, reason: string): Promise<void>;
}

export const unavailableSource = (kind: ApprovalKind): ApprovalSource => ({
  kind, available: false, list: async () => [], approve: async () => { throw new Error('unavailable'); }, reject: async () => { throw new Error('unavailable'); },
});

export function validateRejectReason(reason: string): string | null {
  return reason.trim().length < 3 ? 'reason' : null;
}

/** 'sod' when the server refused because the approver is the maker (409 SEPARATION_OF_DUTIES); else the readable server message. */
export function describeApprovalError(e: unknown): { code: 'sod' | 'other'; message: string } {
  if (e instanceof ApiProblem && e.status === 409) {
    const p = e.problem as unknown as { code?: string; type?: string; title?: string; detail?: string } | undefined;
    const hay = `${p?.code ?? ''} ${p?.type ?? ''} ${p?.title ?? ''} ${p?.detail ?? ''}`;
    if (/SEPARATION[_ ]OF[_ ]DUTIES/i.test(hay)) return { code: 'sod', message: p?.detail || '' };
  }
  return { code: 'other', message: toProblemInfo(e).message };
}
