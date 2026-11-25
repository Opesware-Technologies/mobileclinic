/**
 * Composer file state for one Health Chat thread: picking (camera / library / PDF), client checks against the organisation's policy, upload with
 * progress, cancel and retry, and the offline outbox (flushed on reconnect). See attachments.ts for the flow.
 */
import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Alert } from 'react-native';
import { encrypted, useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import { API_BASE_URL } from '../config';
import { messagingPaths } from './api';
import { checkFile, createFileOutbox, defaultName, DEFAULT_POLICY, formatBytes, uploadFile, UploadError, type FileOutbox, type PendingFile } from './attachments';
import { documentPickerAvailable, pickDocument, pickFromCamera, pickFromLibrary, type PickResult } from './pickers';
import { useMt } from './strings';
import type { ComposerFiles } from './ui';

let outbox: FileOutbox | null = null;
/** One outbox per app session (encrypted cache storage: wiped on every end of session, like the read cache). */
export const chatOutbox = () => (outbox ??= createFileOutbox(encrypted.storage, 'chat-outbox'));

export function useChatFiles(conversationId: string, onFlushed: () => void): ComposerFiles & { clear: () => void; token: string | null } {
  const { api, session, online } = useApp();
  const { lang, mt } = useMt();
  const policyQ = useQuery({ queryKey: ['messaging', 'attachment-policy'], queryFn: () => api.get<typeof DEFAULT_POLICY>(messagingPaths.attachmentPolicy), retry: false, staleTime: 10 * 60_000 });
  const policy = policyQ.data ?? DEFAULT_POLICY;
  const [pending, setPending] = useState<PendingFile[]>([]);
  const [token, setToken] = useState<string | null>(null);
  const aborts = useRef(new Map<string, () => void>());
  useEffect(() => { let live = true; (session?.getAccessToken?.() ?? Promise.resolve(null)).then((t) => { if (live) setToken(t); }).catch(() => undefined); return () => { live = false; }; }, [session, pending.length]);

  const patch = (id: string, p: Partial<PendingFile>) => setPending((l) => l.map((f) => (f.localId === id ? { ...f, ...p } : f)));

  const start = useCallback(async (f: PendingFile) => {
    patch(f.localId, { status: 'uploading', progress: 0, error: undefined });
    const t = await (session?.getAccessToken?.() ?? Promise.resolve(null)).catch(() => null);
    const h = uploadFile({ url: `${API_BASE_URL}${messagingPaths.upload(conversationId)}`, token: t, uri: f.uri, type: f.type, name: f.name, idempotencyKey: f.key,
      onProgress: (p) => patch(f.localId, { progress: p }) });
    aborts.current.set(f.localId, h.abort);
    try {
      const a = await h.promise;
      patch(f.localId, { status: 'done', progress: 1, attachmentId: a.id });
    } catch (e) {
      const st = e instanceof UploadError ? e.status : undefined;
      const cancelled = e instanceof UploadError && e.message === 'cancelled';
      if (cancelled) setPending((l) => l.filter((x) => x.localId !== f.localId));
      else patch(f.localId, st === 0 ? { status: 'waiting', progress: 0 } : { status: 'failed', error: e instanceof Error ? e.message : String(e), errorStatus: st });
    } finally { aborts.current.delete(f.localId); }
  }, [conversationId, session]);  

  const add = useCallback(async (src: 'camera' | 'library' | 'document') => {
    let r: PickResult;
    try { r = src === 'camera' ? await pickFromCamera() : src === 'library' ? await pickFromLibrary() : await pickDocument(); } catch { return; }
    if (r.kind === 'denied') { Alert.alert(mt('attachMenu'), mt(src === 'camera' ? 'cameraDenied' : 'libraryDenied')); return; }
    if (r.kind === 'unavailable') { Alert.alert(mt('attachDocument'), mt('needsAppUpdate')); return; }
    if (r.kind !== 'picked') return;
    const c = checkFile(policy, { mimeType: r.file.mimeType, name: r.file.name, size: r.file.size }, pending.length);
    if (!c.ok) {
      const msg = c.reason === 'size' ? mt('fileTooBig', { size: formatBytes(policy.maxBytes, lang) }) : c.reason === 'heic' ? mt('fileHeic')
        : c.reason === 'disabled' ? mt('fileDisabled') : c.reason === 'count' ? mt('fileTooMany', { n: policy.maxPerMessage }) : mt('fileWrongType');
      Alert.alert(mt('attachMenu'), msg);
      return;
    }
    const f: PendingFile = { localId: newIdempotencyKey(), uri: r.file.uri, name: r.file.name ?? defaultName(c.type), type: c.type, kind: c.kind, size: r.file.size,
      key: newIdempotencyKey(), status: 'waiting', progress: 0 };
    setPending((l) => [...l, f]);
    if (online) void start(f);
  }, [policy, pending.length, online, start, mt, lang]);

  // back online: start waiting uploads in the composer, and flush the outbox (queued messages with files)
  useEffect(() => {
    if (!online) return;
    pending.filter((f) => f.status === 'waiting').forEach((f) => void start(f));
    void flushOutbox(api, session).then((r) => { if (r.sent) onFlushed(); }).catch(() => undefined);
  }, [online]); // eslint-disable-line react-hooks/exhaustive-deps

  return useMemo(() => ({
    policy, documentAvailable: documentPickerAvailable(), pending, online, token,
    add: (s) => void add(s),
    cancel: (id) => aborts.current.get(id)?.(),
    retry: (id) => { const f = pending.find((x) => x.localId === id); if (f) void start(f); },
    remove: (id) => { aborts.current.get(id)?.(); setPending((l) => l.filter((x) => x.localId !== id)); },
    clear: () => setPending([]),
  }), [policy, pending, online, token, add, start]);
}

/** Uploads the outbox's files and sends their messages through the regular create path (same Idempotency-Keys as when queued). */
export async function flushOutbox(api: ReturnType<typeof useApp>['api'], session: ReturnType<typeof useApp>['session']) {
  return chatOutbox().flush(
    async (f, conversationId) => {
      const t = await (session?.getAccessToken?.() ?? Promise.resolve(null)).catch(() => null);
      return (await uploadFile({ url: `${API_BASE_URL}${messagingPaths.upload(conversationId)}`, token: t, uri: f.uri, type: f.type, name: f.name, idempotencyKey: f.key }).promise).id;
    },
    async (j, ids) => { await api.create(messagingPaths.messages(j.conversationId), { ...j.message, attachments: ids }, j.messageKey); },
  );
}
