/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D158: PaymentGatewayManager gateway configuration has no typed API. (a) api.revenue_cycle OFF => offline save as before;
 * (b/c) ON => visible refusal, nothing written offline, no API call invented.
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

  it('(b/c) ON: gateway action refused visibly, nothing written offline, no API write', async () => {
    const reqs = installApi(['revenue_cycle']);
    const spy = vi.spyOn(offlineDb, 'updatePaymentGateway');
    const pay = vi.spyOn(offlineDb, 'recordPayment');
    const { container } = render(<PaymentGatewayManager language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    await new Promise((r) => setTimeout(r, 0));
    saveConfig(container);
    expect(await screen.findByText(/not connected to the server API/)).toBeInTheDocument();
    expect(spy).not.toHaveBeenCalled();
    expect(pay).not.toHaveBeenCalled();
    expect(reqs.filter((r) => r.method !== 'GET')).toHaveLength(0);
  });
});
