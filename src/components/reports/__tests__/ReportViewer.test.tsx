import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ReportViewer } from '../ReportViewer';
import { cellText, type ReportsApi, type ReportCatalogue, type ReportResult } from '../../../api/reportsApi';

const col = (key: string, suppressible = false) => ({ key, labelEn: key.toUpperCase(), labelFr: key + '-fr', suppressible });
const catalogue: ReportCatalogue = {
  minCellSizeFloor: 5, maxRows: 500, maxRangeDays: 366,
  reports: [
    { id: 'opd-morbidity', titleEn: 'OPD daily morbidity by ICD-10', titleFr: 'Morbidité', roles: ['admin'], parameters: [], columns: [col('icd10'), col('encounters', true)], dataSource: true },
    { id: 'stock-valuation', titleEn: 'Stock valuation', titleFr: 'Valorisation', roles: ['admin'], parameters: [], columns: [], dataSource: false, noDataSourceReason: 'Stock lots carry no unit cost.' },
  ],
};
const result: ReportResult = {
  reportId: 'opd-morbidity', titleEn: 'OPD daily morbidity by ICD-10', titleFr: 'Morbidité', from: '2026-03-01', to: '2026-03-31', minCellSize: 5,
  columns: [col('icd10'), col('encounters', true)], truncated: false, notes: ['note'],
  rows: [{ values: { icd10: 'B54', encounters: 10 }, suppressed: [] }, { values: { icd10: 'J06.9', encounters: null }, suppressed: ['encounters'] }],
};

function fakeApi(): ReportsApi {
  return { catalogue: vi.fn().mockResolvedValue(catalogue), run: vi.fn().mockResolvedValue(result), csv: vi.fn().mockResolvedValue('a,b\r\n') } as unknown as ReportsApi;
}

describe('ReportViewer', () => {
  it('shows the server numbers with suppressed cells as <min', async () => {
    const api = fakeApi();
    render(<ReportViewer api={api} />);
    await screen.findByRole('option', { name: 'OPD daily morbidity by ICD-10' });
    fireEvent.click(screen.getByRole('button', { name: 'Run report' }));
    await screen.findByText('B54');
    expect(screen.getByText('10')).toBeTruthy();
    expect(screen.getByText('<5')).toBeTruthy();
    expect((api.run as ReturnType<typeof vi.fn>).mock.calls[0][0]).toBe('opd-morbidity');
  });

  it('shows the reason for a report without a data source and does not run it', async () => {
    const api = fakeApi();
    render(<ReportViewer api={api} />);
    const select = await screen.findByRole('combobox');
    fireEvent.change(select, { target: { value: 'stock-valuation' } });
    expect(screen.getByText(/no unit cost/)).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Run report' }) as HTMLButtonElement).disabled).toBe(true);
    expect(api.run).not.toHaveBeenCalled();
  });

  it('says the module is off when the flag is off', () => {
    render(<ReportViewer api={null} />);
    expect(screen.getByRole('status').textContent).toMatch(/OFF/);
  });

  it('cellText formats suppressed and empty cells', () => {
    expect(cellText(result.rows[1], 'encounters', 5)).toBe('<5');
    expect(cellText({ values: { a: null }, suppressed: [] }, 'a', 5)).toBe('—');
  });
});
