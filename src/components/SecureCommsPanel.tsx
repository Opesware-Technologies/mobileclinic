/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Module 74 secure clinical threads (api.secure_comms only; renders nothing when the flag is OFF so the offline
 * clinician chat is unchanged). The server stamps the sender; a failed read/write is shown, never faked.
 */
import React, { useState } from 'react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createSecureCommsApi, type SecureThread, type SecureThreadPost } from '../api/secureCommsApi';

export const SecureCommsPanel: React.FC = () => {
  const api = useModuleApi('secure_comms', createSecureCommsApi);
  const threads = useApiRead(api, async (a) => (await a.listThreads({ limit: 100 })).items);
  const write = useIdempotentWrite();
  const [title, setTitle] = useState('');
  const [active, setActive] = useState<SecureThread | null>(null);
  const [posts, setPosts] = useState<SecureThreadPost[]>([]);
  const [text, setText] = useState('');
  const [error, setError] = useState<string | null>(null);
  if (!api) return null;

  const fail = (what: string) => (e: unknown) => setError(`${what}: ${problemMessage(e)}`);
  const load = (t: SecureThread) => api.listPosts(t.id, { limit: 100 }).then((p) => setPosts(p.items), fail('Could not load messages'));
  const openThread = (t: SecureThread) => { setActive(t); setError(null); setPosts([]); load(t); };
  const create = () => {
    if (!title.trim()) { setError('A thread title is required.'); return; }
    const input = { title: title.trim() };
    setError(null);
    write(input, (key) => api.createThread(input, key)).then(() => { setTitle(''); threads.reload(); }, fail('Thread not created'));
  };
  const send = () => {
    if (!active || !text.trim()) return;
    const input = { text: text.trim() };
    write(input, (key) => api.postMessage(active.id, input, key)).then(() => { setText(''); load(active); }, fail('Message not sent'));
  };
  const closeThread = () => active && api.closeThread(active.id, active.version).then((t) => { setActive(t); threads.reload(); }, fail('Thread not closed'));

  return (
    <section aria-label="Secure clinical threads" data-testid="secure-comms-panel" className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 className="font-bold">Secure clinical threads (server)</h2>
      {threads.loadError && <div role="alert">Could not load threads: {threads.loadError}</div>}
      {error && <div role="alert">{error}</div>}
      <ul>
        {(threads.items ?? []).map((t) => (
          <li key={t.id}><button type="button" onClick={() => openThread(t)} className="underline">{t.title}{t.open ? '' : ' (closed)'}</button></li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        <input aria-label="Thread title" value={title} onChange={(e) => setTitle(e.target.value)} className="border rounded px-2 py-1" />
        <button type="button" onClick={create} className="px-3 py-1 rounded bg-teal-700 text-white">Start thread</button>
      </div>
      {active && (
        <div className="border-t pt-2 space-y-2" data-testid="secure-thread">
          <div className="font-bold">{active.title}</div>
          <ul>{posts.map((p) => <li key={p.id}>{p.senderName}: {p.text}</li>)}</ul>
          {active.open && (
            <div className="flex flex-wrap gap-2">
              <input aria-label="Thread message" value={text} onChange={(e) => setText(e.target.value)} className="border rounded px-2 py-1" />
              <button type="button" onClick={send} className="px-3 py-1 rounded bg-teal-700 text-white">Send message</button>
              <button type="button" onClick={closeThread} className="px-3 py-1 rounded border">Close thread</button>
            </div>
          )}
        </div>
      )}
    </section>
  );
};
