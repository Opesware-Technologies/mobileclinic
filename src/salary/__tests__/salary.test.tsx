/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D617: clinic salary configuration. All amounts are made up by the test.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SalarySetup } from '../../components/SalarySetup.tsx';
import { previewSalariesCsv, exportSalariesCsv } from '../salaryCsv.ts';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { setDemoSeedOverride } from '../../db/demoMode.ts';

const HEADER = 'employeeNumber,grade,baseSalaryXaf,onCallAllowanceXaf,clinicalRiskAllowanceXaf,transportHousingAllowanceXaf,otherAllowancesXaf,bonusXaf,deductionsXaf,overtimeRateXaf,effectiveDate';

describe('salary configuration', () => {
  beforeEach(() => { window.localStorage.clear(); setDemoSeedOverride(true); offlineDb.resetToDefault(); });
  afterEach(() => setDemoSeedOverride(null));

  it('starts with no salary configured for anybody', () => {
    expect(offlineDb.getSalaryProfiles()).toEqual([]);
    render(<SalarySetup role="admin" />);
    expect(screen.getAllByText('(Not set)').length).toBe(offlineDb.getStaffEmployees().length);
  });

  it('table editor saves a profile with its effective date; bad input is refused', async () => {
    const e = offlineDb.getStaffEmployees()[0];
    render(<SalarySetup role="admin" />);
    fireEvent.change(screen.getByLabelText(`Grade / scale ${e.employeeNumber}`), { target: { value: 'G-test' } });
    fireEvent.change(screen.getByLabelText(`Base salary ${e.employeeNumber}`), { target: { value: '12.5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save salaries' }));
    expect(screen.getByRole('alert')).toHaveTextContent(/whole number/);
    for (const label of ['Base salary', 'On-call allowance', 'Clinical risk allowance', 'Transport and housing', 'Other allowances', 'Bonus', 'Fixed deductions', 'Overtime rate per hour']) {
      fireEvent.change(screen.getByLabelText(`${label} ${e.employeeNumber}`), { target: { value: '10' } });
    }
    fireEvent.change(screen.getByLabelText(`Effective date ${e.employeeNumber}`), { target: { value: '2026-01-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save salaries' }));
    await waitFor(() => expect(offlineDb.getSalaryProfile(e.id)).toMatchObject({ grade: 'G-test', baseSalaryXaf: 10, effectiveDate: '2026-01-01' }));
  });

  it('CSV preview accepts, classifies and rejects with reasons; export round-trips', () => {
    const [a, b] = offlineDb.getStaffEmployees();
    const csv = [HEADER, `${a.employeeNumber},G1,1,2,3,4,5,6,7,8,2026-02-01`, `${b.employeeNumber},G1,1,2,3,4,5,6,7,,2026-02-01`, 'NOPE,G1,1,2,3,4,5,6,7,8,2026-02-01',
      `${a.employeeNumber},G1,1,2,3,4,5,6,7,8,2026-02-01`, `${b.employeeNumber},G1,1,2,3,4,5,6,7,8,31/12/2026`].join('\n');
    const p = previewSalariesCsv(csv, offlineDb.getStaffEmployees(), []);
    expect(p.counts).toEqual({ create: 1, update: 0, unchanged: 0, rejected: 4 });
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/nothing is defaulted/);
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/unknown employee/);
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/duplicate employee/);
    expect(p.rejected.map((r) => r.reason).join('|')).toMatch(/effectiveDate/);
    const saved = offlineDb.upsertSalaryProfile({ ...p.accepted[0].profile });
    const again = previewSalariesCsv(exportSalariesCsv(offlineDb.getStaffEmployees(), [saved]), offlineDb.getStaffEmployees(), [saved]);
    expect(again.counts.unchanged).toBe(1);
  });

  it('screen CSV import is gated on a preview and non-admins cannot edit', async () => {
    const a = offlineDb.getStaffEmployees()[0];
    const { unmount } = render(<SalarySetup role="admin" />);
    expect(screen.getByRole('button', { name: 'Apply accepted rows' })).toBeDisabled();
    fireEvent.change(screen.getByLabelText('Paste CSV'), { target: { value: `${HEADER}\n${a.employeeNumber},G9,1,2,3,4,5,6,7,8,2026-03-01` } });
    fireEvent.click(screen.getByRole('button', { name: 'Preview' }));
    expect(screen.getByTestId('salary-preview')).toHaveTextContent('Accepted: 1');
    fireEvent.click(screen.getByRole('button', { name: 'Apply accepted rows' }));
    await waitFor(() => expect(offlineDb.getSalaryProfile(a.id)?.grade).toBe('G9'));
    unmount();
    render(<SalarySetup role="clinician" />);
    expect(screen.queryByRole('button', { name: 'Save salaries' })).toBeNull();
  });
});
