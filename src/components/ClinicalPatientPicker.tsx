/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Patient picker for the clinical form screens (D800-D819). Reuses the existing typed patient client (patientAccessApi.listPatients): the
 * search box queries the server registry (name / clinic number), the user picks ONE result. When api.patient_access is OFF there is no
 * patient client, so no request is sent and the user types the server patient ID instead. Nothing is cached offline.
 */
import React, { useState } from 'react';
import { Search, X } from 'lucide-react';
import { useModuleApi } from '../api/moduleSource';
import { createPatientAccessApi, type Patient } from '../api/patientAccessApi';
import { toProblemInfo } from '../api/apiCommon';
import { registerProblemText } from '../api/registerProblem';

export interface PickedPatient { id: string; fullName?: string; clinicNumber?: string; facilityId?: string | null }

export const ClinicalPatientPicker: React.FC<{
  idPrefix: string; label: string; value: PickedPatient | null; onChange: (p: PickedPatient | null) => void; t: (s: string) => string;
}> = ({ idPrefix, label, value, onChange, t }) => {
  const api = useModuleApi('patient_access', createPatientAccessApi);
  const [q, setQ] = useState('');
  const [results, setResults] = useState<Patient[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [manual, setManual] = useState('');

  const search = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!api) return;
    setBusy(true); setError(null);
    try {
      const p = await api.listPatients({ q: q.trim() || undefined, limit: 10 });
      setResults(p.items ?? []);
    } catch (e) { setResults(null); setError(registerProblemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  const pick = (p: Patient) => { onChange({ id: p.id, fullName: p.fullName, clinicNumber: p.clinicNumber, facilityId: p.facilityId ?? null }); setResults(null); setQ(''); };

  return (
    <div className="space-y-2" data-testid={`${idPrefix}-picker`}>
      <div className="text-xs font-semibold" id={`${idPrefix}-label`}>{label}</div>
      {value ? (
        <div className="flex items-center gap-2 p-2 border rounded-lg bg-teal-50" role="group" aria-labelledby={`${idPrefix}-label`}>
          <span className="text-sm" data-testid={`${idPrefix}-selected`}>
            {value.fullName ? `${value.fullName}${value.clinicNumber ? ` (${value.clinicNumber})` : ''}` : value.id}
            {value.facilityId ? <span className="text-xs text-slate-600"> · {t('Facility')} {value.facilityId}</span> : null}
          </span>
          <button type="button" onClick={() => onChange(null)} aria-label={`${t('Clear patient')}: ${label}`} className="ml-auto p-1 border rounded"><X className="w-3.5 h-3.5" aria-hidden="true" /></button>
        </div>
      ) : api ? (
        <form onSubmit={search} role="search" aria-labelledby={`${idPrefix}-label`} className="flex flex-wrap gap-2 items-end">
          <input value={q} onChange={(e) => setQ(e.target.value)} aria-label={`${label}: ${t('Search by name or clinic number')}`} placeholder={t('Search by name or clinic number')}
            className="border rounded-lg px-2 py-1.5 text-sm font-normal min-w-[14rem]" />
          <button type="submit" disabled={busy} className="inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold"><Search className="w-3.5 h-3.5" aria-hidden="true" />{t('Search patients')}</button>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2 items-end">
          <input value={manual} onChange={(e) => setManual(e.target.value)} aria-label={`${label}: ${t('Patient ID')}`} placeholder={t('Patient ID')} className="border rounded-lg px-2 py-1.5 text-sm font-normal min-w-[14rem]" />
          <button type="button" disabled={!manual.trim()} onClick={() => { onChange({ id: manual.trim() }); setManual(''); }} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Use this patient')}</button>
          <p className="text-xs text-slate-500 basis-full">{t('Patient search is not enabled for your clinic: type the patient ID.')}</p>
        </div>
      )}
      {error && <div role="alert" className="p-2 rounded border border-amber-300 bg-amber-50 text-amber-900 text-xs">{error}</div>}
      {results && (
        results.length === 0 ? <p role="status" className="text-xs text-slate-500">{t('No patient found.')}</p> : (
          <ul className="border rounded-lg divide-y" aria-label={`${label}: ${t('Search results')}`}>
            {results.map((p) => (
              <li key={p.id}>
                <button type="button" onClick={() => pick(p)} className="w-full text-left px-2 py-1.5 text-sm hover:bg-slate-50">
                  {p.fullName} <span className="text-xs text-slate-600">({p.clinicNumber})</span>
                </button>
              </li>
            ))}
          </ul>
        )
      )}
    </div>
  );
};
