/**
 * Health Chat file attachments (images and PDFs): client-side checks, compression settings, upload with progress / cancel, and an offline outbox.
 *
 * Flow (server: ChatAttachmentService): upload each file into the conversation (raw bytes, Idempotency-Key), then send the message with the returned ids.
 * The server re-checks everything (magic bytes, size, type policy), re-encodes images (EXIF/GPS dropped) and re-authorises every read.
 *
 * Images are compressed by the picker (JPEG, quality {@link IMAGE_QUALITY}; HEIC is converted to JPEG by the picker). Resizing before upload would need
 * expo-image-manipulator (a native module, not in this APK): the server scales anything above 4096 px instead.
 *
 * Offline: the existing write queue (offline/queue.ts) stores JSON only, so file bytes cannot go in it. Files picked while offline stay in the app's private
 * cache (picker output; never public storage) and are listed in this outbox (metadata only, encrypted storage); on reconnect each file is uploaded with its
 * ORIGINAL Idempotency-Key and the message then goes through the existing queue path (submitOrQueue) with the attachment ids.
 */
import type { AttachmentPolicy, AttachmentView } from './api';

export const IMAGE_QUALITY = 0.7;
export const DEFAULT_POLICY: AttachmentPolicy = {
  maxBytes: 10 * 1024 * 1024, imagesEnabled: true, documentsEnabled: true, imageTypes: ['image/jpeg', 'image/png'], documentTypes: ['application/pdf'],
  maxPerMessage: 5, maxImageSide: 4096, sharePatientData: false, shareOther: false, version: 0,
};

export type FileType = 'image/jpeg' | 'image/png' | 'application/pdf';
export type CheckFail = 'type' | 'size' | 'heic' | 'disabled' | 'count';
export type FileCheck = { ok: true; type: FileType; kind: 'image' | 'document' } | { ok: false; reason: CheckFail };

/** Type from the picker's mime type, else from the file extension. */
export function fileTypeOf(mime: string | null | undefined, name: string | null | undefined): FileType | 'heic' | null {
  const m = ((mime ?? '').toLowerCase().split(';')[0] ?? '').trim();
  const n = (name ?? '').toLowerCase();
  if (m === 'image/heic' || m === 'image/heif' || /\.(heic|heif)$/.test(n)) return 'heic';
  if (m === 'image/jpeg' || m === 'image/jpg' || (!m && /\.(jpe?g)$/.test(n))) return 'image/jpeg';
  if (m === 'image/png' || (!m && n.endsWith('.png'))) return 'image/png';
  if (m === 'application/pdf' || (!m && n.endsWith('.pdf'))) return 'application/pdf';
  return null;
}

/** Client-side pre-check against the tenant policy (the server checks again). {@code already}: files already in the composer. */
export function checkFile(policy: AttachmentPolicy, f: { mimeType?: string | null; name?: string | null; size?: number | null }, already = 0): FileCheck {
  if (already >= policy.maxPerMessage) return { ok: false, reason: 'count' };
  const t = fileTypeOf(f.mimeType, f.name);
  if (t === 'heic') return { ok: false, reason: 'heic' };
  if (!t) return { ok: false, reason: 'type' };
  const kind = t === 'application/pdf' ? 'document' : 'image';
  if (kind === 'image' ? !policy.imagesEnabled : !policy.documentsEnabled) return { ok: false, reason: 'disabled' };
  if (f.size != null && f.size > policy.maxBytes) return { ok: false, reason: 'size' };
  return { ok: true, type: t, kind };
}

/** "2.4 MB" / "2,4 Mo". */
export function formatBytes(n: number, lang: 'en' | 'fr'): string {
  const fr = lang === 'fr';
  const fmt = (v: number) => (fr ? v.toFixed(1).replace('.', ',') : v.toFixed(1)).replace(/[.,]0$/, '');
  if (n < 1024) return `${n} ${fr ? 'o' : 'B'}`;
  if (n < 1024 * 1024) return `${fmt(n / 1024)} ${fr ? 'Ko' : 'KB'}`;
  return `${fmt(n / (1024 * 1024))} ${fr ? 'Mo' : 'MB'}`;
}

/** Name shown for a file without one (camera photos). */
export const defaultName = (type: FileType, now = new Date()) =>
  `${type === 'application/pdf' ? 'document' : 'photo'}-${now.toISOString().slice(0, 19).replace(/[-:T]/g, '')}.${type === 'image/png' ? 'png' : type === 'application/pdf' ? 'pdf' : 'jpg'}`;

// ---- pending files in the composer ----
export type PendingStatus = 'waiting' | 'uploading' | 'done' | 'failed';
export interface PendingFile {
  localId: string; uri: string; name: string; type: FileType; kind: 'image' | 'document'; size: number | null;
  /** Kept across retries and the offline outbox so a replay never creates a duplicate. */
  key: string;
  status: PendingStatus; progress: number; attachmentId?: string; error?: string; errorStatus?: number;
}

export const allUploaded = (files: readonly PendingFile[]) => files.every((f) => f.status === 'done' && !!f.attachmentId);
export const anyFailed = (files: readonly PendingFile[]) => files.some((f) => f.status === 'failed');
/** A refused upload (4xx except 408/429) is not retried automatically: the user removes it or changes it. */
export const isPermanent = (status: number | undefined) => status != null && status >= 400 && status < 500 && status !== 408 && status !== 429;

// ---- upload with progress ----
export interface UploadHandle { promise: Promise<AttachmentView>; abort: () => void }
export class UploadError extends Error {
  constructor(public status: number, public detail: string) { super(detail); }
}
type XhrLike = {
  open(m: string, u: string): void; setRequestHeader(k: string, v: string): void; send(b: unknown): void; abort(): void;
  upload?: { onprogress: ((e: { loaded: number; total: number }) => void) | null };
  onload: (() => void) | null; onerror: (() => void) | null; onabort: (() => void) | null; status: number; responseText: string;
};

/** Uploads a local file (picker output in the app's private cache) as raw bytes, reporting progress 0..1. */
export function uploadFile(o: {
  url: string; token: string | null; uri: string; type: FileType; name: string; idempotencyKey: string; onProgress?: (p: number) => void;
  fetchImpl?: typeof fetch; xhrFactory?: () => XhrLike;
}): UploadHandle {
  let xhr: XhrLike | null = null;
  let aborted = false;
  const promise = (async () => {
    const blob = await (await (o.fetchImpl ?? fetch)(o.uri)).blob();
    if (aborted) throw new UploadError(0, 'cancelled');
    return new Promise<AttachmentView>((resolve, reject) => {
      const x = (o.xhrFactory ?? (() => new XMLHttpRequest() as unknown as XhrLike))();
      xhr = x;
      x.open('POST', o.url);
      x.setRequestHeader('Content-Type', o.type);
      x.setRequestHeader('Idempotency-Key', o.idempotencyKey);
      x.setRequestHeader('X-File-Name', encodeURIComponent(o.name));
      x.setRequestHeader('Accept', 'application/json, application/problem+json');
      if (o.token) x.setRequestHeader('Authorization', `Bearer ${o.token}`);
      if (x.upload) x.upload.onprogress = (e) => { if (e.total > 0) o.onProgress?.(Math.min(1, e.loaded / e.total)); };
      x.onload = () => {
        let body: Record<string, unknown> = {};
        try { body = x.responseText ? JSON.parse(x.responseText) : {}; } catch { /* not JSON */ }
        if (x.status >= 200 && x.status < 300) { o.onProgress?.(1); resolve(body as unknown as AttachmentView); }
        else reject(new UploadError(x.status, typeof body.detail === 'string' ? body.detail : `HTTP ${x.status}`));
      };
      x.onerror = () => reject(new UploadError(0, 'network'));
      x.onabort = () => reject(new UploadError(0, 'cancelled'));
      x.send(blob);
    });
  })();
  return { promise, abort: () => { aborted = true; xhr?.abort(); } };
}

// ---- offline outbox ----
export interface OutboxJob {
  id: string; conversationId: string; createdAt: number;
  /**
   * The message to send once every file is uploaded (same shape as SendBody without attachments). A patient chat's purpose travels with it, so a
   * file-only message queued offline still states why patient data is shared (#356).
   */
  message: { body: string | null; priority: 'routine' | 'urgent' | 'stat'; template: string | null; fields: Record<string, string> | null; items: { type: string; id: string }[];
    purposeCode?: string | null; purposeText?: string | null };
  messageKey: string;
  files: PendingFile[];
}
export interface KV { getItem(k: string): Promise<string | null>; setItem(k: string, v: string): Promise<void> }

export function createFileOutbox(storage: KV, keyName = 'mb.chat-outbox') {
  let jobs: OutboxJob[] | null = null;
  const load = async () => { if (!jobs) { try { jobs = JSON.parse((await storage.getItem(keyName)) ?? '[]') as OutboxJob[]; } catch { jobs = []; } } return jobs; };
  const save = async () => { await storage.setItem(keyName, JSON.stringify(jobs ?? [])); };
  return {
    list: async (conversationId?: string) => (await load()).filter((j) => !conversationId || j.conversationId === conversationId),
    add: async (j: OutboxJob) => { (await load()).push(j); await save(); },
    remove: async (id: string) => { jobs = (await load()).filter((j) => j.id !== id); await save(); },
    update: async (j: OutboxJob) => { jobs = (await load()).map((x) => (x.id === j.id ? j : x)); await save(); },
    /**
     * Uploads the files of every job (in order) and sends its message. A transient failure stops the run (try again on the next reconnect);
     * a permanent refusal marks the file failed and leaves the job for the user (shown in the thread with retry / remove).
     */
    async flush(upload: (f: PendingFile, conversationId: string) => Promise<string>, send: (j: OutboxJob, ids: string[]) => Promise<void>): Promise<{ sent: number; blocked: boolean }> {
      let sent = 0;
      for (const j of [...(await load())]) {
        if (j.files.some((f) => f.status === 'failed' && isPermanent(f.errorStatus))) continue;
        for (const f of j.files) {
          if (f.status === 'done' && f.attachmentId) continue;
          try { f.attachmentId = await upload(f, j.conversationId); f.status = 'done'; f.progress = 1; }
          catch (e) {
            const st = e instanceof UploadError ? e.status : undefined;
            f.status = 'failed'; f.error = e instanceof Error ? e.message : String(e); f.errorStatus = st;
            await this.update(j);
            if (!isPermanent(st)) return { sent, blocked: true };
            break;
          }
          await this.update(j);
        }
        if (!allUploaded(j.files)) continue;
        await send(j, j.files.map((f) => f.attachmentId!));
        await this.remove(j.id);
        sent++;
      }
      return { sent, blocked: false };
    },
  };
}
export type FileOutbox = ReturnType<typeof createFileOutbox>;
