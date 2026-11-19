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

export function createWorkforceApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/workforce');
  const step = (path: string, version: number, key?: string, body?: unknown) =>
    client.call<Payslip>('POST', `/api/v1/workforce${path}`, body, { 'If-Match': `"${version}"`, 'Idempotency-Key': key ?? crypto.randomUUID() });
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
    declarePayslipDipe: (id: string) => m.post<Payslip>(`/payslips/${enc(id)}/dipe-declaration`),
  };
}
