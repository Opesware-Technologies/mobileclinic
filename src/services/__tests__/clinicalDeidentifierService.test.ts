/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Comprehensive Unit Tests for ClinicalDeidentifierService (HIPAA Safe Harbor 45 CFR § 164.514(b)(2))
 * Opes Health Systems
 */

import { describe, it, expect } from 'vitest';
import crypto from 'node:crypto';
import {
  clinicalDeidentifier,
  ClinicalDeidentifierService,
} from '../clinicalDeidentifierService.ts';
import { Patient, ClinicalEncounter, TriageVitalsRecord } from '../../types/index.ts';

describe('ClinicalDeidentifierService — HIPAA Safe Harbor PII Scrubber', () => {
  const service = new ClinicalDeidentifierService('TEST-SALT-2026');

  describe('calculateSafeHarborAgeBand & HIPAA Rule 18 Clamping', () => {
    it('aggregates all individuals older than 89 into an unstratified "90+" category', () => {
      // Rule 18 test cases
      expect(service.calculateSafeHarborAgeBand(90)).toEqual({
        ageBand: '90+',
        isOver89Clamped: true,
      });

      expect(service.calculateSafeHarborAgeBand(94)).toEqual({
        ageBand: '90+',
        isOver89Clamped: true,
      });

      expect(service.calculateSafeHarborAgeBand(105)).toEqual({
        ageBand: '90+',
        isOver89Clamped: true,
      });

      // From DOB string: 1932-02-18 (age 94 in 2026)
      const resDob94 = service.calculateSafeHarborAgeBand('1932-02-18');
      expect(resDob94.ageBand).toBe('90+');
      expect(resDob94.isOver89Clamped).toBe(true);
    });

    it('bins non-geriatric ages into 5-year brackets without clamping', () => {
      expect(service.calculateSafeHarborAgeBand(3)).toEqual({
        ageBand: '0-4',
        isOver89Clamped: false,
      });

      expect(service.calculateSafeHarborAgeBand(7)).toEqual({
        ageBand: '5-9',
        isOver89Clamped: false,
      });

      expect(service.calculateSafeHarborAgeBand(34)).toEqual({
        ageBand: '30-34',
        isOver89Clamped: false,
      });

      expect(service.calculateSafeHarborAgeBand(88)).toEqual({
        ageBand: '85-89',
        isOver89Clamped: false,
      });
    });
  });

  describe('NLP & Regular Expression Free-Text Clinical Note Scrubber', () => {
    it('redacts patient names, phone numbers, emails, calendar dates, national IDs, and locations', () => {
      const rawClinicalText = `
        Patient Mbarga Jean-Luc, 58yo male (DOB: 14/05/1968, Tel: +237 677 88 99 00, INS-CMR-1968-99412),
        residing in Quartier Bastos, Yaoundé. Presented on 10/11/2026 with fever and dyspnea.
        Referred by Dr. Arthur Essomba. Prescribed Ceftriaxone 1g IV daily for 7 days.
        Emergency contact spouse Marie Mbarga at +237 699 12 34 56 (email: mbarga.family@yahoo.fr).
      `;

      const scrub = service.scrubFreeTextClinicalNotes(rawClinicalText, 'Mbarga Jean-Luc');

      // Verify all direct identifiers are replaced with tokens
      expect(scrub.scrubbedText).not.toContain('+237 677 88 99 00');
      expect(scrub.scrubbedText).not.toContain('+237 699 12 34 56');
      expect(scrub.scrubbedText).not.toContain('mbarga.family@yahoo.fr');
      expect(scrub.scrubbedText).not.toContain('INS-CMR-1968-99412');
      expect(scrub.scrubbedText).not.toContain('14/05/1968');
      expect(scrub.scrubbedText).not.toContain('10/11/2026');
      expect(scrub.scrubbedText).not.toContain('Quartier Bastos');

      // Tokens should be present
      expect(scrub.scrubbedText).toContain('[PHONE_REDACTED]');
      expect(scrub.scrubbedText).toContain('[EMAIL_REDACTED]');
      expect(scrub.scrubbedText).toContain('[NATIONAL_ID_REDACTED]');
      expect(scrub.scrubbedText).toContain('[DATE_REDACTED]');
      expect(scrub.scrubbedText).toContain('[NAME_REDACTED]');
      expect(scrub.scrubbedText).toContain('[LOCATION_REDACTED]');

      // Clinical information strictly preserved
      expect(scrub.scrubbedText).toContain('fever and dyspnea');
      expect(scrub.scrubbedText).toContain('Ceftriaxone 1g IV daily');

      expect(scrub.redactionCount).toBeGreaterThanOrEqual(6);
    });

    it('handles empty or non-string text gracefully', () => {
      const emptyScrub = service.scrubFreeTextClinicalNotes('');
      expect(emptyScrub.scrubbedText).toBe('');
      expect(emptyScrub.redactionCount).toBe(0);
    });
  });

  describe('Patient Record De-identification', () => {
    const mockPatient: Patient = {
      id: 'p-101',
      clinicNumber: 'CMR-LT-2026-081',
      nationalHealthId: 'INS-CMR-2026-89102-LT',
      fullName: 'Maria Elena Santos',
      age: 94, // Geriatric to test >89 clamp
      gender: 'female',
      phone: '+237 670 23 89 01',
      village: 'Bonassama Village (Quartier 4)',
      region: 'Littoral',
      healthDistrict: 'District de Santé de Bonassama',
      coordinates: { lat: 4.0721, lng: 9.6842 },
      emergencyContact: 'Carlos Santos (Spouse) +237 670 23 89 02',
      knownAllergies: ['Penicillin'],
      chronicConditions: ['Hypertension', 'Osteoarthritis'],
      registeredAt: '2026-11-09T08:30:00Z',
    };

    it('strips all direct PII fields and generates deterministic research tokens', () => {
      const result = service.deidentifyPatient(mockPatient);
      const deid = result.deidentified;

      expect(result.piiFieldsCount).toBe(8); // fullName, phone, village, district, clinicNumber, nationalHealthId, emergencyContact, coordinates

      // Direct identifiers stripped
      expect((deid as any).fullName).toBeUndefined();
      expect((deid as any).phone).toBeUndefined();
      expect((deid as any).village).toBeUndefined();
      expect((deid as any).healthDistrict).toBeUndefined();
      expect((deid as any).emergencyContact).toBeUndefined();
      expect((deid as any).nationalHealthId).toBeUndefined();
      expect((deid as any).coordinates).toBeUndefined();

      // Pseudonyms and Safe Harbor brackets generated (RFC 2104 HMAC-SHA256 64-hex)
      expect(deid.researchSubjectToken).toMatch(/^PT-RES-[A-F0-9]{64}$/);
      expect(deid.ageBand).toBe('90+');
      expect(deid.gender).toBe('female');
      expect(deid.region).toBe('Littoral');
      expect(deid.knownAllergies).toEqual(['Penicillin']);
      expect(deid.chronicConditions).toEqual(['Hypertension', 'Osteoarthritis']);
      expect(deid.cohortRegistrationYear).toBe(2026);
      expect(deid.complianceStandard).toBe('HIPAA_SAFE_HARBOR_18_IDENTIFIERS');
    });

    it('ensures deterministic tokens map consistently given the same identifier and salt', () => {
      const tokenA = service.generatePseudonymToken('PT-RES', 'patient-x');
      const tokenB = service.generatePseudonymToken('PT-RES', 'patient-x');
      const tokenDiff = service.generatePseudonymToken('PT-RES', 'patient-y');

      expect(tokenA).toBe(tokenB);
      expect(tokenA).not.toBe(tokenDiff);
    });
  });

  describe('Clinical Encounter De-identification', () => {
    const mockEncounter: ClinicalEncounter = {
      id: 'enc-202',
      patientId: 'p-101',
      patientName: 'Maria Elena Santos',
      clinicNumber: 'CMR-LT-2026-081',
      clinicianName: 'Dr. Kwame Mensah, MD',
      clinicianRole: 'doctor',
      date: '2026-11-10T14:30:00Z',
      chiefComplaint: 'Patient Maria Elena Santos has fever 38.8C since 08/11/2026, tel +237 670 23 89 01.',
      examinationNotes: 'Dr. Kwame Mensah observed bilateral lung crackles. Resident of Bonassama Village.',
      primaryDiagnosis: 'B50.9 Plasmodium falciparum malaria',
      secondaryDiagnosis: 'I10 Essential hypertension',
      vitals: {
        systolicBp: 138,
        diastolicBp: 88,
        heartRate: 98,
        temperatureC: 38.8,
        spO2Percent: 97,
      },
      labTests: [
        {
          id: 'lab-1',
          testName: 'Malaria Rapid Diagnostic Test',
          result: 'Positive',
          conductedAt: '2026-11-10T14:45:00Z',
        },
      ],
      prescriptions: [
        {
          medicationId: 'med-act',
          medicationName: 'Artemether + Lumefantrine 20/120mg',
          dosage: '4 tablets BID',
          frequency: 'Twice daily with meals',
          durationDays: 3,
          quantityDispensed: 24,
          instructions: 'Take with food or milk',
        },
      ],
      followUpRequired: true,
      followUpDate: '2026-11-14T09:00:00Z',
      followUpReason: 'Clinical cure verification',
    };

    it('scrubs encounter PII, scrubs notes, and generalizes timestamps', () => {
      const result = service.deidentifyClinicalEncounter(mockEncounter);
      const deid = result.deidentified;

      expect(deid.researchEncounterToken).toMatch(/^ENC-RES-[A-F0-9]{64}$/);
      expect(deid.researchSubjectToken).toMatch(/^PT-RES-[A-F0-9]{64}$/);

      // Generalized timestamps (no exact day/hour)
      expect(deid.encounterYear).toBe(2026);
      expect(deid.encounterQuarter).toBe('2026-Q4');
      expect(deid.relativeStudyDayOffset).toBeDefined();

      // Free text notes scrubbed of embedded PII
      expect(deid.scrubbedChiefComplaint).not.toContain('Maria Elena Santos');
      expect(deid.scrubbedChiefComplaint).not.toContain('+237 670 23 89 01');
      expect(deid.scrubbedChiefComplaint).not.toContain('08/11/2026');
      expect(deid.scrubbedChiefComplaint).toContain('[NAME_REDACTED]');
      expect(deid.scrubbedChiefComplaint).toContain('[PHONE_REDACTED]');

      expect(deid.scrubbedExaminationNotes).not.toContain('Dr. Kwame Mensah');
      expect(deid.scrubbedExaminationNotes).toContain('[NAME_REDACTED]');

      // Clinical pharmacology & diagnostics strictly retained
      expect(deid.primaryDiagnosisIcd10).toBe('B50.9 Plasmodium falciparum malaria');
      expect(deid.vitals.temperatureC).toBe(38.8);
      expect(deid.prescriptions[0].medicationName).toBe('Artemether + Lumefantrine 20/120mg');
      expect(deid.labTestsConductedCount).toBe(1);
    });
  });

  describe('Batch De-identification & Compliance Certification', () => {
    it('processes batch records and issues a cryptographic HIPAA compliance certificate', () => {
      const mockPatient: Patient = {
        id: 'p-1',
        clinicNumber: 'CLN-1',
        fullName: 'Jean Paul Biya',
        age: 45,
        gender: 'male',
        phone: '+237 677 00 11 22',
        village: 'Quartier Bastos',
        region: 'Centre',
        healthDistrict: 'Yaounde 1',
        emergencyContact: 'Chantal Biya +237 699 00 11 22',
        knownAllergies: [],
        chronicConditions: [],
        registeredAt: '2026-01-01',
      };

      const mockEncounter: ClinicalEncounter = {
        id: 'enc-1',
        patientId: 'p-1',
        patientName: 'Jean Paul Biya',
        clinicNumber: 'CLN-1',
        clinicianName: 'Dr. Joseph Ekwalla',
        clinicianRole: 'doctor',
        date: '2026-11-01',
        chiefComplaint: 'Headache and fatigue',
        examinationNotes: 'BP 120/80',
        primaryDiagnosis: 'R51 Headache',
        vitals: {},
        labTests: [],
        prescriptions: [],
        followUpRequired: false,
      };

      const mockTriage: TriageVitalsRecord = {
        id: 'tr-1',
        patientId: 'p-1',
        preconsultId: 'pc-1',
        vitals: { heartRate: 72 },
        recordedBy: 'Nurse Fatima',
        recordedAt: '2026-11-01',
        acuity: 'routine',
      };

      const batchResult = service.deidentifyBatch({
        patients: [mockPatient],
        encounters: [mockEncounter],
        triageVitals: [mockTriage],
      });

      expect(batchResult.deidentifiedPatients).toHaveLength(1);
      expect(batchResult.deidentifiedEncounters).toHaveLength(1);
      expect(batchResult.deidentifiedTriage).toHaveLength(1);

      // Certificate validation
      const cert = batchResult.report;
      expect(cert.certificateId).toMatch(/^CERT-HIPAA-/);
      expect(cert.status).toBe('COMPLIANT_ZERO_PHI');
      expect(cert.reidentificationRiskEstimate).toBe('0.00% (Certified Safe Harbor)');
      expect(cert.totalEntitiesProcessed).toBe(3);
      expect(cert.totalPiiFieldsScrubbed).toBeGreaterThan(5);
      expect(cert.sha256CertificateHash).toMatch(/^SHA256:/);
    });

    it('exports de-identified cohort as formatted JSON and CSV datasets', () => {
      const mockPatient: Patient = {
        id: 'p-2',
        clinicNumber: 'CLN-2',
        fullName: 'Fadimatou Oumarou',
        age: 92, // >89 clamp
        gender: 'female',
        phone: '+237 691 33 44 55',
        village: 'Domayo',
        region: 'Far North',
        knownAllergies: [],
        chronicConditions: [],
        registeredAt: '2026-02-01',
      };

      const batchResult = service.deidentifyBatch({
        patients: [mockPatient],
      });

      // JSON export validation
      const jsonExport = service.exportAsJson(batchResult);
      expect(jsonExport).toContain('COMPLIANT_ZERO_PHI');
      expect(jsonExport).toContain('"ageBand": "90+"');
      expect(jsonExport).not.toContain('Fadimatou Oumarou');
      expect(jsonExport).not.toContain('+237 691 33 44 55');

      // CSV export validation
      const csvExport = service.exportPatientsCsv(batchResult.deidentifiedPatients);
      expect(csvExport).toContain('Research_Subject_Token,Age_Band,Gender,Region');
      expect(csvExport).toContain('"90+"');
      expect(csvExport).not.toContain('Fadimatou Oumarou');
    });
  });

  describe('RFC 2104 HMAC-SHA256, k-Anonymity Gate, Unified Custom Rules & FHIR R4', () => {
    it('produces exact RFC 2104 HMAC-SHA256 digests and unlinkable tokens across rotating study salts', () => {
      const saltV1 = 'OPES-STUDY-SALT-V1';
      const saltV2 = 'OPES-STUDY-SALT-V2';
      const subjectId = 'p-101';

      const tokenV1 = service.generatePseudonymToken('PT-RES', subjectId, saltV1);
      const tokenV2 = service.generatePseudonymToken('PT-RES', subjectId, saltV2);
      const expectedHex = crypto
        .createHmac('sha256', saltV1)
        .update(`PT-RES::${subjectId}`)
        .digest('hex')
        .toUpperCase();

      expect(tokenV1).toBe(`PT-RES-${expectedHex}`);
      expect(tokenV1).not.toBe(tokenV2);
    });

    it('suppresses small cohorts (< k) in enforceKAnonymity and blocks unsuppressed small cohorts in schema gate', () => {
      const cohort = Array.from({ length: 6 }, (_, i) => ({
        usubjid: `SUBJ-${i < 4 ? 'A' : `U-${i}`}`,
        cohortRegion: i < 4 ? 'Centre' : 'Adamaoua',
        ageBand: i < 4 ? '30-34' : '85-89',
        sexAtBirth: 'female',
        primaryDiagnosisIcd10: i < 4 ? 'B50.9 malaria' : 'E11.9 diabetes',
      }));

      const gated = service.enforceKAnonymity(cohort, 5);
      expect(gated.kAnonymityReport.kThreshold).toBe(5);
      expect(gated.kAnonymityReport.smallCellsDetected).toBeGreaterThanOrEqual(2);
      expect(gated.kAnonymityReport.smallCellsSuppressed).toBe(gated.kAnonymityReport.smallCellsDetected);
      expect(gated.kAnonymityReport.kAnonymitySatisfied).toBe(true);
      expect(gated.records[0].cohortRegion).toBe('NATIONAL_GENERALIZED');
      expect(gated.records[0].ageBand).toBe('0-99');

      // Direct validation of an unsuppressed small-cell CSV payload must fail CHK-K-ANONYMITY
      const unsuppressedCsv = [
        'USUBJID,VISITNUM,STUDYDAY,AGE_BAND,SEX,COHORT_REGION,FACILITY_TIER,VSORRES_SBP_MMHG,VSORRES_DBP_MMHG,VSORRES_HR_BPM,VSORRES_TEMP_C,VSORRES_SPO2_PCT,DIAG_ICD10_PRIMARY,RX_GENERIC,ATC_CODE,DOSE_TEXT,DURATION_DAYS,OUTCOME,CDISC_DOMAIN',
        'SUBJ-1,1,10,30-34,female,Centre,Tier 5,120,80,72,37.0,98,B50.9,Artemether,P01BF01,4 tab,3,recovered,DM/VS/CM',
        'SUBJ-2,1,12,85-89,male,North,Tier 4,130,85,76,37.5,97,J18.9,Amoxicillin,J01CA04,500mg,7,improving,DM/VS/CM',
      ].join('\n');

      const validation = service.validateExportPayloadAgainstSchema({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        data: unsuppressedCsv,
        filename: 'unsuppressed.csv',
        recordCount: 2,
      });

      expect(validation.isValid).toBe(false);
      expect(validation.checks.some((c) => c.checkId === 'CHK-K-ANONYMITY' && !c.passed)).toBe(true);
    });

    it('generates and parses anonymized HL7 FHIR R4 Bundles (Patient + MedicationDispense + Condition)', () => {
      const { bundle: sampleBundle } = service.generateAnonymizedFhirR4Bundle({
        patients: [],
        encounters: [],
        salt: 'FHIR-TEST-SALT',
        pharmacyRecords: [
          {
            recordToken: 'PHARM-REC-AAA',
            facilityGeneralTier: 'Level 5 National Referral Hospital',
            patientRegion: 'Centre',
            pseudonymPatientToken: 'PT-SH-AAA',
            ageBand: '30-34',
            gender: 'female',
            dispensationYear: 2026,
            dispensationQuarter: '2026-Q4',
            relativeDayOffset: 15,
            medicationName: 'Artemether + Lumefantrine 20/120mg',
            genericName: 'Artemether + Lumefantrine',
            atcCode: 'P01BF01',
            drugCategory: 'antimalarial',
            formulation: 'tablet',
            dosage: '4 tablets BID',
            frequency: 'BID',
            durationDays: 3,
            quantityDispensed: 24,
            unit: 'tablets',
            indicationIcd10: 'B50.9',
            indicationDescription: 'Uncomplicated malaria',
            adverseReactionObserved: false,
            therapeuticOutcome: 'recovered',
            pseudonymPrescriberToken: 'PRAC-SH-AAA',
            prescriberSpecialty: 'doctor',
            facilityRegion: 'Centre',
            unitCostXaf: 1500,
            totalCostXaf: 3000,
            paymentMethod: 'cash',
            deidentifiedAt: '2026-11-12T08:00:00Z',
            complianceStandard: 'HIPAA_SAFE_HARBOR_18_IDENTIFIERS',
          },
        ],
      });

      expect(sampleBundle.resourceType).toBe('Bundle');
      expect(sampleBundle.entry.some((e) => e.resource.resourceType === 'Patient')).toBe(true);
      expect(sampleBundle.entry.some((e) => e.resource.resourceType === 'MedicationDispense')).toBe(true);
      expect(sampleBundle.entry.some((e) => e.resource.resourceType === 'Condition')).toBe(true);

      const fhirCheck = service.validateExportPayloadAgainstSchema({
        exportCategory: 'clinical_medicine_research',
        format: 'fhir_json',
        data: JSON.stringify(sampleBundle),
        filename: 'test-export.fhir.json',
        recordCount: 1,
      });
      expect(fhirCheck.checks.some((c) => c.checkId === 'CHK-FHIR-BUNDLE' && c.passed)).toBe(true);

      const parsedIngest = service.parseFhirR4BundleToIngestions({
        resourceType: 'Bundle',
        type: 'collection',
        entry: [
          {
            resource: {
              resourceType: 'Patient',
              id: 'p-fhir-99',
              name: [{ text: 'Claire Ngoh' }],
              birthDate: '1986-07-04',
              gender: 'female',
              telecom: [{ system: 'phone', value: '+237 677 00 11 22' }],
              address: [{ city: 'Douala', state: 'Littoral' }],
            },
          },
          {
            resource: {
              resourceType: 'Condition',
              code: { coding: [{ code: 'I10', display: 'Essential hypertension' }] },
            },
          },
          {
            resource: {
              resourceType: 'MedicationDispense',
              medicationCodeableConcept: {
                coding: [{ code: 'C08CA01', display: 'Amlodipine 10mg' }],
                text: 'Amlodipine 10mg',
              },
              quantity: { value: 30, unit: 'tablets' },
              whenHandedOver: '2026-11-12T08:00:00Z',
            },
          },
        ],
      });

      expect(parsedIngest.errors).toEqual([]);
      expect(parsedIngest.records).toHaveLength(1);
      expect(parsedIngest.records[0].medicationName).toBe('Amlodipine 10mg');
      expect(parsedIngest.records[0].atcCode).toBe('C08CA01');
      expect(parsedIngest.records[0].indicationIcd10).toBe('I10');
    });
  });
});
