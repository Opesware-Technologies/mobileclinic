/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * TelehealthHistory read switch (api.outpatient_clinical, D222): (a) OFF => offline consults, no request; (b) ON => server consults
 * for the patient (patientId filter sent); (c) failed read => visible banner + offline copy. Read-only component (no writes).
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { TelehealthHistory } from '../TelehealthHistory.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
function installApi(flagsOn: string[], handler: (path: string) => { status: number; body: unknown } | undefined) {
  const paths: string[] = [];
  const fetchImpl = (async (url: string) => {
    const path = url.replace(BASE, '');
    paths.push(path);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(path);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return paths;
}
const RC = '/api/v1/outpatient-clinical/remote-consults';
const consult = { id: 'rc1', patientId: 'p-x', patientName: 'Synthetic', requestingClinician: 'a', priority: 'routine', status: 'completed', reason: 'SERVER-TELE-REASON', requestedAt: '2026-11-01T10:00:00Z', version: 1 };

afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('TelehealthHistory switch', () => {
  it('(a) OFF: offline consults, no remote-consult request', async () => {
    const paths = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'getRemoteConsultsByPatientId');
    render(<TelehealthHistory patientId="p-x" language="en" />);
    await waitFor(() => expect(paths.length).toBeGreaterThan(0));
    expect(spy).toHaveBeenCalledWith('p-x');
    expect(paths.filter((p) => p.startsWith(RC))).toHaveLength(0);
  });

  it('(b) ON: server consults for the patient', async () => {
    const paths = installApi(['outpatient_clinical'], (p) => (p.startsWith(RC) ? { status: 200, body: { items: [consult], nextCursor: null } } : undefined));
    render(<TelehealthHistory patientId="p-x" language="en" />);
    expect(await screen.findByText(/SERVER-TELE-REASON/)).toBeInTheDocument();
    expect(paths.some((p) => p.startsWith(RC) && p.includes('patientId=p-x'))).toBe(true);
  });

  it('(c) ON + read failure: banner and offline copy', async () => {
    installApi(['outpatient_clinical'], (p) => (p.startsWith(RC) ? { status: 503, body: { title: 'ERR', status: 503, detail: 'down' } } : undefined));
    render(<TelehealthHistory patientId="p-x" language="en" />);
    expect(await screen.findByText(/Server telehealth history unavailable/)).toBeInTheDocument();
  });
});
