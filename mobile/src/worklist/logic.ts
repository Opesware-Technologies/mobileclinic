/** Pure worklist helpers (segments, ordering, offline-complete overlay). */
import type { WorklistItem, WorklistStatus } from '../api/worklist';
import type { QueuedWrite } from '../offline/queue';

export type Segment = 'todo' | 'in_progress' | 'done';
export const SEGMENTS: Segment[] = ['todo', 'in_progress', 'done'];

export function statusesFor(s: Segment): WorklistStatus[] {
  return s === 'todo' ? ['TODO'] : s === 'in_progress' ? ['IN_PROGRESS'] : ['DONE'];
}

const RANK = { critical: 0, high: 1, routine: 2 } as const;
/** Open items: most urgent first, then oldest first. Done history keeps the server order (newest first). */
export function orderItems(items: WorklistItem[], s: Segment): WorklistItem[] {
  if (s === 'done') return items;
  return [...items].sort((a, b) => RANK[a.priority] - RANK[b.priority] || a.createdAt.localeCompare(b.createdAt));
}

/** Item ids with a pending (not yet sent) offline completion: shown as done locally and hidden from the open segments. */
export function pendingCompletions(queue: readonly QueuedWrite[]): Set<string> {
  return new Set(queue.filter((w) => w.kind === 'worklist_complete' && w.status === 'pending' && w.refId).map((w) => w.refId!));
}

export function visible(items: WorklistItem[], s: Segment, pending: Set<string>): WorklistItem[] {
  return s === 'done' ? items : items.filter((i) => !pending.has(i.id));
}
