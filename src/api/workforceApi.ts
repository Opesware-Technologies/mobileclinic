/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the workforce module (/api/v1/workforce: staff records, staff shifts (list/schedule) and payslips).
 * Screens switch on api.workforce: components keep using the offline store
 * until api.workforce is ON for the tenant (default OFF). Payslip amounts come from the server's payroll rule; never recalculate in the client.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type StaffEmployee = S['StaffEmployee'];
export type StaffEmployeePage = S['StaffEmployeePage'];
export type StaffEmployeeRequest = S['StaffEmployeeRequest'];
export type StaffShiftRecord = S['StaffShift'];
export type StaffShiftPage = S['StaffShiftPage'];
export type StaffShiftRequest = S['StaffShiftRequest'];
export type Payslip = S['Payslip'];
export type PayslipPage = S['PayslipPage'];
export type PayslipRequest = S['PayslipRequest'];
export type PayrollRun = S['PayrollRun'];
export type PayrollRunPage = S['PayrollRunPage'];
export type PayrollAdjustment = S['PayrollAdjustment'];
export type PayrollAdjustmentRequest = S['PayrollAdjustmentRequest'];

export function createWorkforceApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/workforce');
  const step = (path: string, version: number, key?: string, body?: unknown) =>
    client.call<Payslip>('POST', `/api/v1/workforce${path}`, body, { 'If-Match': `"${version}"`, 'Idempotency-Key': key ?? crypto.randomUUID() });
  const runStep = (path: string, version: number, key?: string, body?: unknown) =>
    client.call<PayrollRun>('POST', `/api/v1/workforce${path}`, body, { 'If-Match': `"${version}"`, 'Idempotency-Key': key ?? crypto.randomUUID() });
  return {
    listStaffEmployees: (o: ListOptions & { status?: string; department?: string; q?: string } = {}) => m.get<StaffEmployeePage>('/staff-employees', o),
    onboardStaffEmployee: (input: StaffEmployeeRequest, key?: string) => m.create<StaffEmployee>('/staff-employees', input, key),
    getStaffEmployee: (id: string) => m.get<StaffEmployee>(`/staff-employees/${enc(id)}`),
    updateStaffEmployee: (id: string, input: StaffEmployeeRequest) => m.put<StaffEmployee>(`/staff-employees/${enc(id)}`, input),
    /** Replaces deletion: the record is kept. */
    offboardStaffEmployee: (id: string) => m.post<StaffEmployee>(`/staff-employees/${enc(id)}/offboard`),
    listStaffShifts: (o: ListOptions & { status?: string } = {}) => m.get<StaffShiftPage>('/staff-shifts', o),
    /** userId must be a real staff-employee id (pick from listStaffEmployees); never invented. */
    scheduleStaffShift: (input: StaffShiftRequest, key?: string) => m.create<StaffShiftRecord>('/staff-shifts', input, key),
    listPayslips: (o: ListOptions & { employeeId?: string; periodMonth?: string; status?: string } = {}) => m.get<PayslipPage>('/payslips', o),
    generatePayslip: (input: PayslipRequest, key?: string) => m.create<Payslip>('/payslips', input, key),
    getPayslip: (id: string) => m.get<Payslip>(`/payslips/${enc(id)}`),
    /** Maker-checker transitions (If-Match = payslip version, Idempotency-Key required). The preparer submits; a DIFFERENT person (admin or accountant) approves, rejects or pays. */
    submitPayslip: (id: string, version: number, key?: string) => step(`/payslips/${enc(id)}/submission`, version, key),
    approvePayslip: (id: string, version: number, key?: string) => step(`/payslips/${enc(id)}/approval`, version, key),
    rejectPayslip: (id: string, version: number, reason: string, key?: string) => step(`/payslips/${enc(id)}/rejection`, version, key, { reason }),
    markPayslipPaid: (id: string, version: number, key?: string) => step(`/payslips/${enc(id)}/payment`, version, key),
    /** Payroll runs (V60420): HR creates and submits the run of a period; a DIFFERENT person (admin or accountant) approves, rejects or pays the WHOLE run (If-Match = run version). */
    listPayrollRuns: (o: ListOptions & { periodMonth?: string; status?: string } = {}) => m.get<PayrollRunPage>('/payroll-runs', o),
    createPayrollRun: (input: { periodMonth: string; facilityId?: string | null }, key?: string) => m.create<PayrollRun>('/payroll-runs', input, key),
    getPayrollRun: (id: string) => m.get<PayrollRun>(`/payroll-runs/${enc(id)}`),
    listPayrollRunPayslips: (id: string) => m.get<PayslipPage>(`/payroll-runs/${enc(id)}/payslips`),
    submitPayrollRun: (id: string, version: number, key?: string) => runStep(`/payroll-runs/${enc(id)}/submission`, version, key),
    approvePayrollRun: (id: string, version: number, key?: string) => runStep(`/payroll-runs/${enc(id)}/approval`, version, key),
    rejectPayrollRun: (id: string, version: number, reason: string, key?: string) => runStep(`/payroll-runs/${enc(id)}/rejection`, version, key, { reason }),
    markPayrollRunPaid: (id: string, version: number, key?: string) => runStep(`/payroll-runs/${enc(id)}/payment`, version, key),
    /** Draft adjustment lines (If-Match = PAYSLIP version; 409 once the payslip is submitted). */
    listPayslipAdjustments: (payslipId: string) => m.get<{ items: PayrollAdjustment[] }>(`/payslips/${enc(payslipId)}/adjustments`),
    addPayslipAdjustment: (payslipId: string, version: number, input: PayrollAdjustmentRequest, key?: string) =>
      client.call<PayrollAdjustment>('POST', `/api/v1/workforce/payslips/${enc(payslipId)}/adjustments`, input, { 'If-Match': `"${version}"`, 'Idempotency-Key': key ?? crypto.randomUUID() }),
    removePayslipAdjustment: (payslipId: string, adjustmentId: string, version: number, reason: string, key?: string) =>
      client.call<PayrollAdjustment>('POST', `/api/v1/workforce/payslips/${enc(payslipId)}/adjustments/${enc(adjustmentId)}/removal`, { reason }, { 'If-Match': `"${version}"`, 'Idempotency-Key': key ?? crypto.randomUUID() }),
    declarePayslipDipe: (id: string) => m.post<Payslip>(`/payslips/${enc(id)}/dipe-declaration`),
  };
}
