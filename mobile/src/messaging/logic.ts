/** Pure helpers of secure messaging (unit tested). */
import type { ChatMessage, Priority, Template } from './api';

export const PRIORITIES: Priority[] = ['routine', 'urgent', 'stat'];
export const TEMPLATES: Template[] = ['sbar', 'consult_request', 'result_notification', 'handover_note', 'callback_request'];

/** Fields per structured template, in display order (mirrors ClinicalMessagingService.TEMPLATES). */
export const TEMPLATE_FIELDS: Record<Template, string[]> = {
  sbar: ['situation', 'background', 'assessment', 'recommendation'],
  consult_request: ['question', 'urgency', 'reason', 'specialty'],
  result_notification: ['summary', 'action'],
  handover_note: ['summary', 'outstanding', 'risks'],
  callback_request: ['reason', 'callbackBy', 'extension'],
};
export const REQUIRED_FIELDS: Record<Template, string[]> = {
  sbar: ['situation', 'recommendation'], consult_request: ['question', 'urgency', 'reason'], result_notification: ['summary'], handover_note: ['summary'], callback_request: ['reason'],
};

/** Mirrors the server: urgent/STAT and consult requests need an acknowledgement. */
export const requiresAck = (priority: Priority, template: Template | null | undefined) => priority !== 'routine' || template === 'consult_request';

/** A consult's urgency raises the message priority (never lowers it). */
export function effectivePriority(priority: Priority, template: Template | null | undefined, fields: Record<string, string> | null | undefined): Priority {
  if (template !== 'consult_request') return priority;
  const u = fields?.urgency as Priority | undefined;
  return u && PRIORITIES.indexOf(u) > PRIORITIES.indexOf(priority) ? u : priority;
}

/** Missing required template fields (empty list = ready to send). */
export function missingFields(template: Template | null | undefined, fields: Record<string, string>): string[] {
  if (!template) return [];
  return REQUIRED_FIELDS[template].filter((k) => !(fields[k] ?? '').trim());
}

export function canSend(text: string, template: Template | null, fields: Record<string, string>, items: number): boolean {
  if (template) return missingFields(template, fields).length === 0;
  return text.trim().length > 0 || items > 0;
}

/** Needs MY acknowledgement: requires ack, not mine, not acknowledged by me. */
export const awaitingMyAck = (m: ChatMessage) => m.kind === 'user' && m.requiresAck && !m.mine && !m.myAckAt;

/** Oldest first for display; de-duplicated by id (polling pages may overlap). */
export function mergeMessages(...pages: ChatMessage[][]): ChatMessage[] {
  const by = new Map<string, ChatMessage>();
  for (const p of pages) for (const m of p) by.set(m.id, m);
  return [...by.values()].sort((a, b) => a.seq - b.seq);
}

/** System messages carry "escalated:<name>" or "break_glass:<name>" (emergency access; localised by the app). */
export function systemText(body: string | null): { kind: 'escalated' | 'break_glass'; name: string } | null {
  if (body?.startsWith('escalated:')) return { kind: 'escalated', name: body.slice('escalated:'.length) };
  if (body?.startsWith('break_glass:')) return { kind: 'break_glass', name: body.slice('break_glass:'.length) };
  return null;
}

/** Break-glass purpose bounds (server: 10-500 characters after trimming). */
export const breakGlassPurposeOk = (s: string) => s.trim().length >= 10 && s.trim().length <= 500;

/** Polling interval: faster while a conversation with unacknowledged urgent traffic is open. */
export const pollMs = (open: boolean, urgentPending: boolean) => (!open ? 30_000 : urgentPending ? 5_000 : 10_000);
