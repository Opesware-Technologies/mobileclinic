/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Research de-identified exports (api.research_ctms), D198-D199. The server runs de-identification, the consent gate, k-anonymity
 * and the residual-identifier scan, and records only the artefact (counts + SHA-256). This screen shows those facts; it never
 * offers a download or release (none exists). No IRB protocol or k threshold is pre-filled (the old screen defaulted both).
 * Flag OFF: a notice only; the legacy export in the Data Engine screen is untouched.
 */
import React, { useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { FlaskConical, ShieldCheck } from 'lucide-react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createDeidExportApi, type DeidExportJob } from '../api/deidExportApi';

const JobDetail: React.FC<{ job: DeidExportJob; t: (en: string) => string }> = ({ job, t }) => {
  const a = job.artefact;
  return (
    <div data-testid="deid-job-detail" className="p-3 rounded-lg border text-xs space-y-1">
      <div><strong>{job.id}</strong> · {job.status} · pipeline {job.pipelineId} v{job.pipelineVersion} · IRB {job.irbProtocol} · k ≥ {job.kAnonymityThreshold}</div>
      <div>Facilities included: {job.includedFacilityIds.join(', ') || 'none'}{job.excludedFacilityIds.length > 0 && <> · excluded (no active consent agreement): {job.excludedFacilityIds.join(', ')}</>}</div>
      {job.status === 'failed' && <div role="alert" aria-live="assertive" className="p-2 rounded bg-rose-50 text-rose-900">Failed: {job.errorCode} {job.errorMessage}</div>}
      {a && (
        <div className="space-y-1">
          <div>Records: {a.recordCount} of {a.sourceRecordCount} source · removed by k-anonymity: {a.removedByKAnonymity}</div>
          <div>By facility: {Object.entries(a.recordsByFacility ?? {}).map(([f, n]) => `${f}: ${n}`).join(', ')}</div>
          <div className="font-mono break-all">SHA-256: {a.checksumSha256} · {a.byteSize} bytes · {a.mimeType}</div>
          <div>Zero-PHI attested: {a.zeroPhiAttested ? 'yes' : 'NO'} · residual PHI hits: {a.residualPhiHits} · certificate {a.certificateId} ({a.certificateStatus})</div>
          <div className="text-slate-500">{t('The payload is stored on the server only; there is no download or release in this version.')}</div>
        </div>
      )}
    </div>
  );
};

export const DeidExportAdmin: React.FC<{ language?: AdminLanguage }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const api = useModuleApi('research_ctms', createDeidExportApi);
  const jobs = useApiRead(api, async (a) => (await a.listJobs({ limit: 100 })).items);
  const pipelines = useApiRead(api, async (a) => (await a.listPipelines({ limit: 200 })).items.filter((p) => !p.retiredAt));
  const write = useIdempotentWrite();
  const [pipelineId, setPipelineId] = useState('');
  const [irb, setIrb] = useState('');
  const [use, setUse] = useState('');
  const [k, setK] = useState('');
  const [facilities, setFacilities] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [detail, setDetail] = useState<DeidExportJob | null>(null);

  if (!api) {
    return <div className="max-w-5xl mx-auto p-6"><div role="status" aria-live="polite" className="p-4 rounded-xl border bg-slate-50 text-sm">De-identified research exports run on the server (api.research_ctms), which is OFF for this tenant.</div></div>;
  }

  const kNum = Number(k);
  const facilityIds = facilities.split(',').map((s) => s.trim()).filter(Boolean);
  const valid = !!pipelineId && irb.trim() && use.trim() && Number.isInteger(kNum) && kNum >= 5 && facilityIds.length > 0;

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!valid) { setError('Pipeline, IRB protocol, intended use, k (whole number >= 5) and at least one facility are required.'); return; }
    const input = { pipelineId, irbProtocol: irb.trim(), intendedUse: use.trim(), kAnonymityThreshold: kNum, facilityIds };
    setError(null);
    write(input, (key) => api.requestExport(input, key)).then((job) => { setDetail(job); jobs.reload(); }, (err) => setError(`Export not run: ${problemMessage(err)}`));
  };

  const open = (id: string) => { setError(null); api.getJob(id).then(setDetail, (err) => setError(`Job not loaded: ${problemMessage(err)}`)); };

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-5 text-xs" lang={language}>
      <h1 className="text-lg font-bold flex items-center gap-2"><FlaskConical className="w-5 h-5 text-teal-700" aria-hidden="true" />{t('De-identified research exports')}</h1>
      {(jobs.loadError || pipelines.loadError) && <div role="alert" aria-live="assertive" className="p-3 rounded bg-amber-50 border border-amber-200">Research exports could not be loaded: {jobs.loadError || pipelines.loadError}</div>}
      {error && <div role="alert" aria-live="assertive" className="p-3 rounded bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      <form onSubmit={submit} className="grid md:grid-cols-2 gap-2 p-4 border rounded-xl">
        <select aria-label={t('Pipeline')} value={pipelineId} onChange={(e) => setPipelineId(e.target.value)} className="border rounded p-1.5">
          <option value="">{t('Choose a live pipeline')}</option>
          {(pipelines.items ?? []).map((p) => <option key={p.id} value={p.id}>{p.name} (v{p.version})</option>)}
        </select>
        <input aria-label={t('IRB protocol')} value={irb} onChange={(e) => setIrb(e.target.value)} placeholder={t('IRB protocol (required, no default)')} className="border rounded p-1.5" maxLength={120} />
        <input aria-label={t('Intended use')} value={use} onChange={(e) => setUse(e.target.value)} placeholder={t('Intended use')} className="border rounded p-1.5" maxLength={300} />
        <input aria-label={t('k-anonymity threshold')} value={k} onChange={(e) => setK(e.target.value)} placeholder={t('k (>= 5, required)')} inputMode="numeric" className="border rounded p-1.5" />
        <input aria-label={t('Facility IDs')} value={facilities} onChange={(e) => setFacilities(e.target.value)} placeholder={t('Facility ids, comma separated')} className="border rounded p-1.5 md:col-span-2" />
        <button type="submit" className="px-4 py-2 rounded-lg bg-teal-700 text-white font-bold inline-flex items-center gap-1 w-fit"><ShieldCheck className="w-3 h-3" aria-hidden="true" />{t('Run de-identified export')}</button>
      </form>
      {detail && <JobDetail job={detail} t={t} />}
      <ul className="divide-y border rounded-xl">
        {(jobs.items ?? []).map((j) => (
          <li key={j.id} className="p-2 flex justify-between gap-2">
            <span>{j.requestedAt} · {j.status} · {j.irbProtocol} · {j.includedFacilityIds.length} facilities</span>
            <button type="button" className="px-2 py-0.5 border rounded" onClick={() => open(j.id)}>{t('Details')}</button>
          </li>
        ))}
      </ul>
    </div>
  );
};
