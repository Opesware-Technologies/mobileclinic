/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the clinical and operational reports (/api/v1/clinical-reports), flag api.analytics_bi.
 * Read-only aggregates; small patient counts come back as null and are listed in the row's `suppressed` keys.
 * A report without a data source answers 409 with the reason; the viewer shows that reason and never a number.
 */
import type { components } from './generated/opes-v1';
import { type Client, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ReportCatalogue = S['ClinicalReportCatalogue'];
export type ReportDefinition = S['ClinicalReportDefinition'];
export type ReportColumn = S['ClinicalReportColumn'];
export type ReportRow = S['ClinicalReportRow'];
export type ReportResult = S['ClinicalReportResult'];

export interface ReportFilters { from: string; to: string; facilityId?: string }

function query(f: ReportFilters): Record<string, string> {
  const q: Record<string, string> = { from: f.from, to: f.to };
  if (f.facilityId && f.facilityId.trim()) q.facilityId = f.facilityId.trim();
  return q;
}

export function createReportsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/clinical-reports');
  return {
    /** Reports the caller's role may run (403 when it may run none). */
    catalogue: () => m.get<ReportCatalogue>(''),
    run: (id: string, f: ReportFilters) => m.get<ReportResult>(`/${enc(id)}`, query(f)),
    /** RFC 4180 CSV text (suppressed cells as "<n"). */
    csv: (id: string, f: ReportFilters, lang: 'en' | 'fr' = 'en') => m.get<string>(`/${enc(id)}`, { ...query(f), format: 'csv', lang }),
  };
}

export type ReportsApi = ReturnType<typeof createReportsApi>;

/** Display text of one cell: suppressed counts show as "<min", missing values as an em dash. */
export function cellText(row: ReportRow, key: string, minCellSize: number): string {
  if (row.suppressed.includes(key)) return `<${minCellSize}`;
  const v = (row.values as Record<string, unknown>)[key];
  if (v === null || v === undefined || v === '') return '—';
  return String(v);
}
