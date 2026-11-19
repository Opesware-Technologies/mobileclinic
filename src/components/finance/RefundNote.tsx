/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Printable refund note for an APPROVED refund (dual control already enforced by the server: requester and decider differ). Shows the server's
 * record as is; nothing is computed here.
 */
import React from 'react';
import type { Refund } from '../../api/moneyControlsApi';
import { DocumentFooter, DocumentHeader, PrintStyle, printNode } from './documentAdapter';
import { btn, fmtXaf } from './financeUi';

export const RefundNote: React.FC<{ refund: Refund; language?: string; onClose: () => void }> = ({ refund: r, language, onClose }) => {
  const t = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const id = `refund-note-${r.id}`;
  const rows: [string, string][] = [[t('Refund', 'Remboursement'), r.id], [t('Payment', 'Paiement'), r.paymentId], [t('Invoice', 'Facture'), r.invoiceId ?? '—'], [t('Amount', 'Montant'), fmtXaf(r.amount)],
    [t('Reason category', 'Catégorie de motif'), r.reasonCategory ?? 'other'], [t('Reason', 'Motif'), r.reason ?? t('withheld for finance', 'masqué pour la finance')], [t('Requested by', 'Demandé par'), `${r.requestedBy} · ${r.requestedAt?.slice(0, 10) ?? ''}`], [t('Approved by', 'Approuvé par'), `${r.decidedBy ?? '—'} · ${r.decidedAt?.slice(0, 10) ?? ''}`],
    [t('Decision note', 'Note de décision'), r.decisionReason ?? '—']];
  return (
    <div className="space-y-2 border border-slate-200 rounded-lg p-3 bg-white text-sm" data-testid="refund-note">
      <PrintStyle />
      <div className="flex gap-2"><button type="button" className={btn} onClick={() => printNode(id)}>{t('Print / PDF', 'Imprimer / PDF')}</button><button type="button" className={btn} onClick={onClose}>{t('Close', 'Fermer')}</button></div>
      <div id={id}>
        <DocumentHeader title={t('Refund note', 'Note de remboursement')} subtitle={r.id} language={language} />
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">{rows.map(([k, v]) => <React.Fragment key={k}><dt className="font-semibold">{k}</dt><dd>{v}</dd></React.Fragment>)}</dl>
        <DocumentFooter language={language} />
      </div>
    </div>
  );
};
