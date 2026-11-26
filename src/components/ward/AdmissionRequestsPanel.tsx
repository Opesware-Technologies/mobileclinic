/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Admission requests on the ward page: the open ADMISSION worklist items (the doctors' admission orders from the consultation, the ED or the ward),
 * with "Assign bed and admit" for admin and clinician (POST /hospital-operations/worklist-items/{id}/bed-assignment admits through inpatient_acute and closes
 * the request). Shown only when both hospital_operations and the inpatient server module are on: a request has no device store, and a bed must be a server bed.
 * Also the bed-census notice of the bed controls (gate ON: admissions are refused until the facility census is signed and current).
 */
import React, { useEffect, useMemo, useState } from 'react';
import type { Bed, Ward } from '../../types/index';
import { useModuleApi } from '../../api/moduleSource';
import { createAdmissionRequestsApi, type WorkItem } from '../../api/admissionRequestsApi';
import { collectAll } from '../../api/apiCommon';
import { errorMessage, useIdempotencyKeys } from '../../api/dataSourceCommon';
import type { useInpatientSource } from '../../api/inpatientDataSource';
import { Badge, Button, FormField, Table, controlCls } from '../ui/index.tsx';
import { Panel } from '../ui/page.tsx';
import { Dialog } from '../ui/dialog.tsx';

type Src = ReturnType<typeof useInpatientSource>;
const fieldCls = `${controlCls} min-h-10`;

export function wardCategoryLabel(lang: string, c: string | undefined | null): string {
  const fr = lang === 'fr';
  const m: Record<string, [string, string]> = { general: ['General', 'Médecine générale'], pediatric: ['Paediatric', 'Pédiatrie'], maternity: ['Maternity', 'Maternité'], surgical: ['Surgical', 'Chirurgie'], icu: ['Intensive care', 'Soins intensifs'] };
  const v = c ? m[c] : undefined;
  return v ? (fr ? v[1] : v[0]) : (c ?? '');
}

export const AdmissionRequestsPanel: React.FC<{ src: Src; wards: Ward[]; beds: Bed[]; language: string; canAssign: boolean; onAdmitted: (msg: string) => void }> = ({ src, wards, beds, language, canAssign, onAdmitted }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const api = useModuleApi('hospital_operations', createAdmissionRequestsApi);
  const [items, setItems] = useState<WorkItem[] | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [assigning, setAssigning] = useState<WorkItem | null>(null);
  const enabled = !!api && src.mode === 'api';

  useEffect(() => {
    if (!enabled || !api) { setItems(null); return; }
    let live = true;
    collectAll((cursor) => api.listAdmissionRequests({ cursor, limit: 100 })).then(
      (l) => { if (live) { setItems(l.filter((x) => x.status === 'open')); setErr(null); } },
      (e) => { if (live) { setItems(null); setErr(errorMessage(e)); } },
    );
    return () => { live = false; };
  }, [enabled, api, tick, src.tick]);

  if (!enabled || !api) return null;
  const fmt = (iso?: string) => (iso ? new Date(iso).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '—');

  return (
    <Panel title={tr(`Admission requests (${items?.length ?? 0})`, `Demandes d’admission (${items?.length ?? 0})`)} data-testid="admission-requests">
      {err ? <p className="text-sm text-red-800">{tr('Could not load the admission requests', 'Impossible de charger les demandes d’admission')}: {err}</p>
        : items === null ? <p className="text-sm text-slate-500">{tr('Loading…', 'Chargement…')}</p>
          : items.length === 0 ? <p className="text-sm text-slate-500">{tr('No admission request is waiting for a bed.', 'Aucune demande d’admission n’attend de lit.')}</p>
            : (
              <Table label={tr('Admission requests', 'Demandes d’admission')}>
                <thead>
                  <tr>
                    <th scope="col">{tr('Patient', 'Patient')}</th>
                    <th scope="col">{tr('Reason', 'Motif')}</th>
                    <th scope="col">{tr('Preferred ward', 'Service souhaité')}</th>
                    <th scope="col">{tr('Requested', 'Demandée')}</th>
                    {canAssign && <th scope="col"><span className="sr-only">{tr('Actions', 'Actions')}</span></th>}
                  </tr>
                </thead>
                <tbody>
                  {items.map((it) => (
                    <tr key={it.id} data-testid={`admission-request-${it.id}`}>
                      <td className="font-medium text-slate-900">{it.patientName || it.patientId}{it.priority !== 'routine' && <> <Badge tone="danger">{it.priority}</Badge></>}</td>
                      <td className="min-w-40">{it.detail?.provisionalDiagnosis ?? '—'}</td>
                      <td>{it.detail?.wardCategory ? wardCategoryLabel(language, it.detail.wardCategory) : '—'}</td>
                      <td className="whitespace-nowrap tabular-nums">{fmt(it.createdAt)}</td>
                      {canAssign && (
                        <td className="text-right">
                          <Button size="sm" onClick={() => setAssigning(it)}>{tr('Assign bed and admit', 'Attribuer un lit et admettre')}<span className="sr-only"> {it.patientName}</span></Button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
      {assigning && (
        <AssignBedDialog api={api} item={assigning} wards={wards} beds={beds} language={language} onClose={() => setAssigning(null)}
          onDone={(m) => { setAssigning(null); setTick((x) => x + 1); src.reload(); onAdmitted(m); }} />
      )}
    </Panel>
  );
};

const AssignBedDialog: React.FC<{ api: ReturnType<typeof createAdmissionRequestsApi>; item: WorkItem; wards: Ward[]; beds: Bed[]; language: string; onClose: () => void; onDone: (msg: string) => void }> = ({ api, item, wards, beds, language, onClose, onDone }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const pref = item.detail?.wardCategory;
  const ordered = useMemo(() => [...wards].sort((a, b) => Number(b.category === pref) - Number(a.category === pref)), [wards, pref]);
  const [wardId, setWardId] = useState('');
  const [bedId, setBedId] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const keys = useIdempotencyKeys();
  const free = beds.filter((b) => b.wardId === wardId && b.status === 'available');
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bedId) { setErr(tr('Choose a ward and a free bed.', 'Choisissez un service et un lit libre.')); return; }
    setBusy(true); setErr(null);
    const input = { bedId, wardId: wardId || null };
    const fp = { item: item.id, ...input };
    try {
      await api.assignBed(item.id, input, keys.keyFor(fp));
      keys.done(fp);
      const label = beds.find((b) => b.id === bedId)?.label ?? bedId;
      onDone(tr(`Admitted ${item.patientName ?? ''} to bed ${label}. The admission request is closed.`, `${item.patientName ?? ''} admis(e) au lit ${label}. La demande d’admission est close.`));
    } catch (x) { setErr(`${tr('Admission failed', 'Échec de l’admission')}: ${errorMessage(x)}`); } finally { setBusy(false); }
  };
  return (
    <Dialog title={tr('Assign a bed', 'Attribuer un lit')} subtitle={`${item.patientName ?? item.patientId} · ${item.detail?.provisionalDiagnosis ?? ''}`} onClose={onClose} closeLabel={tr('Close', 'Fermer')} testId="assign-bed-dialog">
      <form noValidate onSubmit={submit} className="space-y-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <FormField label={tr('Ward', 'Service')} required hint={pref ? `${tr('Requested', 'Demandé')}: ${wardCategoryLabel(language, pref)}` : undefined}>
            {(p) => (
              <select {...p} value={wardId} onChange={(e) => { setWardId(e.target.value); setBedId(''); }} className={fieldCls}>
                <option value="">{tr('Choose a ward', 'Choisir un service')}</option>
                {ordered.map((w) => <option key={w.id} value={w.id}>{w.name} ({wardCategoryLabel(language, w.category)})</option>)}
              </select>
            )}
          </FormField>
          <FormField label={tr('Bed', 'Lit')} required>
            {(p) => (
              <select {...p} value={bedId} onChange={(e) => setBedId(e.target.value)} className={fieldCls} disabled={!wardId}>
                <option value="">{!wardId ? tr('Choose the ward first', 'Choisissez d’abord le service') : free.length ? tr('Choose a free bed', 'Choisir un lit libre') : tr('No free bed in this ward', 'Aucun lit libre dans ce service')}</option>
                {free.map((b) => <option key={b.id} value={b.id}>{b.label}</option>)}
              </select>
            )}
          </FormField>
        </div>
        {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
        <div className="flex flex-wrap justify-end gap-2">
          <Button tone="plain" onClick={onClose}>{tr('Cancel', 'Annuler')}</Button>
          <Button type="submit" busy={busy}>{tr('Admit to this bed', 'Admettre dans ce lit')}</Button>
        </div>
      </form>
    </Dialog>
  );
};

/** Bed controls ON and the facility census is not signed or no longer current: admissions are refused until someone signs it off. */
export const CensusNotice: React.FC<{ src: Src; language: string; canSign: boolean; onSigned: (msg: string) => void }> = ({ src, language, canSign, onSigned }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [ref, setRef] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const c = src.census;
  if (src.bedControls !== 'on' || !c || (c.signed && c.current)) return null;
  const sign = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ref.trim()) { setErr(tr('Enter where the signed paper census is filed.', 'Indiquez où est classé le recensement papier signé.')); return; }
    setBusy(true); setErr(null);
    try { await src.signCensus(ref.trim()); setRef(''); onSigned(tr('Bed census signed off. Admissions are open.', 'Recensement des lits validé. Les admissions sont ouvertes.')); } catch (x) { setErr(errorMessage(x)); } finally { setBusy(false); }
  };
  return (
    <div className="rounded-xl border border-amber-300 bg-amber-50 px-4 py-3 text-sm text-amber-900 space-y-2" data-testid="census-notice">
      <p className="font-semibold">{c.signed ? tr('The bed census changed since it was signed: admissions are refused until it is signed again.', 'Le recensement des lits a changé depuis sa signature : les admissions sont refusées jusqu’à une nouvelle signature.')
        : tr('The bed census is not signed: admissions are refused until it is signed off.', 'Le recensement des lits n’est pas signé : les admissions sont refusées jusqu’à sa validation.')}</p>
      {c.problems.length > 0 && <ul className="list-disc pl-5">{c.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
      {canSign && (
        <form noValidate onSubmit={sign} className="flex flex-wrap items-end gap-2">
          <div className="flex-1 min-w-56">
            <FormField label={tr('Signed census reference', 'Référence du recensement signé')} hint={tr('Where the signed paper census is filed.', 'Où est classé le recensement papier signé.')}>
              {(p) => <input {...p} value={ref} onChange={(e) => setRef(e.target.value)} maxLength={300} className={fieldCls} />}
            </FormField>
          </div>
          <Button type="submit" busy={busy}>{tr('Sign off the census', 'Valider le recensement')}</Button>
        </form>
      )}
      {err && <p className="text-red-800">{tr('Census not signed', 'Recensement non validé')}: {err}</p>}
    </div>
  );
};
