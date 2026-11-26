/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Emergency Broadcast Service (Local Network & Multi-Session Real-Time Sync)
 * Developed by Opes Health Systems
 */

import { EmergencyBroadcast, EmergencyCode } from '../types/index.ts';
import { audioAlarmService } from './audioAlarmService.ts';

const BROADCAST_CHANNEL_NAME = 'mobileemr_emergency_network_bus_v1';
const ACTIVE_BROADCAST_KEY = 'mobileemr_active_emergency_broadcast';
const BROADCAST_HISTORY_KEY = 'mobileemr_emergency_broadcast_history';

/**
 * Server mirror (api.hospital_operations ON). The local broadcast still fires first (alarm, BroadcastChannel, localStorage) so a code
 * works with no network; the server record (EmergencyBroadcastsController) is then the authoritative, audited, tenant-wide copy and its
 * returned state (acks, checklist, status, resolution) replaces the local one. Errors leave the local copy untouched (offline by design).
 */
export interface EmergencyServerSync {
  trigger(local: EmergencyBroadcast): Promise<Partial<EmergencyBroadcast> & { id: string }>;
  acknowledge(serverId: string, responderName: string, role: string): Promise<Partial<EmergencyBroadcast>>;
  toggle(serverId: string, itemId: string, responderName: string): Promise<Partial<EmergencyBroadcast>>;
  standDown(serverId: string, resolverName: string): Promise<Partial<EmergencyBroadcast>>;
}

type BroadcastListener = (broadcast: EmergencyBroadcast | null) => void;

class EmergencyBroadcastService {
  private channel: BroadcastChannel | null = null;
  private listeners: Set<BroadcastListener> = new Set();
  private activeBroadcast: EmergencyBroadcast | null = null;
  private serverSync: EmergencyServerSync | null = null;
  /** local broadcast id -> server broadcast id (pending trigger promise until the server answers). */
  private serverIds = new Map<string, Promise<string | null>>();

  /** Set by the UI when api.hospital_operations is ON for the tenant; null switches back to local-only. */
  public setServerSync(sync: EmergencyServerSync | null) {
    this.serverSync = sync;
  }

  private adoptServer(localId: string, patch: Partial<EmergencyBroadcast> | null) {
    if (!patch || !this.activeBroadcast || this.activeBroadcast.id !== localId) return;
    const { id: _serverId, ...rest } = patch as Partial<EmergencyBroadcast> & { id?: string };
    this.activeBroadcast = { ...this.activeBroadcast, ...rest, id: localId };
    try { localStorage.setItem(ACTIVE_BROADCAST_KEY, JSON.stringify(this.activeBroadcast)); } catch { /* ignore */ }
    if (this.channel) this.channel.postMessage({ type: 'EMERGENCY_UPDATE', payload: this.activeBroadcast });
    this.notifyListeners();
  }

  private mirror(localId: string, call: (serverId: string, sync: EmergencyServerSync) => Promise<Partial<EmergencyBroadcast>>) {
    const sync = this.serverSync;
    const pending = this.serverIds.get(localId);
    if (!sync || !pending) return;
    void pending
      .then((sid) => (sid ? call(sid, sync) : null))
      .then((patch) => this.adoptServer(localId, patch))
      .catch((e) => console.warn('Emergency broadcast server mirror failed; local copy kept', e));
  }

  constructor() {
    this.initNetworkBus();
    this.loadInitialState();
  }

  private initNetworkBus() {
    if (typeof window !== 'undefined' && 'BroadcastChannel' in window) {
      try {
        this.channel = new BroadcastChannel(BROADCAST_CHANNEL_NAME);
        this.channel.onmessage = (event) => {
          if (event.data?.type === 'EMERGENCY_BROADCAST') {
            this.handleRemoteBroadcast(event.data.payload);
          } else if (event.data?.type === 'EMERGENCY_STAND_DOWN') {
            this.handleRemoteStandDown(event.data.payload);
          } else if (event.data?.type === 'EMERGENCY_UPDATE') {
            this.handleRemoteUpdate(event.data.payload);
          }
        };
      } catch (e) {
        console.warn('BroadcastChannel initialization failed, falling back to storage events', e);
      }
    }

    // Storage event fallback for cross-tab local communication
    if (typeof window !== 'undefined') {
      window.addEventListener('storage', (e) => {
        if (e.key === ACTIVE_BROADCAST_KEY) {
          if (e.newValue) {
            try {
              const broadcast = JSON.parse(e.newValue);
              this.handleRemoteBroadcast(broadcast);
            } catch (err) {
              // ignore
            }
          } else {
            this.handleRemoteStandDown(null);
          }
        }
      });
    }
  }

  private loadInitialState() {
    if (typeof window === 'undefined') return;
    try {
      const stored = localStorage.getItem(ACTIVE_BROADCAST_KEY);
      if (stored) {
        const broadcast: EmergencyBroadcast = JSON.parse(stored);
        if (broadcast && broadcast.status === 'active') {
          this.activeBroadcast = broadcast;
          // Note: we don't auto-sound on initial page refresh unless active
        }
      }
    } catch (e) {
      // ignore
    }
  }

  private handleRemoteBroadcast(broadcast: EmergencyBroadcast) {
    this.activeBroadcast = broadcast;
    audioAlarmService.playCodeAlarm(broadcast.codeType);
    this.notifyListeners();
  }

  private handleRemoteStandDown(broadcast: EmergencyBroadcast | null) {
    this.activeBroadcast = null;
    audioAlarmService.stopAlarm();
    audioAlarmService.playAcknowledgmentChime();
    this.notifyListeners();
  }

  private handleRemoteUpdate(broadcast: EmergencyBroadcast) {
    this.activeBroadcast = broadcast;
    this.notifyListeners();
  }

  private notifyListeners() {
    this.listeners.forEach((listener) => {
      try {
        listener(this.activeBroadcast);
      } catch (e) {
        console.error('Error notifying broadcast listener:', e);
      }
    });
  }

  public subscribe(listener: BroadcastListener): () => void {
    this.listeners.add(listener);
    listener(this.activeBroadcast);
    return () => {
      this.listeners.delete(listener);
    };
  }

  public getActiveBroadcast(): EmergencyBroadcast | null {
    return this.activeBroadcast;
  }

  public triggerBroadcast(params: {
    codeType: EmergencyCode;
    title: string;
    location: string;
    wardId?: string;
    patientName?: string;
    patientId?: string;
    initiatorName: string;
    initiatorRole: string;
    notes?: string;
    priority?: 'standard' | 'critical_lab';
    sourceModule?: 'emergency_console' | 'laboratory';
    labAlertMeta?: EmergencyBroadcast['labAlertMeta'];
    checklistLabels?: string[];
  }): EmergencyBroadcast {
    const defaultChecklists: Record<EmergencyCode, string[]> = {
      code_blue: [
        'Crash Cart & Defibrillator En Route',
        'Airway & Intubation Team Dispatched',
        'IV Access & Epinephrine Prepared',
        'Attending Anesthesiologist Notified',
        'CPR Timer Started & Compressions Active',
      ],
      code_red: [
        'Fire Alarm Pull-Station Triggered',
        'Fire Department Dispatched (118)',
        'Isolation Ward Fire Doors Closed',
        'Patient Evacuation Staging Initiated',
        'Oxygen Manifold Shut-off Confirmed',
      ],
      code_yellow: [
        'Missing / Disoriented Patient Alert',
        'Facility Exits Monitored',
        'Security Team Sweeping Perimeter',
        'CCTV Review In Progress',
      ],
      code_black: [
        'Armed / Severe Security Hazard',
        'Lockdown of Clinical Wings',
        'Gendarmerie / Police Dispatched',
        'Staff and Patients Barricaded in Secure Bays',
      ],
      code_pink: [
        'Infant / Pediatric Resuscitation / Abduction Alert',
        'Pediatric Emergency Kit Deployed',
        'Neonatal Resuscitation Lead Arrived',
        'All Exit Corridors Checked',
      ],
      trauma: [
        'Major Trauma Team Mobilized',
        'Blood Bank O-Negative Units Thawed',
        'Operating Room 1 On Standby',
        'Portable Ultrasound (FAST) Bay Ready',
      ],
    };

    const checklistSource =
      params.checklistLabels && params.checklistLabels.length > 0
        ? params.checklistLabels
        : defaultChecklists[params.codeType] || defaultChecklists.code_blue;

    const broadcast: EmergencyBroadcast = {
      id: `EMG-${Date.now().toString(36).toUpperCase()}`,
      codeType: params.codeType,
      priority: params.priority ?? 'standard',
      sourceModule: params.sourceModule ?? 'emergency_console',
      labAlertMeta: params.labAlertMeta,
      title: params.title,
      location: params.location,
      wardId: params.wardId,
      patientName: params.patientName,
      patientId: params.patientId,
      initiatorName: params.initiatorName,
      initiatorRole: params.initiatorRole,
      initiatedAt: new Date().toISOString(),
      notes: params.notes,
      status: 'active',
      acknowledgedBy: [{
        name: params.initiatorName,
        role: params.initiatorRole,
        timestamp: new Date().toISOString(),
      }],
      checklist: checklistSource.map((label, index) => ({
        id: `chk-${index}`,
        label,
        checked: false,
      })),
    };

    this.activeBroadcast = broadcast;

    // Persist to localStorage
    try {
      localStorage.setItem(ACTIVE_BROADCAST_KEY, JSON.stringify(broadcast));
      this.saveToHistory(broadcast);
    } catch (e) {
      console.warn('Storage save failed:', e);
    }

    // Play local audio alarm
    audioAlarmService.playCodeAlarm(broadcast.codeType);

    // Broadcast across local browser channels to all tabs
    if (this.channel) {
      this.channel.postMessage({
        type: 'EMERGENCY_BROADCAST',
        payload: broadcast,
      });
    }

    this.notifyListeners();

    const sync = this.serverSync;
    if (sync) {
      const pending = sync.trigger(broadcast).then(
        (srv) => { this.adoptServer(broadcast.id, srv); return srv.id; },
        (e) => { console.warn('Emergency broadcast not recorded on server; local copy kept', e); return null; },
      );
      this.serverIds.set(broadcast.id, pending);
    }
    return broadcast;
  }

  /**
   * Triggers a priority alert in EmergencyBroadcastBanner when critical lab results are finalized.
   * Idempotent for duplicate delivery of the same finalized order + timestamp.
   */
  public triggerCriticalLabAlert(event: {
    orderId: string;
    accessionNumber: string;
    patientId: string;
    patientName: string;
    testName: string;
    criticalFindings: Array<{ parameter: string; value: string; unit: string; referenceRange: string }>;
    interpretation?: string;
    finalizedBy: string;
    finalizedAt: string;
    facilityLocation?: string;
  }): EmergencyBroadcast {
    if (
      this.activeBroadcast &&
      this.activeBroadcast.status !== 'resolved' &&
      this.activeBroadcast.labAlertMeta?.orderId === event.orderId &&
      this.activeBroadcast.labAlertMeta?.finalizedAt === event.finalizedAt
    ) {
      return this.activeBroadcast;
    }

    const findingsSummary =
      event.criticalFindings.length > 0
        ? event.criticalFindings
            .map((f) => `${f.parameter}: ${f.value}${f.unit ? ` ${f.unit}` : ''}${f.referenceRange ? ` (Ref: ${f.referenceRange})` : ''}`)
            .join(' • ')
        : 'Critical abnormal laboratory value flagged upon finalization.';

    const notesParts = [
      `Accession ${event.accessionNumber} — ${findingsSummary}`,
      event.interpretation ? `Clinical Interpretation: ${event.interpretation}` : '',
    ].filter(Boolean);

    return this.triggerBroadcast({
      codeType: 'code_blue',
      priority: 'critical_lab',
      sourceModule: 'laboratory',
      title: `CRITICAL LAB RESULT: ${event.testName}`,
      location: event.facilityLocation || 'Central Clinical Laboratory',
      patientId: event.patientId,
      patientName: event.patientName,
      initiatorName: event.finalizedBy || 'Laboratory Verifier',
      initiatorRole: 'Laboratory',
      notes: notesParts.join(' | '),
      labAlertMeta: {
        orderId: event.orderId,
        accessionNumber: event.accessionNumber,
        testName: event.testName,
        criticalFindings: event.criticalFindings,
        finalizedBy: event.finalizedBy || 'Laboratory Verifier',
        finalizedAt: event.finalizedAt,
      },
      checklistLabels: [
        'Ordering Clinician Notified Directly (Closed-Loop Call)',
        'Critical Value Read-Back Confirmed & Documented',
        'Patient Bedside Reassessment Initiated',
        'Specimen Integrity & Repeat Assay Evaluated',
      ],
    });
  }

  public acknowledgeBroadcast(responderName: string, role: string) {
    if (!this.activeBroadcast) return;

    const exists = this.activeBroadcast.acknowledgedBy.some((a) => a.name === responderName);
    if (!exists) {
      this.activeBroadcast.acknowledgedBy.push({
        name: responderName,
        role,
        timestamp: new Date().toISOString(),
      });
      this.activeBroadcast.status = 'acknowledged';

      try {
        localStorage.setItem(ACTIVE_BROADCAST_KEY, JSON.stringify(this.activeBroadcast));
      } catch (e) {
        // ignore
      }

      audioAlarmService.playAcknowledgmentChime();
      this.mirror(this.activeBroadcast.id, (sid, sync) => sync.acknowledge(sid, responderName, role));

      if (this.channel) {
        this.channel.postMessage({
          type: 'EMERGENCY_UPDATE',
          payload: this.activeBroadcast,
        });
      }

      this.notifyListeners();
    }
  }

  public toggleChecklistItem(checklistId: string, responderName: string) {
    if (!this.activeBroadcast) return;

    this.activeBroadcast.checklist = this.activeBroadcast.checklist.map((item) => {
      if (item.id === checklistId) {
        const nextChecked = !item.checked;
        return {
          ...item,
          checked: nextChecked,
          checkedBy: nextChecked ? responderName : undefined,
          checkedAt: nextChecked ? new Date().toISOString() : undefined,
        };
      }
      return item;
    });
    this.mirror(this.activeBroadcast.id, (sid, sync) => sync.toggle(sid, checklistId, responderName));

    try {
      localStorage.setItem(ACTIVE_BROADCAST_KEY, JSON.stringify(this.activeBroadcast));
    } catch (e) {
      // ignore
    }

    if (this.channel) {
      this.channel.postMessage({
        type: 'EMERGENCY_UPDATE',
        payload: this.activeBroadcast,
      });
    }

    this.notifyListeners();
  }

  public standDownBroadcast(resolverName: string) {
    if (!this.activeBroadcast) return;

    const resolvedBroadcast: EmergencyBroadcast = {
      ...this.activeBroadcast,
      status: 'resolved',
      resolvedAt: new Date().toISOString(),
      resolvedBy: resolverName,
    };

    this.saveToHistory(resolvedBroadcast);
    const sync = this.serverSync;
    const pending = this.serverIds.get(resolvedBroadcast.id);
    if (sync && pending) {
      void pending.then((sid) => (sid ? sync.standDown(sid, resolverName) : null))
        .catch((e) => console.warn('Emergency stand-down not recorded on server', e));
      this.serverIds.delete(resolvedBroadcast.id);
    }
    this.activeBroadcast = null;

    try {
      localStorage.removeItem(ACTIVE_BROADCAST_KEY);
    } catch (e) {
      // ignore
    }

    audioAlarmService.stopAlarm();
    audioAlarmService.playAcknowledgmentChime();

    if (this.channel) {
      this.channel.postMessage({
        type: 'EMERGENCY_STAND_DOWN',
        payload: resolvedBroadcast,
      });
    }

    this.notifyListeners();
  }

  private saveToHistory(broadcast: EmergencyBroadcast) {
    try {
      const historyStr = localStorage.getItem(BROADCAST_HISTORY_KEY) || '[]';
      const history: EmergencyBroadcast[] = JSON.parse(historyStr);
      const filtered = history.filter((h) => h.id !== broadcast.id);
      filtered.unshift(broadcast);
      localStorage.setItem(BROADCAST_HISTORY_KEY, JSON.stringify(filtered.slice(0, 30)));
    } catch (e) {
      // ignore
    }
  }

  public getBroadcastHistory(): EmergencyBroadcast[] {
    try {
      const historyStr = localStorage.getItem(BROADCAST_HISTORY_KEY) || '[]';
      return JSON.parse(historyStr);
    } catch (e) {
      return [];
    }
  }
}

export const emergencyBroadcastService = new EmergencyBroadcastService();
