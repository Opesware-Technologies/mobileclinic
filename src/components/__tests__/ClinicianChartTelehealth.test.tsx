/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor chart, follow-ups and telehealth: server routes in server mode, nothing invented on the device. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
vi.mock('../../context/AuthContext.tsx', () => ({
  useAuth: () => ({ currentUser: { id: 'u-doc', fullName: 'Synthetic Doctor', role: 'clinician', facilityName: 'Synthetic Clinic' }, roles: ['clinician'], role: 'clinician' }),
}));
import { FollowUpTracker } from '../FollowUpTracker.tsx';
import { PatientDirectory } from '../PatientDirectory.tsx';
import { RemoteConsult } from '../RemoteConsult.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page } from './apiMock';

const OP = '/api/v1/outpatient-clinical';
const followUp = { id: 'fu-1', patientId: 'p1', patientName: 'Synthetic Patient', patientPhone: '+000', origin: 'encounter', dueDate: '2026-12-01', reason: 'Synthetic review', assignedStaff: 'Synthetic Doctor', status: 'pending', version: 1, notes: [] };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('FollowUpTracker', () => {
  it('server: escalation POSTs escalate-to-consult with the named consultant and no invented link', async () => {
    const reqs = installMockApi({ outpatient_clinical: true }, {
      [`GET ${OP}/follow-ups`]: () => page([followUp]),
      [`POST ${OP}/follow-ups/fu-1/escalate-to-consult`]: () => ({ status: 201, body: { consult: { id: 'rc1' }, followUp: { ...followUp, status: 'contacted' } } }),
    });
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    render(<FollowUpTracker language="en" onDataMutated={vi.fn()} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Details' }));
    expect(screen.queryByRole('button', { name: /SMS/ })).toBeNull(); // patient_engagement OFF: no SMS offered
    fireEvent.click(screen.getByRole('button', { name: 'Request video consultation' }));
    fireEvent.change(screen.getByLabelText('Consultant'), { target: { value: 'Synthetic Specialist' } });
    fireEvent.click(screen.getByRole('button', { name: 'Request' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/escalate-to-consult'))).toBe(true));
    const p = reqs.find((r) => r.path.endsWith('/escalate-to-consult'))!;
    expect(p.body).toEqual({ consultantName: 'Synthetic Specialist', meetingUrl: null });
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(spy).not.toHaveBeenCalled();
  });

  it('device: no SMS action (nothing could be sent); escalation needs a consultant and stores no meeting link', async () => {
    installMockApi({}, {});
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    const sms = vi.spyOn(offlineDb, 'logSms');
    render(<FollowUpTracker language="en" onDataMutated={vi.fn()} />);
    fireEvent.click(screen.getAllByRole('button', { name: 'Details' })[0]);
    expect(screen.queryByRole('button', { name: /SMS/ })).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Request video consultation' }));
    fireEvent.click(screen.getByRole('button', { name: 'Request' }));
    expect(spy).not.toHaveBeenCalled(); // the consultant is required
    fireEvent.change(screen.getByLabelText('Consultant'), { target: { value: 'Synthetic Specialist' } });
    fireEvent.click(screen.getByRole('button', { name: 'Request' }));
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0][0]).not.toHaveProperty('meetingUrl');
    expect(spy.mock.calls[0][0].requestingClinician).toBe('Synthetic Doctor');
    expect(sms).not.toHaveBeenCalled();
  });

  it('server + patient_engagement: SMS is QUEUED from a template, never reported as delivered', async () => {
    const reqs = installMockApi({ outpatient_clinical: true, patient_engagement: true }, {
      [`GET ${OP}/follow-ups`]: () => page([followUp]),
      'GET /api/v1/patient-engagement/notification-templates': () => page([{ id: 'tp1', templateCode: 'FU', category: 'Appointments', nameEn: 'Follow-up reminder', nameFr: 'Rappel', channels: ['sms'], bodyEn: 'b', bodyFr: 'b', isActive: true, version: 1 }]),
      'POST /api/v1/patient-engagement/notifications': () => ({ status: 201, body: { id: 'n1', patientId: 'p1', message: 'm', type: 'appointment_reminder', channel: 'sms', status: 'queued', timestamp: 'now' } }),
    });
    render(<FollowUpTracker language="en" onDataMutated={vi.fn()} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Details' }));
    fireEvent.change(await screen.findByLabelText('SMS template'), { target: { value: 'tp1' } });
    fireEvent.click(screen.getByRole('button', { name: 'Queue SMS reminder' }));
    expect(await screen.findByText(/queued \(status: queued\)/)).toBeInTheDocument();
    const p = reqs.find((r) => r.method === 'POST' && r.path === '/api/v1/patient-engagement/notifications')!;
    expect(p.body).toEqual({ templateId: 'tp1', patientId: 'p1', channel: 'sms', facilityName: 'Synthetic Clinic' });
  });
});

describe('PatientDirectory schedule follow-up', () => {
  it('server: POSTs follow-ups/bulk for the one patient (no invented encounter id), staff = signed-in user', async () => {
    const reqs = installMockApi({ outpatient_clinical: true }, {
      [`GET ${OP}/follow-ups`]: () => page([]),
      [`POST ${OP}/follow-ups/bulk`]: (r) => ({ status: 200, body: { items: [{ ...followUp, patientId: r.body.patientIds[0] }] } }),
    });
    const write = vi.spyOn(offlineDb, 'logChange');
    render(<PatientDirectory language="en" onSelectPatientForConsult={vi.fn()} onOpenEncounterSlip={vi.fn()} onDataMutated={vi.fn()} />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith(`${OP}/follow-ups`))).toBe(true));
    const ids = offlineDb.getPatients().map((pt) => pt.id);
    fireEvent.click(screen.getAllByRole('button', { name: /More|Plus/ })[0]);
    fireEvent.click(await screen.findByRole('button', { name: /Schedule follow-up/ }));
    fireEvent.change(screen.getByPlaceholderText(/Check blood pressure/), { target: { value: 'Synthetic recheck' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save follow-up' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${OP}/follow-ups/bulk`)).toBe(true));
    const p = reqs.find((r) => r.path === `${OP}/follow-ups/bulk`)!;
    expect(p.body).toMatchObject({ reason: 'Synthetic recheck', assignedStaff: 'Synthetic Doctor' });
    expect(p.body.patientIds).toHaveLength(1);
    expect(ids).toContain(p.body.patientIds[0]);
    expect(JSON.stringify(p.body)).not.toMatch(/enc-manual/);
    expect(write.mock.calls.some((c) => c[0] === 'follow_up_records')).toBe(false);
  });
});

describe('RemoteConsult', () => {
  it('device: says video needs the server; the request form offers no roster and the request stores no meeting link', async () => {
    installMockApi({}, {});
    const spy = vi.spyOn(offlineDb, 'createRemoteConsultRequest');
    render(<RemoteConsult language="fr" />);
    expect(screen.getByText(/Les appels vidéo nécessitent le serveur/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Demander un avis spécialisé/ }));
    expect(document.querySelectorAll('#rc-consultants option')).toHaveLength(0); // no built-in specialist roster on the device
    const reason = screen.getByPlaceholderText(/28 semaines/);
    const form = reason.closest('form')!;
    fireEvent.change(form.querySelector('select')!, { target: { value: offlineDb.getPatients()[0].id } });
    fireEvent.change(reason, { target: { value: 'Synthetic reason' } });
    fireEvent.submit(form);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0][0]).not.toHaveProperty('meetingUrl');
    expect(spy.mock.calls[0][0]).not.toHaveProperty('consultantName');
  });

  it('server + video_consultation: opens a telehealth session for a consult (POST /telehealth/sessions)', async () => {
    const consult = { id: 'rc-1', patientId: 'p1', patientName: 'Synthetic Patient', requestingClinician: 'u', priority: 'urgent', status: 'queued', reason: 'r', requestedAt: '2026-11-20T10:00:00Z', consultationType: 'video', version: 1 };
    const reqs = installMockApi({ outpatient_clinical: true, video_consultation: true }, {
      [`GET ${OP}/remote-consults`]: () => page([consult]),
      'GET /api/v1/telehealth/sessions': () => page([]),
      'POST /api/v1/telehealth/sessions': () => ({ status: 201, body: { id: 's1', patientId: 'p1', consultRef: 'rc-1', status: 'SCHEDULED', recordingRequested: false, version: 0 } }),
    });
    render(<RemoteConsult language="en" />);
    fireEvent.click(await screen.findByRole('button', { name: /Open video session/ }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === '/api/v1/telehealth/sessions')).toBe(true));
    const p = reqs.find((r) => r.method === 'POST' && r.path === '/api/v1/telehealth/sessions')!;
    expect(p.body).toEqual({ patientId: 'p1', consultRef: 'rc-1', recordingRequested: false });
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });
});
