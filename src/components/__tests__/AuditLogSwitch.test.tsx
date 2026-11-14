/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * AuditLogModule switch (api.governance, D150): (a) OFF => offline log + local chain; (b) ON => typed client read + server verification;
 * (c) server verification error is visible and never falls back to the local hash or an offline audit write.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { AuditLogModule } from '../AuditLogModule.tsx';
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
const gov = (reqs: Req[]) => reqs.filter((r) => r.path.startsWith('/api/v1/governance'));
const entry = { id: '00000000-0000-0000-0000-000000000001', sequence: 1, timestamp: '2026-11-01T10:00:00Z', actorId: 'srv-actor-1', actorRoles: 'admin',
  action: 'LOGIN', entityId: null, details: 'Server side login event', status: 'success', previousHash: '0'.repeat(64), entryHash: 'a'.repeat(64) };

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('AuditLogModule switch', () => {
  it('(a) flag OFF: offline log and local chain verification, no governance request', async () => {
    const reqs = installApi([], () => undefined);
    const spy = vi.spyOn(offlineDb, 'logActivity');
    render(<AuditLogModule language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    fireEvent.click(screen.getByText('Verify Ledger Hash Chain'));
    expect(spy).toHaveBeenCalledTimes(1);
    expect(gov(reqs)).toHaveLength(0);
  });

  it('(b) flag ON: entries and verification come from the typed client', async () => {
    const reqs = installApi(['governance'], (r) => {
      if (r.method === 'POST' && r.path === '/api/v1/governance/audit-log-entries/verifications') return { status: 200, body: { intact: true, entries: 1 } };
      if (r.path.startsWith('/api/v1/governance/audit-log-entries')) return { status: 200, body: { items: [entry], nextCursor: null } };
    });
    const spy = vi.spyOn(offlineDb, 'logActivity');
    render(<AuditLogModule language="en" />);
    expect(await screen.findByText('Server side login event')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Verify Ledger Hash Chain'));
    expect(await screen.findByText(/SERVER-CHAIN-INTACT/)).toBeInTheDocument();
    expect(gov(reqs).some((r) => r.method === 'POST')).toBe(true);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) flag ON: failed read shows banner + offline copy; failed verification is visible with no fallback', async () => {
    installApi(['governance'], (r) => {
      if (r.path.startsWith('/api/v1/governance')) return { status: 503, body: { title: 'ERR', status: 503, detail: 'audit down' } };
    });
    const spy = vi.spyOn(offlineDb, 'logActivity');
    render(<AuditLogModule language="en" />);
    expect(await screen.findByText(/Showing the offline copy/)).toBeInTheDocument();
    fireEvent.click(screen.getByText('Verify Ledger Hash Chain'));
    expect(await screen.findByText(/Chain verification failed/)).toBeInTheDocument();
    expect(screen.queryByText(/SHA256-CHAIN-/)).toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });
});
