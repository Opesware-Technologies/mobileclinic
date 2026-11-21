/**
 * NFC reader/writer for OPES health ID cards (react-native-nfc-manager, native module: needs a NEW native build, OTA cannot add it).
 * Never logs or displays the token. In demo mode no hardware is touched: a tap yields the synthetic demo token.
 */
import { Platform } from 'react-native';
import { DEMO_NFC_TOKEN, isDemo } from '../demo/demo';
import { payloadFromRecords, recordToWrite, type NdefRecordLike } from './ndef';

export type NfcAvailability = 'ready' | 'unsupported' | 'disabled';
export type ReadResult =
  | { kind: 'ok'; payload: string }
  | { kind: 'unsupported' } | { kind: 'disabled' } | { kind: 'timeout' } | { kind: 'cancelled' } | { kind: 'not_health_tag' } | { kind: 'error' };
export type WriteResult = { kind: 'ok' } | { kind: 'unsupported' } | { kind: 'disabled' } | { kind: 'timeout' } | { kind: 'cancelled' } | { kind: 'error' };

type NfcModule = typeof import('react-native-nfc-manager');
let mod: NfcModule | null | undefined;
/** Lazy: the web build and Expo Go have no native NFC module. */
function nfc(): NfcModule | null {
  if (mod !== undefined) return mod;
  if (Platform.OS === 'web') return (mod = null);
  try { mod = require('react-native-nfc-manager') as NfcModule; } catch { mod = null; } // eslint-disable-line @typescript-eslint/no-require-imports
  return mod;
}

let started = false;
export async function nfcAvailability(): Promise<NfcAvailability> {
  if (isDemo()) return 'ready';
  const m = nfc();
  if (!m) return 'unsupported';
  const mgr = m.default;
  try {
    if (!(await mgr.isSupported())) return 'unsupported';
    if (!started) { await mgr.start(); started = true; }
    // isEnabled is Android-only; iOS has no NFC off switch
    if (Platform.OS === 'android' && !(await mgr.isEnabled())) return 'disabled';
    return 'ready';
  } catch { return 'unsupported'; }
}

const DEFAULT_TIMEOUT_MS = 30_000;
function withTimeout<T>(p: Promise<T>, ms: number): Promise<T | 'timeout'> {
  return new Promise((resolve, reject) => {
    const t = setTimeout(() => resolve('timeout'), ms);
    p.then((v) => { clearTimeout(t); resolve(v); }, (e) => { clearTimeout(t); reject(e); });
  });
}

/** Waits for one card, reads its NDEF message and returns the health ID payload. Always releases the reader. */
export async function readHealthIdTag(opts: { timeoutMs?: number; alertMessage?: string } = {}): Promise<ReadResult> {
  if (isDemo()) return { kind: 'ok', payload: DEMO_NFC_TOKEN };
  const avail = await nfcAvailability();
  if (avail !== 'ready') return { kind: avail };
  const { default: mgr, NfcTech } = nfc()!;
  try {
    const got = await withTimeout((async () => {
      await mgr.requestTechnology(NfcTech.Ndef, { alertMessage: opts.alertMessage });
      return mgr.getTag();
    })(), opts.timeoutMs ?? DEFAULT_TIMEOUT_MS);
    if (got === 'timeout') return { kind: 'timeout' };
    const payload = payloadFromRecords((got?.ndefMessage ?? []) as unknown as NdefRecordLike[]);
    return payload ? { kind: 'ok', payload } : { kind: 'not_health_tag' };
  } catch (e) {
    return isCancel(e) ? { kind: 'cancelled' } : { kind: 'error' };
  } finally {
    mgr.cancelTechnologyRequest().catch(() => undefined);
  }
}

/** Writes the single health ID record (URI or external type) to a writable NDEF card. */
export async function writeHealthIdTag(ndef: { uri: string | null; token: string }, opts: { timeoutMs?: number; alertMessage?: string } = {}): Promise<WriteResult> {
  const rec = recordToWrite(ndef);
  if (isDemo()) return { kind: 'ok' };
  const avail = await nfcAvailability();
  if (avail !== 'ready') return { kind: avail };
  const { default: mgr, NfcTech, Ndef } = nfc()!;
  try {
    const done = await withTimeout((async () => {
      await mgr.requestTechnology(NfcTech.Ndef, { alertMessage: opts.alertMessage });
      const bytes = Ndef.encodeMessage([Ndef.record(rec.tnf as never, Array.from(rec.type as number[]) as never, [] as never, Array.from(rec.payload) as never)]);
      if (!bytes) throw new Error('encode');
      await mgr.ndefHandler.writeNdefMessage(bytes);
      return true;
    })(), opts.timeoutMs ?? DEFAULT_TIMEOUT_MS);
    return done === 'timeout' ? { kind: 'timeout' } : { kind: 'ok' };
  } catch (e) {
    return isCancel(e) ? { kind: 'cancelled' } : { kind: 'error' };
  } finally {
    mgr.cancelTechnologyRequest().catch(() => undefined);
  }
}

export function cancelNfc() { nfc()?.default.cancelTechnologyRequest().catch(() => undefined); }

function isCancel(e: unknown): boolean {
  const n = (e as { constructor?: { name?: string } } | null)?.constructor?.name ?? '';
  return n === 'UserCancel' || /cancel/i.test(String((e as Error | null)?.message ?? ''));
}
