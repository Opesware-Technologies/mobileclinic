import { VITAL_PLAUSIBILITY, vitalProblem } from '../src/offline/vitalsLimits';
import * as fs from 'fs';
import * as path from 'path';

describe('vitals plausibility limits', () => {
  it('are identical to the web app limits', () => {
    const web = fs.readFileSync(path.join(__dirname, '../../src/hooks/vitalsLimits.ts'), 'utf8');
    for (const [k, l] of Object.entries(VITAL_PLAUSIBILITY)) {
      expect(web).toContain(`${k}: { min: ${l.min}, max: ${l.max}, step: ${l.step}, unit: '${l.unit}', integer: ${l.integer} }`);
    }
  });
  it('accepts empty and plausible, refuses typos with EN/FR messages', () => {
    expect(vitalProblem('temperatureC', '')).toBeNull();
    expect(vitalProblem('temperatureC', '37.5')).toBeNull();
    expect(vitalProblem('temperatureC', '375')).toMatch(/plausible range/);
    expect(vitalProblem('temperatureC', '375', 'fr')).toMatch(/plage plausible/);
    expect(vitalProblem('heartRate', '72.5')).toBe('Enter a whole number.');
    expect(vitalProblem('spO2Percent', 'abc')).toBe('Enter a number.');
    expect(vitalProblem('spO2Percent', '101')).not.toBeNull();
  });
});
