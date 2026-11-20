/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server side of the pharmacy export studio (api.research_ctms ON only): /api/v1/research-ctms/pharmacy-exports preview (aggregates,
 * cells below 5 suppressed), privacy audit and dataset jobs. A job is the artefact RECORD only: the server never returns the payload
 * (D139). The server works on explicit facilities, so the user picks one; nothing is guessed and no number is invented here: k is
 * entered by the user (the server refuses anything below 5).
 */
import React, { useState } from 'react';
import type { createResearchExportsApi, PharmacyExportJob, PharmacyExportPreview, PharmacyPrivacyAudit } from '../api/researchExportsApi';
import { isMfaRefusal, mfaSignInAgainMessage } from '../api/identifiedExportMfa';

type Api = Pick<ReturnType<typeof createResearchExportsApi>, 'pharmacyPreview' | 'privacyAudit' | 'createPharmacyExport' | 'listPharmacyExports'>;
type Category = 'drug_betterment_pharmacology' | 'epidemiological_surveillance';

const TEXT = {
  en: {
    title: 'Server pharmacy datasets (Java)',
    facility: 'Facility',
    pick: 'Pick one facility first.',
    category: 'Dataset',
    drug: 'Drug betterment (ATC substance profiles)',
    epi: 'Epidemiological surveillance (syndromic counts)',
    k: 'k-anonymity threshold (at least 5)',
    preview: 'Load server preview',
    audit: 'Run server privacy audit',
    create: 'Create server dataset record',
    jobs: 'Recent server dataset records',
    records: 'Dispensations',
    suppressed: 'suppressed (<5)',
    noPayload: 'The server keeps the dataset; it is never downloaded from this screen.',
    needProtocol: 'IRB protocol and intended use are required.',
  },
  fr: {
    title: 'Jeux de données pharmacie du serveur (Java)',
    facility: 'Établissement',
    pick: "Choisissez d'abord un établissement.",
    category: 'Jeu de données',
    drug: 'Amélioration des médicaments (profils ATC)',
    epi: 'Surveillance épidémiologique (comptes syndromiques)',
    k: "Seuil de k-anonymat (au moins 5)",
    preview: "Charger l'aperçu du serveur",
    audit: "Lancer l'audit de confidentialité du serveur",
    create: "Créer l'enregistrement du jeu de données",
    jobs: 'Enregistrements récents du serveur',
    records: 'Dispensations',
    suppressed: 'masqué (<5)',
    noPayload: "Le serveur conserve le jeu de données ; il n'est jamais téléchargé depuis cet écran.",
    needProtocol: "Le protocole IRB et l'usage prévu sont obligatoires.",
  },
};

export const PharmacyExportsServerPanel: React.FC<{
  api: Api;
  language?: string;
  facilities: { id: string; name: string; code?: string }[];
  initialFacilityId?: string;
  drugCategory?: string;
  irbProtocol: string;
  intendedUse: string;
}> = ({ api, language = 'en', facilities, initialFacilityId, drugCategory, irbProtocol, intendedUse }) => {
  const t = language === 'fr' ? TEXT.fr : TEXT.en;
  const [facilityId, setFacilityId] = useState<string>(initialFacilityId && initialFacilityId !== 'all' ? initialFacilityId : '');
  const [category, setCategory] = useState<Category>('drug_betterment_pharmacology');
  const [k, setK] = useState<string>('');
  const [preview, setPreview] = useState<PharmacyExportPreview | null>(null);
  const [audit, setAudit] = useState<PharmacyPrivacyAudit | null>(null);
  const [jobs, setJobs] = useState<PharmacyExportJob[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const fail = (e: unknown) => setError(isMfaRefusal(e) ? mfaSignInAgainMessage(language) : e instanceof Error ? e.message : String(e));
  const run = async (fn: (fids: string[]) => Promise<void>) => {
    if (!facilityId) { setError(t.pick); return; }
    setError(null);
    setBusy(true);
    try { await fn([facilityId]); } catch (e) { fail(e); } finally { setBusy(false); }
  };

  const cell = (v: number) => (v < 0 ? t.suppressed : String(v));
  const table = (label: string, m: Record<string, number>) => (
    <div>
      <div className="font-semibold">{label}</div>
      <ul>{Object.entries(m).map(([key, v]) => <li key={key}>{key}: {cell(v)}</li>)}</ul>
    </div>
  );

  return (
    <section data-testid="pharmacy-exports-server-panel" lang={language} aria-label={t.title}
      className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 space-y-3 text-xs">
      <h3 className="text-sm font-bold text-slate-900 dark:text-white">{t.title}</h3>
      <p className="text-slate-600 dark:text-slate-400">{t.noPayload}</p>
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        <label className="block font-semibold">{t.facility}
          <select data-testid="pharmacy-server-facility" value={facilityId} onChange={(e) => setFacilityId(e.target.value)} className="mt-1 w-full border rounded px-2 py-1 bg-white dark:bg-slate-900">
            <option value="">-</option>
            {facilities.map((f) => <option key={f.id} value={f.id}>{f.name}{f.code ? ` (${f.code})` : ''}</option>)}
          </select>
        </label>
        <label className="block font-semibold">{t.category}
          <select data-testid="pharmacy-server-category" value={category} onChange={(e) => setCategory(e.target.value as Category)} className="mt-1 w-full border rounded px-2 py-1 bg-white dark:bg-slate-900">
            <option value="drug_betterment_pharmacology">{t.drug}</option>
            <option value="epidemiological_surveillance">{t.epi}</option>
          </select>
        </label>
        <label className="block font-semibold">{t.k}
          <input data-testid="pharmacy-server-k" inputMode="numeric" value={k} onChange={(e) => setK(e.target.value)} className="mt-1 w-full border rounded px-2 py-1 bg-white dark:bg-slate-900" />
        </label>
      </div>
      <div className="flex flex-wrap gap-2">
        <button type="button" data-testid="pharmacy-server-preview" disabled={busy} className="px-3 min-h-10 py-2.5 rounded-lg border font-semibold cursor-pointer"
          onClick={() => void run(async (fids) => setPreview(await api.pharmacyPreview(fids, drugCategory)))}>{t.preview}</button>
        <button type="button" data-testid="pharmacy-server-audit" disabled={busy} className="px-3 min-h-10 py-2.5 rounded-lg border font-semibold cursor-pointer"
          onClick={() => void run(async (fids) => {
            if (!irbProtocol.trim()) throw new Error(t.needProtocol);
            setAudit(await api.privacyAudit({ exportCategory: category, outputFormat: 'json', irbProtocol, facilityIds: fids }));
          })}>{t.audit}</button>
        <button type="button" data-testid="pharmacy-server-create" disabled={busy} className="px-3 min-h-10 py-2.5 rounded-lg bg-teal-600 text-white font-bold cursor-pointer"
          onClick={() => void run(async (fids) => {
            if (!irbProtocol.trim() || !intendedUse.trim()) throw new Error(t.needProtocol);
            await api.createPharmacyExport({ exportCategory: category, irbProtocol, intendedUse, kAnonymityThreshold: Number(k), facilityIds: fids });
            setJobs((await api.listPharmacyExports()).items);
          })}>{t.create}</button>
      </div>
      {error && <div role="alert" className="p-2 rounded bg-red-50 dark:bg-red-950/40 text-red-800 dark:text-red-300">{error}</div>}
      {preview && (
        <div data-testid="pharmacy-server-preview-result" className="grid grid-cols-1 md:grid-cols-4 gap-3">
          <div><div className="font-semibold">{t.records}</div><div>{preview.recordCount}</div></div>
          {table('ATC / class', preview.byDrugCategory as Record<string, number>)}
          {table('Age band', preview.byAgeBand as Record<string, number>)}
          {table('Gender', preview.byGender as Record<string, number>)}
        </div>
      )}
      {audit && (
        <div data-testid="pharmacy-server-audit-result">
          {audit.auditId}: {audit.recordsAuditedCount} / {audit.totalPiiFieldsRemovedCount} ({audit.zeroPhiAttestation ? 'zero-PHI' : '-'})
        </div>
      )}
      {jobs && (
        <div data-testid="pharmacy-server-jobs">
          <div className="font-semibold">{t.jobs}</div>
          <ul>{jobs.map((j) => <li key={j.id}>{j.id} · {j.exportCategory} · {j.status}{j.errorCode ? ` (${j.errorCode})` : ''} · {j.recordCount}</li>)}</ul>
        </div>
      )}
    </section>
  );
};
