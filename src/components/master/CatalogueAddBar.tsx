/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Adds items to the facility catalogue ONLY through the master catalogue picker:
 *  - pick a master item -> POST /catalogue-items/from-master (409 = "Already in your list");
 *  - "Not in list? Propose it" -> a small dialog creates the facility item from the free text and sends POST /master-proposal, so the
 *    item exists but is flagged pending review for the platform team.
 */
import React, { useId, useState } from 'react';
import { Button, FormField, controlCls } from '../ui';
import { newIdempotencyKey, toProblemInfo } from '../../api/apiCommon';
import type { WorkflowApi } from '../../api/workflowApi';
import { kindForMasterType, type MasterCatalogueApi, type MasterItemType } from '../../api/masterCatalogueApi';
import { mcT } from '../../i18n/masterCatalogue';
import { MasterItemPicker } from './MasterItemPicker';

/** A facility code derived from free text when the person leaves it empty (upper-case, letters/digits/dashes, max 24). */
export function codeFromName(name: string): string {
  const base = name.normalize('NFD').replace(/[̀-ͯ]/g, '').toUpperCase().replace(/[^A-Z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 20) || 'ITEM';
  return `${base}-${Math.random().toString(36).slice(2, 5).toUpperCase()}`;
}

export const CatalogueAddBar: React.FC<{
  master: MasterCatalogueApi;
  workflow: Pick<WorkflowApi, 'createCatalogueItem'>;
  type: MasterItemType;
  takenIds?: ReadonlySet<string>;
  language?: string;
  onChanged: (message: string) => void;
  onError: (message: string) => void;
}> = ({ master, workflow, type, takenIds, language = 'en', onChanged, onError }) => {
  const t = mcT(language);
  const titleId = useId();
  const [busy, setBusy] = useState(false);
  const [proposal, setProposal] = useState<{ name: string; code: string; note: string } | null>(null);

  const add = async (masterItemId: string) => {
    setBusy(true);
    try { await master.addFromMaster({ masterItemId }, newIdempotencyKey()); onChanged(t('Added.')); }
    catch (e) { const p = toProblemInfo(e); onError(p.kind === 'conflict' ? t('Already in your list') : p.message); }
    finally { setBusy(false); }
  };

  const sendProposal = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!proposal) return;
    if (!proposal.name.trim()) { onError(t('Name is required.')); return; }
    setBusy(true);
    try {
      const item = await workflow.createCatalogueItem({ kind: kindForMasterType(type), code: proposal.code.trim() || codeFromName(proposal.name), name: proposal.name.trim(), tariffCode: null }, newIdempotencyKey());
      await master.propose(item.id, proposal.note.trim() || undefined);
      setProposal(null); onChanged(t('Sent to the platform team for review.'));
    } catch (err) { onError(toProblemInfo(err).message); }
    finally { setBusy(false); }
  };

  return (
    <>
      <MasterItemPicker api={master} type={type} takenIds={takenIds} language={language} disabled={busy}
        onSelect={(c) => void add(c.item.id)} onPropose={(text) => setProposal({ name: text, code: '', note: '' })} />
      {proposal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4" role="presentation">
          <form role="dialog" aria-modal="true" aria-labelledby={titleId} onSubmit={sendProposal}
            onKeyDown={(e) => { if (e.key === 'Escape') setProposal(null); }}
            className="w-full max-w-md rounded-2xl bg-white p-5 space-y-4 shadow-xl" data-testid="propose-dialog">
            <h2 id={titleId} className="text-base font-semibold text-slate-900">{t('Proposal')}</h2>
            <FormField label={t('Name')} required>{(p) => <input {...p} autoFocus className={`${controlCls} h-10`} value={proposal.name} onChange={(e) => setProposal({ ...proposal, name: e.target.value })} />}</FormField>
            <FormField label={t('Facility code (optional)')}>{(p) => <input {...p} className={`${controlCls} h-10`} value={proposal.code} onChange={(e) => setProposal({ ...proposal, code: e.target.value })} />}</FormField>
            <FormField label={t('Note for the platform team (optional)')}>{(p) => <textarea {...p} rows={2} className={controlCls} value={proposal.note} onChange={(e) => setProposal({ ...proposal, note: e.target.value })} />}</FormField>
            <p className="text-xs text-slate-600">{t('Pending review')}: {t('Sent to the platform team for review.')}</p>
            <div className="flex justify-end gap-2">
              <Button tone="plain" onClick={() => setProposal(null)}>{t('Cancel')}</Button>
              <Button type="submit" busy={busy}>{t('Send proposal')}</Button>
            </div>
          </form>
        </div>
      )}
    </>
  );
};
