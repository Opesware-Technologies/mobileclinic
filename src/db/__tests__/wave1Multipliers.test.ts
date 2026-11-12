import { describe, it, expect, beforeEach } from 'vitest';
import { offlineDb } from '../offlineSqlEngine.ts';
import { calculateCameroonPayroll } from '../wave1SeedData.ts';

describe('Wave 1 — Platform Multipliers & Cameroon/CEMAC Localisation Engine', () => {
  beforeEach(() => {
    offlineDb.resetToDefault();
  });

  it('Module 91: Versioned Form Builder increments version (v1.0 -> v2.0) while locking historical submissions', () => {
    const forms = offlineDb.getVersionedForms();
    expect(forms.length).toBeGreaterThanOrEqual(6);

    const targetForm = forms[0];
    expect(targetForm.version).toBe(1);
    expect(targetForm.versionLabel).toBe('v1.0');

    // Submit a record on v1.0
    const subV1 = offlineDb.submitVersionedForm(targetForm.id, 'p-101', {
      consent_signed: true,
      witness_name: 'Jean-Paul Mbarga',
    });
    expect(subV1).not.toBeNull();
    expect(subV1?.lockedVersion).toBe(1);
    expect(subV1?.lockedVersionLabel).toBe('v1.0');

    // Edit form schema -> creates v2.0
    const updatedForm = offlineDb.saveNewFormVersion(targetForm.id, {
      formCode: targetForm.formCode,
      blueprintSection: targetForm.blueprintSection,
      moduleNumber: targetForm.moduleNumber,
      titleEn: `${targetForm.titleEn} (Enhanced)`,
      titleFr: targetForm.titleFr,
      fields: [
        ...targetForm.fields,
        {
          id: 'fld-new-1',
          key: 'anesthesia_risk_asa',
          labelEn: 'ASA Physical Status Classification',
          labelFr: 'Classification ASA',
          type: 'select',
          required: true,
          options: ['ASA I', 'ASA II', 'ASA III'],
          terminologyBinding: 'SNOMED-CT:413350009',
        },
      ],
      changelogNote: 'Added ASA risk classification field',
    });

    expect(updatedForm.version).toBe(2);
    expect(updatedForm.versionLabel).toBe('v2.0');

    // Verify historical submission remains strictly locked on v1.0
    const allSubs = offlineDb.getFormSubmissions();
    const lockedHistorical = allSubs.find((s) => s.id === subV1?.id);
    expect(lockedHistorical?.lockedVersion).toBe(1);
    expect(lockedHistorical?.lockedVersionLabel).toBe('v1.0');
  });

  it('Module 90: Terminology Service cross-maps ICD-10, ICD-11, SNOMED-CT, LOINC, ATC & CENAME-EML', () => {
    const concepts = offlineDb.getTerminologyConcepts();
    expect(concepts.length).toBeGreaterThanOrEqual(8);

    const malaria = concepts.find((c) => c.primaryCode === 'B50.9');
    expect(malaria).toBeDefined();
    expect(malaria?.mappings.some((m) => m.system === 'ICD-11')).toBe(true);
    expect(malaria?.mappings.some((m) => m.system === 'SNOMED-CT')).toBe(true);
  });

  it('Module 92 & Part 5: Bilingual Notification Engine loads all 34 templates and respects patient preferredLanguage', () => {
    const templates = offlineDb.getNotificationTemplates();
    expect(templates.length).toBe(34);
    expect(templates.every((t) => t.isVerifiedBilingual && t.bodyFr && t.bodyEn)).toBe(true);

    // Dispatch to Francophone patient (p-101 prefers 'fr')
    const frLog = offlineDb.dispatchNotificationFromTemplate(
      templates[0].id,
      'p-101',
      'sms'
    );
    expect(frLog?.message).toContain('· FR ·');

    // Register an Anglophone patient with preferredLanguage: 'en'
    const enPatient = offlineDb.createPatient({
      fullName: 'Grace Nkwenti',
      age: 31,
      gender: 'female',
      phone: '+237 677 11 22 33',
      village: 'Buea Town',
      region: 'South-West',
      healthDistrict: 'Buea',
      preferredLanguage: 'en',
      knownAllergies: [],
      chronicConditions: [],
    });

    const enLog = offlineDb.dispatchNotificationFromTemplate(
      templates[0].id,
      enPatient.id,
      'whatsapp'
    );
    expect(enLog?.message).toContain('· EN ·');
  });

  it('Modules 50 & 52: Payer Conventions & Letters of Guarantee (Prise en Charge) track ceilings', () => {
    const conventions = offlineDb.getPayerConventions();
    expect(conventions.length).toBeGreaterThanOrEqual(4);

    const issued = offlineDb.issueLetterOfGuarantee({
      conventionId: conventions[0].id,
      payerName: conventions[0].payerName,
      patientId: 'p-101',
      patientName: 'Amadou Bello',
      coveragePct: 80,
      ceilingAmountXaf: 500000,
      issuedAt: '2026-11-01',
      expiresAt: '2026-12-31',
      coveredServices: ['inpatient_bed', 'procedure'],
      authorizedBy: 'Dr. Paulin Nkodo',
    });

    expect(issued.status).toBe('active');
    expect(issued.consumedAmountXaf).toBe(0);
  });

  it('Module 53: Cashier Shift Opening & Closing reconciles float, physical cash, and variance', () => {
    const shift = offlineDb.openCashierShift({
      cashierName: 'M. Rodrigue Essomba',
      deskName: 'Caisse Test Urgences',
      openingFloatXaf: 50000,
    });
    expect(shift.status).toBe('open');
    expect(shift.openingFloatXaf).toBe(50000);

    const closed = offlineDb.closeCashierShift(
      shift.id,
      50000,
      'Mme. Chantal Biya-Ngo',
      'Exact float match'
    );
    expect(closed?.status).toBe('closed_balanced');
    expect(closed?.varianceXaf).toBe(0);
  });

  it('Module 71: Cameroon CNPS Payroll calculates 4.2% employee PVID (capped at 750,000 XAF) and 12.95% employer CNPS', () => {
    const highEarner = calculateCameroonPayroll(800000, 100000, 50000, 50000);
    // Gross = 1,000,000 XAF; CNPS PVID cap is 750,000 XAF -> 4.2% of 750,000 = 31,500 XAF
    expect(highEarner.grossSalaryXaf).toBe(1000000);
    expect(highEarner.cnpsPvidEmployeeXaf).toBe(31500);
    expect(highEarner.cnpsPvidEmployerXaf).toBe(31500);
    expect(highEarner.cnpsFamilyAllowanceEmployerXaf).toBe(52500); // 7.0% of 750,000
    expect(highEarner.cnpsWorkInjuryEmployerXaf).toBe(17500); // 1.75% of 1,000,000 uncapped
    expect(highEarner.netPayableXaf).toBe(
      highEarner.grossSalaryXaf - highEarner.totalEmployeeDeductionsXaf
    );
  });
});
