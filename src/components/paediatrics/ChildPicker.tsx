/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Child picker for the paediatrics screen. Patients come from the one patient source of the app (usePatientPickerSource): the server
 * registry when api.patient_access is ON, the device store otherwise. Children only (age under 18) unless "Include adults" is ticked.
 * The age shown is the registered age; nothing is estimated.
 */
import React, { useMemo, useState } from 'react';
import { X } from 'lucide-react';
import type { Patient } from '../../types/index.ts';
import { usePatientPickerSource, searchPatientList } from '../../api/patientDataSource';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { Badge, Button, controlCls } from '../ui/index.tsx';
import { tr } from '../../i18n/wiringScreens';

export const PAEDIATRIC_AGE_LIMIT = 18;

/** Children only (registered age under 18) unless adults are included; a patient with no recorded age is kept (not hidden by a guess). */
export function filterChildren(list: Patient[], includeAdults: boolean): Patient[] {
  if (includeAdults) return list;
  return list.filter((p) => typeof p.age !== 'number' || !Number.isFinite(p.age) || p.age < PAEDIATRIC_AGE_LIMIT);
}

export const ChildPicker: React.FC<{ language: 'en' | 'fr'; value: Patient | null; onChange: (p: Patient | null) => void; initialPatientId?: string }> = ({ language, value, onChange, initialPatientId }) => {
  const t = tr(language);
  const src = usePatientPickerSource();
  const [q, setQ] = useState('');
  const [includeAdults, setIncludeAdults] = useState(false);
  const all = useMemo<Patient[]>(() => (src.mode === 'api' ? (src.patients ?? []) : offlineDb.getPatients()), [src.mode, src.patients]);
  const shown = useMemo(() => filterChildren(searchPatientList(all, q), includeAdults).slice(0, 50), [all, q, includeAdults]);

  // Deep link (patientId prop): select it once the list has it.
  const [linked, setLinked] = useState(false);
  React.useEffect(() => {
    if (linked || !initialPatientId || value) return;
    const p = all.find((x) => x.id === initialPatientId);
    if (p) { onChange(p); setLinked(true); }
  }, [all, initialPatientId, linked, onChange, value]);

  if (value) {
    return (
      <div className="flex flex-wrap items-center gap-2 p-3 border border-teal-200 rounded-xl bg-teal-50" data-testid="paed-selected">
        <span className="text-sm font-semibold text-slate-900">{value.fullName}</span>
        <span className="text-xs text-slate-600">{value.clinicNumber}</span>
        <Badge tone="info">{typeof value.age === 'number' ? t(`${value.age} y`, `${value.age} ans`) : t('Age not recorded', 'Âge non renseigné')}</Badge>
        <Badge>{value.gender === 'male' ? t('Male', 'Masculin') : value.gender === 'female' ? t('Female', 'Féminin') : t('Other', 'Autre')}</Badge>
        <Button tone="ghost" size="sm" className="ml-auto" onClick={() => onChange(null)} aria-label={t('Change patient', 'Changer de patient')}><X className="w-4 h-4" aria-hidden="true" />{t('Change', 'Changer')}</Button>
      </div>
    );
  }
  return (
    <div className="space-y-2" data-testid="paed-picker">
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1 text-sm font-medium text-slate-800 min-w-[16rem] flex-1">
          {t('Find a child', 'Rechercher un enfant')}
          <input className={controlCls} value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('Name, clinic number or phone', 'Nom, numéro de dossier ou téléphone')} />
        </label>
        <label className="flex items-center gap-2 text-sm text-slate-700">
          <input type="checkbox" checked={includeAdults} onChange={(e) => setIncludeAdults(e.target.checked)} />
          {t('Include adults', 'Inclure les adultes')}
        </label>
      </div>
      <p className="text-xs text-slate-600">
        {src.mode === 'api' ? t('Patients from the server registry.', 'Patients du registre serveur.') : t('Patients stored on this device.', 'Patients enregistrés sur cet appareil.')}
      </p>
      {src.loadError && <div role="alert" className="p-2 rounded border border-amber-300 bg-amber-50 text-amber-900 text-xs">{t('Patient list could not be loaded from the server', 'La liste des patients n’a pas pu être chargée depuis le serveur')}: {src.loadError}</div>}
      {src.loading ? <p role="status" className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p> : shown.length === 0 ? (
        <p role="status" className="text-sm text-slate-600">{t('No child found.', 'Aucun enfant trouvé.')}</p>
      ) : (
        <ul className="border border-slate-200 rounded-xl divide-y divide-slate-100 bg-white max-h-72 overflow-y-auto" aria-label={t('Children', 'Enfants')}>
          {shown.map((p) => (
            <li key={p.id}>
              <button type="button" onClick={() => onChange(p)} className="w-full text-left px-3 py-2 text-sm hover:bg-slate-50 flex flex-wrap gap-2 items-center">
                <span className="font-medium text-slate-900">{p.fullName}</span>
                <span className="text-xs text-slate-600">{p.clinicNumber}</span>
                <span className="text-xs text-slate-600">{typeof p.age === 'number' ? t(`${p.age} y`, `${p.age} ans`) : t('Age not recorded', 'Âge non renseigné')}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
};
