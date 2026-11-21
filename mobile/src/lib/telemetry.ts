/**
 * Client telemetry (POST /api/v1/platform/my-telemetry): best-effort reports the app makes about itself: push_opened, ota_applied,
 * screenshot_detected. Every value is a code, id or version (server rejects free text). Never throws: a 404 (server not deployed yet),
 * an auth problem or the network being down is swallowed. Each call carries its own Idempotency-Key.
 */
import type { ApiClient } from '../api/client';
import { newIdempotencyKey } from '../api/client';

export const TELEMETRY_PATH = '/api/v1/platform/my-telemetry';

export type TelemetryEvent =
  | { eventType: 'screenshot_detected'; screen: string; conversationId?: string | null }
  | { eventType: 'push_opened'; messageKey?: string | null }
  | { eventType: 'ota_applied'; updateId?: string | null; runtimeVersion?: string | null; channel?: string | null };

export interface TelemetryCommon { deviceId?: string | null; appVersion?: string | null; platform?: string | null }

/** Server pattern for `screen`: ^[a-z0-9_./-]{1,80}$. Expo-router segments like "(staff)" / "[id]" are reduced to it. */
export function screenName(segments: readonly string[]): string {
  const s = segments.map((x) => x.toLowerCase().replace(/[^a-z0-9_.-]/g, '')).filter(Boolean).join('/').slice(0, 80);
  return s || 'root';
}

const MESSAGE_KEY = /^[a-z][a-z0-9_.]{0,79}$/;
const CONV_ID = /^[A-Za-z0-9_:-]{1,120}$/;

/** Builds the request body: drops empty / malformed optional fields so a bad value never turns a report into a 400. */
export function telemetryBody(ev: TelemetryEvent, common: TelemetryCommon): Record<string, string> {
  const out: Record<string, string> = { eventType: ev.eventType };
  const put = (k: string, v: string | null | undefined, re?: RegExp) => { if (v && (!re || re.test(v))) out[k] = v.slice(0, 120); };
  put('deviceId', common.deviceId);
  put('appVersion', common.appVersion ? common.appVersion.slice(0, 40) : null);
  put('platform', common.platform);
  if (ev.eventType === 'screenshot_detected') { put('screen', ev.screen); put('conversationId', ev.conversationId, CONV_ID); }
  if (ev.eventType === 'push_opened') put('messageKey', ev.messageKey, MESSAGE_KEY);
  if (ev.eventType === 'ota_applied') { put('updateId', ev.updateId); put('runtimeVersion', ev.runtimeVersion); put('channel', ev.channel); }
  return out;
}

/** Best effort: resolves to 'sent' or 'skipped' (any error, including 404 when the endpoint is not deployed). */
export async function postTelemetry(api: Pick<ApiClient, 'create'>, ev: TelemetryEvent, common: TelemetryCommon, key: string = newIdempotencyKey()): Promise<'sent' | 'skipped'> {
  try {
    await api.create(TELEMETRY_PATH, telemetryBody(ev, common), key);
    return 'sent';
  } catch {
    return 'skipped';
  }
}

/** Report an applied OTA update once: running a downloaded update whose id was not reported yet. */
export const shouldReportOta = (updateId: string | null | undefined, embedded: boolean, lastReported: string | null) => !embedded && !!updateId && updateId !== lastReported;

/** Generic push key from a notification response (data.key), or null. */
export function pushKey(data: unknown): string | null {
  const k = (data as { key?: unknown } | null | undefined)?.key;
  return typeof k === 'string' ? k : null;
}

