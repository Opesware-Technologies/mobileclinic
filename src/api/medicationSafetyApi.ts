/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medication safety for prescribing (consultation, ordering desk).
 *  - checkMedicationSafety: POST /api/v1/orders-medication/medication-safety/checks (admin, clinician or pharmacist; flag api.orders_medication,
 *    gate medication_safety). The server checks against the clinic's OWN imported dataset; drugs and allergies must be coded (RxNorm, ATC, UNII, SNOMEDCT).
 *  - buildSafetyCheckRequest: codes the prescription lines and the free-text allergies with WHO ATC codes where the name is recognised; the rest is
 *    reported as not coded (never guessed).
 *  - localAllergyConflicts: the device check, used in device-only mode and always as a first line: the drug name against the patient's recorded
 *    allergies (name or drug class). Decision support only: the absence of a hit never means the drug is safe.
 */
import type { Client } from './apiCommon';
import type { SafetyCheckRequest, SafetyCheckView, SafetyCodeRef, SafetyFinding, SafetyLine } from './clinicalWiringApi';

export type { SafetyCheckRequest, SafetyCheckView, SafetyCodeRef, SafetyFinding, SafetyLine };

export const MEDICATION_SAFETY_CHECKS_PATH = '/api/v1/orders-medication/medication-safety/checks';

/** Runs the server check. Rejects with the server problem (403 FEATURE_NOT_ENABLED, 422 NOT_CONFIGURED when no dataset is imported); the caller shows it. */
export function checkMedicationSafety(client: Client, body: SafetyCheckRequest): Promise<SafetyCheckView> {
  return client.call<SafetyCheckView>('POST', MEDICATION_SAFETY_CHECKS_PATH, body);
}

/** Lowercase, accents removed, punctuation collapsed to spaces. */
export function normaliseName(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
}

/** WHO ATC codes of the medicines commonly stocked in outpatient practice. Keyword (normalised) => ATC code. */
const DRUG_ATC: Array<[string[], string]> = [
  [['co amoxiclav', 'amoxicillin clavulan', 'amoxicilline acide clavulanique', 'augmentin'], 'J01CR02'],
  [['amoxicillin', 'amoxicilline', 'amoxil'], 'J01CA04'],
  [['ampicillin', 'ampicilline'], 'J01CA01'],
  [['flucloxacillin', 'flucloxacilline'], 'J01CF05'],
  [['cloxacillin', 'cloxacilline'], 'J01CF02'],
  [['benzathine'], 'J01CE08'],
  [['phenoxymethylpenicillin', 'penicillin v', 'penicilline v'], 'J01CE02'],
  [['benzylpenicillin', 'penicillin g', 'penicilline g'], 'J01CE01'],
  [['ceftriaxone'], 'J01DD04'],
  [['cefixime'], 'J01DD08'],
  [['cefuroxime'], 'J01DC02'],
  [['cefalexin', 'cephalexin', 'cefalexine'], 'J01DB01'],
  [['ciprofloxacin', 'ciprofloxacine'], 'J01MA02'],
  [['levofloxacin', 'levofloxacine'], 'J01MA12'],
  [['ofloxacin', 'ofloxacine'], 'J01MA01'],
  [['doxycycline'], 'J01AA02'],
  [['azithromycin', 'azithromycine'], 'J01FA10'],
  [['erythromycin', 'erythromycine'], 'J01FA01'],
  [['clarithromycin', 'clarithromycine'], 'J01FA09'],
  [['cotrimoxazole', 'co trimoxazole', 'sulfamethoxazole', 'bactrim'], 'J01EE01'],
  [['gentamicin', 'gentamicine'], 'J01GB03'],
  [['nitrofurantoin', 'nitrofurantoine'], 'J01XE01'],
  [['metronidazole', 'flagyl'], 'P01AB01'],
  [['tinidazole'], 'P01AB02'],
  [['artemether lumefantrine', 'artemether', 'coartem'], 'P01BF01'],
  [['artesunate amodiaquine'], 'P01BF03'],
  [['dihydroartemisinin', 'piperaquine'], 'P01BF05'],
  [['artesunate'], 'P01BE03'],
  [['quinine'], 'P01BC01'],
  [['chloroquine'], 'P01BA01'],
  [['sulfadoxine', 'fansidar'], 'P01BD51'],
  [['albendazole'], 'P02CA03'],
  [['mebendazole'], 'P02CA01'],
  [['praziquantel'], 'P02BA01'],
  [['ivermectin', 'ivermectine'], 'P02CF01'],
  [['fluconazole'], 'J02AC01'],
  [['paracetamol', 'acetaminophen', 'doliprane'], 'N02BE01'],
  [['ibuprofen', 'ibuprofene'], 'M01AE01'],
  [['diclofenac'], 'M01AB05'],
  [['naproxen', 'naproxene'], 'M01AE02'],
  [['indomethacin', 'indometacine'], 'M01AB01'],
  [['aspirin', 'aspirine', 'acetylsalicylic', 'acide acetylsalicylique'], 'N02BA01'],
  [['tramadol'], 'N02AX02'],
  [['codeine'], 'R05DA04'],
  [['morphine'], 'N02AA01'],
  [['metformin', 'metformine'], 'A10BA02'],
  [['glibenclamide'], 'A10BB01'],
  [['gliclazide'], 'A10BB09'],
  [['insulin', 'insuline'], 'A10A'],
  [['amlodipine'], 'C08CA01'],
  [['nifedipine'], 'C08CA05'],
  [['hydrochlorothiazide'], 'C03AA03'],
  [['furosemide'], 'C03CA01'],
  [['spironolactone'], 'C03DA01'],
  [['enalapril'], 'C09AA02'],
  [['captopril'], 'C09AA01'],
  [['lisinopril'], 'C09AA03'],
  [['losartan'], 'C09CA01'],
  [['atenolol'], 'C07AB03'],
  [['methyldopa'], 'C02AB01'],
  [['salbutamol', 'albuterol', 'ventolin'], 'R03AC02'],
  [['prednisolone'], 'H02AB06'],
  [['prednisone'], 'H02AB07'],
  [['dexamethasone'], 'H02AB02'],
  [['omeprazole'], 'A02BC01'],
  [['ranitidine'], 'A02BA02'],
  [['ferrous', 'fer sulfate', 'sulfate ferreux'], 'B03AA07'],
  [['folic acid', 'acide folique'], 'B03BB01'],
  [['oral rehydration', 'ors', 'sro'], 'A07CA'],
  [['zinc'], 'A12CB01'],
  [['chlorphenamine', 'chlorpheniramine'], 'R06AB04'],
  [['loratadine'], 'R06AX13'],
  [['warfarin', 'warfarine'], 'B01AA03'],
];

/** Allergy words (normalised) => the drug class (ATC) and the drug-name keywords that belong to it. */
const ALLERGY_CLASSES: Array<{ id: string; words: string[]; atc: string; drugs: string[] }> = [
  { id: 'penicillin', words: ['penicillin', 'penicilline', 'penicillins', 'beta lactam', 'betalactam'], atc: 'J01C',
    drugs: ['penicillin', 'penicilline', 'amoxicillin', 'amoxicilline', 'ampicillin', 'ampicilline', 'cloxacillin', 'cloxacilline', 'flucloxacillin', 'benzathine', 'piperacillin', 'augmentin', 'co amoxiclav', 'amoxil'] },
  { id: 'cephalosporin', words: ['cephalosporin', 'cephalosporine', 'cephalosporins'], atc: 'J01D',
    drugs: ['ceftriaxone', 'cefixime', 'cefuroxime', 'cefalexin', 'cephalexin', 'cefazolin', 'cefpodoxime', 'cefotaxime', 'ceftazidime'] },
  { id: 'sulfonamide', words: ['sulfa', 'sulpha', 'sulfonamide', 'sulphonamide', 'sulfamide', 'sulfamides'], atc: 'J01E',
    drugs: ['cotrimoxazole', 'co trimoxazole', 'sulfamethoxazole', 'bactrim', 'sulfadoxine', 'sulfadiazine', 'fansidar'] },
  { id: 'nsaid', words: ['nsaid', 'nsaids', 'ains', 'anti inflammatoire'], atc: 'M01A',
    drugs: ['ibuprofen', 'ibuprofene', 'diclofenac', 'naproxen', 'indomethacin', 'indometacine', 'ketoprofen', 'piroxicam', 'meloxicam', 'aspirin', 'aspirine', 'acetylsalicylic'] },
  { id: 'aspirin', words: ['aspirin', 'aspirine', 'salicylate', 'salicylates'], atc: 'N02BA',
    drugs: ['aspirin', 'aspirine', 'acetylsalicylic'] },
  { id: 'macrolide', words: ['macrolide', 'macrolides'], atc: 'J01FA', drugs: ['erythromycin', 'erythromycine', 'azithromycin', 'azithromycine', 'clarithromycin', 'clarithromycine'] },
  { id: 'quinolone', words: ['quinolone', 'quinolones', 'fluoroquinolone', 'fluoroquinolones'], atc: 'J01MA', drugs: ['ciprofloxacin', 'ciprofloxacine', 'levofloxacin', 'ofloxacin', 'norfloxacin', 'moxifloxacin'] },
  { id: 'tetracycline', words: ['tetracycline', 'tetracyclines'], atc: 'J01AA', drugs: ['doxycycline', 'tetracycline', 'minocycline'] },
  { id: 'nitroimidazole', words: ['nitroimidazole', 'metronidazole', 'flagyl'], atc: 'P01AB', drugs: ['metronidazole', 'tinidazole', 'flagyl'] },
  { id: 'artemisinin', words: ['artemisinin', 'artemisinine', 'artemether', 'artesunate'], atc: 'P01BE',
    drugs: ['artemether', 'artesunate', 'coartem', 'dihydroartemisinin', 'artemisinin'] },
  { id: 'opioid', words: ['opioid', 'opioids', 'opiace', 'opiaces', 'codeine', 'morphine'], atc: 'N02A', drugs: ['codeine', 'tramadol', 'morphine', 'pethidine'] },
];

/** Recorded "no allergy" answers that are not allergies. */
const NO_ALLERGY = new Set(['', 'none', 'none known', 'nil', 'nkda', 'nka', 'no known allergies', 'no known drug allergies', 'aucune', 'aucune connue', 'neant']);

const hasWord = (haystack: string, word: string) => (` ${haystack} `).includes(` ${word} `) || (word.length >= 6 && haystack.includes(word));

/** The ATC code for a drug name, or null when the name is not recognised (never guessed). */
export function atcForDrug(name: string): string | null {
  const n = normaliseName(name);
  if (!n) return null;
  for (const [keys, code] of DRUG_ATC) if (keys.some((k) => hasWord(n, k))) return code;
  return null;
}

export function cleanAllergies(allergies: readonly (string | null | undefined)[] | null | undefined): string[] {
  return (allergies ?? []).map((a) => (a ?? '').trim()).filter((a) => !NO_ALLERGY.has(normaliseName(a)));
}

export interface SafetyRxLine { medicationName: string; genericName?: string | null }
export interface LocalAllergyConflict { medicationName: string; allergy: string; match: 'name' | 'class'; drugClass?: string }

/**
 * Device allergy check: each line against each recorded allergy, by name (either contains the other) or by drug class
 * (for example "Penicillin" against Amoxicillin, "Sulfa" against Cotrimoxazole). Pure.
 */
export function localAllergyConflicts(lines: readonly SafetyRxLine[], allergies: readonly (string | null | undefined)[] | null | undefined): LocalAllergyConflict[] {
  const out: LocalAllergyConflict[] = [];
  const recorded = cleanAllergies(allergies);
  for (const line of lines) {
    const drug = normaliseName(`${line.medicationName} ${line.genericName ?? ''}`);
    if (!drug) continue;
    for (const allergy of recorded) {
      const a = normaliseName(allergy);
      if (!a) continue;
      const tokens = a.split(' ').filter((w) => w.length >= 4 && !['allergy', 'allergie', 'allergic', 'rash', 'reaction', 'drug', 'drugs', 'medication', 'medicaments', 'severe'].includes(w));
      if (hasWord(drug, a) || tokens.some((w) => hasWord(drug, w))) { out.push({ medicationName: line.medicationName, allergy, match: 'name' }); continue; }
      const cls = ALLERGY_CLASSES.find((c) => c.words.some((w) => hasWord(a, w)) && c.drugs.some((d) => hasWord(drug, d)));
      if (cls) out.push({ medicationName: line.medicationName, allergy, match: 'class', drugClass: cls.id });
    }
  }
  return out;
}

/** ATC codes for the free-text allergies (drug class first, then a named drug); the rest are returned as not coded. */
export function codeAllergies(allergies: readonly (string | null | undefined)[] | null | undefined): { codes: SafetyCodeRef[]; uncoded: string[] } {
  const codes: SafetyCodeRef[] = [];
  const uncoded: string[] = [];
  for (const allergy of cleanAllergies(allergies)) {
    const a = normaliseName(allergy);
    const cls = ALLERGY_CLASSES.find((c) => c.words.some((w) => hasWord(a, w)));
    const code = cls?.atc ?? atcForDrug(allergy);
    if (code) { if (!codes.some((c) => c.code === code)) codes.push({ system: 'ATC', code }); } else uncoded.push(allergy);
  }
  return { codes, uncoded };
}

/** Builds the server request. `uncodedDrugs` / `uncodedAllergies` are shown to the clinician as not checked by the server. */
export function buildSafetyCheckRequest(input: { lines: readonly SafetyRxLine[]; allergies?: readonly (string | null | undefined)[] | null; age?: number | null }):
  { body: SafetyCheckRequest | null; uncodedDrugs: string[]; uncodedAllergies: string[] } {
  const proposed: SafetyLine[] = [];
  const uncodedDrugs: string[] = [];
  for (const l of input.lines) {
    const code = atcForDrug(l.medicationName) ?? (l.genericName ? atcForDrug(l.genericName) : null);
    if (code) proposed.push({ drug: { system: 'ATC', code } }); else uncodedDrugs.push(l.medicationName);
  }
  const { codes, uncoded } = codeAllergies(input.allergies);
  if (proposed.length === 0) return { body: null, uncodedDrugs, uncodedAllergies: uncoded };
  const body: SafetyCheckRequest = { proposed, current: [], allergies: codes };
  if (typeof input.age === 'number' && Number.isFinite(input.age)) body.ageGroup = input.age < 18 ? 'paediatric' : 'adult';
  return { body, uncodedDrugs, uncodedAllergies: uncoded };
}

/** Allergy findings block signing unless the clinician records an override reason; every other finding is a warning. */
export function isBlockingFinding(f: Pick<SafetyFinding, 'type'>): boolean {
  return typeof f.type === 'string' && f.type.startsWith('allergy');
}

/** Tolerates a partial body (findings / notChecked missing). */
export function findingsOf(view: Partial<SafetyCheckView> | null | undefined): SafetyFinding[] {
  return Array.isArray(view?.findings) ? view!.findings : [];
}
