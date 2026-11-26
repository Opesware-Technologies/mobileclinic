import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { OrderingDeskPanel } from '../OrderingDeskPanel.tsx';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const OM = '/api/v1/orders-medication';
const verbal = (o = {}) => ({ id: 'v1', facilityId: 'f', patientId: 'p1', channel: 'verbal', orderText: 'synthetic order', prescriberId: 'dr1', recordedBy: 'n1', readBack: true, state: 'recorded', version: 5, ...o });

describe('OrderingDeskPanel', () => {
  it('flag OFF: note and no request', async () => {
    const reqs = installApi([]);
    render(<OrderingDeskPanel />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.startsWith(OM))).toHaveLength(0);
  });
  it('order entry: states the safety check is decision support, validates, and posts with a key', async () => {
    const reqs = installApi(['orders_medication'], { [`POST ${OM}/prescription-orders`]: () => ({ status: 201, body: { id: 'o1' } }) });
    render(<OrderingDeskPanel role="clinician" />);
    expect(await screen.findByText(/safety check is decision support/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Sign and send order' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('at least one complete line');
    fireEvent.change(screen.getByLabelText('Encounter ID'), { target: { value: 'e1' } });
    fireEvent.change(screen.getByLabelText('Prescriber licence number'), { target: { value: 'L-1' } });
    fireEvent.change(screen.getByLabelText('Signature reference'), { target: { value: 'sig-1' } });
    fireEvent.change(screen.getByLabelText('Medication ID'), { target: { value: 'm1' } });
    fireEvent.change(screen.getByLabelText('Medication name'), { target: { value: 'Synthetic drug' } });
    fireEvent.change(screen.getByLabelText('Quantity'), { target: { value: '10' } });
    fireEvent.click(screen.getByRole('button', { name: 'Sign and send order' }));
    await screen.findByText('Order sent.');
    const p = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/prescription-orders'))!;
    expect(p.headers['Idempotency-Key']).toBeTruthy();
    expect(p.body).toEqual({ encounterId: 'e1', prescriberLicenceNumber: 'L-1', signatureRef: 'sig-1', lines: [{ medicationId: 'm1', medicationName: 'Synthetic drug', quantity: 10 }] });
  });
  it('verbal orders: read-back is required; co-sign sends the row version; a 403 is shown', async () => {
    const reqs = installApi(['orders_medication'], {
      [`GET ${OM}/verbal-orders`]: () => ({ items: [verbal({ overdue: true })] }),
      [`POST ${OM}/verbal-orders/v1/cosignature`]: () => ({ status: 403, body: { status: 403, detail: 'only the named prescriber' } }),
    });
    render(<OrderingDeskPanel role="clinician" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Verbal orders' }));
    expect((await screen.findByTestId('verbal-row')).textContent).toMatch(/Overdue/);
    fireEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Read-back must be confirmed.');
    fireEvent.click(screen.getByRole('button', { name: 'Co-sign' }));
    expect(await screen.findByText(/only the named prescriber/)).toBeInTheDocument();
    expect(reqs.find((r) => r.path.endsWith('/cosignature'))!.headers['If-Match']).toBe('5');
  });
  it('reconciliation: cannot complete with an unreviewed line; completes after a decision', async () => {
    const rec = { id: 'm1', facilityId: 'f', patientId: 'p1', context: 'admission', state: 'draft', version: 1, lines: [{ medicationName: 'Synthetic drug', source: 'patient_reported', decision: 'unreviewed' }] };
    const reqs = installApi(['orders_medication'], {
      [`GET ${OM}/medication-reconciliations`]: () => ({ items: [rec] }),
      [`PUT ${OM}/medication-reconciliations/m1`]: () => ({ ...rec, version: 2 }),
      [`POST ${OM}/medication-reconciliations/m1/completion`]: () => ({ ...rec, state: 'completed', version: 3 }),
    });
    render(<OrderingDeskPanel role="clinician" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Medication reconciliation' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
    fireEvent.click(screen.getByRole('button', { name: 'Complete reconciliation' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('needs a decision');
    fireEvent.change(screen.getByLabelText('Decision'), { target: { value: 'continue' } });
    fireEvent.click(screen.getByRole('button', { name: 'Complete reconciliation' }));
    await screen.findByText('Reconciliation completed.');
    expect(reqs.find((r) => r.method === 'PUT')!.headers['If-Match']).toBe('1');
    expect(reqs.find((r) => r.path.endsWith('/completion'))!.headers['If-Match']).toBe('2');
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Complete reconciliation' })).toBeNull());
  });

  it('safety check: shows the server findings and what was not coded (POST medication-safety/checks)', async () => {
    const reqs = installApi(['orders_medication'], {
      [`POST ${OM}/medication-safety/checks`]: () => ({ status: 200, body: {
        dataset: { id: 'd', version: 1, source: 'ClinicSet', sourceVersion: '1', licence: 'x', entryCount: 1, active: true, importedBy: 'a', importedAt: 'now', contentSha256: 'h', replay: false },
        findings: [{ type: 'interaction', severity: 'high', message: 'Synthetic interaction', codes: [] }], notChecked: [], review: 'r' } }),
    });
    render(<OrderingDeskPanel role="clinician" />);
    fireEvent.change(await screen.findByLabelText('Medication name'), { target: { value: 'Amoxicillin' } });
    fireEvent.click(screen.getByRole('button', { name: 'Check medication safety' }));
    const report = await screen.findByTestId('safety-report');
    await waitFor(() => expect(report.textContent).toMatch(/Synthetic interaction/));
    const p = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/medication-safety/checks'))!;
    expect(p.body.proposed[0].drug).toEqual({ system: 'ATC', code: 'J01CA04' });
  });
});
