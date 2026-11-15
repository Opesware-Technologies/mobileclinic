/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Salary configuration CSV (D617): export, and import with a preview of accepted / rejected rows with reasons. Nothing is guessed:
 * every amount and the effective date must be in the file. Statutory payroll rate logic is not touched here.
 */
import type { SalaryProfile, StaffEmployee } from '../types/index.ts';

export const SALARY_COLUMNS = ['employeeNumber', 'grade', 'baseSalaryXaf', 'onCallAllowanceXaf', 'clinicalRiskAllowanceXaf', 'transportHousingAllowanceXaf', 'otherAllowancesXaf', 'bonusXaf', 'deductionsXaf', 'overtimeRateXaf', 'effectiveDate'] as const;
type MoneyKey = Exclude<keyof SalaryProfile, 'employeeId' | 'grade' | 'effectiveDate' | 'updatedAt'>;
const MONEY = SALARY_COLUMNS.slice(2, 10) as unknown as readonly MoneyKey[];
export const MAX_SALARY_ROWS = 2000;

function split(line: string): string[] {
  const out: string[] = []; let cur = ''; let q = false;
  for (let i = 0; i < line.length; i++) {
    const c = line[i];
    if (q) { if (c === '"' && line[i + 1] === '"') { cur += '"'; i++; } else if (c === '"') q = false; else cur += c; }
    else if (c === '"') q = true; else if (c === ',') { out.push(cur); cur = ''; } else cur += c;
  }
  out.push(cur);
  return out.map((s) => s.trim());
}
const esc = (v: string | number) => { const s = String(v); return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; };

export function exportSalariesCsv(staff: StaffEmployee[], profiles: SalaryProfile[]): string {
  const byId = new Map(profiles.map((p) => [p.employeeId, p]));
  const lines: string[] = [SALARY_COLUMNS.join(',')];
  for (const e of staff) {
    const p = byId.get(e.id);
    if (!p) continue;
    lines.push([e.employeeNumber, p.grade, ...MONEY.map((k) => p[k] as number), p.effectiveDate].map(esc).join(','));
  }
  return lines.join('\n') + '\n';
}

export interface SalaryRow { line: number; profile: Omit<SalaryProfile, 'updatedAt'>; action: 'create' | 'update' | 'unchanged' }
export interface SalaryPreview { accepted: SalaryRow[]; rejected: Array<{ line: number; reason: string }>; counts: { create: number; update: number; unchanged: number; rejected: number } }

export function previewSalariesCsv(text: string, staff: StaffEmployee[], existing: SalaryProfile[]): SalaryPreview {
  const accepted: SalaryRow[] = []; const rejected: SalaryPreview['rejected'] = [];
  const lines = text.split(/\r?\n/).filter((l) => l.trim());
  const done = (): SalaryPreview => ({ accepted, rejected, counts: {
    create: accepted.filter((r) => r.action === 'create').length, update: accepted.filter((r) => r.action === 'update').length,
    unchanged: accepted.filter((r) => r.action === 'unchanged').length, rejected: rejected.length } });
  if (!lines.length) { rejected.push({ line: 0, reason: 'Nothing to import.' }); return done(); }
  const header = split(lines[0]);
  const missing = SALARY_COLUMNS.filter((c) => !header.some((h) => h.toLowerCase() === c.toLowerCase()));
  if (missing.length) { rejected.push({ line: 1, reason: `Header is missing: ${missing.join(', ')}.` }); return done(); }
  if (lines.length - 1 > MAX_SALARY_ROWS) { rejected.push({ line: 0, reason: `At most ${MAX_SALARY_ROWS} rows per import.` }); return done(); }
  const col = (c: string) => header.findIndex((h) => h.toLowerCase() === c.toLowerCase());
  const byNumber = new Map(staff.map((e) => [e.employeeNumber.toLowerCase(), e]));
  const prev = new Map(existing.map((p) => [p.employeeId, p]));
  const seen = new Set<string>();
  lines.slice(1).forEach((raw, i) => {
    const n = i + 2; const c = split(raw);
    const get = (name: string) => c[col(name)] ?? '';
    const emp = byNumber.get(get('employeeNumber').toLowerCase());
    if (!emp) return void rejected.push({ line: n, reason: `unknown employee number "${get('employeeNumber')}".` });
    if (seen.has(emp.id)) return void rejected.push({ line: n, reason: `duplicate employee ${emp.employeeNumber} in this file.` });
    const nums: Record<string, number> = {};
    for (const k of MONEY) {
      const v = get(String(k));
      if (!/^\d+$/.test(v)) return void rejected.push({ line: n, reason: `${String(k)} must be a whole number of XAF${v === '' ? ' (empty: nothing is defaulted)' : ''}.` });
      nums[String(k)] = Number(v);
    }
    const eff = get('effectiveDate');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(eff) || Number.isNaN(Date.parse(eff))) return void rejected.push({ line: n, reason: 'effectiveDate must be a valid date, YYYY-MM-DD.' });
    const grade = get('grade');
    if (!grade) return void rejected.push({ line: n, reason: 'grade is required.' });
    seen.add(emp.id);
    const profile = { employeeId: emp.id, grade, effectiveDate: eff, ...nums } as Omit<SalaryProfile, 'updatedAt'>;
    const old = prev.get(emp.id);
    const same = old && grade === old.grade && eff === old.effectiveDate && MONEY.every((k) => (old[k] as number) === (profile[k] as number));
    accepted.push({ line: n, profile, action: !old ? 'create' : same ? 'unchanged' : 'update' });
  });
  return done();
}
