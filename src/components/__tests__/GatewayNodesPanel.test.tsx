import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { GatewayNodesPanel } from '../GatewayNodesPanel.tsx';
import { installApi, noModuleRequests, reset } from './platformWiringHarness';

afterEach(reset);
const G = '/api/v1/patient-access/gateway';
const node = { id: 'n1', name: 'Synthetic MPI', kind: 'mpi', endpointUrl: 'https://mpi.example.test', secretRef: null, enabled: true, version: 3, updatedAt: '2030-01-01T00:00:00Z' };
const responder = (r: { path: string; method: string }) => {
  if (r.path === `${G}/nodes` && r.method === 'GET') return { status: 200, body: [node] };
  if (r.path === `${G}/nodes` && r.method === 'POST') return { status: 201, body: node };
  if (r.path === `${G}/nodes/n1` && r.method === 'PUT') return { status: 200, body: { ...node, enabled: false, version: 4 } };
  if (r.path === `${G}/nodes/n1/test-runs` && r.method === 'GET') return { status: 200, body: [{ id: 'r1', nodeId: 'n1', outcome: 'passed', recordedBy: 'op', recordedAt: '2030-01-02T00:00:00Z' }] };
  if (r.path === `${G}/nodes/n1/test-runs`) return { status: 201, body: {} };
  if (r.path === `${G}/mpi/search`) return { status: 200, body: [{ patientId: 'p1', clinicNumber: 'C1', fullName: 'Synthetic Patient', matchedFields: ['phone'] }] };
  if (r.path === `${G}/mpi/import-check`) return { status: 200, body: { status: 'duplicate', matches: [] } };
  return undefined;
};

describe('GatewayNodesPanel', () => {
  it('OFF: nothing, zero requests', async () => {
    const reqs = installApi([], responder);
    render(<GatewayNodesPanel />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('gateway-nodes-panel')).toBeNull();
    expect(noModuleRequests(reqs)).toHaveLength(0);
  });
  it('ON: create (Idempotency-Key), disable (If-Match), record test run, MPI search', async () => {
    const reqs = installApi(['integration_gateway'], responder);
    render(<GatewayNodesPanel />);
    expect(await screen.findByText(/Synthetic MPI · mpi/)).toBeTruthy();

    fireEvent.change(screen.getByLabelText('Node name'), { target: { value: 'Synthetic FHIR' } });
    fireEvent.change(screen.getByLabelText('Endpoint URL (https)'), { target: { value: 'http://insecure' } });
    fireEvent.click(screen.getByText('Add node'));
    expect(await screen.findByText('Name and an https:// endpoint URL are required.')).toBeTruthy();
    fireEvent.change(screen.getByLabelText('Endpoint URL (https)'), { target: { value: 'https://fhir.example.test' } });
    fireEvent.click(screen.getByText('Add node'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${G}/nodes`)).toBe(true));
    const post = reqs.find((r) => r.method === 'POST' && r.path === `${G}/nodes`)!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ name: 'Synthetic FHIR', kind: 'mpi', endpointUrl: 'https://fhir.example.test', enabled: true });

    fireEvent.click(screen.getByText('Disable'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.headers['If-Match']).toBe('3');
    expect(put.body.enabled).toBe(false);

    fireEvent.click(screen.getByText('Test runs'));
    expect(await screen.findByText(/passed · op/)).toBeTruthy();
    fireEvent.click(screen.getByText('Record test run'));
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${G}/nodes/n1/test-runs`)).toBe(true));
    expect(reqs.find((r) => r.method === 'POST' && r.path.endsWith('/test-runs'))!.body).toEqual({ outcome: 'passed' });

    fireEvent.change(screen.getByLabelText('Phone'), { target: { value: '+237000000' } });
    fireEvent.click(screen.getByText('Search local registry'));
    expect(await screen.findByText(/Synthetic Patient/)).toBeTruthy();
    expect(reqs.find((r) => r.path === `${G}/mpi/search`)!.body).toEqual({ nationalHealthId: null, phone: '+237000000' });
    fireEvent.click(screen.getByText('Check import for duplicates'));
    expect(await screen.findByText('Import check: this would duplicate a local patient.')).toBeTruthy();
  });
  it('ON: server refusal is shown', async () => {
    installApi(['integration_gateway'], (r) => r.method === 'GET' ? { status: 403, body: { status: 403, detail: 'admin only' } } : undefined);
    render(<GatewayNodesPanel language="fr" />);
    expect(await screen.findByText(/Nœuds non chargés: admin only/)).toBeTruthy();
  });
});
