/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinic onboarding: import the legacy offline export into one Spring Boot module (D195-D197).
 * Rules: admin picks module + facility + export JSON; a DRY RUN is mandatory and must match the exact same module, facility
 * and data before the real-run button enables; the reconciliation report (counts, every returned rejection with its reason,
 * checksums, warnings) is shown in full; the real run reuses one Idempotency-Key while retried; errors are shown, never hidden.
 * Each module's api.<module> flag state is shown; a module whose flag is OFF cannot be imported into (the server would 404).
 */
import React, { useEffect, useMemo, useRef, useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { Upload, ShieldCheck, AlertTriangle } from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../api/apiRuntime';
import { newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import { createMigrationApi, IMPORT_TARGETS, type ReconciliationReport } from '../api/migrationApi';
import type { ModuleFlags } from '../api/opesClient';

const Report: React.FC<{ report: ReconciliationReport; t: (en: string) => string }> = ({ report, t }) => (
  <div data-testid="reconciliation-report" className="space-y-2 text-xs">
    <div className={`p-2 rounded font-bold ${report.reconciled ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>
      {report.dryRun ? 'DRY RUN' : 'REAL RUN'} · run {report.runId} · {report.reconciled ? 'Reconciled: counts add up and checksums match' : 'NOT reconciled'}
    </div>
    <table className="w-full border text-left">
      <thead><tr className="bg-slate-50"><th scope="col" className="p-1">{t('Entity')}</th><th scope="col" className="p-1">{t('Source')}</th><th scope="col" className="p-1">{t('Imported')}</th><th scope="col" className="p-1">{t('Skipped (existing)')}</th><th scope="col" className="p-1">{t('Rejected')}</th><th scope="col" className="p-1">{t('Checksum')}</th></tr></thead>
      <tbody>
        {report.entities.map((e) => (
          <tr key={e.entity} className="border-t">
            <td className="p-1 font-mono">{e.entity}</td><td className="p-1">{e.source}</td><td className="p-1">{e.imported}</td>
            <td className="p-1">{e.skippedExisting}</td><td className="p-1">{e.rejected}</td>
            <td className="p-1 font-mono" title={`source ${e.sourceChecksum} / target ${e.targetChecksum}`}>{e.checksumMatch ? 'match' : 'MISMATCH'} {e.sourceChecksum.slice(0, 12)}</td>
          </tr>
        ))}
      </tbody>
    </table>
    {report.entities.filter((e) => e.rejected > 0).map((e) => (
      <div key={`rej-${e.entity}`} className="p-2 rounded bg-amber-50 border border-amber-200">
        <strong>{e.rejected} rejected {e.entity}</strong>
        {(e.rejections?.length ?? 0) < e.rejected && <span> (the server returns the first {e.rejections?.length ?? 0}; {e.rejected - (e.rejections?.length ?? 0)} more not listed)</span>}
        <ul className="list-disc ml-5">{(e.rejections ?? []).map((r, i) => <li key={i}><span className="font-mono">{r.id ?? '(no id)'}</span>: {r.reason}</li>)}</ul>
      </div>
    ))}
    {(report.warnings ?? []).length > 0 && (
      <div className="p-2 rounded bg-amber-50 border border-amber-200"><strong>{t('Warnings (nothing was adjusted)')}</strong>
        <ul className="list-disc ml-5">{report.warnings!.map((w, i) => <li key={i}>{w}</li>)}</ul></div>
    )}
  </div>
);

export const DataImportAdmin: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);
  const rt = useMemo(() => getApiRuntime(), [rtVersion]);
  const api = useMemo(() => (rt ? createMigrationApi(rt.client) : null), [rt]);
  const [flags, setFlags] = useState<ModuleFlags>({});
  useEffect(() => { let live = true; if (rt) void rt.flags.get().then((f) => { if (live) setFlags(f); }); return () => { live = false; }; }, [rt]);

  const [targetId, setTargetId] = useState(IMPORT_TARGETS[0].id);
  const [facilityId, setFacilityId] = useState('');
  const [json, setJson] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [report, setReport] = useState<ReconciliationReport | null>(null);
  const [dryRunFor, setDryRunFor] = useState<string | null>(null);
  const realKey = useRef<{ fp: string; key: string } | null>(null);

  const target = IMPORT_TARGETS.find((t) => t.id === targetId)!;
  const flagOn = flags[target.module] === true;
  const fingerprint = `${target.id}|${target.facilityScoped ? facilityId.trim() : ''}|${json}`;
  const dryRunValid = dryRunFor === fingerprint;

  const parse = (): unknown | null => {
    try { const d = JSON.parse(json); if (!d || typeof d !== 'object') throw new Error('not an object'); return d; }
    catch (e) { setError(`The export is not valid JSON: ${(e as Error).message}`); return null; }
  };

  const run = async (dryRun: boolean) => {
    if (!api) return;
    setError(null);
    if (target.facilityScoped && !facilityId.trim()) { setError('Choose the facility the export belongs to.'); return; }
    const data = parse(); if (data === null) return;
    if (!dryRun && !dryRunValid) { setError('Run a dry run on exactly this module, facility and data first.'); return; }
    let key: string | undefined;
    if (!dryRun) {
      if (!realKey.current || realKey.current.fp !== fingerprint) realKey.current = { fp: fingerprint, key: newIdempotencyKey() };
      key = realKey.current.key;
    }
    setBusy(true);
    try {
      const r = await api.run(target, { facilityId: facilityId.trim(), dryRun, data }, key);
      setReport(r);
      if (dryRun) setDryRunFor(fingerprint); else { realKey.current = null; setDryRunFor(null); }
    } catch (e) {
      setError(`${dryRun ? 'Dry run' : 'Import'} failed: ${toProblemInfo(e).message}`);
    } finally { setBusy(false); }
  };

  if (!api) {
    return <div className="max-w-5xl mx-auto p-6"><div role="status" aria-live="polite" className="p-4 rounded-xl border bg-slate-50 text-sm">Data import needs the server API, which is not configured in this app. Nothing can be imported offline.</div></div>;
  }

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-5" lang={language}>
      <h1 className="text-lg font-bold flex items-center gap-2"><Upload className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('Legacy data import (clinic onboarding)')}</h1>
      <table className="w-full text-xs border" data-testid="flag-states">
        <thead><tr className="bg-slate-50"><th scope="col" className="p-1 text-left">{t('Importer')}</th><th scope="col" className="p-1 text-left">{t('Module flag')}</th></tr></thead>
        <tbody>{IMPORT_TARGETS.map((t) => (
          <tr key={t.id} className="border-t"><td className="p-1">{t.label}</td><td className="p-1 font-mono">api.{t.module}: {flags[t.module] ? 'ON' : 'OFF'}</td></tr>
        ))}</tbody>
      </table>

      <div className="grid md:grid-cols-2 gap-3 text-xs">
        <label className="space-y-1">Importer
          <select aria-label={t('Importer')} value={targetId} onChange={(e) => { setTargetId(e.target.value); setReport(null); }} className="w-full border rounded p-1.5">
            {IMPORT_TARGETS.map((t) => <option key={t.id} value={t.id}>{t.label}</option>)}
          </select>
        </label>
        {target.facilityScoped ? (
          <label className="space-y-1">Facility ID
            <input aria-label={t('Facility ID')} value={facilityId} onChange={(e) => setFacilityId(e.target.value)} className="w-full border rounded p-1.5" placeholder="facility the export belongs to" />
          </label>
        ) : <div className="p-2 text-slate-500">{t('Tenant-wide import (no facility).')}</div>}
      </div>
      <p className="text-xs text-slate-500">Reads only: {target.reads.join(', ')}. Other keys in the export are ignored.</p>
      <div className="flex gap-2 text-xs">
        <button type="button" className="px-3 py-1.5 border rounded" onClick={() => setJson(offlineDb.exportJson())}>{t('Load this device\'s offline export')}</button>
        <label className="px-3 py-1.5 border rounded cursor-pointer">{t('Upload export file')}
          <input type="file" accept="application/json,.json" className="hidden" aria-label={t('Upload export file')}
            onChange={(e) => { const f = e.target.files?.[0]; if (f) void f.text().then(setJson); }} />
        </label>
      </div>
      <textarea aria-label={t('Export JSON')} value={json} onChange={(e) => setJson(e.target.value)} rows={6} className="w-full border rounded p-2 font-mono text-[11px]" />

      {!flagOn && <div role="alert" aria-live="assertive" className="p-3 rounded bg-amber-50 border border-amber-200 text-xs"><AlertTriangle className="inline w-3 h-3" aria-hidden="true" /> api.{target.module} is OFF for this tenant: this importer is unavailable until the module is switched on.</div>}
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded bg-rose-50 border border-rose-200 text-xs text-rose-900">{error}</div>}

      <div className="flex gap-2">
        <button type="button" disabled={!flagOn || busy} onClick={() => run(true)} className="px-4 py-2 rounded-lg border border-teal-700 text-teal-800 text-xs font-bold disabled:opacity-50">{t('Dry run')}</button>
        <button type="button" disabled={!flagOn || busy || !dryRunValid} onClick={() => run(false)} className="px-4 py-2 rounded-lg bg-teal-700 text-white text-xs font-bold disabled:opacity-50 inline-flex items-center gap-1">
          <ShieldCheck className="w-3 h-3" aria-hidden="true" />{t('Import for real')}
        </button>
        {!dryRunValid && flagOn && <span className="text-xs text-slate-500 self-center">{t('A dry run on this exact data is required first.')}</span>}
      </div>
      {report && <Report report={report} t={t} />}
    </div>
  );
};
