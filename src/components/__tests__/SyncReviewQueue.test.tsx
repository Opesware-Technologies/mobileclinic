/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Sync review queue (D714), synthetic data: (a) render (no-runtime notice, pending list, payload shown as text, French, labelled controls);
 * (b) behaviour (filter query, resolve with decision + note, list reloads); (c) refusal (404 sync off / 409 already resolved / 403 shown, no retry).
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SyncReviewQueue } from '../SyncReviewQueue.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, problem, type Handler } from './apiMock';

const SR = '/api/v1/platform/sync-review';
const ID = '11111111-1111-4111-8111-111111111111';
const item = (status = 'pending') => ({ reviewId: ID, facilityId: 'fac-1', entity: 'patients', recordId: 'p-1', clientVersion: 2, serverVersion: 5, payloadJson: '{"fullName":"<b>Synthetic</b> Patient"}', reason: 'version conflict', status, createdAt: '2026-11-14T00:00:00Z' });
function routes(over: Record<string, Handler> = {}): Record<string, Handler> {
  return {
    [`GET ${SR}`]: () => ({ status: 200, body: { items: [item()], nextCursor: null } }),
    [`POST ${SR}/${ID}/resolution`]: () => ({ status: 200, body: { ...item('resolved'), resolution: { decision: 'reject', resolvedBy: 'uid-a', resultStatus: 'rejected', resolvedAt: '2026-11-14T01:00:00Z' } } }),
    ...over,
  };
}
afterEach(() => configureApiRuntime(null));

describe('SyncReviewQueue', () => {
  it('(a) renders: notice without a runtime; pending item with the payload as plain text; labelled controls; French', async () => {
    const { unmount } = render(<SyncReviewQueue />);
    expect(screen.getByText(/no offline version/)).toBeInTheDocument();
    unmount();

    const reqs = installMockApi({}, routes());
    const { container, unmount: u2 } = render(<SyncReviewQueue />);
    fireEvent.click(await screen.findByRole('button', { name: 'Review patients p-1' }));
    expect(screen.getByTestId('parked-payload')).toHaveTextContent('<b>Synthetic</b> Patient');
    expect(screen.getByTestId('parked-payload').querySelector('b')).toBeNull();
    expect(reqs.find((r) => r.path.startsWith(SR))?.url).toContain('status=pending');
    for (const c of Array.from(container.querySelectorAll('input, select'))) expect(c.getAttribute('aria-label') || c.closest('label')).toBeTruthy();
    u2();

    render(<SyncReviewQueue language="fr" />);
    expect(await screen.findByRole('heading', { name: 'File de revue de synchronisation' })).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: 'Examiner patients p-1' }));
    expect(screen.getByRole('button', { name: 'Résoudre' })).toBeInTheDocument();
  });

  it('(b) behaviour: resolve with a decision and a note, then the list reloads; the filter is sent to the server', async () => {
    const reqs = installMockApi({}, routes());
    render(<SyncReviewQueue />);
    fireEvent.click(await screen.findByRole('button', { name: 'Review patients p-1' }));
    fireEvent.change(screen.getByLabelText('Decision'), { target: { value: 'reject' } });
    fireEvent.change(screen.getByLabelText('Note (optional)'), { target: { value: 'duplicate edit' } });
    fireEvent.click(screen.getByRole('button', { name: 'Resolve' }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'POST')?.body).toEqual({ decision: 'reject', note: 'duplicate edit' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Item resolved: rejected');
    await waitFor(() => expect(reqs.filter((r) => r.method === 'GET' && r.path.startsWith(SR)).length).toBeGreaterThan(1));
    fireEvent.change(screen.getByLabelText('Filter by status'), { target: { value: 'resolved' } });
    await waitFor(() => expect(reqs.some((r) => r.url.includes('status=resolved'))).toBe(true));
  });

  it('(c) refusals: 409 already resolved and 404 sync-off are shown; a failed resolution is not retried', async () => {
    const reqs = installMockApi({}, routes({ [`POST ${SR}/${ID}/resolution`]: () => problem(409, 'already resolved') }));
    render(<SyncReviewQueue />);
    fireEvent.click(await screen.findByRole('button', { name: 'Review patients p-1' }));
    fireEvent.click(screen.getByRole('button', { name: 'Resolve' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/Item not resolved.*Conflict.*already resolved.*HTTP 409/));
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(1);
    configureApiRuntime(null);

    installMockApi({}, routes({ [`GET ${SR}`]: () => problem(404, 'sync is not enabled') }));
    render(<SyncReviewQueue />);
    await waitFor(() => expect(screen.getAllByRole('alert').map((a) => a.textContent).join(' ')).toMatch(/could not be loaded.*sync is not enabled/));
  });
});
