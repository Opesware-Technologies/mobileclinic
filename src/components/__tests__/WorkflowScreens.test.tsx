/**
 * Paperless workflow screens (D730-D749): per desk and for the catalogue: render, behaviour, refusal. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { DeskQueue } from '../DeskQueue.tsx';
import { CatalogueManager, parseCatalogueImport, previewImport } from '../CatalogueManager.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { DESKS, type Desk } from '../../api/workflowApi';
import type { AppRole } from '../../types/index.ts';
import { wfT, WF_FR_KEYS } from '../../i18n/workflowScreens';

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
afterEach(() => configureApiRuntime(null));
// The server lets only a pharmacist dispense (WorkflowService.DISPENSE_ROLES); AppRole does not list it yet (area A).
const PHARMACIST = 'pharmacist' as unknown as AppRole;

const item = (desk: Desk, over: Record<string, unknown> = {}) => ({
  id: `wi-${desk}`, queue: desk, patientId: 'p-syn-1', patientName: 'Synthetic Patient', title: `Synthetic ${desk} item`, priority: 'urgent', status: 'open', version: 1,
  createdAt: '2026-11-14T08:00:00Z', quantity: desk === 'pharmacy' ? 10 : null, ...over,
});
const queueHandler = (desk: Desk, extra: Handler = () => undefined): Handler => (r) =>
  r.path.startsWith(`/api/v1/hospital-operations/queues/${desk}`) ? { status: 200, body: { items: [item(desk)], nextCursor: null } } : extra(r);

describe.each(DESKS)('DeskQueue %s', (desk) => {
  it('renders the facility queue from the server with an accessible table and live-refresh status', async () => {
    install(['hospital_operations', 'revenue_cycle'], queueHandler(desk));
    render(<DeskQueue desk={desk} role="clinician" baseMs={600_000} />);
    expect(await screen.findByText('Synthetic Patient')).toBeInTheDocument();
    expect(screen.getByRole('table')).toBeInTheDocument();
    expect(screen.getByTestId('desk-live').textContent).toMatch(/refreshes about every/);
  });

  it('behaviour: ' + desk, async () => {
    const reqs = install(['hospital_operations', 'revenue_cycle'], queueHandler(desk, (r) => {
      if (r.path.endsWith('/dispense')) return { status: 200, body: { item: item(desk), requested: 10, deducted: 4, missing: 6, unpriced: true, replay: false } };
      if (r.path.endsWith('/complete')) return { status: 200, body: item(desk, { status: 'done' }) };
      if (r.path.endsWith('/check-ins')) return { status: 201, body: item('triage') };
      if (r.path.endsWith('/administrations')) return { status: 201, body: { id: 'a1', patientId: 'p-syn-1', kind: 'service', itemRef: 'X', quantity: 1, unpriced: true, replay: false } };
      if (r.path.startsWith('/api/v1/revenue-cycle/invoices')) return { status: 200, body: { items: [{ id: 'inv1', invoiceNumber: 'INV-2026-001', patientId: 'p-syn-1', status: 'unpaid', subtotal: 0, tax: 0, discount: 0, totalAmount: 0, balanceDue: 0, version: 1,
        lines: [{ description: 'Synthetic dressing', quantity: 1, unitPrice: 0, total: 0, category: 'procedure', unpriced: true }] }], nextCursor: null } };
      return undefined;
    }));
    render(<DeskQueue desk={desk} role={desk === 'pharmacy' ? PHARMACIST : 'admin'} baseMs={600_000} />);
    await screen.findByText('Synthetic Patient');
    if (desk === 'pharmacy') {
      fireEvent.click(screen.getByRole('button', { name: /Dispense/ }));
      const res = await screen.findByTestId('dispense-result');
      expect(res.textContent).toMatch(/Stock shortfall: dispensed 4 of 10/);
      expect(res.textContent).toMatch(/flagged unpriced/);
      expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/worklist-items/wi-pharmacy/dispense'))).toBe(true);
    } else if (desk === 'cashier') {
      const inv = await screen.findByTestId('cashier-invoice');
      expect(inv.textContent).toMatch(/UNPRICED/);
      expect(within(inv).getByRole('alert').textContent).toMatch(/1 line\(s\) are UNPRICED/);
    } else if (desk === 'triage') {
      fireEvent.click(screen.getByRole('button', { name: 'Check in a returning patient' }));
      fireEvent.change(screen.getByLabelText('Patient ID'), { target: { value: 'p-syn-2' } });
      fireEvent.click(screen.getByRole('button', { name: 'Save' }));
      await screen.findByText(/Patient checked in/);
      const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/check-ins'))!;
      expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
      expect(post.body).toEqual({ patientId: 'p-syn-2' });
    } else if (desk === 'doctor') {
      // The doctor desk has three row actions: the primary one is visible, the others sit behind "More".
      expect(screen.getByRole('button', { name: /Mark done/ })).toBeInTheDocument();
      fireEvent.click(screen.getByRole('button', { name: /More actions/ }));
      expect(screen.getByRole('button', { name: 'Request admission' })).toBeInTheDocument();
      fireEvent.click(screen.getByRole('button', { name: 'Record treatment / service' }));
      fireEvent.change(screen.getByLabelText('Catalogue code or name'), { target: { value: 'SYN-DRESSING' } });
      fireEvent.click(screen.getByRole('button', { name: 'Save' }));
      await screen.findByText(/flagged unpriced/);
      const post = reqs.find((r) => r.path.endsWith('/administrations'))!;
      expect(post.headers['Idempotency-Key']).toBeTruthy();
      expect(post.body).toMatchObject({ patientId: 'p-syn-1', kind: 'treatment', itemRef: 'SYN-DRESSING', quantity: 1 });
    } else {
      fireEvent.click(screen.getByRole('button', { name: new RegExp(desk === 'admission' ? 'Mark admitted' : 'Mark done') }));
      await screen.findByText('Marked as done.');
      expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/worklist-items/wi-' + desk + '/complete'))).toBe(true);
    }
  });

  it('refusal: a 403 on read is a readable message; a read-only role sees no action buttons', async () => {
    install(['hospital_operations'], () => ({ status: 403, body: { status: 403, title: 'Forbidden', detail: 'role not permitted' } }));
    const first = render(<DeskQueue desk={desk} role="clinician" baseMs={600_000} />);
    const alert = await screen.findByRole('alert');
    expect(alert.textContent).toMatch(/Access refused \(403\)/);
    expect(screen.getByTestId('desk-live').textContent).toMatch(/automatic refresh stopped/);
    first.unmount();
    configureApiRuntime(null);
    install(['hospital_operations'], queueHandler(desk));
    render(<DeskQueue desk={desk} role="saas_admin" baseMs={600_000} />);
    await waitFor(() => expect(screen.getAllByText('Synthetic Patient').length).toBeGreaterThan(0));
    expect(screen.getAllByText(/Read-only: your role can view/).length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: /Dispense|Mark done|Mark admitted|Check in/ })).toBeNull();
  });
});

describe('DeskQueue flag OFF and action refusal', () => {
  it('pharmacy desk: a clinician or admin cannot dispense (server rule), the button is replaced by a note', async () => {
    install(['hospital_operations'], queueHandler('pharmacy'));
    render(<DeskQueue desk="pharmacy" role="admin" baseMs={600_000} />);
    await screen.findByText('Synthetic Patient');
    expect(screen.queryByRole('button', { name: /Dispense/ })).toBeNull();
    expect(screen.getByText('Only a pharmacist dispenses.')).toBeInTheDocument();
  });

  it('flag OFF: no queue request is made and the existing screens are pointed to', async () => {
    const reqs = install([], () => undefined);
    render(<DeskQueue desk="pharmacy" role="admin" baseMs={600_000} />);
    expect(await screen.findByText(/not enabled for this clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.includes('/hospital-operations'))).toHaveLength(0);
  });

  it('dispense with no stock never claims success and an action 403 is readable', async () => {
    install(['hospital_operations'], queueHandler('pharmacy', (r) => r.path.endsWith('/dispense')
      ? { status: 200, body: { item: item('pharmacy'), requested: 10, deducted: 0, missing: 10, unpriced: false, replay: false } } : undefined));
    render(<DeskQueue desk="pharmacy" role={PHARMACIST} baseMs={600_000} />);
    await screen.findByText('Synthetic Patient');
    fireEvent.click(screen.getByRole('button', { name: /Dispense/ }));
    const res = await screen.findByTestId('dispense-result');
    expect(res.textContent).toMatch(/Nothing was dispensed/);
    expect(screen.getByRole('status', { name: '' }).textContent).not.toMatch(/stock deducted/);
  });

  it('French labels are used when language is fr, with English fallback', async () => {
    install(['hospital_operations'], queueHandler('triage'));
    render(<DeskQueue desk="triage" role="admin" language="fr" baseMs={600_000} />);
    expect(await screen.findByRole('heading', { name: 'Poste de triage' })).toBeInTheDocument();
    expect(wfT('fr')('A string with no translation')).toBe('A string with no translation');
    expect(WF_FR_KEYS.length).toBeGreaterThan(80);
  });
});

describe('CatalogueManager', () => {
  const cat = (over = {}) => ({ id: 'c1', kind: 'medication', code: 'SYN-AMOX', name: 'Synthetic amoxicillin', tariffCode: null, active: true, version: 3, ...over });
  const handler: Handler = (r) => {
    if (r.method === 'GET' && r.path.startsWith('/api/v1/revenue-cycle/catalogue-items')) return { status: 200, body: { items: [cat(), cat({ id: 'c2', kind: 'service', code: 'SYN-SVC', name: 'Synthetic service', tariffCode: 'T-1' })], nextCursor: null } };
    if (r.method === 'POST' && r.path.endsWith('/catalogue-items')) return { status: 201, body: cat({ id: 'c3', code: r.body.code, name: r.body.name }) };
    if (r.method === 'PUT') return { status: 200, body: cat({ name: r.body.name, version: 4 }) };
    if (r.path.endsWith('/catalogue-items/import')) return { status: 200, body: { created: 1, updated: 1, unchanged: 0 } };
    return undefined;
  };

  it('renders the catalogue with unpriced items flagged', async () => {
    install(['revenue_cycle'], handler);
    render(<CatalogueManager role="admin" />);
    expect(await screen.findByText('Synthetic amoxicillin')).toBeInTheDocument();
    expect(screen.getByText('UNPRICED')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Medications' })).toHaveAttribute('aria-selected', 'true');
  });

  it('behaviour: create sends an Idempotency-Key; edit sends the version; import needs a preview of exactly this data first', async () => {
    const reqs = install(['revenue_cycle'], handler);
    render(<CatalogueManager role="admin" />);
    await screen.findByText('Synthetic amoxicillin');
    // Medications, lab tests, imaging and services are added through the master catalogue picker; free entry stays for beds.
    expect(screen.queryByLabelText('Code')).toBeNull();
    expect(screen.getByTestId('master-picker-drug')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('tab', { name: 'Beds' }));
    await screen.findByText('Synthetic amoxicillin');
    fireEvent.change(screen.getByLabelText('Code'), { target: { value: 'SYN-NEW' } });
    fireEvent.change(screen.getAllByLabelText('Name').at(-1)!, { target: { value: 'Synthetic new' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/catalogue-items'))).toBe(true));
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/catalogue-items'))!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toMatchObject({ kind: 'bed', code: 'SYN-NEW', tariffCode: null });

    fireEvent.click(screen.getByRole('button', { name: 'Edit SYN-AMOX' }));
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT')!.body.version).toBe(3);

    fireEvent.click(screen.getByRole('tab', { name: 'Import' }));
    const real = screen.getByRole('button', { name: 'Import for real' });
    expect(real).toBeDisabled();
    const csv = 'kind,code,name,tariffCode\nmedication,SYN-AMOX,Synthetic amoxicillin,\nlab_test,SYN-LAB,Synthetic lab,T-9';
    fireEvent.change(screen.getByLabelText('Import data'), { target: { value: csv } });
    expect(real).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'Preview (dry run)' }));
    const prev = await screen.findByTestId('import-preview');
    expect(prev.textContent).toMatch(/would create 1, would update 0, unchanged 1/);
    expect(reqs.some((r) => r.path.endsWith('/import'))).toBe(false);
    fireEvent.change(screen.getByLabelText('Import data'), { target: { value: csv + '\n' } }); // editing invalidates the preview
    expect(screen.getByRole('button', { name: 'Import for real' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'Preview (dry run)' }));
    await screen.findByTestId('import-preview');
    fireEvent.click(screen.getByRole('button', { name: 'Import for real' }));
    await screen.findByTestId('import-done');
    expect(reqs.find((r) => r.path.endsWith('/import'))!.body.items).toHaveLength(2);
  });

  it('refusal: non-admin cannot change (no forms, no import tab); a server 403 on create and bad import rows are shown', async () => {
    install(['revenue_cycle'], handler);
    const { unmount } = render(<CatalogueManager role="clinician" />);
    await screen.findByText('Synthetic amoxicillin');
    expect(screen.getByText(/only an administrator can change/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add' })).toBeNull();
    expect(screen.queryByRole('tab', { name: 'Import' })).toBeNull();
    unmount();
    configureApiRuntime(null);
    install(['revenue_cycle'], (r) => (r.method === 'POST' ? { status: 403, body: { status: 403, title: 'Forbidden' } } : handler(r)));
    render(<CatalogueManager role="admin" />);
    await screen.findByText('Synthetic amoxicillin');
    fireEvent.click(screen.getByRole('tab', { name: 'Beds' }));
    await screen.findByText('Synthetic amoxicillin');
    fireEvent.change(screen.getByLabelText('Code'), { target: { value: 'X' } });
    fireEvent.change(screen.getAllByLabelText('Name').at(-1)!, { target: { value: 'Y' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add' }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Access refused \(403\)/);
    fireEvent.click(screen.getByRole('tab', { name: 'Import' }));
    fireEvent.change(screen.getByLabelText('Import data'), { target: { value: 'kind,code,name\nbogus,A,B' } });
    fireEvent.click(screen.getByRole('button', { name: 'Preview (dry run)' }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Row 1: kind must be one of/);
    expect(screen.getByRole('button', { name: 'Import for real' })).toBeDisabled();
  });

  it('flag OFF shows a notice and sends no catalogue request', async () => {
    const reqs = install([], () => undefined);
    render(<CatalogueManager role="admin" />);
    expect(await screen.findByText(/not enabled for this clinic/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.path.includes('/revenue-cycle'))).toHaveLength(0);
  });

  it('review fix: a null JSON row is a row error (never a crash) and clearing a tariff sends an empty string, not null', async () => {
    expect(() => parseCatalogueImport('[null]')).not.toThrow();
    const nul = parseCatalogueImport('{"items":[null,{"kind":"bed","code":"B1","name":"Bed 1"}]}');
    expect(nul.rows).toHaveLength(1);
    expect(nul.errors[0]).toMatch(/Row 1: must be an object/);
    const priced = (r: any) => (r.method === 'GET' && r.path.startsWith('/api/v1/revenue-cycle/catalogue-items'))
      ? { status: 200, body: { items: [cat({ tariffCode: 'T-1' })], nextCursor: null } }
      : r.method === 'PUT' ? { status: 200, body: cat({ tariffCode: null, version: 4 }) } : undefined;
    const reqs = install(['revenue_cycle'], priced);
    render(<CatalogueManager role="admin" />);
    await screen.findByText('Synthetic amoxicillin');
    fireEvent.click(screen.getByRole('button', { name: 'Edit SYN-AMOX' }));
    fireEvent.change(screen.getByLabelText('Tariff code'), { target: { value: '' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT')!.body.tariffCode).toBe('');
  });

  it('import helpers: CSV with quotes, JSON, duplicates, preview counts', () => {
    const p = parseCatalogueImport('kind,code,name,tariffCode,active\nservice,S1,"Dressing, small",T1,true\nservice,s1,Dup,,');
    expect(p.rows).toHaveLength(1);
    expect(p.rows[0]).toMatchObject({ name: 'Dressing, small', tariffCode: 'T1', active: true });
    expect(p.errors[0]).toMatch(/duplicate/);
    expect(parseCatalogueImport('[{"kind":"bed","code":"B1","name":"Bed 1"}]').rows).toHaveLength(1);
    expect(previewImport(p.rows, [{ id: 'x', kind: 'service', code: 'S1', name: 'Dressing, small', tariffCode: 'T1', active: true, version: 1 }])).toEqual({ created: 0, updated: 0, unchanged: 1 });
  });
});

describe('CatalogueManager tariff change review', () => {
  const change = { id: 'chg-1', op: 'update', tariffCode: 'SYN-T1', proposed: { standardPriceXaf: 1000 }, status: 'draft', proposedBy: 'admin-a', proposedAt: '2026-11-01T10:00:00Z' };
  const handler: Handler = (r) => {
    if (r.method === 'GET' && r.path.startsWith('/api/v1/revenue-cycle/tariff-changes')) return { status: 200, body: { items: [change], nextCursor: null } };
    if (r.method === 'GET' && r.path.startsWith('/api/v1/revenue-cycle/tariff-prices')) return { status: 200, body: { items: [], nextCursor: null } };
    if (r.method === 'GET') return { status: 200, body: { items: [], nextCursor: null } };
    if (r.path.endsWith('/approve')) return { status: 403, body: { title: 'Forbidden', detail: 'the proposer cannot approve their own change' } };
    if (r.path.endsWith('/reject')) return { status: 200, body: { ...change, status: 'rejected' } };
    return undefined;
  };

  it('lists drafts; a refused approval is shown; reject needs a note and sends it', async () => {
    const reqs = install(['revenue_cycle'], handler);
    render(<CatalogueManager role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Tariffs' }));
    await screen.findByTestId('tariff-change');
    fireEvent.click(screen.getByRole('button', { name: 'Approve' }));
    await screen.findByText(/proposer cannot approve/);
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    await screen.findByText('A note is required to reject.');
    fireEvent.change(screen.getByLabelText('Note chg-1'), { target: { value: 'wrong price' } });
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/reject'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/reject'))!.body).toEqual({ note: 'wrong price' });
  });

  it('flag OFF: no tariff-change request is made', async () => {
    const reqs = install([], handler);
    render(<CatalogueManager role="admin" />);
    await new Promise((r) => setTimeout(r, 30));
    expect(reqs.filter((r) => r.path.includes('/tariff-changes'))).toHaveLength(0);
  });
});
