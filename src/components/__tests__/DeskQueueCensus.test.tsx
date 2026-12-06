/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */
import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { configureApiRuntime } from '../../api/apiRuntime';
import { DeskQueue } from '../DeskQueue';

const base = 'https://api.test';
const ok = (items: unknown[], nextCursor: string | null = null) => Response.json({ items, nextCursor });
const row = (n: number, priority = 'routine') => ({
  id: `w-${n}`, queue: 'doctor', patientId: `p-${n}`, patientName: `Synthetic ${n}`,
  title: 'Consultation', priority, status: 'open', version: 1, createdAt: '2026-01-01T08:00:00Z',
});
function install(page: (cursor: string | null) => Response | Promise<Response>) {
  const requests: (string | null)[] = [];
  const fetchImpl: typeof fetch = async (input) => {
    const url = new URL(String(input));
    if (url.pathname === '/api/v1/platform/api-flags') return Response.json({ flags: { hospital_operations: true } });
    expect(url.pathname).toBe('/api/v1/hospital-operations/queues/doctor');
    expect(url.searchParams.get('limit')).toBe('200');
    const cursor = url.searchParams.get('cursor');
    requests.push(cursor);
    return page(cursor);
  };
  configureApiRuntime({ baseUrl: base, getToken: async () => 'synthetic', fetchImpl, flagTtlMs: 0 });
  return requests;
}
function figure(label: string) {
  return screen.getAllByText(label, { exact: true })[0].parentElement!.nextElementSibling!.textContent;
}
afterEach(() => configureApiRuntime(null));

describe('doctor desk census', () => {
  it('includes the tail in stats, search and paging, then starts a refresh at the beginning', async () => {
    const first = Array.from({ length: 200 }, (_, i) => row(i + 1));
    let empty = false;
    const requests = install(cursor => empty ? ok([]) : cursor ? ok([row(201, 'urgent'), row(202, 'stat')]) : ok(first, 'after-200'));
    const onOpen = vi.fn();
    render(<DeskQueue desk="doctor" role="clinician" baseMs={600000} onOpenConsult={onOpen} />);
    await screen.findByText('Synthetic 1');
    expect([figure('Waiting'), figure('Immediate'), figure('Urgent')]).toEqual(['202', '1', '1']);
    expect(requests).toEqual([null, 'after-200']);
    const next = screen.getByRole('button', { name: 'Next page' });
    for (let i = 0; i < 10; i++) fireEvent.click(next);
    expect(screen.getAllByTestId('desk-row')).toHaveLength(2);
    expect(next).toBeDisabled();
    fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'Synthetic 202' } });
    const target = await screen.findByRole('button', { name: 'Open consultation Synthetic 202' });
    fireEvent.click(target);
    expect(onOpen).toHaveBeenCalledWith('p-202');
    expect(figure('Waiting')).toBe('202');
    empty = true;
    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }));
    await screen.findByText('Nobody is waiting at this desk.');
    expect(figure('Waiting')).toBe('0');
    expect(requests).toEqual([null, 'after-200', null]);
  });

  it('retains partial rows on interruption, withholds totals, and reconciles a changed roster on retry', async () => {
    let retry = false;
    const requests = install(cursor => {
      if (!cursor) return retry ? ok([row(2)], 'fresh') : ok([row(1)], 'old');
      if (cursor === 'old') return Response.json({ title: 'Unavailable' }, { status: 503 });
      return ok([row(3, 'stat')]);
    });
    render(<DeskQueue desk="doctor" role="clinician" language="fr" baseMs={600000} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('Les totaux sont indisponibles');
    expect(screen.getByText('Synthetic 1')).toBeInTheDocument();
    expect(figure('Immédiat')).toBe('–');
    retry = true;
    fireEvent.click(screen.getByRole('button', { name: 'Actualiser' }));
    await screen.findByText('Synthetic 3');
    expect(screen.queryByText('Synthetic 1')).not.toBeInTheDocument();
    expect(figure('Immédiat')).toBe('1');
    expect(requests).toEqual([null, 'old', null, 'fresh']);
  });

  it('discards an older session’s in-flight pages when a new scoped reader opens the desk', async () => {
    let release: (page: Response) => void;
    const delayed = new Promise<Response>(resolve => { release = resolve; });
    const firstRequests = install(cursor => cursor ? delayed : ok([row(1)], 'old'));
    render(<DeskQueue desk="doctor" role="clinician" baseMs={600000} />);
    await vi.waitFor(() => expect(firstRequests).toEqual([null, 'old']));
    act(() => { install(() => ok([row(9)])); });
    await screen.findByText('Synthetic 9');
    await act(async () => { release(ok([row(2)])); await delayed; });
    expect(screen.queryByText('Synthetic 1')).not.toBeInTheDocument();
    expect(screen.queryByText('Synthetic 2')).not.toBeInTheDocument();
    expect(figure('Waiting')).toBe('1');
  });

  it('stops a repeating cursor and withholds previous rows after permission is withdrawn', async () => {
    let forbidden = false;
    const requests = install(cursor => {
      if (forbidden && cursor) return Response.json({ title: 'Forbidden' }, { status: 403 });
      return ok([row(1)], 'same-cursor');
    });
    render(<DeskQueue desk="doctor" role="clinician" baseMs={600000} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('totals are unavailable');
    expect(screen.getAllByTestId('desk-row')).toHaveLength(1);
    expect(requests).toEqual([null, 'same-cursor']);
    forbidden = true;
    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }));
    expect(await screen.findByText(/Access refused \(403\)/)).toBeInTheDocument();
    expect(screen.queryByText('Synthetic 1')).not.toBeInTheDocument();
    expect(figure('Waiting')).toBe('–');
  });
});
