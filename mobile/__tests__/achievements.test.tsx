/**
 * My achievements: share card render (counts, QR, no patient data), deterministic seeded guilloché, share flow (server snapshot -> capture -> OS share),
 * period switch, EN/FR completeness. Synthetic data only.
 */
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import * as sharing from 'expo-sharing';
import { act } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import * as viewShot from 'react-native-view-shot';
import { AchievementsScreen } from '../src/achievements/AchievementsScreen';
import { qrPath, ShareCard } from '../src/achievements/ShareCard';
import { ShareComposer } from '../src/achievements/ShareComposer';
import { shareCard } from '../src/achievements/share';
import { createRoot, type TestInstance } from 'test-renderer';
import { demoShare, demoSummary } from '../src/achievements/fixtures';
import { generatePattern, hashSeed } from '../src/achievements/guilloche';
import { achEn, achFr, metricLabel } from '../src/achievements/strings';
import { defaultSelection, shareableKeys } from '../src/achievements/ShareComposer';
import { periodLabel, delta } from '../src/achievements/format';

jest.mock('expo-sharing', () => ({ isAvailableAsync: jest.fn(async () => true), shareAsync: jest.fn(async () => undefined) }));
jest.mock('react-native-view-shot', () => ({ captureRef: jest.fn(async () => 'file:///tmp/card.png') }));

const mockCalls: { method: string; path: string; body?: unknown; opts?: unknown }[] = [];
const mockApi = {
  get: jest.fn(async (path: string, q?: { period?: 'week' | 'month' | 'quarter' | 'year' }) => {
    mockCalls.push({ method: 'GET', path, body: q });
    return path.endsWith('/shares') ? { items: [demoShare] } : demoSummary(q?.period ?? 'month');
  }),
  request: jest.fn(async (method: string, path: string, opts: { body: unknown }) => { mockCalls.push({ method, path, body: opts.body, opts }); return demoShare; }),
  post: jest.fn(async (path: string) => { mockCalls.push({ method: 'POST', path }); return { ...demoShare, status: 'revoked', version: 2 }; }),
};
jest.mock('../src/AppProvider', () => ({ useApp: () => ({ api: mockApi, user: { name: 'Amina Ndongo (demo)', roles: ['triage_nurse'] }, facilityId: null }) }));

const text = (n: TestInstance | string): string => (typeof n === 'string' ? n : n.children.map(text).join(''));
const flush = () => new Promise((r) => setTimeout(r, 0));

const mounted: { unmount: () => void; qc: QueryClient }[] = [];
afterEach(async () => { for (const m of mounted.splice(0)) { await act(async () => { m.unmount(); }); m.qc.clear(); } });

async function render(el: React.ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity }, mutations: { gcTime: Infinity } } });
  const root = createRoot();
  mounted.push({ unmount: () => root.unmount(), qc });
  await act(async () => { root.render(<SafeAreaProvider initialMetrics={{ frame: { x: 0, y: 0, width: 390, height: 844 }, insets: { top: 0, left: 0, right: 0, bottom: 0 } }}><QueryClientProvider client={qc}>{el}</QueryClientProvider></SafeAreaProvider>); });
  await act(async () => { await flush(); await flush(); });
  return root;
}

beforeEach(() => { mockCalls.length = 0; jest.clearAllMocks(); });

describe('strings', () => {
  it('has every key in English and French, and labels every metric', () => {
    expect(Object.keys(achFr).sort()).toEqual(Object.keys(achEn).sort());
    for (const m of demoSummary().metrics) expect(metricLabel('fr', m.key)).not.toBe(m.key);
    expect(periodLabel('en', 'month', '2026-10-31T23:00:00Z', 'Africa/Douala')).toBe('November 2026');
    expect(periodLabel('fr', 'quarter', '2026-09-30T23:00:00Z', 'Africa/Douala')).toBe('T4 2026');
    expect(delta('en', 5, 3)).toBe('+2');
  });
});

describe('guilloché', () => {
  it('is deterministic per seed and different between cards', () => {
    const a = generatePattern('CODE-A|month', 1080, 1920, 540, 500), b = generatePattern('CODE-A|month', 1080, 1920, 540, 500), c = generatePattern('CODE-B|month', 1080, 1920, 540, 500);
    expect(a.strokes.map((s) => s.d)).toEqual(b.strokes.map((s) => s.d));
    expect(a.strokes[0]!.d).not.toEqual(c.strokes[0]!.d);
    expect(hashSeed('x')).not.toBe(hashSeed('y'));
  });
});

describe('share card', () => {
  it('renders name, period, counts, the thank-you message and a real QR; nothing about patients', async () => {
    const root = await render(<ShareCard format="story" width={1080} lang="en" profile={{ name: 'Amina Ndongo (demo)', roleLabel: 'Triage Nurse', department: 'Clinical OPD', staffId: 'NURS-000214' }}
      periodLabel="November 2026" heroLabel="This month you cared for" hero={{ key: 'patients.distinct', count: 312 }}
      counts={[{ key: 'vitals.temperature', count: 298 }, { key: 'vitals.spo2', count: 305 }, { key: 'emar.doses_given', count: 486 }]}
      message="Thank you. With gratitude, Medicabria." verificationUrl={demoShare.verificationUrl} seed="s" />);
    const all = text(root.container);
    for (const s of ['Amina Ndongo (demo)', 'November 2026', '312', '298', '305', '486', 'Temperatures recorded', 'NURS-000214', 'Scan to verify this card', 'Developed by Opes Health Systems', 'medicabria.com/verify/achievement/DEMOCODE2345ABCDWXYZ'])
      expect(all).toContain(s);
    expect(all).not.toMatch(/p\d|patientId|clinic number/i);
    const qr = qrPath(demoShare.verificationUrl);
    expect(qr.n).toBeGreaterThanOrEqual(21);
    expect(qr.d.length).toBeGreaterThan(100);
    const card = root.container.queryAll((n) => n.props.testID === 'achievement-card')[0]!;
    expect(card.props.style.height / card.props.style.width).toBeCloseTo(1920 / 1080);
  });

  it('square format is 1:1', async () => {
    const root = await render(<ShareCard format="square" width={540} lang="fr" profile={{ name: 'Amina' }} periodLabel="Novembre 2026" heroLabel="x" hero={{ key: 'patients.distinct', count: 12 }}
      counts={[{ key: 'vitals.spo2', count: 9 }]} message="Merci" verificationUrl={demoShare.verificationUrl} seed="s" />);
    const card = root.container.queryAll((n) => n.props.testID === 'achievement-card')[0]!;
    expect(card.props.style.width).toBe(card.props.style.height);
    expect(text(root.container)).toContain('Saturations (SpO₂)');
  });
});

describe('share flow', () => {
  it('chooses counts, asks the server for the snapshot, then captures and opens the share sheet', async () => {
    expect(defaultSelection(demoSummary())).toEqual(['patients.distinct', 'triage.patients_triaged', 'triage.vitals_sets', 'vitals.temperature']);
    expect(shareableKeys(demoSummary())[0]!.key).toBe('patients.distinct');
    const onShareImage = jest.fn(async () => ({ result: 'shared' as const, uri: 'file:///tmp/card.png' }));
    const root = await render(<ShareComposer summary={demoSummary()} fallbackName="x" width={360} onShareImage={onShareImage} />);
    const pick = (k: string) => root.container.queryAll((n) => n.props.testID === `pick-${k}` && typeof n.props.onClick === 'function' || n.props.testID === `pick-${k}` && typeof n.props.onPress === 'function')[0]!;
    await act(async () => { (pick('vitals.temperature').props.onPress ?? pick('vitals.temperature').props.onClick)(); });   // deselect -> 3 left
    const button = root.container.queryAll((n) => n.props.accessibilityRole === 'button' && /Create and share/.test(text(n)))[0]!;
    await act(async () => { (button.props.onPress ?? button.props.onClick)(); await new Promise((r) => setTimeout(r, 100)); });
    const create = mockCalls.find((c) => c.method === 'POST' && c.path === '/api/v1/workforce/my-achievements/shares')!;
    expect(create.body).toEqual({ period: 'month', metricKeys: ['patients.distinct', 'triage.patients_triaged', 'triage.vitals_sets'], includeStaffNumber: false, includeOrganisation: false });
    expect((create.opts as { idempotencyKey: string }).idempotencyKey).toMatch(/^ach-/);
    expect(onShareImage).toHaveBeenCalledTimes(1);
    expect(text(root.container)).toContain('medicabria.com/verify/achievement/DEMOCODE2345ABCDWXYZ');   // the real QR target after the snapshot
  });

  it('the real share pipeline captures at 2160x3840 and calls expo-sharing', async () => {
    const r = await shareCard({ current: {} as never }, 'story', 'Share');
    expect(r).toEqual({ result: 'shared', uri: 'file:///tmp/card.png' });
    expect(viewShot.captureRef).toHaveBeenCalledWith(expect.anything(), expect.objectContaining({ width: 2160, height: 3840, format: 'png' }));
    expect(sharing.shareAsync).toHaveBeenCalledWith('file:///tmp/card.png', expect.objectContaining({ mimeType: 'image/png' }));
  });
});

describe('screen', () => {
  it('loads the month, switches period and refetches', async () => {
    const root = await render(<AchievementsScreen />);
    expect(mockCalls.filter((c) => c.path === '/api/v1/workforce/my-achievements').map((c) => (c.body as { period: string }).period)).toEqual(['month']);
    expect(text(root.container)).toContain('Patients attended');
    expect(text(root.container)).toContain('Medication doses given');
    expect(root.container.queryAll((n) => n.props.testID === 'milestone-celebration').length).toBeGreaterThan(0);
    const week = root.container.queryAll((n) => n.props.accessibilityRole === 'button' || n.props.accessibilityRole === 'tab' || n.props.accessibilityRole === 'radio')
      .find((n) => text(n) === 'Week')!;
    await act(async () => { (week.props.onPress ?? week.props.onClick)(); await flush(); await flush(); });
    expect(mockCalls.filter((c) => c.path === '/api/v1/workforce/my-achievements').map((c) => (c.body as { period: string }).period)).toEqual(['month', 'week']);
  });
});

describe('initials', () => {
  it('skips words that do not start with a letter', () => {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    const { initials } = require('../src/achievements/profile');
    expect(initials('Amina Ndongo (demo)')).toBe('AN');
    expect(initials('Élodie')).toBe('É');
  });
});
