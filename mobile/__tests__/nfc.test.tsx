/**
 * NFC health ID cards: NDEF parsing/encoding (URI and external records, never PHI) and the "Tap patient card" screen states
 * (unsupported -> camera fallback, timeout, revoked, unknown, local banner, network, network not configured). The NFC module is mocked.
 */
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { createRoot, type TestInstance } from 'test-renderer';
import { ApiProblem } from '../src/api/problem';
import { NfcTap } from '../src/nfc/NfcTap';
import { en, fr } from '../src/i18n/strings';
import { EXTERNAL_TYPE, isHealthIdToken, payloadFromRecords, recordToWrite, tokenFromText, TNF_EXTERNAL, TNF_WELL_KNOWN } from '../src/nfc/ndef';

const TOKEN = 'v1.AbCdEfGhIjKlMnOpQrStUv.k1.ZyXwVuTsRqPoNmLkJiHgFe';
const bytes = (s: string) => Array.from(s, (c) => c.charCodeAt(0));

jest.mock('expo-router', () => ({ router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() } }));
jest.mock('expo-haptics', () => ({ notificationAsync: jest.fn(async () => undefined), NotificationFeedbackType: { Success: 'success' } }));
const mockNfc = { availability: jest.fn(), read: jest.fn() };
jest.mock('../src/nfc/nfc', () => ({ nfcAvailability: () => mockNfc.availability(), readHealthIdTag: () => mockNfc.read(), writeHealthIdTag: jest.fn() }));
const mockEp = { resolveHealthIdTag: jest.fn() };
jest.mock('../src/AppProvider', () => ({ useApp: () => ({ ep: mockEp, user: { name: 'Demo Nurse', roles: ['triage_nurse'] }, facilityId: null }) }));

describe('ndef', () => {
  it('reads the URI record and the external record, ignores anything else', () => {
    const uri = { tnf: TNF_WELL_KNOWN, type: bytes('U'), payload: [0x04, ...bytes(`id.example.invalid/h/${TOKEN}`)] };
    expect(payloadFromRecords([uri])).toBe(`https://id.example.invalid/h/${TOKEN}`);
    expect(payloadFromRecords([{ tnf: TNF_EXTERNAL, type: bytes(EXTERNAL_TYPE), payload: bytes(TOKEN) }])).toBe(TOKEN);
    expect(payloadFromRecords([{ tnf: TNF_WELL_KNOWN, type: bytes('T'), payload: [0x02, ...bytes('enSynthetic Name')] }])).toBeNull();
    expect(payloadFromRecords([{ tnf: TNF_WELL_KNOWN, type: bytes('U'), payload: [0x03, ...bytes(`id.example.invalid/h/${TOKEN}`)] }])).toBeNull();   // http is refused
    expect(payloadFromRecords([{ tnf: TNF_EXTERNAL, type: bytes('other.org:x'), payload: bytes(TOKEN) }])).toBeNull();
    expect(payloadFromRecords([])).toBeNull();
    expect(payloadFromRecords(undefined)).toBeNull();
  });

  it('validates tokens and URIs', () => {
    expect(isHealthIdToken(TOKEN)).toBe(true);
    expect(isHealthIdToken('Jane Doe 1990-01-01')).toBe(false);
    expect(tokenFromText(`https://id.example.invalid/h/${TOKEN}/`)).toBe(TOKEN);
    expect(tokenFromText(`https://id.example.invalid/x/${TOKEN}`)).toBeNull();
  });

  it('encodes exactly one record: URI when given, external type otherwise', () => {
    const u = recordToWrite({ uri: `https://id.example.invalid/h/${TOKEN}`, token: TOKEN });
    expect(u.tnf).toBe(TNF_WELL_KNOWN);
    expect(payloadFromRecords([u])).toBe(`https://id.example.invalid/h/${TOKEN}`);
    const x = recordToWrite({ uri: null, token: TOKEN });
    expect(x.tnf).toBe(TNF_EXTERNAL);
    expect(payloadFromRecords([x])).toBe(TOKEN);
    expect(() => recordToWrite({ uri: null, token: 'not-a-token' })).toThrow();
  });

  it('has every NFC string in English and French', () => {
    const keys = Object.keys(en).filter((k) => k.startsWith('nfc') || k === 'openPatient');
    expect(keys.length).toBeGreaterThan(10);
    for (const k of keys) expect((fr as Record<string, string>)[k]).toBeTruthy();
  });
});

// ---- screen ------------------------------------------------------------------------------------------------------------------
const text = (n: TestInstance | string): string => (typeof n === 'string' ? n : n.children.map(text).join(''));
const flush = () => new Promise((r) => setTimeout(r, 0));
const mounted: { unmount: () => void; qc: QueryClient }[] = [];
afterEach(async () => { for (const m of mounted.splice(0)) { await act(async () => { m.unmount(); }); m.qc.clear(); } });

async function render() {

  const qc = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  const root = createRoot();
  mounted.push({ unmount: () => root.unmount(), qc });
  await act(async () => { root.render(<SafeAreaProvider initialMetrics={{ frame: { x: 0, y: 0, width: 390, height: 844 }, insets: { top: 0, left: 0, right: 0, bottom: 0 } }}><QueryClientProvider client={qc}><NfcTap /></QueryClientProvider></SafeAreaProvider>); });
  await act(async () => { await flush(); await flush(); });
  return root;
}
const byTestId = (root: ReturnType<typeof createRoot>, id: string) => root.container.queryAll((n: TestInstance) => n.props?.testID === id);
async function tapScan(root: ReturnType<typeof createRoot>) {
  const btn = root.container.queryAll((n: TestInstance) => (typeof n.props?.onPress === 'function' || typeof n.props?.onClick === 'function') && /Scan card|Scan again/.test(text(n))).pop()!;
  await act(async () => { (btn.props.onPress ?? btn.props.onClick)(); await flush(); await flush(); await flush(); });
}

const BANNER = { patientId: 'p1', facilityId: 'f1', fullName: 'Synthetic Patient', ageYears: 40, sex: 'male', mrn: 'DEMO-0001', nationalHealthId: null, allergies: ['Synthetic allergen'],
  allergiesRecorded: true, isolation: 'none_recorded', precautions: [], version: 1 };

describe('Tap patient card', () => {
  beforeEach(() => { jest.clearAllMocks(); mockNfc.availability.mockResolvedValue('ready'); });

  it('falls back to the camera scan when NFC is unsupported', async () => {
    mockNfc.availability.mockResolvedValue('unsupported');
    const root = await render();
    expect(byTestId(root, 'nfc-unsupported').length).toBeGreaterThan(0);
    expect(text(root.container)).toContain(en.nfcUseCamera);
  });

  it('says when NFC is turned off', async () => {
    mockNfc.availability.mockResolvedValue('disabled');
    const root = await render();
    expect(text(root.container)).toContain(en.nfcDisabled);
  });

  it('shows a timeout without calling the server', async () => {
    mockNfc.read.mockResolvedValue({ kind: 'timeout' });
    const root = await render();
    await tapScan(root);
    expect(byTestId(root, 'nfc-issue-timeout').length).toBeGreaterThan(0);
    expect(mockEp.resolveHealthIdTag).not.toHaveBeenCalled();
  });

  it('resolves a local card to the patient banner with Open patient', async () => {
    mockNfc.read.mockResolvedValue({ kind: 'ok', payload: TOKEN });
    mockEp.resolveHealthIdTag.mockResolvedValue({ outcome: 'local', tag: null, banner: BANNER, network: null });
    const root = await render();
    await tapScan(root);
    expect(mockEp.resolveHealthIdTag).toHaveBeenCalledWith(TOKEN);
    expect(byTestId(root, 'nfc-local').length).toBeGreaterThan(0);
    expect(text(root.container)).toContain('Synthetic Patient');
    expect(text(root.container)).toContain(en.openPatient);
    expect(text(root.container)).not.toContain(TOKEN);
  });

  it('warns on a revoked card (409) and an unknown card (404)', async () => {
    mockNfc.read.mockResolvedValue({ kind: 'ok', payload: TOKEN });
    mockEp.resolveHealthIdTag.mockRejectedValueOnce(new ApiProblem(409, { title: 'Conflict', status: 409 } as never));
    const root = await render();
    await tapScan(root);
    expect(byTestId(root, 'nfc-revoked').length).toBeGreaterThan(0);
    mockEp.resolveHealthIdTag.mockRejectedValueOnce(new ApiProblem(404, { title: 'Not Found', status: 404 } as never));
    await tapScan(root);
    expect(byTestId(root, 'nfc-unknown').length).toBeGreaterThan(0);
  });

  it('shows the network answer or network not configured', async () => {
    mockNfc.read.mockResolvedValue({ kind: 'ok', payload: TOKEN });
    mockEp.resolveHealthIdTag.mockResolvedValueOnce({ outcome: 'network_not_configured', tag: null, banner: null, network: null });
    const root = await render();
    await tapScan(root);
    expect(byTestId(root, 'nfc-network-not-configured').length).toBeGreaterThan(0);
    mockEp.resolveHealthIdTag.mockResolvedValueOnce({ outcome: 'network', tag: null, banner: null,
      network: { networkPatientId: 'net-1', displayName: 'Synthetic Network Patient', ageYears: 30, sex: 'female', homeFacilityName: 'Synthetic Facility', allergyFlags: null } });
    await tapScan(root);
    expect(byTestId(root, 'nfc-network').length).toBeGreaterThan(0);
    expect(text(root.container)).toContain(en.nfcNetworkNotStored);
  });
});
