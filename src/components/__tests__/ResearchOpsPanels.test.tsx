import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ResearchOpsPanels } from '../ResearchOpsPanels.tsx';
import { installApi, noModuleRequests, reset } from './platformWiringHarness';

afterEach(reset);
const R = '/api/v1/research-ctms';
const agreement = { id: 'a1', facilityId: 'f1', facilityName: 'Synthetic Facility', facilityCode: 'SF', status: 'pending_signature', licenseType: 'Academic Non-Profit Grant', cashPerHundredRecordsXaf: 10, accruedCompensationBalanceXaf: 0, version: 1 };
const responder = (r: { path: string; method: string }) => {
  if (r.path === `${R}/pharmacy-dispensations/ingest`) return { status: 200, body: { ingestedCount: 0, skippedDuplicatesCount: 0, deadLettered: true, errors: ['bad entry'] } };
  if (r.path === `${R}/study-salts/P1/rotation`) return { status: 200, body: { protocolId: 'P1', keyVersion: 2, rotatedAt: '2030-01-01T00:00:00Z' } };
  if (r.path.startsWith(`${R}/licensing-agreements/f1/ledger`)) return { status: 200, body: { items: [], nextCursor: null } };
  if (r.path === `${R}/licensing-agreements/f1/signature`) return { status: 200, body: { ...agreement, status: 'active' } };
  if (r.path.startsWith(`${R}/licensing-agreements`) && r.method === 'GET') return { status: 200, body: { items: [agreement], nextCursor: null } };
  return undefined;
};

describe('ResearchOpsPanels', () => {
  it('OFF: nothing, zero requests', async () => {
    const reqs = installApi([], responder);
    render(<ResearchOpsPanels />);
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(screen.queryByTestId('research-ops-panels')).toBeNull();
    expect(noModuleRequests(reqs)).toHaveLength(0);
  });
  it('ON: ingest shows dead-letter result with an Idempotency-Key; invalid JSON is refused locally', async () => {
    const reqs = installApi(['research_ctms'], responder);
    render(<ResearchOpsPanels />);
    await screen.findByText('Synthetic Facility (SF)');
    fireEvent.change(screen.getByLabelText('FHIR Bundle (JSON)'), { target: { value: '{nope' } });
    fireEvent.click(screen.getByText('Ingest bundle'));
    expect(await screen.findByText('Bundle is not valid JSON.')).toBeTruthy();
    expect(reqs.some((r) => r.path.includes('ingest'))).toBe(false);
    fireEvent.change(screen.getByLabelText('FHIR Bundle (JSON)'), { target: { value: '{"resourceType":"Bundle"}' } });
    fireEvent.click(screen.getByText('Ingest bundle'));
    expect(await screen.findByText(/dead-lettered by the server/)).toBeTruthy();
    const post = reqs.find((r) => r.path.includes('ingest'))!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ bundle: { resourceType: 'Bundle' } });
  });
  it('ON: salt rotation needs confirmation, then POSTs', async () => {
    const reqs = installApi(['research_ctms'], responder);
    render(<ResearchOpsPanels />);
    await screen.findByText('Synthetic Facility (SF)');
    fireEvent.change(screen.getByLabelText('Protocol ID'), { target: { value: 'P1' } });
    fireEvent.click(screen.getByText('Rotate salt'));
    expect(await screen.findByText('Protocol ID and confirmation are required.')).toBeTruthy();
    expect(reqs.some((r) => r.path.includes('rotation'))).toBe(false);
    fireEvent.click(screen.getByLabelText(/I understand new pseudonyms/));
    fireEvent.click(screen.getByText('Rotate salt'));
    expect(await screen.findByText('Salt rotated: version 2')).toBeTruthy();
  });
  it('ON: open agreement, read ledger, sign', async () => {
    const reqs = installApi(['research_ctms'], responder);
    render(<ResearchOpsPanels />);
    fireEvent.click(await screen.findByText('Open'));
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith(`${R}/licensing-agreements/f1/ledger`))).toBe(true));
    fireEvent.change(screen.getByLabelText('Signatory director name'), { target: { value: 'Dr Synthetic' } });
    fireEvent.change(screen.getByLabelText('Signatory title'), { target: { value: 'Director' } });
    fireEvent.click(screen.getByText('Sign agreement'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/signature'))).toBe(true));
    expect(reqs.find((r) => r.path.endsWith('/signature'))!.body).toEqual({ signatoryDirectorName: 'Dr Synthetic', signatoryTitle: 'Director' });
    expect(await screen.findByText('Record payout instruction')).toBeTruthy();
  });
  it('ON: a refused ingest is shown', async () => {
    installApi(['research_ctms'], (r) => r.path.includes('ingest') ? { status: 403, body: { status: 403, detail: 'research_data gate is OFF' } } : responder(r));
    render(<ResearchOpsPanels language="fr" />);
    await screen.findByText('Synthetic Facility (SF)');
    fireEvent.change(screen.getByLabelText('Bundle FHIR (JSON)'), { target: { value: '{}' } });
    fireEvent.click(screen.getByText('Ingérer le bundle'));
    expect(await screen.findByText(/Ingestion échouée: research_data gate is OFF/)).toBeTruthy();
  });
});
