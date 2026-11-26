/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DeskQueue per-desk work roles (mirrors WorkflowService): the nurse checks in and marks done on the TRIAGE desk only,
 * and the triage desk offers "Start triage" when the app passes onStartTriage. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { DeskQueue, DESK_WORK_ROLES, canWorkDesk } from '../DeskQueue.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';

const BASE = 'https://api.test';
interface Req { path: string; method: string }
function install(desk: string) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const path = url.replace(BASE, '');
    reqs.push({ path, method: init.method ?? 'GET' });
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: { hospital_operations: true } });
    if (path.startsWith(`/api/v1/hospital-operations/queues/${desk}`)) {
      return reply(200, { items: [{ id: 'wi-1', queue: desk, patientId: 'p-syn-1', patientName: 'Synthetic Patient', title: 'Triage: patient checked in', priority: 'routine', status: 'open', version: 1, createdAt: '2026-11-14T08:00:00Z', quantity: null }], nextCursor: null });
    }
    if (init.method === 'POST') return reply(200, { id: 'wi-1', status: 'done' });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => configureApiRuntime(null));

describe('DeskQueue nurse roles', () => {
  it('role lists mirror the server: nurse only on triage', () => {
    expect(canWorkDesk('triage_nurse', 'triage')).toBe(true);
    expect(canWorkDesk('triage_nurse', 'admission')).toBe(false);
    expect(canWorkDesk('triage_nurse', 'doctor')).toBe(false);
    expect(DESK_WORK_ROLES.doctor).toEqual(['admin', 'clinician']);
  });

  it('triage desk: the nurse can check in, mark done and start triage (not read-only)', async () => {
    const reqs = install('triage');
    const onStart = vi.fn();
    render(<DeskQueue desk="triage" role="triage_nurse" baseMs={600_000} onStartTriage={onStart} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Start triage Synthetic Patient' }));
    expect(onStart).toHaveBeenCalledWith('p-syn-1');
    expect(screen.queryByText(/Read-only: your role can view/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Check in a returning patient/ })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Mark done Synthetic Patient/ }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST')).toBe(true));
  });

  it('admission desk stays read-only for the nurse; no Start triage off the triage desk', async () => {
    install('admission');
    render(<DeskQueue desk="admission" role="triage_nurse" baseMs={600_000} onStartTriage={vi.fn()} />);
    expect(await screen.findByText(/Read-only: your role can view/)).toBeInTheDocument();
    await screen.findByText('Synthetic Patient');
    expect(screen.queryByRole('button', { name: /Start triage/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Mark admitted/ })).not.toBeInTheDocument();
  });

  it('French screen: Start triage translated', async () => {
    install('triage');
    render(<DeskQueue desk="triage" role="triage_nurse" language="fr" baseMs={600_000} onStartTriage={vi.fn()} />);
    expect(await screen.findByRole('button', { name: 'Commencer le triage Synthetic Patient' })).toBeInTheDocument();
  });
});
