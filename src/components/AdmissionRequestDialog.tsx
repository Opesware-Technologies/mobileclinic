/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The doctor's admission order from the consultation or the ED board: reason (provisional diagnosis) and an optional ward
 * preference, sent to the ADMISSION queue (hospital_operations). The ward page lists the request and assigns a bed.
 * Developed by Opes Health Systems
 */
import React, { useRef, useState } from 'react';
import { BedDouble } from 'lucide-react';
import { Dialog, Button, FormField, controlCls } from './ui';
import { getApiRuntime } from '../api/apiRuntime';
import { useApiFlag } from '../api/apiFlags';
import { newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import { requestAdmission, type WardCategory } from '../api/admissionRequestsApi';

const WARDS: Array<{ value: WardCategory; en: string; fr: string }> = [
  { value: 'general', en: 'General ward', fr: 'Médecine générale' },
  { value: 'pediatric', en: 'Paediatrics', fr: 'Pédiatrie' },
  { value: 'maternity', en: 'Maternity', fr: 'Maternité' },
  { value: 'surgical', en: 'Surgery', fr: 'Chirurgie' },
  { value: 'icu', en: 'Intensive care', fr: 'Soins intensifs' },
];

export const AdmissionRequestDialog: React.FC<{
  patientId: string;
  patientName?: string;
  language: 'en' | 'fr';
  onClose: () => void;
  onRequested?: () => void;
}> = ({ patientId, patientName, language, onClose, onRequested }) => {
  const fr = language === 'fr';
  const t = (en: string, f: string) => (fr ? f : en);
  const opsOn = useApiFlag('hospital_operations');
  const [reason, setReason] = useState('');
  const [ward, setWard] = useState<WardCategory | ''>('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [touched, setTouched] = useState(false);
  const [done, setDone] = useState(false);
  // The same key on a retry of the same request, so a lost response never creates two requests.
  const key = useRef(newIdempotencyKey());
  const client = getApiRuntime()?.client;
  const available = opsOn && !!client;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setTouched(true);
    if (!reason.trim() || !client) return;
    setBusy(true);
    setError(null);
    try {
      await requestAdmission(client, { patientId, reason, wardPreference: ward || null }, key.current);
      setDone(true);
      onRequested?.();
    } catch (err) {
      setError(toProblemInfo(err).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog
      title={t('Request admission', 'Demander une hospitalisation')}
      subtitle={patientName}
      icon={BedDouble}
      onClose={onClose}
      closeLabel={t('Close', 'Fermer')}
      onSubmit={available && !done ? submit : undefined}
      testId="admission-request-dialog"
      footer={
        done ? (
          <Button onClick={onClose}>{t('Close', 'Fermer')}</Button>
        ) : (
          <>
            <Button tone="plain" onClick={onClose}>{t('Cancel', 'Annuler')}</Button>
            {available && <Button type="submit" busy={busy}>{t('Send to the ward', 'Envoyer au service')}</Button>}
          </>
        )
      }
    >
      {!available ? (
        <p className="text-sm text-slate-700">
          {t(
            'Admission requests need the hospital server with the hospital operations module switched on. Without it, admit the patient from Wards and admissions.',
            'Les demandes d’hospitalisation nécessitent le serveur avec le module des opérations hospitalières activé. Sinon, hospitalisez le patient depuis Services et hospitalisations.',
          )}
        </p>
      ) : done ? (
        <p role="status" className="text-sm text-emerald-800">
          {t('Request sent. The ward will assign a bed and admit the patient.', 'Demande envoyée. Le service attribuera un lit et hospitalisera le patient.')}
        </p>
      ) : (
        <div className="space-y-4">
          <FormField label={t('Reason for admission (provisional diagnosis)', 'Motif d’hospitalisation (diagnostic provisoire)')} required error={touched && !reason.trim() ? t('Enter the reason.', 'Saisissez le motif.') : null}>
            {(p) => <textarea {...p} className={controlCls} rows={3} value={reason} onChange={(e) => setReason(e.target.value)} />}
          </FormField>
          <FormField label={t('Preferred ward (optional)', 'Service souhaité (facultatif)')}>
            {(p) => (
              <select {...p} className={controlCls} value={ward} onChange={(e) => setWard(e.target.value as WardCategory | '')}>
                <option value="">{t('No preference', 'Aucune préférence')}</option>
                {WARDS.map((w) => <option key={w.value} value={w.value}>{fr ? w.fr : w.en}</option>)}
              </select>
            )}
          </FormField>
          <p className="text-xs text-slate-600">
            {t('Priority is not recorded by the server yet: tell the ward directly if the admission is urgent.', 'La priorité n’est pas encore enregistrée par le serveur : prévenez directement le service si l’hospitalisation est urgente.')}
          </p>
          {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
        </div>
      )}
    </Dialog>
  );
};
