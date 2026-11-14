/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * API keys + webhooks admin (D193-D194): (a) flags OFF => explanatory notice, no request; (b) ON => key issued and shown ONCE,
 * never persisted; webhook created with an Idempotency-Key and its secret shown once; (c) write error visible.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ApiAccessAdmin } from '../ApiAccessAdmin.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const FULL_KEY = 'opk_abcd1234_SYNTHETIC-not-a-real-secret';
const client = { id: 'c1', name: 'Synthetic LIS', status: 'active', facilityIds: [], createdAt: '2026-11-14T00:00:00Z' };
const keyView = { id: 'k1', clientId: 'c1', prefix: 'abcd1234', scopes: [{ product: 'clinical-records', access: 'read' }], status: 'active', createdAt: 'x', expiresAt: '2027-02-12' };

beforeEach(() => { window.localStorage.clear(); window.sessionStorage.clear(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('ApiAccessAdmin', () => {
  it('(a) flags OFF: notice only, no keys/webhooks request', async () => {
    const reqs = installApi([], () => undefined);
    render(<ApiAccessAdmin />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.getByText(/There is no offline version/)).toBeInTheDocument();
    expect(reqs.filter((r) => !r.path.startsWith('/api/v1/platform/api-flags'))).toHaveLength(0);
  });

  it('(b) keys ON: key shown once, never logged or stored, gone after close', async () => {
    const log = vi.spyOn(console, 'log');
    installApi(['keys'], (r) => {
      if (r.method === 'POST' && r.path === '/api/v1/platform/api-clients/c1/keys') return { status: 201, body: { key: keyView, apiKey: FULL_KEY } };
      if (r.path.startsWith('/api/v1/platform/api-clients/c1/keys')) return { status: 200, body: { items: [keyView], nextCursor: null } };
      if (r.path.startsWith('/api/v1/platform/api-clients')) return { status: 200, body: { items: [client], nextCursor: null } };
    });
    render(<ApiAccessAdmin />);
    fireEvent.click(await screen.findByText('Synthetic LIS'));
    fireEvent.click(screen.getByText('Issue key'));
    expect(await screen.findByTestId('one-time-secret')).toHaveTextContent(FULL_KEY);
    expect(JSON.stringify({ ...window.localStorage })).not.toContain(FULL_KEY);
    expect(JSON.stringify({ ...window.sessionStorage })).not.toContain(FULL_KEY);
    expect(log.mock.calls.flat().join(' ')).not.toContain(FULL_KEY);
    fireEvent.click(screen.getByText('I have stored it'));
    expect(screen.queryByText(FULL_KEY)).toBeNull();
  });

  it('(b) webhooks ON: created with Idempotency-Key, secret shown once', async () => {
    const reqs = installApi(['webhooks'], (r) => {
      if (r.method === 'POST' && r.path === '/api/v1/platform/webhooks/subscriptions')
        return { status: 201, body: { subscription: { id: 'w1', url: r.body.url, eventTypes: r.body.eventTypes, status: 'active', secretFingerprint: 'fp', version: 1 }, secret: 'whsec_SYNTHETIC' } };
      if (r.path.startsWith('/api/v1/platform/webhooks/event-types')) return { status: 200, body: { eventTypes: ['patient.registered'] } };
    });
    render(<ApiAccessAdmin />);
    fireEvent.click(await screen.findByLabelText('patient.registered'));
    fireEvent.change(screen.getByLabelText('Webhook URL'), { target: { value: 'https://hooks.example.test/opes' } });
    fireEvent.click(screen.getByText('Create webhook'));
    expect(await screen.findByTestId('one-time-secret')).toHaveTextContent('whsec_SYNTHETIC');
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ url: 'https://hooks.example.test/opes', eventTypes: ['patient.registered'] });
  });

  it('(c) write error is visible and no secret dialog appears', async () => {
    installApi(['webhooks'], (r) => {
      if (r.method === 'POST') return { status: 400, body: { title: 'Bad Request', status: 400, detail: 'private address not allowed' } };
      if (r.path.startsWith('/api/v1/platform/webhooks/event-types')) return { status: 200, body: { eventTypes: ['patient.registered'] } };
    });
    render(<ApiAccessAdmin />);
    fireEvent.click(await screen.findByLabelText('patient.registered'));
    fireEvent.change(screen.getByLabelText('Webhook URL'), { target: { value: 'https://10.0.0.1/x' } });
    fireEvent.click(screen.getByText('Create webhook'));
    expect(await screen.findByText(/Webhook not created/)).toBeInTheDocument();
    expect(screen.queryByTestId('one-time-secret')).toBeNull();
  });
});
