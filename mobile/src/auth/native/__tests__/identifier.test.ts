import { COUNTRIES, countryByDial, DEFAULT_COUNTRY, detectIdentifier, hasExplicitCountry, identifierLooksValid, normaliseIdentifier, normalisePhone } from '../identifier';

const FR = COUNTRIES.find((c) => c.iso === 'FR')!;

describe('detectIdentifier', () => {
  it.each([
    ['', 'empty'], ['   ', 'empty'],
    ['nurse@clinic.cm', 'email'], ['nurse@', 'email'],
    ['699123456', 'phone'], ['6 99 12 34 56', 'phone'], ['+237 699 12 34 56', 'phone'], ['00237699123456', 'phone'], ['+', 'phone'], ['(699) 12-34-56', 'phone'],
    ['MB-0042', 'staffId'], ['10442', 'staffId'], ['nurse.amina', 'staffId'], ['A1234567', 'staffId'],
  ])('%j -> %s', (v, kind) => expect(detectIdentifier(v)).toBe(kind));
});

describe('phone normalisation (default Cameroon +237)', () => {
  it('defaults to Cameroon', () => expect(DEFAULT_COUNTRY.dial).toBe('237'));
  it.each([
    ['699123456', '+237699123456'],
    ['6 99 12 34 56', '+237699123456'],
    ['237699123456', '+237699123456'],
    ['00237 699 123 456', '+237699123456'],
    ['+237-699-123-456', '+237699123456'],
    ['222123456', '+237222123456'],
  ])('%s -> %s', (raw, e164) => expect(normalisePhone(raw)).toBe(e164));
  it('applies the picked country and drops a national trunk 0', () => {
    expect(normalisePhone('06 12 34 56 78', FR)).toBe('+33612345678');
    expect(normalisePhone('+237699123456', FR)).toBe('+237699123456'); // an explicit code wins over the picker
  });
  it('knows when the code was typed', () => {
    expect(hasExplicitCountry('699123456')).toBe(false);
    expect(hasExplicitCountry('237699123456')).toBe(true);
    expect(hasExplicitCountry('+33 6')).toBe(true);
  });
  it('finds the country of an E.164 number', () => {
    expect(countryByDial('+237699123456')?.iso).toBe('CM');
    expect(countryByDial('+33612345678')?.iso).toBe('FR');
    expect(countryByDial('+999')).toBeNull();
  });
});

describe('normaliseIdentifier / identifierLooksValid', () => {
  it('lower-cases emails and trims', () => expect(normaliseIdentifier('  Nurse@Clinic.CM ')).toEqual({ kind: 'email', value: 'nurse@clinic.cm' }));
  it('keeps staff IDs as typed (the server normalises)', () => expect(normaliseIdentifier(' MB-0042 ')).toEqual({ kind: 'staffId', value: 'MB-0042' }));
  it('phones to E.164', () => expect(normaliseIdentifier('699 12 34 56')).toEqual({ kind: 'phone', value: '+237699123456' }));
  it.each([
    ['nurse@clinic.cm', true], ['nurse@clinic', false], ['699123456', true], ['+1', false], ['MB-0042', true], ['ab', false], ['', false],
  ])('%j valid=%s', (v, ok) => expect(identifierLooksValid(v)).toBe(ok));
});
