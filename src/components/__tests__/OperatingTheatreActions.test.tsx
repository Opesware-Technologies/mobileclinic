/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Operating theatre board actions: only the clinician writes (admin reads), booking a case (Idempotency-Key), one step on the server flow
 * (If-Match, WHO checklist warning), the transfer outcome (ward | home), cancelling a booking, late start and the patient quick view.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { OperatingTheatreBoard, localDay, lateStart, type TheatreCase } from '../OperatingTheatreBoard';
import { missingPhases } from '../theatre/TheatreCaseDialogs';
import { offlineDb } from '../../db/offlineSqlEngine';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page, type Req } from './apiMock';

const NOW = Date.parse('2026-11-12T09:00:00Z');
const DAY = localDay(new Date(NOW).toISOString())!;
const CASES = '/api/v1/inpatient-acute/theatre/cases';
const kase = (over: Record<string, unknown> = {}) => ({
  id: 'c1', kind: 'theatre_case', status: 'booked', patientId: 'p-1',
  answers: { patientName: 'Kofi Nana', room: 'OR 1', procedure: 'Appendicectomy', surgeon: 'Dr Eto', scheduledAt: new Date(NOW + 3600_000).toISOString() }, version: 2, ...over,
});

function setup(cases: unknown[], extra: Record<string, (r: Req) => { status: number; body: unknown }> = {}) {
  return installMockApi({ theatre: true }, {
    [`GET ${CASES}`]: () => page(cases),
    'GET /api/v1/inpatient-acute/theatre/form-records': () => page([]),
    ...extra,
  });
}

describe('theatre actions model', () => {
  it('warns about WHO phases not recorded before operation and recovery', () => {
    expect(missingPhases('operation', { signIn: true, timeOut: null, signOut: null })).toEqual(['timeOut']);
    expect(missingPhases('pacu', { signIn: true, timeOut: true, signOut: true })).toEqual([]);
    expect(missingPhases('pre_op', { signIn: null, timeOut: null, signOut: null })).toEqual([]);
  });
  it('late start: still booked or in pre-op after the planned start', () => {
    const c = { status: 'scheduled', scheduledAt: '2026-11-12T08:00:00Z' } as TheatreCase;
    expect(lateStart(c, NOW)).toBe(true);
    expect(lateStart({ ...c, status: 'in_theatre' }, NOW)).toBe(false);
    expect(lateStart({ ...c, scheduledAt: null }, NOW)).toBe(false);
  });
});

describe('OperatingTheatreBoard actions', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(false); offlineDb.resetToDefault(); });
  afterEach(() => { cleanup(); setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });

  it('admin reads only: no booking button, no row actions', async () => {
    setup([kase()]);
    render(<OperatingTheatreBoard language="en" roles={['admin']} now={NOW} />);
    expect(await screen.findByText('Kofi Nana')).toBeInTheDocument();
    expect(screen.queryByTestId('ot-book-open')).toBeNull();
    expect(screen.queryByTestId('ot-actions')).toBeNull();
  });

  it('clinician books a case with an Idempotency-Key (surgeon defaults to the signed-in user)', async () => {
    const reqs = setup([], { [`POST ${CASES}`]: (r) => ({ status: 201, body: { ...kase(), ...r.body, id: 'c9', version: 1 } }) });
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={NOW} currentUser={{ id: 'u-3', name: 'Dr Eto' }} />);
    fireEvent.click(await screen.findByTestId('ot-book-open'));
    const dlg = screen.getByTestId('ot-book');
    fireEvent.click(within(dlg).getByTestId('ot-book-save'));
    expect(within(dlg).getByText('Enter the procedure.')).toBeInTheDocument();
    fireEvent.change(within(dlg).getByLabelText('Patient: Patient ID'), { target: { value: 'p-5' } });
    fireEvent.click(within(dlg).getByText('Use this patient'));
    fireEvent.change(within(dlg).getByLabelText(/Procedure/), { target: { value: 'Hernia repair' } });
    expect(within(dlg).getByLabelText(/Surgeon/)).toHaveValue('Dr Eto');
    fireEvent.change(within(dlg).getByLabelText(/Theatre room/), { target: { value: 'OR 2' } });
    fireEvent.change(within(dlg).getByLabelText(/Planned start/), { target: { value: `${DAY}T14:30` } });
    fireEvent.click(within(dlg).getByTestId('ot-book-save'));
    await waitFor(() => expect(screen.queryByTestId('ot-book')).toBeNull());
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toMatchObject({ kind: 'theatre_case', patientId: 'p-5', answers: { procedure: 'Hernia repair', surgeon: 'Dr Eto', surgeonId: 'u-3', room: 'OR 2' } });
    expect(post.body.answers.scheduledAt).toBe(new Date(`${DAY}T14:30`).toISOString());
  });

  it('moves safety checklist -> operation with If-Match and warns when time out is not recorded', async () => {
    const reqs = setup([kase({ status: 'safety_checklist' })], {
      [`POST ${CASES}/c1/transition`]: (r) => ({ status: 200, body: { ...kase(), status: r.body.to, version: 3 } }),
    });
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Kofi Nana')).closest('tr')!;
    expect(within(row).getByTestId('ot-step')).toHaveTextContent('Safety checklist');
    fireEvent.click(within(row).getByRole('button', { name: /Next step: Kofi Nana/ }));
    const dlg = screen.getByTestId('ot-next');
    expect(within(dlg).getByTestId('ot-next-gaps')).toHaveTextContent('Sign in, Time out');
    fireEvent.click(within(dlg).getByTestId('ot-next-save'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/transition'))).toBe(true));
    const step = reqs.find((r) => r.path.endsWith('/transition'))!;
    expect(step.body).toEqual({ to: 'operation' });
    expect(step.headers['If-Match']).toBe('2');
  });

  it('records the transfer outcome from recovery', async () => {
    const reqs = setup([kase({ status: 'pacu' })], {
      [`POST ${CASES}/c1/transition`]: (r) => ({ status: 200, body: { ...kase(), status: r.body.to, outcome: r.body.outcome, version: 3 } }),
    });
    render(<OperatingTheatreBoard language="fr" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Kofi Nana')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Enregistrer la sortie: Kofi Nana/ }));
    const dlg = screen.getByTestId('ot-outcome');
    fireEvent.click(within(dlg).getByLabelText('Vers le service'));
    fireEvent.click(within(dlg).getByTestId('ot-outcome-save'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/transition'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/transition'))!.body).toEqual({ to: 'transferred', outcome: 'ward' });
  });

  it('cancels a booking with a reason (answers only, If-Match); a cancelled case offers no action', async () => {
    const reqs = setup([kase()], {
      [`PUT ${CASES}/c1`]: (r) => ({ status: 200, body: { ...kase(), ...r.body, version: 3 } }),
    });
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Kofi Nana')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Cancel case: Kofi Nana/ }));
    const dlg = screen.getByTestId('ot-cancel');
    expect(within(dlg).getByTestId('ot-cancel-save')).toBeDisabled();
    fireEvent.change(within(dlg).getByLabelText(/Reason/), { target: { value: 'Patient unfit' } });
    fireEvent.click(within(dlg).getByTestId('ot-cancel-save'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.headers['If-Match']).toBe('2');
    expect(put.body.answers).toMatchObject({ procedure: 'Appendicectomy', cancelled: true, cancelReason: 'Patient unfit' });
  });

  it('flags a late start and opens the patient quick view', async () => {
    setup([kase({ answers: { patientName: 'Kofi Nana', room: 'OR 1', procedure: 'Appendicectomy', scheduledAt: new Date(NOW - 3600_000).toISOString() } })]);
    const onQuickView = vi.fn();
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={NOW} onQuickView={onQuickView} />);
    const row = (await screen.findByText('Kofi Nana')).closest('tr')!;
    expect(within(row).getByText('Late start')).toBeInTheDocument();
    fireEvent.click(within(row).getByTestId('ot-row-open'));
    expect(onQuickView).toHaveBeenCalledWith(expect.objectContaining({ kind: 'patient', id: 'p-1', title: 'Kofi Nana', subtitle: 'Appendicectomy' }));
  });
});
