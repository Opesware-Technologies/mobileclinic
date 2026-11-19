/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Building blocks for the finance screens: a plain report table (neutral surface, 14px body, horizontal scroll only inside the table on narrow
 * screens), CSV export (RFC 4180, spreadsheet-formula safe) and print. Amounts are displayed exactly as the server returned them (whole XAF).
 */
import React, { useId } from 'react';
import { DocumentFooter, DocumentHeader, PrintStyle, printNode } from './documentAdapter';

export type Cell = string | number | boolean | null | undefined;
export interface Column { key: string; label: string; numeric?: boolean }

export const fmtXaf = (n: number | null | undefined) => (n === null || n === undefined ? '—' : `${n.toLocaleString('fr-FR').replace(/ | /g, ' ')} XAF`);

export function csvCell(v: Cell): string {
  if (v === null || v === undefined) return '';
  if (typeof v === 'number' || typeof v === 'boolean') return String(v);
  let s = v;
  if (s.length > 0 && '=+-@\t\r'.includes(s[0])) s = `'${s}`;
  return /[",\n\r]/.test(s) || s.startsWith("'") ? `"${s.replace(/"/g, '""')}"` : s;
}

export function toCsv(columns: Column[], rows: Record<string, Cell>[]): string {
  return [columns.map((c) => csvCell(c.label)).join(','), ...rows.map((r) => columns.map((c) => csvCell(r[c.key])).join(','))].join('\r\n') + '\r\n';
}

export function downloadCsv(name: string, csv: string) {
  if (typeof URL.createObjectURL !== 'function') return;
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url; a.download = `${name}.csv`; a.click();
  URL.revokeObjectURL(url);
}

export const btn = 'min-h-[40px] px-3 py-2 rounded-lg border border-slate-300 bg-white text-sm font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-60';
export const primaryBtn = 'min-h-[40px] px-3 py-2 rounded-lg bg-slate-900 text-sm font-semibold text-white hover:bg-slate-800 disabled:opacity-60';
export const input = 'min-h-[40px] border border-slate-300 rounded-lg px-2 py-1 bg-white text-sm text-slate-900';

export const LabeledInput: React.FC<{ label: string; value: string; onChange: (v: string) => void; type?: string; options?: { value: string; label: string }[] }> = ({ label, value, onChange, type = 'text', options }) => {
  const id = useId();
  return (
    <div className="flex flex-col gap-1 min-w-0">
      <label htmlFor={id} className="text-sm font-medium text-slate-800">{label}</label>
      {options ? (
        <select id={id} className={input} value={value} onChange={(e) => onChange(e.target.value)}>
          {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      ) : <input id={id} type={type} className={input} value={value} onChange={(e) => onChange(e.target.value)} />}
    </div>
  );
};

/** A report: title, the table, totals row and the CSV / print actions. */
export const ReportTable: React.FC<{ id: string; title: string; subtitle?: string; columns: Column[]; rows: Record<string, Cell>[]; totals?: Record<string, Cell>; language?: string; emptyText: string; csvName: string }> =
  ({ id, title, subtitle, columns, rows, totals, language, emptyText, csvName }) => {
    const fr = language === 'fr';
    const all = totals ? [...rows, totals] : rows;
    const show = (c: Column, v: Cell) => (c.numeric && typeof v === 'number' ? fmtXaf(v) : v === null || v === undefined || v === '' ? '—' : String(v));
    return (
      <div className="space-y-2">
        <PrintStyle />
        <div className="flex flex-wrap gap-2">
          <button type="button" className={btn} onClick={() => downloadCsv(csvName, toCsv(columns, all))} disabled={rows.length === 0}>{fr ? 'Exporter CSV' : 'Export CSV'}</button>
          <button type="button" className={btn} onClick={() => printNode(id)} disabled={rows.length === 0}>{fr ? 'Imprimer / PDF' : 'Print / PDF'}</button>
        </div>
        <div id={id} className="bg-white">
          <DocumentHeader title={title} subtitle={subtitle} language={language} />
          {rows.length === 0 ? <p className="text-sm text-slate-700 py-3">{emptyText}</p> : (
            <div className="overflow-x-auto max-w-full">
              <table className="min-w-full text-sm text-slate-900 border-collapse">
                <thead><tr>{columns.map((c) => <th key={c.key} scope="col" className={`px-2 py-2 border-b border-slate-300 font-semibold whitespace-nowrap ${c.numeric ? 'text-right' : 'text-left'}`}>{c.label}</th>)}</tr></thead>
                <tbody>
                  {rows.map((r, i) => <tr key={i} className="border-b border-slate-100">{columns.map((c) => <td key={c.key} className={`px-2 py-2 ${c.numeric ? 'text-right tabular-nums whitespace-nowrap' : ''}`}>{show(c, r[c.key])}</td>)}</tr>)}
                </tbody>
                {totals && <tfoot><tr className="font-semibold">{columns.map((c) => <td key={c.key} className={`px-2 py-2 border-t border-slate-400 ${c.numeric ? 'text-right tabular-nums whitespace-nowrap' : ''}`}>{show(c, totals[c.key])}</td>)}</tr></tfoot>}
              </table>
            </div>
          )}
          <DocumentFooter language={language} />
        </div>
      </div>
    );
  };
