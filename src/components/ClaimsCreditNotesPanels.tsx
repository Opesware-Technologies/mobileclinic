/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Insurance claims register (flag api.claims_register) and credit notes (flag api.credit_notes); each renders nothing and sends nothing when OFF.
 * Claims: create (Idempotency-Key), submit and close with If-Match = claim version; the register records what the insurer answered, it does not
 * contact an insurer. Credit notes: maker-checker (the maker cannot approve). Amounts are whole XAF.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createClaimsApi, createCreditNotesApi, type ClaimRequest, type CreditNoteRequest } from '../api/financeGovernanceApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, ResultView, Shell, nonEmpty, num, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const CLAIM_TYPES: ClaimRequest['type'][] = ['institutional', 'oral', 'pharmacy', 'professional', 'vision'];

/** Diagnoses one per line `code` (optional `|system`); items one per line `code|quantity|unitPriceXaf`. */
export function parseClaimLines(diagnoses: string, items: string): { diagnoses: ClaimRequest['diagnoses']; items: ClaimRequest['items']; bad?: string } {
  const d: ClaimRequest['diagnoses'] = []; const it: ClaimRequest['items'] = [];
  for (const [i, r] of diagnoses.split('\n').map((l) => l.trim()).filter(Boolean).entries()) {
    const [code, system] = r.split('|').map((s) => s.trim());
    if (!code) return { diagnoses: d, items: it, bad: `diagnosis ${i + 1}` };
    d.push({ code, system: system || null });
  }
  for (const [i, r] of items.split('\n').map((l) => l.trim()).filter(Boolean).entries()) {
    const [code, q, p] = r.split('|').map((s) => s.trim());
    const quantity = Number(q); const unitPriceXaf = Number(p);
    if (!code || !Number.isInteger(quantity) || quantity < 1 || !Number.isInteger(unitPriceXaf) || unitPriceXaf < 0) return { diagnoses: d, items: it, bad: `item ${i + 1}` };
    it.push({ code, quantity, unitPriceXaf });
  }
  return { diagnoses: d, items: it };
}

export const ClaimsRegisterPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('claims_register', createClaimsApi);
  const claims = useList(api, async (x) => await x.list({ limit: 100 }));
  const [v, setV] = useState<Record<string, string>>({ type: 'professional' });
  const [shown, setShown] = useState<unknown>(null);
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));

  const create = async () => {
    const p = parseClaimLines(v.diagnoses ?? '', v.items ?? '');
    if (!nonEmpty(v.patientId ?? '') || !nonEmpty(v.insurerName ?? '') || p.bad || p.diagnoses.length === 0 || p.items.length === 0) {
      a.setNotice(null); a.setError(p.bad ? t(`Check ${p.bad}.`, `Vérifiez : ${p.bad}.`) : t('Patient, insurer, at least one diagnosis and one item are required.', 'Patient, assureur, au moins un diagnostic et un acte sont obligatoires.')); return;
    }
    const body: ClaimRequest = { patientId: v.patientId.trim(), invoiceId: nonEmpty(v.invoiceId ?? '') ?? null, type: v.type as ClaimRequest['type'], use: 'claim', priority: 'normal', insurerName: v.insurerName.trim(), policyId: nonEmpty(v.policyId ?? '') ?? null, diagnoses: p.diagnoses, items: p.items };
    const out = await a.run(t('Claim not saved', 'Dossier non enregistré'), body, (key) => api.create(body, key), t('Claim saved as a draft register entry.', 'Dossier enregistré dans le registre.'));
    if (out) claims.reload();
  };
  const submit = (id: string, version: number) => async () => {
    const out = await a.run(t('Claim not submitted', 'Dossier non soumis'), { id, version, op: 'submit' }, () => api.submit(id, version), t('Submission recorded.', 'Soumission enregistrée.'));
    if (out) claims.reload();
  };
  const close = (id: string, version: number, status: 'cancelled' | 'entered-in-error') => async () => {
    const out = await a.run(t('Claim not closed', 'Dossier non clôturé'), { id, version, status }, () => api.close(id, version, status), t('Claim closed.', 'Dossier clôturé.'));
    if (out) claims.reload();
  };
  const responses = (id: string) => async () => { setShown(null); const out = await a.run(t('Responses not loaded', 'Réponses non chargées'), { id, op: 'responses' }, () => api.responses(id)); if (out) setShown(out); };

  return (
    <Shell testId="claims-register-panel" language={language} title={t('Insurance claims register (server)', 'Registre des demandes de remboursement (serveur)')}
      hint={t('Records claims and the insurer’s answers. Nothing is sent to an insurer from here.', 'Enregistre les demandes et les réponses de l’assureur. Rien n’est envoyé à un assureur d’ici.')}>
      {claims.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load claims', 'Impossible de charger les dossiers')}: {claims.loadError}</div>}
      <table className="w-full text-left">
        <caption className="sr-only">{t('Claims', 'Dossiers')}</caption>
        <thead><tr><th scope="col">{t('Claim', 'Dossier')}</th><th scope="col">{t('Patient', 'Patient')}</th><th scope="col">{t('Insurer', 'Assureur')}</th><th scope="col">XAF</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(claims.items ?? []).map((c) => (
            <tr key={c.id}>
              <td>{c.claimNumber}</td><td>{c.patientId}</td><td>{c.insurerName}</td><td>{c.totalXaf}</td><td>{c.status}</td>
              <td className="space-x-1">
                <Btn tone="plain" busy={a.busy} onClick={submit(c.id, c.version)}>{t('Record submission', 'Enregistrer la soumission')}<span className="sr-only"> {c.claimNumber}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={responses(c.id)}>{t('Responses', 'Réponses')}<span className="sr-only"> {c.claimNumber}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={close(c.id, c.version, 'cancelled')}>{t('Cancel claim', 'Annuler le dossier')}<span className="sr-only"> {c.claimNumber}</span></Btn>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <ResultView value={shown} label={t('Insurer responses', 'Réponses de l’assureur')} />
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-3">
        <legend className="font-medium">{t('New claim', 'Nouveau dossier')}</legend>
        <Field label={t('Patient ID', 'ID du patient')} value={v.patientId ?? ''} onChange={set('patientId')} required />
        <Field label={t('Insurer name', 'Nom de l’assureur')} value={v.insurerName ?? ''} onChange={set('insurerName')} required />
        <Field label={t('Claim type', 'Type de dossier')} value={v.type ?? ''} onChange={set('type')} options={CLAIM_TYPES} />
        <Field label={t('Invoice ID (optional)', 'ID de facture (facultatif)')} value={v.invoiceId ?? ''} onChange={set('invoiceId')} />
        <Field label={t('Policy ID (optional)', 'ID de police (facultatif)')} value={v.policyId ?? ''} onChange={set('policyId')} />
        <span />
        <Field type="textarea" label={t('Diagnoses', 'Diagnostics')} value={v.diagnoses ?? ''} onChange={set('diagnoses')} required hint={t('One per line: code or code|system', 'Un par ligne : code ou code|système')} />
        <Field type="textarea" label={t('Items', 'Actes')} value={v.items ?? ''} onChange={set('items')} required hint={t('One per line: code|quantity|unit price XAF', 'Un par ligne : code|quantité|prix unitaire XAF')} />
        <div className="self-end"><Btn onClick={create} busy={a.busy}>{t('Save claim', 'Enregistrer le dossier')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};

export const CreditNotesPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('credit_notes', createCreditNotesApi);
  const notes = useList(api, async (x) => await x.list({ limit: 100 }));
  const [v, setV] = useState<Record<string, string>>({ kind: 'credit' });
  const [note, setNote] = useState('');
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));

  const create = async () => {
    const need = ['invoiceId', 'reason', 'debitCode', 'debitName', 'creditCode', 'creditName'].some((k) => !nonEmpty(v[k] ?? ''));
    const amount = num(v.amountXaf ?? '');
    if (need || (v.kind === 'credit' && (amount === undefined || !Number.isInteger(amount) || amount <= 0))) {
      a.setNotice(null); a.setError(t('Invoice, reason, both accounts and (for a credit) a whole XAF amount are required.', 'Facture, motif, les deux comptes et (pour un avoir) un montant XAF entier sont obligatoires.')); return;
    }
    const body: CreditNoteRequest = { invoiceId: v.invoiceId.trim(), kind: v.kind as CreditNoteRequest['kind'], amountXaf: v.kind === 'credit' ? amount : null, reason: v.reason.trim(),
      debitCode: v.debitCode.trim(), debitName: v.debitName.trim(), creditCode: v.creditCode.trim(), creditName: v.creditName.trim() };
    const out = await a.run(t('Credit note not saved', 'Avoir non enregistré'), body, (key) => api.create(body, key), t('Credit note proposed; a different person must approve it.', 'Avoir proposé ; une autre personne doit l’approuver.'));
    if (out) notes.reload();
  };
  const decide = (id: string, approve: boolean) => async () => {
    const out = await a.run(approve ? t('Credit note not approved', 'Avoir non approuvé') : t('Credit note not rejected', 'Avoir non rejeté'), { id, approve, note }, () => (approve ? api.approve(id, note) : api.reject(id, note)),
      approve ? t('Credit note approved.', 'Avoir approuvé.') : t('Credit note rejected.', 'Avoir rejeté.'));
    if (out) notes.reload();
  };

  return (
    <Shell testId="credit-notes-panel" language={language} title={t('Credit notes and voids (server)', 'Avoirs et annulations (serveur)')}
      hint={t('Maker-checker: the person who proposes a credit note cannot approve it. Amounts in whole XAF.', 'Double contrôle : la personne qui propose un avoir ne peut pas l’approuver. Montants en XAF entiers.')}>
      {notes.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load credit notes', 'Impossible de charger les avoirs')}: {notes.loadError}</div>}
      <table className="w-full text-left">
        <caption className="sr-only">{t('Credit notes', 'Avoirs')}</caption>
        <thead><tr><th scope="col">{t('Number', 'Numéro')}</th><th scope="col">{t('Invoice', 'Facture')}</th><th scope="col">{t('Kind', 'Type')}</th><th scope="col">XAF</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(notes.items ?? []).map((n) => (
            <tr key={n.id}>
              <td>{n.noteNumber}</td><td>{n.invoiceId}</td><td>{n.kind}</td><td>{n.amountXaf}</td><td>{n.status}</td>
              <td className="space-x-1">{n.status === 'draft' && <>
                <Btn tone="plain" busy={a.busy} onClick={decide(n.id, true)}>{t('Approve', 'Approuver')}<span className="sr-only"> {n.noteNumber}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={decide(n.id, false)}>{t('Reject', 'Rejeter')}<span className="sr-only"> {n.noteNumber}</span></Btn></>}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <Field label={t('Decision note (optional)', 'Note de décision (facultatif)')} value={note} onChange={setNote} />
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-3">
        <legend className="font-medium">{t('Propose a credit note', 'Proposer un avoir')}</legend>
        <Field label={t('Invoice ID', 'ID de facture')} value={v.invoiceId ?? ''} onChange={set('invoiceId')} required />
        <Field label={t('Kind', 'Type')} value={v.kind ?? ''} onChange={set('kind')} options={['credit', 'void']} />
        <Field type="number" label={t('Amount XAF (credit only)', 'Montant XAF (avoir seulement)')} value={v.amountXaf ?? ''} onChange={set('amountXaf')} />
        <Field label={t('Reason', 'Motif')} value={v.reason ?? ''} onChange={set('reason')} required />
        <Field label={t('Debit account code', 'Code du compte débité')} value={v.debitCode ?? ''} onChange={set('debitCode')} required />
        <Field label={t('Debit account name', 'Nom du compte débité')} value={v.debitName ?? ''} onChange={set('debitName')} required />
        <Field label={t('Credit account code', 'Code du compte crédité')} value={v.creditCode ?? ''} onChange={set('creditCode')} required />
        <Field label={t('Credit account name', 'Nom du compte crédité')} value={v.creditName ?? ''} onChange={set('creditName')} required />
        <div className="self-end"><Btn onClick={create} busy={a.busy}>{t('Propose credit note', 'Proposer l’avoir')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
