import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { MyShifts, formatMinutes, weekWindow } from '../MyShifts';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const W = '/api/v1/workforce';
const NOW = new Date('2026-11-26T09:00:00');
const now = () => NOW;
const todayShift = { id: 's1', facilityId: 'f1', startTime: new Date('2026-11-26T08:00:00').toISOString(), endTime: new Date('2026-11-26T16:00:00').toISOString(), role: 'triage_nurse', assignedArea: 'Ward A', status: 'scheduled', version: 5 };
const nextShift = { ...todayShift, id: 's2', startTime: new Date('2026-11-28T08:00:00').toISOString(), endTime: new Date('2026-11-28T16:00:00').toISOString(), version: 1 };
const detail = { shift: todayShift, attendance: null, flags: {}, colleagues: ['Colleague One'], clockEnabled: true, canClockIn: true, canClockOut: false };

function base(extra: Record<string, (r: any) => unknown> = {}) {
  return installApi(['workforce'], {
    [`GET ${W}/my-shifts/today`]: () => ({ shift: detail }),
    [`GET ${W}/my-shifts/hours`]: () => ({ from: 'a', to: 'b', scheduledMinutes: 960, workedMinutes: 450, shiftCount: 2 }),
    [`GET ${W}/my-shifts`]: () => ({ items: [nextShift] }),
    ...extra,
  });
}

describe('MyShifts', () => {
  it('flag OFF: honest state and no workforce request', async () => {
    const reqs = installApi(['mobile_practitioner']);
    render(<MyShifts language="en" roles={['triage_nurse']} />);
    expect(await screen.findByText('My shifts is not switched on')).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.some((r) => r.path.startsWith(W))).toBe(false);
  });

  it("today's shift, hours and clock in with If-Match + Idempotency-Key + device time", async () => {
    const reqs = base({ [`POST ${W}/my-shifts/s1/clock-in`]: () => ({ ...detail, canClockIn: false, canClockOut: true }) });
    render(<MyShifts language="en" roles={['triage_nurse']} now={now} />);
    const card = await screen.findByTestId('today-shift');
    await within(card).findByText('Ward A', { exact: false });
    expect(card).toHaveTextContent('On shift now');
    expect(card).toHaveTextContent('Colleague One');
    expect(await screen.findByTestId('hours-week')).toHaveTextContent('7 h 30');
    const today = reqs.find((r) => r.path.startsWith(`${W}/my-shifts/today?`))!;
    expect(today.path).toContain(`from=${encodeURIComponent(new Date('2026-11-26T00:00:00').toISOString())}`);
    fireEvent.click(within(card).getByRole('button', { name: 'Clock in' }));
    await screen.findByText('Clocked in', { selector: '[role=status]' });
    const ci = reqs.find((r) => r.method === 'POST' && r.path === `${W}/my-shifts/s1/clock-in`)!;
    expect(ci.headers['If-Match']).toBe('5');
    expect(ci.headers['Idempotency-Key']).toBeTruthy();
    expect(typeof ci.body.deviceTime).toBe('string');
  });

  it('clock in / out off for the organisation: says so, no buttons', async () => {
    base({ [`GET ${W}/my-shifts/today`]: () => ({ shift: { ...detail, clockEnabled: false, canClockIn: false } }) });
    render(<MyShifts language="en" roles={['triage_nurse']} now={now} />);
    expect(await screen.findByText('Clock in / out is not used by your organisation.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Clock in' })).not.toBeInTheDocument();
  });

  it('no shift today and no upcoming shifts: empty states', async () => {
    base({ [`GET ${W}/my-shifts/today`]: () => ({ shift: null }), [`GET ${W}/my-shifts`]: () => ({ items: [] }) });
    render(<MyShifts language="en" roles={['triage_nurse']} now={now} />);
    expect(await screen.findByText('No shift today')).toBeInTheDocument();
    expect(await screen.findByText('No upcoming shifts.')).toBeInTheDocument();
  });

  it('requests a swap from the swap options', async () => {
    const reqs = base({
      [`GET ${W}/my-shifts/s2/swap-options`]: () => ({ colleagues: [{ userId: 'u2', name: 'Colleague Two', shifts: [{ id: 's9', startTime: nextShift.startTime, endTime: nextShift.endTime, assignedArea: 'Ward B' }] }] }),
      [`POST ${W}/my-shifts/s2/swap-requests`]: () => ({ status: 201, body: { id: 'sw1', status: 'pending_colleague' } }),
    });
    render(<MyShifts language="en" roles={['triage_nurse']} now={now} />);
    fireEvent.click(within(await screen.findByTestId('upcoming-shift')).getByRole('button', { name: 'Swap or cover' }));
    const dlg = await screen.findByRole('dialog');
    fireEvent.click(within(dlg).getByRole('button', { name: 'Send request' }));
    expect(await within(dlg).findByText('Choose a colleague.')).toBeInTheDocument();
    fireEvent.click(await within(dlg).findByLabelText(/Swap with Colleague Two/));
    fireEvent.click(within(dlg).getByRole('button', { name: 'Send request' }));
    await screen.findByText('Request sent. Your colleague is notified.');
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/swap-requests'))!;
    expect(post.body).toEqual({ kind: 'swap', targetUserId: 'u2', targetShiftId: 's9' });
    expect(post.headers['Idempotency-Key']).toBeTruthy();
  });

  it('time off: validates dates, creates, lists and cancels with If-Match', async () => {
    const reqs = base({
      [`GET ${W}/my-time-off`]: () => ({ items: [{ id: 't1', startDate: '2026-12-01', endDate: '2026-12-03', status: 'pending', createdAt: 'x', version: 2 }] }),
      [`POST ${W}/my-time-off`]: () => ({ status: 201, body: { id: 't2' } }),
      [`POST ${W}/my-time-off/t1/cancellation`]: () => ({ id: 't1', status: 'cancelled', version: 3 }),
    });
    render(<MyShifts language="en" roles={['triage_nurse']} now={now} />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Time off' }));
    await screen.findByTestId('timeoff-row');
    fireEvent.change(screen.getByLabelText(/^From/), { target: { value: '2026-12-10' } });
    fireEvent.change(screen.getByLabelText(/^To/), { target: { value: '2026-12-09' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('the end not before the start');
    fireEvent.change(screen.getByLabelText(/^To/), { target: { value: '2026-12-12' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }));
    await screen.findByText('Time-off request sent to HR.');
    expect(reqs.find((r) => r.method === 'POST' && r.path === `${W}/my-time-off`)!.body).toEqual({ startDate: '2026-12-10', endDate: '2026-12-12' });
    fireEvent.click(screen.getByRole('button', { name: 'Cancel request' }));
    await waitFor(() => expect(reqs.some((r) => r.path === `${W}/my-time-off/t1/cancellation`)).toBe(true));
    expect(reqs.find((r) => r.path === `${W}/my-time-off/t1/cancellation`)!.headers['If-Match']).toBe('2');
  });

  it('availability: marks a day and withdraws one (French)', async () => {
    const reqs = base({
      [`GET ${W}/my-unavailability`]: () => ({ items: [{ id: 'u1', day: '2026-12-24', status: 'active', createdAt: 'x', version: 1 }] }),
      [`POST ${W}/my-unavailability`]: () => ({ status: 201, body: { id: 'u2' } }),
      [`POST ${W}/my-unavailability/u1/withdrawal`]: () => ({ id: 'u1', status: 'withdrawn', version: 2 }),
    });
    render(<MyShifts language="fr" roles={['triage_nurse']} now={now} />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Disponibilités' }));
    await screen.findByTestId('unavailable-row');
    const list = reqs.find((r) => r.path.startsWith(`${W}/my-unavailability?`))!;
    expect(list.path).toBe(`${W}/my-unavailability?from=2026-11-26&to=2027-02-25`);
    fireEvent.change(screen.getByLabelText(/^Jour( \*)?$/), { target: { value: '2026-12-31' } });
    fireEvent.click(screen.getByRole('button', { name: 'Marquer indisponible' }));
    await screen.findByText('Jour marqué indisponible.');
    fireEvent.click(screen.getByRole('button', { name: 'Retirer' }));
    await waitFor(() => expect(reqs.find((r) => r.path === `${W}/my-unavailability/u1/withdrawal`)?.headers['If-Match']).toBe('1'));
  });

  it('helpers', () => {
    expect(formatMinutes(450)).toBe('7 h 30');
    expect(formatMinutes(480)).toBe('8 h');
    expect(new Date(weekWindow(NOW).from).getDay()).toBe(1);
  });
});
