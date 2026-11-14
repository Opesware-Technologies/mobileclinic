/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GoLiveDashboard (D261): (a) no runtime => notice, every module OFF; (b) flags from the server shown ON with their blockers;
 * (c) flags read fails => everything shown OFF (default-off), never assumed ON. Read-only screen: no writes exist.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import { GoLiveDashboard } from '../GoLiveDashboard.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
function install(status: number, flags: Record<string, boolean> = {}) {
  const fetchImpl = (async () => ({ ok: status < 300, status, json: async () => (status < 300 ? { flags } : { title: 'ERR', status }) }) as Response) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
}
const row = (m: string) => screen.getByText(`api.${m}`).closest('tr')!;

afterEach(() => configureApiRuntime(null));

describe('GoLiveDashboard', () => {
  it('(a) no runtime: notice and all modules OFF', () => {
    render(<GoLiveDashboard />);
    expect(screen.getByText(/not configured/)).toBeInTheDocument();
    expect(within(row('diagnostics')).getByText('OFF')).toBeInTheDocument();
    expect(screen.getByTestId('golive-lc').children.length).toBeGreaterThan(0);
  });

  it('(b) server flags: diagnostics ON with its blockers', async () => {
    install(200, { diagnostics: true });
    render(<GoLiveDashboard />);
    await waitFor(() => expect(within(row('diagnostics')).getByText('ON')).toBeInTheDocument());
    expect(within(row('diagnostics')).getByText('C4')).toBeInTheDocument();
    expect(within(row('revenue_cycle')).getByText('OFF')).toBeInTheDocument();
  });

  it('(c) flag read failure: everything stays OFF; French labels render', async () => {
    install(500);
    render(<GoLiveDashboard language="fr" />);
    await waitFor(() => expect(within(row('diagnostics')).getByText('DÉSACTIVÉ')).toBeInTheDocument());
    expect(screen.queryByText('ACTIVÉ')).toBeNull();
    expect(screen.getByText('État de mise en service')).toBeInTheDocument();
  });
});
