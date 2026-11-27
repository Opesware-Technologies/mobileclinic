/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paediatrics screen: children-only picker from the server registry; growth save = server z-scores + a growth_curve form record; vaccination
 * history + due calculation for the child; server dose calculation with the measured weight; device mode says "needs server mode".
 * Also: SpecializedClinics enrolment validation (no pre-filled values). Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react';
import { PaediatricsScreen, pickMeasuredWeight } from '../../PaediatricsScreen.tsx';
import { SpecializedClinics } from '../../SpecializedClinics.tsx';
import { filterChildren } from '../ChildPicker.tsx';
import { offlineDb } from '../../../db/offlineSqlEngine.ts';
import { installApi, uninstallApi, apiCalls } from '../../__tests__/wiringTestKit';
import type { Patient } from '../../../types/index.ts';

const child = { id: 'c1', clinicNumber: 'K-1', fullName: 'Ama Test', age: 1, gender: 'female', phone: '', village: 'V', knownAllergies: [], chronicConditions: [], registeredAt: '2026-01-01' };
const adult = { ...child, id: 'a1', clinicNumber: 'K-2', fullName: 'Grown Up', age: 40 };
const NEO = '/api/v1/inpatient-acute/neonatal/form-records';
const IMM = '/api/v1/immunisation-cold-chain';

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });

describe('helpers', () => {
  it('children only unless adults are included; unknown age is kept', () => {
    const list = [child, adult, { ...child, id: 'x', age: undefined }] as unknown as Patient[];
    expect(filterChildren(list, false).map((p) => p.id)).toEqual(['c1', 'x']);
    expect(filterChildren(list, true)).toHaveLength(3);
  });
  it('entered weight wins, else the most recent measurement; nothing => null', () => {
    expect(pickMeasuredWeight([null, undefined])).toBeNull();
    expect(pickMeasuredWeight([{ kg: 9, measuredOn: '2026-01-01', source: 'growth' }, { kg: 9.5, measuredOn: '2026-02-01', source: 'vitals' }])!.kg).toBe(9.5);
    expect(pickMeasuredWeight([{ kg: 9, measuredOn: '2026-01-01', source: 'entered' }, { kg: 9.5, measuredOn: '2026-02-01', source: 'vitals' }])!.kg).toBe(9);
  });
});

describe('PaediatricsScreen (server mode)', () => {
  it('picks a child, saves growth with z-scores, reads vaccinations and due doses; no weight blocks dosing', async () => {
    const reqs = installApi(['patient_access', 'neonatal', 'immunisation_cold_chain', 'orders_medication'], (r) => {
      if (r.path.startsWith('/api/v1/patient-access/patients')) return { status: 200, body: { items: [child, adult], nextCursor: null } };
      if (r.path.endsWith('/growth-zscores')) return { status: 200, body: { indicator: r.body.indicator, sex: 'female', ageDays: 400, age: 400, ageUnit: 'day', zScore: -2.4, interpolated: false, tailAdjusted: false, referenceSetId: 'g', source: 'WHO import', version: '1' } };
      if (r.path.startsWith(NEO) && r.method === 'POST') return { status: 201, body: { id: 'f1', kind: r.body.kind, answers: r.body.answers, recordedBy: 'dr', recordedAt: '2026-11-26T10:00:00Z', updatedBy: 'dr', updatedAt: '2026-11-26T10:00:00Z', version: 1 } };
      if (r.path.startsWith(`${IMM}/vaccinations`)) return { status: 200, body: { items: [{ id: 'v1', kind: 'vaccination', code: 'BCG', classification: 'x', status: 'recorded', version: 1, subjectRef: 'c1', eventDate: '2025-10-02', data: { vaccine: 'BCG', dose: 1, administeredOn: '2025-10-02' } }], nextCursor: null } };
      if (r.path === `${IMM}/due-calculation`) return { status: 200, body: { items: [{ vaccine: 'PENTA', dose: 1, name: 'Penta 1', status: 'OVERDUE', dueFrom: '2025-11-12', overdueFrom: '2026-01-01', givenOn: null }] } };
      if (r.path === `${IMM}/schedule`) return { status: 200, body: { source: 'EPI', version: '1', doses: [{ vaccine: 'BCG', dose: 1 }] } };
      if (r.path.endsWith('/paediatric-doses')) return { status: 200, body: { mg: 135, ml: 5.4, guard: 'NOT_CONFIGURED', notice: 'Decision support only' } };
      return undefined;
    });
    render(<PaediatricsScreen language="en" roles={['clinician']} />);
    expect(await screen.findByText('Ama Test')).toBeTruthy();
    expect(screen.queryByText('Grown Up')).toBeNull();
    fireEvent.click(screen.getByText('Ama Test'));

    // No weight yet: dosing blocked, no estimate.
    expect(await screen.findByTestId('paed-dosing-weight')).toHaveTextContent(/No measured weight/);
    expect(screen.getByTestId('weight-required')).toBeTruthy();

    fireEvent.change(screen.getAllByLabelText(/^Date of birth/)[0], { target: { value: '2025-10-01' } });
    fireEvent.change(screen.getByLabelText(/^Weight \(kg\)/), { target: { value: '9' } });
    await waitFor(() => expect(screen.getByTestId('paed-dosing-weight')).toHaveTextContent(/Weight 9 kg, measured on .*entered on this screen/));
    fireEvent.click(screen.getByText('Calculate z-scores and save'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path === NEO)).toBe(true));
    const z = apiCalls(reqs).find((r) => r.path.endsWith('/growth-zscores'))!;
    expect(z.body).toMatchObject({ indicator: 'weight_for_age', sex: 'female', dateOfBirth: '2025-10-01', value: 9 });
    const save = apiCalls(reqs).find((r) => r.method === 'POST' && r.path === NEO)!;
    expect(save.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(save.body).toMatchObject({ kind: 'growth_curve', patientId: 'c1', answers: { weightKg: 9, dateOfBirth: '2025-10-01', sex: 'female', zScores: { weight_for_age: -2.4 } } });

    // Vaccinations: history and due doses for this child.
    expect(await screen.findByText('Penta 1')).toBeTruthy();
    expect(screen.getByText('Overdue')).toBeTruthy();
    expect(apiCalls(reqs).some((r) => r.path === `${IMM}/vaccinations?subjectRef=c1&limit=100`)).toBe(true);
    expect(apiCalls(reqs).find((r) => r.path === `${IMM}/due-calculation`)!.body).toMatchObject({ dateOfBirth: '2025-10-01', subjectRef: 'c1' });
  });

  it('server dose calculation uses the measured weight and shows the server notice', async () => {
    const reqs = installApi(['patient_access', 'orders_medication'], (r) => {
      if (r.path.startsWith('/api/v1/patient-access/patients')) return { status: 200, body: { items: [child], nextCursor: null } };
      if (r.path.endsWith('/paediatric-doses')) return { status: 200, body: { mg: 135, ml: 5.4, guard: 'NOT_CONFIGURED', notice: 'Decision support only' } };
      return undefined;
    });
    render(<PaediatricsScreen language="en" roles={['clinician']} patientId="c1" />);
    await screen.findByTestId('paed-selected');
    fireEvent.change(screen.getByLabelText(/^Weight \(kg\)/), { target: { value: '9' } });
    fireEvent.change(await screen.findByLabelText('Dose (mg/kg)'), { target: { value: '15' } });
    fireEvent.click(screen.getByText('Calculate on the server'));
    expect(await screen.findByTestId('server-dose-result')).toHaveTextContent(/135 mg · 5.4 mL/);
    expect(screen.getByTestId('server-dose-result')).toHaveTextContent(/Decision support only/);
    expect(apiCalls(reqs).find((r) => r.path.endsWith('/paediatric-doses'))!.body).toEqual({ weightKg: 9, mgPerKg: 15 });
  });
});

describe('PaediatricsScreen (device mode)', () => {
  it('says which parts need server mode and sends no module request', async () => {
    const reqs = installApi([]);
    vi.spyOn(offlineDb, 'getPatients').mockReturnValue([child as unknown as Patient]);
    render(<PaediatricsScreen language="fr" roles={['clinician']} />);
    fireEvent.click(await screen.findByText('Ama Test'));
    expect(await screen.findByTestId('paed-growth-device')).toHaveTextContent(/Nécessite le mode serveur/);
    expect(screen.getByTestId('paed-vaccines-device')).toBeTruthy();
    expect(screen.getByText(/PEWS\) : pas encore disponible/)).toBeTruthy();
    expect(apiCalls(reqs)).toHaveLength(0);
  });
});

describe('SpecializedClinics enrolment', () => {
  it('starts empty and refuses to enrol without the required ANC fields', async () => {
    installApi([]);
    const spy = vi.spyOn(offlineDb, 'enrollPregnancy');
    render(<SpecializedClinics language="en" />);
    fireEvent.click(screen.getByText('Enroll Patient in ANC'));
    expect((document.getElementById('enrol-edd') as HTMLInputElement).value).toBe('');
    expect((document.getElementById('enrol-g') as HTMLInputElement).value).toBe('');
    expect((document.getElementById('enrol-patient') as HTMLSelectElement).value).toBe('');
    fireEvent.click(screen.getByText('Confirm Enrollment'));
    expect(screen.getByText('Choose a patient.')).toBeTruthy();
    expect(screen.getAllByText('Required.').length).toBeGreaterThanOrEqual(3);
    expect(spy).not.toHaveBeenCalled();
  });
});
