/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the research de-identification payload engine ported to Java (D135-D139). The REAL TypeScript clinicalDeidentifier runs over synthetic
 * inputs (no real data) and the outputs are written to src/test/resources/golden/deid-export-vectors.json, which the Java test replays.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run deidExportGolden
 */
process.env.TZ = 'UTC'; // the TypeScript reads local-time date parts (a defect); the golden is generated in UTC and the Java port is UTC by contract
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { clinicalDeidentifier } from '../../services/clinicalDeidentifierService.ts';
import type { DeidentificationPipelineConfig, Patient } from '../../types/index.ts';

const FILE = path.resolve('src/test/resources/golden/deid-export-vectors.json');

const STD_ALL = { scrubNames: true, scrubPhones: true, scrubEmails: true, scrubDates: true, scrubNationalIds: true, scrubLocations: true, clampOver89: true };
const STD_NONE = { scrubNames: false, scrubPhones: false, scrubEmails: false, scrubDates: false, scrubNationalIds: false, scrubLocations: false, clampOver89: false };

const rule = (id: string, ruleType: string, pattern: string, replacement: string, scope: string, caseSensitive = false, enabled = true) => ({
  id, name: `rule ${id}`, description: '', ruleType, pattern, replacement, scope, caseSensitive, enabled,
}) as DeidentificationPipelineConfig['customRules'][number];

const CUSTOM = [
  rule('r1', 'regex', 'malaria|typhoid', '[DX]', 'all'),
  rule('r2', 'keyword_list', 'Douala, Bafoussam;Garoua', '[CITY]', 'free_text'),
  rule('r3', 'field_suppress', 'knownAllergies', '[SUPPRESSED]', 'all'),
  rule('r4', 'hash_pseudonymize', 'gender', '', 'all'),
  rule('r5', 'field_suppress', 'chronicConditions', 'DELETE_KEY', 'all'),
  rule('r6', 'regex', 'DISABLED', '[NO]', 'all', false, false),
  rule('r7', 'regex', 'Peanut', '[ALG]', 'structured_fields', true),
];

const cfg = (over: Partial<DeidentificationPipelineConfig>): DeidentificationPipelineConfig => ({
  id: 'pipe-x', name: 'Golden pipeline', description: '', presetOrigin: 'custom', pseudonymSalt: 'GOLDEN-TEST-SALT-0001', pseudonymPrefix: 'RSUB',
  ageStrategy: 'safe_harbor_5yr_90plus', temporalStrategy: 'year_quarter_offset', geoStrategy: 'region_only', standardRules: STD_ALL, customRules: [],
  createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z', ...over,
});

const CONFIGS: DeidentificationPipelineConfig[] = [
  cfg({ id: 'c-default' }),
  cfg({ id: 'c-decade', ageStrategy: 'decade_10yr_90plus', temporalStrategy: 'year_only', geoStrategy: 'country_only' }),
  cfg({ id: 'c-broad', ageStrategy: 'broad_lifecycle_strata', temporalStrategy: 'epi_week', geoStrategy: 'region_only' }),
  cfg({ id: 'c-suppress', ageStrategy: 'suppress_age', temporalStrategy: 'redact_all_dates', geoStrategy: 'redact_all_geo', pseudonymPrefix: 'XQ', pseudonymSalt: 'another-salt-ünï' }),
  cfg({ id: 'c-noclamp', ageStrategy: 'decade_10yr_90plus', standardRules: { ...STD_ALL, clampOver89: false } }),
  cfg({ id: 'c-none', standardRules: STD_NONE }),
  cfg({ id: 'c-custom', customRules: CUSTOM }),
  cfg({ id: 'c-custom2', customRules: [CUSTOM[0], CUSTOM[2], CUSTOM[6]], standardRules: { ...STD_ALL, scrubNames: false } }),
];

const patient = (n: number, age: number, over: Partial<Patient> = {}): Patient => ({
  id: `pat-${n}`, clinicNumber: `CN-${1000 + n}`, nationalHealthId: n % 3 === 0 ? undefined : `INS-CMR-${5000 + n}`, fullName: `Test Person${n} Famille${n}`, age,
  gender: (['male', 'female', 'other'] as const)[n % 3], phone: `6${70 + (n % 9)} 12 34 5${n % 10}`, village: `Village${n}`, region: n % 4 === 0 ? undefined : ['Littoral', 'Centre', 'Adamaoua'][n % 3],
  healthDistrict: n % 2 === 0 ? `District${n}` : undefined, emergencyContact: `Kin${n}`, knownAllergies: n % 2 ? ['Peanut', 'Penicillin'] : [], chronicConditions: n % 3 ? ['malaria history', 'Asthma'] : ['Hypertension'],
  registeredAt: `20${20 + (n % 7)}-${String(1 + (n * 5) % 12).padStart(2, '0')}-${String(1 + (n * 7) % 27).padStart(2, '0')}T12:00:00Z`, ...over,
});

const PATIENTS: Patient[] = [0, 4, 17, 34, 35, 64, 89, 90, 91, 105, 5, 12, 2, 0, 11].map((age, i) => patient(i + 1, age));
PATIENTS.push(patient(40, 30, { region: 'Littoral', registeredAt: '2026-12-31T12:00:00Z' }));
PATIENTS.push(patient(41, 30, { region: 'Littoral', registeredAt: '2026-01-01T12:00:00Z' }));

const TEXTS = [
  'Patient Jean Dupont, phone +237 677 12 34 56, email jean.d@example.org seen on 12/03/2026 at Quartier Bonanjo Douala.',
  'Call 670123456 or 233-456-7890; CNI 123456789012 and INS-CMR-A1-99 ID; CM-AB-12.',
  'On March 5th, 2026 and Dec 24 2025 and 2026-02-03 and 3.4.26; Mme Marie Claire reported malaria.',
  'Dr. Ngu Samuel and Prof Tabi examined Pt Bella; Rue de la Joie 12; Village Mbalmayo North; Avenue Kennedy.',
  'no identifiers here, only fever 38.5 and BP 120/80.',
  '',
  'ÉMILIE Fotso lives at Bloc 7 - and Émilie called 699 00 11 22 TWICE 699 00 11 22.',
  'malaria, typhoid and Typhoid, Douala bafoussam GAROUA done; Peanut allergy',
];
const NAME_HINTS: Array<string | undefined> = [undefined, 'Jean Dupont', 'Ngu', 'Marie Claire Fotso', 'Émilie Fotso', 'a.b+c (x)'];

const KANON_RECORDS = [
  ...Array.from({ length: 6 }, (_, i) => ({ researchSubjectToken: `T${i}`, ageBand: '30-34', gender: 'female', region: 'Littoral' })),
  ...Array.from({ length: 2 }, (_, i) => ({ researchSubjectToken: `U${i}`, ageBand: '35-39', gender: 'male', region: 'Centre' })),
  { researchSubjectToken: 'V0', ageBand: '90+', gender: 'other', region: 'Adamaoua' },
  { researchSubjectToken: 'V0', ageBand: '90+', gender: 'other', region: 'Adamaoua' },
  { researchSubjectToken: 'W0', ageBand: '10-14', gender: 'male', region: 'Littoral', cohortRegistrationPeriod: '2026-Q1' },
];

function build() {
  const tokens = [
    ['PT-RES', 'pat-1', 'SALT-A'], ['RSUB', 'pat-2', 'SALT-A'], ['RSUB', 'pat-2', 'SALT-B'], ['AI-SUBJ', '', 'SALT-A'], ['X', 'ünï-çödé 日本', 'k'.repeat(100)], ['X', 'id', 'k'.repeat(64)], ['X', 'id', 'k'.repeat(65)],
  ].map(([prefix, id, salt]) => ({ prefix, id, salt, token: clinicalDeidentifier.generatePseudonymToken(prefix, id, salt) }));

  const ages: Array<{ strategy: string; clamp: boolean; age: number; band: string }> = [];
  for (const strategy of ['safe_harbor_5yr_90plus', 'decade_10yr_90plus', 'broad_lifecycle_strata', 'suppress_age'] as const) {
    for (const clamp of [true, false]) {
      for (let age = -2; age <= 125; age++) ages.push({ strategy, clamp, age, band: clinicalDeidentifier.formatAgeByStrategy(age, strategy, clamp) });
    }
  }

  const scrubs: unknown[] = [];
  CONFIGS.forEach((c) => TEXTS.forEach((text, ti) => NAME_HINTS.forEach((hint, hi) => {
    if ((ti + hi) % 2 === 1 && c.id !== 'c-default' && c.id !== 'c-custom') return;
    const r = clinicalDeidentifier.scrubFreeTextWithPipeline(text, c, hint);
    scrubs.push({ config: c.id, text, hint: hint ?? null, scrubbedText: r.scrubbedText, standardMatches: r.standardMatches, customMatches: r.customMatches });
  })));

  const cohorts = CONFIGS.map((c) => {
    const r = clinicalDeidentifier.runConfigurableBatchPipeline({ patients: PATIENTS }, c, { datasetScopes: ['patients'] });
    return {
      config: c.id, records: r.processedPatients, totalStandardPiiScrubbed: r.totalStandardPiiScrubbed, totalCustomMatchesScrubbed: r.totalCustomMatchesScrubbed,
      totalFieldsSuppressedOrHashed: r.totalFieldsSuppressedOrHashed, ruleHits: r.ruleHits.map((h) => ({ ruleId: h.ruleId, matchCount: h.matchCount })),
    };
  });

  const kanon = [3, 5, 7].map((k) => {
    const r = clinicalDeidentifier.enforceKAnonymity(KANON_RECORDS, k);
    return { k, records: r.records, report: r.kAnonymityReport };
  });

  return { configs: CONFIGS, patients: PATIENTS, texts: TEXTS, tokens, ages, scrubs, cohorts, kanonInput: KANON_RECORDS, kanon };
}

describe('golden vectors: research de-identification engine', () => {
  it('matches the committed vector file (regenerate with UPDATE_GOLDEN=1)', () => {
    const doc = JSON.parse(JSON.stringify(build()));
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc, null, 1));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(doc.cohorts.length).toBe(CONFIGS.length);
    expect(doc).toEqual(committed);
  });
});
