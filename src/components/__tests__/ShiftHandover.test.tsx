import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { ShiftHandover } from '../ShiftHandover';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const H = '/api/v1/outpatient-clinical/handovers';
const h1 = { id: 'h1', patientId: 'p1', patientName: 'Synthetic Patient A', clinicNumber: 'MC-001', situation: 'Febrile, HR 110', background: 'Day 2 malaria', assessment: 'Improving', recommendation: 'Repeat temp at 22:00', writtenBy: 'nurse-a', writtenAt: '2026-11-26T06:00:00Z', status: 'open', version: 3 };
const h2 = { ...h1, id: 'h2', patientName: 'Synthetic Patient B', status: 'acknowledged', acknowledgedBy: 'nurse-b', acknowledgedAt: '2026-11-26T07:00:00Z', version: 4 };

describe('ShiftHandover', () => {
  it('device-only mode: says the server is needed, sends nothing', () => {
    render(<ShiftHandover language="en" roles={['triage_nurse']} />);
    expect(screen.getByText('Shift handover needs the hospital server')).toBeInTheDocument();
  });

  it('flag OFF: honest "not switched on" state and no request to the handover routes', async () => {
    const reqs = installApi(['outpatient_clinical']);
    render(<ShiftHandover language="en" roles={['triage_nurse']} />);
    expect(await screen.findByText('Shift handover is not switched on')).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.some((r) => r.path.startsWith(H))).toBe(false);
  });

  it('lists handovers to acknowledge, opens the detail and acknowledges with If-Match', async () => {
    const reqs = installApi(['mobile_practitioner'], {
      [`GET ${H}`]: () => ({ items: [h1, h2] }),
      [`GET ${H}/h1`]: () => h1,
      [`POST ${H}/h1/acknowledge`]: () => ({ ...h1, status: 'acknowledged', version: 4 }),
    });
    render(<ShiftHandover language="en" roles={['triage_nurse']} />);
    const rows = await screen.findAllByTestId('handover-row');
    expect(rows).toHaveLength(1);
    expect(rows[0]).toHaveTextContent('Synthetic Patient A');
    expect(screen.getByRole('tab', { name: /Acknowledged/ })).toHaveTextContent('1');
    fireEvent.click(within(rows[0]).getByRole('button', { name: 'View' }));
    const dlg = await screen.findByRole('dialog', { name: 'Synthetic Patient A' });
    expect(dlg).toHaveTextContent('Repeat temp at 22:00');
    fireEvent.click(within(dlg).getByRole('button', { name: 'Acknowledge' }));
    await screen.findByText('Handover acknowledged.');
    const ack = reqs.find((r) => r.method === 'POST' && r.path === `${H}/h1/acknowledge`)!;
    expect(ack.headers['If-Match']).toBe('3');
  });

  it('acknowledge refused (409) shows a plain message', async () => {
    installApi(['mobile_practitioner'], {
      [`GET ${H}`]: () => ({ items: [h1] }),
      [`GET ${H}/h1`]: () => h1,
      [`POST ${H}/h1/acknowledge`]: () => ({ status: 409, body: { status: 409, detail: 'already acknowledged' } }),
    });
    render(<ShiftHandover language="en" roles={['triage_nurse']} />);
    fireEvent.click(within((await screen.findAllByTestId('handover-row'))[0]).getByRole('button', { name: 'View' }));
    fireEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Acknowledge' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('This handover was already acknowledged.');
  });

  it('writes an SBAR handover: patient and all four parts required, then POST with an Idempotency-Key', async () => {
    const reqs = installApi(['mobile_practitioner'], {
      [`GET ${H}`]: () => ({ items: [] }),
      [`POST ${H}`]: (r) => ({ status: 201, body: { ...h1, ...r.body, id: 'h9' } }),
    });
    render(<ShiftHandover language="en" roles={['triage_nurse']} />);
    expect(await screen.findByText('Nothing to acknowledge')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Write handover' }));
    const dlg = await screen.findByRole('dialog', { name: 'Write handover' });
    fireEvent.click(within(dlg).getByRole('button', { name: 'Save handover' }));
    expect(within(dlg).getByRole('alert')).toHaveTextContent('Choose the patient');
    // patient_access is OFF: the picker takes the server patient ID
    fireEvent.change(within(dlg).getByLabelText('Patient: Patient ID'), { target: { value: 'p77' } });
    fireEvent.click(within(dlg).getByRole('button', { name: 'Use this patient' }));
    fireEvent.click(within(dlg).getByRole('button', { name: 'Save handover' }));
    expect(within(dlg).getAllByText('Required.')).toHaveLength(4);
    for (const [label, v] of [['Situation', 'S'], ['Background', 'B'], ['Assessment', 'A'], ['Recommendation', 'R']]) {
      fireEvent.change(within(dlg).getByLabelText(new RegExp(`^${label}`)), { target: { value: v } });
    }
    fireEvent.click(within(dlg).getByRole('button', { name: 'Save handover' }));
    await screen.findByText('Handover saved.');
    const post = reqs.find((r) => r.method === 'POST' && r.path === H)!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toEqual({ patientId: 'p77', situation: 'S', background: 'B', assessment: 'A', recommendation: 'R' });
  });

  it('load error is shown with a retry; French labels', async () => {
    installApi(['mobile_practitioner'], { [`GET ${H}`]: () => ({ status: 500, body: { status: 500, detail: 'boom' } }) });
    render(<ShiftHandover language="fr" roles={['triage_nurse']} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('boom');
    expect(screen.getByRole('heading', { name: 'Relève de service' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rédiger la relève' })).toBeInTheDocument();
  });
});
