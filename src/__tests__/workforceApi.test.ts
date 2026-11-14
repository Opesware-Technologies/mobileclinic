import { describeClient, type Row } from './apiHarness';
import { createWorkforceApi } from '../api/workforceApi';

type A = ReturnType<typeof createWorkforceApi>;
const B = '/api/v1/workforce';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listStaffEmployees', call: (a) => a.listStaffEmployees({ status: 'active', department: 'd', q: 'x' }), method: 'GET', path: `${B}/staff-employees?status=active&department=d&q=x`, idem: false },
  { name: 'onboardStaffEmployee', call: (a) => a.onboardStaffEmployee(body), method: 'POST', path: `${B}/staff-employees`, idem: true, body: { x: 1 } },
  { name: 'getStaffEmployee', call: (a) => a.getStaffEmployee('e1'), method: 'GET', path: `${B}/staff-employees/e1`, idem: false },
  { name: 'updateStaffEmployee', call: (a) => a.updateStaffEmployee('e1', body), method: 'PUT', path: `${B}/staff-employees/e1`, idem: false, body: { x: 1 } },
  { name: 'offboardStaffEmployee', call: (a) => a.offboardStaffEmployee('e1'), method: 'POST', path: `${B}/staff-employees/e1/offboard`, idem: false },
  { name: 'listPayslips', call: (a) => a.listPayslips({ employeeId: 'e1', periodMonth: '2026-10', status: 'draft' }), method: 'GET', path: `${B}/payslips?employeeId=e1&periodMonth=2026-10&status=draft`, idem: false },
  { name: 'generatePayslip', call: (a) => a.generatePayslip(body), method: 'POST', path: `${B}/payslips`, idem: true, body: { x: 1 } },
  { name: 'getPayslip', call: (a) => a.getPayslip('p1'), method: 'GET', path: `${B}/payslips/p1`, idem: false },
  { name: 'approvePayslip', call: (a) => a.approvePayslip('p1'), method: 'POST', path: `${B}/payslips/p1/approval`, idem: false },
  { name: 'markPayslipPaid', call: (a) => a.markPayslipPaid('p1'), method: 'POST', path: `${B}/payslips/p1/payment`, idem: false },
  { name: 'declarePayslipDipe', call: (a) => a.declarePayslipDipe('p1'), method: 'POST', path: `${B}/payslips/p1/dipe-declaration`, idem: false },
];
describeClient('workforce', (c) => createWorkforceApi(c), rows, { idemRetry: (a, k) => a.generatePayslip(body, k) });
