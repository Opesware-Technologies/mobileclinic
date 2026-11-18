/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Unit Tests for Pharmacy Data Engine, HIPAA Safe Harbor De-identifier & Licensing Marketplace
 * Opes Health Systems
 */

import React from 'react';
import { describe, it, expect, beforeAll, afterAll, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, within, cleanup } from '@testing-library/react';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import {
  calculateSafeHarborAgeBand,
  deidentifyPharmacyRecord,
  exportPharmacyRecordsToCsv,
} from '../../db/pharmacyDataEngine.ts';
import { PharmacyDataEngineView } from '../PharmacyDataEngineView.tsx';
import { computeCohortComparisonSeries } from '../ExportCategoryAnalyticsChart.tsx';
import { computePrivacyExposureProfile } from '../PrivacyExposureMap.tsx';
import { clinicalDeidentifier } from '../../services/clinicalDeidentifierService.ts';
import { IngestedPharmacyRecord } from '../../types/index.ts';

describe('Pharmacy Data Engine & HIPAA Safe Harbor De-identifier', () => {
  // Determinism: the view calls /api/... with fetch and falls back to the offline engine on failure. Under jsdom a real fetch
  // resolves against the page origin and may wait on a socket/proxy, so its timing depended on machine load. Reject at once
  // so every test takes the offline path deterministically (the assertions already describe that path).
  beforeAll(() => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('offline (test)'))));
    // The first mount of this very large view pays one-off module/JIT cost (~3 s cold, more under load). Pay it here,
    // in awaited setup, so no single test's budget depends on whether it happens to be the first to render.
    render(<PharmacyDataEngineView language="en" />);
    cleanup();
    window.localStorage.clear();
  });
  afterAll(() => {
    vi.unstubAllGlobals();
  });

  beforeEach(() => {
    // Reset state before each test
    window.localStorage.clear();
  });

  it('ingests and aggregates pharmacy dispensation records across institutions', () => {
    const records = offlineDb.getIngestedPharmacyRecords();
    expect(records.length).toBeGreaterThanOrEqual(10);

    const first = records[0];
    expect(first.dispensationNumber).toBeDefined();
    expect(first.medicationName).toBeDefined();
    expect(first.atcCode).toBeDefined();
    expect(first.facilityName).toBeDefined();
  });

  it('allows ingesting a new dispensation and increments facility contributed records', () => {
    const initialRecords = offlineDb.getIngestedPharmacyRecords();
    const agreementBefore = offlineDb.getFacilityLicensingAgreement('th-hgy-001');
    const recordsContributedBefore = agreementBefore.totalRecordsContributed;

    const newRecord = offlineDb.ingestPharmacyDispensation({
      facilityId: 'th-hgy-001',
      facilityName: 'Hôpital Général de Yaoundé (HGY)',
      facilityCode: 'MIN-HGY-001',
      facilityRegion: 'Centre',
      patientId: 'p-999',
      patientName: 'Alain Fogue Mbarga',
      dateOfBirth: '1980-05-15',
      gender: 'male',
      phone: '+237 670 11 22 33',
      nationalHealthId: 'INS-CMR-1980-99412',
      clinicNumber: 'HGY-NEW-019',
      village: 'Quartier Bastos',
      healthDistrict: 'District de Santé de Yaoundé 1',
      allergies: ['Sulfonamides'],
      encounterId: 'enc-999',
      prescriberId: 'u-doc-01',
      prescriberName: 'Prof. Arthur Essomba, MD',
      prescriberRole: 'doctor',
      medicationName: 'Amoxicillin + Clavulanic Acid 1g',
      genericName: 'Amoxicillin + Clavulanic Acid',
      atcCode: 'J01CR02',
      drugCategory: 'antibiotic',
      formulation: 'tablet',
      dosage: '1g orally twice daily',
      frequency: 'BID',
      durationDays: 7,
      quantityDispensed: 14,
      unit: 'tablets',
      batchNumber: 'LOT-AMX-2028',
      expiryDate: '2028-09-30',
      indicationIcd10: 'J18.9',
      indicationDescription: 'Bacterial pneumonia',
      adverseReactionObserved: false,
      therapeuticOutcome: 'improving',
      unitCostXaf: 300,
      totalCostXaf: 4200,
      paymentMethod: 'cash',
    });

    expect(newRecord.id).toBeDefined();
    expect(newRecord.dispensationNumber).toMatch(/^DISP-MINHGY001-/);

    const updatedRecords = offlineDb.getIngestedPharmacyRecords();
    expect(updatedRecords.length).toBe(initialRecords.length + 1);

    // Verify facility data licensing agreement auto-incremented
    const agreementAfter = offlineDb.getFacilityLicensingAgreement('th-hgy-001');
    expect(agreementAfter.totalRecordsContributed).toBe(recordsContributedBefore + 1);
  });

  describe('HIPAA Safe Harbor De-identification Covenants (§ 164.514(b)(2))', () => {
    it('strictly purges all 18 direct personal identifiers from the output', () => {
      const identifiedRecord: IngestedPharmacyRecord = {
        id: 'test-rec-1',
        dispensationNumber: 'DISP-TST-2026-001',
        facilityId: 'th-hgy-001',
        facilityName: 'Hôpital Général de Yaoundé (HGY)',
        facilityCode: 'MIN-HGY-001',
        facilityRegion: 'Centre',
        patientId: 'p-secret-4412',
        patientName: 'Jeannette Mballa Ndongo',
        dateOfBirth: '1984-06-25',
        gender: 'female',
        phone: '+237 671 22 33 44',
        nationalHealthId: 'INS-CMR-1984-88910',
        clinicNumber: 'CLN-SECRET-09',
        village: 'Koumassi Quartier 3, Rue des Palmiers',
        healthDistrict: 'District de Santé de Yaoundé 2',
        allergies: ['Penicillin'],
        encounterId: 'enc-secret-81',
        prescriberId: 'doc-secret-12',
        prescriberName: 'Dr. Joseph Ekwalla, Cardiologist',
        prescriberRole: 'doctor',
        medicationName: 'Amlodipine Besylate 10mg',
        genericName: 'Amlodipine',
        atcCode: 'C08CA01',
        drugCategory: 'antihypertensive',
        formulation: 'tablet',
        dosage: '10mg once daily',
        frequency: 'QD',
        durationDays: 30,
        quantityDispensed: 30,
        unit: 'tablets',
        batchNumber: 'PFI-AML-99120',
        expiryDate: '2027-12-31',
        indicationIcd10: 'I10',
        indicationDescription: 'Essential hypertension',
        adverseReactionObserved: false,
        dispensedAt: '2026-11-10T14:30:00Z',
        unitCostXaf: 100,
        totalCostXaf: 3000,
        paymentMethod: 'cnps_insurance',
      };

      const deidentified = deidentifyPharmacyRecord(identifiedRecord);

      // 1. Patient direct identifiers are scrubbed
      expect((deidentified as any).patientName).toBeUndefined();
      expect((deidentified as any).phone).toBeUndefined();
      expect((deidentified as any).nationalHealthId).toBeUndefined();
      expect((deidentified as any).clinicNumber).toBeUndefined();
      expect((deidentified as any).village).toBeUndefined();
      expect((deidentified as any).healthDistrict).toBeUndefined();
      expect((deidentified as any).dateOfBirth).toBeUndefined();
      expect((deidentified as any).prescriberName).toBeUndefined();

      // 2. Deterministic salted pseudonyms (64-hex HMAC-SHA256) and generalized classifications are present
      expect(deidentified.recordToken).toMatch(/^PHARM-REC-[A-F0-9]{64}$/);
      expect(deidentified.pseudonymPatientToken).toMatch(/^PT-SH-[A-F0-9]{64}$/);
      expect(deidentified.pseudonymPrescriberToken).toMatch(/^PRAC-SH-[A-F0-9]{64}$/);
      expect(deidentified.patientRegion).toBe('Centre');
      expect(deidentified.facilityGeneralTier).toBe('Level 5 National Referral Hospital');

      // 3. Time generalized (exact day/hour purged)
      expect(deidentified.dispensationYear).toBe(2026);
      expect(deidentified.dispensationQuarter).toBe('2026-Q4');
      expect(deidentified.relativeDayOffset).toBeDefined();

      // 4. Clinical, epidemiological, and pharmacovigilance payload strictly retained
      expect(deidentified.medicationName).toBe('Amlodipine Besylate 10mg');
      expect(deidentified.atcCode).toBe('C08CA01');
      expect(deidentified.drugCategory).toBe('antihypertensive');
      expect(deidentified.indicationIcd10).toBe('I10');
      expect(deidentified.dosage).toBe('10mg once daily');
      expect(deidentified.complianceStandard).toBe('HIPAA_SAFE_HARBOR_18_IDENTIFIERS');
    });

    it('enforces HIPAA Rule 18: clamps all individuals older than 89 to an unstratified "90+" category', () => {
      // Test geriatric patient born in 1932 (age 94)
      const band94 = calculateSafeHarborAgeBand('1932-02-18');
      expect(band94).toBe('90+');

      // Test centenarian born in 1920 (age 106)
      const band106 = calculateSafeHarborAgeBand('1920-01-01');
      expect(band106).toBe('90+');

      // Test patient born in 1936 (age 90)
      const band90 = calculateSafeHarborAgeBand('1936-05-10');
      expect(band90).toBe('90+');

      // Test non-geriatric standard 5-year brackets
      const bandPediatric = calculateSafeHarborAgeBand('2021-04-10'); // ~5yo
      expect(bandPediatric).toBe('5-9');

      const bandAdult = calculateSafeHarborAgeBand('1988-11-20'); // ~37yo
      expect(bandAdult).toBe('35-39');
    });
  });

  describe('Dataset Export Formats (JSON & CSV)', () => {
    it('exports de-identified dataset in CSV and JSON formats', () => {
      const jsonExport = offlineDb.exportPharmacyDataset({
        mode: 'deidentified',
        format: 'json',
      });
      expect(jsonExport.recordCount).toBeGreaterThanOrEqual(10);
      expect(jsonExport.data).toContain('HIPAA_SAFE_HARBOR_18_IDENTIFIERS');
      expect(jsonExport.filename).toMatch(/\.json$/);

      const parsed = JSON.parse(jsonExport.data);
      expect(parsed.records[0].recordToken).toBeDefined();
      expect(parsed.records[0].patientName).toBeUndefined();

      const csvExport = offlineDb.exportPharmacyDataset({
        mode: 'deidentified',
        format: 'csv',
      });
      expect(csvExport.data).toContain('Record_Token,Facility_Tier,Facility_Region,Patient_Pseudonym,Age_Band');
      expect(csvExport.data).not.toContain('Patient_Full_Name');
    });

    it('exports identified dataset for authorized clinical audit with PHI and audit log, and blocks unprivileged roles', () => {
      // Unprivileged clinician must be denied Identified (Full PHI) mode
      offlineDb.login('doctor@mobileemr.cm', 'doctor123');
      expect(() =>
        offlineDb.exportPharmacyDataset({
          mode: 'identified',
          format: 'json',
        })
      ).toThrow(/RBAC_DENIED/);

      // Authenticated SaaS Super Admin with CLINICAL_PHI_EXPORT privilege succeeds
      offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
      const identifiedExport = offlineDb.exportPharmacyDataset({
        mode: 'identified',
        format: 'json',
      });
      expect(identifiedExport.recordCount).toBeGreaterThanOrEqual(10);
      expect(identifiedExport.data).toContain('AUTHORIZED_IDENTIFIED_CLINICAL');

      const parsed = JSON.parse(identifiedExport.data);
      expect(parsed.records[0].patientName).toBeDefined();
      expect(parsed.records[0].phone).toBeDefined();

      // Verify audit log captured the export
      const logs = offlineDb.getGlobalAuditLogs();
      const exportLog = logs.find((l) => l.details.includes('IDENTIFIED pharmacy data export'));
      expect(exportLog).toBeDefined();
      expect(exportLog?.actionType).toBe('CLINICAL_ACCESS');
    });
  });

  describe('Data Licensing & Value-Exchange Compensation Marketplace', () => {
    it('retrieves pre-seeded facility licensing agreements', () => {
      const agreements = offlineDb.getFacilityLicensingAgreements();
      expect(agreements.length).toBeGreaterThanOrEqual(6);

      const hgyAgreement = offlineDb.getFacilityLicensingAgreement('th-hgy-001');
      expect(hgyAgreement.facilityName).toContain('Hôpital Général de Yaoundé');
      expect(hgyAgreement.status).toBe('active');
      expect(hgyAgreement.complianceStandard).toBe('HIPAA_SAFE_HARBOR');
      expect(hgyAgreement.totalRecordsContributed).toBeGreaterThan(10000);
    });

    it('allows hospital owners to configure compensation model (Cash, Medication, Beds, Equipment)', () => {
      const updated = offlineDb.updateFacilityLicensingAgreement({
        facilityId: 'th-hgy-001',
        compensationModel: 'hospital_beds',
        preferredPartnerId: 'partner-biomed',
        preferredInKindCategory: 'Beds & Furniture',
      });

      expect(updated.compensationModel).toBe('hospital_beds');
      expect(updated.preferredPartnerName).toContain('Biomed Africa');

      const refreshed = offlineDb.getFacilityLicensingAgreement('th-hgy-001');
      expect(refreshed.compensationModel).toBe('hospital_beds');
    });

    it('allows claiming in-kind compensation and generating physical delivery tracking order', () => {
      // Hôpital Laquintinie de Douala has >1,000,000 XAF accrued balance
      const agreement = offlineDb.getFacilityLicensingAgreement('th-hld-002');
      expect(agreement.accruedCompensationBalanceXaf).toBeGreaterThanOrEqual(850000);

      const balanceBefore = agreement.accruedCompensationBalanceXaf;
      const deliveriesBefore = agreement.deliveries.length;

      // Claim Multi-Parameter Clinical Patient Monitor (unitValue: 850,000 XAF)
      const claimResult = offlineDb.claimInKindCompensation(
        'th-hld-002',
        'prod-eq-monitor',
        1
      );

      expect(claimResult.success).toBe(true);
      expect(claimResult.delivery).toBeDefined();
      expect(claimResult.delivery?.trackingNumber).toMatch(/^BMD-CMR-\d+-SHIP$/);
      expect(claimResult.delivery?.status).toBe('in_transit');

      const updatedAgreement = offlineDb.getFacilityLicensingAgreement('th-hld-002');
      expect(updatedAgreement.accruedCompensationBalanceXaf).toBe(balanceBefore - 850000);
      expect(updatedAgreement.deliveries.length).toBe(deliveriesBefore + 1);
    });

    it('allows claiming cash payout via Mobile Money or Bank Wire', () => {
      const agreement = offlineDb.getFacilityLicensingAgreement('th-hld-002');
      const balanceBefore = agreement.accruedCompensationBalanceXaf;

      const payoutResult = offlineDb.claimCashCompensationPayout(
        'th-hld-002',
        100000,
        'mtn_momo',
        '+237 670 11 22 33'
      );

      expect(payoutResult.success).toBe(true);
      expect(payoutResult.txnReference).toMatch(/^PAY-MOMO-/);

      const refreshed = offlineDb.getFacilityLicensingAgreement('th-hld-002');
      expect(refreshed.accruedCompensationBalanceXaf).toBe(balanceBefore - 100000);
      expect(refreshed.totalCashDisbursedXaf).toBeGreaterThanOrEqual(100000);
    });

    it('allows digitally executing and signing the data licensing agreement', () => {
      const signed = offlineDb.signFacilityLicensingAgreement(
        'th-hdb-003',
        'Dr. Mireille Sandrine Mpoudi',
        'Directrice de l\'Hôpital de District'
      );

      expect(signed.status).toBe('active');
      expect(signed.signatoryDirectorName).toBe('Dr. Mireille Sandrine Mpoudi');
      expect(signed.legalContractHash).toContain('SIGNED-th-hdb-003');
    });
  });

  describe('UI Component Rendering', () => {
    it('renders PharmacyDataEngineView with mode switcher and licensing marketplace tabs', () => {
      render(<PharmacyDataEngineView language="en" />);

      // Top title and tabs
      expect(screen.getByText(/Pharmacy Data Engine & Value-Exchange Licensing/i)).toBeInTheDocument();
      expect(screen.getByText(/1. Pharmacy Engine/i)).toBeInTheDocument();
      expect(screen.getByText(/2. Clinical Note & PII Scrubber/i)).toBeInTheDocument();
      expect(screen.getByText(/3. Data Licensing & Value Exchange/i)).toBeInTheDocument();

      // De-identification badge
      expect(screen.getAllByText(/HIPAA Safe Harbor De-identified/i).length).toBeGreaterThan(0);

      // Switch to Scrubber tab
      const scrubberTabButton = screen.getByText(/2. Clinical Note & PII Scrubber/i);
      fireEvent.click(scrubberTabButton);

      expect(screen.getByText(/Clinical Data Records & Unstructured Note PII Scrubber/i)).toBeInTheDocument();
      expect(screen.getByText(/Interactive Free-Text Clinical Note Scrubber Workbench/i)).toBeInTheDocument();
      expect(screen.getByText(/Run Safe Harbor Engine on Active Cohort/i)).toBeInTheDocument();

      // Switch to Licensing tab
      const licensingTabButton = screen.getByText(/3. Data Licensing & Value Exchange/i);
      fireEvent.click(licensingTabButton);

      expect(screen.getByText(/Configure Hospital Compensation & Value-Exchange Model/i)).toBeInTheDocument();
      expect(screen.getByText(/Direct Cash Settlement/i)).toBeInTheDocument();
      expect(screen.getByText(/Medication Shipments/i)).toBeInTheDocument();
      expect(screen.getByText(/Hospital Beds & Ward Furniture/i)).toBeInTheDocument();
      expect(screen.getByText(/Diagnostic & Lab Equipment/i)).toBeInTheDocument();

      // Switch to Secure Data Export tab
      const exportTabButton = screen.getByText(/4. Secure Data Export/i);
      fireEvent.click(exportTabButton);

      expect(screen.getByText(/Secure Research Data Export Studio/i)).toBeInTheDocument();
      expect(screen.getByText(/Authorized Research Administrator Mode/i)).toBeInTheDocument();
      expect(screen.getByText(/1. Tailored Export Categorization/i)).toBeInTheDocument();
      expect(screen.getByText(/2. Institutional Scope & Governance/i)).toBeInTheDocument();
      expect(screen.getByText(/3. Tailored Formats & Execution/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Tidy CDISC CSV \(\.csv\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Longitudinal JSON \(\.json\)/i)).toBeInTheDocument();
      expect(screen.getByTestId('export-category-analytics-chart')).toBeInTheDocument();

      const categorySelector = screen.getByTestId('export-category-selector') as HTMLSelectElement;

      // Test switching to 'AI Model Training' in UI (opens verification preview modal & updates chart/params)
      fireEvent.change(categorySelector, { target: { value: 'ai_machine_learning_training' } });
      const aiModal = screen.getByTestId('scrubbed-preview-modal');
      expect(aiModal).toBeInTheDocument();
      expect(within(aiModal).getByText(/Scrubbed Data Sample & Anonymization Verification/i)).toBeInTheDocument();
      expect(within(aiModal).getByText(/Anonymized Aggregation & Normalized Tensors/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Supervised JSONL \(\.jsonl\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Feature Matrix CSV \(\.csv\)/i)).toBeInTheDocument();

      // Switch modal view to Raw Export Sample and verify zero PHI
      fireEvent.click(within(aiModal).getByText(/Raw Export Sample/i));
      fireEvent.click(within(aiModal).getByText(/Close Preview/i));
      expect(screen.queryByTestId('scrubbed-preview-modal')).not.toBeInTheDocument();

      // Test switching to 'Drug Betterment/Efficacy Analysis' in UI
      fireEvent.change(categorySelector, { target: { value: 'drug_betterment_pharmacology' } });
      const bettermentModal = screen.getByTestId('scrubbed-preview-modal');
      expect(bettermentModal).toBeInTheDocument();
      expect(within(bettermentModal).getByText(/Taxonomic & Pharmacovigilance Hierarchy/i)).toBeInTheDocument();
      expect(screen.getByText(/Download WHO ATC Pharmacological CSV \(\.csv\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Drug Betterment JSON \(\.json\)/i)).toBeInTheDocument();
      fireEvent.click(within(bettermentModal).getByText(/Close Preview/i));

      // Test switching to Epidemiological Surveillance in UI
      fireEvent.change(categorySelector, { target: { value: 'epidemiological_surveillance' } });
      fireEvent.click(screen.getByText(/Close Preview/i));
      expect(screen.getByText(/Download Syndromic Surveillance CSV \(\.csv\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Epi-Week JSON \(\.json\)/i)).toBeInTheDocument();

      // Test switching to Health Economics in UI
      fireEvent.change(categorySelector, { target: { value: 'health_economics_supply_chain' } });
      fireEvent.click(screen.getByText(/Close Preview/i));
      expect(screen.getByText(/Download Velocity & Stockout CSV \(\.csv\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Download Health Economics JSON \(\.json\)/i)).toBeInTheDocument();

      // Switch back to Medical Research & verify Recharts header & high granularity parameters
      fireEvent.change(categorySelector, { target: { value: 'clinical_medicine_research' } });
      fireEvent.click(screen.getByText(/Close Preview/i));
      expect(screen.getByText(/Longitudinal Drug Usage & Efficacy by 5-Year Safe Harbor Cohort/i)).toBeInTheDocument();
      expect(screen.getAllByText(/High Granularity \(Individual Longitudinal Cohort\)/i).length).toBeGreaterThan(0);

      // Verify Output File Format Selector (CSV, JSON, SQL)
      const formatSelector = screen.getByTestId('export-format-selector') as HTMLSelectElement;
      expect(formatSelector.value).toBe('csv');
      expect(screen.getByTestId('primary-format-download-btn')).toHaveTextContent(/Export Scrubbed Medical Research \(\.csv\)/i);

      fireEvent.change(formatSelector, { target: { value: 'sql' } });
      expect(screen.getByTestId('primary-format-download-btn')).toHaveTextContent(/Export Scrubbed Medical Research \(\.sql\)/i);
      expect(screen.getByText(/SQL Payload/i)).toBeInTheDocument();

      // Switch to JSON via segmented button
      fireEvent.click(screen.getByTestId('format-btn-json'));
      expect(formatSelector.value).toBe('json');
      expect(screen.getByTestId('primary-format-download-btn')).toHaveTextContent(/Export Scrubbed Medical Research \(\.json\)/i);
      expect(screen.getByText(/JSON Payload/i)).toBeInTheDocument();
    });

    it('automatically adjusts scrubbing parameters per export category', () => {
      const medParams = offlineDb.getAutomatedScrubbingParameters('clinical_medicine_research');
      expect(medParams.categoryName).toBe('Medical Research');
      expect(medParams.granularityLevel).toContain('High Granularity');
      expect(medParams.ageGranularity).toContain('5-Year Stratified Age Bands');

      const aiParams = offlineDb.getAutomatedScrubbingParameters('ai_machine_learning_training');
      expect(aiParams.categoryName).toBe('AI Model Training');
      expect(aiParams.granularityLevel).toContain('Anonymized Aggregation');
      expect(aiParams.ageGranularity).toContain('Continuous Normalized Feature Scalar');

      const drugParams = offlineDb.getAutomatedScrubbingParameters('drug_betterment_pharmacology');
      expect(drugParams.categoryName).toBe('Drug Betterment/Efficacy Analysis');
      expect(drugParams.pharmacologicalEncoding).toContain('5-Level WHO ATC');
    });

    it('applies category-tailored scrubbing parameters consistently across CSV, JSON, and SQL formats', () => {
      // 1. Medical Research in SQL & JSON
      const medSql = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'clinical_medicine_research',
        format: 'sql',
      });
      expect(medSql.format).toBe('sql');
      expect(medSql.filename).toMatch(/\.sql$/);
      expect(medSql.data).toContain('CREATE TABLE IF NOT EXISTS cdisc_medical_research_cohort');
      expect(medSql.data).toContain('INSERT INTO cdisc_medical_research_cohort');
      expect(medSql.data).toContain('High Granularity (Individual Longitudinal Cohort)');
      expect(medSql.data).not.toContain('+237');
      expect(medSql.data).not.toContain('Jean-Luc');
      expect(medSql.scrubbingParameters.categoryName).toBe('Medical Research');

      const medJson = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'clinical_medicine_research',
        format: 'json',
      });
      const parsedMedJson = JSON.parse(medJson.data);
      expect(parsedMedJson.clinicalResearchMetadata.scrubbingParametersApplied.granularityLevel).toContain('High Granularity');

      // 2. AI Model Training in SQL
      const aiSql = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'ai_machine_learning_training',
        format: 'sql',
      });
      expect(aiSql.filename).toMatch(/\.sql$/);
      expect(aiSql.data).toContain('CREATE TABLE IF NOT EXISTS ai_training_normalized_samples');
      expect(aiSql.data).toContain('age_normalized_scalar');
      expect(aiSql.data).toContain('[PATIENT_PROFILE]');
      expect(aiSql.data).toContain('Anonymized Aggregation & Normalized Tensors');
      expect(aiSql.data).not.toContain('+237');

      // 3. Drug Betterment/Efficacy Analysis in SQL
      const drugSql = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'sql',
      });
      expect(drugSql.filename).toMatch(/\.sql$/);
      expect(drugSql.data).toContain('CREATE TABLE IF NOT EXISTS drug_betterment_atc_profiles');
      expect(drugSql.data).toContain('atc_level5_substance');
      expect(drugSql.data).toContain('meddra_toxicity_grade');
      expect(drugSql.data).toContain('Taxonomic & Pharmacovigilance Hierarchy');
      expect(drugSql.data).not.toContain('+237');
    });

    it('exports tailored AI & Machine Learning training dataset in JSONL and CSV formats', () => {
      // 1. JSONL Export
      const jsonlResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'ai_machine_learning_training',
        format: 'jsonl',
        irbProtocol: 'AI-TRAIN-01',
      });

      expect(jsonlResult.exportCategory).toBe('ai_machine_learning_training');
      expect(jsonlResult.format).toBe('jsonl');
      expect(jsonlResult.recordCount).toBeGreaterThan(0);
      expect(jsonlResult.filename).toMatch(/\.jsonl$/);

      // Verify each JSONL row has prompt, completion, and split
      const lines = jsonlResult.data.trim().split('\n');
      expect(lines.length).toBe(jsonlResult.recordCount);
      const firstLine = JSON.parse(lines[0]);
      expect(firstLine.id).toBeDefined();
      expect(firstLine.prompt).toContain('[PATIENT_PROFILE]');
      expect(firstLine.completion).toContain('[PRIMARY_DIAGNOSIS]');
      expect(['train', 'validation', 'test']).toContain(firstLine.split);
      expect(firstLine.token_count).toBeGreaterThan(0);
      expect(firstLine.normalized_features.ageNormalized).toBeGreaterThanOrEqual(0);

      // 2. CSV Feature Matrix Export
      const csvResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'ai_machine_learning_training',
        format: 'csv',
      });
      expect(csvResult.data).toContain('Sample_ID,Dataset_Split,Age_Normalized,Systolic_BP_Normalized');
      expect(csvResult.data).toContain('Target_ICD10_Label');
    });

    it('exports tailored Drug Betterment & Pharmacovigilance dataset with 5-level WHO ATC breakdown', () => {
      const bettermentResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'csv',
        irbProtocol: 'PHARMACO-RND-2026',
      });

      expect(bettermentResult.exportCategory).toBe('drug_betterment_pharmacology');
      expect(bettermentResult.format).toBe('csv');
      expect(bettermentResult.recordCount).toBeGreaterThan(0);
      expect(bettermentResult.filename).toContain('drug-betterment-pharmacovigilance-atc');

      // Verify WHO ATC levels 1 through 5 in header and data
      expect(bettermentResult.data).toContain('ATC_Level1_Anatomical,ATC_Level2_Therapeutic,ATC_Level3_Pharmacological,ATC_Level4_Chemical,ATC_Level5_Substance');
      expect(bettermentResult.data).toContain('MedDRA_Toxicity_Grade');
      expect(bettermentResult.data).toContain('Reformulation_Recommendation');

      // Verify JSON structured representation
      const jsonResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'json',
      });
      const parsed = JSON.parse(jsonResult.data);
      expect(parsed.pharmacologyResearchMetadata.classificationStandard).toContain('WHO Collaborating Centre');
      expect(parsed.substanceFormulationProfiles[0].atcHierarchy.level1_anatomical).toBeDefined();
      expect(parsed.substanceFormulationProfiles[0].safetyAndBettermentSignals.reformulationRecommendation).toBeDefined();
    });

    it('exports tailored Clinical Medicine Research dataset in CDISC-aligned longitudinal format', () => {
      const medicineResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        irbProtocol: 'IRB-MINSANTE-MEDICINE',
      });

      expect(medicineResult.exportCategory).toBe('clinical_medicine_research');
      expect(medicineResult.format).toBe('csv');
      expect(medicineResult.recordCount).toBeGreaterThan(0);
      expect(medicineResult.filename).toContain('medicine-research-cdisc-longitudinal');

      // Verify CDISC SDTM domain columns
      expect(medicineResult.data).toContain('USUBJID,VISITNUM,STUDYDAY,AGE_BAND,SEX,COHORT_REGION');
      expect(medicineResult.data).toContain('VSORRES_SBP_MMHG,VSORRES_DBP_MMHG');
      expect(medicineResult.data).toContain('DIAG_ICD10_PRIMARY');
      expect(medicineResult.data).toContain('CDISC_DOMAIN');

      // Verify zero PII leakage
      expect(medicineResult.data).not.toContain('+237');
      expect(medicineResult.data).not.toContain('Jean-Luc');
    });

    it('exports tailored Epidemiological Surveillance and Health Economics datasets', () => {
      // 1. Epidemiological Surveillance
      const epiResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'epidemiological_surveillance',
        format: 'csv',
      });
      expect(epiResult.data).toContain('Syndrome_Cluster,Epi_Week,Epi_Quarter,Reporting_Region');
      expect(epiResult.data).toContain('Alert_Level,Attack_Rate_Per_1000');
      expect(epiResult.filename).toContain('epidemiological-surveillance');

      // 2. Health Economics & Supply Chain
      const econResult = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'health_economics_supply_chain',
        format: 'csv',
      });
      expect(econResult.data).toContain('Medication_Name,Drug_Category,ATC_Code,Dispensations_Count,Weekly_Velocity');
      expect(econResult.data).toContain('Stockout_Risk_Index,Buffer_Days_Remaining');
      expect(econResult.filename).toContain('health-economics-procurement-velocity');
    });

    it('logs cryptographic audit entries for each tailored research export', () => {
      offlineDb.exportResearchClinicalDataset({
        exportCategory: 'ai_machine_learning_training',
        format: 'jsonl',
        actorName: 'Audit Controller Dr. Ngono',
      });

      const logs = offlineDb.getGlobalAuditLogs();
      const exportLog = logs.find((l) => l.details.includes('Category=\'AI_MACHINE_LEARNING_TRAINING\''));
      expect(exportLog).toBeDefined();
      expect(exportLog?.actionType).toBe('CLINICAL_ACCESS');
    });
  });

  describe('Configurable Batch De-identification Pipelines & Custom PII Removal Rules', () => {
    it('processes entire datasets with custom regex, keyword_list, field_suppress, and hash rules', () => {
      const presets = offlineDb.getDeidentificationPipelines();
      expect(presets.length).toBeGreaterThanOrEqual(3);

      const customPipeline = {
        ...presets[0],
        id: 'pipe-custom-test-01',
        name: 'Strict Custom Field & Pattern Pipeline',
        presetOrigin: 'custom' as const,
        ageStrategy: 'suppress_age' as const,
        geoStrategy: 'redact_all_geo' as const,
        customRules: [
          {
            id: 'r-sup-pay',
            name: 'Suppress Payment Channel',
            ruleType: 'field_suppress' as const,
            pattern: 'paymentMethod',
            replacement: '[PAYMENT_MASKED]',
            scope: 'structured_fields' as const,
            caseSensitive: false,
            enabled: true,
            createdAt: new Date().toISOString(),
          },
          {
            id: 'r-kw-malaria',
            name: 'Scrub Malaria Keyword Reference',
            ruleType: 'keyword_list' as const,
            pattern: 'malaria, hypertension',
            replacement: '[CONDITION_MASKED]',
            scope: 'all' as const,
            caseSensitive: false,
            enabled: true,
            createdAt: new Date().toISOString(),
          },
          {
            id: 'r-hash-icd',
            name: 'Hash Indication Code',
            ruleType: 'hash_pseudonymize' as const,
            pattern: 'indicationIcd10',
            replacement: '[HASH]',
            scope: 'structured_fields' as const,
            caseSensitive: false,
            enabled: true,
            createdAt: new Date().toISOString(),
          },
        ],
      };

      offlineDb.saveDeidentificationPipeline(customPipeline);

      const result = offlineDb.executeBatchDeidentificationPipeline({
        pipelineConfig: customPipeline,
        datasetScopes: ['patients', 'encounters', 'pharmacy_dispensations', 'triage_vitals'],
      });

      expect(result.totalRecordsProcessed).toBeGreaterThanOrEqual(10);
      expect(result.totalCustomMatchesScrubbed).toBeGreaterThan(0);
      expect(result.totalFieldsSuppressedOrHashed).toBeGreaterThan(0);
      expect(result.certificate.status).toBe('COMPLIANT_ZERO_PHI');

      // Check patient strategy overrides applied cleanly
      expect(result.processedPatients.length).toBeGreaterThan(0);
      expect(result.processedPatients[0].ageBand).toBe('[AGE_SUPPRESSED]');
      expect(result.processedPatients[0].region).toBe('[GEO_REDACTED]');

      // Check custom rules applied on pharmacy records
      expect(result.processedPharmacy.length).toBeGreaterThan(0);
      expect(result.processedPharmacy[0].paymentMethod).toBe('[PAYMENT_MASKED]');
      expect(String(result.processedPharmacy[0].indicationIcd10)).toMatch(/^PT-SH-CUSTOM-/);

      // Verify CSV / JSON / SQL batch exports succeed with custom rules reflected
      const csvOut = offlineDb.exportBatchDeidentificationResult(result, 'csv');
      expect(csvOut.data).toContain('[PAYMENT_MASKED]');
      expect(csvOut.filename).toMatch(/\.csv$/);

      const sqlOut = offlineDb.exportBatchDeidentificationResult(result, 'sql');
      expect(sqlOut.data).toContain('CREATE TABLE IF NOT EXISTS batch_deidentified_records');
      expect(sqlOut.data).toContain('[PAYMENT_MASKED]');
    });

    it('allows configuring custom PII removal rules and running batch processing in Tab 5 UI', () => {
      render(<PharmacyDataEngineView language="en" />);

      // Navigate to Tab 5: Batch Pipelines & Custom Rules
      const pipelinesTab = screen.getByTestId('tab-batch-pipelines');
      fireEvent.click(pipelinesTab);

      expect(screen.getByText(/Batch Dataset Pipelines & Custom PII Removal Studio/i)).toBeInTheDocument();

      // Add a custom regex rule via the Custom Rule Builder Form
      fireEvent.change(screen.getByTestId('custom-rule-name-input'), {
        target: { value: 'Employee Token Strip' },
      });
      fireEvent.change(screen.getByTestId('custom-rule-type-select'), {
        target: { value: 'regex' },
      });
      fireEvent.change(screen.getByTestId('custom-rule-pattern-input'), {
        target: { value: 'MTN-EMP-\\d+' },
      });
      fireEvent.change(screen.getByTestId('custom-rule-replacement-input'), {
        target: { value: '[EMPLOYEE_MASKED]' },
      });
      fireEvent.click(screen.getByTestId('add-custom-rule-btn'));

      // Live sandbox immediately applies the custom rule
      expect(screen.getByTestId('pipeline-live-sandbox-output')).toHaveTextContent('[EMPLOYEE_MASKED]');
      expect(screen.getAllByText(/Employee Token Strip/i).length).toBeGreaterThan(0);

      // Execute batch processing across datasets
      fireEvent.click(screen.getByTestId('run-batch-pipeline-btn'));

      const resultsPanel = screen.getByTestId('batch-execution-results');
      expect(resultsPanel).toBeInTheDocument();
      expect(within(resultsPanel).getByText(/Total Records Processed/i)).toBeInTheDocument();
      expect(within(resultsPanel).getByText(/Pipeline Rule Hit Breakdown/i)).toBeInTheDocument();
      expect(within(resultsPanel).getByText(/Before vs\. After Batch Transformation Samples/i)).toBeInTheDocument();
      expect(screen.getByTestId('batch-export-csv')).toBeInTheDocument();
      expect(screen.getByTestId('batch-export-json')).toBeInTheDocument();
      expect(screen.getByTestId('batch-export-sql')).toBeInTheDocument();
    });
  });

  describe('Category-Specific Privacy Audit Report', () => {
    it('generates distinct PII removal summaries tailored to each export category and logs to global audit trail', () => {
      const medAudit = offlineDb.generateCategoryPrivacyAudit({
        exportCategory: 'clinical_medicine_research',
        outputFormat: 'csv',
        irbProtocol: 'IRB-AUDIT-MED-01',
      });

      expect(medAudit.exportCategory).toBe('clinical_medicine_research');
      expect(medAudit.categoryName).toBe('Medical Research');
      expect(medAudit.auditVerdict).toBe('PASS_COMPLIANT_ZERO_PHI');
      expect(medAudit.recordsAuditedCount).toBeGreaterThan(0);
      expect(medAudit.totalPiiFieldsRemovedCount).toBeGreaterThan(0);
      expect(medAudit.piiFieldsRemoved.some((e) => e.rawPiiFields.includes('patientName'))).toBe(true);
      expect(medAudit.piiFieldsRemoved.some((e) => e.removalAction === 'PSEUDONYMIZED')).toBe(true);
      expect(medAudit.piiFieldsRemoved.some((e) => e.removalAction === 'CLAMPED_90_PLUS')).toBe(true);

      const aiAudit = offlineDb.generateCategoryPrivacyAudit({
        exportCategory: 'ai_machine_learning_training',
        outputFormat: 'json',
        irbProtocol: 'IRB-AUDIT-AI-02',
      });

      expect(aiAudit.categoryName).toBe('AI Model Training');
      expect(aiAudit.piiFieldsRemoved.some((e) => e.afterExample === '[PATIENT_PROFILE]')).toBe(true);
      expect(aiAudit.piiFieldsRemoved.some((e) => e.afterExample.includes('ageNormalized'))).toBe(true);

      const drugAudit = offlineDb.generateCategoryPrivacyAudit({
        exportCategory: 'drug_betterment_pharmacology',
        outputFormat: 'sql',
        irbProtocol: 'IRB-AUDIT-DRUG-03',
      });

      expect(drugAudit.categoryName).toBe('Drug Betterment/Efficacy Analysis');
      expect(drugAudit.piiFieldsRemoved.some((e) => e.removalAction === 'OMITTED_AT_SOURCE')).toBe(true);
      expect(drugAudit.piiFieldsRemoved.some((e) => e.afterExample === '[NO_PATIENT_IDENTIFIER_EMITTED]')).toBe(true);

      const auditLogs = offlineDb.getGlobalAuditLogs();
      expect(auditLogs.some((log) => log.actionType === 'CLINICAL_ACCESS' && log.details.includes(medAudit.auditId))).toBe(true);
    });

    it('renders Privacy Audit button in Tab 4 and opens category-specific audit modal with downloadable report', () => {
      render(<PharmacyDataEngineView language="en" />);

      fireEvent.click(screen.getByText(/4. Secure Data Export/i));

      const auditBtn = screen.getByTestId('privacy-audit-btn');
      expect(auditBtn).toBeInTheDocument();

      // Run audit for default Medical Research category
      fireEvent.click(auditBtn);

      const medModal = screen.getByTestId('privacy-audit-modal');
      expect(medModal).toBeInTheDocument();
      expect(within(medModal).getByText(/Privacy Audit Report: Medical Research/i)).toBeInTheDocument();
      expect(within(medModal).getByText(/Verdict: PASS_COMPLIANT_ZERO_PHI/i)).toBeInTheDocument();
      expect(within(medModal).getByTestId('privacy-audit-removed-count')).toBeInTheDocument();
      expect(within(medModal).getByText(/patientName, fullName, clinicianName, emergencyContact/i)).toBeInTheDocument();
      expect(within(medModal).getByTestId('download-privacy-audit-btn')).toBeInTheDocument();

      // Close Privacy Audit modal
      fireEvent.click(within(medModal).getByText(/Close Audit/i));
      expect(screen.queryByTestId('privacy-audit-modal')).not.toBeInTheDocument();

      // Switch category to AI Model Training, dismiss auto-preview modal, then re-run Privacy Audit
      const categorySelector = screen.getByTestId('export-category-selector');
      fireEvent.change(categorySelector, { target: { value: 'ai_machine_learning_training' } });
      fireEvent.click(within(screen.getByTestId('scrubbed-preview-modal')).getByText(/Close Preview/i));

      fireEvent.click(screen.getByTestId('privacy-audit-btn'));
      const aiModal = screen.getByTestId('privacy-audit-modal');
      expect(within(aiModal).getByText(/Privacy Audit Report: AI Model Training/i)).toBeInTheDocument();
      expect(within(aiModal).getAllByText(/\[PATIENT_PROFILE\]/i).length).toBeGreaterThan(0);
      expect(within(aiModal).getByText(/ageNormalized: 0\.64/i)).toBeInTheDocument();
    });
  });

  describe('Side-by-Side Cohort & Time-Period Efficacy Comparison Visualization', () => {
    it('computes comparative efficacy trends across demographic subsets and time periods', () => {
      const batch = offlineDb.deidentifyClinicalCohort();
      const rawPharmacy = offlineDb.getIngestedPharmacyRecords('all');
      const deidPharmacy = rawPharmacy.map((r) => deidentifyPharmacyRecord(r));
      const medicineRecords = clinicalDeidentifier.generateClinicalMedicineResearchDataset(
        batch.deidentifiedEncounters,
        batch.deidentifiedPatients
      );

      // Demographic comparison: Pediatric & Young Adult (<35) vs Middle-Aged Adult (35-59)
      const ageComparison = computeCohortComparisonSeries({
        dimension: 'demographic_subsets',
        cohortAId: 'age_under_35',
        cohortBId: 'age_35_59',
        selectedCategory: 'clinical_medicine_research',
        deidPharmacy,
        medicineRecords,
      });

      expect(ageComparison.cohortATotalUsage).toBeGreaterThan(0);
      expect(ageComparison.cohortBTotalUsage).toBeGreaterThan(0);
      expect(ageComparison.cohortAMeanEfficacy).toBeGreaterThan(0);
      expect(ageComparison.cohortBMeanEfficacy).toBeGreaterThan(0);
      expect(ageComparison.series.length).toBeGreaterThan(0);

      // Sex subset comparison: Female vs Male
      const sexComparison = computeCohortComparisonSeries({
        dimension: 'demographic_subsets',
        cohortAId: 'sex_female',
        cohortBId: 'sex_male',
        selectedCategory: 'drug_betterment_pharmacology',
        deidPharmacy,
        medicineRecords,
      });

      expect(sexComparison.cohortATotalUsage).toBeGreaterThan(0);
      expect(sexComparison.cohortBTotalUsage).toBeGreaterThan(0);

      // Time-Period comparison: Baseline Window (Day <= 40) vs Follow-Up Window (Day >= 42)
      const timeComparison = computeCohortComparisonSeries({
        dimension: 'time_periods',
        cohortAId: 'baseline_early',
        cohortBId: 'followup_late',
        selectedCategory: 'clinical_medicine_research',
        deidPharmacy,
        medicineRecords,
      });

      expect(timeComparison.cohortATotalUsage).toBeGreaterThan(0);
      expect(timeComparison.cohortBTotalUsage).toBeGreaterThan(0);
      expect(timeComparison.series.some((row) => row.cohortAUsage > 0 || row.cohortBUsage > 0)).toBe(true);
    });

    it('renders side-by-side comparison controls, dual panels, overlay mode, and delta breakdown table in Tab 4 UI', () => {
      render(<PharmacyDataEngineView language="en" />);

      fireEvent.click(screen.getByText(/4. Secure Data Export/i));

      const chartRoot = screen.getByTestId('export-category-analytics-chart');
      fireEvent.click(within(chartRoot).getByTestId('chart-mode-comparison-btn'));

      const comparisonPanel = within(chartRoot).getByTestId('comparison-view-panel');
      expect(comparisonPanel).toBeInTheDocument();
      expect(within(comparisonPanel).getByTestId('comparison-kpi-strip')).toBeInTheDocument();
      expect(within(comparisonPanel).getByTestId('comparison-chart-a')).toBeInTheDocument();
      expect(within(comparisonPanel).getByTestId('comparison-chart-b')).toBeInTheDocument();
      expect(within(comparisonPanel).getByTestId('comparison-delta-table')).toBeInTheDocument();
      expect(within(chartRoot).getByText(/Side-by-Side Efficacy Comparison: Age < 35 vs Age 35-59/i)).toBeInTheDocument();

      // Switch Cohort B to Older Adult & Geriatric and swap A <-> B
      fireEvent.change(within(comparisonPanel).getByTestId('cohort-b-select'), {
        target: { value: 'age_60_plus' },
      });
      expect(within(chartRoot).getByText(/Age < 35 vs Age 60\+ \/ 90\+/i)).toBeInTheDocument();

      fireEvent.click(within(comparisonPanel).getByTestId('swap-cohorts-btn'));
      expect(within(chartRoot).getByText(/Age 60\+ \/ 90\+ vs Age < 35/i)).toBeInTheDocument();

      // Switch comparison dimension to Time Periods
      fireEvent.click(within(comparisonPanel).getByTestId('compare-dim-time'));
      expect(within(chartRoot).getByText(/Baseline \(Day <= 40\) vs Follow-Up \(Day >= 42\)/i)).toBeInTheDocument();
      expect(within(comparisonPanel).getByText(/Longitudinal Window Comparison/i)).toBeInTheDocument();

      // Switch visualization layout to Grouped Overlay and back to Dual Panels
      fireEvent.click(within(comparisonPanel).getByTestId('layout-overlay-btn'));
      expect(within(comparisonPanel).getByTestId('comparison-chart-overlay')).toBeInTheDocument();
      expect(within(comparisonPanel).queryByTestId('comparison-chart-a')).not.toBeInTheDocument();

      fireEvent.click(within(comparisonPanel).getByTestId('layout-side-by-side-btn'));
      expect(within(comparisonPanel).getByTestId('comparison-chart-a')).toBeInTheDocument();
      expect(within(comparisonPanel).getByTestId('comparison-chart-b')).toBeInTheDocument();
    });
  });

  describe('Pre-Download Standardized Medical Record Schema Integrity Validation', () => {
    it('validates authentic CSV, JSON, JSONL, and SQL exports as compliant and rejects malformed or PHI-leaking payloads', () => {
      // 1. Valid Medical Research CSV & JSON
      const medCsv = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
      });
      const csvValidation = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        data: medCsv.data,
        filename: medCsv.filename,
        recordCount: medCsv.recordCount,
      });
      expect(csvValidation.isValid).toBe(true);
      expect(csvValidation.errorsCount).toBe(0);
      expect(csvValidation.zeroPhiLeakageVerified).toBe(true);
      expect(csvValidation.passedChecksCount).toBe(csvValidation.totalChecksRun);

      // 2. Valid AI Model Training JSONL & Drug Betterment SQL
      const aiJsonl = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'ai_machine_learning_training',
        format: 'jsonl',
      });
      const jsonlValidation = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'ai_machine_learning_training',
        format: 'jsonl',
        data: aiJsonl.data,
        filename: aiJsonl.filename,
        recordCount: aiJsonl.recordCount,
      });
      expect(jsonlValidation.isValid).toBe(true);

      const drugSql = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'sql',
      });
      const sqlValidation = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'sql',
        data: drugSql.data,
        filename: drugSql.filename,
        recordCount: drugSql.recordCount,
      });
      expect(sqlValidation.isValid).toBe(true);

      // 3. Reject malformed CSV (missing standardized CDISC header & ragged row columns + raw PHI leak)
      const malformedCsvReport = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        data: 'BROKEN_HEADER,COL2\nONLY_ONE_CELL,+237 677 88 99 00,EXTRA',
        filename: 'broken.csv',
        recordCount: 1,
      });
      expect(malformedCsvReport.isValid).toBe(false);
      expect(malformedCsvReport.errorsCount).toBeGreaterThanOrEqual(3);
      expect(malformedCsvReport.zeroPhiLeakageVerified).toBe(false);

      // 4. Reject malformed JSON (invalid syntax)
      const malformedJsonReport = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'clinical_medicine_research',
        format: 'json',
        data: '{ invalid json payload',
        filename: 'broken.json',
        recordCount: 1,
      });
      expect(malformedJsonReport.isValid).toBe(false);
      expect(malformedJsonReport.checks.some((c) => c.checkId === 'CHK-JSON-SYNTAX' && !c.passed)).toBe(true);

      // 5. Reject truncated SQL dump missing table/semicolon
      const malformedSqlReport = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'drug_betterment_pharmacology',
        format: 'sql',
        data: 'SELECT * FROM wrong_table',
        filename: 'broken.sql',
        recordCount: 1,
      });
      expect(malformedSqlReport.isValid).toBe(false);
      expect(malformedSqlReport.checks.some((c) => c.checkId === 'CHK-SQL-DDL' && !c.passed)).toBe(true);
    });

    it('runs schema integrity validation modal before finalizing download in Tab 4 UI', () => {
      if (!URL.createObjectURL) {
        Object.defineProperty(URL, 'createObjectURL', {
          writable: true,
          value: vi.fn(() => 'blob:mock-validated-url'),
        });
      }
      if (!URL.revokeObjectURL) {
        Object.defineProperty(URL, 'revokeObjectURL', {
          writable: true,
          value: vi.fn(),
        });
      }
      const createObjectUrlSpy = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mock-validated-url');
      const revokeObjectUrlSpy = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});

      render(<PharmacyDataEngineView language="en" />);

      fireEvent.click(screen.getByText(/4. Secure Data Export/i));

      // Clicking primary export button opens Schema Integrity Validation gate BEFORE downloading
      fireEvent.click(screen.getByTestId('primary-format-download-btn'));
      expect(createObjectUrlSpy).not.toHaveBeenCalled();

      const valModal = screen.getByTestId('schema-validation-modal');
      expect(valModal).toBeInTheDocument();
      expect(within(valModal).getByTestId('schema-validation-verdict')).toHaveTextContent(
        /Schema Integrity Verified · Ready to Finalize Download/i
      );
      expect(within(valModal).getByTestId('schema-validation-checks-table')).toBeInTheDocument();
      expect(within(valModal).getByText(/Standardized CSV Schema Header Conformance/i)).toBeInTheDocument();
      expect(within(valModal).getByText(/Zero-PHI Safe Harbor Leakage Verification/i)).toBeInTheDocument();

      const finalizeBtn = within(valModal).getByTestId('finalize-validated-download-btn');
      expect(finalizeBtn).not.toBeDisabled();

      // Finalizing download after validation passes triggers Blob creation & closes modal
      fireEvent.click(finalizeBtn);
      expect(createObjectUrlSpy).toHaveBeenCalledTimes(1);
      expect(screen.queryByTestId('schema-validation-modal')).not.toBeInTheDocument();

      createObjectUrlSpy.mockRestore();
      revokeObjectUrlSpy.mockRestore();
    });
  });

  describe('Visual Privacy Exposure Map & PII Density Prioritization', () => {
    it('ranks dataset columns by raw PII density and reflects aggressive field_suppress rules', () => {
      const patients = offlineDb.getPatients();
      const encounters = offlineDb.getEncounters();
      const pharmacyDispensations = offlineDb.getIngestedPharmacyRecords('all');
      const baselinePipeline = offlineDb.getDeidentificationPipelines()[0];

      const baselineProfile = computePrivacyExposureProfile({
        patients,
        encounters,
        pharmacyDispensations,
        activePipelineConfig: baselinePipeline,
      });

      expect(baselineProfile.fields.length).toBe(10);
      expect(baselineProfile.criticalCount).toBe(3);
      expect(baselineProfile.highCount).toBe(4);
      expect(baselineProfile.totalRawPiiInstances).toBeGreaterThan(0);

      // Highest PII density columns ranked first
      expect(['patientName', 'nationalHealthId', 'phone']).toContain(baselineProfile.fields[0].fieldKey);
      expect(baselineProfile.fields[0].severity).toBe('CRITICAL');
      expect(baselineProfile.fields[baselineProfile.fields.length - 1].fieldKey).toBe('atcCode');
      expect(baselineProfile.fields[baselineProfile.fields.length - 1].severity).toBe('LOW');

      // Adding an aggressive field_suppress rule drops residual exposure to 0%
      const hardenedPipeline = {
        ...baselinePipeline,
        customRules: [
          ...baselinePipeline.customRules,
          {
            id: 'test-suppress-nid',
            name: 'Aggressive Mask: nationalHealthId',
            ruleType: 'field_suppress' as const,
            pattern: 'nationalHealthId',
            replacement: '[PURGED_NATIONALHEALTHID]',
            scope: 'structured_fields' as const,
            caseSensitive: false,
            enabled: true,
            createdAt: new Date().toISOString(),
          },
        ],
      };

      const hardenedProfile = computePrivacyExposureProfile({
        patients,
        encounters,
        pharmacyDispensations,
        activePipelineConfig: hardenedPipeline,
      });

      const nidField = hardenedProfile.fields.find((f) => f.fieldKey === 'nationalHealthId');
      expect(nidField?.isAggressivelyPrioritized).toBe(true);
      expect(nidField?.postScrubResidualPct).toBe(0);
    });

    it('renders Privacy Exposure Map in Tab 2, supports filtering/selection, and prioritizes aggressive masking', () => {
      render(<PharmacyDataEngineView language="en" />);

      fireEvent.click(screen.getByText(/2. Clinical Note & PII Scrubber/i));

      const exposureMap = screen.getByTestId('privacy-exposure-map');
      expect(exposureMap).toBeInTheDocument();
      expect(within(exposureMap).getByTestId('privacy-exposure-recharts')).toBeInTheDocument();
      expect(within(exposureMap).getByTestId('privacy-exposure-heatmap')).toBeInTheDocument();

      // Low-risk atcCode cell visible in "All Columns" mode
      expect(within(exposureMap).getByTestId('exposure-cell-atcCode')).toBeInTheDocument();

      // Switch to Critical & High Only filter
      fireEvent.click(within(exposureMap).getByTestId('exposure-filter-high'));
      expect(within(exposureMap).queryByTestId('exposure-cell-atcCode')).not.toBeInTheDocument();
      expect(within(exposureMap).getByTestId('exposure-cell-nationalHealthId')).toBeInTheDocument();

      // Click column cell to inspect remediation guidance
      fireEvent.click(within(exposureMap).getByTestId('exposure-cell-nationalHealthId'));
      expect(within(exposureMap).getByTestId('exposure-selected-detail')).toHaveTextContent(
        /nationalHealthId \/ clinicNumber/i
      );

      // Click Suppress Column on patientName to prioritize aggressive masking
      const suppressBtn = within(exposureMap).getByTestId('prioritize-mask-patientName');
      expect(suppressBtn).toHaveTextContent(/Suppress Column/i);
      fireEvent.click(suppressBtn);

      expect(within(exposureMap).getByTestId('prioritize-mask-patientName')).toHaveTextContent(
        /Masked \(0% Risk\)/i
      );
      expect(within(exposureMap).getByTestId('exposure-cell-patientName')).toHaveTextContent(
        /Residual 0%/i
      );

      // Verify custom suppression rule persisted into Tab 5 active pipeline rules registry
      fireEvent.click(screen.getByTestId('tab-batch-pipelines'));
      expect(screen.getByText(/Aggressive Mask: patientName/i)).toBeInTheDocument();
    });
  });

  describe('Non-Sensitive Scrubbing Log & Export Audit Trail', () => {
    it('maintains persistent non-sensitive export audit entries and serializes CSV/JSON without PHI', () => {
      const initialLogs = offlineDb.getScrubbingLogs();
      expect(initialLogs.length).toBeGreaterThanOrEqual(3);

      const ruleMeta = offlineDb.buildScrubbingRulesFromCategory('drug_betterment_pharmacology', [
        'Custom Rule: Zero-PHI Gate Verified',
      ]);
      const created = offlineDb.recordScrubbingLog({
        operationType: 'RESEARCH_EXPORT_DOWNLOAD',
        selectedCategory: 'drug_betterment_pharmacology',
        categoryLabel: ruleMeta.categoryLabel,
        outputFormat: 'sql',
        recordCount: 14,
        piiFieldsScrubbedCount: 196,
        complianceStandard: ruleMeta.complianceStandard,
        rulesApplied: ruleMeta.rulesApplied,
        schemaValidationStatus: 'VERIFIED',
        certificateDigestShort: 'sha256:aa1122...bb33',
        zeroPhiAttested: true,
      });

      expect(created.logId).toMatch(/^SCRUB-\d{8}-\d+$/);
      const updatedLogs = offlineDb.getScrubbingLogs();
      expect(updatedLogs[0].logId).toBe(created.logId);
      expect(
        updatedLogs[0].rulesApplied.some((r) => r.startsWith('Pharmacological Coding:'))
      ).toBe(true);
      expect(
        updatedLogs[0].rulesApplied.some((r) => r.startsWith('Entity Masking:'))
      ).toBe(true);

      const csvOut = offlineDb.exportScrubbingLogsCsv();
      const jsonOut = offlineDb.exportScrubbingLogsJson();
      const parsedJson = JSON.parse(jsonOut);

      expect(parsedJson.containsPhiOrPii).toBe(false);
      expect(csvOut).toContain(created.logId);
      // Confirm zero raw patient PII in audit ledger exports
      expect(csvOut).not.toMatch(/Mbarga Jean-Luc|\+237 677 88 99 00/);
      expect(jsonOut).not.toMatch(/Mbarga Jean-Luc|\+237 677 88 99 00/);
    });

    it('renders Scrubbing Log in Tab 4, supports filtering/rule expansion, and logs new exports live', () => {
      if (!URL.createObjectURL) {
        Object.defineProperty(URL, 'createObjectURL', {
          writable: true,
          value: vi.fn(() => 'blob:mock-log-url'),
        });
      }
      if (!URL.revokeObjectURL) {
        Object.defineProperty(URL, 'revokeObjectURL', {
          writable: true,
          value: vi.fn(),
        });
      }
      const createObjectUrlSpy = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mock-log-url');
      const revokeObjectUrlSpy = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});

      render(<PharmacyDataEngineView language="en" />);
      fireEvent.click(screen.getByText(/4. Secure Data Export/i));

      const logSection = screen.getByTestId('scrubbing-log-section');
      expect(logSection).toBeInTheDocument();
      expect(within(logSection).getByTestId('scrubbing-log-table')).toBeInTheDocument();

      const beforeCount = Number(
        within(logSection).getByTestId('scrubbing-log-total-count').textContent || '0'
      );
      expect(beforeCount).toBeGreaterThanOrEqual(3);

      // Expand applied rules on first log entry
      const expandButtons = within(logSection).getAllByText(/more rules/i);
      expect(expandButtons.length).toBeGreaterThan(0);
      fireEvent.click(expandButtons[0]);
      expect(within(logSection).getByText(/Show fewer rules/i)).toBeInTheDocument();

      // Category filtering & search empty-state recovery
      fireEvent.click(within(logSection).getByTestId('scrubbing-log-filter-ai'));
      expect(within(logSection).getByText(/AI \/ Machine Learning Model Training/i)).toBeInTheDocument();

      const searchInput = within(logSection).getByTestId('scrubbing-log-search');
      fireEvent.change(searchInput, { target: { value: 'NONEXISTENT_XYZ_RULE' } });
      expect(within(logSection).getByTestId('scrubbing-log-empty')).toBeInTheDocument();

      fireEvent.click(within(logSection).getByTestId('scrubbing-log-reset-filters'));
      expect(within(logSection).getByTestId('scrubbing-log-table')).toBeInTheDocument();

      // Switch export category to Drug Betterment & finalize a validated download
      fireEvent.change(screen.getByTestId('export-category-selector'), {
        target: { value: 'drug_betterment_pharmacology' },
      });
      const modal = screen.getByTestId('scrubbed-preview-modal');
      fireEvent.click(within(modal).getByText(/Close Preview/i));

      fireEvent.click(screen.getByTestId('primary-format-download-btn'));
      const valModal = screen.getByTestId('schema-validation-modal');
      fireEvent.click(within(valModal).getByTestId('finalize-validated-download-btn'));

      const afterCount = Number(
        within(screen.getByTestId('scrubbing-log-section'))
          .getByTestId('scrubbing-log-total-count')
          .textContent || '0'
      );
      expect(afterCount).toBe(beforeCount + 1);

      // Export audit ledger itself as CSV & JSON
      fireEvent.click(within(logSection).getByTestId('download-scrubbing-log-csv'));
      fireEvent.click(within(logSection).getByTestId('download-scrubbing-log-json'));
      expect(createObjectUrlSpy).toHaveBeenCalledTimes(3);

      createObjectUrlSpy.mockRestore();
      revokeObjectUrlSpy.mockRestore();
    });
  });

  describe('Security Hardening, RBAC Gating, Study Salt Rotation, Custom Rule Unification & FHIR R4', () => {
    it('enforces CLINICAL_PHI_EXPORT RBAC lock on Tab 1 Identified toggle and binds active actor name in Tab 4', () => {
      // Sign in as unprivileged clinician
      offlineDb.login('doctor@mobileemr.cm', 'doctor123');
      render(<PharmacyDataEngineView language="en" />);

      const identifiedBtn = screen.getByTestId('mode-identified-btn') as HTMLButtonElement;
      expect(identifiedBtn).toBeDisabled();
      expect(identifiedBtn).toHaveTextContent(/Identified \(Locked\)/i);

      // Navigate to Tab 4 & confirm authenticated actor (not hardcoded Diane Ngono)
      fireEvent.click(screen.getByText(/4. Secure Data Export/i));
      const actorBadge = screen.getByTestId('export-active-actor-name');
      expect(actorBadge).toHaveTextContent(/Dr\. Kwame Mensah, MD/i);
      expect(actorBadge).not.toHaveTextContent(/Super Admin Diane Ngono/i);
    });

    it('unifies Exposure Map / Tab 5 custom column suppression rules directly into Tab 4 research exports', () => {
      const pipeline = offlineDb.getDeidentificationPipelines()[0];
      const hardenedCustomRules = [
        ...pipeline.customRules,
        {
          id: 'test-unify-diag',
          name: 'Suppress Primary Diagnosis ICD-10',
          ruleType: 'field_suppress' as const,
          pattern: 'indicationIcd10',
          replacement: '[PURGED_ICD10]',
          scope: 'structured_fields' as const,
          caseSensitive: false,
          enabled: true,
          createdAt: new Date().toISOString(),
        },
      ];

      const csvWithCustom = offlineDb.exportResearchClinicalDataset({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        customRules: hardenedCustomRules,
      });

      expect(csvWithCustom.customRulesApplied).toContain('Suppress Primary Diagnosis ICD-10');
      expect(csvWithCustom.data).toContain('[PURGED_ICD10]');

      const validation = offlineDb.validateResearchExportIntegrity({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        data: csvWithCustom.data,
        filename: csvWithCustom.filename,
        recordCount: csvWithCustom.recordCount,
      });
      expect(validation.isValid).toBe(true);
      expect(validation.kAnonymityReport?.kAnonymitySatisfied).toBe(true);
    });

    it('rotates per-study HMAC-SHA256 salts and exports/ingests HL7 FHIR R4 Bundles via UI & engine', async () => {
      offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
      render(<PharmacyDataEngineView language="en" />);

      // 1. Ingest a FHIR R4 Bundle via Tab 1 Modal
      const countBefore = offlineDb.getIngestedPharmacyRecords().length;
      fireEvent.click(screen.getByTestId('open-fhir-ingest-btn'));
      const ingestModal = screen.getByTestId('fhir-ingest-modal');
      expect(ingestModal).toBeInTheDocument();
      fireEvent.click(within(ingestModal).getByTestId('submit-fhir-ingest-btn'));
      await vi.waitFor(() => {
        expect(screen.queryByTestId('fhir-ingest-modal')).not.toBeInTheDocument();
      });
      expect(offlineDb.getIngestedPharmacyRecords().length).toBe(countBefore + 1);

      // 2. Test Hybrid NER Scrubber button in Tab 2 (offline fallback completes cleanly)
      fireEvent.click(screen.getByText(/2. Clinical Note & PII Scrubber/i));
      fireEvent.click(screen.getByTestId('run-hybrid-ner-btn'));
      await vi.waitFor(() => {
        expect(screen.getByTestId('hybrid-ner-output')).toHaveTextContent(/\[PHONE_REDACTED\]/);
      });

      // 3. Test Study Salt Rotation & FHIR R4 + k-Anonymity Schema Gate in Tab 4
      fireEvent.click(screen.getByText(/4. Secure Data Export/i));
      expect(screen.getByTestId('study-salt-version-badge')).toHaveTextContent(/Key v1/i);
      fireEvent.click(screen.getByTestId('rotate-study-salt-btn'));
      await vi.waitFor(() => {
        expect(screen.getByTestId('study-salt-version-badge')).toHaveTextContent(/Key v2/i);
      });

      // Switch format selector to FHIR R4 and trigger validation modal
      fireEvent.click(screen.getByTestId('format-btn-fhir_json'));
      fireEvent.click(screen.getByTestId('primary-format-download-btn'));

      const valModal = screen.getByTestId('schema-validation-modal');
      expect(valModal).toBeInTheDocument();
      expect(within(valModal).getByTestId('schema-validation-kanon-summary')).toHaveTextContent(/PASS \(k >= 5\)/i);
      expect(within(valModal).getByTestId('finalize-validated-download-btn')).not.toBeDisabled();
    });

    it('supports Zero-PHI Client Isolation toggle, Step-Up MFA unlock, FHIR DLQ capture, and Async Bulk Export jobs', async () => {
      if (!URL.createObjectURL) {
        Object.defineProperty(URL, 'createObjectURL', {
          writable: true,
          value: vi.fn(() => 'blob:mock-async-url'),
        });
      }

      offlineDb.login('superadmin@opeshealth.com', 'superadmin123');
      render(<PharmacyDataEngineView language="en" />);

      // 1. Trigger Step-Up MFA modal when authorized admin clicks Identified toggle
      const idBtn = screen.getByTestId('mode-identified-btn') as HTMLButtonElement;
      expect(idBtn).not.toBeDisabled();
      fireEvent.click(idBtn);

      const mfaModal = await screen.findByTestId('stepup-mfa-modal');
      expect(mfaModal).toBeInTheDocument();
      fireEvent.change(within(mfaModal).getByTestId('stepup-mfa-input'), {
        target: { value: '482910' },
      });
      fireEvent.click(within(mfaModal).getByTestId('submit-stepup-mfa-btn'));

      await vi.waitFor(() => {
        expect(screen.queryByTestId('stepup-mfa-modal')).not.toBeInTheDocument();
      });
      expect(screen.getByTestId('stepup-mfa-verified-badge')).toBeInTheDocument();

      // 2. Enable Zero-PHI Client Isolation toggle -> locks Identified button back down
      const isoToggle = screen.getByTestId('zero-phi-isolation-toggle');
      fireEvent.click(isoToggle);
      expect(isoToggle).toHaveTextContent(/Zero-PHI Isolation: ON/i);
      expect(screen.getByTestId('mode-identified-btn')).toBeDisabled();

      // Disable back for clean state
      fireEvent.click(isoToggle);

      // 3. Submit invalid JSON inside FHIR modal -> creates Dead-Letter Queue entry
      fireEvent.click(screen.getByTestId('open-fhir-ingest-btn'));
      const fhirModal = screen.getByTestId('fhir-ingest-modal');
      fireEvent.change(within(fhirModal).getByTestId('fhir-ingest-textarea'), {
        target: { value: '{ "resourceType": "InvalidResource" }' },
      });
      fireEvent.click(within(fhirModal).getByTestId('submit-fhir-ingest-btn'));

      await vi.waitFor(() => {
        expect(within(fhirModal).getByTestId('fhir-dlq-list')).toHaveTextContent(/FHIR-DLQ-/);
      });
      fireEvent.click(within(fhirModal).getByLabelText(/Close FHIR Ingestion Modal/i));

      // 4. Queue Async Background Export Job in Tab 4
      fireEvent.click(screen.getByText(/4. Secure Data Export/i));
      fireEvent.click(screen.getByTestId('queue-async-export-btn'));

      await vi.waitFor(() => {
        const jobCard = screen.getByTestId('async-export-job-card');
        expect(jobCard).toHaveTextContent(/EXP-JOB-/);
        expect(jobCard).toHaveTextContent(/completed/i);
      });
    });
  });
});

