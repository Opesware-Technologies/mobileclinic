/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * One branded frame for every printed document: letterhead from the tenant/facility record (never hard-coded), organisation watermark,
 * VOID / COPY / DRAFT overlays driven by the server state, footer with document number, verification code, a real QR code
 * (https://medicabria.com/verify/<code>), print date and page numbers, and A4 print CSS. A document that has not been issued by the
 * server shows DRAFT and NO verification claim.
 */
import React from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { FileDown, Printer } from 'lucide-react';
import type { Letterhead } from './documentsApi';
import { verifyUrl } from './documentTypes';

export const PLATFORM_MARK = 'Medicabria';
export const DEVELOPER_CREDIT = 'Developed by Opes Health Systems';

/** draft = not issued on the server; original = first print of an issued document; copy = reprint; void = voided on the server. */
export type DocumentPrintState = 'draft' | 'original' | 'copy' | 'void';

export function printStateOf(doc: { verificationCode?: string | null; voidedAt?: string | null } | null | undefined, reprint: boolean): DocumentPrintState {
  if (!doc || !doc.verificationCode) return 'draft';
  if (doc.voidedAt) return 'void';
  return reprint ? 'copy' : 'original';
}

export const PRINT_CSS = `
@page { size: A4; margin: 16mm 14mm 18mm 14mm; }
@media print {
  html, body { background: #fff !important; }
  body * { visibility: hidden; }
  .mb-doc, .mb-doc * { visibility: visible; }
  .mb-doc { position: absolute; left: 0; top: 0; width: 100%; border: 0 !important; padding: 0 !important; }
  .no-print { display: none !important; }
  .mb-doc table { page-break-inside: auto; border-collapse: collapse; }
  .mb-doc tr, .mb-doc img, .mb-doc .mb-keep { page-break-inside: avoid; break-inside: avoid; }
  .mb-doc thead { display: table-header-group; }
  .mb-doc tfoot { display: table-footer-group; }
  .mb-doc-pageno::after { content: "Page " counter(page) " / " counter(pages); }
}
`;

export const DocumentHeader: React.FC<{ letterhead: Letterhead | null; title: string; documentNumber?: string | null }> = ({ letterhead, title, documentNumber }) => {
  const lh = letterhead ?? {};
  const ids = [lh.taxId ? `Tax ID: ${lh.taxId}` : null, lh.registrationId ? `Reg. No: ${lh.registrationId}` : null].filter(Boolean).join(' · ');
  const contact = [lh.address, lh.phone, lh.email].filter(Boolean).join(' · ');
  return (
    <header className="mb-keep border-b-2 border-slate-900 pb-3 font-sans" data-testid="document-header">
      <div className="flex items-start justify-between gap-4">
        <div className="flex items-start gap-3 min-w-0">
          {lh.logoDataUrl ? <img src={lh.logoDataUrl} alt="Organisation logo" className="h-14 w-auto max-w-[120px] object-contain" /> : null}
          <div className="min-w-0">
            <p className="text-base font-bold text-slate-900 break-words">{lh.organisationName || 'Organisation name not configured'}</p>
            {lh.facilityName ? <p className="text-sm text-slate-800 break-words">{lh.facilityName}</p> : null}
            {contact ? <p className="text-xs text-slate-700 break-words">{contact}</p> : null}
            {ids ? <p className="text-xs text-slate-700 break-words">{ids}</p> : null}
          </div>
        </div>
        <div className="text-right shrink-0">
          <p className="text-sm font-semibold text-slate-900">{PLATFORM_MARK}</p>
          {documentNumber ? <p className="text-xs font-mono text-slate-700">No. {documentNumber}</p> : null}
        </div>
      </div>
      <h2 className="mt-3 text-center text-lg font-bold uppercase tracking-tight text-slate-950">{title}</h2>
    </header>
  );
};

export const DocumentFooter: React.FC<{ verificationCode?: string | null; documentNumber?: string | null; printedAt?: Date; state: DocumentPrintState }> = ({
  verificationCode, documentNumber, printedAt = new Date(), state,
}) => (
  <footer className="mb-keep mt-6 pt-3 border-t border-slate-900 font-sans text-xs text-slate-700 flex items-end justify-between gap-4" data-testid="document-footer">
    <div className="flex items-center gap-3 min-w-0">
      {verificationCode && state !== 'draft' ? (
        <>
          <QRCodeSVG value={verifyUrl(verificationCode)} size={72} level="M" includeMargin={false} data-testid="document-qr" aria-label="Verification QR code" />
          <div className="min-w-0">
            <p>Verification code</p>
            <p className="font-mono font-bold text-slate-900 break-all" data-testid="verification-code">{verificationCode}</p>
            <p className="break-all">Check at {verifyUrl(verificationCode)}</p>
          </div>
        </>
      ) : (
        <p className="font-semibold text-slate-900" data-testid="draft-notice">DRAFT: not issued by the server, not verifiable.</p>
      )}
    </div>
    <div className="text-right shrink-0 space-y-0.5">
      {documentNumber ? <p className="font-mono">Doc. {documentNumber}</p> : null}
      <p>Printed {printedAt.toLocaleString()}</p>
      <p className="mb-doc-pageno" />
      <p>{PLATFORM_MARK} · {DEVELOPER_CREDIT}</p>
    </div>
  </footer>
);

const OVERLAY: Record<DocumentPrintState, string | null> = { draft: 'DRAFT', original: null, copy: 'COPY', void: 'VOID' };

export const PrintableDocument: React.FC<{
  letterhead: Letterhead | null;
  title: string;
  state: DocumentPrintState;
  verificationCode?: string | null;
  documentNumber?: string | null;
  children: React.ReactNode;
}> = ({ letterhead, title, state, verificationCode, documentNumber, children }) => {
  const watermark = letterhead?.watermarkText || letterhead?.organisationName || null;
  const overlay = OVERLAY[state];
  return (
    <div className="mb-doc relative overflow-hidden bg-white text-slate-950 border border-slate-300 rounded-lg p-6 sm:p-8" data-print-state={state} data-testid="printable-document">
      <style>{PRINT_CSS}</style>
      {watermark ? (
        <div aria-hidden className="pointer-events-none absolute inset-0 flex items-center justify-center select-none" data-testid="document-watermark">
          <span className="text-5xl font-bold uppercase text-slate-900 opacity-[0.06] -rotate-30 whitespace-nowrap">{watermark}</span>
        </div>
      ) : null}
      {overlay ? (
        <div aria-hidden className="pointer-events-none absolute inset-0 flex items-center justify-center select-none" data-testid="document-overlay">
          <span className="text-8xl font-black uppercase text-rose-700 opacity-25 -rotate-30 border-8 border-rose-700 px-6">{overlay}</span>
        </div>
      ) : null}
      <div className="relative">
        <DocumentHeader letterhead={letterhead} title={title} documentNumber={documentNumber} />
        <div className="py-4">{children}</div>
        <DocumentFooter verificationCode={verificationCode} documentNumber={documentNumber} state={state} />
      </div>
    </div>
  );
};

/** Print and "Download PDF" (the browser's print-to-PDF with the A4 print CSS). Busy state is shown immediately. */
export const PrintActions: React.FC<{ onBeforePrint?: () => Promise<boolean | void>; disabled?: boolean }> = ({ onBeforePrint, disabled }) => {
  const [busy, setBusy] = React.useState<null | 'print' | 'pdf'>(null);
  const run = async (kind: 'print' | 'pdf') => {
    setBusy(kind);
    try {
      const ok = onBeforePrint ? await onBeforePrint() : true;
      if (ok === false) return;
      const prev = document.title;
      if (kind === 'pdf') document.title = 'document';
      window.print();
      document.title = prev;
    } finally {
      setBusy(null);
    }
  };
  const cls = 'no-print inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-slate-300 bg-white text-sm font-semibold text-slate-900 hover:bg-slate-50 disabled:opacity-60 cursor-pointer';
  return (
    <div className="no-print flex flex-wrap gap-2">
      <button type="button" className={cls} disabled={disabled || busy !== null} aria-busy={busy === 'print'} onClick={() => void run('print')}>
        <Printer className="w-4 h-4" /> {busy === 'print' ? 'Preparing…' : 'Print'}
      </button>
      <button type="button" className={cls} disabled={disabled || busy !== null} aria-busy={busy === 'pdf'} onClick={() => void run('pdf')}>
        <FileDown className="w-4 h-4" /> {busy === 'pdf' ? 'Preparing…' : 'Download PDF'}
      </button>
    </div>
  );
};
