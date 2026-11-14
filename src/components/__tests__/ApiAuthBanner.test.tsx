/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Global auth state (D262): (a) offline / no API call => no banner; (b) a 401 from any typed call => "signed out" banner,
 * not downgraded by a later 403, cleared by a new runtime; (c) a 403 => "access refused" with method/path, dismissible, no token shown.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import { ApiAuthBanner } from '../ApiAuthBanner.tsx';
import { configureApiRuntime, getApiRuntime } from '../../api/apiRuntime';
import { clearAuthProblem } from '../../api/authState';

const BASE = 'https://api.test';
function install(status: number) {
  const fetchImpl = (async () => ({ ok: status < 300, status, json: async () => ({ title: 'ERR', status }) }) as Response) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'secret-token-abc', fetchImpl, flagTtlMs: 0 });
}
const call = async (path: string) => { await act(async () => { await getApiRuntime()!.client.call('GET', path).catch(() => undefined); }); };

afterEach(() => { configureApiRuntime(null); clearAuthProblem(); });

describe('ApiAuthBanner', () => {
  it('(a) offline: nothing rendered', () => {
    render(<ApiAuthBanner />);
    expect(screen.queryByTestId('api-auth-banner')).toBeNull();
  });

  it('(b) 401: signed-out banner, not downgraded by a later 403, cleared by a new runtime', async () => {
    const fetchImpl = (async (url: string) => {
      const status = url.endsWith('/forbidden') ? 403 : 401;
      return { ok: false, status, json: async () => ({ title: 'ERR', status }) } as Response;
    }) as unknown as typeof fetch;
    configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
    render(<ApiAuthBanner />);
    await call('/api/v1/outpatient-clinical/preconsults');
    expect(screen.getByTestId('api-auth-banner')).toHaveTextContent(/Signed out/);
    await call('/api/v1/forbidden');
    expect(screen.getByTestId('api-auth-banner')).toHaveTextContent(/Signed out/);
    expect(screen.queryByText('Dismiss')).toBeNull();
    act(() => install(200));
    expect(screen.queryByTestId('api-auth-banner')).toBeNull();
  });

  it('(c) 403: access refused with method and path (no query, no token), dismissible, French text', async () => {
    install(403);
    render(<ApiAuthBanner language="fr" />);
    await call('/api/v1/platform/roles?x=1');
    const b = screen.getByTestId('api-auth-banner');
    expect(b).toHaveTextContent('GET /api/v1/platform/roles');
    expect(b).not.toHaveTextContent('x=1');
    expect(b).not.toHaveTextContent('secret-token-abc');
    expect(b).toHaveTextContent(/Accès refusé/);
    fireEvent.click(screen.getByText('Fermer'));
    expect(screen.queryByTestId('api-auth-banner')).toBeNull();
  });
});
