/**
 * Generic standards-assessment screen (mocked fetch; registry mocked because few packs are merged on main).
 * OFF => nothing rendered and ZERO standards requests; ON => standards list, create (Idempotency-Key), review (If-Match, note when flagged), rule-config (admin).
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('../../api/standardsModules.generated', () => ({
  GENERATED_STANDARDS_MODULES: [
    { module: 'cssd', basePath: '/api/v1/operations-pack/cssd', ruleField: 'ruleCode', subjectField: 'subjectRef', subjectMaxLength: 200, inputKinds: ['boolean', 'number', 'string'], ruleHasParams: true, ruleConfig: true, paramMaxLength: 60, listFilters: ['ruleCode', 'status'] },
    { module: 'dental', basePath: '/api/v1/standards-pack/dental', ruleField: 'instrument', subjectField: 'patientId', subjectMaxLength: null, inputKinds: [], ruleHasParams: false, ruleConfig: false, paramMaxLength: null, listFilters: ['instrument', 'status'] },
  ],
}));

import { StandardsAssessmentScreen } from '../StandardsAssessmentScreen.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { STANDARDS_FR_KEYS } from '../../i18n/standardsScreens';

const BASE = 'https://api.test';
const CSSD = '/api/v1/operations-pack/cssd';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }

function installApi(flagsOn: string[], flagged = true) {
  const reqs: Req[] = [];
  const assessment = { id: 'a1', facilityId: 'f1', ruleCode: 'AAMI-ST79', inputs: { cycles: 3 }, paramsUsed: { limit: '5' }, score: 82.5, band: 'amber', flags: flagged ? ['LOAD_OVER_LIMIT'] : [], ruleEdition: '2017', status: 'recorded', version: 4 };
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (r.path === `${CSSD}/standards`) return reply(200, { banner: 'Verification required', configs: [{ ruleCode: 'AAMI-ST79', params: { limit: '5' }, version: 2 }],
      items: [{ code: 'AAMI-ST79', title: 'Steam cycle', standard: 'AAMI ST79', edition: '2017', citation: 'Sec 10', inputs: ['cycles', 'dry'], params: ['limit'] }] });
    if (r.method === 'POST' && r.path.endsWith('/review')) return reply(200, { ...assessment, status: 'reviewed', version: 5 });
    if (r.method === 'POST') return reply(201, assessment);
    if (r.method === 'PUT') return reply(200, { ruleCode: 'AAMI-ST79', params: { limit: '7' }, version: 3 });
    if (r.path.startsWith(`${CSSD}/assessments`)) return reply(200, { items: [assessment], nextCursor: null });
    return reply(404, { status: 404 });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('StandardsAssessmentScreen', () => {
  it('OFF: an explanatory empty state (never a blank page) and no standards request', async () => {
    const reqs = installApi([]);
    render(<StandardsAssessmentScreen role="clinician" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.getByText('No standards module is available for your role.')).toBeTruthy();
    expect(reqs.filter((r) => /operations-pack|standards-pack/.test(r.path))).toHaveLength(0);
  });

  it('nurse: modules the server refuses to the nurse are not offered (empty state, no 403 request)', async () => {
    const reqs = installApi(['cssd']);
    render(<StandardsAssessmentScreen role="triage_nurse" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(await screen.findByText('No standards module is available for your role.')).toBeTruthy();
    expect(screen.queryByText('Your role cannot open this screen.')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(CSSD))).toHaveLength(0);
  });

  it('picker lists only flag-enabled modules', async () => {
    installApi(['cssd']);
    render(<StandardsAssessmentScreen role="clinician" />);
    await screen.findByText(/Steam cycle/);
    const opts = screen.getAllByRole('option').map((o) => o.textContent);
    expect(opts.some((o) => /Central Sterile/.test(o ?? ''))).toBe(true);
    expect(opts.some((o) => /dental/i.test(o ?? ''))).toBe(false);
  });

  it('ON: lists rule, standard, edition, citation and the pack banner', async () => {
    const reqs = installApi(['cssd']);
    render(<StandardsAssessmentScreen role="clinician" />);
    expect(await screen.findByText(/Steam cycle/)).toBeTruthy();
    expect(screen.getByText('AAMI ST79')).toBeTruthy();
    expect(screen.getByText('Sec 10')).toBeTruthy();
    expect(screen.getByText('Verification required')).toBeTruthy();
    expect(reqs.some((r) => r.method === 'GET' && r.path === `${CSSD}/standards`)).toBe(true);
  });

  it('ON: creates an assessment from the rule inputs with an Idempotency-Key, shows score/band/flags/edition', async () => {
    const reqs = installApi(['cssd']);
    render(<StandardsAssessmentScreen role="clinician" />);
    await screen.findByText(/Steam cycle/);
    fireEvent.click(screen.getByRole('tab', { name: 'Assessments' }));
    await screen.findByText('amber');
    expect(screen.getByText('82.5')).toBeTruthy();
    expect(screen.getByText('LOAD_OVER_LIMIT')).toBeTruthy();
    expect(screen.getByText('2017')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Facility ID'), { target: { value: 'f1' } });
    fireEvent.change(screen.getByLabelText('Rule'), { target: { value: 'AAMI-ST79' } });
    fireEvent.change(screen.getByLabelText('Subject reference'), { target: { value: 'load-9' } });
    fireEvent.change(screen.getByLabelText('cycles'), { target: { value: '3' } });
    fireEvent.click(screen.getByText('Save assessment'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${CSSD}/assessments`)).toBe(true));
    const post = reqs.find((r) => r.method === 'POST' && r.path === `${CSSD}/assessments`)!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ facilityId: 'f1', ruleCode: 'AAMI-ST79', subjectRef: 'load-9', inputs: { cycles: 3 } });
  });

  it('ON: review sends If-Match and requires a note when flagged', async () => {
    const reqs = installApi(['cssd']);
    render(<StandardsAssessmentScreen role="clinician" />);
    await screen.findByText(/Steam cycle/);
    fireEvent.click(screen.getByRole('tab', { name: 'Assessments' }));
    await screen.findByText('amber');
    fireEvent.click(screen.getByText('Mark as reviewed'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/note is required/);
    expect(reqs.some((r) => r.path.endsWith('/review'))).toBe(false);
    fireEvent.change(screen.getByLabelText(/Review note/), { target: { value: 'Checked the load' } });
    fireEvent.click(screen.getByText('Mark as reviewed'));
    await waitFor(() => expect(reqs.some((r) => r.path === `${CSSD}/assessments/a1/review`)).toBe(true));
    const rv = reqs.find((r) => r.path.endsWith('/review'))!;
    expect(rv.method).toBe('POST');
    expect(rv.headers['If-Match']).toBe('4');
    expect(rv.body).toEqual({ note: 'Checked the load' });
  });

  it('unflagged review needs no note', async () => {
    const reqs = installApi(['cssd'], false);
    render(<StandardsAssessmentScreen role="clinician" />);
    await screen.findByText(/Steam cycle/);
    fireEvent.click(screen.getByRole('tab', { name: 'Assessments' }));
    await screen.findByText('amber');
    fireEvent.click(screen.getByText('Mark as reviewed'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/review'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/review'))!.body).toEqual({});
  });

  it('admin rule-config sends If-Match with the current version; clinician has no settings tab', async () => {
    const reqs = installApi(['cssd']);
    const { unmount } = render(<StandardsAssessmentScreen role="admin" />);
    await screen.findByText(/Steam cycle/);
    fireEvent.click(screen.getByRole('tab', { name: 'Rule settings' }));
    fireEvent.change(screen.getByLabelText('limit'), { target: { value: '7' } });
    fireEvent.click(screen.getByText('Save parameters'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.path).toBe(`${CSSD}/rule-config/AAMI-ST79`);
    expect(put.headers['If-Match']).toBe('2');
    expect(put.body).toEqual({ params: { limit: '7' } });
    unmount();
    render(<StandardsAssessmentScreen role="clinician" />);
    await screen.findByText(/Steam cycle/);
    expect(screen.queryByRole('tab', { name: 'Rule settings' })).toBeNull();
  });

  it('French labels exist for the interface', async () => {
    installApi(['cssd']);
    render(<StandardsAssessmentScreen role="clinician" language="fr" />);
    expect(await screen.findByRole('tab', { name: 'Évaluations' })).toBeTruthy();
    expect(STANDARDS_FR_KEYS).toContain('Save assessment');
  });
});
