/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the bilingual notification renderer ported to Java (renderBilingualTemplateMessage in src/db/wave1Engine.ts). Produced by running the
 * REAL TypeScript over every seeded template x patient language x channel with a fixed clock, and consumed by the Java parity test. Once the file exists
 * this test FAILS if the TypeScript behaviour changes. Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run templateRenderGolden
 * Patient names containing "$" are excluded on purpose: JavaScript's String.replace treats "$&", "$'" etc. in the replacement as patterns (a TypeScript defect the Java port does not copy).
 */
import { describe, it, expect, vi, beforeAll, afterAll } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { renderBilingualTemplateMessage } from '../wave1Engine.ts';
import { INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES } from '../wave1SeedData.ts';
import type { Patient, NotificationChannel } from '../../types/index.ts';

const FILE = path.resolve('src/test/resources/golden/template-render-vectors.json');
const LANGS = [undefined, 'en', 'fr', 'pidgin', 'es', 'fulfulde'];
const CHANNELS: NotificationChannel[] = ['sms', 'whatsapp', 'email', 'push', 'voice_ivr'];
const NAMES = ['Marie Ngono', 'Jean-Paul Mbarga', "Élise N'Doumbé", 'A', 'Zoé  Double Space'];
const FACILITIES = ['Mobile Clinic Douala', 'Hôpital Régional de Bafoussam'];

describe('golden vectors: bilingual notification rendering', () => {
  beforeAll(() => { vi.useFakeTimers(); vi.setSystemTime(new Date('2026-11-13T10:00:00Z')); });
  afterAll(() => { vi.useRealTimers(); });

  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    const vectors: unknown[] = [];
    let n = 0;
    for (const tpl of INITIAL_BILINGUAL_NOTIFICATION_TEMPLATES) for (const lang of LANGS) for (const ch of CHANNELS) {
      const name = NAMES[n % NAMES.length]; const facility = FACILITIES[n % FACILITIES.length]; n++;
      const patient = { id: 'p', fullName: name, preferredLanguage: lang } as unknown as Patient;
      const out = renderBilingualTemplateMessage(tpl, patient, facility, ch);
      vectors.push({ template: { code: tpl.templateCode, category: tpl.category, bodyEn: tpl.bodyEn, bodyFr: tpl.bodyFr }, language: lang ?? null, channel: ch, patientName: name, facilityName: facility, date: '2026-11-13', out });
    }
    const doc = { rule: 'renderBilingualTemplateMessage', count: vectors.length, vectors };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) { fs.mkdirSync(path.dirname(FILE), { recursive: true }); fs.writeFileSync(FILE, JSON.stringify(doc)); }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.count).toBeGreaterThan(900);
    expect(JSON.parse(JSON.stringify(doc))).toEqual(committed);
  });
});
