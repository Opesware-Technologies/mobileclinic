/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D158: PaymentGatewayManager gateway configuration has no typed API. (a) api.revenue_cycle OFF => offline save as before;
 * ON => server-backed (list, update, ping).
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { PaymentGatewayManager } from '../PaymentGatewayManager.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
function installApi(flagsOn: string[]) {
  const reqs: { path: string; method: string }[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    reqs.push({ path, method: init.method ?? 'GET' });
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const saveConfig = (c: HTMLElement) => fireEvent.submit(c.querySelector('form')!);

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('PaymentGatewayManager (api.revenue_cycle)', () => {
  it('(a) OFF: gateway config saved offline as before', async () => {
    const reqs = installApi([]);
    const spy = vi.spyOn(offlineDb, 'updatePaymentGateway');
    const { container } = render(<PaymentGatewayManager language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    saveConfig(container);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('(b/c) ON: loads gateways from the server, pings and saves through the API, nothing written offline', async () => {
    const reqs: { path: string; method: string; body?: string }[] = [];
    const gw = { id: 'g1', provider: 'MTN MoMo', environment: 'sandbox', apiEndpoint: 'https://example.test/a', merchantCode: 'SYN-1', callbackWebhookUrl: 'https://example.test/cb', currency: 'XAF', scope: ['hospital_collection'], isActive: false, disbursementEnabled: false, primaryKeyRef: null, secondaryKeyRef: null, lastPingStatus: null, version: 3 };
    const fetchImpl = (async (url: string, init: RequestInit) => {
      const path = url.replace(BASE, '');
      reqs.push({ path, method: init.method ?? 'GET', body: init.body as string | undefined });
      const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
      if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { revenue_cycle: true } });
      if (path.includes('/payment-gateways/g1/ping')) return reply(200, { status: 'healthy', reason: 'ok', pingedAt: '2026-01-01T00:00:00Z', gateway: { ...gw, version: 4 } });
      if (path.includes('/payment-gateways/g1')) return reply(200, { ...gw, version: 4, merchantCode: 'SYN-2' });
      if (path.includes('/payment-gateways')) return reply(200, { items: [gw], nextCursor: null });
      return reply(200, { items: [], nextCursor: null });
    }) as unknown as typeof fetch;
    configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
    const spy = vi.spyOn(offlineDb, 'updatePaymentGateway');
    const { container } = render(<PaymentGatewayManager language="en" />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/revenue-cycle/payment-gateways') && r.method === 'GET')).toBe(true));
    await new Promise((r) => setTimeout(r, 0));
    saveConfig(container);
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT' && r.path.endsWith('/payment-gateways/g1'))).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(JSON.parse(put.body!).version).toBe(3);
    expect(spy).not.toHaveBeenCalled();
    expect(screen.queryByText(/not connected to the server API/)).toBeNull();
  });
});
