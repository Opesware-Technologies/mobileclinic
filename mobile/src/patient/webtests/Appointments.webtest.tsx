import './mocks';
import { router } from 'expo-router';
import { ApiProblem } from '../../api/problem';
import { byLabel, empty, fail404, fail500, fake, never, press, render, setApi, text, type } from './harness';
import { AppointmentDetail, AppointmentsScreen, RequestAppointmentScreen } from '../screens/Appointments';

describe('Appointments list', () => {
  it('loading skeleton', async () => { setApi({ appointments: never }); await render(<AppointmentsScreen />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('empty state', async () => { setApi({ appointments: empty }); await render(<AppointmentsScreen />); expect(text()).toContain('No visits yet'); });
  it('error state', async () => { setApi({ appointments: fail500 }); await render(<AppointmentsScreen />); expect(text()).toContain('Something went wrong on our side'); expect(text()).toContain('Retry'); });
  it('not-available state when the server lacks the endpoint', async () => { setApi({ appointments: fail404 }); await render(<AppointmentsScreen />); expect(text()).toContain('switched on for your clinic'); });
  it('data: upcoming and past groups, opens detail on phone', async () => {
    setApi({}); await render(<AppointmentsScreen />);
    expect(text()).toContain('UPCOMING'); expect(text()).toContain('PAST'); expect(text()).toContain('Confirmed'); expect(text()).toContain('Cancelled');
    const row = document.querySelector('[aria-label^="Follow-up"]') as HTMLElement; row.click();
    expect(router.push).toHaveBeenCalledWith('/(patient)/appointment/a1');
  });
  it('iPad: list and detail side by side', async () => {
    setApi({}); await render(<AppointmentsScreen />, { width: 1024 });
    expect(text()).toContain('Reschedule'); expect(text()).toContain('When');
  });
});

describe('Appointment detail', () => {
  it('loading', async () => { setApi({ appointments: never }); await render(<AppointmentDetail id="a1" mode="page" />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('error', async () => { setApi({ appointments: fail500 }); await render(<AppointmentDetail id="a1" mode="page" />); expect(text()).toContain('Something went wrong on our side'); });
  it('cancel requires a reason and confirms in a sheet', async () => {
    const cancel = jest.fn(async () => ({ id: 'a1' }));
    setApi({ cancelAppointment: cancel as never }); await render(<AppointmentDetail id="a1" mode="page" />);
    expect(text()).toContain('Confirmed');
    await press('Cancel visit');
    expect(text()).toContain('Cancel this visit?');
    const buttons = document.querySelectorAll('[aria-label="Cancel visit"]');
    const confirm = buttons[buttons.length - 1] as HTMLElement;
    expect(confirm.getAttribute('aria-disabled')).toBe('true');
    await type('Reason', 'Travelling');
    confirm.click(); await new Promise((r) => setTimeout(r, 0));
    await new Promise((r) => setTimeout(r, 10));
    expect(cancel).toHaveBeenCalledWith('pp1', expect.objectContaining({ id: 'a1', version: 1 }), 'Travelling');
  });
});

describe('Request a visit', () => {
  it('validates date and reason before sending', async () => {
    const req = jest.fn(async () => ({ id: 'n' }));
    setApi({ requestAppointment: req as never }); await render(<RequestAppointmentScreen />);
    expect(byLabel('Send request')!.getAttribute('aria-disabled')).toBe('true');
    expect(text()).toContain('Antenatal care');
    await type('Preferred date', '2099-01-15'); await type('Reason (optional)', 'Headaches');
    await press('Send request');
    const all = document.querySelectorAll('[aria-label="Send request"]');
    (all[all.length - 1] as HTMLElement).click();
    await new Promise((r) => setTimeout(r, 10));
    expect(req).toHaveBeenCalledWith('pp1', { facilityId: 'FAC-DEMO-1', visitTypeCode: 'GENERAL_CONSULTATION', preferredDate: '2099-01-15', period: 'any', minutes: 20, reason: 'Headaches' });
    void fake;
  });
  it('explains FACILITY_NOT_ALLOWED in plain words', async () => {
    const req = jest.fn(() => Promise.reject(new ApiProblem(422, { status: 422, title: 'Unprocessable', detail: 'FACILITY_NOT_ALLOWED: visits can be requested only at …' })));
    setApi({ requestAppointment: req as never }); await render(<RequestAppointmentScreen />);
    await type('Preferred date', '2099-01-15');
    await press('Send request');
    const all = document.querySelectorAll('[aria-label="Send request"]');
    (all[all.length - 1] as HTMLElement).click();
    await new Promise((r) => setTimeout(r, 20));
    await press('Preferred date').catch(() => undefined);
    expect(text()).toContain('only be requested at a clinic where you are registered');
  });
  it('says when online booking is not open (no visit types)', async () => {
    setApi({ visitTypes: async () => [] }); await render(<RequestAppointmentScreen />);
    expect(text()).toContain('Online booking is not open');
  });
});
