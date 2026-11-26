/**
 * Master catalogue: typeahead picker, import review table, catalogue linking and the platform proposals queue. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react';
import { configureApiRuntime } from '../../api/apiRuntime';
import { MasterItemPicker } from '../master/MasterItemPicker';
import { ImportReviewTable, initialChoice } from '../master/ImportReviewTable';
import { MasterCataloguePlatform } from '../master/MasterCataloguePlatform';
import { CatalogueManager } from '../CatalogueManager.tsx';
import type { MasterCandidate, MasterItem, ReconcileResult, ReconcileRow } from '../../api/masterCatalogueApi';
import { mcT, MC_FR_KEYS } from '../../i18n/masterCatalogue';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
type Handler = (r: Req) => { status: number; body: unknown } | undefined;
function install(flags: string[], handler: Handler) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    const r: Req = { path, method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(String(init.body)) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => { configureApiRuntime(null); vi.useRealTimers(); });

const mi = (over: Partial<MasterItem> = {}): MasterItem => ({
  id: 'm1', type: 'drug', name: 'Synthetic amoxicillin', strength: '500 mg', form: 'capsule', route: 'oral', synonyms: ['Syn-amox'],
  status: 'active', mergedInto: null, version: 1, updatedAt: '2026-11-01T00:00:00Z', ...over,
});
const cand = (over: Partial<MasterCandidate> = {}, item: Partial<MasterItem> = {}): MasterCandidate => ({ item: mi(item), score: 0.97, matchedOn: 'exact', matchedText: 'Synthetic amoxicillin', ...over });

describe('MasterItemPicker', () => {
  const setup = (results: MasterCandidate[], extra: Partial<React.ComponentProps<typeof MasterItemPicker>> = {}) => {
    const search = vi.fn(async () => ({ items: results, nextCursor: null }));
    const onSelect = vi.fn(); const onPropose = vi.fn();
    render(<MasterItemPicker api={{ search }} type="drug" onSelect={onSelect} onPropose={onPropose} debounceMs={0} {...extra} />);
    return { search, onSelect, onPropose, input: screen.getByRole('combobox') };
  };

  it('does not search under 2 characters, then lists candidates with score, match kind and synonyms', async () => {
    const { search, input } = setup([cand(), cand({ score: 0.71, matchedOn: 'synonym', matchedText: 'Amoxil-syn' }, { id: 'm2', name: 'Synthetic amoxicillin 250' })]);
    fireEvent.change(input, { target: { value: 'a' } });
    await act(async () => { await new Promise((r) => setTimeout(r, 10)); });
    expect(search).not.toHaveBeenCalled();
    fireEvent.change(input, { target: { value: 'amox' } });
    const opts = await screen.findAllByRole('option');
    expect(search).toHaveBeenCalledWith(expect.objectContaining({ type: 'drug', q: 'amox' }));
    expect(input).toHaveAttribute('aria-expanded', 'true');
    expect(opts[0].textContent).toMatch(/97%.*Exact/);
    expect(opts[0].textContent).toMatch(/500 mg · capsule · oral/);
    expect(opts[1].textContent).toMatch(/Synonym: Amoxil-syn/);
    expect(opts[1].textContent).toMatch(/71%/);
  });

  it('is keyboard operable: arrows move the active option, Enter picks, Escape closes', async () => {
    const { input, onSelect } = setup([cand(), cand({ score: 0.8, matchedOn: 'fuzzy' }, { id: 'm2', name: 'Other' })]);
    fireEvent.change(input, { target: { value: 'amox' } });
    await screen.findAllByRole('option');
    await waitFor(() => expect(input.getAttribute('aria-activedescendant')).toBeTruthy());
    fireEvent.keyDown(input, { key: 'ArrowDown' });
    const active = input.getAttribute('aria-activedescendant')!;
    expect(document.getElementById(active)!.textContent).toMatch(/Other/);
    fireEvent.keyDown(input, { key: 'Enter' });
    expect(onSelect).toHaveBeenCalledWith(expect.objectContaining({ item: expect.objectContaining({ id: 'm2' }) }));
    fireEvent.change(input, { target: { value: 'amox' } });
    await screen.findAllByRole('option');
    fireEvent.keyDown(input, { key: 'Escape' });
    expect(screen.queryByRole('listbox')).toBeNull();
  });

  it('offers "Not in list? Propose" flagged unmatched when nothing matches exactly; taken items are not selectable', async () => {
    const { input, onPropose, onSelect } = setup([cand({ score: 0.65, matchedOn: 'fuzzy' })], { takenIds: new Set(['m1']) });
    fireEvent.change(input, { target: { value: 'Synthetic brand X' } });
    const propose = await screen.findByTestId('master-picker-propose');
    expect(propose.textContent).toMatch(/Propose “Synthetic brand X”.*Unmatched/);
    const [first] = screen.getAllByRole('option');
    expect(first).toHaveAttribute('aria-disabled', 'true');
    expect(first.textContent).toMatch(/Already in your list/);
    fireEvent.click(first);
    expect(onSelect).not.toHaveBeenCalled();
    fireEvent.click(propose);
    expect(onPropose).toHaveBeenCalledWith('Synthetic brand X');
  });

  it('shows French strings', async () => {
    const search = vi.fn(async () => ({ items: [], nextCursor: null }));
    render(<MasterItemPicker api={{ search }} type="lab_test" onSelect={() => undefined} onPropose={() => undefined} debounceMs={0} language="fr" />);
    fireEvent.change(screen.getByRole('combobox'), { target: { value: 'glyc' } });
    expect(await screen.findByText('Aucune correspondance dans le catalogue.')).toBeInTheDocument();
    expect(screen.getByTestId('master-picker-propose').textContent).toMatch(/Proposer « glyc »/);
    expect(MC_FR_KEYS.length).toBeGreaterThan(100);
    expect(mcT('fr')('Import {n} rows', { n: 3 })).toBe('Importer 3 lignes');
  });
});

describe('ImportReviewTable', () => {
  const row = (over: Partial<ReconcileRow>): ReconcileRow => ({
    row: 1, kind: 'medication', code: 'A', name: 'Amox', tariffCode: null, action: 'link', masterItemId: 'm1', candidates: [cand()],
    existingItemId: null, status: 'create', reason: null, ...over,
  });
  const preview: ReconcileResult = {
    dryRun: true, created: 0, linked: 0, proposed: 0, skipped: 0, rejected: 1,
    rows: [
      row({ row: 1 }),
      row({ row: 2, name: 'Amox caps', action: 'review', masterItemId: null, candidates: [cand({ score: 0.95 }), cand({ score: 0.7 }, { id: 'm9', name: 'Amox susp' })] }),
      row({ row: 3, name: 'Paracet syn', action: 'review', masterItemId: null, candidates: [cand({ score: 0.66 }, { id: 'm3', name: 'Synthetic paracetamol' })] }),
      row({ row: 4, name: 'Brand Z', action: 'new', masterItemId: null, candidates: [] }),
      row({ row: 5, name: 'Bad row', action: 'skip', status: 'rejected', reason: 'kind must be one of drug, lab_test, imaging, service', candidates: [] }),
    ],
  };
  const source = { fileName: 'synthetic.csv', csv: 'kind,name\n...' };

  it('starts from the server suggestion: link rows linked, review rows undecided, new rows new', () => {
    expect(initialChoice(preview.rows[0])).toEqual({ action: 'link', masterItemId: 'm1' });
    expect(initialChoice(preview.rows[1])).toBeNull();
    expect(initialChoice(preview.rows[3])).toEqual({ action: 'new' });
    expect(initialChoice(preview.rows[4])).toEqual({ action: 'skip' });
  });

  it('counts decisions, accepts high-confidence matches, requires every row decided, and commits with dryRun=false + decisions', async () => {
    const reconcileImport = vi.fn(async () => ({ ...preview, dryRun: false, created: 1, linked: 3, proposed: 1, skipped: 0, rejected: 1 }));
    const onDone = vi.fn();
    render(<ImportReviewTable api={{ reconcileImport }} source={source} preview={preview} onDone={onDone} />);
    const counts = screen.getByTestId('import-counts');
    expect(counts.textContent).toMatch(/Rows to link1/);
    expect(counts.textContent).toMatch(/Undecided2/);
    expect(counts.textContent).toMatch(/Rejected1/);
    expect(screen.getByText(/kind must be one of/)).toBeInTheDocument();
    const commit = screen.getByTestId('import-commit');
    expect(commit).toBeDisabled();

    fireEvent.click(screen.getByTestId('accept-high')); // row 2's best candidate is 0.95
    expect(counts.textContent).toMatch(/Rows to link2/);
    expect(counts.textContent).toMatch(/Undecided1/);
    expect(screen.getByTestId('accept-high')).toBeDisabled();

    fireEvent.change(screen.getByLabelText('Action: Paracet syn'), { target: { value: 'new' } });
    expect(counts.textContent).toMatch(/New, pending review2/);
    expect(commit).not.toBeDisabled();
    expect(commit.textContent).toBe('Import 4 rows');
    fireEvent.click(commit);
    await screen.findByTestId('import-review-done');
    expect(reconcileImport).toHaveBeenCalledWith({
      fileName: 'synthetic.csv', csv: 'kind,name\n...', dryRun: false,
      decisions: [
        { row: 1, action: 'link', masterItemId: 'm1' }, { row: 2, action: 'link', masterItemId: 'm1' },
        { row: 3, action: 'new' }, { row: 4, action: 'new' },
      ],
    });
    expect(screen.getByTestId('import-review-done').textContent).toMatch(/1 added, 3 linked, 1 sent for review/);
    expect(onDone).toHaveBeenCalled();
  });

  it('a row can be linked to another candidate or skipped; a server error is shown', async () => {
    const reconcileImport = vi.fn(async () => { throw new TypeError('Failed to fetch'); });
    render(<ImportReviewTable api={{ reconcileImport }} source={source} preview={preview} />);
    fireEvent.change(screen.getByLabelText('Action: Amox caps'), { target: { value: 'link:m9' } });
    fireEvent.change(screen.getByLabelText('Action: Paracet syn'), { target: { value: 'skip' } });
    fireEvent.click(screen.getByTestId('import-commit'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Failed to fetch/);
    expect((reconcileImport.mock.calls[0] as any)[0].decisions).toContainEqual({ row: 2, action: 'link', masterItemId: 'm9' });
    expect((reconcileImport.mock.calls[0] as any)[0].decisions).toContainEqual({ row: 3, action: 'skip' });
  });
});

describe('CatalogueManager with the master catalogue', () => {
  const items = [
    { id: 'c1', kind: 'medication', code: 'SYN-AMOX', name: 'Synthetic amoxicillin', tariffCode: 'T1', active: true, version: 1, masterItemId: 'm1', masterStatus: 'linked', masterName: 'Synthetic amoxicillin' },
    { id: 'c2', kind: 'medication', code: 'SYN-LOCAL', name: 'Local syrup', tariffCode: 'T2', active: true, version: 1, masterItemId: null, masterStatus: 'unmatched', masterName: null },
  ];
  const handler: Handler = (r) => {
    if (r.method === 'GET' && r.path.startsWith('/api/v1/revenue-cycle/catalogue-items')) return { status: 200, body: { items, nextCursor: null } };
    if (r.path.startsWith('/api/v1/revenue-cycle/master-catalogue/search')) return { status: 200, body: { items: [cand({}, { id: 'm1' }), cand({ score: 0.9, matchedOn: 'fuzzy' }, { id: 'm5', name: 'Synthetic amoxicillin syrup' })], nextCursor: null } };
    if (r.path.endsWith('/catalogue-items/from-master')) return { status: 409, body: { status: 409, title: 'Conflict', detail: 'exists' } };
    if (r.path.endsWith('/master-links/auto')) return { status: 200, body: { dryRun: r.body.dryRun, linked: 4, proposed: 1, review: 2, unchanged: 7 } };
    if (r.path.endsWith('/master-link')) return { status: 200, body: items[0] };
    return undefined;
  };

  it('shows link badges, unlinks, links through the picker, previews and applies auto-link, and reports "already in your list"', async () => {
    const reqs = install(['revenue_cycle'], handler);
    render(<CatalogueManager role="admin" />);
    await screen.findByText('Local syrup');
    expect(screen.getByText('Linked')).toBeInTheDocument();
    expect(screen.getByText('Unmatched')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Unlink SYN-AMOX' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'DELETE' && r.path.endsWith('/catalogue-items/c1/master-link'))).toBe(true));

    fireEvent.click(screen.getByRole('button', { name: 'Link SYN-LOCAL' }));
    const dialog = await screen.findByRole('dialog');
    const pickers = screen.getAllByRole('combobox');
    fireEvent.change(pickers[pickers.length - 1], { target: { value: 'amox syrup' } });
    const opt = await screen.findByText('Synthetic amoxicillin syrup');
    expect(dialog).toContainElement(opt);
    fireEvent.click(opt);
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT' && r.path.endsWith('/catalogue-items/c2/master-link'))).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT' && r.path.endsWith('/c2/master-link'))!.body).toEqual({ masterItemId: 'm5' });

    fireEvent.click(screen.getByTestId('auto-link'));
    expect((await screen.findByTestId('auto-link-preview')).textContent).toMatch(/4 will be linked, 1 proposed, 2 need review, 7 unchanged/);
    fireEvent.click(screen.getByRole('button', { name: 'Apply auto-link' }));
    await waitFor(() => expect(reqs.filter((r) => r.path.endsWith('/master-links/auto')).map((r) => r.body.dryRun)).toEqual([true, false]));

    fireEvent.change(screen.getAllByRole('combobox')[0], { target: { value: 'amox' } });
    fireEvent.click(await screen.findByText('Synthetic amoxicillin syrup'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Already in your list/);
    expect(reqs.find((r) => r.path.endsWith('/from-master'))!.headers['Idempotency-Key']).toBeTruthy();
  });
});

describe('MasterCataloguePlatform', () => {
  const proposal = { id: 'p1', tenantId: 'syn-clinic', catalogueItemId: 'c9', type: 'drug', proposedName: 'Synthetic brand Z', detail: null, status: 'pending', masterItemId: null, createdAt: '2026-11-20T08:00:00Z', createdBy: 'u1', decidedBy: null, decidedAt: null, note: null };
  const handler: Handler = (r) => {
    const base = '/api/v1/platform/control-plane/master-catalogue';
    if (r.method === 'GET' && r.path.startsWith(`${base}/items`)) return { status: 200, body: { items: [mi()], nextCursor: null } };
    if (r.method === 'GET' && r.path.startsWith(`${base}/proposals`)) return { status: 200, body: { items: [proposal], nextCursor: null } };
    if (r.method === 'POST' && r.path.endsWith('/decision')) return { status: 200, body: { ...proposal, status: r.body.action === 'reject' ? 'rejected' : 'accepted' } };
    return undefined;
  };

  it('refuses non-platform roles', () => {
    install(['platform_admin'], handler);
    render(<MasterCataloguePlatform role="admin" />);
    expect(screen.getByText('Platform administrators only.')).toBeInTheDocument();
  });

  it('lists items and accepts a pending proposal as a new item', async () => {
    const reqs = install(['platform_admin'], handler);
    render(<MasterCataloguePlatform role="platform_admin" />);
    expect(await screen.findByText('Synthetic amoxicillin')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('tab', { name: /Proposals/ }));
    fireEvent.click(await screen.findByRole('button', { name: 'Proposal: Synthetic brand Z' }));
    fireEvent.change(screen.getByLabelText('Strength'), { target: { value: '10 mg' } });
    fireEvent.click(screen.getAllByRole('button', { name: 'Accept as new' }).at(-1)!);
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/proposals/p1/decision'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/decision'))!.body).toMatchObject({ action: 'accept', item: { type: 'drug', name: 'Synthetic brand Z', strength: '10 mg' } });
  });
});
