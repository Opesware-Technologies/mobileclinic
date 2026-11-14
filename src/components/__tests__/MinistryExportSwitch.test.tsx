/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MinistryExportHub read switch (D157): ANC/HIV cohort counts from api.specialties, encounters/queue from api.outpatient_clinical.
 * (a) OFF => offline counts, no module request; (b) ON => server counts in the DHIS2 payload; (c) failed read => banner + offline copy.
 * The screen exports files only; it performs no API writes.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MinistryExportHub } from '../MinistryExportHub.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET' };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const ancValue = () => screen.getByText('DSF_ANC_ACTIVE_COHORT').nextElementSibling?.textContent;
const openDhis2 = () => fireEvent.click(screen.getByText('4. DHIS2 SNIS v2.38 Payload'));

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('MinistryExportHub switch', () => {
  it('(a) OFF: offline cohort counts, no specialties request', async () => {
    const reqs = installApi([], () => undefined);
    render(<MinistryExportHub language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    openDhis2();
    expect(ancValue()).toBe(String(offlineDb.getPregnancyRecords().length));
    expect(reqs.filter((r) => r.path.startsWith('/api/v1/specialties'))).toHaveLength(0);
  });

  it('(b) ON: DHIS2 ANC cohort uses the server count', async () => {
    const preg = Array.from({ length: 37 }, (_, i) => ({ id: `pg${i}` }));
    installApi(['specialties'], (r) => (r.path.startsWith('/api/v1/specialties/pregnancy-records') ? { status: 200, body: { items: preg, nextCursor: null } } : undefined));
    render(<MinistryExportHub language="en" />);
    openDhis2();
    await waitFor(() => expect(ancValue()).toBe('37'));
  });

  it('(c) ON + read failure: banner and offline copy', async () => {
    installApi(['specialties'], (r) => (r.path.startsWith('/api/v1/specialties') ? { status: 503, body: { title: 'ERR', status: 503, detail: 'down' } } : undefined));
    render(<MinistryExportHub language="en" />);
    expect(await screen.findByText(/Export figures use the offline copy/)).toBeInTheDocument();
    openDhis2();
    expect(ancValue()).toBe(String(offlineDb.getPregnancyRecords().length));
  });
});
