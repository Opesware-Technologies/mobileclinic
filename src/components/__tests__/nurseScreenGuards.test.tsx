/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Nurse account, screens other than the dashboard: Facility overview links guarded by canSeeTab and waiting numbers from the server queue;
 * the quick-view drawer names its real target and has no duplicate Triage button; the Lab link of the health summary is role-guarded;
 * the cold-chain register is used by the nurse when the module is ON and every reading carries who recorded it.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import type { AppRole } from '../../types/index';

const auth = vi.hoisted(() => ({ roles: ['triage_nurse'] as AppRole[] }));
vi.mock('../../context/AuthContext', () => ({
  useAuth: () => ({
    currentUser: { id: 'u-nurse', email: 'nurse@example.test', fullName: 'Nurse Test', role: auth.roles[0], roles: auth.roles },
    isAuthenticated: true, role: auth.roles[0], roles: auth.roles, logout: () => {}, switchRole: () => {},
  }),
}));

import { FacilityOverview } from '../FacilityOverview';
import { QuickViewDrawer } from '../ui/QuickViewDrawer';
import { PatientHealthSummary } from '../clinical/PatientHealthSummary';
import { ColdChainCalculatorsHub } from '../ColdChainCalculatorsHub';
import { offlineDb } from '../../db/offlineSqlEngine';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page } from './apiMock';

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); auth.roles = ['triage_nurse']; });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('FacilityOverview (nurse)', () => {
  it('tiles to screens the nurse may not open are not clickable; allowed ones navigate', () => {
    const go = vi.fn();
    render(<FacilityOverview language="en" onSelectTab={go} />);
    for (const id of ['overview-tile-staff', 'overview-tile-visits', 'overview-tile-alerts']) {
      expect(screen.getByTestId(id).tagName).not.toBe('BUTTON');
    }
    expect(screen.queryByRole('button', { name: 'View all alerts' })).toBeNull();
    fireEvent.click(screen.getByTestId('overview-tile-waiting'));
    expect(go).toHaveBeenCalledWith('triage');
    expect(go).not.toHaveBeenCalledWith('alerts');
  });

  it('visits today counts only encounters dated today (no "all encounters" fallback)', () => {
    vi.spyOn(offlineDb, 'getEncounters').mockReturnValue([{ id: 'e1', patientId: 'p', date: '2020-01-01' } as never]);
    render(<FacilityOverview language="en" />);
    expect(within(screen.getByTestId('overview-tile-visits')).getByText('0')).toBeInTheDocument();
  });

  it('waiting numbers come from the server triage desk queue when api.hospital_operations is ON', async () => {
    installMockApi({ hospital_operations: true }, {
      'GET /api/v1/hospital-operations/queues/triage': () => page([
        { id: 'w1', queue: 'triage', patientId: 'p1', title: 'A', priority: 'stat', status: 'open' },
        { id: 'w2', queue: 'triage', patientId: 'p2', title: 'B', priority: 'routine', status: 'open' },
      ]),
    });
    render(<FacilityOverview language="en" />);
    const tile = screen.getByTestId('overview-tile-waiting');
    await waitFor(() => expect(within(tile).getByText('2')).toBeInTheDocument());
    expect(within(tile).getByText(/1 emergency · Triage desk queue \(server\)/)).toBeInTheDocument();
  });
});

describe('QuickViewDrawer (nurse)', () => {
  it('a patient quick view targeting triage shows ONE triage button, and the Lab link is hidden for the nurse', () => {
    const pat = offlineDb.getPatients()[0];
    render(<QuickViewDrawer item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'triage', targetLabel: 'Open Patient Directory' }}
      language="en" roles={['triage_nurse']} onClose={() => {}} onNavigate={() => {}} />);
    expect(screen.getAllByRole('button', { name: /triage/i })).toHaveLength(1);
    expect(screen.queryByRole('button', { name: /Patient Directory/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Lab/ })).toBeNull();
  });

  it('the target button names the screen it really opens, whatever label the caller passed', () => {
    const pat = offlineDb.getPatients()[0];
    const go = vi.fn();
    render(<QuickViewDrawer item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'ipd', targetLabel: 'Open Patient Directory' }}
      language="fr" roles={['triage_nurse']} onClose={() => {}} onNavigate={go} />);
    fireEvent.click(screen.getByRole('button', { name: /Ouvrir : services et hospitalisations/ }));
    expect(go).toHaveBeenCalledWith('ipd');
  });
});

describe('PatientHealthSummary Lab link', () => {
  it('is shown only to roles that may open the laboratory screen', () => {
    const pat = offlineDb.getPatients()[0];
    const { unmount } = render(<PatientHealthSummary patient={pat} language="en" onNavigate={() => {}} />);
    expect(screen.queryByRole('button', { name: /^Lab/ })).toBeNull();
    unmount();
    auth.roles = ['clinician'];
    render(<PatientHealthSummary patient={pat} language="en" onNavigate={() => {}} />);
    expect(screen.getByRole('button', { name: /^Lab/ })).toBeInTheDocument();
  });
});

describe('ColdChainCalculatorsHub (nurse, server register)', () => {
  it('uses the server register when the module is ON and saves who recorded the reading', async () => {
    const reqs = installMockApi({ immunisation_cold_chain: true }, {
      'GET /api/v1/immunisation-cold-chain/records': () => page([
        { id: 'r1', kind: 'fridge_temperature_log', status: 'recorded', title: 'EPI', data: { fridge: 'EPI', tempC: 5, readingAt: '2026-11-26T08:00:00Z', recordedBy: 'Nurse Earlier' }, version: 1 },
      ]),
      'POST /api/v1/immunisation-cold-chain/records': (r) => ({ status: 201, body: { id: 'r2', kind: r.body.kind, status: 'recorded', title: r.body.title, data: r.body.data, version: 1 } }),
    });
    render(<ColdChainCalculatorsHub roles={['triage_nurse']} />);
    expect(await screen.findByText('Nurse Earlier')).toBeInTheDocument();
    expect(screen.queryByText(/kept on this device/)).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Record reading' }));
    fireEvent.change(screen.getByLabelText('Fridge'), { target: { value: 'EPI' } });
    fireEvent.change(screen.getByLabelText('Temperature (°C)'), { target: { value: '4' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save reading' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === '/api/v1/immunisation-cold-chain/records')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.body.data).toMatchObject({ fridge: 'EPI', tempC: 4, recordedBy: 'Nurse Test', recordedById: 'u-nurse' });
  });
});
