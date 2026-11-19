/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Public page /verify/<code> (no login): asks the server whether a printed document is genuine. Shows no patient data.
 */
import React from 'react';
import { verifyDocumentCode, type PublicVerification } from './documentsApi';
import { DOCUMENT_TYPE_LABELS, type DocumentType } from './documentTypes';
import { PLATFORM_MARK, DEVELOPER_CREDIT } from './DocumentShell';

export function codeFromPath(pathname: string): string | null {
  const m = /^\/verify\/([^/?#]+)\/?$/.exec(pathname);
  return m ? decodeURIComponent(m[1]) : null;
}

const STATUS_TEXT: Record<PublicVerification['status'], { label: string; cls: string; detail: string }> = {
  valid: { label: 'Valid', cls: 'text-emerald-800 border-emerald-700', detail: 'This document was issued through ' + PLATFORM_MARK + ' and has not been voided.' },
  void: { label: 'Void', cls: 'text-rose-800 border-rose-700', detail: 'This document was issued but has since been VOIDED by the issuer. Do not accept it.' },
  unknown: { label: 'Unknown', cls: 'text-amber-900 border-amber-700', detail: 'No document with this code was found. Check the code or contact the issuing facility.' },
};

export const VerifyDocumentPage: React.FC<{ code: string; fetchImpl?: typeof fetch }> = ({ code, fetchImpl }) => {
  const [result, setResult] = React.useState<PublicVerification | null>(null);
  const [error, setError] = React.useState<string | null>(null);
  React.useEffect(() => {
    let live = true;
    verifyDocumentCode(code, fetchImpl).then((r) => { if (live) setResult(r); }, (e: Error) => { if (live) setError(e.message); });
    return () => { live = false; };
  }, [code, fetchImpl]);
  const s = result ? STATUS_TEXT[result.status] ?? STATUS_TEXT.unknown : null;
  return (
    <main className="min-h-screen bg-slate-50 text-slate-900 px-4 py-10">
      <div className="mx-auto max-w-xl bg-white border border-slate-200 rounded-xl p-6 space-y-4">
        <h1 className="text-xl font-bold">{PLATFORM_MARK} document verification</h1>
        <p className="text-sm text-slate-700">Code: <span className="font-mono font-semibold break-all">{code}</span></p>
        {!result && !error ? <p className="text-sm" role="status">Checking…</p> : null}
        {error ? <p className="text-sm text-rose-800" role="alert">{error}</p> : null}
        {result && s ? (
          <section className="space-y-3" data-testid="verify-result">
            <p className={`inline-block border-2 rounded px-3 py-1 text-base font-bold ${s.cls}`}>{s.label}</p>
            <p className="text-sm">{s.detail}</p>
            {result.status !== 'unknown' ? (
              <dl className="grid grid-cols-[auto,1fr] gap-x-4 gap-y-1 text-sm">
                <dt className="text-slate-600">Document type</dt><dd>{DOCUMENT_TYPE_LABELS[result.documentType as DocumentType] ?? result.documentType}</dd>
                <dt className="text-slate-600">Issue date</dt><dd>{result.issueDate}</dd>
                <dt className="text-slate-600">Issued by</dt><dd>{[result.issuingFacility, result.organisation].filter(Boolean).join(', ')}</dd>
                <dt className="text-slate-600">Integrity</dt><dd>{result.digestMatch ? 'Record unchanged since issue (SHA-256 digest matches)' : 'Digest does NOT match the issued record'}</dd>
              </dl>
            ) : null}
            <p className="text-xs text-slate-600">Compare the details above with the paper you hold. No personal data is shown here.</p>
          </section>
        ) : null}
        <p className="text-xs text-slate-600 pt-2 border-t border-slate-200">{DEVELOPER_CREDIT}</p>
      </div>
    </main>
  );
};
