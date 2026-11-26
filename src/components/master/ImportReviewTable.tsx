/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ImportReviewTable: reviews a dry-run of POST /catalogue-items/reconcile-import row by row before anything is written.
 * Each row gets ONE decision in a single select: link to one of its master candidates, add as new (pending review), or skip.
 * Server 'link' rows start linked to their best candidate, 'new' rows start as new, 'review' rows start undecided and must be chosen.
 * Rows the server already refused (rejected / duplicate / unchanged) are shown with their reason and cannot be changed.
 * "Import" re-sends the same file with dryRun=false and the decisions. ImportFromFile wraps file choice + dry run + this table.
 */
import React, { useMemo, useRef, useState } from 'react';
import { FileSpreadsheet, Upload } from 'lucide-react';
import { Badge, Button, EmptyState, Table, controlCls } from '../ui';
import { Pagination, usePagination } from '../ui/list';
import { toProblemInfo } from '../../api/apiCommon';
import {
  MAX_IMPORT_BYTES, masterItemDetail, readImportFile,
  type ImportDecision, type MasterCatalogueApi, type ReconcileRequest, type ReconcileResult, type ReconcileRow,
} from '../../api/masterCatalogueApi';
import { mcT } from '../../i18n/masterCatalogue';
import { pct } from './MasterItemPicker';

export const HIGH_CONFIDENCE = 0.92;
type Choice = { action: 'link' | 'new' | 'skip'; masterItemId?: string } | null;
const locked = (r: ReconcileRow) => r.status === 'rejected' || r.status === 'duplicate' || r.status === 'unchanged';

export function initialChoice(r: ReconcileRow): Choice {
  if (locked(r) || r.action === 'skip') return { action: 'skip' };
  if (r.action === 'link') { const id = r.masterItemId ?? r.candidates[0]?.item.id; return id ? { action: 'link', masterItemId: id } : null; }
  if (r.action === 'new') return { action: 'new' };
  return null; // review: the person decides
}
const encode = (c: Choice) => (!c ? '' : c.action === 'link' ? `link:${c.masterItemId}` : c.action);
const decode = (v: string): Choice => (!v ? null : v.startsWith('link:') ? { action: 'link', masterItemId: v.slice(5) } : { action: v as 'new' | 'skip' });

export interface ImportReviewTableProps {
  api: Pick<MasterCatalogueApi, 'reconcileImport'>;
  source: Pick<ReconcileRequest, 'fileName' | 'csv' | 'xlsxBase64'>;
  preview: ReconcileResult;
  onDone?: (result: ReconcileResult) => void;
  language?: string;
}

export const ImportReviewTable: React.FC<ImportReviewTableProps> = ({ api, source, preview, onDone, language = 'en' }) => {
  const t = mcT(language);
  const [choices, setChoices] = useState<Record<number, Choice>>(() => Object.fromEntries(preview.rows.map((r) => [r.row, initialChoice(r)])));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<ReconcileResult | null>(null);
  const pager = usePagination(preview.rows, { pageSize: 20 });

  const counts = useMemo(() => {
    const c = { link: 0, new: 0, skip: 0, open: 0, rejected: 0 };
    for (const r of preview.rows) {
      if (locked(r)) { if (r.status === 'rejected') c.rejected++; else c.skip++; continue; }
      const ch = choices[r.row];
      if (!ch) c.open++; else c[ch.action]++;
    }
    return c;
  }, [preview.rows, choices]);

  const highConfidence = preview.rows.filter((r) => !locked(r) && (r.candidates[0]?.score ?? 0) >= HIGH_CONFIDENCE
    && encode(choices[r.row]) !== `link:${r.candidates[0].item.id}`);
  const acceptHigh = () => setChoices((prev) => {
    const next = { ...prev };
    for (const r of highConfidence) next[r.row] = { action: 'link', masterItemId: r.candidates[0].item.id };
    return next;
  });

  const commit = async () => {
    if (counts.open > 0) { setError(t('Every row needs a decision before import.')); return; }
    setBusy(true); setError(null);
    const decisions: ImportDecision[] = preview.rows.filter((r) => !locked(r)).map((r) => {
      const c = choices[r.row]!;
      return c.action === 'link' ? { row: r.row, action: 'link', masterItemId: c.masterItemId } : { row: r.row, action: c.action };
    });
    try {
      const res = await api.reconcileImport({ ...source, dryRun: false, decisions });
      setDone(res); onDone?.(res);
    } catch (e) { setError(toProblemInfo(e).message); }
    finally { setBusy(false); }
  };

  if (done) {
    return (
      <div role="status" className="p-4 rounded-xl border border-emerald-200 bg-emerald-50 text-sm text-emerald-900" data-testid="import-review-done">
        {t('Imported: {c} added, {l} linked, {p} sent for review, {s} skipped, {r} rejected.', { c: done.created, l: done.linked, p: done.proposed, s: done.skipped, r: done.rejected })}
      </div>
    );
  }

  const actionable = preview.rows.length - counts.rejected - preview.rows.filter((r) => locked(r) && r.status !== 'rejected').length;
  return (
    <div className="space-y-4" data-testid="import-review">
      <dl className="flex flex-wrap gap-x-6 gap-y-2 text-sm" data-testid="import-counts">
        {([['Rows to link', counts.link, 'text-emerald-700'], ['New, pending review', counts.new, 'text-blue-700'], ['Undecided', counts.open, counts.open ? 'text-amber-700' : 'text-slate-900'],
          ['Skipped', counts.skip, 'text-slate-900'], ...(counts.rejected ? [['Rejected', counts.rejected, 'text-red-700'] as const] : [])] as const).map(([label, n, cls]) => (
          <div key={label} className="flex items-baseline gap-2"><dt className="text-slate-600">{t(label)}</dt><dd className={`text-xl font-semibold tabular-nums ${cls}`}>{n}</dd></div>
        ))}
      </dl>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button tone="plain" onClick={acceptHigh} disabled={highConfidence.length === 0} data-testid="accept-high">
          {t('Accept all high-confidence matches')}{highConfidence.length > 0 && <span className="tabular-nums"> ({highConfidence.length})</span>}
        </Button>
        <Button onClick={commit} busy={busy} disabled={counts.open > 0 || actionable === 0} data-testid="import-commit">
          {t('Import {n} rows', { n: counts.link + counts.new })}
        </Button>
      </div>
      {error && <div role="alert" className="p-3 rounded-lg border border-red-200 bg-red-50 text-sm text-red-800">{error}</div>}
      <Table label={t('Import')}>
        <thead><tr>
          <th scope="col">{t('Row')}</th><th scope="col">{t('Name in file')}</th><th scope="col">{t('Type')}</th>
          <th scope="col">{t('Match')}</th><th scope="col" className="min-w-64">{t('Action')}</th>
        </tr></thead>
        <tbody>
          {pager.pageItems.map((r) => {
            const ch = choices[r.row];
            const top = r.candidates[0];
            const linked = ch?.action === 'link' ? r.candidates.find((c) => c.item.id === ch.masterItemId) ?? top : null;
            return (
              <tr key={r.row} data-testid="import-row" className="min-h-11">
                <td className="tabular-nums text-slate-500">{r.row}</td>
                <td><span className="text-slate-900">{r.name}</span>{r.code && <span className="block text-xs text-slate-500">{r.code}</span>}</td>
                <td className="text-slate-600">{r.kind}</td>
                <td>
                  {locked(r) ? <Badge tone={r.status === 'rejected' ? 'danger' : 'neutral'}>{r.reason ?? (r.status === 'unchanged' ? t('Already in your list (unchanged)') : t('Duplicate row'))}</Badge>
                    : linked ? <span className="flex flex-wrap items-center gap-1.5"><span className="text-slate-900">{linked.item.name}</span><Badge tone={linked.score >= HIGH_CONFIDENCE ? 'ok' : 'info'}><span className="tabular-nums">{pct(linked.score)}</span></Badge></span>
                    : ch?.action === 'new' ? <Badge tone="warn">{t('Pending review')}</Badge>
                    : ch?.action === 'skip' ? <span className="text-slate-500">{t('Skip')}</span>
                    : <Badge tone="warn">{t('Needs a choice')}</Badge>}
                </td>
                <td>
                  {locked(r) ? <span className="text-slate-500">{t('Skip')}</span> : (
                    <select className={`${controlCls} h-10`} aria-label={`${t('Action')}: ${r.name}`} value={encode(ch)}
                      onChange={(e) => setChoices((p) => ({ ...p, [r.row]: decode(e.target.value) }))}>
                      <option value="" disabled>{r.candidates.length ? t('Choose a match') : t('No candidate')}</option>
                      {r.candidates.map((c) => {
                        const d = masterItemDetail(c.item);
                        return <option key={c.item.id} value={`link:${c.item.id}`}>{`${t('Link')}: ${c.item.name}${d ? ` (${d})` : ''} · ${pct(c.score)}`}</option>;
                      })}
                      <option value="new">{t('Add as new (pending review)')}</option>
                      <option value="skip">{t('Skip')}</option>
                    </select>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </Table>
      <Pagination {...pager.bar} language={language} />
    </div>
  );
};

/** File chooser -> dry run -> ImportReviewTable. */
export const ImportFromFile: React.FC<{ api: Pick<MasterCatalogueApi, 'reconcileImport'>; language?: string; onDone?: (r: ReconcileResult) => void }> = ({ api, language = 'en', onDone }) => {
  const t = mcT(language);
  const input = useRef<HTMLInputElement>(null);
  const [source, setSource] = useState<Pick<ReconcileRequest, 'fileName' | 'csv' | 'xlsxBase64'> | null>(null);
  const [preview, setPreview] = useState<ReconcileResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const choose = async (file: File | undefined) => {
    if (!file) return;
    setError(null); setPreview(null);
    if (file.size > MAX_IMPORT_BYTES) { setError(t('The file is larger than 2 MB.')); return; }
    setBusy(true);
    try {
      const src = await readImportFile(file);
      setSource(src);
      setPreview(await api.reconcileImport({ ...src, dryRun: true }));
    } catch (e) { setError(toProblemInfo(e).message); }
    finally { setBusy(false); if (input.current) input.current.value = ''; }
  };
  const reset = () => { setSource(null); setPreview(null); setError(null); };

  return (
    <div className="space-y-4">
      <input ref={input} type="file" accept=".xlsx,.xls,.csv,text/csv" className="sr-only" aria-label={t('Choose a file')} data-testid="import-file"
        onChange={(e) => void choose(e.target.files?.[0])} />
      {!preview && (
        <EmptyState icon={<FileSpreadsheet className="w-6 h-6" />} title={busy ? t('Checking the file…') : t('Import from Excel')}
          body={t('Columns: kind, name, code, tariff code, active. Excel (.xlsx) or CSV, up to 2000 rows.')}
          action={<Button onClick={() => input.current?.click()} busy={busy}><Upload className="w-4 h-4" aria-hidden="true" />{t('Choose a file')}</Button>} />
      )}
      {error && <div role="alert" className="p-3 rounded-lg border border-red-200 bg-red-50 text-sm text-red-800">{error}</div>}
      {preview && source && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-slate-600">
            <span className="inline-flex items-center gap-2"><FileSpreadsheet className="w-4 h-4" aria-hidden="true" />{source.fileName}</span>
            <Button tone="ghost" size="sm" onClick={reset}>{t('Start again')}</Button>
          </div>
          <ImportReviewTable api={api} source={source} preview={preview} onDone={onDone} language={language} />
        </>
      )}
    </div>
  );
};
