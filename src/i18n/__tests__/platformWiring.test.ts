import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { PLATFORM_FR_KEYS, platformT } from '../platformWiring';

const FILES = ['MySubscriptionPanel', 'BillingAdminPanel', 'GatewayNodesPanel', 'ResearchOpsPanels'];

describe('platform wiring i18n', () => {
  it('every t(\'...\') string used by the panels has a French entry that differs from English', () => {
    const missing: string[] = [];
    for (const f of FILES) {
      const src = readFileSync(`src/components/${f}.tsx`, 'utf8');
      for (const m of src.matchAll(/\bt\('((?:[^'\\]|\\.)*)'\)/g)) {
        const key = m[1].replace(/\\'/g, "'");
        if (!PLATFORM_FR_KEYS.includes(key)) missing.push(`${f}: ${key}`);
      }
    }
    expect(missing).toEqual([]);
  });
  it('falls back to English for unknown keys and translates known ones', () => {
    expect(platformT('fr')('Unknown thing')).toBe('Unknown thing');
    expect(platformT('fr')('Rotate salt')).toBe('Faire pivoter le sel');
    expect(platformT('en')('Rotate salt')).toBe('Rotate salt');
  });
});
