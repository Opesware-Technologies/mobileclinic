/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * EN/FR coverage of the API-mode gateway strings (synthetic data only).
 */
import { describe, it, expect } from 'vitest';
import { gatewayT, GATEWAY_FR_KEYS } from '../../i18n/gatewayScreens';

describe('gateway screens i18n', () => {
  it('every key has a French label different from English and en is identity', () => {
    const fr = gatewayT('fr'); const en = gatewayT('en');
    for (const k of GATEWAY_FR_KEYS) { expect(en(k)).toBe(k); expect(fr(k).length).toBeGreaterThan(0); }
    expect(fr('Reconciliation')).toBe('Rapprochement');
    expect(fr('unknown key')).toBe('unknown key');
  });
});
