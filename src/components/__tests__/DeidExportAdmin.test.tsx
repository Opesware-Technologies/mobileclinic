/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DeidExportAdmin (api.research_ctms, D198-D199): (a) OFF => notice, no request; (b) ON => request with Idempotency-Key, no defaults,
 * counts + checksum shown, no download offered; (c) server refusal visible.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { DeidExportAdmin } from '../DeidExportAdmin.tsx';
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
const R = '/api/v1/research-ctms';
const pipeline = { id: 'pl-1', name: 'Standard pipeline', version: 3, retiredAt: null };
const job = {
  id: 'job-1', status: 'completed', pipelineId: 'pl-1', pipelineVersion: 3, irbProtocol: 'IRB-SYNTH-1', intendedUse: 'study', kAnonymityThreshold: 5,
  requestedFacilityIds: ['f1', 'f2'], includedFacilityIds: ['f1'], excludedFacilityIds: ['f2'], crossFacility: true, requestedBy: 'r1', requestedAt: '2026-11-14T10:00:00Z', version: 1,
  artefact: { filename: 'x.json', mimeType: 'application/json', recordCount: 40, sourceRecordCount: 45, removedByKAnonymity: 5, recordsByFacility: { f1: 40 },
    checksumSha256: 'f'.repeat(64), byteSize: 1234, zeroPhiAttested: true, residualPhiHits: 0, certificateId: 'cert-1', certificateStatus: 'issued', scrubbingLogId: 's1', createdAt: 'x' },
};
const fill = () => {
  fireEvent.change(screen.getByLabelText('Pipeline'), { target: { value: 'pl-1' } });
  fireEvent.change(screen.getByLabelText('IRB protocol'), { target: { value: 'IRB-SYNTH-1' } });
  fireEvent.change(screen.getByLabelText('Intended use'), { target: { value: 'study' } });
  fireEvent.change(screen.getByLabelText('k-anonymity threshold'), { target: { value: '5' } });
  fireEvent.change(screen.getByLabelText('Facility IDs'), { target: { value: 'f1, f2' } });
};
const handler = (post: { status: number; body: unknown }) => (r: Req) => {
  if (r.method === 'POST') return post;
  if (r.path.startsWith(`${R}/pipelines`)) return { status: 200, body: { items: [pipeline], nextCursor: null } };
};

afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('DeidExportAdmin', () => {
  it('(a) OFF: notice only, no research request', async () => {
    const reqs = installApi([], () => undefined);
    render(<DeidExportAdmin />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.getByText(/OFF for this tenant/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.path.startsWith(R))).toHaveLength(0);
  });

  it('(b) ON: no defaults, Idempotency-Key, counts + checksum shown, no download', async () => {
    const reqs = installApi(['research_ctms'], handler({ status: 201, body: job }));
    render(<DeidExportAdmin />);
    expect(await screen.findByText('Standard pipeline (v3)')).toBeInTheDocument();
    expect(screen.getByLabelText('IRB protocol')).toHaveValue('');
    expect(screen.getByLabelText('k-anonymity threshold')).toHaveValue('');
    fill();
    fireEvent.click(screen.getByText('Run de-identified export'));
    const detail = await screen.findByTestId('deid-job-detail');
    expect(detail).toHaveTextContent('Records: 40 of 45');
    expect(detail).toHaveTextContent('f'.repeat(64));
    expect(detail).toHaveTextContent('excluded (no active consent agreement): f2');
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ pipelineId: 'pl-1', irbProtocol: 'IRB-SYNTH-1', intendedUse: 'study', kAnonymityThreshold: 5, facilityIds: ['f1', 'f2'] });
    expect(screen.queryByRole('button', { name: /download|release/i })).toBeNull();
    expect(screen.queryByRole('link', { name: /download/i })).toBeNull();
  });

  it('(c) ON: server refusal visible', async () => {
    installApi(['research_ctms'], handler({ status: 422, body: { title: 'Unprocessable', status: 422, detail: 'k-anonymity gate failed' } }));
    render(<DeidExportAdmin />);
    await screen.findByText('Standard pipeline (v3)');
    fill();
    fireEvent.click(screen.getByText('Run de-identified export'));
    expect(await screen.findByText(/Export not run/)).toBeInTheDocument();
    expect(screen.queryByTestId('deid-job-detail')).toBeNull();
  });
});
