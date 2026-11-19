import { describe, it, expect } from 'vitest';
import { anyRole, effectiveRoles } from '../effectiveRoles';
import { payslipActions } from '../../components/finance/PayrollRunPanel';

describe('effectiveRoles (union of a multi-role user)', () => {
  it('uses every held role and falls back to the primary role', () => {
    expect(effectiveRoles('cashier', ['cashier', 'admin'])).toEqual(['cashier', 'admin']);
    expect(effectiveRoles('cashier', [])).toEqual(['cashier']);
    expect(effectiveRoles(undefined, undefined)).toEqual([]);
    expect(anyRole(effectiveRoles('cashier', ['cashier', 'admin']), ['admin', 'platform_admin'])).toBe(true);
    expect(anyRole(effectiveRoles('cashier', undefined), ['admin'])).toBe(false);
    expect(anyRole(['clinician', 'pharmacist'], (r) => r === 'pharmacist')).toBe(true);
  });
});

describe('payslip maker-checker actions', () => {
  const p = (status: string, preparedBy = 'u-hr') => ({ status: status as 'draft', preparedBy });
  it('preparer submits; checker approves, rejects and pays; never the preparer', () => {
    expect(payslipActions(p('draft'), ['hr_payroll'], 'u-hr').submit).toBe(true);
    expect(payslipActions(p('draft'), ['accountant'], 'u-acc').submit).toBe(false);
    expect(payslipActions(p('submitted'), ['hr_payroll'], 'u-hr2').approve).toBe(false);
    const acc = payslipActions(p('submitted'), ['accountant'], 'u-acc');
    expect([acc.approve, acc.reject, acc.blockedAsPreparer]).toEqual([true, true, false]);
    expect(payslipActions(p('approved'), ['accountant'], 'u-acc').pay).toBe(true);
    const self = payslipActions(p('submitted', 'u-boss'), ['admin', 'hr_payroll'], 'u-boss');
    expect([self.approve, self.reject, self.blockedAsPreparer]).toEqual([false, false, true]);
    expect(payslipActions(p('approved', 'u-boss'), ['admin'], 'u-boss').pay).toBe(false);
  });
});
