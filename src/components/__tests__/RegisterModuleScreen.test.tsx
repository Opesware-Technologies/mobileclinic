/**
 * Generic register module screen (D780-D799): registry vs contract, sidebar section, render, behaviour and refusal paths for both
 * engines, English and French. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { readFileSync } from 'node:fs';
import { RegisterModuleScreen } from '../RegisterModuleScreen.tsx';
import { Sidebar } from '../Sidebar.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { getRegisterModule, REGISTER_MODULES, offeredTransitions, rowsToData, dataToRows, type RegisterRow } from '../../api/registerApi';
import { REGISTER_MODULE_NAMES, regT, REG_FR_KEYS } from '../../i18n/registerScreens';
import { installMockApi, page, problem, type Req } from './apiMock';

afterEach(() => configureApiRuntime(null));

describe('registry', () => {
  const spec = JSON.parse(readFileSync('openapi/opes-v1.json', 'utf8'));
  it('covers every module of the contract that has the register shape, with a name in English and French', () => {
    const found = new Set<string>();
    for (const p of Object.keys(spec.paths)) {
      const m = p.match(/^(\/api\/v1\/[a-z-]+)\/records$/);
      if (m && m[1] !== '/api/v1/specialties') found.add(m[1]);
    }
    expect(REGISTER_MODULES.map((m) => m.basePath).sort()).toEqual([...found].sort());
    for (const m of REGISTER_MODULES) {
      expect(REGISTER_MODULE_NAMES[m.module], m.module).toBeTruthy();
      expect(REGISTER_MODULE_NAMES[m.module].fr).not.toBe('');
      const generic = !!spec.paths[`${m.basePath}/catalogue-entries`];
      expect(m.engine).toBe(generic ? 'generic' : 'register');
    }
  });
  it('every French key is a real English sentence (no empty labels)', () => { for (const k of REG_FR_KEYS) expect(regT('fr')(k).length).toBeGreaterThan(0); });
});

describe('pure helpers', () => {
  const row = (o: Partial<RegisterRow>): RegisterRow => ({ id: 'r', kind: 'k', status: 'requested', title: 't', data: {}, version: 1, ...o });
  it('generic: offers only the next contract state, never `recorded`, nothing for a form without a flow', () => {
    const hk = getRegisterModule('housekeeping')!;
    expect(offeredTransitions(hk, row({ status: 'requested' }), [])).toEqual(['assigned']);
    expect(offeredTransitions(hk, row({ status: 'available' }), [])).toEqual([]);
    expect(offeredTransitions(hk, row({ status: 'recorded' }), [])).toEqual([]);
    expect(offeredTransitions(getRegisterModule('cssd')!, row({ status: 'recorded' }), [])).toEqual([]);
  });
  it('register: the next state of the record type flow read from the server', () => {
    const mw = getRegisterModule('medical_waste')!;
    const kinds = [{ code: 'sharps', label: 'Sharps', flow: ['collected', 'stored', 'disposed'], fields: [], active: true }];
    expect(offeredTransitions(mw, row({ kind: 'sharps', status: 'collected' }), kinds)).toEqual(['stored']);
    expect(offeredTransitions(mw, row({ kind: 'sharps', status: 'disposed' }), kinds)).toEqual([]);
    expect(offeredTransitions(mw, row({ kind: 'unknown', status: 'collected' }), kinds)).toEqual([]);
  });
  it('key/value rows round trip, keep original types when untouched, and report duplicate / nameless keys', () => {
    const rows = dataToRows({ a: 'x', n: 3, ok: true });
    expect(rowsToData(rows).data).toEqual({ a: 'x', n: 3, ok: true });
    rows[1].value = '4';
    expect(rowsToData(rows).data.n).toBe(4);
    expect(rowsToData([{ key: 'a', value: '1' }, { key: 'a', value: '2' }]).errors).toContain('duplicate_key');
    expect(rowsToData([{ key: '', value: '2' }]).errors).toContain('empty_key');
    expect(rowsToData([{ key: '', value: '' }]).errors).toEqual([]);
  });
});

const CS = '/api/v1/housekeeping';
const hkRec = (o: Record<string, unknown> = {}) => ({ id: 'hk-1', formKey: 'cleaning_request', title: 'Synthetic room 12', status: 'requested', data: { room: '12' }, version: 3, updatedAt: '2026-11-14T08:00:00Z', ...o });

describe('generic engine (housekeeping)', () => {
  it('flag OFF: explains it, sends no module request', async () => {
    const reqs = installMockApi({}, {});
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="admin" />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.startsWith(CS))).toHaveLength(0);
    expect(screen.queryByRole('tablist')).toBeNull();
  });

  it('renders records with an accessible table, filters by form kind and status, paginates with the cursor', async () => {
    const reqs = installMockApi({ housekeeping: true }, {
      [`GET ${CS}/records`]: (r) => (r.url.includes('cursor=c2') ? page([hkRec({ id: 'hk-2', title: 'Synthetic room 13' })])
        : { status: 200, body: { items: [hkRec()], nextCursor: 'c2' } }),
      [`GET ${CS}/catalogue-entries`]: () => page([]),
    });
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="clinician" />);
    expect(await screen.findByText('Synthetic room 12')).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Records' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Load more' }));
    expect(await screen.findByText('Synthetic room 13')).toBeInTheDocument();
    expect(screen.getByText('Synthetic room 12')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Filter by form kind'), { target: { value: 'cleaning_request' } });
    fireEvent.change(screen.getByLabelText('Filter by status'), { target: { value: 'requested' } });
    await waitFor(() => expect(reqs.some((r) => r.url.includes('formKey=cleaning_request') && r.url.includes('status=requested'))).toBe(true));
  });

  it('create: reuses the Idempotency-Key after a refused attempt with the same input, then a new key for new input', async () => {
    let attempt = 0;
    const reqs = installMockApi({ housekeeping: true }, {
      [`GET ${CS}/records`]: () => page([]),
      [`GET ${CS}/catalogue-entries`]: () => page([{ id: 'c1', catalogueKey: 'fields.cleaning_request', code: 'room', labelEn: 'Room', active: true }]),
      [`POST ${CS}/records`]: () => (++attempt === 1 ? problem(422, 'title too long for the synthetic rule') : { status: 201, body: hkRec({ id: 'hk-9', title: 'Synthetic new' }) }),
    });
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="admin" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('reg-form');
    fireEvent.change(within(form).getByLabelText('Form kind'), { target: { value: 'cleaning_request' } });
    fireEvent.change(within(form).getByLabelText('Title'), { target: { value: 'Synthetic new' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Add field' }));
    const kv = within(form).getByTestId('reg-kv-row');
    fireEvent.change(within(kv).getByLabelText('Field name'), { target: { value: 'room' } });
    fireEvent.change(within(kv).getByLabelText('Value'), { target: { value: '12' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect((await screen.findByTestId('reg-error')).textContent).toMatch(/422.*title too long/);
    fireEvent.click(within(screen.getByTestId('reg-form')).getByRole('button', { name: 'Create record' }));
    expect(await screen.findByText('Record created.')).toBeInTheDocument();
    const posts = reqs.filter((r: Req) => r.method === 'POST' && r.path === `${CS}/records`);
    expect(posts).toHaveLength(2);
    expect(posts[0].headers['Idempotency-Key']).toBeTruthy();
    expect(posts[1].headers['Idempotency-Key']).toBe(posts[0].headers['Idempotency-Key']);
    expect(posts[1].body).toEqual({ formKey: 'cleaning_request', title: 'Synthetic new', subjectRef: null, data: { room: '12' } });
  });

  it('edit sends expectedVersion; the status button is only the next state and sends it with the version; a 400 refusal is readable', async () => {
    const reqs = installMockApi({ housekeeping: true }, {
      [`GET ${CS}/records`]: () => page([hkRec()]),
      [`GET ${CS}/catalogue-entries`]: () => page([]),
      [`PATCH ${CS}/records/hk-1`]: (r) => (r.body.status ? { status: 200, body: hkRec({ status: 'assigned', version: 4 }) } : problem(409, 'version conflict')),
    });
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="clinician" />);
    await screen.findByText('Synthetic room 12');
    expect(screen.queryByRole('button', { name: /Move to cleaned/ })).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Edit Synthetic room 12' }));
    fireEvent.change(screen.getByLabelText('Title'), { target: { value: 'Synthetic room 12 B' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    expect((await screen.findByTestId('reg-error')).textContent).toMatch(/409.*version conflict/);
    expect(reqs.find((r) => r.method === 'PATCH')!.body).toEqual({ expectedVersion: 3, title: 'Synthetic room 12 B', data: { room: '12' } });
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    fireEvent.click(screen.getByRole('button', { name: /Move to assigned/ }));
    expect(await screen.findByText('Moved to assigned.')).toBeInTheDocument();
    expect(reqs.filter((r) => r.method === 'PATCH').pop()!.body).toEqual({ expectedVersion: 3, status: 'assigned' });
    expect(screen.getByRole('button', { name: /Move to cleaned/ })).toBeInTheDocument();
  });

  it('refusal path: a 403 on create is shown readably, and a read-only role (saas_admin) has no write controls or catalogue tab', async () => {
    installMockApi({ housekeeping: true }, {
      [`GET ${CS}/records`]: () => page([hkRec()]),
      [`GET ${CS}/catalogue-entries`]: () => page([]),
      [`POST ${CS}/records`]: () => problem(403, 'role not permitted'),
    });
    const { unmount } = render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('reg-form');
    fireEvent.change(within(form).getByLabelText('Form kind'), { target: { value: 'cleaning_request' } });
    fireEvent.change(within(form).getByLabelText('Title'), { target: { value: 'x' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect((await screen.findByTestId('reg-error')).textContent).toMatch(/Access refused \(403\).*role not permitted/);
    expect(screen.queryByRole('tab', { name: 'Catalogue' })).toBeNull();
    unmount();
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="saas_admin" />);
    await screen.findByText('Synthetic room 12');
    expect(screen.getByRole('note').textContent).toMatch(/Read-only/);
    expect(screen.queryByRole('button', { name: 'New record' })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Edit/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Move to/ })).toBeNull();
  });

  it('counts report from the server, and admin catalogue entry create (key, code, labels) with an Idempotency-Key', async () => {
    const reqs = installMockApi({ housekeeping: true }, {
      [`GET ${CS}/records`]: () => page([]),
      [`GET ${CS}/catalogue-entries`]: () => page([{ id: 'c1', catalogueKey: 'zone', code: 'icu', labelEn: 'ICU', labelFr: 'USI', active: true }]),
      [`GET ${CS}/reports/counts`]: () => ({ status: 200, body: { module: 'housekeeping', items: [{ formKey: 'cleaning_request', status: 'requested', count: 7 }] } }),
      [`POST ${CS}/catalogue-entries`]: () => ({ status: 201, body: { id: 'c2', catalogueKey: 'zone', code: 'ward', labelEn: 'Ward', active: true } }),
    });
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Counts' }));
    expect((await screen.findByTestId('reg-count-row')).textContent).toMatch(/cleaning_request.*requested.*7/);
    fireEvent.click(screen.getByRole('tab', { name: 'Catalogue' }));
    expect(await screen.findByText('USI')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Add entry' }));
    const f = screen.getByTestId('reg-catalogue-form');
    fireEvent.change(within(f).getByLabelText('Catalogue key'), { target: { value: 'zone' } });
    fireEvent.change(within(f).getByLabelText('Code'), { target: { value: 'ward' } });
    fireEvent.change(within(f).getByLabelText('Label (English)'), { target: { value: 'Ward' } });
    fireEvent.click(within(f).getByRole('button', { name: 'Save entry' }));
    expect(await screen.findByText('Entry saved.')).toBeInTheDocument();
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/catalogue-entries'))!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toEqual({ catalogueKey: 'zone', code: 'ward', labelEn: 'Ward', labelFr: null });
  });

  it('French labels', async () => {
    installMockApi({ housekeeping: true }, { [`GET ${CS}/records`]: () => page([hkRec()]), [`GET ${CS}/catalogue-entries`]: () => page([]) });
    render(<RegisterModuleScreen def={getRegisterModule('housekeeping')!} role="admin" language="fr" />);
    expect(await screen.findByRole('heading', { name: 'Entretien et services environnementaux' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Nouvel enregistrement' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Catalogue' })).toBeInTheDocument();
  });
});

const MW = '/api/v1/medical-waste';
const type = { id: 't1', code: 'sharps', name: 'Sharps', active: true, flow: ['collected', 'stored', 'disposed'], fields: [{ name: 'weight_note', type: 'text', required: true }, { name: 'bags', type: 'number' }], version: 2 };
const mwRec = (o: Record<string, unknown> = {}) => ({ id: 'mw-1', kind: 'sharps', status: 'collected', title: 'Synthetic sharps box', payload: { bags: 2 }, flagged: true, quantity: 12, unit: 'kg', version: 5, ...o });

describe('register engine (medical_waste)', () => {
  it('kinds and flow come from the record types; transition POST; history is read-only; typed fields on create; counts from the summary', async () => {
    const reqs = installMockApi({ medical_waste: true }, {
      [`GET ${MW}/records`]: () => page([mwRec()]),
      [`GET ${MW}/catalogue`]: () => page([type]),
      [`POST ${MW}/records/mw-1/transitions`]: () => ({ status: 200, body: mwRec({ status: 'stored', version: 6 }) }),
      [`GET ${MW}/records/mw-1/history`]: () => ({ status: 200, body: { items: [{ fromStatus: null, toStatus: 'collected', at: '2026-11-14T08:00:00Z', actor: 'syn-user' }] } }),
      [`POST ${MW}/records`]: () => ({ status: 201, body: mwRec({ id: 'mw-2', title: 'Synthetic new box' }) }),
      [`GET ${MW}/reports/summary`]: () => ({ status: 200, body: { module: 'medical_waste', groups: [{ kind: 'sharps', status: 'collected', unit: 'kg', count: 1, totalQuantity: 12, flaggedCount: 1 }] } }),
    });
    render(<RegisterModuleScreen def={getRegisterModule('medical_waste')!} role="admin" />);
    await screen.findByText('Synthetic sharps box');
    expect(screen.getByText('Flagged')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /History: Synthetic sharps box/ }));
    expect((await screen.findByTestId('reg-history')).textContent).toMatch(/syn-user/);
    fireEvent.click(screen.getByRole('button', { name: /Move to stored/ }));
    expect(await screen.findByText('Moved to stored.')).toBeInTheDocument();
    expect(reqs.find((r) => r.method === 'POST' && r.path.endsWith('/transitions'))!.body).toEqual({ to: 'stored' });
    expect(screen.queryByRole('button', { name: /Move to stored/ })).toBeNull();
    expect(screen.getByRole('button', { name: /Move to disposed/ })).toBeInTheDocument(); // only the NEXT state of the flow

    fireEvent.click(screen.getByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('reg-form');
    fireEvent.change(within(form).getByLabelText('Form kind'), { target: { value: 'sharps' } });
    fireEvent.change(within(form).getByLabelText('Title'), { target: { value: 'Synthetic new box' } });
    fireEvent.change(within(form).getByLabelText(/weight_note/), { target: { value: 'ok' } });
    fireEvent.change(within(form).getByLabelText('bags'), { target: { value: '3' } });
    fireEvent.change(within(form).getByLabelText('Quantity'), { target: { value: '8' } });
    fireEvent.change(within(form).getByLabelText('Unit'), { target: { value: 'kg' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    await screen.findByText('Record created.');
    expect(reqs.find((r) => r.method === 'POST' && r.path === `${MW}/records`)!.body).toEqual({ kind: 'sharps', title: 'Synthetic new box', subjectRef: null, payload: { weight_note: 'ok', bags: 3 }, quantity: 8, unit: 'kg' });

    fireEvent.click(screen.getByRole('tab', { name: 'Counts' }));
    expect((await screen.findByTestId('reg-count-row')).textContent).toMatch(/sharps.*collected.*1.*12 kg/);
  });

  it('edit sends version in the body and If-Match; a 412 stale version is shown as a conflict', async () => {
    const reqs = installMockApi({ medical_waste: true }, {
      [`GET ${MW}/records`]: () => page([mwRec()]), [`GET ${MW}/catalogue`]: () => page([type]),
      [`PUT ${MW}/records/mw-1`]: () => problem(412, 'stale'),
    });
    render(<RegisterModuleScreen def={getRegisterModule('medical_waste')!} role="clinician" />);
    await screen.findByText('Synthetic sharps box');
    fireEvent.click(screen.getByRole('button', { name: 'Edit Synthetic sharps box' }));
    fireEvent.change(screen.getByLabelText(/weight_note/), { target: { value: 'changed' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    expect((await screen.findByTestId('reg-error')).textContent).toMatch(/changed by someone else/);
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.body.version).toBe(5);
    expect(put.headers['If-Match']).toBe('5');
  });

  it('catalogue tab (admin): create a record type with flow and typed fields; a duplicate is refused readably (409)', async () => {
    const reqs = installMockApi({ medical_waste: true }, {
      [`GET ${MW}/records`]: () => page([]), [`GET ${MW}/catalogue`]: () => page([type]),
      [`POST ${MW}/catalogue`]: () => problem(409, 'code already exists'),
    });
    render(<RegisterModuleScreen def={getRegisterModule('medical_waste')!} role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Catalogue' }));
    expect(await screen.findByText('collected → stored → disposed')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Add entry' }));
    const f = screen.getByTestId('reg-catalogue-form');
    fireEvent.change(within(f).getByLabelText('Code'), { target: { value: 'sharps' } });
    fireEvent.change(within(f).getByLabelText('Record type name'), { target: { value: 'Sharps' } });
    fireEvent.change(within(f).getByLabelText(/Status flow/), { target: { value: 'collected, stored' } });
    fireEvent.click(within(f).getByRole('button', { name: 'Add field' }));
    fireEvent.change(within(f).getByLabelText('Field name'), { target: { value: 'bags' } });
    fireEvent.click(within(f).getByRole('button', { name: 'Save entry' }));
    expect((await screen.findByTestId('reg-error')).textContent).toMatch(/409.*code already exists/);
    expect(reqs.find((r) => r.method === 'POST' && r.path === `${MW}/catalogue`)!.body).toMatchObject({ code: 'sharps', name: 'Sharps', flow: ['collected', 'stored'], fields: [{ name: 'bags', type: 'text' }] });
  });
});

describe('Sidebar "More modules"', () => {
  it('lists only modules whose flag is ON, with blueprint names in English and French; OFF modules are absent', async () => {
    installMockApi({ cssd: true, medical_waste: true, mortuary: false }, {});
    const { rerender } = render(<Sidebar currentTab="triage" onSelectTab={() => {}} language="en" role="admin" />);
    expect(await screen.findByText('More modules')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Central Sterile Supply (CSSD)' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Medical Waste Management' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Mortuary' })).toBeNull();
    rerender(<Sidebar currentTab="triage" onSelectTab={() => {}} language="fr" role="admin" />);
    expect(await screen.findByText('Autres modules')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Gestion des déchets médicaux' })).toBeInTheDocument();
  });
  it('no section at all when no register flag is ON', async () => {
    installMockApi({ patient_access: true }, {});
    render(<Sidebar currentTab="triage" onSelectTab={() => {}} language="en" role="admin" />);
    await new Promise((r) => setTimeout(r, 30));
    expect(screen.queryByText('More modules')).toBeNull();
  });
});
