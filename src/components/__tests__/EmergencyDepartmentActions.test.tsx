/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ED board actions: only the clinician writes (the triage nurse and admin read), new visit (Idempotency-Key), triage colour and assignment
 * (If-Match, written to the key the board reads), one step on the server flow (bay saved first), disposition with outcome and the
 * admission callback, a 412 shown in plain words, and the answer-key helper.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { EmergencyDepartmentBoard } from '../EmergencyDepartmentBoard';
import { withAnswer, TRIAGE_KEYS, TRIAGE_KEY } from '../../api/emergencyApi';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page, problem, type Req } from './apiMock';

const NOW = Date.parse('2026-11-26T12:00:00Z');
const VISITS = '/api/v1/outpatient-clinical/emergency/visits';
const visit = (over: Record<string, unknown> = {}) => ({
  id: 'v1', kind: 'emergency_visit', status: 'triage', patientId: 'p-1', answers: { patientName: 'Ama Owusu', arrivedAt: '2026-11-26T11:30:00Z' }, version: 3, ...over,
});
const saved = (body: any, over: Record<string, unknown> = {}) => ({ status: 200, body: { ...visit(), ...body, version: 4, ...over } });

function setup(rows: unknown[], extra: Record<string, (r: Req) => { status: number; body: unknown }> = {}) {
  return installMockApi({ emergency: true, outpatient_clinical: true }, { [`GET ${VISITS}`]: () => page(rows), ...extra });
}

describe('emergencyApi.withAnswer', () => {
  it('writes to the alias the board already reads, else the canonical key; null clears', () => {
    expect(withAnswer({ triageCategory: 'green' }, TRIAGE_KEYS, TRIAGE_KEY, 'red')).toEqual({ triageCategory: 'red' });
    expect(withAnswer({ other: 1 }, TRIAGE_KEYS, TRIAGE_KEY, 'red')).toEqual({ other: 1, triageColour: 'red' });
    expect(withAnswer({ triageColour: 'red' }, TRIAGE_KEYS, TRIAGE_KEY, null)).toEqual({});
  });
});

describe('ED board actions', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(false); });
  afterEach(() => { cleanup(); setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });

  it('triage nurse and admin read only: no new-visit button, no row actions', async () => {
    setup([visit()]);
    const { unmount } = render(<EmergencyDepartmentBoard language="en" roles={['triage_nurse']} now={NOW} />);
    expect(await screen.findByText('Ama Owusu')).toBeInTheDocument();
    expect(screen.queryByTestId('ed-new')).toBeNull();
    expect(screen.queryByTestId('ed-actions')).toBeNull();
    unmount();
    render(<EmergencyDepartmentBoard language="en" roles={['admin']} now={NOW} />);
    expect(await screen.findByText('Ama Owusu')).toBeInTheDocument();
    expect(screen.queryByTestId('ed-new')).toBeNull();
  });

  it('clinician opens a new visit with an Idempotency-Key (patient, arrival mode, complaint, assigned to me)', async () => {
    const reqs = setup([], { [`POST ${VISITS}`]: (r) => ({ status: 201, body: { ...visit(), status: 'arrival', ...r.body, id: 'v9', version: 1 } }) });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} currentUser={{ id: 'u-7', name: 'Dr Mbarga' }} />);
    fireEvent.click(await screen.findByTestId('ed-new'));
    const dlg = screen.getByTestId('ed-new-visit');
    // nothing chosen: refused locally, nothing sent
    fireEvent.click(within(dlg).getByTestId('ed-new-visit-save'));
    expect(within(dlg).getByText('Choose the patient.')).toBeInTheDocument();
    // patient_access is OFF here, so the picker takes the patient ID
    fireEvent.change(within(dlg).getByLabelText('Patient: Patient ID'), { target: { value: 'p-42' } });
    fireEvent.click(within(dlg).getByText('Use this patient'));
    fireEvent.change(within(dlg).getByLabelText(/Arrival mode/), { target: { value: 'ambulance' } });
    fireEvent.change(within(dlg).getByLabelText(/Presenting complaint/), { target: { value: 'Chest pain' } });
    fireEvent.click(within(dlg).getByLabelText(/Red: immediate/));
    fireEvent.click(within(dlg).getByTestId('ed-new-visit-save'));
    await waitFor(() => expect(screen.queryByTestId('ed-new-visit')).toBeNull());
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe(VISITS);
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toMatchObject({
      kind: 'emergency_visit', patientId: 'p-42',
      answers: { arrivalMode: 'ambulance', chiefComplaint: 'Chest pain', triageColour: 'red', assignedClinician: 'Dr Mbarga', assignedClinicianId: 'u-7' },
    });
    expect(typeof post.body.answers.arrivedAt).toBe('string');
    // the board reloads after the save
    expect(reqs.filter((r) => r.method === 'GET' && r.path.startsWith(VISITS)).length).toBeGreaterThanOrEqual(2);
  });

  it('sets the triage colour with If-Match, keeping the other answers and the key the board reads', async () => {
    const reqs = setup([visit({ answers: { patientName: 'Ama Owusu', triageCategory: 'green', bay: 'B2' } })], {
      [`PUT ${VISITS}/v1`]: (r) => saved(r.body),
    });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Triage colour: Ama Owusu/ }));
    const dlg = screen.getByTestId('ed-triage');
    expect(within(dlg).getByText(/within 10 min/)).toBeInTheDocument();
    fireEvent.click(within(dlg).getByLabelText(/Orange: very urgent/));
    fireEvent.click(within(dlg).getByTestId('ed-triage-save'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.headers['If-Match']).toBe('3');
    expect(put.body.answers).toMatchObject({ patientName: 'Ama Owusu', triageCategory: 'orange', bay: 'B2' });
    expect(put.body.answers.triageColour).toBeUndefined();
  });

  it('assigns the signed-in clinician', async () => {
    const reqs = setup([visit()], { [`PUT ${VISITS}/v1`]: (r) => saved(r.body) });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} currentUser={{ id: 'u-7', name: 'Dr Mbarga' }} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Assign clinician: Ama Owusu/ }));
    fireEvent.click(within(screen.getByTestId('ed-assign')).getByTestId('ed-assign-save'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT')!.body.answers).toMatchObject({ assignedClinician: 'Dr Mbarga', assignedClinicianId: 'u-7' });
  });

  it('moves triage -> bay: saves the bay first, then the step with the new version', async () => {
    const reqs = setup([visit()], {
      [`PUT ${VISITS}/v1`]: (r) => saved(r.body),
      [`POST ${VISITS}/v1/transition`]: (r) => saved({}, { status: r.body.to, version: 5 }),
    });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Next step: Ama Owusu/ }));
    const dlg = screen.getByTestId('ed-next');
    fireEvent.change(within(dlg).getByLabelText(/Bay or location/), { target: { value: 'RESUS-1' } });
    fireEvent.click(within(dlg).getByTestId('ed-next-save'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/transition'))).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    const step = reqs.find((r) => r.path.endsWith('/transition'))!;
    expect(put.body.answers.bay).toBe('RESUS-1');
    expect(step.body).toEqual({ to: 'bay' });
    expect(step.headers['If-Match']).toBe('4');
  });

  it('records the disposition with its outcome and asks for the admission when admitted', async () => {
    const reqs = setup([visit({ status: 'treatment' })], {
      [`POST ${VISITS}/v1/transition`]: (r) => saved({}, { status: r.body.to, outcome: r.body.outcome }),
    });
    const onRequestAdmission = vi.fn();
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} onRequestAdmission={onRequestAdmission} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Record disposition: Ama Owusu/ }));
    const dlg = screen.getByTestId('ed-disposition');
    for (const label of ['Discharged home', 'Admitted', 'To theatre', 'Transferred / referred', 'Died']) expect(within(dlg).getByLabelText(label)).toBeInTheDocument();
    fireEvent.click(within(dlg).getByLabelText('Admitted'));
    fireEvent.click(within(dlg).getByTestId('ed-disposition-save'));
    await waitFor(() => expect(onRequestAdmission).toHaveBeenCalledWith('p-1'));
    const step = reqs.find((r) => r.path.endsWith('/transition'))!;
    expect(step.body).toEqual({ to: 'disposition', outcome: 'admit' });
    expect(step.headers['If-Match']).toBe('3');
  });

  it('a disposed visit shows its outcome and no step; an admitted one offers the admission request', async () => {
    setup([visit({ status: 'disposition', outcome: 'admit', outcomeAt: '2026-11-26T11:50:00Z' })]);
    const onRequestAdmission = vi.fn();
    render(<EmergencyDepartmentBoard language="fr" roles={['clinician']} now={NOW} onRequestAdmission={onRequestAdmission} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    expect(within(row).getByTestId('ed-outcome')).toHaveTextContent('Hospitalisé');
    expect(within(row).queryByRole('button', { name: /Étape suivante/ })).toBeNull();
    fireEvent.click(within(row).getByRole('button', { name: 'Demander l’hospitalisation' }));
    expect(onRequestAdmission).toHaveBeenCalledWith('p-1');
  });

  it('a 412 (changed by someone else) is shown in plain words and the board reloads', async () => {
    const reqs = setup([visit()], { [`PUT ${VISITS}/v1`]: () => problem(412, 'version mismatch') });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    const row = (await screen.findByText('Ama Owusu')).closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: /Triage colour: Ama Owusu/ }));
    fireEvent.click(screen.getByLabelText(/Yellow: urgent/));
    fireEvent.click(screen.getByTestId('ed-triage-save'));
    expect(await within(screen.getByTestId('ed-triage')).findByRole('alert')).toHaveTextContent('changed by someone else');
    await waitFor(() => expect(reqs.filter((r) => r.method === 'GET' && r.path.startsWith(VISITS)).length).toBeGreaterThanOrEqual(2));
  });
});
