/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Operating theatre board actions (clinician only, as the server allows): book a case, move it one step on the server's flow (with a
 * warning when a WHO checklist phase is not recorded), record where the patient went (ward | home) and cancel a booking. Every dialog shows
 * the server's refusal in plain words; nothing is saved on the device. Developed by Opes Health Systems
 */
import React, { useState } from 'react';
import { ArrowRight, Ban, CalendarPlus, LogOut } from 'lucide-react';
import type { ClinicalRow } from '../../api/clinicalApi';
import { THEATRE_OUTCOMES, type TheatreApi } from '../../api/theatreApi';
import { ClinicalPatientPicker, type PickedPatient } from '../ClinicalPatientPicker';
import { Button, Dialog, FormField, controlCls } from '../ui/index.tsx';
import { boardT, tr, useBoardAction, type Lang, type SignedInUser } from '../ed/boardShared';

export const THEATRE_STEP_LABEL: Record<string, { en: string; fr: string }> = {
  booked: { en: 'Booked', fr: 'Programmé' },
  pre_op: { en: 'Pre-op', fr: 'Préopératoire' },
  safety_checklist: { en: 'Safety checklist', fr: 'Check-list de sécurité' },
  operation: { en: 'Operation', fr: 'Intervention' },
  pacu: { en: 'Recovery (PACU)', fr: 'Salle de réveil' },
  transferred: { en: 'Transferred', fr: 'Transféré' },
};
export const THEATRE_OUTCOME_LABEL: Record<string, { en: string; fr: string }> = {
  ward: { en: 'To the ward', fr: 'Vers le service' },
  home: { en: 'Home (day surgery)', fr: 'Domicile (ambulatoire)' },
};
export const stepLabel = (code: string, fr: boolean) => {
  const m = THEATRE_STEP_LABEL[code];
  return m ? (fr ? m.fr : m.en) : code.replace(/_/g, ' ');
};
export const outcomeLabel = (code: string, fr: boolean) => {
  const m = THEATRE_OUTCOME_LABEL[code];
  return m ? (fr ? m.fr : m.en) : code.replace(/_/g, ' ');
};

interface Checklist { signIn: boolean | null; timeOut: boolean | null; signOut: boolean | null }

const ErrorBox: React.FC<{ error: string | null }> = ({ error }) =>
  error ? <div role="alert" className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-900 text-sm">{error}</div> : null;

const Footer: React.FC<{ language: Lang; busy: boolean; onClose: () => void; submit: string; disabled?: boolean; testId?: string; onSubmit?: () => void; danger?: boolean }> = ({ language, busy, onClose, submit, disabled, testId, onSubmit, danger }) => (
  <>
    <Button tone="plain" onClick={onClose} disabled={busy}>{tr(language, 'Cancel', 'Annuler')}</Button>
    <Button type={onSubmit ? 'button' : 'submit'} onClick={onSubmit} tone={danger ? 'danger' : 'primary'} busy={busy} disabled={disabled} data-testid={testId}>{submit}</Button>
  </>
);

interface Common { language: Lang; api: TheatreApi; onClose: () => void; onSaved: () => void; onStale?: () => void }

// ---------- book ----------

export const BookCaseDialog: React.FC<Common & { me: SignedInUser | null; rooms: string[]; onBooked?: (scheduledAt: string) => void }> = ({
  language, api, onClose, onSaved, onStale, me, rooms, onBooked,
}) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [procedure, setProcedure] = useState('');
  const [surgeon, setSurgeon] = useState(me?.name ?? '');
  const [anaesthetist, setAnaesthetist] = useState('');
  const [room, setRoom] = useState('');
  // Planned start: typed by the user (no time is suggested).
  const [when, setWhen] = useState('');
  const [notes, setNotes] = useState('');
  const [tried, setTried] = useState(false);
  const act = useBoardAction(language, onSaved, onStale);
  const whenIso = when && !Number.isNaN(Date.parse(when)) ? new Date(when).toISOString() : null;
  const missing = !patient || !procedure.trim() || !surgeon.trim() || !room.trim() || !whenIso;

  // Not a form submit: the patient picker holds its own search form (nested forms would submit this dialog too).
  const submit = () => {
    setTried(true);
    if (missing) return;
    const surgeonRef = me && surgeon.trim() === me.name ? me : { name: surgeon.trim() };
    void act.run((key) => api.book({
      patientId: patient!.id, patientName: patient!.fullName, procedure, surgeon: surgeonRef, anaesthetist, room, scheduledAt: whenIso!, notes,
    }, key)).then((r) => { if (r) onBooked?.(whenIso!); });
  };
  const req = (ok: boolean, en: string, fr: string) => (tried && !ok ? L(en, fr) : null);

  return (
    <Dialog title={L('Book a theatre case', 'Programmer une intervention')} icon={CalendarPlus} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="lg" testId="ot-book"
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Book the case', 'Programmer')} testId="ot-book-save" onSubmit={submit} />}>
      <ClinicalPatientPicker idPrefix="ot-book-patient" label={L('Patient', 'Patient')} value={patient} onChange={setPatient} t={boardT(language)} />
      {tried && !patient && <p className="text-xs text-red-700">{L('Choose the patient.', 'Choisissez le patient.')}</p>}
      <FormField label={L('Procedure', 'Intervention')} required error={req(!!procedure.trim(), 'Enter the procedure.', 'Saisissez l’intervention.')}>
        {(p) => <input {...p} className={controlCls} maxLength={200} value={procedure} onChange={(e) => setProcedure(e.target.value)} />}
      </FormField>
      <div className="grid gap-3 sm:grid-cols-2">
        <FormField label={L('Surgeon', 'Chirurgien')} required error={req(!!surgeon.trim(), 'Enter the surgeon.', 'Saisissez le chirurgien.')}
          hint={me && surgeon.trim() === me.name ? L('You', 'Vous') : undefined}>
          {(p) => <input {...p} className={controlCls} maxLength={120} value={surgeon} onChange={(e) => setSurgeon(e.target.value)} />}
        </FormField>
        <FormField label={L('Anaesthetist', 'Anesthésiste')} hint={L('Optional', 'Facultatif')}>
          {(p) => <input {...p} className={controlCls} maxLength={120} value={anaesthetist} onChange={(e) => setAnaesthetist(e.target.value)} />}
        </FormField>
        <FormField label={L('Theatre room', 'Salle d’opération')} required error={req(!!room.trim(), 'Enter the room.', 'Saisissez la salle.')}>
          {(p) => (
            <>
              <input {...p} className={controlCls} maxLength={60} list="ot-book-rooms" value={room} onChange={(e) => setRoom(e.target.value)} />
              <datalist id="ot-book-rooms">{rooms.map((r) => <option key={r} value={r} />)}</datalist>
            </>
          )}
        </FormField>
        <FormField label={L('Planned start', 'Début prévu')} required error={req(!!whenIso, 'Enter the planned start.', 'Saisissez le début prévu.')}>
          {(p) => <input {...p} type="datetime-local" className={controlCls} value={when} onChange={(e) => setWhen(e.target.value)} />}
        </FormField>
      </div>
      <FormField label={L('Notes', 'Remarques')} hint={L('Optional', 'Facultatif')}>
        {(p) => <textarea {...p} rows={2} maxLength={1000} className={controlCls} value={notes} onChange={(e) => setNotes(e.target.value)} />}
      </FormField>
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- next step ----------

/** The WHO phases that should be recorded before entering a step (a warning only: the server does not require them). */
export function missingPhases(to: string, c: Checklist): Array<'signIn' | 'timeOut' | 'signOut'> {
  if (to === 'operation') return (['signIn', 'timeOut'] as const).filter((k) => c[k] !== true);
  if (to === 'pacu') return (['signIn', 'timeOut', 'signOut'] as const).filter((k) => c[k] !== true);
  return [];
}
const PHASE_LABEL = { signIn: { en: 'Sign in', fr: 'Accueil' }, timeOut: { en: 'Time out', fr: 'Pause' }, signOut: { en: 'Sign out', fr: 'Sortie' } };

export const CaseStepDialog: React.FC<Common & { row: ClinicalRow; to: string; title: string; checklist: Checklist }> = ({ language, api, onClose, onSaved, onStale, row, to, title, checklist }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const fr = language === 'fr';
  const act = useBoardAction(language, onSaved, onStale);
  const gaps = missingPhases(to, checklist);
  return (
    <Dialog title={L('Move to the next step', 'Passer à l’étape suivante')} subtitle={title} icon={ArrowRight} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ot-next"
      onSubmit={(e) => { e.preventDefault(); void act.run(() => api.advance(row, to)); }}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L(`Move to ${stepLabel(to, false)}`, `Passer à ${stepLabel(to, true)}`)} testId="ot-next-save" />}>
      <p className="text-sm text-slate-800">{stepLabel(row.status ?? '', fr)} <ArrowRight className="inline w-4 h-4" aria-hidden="true" /> <strong>{stepLabel(to, fr)}</strong></p>
      {gaps.length > 0 && (
        <div role="note" className="p-2.5 rounded-lg border border-red-200 bg-red-50 text-red-900 text-sm" data-testid="ot-next-gaps">
          {L('WHO checklist not recorded as done', 'Check-list OMS non enregistrée comme faite')}: {gaps.map((g) => (fr ? PHASE_LABEL[g].fr : PHASE_LABEL[g].en)).join(', ')}.
        </div>
      )}
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- outcome ----------

export const CaseOutcomeDialog: React.FC<Common & { row: ClinicalRow; title: string }> = ({ language, api, onClose, onSaved, onStale, row, title }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [outcome, setOutcome] = useState('');
  const act = useBoardAction(language, onSaved, onStale);
  return (
    <Dialog title={L('Record where the patient goes', 'Enregistrer la sortie du patient')} subtitle={title} icon={LogOut} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ot-outcome"
      onSubmit={(e) => { e.preventDefault(); if (outcome) void act.run(() => api.transfer(row, outcome)); }}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Record and transfer', 'Enregistrer le transfert')} disabled={!outcome} testId="ot-outcome-save" />}>
      <fieldset className="space-y-1.5">
        <legend className="text-sm font-medium text-slate-800 mb-1">{L('Outcome', 'Issue')}</legend>
        {THEATRE_OUTCOMES.map((o) => (
          <label key={o} className={`flex items-center gap-3 p-2 rounded-lg border cursor-pointer ${outcome === o ? 'border-teal-600 bg-teal-50' : 'border-slate-200'}`}>
            <input type="radio" name="ot-outcome" value={o} checked={outcome === o} onChange={() => setOutcome(o)} />
            <span className="text-sm text-slate-900">{outcomeLabel(o, language === 'fr')}</span>
          </label>
        ))}
      </fieldset>
      <p className="text-xs text-slate-600">{L('The server records the time of the transfer. It cannot be changed afterwards.', 'Le serveur enregistre l’heure du transfert. Elle ne peut plus être modifiée ensuite.')}</p>
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- cancel ----------

export const CancelCaseDialog: React.FC<Common & { row: ClinicalRow; title: string }> = ({ language, api, onClose, onSaved, onStale, row, title }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [reason, setReason] = useState('');
  const act = useBoardAction(language, onSaved, onStale);
  return (
    <Dialog title={L('Cancel this case', 'Annuler l’intervention')} subtitle={title} icon={Ban} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ot-cancel"
      onSubmit={(e) => { e.preventDefault(); if (reason.trim()) void act.run(() => api.cancel(row, reason)); }}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Cancel the case', 'Annuler l’intervention')} disabled={!reason.trim()} testId="ot-cancel-save" danger />}>
      <FormField label={L('Reason', 'Motif')} required>
        {(p) => <textarea {...p} rows={2} maxLength={500} className={controlCls} value={reason} onChange={(e) => setReason(e.target.value)} />}
      </FormField>
      <p className="text-xs text-slate-600">{L('The case stays on the list, marked cancelled.', 'L’intervention reste au programme, marquée annulée.')}</p>
      <ErrorBox error={act.error} />
    </Dialog>
  );
};
