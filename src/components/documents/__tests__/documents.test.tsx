import { describe, it, expect, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { readFileSync } from 'node:fs';
import { PrintableDocument, printStateOf, DocumentFooter } from '../DocumentShell';
import { VerifyDocumentPage, codeFromPath } from '../VerifyDocumentPage';
import { DOCUMENT_TYPES, verifyUrl } from '../documentTypes';

const lh = { organisationName: 'Synthetic Health Org', facilityName: 'Synthetic Clinic A', address: '1 Test Street', phone: '+000 000', taxId: 'TAX-1', registrationId: 'REG-1', watermarkText: 'SYNTHETIC ORG' };

describe('PrintableDocument', () => {
  it('renders the tenant letterhead, platform mark, developer credit, watermark and a real QR for an issued document', () => {
    const { container } = render(
      <PrintableDocument letterhead={lh} title="Medical certificate" state="original" verificationCode="CM-MED-2026-ABCDE12345" documentNumber="doc-1">
        <p>body</p>
      </PrintableDocument>,
    );
    const header = screen.getByTestId('document-header');
    expect(header.textContent).toContain('Synthetic Health Org');
    expect(header.textContent).toContain('Synthetic Clinic A');
    expect(header.textContent).toContain('Tax ID: TAX-1');
    expect(header.textContent).toContain('Medicabria');
    const footer = screen.getByTestId('document-footer');
    expect(footer.textContent).toContain('Developed by Opes Health Systems');
    expect(footer.textContent).toContain('CM-MED-2026-ABCDE12345');
    expect(footer.textContent).toContain('https://medicabria.com/verify/CM-MED-2026-ABCDE12345');
    const qr = container.querySelector('[data-testid="document-qr"]') as SVGElement;
    expect(qr.tagName.toLowerCase()).toBe('svg');
    expect(qr.querySelectorAll('path').length).toBeGreaterThan(0);   // drawn modules, not an icon
    expect(screen.getByTestId('document-watermark').textContent).toBe('SYNTHETIC ORG');
    expect(screen.queryByTestId('document-overlay')).toBeNull();
  });

  it('a document not issued by the server is a DRAFT with no code, no QR and no verification claim', () => {
    const { container } = render(<PrintableDocument letterhead={lh} title="T" state="draft"><p>x</p></PrintableDocument>);
    expect(screen.getByTestId('document-overlay').textContent).toBe('DRAFT');
    expect(screen.getByTestId('draft-notice')).toBeTruthy();
    expect(container.querySelector('[data-testid="document-qr"]')).toBeNull();
    expect(container.textContent).not.toMatch(/sign[ée] num[ée]riquement|digitally signed|v[ée]rifiable via/i);
  });

  it('overlays follow the server status', () => {
    expect(printStateOf(null, false)).toBe('draft');
    expect(printStateOf({ verificationCode: '' }, false)).toBe('draft');
    expect(printStateOf({ verificationCode: 'C' }, false)).toBe('original');
    expect(printStateOf({ verificationCode: 'C' }, true)).toBe('copy');
    expect(printStateOf({ verificationCode: 'C', voidedAt: '2026-01-01T00:00:00Z' }, true)).toBe('void');
    render(<DocumentFooter verificationCode="C" state="void" />);
  });

  it('VOID and COPY overlays render', () => {
    render(<PrintableDocument letterhead={lh} title="T" state="void" verificationCode="CM-INV-2026-ABCDEFGHIJ"><p /></PrintableDocument>);
    expect(screen.getByTestId('document-overlay').textContent).toBe('VOID');
  });
});

describe('DocumentTemplates no longer fakes authenticity', () => {
  const src = readFileSync('src/components/DocumentTemplates.tsx', 'utf8');
  it('has no icon QR, fabricated code or hard-coded facility', () => {
    expect(src).not.toMatch(/CM-AUTH-/);
    expect(src).not.toMatch(/\bQrCode\b/);
    expect(src).not.toMatch(/Signé numériquement/);
    expect(src).not.toMatch(/Bonassama|Outreach Unit #04|Outreach Van/);
    expect(src).not.toMatch(/Math\.random\(\)\.toString\(36\)/);
    expect(src).toContain('PrintableDocument');
  });
});

describe('verification', () => {
  it('every type is known and the QR target is the public page', () => {
    expect(DOCUMENT_TYPES).toContain('sick_leave_certificate');
    expect(verifyUrl('CM-A')).toBe('https://medicabria.com/verify/CM-A');
    expect(codeFromPath('/verify/CM-MED-2026-ABCDE12345')).toBe('CM-MED-2026-ABCDE12345');
    expect(codeFromPath('/patients')).toBeNull();
  });

  it('public page shows status and no patient data', async () => {
    const fetchImpl = vi.fn(async () => new Response(JSON.stringify({ status: 'void', documentType: 'medical_certificate', issueDate: '2026-11-15', issuingFacility: 'Clinic A', organisation: 'Org', digestMatch: true }), { status: 200 })) as unknown as typeof fetch;
    render(<VerifyDocumentPage code="CM-MED-2026-ABCDE12345" fetchImpl={fetchImpl} />);
    await waitFor(() => expect(screen.getByTestId('verify-result')).toBeTruthy());
    expect(screen.getByTestId('verify-result').textContent).toContain('Void');
    expect(screen.getByTestId('verify-result').textContent).toContain('Medical certificate');
    expect((fetchImpl as unknown as { mock: { calls: unknown[][] } }).mock.calls[0][0]).toContain('/api/v1/public/documents/verify/CM-MED-2026-ABCDE12345');
  });
});
