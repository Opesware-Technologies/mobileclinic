/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Generic viewer for the clinical and operational reports: the reports the caller's role may run, date/facility filters, table, CSV export and print.
 * Reports without a data source are listed as such and are not run; nothing is computed in the browser.
 */
import React, { useEffect, useMemo, useState } from 'react';
import { createReportsApi, cellText, type ReportsApi, type ReportCatalogue, type ReportResult } from '../../api/reportsApi';
import { useModuleApi, problemMessage } from '../../api/moduleSource';

type Lang = 'en' | 'fr';

const L = {
  en: { title: 'Reports', off: 'Reports run on the server (api.analytics_bi), which is OFF for this tenant.', report: 'Report', from: 'From', to: 'To', facility: 'Facility (optional)',
    run: 'Run report', running: 'Running…', csv: 'Export CSV', print: 'Print', none: 'No data source', noRows: 'No rows for this range.', truncated: 'Only the first rows are shown; narrow the range.',
    suppressed: 'Counts below {n} are hidden to protect patient privacy.', loading: 'Loading reports…', notLoaded: 'Reports could not be loaded', notRun: 'Report not run' },
  fr: { title: 'Rapports', off: "Les rapports s'exécutent sur le serveur (api.analytics_bi), désactivé pour ce client.", report: 'Rapport', from: 'Du', to: 'Au', facility: 'Établissement (facultatif)',
    run: 'Exécuter', running: 'Exécution…', csv: 'Exporter CSV', print: 'Imprimer', none: 'Aucune source de données', noRows: 'Aucune ligne pour cette période.', truncated: 'Seules les premières lignes sont affichées ; réduisez la période.',
    suppressed: 'Les effectifs inférieurs à {n} sont masqués pour protéger la confidentialité.', loading: 'Chargement des rapports…', notLoaded: 'Rapports non chargés', notRun: 'Rapport non exécuté' },
};

function isoDay(d: Date): string { return d.toISOString().slice(0, 10); }

export interface ReportViewerProps { language?: string; /** test seam */ api?: ReportsApi | null }

export const ReportViewer: React.FC<ReportViewerProps> = ({ language = 'en', api: injected }) => {
  const lang: Lang = language === 'fr' ? 'fr' : 'en';
  const t = L[lang];
  const moduleApi = useModuleApi('analytics_bi', createReportsApi);
  const api = injected === undefined ? moduleApi : injected;
  const [catalogue, setCatalogue] = useState<ReportCatalogue | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [reportId, setReportId] = useState('');
  const today = useMemo(() => new Date(), []);
  const [from, setFrom] = useState(isoDay(new Date(today.getFullYear(), today.getMonth(), 1)));
  const [to, setTo] = useState(isoDay(today));
  const [facilityId, setFacilityId] = useState('');
  const [busy, setBusy] = useState<'run' | 'csv' | null>(null);
  const [result, setResult] = useState<ReportResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!api) return;
    let live = true;
    api.catalogue().then((c) => { if (!live) return; setCatalogue(c); setReportId((id) => id || (c.reports.find((r) => r.dataSource)?.id ?? '')); },
      (e) => { if (live) setLoadError(problemMessage(e)); });
    return () => { live = false; };
  }, [api]);

  if (!api) return <div className="max-w-5xl mx-auto p-4"><div role="status" className="p-4 rounded-lg border border-slate-300 bg-white text-sm text-slate-800">{t.off}</div></div>;

  const def = catalogue?.reports.find((r) => r.id === reportId) ?? null;
  const filters = { from, to, facilityId };
  const title = (r: { titleEn: string; titleFr: string }) => (lang === 'fr' ? r.titleFr : r.titleEn);

  const run = (e: React.FormEvent) => {
    e.preventDefault();
    if (!def || !def.dataSource || busy) return;
    setBusy('run'); setError(null); setResult(null);
    api.run(def.id, filters).then(setResult, (err) => setError(`${t.notRun}: ${problemMessage(err)}`)).finally(() => setBusy(null));
  };

  const exportCsv = () => {
    if (!def || busy) return;
    setBusy('csv'); setError(null);
    api.csv(def.id, filters, lang).then((text) => {
      const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url; a.download = `${def.id}_${from}_${to}.csv`;
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 0);
    }, (err) => setError(`${t.notRun}: ${problemMessage(err)}`)).finally(() => setBusy(null));
  };

  const input = 'mt-1 block w-full rounded border border-slate-400 bg-white px-2 py-2 text-sm text-slate-900';
  const btn = 'rounded border px-3 py-2 text-sm font-semibold disabled:opacity-60';

  return (
    <div className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-sm text-slate-900" lang={lang}>
      <h1 className="text-xl font-bold">{t.title}</h1>
      {loadError && <div role="alert" className="p-3 rounded border border-red-300 bg-white text-red-800">{t.notLoaded}: {loadError}</div>}
      {!catalogue && !loadError && <div role="status">{t.loading}</div>}
      {catalogue && (
        <form onSubmit={run} className="grid gap-3 md:grid-cols-4 items-end print:hidden" aria-label={t.title}>
          <label className="md:col-span-4 block">{t.report}
            <select className={input} value={reportId} onChange={(e) => { setReportId(e.target.value); setResult(null); setError(null); }}>
              {catalogue.reports.map((r) => <option key={r.id} value={r.id}>{title(r)}{r.dataSource ? '' : ` — ${t.none}`}</option>)}
            </select>
          </label>
          <label className="block">{t.from}<input type="date" required className={input} value={from} onChange={(e) => setFrom(e.target.value)} /></label>
          <label className="block">{t.to}<input type="date" required className={input} value={to} onChange={(e) => setTo(e.target.value)} /></label>
          <label className="block">{t.facility}<input className={input} value={facilityId} onChange={(e) => setFacilityId(e.target.value)} /></label>
          <div className="flex flex-wrap gap-2">
            <button type="submit" className={`${btn} border-teal-800 bg-teal-800 text-white`} disabled={!def?.dataSource || !!busy} aria-busy={busy === 'run'}>{busy === 'run' ? t.running : t.run}</button>
            <button type="button" className={`${btn} border-slate-400 bg-white`} disabled={!def?.dataSource || !!busy} aria-busy={busy === 'csv'} onClick={exportCsv}>{t.csv}</button>
            <button type="button" className={`${btn} border-slate-400 bg-white`} disabled={!result} onClick={() => window.print()}>{t.print}</button>
          </div>
        </form>
      )}
      {def && !def.dataSource && <div role="status" className="p-3 rounded border border-slate-300 bg-white"><strong>{t.none}.</strong> {def.noDataSourceReason}</div>}
      {error && <div role="alert" className="p-3 rounded border border-red-300 bg-white text-red-800">{error}</div>}
      {result && (
        <section aria-label={title(result)} className="space-y-2">
          <h2 className="text-lg font-semibold">{title(result)} <span className="font-normal text-slate-700">{result.from} – {result.to}{result.facilityId ? ` · ${result.facilityId}` : ''}</span></h2>
          {result.columns.some((c) => c.suppressible) && <p className="text-slate-700">{t.suppressed.replace('{n}', String(result.minCellSize))}</p>}
          {result.truncated && <p role="status" className="text-amber-800">{t.truncated}</p>}
          {result.rows.length === 0 ? <p>{t.noRows}</p> : (
            <div className="overflow-x-auto border border-slate-300 rounded">
              <table className="min-w-full text-sm">
                <thead className="bg-slate-100"><tr>{result.columns.map((c) => <th key={c.key} scope="col" className="px-3 py-2 text-left font-semibold">{lang === 'fr' ? c.labelFr : c.labelEn}</th>)}</tr></thead>
                <tbody>{result.rows.map((r, i) => <tr key={i} className="border-t border-slate-200">{result.columns.map((c) => <td key={c.key} className="px-3 py-2">{cellText(r, c.key, result.minCellSize)}</td>)}</tr>)}</tbody>
              </table>
            </div>
          )}
          {result.notes.length > 0 && <ul className="list-disc pl-5 text-slate-700">{result.notes.map((n) => <li key={n}>{n}</li>)}</ul>}
        </section>
      )}
    </div>
  );
};

export default ReportViewer;
