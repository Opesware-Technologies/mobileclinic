/**
 * D592: golden vectors for the FHIR bundle export. Runs the REAL TypeScript `generateFhirBundle` (src/db/offlineSqlEngine.ts) on synthetic fixtures
 * with a frozen clock and writes fixture + expected output to src/test/resources/fhir/golden.json. The Java port is asserted against this file
 * (FhirBundleParityTest). Regenerate with: npx tsx scripts/generate-fhir-golden.ts
 * Only cases the Java port supports are generated: a known encounter, or a known patient with no encounter. The TS demo fallbacks (first patient,
 * hard-coded historical vitals) are not part of the port and are not exercised.
 */
import { writeFileSync, mkdirSync } from 'node:fs';

const FROZEN = Date.parse('2026-03-14T10:20:30.456Z');
const RealDate = Date;
class FrozenDate extends RealDate {
  constructor(...args: any[]) {
    if (args.length === 0) super(FROZEN);
    else super(...(args as [any]));
  }
  static now() { return FROZEN; }
}
(globalThis as any).Date = FrozenDate;

const { offlineDb } = await import('../src/db/offlineSqlEngine');

const patients = [
  { id: 'p-syn-1', clinicNumber: 'CLN-2026-0042', nationalHealthId: 'CM-INS-SYN-0001', fullName: 'Synthetic Patient One', age: 34, gender: 'female', phone: '+237600000001',
    village: 'Synthetic Village', region: 'Centre', healthDistrict: 'Synthetic HD', knownAllergies: [], chronicConditions: [], registeredAt: '2026-01-01T00:00:00Z' },
  { id: 'p-syn-2', clinicNumber: 'CLN-2026-0107', fullName: 'Synthetic Patient Two', age: 61, gender: 'male', phone: '+237600000002',
    village: 'Other Village', knownAllergies: [], chronicConditions: [], registeredAt: '2026-01-02T00:00:00Z' },
  { id: 'p-syn-3', clinicNumber: 'CLN-2026-0300', nationalHealthId: '', fullName: 'Synthetic Patient Three', age: 0, gender: 'other', phone: '+237600000003',
    village: 'Third Village', region: '', healthDistrict: '', knownAllergies: [], chronicConditions: [], registeredAt: '2026-01-03T00:00:00Z' },
];
const vitalsFull = { systolicBp: 128, diastolicBp: 82, heartRate: 76, temperatureC: 37.2, spO2Percent: 98 };
const encounters = [
  { id: 'enc-syn-malaria', patientId: 'p-syn-1', patientName: 'Synthetic Patient One', clinicNumber: 'CLN-2026-0042', clinicianName: 'Dr Synthetic', clinicianRole: 'doctor',
    date: '2026-03-10', chiefComplaint: 'Fever for three days', examinationNotes: 'n', primaryDiagnosis: 'Paludisme simple', vitals: vitalsFull, labTests: [],
    prescriptions: [
      { medicationId: 'lot-1', medicationName: 'Synthetic ACT', dosage: '1 tab', frequency: 'BID', durationDays: 3, quantityDispensed: 6, instructions: 'After food' },
      { medicationId: 'lot-2', medicationName: 'Synthetic Paracetamol', dosage: '500 mg', frequency: 'TID', durationDays: 2, quantityDispensed: 6, instructions: 'If fever' },
    ], followUpRequired: false },
  { id: 'enc-syn-htn', patientId: 'p-syn-2', patientName: 'Synthetic Patient Two', clinicNumber: 'CLN-2026-0107', clinicianName: 'Nurse Synthetic', clinicianRole: 'nurse',
    date: '2026-02-01', chiefComplaint: 'Headache', examinationNotes: 'n', primaryDiagnosis: 'Essential HYPERtension', vitals: { systolicBp: 162.5, diastolicBp: 101 }, labTests: [],
    prescriptions: [], followUpRequired: true },
  { id: 'enc-syn-diab', patientId: 'p-syn-3', patientName: 'Synthetic Patient Three', clinicNumber: 'CLN-2026-0300', clinicianName: 'Dr Synthetic', clinicianRole: 'doctor',
    date: '2026-01-15', chiefComplaint: 'Thirst', examinationNotes: 'n', primaryDiagnosis: 'Type 2 diabetes', vitals: { systolicBp: 0, diastolicBp: 80 }, labTests: [],
    prescriptions: [], followUpRequired: false },
  { id: 'enc-syn-other', patientId: 'p-syn-1', patientName: 'Synthetic Patient One', clinicNumber: 'CLN-2026-0042', clinicianName: 'Dr Synthetic', clinicianRole: 'doctor',
    date: '2026-03-12', chiefComplaint: 'Cough', examinationNotes: 'n', primaryDiagnosis: 'Acute bronchitis', vitals: { heartRate: 90 }, labTests: [],
    prescriptions: [], followUpRequired: false },
];

const st = (offlineDb as any).state;
st.patients = patients;
st.encounters = encounters;

const cases: any[] = [];
for (const e of encounters) cases.push({ name: 'encounter ' + e.id, encounterId: e.id, expected: offlineDb.generateFhirBundle(e.id) });
// a patient-only export (no encounter): in the TS this branch is reached with an unknown/absent encounter and a patient id
st.encounters = [];
cases.push({ name: 'patient only p-syn-2', patientId: 'p-syn-2', expected: offlineDb.generateFhirBundle(undefined, 'p-syn-2') });

mkdirSync('src/test/resources/fhir', { recursive: true });
writeFileSync('src/test/resources/fhir/golden.json', JSON.stringify({ frozenNow: new RealDate(FROZEN).toISOString(), patients, encounters, cases }, null, 1) + '\n');
console.log(`wrote ${cases.length} golden FHIR bundles`);
