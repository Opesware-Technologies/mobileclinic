/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Searchable patient choice for the admission form: a search box (name, clinic number or ID) narrows the "Patient" list to the matches.
 * Works on the list the ward already holds (server directory in server mode, device copy in device-only mode), so it needs no extra request and
 * works offline. ClinicalPatientPicker is not reused here because without the patient server module it only accepts a typed patient ID.
 */
import React, { useMemo, useState } from 'react';
import type { Patient } from '../../types/index';
import { controlCls } from '../ui/index.tsx';
import { SearchInput } from '../ui/list.tsx';

const MAX_SHOWN = 50;
const norm = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

export function matchPatients(patients: readonly Patient[], query: string): Patient[] {
  const q = norm(query.trim());
  if (!q) return [...patients];
  return patients.filter((p) => norm(`${p.fullName} ${p.clinicNumber ?? ''} ${p.id}`).includes(q));
}

export const PatientSearchSelect: React.FC<{
  patients: readonly Patient[]; value: string; onChange: (id: string) => void; language: string;
  selectProps: React.SelectHTMLAttributes<HTMLSelectElement> & Record<string, unknown>;
}> = ({ patients, value, onChange, language, selectProps }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [q, setQ] = useState('');
  const matches = useMemo(() => matchPatients(patients, q), [patients, q]);
  const shown = useMemo(() => {
    const first = matches.slice(0, MAX_SHOWN);
    const sel = value ? patients.find((p) => p.id === value) : undefined;
    return sel && !first.some((p) => p.id === sel.id) ? [sel, ...first] : first;
  }, [matches, patients, value]);
  const hidden = matches.length - Math.min(matches.length, MAX_SHOWN);
  return (
    <div className="space-y-2">
      <SearchInput value={q} onChange={setQ} label={tr('Find a patient by name or clinic number', 'Rechercher un patient par nom ou numéro de dossier')} placeholder={tr('Name or clinic number', 'Nom ou numéro de dossier')} />
      <select {...selectProps} value={value} onChange={(e) => onChange(e.target.value)} className={`${controlCls} min-h-10`}>
        <option value="">{matches.length ? tr(`Choose a patient (${matches.length})`, `Choisir un patient (${matches.length})`) : tr('No patient matches the search', 'Aucun patient ne correspond')}</option>
        {shown.map((pt) => (
          <option key={pt.id} value={pt.id}>
            {pt.fullName} ({[pt.clinicNumber, typeof pt.age === 'number' ? `${pt.age} ${tr('y', 'ans')}` : null, pt.gender].filter(Boolean).join(' · ')})
          </option>
        ))}
      </select>
      {hidden > 0 && <p className="text-xs text-slate-600">{tr(`${hidden} more: type in the search box to narrow the list.`, `${hidden} de plus : tapez dans la recherche pour réduire la liste.`)}</p>}
    </div>
  );
};
