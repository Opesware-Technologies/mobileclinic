import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SchedulingDeskPanel } from '../SchedulingDeskPanel.tsx';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const OC = '/api/v1/outpatient-clinical';

describe('SchedulingDeskPanel', () => {
  it('flag OFF: note and no request', async () => {
    const reqs = installApi([]);
    render(<SchedulingDeskPanel />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.startsWith(OC))).toHaveLength(0);
  });
  it('appointments: validates end after start, books with a key, and sends If-Match with the row version', async () => {
    const reqs = installApi(['outpatient_clinical'], {
      [`GET ${OC}/scheduling/appointments`]: () => ({ items: [{ id: 'a1', patientId: 'p1', status: 'requested', version: 3 }] }),
      [`POST ${OC}/scheduling/appointments`]: () => ({ status: 201, body: { id: 'a2', status: 'requested' } }),
      [`POST ${OC}/scheduling/appointments/a1/transitions`]: () => ({ id: 'a1', status: 'confirmed', version: 4 }),
      [`GET ${OC}/scheduling/visit-types`]: () => [{ code: 'V1', nameEn: 'New visit', nameFr: 'Nouvelle visite', active: true }, { code: 'OLD', nameEn: 'Retired', active: false }],
    });
    render(<SchedulingDeskPanel role="clinician" facilityId="f1" />);
    await screen.findByTestId('appt-row');
    // Patient search is off in this mock (no api.patient_access): the picker takes the server patient ID.
    fireEvent.change(screen.getByLabelText('Patient: Patient ID'), { target: { value: 'p9' } });
    fireEvent.click(screen.getByRole('button', { name: 'Use this patient' }));
    expect(screen.getByTestId('sched-facility')).toHaveTextContent('f1');
    const visit = screen.getByLabelText('Visit type') as HTMLSelectElement;
    await waitFor(() => expect(visit.options.length).toBe(2));
    fireEvent.change(visit, { target: { value: 'V1' } });
    fireEvent.change(screen.getByLabelText('Starts at'), { target: { value: '2026-03-01T10:00' } });
    fireEvent.change(screen.getByLabelText('Ends at'), { target: { value: '2026-03-01T09:00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Book' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('end must be after the start');
    fireEvent.change(screen.getByLabelText('Ends at'), { target: { value: '2026-03-01T11:00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Book' }));
    await screen.findByText('Appointment booked.');
    const book = reqs.find((r) => r.method === 'POST' && r.path === `${OC}/scheduling/appointments`)!;
    expect(book.headers['Idempotency-Key']).toBeTruthy();
    expect(book.body).toMatchObject({ patientId: 'p9', facilityId: 'f1', visitTypeCode: 'V1', channel: 'desk' });
    fireEvent.click(screen.getByRole('button', { name: 'Confirm' }));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/a1/transitions'))).toBe(true));
    const tr = reqs.find((r) => r.path.endsWith('/a1/transitions'))!;
    expect(tr.headers['If-Match']).toBe('3');
    expect(tr.body).toEqual({ action: 'confirm' });
  });
  it('queue: UNSET wait target is shown as UNSET and a ticket can be called', async () => {
    const reqs = installApi(['outpatient_clinical'], {
      [`GET ${OC}/patient-queue/tickets`]: () => ({ items: [{ id: 't1', label: 'A-1', servicePointCode: 'A', status: 'waiting', waitMinutes: 12, targetState: 'UNSET', version: 1 }] }),
      [`POST ${OC}/patient-queue/tickets/t1/transitions`]: () => ({ id: 't1', status: 'called' }),
    });
    render(<SchedulingDeskPanel role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Queue' }));
    expect((await screen.findByTestId('ticket-row')).textContent).toMatch(/UNSET/);
    fireEvent.click(screen.getByRole('button', { name: 'Call' }));
    await waitFor(() => expect(reqs.find((r) => r.path.endsWith('/t1/transitions'))?.body).toEqual({ action: 'call' }));
  });
  it('referrals: accept action advances one step; a 409 is shown', async () => {
    installApi(['outpatient_clinical'], {
      [`GET ${OC}/referrals`]: () => ({ items: [{ id: 'r1', patientId: 'p1', workflowStatus: 'requested', version: 2, recipientName: 'Synthetic Hosp' }] }),
      [`POST ${OC}/referrals/r1/accept`]: () => ({ status: 409, body: { status: 409, detail: 'out of order' } }),
    });
    render(<SchedulingDeskPanel role="clinician" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Referrals' }));
    await screen.findByTestId('referral-row');
    fireEvent.click(screen.getByRole('button', { name: 'Accept' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('out of order');
  });
  it('nurse: no Referrals tab (server refuses referrals), statuses translated, loading state before the list', async () => {
    let release: () => void = () => {};
    const gate = new Promise<void>((r) => { release = r; });
    const reqs = installApi(['outpatient_clinical'], {
      [`GET ${OC}/scheduling/appointments`]: () => gate.then(() => ({ items: [{ id: 'a1', patientId: 'p1', status: 'checked_in', channel: 'phone', version: 1 }] })) as unknown,
    });
    render(<SchedulingDeskPanel role="triage_nurse" language="fr" />);
    expect(await screen.findByRole('tab', { name: 'Rendez-vous' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Références|Referrals/ })).toBeNull();
    expect(screen.getAllByText('Chargement…').length).toBeGreaterThan(0);
    expect(screen.queryByText('Aucun rendez-vous.')).toBeNull();
    release();
    const row = await screen.findByTestId('appt-row');
    expect(row).toHaveTextContent('Arrivé');
    expect(row).toHaveTextContent('Téléphone');
    expect(reqs.some((r) => r.path.startsWith(`${OC}/referrals`))).toBe(false);
  });
  it('facility: the caller\'s only server facility is used when none is active', async () => {
    installApi(['outpatient_clinical'], { ['GET /api/v1/platform/identity/me']: () => ({ facilityIds: ['fac-9'] }) });
    render(<SchedulingDeskPanel role="admin" />);
    await waitFor(() => expect(screen.getByTestId('sched-facility')).toHaveTextContent('fac-9'));
  });
  it('tabs: arrow keys move between tabs', async () => {
    installApi(['outpatient_clinical']);
    render(<SchedulingDeskPanel />);
    const tab = await screen.findByRole('tab', { name: 'Appointments' });
    fireEvent.keyDown(tab, { key: 'ArrowRight' });
    expect(screen.getByRole('tab', { name: 'Queue' })).toHaveAttribute('aria-selected', 'true');
  });
});
