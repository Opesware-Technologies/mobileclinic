/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Revenue and governance server panels: flag OFF => nothing rendered and ZERO requests to the module; flag ON => the exact calls
 * (paths, bodies, Idempotency-Key on creates, If-Match on updates as the OpenAPI document requires); refusals are shown from problem details.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react';
import { GeneralLedgerPanel, parseGlLines } from '../GeneralLedgerPanel.tsx';
import { ClaimsRegisterPanel, CreditNotesPanel, parseClaimLines } from '../ClaimsCreditNotesPanels.tsx';
import { SubscriptionPaymentsPanel, AgeBracketStatsPanel } from '../SubscriptionAgePanels.tsx';
import { ESignaturePanel, AccessReviewPanel, TerminologyPanel, ServerTemplatesPanel } from '../GovernancePanels.tsx';
import { installApi, uninstallApi, apiCalls } from './wiringTestKit';

afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const post = (reqs: ReturnType<typeof installApi>, suffix: string) => apiCalls(reqs).find((r) => r.method !== 'GET' && r.path.endsWith(suffix))!;

describe('flag OFF: nothing rendered, zero module requests', () => {
  const cases: Array<[string, React.ReactElement, string]> = [
    ['ledger', <GeneralLedgerPanel />, 'general-ledger-panel'], ['claims', <ClaimsRegisterPanel />, 'claims-register-panel'], ['credit notes', <CreditNotesPanel />, 'credit-notes-panel'],
    ['subscription payments', <SubscriptionPaymentsPanel />, 'subscription-payments-panel'], ['age bracket', <AgeBracketStatsPanel />, 'age-bracket-panel'],
    ['e-signature', <ESignaturePanel />, 'e-signature-panel'], ['access review', <AccessReviewPanel />, 'access-review-panel'],
    ['terminology', <TerminologyPanel />, 'terminology-panel'], ['templates', <ServerTemplatesPanel />, 'server-templates-panel'],
  ];
  for (const [name, el, id] of cases) {
    it(name, async () => {
      const reqs = installApi([]);
      render(el);
      await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
      expect(screen.queryByTestId(id)).toBeNull();
      expect(apiCalls(reqs)).toHaveLength(0);
    });
  }
  it('a sibling flag does not switch another panel on (ledger ON, claims stays off)', async () => {
    const reqs = installApi(['general_ledger']);
    render(<><GeneralLedgerPanel /><ClaimsRegisterPanel /></>);
    await screen.findByTestId('general-ledger-panel');
    expect(screen.queryByTestId('claims-register-panel')).toBeNull();
    expect(apiCalls(reqs).every((r) => r.path.includes('/general-ledger/'))).toBe(true);
  });
});

describe('GeneralLedgerPanel', () => {
  it('parses lines', () => {
    expect(parseGlLines('1000|debit|500\n4000|credit|500').lines).toHaveLength(2);
    expect(parseGlLines('1000|up|5').bad).toBe(1);
    expect(parseGlLines('1000|debit|1.5').bad).toBe(1);
  });
  const entry = { id: 'e1', entryDate: '2026-01-01', description: 'Cash sale', lines: [], status: 'draft', maker: 'u1', madeAt: 'x' };
  it('ON: proposes with an Idempotency-Key, approves with If-Match "<id>:<status>", rejection needs a note', async () => {
    const reqs = installApi(['general_ledger'], (r) => (r.method === 'POST' ? { status: 201, body: entry } : r.path.includes('/entries') ? { status: 200, body: { items: [entry] } } : { status: 200, body: { items: [{ id: 'a1', code: '1000', name: 'Cash', accountType: 'asset' }] } }));
    render(<GeneralLedgerPanel />);
    expect(await screen.findByText(/Cash sale/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Reject\s*e1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/rejection needs a reason/);
    fireEvent.click(screen.getByRole('button', { name: /Approve\s*e1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/approve'))).toBe(true));
    const ap = post(reqs, '/approve');
    expect(ap.path).toBe('/api/v1/revenue-cycle/general-ledger/entries/e1/approve');
    expect(ap.headers['If-Match']).toBe('"e1:draft"');
    type('Entry date *', '2026-02-01'); type('Description *', 'Sale'); type('Lines *', '1000|debit|500\n4000|credit|500');
    fireEvent.click(screen.getByText('Propose entry'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/entries'))).toBe(true));
    const pe = post(reqs, '/entries');
    expect(pe.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(pe.body).toEqual({ entryDate: '2026-02-01', description: 'Sale', lines: [{ accountCode: '1000', side: 'debit', amount: 500 }, { accountCode: '4000', side: 'credit', amount: 500 }] });
  });
  it('ON: separation of duties (409) is shown', async () => {
    installApi(['general_ledger'], (r) => (r.method === 'POST' ? { status: 409, body: { status: 409, detail: 'the person who proposed an entry cannot decide it' } } : r.path.includes('/entries') ? { status: 200, body: { items: [entry] } } : { status: 200, body: { items: [] } }));
    render(<GeneralLedgerPanel />);
    fireEvent.click(await screen.findByRole('button', { name: /Approve\s*e1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/cannot decide it/);
  });
});

describe('Claims and credit notes', () => {
  it('parses claim lines', () => {
    expect(parseClaimLines('A00|ICD10\nB01', 'X1|2|5000')).toEqual({ diagnoses: [{ code: 'A00', system: 'ICD10' }, { code: 'B01', system: null }], items: [{ code: 'X1', quantity: 2, unitPriceXaf: 5000 }] });
    expect(parseClaimLines('A00', 'X1|0|5').bad).toBe('item 1');
  });
  const claim = { id: 'c1', claimNumber: 'CL-1', patientId: 'p1', insurerName: 'Insurer X', totalXaf: 1000, status: 'draft', version: 7 };
  it('ON claims: creates with Idempotency-Key; submit and close carry If-Match = version', async () => {
    const reqs = installApi(['claims_register'], (r) => (r.method === 'POST' ? { status: 201, body: claim } : { status: 200, body: [claim] }));
    render(<ClaimsRegisterPanel />);
    expect((await screen.findAllByText('CL-1')).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole('button', { name: /Record submission\s*CL-1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/submissions'))).toBe(true));
    expect(post(reqs, '/submissions').headers['If-Match']).toBe('7');
    fireEvent.click(screen.getByRole('button', { name: /Cancel claim\s*CL-1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/closure'))).toBe(true));
    expect(post(reqs, '/closure').headers['If-Match']).toBe('7');
    expect(post(reqs, '/closure').body).toEqual({ status: 'cancelled' });
    type('Patient ID *', 'p9'); type('Insurer name *', 'Insurer Y'); type('Diagnoses *', 'A00'); type('Items *', 'X1|2|5000');
    fireEvent.click(screen.getByText('Save claim'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path === '/api/v1/revenue-cycle/claims')).toBe(true));
    const c = apiCalls(reqs).find((r) => r.method === 'POST' && r.path === '/api/v1/revenue-cycle/claims')!;
    expect(c.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(c.body).toMatchObject({ patientId: 'p9', type: 'professional', insurerName: 'Insurer Y', diagnoses: [{ code: 'A00', system: null }], items: [{ code: 'X1', quantity: 2, unitPriceXaf: 5000 }] });
  });
  const note = { id: 'n1', noteNumber: 'CN-1', invoiceId: 'i1', kind: 'credit', amountXaf: 500, status: 'draft' };
  it('ON credit notes: propose and approve; a 409 refusal is shown', async () => {
    let fail = false;
    const reqs = installApi(['credit_notes'], (r) => (r.method === 'POST' ? (fail ? { status: 409, body: { status: 409, detail: 'maker cannot approve' } } : { status: 201, body: note }) : { status: 200, body: [note] }));
    render(<CreditNotesPanel />);
    expect((await screen.findAllByText('CN-1')).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole('button', { name: /Approve\s*CN-1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/approve'))).toBe(true));
    expect(post(reqs, '/approve').path).toBe('/api/v1/revenue-cycle/credit-notes/n1/approve');
    type('Invoice ID *', 'i2'); type('Amount XAF (credit only)', '250'); type('Reason *', 'overcharge');
    type('Debit account code *', '7000'); type('Debit account name *', 'Revenue'); type('Credit account code *', '1000'); type('Credit account name *', 'Cash');
    fireEvent.click(screen.getByText('Propose credit note'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path === '/api/v1/revenue-cycle/credit-notes')).toBe(true));
    const c = apiCalls(reqs).find((r) => r.method === 'POST' && r.path === '/api/v1/revenue-cycle/credit-notes')!;
    expect(c.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(c.body).toEqual({ invoiceId: 'i2', kind: 'credit', amountXaf: 250, reason: 'overcharge', debitCode: '7000', debitName: 'Revenue', creditCode: '1000', creditName: 'Cash' });
    fail = true;
    fireEvent.click(screen.getByRole('button', { name: /Approve\s*CN-1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/maker cannot approve/);
  });
});

describe('Subscription payments and age brackets', () => {
  it('ON: records a payment with an Idempotency-Key', async () => {
    const reqs = installApi(['platform_admin'], (r) => (r.method === 'POST' ? { status: 201, body: {} } : { status: 200, body: [{ id: 1, hospitalName: 'Synthetic Clinic', planName: 'Basic', amount: 1000, currency: 'XAF', provider: 'manual', recordedAt: 'x' }] }));
    render(<SubscriptionPaymentsPanel />);
    expect(await screen.findByText('Synthetic Clinic')).toBeTruthy();
    type('Tenant ID *', 'ten1'); type('Plan name *', 'Basic'); type(/Amount/, '5000'); type('Provider *', 'manual');
    fireEvent.click(screen.getByText('Record payment'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    const p = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(p.path).toBe('/api/v1/platform/control-plane/tenants/ten1/subscription-payments');
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body).toEqual({ planName: 'Basic', amount: 5000, currency: 'XAF', provider: 'manual' });
  });
  it('ON: age bracket counts reload when archived is toggled', async () => {
    const reqs = installApi(['patient_access'], () => ({ status: 200, body: { total: 10, pediatric: 3, adult: 5, geriatric: 2 } }));
    render(<AgeBracketStatsPanel language="fr" />);
    expect(await screen.findByText('Pédiatrie')).toBeTruthy();
    fireEvent.click(screen.getByLabelText('Inclure les patients archivés'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('includeArchived=true'))).toBe(true));
    expect(apiCalls(reqs)[0].path).toBe('/api/v1/patient-access/patients/age-bracket-stats?includeArchived=false');
  });
});

describe('Governance panels', () => {
  const hash = 'a'.repeat(64);
  it('ON e-signature: refuses a bad hash locally, signs with Idempotency-Key, verifies', async () => {
    const sig = { id: 's1', sequence: 1, documentType: 'consent', documentRef: 'D1', signerId: 'u1', signedAt: 'x' };
    const reqs = installApi(['e_signature'], (r) => (r.method === 'POST' ? { status: 201, body: sig } : r.path.includes('/verification') ? { status: 200, body: { id: 's1', valid: true } } : { status: 200, body: { items: [sig] } }));
    render(<ESignaturePanel />);
    expect(await screen.findByText(/consent D1/)).toBeTruthy();
    type('Document type *', 'consent'); type('Document reference *', 'D1'); type(/SHA-256/, 'zz'); type('Statement of intent *', 'I approve');
    fireEvent.click(screen.getByLabelText('I consent to sign electronically'));
    fireEvent.click(screen.getByText('Sign'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/64-character/);
    expect(apiCalls(reqs).filter((r) => r.method === 'POST')).toHaveLength(0);
    type(/SHA-256/, hash);
    fireEvent.click(screen.getByText('Sign'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    const p = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body).toEqual({ documentType: 'consent', documentRef: 'D1', documentHash: hash, intentText: 'I approve', consentElectronic: true });
    fireEvent.click(screen.getByRole('button', { name: /Verify\s*#1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.startsWith('/api/v1/governance/e-signatures/s1/verification'))).toBe(true));
  });
  it('ON access review: attestation is bound to the report hash', async () => {
    const reqs = installApi(['access_review'], (r) => (r.method === 'POST' ? { status: 201, body: {} } : r.path.endsWith('/report') ? { status: 200, body: { generatedAt: 'x', subjectCount: 1, assignmentCount: 1, reportHash: 'h123', rows: [{ subjectId: 'u1', roleKey: 'ADMIN', roleName: 'Administrator', grantedAt: 'x', grantedBy: 'root', permissions: [] }] } } : { status: 200, body: { items: [] } }));
    render(<AccessReviewPanel />);
    expect(await screen.findByText('Administrator')).toBeTruthy();
    type('Decision *', 'approved');
    fireEvent.click(screen.getByText('Attest'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    const p = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(p.path).toBe('/api/v1/governance/access-reviews/attestations');
    expect(p.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(p.body).toEqual({ decision: 'approved', comment: null, reportHash: 'h123' });
  });
  it('ON terminology: lists systems, activates with If-Match = rowVersion, searches', async () => {
    const sys = { id: 'cs1', name: 'Local codes', uri: 'urn:x', version: '1', status: 'draft', rowVersion: 3 };
    const reqs = installApi(['governance'], (r) => (r.method === 'POST' ? { status: 200, body: sys } : r.path.includes('concepts/search') ? { status: 200, body: { items: [{ codeSystemId: 'cs1', code: 'A1', display: 'Alpha' }] } } : { status: 200, body: { items: r.path.includes('code-systems') ? [sys] : [] } }));
    render(<TerminologyPanel />);
    expect((await screen.findAllByText(/Local codes/)).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole('button', { name: /Activate\s*Local codes/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/status'))).toBe(true));
    expect(post(reqs, '/status').headers['If-Match']).toBe('3');
    expect(post(reqs, '/status').body).toEqual({ status: 'active' });
    type('Search concepts *', 'alp');
    fireEvent.click(screen.getByText('Search'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.includes('concepts/search'))).toBe(true));
    expect(apiCalls(reqs).find((r) => r.path.includes('concepts/search'))!.path).toBe('/api/v1/governance/terminology/concepts/search?q=alp&limit=25');
  });
  it('ON templates: create then edit sends If-Match = version; a 412 is explained', async () => {
    const tpl = { id: 't1', name: 'Discharge', templateType: 'letter', content: 'Hello', status: 'draft', version: 2 };
    let stale = false;
    const reqs = installApi(['governance'], (r) => (r.method === 'POST' ? { status: 201, body: tpl } : r.method === 'PUT' ? (stale ? { status: 412, body: { status: 412, detail: 'stale' } } : { status: 200, body: tpl }) : { status: 200, body: { items: [tpl] } }));
    render(<ServerTemplatesPanel />);
    expect((await screen.findAllByText(/Discharge/)).length).toBeGreaterThan(0);
    type('Name *', 'Referral'); type('Type *', 'letter'); type('Content *', 'Dear colleague');
    fireEvent.click(screen.getByText('Save'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    expect(apiCalls(reqs).find((r) => r.method === 'POST')!.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    fireEvent.click(screen.getByRole('button', { name: /Edit\s*Discharge/ }));
    type('Content *', 'Hello again');
    fireEvent.click(screen.getByText('Save'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'PUT')).toBe(true));
    const put = apiCalls(reqs).find((r) => r.method === 'PUT')!;
    expect(put.path).toBe('/api/v1/governance/document-templates/t1');
    expect(put.headers['If-Match']).toBe('2');
    expect(put.body).toMatchObject({ name: 'Discharge', content: 'Hello again' });
    stale = true;
    fireEvent.click(screen.getByRole('button', { name: /Edit\s*Discharge/ }));
    fireEvent.click(screen.getByText('Save'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/changed by someone else/);
  });
});
