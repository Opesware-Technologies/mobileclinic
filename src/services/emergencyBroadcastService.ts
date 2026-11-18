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

type BroadcastListener = (broadcast: EmergencyBroadcast | null) => void;

class EmergencyBroadcastService {
  private channel: BroadcastChannel | null = null;
  private listeners: Set<BroadcastListener> = new Set();
  private activeBroadcast: EmergencyBroadcast | null = null;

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

    const broadcast: EmergencyBroadcast = {
      id: `EMG-${Date.now().toString(36).toUpperCase()}`,
      codeType: params.codeType,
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
      checklist: (defaultChecklists[params.codeType] || defaultChecklists.code_blue).map((label, index) => ({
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
    return broadcast;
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
