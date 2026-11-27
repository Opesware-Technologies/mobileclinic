/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medication safety helpers (device allergy check, ATC coding, server request) and the bundled ICD-10 picker list.
 */
import { describe, it, expect, vi } from 'vitest';
import {
  checkMedicationSafety,
  localAllergyConflicts,
  atcForDrug,
  codeAllergies,
  buildSafetyCheckRequest,
  isBlockingFinding,
  findingsOf,
  cleanAllergies,
  MEDICATION_SAFETY_CHECKS_PATH,
} from '../medicationSafetyApi';
import { ICD10_OUTPATIENT, searchIcd10, formatIcd10 } from '../outpatientApi';
import type { Client } from '../apiCommon';

describe('localAllergyConflicts', () => {
  it('matches a drug class (penicillin => amoxicillin; sulfa => cotrimoxazole; NSAIDs => ibuprofen)', () => {
    expect(localAllergyConflicts([{ medicationName: 'Amoxicillin 500mg' }], ['Penicillin'])).toEqual([
      { medicationName: 'Amoxicillin 500mg', allergy: 'Penicillin', match: 'class', drugClass: 'penicillin' },
    ]);
    expect(localAllergyConflicts([{ medicationName: 'Co-trimoxazole 480mg' }], ['Sulfa drugs'])).toHaveLength(1);
    expect(localAllergyConflicts([{ medicationName: 'Ibuprofen 400mg' }], ['Aspirin / NSAIDs'])).toHaveLength(1);
  });
  it('matches by name, accent- and case-insensitive, and through the generic name', () => {
    expect(localAllergyConflicts([{ medicationName: 'Paracetamol 500mg' }], ['paracétamol'])[0]).toMatchObject({ match: 'name' });
    expect(localAllergyConflicts([{ medicationName: 'Brand X', genericName: 'Metronidazole' }], ['Metronidazole rash'])).toHaveLength(1);
    expect(localAllergyConflicts([{ medicationName: 'Amoxicillin' }], ['Pénicilline'])).toHaveLength(1);
  });
  it('ignores "none known" answers and unrelated drugs', () => {
    expect(localAllergyConflicts([{ medicationName: 'Amoxicillin' }], ['None known', 'NKDA', ''])).toEqual([]);
    expect(localAllergyConflicts([{ medicationName: 'Paracetamol 500mg' }], ['Penicillin', 'Sulfa drugs'])).toEqual([]);
    expect(localAllergyConflicts([], ['Penicillin'])).toEqual([]);
    expect(cleanAllergies(['None known', 'Penicillin', null])).toEqual(['Penicillin']);
  });
});

describe('ATC coding and the server request', () => {
  it('codes known drugs and never guesses unknown ones', () => {
    expect(atcForDrug('Amoxicillin 500mg')).toBe('J01CA04');
    expect(atcForDrug('Artemether + Lumefantrine (Coartem)')).toBe('P01BF01');
    expect(atcForDrug('Oral Rehydration Salts (ORS)')).toBe('A07CA');
    expect(atcForDrug('Synthetic drug')).toBeNull();
  });
  it('codes allergies by class first and lists the rest as not coded', () => {
    expect(codeAllergies(['Penicillin', 'Peanuts', 'None known'])).toEqual({ codes: [{ system: 'ATC', code: 'J01C' }], uncoded: ['Peanuts'] });
  });
  it('builds the request with age group, or no body when no drug can be coded', () => {
    const r = buildSafetyCheckRequest({ lines: [{ medicationName: 'Amoxicillin 500mg' }, { medicationName: 'Herbal mix' }], allergies: ['Penicillin'], age: 6 });
    expect(r.body).toEqual({ proposed: [{ drug: { system: 'ATC', code: 'J01CA04' } }], current: [], allergies: [{ system: 'ATC', code: 'J01C' }], ageGroup: 'paediatric' });
    expect(r.uncodedDrugs).toEqual(['Herbal mix']);
    expect(buildSafetyCheckRequest({ lines: [{ medicationName: 'Herbal mix' }], allergies: [] }).body).toBeNull();
  });
  it('allergy findings block; others are warnings; a partial body has no findings', () => {
    expect(isBlockingFinding({ type: 'allergy' })).toBe(true);
    expect(isBlockingFinding({ type: 'allergy_cross_reactivity' })).toBe(true);
    expect(isBlockingFinding({ type: 'interaction' })).toBe(false);
    expect(findingsOf({} as never)).toEqual([]);
  });
  it('checkMedicationSafety POSTs the body to the checks route', async () => {
    const call = vi.fn().mockResolvedValue({ findings: [], notChecked: [], review: 'Clinician review required' });
    const body = { proposed: [{ drug: { system: 'ATC', code: 'J01CA04' } }] };
    const out = await checkMedicationSafety({ call } as unknown as Client, body);
    expect(call).toHaveBeenCalledWith('POST', MEDICATION_SAFETY_CHECKS_PATH, body);
    expect(MEDICATION_SAFETY_CHECKS_PATH).toBe('/api/v1/orders-medication/medication-safety/checks');
    expect(out.review).toBe('Clinician review required');
  });
});

describe('ICD-10 picker list', () => {
  it('holds the common outpatient codes with unique codes and both languages', () => {
    const codes = ICD10_OUTPATIENT.map((e) => e.code);
    expect(new Set(codes).size).toBe(codes.length);
    expect(codes.length).toBeGreaterThanOrEqual(60);
    for (const c of ['B50.9', 'B54', 'A01.0', 'J18.9', 'J06.9', 'A09', 'I10', 'E11.9', 'N39.0', 'D64.9', 'K29.7']) expect(codes).toContain(c);
    expect(ICD10_OUTPATIENT.every((e) => e.en && e.fr)).toBe(true);
  });
  it('searches by code prefix first, then by English or French words', () => {
    expect(searchIcd10('B5')[0].code.startsWith('B5')).toBe(true);
    expect(searchIcd10('n390')[0].code).toBe('N39.0');
    expect(searchIcd10('paludisme').some((e) => e.code === 'B54')).toBe(true);
    expect(searchIcd10('typhoid').map((e) => e.code)).toContain('A01.0');
    expect(searchIcd10('')).toEqual([]);
    expect(formatIcd10(ICD10_OUTPATIENT.find((e) => e.code === 'I10')!, 'fr')).toBe('I10 — Hypertension essentielle (primitive)');
  });
});
