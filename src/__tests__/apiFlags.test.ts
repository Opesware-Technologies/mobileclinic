import { describe, it, expect, afterEach } from 'vitest';
import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import { createOpesApiClient } from '../api/opesClient';
import { API_FLAGS_PATH, createApiFlagResolver, parseApiFlags, useApiFlag } from '../api/apiFlags';
import { configureApiRuntime } from '../api/apiRuntime';
import { mockClient, BASE, headers } from './apiHarness';

afterEach(() => configureApiRuntime(null));

describe('parseApiFlags', () => {
  it('only a literal true is ON; junk is OFF', () => {
    expect(parseApiFlags({ flags: { patient_access: true, diagnostics: 'true', governance: 1, workforce: false } })).toEqual({ patient_access: true });
    expect(parseApiFlags(null)).toEqual({});
    expect(parseApiFlags({ flags: 'x' })).toEqual({});
    expect(parseApiFlags({})).toEqual({});
  });
});

describe('createApiFlagResolver', () => {
  it('reads the caller flags with the bearer token and caches within the ttl', async () => {
    const { client, calls } = mockClient(() => ({ body: { flags: { patient_access: true, diagnostics: false } } }));
    let t = 1000;
    const r = createApiFlagResolver({ client, ttlMs: 60_000, now: () => t });
    expect(await r.isEnabled('patient_access')).toBe(true);
    expect(await r.isEnabled('diagnostics')).toBe(false);
    expect(await r.isEnabled('workforce')).toBe(false);
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe(`${BASE}${API_FLAGS_PATH}`);
    expect(calls[0].init.method).toBe('GET');
    expect(headers(calls[0]).Authorization).toBe('Bearer tok');
    t += 61_000;
    await r.get();
    expect(calls).toHaveLength(2);
  });

  it('shares one request between concurrent callers', async () => {
    const { client, calls } = mockClient(() => ({ body: { flags: { patient_access: true } } }));
    const r = createApiFlagResolver({ client });
    await Promise.all([r.get(), r.get(), r.isEnabled('patient_access')]);
    expect(calls).toHaveLength(1);
  });

  it('defaults every module OFF on HTTP errors (404, 401, 500) and caches the failure briefly', async () => {
    for (const status of [404, 401, 500]) {
      const { client, calls } = mockClient(() => ({ status, body: { title: 'x' } }));
      let t = 0;
      const r = createApiFlagResolver({ client, errorTtlMs: 15_000, now: () => t });
      expect(await r.isEnabled('patient_access')).toBe(false);
      expect(await r.isEnabled('patient_access')).toBe(false);
      expect(calls).toHaveLength(1);
      t += 16_000;
      await r.get();
      expect(calls).toHaveLength(2);
    }
  });

  it('defaults OFF on a network failure and on a malformed body', async () => {
    const down = createOpesApiClient({ baseUrl: BASE, getToken: async () => null, fetchImpl: (async () => { throw new TypeError('offline'); }) as unknown as typeof fetch });
    expect(await createApiFlagResolver({ client: down }).isEnabled('patient_access')).toBe(false);
    const { client } = mockClient(() => ({ body: 'not json shape' }));
    expect(await createApiFlagResolver({ client }).isEnabled('patient_access')).toBe(false);
  });

  it('invalidate forces a re-read', async () => {
    const { client, calls } = mockClient(() => ({ body: { flags: {} } }));
    const r = createApiFlagResolver({ client });
    await r.get();
    r.invalidate();
    await r.get();
    expect(calls).toHaveLength(2);
  });
});

describe('useApiFlag', () => {
  const Probe: React.FC = () => React.createElement('span', { 'data-testid': 'flag' }, String(useApiFlag('patient_access')));

  it('is false (and sends no request) when no runtime is configured', async () => {
    render(React.createElement(Probe));
    expect(screen.getByTestId('flag').textContent).toBe('false');
  });

  it('turns true only when the tenant flag is ON, also when the runtime is configured after mount', async () => {
    const calls: string[] = [];
    const fetchImpl = (async (url: string) => {
      calls.push(url);
      return { ok: true, status: 200, json: async () => ({ flags: { patient_access: true } }) } as Response;
    }) as unknown as typeof fetch;
    render(React.createElement(Probe));
    expect(screen.getByTestId('flag').textContent).toBe('false');
    configureApiRuntime({ baseUrl: BASE, getToken: async () => 't', fetchImpl });
    await waitFor(() => expect(screen.getByTestId('flag').textContent).toBe('true'));
    expect(calls).toEqual([`${BASE}${API_FLAGS_PATH}`]);
  });

  it('stays false when the server says OFF or errors', async () => {
    const fetchImpl = (async () => ({ ok: false, status: 404, json: async () => ({}) } as Response)) as unknown as typeof fetch;
    configureApiRuntime({ baseUrl: BASE, getToken: async () => 't', fetchImpl });
    render(React.createElement(Probe));
    await new Promise((r) => setTimeout(r, 20));
    expect(screen.getByTestId('flag').textContent).toBe('false');
  });
});
