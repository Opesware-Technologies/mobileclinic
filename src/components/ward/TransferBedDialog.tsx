/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Bed transfer (POST /inpatient-acute/admissions/{id}/transfer, clinician or nurse): the SAME admission moves to another available bed;
 * the old bed goes to cleaning. Server only (no device store for transfers); the server's refusal (gate off, bed taken, stale version) is shown.
 */
import React, { useEffect, useMemo, useState } from 'react';
import type { Bed, InpatientAdmission, Ward } from '../../types/index';
import type { BedTransfer } from '../../api/inpatientApi';
import type { useInpatientSource } from '../../api/inpatientDataSource';
import { errorMessage } from '../../api/dataSourceCommon';
import { Button, FormField, controlCls } from '../ui/index.tsx';
import { Dialog } from '../ui/dialog.tsx';
import { NeedsServer } from './NursingFormsPanels';

type Src = ReturnType<typeof useInpatientSource>;
const fieldCls = `${controlCls} min-h-10`;

export const TransferBedDialog: React.FC<{
  src: Src; admission: InpatientAdmission; wards: Ward[]; beds: Bed[]; language: string; onClose: () => void; onDone: (msg: string) => void;
}> = ({ src, admission, wards, beds, language, onClose, onDone }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [wardId, setWardId] = useState(admission.wardId);
  const free = useMemo(() => beds.filter((b) => b.wardId === wardId && b.status === 'available' && b.id !== admission.bedId), [beds, wardId, admission.bedId]);
  const [bedId, setBedId] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [history, setHistory] = useState<BedTransfer[] | null>(null);
  useEffect(() => { setBedId(''); }, [wardId]);
  useEffect(() => {
    if (src.mode !== 'api' || !src.api) return;
    let live = true;
    src.api.listTransfers(admission.id).then((l) => { if (live) setHistory(l.items ?? []); }, () => { if (live) setHistory(null); });
    return () => { live = false; };
  }, [src.mode, src.api, admission.id]);
  const bedLabel = (id: string) => beds.find((b) => b.id === id)?.label ?? id;
  const wardName = (id: string) => wards.find((w) => w.id === id)?.name ?? id;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bedId) { setErr(tr('Choose the new bed.', 'Choisissez le nouveau lit.')); return; }
    if (!reason.trim()) { setErr(tr('Give the reason for the transfer.', 'Indiquez le motif du transfert.')); return; }
    setBusy(true); setErr(null);
    try {
      await src.transfer(admission.id, bedId, reason.trim());
      onDone(tr(`${admission.patientName} moved to bed ${bedLabel(bedId)}. The old bed is marked for cleaning.`, `${admission.patientName} transféré(e) au lit ${bedLabel(bedId)}. L’ancien lit est à nettoyer.`));
    } catch (x) {
      setErr(`${tr('Transfer failed', 'Échec du transfert')}: ${errorMessage(x)}`);
    } finally { setBusy(false); }
  };

  return (
    <Dialog title={tr('Transfer bed', 'Changer de lit')} subtitle={`${admission.patientName} · ${wardName(admission.wardId)} · ${tr('Bed', 'Lit')} ${bedLabel(admission.bedId)}`} onClose={onClose} closeLabel={tr('Close', 'Fermer')} testId="transfer-dialog">
      {src.mode !== 'api' ? (
        <NeedsServer language={language} what={tr('Bed transfer', 'Changement de lit')} />
      ) : (
        <form noValidate onSubmit={submit} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <FormField label={tr('Ward', 'Service')} required>
              {(p) => (
                <select {...p} value={wardId} onChange={(e) => setWardId(e.target.value)} className={fieldCls}>
                  {wards.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={tr('New bed', 'Nouveau lit')} required>
              {(p) => (
                <select {...p} value={bedId} onChange={(e) => setBedId(e.target.value)} className={fieldCls}>
                  <option value="">{free.length ? tr('Choose a free bed', 'Choisir un lit libre') : tr('No free bed in this ward', 'Aucun lit libre dans ce service')}</option>
                  {free.map((b) => <option key={b.id} value={b.id}>{b.label}</option>)}
                </select>
              )}
            </FormField>
          </div>
          <FormField label={tr('Reason', 'Motif')} required>
            {(p) => <input {...p} type="text" value={reason} onChange={(e) => setReason(e.target.value)} placeholder={tr('For example: isolation, closer to the nursing station', 'Par exemple : isolement, plus près du poste infirmier')} className={fieldCls} />}
          </FormField>
          {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
          {history && history.length > 0 && (
            <div className="text-sm text-slate-700">
              <p className="font-medium">{tr('Previous transfers', 'Transferts précédents')}</p>
              <ul className="list-disc pl-5">
                {history.map((h) => <li key={h.id}>{new Date(h.transferredAt).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB')}: {bedLabel(h.fromBedId)} → {bedLabel(h.toBedId)} ({h.reason})</li>)}
              </ul>
            </div>
          )}
          <div className="flex flex-wrap justify-end gap-2">
            <Button tone="plain" onClick={onClose}>{tr('Cancel', 'Annuler')}</Button>
            <Button type="submit" busy={busy}>{tr('Confirm transfer', 'Confirmer le transfert')}</Button>
          </div>
        </form>
      )}
    </Dialog>
  );
};
