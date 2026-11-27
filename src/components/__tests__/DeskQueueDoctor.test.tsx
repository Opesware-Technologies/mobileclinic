/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor desk: "Open consultation" opens the row's patient when the app passes onOpenConsult, and "Mark done" (which closes the item
 * without an encounter) is confirmed first. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { DeskQueue } from '../DeskQueue.tsx';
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
      return reply(200, { items: [{ id: 'wi-1', queue: desk, patientId: 'p-syn-1', patientName: 'Synthetic Patient', title: 'See the doctor', priority: 'urgent', status: 'open', version: 1, createdAt: '2026-11-14T08:00:00Z', quantity: null }], nextCursor: null });
    }
    if (init.method === 'POST') return reply(200, { id: 'wi-1', status: 'done' });
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
afterEach(() => configureApiRuntime(null));

describe('DeskQueue doctor desk', () => {
  it('"Open consultation" opens the row patient', async () => {
    install('doctor');
    const onOpen = vi.fn();
    render(<DeskQueue desk="doctor" role="clinician" baseMs={600_000} onOpenConsult={onOpen} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Open consultation Synthetic Patient' }));
    expect(onOpen).toHaveBeenCalledWith('p-syn-1');
  });

  it('"Mark done" asks first; cancelling sends nothing, confirming completes the item', async () => {
    const reqs = install('doctor');
    render(<DeskQueue desk="doctor" role="clinician" baseMs={600_000} onOpenConsult={vi.fn()} />);
    fireEvent.click(await screen.findByRole('button', { name: /Mark done Synthetic Patient/ }));
    const dlg = await screen.findByTestId('desk-confirm-done');
    expect(within(dlg).getByRole('alertdialog')).toHaveTextContent(/no consultation is recorded/);
    fireEvent.click(within(dlg).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByTestId('desk-confirm-done')).not.toBeInTheDocument();
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);

    fireEvent.click(screen.getByRole('button', { name: /Mark done Synthetic Patient/ }));
    fireEvent.click(within(await screen.findByTestId('desk-confirm-done')).getByRole('button', { name: 'Mark done without a consultation' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/worklist-items/wi-1/complete'))).toBe(true));
    expect(await screen.findByText('Marked as done.')).toBeInTheDocument();
  });

  it('the confirmation can send the doctor to the consultation instead (FR)', async () => {
    const reqs = install('doctor');
    const onOpen = vi.fn();
    render(<DeskQueue desk="doctor" role="clinician" language="fr" baseMs={600_000} onOpenConsult={onOpen} />);
    await screen.findByText('Synthetic Patient');
    const markDone = screen.getAllByRole('button').find((b) => /Synthetic Patient/.test(b.getAttribute('aria-label') ?? '') && !/Ouvrir|Autres/.test(b.getAttribute('aria-label') ?? ''))!;
    fireEvent.click(markDone);
    const dlg = await screen.findByTestId('desk-confirm-done');
    expect(dlg).toHaveTextContent('Clôturer sans consultation ?');
    fireEvent.click(within(dlg).getByRole('button', { name: 'Ouvrir la consultation' }));
    expect(onOpen).toHaveBeenCalledWith('p-syn-1');
    expect(reqs.some((r) => r.method === 'POST')).toBe(false);
  });

  it('no Open consultation without onOpenConsult, or for a read-only role', async () => {
    install('doctor');
    const first = render(<DeskQueue desk="doctor" role="clinician" baseMs={600_000} />);
    await screen.findByText('Synthetic Patient');
    expect(screen.queryByRole('button', { name: /Open consultation/ })).not.toBeInTheDocument();
    first.unmount();
    render(<DeskQueue desk="doctor" role="saas_admin" baseMs={600_000} onOpenConsult={vi.fn()} />);
    await screen.findByText('Synthetic Patient');
    expect(screen.queryByRole('button', { name: /Open consultation/ })).not.toBeInTheDocument();
  });
});
