/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * General ledger (flag api.general_ledger; renders nothing and sends nothing when OFF): chart of accounts and maker-checker journal entries.
 * Creates carry an Idempotency-Key; approve/reject carry If-Match = the entry's entity tag ("<id>:<status>"). The person who proposed an entry
 * cannot decide it (server 409 SEPARATION_OF_DUTIES, shown as is). Amounts are whole XAF. Posted entries are append-only.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createLedgerApi, type GlAccountRequest, type GlEntry, type GlEntryRequest } from '../api/financeGovernanceApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, nonEmpty, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const TYPES: GlAccountRequest['accountType'][] = ['asset', 'liability', 'equity', 'revenue', 'expense'];

/** One line per row: `accountCode|debit|amount` or `accountCode|credit|amount`. */
export function parseGlLines(text: string): { lines: GlEntryRequest['lines']; bad?: number } {
  const lines: GlEntryRequest['lines'] = [];
  const rows = text.split('\n').map((l) => l.trim()).filter(Boolean);
  for (let i = 0; i < rows.length; i++) {
    const [accountCode, side, amt] = rows[i].split('|').map((s) => s.trim());
    const amount = Number(amt);
    if (!accountCode || (side !== 'debit' && side !== 'credit') || !Number.isInteger(amount) || amount <= 0) return { lines, bad: i + 1 };
    lines.push({ accountCode, side, amount });
  }
  return { lines };
}

export const GeneralLedgerPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('general_ledger', createLedgerApi);
  const accounts = useList(api, async (x) => (await x.listAccounts({ limit: 200 })).items);
  const entries = useList(api, async (x) => (await x.listEntries({ limit: 100 })).items);
  const [code, setCode] = useState(''); const [name, setName] = useState(''); const [type, setType] = useState('asset');
  const [date, setDate] = useState(''); const [desc, setDesc] = useState(''); const [lines, setLines] = useState('');
  const [note, setNote] = useState('');
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);

  const addAccount = async () => {
    if (!nonEmpty(code) || !nonEmpty(name)) { a.setNotice(null); a.setError(t('Account code and name are required.', 'Le code et le nom du compte sont obligatoires.')); return; }
    const body: GlAccountRequest = { code: code.trim(), name: name.trim(), accountType: type as GlAccountRequest['accountType'] };
    const out = await a.run(t('Account not saved', 'Compte non enregistré'), body, (key) => api.createAccount(body, key), t('Account added.', 'Compte ajouté.'));
    if (out) { setCode(''); setName(''); accounts.reload(); }
  };
  const propose = async () => {
    const p = parseGlLines(lines);
    if (!date || !nonEmpty(desc) || p.bad || p.lines.length < 2) {
      a.setNotice(null); a.setError(p.bad ? t(`Line ${p.bad} must be accountCode|debit or credit|whole amount.`, `La ligne ${p.bad} doit être codeCompte|debit ou credit|montant entier.`) : t('Date, description and at least two lines are required.', 'La date, la description et au moins deux lignes sont obligatoires.')); return;
    }
    const body: GlEntryRequest = { entryDate: date, description: desc.trim(), lines: p.lines };
    const out = await a.run(t('Entry not saved', 'Écriture non enregistrée'), body, (key) => api.createEntry(body, key), t('Entry proposed; a different person must approve it.', 'Écriture proposée ; une autre personne doit l’approuver.'));
    if (out) { setDesc(''); setLines(''); entries.reload(); }
  };
  const decide = (e: GlEntry, approve: boolean) => async () => {
    if (!approve && !nonEmpty(note)) { a.setNotice(null); a.setError(t('A rejection needs a reason.', 'Un rejet nécessite un motif.')); return; }
    const out = await a.run(approve ? t('Entry not approved', 'Écriture non approuvée') : t('Entry not rejected', 'Écriture non rejetée'), { id: e.id, approve, note }, () => (approve ? api.approveEntry(e, nonEmpty(note)) : api.rejectEntry(e, note.trim())),
      approve ? t('Entry posted.', 'Écriture comptabilisée.') : t('Entry rejected.', 'Écriture rejetée.'));
    if (out) entries.reload();
  };

  return (
    <Shell testId="general-ledger-panel" language={language} title={t('General ledger (server)', 'Grand livre (serveur)')}
      hint={t('Amounts in whole XAF. A proposed entry must balance and be approved by a different person.', 'Montants en XAF entiers. Une écriture proposée doit être équilibrée et approuvée par une autre personne.')}>
      {(accounts.loadError || entries.loadError) && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load the ledger', 'Impossible de charger le grand livre')}: {accounts.loadError ?? entries.loadError}</div>}
      <ul aria-label={t('Accounts', 'Comptes')}>{(accounts.items ?? []).map((x) => <li key={x.id}>{x.code} · {x.name} · {x.accountType}</li>)}</ul>
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label={t('Account code', 'Code du compte')} value={code} onChange={setCode} required />
        <Field label={t('Account name', 'Nom du compte')} value={name} onChange={setName} required />
        <Field label={t('Account type', 'Type de compte')} value={type} onChange={setType} options={TYPES} />
        <div className="self-end"><Btn onClick={addAccount} busy={a.busy}>{t('Add account', 'Ajouter le compte')}</Btn></div>
      </div>
      <table className="w-full text-left">
        <caption className="sr-only">{t('Journal entries', 'Écritures')}</caption>
        <thead><tr><th scope="col">{t('Date', 'Date')}</th><th scope="col">{t('Description', 'Description')}</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(entries.items ?? []).map((e) => (
            <tr key={e.id}>
              <td>{e.entryDate}</td><td>{e.description} ({e.lines.length} {t('lines', 'lignes')})</td><td>{e.status}</td>
              <td className="space-x-1">{e.status === 'draft' && <>
                <Btn tone="plain" busy={a.busy} onClick={decide(e, true)}>{t('Approve', 'Approuver')}<span className="sr-only"> {e.id}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={decide(e, false)}>{t('Reject', 'Rejeter')}<span className="sr-only"> {e.id}</span></Btn></>}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <Field label={t('Decision note (required to reject)', 'Note de décision (obligatoire pour rejeter)')} value={note} onChange={setNote} />
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-2">
        <legend className="font-medium">{t('Propose a journal entry', 'Proposer une écriture')}</legend>
        <Field type="date" label={t('Entry date', 'Date de l’écriture')} value={date} onChange={setDate} required />
        <Field label={t('Description', 'Description')} value={desc} onChange={setDesc} required />
        <Field type="textarea" label={t('Lines', 'Lignes')} value={lines} onChange={setLines} required hint={t('One per line: accountCode|debit or credit|amount', 'Une par ligne : codeCompte|debit ou credit|montant')} />
        <div className="self-end"><Btn onClick={propose} busy={a.busy}>{t('Propose entry', 'Proposer l’écriture')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
