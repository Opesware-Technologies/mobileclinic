/**
 * Secure clinical messaging API (staff: /patient-engagement/clinical-messaging; patient portal: /patient-engagement/portal/...).
 * Polling uses ETag / If-None-Match (304 = unchanged, the cached copy is returned). No websockets in this phase: a push with a generic key
 * (message.new / message.urgent / message.stat) only tells the app to poll. Quoted items are references; content is fetched per reader.
 */
import type { ApiClient } from '../api/client';
import { newIdempotencyKey } from '../api/client';

const base = '/api/v1/patient-engagement/clinical-messaging';

/**
 * Server role set of clinical messaging (ClinicalMessagingService.STAFF_ROLES). feat/rbac-tightening: no cashier (no billing-only channel exists) and no
 * admin (an admin reads one patient's care-team conversation only through a break-glass session, not from this tab); + ward_nurse.
 */
export const MESSAGING_ROLES: readonly string[] = ['clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician', 'radiographer'];
const e = encodeURIComponent;

export type Priority = 'routine' | 'urgent' | 'stat';
export type ConversationKind = 'direct' | 'group' | 'care_team' | 'department' | 'consult';
export type Template = 'sbar' | 'consult_request' | 'result_notification' | 'handover_note' | 'callback_request';

export interface Member { actorId: string; displayName: string; joinedAt: string; joinedReason: string; muted: boolean; historyFrom?: string | null }
export interface OnCall { id: string; facilityId: string | null; roleLabel: string; staffActor: string; staffName: string; startsAt: string; endsAt: string }
export interface Conversation {
  id: string; facilityId: string | null; kind: ConversationKind; title: string; patientId: string | null; encounterId: string | null; department: string | null;
  createdBy: string; createdAt: string; lastMessageAt: string; version: number; muted: boolean; members: Member[]; routedTo: OnCall[];
}
export interface ConversationSummary {
  id: string; kind: ConversationKind; title: string; patientId: string | null; department: string | null; lastMessageAt: string;
  unread: number; unreadUrgent: number; muted: boolean; lastSenderName: string | null; lastPriority: Priority | null;
}
export interface SummaryPage { items: ConversationSummary[]; nextCursor: string | null; totalUnread: number }
export interface ItemRefView { position: number; label: string }
export interface AckView { actorId: string; name: string; ackAt: string }
export interface ChatMessage {
  id: string; conversationId: string; seq: number; senderActor: string; senderName: string; kind: 'user' | 'system'; body: string | null; priority: Priority;
  template: Template | null; fields: Record<string, string> | null; requiresAck: boolean; sentAt: string; mine: boolean; readCount: number; acks: AckView[];
  myReadAt: string | null; myAckAt: string | null; escalated: boolean; chartedNoteId: string | null; chartedAt: string | null; items: ItemRefView[];
  /** Files (images / PDF); absent on servers before the attachments release. */
  attachments?: AttachmentView[];
}
/** A Health Chat file. canShare: the organisation allows a copy outside the app (download / share) for this chat. */
export interface AttachmentView {
  id: string; conversationId: string; messageId: string | null; kind: 'image' | 'document'; contentType: 'image/jpeg' | 'image/png' | 'application/pdf'; fileName: string;
  byteSize: number; width: number | null; height: number | null; uploaderActor: string; uploaderName: string; uploadedAt: string; hasThumbnail: boolean; canShare: boolean;
}
export interface AttachmentPolicy {
  maxBytes: number; imagesEnabled: boolean; documentsEnabled: boolean; imageTypes: string[]; documentTypes: string[]; maxPerMessage: number; maxImageSide: number;
  sharePatientData: boolean; shareOther: boolean; version: number;
}
export interface MessagePage { items: ChatMessage[]; oldestSeq: number | null; newestSeq: number | null }
export interface StaffEntry { actorId: string; displayName: string; title: string | null; department: string | null; staffNumber: string | null; facilityId: string | null }
export interface OpenedItem {
  cleared: boolean; type: string | null; label: string; id: string | null; quotedVersion: string | null; currentVersion: string | null; changedSinceQuoted: boolean | null;
  title: string | null; content: Record<string, unknown> | null;
}
export interface ItemInput { type: string; id: string }
export interface SendBody { body?: string | null; priority: Priority; template?: Template | null; fields?: Record<string, string> | null; items?: ItemInput[]; attachments?: string[];
  /** Why patient data is shared (required by the server when the chat has a patient or an item is quoted); purposeText when the purpose requires it. */
  purposeCode?: string | null; purposeText?: string | null }
export interface DisclosurePurpose { code: string; label: string; requiresText: boolean; active: boolean; position?: number }
export interface PurposeList { purposes: DisclosurePurpose[]; version: number; configured: boolean; builtIn?: boolean }
export type ResolutionStatus = 'resolved' | 'not_needed';
export interface DisclosureRow { id: string; recipientActor: string; purposeCode: string | null; resolutionStatus: string; resolvedAt: string | null; resolvedBy: string | null }
export interface CreateBody { kind: ConversationKind; title?: string | null; facilityId?: string | null; patientId?: string | null; encounterId?: string | null; department?: string | null; members?: { actorId: string; displayName: string }[];
  /** care_team only: emergency access to an existing care team you were not invited to (10-500 chars; audited, members alerted). */
  breakGlassPurpose?: string | null }

/** Built-in purposes (mirrors ClinicalMessagingService.DEFAULT_PURPOSES); labels are localised by code in the app. */
export const BUILT_IN_PURPOSES: DisclosurePurpose[] = (['consult', 'second_opinion', 'handover', 'referral', 'medication_query', 'result_review', 'other'] as const)
  .map((code, position) => ({ code, label: code, requiresText: code === 'other', active: true, position }));

export const messagingPaths = {
  conversations: `${base}/conversations`,
  conversation: (id: string) => `${base}/conversations/${e(id)}`,
  messages: (id: string) => `${base}/conversations/${e(id)}/messages`,
  read: (id: string) => `${base}/conversations/${e(id)}/read`,
  mute: (id: string) => `${base}/conversations/${e(id)}/mute`,
  members: (id: string) => `${base}/conversations/${e(id)}/members`,
  ack: (id: string) => `${base}/messages/${e(id)}/acknowledgements`,
  hide: (id: string) => `${base}/messages/${e(id)}/hide`,
  item: (id: string, pos: number) => `${base}/messages/${e(id)}/items/${pos}`,
  chart: (id: string) => `${base}/messages/${e(id)}/chart-entries`,
  upload: (id: string) => `${base}/conversations/${e(id)}/attachments`,
  attachmentPolicy: `${base}/attachment-policy`,
  attachment: (id: string) => `${base}/attachments/${e(id)}`,
  attachmentContent: (id: string, download = false) => `${base}/attachments/${e(id)}/content${download ? '?download=true' : ''}`,
  attachmentThumb: (id: string) => `${base}/attachments/${e(id)}/thumbnail`,
  directory: `${base}/directory`,
  purposes: `${base}/disclosure-purposes`,
  resolution: (id: string) => `${base}/messages/${e(id)}/disclosures/resolution`,
  onCall: `${base}/on-call`,
  portalItem: (pid: string, mid: string, pos: number) => `/api/v1/patient-engagement/portal/patients/${e(pid)}/messages/${e(mid)}/items/${pos}`,
};

/** Conditional GET: keeps the last ETag + body per path; a 304 returns the cached body. */
export function conditional(c: ApiClient) {
  const cache = new Map<string, { etag: string; body: unknown }>();
  return async function get<T>(path: string, query?: Record<string, string | number | undefined>): Promise<T> {
    const k = path + JSON.stringify(query ?? {});
    const prev = cache.get(k);
    let etag: string | null = null;
    const body = await c.request<T>('GET', path, { query, ifNoneMatch: prev?.etag, onEtag: (t) => { etag = t; } });
    if (body === undefined && prev) return prev.body as T;
    if (etag) cache.set(k, { etag, body });
    return body;
  };
}

export function messagingApi(c: ApiClient) {
  const cget = conditional(c);
  return {
    conversations: () => cget<SummaryPage>(messagingPaths.conversations, { limit: 100 }),
    conversation: (id: string) => c.get<Conversation>(messagingPaths.conversation(id)),
    create: (body: CreateBody, key: string) => c.create<Conversation>(messagingPaths.conversations, body, key),
    messages: (id: string, beforeSeq?: number) => cget<MessagePage>(messagingPaths.messages(id), { limit: 50, beforeSeq }),
    send: (id: string, body: SendBody, key: string) => c.create<ChatMessage>(messagingPaths.messages(id), body, key),
    markRead: (id: string) => c.post<{ marked: number }>(messagingPaths.read(id)),
    mute: (id: string, muted: boolean) => c.request<Conversation>('PUT', messagingPaths.mute(id), { body: { muted } }),
    addMembers: (id: string, version: number, members: { actorId: string; displayName: string }[], includeHistory = false) =>
      c.post<Conversation>(messagingPaths.members(id), { members, includeHistory }, { ifMatch: version }),
    acknowledge: (id: string) => c.post<ChatMessage>(messagingPaths.ack(id)),
    hide: (id: string) => c.post<void>(messagingPaths.hide(id)),
    openItem: (id: string, pos: number) => c.get<OpenedItem>(messagingPaths.item(id, pos)),
    saveToChart: (id: string, key: string) => c.request<ChatMessage>('POST', messagingPaths.chart(id), { idempotencyKey: key }),
    directory: (q: string, department?: string) => c.get<StaffEntry[]>(messagingPaths.directory, { q: q || undefined, department, limit: 30 }),
    onCall: (department?: string) => c.get<OnCall[]>(messagingPaths.onCall, { department }),
    attachmentPolicy: () => c.get<AttachmentPolicy>(messagingPaths.attachmentPolicy),
    attachment: (id: string) => c.get<AttachmentView>(messagingPaths.attachment(id)),
    /** Tenant purpose list; a 404 (server without the disclosure log yet) falls back to the built-in list. */
    purposes: async (): Promise<PurposeList> => {
      try { return await c.get<PurposeList>(messagingPaths.purposes); } catch (err) {
        if ((err as { status?: number })?.status === 404) return { purposes: BUILT_IN_PURPOSES, version: 0, configured: false, builtIn: true };
        throw err;
      }
    },
    resolveDisclosure: (id: string, status: ResolutionStatus, note?: string | null) =>
      c.post<{ items: DisclosureRow[] }>(messagingPaths.resolution(id), { status, note: note ?? null }, { idempotencyKey: newIdempotencyKey() }),
    openPortalItem: (pid: string, mid: string, pos: number) => c.get<OpenedItem>(messagingPaths.portalItem(pid, mid, pos)),
  };
}
export type MessagingApi = ReturnType<typeof messagingApi>;
