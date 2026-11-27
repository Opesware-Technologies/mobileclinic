import { messagingDemoRoutes } from '../src/messaging/demo';
import { allUploaded, checkFile, createFileOutbox, DEFAULT_POLICY, defaultName, fileTypeOf, formatBytes, isPermanent, uploadFile, UploadError, type PendingFile } from '../src/messaging/attachments';
import { msgEn, msgFr } from '../src/messaging/strings';

const file = (o: Partial<PendingFile> = {}): PendingFile => ({ localId: 'l1', uri: 'file:///cache/p.jpg', name: 'p.jpg', type: 'image/jpeg', kind: 'image', size: 1000, key: 'k1', status: 'waiting', progress: 0, ...o });

describe('Health Chat attachments: client checks', () => {
  it('detects types from mime or extension and refuses HEIC', () => {
    expect(fileTypeOf('image/jpeg', null)).toBe('image/jpeg');
    expect(fileTypeOf(null, 'scan.PDF')).toBe('application/pdf');
    expect(fileTypeOf('image/heic', 'x.heic')).toBe('heic');
    expect(fileTypeOf('image/gif', 'x.gif')).toBeNull();
  });

  it('applies size, type, policy and count limits', () => {
    expect(checkFile(DEFAULT_POLICY, { mimeType: 'image/png', size: 100 })).toEqual({ ok: true, type: 'image/png', kind: 'image' });
    expect(checkFile(DEFAULT_POLICY, { mimeType: 'application/pdf', size: DEFAULT_POLICY.maxBytes + 1 })).toEqual({ ok: false, reason: 'size' });
    expect(checkFile(DEFAULT_POLICY, { mimeType: 'text/html', name: 'a.html' })).toEqual({ ok: false, reason: 'type' });
    expect(checkFile(DEFAULT_POLICY, { mimeType: 'image/heic' })).toEqual({ ok: false, reason: 'heic' });
    expect(checkFile({ ...DEFAULT_POLICY, documentsEnabled: false }, { mimeType: 'application/pdf' })).toEqual({ ok: false, reason: 'disabled' });
    expect(checkFile(DEFAULT_POLICY, { mimeType: 'image/png' }, 5)).toEqual({ ok: false, reason: 'count' });
  });

  it('formats sizes in EN and FR and names camera photos', () => {
    expect(formatBytes(10 * 1024 * 1024, 'en')).toBe('10 MB');
    expect(formatBytes(2.5 * 1024 * 1024, 'fr')).toBe('2,5 Mo');
    expect(formatBytes(512, 'en')).toBe('512 B');
    expect(defaultName('image/jpeg', new Date('2026-11-25T10:11:12Z'))).toBe('photo-20261125101112.jpg');
  });

  it('knows which failures are permanent and when all files are uploaded', () => {
    expect(isPermanent(415)).toBe(true);
    expect(isPermanent(408)).toBe(false);
    expect(isPermanent(0)).toBe(false);
    expect(allUploaded([file({ status: 'done', attachmentId: 'a' })])).toBe(true);
    expect(allUploaded([file()])).toBe(false);
  });

  it('every new string exists in EN and FR', () => {
    for (const k of ['attachCamera', 'attachLibrary', 'attachDocument', 'attachRecord', 'attachLimits', 'uploading', 'retry', 'pdfNoViewer', 'viewerClose'] as const) {
      expect(msgEn[k]).toBeTruthy();
      expect(msgFr[k]).toBeTruthy();
    }
  });

  it('demo mode serves the policy and a message with an image and a PDF', () => {
    const route = (path: string) => messagingDemoRoutes.find(([re]) => re.test(path))?.[1]();
    expect((route('/api/v1/patient-engagement/clinical-messaging/attachment-policy') as { maxBytes: number }).maxBytes).toBe(10 * 1024 * 1024);
    const page = route('/api/v1/patient-engagement/clinical-messaging/conversations/cv1/messages') as { items: { attachments?: { kind: string }[] }[] };
    expect(page.items.flatMap((m) => m.attachments ?? []).map((a) => a.kind).sort()).toEqual(['document', 'image']);
  });
});

describe('Health Chat attachments: upload', () => {
  function fakeXhr(status: number, body: string) {
    const sent: Record<string, string> = {};
    const x = {
      upload: { onprogress: null as null | ((e: { loaded: number; total: number }) => void) },
      onload: null as null | (() => void), onerror: null as null | (() => void), onabort: null as null | (() => void), status: 0, responseText: '',
      open: jest.fn(), setRequestHeader: (k: string, v: string) => { sent[k] = v; },
      send: () => { x.upload.onprogress?.({ loaded: 50, total: 100 }); x.status = status; x.responseText = body; x.onload?.(); },
      abort: () => x.onabort?.(),
    };
    return { x, sent };
  }
  const fetchImpl = (async () => ({ blob: async () => ({ size: 3 }) })) as unknown as typeof fetch;

  it('sends raw bytes with the type, key, encoded name and bearer, and reports progress', async () => {
    const { x, sent } = fakeXhr(201, JSON.stringify({ id: 'att1' }));
    const progress: number[] = [];
    const h = uploadFile({ url: 'https://x/up', token: 't', uri: 'file:///c/a.jpg', type: 'image/jpeg', name: 'Résumé.jpg', idempotencyKey: 'k', onProgress: (p) => progress.push(p), fetchImpl, xhrFactory: () => x });
    await expect(h.promise).resolves.toEqual({ id: 'att1' });
    expect(sent).toMatchObject({ 'Content-Type': 'image/jpeg', 'Idempotency-Key': 'k', 'X-File-Name': 'R%C3%A9sum%C3%A9.jpg', Authorization: 'Bearer t' });
    expect(progress).toEqual([0.5, 1]);
  });

  it('surfaces the server refusal', async () => {
    const { x } = fakeXhr(413, JSON.stringify({ detail: 'the file is larger than the limit of 10 MB' }));
    const h = uploadFile({ url: 'u', token: null, uri: 'f', type: 'application/pdf', name: 'a.pdf', idempotencyKey: 'k', fetchImpl, xhrFactory: () => x });
    await expect(h.promise).rejects.toMatchObject({ status: 413, message: 'the file is larger than the limit of 10 MB' });
  });
});

describe('Health Chat attachments: offline outbox', () => {
  const mem = () => { const m = new Map<string, string>(); return { getItem: async (k: string) => m.get(k) ?? null, setItem: async (k: string, v: string) => { m.set(k, v); } }; };
  const job = (files: PendingFile[]) => ({ id: 'j1', conversationId: 'c1', createdAt: 1, message: { body: 'x', priority: 'routine' as const, template: null, fields: null, items: [] }, messageKey: 'mk', files });

  it('uploads with the original key, then sends the message with the ids, once', async () => {
    const ob = createFileOutbox(mem());
    await ob.add(job([file({ localId: 'a', key: 'ka' }), file({ localId: 'b', key: 'kb' })]));
    const keys: string[] = [];
    const sent: string[][] = [];
    const r = await ob.flush(async (f) => { keys.push(f.key); return `id-${f.localId}`; }, async (_j, ids) => { sent.push(ids); });
    expect(r).toEqual({ sent: 1, blocked: false });
    expect(keys).toEqual(['ka', 'kb']);
    expect(sent).toEqual([['id-a', 'id-b']]);
    expect(await ob.list()).toEqual([]);
  });

  it('a file-only message queued offline in a patient chat keeps its purpose when it is sent (#356)', async () => {
    const ob = createFileOutbox(mem());
    await ob.add({ ...job([file({ localId: 'a', key: 'ka' })]), message: { body: null, priority: 'routine', template: null, fields: null, items: [], purposeCode: 'other', purposeText: 'Synthetic wound photo' } });
    const bodies: Record<string, unknown>[] = [];
    await ob.flush(async (f) => `id-${f.localId}`, async (j, ids) => { bodies.push({ ...j.message, attachments: ids }); });
    expect(bodies).toEqual([{ body: null, priority: 'routine', template: null, fields: null, items: [], purposeCode: 'other', purposeText: 'Synthetic wound photo', attachments: ['id-a'] }]);
  });

  it('stops on a network failure and resumes without re-uploading done files', async () => {
    const ob = createFileOutbox(mem());
    await ob.add(job([file({ localId: 'a' }), file({ localId: 'b' })]));
    let calls = 0;
    const r1 = await ob.flush(async (f) => { calls++; if (f.localId === 'b') throw new UploadError(0, 'network'); return 'id-a'; }, async () => undefined);
    expect(r1.blocked).toBe(true);
    const r2 = await ob.flush(async (f) => { calls++; return `id-${f.localId}`; }, async () => undefined);
    expect(r2.sent).toBe(1);
    expect(calls).toBe(3);
  });

  it('keeps a permanently refused job for the user', async () => {
    const ob = createFileOutbox(mem());
    await ob.add(job([file()]));
    await ob.flush(async () => { throw new UploadError(415, 'type'); }, async () => undefined);
    expect((await ob.list())[0]?.files[0]?.status).toBe('failed');
  });
});
