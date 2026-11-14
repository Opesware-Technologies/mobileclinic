/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN DATA for the licensing in-kind catalogue and distribution partners (src/db/pharmacyDataEngine.ts) ported to Java (D46). The Java service loads
 * src/main/resources/research_ctms/in-kind-catalog.json as its reference data; this test FAILS if the TypeScript constants change without the file being regenerated.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run inKindCatalogGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { DISTRIBUTION_PARTNERS, IN_KIND_CATALOG } from '../pharmacyDataEngine.ts';

const FILE = path.resolve('src/main/resources/research_ctms/in-kind-catalog.json');

describe('golden data: licensing in-kind catalogue and partners', () => {
  it('matches the committed reference file (regenerate with UPDATE_GOLDEN=1)', () => {
    const doc = { partners: DISTRIBUTION_PARTNERS, products: IN_KIND_CATALOG };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc, null, 1));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.products.length).toBeGreaterThan(10);
    expect(JSON.parse(JSON.stringify(doc))).toEqual(committed);
  });
});
