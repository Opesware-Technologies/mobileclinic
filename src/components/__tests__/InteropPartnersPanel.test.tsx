/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Interop partner registry (api.interop_partners): OFF => nothing rendered, no registry request (offline gateway unchanged);
 * ON => list read + create with Idempotency-Key; server refusal visible.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { InteropPartnersPanel } from '../InteropPartnersPanel.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const IP = '/api/v1/research-ctms/interop-partners';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], post: { status: number; body: unknown } = { status: 201, body: {} }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    if (r.method === 'POST') return reply(post.status, post.body);
    return reply(200, { items: [{ id: 'p1', name: 'Synthetic MoH', protocol: 'DHIS2-REST', baseUrl: 'https://example.test', active: true, version: 1 }], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('InteropPartnersPanel', () => {
  it('OFF: renders nothing and never calls the registry', async () => {
    const reqs = installApi([]);
    render(<InteropPartnersPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('interop-partners-panel')).toBeNull();
    expect(reqs.filter((r) => r.path.startsWith(IP))).toHaveLength(0);
  });

  it('ON: lists partners and registers one with an Idempotency-Key', async () => {
    const reqs = installApi(['interop_partners']);
    render(<InteropPartnersPanel />);
    expect(await screen.findByText(/Synthetic MoH/)).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Partner name'), { target: { value: 'Synthetic HIE' } });
    fireEvent.change(screen.getByLabelText('Partner base URL'), { target: { value: 'https://hie.example.test' } });
    fireEvent.click(screen.getByText('Register partner'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.path).toBe(IP);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ name: 'Synthetic HIE', baseUrl: 'https://hie.example.test', protocol: 'HL7-FHIR-R4', active: true });
  });

  it('ON: a refused write is shown', async () => {
    installApi(['interop_partners'], { status: 400, body: { status: 400, detail: 'baseUrl must be https' } });
    render(<InteropPartnersPanel />);
    await screen.findByText(/Synthetic MoH/);
    fireEvent.change(screen.getByLabelText('Partner name'), { target: { value: 'X' } });
    fireEvent.change(screen.getByLabelText('Partner base URL'), { target: { value: 'http://x' } });
    fireEvent.click(screen.getByText('Register partner'));
    expect(await screen.findByText(/Partner not saved: baseUrl must be https/)).toBeTruthy();
  });
});
