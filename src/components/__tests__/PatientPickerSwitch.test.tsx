/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Patient picker read switch: flag api.patient_access OFF => no patients request; ON => server patients (synthetic), no offline fallback for writes.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { usePatientPickerSource, searchPatientList } from '../../api/patientDataSource';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
function install(flagsOn: string[], patients: unknown[], status = 200) {
  const paths: string[] = [];
  const fetchImpl = (async (url: string) => {
    const path = url.replace(BASE, '');
    paths.push(path);
    const reply = (s: number, body: unknown) => ({ ok: s < 300, status: s, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (status >= 300) return reply(status, { title: 'ERR', status, detail: 'down' });
    return reply(200, { items: patients, nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return paths;
}
const Probe: React.FC = () => {
  const s = usePatientPickerSource();
  return <div data-testid="p">{s.mode}|{s.patients === null ? 'null' : s.patients.map((p) => p.fullName).join(',')}|{s.loadError ?? ''}</div>;
};
const synthetic = { id: 'p1', clinicNumber: 'SYN-001', fullName: 'Synthetic Patient', age: 30, gender: 'female', phone: '000', village: 'Testville', registeredAt: '2026-01-01T00:00:00Z' };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => configureApiRuntime(null));

describe('patient picker source', () => {
  it('flag OFF: offline mode, no patient request', async () => {
    const paths = install([], [synthetic]);
    render(<Probe />);
    await waitFor(() => expect(paths.length).toBeGreaterThan(0));
    expect(screen.getByTestId('p').textContent).toBe('offline|null|');
    expect(paths.filter((p) => p.includes('/patients'))).toHaveLength(0);
  });
  it('flag ON: server patients', async () => {
    install(['patient_access'], [synthetic]);
    render(<Probe />);
    await waitFor(() => expect(screen.getByTestId('p').textContent).toBe('api|Synthetic Patient|'));
  });
  it('flag ON + failed read: null (offline copy) with the error', async () => {
    install(['patient_access'], [], 503);
    render(<Probe />);
    await waitFor(() => expect(screen.getByTestId('p').textContent).toMatch(/^api\|null\|.+/));
  });
  it('searchPatientList matches clinic number', () => {
    expect(searchPatientList([synthetic as never], 'syn-0')).toHaveLength(1);
    expect(searchPatientList([synthetic as never], 'zzz')).toHaveLength(0);
  });
});
