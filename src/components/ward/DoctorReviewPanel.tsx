/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor's review on the ward: a SOAP progress note (subjective, objective, assessment, plan; at least one section) saved as a draft and signed by its
 * author (POST /outpatient-clinical/progress-notes, /progress-notes/{id}/sign; clinician only), and the patient's notes since admission
 * (GET /patients/{patientId}/progress-notes; clinician or nurse). Flag api.mobile_practitioner; there is no device store, so device-only mode says so.
 * CLINICAL-RISK: nothing is pre-filled; a signed note is final; the server's refusal is shown.
 */
import React, { useCallback, useEffect, useState } from 'react';
import type { InpatientAdmission } from '../../types/index';
import { useModuleApi } from '../../api/moduleSource';
import { createProgressNotesApi, progressNoteBody, type ProgressNote } from '../../api/progressNotesApi';
import { errorMessage, useIdempotencyKeys } from '../../api/dataSourceCommon';
import { Badge, Button, EmptyState, FormField, controlCls } from '../ui/index.tsx';
import { savingLabel } from '../../hooks';

type Soap = { subjective: string; objective: string; assessment: string; plan: string };
const EMPTY: Soap = { subjective: '', objective: '', assessment: '', plan: '' };

export const DoctorReviewPanel: React.FC<{ admission: InpatientAdmission; language: string; canWrite: boolean; onDirtyChange?: (dirty: boolean) => void }> = ({ admission, language, canWrite, onDirtyChange }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const api = useModuleApi('mobile_practitioner', createProgressNotesApi);
  const keys = useIdempotencyKeys();
  const [soap, setSoap] = useState<Soap>(EMPTY);
  const [notes, setNotes] = useState<ProgressNote[] | null>(null);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [busy, setBusy] = useState<'draft' | 'sign' | string | null>(null);
  const [tick, setTick] = useState(0);
  const dirty = Object.values(soap).some((v) => v.trim() !== '');
  useEffect(() => { onDirtyChange?.(dirty); }, [dirty, onDirtyChange]);

  useEffect(() => {
    if (!api) return;
    let live = true;
    api.listProgressNotes(admission.patientId).then(
      (l) => { if (live) { setNotes(l.items ?? []); setLoadErr(null); } },
      (e) => { if (live) { setNotes(null); setLoadErr(errorMessage(e)); } },
    );
    return () => { live = false; };
  }, [api, admission.patientId, tick]);

  const sign = useCallback(async (n: ProgressNote) => {
    if (!api) return;
    setBusy(n.id); setErr(null); setMsg(null);
    try {
      await api.signProgressNote(n.id, n.version);
      setMsg(tr('Note signed.', 'Note signée.'));
      setTick((x) => x + 1);
    } catch (e) { setErr(`${tr('Note not signed', 'Note non signée')}: ${errorMessage(e)}`); } finally { setBusy(null); }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, language]);

  if (!api) {
    return (
      <EmptyState
        title={tr('Doctor’s review: needs the server', 'Visite médicale : nécessite le serveur')}
        body={tr('Progress notes are saved on the server only (practitioner module). Nothing is saved on this device; use the nursing round or the consultation instead.',
          'Les notes d’évolution sont enregistrées uniquement sur le serveur (module praticien). Rien n’est enregistré sur cet appareil ; utilisez le tour infirmier ou la consultation.')}
      />
    );
  }

  const save = async (andSign: boolean) => {
    const body = progressNoteBody(admission.patientId, 'ward_round', soap);
    if (!body) { setErr(tr('Write at least one section (subjective, objective, assessment or plan).', 'Rédigez au moins une rubrique (subjectif, objectif, évaluation ou plan).')); return; }
    setBusy(andSign ? 'sign' : 'draft'); setErr(null); setMsg(null);
    try {
      const note = await api.writeProgressNote(body, keys.keyFor(body));
      keys.done(body);
      setSoap(EMPTY);
      if (andSign) {
        try { await api.signProgressNote(note.id, note.version); setMsg(tr('Review saved and signed.', 'Visite enregistrée et signée.')); } catch (e) {
          setErr(`${tr('The note was saved as a draft but not signed', 'La note est enregistrée en brouillon mais pas signée')}: ${errorMessage(e)}`);
        }
      } else setMsg(tr('Review saved as a draft. Sign it when it is final.', 'Visite enregistrée en brouillon. Signez-la quand elle est définitive.'));
      setTick((x) => x + 1);
    } catch (e) { setErr(`${tr('Review not saved', 'Visite non enregistrée')}: ${errorMessage(e)}`); } finally { setBusy(null); }
  };

  const since = admission.admittedAt ? new Date(admission.admittedAt).getTime() : 0;
  const shown = (notes ?? []).filter((n) => !since || new Date(n.createdAt).getTime() >= since - 60_000);
  const fields: Array<{ key: keyof Soap; label: string; hint: string }> = [
    { key: 'subjective', label: tr('Subjective', 'Subjectif'), hint: tr('What the patient reports since the last review.', 'Ce que rapporte le patient depuis la dernière visite.') },
    { key: 'objective', label: tr('Objective', 'Objectif'), hint: tr('Examination, observations, results.', 'Examen, surveillance, résultats.') },
    { key: 'assessment', label: tr('Assessment', 'Évaluation'), hint: tr('Your clinical judgement and the working diagnosis.', 'Votre jugement clinique et le diagnostic retenu.') },
    { key: 'plan', label: tr('Plan', 'Plan'), hint: tr('Treatment, tests, monitoring, discharge plan.', 'Traitement, examens, surveillance, projet de sortie.') },
  ];
  const fmt = (iso?: string | null) => (iso ? new Date(iso).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '');

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6" data-testid="doctor-review">
      <div className="space-y-4 min-w-0">
        {canWrite ? (
          <>
            {fields.map((f) => (
              <FormField key={f.key} label={f.label} hint={f.hint}>
                {(p) => <textarea {...p} rows={f.key === 'plan' || f.key === 'assessment' ? 3 : 2} value={soap[f.key]} onChange={(e) => { const v = e.target.value; setSoap((s) => ({ ...s, [f.key]: v })); }} className={controlCls} />}
              </FormField>
            ))}
            <div className="flex flex-wrap justify-end gap-2">
              <Button tone="plain" busy={busy === 'draft'} onClick={() => save(false)}>{busy === 'draft' ? savingLabel(language) : tr('Save draft', 'Enregistrer le brouillon')}</Button>
              <Button busy={busy === 'sign'} onClick={() => save(true)}>{busy === 'sign' ? savingLabel(language) : tr('Save and sign', 'Enregistrer et signer')}</Button>
            </div>
          </>
        ) : (
          <p className="text-sm text-slate-600">{tr('Only doctors write and sign progress notes. You can read them here.', 'Seuls les médecins rédigent et signent les notes d’évolution. Vous pouvez les lire ici.')}</p>
        )}
        {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
        {msg && <p role="status" className="text-sm text-emerald-800">{msg}</p>}
      </div>
      <div className="space-y-3 min-w-0 lg:border-l lg:border-slate-200/70 lg:pl-6">
        <h3 className="text-sm font-semibold text-slate-900">{tr(`Progress notes since admission (${shown.length})`, `Notes d’évolution depuis l’admission (${shown.length})`)}</h3>
        {loadErr ? <p className="text-sm text-red-800">{tr('Could not load the progress notes', 'Impossible de charger les notes d’évolution')}: {loadErr}</p>
          : notes === null ? <p className="text-sm text-slate-500">{tr('Loading…', 'Chargement…')}</p>
            : shown.length === 0 ? <p className="text-sm text-slate-500">{tr('No doctor’s review recorded yet.', 'Aucune visite médicale enregistrée.')}</p>
              : (
                <ul className="divide-y divide-slate-200/70">
                  {shown.map((n) => (
                    <li key={n.id} className="py-3 first:pt-0 space-y-1 text-sm" data-testid={`progress-note-${n.id}`}>
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-medium text-slate-900">{n.author}</span>
                        <span className="flex items-center gap-2">
                          <span className="text-xs text-slate-500 tabular-nums">{fmt(n.createdAt)}</span>
                          <Badge tone={n.status === 'signed' ? 'ok' : 'warn'}>{n.status === 'signed' ? tr('Signed', 'Signée') : tr('Draft', 'Brouillon')}</Badge>
                        </span>
                      </div>
                      {n.subjective && <p><span className="font-medium">S:</span> {n.subjective}</p>}
                      {n.objective && <p><span className="font-medium">O:</span> {n.objective}</p>}
                      {n.assessment && <p><span className="font-medium">A:</span> {n.assessment}</p>}
                      {n.plan && <p><span className="font-medium">P:</span> {n.plan}</p>}
                      {n.status === 'signed' && n.signedAt && <p className="text-xs text-slate-500">{tr('Signed', 'Signée le')} {fmt(n.signedAt)}</p>}
                      {n.status === 'draft' && canWrite && (
                        <Button size="sm" tone="plain" busy={busy === n.id} onClick={() => sign(n)}>{tr('Sign this note', 'Signer cette note')}</Button>
                      )}
                    </li>
                  ))}
                </ul>
              )}
      </div>
    </div>
  );
};
