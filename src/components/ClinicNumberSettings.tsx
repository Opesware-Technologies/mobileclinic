/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Admin settings for the clinic-number prefix / starting counter. Exists ONLY in API mode (api.patient_access ON): the offline engine
 * has no such setting. Every failure (including 403 for non-admins) is shown; nothing is applied locally on failure.
 */
import React, { useEffect, useState } from 'react';
import type { PatientAccessApi } from '../api/patientDataSource';
import { toProblemInfo } from '../api/apiCommon';

interface Props {
  api: PatientAccessApi;
  /** Facility id, or 'default' for the tenant default. */
  facilityId?: string;
}

export const ClinicNumberSettings: React.FC<Props> = ({ api, facilityId = 'default' }) => {
  const [prefix, setPrefix] = useState('');
  const [start, setStart] = useState('');
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let live = true;
    api.getNumbering(facilityId).then(
      (n) => { if (live) { setPrefix(n.prefix); setStart(String(n.start)); setLoaded(true); setError(null); } },
      (e) => { if (live) setError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
  }, [api, facilityId]);

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setSaved(null);
    try {
      const n = await api.updateNumbering(facilityId, prefix.trim(), start.trim() === '' ? undefined : Number(start));
      setPrefix(n.prefix);
      setStart(String(n.start));
      setError(null);
      setSaved(`Clinic numbers now start with ${n.prefix}`);
    } catch (err) {
      setError(toProblemInfo(err).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={save} aria-label="Clinic number settings" className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 className="text-sm font-bold text-slate-900 dark:text-white">Clinic number settings</h2>
      {error && <div role="alert" className="p-2 rounded-lg bg-rose-50 border border-rose-200 text-rose-800">{error}</div>}
      {saved && <div role="status" className="p-2 rounded-lg bg-teal-50 border border-teal-200 text-teal-800">{saved}</div>}
      <div className="flex flex-wrap gap-3 items-end">
        <label className="block">
          <span className="block font-semibold mb-1">Prefix</span>
          <input aria-label="Clinic number prefix" value={prefix} onChange={(e) => setPrefix(e.target.value)} className="px-3 py-2 rounded-lg border border-slate-200 bg-slate-50 font-mono" />
        </label>
        <label className="block">
          <span className="block font-semibold mb-1">Next counter</span>
          <input aria-label="Clinic number start" type="number" min="0" value={start} onChange={(e) => setStart(e.target.value)} className="px-3 py-2 rounded-lg border border-slate-200 bg-slate-50 font-mono" />
        </label>
        <button type="submit" disabled={!loaded || saving || prefix.trim() === ''} className="px-4 py-2 rounded-xl bg-teal-600 text-white font-semibold disabled:opacity-50">
          Save
        </button>
      </div>
    </form>
  );
};
