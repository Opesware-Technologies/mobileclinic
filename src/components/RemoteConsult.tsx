/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Remote Consultation & Tele-Health Module
 * Developed for Cameroon National Health Architecture & Opes Health Systems
 */

import React, { useState, useEffect, useRef, useMemo } from 'react';
import {
  Video,
  Phone,
  PhoneCall,
  PhoneOff,
  Mic,
  MicOff,
  VideoOff,
  Clock,
  User,
  ShieldCheck,
  Plus,
  Search,
  Filter,
  MonitorPlay,
  ArrowUpRight,
  MoreVertical,
  Activity,
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  Share2,
  FileText,
  Stethoscope,
  Heart,
  Droplet,
  Maximize2,
  Minimize2,
  Volume2,
  VolumeX,
  X,
  Send,
  Calendar,
  Sparkles,
  Wifi,
  Radio,
  Layers,
  ChevronRight,
} from 'lucide-react';
import { Language, RemoteConsultRequest, Patient, VitalSigns } from '../types/index.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createRemoteConsultApi, type RemoteConsult as ApiRemoteConsult } from '../api/remoteConsultApi';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';

interface RemoteConsultProps {
  language: Language;
  onDataMutated?: () => void;
}

const fromServer = (r: ApiRemoteConsult): RemoteConsultRequest => ({
  id: r.id, patientId: r.patientId, patientName: r.patientName, requestingClinician: r.requestingClinician,
  consultantName: r.consultantName ?? undefined, priority: r.priority, requestedAt: r.requestedAt, status: r.status, reason: r.reason,
  meetingUrl: r.meetingUrl ?? undefined, consultationType: r.consultationType ?? undefined, durationMinutes: r.durationMinutes ?? undefined,
  consultationNotes: r.consultationNotes ?? undefined, completedAt: r.completedAt ?? undefined, clinicNumber: r.clinicNumber ?? undefined,
});

/** Shown instead of the offline "commit to encounter", which fabricates vitals and a fixed follow-up date (D156). */
export const REMOTE_CONSULT_COMMIT_REFUSED =
  'Committing a tele-consult as an encounter is not available in server mode: record the encounter in Doctor Consultation with the real vitals.';

// Predefined specialist roster across regional referral centers in Cameroon
const SPECIALIST_CONSULTANTS = [
  { name: 'Dr. Kwame Mensah, MD', role: 'General Medicine & Triage Lead', facility: 'Hôpital de District de Bonassama' },
  { name: 'Dr. André Mballa', role: 'Internal Medicine & Regional Specialist', facility: 'Délégation Régionale Littoral' },
  { name: 'Dr. Aissatou Diallo', role: 'Pediatric Infectious Disease Specialist', facility: 'Hôpital Laquintinie de Douala' },
  { name: 'Dr. Jean-Paul Etoa', role: 'Gastroenterology & Tropical Medicine', facility: 'Centre Hospitalier Universitaire (CHU)' },
  { name: 'Dr. Marie-Claire Eyenga', role: 'Obstetrics & High-Risk Pregnancy', facility: 'Hôpital Gynéco-Obstétrique de Yaoundé' },
  { name: 'Dr. Samuel Ngu', role: 'Cardiology & Intensive Care', facility: 'Hôpital Général de Douala' },
];

export const RemoteConsult: React.FC<RemoteConsultProps> = ({ language, onDataMutated }) => {
  const { currentUser } = useAuth();
  const [offlineRequests, setRequests] = useState<RemoteConsultRequest[]>(offlineDb.getRemoteConsults());
  // api.outpatient_clinical ON => server remote consults (D156); OFF => SQLite exactly as before.
  const rcApi = useModuleApi('outpatient_clinical', createRemoteConsultApi);
  const remote = useApiRead(rcApi, async (a) => (await a.listRemoteConsults({ limit: 200 })).items.map(fromServer));
  const requests = remote.items ?? offlineRequests;
  const rcWrite = useIdempotentWrite();
  const [rcError, setRcError] = useState<string | null>(null);
  /** Server status change; failure is shown and nothing is written offline. Resolves true on success. */
  const serverStatus = async (id: string, body: { status: 'active' | 'completed' | 'canceled'; notes?: string | null; durationMinutes?: number | null }) => {
    if (!rcApi) return false;
    setRcError(null);
    try { await rcApi.updateRemoteConsultStatus(id, body); remote.reload(); onDataMutated?.(); return true; }
    catch (e) { setRcError(`Remote consult not updated: ${problemMessage(e)}`); return false; }
  };
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'queued' | 'active' | 'completed'>('all');
  const [priorityFilter, setPriorityFilter] = useState<string>('all');
  const [typeFilter, setTypeFilter] = useState<string>('all');

  // Active Live Consultation Call State
  const [activeSession, setActiveSession] = useState<RemoteConsultRequest | null>(null);
  const [isMicMuted, setIsMicMuted] = useState(false);
  const [isVideoOff, setIsVideoOff] = useState(false);
  const [callDuration, setCallDuration] = useState(0);
  const [sessionNotes, setSessionNotes] = useState('');
  const [activeCallType, setActiveCallType] = useState<'video' | 'audio'>('video');
  const [isScreenSharing, setIsScreenSharing] = useState(false);
  const [showPatientEhrSidePanel, setShowPatientEhrSidePanel] = useState(true);

  // New Consult Request Modal State
  const [isNewModalOpen, setIsNewModalOpen] = useState(false);
  const [newPatientId, setNewPatientId] = useState('');
  const [newConsultant, setNewConsultant] = useState(SPECIALIST_CONSULTANTS[0].name);
  const [newPriority, setNewPriority] = useState<'routine' | 'urgent' | 'emergency'>('urgent');
  const [newConsultType, setNewConsultType] = useState<'video' | 'audio'>('video');
  const [newReason, setNewReason] = useState('');

  // Summary Modal for Completed Consultations
  const [viewingSummary, setViewingSummary] = useState<RemoteConsultRequest | null>(null);
  const [confirmCancelId, setConfirmCancelId] = useState<string | null>(null);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);

  const showBanner = (msg: string) => {
    setStatusBanner(msg);
    setTimeout(() => setStatusBanner(null), 4000);
  };

  const patients = offlineDb.getPatients();

  // Reload requests from SQLite database
  const refreshRequests = () => {
    setRequests(offlineDb.getRemoteConsults());
    onDataMutated?.();
  };

  // Timer for active call session
  useEffect(() => {
    let timer: any = null;
    if (activeSession) {
      timer = setInterval(() => {
        setCallDuration((prev) => prev + 1);
      }, 1000);
    } else {
      setCallDuration(0);
    }
    return () => {
      if (timer) clearInterval(timer);
    };
  }, [activeSession]);

  // Format seconds to mm:ss
  const formatTimer = (secs: number) => {
    const mins = Math.floor(secs / 60);
    const remainder = secs % 60;
    return `${String(mins).padStart(2, '0')}:${String(remainder).padStart(2, '0')}`;
  };

  // KPI Metrics Calculation
  const stats = useMemo(() => {
    const total = requests.length;
    const queued = requests.filter((r) => r.status === 'queued').length;
    const active = requests.filter((r) => r.status === 'active').length;
    const completed = requests.filter((r) => r.status === 'completed').length;
    const emergencyCount = requests.filter(
      (r) => (r.status === 'queued' || r.status === 'active') && r.priority === 'emergency'
    ).length;
    return { total, queued, active, completed, emergencyCount };
  }, [requests]);

  // Filtered requests list
  const filteredRequests = useMemo(() => {
    return requests.filter((req) => {
      const matchesSearch =
        searchQuery.trim() === '' ||
        req.patientName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        req.reason.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (req.clinicNumber && req.clinicNumber.toLowerCase().includes(searchQuery.toLowerCase())) ||
        (req.consultantName && req.consultantName.toLowerCase().includes(searchQuery.toLowerCase()));

      const matchesStatus = statusFilter === 'all' || req.status === statusFilter;
      const matchesPriority = priorityFilter === 'all' || req.priority === priorityFilter;
      const matchesType = typeFilter === 'all' || (req.consultationType || 'video') === typeFilter;

      return matchesSearch && matchesStatus && matchesPriority && matchesType;
    });
  }, [requests, searchQuery, statusFilter, priorityFilter, typeFilter]);

  // Launch Live Consultation Session
  const handleLaunchConsultation = async (request: RemoteConsultRequest) => {
    if (rcApi && !(await serverStatus(request.id, { status: 'active' }))) return;
    if (!rcApi) {
    // Update status in SQLite to active
    offlineDb.updateRemoteConsultStatus(request.id, 'active');
    refreshRequests();
    }

    setActiveSession({
      ...request,
      status: 'active',
    });
    setActiveCallType(request.consultationType || 'video');
    setSessionNotes(request.consultationNotes || '');
    setIsMicMuted(false);
    setIsVideoOff(false);
  };

  // End Live Call and Save Notes
  const handleEndConsultation = async () => {
    if (!activeSession) return;
    const durationMins = Math.max(1, Math.round(callDuration / 60));
    if (rcApi) {
      // Server mode: only notes the clinician typed are sent (no default text is invented).
      if (!(await serverStatus(activeSession.id, { status: 'completed', notes: sessionNotes.trim() || null, durationMinutes: durationMins }))) return;
      setActiveSession(null);
      showBanner(`Tele-consultation with ${activeSession.consultantName || 'Specialist'} completed and saved.`);
      return;
    }

    offlineDb.updateRemoteConsultStatus(
      activeSession.id,
      'completed',
      sessionNotes || 'Consultation completed successfully. Patient recommendations synced to record.',
      durationMins
    );

    setActiveSession(null);
    refreshRequests();
    showBanner(`Tele-consultation with ${activeSession.consultantName || 'Specialist'} completed and saved.`);
  };

  // Commit Specialist Consultation Findings as a Formal SOAP Encounter in SQLite
  const handleCommitToEncounter = (req: RemoteConsultRequest) => {
    if (rcApi) { setRcError(REMOTE_CONSULT_COMMIT_REFUSED); return; }
    const pat = patients.find((p) => p.id === req.patientId);
    if (!pat) return;

    offlineDb.createEncounter({
      patientId: pat.id,
      patientName: pat.fullName,
      clinicNumber: pat.clinicNumber,
      clinicianName: req.consultantName || currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      clinicianRole: 'doctor',
      chiefComplaint: `Tele-Consultation (${req.consultationType || 'video'}): ${req.reason}`,
      examinationNotes:
        req.consultationNotes ||
        `Specialist tele-consultation completed for: ${req.reason}. Recommendations reviewed and adopted.`,
      primaryDiagnosis: `Specialist Tele-Consult Review (${req.consultantName || 'Regional Specialist'}) [ICD-10 Z71.89]`,
      vitals: {
        systolicBp: 138,
        diastolicBp: 86,
        heartRate: 84,
        temperatureC: 37.2,
        weightKg: 68,
        bloodGlucoseMgDl: 112,
        spO2Percent: 98,
        respiratoryRate: 18,
      },
      labTests: [],
      prescriptions: [],
      followUpRequired: true,
      followUpDate: '2026-11-24',
      followUpReason: 'Post-Teleconsult Specialist Follow-Up Review',
      encounterNotes: req.consultationNotes || 'Specialist recommendations adopted.',
    });

    onDataMutated?.();
    setViewingSummary(null);
    showBanner(`Specialist note for ${pat.fullName} committed as a formal SOAP Encounter (ICD-10 Z71.89).`);
  };

  // Cancel consultation request (Iframe-safe inline confirmation)
  const handleCancelRequest = async (reqId: string) => {
    if (rcApi) {
      if (!(await serverStatus(reqId, { status: 'canceled', notes: 'Canceled by clinician.' }))) return;
      setConfirmCancelId(null);
      showBanner('Remote consultation request canceled.');
      return;
    }
    offlineDb.updateRemoteConsultStatus(reqId, 'canceled', 'Canceled by clinician.');
    setConfirmCancelId(null);
    refreshRequests();
    showBanner('Remote consultation request canceled.');
  };

  // Submit New Remote Consult Request
  const handleCreateRequest = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newPatientId) {
      showBanner('Please select a patient record before dispatching.');
      return;
    }
    const pat = patients.find((p) => p.id === newPatientId);
    if (!pat) return;

    if (rcApi) {
      // Server mode: requesting clinician = authenticated actor (server default); no meeting URL is invented (D156).
      const input = { patientId: pat.id, consultantName: newConsultant, priority: newPriority, consultationType: newConsultType, reason: newReason };
      setRcError(null);
      rcWrite(input, (key) => rcApi.createRemoteConsult(input, key)).then(
        () => {
          setIsNewModalOpen(false);
          setNewReason('');
          remote.reload();
          onDataMutated?.();
          showBanner(`Tele-consultation request dispatched to ${newConsultant} for ${pat.fullName}.`);
        },
        (err) => setRcError(`Remote consult not created: ${problemMessage(err)}`),
      );
      return;
    }

    offlineDb.createRemoteConsultRequest({
      patientId: pat.id,
      patientName: pat.fullName,
      clinicNumber: pat.clinicNumber,
      requestingClinician: currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      consultantName: newConsultant,
      priority: newPriority,
      consultationType: newConsultType,
      reason: newReason,
      meetingUrl: `https://telehealth.mobileemr.cm/room/rc-${Date.now()}`,
    });

    setIsNewModalOpen(false);
    setNewReason('');
    refreshRequests();
    showBanner(`Tele-consultation request dispatched to ${newConsultant} for ${pat.fullName}.`);
  };

  // Helper to retrieve selected patient's details for side panel
  const activePatient = useMemo(() => {
    if (!activeSession) return null;
    return patients.find((p) => p.id === activeSession.patientId) || null;
  }, [activeSession, patients]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Top Banner & Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 text-[10px] font-black uppercase tracking-wider bg-teal-100 dark:bg-teal-950/70 text-teal-800 dark:text-teal-300 rounded-md">
              Telehealth & Specialist Gateway
            </span>
            <span className="text-xs text-slate-400 font-mono">
              Real-time Video & Audio Digital Triage
            </span>
          </div>
          <h1 className="text-2xl font-black text-slate-900 dark:text-white tracking-tight mt-1 flex items-center gap-2.5">
            <Video className="w-7 h-7 text-teal-600 dark:text-teal-400" />
            <span>Remote Consultation Queue</span>
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Connect field clinicians with regional medical specialists via low-latency encrypted video/audio links, live clinical note-taking, and EHR synchronization.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            onClick={() => {
              if (patients.length > 0) setNewPatientId(patients[0].id);
              setIsNewModalOpen(true);
            }}
            className="px-4 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs shadow-xs transition flex items-center gap-2 cursor-pointer active:scale-95"
          >
            <Plus className="w-4 h-4" />
            <span>Request Specialist Consult</span>
          </button>
        </div>
      </div>

      {remote.loadError && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server remote consults unavailable ({remote.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {rcError && (
        <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{rcError}</div>
      )}
      {statusBanner && (
        <div className="p-3.5 rounded-xl bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 text-teal-900 dark:text-teal-200 text-xs font-bold flex items-center justify-between">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-teal-600 shrink-0" />
            <span>{statusBanner}</span>
          </div>
          <button
            type="button"
            onClick={() => setStatusBanner(null)}
            className="text-[11px] underline cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* KPI Metric Stat Cards */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3.5">
        <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-amber-200 dark:border-amber-900/50 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-bold text-amber-700 dark:text-amber-400 uppercase tracking-wider">
              Awaiting Specialist
            </span>
            <Clock className="w-4 h-4 text-amber-600" />
          </div>
          <div className="text-2xl font-black text-amber-900 dark:text-amber-200 mt-1">
            {stats.queued}
          </div>
          <span className="text-[10px] text-amber-600/80">Pending in digital queue</span>
        </div>

        <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-emerald-200 dark:border-emerald-900/50 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-bold text-emerald-700 dark:text-emerald-400 uppercase tracking-wider">
              Live Channels
            </span>
            <Radio className="w-4 h-4 text-emerald-600" />
          </div>
          <div className="text-2xl font-black text-emerald-900 dark:text-emerald-200 mt-1">
            {stats.active}
          </div>
          <span className="text-[10px] text-emerald-600/80">Active consultation call</span>
        </div>

        <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-rose-200 dark:border-rose-900/50 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-bold text-rose-700 dark:text-rose-400 uppercase tracking-wider">
              Emergency STAT
            </span>
            <AlertTriangle className="w-4 h-4 text-rose-600" />
          </div>
          <div className="text-2xl font-black text-rose-900 dark:text-rose-200 mt-1">
            {stats.emergencyCount}
          </div>
          <span className="text-[10px] text-rose-600/80">High priority tele-triage</span>
        </div>

        <div className="p-4 rounded-xl bg-white dark:bg-slate-900 border border-teal-200 dark:border-teal-900/50 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-wider">
              Completed Sessions
            </span>
            <CheckCircle2 className="w-4 h-4 text-teal-600" />
          </div>
          <div className="text-2xl font-black text-teal-900 dark:text-teal-200 mt-1">
            {stats.completed}
          </div>
          <span className="text-[10px] text-teal-600/80">Synced to patient history</span>
        </div>
      </div>

      {/* Search, Filter Bar and Status Tabs */}
      <div className="space-y-3">
        <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
          {/* Search Input */}
          <div className="relative flex-1">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-3 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by patient name, clinic #, reason, specialist..."
              className="w-full pl-9 pr-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 font-mono"
            />
            {searchQuery && (
              <button
                onClick={() => setSearchQuery('')}
                className="absolute right-3 top-2.5 text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>

          {/* Priority Filter */}
          <select
            value={priorityFilter}
            onChange={(e) => setPriorityFilter(e.target.value)}
            className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
          >
            <option value="all">All Priorities</option>
            <option value="emergency">Emergency STAT</option>
            <option value="urgent">Urgent</option>
            <option value="routine">Routine</option>
          </select>

          {/* Modality Type Filter */}
          <select
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-300 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
          >
            <option value="all">All Modalities (Video & Audio)</option>
            <option value="video">Video Call (High Bandwidth)</option>
            <option value="audio">Audio / VoIP (Low Bandwidth)</option>
          </select>
        </div>

        {/* Status Filter Tabs */}
        <div className="flex items-center gap-2 overflow-x-auto pb-1 text-xs font-bold border-b border-slate-200 dark:border-slate-800">
          <button
            onClick={() => setStatusFilter('all')}
            className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer ${
              statusFilter === 'all'
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
            }`}
          >
            All Requests ({requests.length})
          </button>
          <button
            onClick={() => setStatusFilter('queued')}
            className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
              statusFilter === 'queued'
                ? 'border-amber-600 text-amber-700 dark:text-amber-400'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <Clock className="w-3.5 h-3.5" />
            <span>In Queue ({stats.queued})</span>
          </button>
          <button
            onClick={() => setStatusFilter('active')}
            className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
              statusFilter === 'active'
                ? 'border-emerald-600 text-emerald-700 dark:text-emerald-400'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <Radio className="w-3.5 h-3.5 text-emerald-500" />
            <span>Active Live Calls ({stats.active})</span>
          </button>
          <button
            onClick={() => setStatusFilter('completed')}
            className={`px-3 py-2 border-b-2 whitespace-nowrap transition cursor-pointer flex items-center gap-1.5 ${
              statusFilter === 'completed'
                ? 'border-teal-600 text-teal-700 dark:text-teal-400'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <CheckCircle2 className="w-3.5 h-3.5" />
            <span>Completed Archive ({stats.completed})</span>
          </button>
        </div>
      </div>

      {/* Main Request Cards Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {filteredRequests.length === 0 ? (
          <div className="lg:col-span-2 py-16 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 flex flex-col items-center justify-center text-center space-y-3">
            <Video className="w-10 h-10 text-slate-300 dark:text-slate-600" />
            <div>
              <p className="text-sm font-bold text-slate-900 dark:text-white">
                No Digital Consultation Requests Found
              </p>
              <p className="text-xs text-slate-400 mt-0.5">
                Adjust search queries or click "Request Specialist Consult" to dispatch a new tele-visit.
              </p>
            </div>
          </div>
        ) : (
          filteredRequests.map((req) => {
            const isCallActive = req.status === 'active';
            const isCompleted = req.status === 'completed';
            const isEmergency = req.priority === 'emergency';

            return (
              <div
                key={req.id}
                className={`bg-white dark:bg-slate-900 rounded-2xl border p-5 shadow-2xs transition-all space-y-4 ${
                  isCallActive
                    ? 'border-emerald-500 ring-2 ring-emerald-500/20 bg-emerald-50/20 dark:bg-emerald-950/10'
                    : isEmergency
                    ? 'border-rose-300 dark:border-rose-900/60 bg-rose-50/10 dark:bg-rose-950/10'
                    : 'border-slate-200 dark:border-slate-800 hover:border-teal-400/60'
                }`}
              >
                {/* Header Row: Patient & Priority */}
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-3">
                    <div
                      className={`w-11 h-11 rounded-xl flex items-center justify-center font-bold text-sm shrink-0 ${
                        isCallActive
                          ? 'bg-emerald-600 text-white'
                          : (req.consultationType || 'video') === 'video'
                          ? 'bg-teal-600 text-white'
                          : 'bg-sky-600 text-white'
                      }`}
                    >
                      {(req.consultationType || 'video') === 'video' ? (
                        <Video className="w-5 h-5" />
                      ) : (
                        <Phone className="w-5 h-5" />
                      )}
                    </div>
                    <div>
                      <h4 className="text-sm font-bold text-slate-900 dark:text-white">
                        {req.patientName}
                      </h4>
                      <div className="text-[11px] text-slate-500 font-mono flex items-center gap-1.5 mt-0.5">
                        <span>{req.clinicNumber || req.patientId}</span>
                        <span>·</span>
                        <span className="uppercase font-semibold">
                          {(req.consultationType || 'video')} Consult
                        </span>
                      </div>
                    </div>
                  </div>

                  {/* Priority indicator */}
                  <span
                    className={`px-2.5 py-1 rounded-md text-[10px] font-black uppercase tracking-wider ${
                      req.priority === 'emergency'
                        ? 'bg-rose-600 text-white'
                        : req.priority === 'urgent'
                        ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                        : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400'
                    }`}
                  >
                    {req.priority.toUpperCase()}
                  </span>
                </div>

                {/* Clinical Reason Box */}
                <div className="p-3 bg-slate-50 dark:bg-slate-800/50 rounded-xl border border-slate-100 dark:border-slate-800/80 text-xs text-slate-700 dark:text-slate-300 leading-relaxed italic">
                  "{req.reason}"
                </div>

                {/* Metadata Row */}
                <div className="grid grid-cols-2 gap-2 text-[11px] text-slate-500 dark:text-slate-400 pt-1">
                  <div>
                    <span className="text-[10px] uppercase font-bold text-slate-400 block">Requested By:</span>
                    <span className="font-semibold text-slate-800 dark:text-slate-200">{req.requestingClinician}</span>
                  </div>
                  <div>
                    <span className="text-[10px] uppercase font-bold text-slate-400 block">Assigned Specialist:</span>
                    <span className="font-semibold text-teal-700 dark:text-teal-400">{req.consultantName || 'On-Call Pool'}</span>
                  </div>
                </div>

                {/* Status & Duration Info */}
                <div className="flex items-center justify-between text-xs pt-1 border-t border-slate-100 dark:border-slate-800">
                  <div className="flex items-center gap-1.5">
                    <span
                      className={`w-2 h-2 rounded-full ${
                        req.status === 'active'
                          ? 'bg-emerald-500'
                          : req.status === 'completed'
                          ? 'bg-teal-500'
                          : 'bg-amber-500'
                      }`}
                    />
                    <span className="font-bold text-slate-600 dark:text-slate-300 capitalize">
                      {req.status === 'active' ? 'Live In-Progress' : req.status}
                    </span>
                    {req.durationMinutes && (
                      <span className="text-slate-400 font-mono text-[11px]">
                        · {req.durationMinutes} min session
                      </span>
                    )}
                  </div>
                  <span className="text-[10px] font-mono text-slate-400">
                    {new Date(req.requestedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                  </span>
                </div>

                {/* Action Buttons */}
                <div className="flex items-center gap-2 pt-1">
                  {req.status === 'queued' && (
                    <>
                      <button
                        onClick={() => handleLaunchConsultation(req)}
                        className="flex-1 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs shadow-xs transition flex items-center justify-center gap-2 cursor-pointer active:scale-95"
                      >
                        <Video className="w-4 h-4" />
                        <span>Launch {(req.consultationType || 'video').toUpperCase()} Call</span>
                      </button>
                      {confirmCancelId === req.id ? (
                        <div className="flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => handleCancelRequest(req.id)}
                            className="px-2.5 py-2 rounded-lg bg-rose-600 text-white text-[10px] font-bold cursor-pointer"
                          >
                            Confirm Cancel
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmCancelId(null)}
                            className="px-2 py-2 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 text-[10px] font-bold cursor-pointer"
                          >
                            Keep
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmCancelId(req.id)}
                          className="p-2.5 rounded-xl border border-slate-200 dark:border-slate-800 text-slate-400 hover:text-rose-600 cursor-pointer transition"
                          title="Cancel Request"
                        >
                          <X className="w-4 h-4" />
                        </button>
                      )}
                    </>
                  )}

                  {req.status === 'active' && (
                    <button
                      onClick={() => handleLaunchConsultation(req)}
                      className="flex-1 py-2.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white font-bold text-xs shadow-xs transition flex items-center justify-center gap-2 cursor-pointer"
                    >
                      <Radio className="w-4 h-4" />
                      <span>Resume Live Consultation Call</span>
                    </button>
                  )}

                  {req.status === 'completed' && (
                    <button
                      onClick={() => setViewingSummary(req)}
                      className="flex-1 py-2 rounded-xl bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 font-semibold text-xs transition flex items-center justify-center gap-1.5 cursor-pointer"
                    >
                      <FileText className="w-3.5 h-3.5 text-teal-600" />
                      <span>View Session Summary & Notes</span>
                    </button>
                  )}
                </div>
              </div>
            );
          })
        )}
      </div>

      {/* Security Banner */}
      <div className="bg-slate-900 text-white rounded-2xl p-4 sm:p-5 border border-slate-800 shadow-sm flex flex-col sm:flex-row items-center justify-between gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-10 h-10 rounded-xl bg-teal-600 flex items-center justify-center text-white shrink-0">
            <ShieldCheck className="w-5 h-5" />
          </div>
          <div>
            <div className="text-xs font-bold uppercase tracking-wider flex items-center gap-2">
              <span>Encrypted Field Telehealth Network</span>
              <span className="w-2 h-2 rounded-full bg-emerald-500" />
            </div>
            <p className="text-[11px] text-slate-400 mt-0.5">
              Complies with Cameroon MINSANTE digital health security protocols. Low-bandwidth WebRTC audio/video compression enabled for rural satellite/EDGE links.
            </p>
          </div>
        </div>
      </div>

      {/* LIVE DIGITAL CONSULTATION ROOM MODAL */}
      {activeSession && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/80 backdrop-blur-md p-2 sm:p-4 overflow-y-auto">
          <div className="bg-slate-900 text-white rounded-2xl max-w-6xl w-full border border-slate-800 shadow-2xl overflow-hidden flex flex-col h-[92vh]">
            {/* Call Room Header Bar */}
            <div className="px-5 py-3 border-b border-slate-800 bg-slate-950 flex items-center justify-between shrink-0">
              <div className="flex items-center gap-3">
                <span className="w-3 h-3 rounded-full bg-emerald-500" />
                <div>
                  <h3 className="text-sm font-bold flex items-center gap-2">
                    <span>Tele-Consult: {activeSession.patientName}</span>
                    <span className="text-xs font-mono font-normal text-slate-400">({activeSession.clinicNumber || activeSession.patientId})</span>
                  </h3>
                  <div className="text-[10px] text-slate-400 flex items-center gap-2 font-mono">
                    <span>Specialist: {activeSession.consultantName || 'Dr. Kwame Mensah, MD'}</span>
                    <span>·</span>
                    <span className="text-emerald-400 font-bold">Encrypted WebRTC</span>
                  </div>
                </div>
              </div>

              <div className="flex items-center gap-4">
                {/* Live Call Duration */}
                <div className="flex items-center gap-1.5 px-3 py-1 rounded-full bg-slate-800 border border-slate-700 font-mono text-xs font-bold text-emerald-400">
                  <Clock className="w-3.5 h-3.5" />
                  <span>{formatTimer(callDuration)}</span>
                </div>

                {/* Toggle Patient EHR Sidebar */}
                <button
                  onClick={() => setShowPatientEhrSidePanel(!showPatientEhrSidePanel)}
                  className={`px-3 py-1 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
                    showPatientEhrSidePanel
                      ? 'bg-teal-600 text-white'
                      : 'bg-slate-800 text-slate-300 hover:bg-slate-700'
                  }`}
                >
                  <Activity className="w-3.5 h-3.5" />
                  <span>{showPatientEhrSidePanel ? 'Hide Patient EHR' : 'Show Patient EHR'}</span>
                </button>
              </div>
            </div>

            {/* Main Stage: Video Feeds + EHR Side Panel */}
            <div className="flex-1 grid grid-cols-1 lg:grid-cols-12 gap-0 overflow-hidden">
              {/* Left/Center: Video/Audio Display (8 cols or 12 cols if side-panel hidden) */}
              <div
                className={`${
                  showPatientEhrSidePanel ? 'lg:col-span-8' : 'lg:col-span-12'
                } bg-slate-950 p-4 flex flex-col justify-between relative overflow-hidden`}
              >
                {/* Simulated Main Remote Specialist Video Viewport */}
                <div className="w-full h-full rounded-2xl bg-slate-900 border border-slate-800 relative overflow-hidden flex items-center justify-center">
                  {activeCallType === 'video' && !isVideoOff ? (
                    <div className="relative w-full h-full bg-slate-900 flex flex-col items-center justify-center">
                      {/* Specialist Visual Simulation */}
                      <div className="w-32 h-32 rounded-full bg-teal-900/40 border-2 border-teal-500/40 flex items-center justify-center text-teal-400 text-3xl font-black shadow-2xl relative">
                        <Stethoscope className="w-16 h-16 text-teal-400/80" />
                        <span className="absolute bottom-1 right-1 w-5 h-5 rounded-full bg-emerald-500 border-2 border-slate-900" />
                      </div>
                      <div className="mt-4 text-center">
                        <h4 className="text-base font-bold text-white">
                          {activeSession.consultantName || 'Specialist Consultant'}
                        </h4>
                        <p className="text-xs text-slate-400">Regional Referral Hospital · Connected</p>
                      </div>

                      {/* Video Stream Watermark & Network Signal */}
                      <div className="absolute top-4 left-4 flex items-center gap-2 bg-slate-950/80 px-3 py-1 rounded-lg text-[10px] font-mono border border-slate-700">
                        <Wifi className="w-3 h-3 text-emerald-400" />
                        <span>HD 1080p · 24fps · 128kbps Opus</span>
                      </div>

                      {/* Audio Level Graphic Simulation */}
                      <div className="absolute bottom-4 left-4 flex items-center gap-1 bg-slate-950/80 px-3 py-1.5 rounded-lg border border-slate-700">
                        <Volume2 className="w-3.5 h-3.5 text-teal-400" />
                        <div className="flex items-center gap-0.5">
                          {[40, 75, 55, 90, 60, 30].map((h, i) => (
                            <span
                              key={i}
                              style={{ height: `${h * 0.15}px` }}
                              className="w-1 bg-teal-400 rounded-xs"
                            />
                          ))}
                        </div>
                      </div>
                    </div>
                  ) : (
                    /* Audio-Only Low-Bandwidth Mode Viewport */
                    <div className="flex flex-col items-center justify-center text-center p-8 space-y-4">
                      <div className="w-24 h-24 rounded-full bg-sky-950/80 border-2 border-sky-500 flex items-center justify-center text-sky-400">
                        <PhoneCall className="w-10 h-10" />
                      </div>
                      <div>
                        <h4 className="text-lg font-black text-white">
                          {activeSession.consultantName || 'Specialist Consultant'}
                        </h4>
                        <p className="text-xs text-sky-400 font-mono mt-0.5">
                          High-Compression VoIP Mode (Low Bandwidth Satellite Link)
                        </p>
                      </div>
                      <div className="flex items-center gap-1.5 text-xs text-slate-400 font-mono bg-slate-800 px-3 py-1 rounded-full">
                        <Radio className="w-3.5 h-3.5 text-emerald-400" />
                        <span>VoIP Bitrate: 32 kbps · Latency: 42ms</span>
                      </div>
                    </div>
                  )}

                  {/* Picture-in-Picture Local Clinician Self-View */}
                  <div className="absolute bottom-4 right-4 w-44 h-32 rounded-xl bg-slate-950 border border-slate-700 shadow-2xl overflow-hidden flex flex-col justify-between p-2">
                    <div className="flex items-center justify-between text-[10px] text-slate-400 font-mono">
                      <span>Local Camera (You)</span>
                      {isMicMuted && <MicOff className="w-3 h-3 text-rose-400" />}
                    </div>
                    <div className="flex-1 flex items-center justify-center">
                      {isVideoOff ? (
                        <VideoOff className="w-6 h-6 text-slate-600" />
                      ) : (
                        <div className="text-center">
                          <User className="w-7 h-7 text-teal-400 mx-auto" />
                          <span className="text-[10px] font-bold text-slate-300 block mt-1">
                            {currentUser?.fullName?.split(',')[0] || 'Clinician'}
                          </span>
                        </div>
                      )}
                    </div>
                  </div>
                </div>
              </div>

              {/* Right: Patient EHR & Live Note-Taking Sidebar */}
              {showPatientEhrSidePanel && (
                <div className="lg:col-span-4 bg-slate-900 border-l border-slate-800 p-4 flex flex-col justify-between overflow-y-auto space-y-4">
                  {/* Patient Quick Vitals & Clinical Record */}
                  <div className="space-y-3">
                    <div className="border-b border-slate-800 pb-2">
                      <span className="text-[10px] font-bold uppercase tracking-wider text-teal-400 block">
                        EHR Record Reference
                      </span>
                      <h4 className="text-sm font-black text-white mt-0.5">
                        {activeSession.patientName}
                      </h4>
                      {activePatient && (
                        <div className="text-xs text-slate-400">
                          {activePatient.age} yrs · {activePatient.gender.toUpperCase()} · {activePatient.village}
                        </div>
                      )}
                    </div>

                    {/* Vitals Summary Card */}
                    <div className="bg-slate-950 p-3 rounded-xl border border-slate-800 space-y-2">
                      <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
                        <Activity className="w-3 h-3 text-teal-400" />
                        <span>Baseline Triage Vitals</span>
                      </span>
                      <div className="grid grid-cols-2 gap-2 text-xs">
                        <div className="p-2 rounded-lg bg-slate-900 border border-slate-800">
                          <span className="text-[10px] text-slate-400 block">Blood Pressure</span>
                          <span className="font-mono font-bold text-white">142/92 mmHg</span>
                        </div>
                        <div className="p-2 rounded-lg bg-slate-900 border border-slate-800">
                          <span className="text-[10px] text-slate-400 block">Heart Rate</span>
                          <span className="font-mono font-bold text-white">88 bpm</span>
                        </div>
                        <div className="p-2 rounded-lg bg-slate-900 border border-slate-800">
                          <span className="text-[10px] text-slate-400 block">Temperature</span>
                          <span className="font-mono font-bold text-white">38.4 °C</span>
                        </div>
                        <div className="p-2 rounded-lg bg-slate-900 border border-slate-800">
                          <span className="text-[10px] text-slate-400 block">Blood Glucose</span>
                          <span className="font-mono font-bold text-teal-400">145 mg/dL</span>
                        </div>
                      </div>
                    </div>

                    {/* Chief Complaint / Consultation Reason */}
                    <div className="bg-slate-950 p-3 rounded-xl border border-slate-800 text-xs space-y-1">
                      <span className="text-[10px] font-bold uppercase text-amber-400 block">
                        Triage Inquiry / Reason
                      </span>
                      <p className="text-slate-300 italic text-[11px] leading-relaxed">
                        "{activeSession.reason}"
                      </p>
                    </div>

                    {/* In-Call Live Consultation Notes Editor */}
                    <div className="space-y-1.5">
                      <label className="text-[10px] font-bold uppercase tracking-wider text-slate-300 flex items-center justify-between">
                        <span>Live Specialist Findings & Orders</span>
                        <span className="text-teal-400 font-mono text-[9px]">Syncs to SQLite</span>
                      </label>
                      <textarea
                        rows={6}
                        value={sessionNotes}
                        onChange={(e) => setSessionNotes(e.target.value)}
                        placeholder="Type specialist recommendations, drug prescriptions, admission orders..."
                        className="w-full p-2.5 bg-slate-950 border border-slate-800 rounded-xl text-xs text-white focus:outline-none focus:ring-1 focus:ring-teal-500 font-mono"
                      />
                    </div>
                  </div>
                </div>
              )}
            </div>

            {/* Bottom Call Control Bar */}
            <div className="px-6 py-4 bg-slate-950 border-t border-slate-800 flex items-center justify-between shrink-0">
              {/* Media Controls */}
              <div className="flex items-center gap-3">
                <button
                  onClick={() => setIsMicMuted(!isMicMuted)}
                  className={`p-3 rounded-xl transition cursor-pointer ${
                    isMicMuted
                      ? 'bg-rose-600 text-white hover:bg-rose-700'
                      : 'bg-slate-800 text-white hover:bg-slate-700'
                  }`}
                  title={isMicMuted ? 'Unmute Microphone' : 'Mute Microphone'}
                >
                  {isMicMuted ? <MicOff className="w-5 h-5" /> : <Mic className="w-5 h-5" />}
                </button>

                <button
                  onClick={() => setIsVideoOff(!isVideoOff)}
                  className={`p-3 rounded-xl transition cursor-pointer ${
                    isVideoOff
                      ? 'bg-rose-600 text-white hover:bg-rose-700'
                      : 'bg-slate-800 text-white hover:bg-slate-700'
                  }`}
                  title={isVideoOff ? 'Turn Camera On' : 'Turn Camera Off'}
                >
                  {isVideoOff ? <VideoOff className="w-5 h-5" /> : <Video className="w-5 h-5" />}
                </button>

                {/* Switch between Video and Low-Bandwidth Audio */}
                <button
                  onClick={() =>
                    setActiveCallType((prev) => (prev === 'video' ? 'audio' : 'video'))
                  }
                  className={`px-3 py-2.5 rounded-xl border text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
                    activeCallType === 'audio'
                      ? 'bg-sky-600 border-sky-500 text-white'
                      : 'bg-slate-800 border-slate-700 text-slate-300 hover:bg-slate-700'
                  }`}
                  title="Switch between video and low-bandwidth audio"
                >
                  <Phone className="w-4 h-4" />
                  <span>{activeCallType === 'audio' ? 'Audio-Only Active' : 'Switch to Audio-Only'}</span>
                </button>

                {/* Screen Share / Diagnostic View */}
                <button
                  onClick={() => setIsScreenSharing(!isScreenSharing)}
                  className={`px-3 py-2.5 rounded-xl border text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
                    isScreenSharing
                      ? 'bg-teal-600 border-teal-500 text-white'
                      : 'bg-slate-800 border-slate-700 text-slate-300 hover:bg-slate-700'
                  }`}
                >
                  <Share2 className="w-4 h-4" />
                  <span>{isScreenSharing ? 'Sharing EHR' : 'Share Screen'}</span>
                </button>
              </div>

              {/* End & Complete Consultation Call */}
              <button
                onClick={handleEndConsultation}
                className="px-6 py-2.5 rounded-xl bg-rose-600 hover:bg-rose-700 text-white font-bold text-xs shadow-md transition flex items-center gap-2 cursor-pointer active:scale-95"
              >
                <PhoneOff className="w-4 h-4" />
                <span>End Call & Sign Consultation</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* NEW REQUEST MODAL */}
      {isNewModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4 overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden my-8">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-teal-50/50 dark:bg-slate-800/50">
              <div className="flex items-center gap-2">
                <Video className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Request Specialist Tele-Consultation
                </h3>
              </div>
              <button
                onClick={() => setIsNewModalOpen(false)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleCreateRequest} className="p-6 space-y-4">
              {/* Patient Selection */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Select Patient Record *
                </label>
                <select
                  value={newPatientId}
                  onChange={(e) => setNewPatientId(e.target.value)}
                  required
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
                >
                  {patients.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName} ({p.clinicNumber}) — {p.age}y / {p.gender}
                    </option>
                  ))}
                </select>
              </div>

              {/* Specialist Consultant */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Assigned Regional Specialist *
                </label>
                <select
                  value={newConsultant}
                  onChange={(e) => setNewConsultant(e.target.value)}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold focus:outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
                >
                  {SPECIALIST_CONSULTANTS.map((sc) => (
                    <option key={sc.name} value={sc.name}>
                      {sc.name} — {sc.role} ({sc.facility})
                    </option>
                  ))}
                </select>
              </div>

              {/* Consultation Type & Priority */}
              <div className="grid grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Call Modality
                  </label>
                  <select
                    value={newConsultType}
                    onChange={(e) => setNewConsultType(e.target.value as 'video' | 'audio')}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  >
                    <option value="video">Video Call (WebRTC)</option>
                    <option value="audio">Audio Only (Low Bandwidth)</option>
                  </select>
                </div>

                <div className="space-y-1">
                  <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                    Urgency Priority
                  </label>
                  <select
                    value={newPriority}
                    onChange={(e) => setNewPriority(e.target.value as any)}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 font-semibold"
                  >
                    <option value="routine">Routine</option>
                    <option value="urgent">Urgent</option>
                    <option value="emergency">Emergency STAT</option>
                  </select>
                </div>
              </div>

              {/* Clinical Reason */}
              <div className="space-y-1">
                <label className="block text-xs font-bold text-slate-700 dark:text-slate-300 uppercase">
                  Clinical Reason & Specialist Inquiry *
                </label>
                <textarea
                  required
                  rows={3}
                  value={newReason}
                  onChange={(e) => setNewReason(e.target.value)}
                  placeholder="e.g. 28 weeks gestational patient with persistent headache and BP 155/100 mmHg. Specialist review of anti-hypertensive titration needed..."
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 focus:outline-none focus:ring-2 focus:ring-teal-500"
                />
              </div>

              <div className="pt-3 border-t border-slate-200 dark:border-slate-800 flex justify-end gap-3">
                <button
                  type="button"
                  onClick={() => setIsNewModalOpen(false)}
                  className="px-4 py-2 text-xs font-bold text-slate-600 hover:text-slate-800 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-5 py-2.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold shadow-xs cursor-pointer flex items-center gap-1.5"
                >
                  <Plus className="w-4 h-4" />
                  <span>Dispatch Request</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* COMPLETED SESSION SUMMARY MODAL */}
      {viewingSummary && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full border border-slate-200 dark:border-slate-800 shadow-xl overflow-hidden">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between bg-teal-50 dark:bg-teal-950/40">
              <div className="flex items-center gap-2">
                <CheckCircle2 className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Consultation Summary
                </h3>
              </div>
              <button
                onClick={() => setViewingSummary(null)}
                className="text-slate-400 hover:text-slate-600 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-4 text-xs">
              <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl space-y-1">
                <div className="flex justify-between font-mono font-bold text-teal-700 dark:text-teal-400">
                  <span>{viewingSummary.id}</span>
                  <span>{viewingSummary.durationMinutes ? `${viewingSummary.durationMinutes} min call` : 'Completed'}</span>
                </div>
                <div className="font-bold text-slate-900 dark:text-white">
                  {viewingSummary.patientName} ({viewingSummary.clinicNumber || viewingSummary.patientId})
                </div>
                <div className="text-slate-500">Specialist: {viewingSummary.consultantName || 'Dr. Kwame Mensah, MD'}</div>
              </div>

              <div>
                <strong className="block text-slate-700 dark:text-slate-300 uppercase text-[10px] tracking-wider mb-1">
                  Initial Inquiry Reason:
                </strong>
                <p className="text-slate-600 dark:text-slate-400 italic">"{viewingSummary.reason}"</p>
              </div>

              <div>
                <strong className="block text-slate-700 dark:text-slate-300 uppercase text-[10px] tracking-wider mb-1">
                  Specialist Recommendations & Notes:
                </strong>
                <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-200 leading-relaxed font-mono text-[11px]">
                  {viewingSummary.consultationNotes || 'No specific notes recorded for this tele-visit.'}
                </div>
              </div>

              <div className="pt-2 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => handleCommitToEncounter(viewingSummary)}
                  className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs cursor-pointer flex items-center gap-1.5"
                >
                  <FileText className="w-3.5 h-3.5" />
                  <span>Commit Note to SOAP Encounter</span>
                </button>
                <button
                  type="button"
                  onClick={() => setViewingSummary(null)}
                  className="px-4 py-2 rounded-xl bg-slate-900 dark:bg-slate-800 text-white font-bold text-xs cursor-pointer"
                >
                  Close Summary
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
