/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Omnipresent Emergency Broadcast Banner & Overlay
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect } from 'react';
import {
  Siren,
  Volume2,
  VolumeX,
  CheckCircle2,
  AlertTriangle,
  Clock,
  MapPin,
  User,
  Users,
  ChevronDown,
  ChevronUp,
  XCircle,
  Radio,
  CheckSquare,
  Square,
  ShieldAlert,
  Flame,
  HeartPulse,
  Baby,
  FlaskConical,
} from 'lucide-react';
import { EmergencyBroadcast, EmergencyCode } from '../types/index.ts';
import { emergencyBroadcastService } from '../services/emergencyBroadcastService.ts';
import { audioAlarmService } from '../services/audioAlarmService.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { useEmergencyBroadcastServerSync } from '../api/emergencyBroadcastSync';

export const EmergencyBroadcastBanner: React.FC = () => {
  const { currentUser } = useAuth();
  useEmergencyBroadcastServerSync();
  const [broadcast, setBroadcast] = useState<EmergencyBroadcast | null>(null);
  const [isMuted, setIsMuted] = useState(false);
  const [isMinimized, setIsMinimized] = useState(false);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [confirmingStandDown, setConfirmingStandDown] = useState(false);

  useEffect(() => {
    const unsubscribe = emergencyBroadcastService.subscribe((active) => {
      setBroadcast(active);
      if (active) {
        setIsMinimized(false);
      }
    });

    return () => {
      unsubscribe();
    };
  }, []);

  // Live timer for active broadcast
  useEffect(() => {
    if (!broadcast) {
      setElapsedSeconds(0);
      return;
    }

    const calcElapsed = () => {
      const initiatedTime = new Date(broadcast.initiatedAt).getTime();
      const now = Date.now();
      setElapsedSeconds(Math.max(0, Math.floor((now - initiatedTime) / 1000)));
    };

    calcElapsed();
    const interval = setInterval(calcElapsed, 1000);
    return () => clearInterval(interval);
  }, [broadcast?.initiatedAt]);

  if (!broadcast) return null;

  const formatTimer = (totalSecs: number) => {
    const mins = Math.floor(totalSecs / 60);
    const secs = totalSecs % 60;
    return `${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}`;
  };

  const hasAcknowledged = broadcast.acknowledgedBy.some(
    (a) => a.name === currentUser?.fullName
  );

  const handleToggleMute = () => {
    const muted = audioAlarmService.toggleMute();
    setIsMuted(muted);
  };

  const handleAcknowledge = () => {
    if (!currentUser) return;
    emergencyBroadcastService.acknowledgeBroadcast(
      currentUser.fullName,
      currentUser.role === 'admin' ? 'Hospital Admin' : (currentUser.clinicianRole === 'doctor' ? 'Doctor' : 'Nurse')
    );
  };

  const handleToggleChecklist = (itemId: string) => {
    emergencyBroadcastService.toggleChecklistItem(itemId, currentUser?.fullName || 'Clinician');
  };

  const handleStandDown = () => {
    emergencyBroadcastService.standDownBroadcast(currentUser?.fullName || 'Chief Medical Officer');
    setConfirmingStandDown(false);
  };

  const getCodeStyles = (code: EmergencyCode) => {
    switch (code) {
      case 'code_blue':
        return {
          bannerBg: 'bg-[#1d4f91]',
          pulseBg: 'bg-[#2f62ac]',
          borderCol: 'border-teal-300',
          textColor: 'text-teal-100',
          accentBadge: 'bg-white text-[#0f2340]',
          icon: HeartPulse,
        };
      case 'code_red':
        return {
          bannerBg: 'bg-red-700',
          pulseBg: 'bg-red-600',
          borderCol: 'border-red-400',
          textColor: 'text-red-100',
          accentBadge: 'bg-white text-red-900',
          icon: Flame,
        };
      case 'code_pink':
        return {
          bannerBg: 'bg-red-700',
          pulseBg: 'bg-red-600',
          borderCol: 'border-red-300',
          textColor: 'text-red-100',
          accentBadge: 'bg-white text-red-900',
          icon: Baby,
        };
      case 'trauma':
        return {
          bannerBg: 'bg-red-800',
          pulseBg: 'bg-red-700',
          borderCol: 'border-red-400',
          textColor: 'text-red-100',
          accentBadge: 'bg-white text-red-950',
          icon: Siren,
        };
      case 'code_black':
        return {
          bannerBg: 'bg-[#0f2340]',
          pulseBg: 'bg-[#17355f]',
          borderCol: 'border-slate-600',
          textColor: 'text-slate-200',
          accentBadge: 'bg-red-700 text-white',
          icon: ShieldAlert,
        };
      default:
        return {
          bannerBg: 'bg-amber-700',
          pulseBg: 'bg-amber-600',
          borderCol: 'border-amber-400',
          textColor: 'text-amber-100',
          accentBadge: 'bg-white text-amber-900',
          icon: AlertTriangle,
        };
    }
  };

  const isCriticalLabPriority =
    broadcast.priority === 'critical_lab' ||
    broadcast.sourceModule === 'laboratory' ||
    Boolean(broadcast.labAlertMeta);

  const styles = isCriticalLabPriority
    ? {
        bannerBg: 'bg-red-700',
        pulseBg: 'bg-red-600',
        borderCol: 'border-red-400',
        textColor: 'text-red-100',
        accentBadge: 'bg-white text-red-900',
        icon: FlaskConical,
      }
    : getCodeStyles(broadcast.codeType);
  const IconComponent = styles.icon;

  // Minimized Sticky Strip
  if (isMinimized) {
    return (
      <div
        data-testid="emergency-broadcast-banner"
        data-alert-priority={isCriticalLabPriority ? 'critical_lab' : 'standard'}
        className={`fixed top-0 left-0 right-0 z-[100] ${styles.bannerBg} text-white shadow-sm px-4 py-2 flex items-center justify-between border-b-2 ${styles.borderCol} animate-in slide-in-from-top-2 duration-300`}
      >
        <div className="flex items-center gap-3">
          <div className="p-1.5 rounded-lg bg-white/20">
            <IconComponent className="w-5 h-5 text-white" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              {isCriticalLabPriority && (
                <span className="px-2 py-0.5 rounded text-[11px] font-black uppercase tracking-wider bg-white text-red-900">
                  PRIORITY LAB
                </span>
              )}
              <span className="font-black text-sm uppercase tracking-wider">{broadcast.title}</span>
              <span className="px-2 py-0.5 rounded-md text-xs font-black uppercase bg-black/30 font-mono">
                {formatTimer(elapsedSeconds)}
              </span>
            </div>
            <p className="text-xs text-white/90 font-bold flex items-center gap-2">
              <MapPin className="w-3.5 h-3.5" />
              <span>{broadcast.location}</span>
              {broadcast.patientName && (
                <>
                  <span>·</span>
                  <span>{broadcast.patientName}</span>
                </>
              )}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={handleToggleMute}
            title={isMuted ? 'Unmute Audio Alarm' : 'Silence Audio Alarm'}
            className="p-2 rounded-xl bg-white/20 hover:bg-white/30 text-white transition cursor-pointer"
          >
            {isMuted ? <VolumeX className="w-4 h-4 text-amber-200" /> : <Volume2 className="w-4 h-4" />}
          </button>

          {!hasAcknowledged && (
            <button
              onClick={handleAcknowledge}
              className="px-3 py-1.5 rounded-xl bg-white text-slate-900 text-xs font-black uppercase tracking-tight shadow-md hover:bg-slate-100 transition cursor-pointer"
            >
              Acknowledge
            </button>
          )}

          <button
            onClick={() => setIsMinimized(false)}
            className="px-3 py-1.5 rounded-xl bg-black/30 hover:bg-black/50 text-white text-xs font-bold transition flex items-center gap-1 cursor-pointer"
          >
            <span>Expand Details</span>
            <ChevronDown className="w-4 h-4" />
          </button>
        </div>
      </div>
    );
  }

  // Full Expanded Omnipresent Emergency Modal / Overlay
  return (
    <div
      data-testid="emergency-broadcast-banner"
      data-alert-priority={isCriticalLabPriority ? 'critical_lab' : 'standard'}
      role="alertdialog"
      aria-modal="true"
      aria-label={broadcast.title}
      className="fixed inset-0 z-[100] flex items-center justify-center p-3 sm:p-6 bg-black/85 backdrop-blur-md animate-in fade-in duration-300"
    >
      <div className="bg-slate-900 border border-rose-500/80 rounded-3xl max-w-3xl w-full text-white shadow-sm overflow-hidden flex flex-col max-h-[92vh]">
        {/* Flashing Top Emergency Header */}
        <div className={`${styles.bannerBg} p-5 sm:p-6 relative overflow-hidden flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-white/20`}>
          <div className="flex items-start gap-4 z-10">
            <div className="p-3 bg-white/25 rounded-2xl backdrop-blur-xs text-white border border-white/40 shrink-0">
              <IconComponent className="w-8 h-8" />
            </div>
            <div>
              <div className="flex items-center gap-2 flex-wrap">
                <span className={`px-2.5 py-0.5 rounded-lg text-xs font-black uppercase tracking-widest ${styles.accentBadge}`}>
                  {isCriticalLabPriority ? 'PRIORITY CRITICAL LAB ALERT' : 'ACTIVE HOSPITAL EMERGENCY'}
                </span>
                <span className="flex items-center gap-1.5 px-2.5 py-0.5 rounded-lg bg-black/40 text-xs font-mono font-bold text-white border border-white/20">
                  <Clock className="w-3.5 h-3.5 text-white/80" />
                  <span>{formatTimer(elapsedSeconds)} ELAPSED</span>
                </span>
              </div>
              <h2 className="text-xl sm:text-2xl font-black uppercase tracking-tight mt-1 font-display">
                {broadcast.title}
              </h2>
              <div className="flex items-center gap-3 mt-1 text-xs text-white/90 font-bold flex-wrap">
                <span className="flex items-center gap-1 bg-black/25 px-2 py-0.5 rounded-md">
                  <MapPin className="w-3.5 h-3.5 text-white" />
                  <span>{broadcast.location}</span>
                </span>
                <span>Initiated by: {broadcast.initiatorName} ({broadcast.initiatorRole})</span>
              </div>
            </div>
          </div>

          {/* Quick Header Controls */}
          <div className="flex items-center gap-2 z-10 self-end sm:self-center shrink-0">
            <button
              onClick={handleToggleMute}
              title={isMuted ? 'Alarm Muted - Click to Unmute' : 'Mute Audio Siren'}
              className="p-2.5 rounded-2xl bg-white/20 hover:bg-white/30 text-white transition flex items-center gap-1.5 text-xs font-bold cursor-pointer"
            >
              {isMuted ? (
                <>
                  <VolumeX className="w-4 h-4 text-amber-300" />
                  <span className="text-xs">Muted</span>
                </>
              ) : (
                <>
                  <Volume2 className="w-4 h-4" />
                  <span className="text-xs">Alarm Active</span>
                </>
              )}
            </button>

            <button
              onClick={() => setIsMinimized(true)}
              title="Minimize to top bar"
              className="p-2.5 rounded-2xl bg-black/30 hover:bg-black/50 text-white transition cursor-pointer"
            >
              <ChevronUp className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Modal Content Body */}
        <div className="p-5 sm:p-6 overflow-y-auto space-y-6 flex-1 text-xs">
          {/* Patient Details (if attached) */}
          {broadcast.patientName && (
            <div className="p-4 rounded-2xl bg-slate-800/80 border border-slate-700/80 flex items-center justify-between">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-white border border-slate-200 text-slate-700 flex items-center justify-center font-bold">
                  <User className="w-4 h-4" />
                </div>
                <div>
                  <span className="text-xs font-bold text-slate-400 uppercase tracking-widest block">
                    Patient Subject
                  </span>
                  <span className="text-sm font-black text-white">{broadcast.patientName}</span>
                </div>
              </div>
              <div className="text-right">
                <span className="text-xs font-mono text-teal-400 uppercase tracking-wider block">Location Coords</span>
                <span className="text-xs font-bold text-slate-200">{broadcast.location}</span>
              </div>
            </div>
          )}

          {/* Critical Laboratory Findings Breakdown */}
          {broadcast.labAlertMeta && (
            <div
              data-testid="critical-lab-findings"
              className="p-4 rounded-2xl bg-red-950/50 border border-red-500/60 space-y-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-black uppercase tracking-widest text-red-300 flex items-center gap-1.5">
                  <FlaskConical className="w-3.5 h-3.5" />
                  Finalized Critical Laboratory Values
                </span>
                <span className="text-xs font-mono text-red-200 bg-red-900/60 border border-red-500/40 px-2 py-0.5 rounded-md">
                  Accession: {broadcast.labAlertMeta.accessionNumber}
                </span>
              </div>

              <div className="divide-y divide-red-500/25 rounded-xl bg-slate-950/60 border border-red-500/30">
                {broadcast.labAlertMeta.criticalFindings.map((finding, idx) => (
                  <div key={`${finding.parameter}-${idx}`} className="px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2">
                    <div className="min-w-0">
                      <span className="font-bold text-white block">{finding.parameter}</span>
                      {finding.referenceRange && (
                        <span className="text-[11px] text-slate-400 font-mono">
                          Ref: {finding.referenceRange}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <span className="text-sm font-black tabular-nums text-red-300 font-mono">
                        {finding.value}
                        {finding.unit ? ` ${finding.unit}` : ''}
                      </span>
                      <span className="px-2 py-0.5 rounded bg-red-600 text-white text-[10px] font-black uppercase tracking-wider">
                        CRITICAL
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Clinical Directives / Direct Notes */}
          {broadcast.notes && (
            <div className="p-4 rounded-2xl bg-rose-950/30 border border-rose-500/40 text-rose-200 space-y-1">
              <span className="text-xs font-black uppercase tracking-widest text-rose-400 block flex items-center gap-1.5">
                <AlertTriangle className="w-3.5 h-3.5" /> Directives & Telemetry Note
              </span>
              <p className="text-xs leading-relaxed font-medium">{broadcast.notes}</p>
            </div>
          )}

          {/* Interactive Response Checklist */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <span className="text-xs font-black text-slate-400 uppercase tracking-widest block">
                Synchronized Clinical Response Protocol
              </span>
              <span className="text-xs text-teal-400 font-mono">
                {broadcast.checklist.filter((c) => c.checked).length} of {broadcast.checklist.length} Complete
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              {broadcast.checklist.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleToggleChecklist(item.id)}
                  className={`p-3 rounded-2xl border text-left transition flex items-start gap-3 cursor-pointer ${
                    item.checked
                      ? 'bg-teal-950/40 border-teal-500/60 text-teal-200'
                      : 'bg-slate-800/50 border-slate-700/60 hover:border-slate-600 text-slate-300'
                  }`}
                >
                  <div className="mt-0.5">
                    {item.checked ? (
                      <CheckCircle2 className="w-4 h-4 text-teal-400" />
                    ) : (
                      <Square className="w-4 h-4 text-slate-500" />
                    )}
                  </div>
                  <div className="flex-1 min-w-0">
                    <span className={`text-xs font-bold block ${item.checked ? 'line-through opacity-75' : ''}`}>
                      {item.label}
                    </span>
                    {item.checked && item.checkedBy && (
                      <span className="text-xs text-teal-400/80 block mt-0.5 font-mono">
                        Confirmed by {item.checkedBy}
                      </span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          </div>

          {/* Responders & Acknowledgments */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-black text-slate-400 uppercase tracking-widest block flex items-center gap-1.5">
                <Users className="w-3.5 h-3.5 text-blue-400" /> Clinicians Responding & On-Scene ({broadcast.acknowledgedBy.length})
              </span>
              <span className="text-xs text-slate-500 font-mono">Real-Time Network Sync</span>
            </div>

            <div className="flex flex-wrap gap-2">
              {broadcast.acknowledgedBy.map((resp, idx) => (
                <div
                  key={idx}
                  className="px-3 py-1.5 rounded-xl bg-slate-800 border border-slate-700 text-xs font-bold flex items-center gap-2"
                >
                  <div className="w-2 h-2 rounded-full bg-emerald-400" />
                  <span>{resp.name}</span>
                  <span className="text-xs text-slate-400 font-mono">({resp.role})</span>
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* Action Buttons Footer */}
        <div className="p-4 sm:p-5 bg-slate-950 border-t border-slate-800 flex flex-col sm:flex-row items-center justify-between gap-3">
          <div>
            {!hasAcknowledged ? (
              <button
                onClick={handleAcknowledge}
                className="w-full sm:w-auto px-6 py-2.5 rounded-2xl bg-teal-600 hover:bg-teal-500 text-white font-black text-xs uppercase tracking-wider shadow-sm transition flex items-center justify-center gap-2 cursor-pointer"
              >
                <CheckCircle2 className="w-4 h-4" />
                <span>I am Responding / Acknowledge Code</span>
              </button>
            ) : (
              <div className="flex items-center gap-2 text-xs font-bold text-emerald-400">
                <CheckCircle2 className="w-4 h-4" />
                <span>You are recorded on-scene as responding.</span>
              </div>
            )}
          </div>

          <div className="flex items-center gap-2 w-full sm:w-auto">
            <button
              onClick={() => setIsMinimized(true)}
              className="flex-1 sm:flex-initial px-4 py-2.5 rounded-2xl border border-slate-700 text-slate-300 hover:bg-slate-800 text-xs font-bold transition cursor-pointer"
            >
              Minimize Overlay
            </button>

            {confirmingStandDown ? (
              <div className="flex items-center gap-2">
                <button
                  onClick={handleStandDown}
                  className="px-4 py-2.5 rounded-2xl bg-rose-600 hover:bg-rose-500 text-white font-black text-xs uppercase tracking-wider cursor-pointer"
                >
                  Confirm Stand Down
                </button>
                <button
                  onClick={() => setConfirmingStandDown(false)}
                  className="px-3 py-2.5 rounded-2xl border border-slate-700 text-slate-300 text-xs font-bold cursor-pointer"
                >
                  Cancel
                </button>
              </div>
            ) : (
              <button
                onClick={() => setConfirmingStandDown(true)}
                className="flex-1 sm:flex-initial px-5 py-2.5 rounded-2xl bg-rose-600 hover:bg-rose-500 text-white font-black text-xs uppercase tracking-wider shadow-sm transition flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <XCircle className="w-4 h-4" />
                <span>Broadcast All-Clear / Stand Down</span>
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
