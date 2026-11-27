/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Signed structured discharge (POST /inpatient-acute/admissions/{id}/structured-discharge, clinician only), used when the clinic's bed controls are ON
 * (the server then refuses the plain discharge). Every section is required by the server; nothing is pre-filled: the clinician writes "none" when there is
 * nothing to record. Also the read-only discharge summary (GET /admissions/{id}/discharge-summary).
 * CLINICAL-RISK: the summary is signed by the signed-in clinician; the server's refusal is shown, never bypassed.
 */
import React, { useEffect, useState } from 'react';
import type { InpatientAdmission } from '../../types/index';
import type { DischargeSummary, StructuredDischargeRequest } from '../../api/inpatientApi';
import type { useInpatientSource } from '../../api/inpatientDataSource';
import { errorMessage } from '../../api/dataSourceCommon';
import { Button, FormField, controlCls } from '../ui/index.tsx';
import { Dialog } from '../ui/dialog.tsx';
import { useFieldErrors, useUnsavedChanges, requiredMsg, savingLabel } from '../../hooks';

type Src = ReturnType<typeof useInpatientSource>;
type Section = Exclude<keyof StructuredDischargeRequest, 'signed'>;
export const DISCHARGE_SECTIONS: readonly Section[] = ['diagnosis', 'course', 'procedures', 'medicationReconciliation', 'condition', 'followUp', 'referrals', 'alerts'];

export function sectionLabel(lang: string, s: Section): { label: string; hint: string } {
  const fr = lang === 'fr';
  switch (s) {
    case 'diagnosis': return fr ? { label: 'Diagnostic de sortie', hint: 'Diagnostic principal et secondaires.' } : { label: 'Discharge diagnosis', hint: 'Main and secondary diagnoses.' };
    case 'course': return fr ? { label: 'Évolution pendant le séjour', hint: 'Prise en charge, évolution, résultats importants.' } : { label: 'Hospital course', hint: 'Treatment, progress, key results.' };
    case 'procedures': return fr ? { label: 'Actes réalisés', hint: 'Écrivez « aucun » s’il n’y en a pas.' } : { label: 'Procedures', hint: 'Write "none" if there were none.' };
    case 'medicationReconciliation': return fr ? { label: 'Conciliation médicamenteuse', hint: 'Traitements à poursuivre, arrêtés, modifiés et nouveaux.' } : { label: 'Medication reconciliation', hint: 'Medicines to continue, stopped, changed and new.' };
    case 'condition': return fr ? { label: 'État à la sortie', hint: 'Tel que vous le constatez.' } : { label: 'Condition at discharge', hint: 'As you find the patient.' };
    case 'followUp': return fr ? { label: 'Suivi', hint: 'Rendez-vous, examens à refaire. « aucun » si rien.' } : { label: 'Follow-up', hint: 'Appointments, tests to repeat. "none" if nothing.' };
    case 'referrals': return fr ? { label: 'Orientations', hint: '« aucune » s’il n’y en a pas.' } : { label: 'Referrals', hint: '"none" if there are none.' };
    case 'alerts': return fr ? { label: 'Alertes', hint: 'Allergies, signes d’alarme à surveiller. « aucune » si rien.' } : { label: 'Alerts', hint: 'Allergies, warning signs to watch. "none" if nothing.' };
  }
}

const empty = (): Record<Section, string> => ({ diagnosis: '', course: '', procedures: '', medicationReconciliation: '', condition: '', followUp: '', referrals: '', alerts: '' });

export const StructuredDischargeDialog: React.FC<{
  src: Src; admission: InpatientAdmission; bedLabel: string; language: string; signerName: string; notice?: string | null;
  onClose: () => void; onDone: (msg: string) => void;
}> = ({ src, admission, bedLabel, language, signerName, notice, onClose, onDone }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [f, setF] = useState<Record<Section, string>>(empty);
  const [signed, setSigned] = useState(false);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const fe = useFieldErrors();
  const dirty = DISCHARGE_SECTIONS.some((k) => f[k].trim() !== '');
  const guard = useUnsavedChanges(dirty, { language });
  const close = () => { if (!dirty || guard.confirmDiscard()) onClose(); };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    const errors: Record<string, string | null> = {};
    for (const k of DISCHARGE_SECTIONS) errors[k] = f[k].trim() ? (f[k].length > 10000 ? tr('10,000 characters at most.', '10 000 caractères au maximum.') : null) : requiredMsg(language);
    errors.signed = signed ? null : tr('Tick to sign the discharge summary.', 'Cochez pour signer le résumé de sortie.');
    if (!fe.validate(errors)) return;
    setBusy(true); setErr(null);
    try {
      const body = Object.fromEntries(DISCHARGE_SECTIONS.map((k) => [k, f[k].trim()])) as Omit<StructuredDischargeRequest, 'signed'>;
      await src.structuredDischarge(admission.id, body);
      onDone(tr(`Discharged ${admission.patientName} with a signed discharge summary. The bed is now marked for cleaning. No invoice was generated: create it in Billing.`,
        `Sortie de ${admission.patientName} avec un résumé de sortie signé. Le lit est à nettoyer. Aucune facture n'a été créée : créez-la dans Facturation.`));
    } catch (x) {
      setErr(`${tr('Discharge failed', 'Échec de la sortie')}: ${errorMessage(x)}`);
    } finally { setBusy(false); }
  };

  return (
    <Dialog wide title={tr('Discharge with a signed summary', 'Sortie avec résumé signé')} subtitle={`${admission.patientName} · ${tr('Bed', 'Lit')} ${bedLabel} · ${admission.provisionalDiagnosis}`}
      onClose={close} closeLabel={tr('Close', 'Fermer')} testId="structured-discharge-dialog">
      <form noValidate onSubmit={submit} className="space-y-4">
        <p className="text-sm text-slate-700">
          {notice ?? tr('This clinic uses bed controls: a patient leaves with a signed, structured discharge summary. Every section is required; write "none" when there is nothing to record.',
            'Cette clinique utilise le contrôle des lits : le patient sort avec un résumé structuré et signé. Chaque rubrique est obligatoire ; écrivez « aucun » quand il n’y a rien à noter.')}
        </p>
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {DISCHARGE_SECTIONS.map((k) => {
            const l = sectionLabel(language, k);
            return (
              <FormField key={k} label={l.label} hint={l.hint} required>
                {(p) => (
                  <>
                    <textarea {...p} {...fe.fieldProps(k)} rows={k === 'course' || k === 'medicationReconciliation' ? 4 : 2} value={f[k]}
                      onChange={(e) => { const val = e.target.value; setF((o) => ({ ...o, [k]: val })); fe.clearField(k); }} className={controlCls} />
                    <fe.ErrorFor name={k} />
                  </>
                )}
              </FormField>
            );
          })}
        </div>
        <label className="flex items-start gap-2 text-sm text-slate-800">
          <input type="checkbox" checked={signed} onChange={(e) => { setSigned(e.target.checked); fe.clearField('signed'); }} {...fe.fieldProps('signed')} className="mt-0.5 w-4 h-4 accent-teal-700" />
          <span>{tr(`I, ${signerName || 'the signed-in clinician'}, sign this discharge summary.`, `Je, ${signerName || 'le clinicien connecté'}, signe ce résumé de sortie.`)}</span>
        </label>
        <fe.ErrorFor name="signed" />
        {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
        <div className="flex flex-wrap justify-end gap-2">
          <Button tone="plain" onClick={close}>{tr('Cancel', 'Annuler')}</Button>
          <Button type="submit" busy={busy}>{busy ? savingLabel(language) : tr('Sign and discharge', 'Signer et faire sortir')}</Button>
        </div>
      </form>
    </Dialog>
  );
};

/** Read-only signed discharge summary (bed controls ON). */
export const DischargeSummaryDialog: React.FC<{ src: Src; admission: InpatientAdmission; language: string; onClose: () => void }> = ({ src, admission, language, onClose }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [sum, setSum] = useState<DischargeSummary | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    src.loadDischargeSummary(admission.id).then((s) => { if (live) setSum(s); }, (e) => { if (live) setErr(errorMessage(e)); });
    return () => { live = false; };
  }, [src.loadDischargeSummary, admission.id]);
  return (
    <Dialog wide title={tr('Discharge summary', 'Résumé de sortie')} subtitle={admission.patientName} onClose={onClose} closeLabel={tr('Close', 'Fermer')} testId="discharge-summary-dialog" printable>
      {err ? <p role="alert" className="text-sm text-red-800">{tr('Could not load the discharge summary', 'Impossible de charger le résumé de sortie')}: {err}</p>
        : !sum ? <p role="status" className="text-sm text-slate-600">{tr('Loading…', 'Chargement…')}</p>
          : (
            <dl className="space-y-3 text-sm">
              {DISCHARGE_SECTIONS.map((k) => (
                <div key={k}>
                  <dt className="font-semibold text-slate-900">{sectionLabel(language, k).label}</dt>
                  <dd className="text-slate-800 whitespace-pre-line">{sum[k]}</dd>
                </div>
              ))}
              <p className="text-xs text-slate-600">{tr('Signed by', 'Signé par')} {sum.signedBy}, {new Date(sum.signedAt).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB')}</p>
            </dl>
          )}
    </Dialog>
  );
};
