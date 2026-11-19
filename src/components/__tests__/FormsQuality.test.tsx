/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Forms quality (offline mode): inline validation instead of silent returns, vitals plausibility limits, draft-loss
 * confirmation when switching patient / closing a modal, and QualityIncidents occurredAt/anonymous/FR.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react';
import { TriageStation } from '../TriageStation.tsx';
import { PatientDirectory } from '../PatientDirectory.tsx';
import { QualityIncidentsPanel } from '../QualityIncidentsPanel.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';
import { installApi, uninstallApi, apiCalls } from './wiringTestKit';

const t = translations.en;
beforeEach(() => { offlineDb.resetToDefault(); });
afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });

const triage = () => render(<TriageStation language="en" onSelectPatientForConsult={vi.fn()} onDataMutated={vi.fn()} />);

describe('TriageStation', () => {
  it('missing reason and implausible vitals show inline errors, focus the first field and save nothing', async () => {
    const create = vi.spyOn(offlineDb, 'createPreconsult');
    triage();
    fireEvent.click(screen.getAllByRole('button', { name: /Select →/i })[0]);
    const temp = await screen.findByPlaceholderText('36.8');
    expect(temp.getAttribute('min')).toBe('25'); expect(temp.getAttribute('max')).toBe('45'); expect(temp.getAttribute('step')).toBe('0.1');
    fireEvent.change(temp, { target: { value: '375' } });
    expect(screen.getByText(/Outside the plausible range \(25–45 °C\)/)).toBeTruthy();
    fireEvent.click(screen.getByText(t.submitTriage));
    const reason = screen.getByPlaceholderText(t.qReasonPlaceholder);
    expect(reason.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(reason);
    expect(temp.getAttribute('aria-invalid')).toBe('true');
    expect(create).not.toHaveBeenCalled();
  });
  it('switching patient with a draft asks first; cancelling keeps the draft', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    triage();
    fireEvent.click(screen.getAllByRole('button', { name: /Select →/i })[0]);
    const reason = await screen.findByPlaceholderText(t.qReasonPlaceholder);
    fireEvent.change(reason, { target: { value: 'Cough' } });
    fireEvent.click(screen.getByText('Change Patient'));
    expect(confirm).toHaveBeenCalledTimes(1);
    expect((screen.getByPlaceholderText(t.qReasonPlaceholder) as HTMLInputElement).value).toBe('Cough');
  });
});

describe('PatientDirectory registration', () => {
  it('empty name: inline error, no patient created; closing a dirty form asks', async () => {
    const create = vi.spyOn(offlineDb, 'createPatient');
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    render(<PatientDirectory language="en" onSelectPatientForConsult={vi.fn()} onDataMutated={vi.fn()} {...({} as any)} />);
    fireEvent.click(screen.getAllByRole('button', { name: /Register|New Patient/i })[0]);
    const name = await screen.findByLabelText('Full Legal Name');
    fireEvent.click(screen.getByText('Save to SQLite Registry'));
    expect(name.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(name);
    expect(create).not.toHaveBeenCalled();
    fireEvent.change(name, { target: { value: 'Synthetic Person' } });
    fireEvent.click(screen.getByText('Cancel', { selector: 'button' }));
    expect(confirm).toHaveBeenCalled();
    expect(screen.getByLabelText('Full Legal Name')).toBeTruthy();
  });
});

describe('QualityIncidentsPanel', () => {
  const route = (r: { method: string; path: string }) => (r.method === 'POST' ? { status: 201, body: {} } : undefined);
  it('requires the occurrence time, sends the user-entered time and the anonymous flag', async () => {
    const reqs = installApi(['quality_incidents'], route);
    render(<QualityIncidentsPanel />);
    await screen.findByTestId('quality-incidents-panel');
    fireEvent.change(screen.getByLabelText('Incident facility'), { target: { value: 'f1' } });
    fireEvent.change(screen.getByLabelText('Incident description'), { target: { value: 'Fall' } });
    fireEvent.click(screen.getByText('Report incident'));
    expect(screen.getByLabelText('Incident occurred at').getAttribute('aria-invalid')).toBe('true');
    expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(false);
    fireEvent.change(screen.getByLabelText('Incident occurred at'), { target: { value: '2026-01-05T08:30' } });
    fireEvent.click(screen.getByLabelText('Report anonymously'));
    const btn = screen.getByText('Report incident');
    fireEvent.click(btn); fireEvent.click(btn);
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    expect(await screen.findByText('Incident reported.')).toBeTruthy();
    const posts = apiCalls(reqs).filter((r) => r.method === 'POST');
    expect(posts).toHaveLength(1);
    expect(posts[0].body).toMatchObject({ anonymous: true, occurredAt: new Date('2026-01-05T08:30').toISOString() });
  });
  it('renders in French', async () => {
    installApi(['quality_incidents']);
    render(<QualityIncidentsPanel language="fr" />);
    expect(await screen.findByText('Signaler l’incident')).toBeTruthy();
    expect(screen.getByLabelText('Signaler anonymement')).toBeTruthy();
  });
});
