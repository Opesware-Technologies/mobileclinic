/** The "Try a demo" section must be off unless a development build opts in with EXPO_PUBLIC_DEMO_PICKER=1. */
describe('SHOW_DEMO_PICKER', () => {
  const prev = process.env.EXPO_PUBLIC_DEMO_PICKER;
  afterEach(() => { if (prev === undefined) delete process.env.EXPO_PUBLIC_DEMO_PICKER; else process.env.EXPO_PUBLIC_DEMO_PICKER = prev; jest.resetModules(); });
  const load = (): boolean => { jest.resetModules(); return (require('../src/config') as { SHOW_DEMO_PICKER: boolean }).SHOW_DEMO_PICKER; };
  it('is off when the variable is not set', () => { delete process.env.EXPO_PUBLIC_DEMO_PICKER; expect(load()).toBe(false); });
  it('is off for any value other than 1', () => { process.env.EXPO_PUBLIC_DEMO_PICKER = '0'; expect(load()).toBe(false); });
  it('is on only for 1', () => { process.env.EXPO_PUBLIC_DEMO_PICKER = '1'; expect(load()).toBe(true); });
});
