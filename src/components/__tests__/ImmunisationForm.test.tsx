/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Immunisation administration form: vaccine picker from the imported EPI schedule, inline validation, one POST per
 * submission with a stable Idempotency-Key on retry, and no request when the immunisation flag is OFF.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react';
import { PaediatricsPanel } from '../PaediatricsPanel.tsx';
import { installApi, uninstallApi, apiCalls } from './wiringTestKit';

afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });
const IMM = '/api/v1/immunisation-cold-chain';
const schedule = { source: 'Clinic EPI import', version: '2026', doses: [{ vaccine: 'BCG', dose: 1 }, { vaccine: 'OPV', dose: 1 }, { vaccine: 'OPV', dose: 2 }] };
const change = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe('ImmunisationAdministrationForm', () => {
  it('offers only the imported schedule vaccines and their doses', async () => {
    installApi(['immunisation_cold_chain'], (r) => (r.path === `${IMM}/schedule` ? { status: 200, body: schedule } : undefined));
    render(<PaediatricsPanel />);
    await screen.findByText(/Clinic EPI import/);
    const vac = screen.getByLabelText('Vaccine') as HTMLSelectElement;
    expect(Array.from(vac.options).map((o) => o.value)).toEqual(['', 'BCG', 'OPV']);
    change('Vaccine', 'OPV');
    expect(Array.from((screen.getByLabelText('Dose number') as HTMLSelectElement).options).map((o) => o.value)).toEqual(['', '1', '2']);
  });

  it('shows inline errors, focuses the first invalid field and sends nothing', async () => {
    const reqs = installApi(['immunisation_cold_chain'], (r) => (r.path === `${IMM}/schedule` ? { status: 200, body: schedule } : undefined));
    render(<PaediatricsPanel />);
    await screen.findByText(/Clinic EPI import/);
    fireEvent.click(screen.getByText('Record vaccination'));
    // The patient is chosen with the picker (no typed free-text ID field in the form); its error is shown under the picker.
    expect(screen.getByTestId('paed-vacc-patient-picker').parentElement!.textContent).toMatch(/required/);
    const vac = screen.getByLabelText('Vaccine');
    expect(vac.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(vac);
    expect(apiCalls(reqs).filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('records an administration; a retry after failure reuses the key; double click sends once', async () => {
    let posts = 0;
    const reqs = installApi(['immunisation_cold_chain'], (r) => {
      if (r.path === `${IMM}/schedule`) return { status: 200, body: schedule };
      if (r.method === 'POST') { posts += 1; return posts === 1 ? { status: 503, body: {} } : { status: 201, body: { id: 'v1', status: 'recorded' } }; }
      return undefined;
    });
    render(<PaediatricsPanel />);
    await screen.findByText(/Clinic EPI import/);
    change('Patient *: Patient ID', 'p-1'); fireEvent.click(screen.getByText('Use this patient')); change('Vaccine', 'OPV'); change('Dose number', '2'); change('Date given', '2026-01-05');
    change('Lot number', 'L-42'); change('Site', 'oral');
    const btn = screen.getByText('Record vaccination');
    fireEvent.click(btn); fireEvent.click(btn);
    expect(await screen.findByText(/Vaccination not recorded/)).toBeTruthy();
    expect(posts).toBe(1);
    fireEvent.click(screen.getByText('Record vaccination'));
    expect(await screen.findByText(/Recorded: OPV dose 2 on 05\/01\/2026/)).toBeTruthy();
    const p = apiCalls(reqs).filter((r) => r.method === 'POST');
    expect(p).toHaveLength(2);
    expect(p[0].path).toBe(`${IMM}/vaccinations`);
    expect(p[1].headers['Idempotency-Key']).toBe(p[0].headers['Idempotency-Key']);
    expect(p[1].body).toEqual({ subjectRef: 'p-1', data: { vaccine: 'OPV', dose: 2, administeredOn: '2026-01-05', lotNumber: 'L-42', site: 'oral' } });
  });

  it('shows the server refusal when no schedule is imported', async () => {
    installApi(['immunisation_cold_chain'], (r) => (r.path === `${IMM}/schedule` ? { status: 422, body: { title: 'x', detail: 'no EPI schedule imported' } } : undefined));
    render(<PaediatricsPanel />);
    expect((await screen.findByRole('alert')).textContent).toMatch(/no EPI schedule imported/);
  });

  it('flag OFF: no immunisation request', async () => {
    const reqs = installApi(['neonatal']);
    render(<PaediatricsPanel />);
    await screen.findByTestId('paediatrics-panel');
    expect(reqs.some((r) => r.path.startsWith(IMM))).toBe(false);
    expect(screen.queryByTestId('paed-vaccination')).toBeNull();
  });
});
