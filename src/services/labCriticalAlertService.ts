/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Real-Time Critical Lab Notification Service (WebSocket + BroadcastChannel)
 *
 * Streams finalized critical laboratory results across connected clinical workstations
 * via the server's /ws/lab-alerts WebSocket hub, with automatic reconnection, pending
 * outbound buffering, idempotent event deduplication, and cross-tab BroadcastChannel
 * propagation for offline-capable clinic stations.
 */

import type { CriticalLabAlertEvent, CriticalLabFinding, LabOrderRequest } from '../types/index.ts';

const LAB_ALERT_CHANNEL_NAME = 'medicabria_critical_lab_alerts_v1';
const WS_PATH = '/ws/lab-alerts';
const MAX_SEEN_EVENTS = 250;
const BASE_RECONNECT_DELAY_MS = 1000;
const MAX_RECONNECT_DELAY_MS = 15000;

export type CriticalLabAlertListener = (event: CriticalLabAlertEvent) => void;

export interface WebSocketLike {
  readyState: number;
  onopen: ((ev: unknown) => void) | null;
  onmessage: ((ev: { data: unknown }) => void) | null;
  onerror: ((ev: unknown) => void) | null;
  onclose: ((ev: unknown) => void) | null;
  send: (data: string) => void;
  close: () => void;
}

export type WebSocketFactory = (url: string) => WebSocketLike;

const WS_OPEN = 1;

export type FinalizedLabOrderInput = Pick<
  LabOrderRequest,
  'id' | 'accessionNumber' | 'patientId' | 'patientName' | 'clinicNumber' | 'testName' | 'testCategory' | 'results' | 'interpretation' | 'verifiedBy' | 'performedBy' | 'completedAt'
> & {
  hasCriticalResult?: boolean;
};

/**
 * Extracts a structured CriticalLabAlertEvent from a finalized lab order if it contains critical findings.
 * Returns null if the order has no critical findings.
 */
export function buildCriticalLabEventFromOrder(
  order: FinalizedLabOrderInput,
  overrides?: {
    finalizedBy?: string;
    finalizedAt?: string;
    facilityLocation?: string;
  }
): CriticalLabAlertEvent | null {
  const flaggedFindings: CriticalLabFinding[] = (order.results ?? [])
    .filter((r) => r.flag === 'critical')
    .map((r) => ({
      parameter: r.parameter,
      value: r.value,
      unit: r.unit,
      referenceRange: r.referenceRange,
    }));

  const isCritical = flaggedFindings.length > 0 || order.hasCriticalResult === true;
  if (!isCritical) return null;

  const criticalFindings: CriticalLabFinding[] =
    flaggedFindings.length > 0
      ? flaggedFindings
      : [
          {
            parameter: order.testName,
            value: 'Critical',
            unit: '',
            referenceRange: 'Critical threshold exceeded',
          },
        ];

  const finalizedAt = overrides?.finalizedAt || order.completedAt || new Date().toISOString();
  const finalizedBy = overrides?.finalizedBy || order.verifiedBy || order.performedBy || 'Laboratory Verifier';
  const eventId = `${order.id}:${finalizedAt}`;

  return {
    eventId,
    orderId: order.id,
    accessionNumber: order.accessionNumber,
    patientId: order.patientId,
    patientName: order.patientName || 'Unknown Patient',
    clinicNumber: order.clinicNumber,
    testName: order.testName,
    testCategory: order.testCategory,
    criticalFindings,
    interpretation: order.interpretation,
    finalizedBy,
    finalizedAt,
    facilityLocation: overrides?.facilityLocation || 'Central Clinical Laboratory',
  };
}

function isValidCriticalLabEvent(value: unknown): value is CriticalLabAlertEvent {
  if (!value || typeof value !== 'object') return false;
  const v = value as Record<string, unknown>;
  return (
    typeof v.eventId === 'string' &&
    v.eventId.length > 0 &&
    typeof v.orderId === 'string' &&
    v.orderId.length > 0 &&
    typeof v.accessionNumber === 'string' &&
    typeof v.patientName === 'string' &&
    typeof v.testName === 'string' &&
    Array.isArray(v.criticalFindings)
  );
}

function isTestRuntime(): boolean {
  try {
    if (typeof process !== 'undefined' && (process.env?.VITEST || process.env?.NODE_ENV === 'test')) {
      return true;
    }
  } catch {
    // browser without process
  }
  return false;
}

class LabCriticalAlertService {
  private listeners = new Set<CriticalLabAlertListener>();
  private seenEventIds = new Set<string>();
  private seenOrderQueue: string[] = [];
  private pendingOutbound: CriticalLabAlertEvent[] = [];
  private socket: WebSocketLike | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectAttempt = 0;
  private channel: BroadcastChannel | null = null;
  private customWsUrl: string | null = null;
  private customWsFactory: WebSocketFactory | null = null;

  constructor() {
    this.initBroadcastChannel();
  }

  private initBroadcastChannel() {
    if (typeof window !== 'undefined' && 'BroadcastChannel' in window) {
      try {
        this.channel = new BroadcastChannel(LAB_ALERT_CHANNEL_NAME);
        this.channel.onmessage = (ev) => {
          if (ev.data?.type === 'lab:critical_finalized' && isValidCriticalLabEvent(ev.data.payload)) {
            this.handleIncomingEvent(ev.data.payload);
          }
        };
      } catch {
        this.channel = null;
      }
    }
  }

  /**
   * Optional configuration hook for custom WebSocket URL or test socket factory.
   * Passing nulls resets back to the default same-origin /ws/lab-alerts endpoint.
   */
  public configureTransport(opts: { wsUrl?: string | null; wsFactory?: WebSocketFactory | null }) {
    if ('wsUrl' in opts) this.customWsUrl = opts.wsUrl ?? null;
    if ('wsFactory' in opts) this.customWsFactory = opts.wsFactory ?? null;
    if (this.listeners.size > 0) {
      this.disconnectSocket();
      this.ensureSocketConnected();
    }
  }

  private resolveWsUrl(): string | null {
    if (this.customWsUrl) return this.customWsUrl;
    if (typeof window === 'undefined' || !window.location?.host) return null;
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${proto}//${window.location.host}${WS_PATH}`;
  }

  private shouldConnectSocket(): boolean {
    if (this.customWsFactory || this.customWsUrl) return true;
    if (isTestRuntime()) return false;
    return typeof window !== 'undefined' && typeof WebSocket !== 'undefined';
  }

  private ensureSocketConnected() {
    if (this.socket || !this.shouldConnectSocket()) return;
    const url = this.resolveWsUrl();
    if (!url) return;

    try {
      const ws: WebSocketLike = this.customWsFactory
        ? this.customWsFactory(url)
        : (new WebSocket(url) as unknown as WebSocketLike);
      this.socket = ws;

      ws.onopen = () => {
        this.reconnectAttempt = 0;
        this.flushPendingOutbound();
      };

      ws.onmessage = (ev) => {
        if (typeof ev.data !== 'string') return;
        try {
          const msg = JSON.parse(ev.data) as { type?: string; payload?: unknown };
          if (msg.type === 'lab:critical_finalized' && isValidCriticalLabEvent(msg.payload)) {
            this.handleIncomingEvent(msg.payload);
          } else if (msg.type === 'lab:alerts_sync' && Array.isArray(msg.payload)) {
            // Seed server-known historical alerts on initial connect without re-triggering old alarms,
            // while any future live lab:critical_finalized events fire immediately.
            for (const item of msg.payload) {
              if (isValidCriticalLabEvent(item)) {
                this.markSeen(item.eventId);
              }
            }
          }
        } catch {
          // Ignore malformed frames
        }
      };

      ws.onerror = () => {
        // Reconnect handled via onclose
      };

      ws.onclose = () => {
        if (this.socket === ws) {
          this.socket = null;
        }
        if (this.listeners.size > 0) {
          this.scheduleReconnect();
        }
      };
    } catch {
      this.socket = null;
      if (this.listeners.size > 0) {
        this.scheduleReconnect();
      }
    }
  }

  private scheduleReconnect() {
    if (this.reconnectTimer || this.listeners.size === 0 || !this.shouldConnectSocket()) return;
    const delay = Math.min(
      BASE_RECONNECT_DELAY_MS * Math.pow(2, this.reconnectAttempt),
      MAX_RECONNECT_DELAY_MS
    );
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      if (this.listeners.size > 0) {
        this.ensureSocketConnected();
      }
    }, delay);
  }

  private disconnectSocket() {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.socket) {
      const ws = this.socket;
      this.socket = null;
      ws.onopen = null;
      ws.onmessage = null;
      ws.onerror = null;
      ws.onclose = null;
      try {
        ws.close();
      } catch {
        // ignore
      }
    }
  }

  private flushPendingOutbound() {
    if (!this.socket || this.socket.readyState !== WS_OPEN || this.pendingOutbound.length === 0) return;
    const queued = this.pendingOutbound.splice(0, this.pendingOutbound.length);
    for (const event of queued) {
      try {
        this.socket.send(JSON.stringify({ type: 'lab:critical_finalized', payload: event }));
      } catch {
        this.pendingOutbound.unshift(event);
        break;
      }
    }
  }

  private markSeen(eventId: string): boolean {
    if (this.seenEventIds.has(eventId)) return false;
    this.seenEventIds.add(eventId);
    this.seenOrderQueue.push(eventId);
    if (this.seenOrderQueue.length > MAX_SEEN_EVENTS) {
      const evicted = this.seenOrderQueue.shift();
      if (evicted) this.seenEventIds.delete(evicted);
    }
    return true;
  }

  private handleIncomingEvent(event: CriticalLabAlertEvent) {
    if (!this.markSeen(event.eventId)) return;
    this.notifyListeners(event);
  }

  private notifyListeners(event: CriticalLabAlertEvent) {
    this.listeners.forEach((listener) => {
      try {
        listener(event);
      } catch (err) {
        console.error('Error in critical lab alert listener:', err);
      }
    });
  }

  /**
   * Pre-registers already-finalized critical lab orders so mounting the dashboard
   * does not fire alerts for historical results.
   */
  public markOrderEventKnown(orderId: string, finalizedAt?: string) {
    if (!finalizedAt) return;
    this.markSeen(`${orderId}:${finalizedAt}`);
  }

  /**
   * Publishes a newly finalized critical lab result to local listeners, cross-tab
   * BroadcastChannel peers, and the real-time WebSocket hub.
   * Returns true if this event was newly emitted, or false if already processed (idempotent).
   */
  public publishCriticalLabResult(event: CriticalLabAlertEvent): boolean {
    if (!this.markSeen(event.eventId)) return false;

    // 1. Real-time WebSocket propagation to server & all connected workstations
    if (this.socket && this.socket.readyState === WS_OPEN) {
      try {
        this.socket.send(JSON.stringify({ type: 'lab:critical_finalized', payload: event }));
      } catch {
        this.pendingOutbound.push(event);
      }
    } else if (this.shouldConnectSocket()) {
      this.pendingOutbound.push(event);
      this.ensureSocketConnected();
    }

    // 2. Instant cross-tab local propagation (works even when offline)
    if (this.channel) {
      try {
        this.channel.postMessage({ type: 'lab:critical_finalized', payload: event });
      } catch {
        // ignore closed channel
      }
    }

    // 3. Notify in-process subscribers immediately
    this.notifyListeners(event);
    return true;
  }

  /**
   * Subscribes to real-time critical lab finalization events.
   * Connects the WebSocket on first subscriber and tears down cleanly on last unsubscribe.
   */
  public subscribe(listener: CriticalLabAlertListener): () => void {
    this.listeners.add(listener);
    this.ensureSocketConnected();
    return () => {
      this.listeners.delete(listener);
      if (this.listeners.size === 0) {
        this.disconnectSocket();
      }
    };
  }

  /** Resets internal state for isolated automated tests. */
  public resetForTesting() {
    this.disconnectSocket();
    this.listeners.clear();
    this.seenEventIds.clear();
    this.seenOrderQueue = [];
    this.pendingOutbound = [];
    this.reconnectAttempt = 0;
    this.customWsUrl = null;
    this.customWsFactory = null;
  }
}

export const labCriticalAlertService = new LabCriticalAlertService();
