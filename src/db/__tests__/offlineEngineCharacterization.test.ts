/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * CHARACTERIZATION TESTS: freeze CURRENT behaviour of the browser offline engine
 * (patients, consultations/encounters, admissions, billing) so the Java migration can be
 * parity-checked. These document what the code DOES, including quirks; they are not clinical
 * validation. Quirks are marked QUIRK and are reviewed in docs/CLINICAL_REVIEW_TODO.md.
 */
import { describe, it, expect, beforeEach } from 'vitest';
import { offlineDb } from '../offlineSqlEngine.ts';

describe('characterization: patients', () => {
  beforeEach(() => offlineDb.resetToDefault());

  it('createPatient assigns id, clinicNumber and registeredAt and prepends to list', () => {
    const before = offlineDb.getPatients().length;
    const p = offlineDb.createPatient({
      fullName: 'Test Patient', age: 30, gender: 'female', phone: '000', village: 'Demo',
      knownAllergies: [], chronicConditions: [],
    } as any);
    expect(p.id).toBeTruthy();
    expect(p.clinicNumber).toBeTruthy();
    expect(p.registeredAt).toBeTruthy();
    expect(offlineDb.getPatients().length).toBe(before + 1);
    expect(offlineDb.getPatientById(p.id)?.fullName).toBe('Test Patient');
  });

  it('searchPatients finds by name fragment, case-insensitively', () => {
    const p = offlineDb.createPatient({
      fullName: 'Zzyzx Unique', age: 5, gender: 'male', phone: '1', village: 'V',
      knownAllergies: [], chronicConditions: [],
    } as any);
    expect(offlineDb.searchPatients('zzyzx').map((x) => x.id)).toContain(p.id);
    expect(offlineDb.searchPatients('no-such-name-xyz')).toHaveLength(0);
  });

  it('deletePatients reports deletedCount and removes the patients', () => {
    const p = offlineDb.createPatient({
      fullName: 'To Delete', age: 40, gender: 'other', phone: '2', village: 'V',
      knownAllergies: [], chronicConditions: [],
    } as any);
    const res = offlineDb.deletePatients([p.id]);
    expect(res.deletedCount).toBe(1);
    expect(offlineDb.getPatientById(p.id)).toBeUndefined();
  });

  it('age bracket stats add up to total', () => {
    const s = offlineDb.getAgeBracketStats();
    expect(s.pediatric + s.adult + s.geriatric).toBe(s.total);
  });
});

describe('characterization: consultations (encounters)', () => {
  beforeEach(() => offlineDb.resetToDefault());

  it('createEncounter prepends an encounter and logs a sync-queue change', () => {
    const patient = offlineDb.getPatients()[0];
    const before = offlineDb.getEncounters().length;
    const pending = offlineDb.getPendingSyncCount();
    const enc = offlineDb.createEncounter({
      patientId: patient.id, patientName: patient.fullName, clinicNumber: patient.clinicNumber,
      clinicianName: 'Demo Clinician', clinicianRole: 'doctor', chiefComplaint: 'cc',
      examinationNotes: 'n', primaryDiagnosis: 'dx', vitals: {}, labTests: [], prescriptions: [],
      followUpRequired: false,
    } as any);
    expect(enc.id).toBeTruthy();
    expect(offlineDb.getEncounters().length).toBe(before + 1);
    expect(offlineDb.getEncounters()[0].id).toBe(enc.id);
    expect(offlineDb.getPendingSyncCount()).toBeGreaterThan(pending);
  });

  it('createEncounter with followUpRequired schedules a pending follow-up', () => {
    const patient = offlineDb.getPatients()[0];
    const before = offlineDb.getFollowUps().length;
    offlineDb.createEncounter({
      patientId: patient.id, patientName: patient.fullName, clinicNumber: patient.clinicNumber,
      clinicianName: 'Demo Clinician', clinicianRole: 'doctor', chiefComplaint: 'cc',
      examinationNotes: 'n', primaryDiagnosis: 'dx', vitals: {}, labTests: [], prescriptions: [],
      followUpRequired: true, followUpDate: '2030-01-01',
    } as any);
    const fu = offlineDb.getFollowUps();
    expect(fu.length).toBe(before + 1);
    expect(fu[0].status).toBe('pending');
    expect(fu[0].dueDate).toBe('2030-01-01');
  });
});

describe('characterization: admissions', () => {
  beforeEach(() => offlineDb.resetToDefault());

  it('admitPatient marks the bed occupied; discharge moves it to cleaning; markBedClean frees it', () => {
    const patient = offlineDb.getPatients()[0];
    const bed = offlineDb.getBeds().find((b) => b.status === 'available')!;
    expect(bed).toBeTruthy();
    const adm = offlineDb.admitPatient({
      patientId: patient.id, patientName: patient.fullName, wardId: bed.wardId, bedId: bed.id,
      admittedAt: new Date().toISOString(), admittedBy: 'Demo', provisionalDiagnosis: 'dx',
    });
    expect(adm.status).toBe('admitted');
    expect(offlineDb.getBeds().find((b) => b.id === bed.id)?.status).toBe('occupied');

    offlineDb.dischargePatient(adm.id, 'summary');
    const done = offlineDb.getAdmissions().find((a) => a.id === adm.id)!;
    expect(done.status).toBe('discharged');
    expect(done.summary).toBe('summary');
    expect(offlineDb.getBeds().find((b) => b.id === bed.id)?.status).toBe('cleaning');

    expect(offlineDb.markBedClean(bed.id)).toBe(true);
    expect(offlineDb.getBeds().find((b) => b.id === bed.id)?.status).toBe('available');
  });

  it('QUIRK: admitPatient does not reject an occupied bed (no double-booking guard)', () => {
    const patient = offlineDb.getPatients()[0];
    const bed = offlineDb.getBeds().find((b) => b.status === 'available')!;
    const mk = () => offlineDb.admitPatient({
      patientId: patient.id, patientName: patient.fullName, wardId: bed.wardId, bedId: bed.id,
      admittedAt: new Date().toISOString(), admittedBy: 'Demo', provisionalDiagnosis: 'dx',
    });
    mk();
    expect(() => mk()).not.toThrow();
  });
});

describe('characterization: billing', () => {
  beforeEach(() => offlineDb.resetToDefault());

  const invoiceInput = (total: number) => ({
    patientId: 'p1', patientName: 'P One', issuedAt: '2026-01-01', dueDate: '2026-02-01',
    status: 'unpaid' as const, lines: [], subtotal: total, tax: 0, discount: 0,
    totalAmount: total, balanceDue: total,
  });

  it('createInvoice prepends an invoice with an INV-2026- id', () => {
    const inv = offlineDb.createInvoice(invoiceInput(1000) as any);
    expect(inv.id).toMatch(/^INV-2026-\d{3}$/);
    expect(offlineDb.getInvoices()[0].id).toBe(inv.id);
  });

  it('partial payment sets status partial and reduces balanceDue', () => {
    const inv = offlineDb.createInvoice(invoiceInput(1000) as any);
    const pay = offlineDb.recordPayment({ invoiceId: inv.id, amount: 400, method: 'cash', reference: 'r', recordedBy: 'Demo' } as any);
    expect(pay.id).toMatch(/^PAY-2026-\d{3}$/);
    const after = offlineDb.getInvoices().find((i) => i.id === inv.id)!;
    expect(after.balanceDue).toBe(600);
    expect(after.status).toBe('partial');
  });

  it('full payment sets status paid and zero balance', () => {
    const inv = offlineDb.createInvoice(invoiceInput(1000) as any);
    offlineDb.recordPayment({ invoiceId: inv.id, amount: 1000, method: 'cash', reference: 'r', recordedBy: 'Demo' } as any);
    const after = offlineDb.getInvoices().find((i) => i.id === inv.id)!;
    expect(after.status).toBe('paid');
    expect(after.balanceDue).toBe(0);
  });

  it('QUIRK: overpayment is accepted and balance is clamped to 0 (no overpayment record/refund)', () => {
    const inv = offlineDb.createInvoice(invoiceInput(1000) as any);
    offlineDb.recordPayment({ invoiceId: inv.id, amount: 5000, method: 'cash', reference: 'r', recordedBy: 'Demo' } as any);
    const after = offlineDb.getInvoices().find((i) => i.id === inv.id)!;
    expect(after.balanceDue).toBe(0);
    expect(after.status).toBe('paid');
  });

  it('QUIRK: payment for an unknown invoice is still recorded (no referential check)', () => {
    const before = offlineDb.getPayments().length;
    offlineDb.recordPayment({ invoiceId: 'INV-DOES-NOT-EXIST', amount: 10, method: 'cash', reference: 'r', recordedBy: 'Demo' } as any);
    expect(offlineDb.getPayments().length).toBe(before + 1);
  });

  it('QUIRK: negative payment amount is accepted and increases balanceDue', () => {
    const inv = offlineDb.createInvoice(invoiceInput(1000) as any);
    offlineDb.recordPayment({ invoiceId: inv.id, amount: -100, method: 'cash', reference: 'r', recordedBy: 'Demo' } as any);
    expect(offlineDb.getInvoices().find((i) => i.id === inv.id)!.balanceDue).toBe(1100);
  });
});
