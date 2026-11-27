/**
 * Per-person worklist API (/api/v1/outpatient-clinical/worklist/mine, flag api.outpatient_clinical). Only the caller's own items are returned; a source
 * link is NOT a grant: opening it goes through the source endpoint, which may answer 403.
 */
import type { ApiClient } from './client';

const e = encodeURIComponent;
const base = '/api/v1/outpatient-clinical/worklist/mine';

/** Server role set (WorklistService.ROLES): clinical staff, never cashier. */
export const WORKLIST_ROLES: readonly string[] = ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer'];

export type WorklistStatus = 'TODO' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED';
export type WorklistSourceType = 'lab_result' | 'imaging_result' | 'prescription' | 'referral' | 'handover_item' | 'task' | 'chat_message';
export type WorklistPriority = 'critical' | 'high' | 'routine';

export interface WorklistItem {
  id: string; facilityId: string | null; patientId: string; sourceType: WorklistSourceType | null; sourceId: string | null; sourceVersion: string | null;
  origin: 'result_loop' | 'chat' | 'manual' | 'rule'; priority: WorklistPriority; status: WorklistStatus; legacyTaskType: string; summaryEn: string; summaryFr: string;
  conversationId: string | null; chatMessageId: string | null; acknowledgedAt: string | null; acknowledgedBy: string | null; startedAt: string | null;
  completedAt: string | null; completedBy: string | null; completionNote: string | null; createdAt: string; updatedAt: string; version: number;
}
export interface WorklistPage { items: WorklistItem[]; nextCursor: string | null }
export interface WorklistLink { id: string; type: 'chat_message' | 'result_ack' | 'note'; refId: string; createdBy: string; createdAt: string }
export interface WorklistDetail {
  item: WorklistItem; chat: { conversationId: string; messageId: string; href: string } | null;
  source: { type: string; id: string; version: string | null; href: string | null } | null; links: WorklistLink[];
}
export interface WorklistQuery { status?: WorklistStatus[]; type?: WorklistSourceType; priority?: WorklistPriority; patientId?: string; from?: string; to?: string; cursor?: string; limit?: number }

export const worklistPaths = {
  mine: base,
  item: (id: string) => `${base}/${e(id)}`,
  start: (id: string) => `${base}/${e(id)}/start`,
  complete: (id: string) => `${base}/${e(id)}/complete`,
  reassign: (id: string) => `${base}/${e(id)}/reassign`,
};

export function worklistApi(c: ApiClient) {
  return {
    mine: (q: WorklistQuery = {}) => c.get<WorklistPage>(worklistPaths.mine, {
      status: q.status?.length ? q.status.join(',') : undefined, type: q.type, priority: q.priority, patientId: q.patientId, from: q.from, to: q.to, cursor: q.cursor, limit: q.limit ?? 30,
    }),
    get: (id: string) => c.get<WorklistDetail>(worklistPaths.item(id)),
    start: (id: string, version: number) => c.post<WorklistItem>(worklistPaths.start(id), undefined, { ifMatch: version }),
    complete: (id: string, version: number, key: string, note?: string | null) => c.post<WorklistItem>(worklistPaths.complete(id), { note: note ?? null }, { ifMatch: version, idempotencyKey: key }),
    reassign: (id: string, version: number, key: string, assignee: string) => c.post<WorklistItem>(worklistPaths.reassign(id), { assignee }, { ifMatch: version, idempotencyKey: key }),
  };
}
export type WorklistApi = ReturnType<typeof worklistApi>;
