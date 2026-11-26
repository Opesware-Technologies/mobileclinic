/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ED board actions (clinician only, as the server allows): open a visit, set the triage colour, assign the clinician, move the visit one
 * step on the server's flow (with the bay when it enters `bay`), and record the disposition. Every dialog shows the server's refusal in
 * plain words; nothing is saved on the device. Developed by Opes Health Systems
 */
import React, { useState } from 'react';
import { ArrowRight, LogOut, Palette, UserCheck, UserPlus } from 'lucide-react';
import type { ClinicalRow } from '../../api/clinicalApi';
import {
  ARRIVAL_MODES, ED_DISPOSITIONS, TRIAGE_COLOURS, TRIAGE_KEYS, CLINICIAN_KEYS, LOCATION_KEYS,
  type EmergencyApi, type TriageColour,
} from '../../api/emergencyApi';
import { ClinicalPatientPicker, type PickedPatient } from '../ClinicalPatientPicker';
import { Button, Dialog, FormField, controlCls } from '../ui/index.tsx';
import { ACUITY_META, ARRIVAL_LABEL, COLOUR_ACUITY, DISPOSITION_LABEL, ED_STEP_LABEL, labelOf, targetText, type Acuity } from './edModel';
import { boardT, toLocalInput, tr, useBoardAction, type Lang, type SignedInUser } from './boardShared';

const first = (a: Record<string, unknown>, keys: readonly string[]): string | null => {
  for (const k of keys) { const v = a[k]; if (typeof v === 'string' && v.trim()) return v.trim(); }
  return null;
};

const ErrorBox: React.FC<{ error: string | null }> = ({ error }) =>
  error ? <div role="alert" className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-900 text-sm">{error}</div> : null;

const Footer: React.FC<{ language: Lang; busy: boolean; onClose: () => void; submit: string; disabled?: boolean; testId?: string; onSubmit?: () => void }> = ({ language, busy, onClose, submit, disabled, testId, onSubmit }) => (
  <>
    <Button tone="plain" onClick={onClose} disabled={busy}>{tr(language, 'Cancel', 'Annuler')}</Button>
    <Button type={onSubmit ? 'button' : 'submit'} onClick={onSubmit} busy={busy} disabled={disabled} data-testid={testId}>{submit}</Button>
  </>
);

/** Colour radio list with the target time of each colour. */
const ColourChoice: React.FC<{ language: Lang; value: TriageColour | null; onChange: (c: TriageColour) => void; name: string }> = ({ language, value, onChange, name }) => (
  <fieldset className="space-y-1.5">
    <legend className="text-sm font-medium text-slate-800 mb-1">{tr(language, 'Triage colour', 'Couleur de triage')}</legend>
    {TRIAGE_COLOURS.map((c) => {
      const a: Acuity = COLOUR_ACUITY[c];
      const m = ACUITY_META[a];
      return (
        <label key={c} className={`flex items-center gap-3 p-2 rounded-lg border cursor-pointer ${value === c ? 'border-teal-600 bg-teal-50' : 'border-slate-200'}`}>
          <input type="radio" name={name} value={c} checked={value === c} onChange={() => onChange(c)} />
          <span aria-hidden="true" className={`w-3.5 h-3.5 rounded-full shrink-0 ${m.swatch}`} />
          <span className="text-sm text-slate-900">{tr(language, m.en, m.fr)}</span>
          <span className="ml-auto text-xs text-slate-600">{tr(language, 'Seen', 'Vu')} {targetText(a, language === 'fr')}</span>
        </label>
      );
    })}
  </fieldset>
);

// ---------- new visit ----------

export const NewEdVisitDialog: React.FC<{
  language: Lang; api: EmergencyApi; me: SignedInUser | null; now: number; onClose: () => void; onSaved: () => void; onStale?: () => void;
}> = ({ language, api, me, now, onClose, onSaved, onStale }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [arrivalMode, setArrivalMode] = useState<string>('');
  const [complaint, setComplaint] = useState('');
  const [arrivedAt, setArrivedAt] = useState(() => toLocalInput(now));
  const [colour, setColour] = useState<TriageColour | null>(null);
  const [assignMe, setAssignMe] = useState(!!me);
  const [tried, setTried] = useState(false);
  const act = useBoardAction(language, onSaved, onStale);
  const arrivedIso = arrivedAt && !Number.isNaN(Date.parse(arrivedAt)) ? new Date(arrivedAt).toISOString() : null;
  const missing = !patient || !arrivalMode || !complaint.trim() || !arrivedIso;

  // Not a form submit: the patient picker holds its own search form (nested forms would submit this dialog too).
  const submit = () => {
    setTried(true);
    if (missing) return;
    void act.run((key) => api.openVisit({
      patientId: patient!.id, patientName: patient!.fullName, arrivalMode, chiefComplaint: complaint, arrivedAt: arrivedIso!,
      triageColour: colour, clinician: assignMe && me ? me : null,
    }, key));
  };

  return (
    <Dialog title={L('New ED visit', 'Nouveau passage aux urgences')} icon={UserPlus} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="lg" testId="ed-new-visit"
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Open the visit', 'Ouvrir le passage')} testId="ed-new-visit-save" onSubmit={submit} />}>
      <ClinicalPatientPicker idPrefix="ed-new-patient" label={L('Patient', 'Patient')} value={patient} onChange={setPatient} t={boardT(language)} />
      {tried && !patient && <p className="text-xs text-red-700">{L('Choose the patient.', 'Choisissez le patient.')}</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        <FormField label={L('Arrival mode', 'Mode d’arrivée')} required error={tried && !arrivalMode ? L('Choose how the patient arrived.', 'Indiquez le mode d’arrivée.') : null}>
          {(p) => (
            <select {...p} className={controlCls} value={arrivalMode} onChange={(e) => setArrivalMode(e.target.value)}>
              <option value="">{L('Choose…', 'Choisir…')}</option>
              {ARRIVAL_MODES.map((m) => <option key={m} value={m}>{labelOf(ARRIVAL_LABEL, m, language === 'fr')}</option>)}
            </select>
          )}
        </FormField>
        <FormField label={L('Arrival time', 'Heure d’arrivée')} required error={tried && !arrivedIso ? L('Enter the arrival time.', 'Saisissez l’heure d’arrivée.') : null}>
          {(p) => <input {...p} type="datetime-local" className={controlCls} value={arrivedAt} onChange={(e) => setArrivedAt(e.target.value)} />}
        </FormField>
      </div>
      <FormField label={L('Presenting complaint', 'Motif de consultation')} required error={tried && !complaint.trim() ? L('Enter the complaint.', 'Saisissez le motif.') : null}>
        {(p) => <textarea {...p} rows={2} maxLength={500} className={controlCls} value={complaint} onChange={(e) => setComplaint(e.target.value)} />}
      </FormField>
      <details className="rounded-lg border border-slate-200 p-2">
        <summary className="text-sm font-medium text-slate-800 cursor-pointer">{L('Triage colour now (optional)', 'Couleur de triage maintenant (facultatif)')}</summary>
        <div className="mt-2"><ColourChoice language={language} value={colour} onChange={setColour} name="ed-new-colour" /></div>
      </details>
      {me && (
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={assignMe} onChange={(e) => setAssignMe(e.target.checked)} />
          {L(`Assign to me (${me.name})`, `M’attribuer le patient (${me.name})`)}
        </label>
      )}
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- triage ----------

export const TriageDialog: React.FC<{ language: Lang; api: EmergencyApi; row: ClinicalRow; patientName: string; onClose: () => void; onSaved: () => void; onStale?: () => void }> = ({ language, api, row, patientName, onClose, onSaved, onStale }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const current = first(row.answers ?? {}, TRIAGE_KEYS)?.toLowerCase();
  const [colour, setColour] = useState<TriageColour | null>((TRIAGE_COLOURS as readonly string[]).includes(current ?? '') ? (current as TriageColour) : null);
  const act = useBoardAction(language, onSaved, onStale);
  return (
    <Dialog title={L('Triage colour', 'Couleur de triage')} subtitle={patientName} icon={Palette} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ed-triage"
      onSubmit={(e) => { e.preventDefault(); if (colour) void act.run(() => api.setTriage(row, colour)); }}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Save colour', 'Enregistrer la couleur')} disabled={!colour} testId="ed-triage-save" />}>
      <ColourChoice language={language} value={colour} onChange={setColour} name="ed-triage-colour" />
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- assignment ----------

export const AssignDialog: React.FC<{
  language: Lang; api: EmergencyApi; row: ClinicalRow; patientName: string; me: SignedInUser | null; known: string[]; onClose: () => void; onSaved: () => void; onStale?: () => void;
}> = ({ language, api, row, patientName, me, known, onClose, onSaved, onStale }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const current = first(row.answers ?? {}, CLINICIAN_KEYS);
  // Choices: me, then clinicians already named on the board (no staff list is invented).
  const others = [...new Set([...(current ? [current] : []), ...known])].filter((n) => n !== me?.name);
  const [choice, setChoice] = useState<string>(me ? '__me' : current ?? '');
  const act = useBoardAction(language, onSaved, onStale);
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    if (choice === '__none') void act.run(() => api.assign(row, null));
    else if (choice === '__me' && me) void act.run(() => api.assign(row, me));
    else if (choice) void act.run(() => api.assign(row, { name: choice }));
  };
  return (
    <Dialog title={L('Assign clinician', 'Attribuer un soignant')} subtitle={patientName} icon={UserCheck} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ed-assign" onSubmit={save}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Save', 'Enregistrer')} disabled={!choice} testId="ed-assign-save" />}>
      <p className="text-sm text-slate-700">{L('Currently', 'Actuellement')}: <strong>{current ?? L('Not assigned', 'Non attribué')}</strong></p>
      <FormField label={L('Clinician', 'Soignant')}>
        {(p) => (
          <select {...p} className={controlCls} value={choice} onChange={(e) => setChoice(e.target.value)}>
            {!me && !current && <option value="">{L('Choose…', 'Choisir…')}</option>}
            {me && <option value="__me">{L(`Me (${me.name})`, `Moi (${me.name})`)}</option>}
            {others.map((n) => <option key={n} value={n}>{n}</option>)}
            {current && <option value="__none">{L('Nobody (unassign)', 'Personne (retirer)')}</option>}
          </select>
        )}
      </FormField>
      {!me && others.length === 0 && <p className="text-xs text-slate-600">{L('Your name is not known to this screen; sign in again to assign yourself.', 'Votre nom n’est pas connu de cet écran ; reconnectez-vous pour vous attribuer le patient.')}</p>}
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- next step ----------

export const NextStepDialog: React.FC<{ language: Lang; api: EmergencyApi; row: ClinicalRow; to: string; patientName: string; onClose: () => void; onSaved: () => void; onStale?: () => void }> = ({ language, api, row, to, patientName, onClose, onSaved, onStale }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const fr = language === 'fr';
  const [bay, setBay] = useState(first(row.answers ?? {}, LOCATION_KEYS) ?? '');
  const act = useBoardAction(language, onSaved, onStale);
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    void act.run(async () => {
      let cur = row;
      // The bay is an answer on the visit: saved first, then the step uses the new version.
      if (to === 'bay' && bay.trim() && bay.trim() !== (first(row.answers ?? {}, LOCATION_KEYS) ?? '')) cur = await api.setLocation(row, bay);
      return api.advance(cur, to);
    });
  };
  return (
    <Dialog title={L('Move to the next step', 'Passer à l’étape suivante')} subtitle={patientName} icon={ArrowRight} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ed-next" onSubmit={save}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L(`Move to ${labelOf(ED_STEP_LABEL, to, false)}`, `Passer à ${labelOf(ED_STEP_LABEL, to, true)}`)} testId="ed-next-save" />}>
      <p className="text-sm text-slate-800">
        {labelOf(ED_STEP_LABEL, row.status ?? '', fr)} <ArrowRight className="inline w-4 h-4" aria-hidden="true" /> <strong>{labelOf(ED_STEP_LABEL, to, fr)}</strong>
      </p>
      {to === 'bay' && (
        <FormField label={L('Bay or location', 'Box ou emplacement')} hint={L('Optional', 'Facultatif')}>
          {(p) => <input {...p} className={controlCls} maxLength={60} value={bay} onChange={(e) => setBay(e.target.value)} />}
        </FormField>
      )}
      <ErrorBox error={act.error} />
    </Dialog>
  );
};

// ---------- disposition ----------

export const DispositionDialog: React.FC<{
  language: Lang; api: EmergencyApi; row: ClinicalRow; patientName: string; onClose: () => void; onSaved: () => void; onStale?: () => void;
  onRequestAdmission?: (patientId: string) => void;
}> = ({ language, api, row, patientName, onClose, onSaved, onStale, onRequestAdmission }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  const [outcome, setOutcome] = useState<string>('');
  const act = useBoardAction(language, onSaved, onStale);
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    if (!outcome) return;
    void act.run(() => api.dispose(row, outcome)).then((r) => {
      if (r && outcome === 'admit' && row.patientId && onRequestAdmission) onRequestAdmission(row.patientId);
    });
  };
  return (
    <Dialog title={L('Record disposition', 'Enregistrer l’orientation')} subtitle={patientName} icon={LogOut} onClose={onClose} closeLabel={L('Close', 'Fermer')} size="sm" testId="ed-disposition" onSubmit={save}
      footer={<Footer language={language} busy={act.busy} onClose={onClose} submit={L('Record disposition', 'Enregistrer l’orientation')} disabled={!outcome} testId="ed-disposition-save" />}>
      <fieldset className="space-y-1.5">
        <legend className="text-sm font-medium text-slate-800 mb-1">{L('Outcome', 'Issue')}</legend>
        {ED_DISPOSITIONS.map((o) => (
          <label key={o} className={`flex items-center gap-3 p-2 rounded-lg border cursor-pointer ${outcome === o ? 'border-teal-600 bg-teal-50' : 'border-slate-200'}`}>
            <input type="radio" name="ed-outcome" value={o} checked={outcome === o} onChange={() => setOutcome(o)} />
            <span className="text-sm text-slate-900">{labelOf(DISPOSITION_LABEL, o, language === 'fr')}</span>
          </label>
        ))}
      </fieldset>
      {outcome === 'admit' && (
        <p className="text-xs text-slate-600">{onRequestAdmission
          ? L('After saving, the admission request opens for this patient.', 'Après l’enregistrement, la demande d’hospitalisation s’ouvre pour ce patient.')
          : L('Request the bed from the admissions screen.', 'Demandez le lit depuis l’écran des admissions.')}</p>
      )}
      <p className="text-xs text-slate-600">{L('The server records the time of the disposition. It cannot be changed afterwards.', 'Le serveur enregistre l’heure de l’orientation. Elle ne peut plus être modifiée ensuite.')}</p>
      <ErrorBox error={act.error} />
    </Dialog>
  );
};
