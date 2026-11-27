/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * IMCI classification (WHO chart booklet colours) for the sick child 2 months - 5 years.
 */
import { describe, it, expect } from 'vitest';
import { classifyImci, emptyImci, imciProblems, overallColour, fastBreathingThreshold, type ImciAnswers } from '../imci.ts';

const base = (o: Partial<ImciAnswers> = {}): ImciAnswers => ({ ...emptyImci(18), cough: 'no', diarrhoea: 'no', fever: 'no', pallor: 'none', ...o });
const codes = (a: ImciAnswers) => classifyImci(a).map((c) => `${c.code}:${c.colour}`);

describe('IMCI', () => {
  it('well child: all green', () => {
    const a = base();
    expect(imciProblems(a)).toEqual([]);
    expect(codes(a)).toEqual(['NO_ACUTE_MALNUTRITION:green', 'NO_ANAEMIA:green']);
    expect(overallColour(classifyImci(a))).toBe('green');
  });
  it('a general danger sign is pink and makes cough severe', () => {
    const a = base({ lethargicOrUnconscious: true, cough: 'yes', respiratoryRate: '30' });
    expect(codes(a)).toContain('GENERAL_DANGER_SIGN:pink');
    expect(codes(a)).toContain('SEVERE_PNEUMONIA_OR_VERY_SEVERE_DISEASE:pink');
  });
  it('fast breathing threshold by age; chest indrawing => pneumonia (yellow)', () => {
    expect(fastBreathingThreshold(6)).toBe(50);
    expect(fastBreathingThreshold(12)).toBe(40);
    expect(codes(base({ ageMonths: 6, cough: 'yes', respiratoryRate: '48' }))).toContain('COUGH_OR_COLD:green');
    expect(codes(base({ ageMonths: 6, cough: 'yes', respiratoryRate: '50' }))).toContain('PNEUMONIA:yellow');
    expect(codes(base({ cough: 'yes', respiratoryRate: '30', chestIndrawing: true }))).toContain('PNEUMONIA:yellow');
    expect(codes(base({ cough: 'yes', respiratoryRate: '30', spo2: '88' }))).toContain('SEVERE_PNEUMONIA_OR_VERY_SEVERE_DISEASE:pink');
  });
  it('dehydration: two signs decide severe / some / none; persistent and dysentery', () => {
    expect(codes(base({ diarrhoea: 'yes', diarrhoeaDays: '2', sunkenEyes: true, drinking: 'not_able_or_poorly', skinPinch: 'slowly' }))).toContain('SEVERE_DEHYDRATION:pink');
    expect(codes(base({ diarrhoea: 'yes', diarrhoeaDays: '2', restlessIrritable: true, drinking: 'eagerly_thirsty', skinPinch: 'immediately' }))).toContain('SOME_DEHYDRATION:yellow');
    const none = codes(base({ diarrhoea: 'yes', diarrhoeaDays: '15', drinking: 'normally', skinPinch: 'immediately', bloodInStool: true }));
    expect(none).toEqual(expect.arrayContaining(['NO_DEHYDRATION:green', 'PERSISTENT_DIARRHOEA:yellow', 'DYSENTERY:yellow']));
  });
  it('fever follows the malaria test; stiff neck is pink', () => {
    expect(codes(base({ fever: 'yes', malariaTest: 'positive' }))).toContain('MALARIA:yellow');
    expect(codes(base({ fever: 'yes', malariaTest: 'negative' }))).toContain('FEVER_NO_MALARIA:green');
    expect(codes(base({ fever: 'yes', malariaTest: 'not_done' }))).toContain('FEVER_MALARIA_TEST_NEEDED:yellow');
    expect(codes(base({ fever: 'yes', malariaTest: 'negative', stiffNeck: true }))).toContain('VERY_SEVERE_FEBRILE_DISEASE:pink');
  });
  it('malnutrition: MUAC/oedema bands, complicated when another pink sign or failed appetite test', () => {
    expect(codes(base({ muacMm: '120' }))).toContain('MAM:yellow');
    expect(codes(base({ muacMm: '110' }))).toContain('UNCOMPLICATED_SAM:yellow');
    expect(codes(base({ oedemaBothFeet: true, appetiteTestFailed: true }))).toContain('COMPLICATED_SAM:pink');
    expect(codes(base({ muacMm: '110', pallor: 'severe' }))).toContain('COMPLICATED_SAM:pink');
  });
  it('anaemia from palmar pallor', () => {
    expect(codes(base({ pallor: 'some' }))).toContain('ANAEMIA:yellow');
    expect(codes(base({ pallor: 'severe' }))).toContain('SEVERE_ANAEMIA:pink');
  });
  it('refuses to classify with missing answers or outside 2 months - 5 years', () => {
    expect(imciProblems({ ...emptyImci(18) })).not.toEqual([]);
    expect(imciProblems(base({ ageMonths: 1 }))[0]).toMatch(/2 months up to 5 years/);
    expect(imciProblems(base({ ageMonths: null }))[0]).toMatch(/Date of birth/);
    expect(imciProblems(base({ cough: 'yes' }), 'fr')[0]).toMatch(/fréquence respiratoire/);
  });
});
