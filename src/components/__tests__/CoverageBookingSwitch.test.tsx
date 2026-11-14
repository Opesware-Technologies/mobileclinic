/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * FieldCoverageMap van dispatch (api.hospital_operations, D227): (a) OFF => offline bookResource; (b) ON => server booking with
 * Idempotency-Key (vehicle rule + 6 h window unchanged, no client-supplied bookedBy); (c) overlap refusal visible, no offline write,
 * retry reuses key AND slot.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { FieldCoverageMap } from '../FieldCoverageMap.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
const OPS = '/api/v1/hospital-operations';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagOn: boolean, postStatus = 201) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { hospital_operations: flagOn } });
    if (r.path.startsWith(`${OPS}/resources`)) return reply(200, { items: [{ id: 'room-1', name: 'Room', category: 'room', status: 'available', version: 1 }, { id: 'van-9', name: 'Server Van 9', category: 'vehicle', status: 'available', version: 1 }], nextCursor: null });
    if (r.path === `${OPS}/bookings` && r.method === 'POST') return postStatus >= 400 ? reply(postStatus, { title: 'Conflict', status: postStatus, detail: 'overlapping booking' }) : reply(201, { id: 'bk-77', ...r.body });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST' && r.path === `${OPS}/bookings`);
const dispatch = () => fireEvent.click(screen.getByText(/Dispatch Mobile Van to/));

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('FieldCoverageMap van dispatch', () => {
  it('(a) OFF: offline booking, no operations request', async () => {
    const reqs = installApi(false);
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<FieldCoverageMap language="en" />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    dispatch();
    await waitFor(() => expect(spy).toHaveBeenCalledTimes(1));
    expect(reqs.filter((r) => r.path.startsWith(OPS))).toHaveLength(0);
  });

  it('(b) ON: server booking of the vehicle for 6 hours with an Idempotency-Key', async () => {
    const reqs = installApi(true);
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<FieldCoverageMap language="en" />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await new Promise((r) => setTimeout(r, 0));
    dispatch();
    expect(await screen.findByText(/booking bk-77/)).toBeInTheDocument();
    const p = posts(reqs)[0];
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body.resourceId).toBe('van-9');
    expect(p.body).not.toHaveProperty('bookedBy');
    expect(new Date(p.body.endTime).getTime() - new Date(p.body.startTime).getTime()).toBe(6 * 3600000);
    expect(spy).not.toHaveBeenCalled();
  });

  it('(c) ON: overlap refusal visible; retry reuses key and slot; nothing offline', async () => {
    const reqs = installApi(true, 409);
    const spy = vi.spyOn(offlineDb, 'bookResource');
    render(<FieldCoverageMap language="en" />);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true));
    await new Promise((r) => setTimeout(r, 0));
    dispatch();
    expect(await screen.findByText(/Van not booked/)).toBeInTheDocument();
    dispatch();
    await waitFor(() => expect(posts(reqs)).toHaveLength(2));
    const [a, b] = posts(reqs);
    expect(a.headers['Idempotency-Key']).toBe(b.headers['Idempotency-Key']);
    expect(a.body.startTime).toBe(b.body.startTime);
    expect(spy).not.toHaveBeenCalled();
  });
});
