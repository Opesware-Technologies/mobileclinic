/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the payroll tab (payslips list + generate).
 *  - mode 'offline' (flag api.workforce OFF or runtime missing): the screen uses offlineDb exactly as before.
 *  - mode 'api': typed workforce client. Payslip amounts (CNPS, IRPP, CAC, ...) are computed by the SERVER; the client sends only
 *    whole-XAF salary inputs and never recalculates. Reads fall back to the offline copy only with a visible banner; writes never do.
 */
import { useCallback, useState } from 'react';
import type { PayrollSlipRecord, StaffEmployee as UiStaff } from '../types/index';
import { collectAll } from './apiCommon';
import { createWorkforceApi, type Payslip, type StaffEmployee } from './workforceApi';
import { useModuleApi, useIdempotencyKeys, useApiLoad, isWholeXaf } from './dataSourceCommon';

export type WorkforceApi = ReturnType<typeof createWorkforceApi>;

export function toUiPayslip(p: Payslip): PayrollSlipRecord {
  return {
    id: p.id, payslipNumber: p.payslipNumber, employeeId: p.employeeId, employeeNumber: p.employeeNumber ?? '', employeeName: p.employeeName ?? '',
    role: p.role ?? '', department: p.department ?? '', contractType: p.contractType ?? '', cnpsMatricule: p.cnpsMatricule ?? '',
    periodMonth: p.periodMonth, baseSalaryXaf: p.baseSalaryXaf ?? 0, onCallAllowanceXaf: p.onCallAllowanceXaf ?? 0,
    clinicalRiskAllowanceXaf: p.clinicalRiskAllowanceXaf ?? 0, transportHousingAllowanceXaf: p.transportHousingAllowanceXaf ?? 0,
    grossSalaryXaf: p.grossSalaryXaf ?? 0, cnpsPvidEmployeeXaf: p.cnpsPvidEmployeeXaf ?? 0, irppTaxXaf: p.irppTaxXaf ?? 0, cacSurtaxXaf: p.cacSurtaxXaf ?? 0,
    creditFoncierEmployeeXaf: p.creditFoncierEmployeeXaf ?? 0, ravTaxXaf: p.ravTaxXaf ?? 0, tdlTaxXaf: p.tdlTaxXaf ?? 0,
    totalEmployeeDeductionsXaf: p.totalEmployeeDeductionsXaf ?? 0, cnpsFamilyAllowanceEmployerXaf: p.cnpsFamilyAllowanceEmployerXaf ?? 0,
    cnpsPvidEmployerXaf: p.cnpsPvidEmployerXaf ?? 0, cnpsWorkInjuryEmployerXaf: p.cnpsWorkInjuryEmployerXaf ?? 0,
    totalEmployerCnpsXaf: p.totalEmployerCnpsXaf ?? 0, netPayableXaf: p.netPayableXaf, paymentMethod: p.paymentMethod ?? '',
    dipeDeclared: p.dipeDeclared, status: p.status, generatedAt: p.generatedAt ?? '',
  };
}

export function toUiStaffLite(s: StaffEmployee): UiStaff {
  return {
    id: s.id, employeeNumber: s.employeeNumber, fullName: s.fullName, role: s.role, systemAppRole: s.systemAppRole ?? 'clinician',
    department: s.department ?? 'Clinical OPD', contractType: s.contractType ?? 'Permanent (CDI)', onmcLicenseNumber: s.onmcLicenseNumber ?? '',
    licenseExpiryDate: s.licenseExpiryDate ?? '', hireDate: s.hireDate ?? '', phone: s.phone ?? '', email: s.email ?? '', status: s.status as UiStaff['status'],
    emergencyContact: s.emergencyContact ?? '', annualLeaveDaysRemaining: s.annualLeaveDaysRemaining ?? 0,
  };
}

export interface PayrollSnapshot { slips: PayrollSlipRecord[]; staff: UiStaff[] }
export interface PayslipForm { employeeId: string; periodMonth: string; baseSalaryXaf: number; onCallAllowanceXaf: number; clinicalRiskAllowanceXaf: number; transportHousingAllowanceXaf: number; paymentMethod: string }

export function usePayrollSource() {
  const api = useModuleApi('workforce', createWorkforceApi);
  const keys = useIdempotencyKeys();
  const [tick, setTick] = useState(0);
  const { data, loadError } = useApiLoad<PayrollSnapshot>(api, api ? async () => {
    const [slips, staff] = await Promise.all([
      collectAll((cursor) => api.listPayslips({ cursor, limit: 200 })),
      collectAll((cursor) => api.listStaffEmployees({ cursor, limit: 200 })),
    ]);
    return { slips: slips.map(toUiPayslip), staff: staff.map(toUiStaffLite) };
  } : null, tick);

  const generate = useCallback(async (f: PayslipForm): Promise<PayrollSlipRecord> => {
    if (!api) throw new Error('The workforce API is not enabled for this tenant.');
    for (const [label, v] of [['Base salary', f.baseSalaryXaf], ['On-call allowance', f.onCallAllowanceXaf], ['Clinical risk allowance', f.clinicalRiskAllowanceXaf], ['Transport/housing allowance', f.transportHousingAllowanceXaf]] as const) {
      if (!isWholeXaf(v)) throw new Error(`${label} must be a whole number of XAF; decimals are not accepted.`);
    }
    const out = await api.generatePayslip(f, keys.keyFor(f)); keys.done(f); setTick((n) => n + 1);
    return toUiPayslip(out);
  }, [api, keys]);

  return { mode: (api ? 'api' : 'offline') as 'api' | 'offline', api, snapshot: data, loadError, generate };
}
