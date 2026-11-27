/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria patient directory: the patient list with search, filters, registration and bulk follow-up.
 * Opes Health Systems
 */

import React, { useState, useMemo, useId } from 'react';
import { Users, X, CalendarPlus, History, UserPlus, AlertTriangle, Clock, Printer, ScanLine } from 'lucide-react';
import {
  Language,
  Patient,
  ClinicalEncounter,
  FollowUpRecord,
  AgeBracket,
} from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';
import { CameraBarcodeScannerModal } from './CameraBarcodeScannerModal.tsx';
import { PatientHistoryPdfModal } from './PatientHistoryPdfModal.tsx';
import { PatientOverview } from './PatientOverview.tsx';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { useOutpatientApi, useFollowUpSource, toUiEncounter } from '../api/outpatientDataSource';
import { collectAll, toProblemInfo } from '../api/apiCommon';
import { useStaffDirectory, staffNames } from '../api/schedulingApi';
import { useAuth } from '../context/AuthContext.tsx';
import { useUnsavedChanges, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, todayIso } from '../hooks';
import { ClinicNumberSettings } from './ClinicNumberSettings.tsx';
import { PatientDuplicatesPanel } from './PatientDuplicatesPanel.tsx';
import { useDebouncedValue, usePagination, Pagination, SearchInput } from './ui/list.tsx';
import { PageHeader, Button, Badge, Table, EmptyState } from './ui/index.tsx';
import { Page, Panel, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Dialog, DialogActions, Field } from './ui/dialog.tsx';

interface PatientDirectoryProps {
  language: Language;
  onSelectPatientForConsult: (patientId: string) => void;
  onOpenEncounterSlip: (encounter: ClinicalEncounter) => void;
  onDataMutated: () => void;
  onNavigateToTemplates?: (patientId: string) => void;
}

export const PatientDirectory: React.FC<PatientDirectoryProps> = ({
  language,
  onSelectPatientForConsult,
  onOpenEncounterSlip,
  onDataMutated,
  onNavigateToTemplates,
}) => {
  const t = translations[language];
  /** Screen copy: English, with French when the interface is in French. */
  const L = (en: string, fr: string) => (language === 'fr' ? fr : en);

  // DataSource switch: offline engine unless api.patient_access is ON for the tenant (default OFF).
  const dataSource = usePatientDirectorySource();
  const outpatientApi = useOutpatientApi();
  const patients = dataSource.patients ?? offlineDb.getPatients();
  // Server mode (api.outpatient_clinical ON): follow-ups and encounters come from the server only, never the device copy.
  // Encounters are read per patient (GET /encounters?patientId=) when a patient's history is opened.
  const followUpSource = useFollowUpSource();
  const encounters = outpatientApi ? [] : offlineDb.getEncounters();
  const followups: FollowUpRecord[] = outpatientApi ? followUpSource.followUps ?? [] : offlineDb.getFollowUps();
  const [serverEncounters, setServerEncounters] = useState<{ patientId: string; items: ClinicalEncounter[] | null; error: string | null } | null>(null);
  const loadServerEncounters = React.useCallback((patientId: string) => {
    if (!outpatientApi) return;
    setServerEncounters({ patientId, items: null, error: null });
    collectAll((cursor) => outpatientApi.listPatientEncounters({ patientId, cursor, limit: 100 })).then(
      (list) => setServerEncounters((cur) => (cur?.patientId === patientId ? { patientId, items: list.map(toUiEncounter), error: null } : cur)),
      (e) => setServerEncounters((cur) => (cur?.patientId === patientId ? { patientId, items: [], error: toProblemInfo(e).message } : cur)),
    );
  }, [outpatientApi]);
  /** Encounters of one patient: the server list in server mode (empty until loaded), else the device copy. */
  const encountersOf = (patientId: string): ClinicalEncounter[] =>
    outpatientApi ? (serverEncounters?.patientId === patientId ? serverEncounters.items ?? [] : []) : encounters.filter((e) => e.patientId === patientId);
  // The signed-in user (never a fixed name) and the colleagues the server lists (api.workforce).
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const signedInName = auth?.currentUser?.fullName ?? '';
  const isAdmin = !!auth && (auth.roles ?? [auth.role]).includes('admin');
  const staffDir = useStaffDirectory();
  const assignableStaff = staffNames(signedInName, staffDir);
  const preconsultQueue = offlineDb.getPreconsultQueue();

  // Search & Filter state
  const [searchQuery, setSearchQuery] = useState('');
  // Filtering uses the debounced copy so results update as the person types.
  const debouncedSearch = useDebouncedValue(searchQuery);
  const [selectedVillage, setSelectedVillage] = useState<string>('all');
  const [selectedGender, setSelectedGender] = useState<string>('all');
  const [selectedCondition, setSelectedCondition] = useState<string>('all');
  const [sortBy, setSortBy] = useState<'name' | 'clinicNumber' | 'age' | 'recent'>('name');
  const [alertsFilter, setAlertsFilter] = useState<'all' | 'flagged' | 'vitals' | 'overdue'>('all');
  const [selectedAgeBracket, setSelectedAgeBracket] = useState<AgeBracket>('all');

  // Modals state
  const [qrModalPatient, setQrModalPatient] = useState<Patient | null>(null);
  const [historyModalPatient, setHistoryModalPatient] = useState<Patient | null>(null);
  const [pdfModalPatient, setPdfModalPatient] = useState<Patient | null>(null);
  const [selectedOverviewPatient, setSelectedOverviewPatient] = useState<Patient | null>(null);
  const [scheduleFollowUpPatient, setScheduleFollowUpPatient] = useState<Patient | null>(null);
  const [showNewPatientModal, setShowNewPatientModal] = useState(false);
  const [showCameraScanner, setShowCameraScanner] = useState(false);
  const [scannedHighlightedId, setScannedHighlightedId] = useState<string | null>(null);
  // Row detail: the patient whose secondary actions ("More") are open.
  const [actionsPatient, setActionsPatient] = useState<Patient | null>(null);

  // New Patient Form state
  const [newName, setNewName] = useState('');
  const [newAge, setNewAge] = useState<number>(30);
  const [newGender, setNewGender] = useState<'male' | 'female' | 'other'>('female');
  const [newPhone, setNewPhone] = useState('+1 555-');
  const [newVillage, setNewVillage] = useState('Highland Valley');
  const [newEmergencyContact, setNewEmergencyContact] = useState('');
  const [newAllergies, setNewAllergies] = useState('');
  const [newConditions, setNewConditions] = useState('');

  // Follow-Up modal form state
  const [followUpDate, setFollowUpDate] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 7);
    return d.toISOString().split('T')[0];
  });
  const [followUpReason, setFollowUpReason] = useState('');
  const [followUpStaff, setFollowUpStaff] = useState(signedInName);
  const [followUpBusy, setFollowUpBusy] = useState(false);
  const [followUpError, setFollowUpError] = useState<string | null>(null);

  // Notification state
  const [notification, setNotification] = useState<string | null>(null);
  const [apiWriteError, setApiWriteError] = useState<string | null>(null);
  const REG_DEFAULTS = { newName: '', newAge: 30, newGender: 'female', newPhone: '+1 555-', newVillage: 'Highland Valley', newEmergencyContact: '', newAllergies: '', newConditions: '' };
  const regDirty = showNewPatientModal && JSON.stringify({ newName, newAge, newGender, newPhone, newVillage, newEmergencyContact, newAllergies, newConditions }) !== JSON.stringify(REG_DEFAULTS);
  const regGuard = useUnsavedChanges(regDirty, { language });
  const regSubmit = useSubmitGuard();
  const regFe = useFieldErrors();
  const resetRegistration = () => {
    setNewName(''); setNewAge(30); setNewGender('female'); setNewPhone('+1 555-'); setNewVillage('Highland Valley');
    setNewEmergencyContact(''); setNewAllergies(''); setNewConditions(''); regFe.clearAll(); regSubmit.reset();
  };
  const closeRegistration = () => { if (regGuard.confirmDiscard()) { resetRegistration(); setApiWriteError(null); setShowNewPatientModal(false); } };

  const handlePatientDetectedFromBarcode = (patient: Patient) => {
    setSearchQuery(patient.clinicNumber);
    setSelectedVillage('all');
    setSelectedCondition('all');
    setSelectedGender('all');
    setScannedHighlightedId(patient.id);
    setNotification(L(`Card scanned: ${patient.fullName} (${patient.clinicNumber})`, `Carte scannée : ${patient.fullName} (${patient.clinicNumber})`));
    setTimeout(() => {
      setScannedHighlightedId(null);
    }, 8000);
  };

  // Bulk Multi-Select & Bulk Actions state
  const [selectedPatientIds, setSelectedPatientIds] = useState<Set<string>>(new Set());
  const [showBulkFollowUpModal, setShowBulkFollowUpModal] = useState(false);
  const [showBulkDeleteModal, setShowBulkDeleteModal] = useState(false);

  // Bulk Follow-Up Form state
  const [bulkGroupName, setBulkGroupName] = useState('Outreach Health Campaign');
  const [bulkFollowUpDate, setBulkFollowUpDate] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 7);
    return d.toISOString().split('T')[0];
  });
  const [bulkFollowUpReason, setBulkFollowUpReason] = useState(
    'Post-outreach clinical re-evaluation, medication adherence check, and vitals surveillance'
  );
  const [bulkFollowUpStaff, setBulkFollowUpStaff] = useState(signedInName);
  const [bulkFollowUpNote, setBulkFollowUpNote] = useState('');

  const selectedCount = selectedPatientIds.size;
  const selectedPatientsList = useMemo(() => {
    return patients.filter((p) => selectedPatientIds.has(p.id));
  }, [patients, selectedPatientIds]);

  const handleToggleSelectPatient = (id: string, e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    setSelectedPatientIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  };

  const handleClearSelection = () => {
    setSelectedPatientIds(new Set());
  };

  const handleExecuteBulkDelete = () => {
    if (dataSource.mode === 'api') {
      // Patients live on the server now; removal is replaced by archiving (not in this slice). Never touch the offline copy.
      setShowBulkDeleteModal(false);
      setApiWriteError(L('Deleting patients is not available. Records are archived with a reason instead.', "La suppression de patients n'est pas disponible. Les dossiers sont archivés avec un motif."));
      return;
    }
    const ids = Array.from(selectedPatientIds);
    const res = offlineDb.deletePatients(ids);
    setSelectedPatientIds(new Set());
    setShowBulkDeleteModal(false);
    onDataMutated();
    setNotification(L(`${res.deletedCount} patient records deleted.`, `${res.deletedCount} dossiers patients supprimés.`));
    setTimeout(() => {
      setNotification(null);
    }, 4500);
  };

  const handleExecuteBulkFollowUp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bulkFollowUpStaff.trim()) {
      setShowBulkFollowUpModal(false);
      setApiWriteError(L('Choose who the follow-up is assigned to.', 'Choisissez la personne responsable du suivi.'));
      return;
    }
    if (outpatientApi) {
      // api.outpatient_clinical ON: the campaign is created by the server; an error is shown and nothing is written offline.
      // (The bulk endpoint takes no Idempotency-Key: check the follow-up list before submitting again after an error.)
      try {
        const res = await outpatientApi.bulkAssignFollowUps({
          patientIds: Array.from(selectedPatientIds),
          dueDate: bulkFollowUpDate,
          reason: bulkFollowUpReason.trim(),
          assignedStaff: bulkFollowUpStaff,
          groupName: bulkGroupName.trim() || null,
          note: bulkFollowUpNote.trim() || null,
        });
        setSelectedPatientIds(new Set());
        setShowBulkFollowUpModal(false);
        onDataMutated();
        setNotification(`Bulk assignment complete: ${res.items.length} follow-ups created (Due: ${bulkFollowUpDate}).`);
        setTimeout(() => setNotification(null), 4500);
      } catch (err) {
        setShowBulkFollowUpModal(false);
        setApiWriteError(`${L('Follow-up campaign was not saved', "La campagne de suivi n'a pas été enregistrée")}: ${toProblemInfo(err).message}`);
      }
      return;
    }
    if (dataSource.mode === 'api') {
      setShowBulkFollowUpModal(false);
      setApiWriteError(L('Group follow-ups are not available yet. Nothing was saved.', "Les suivis de groupe ne sont pas encore disponibles. Rien n'a été enregistré."));
      return;
    }
    const ids = Array.from(selectedPatientIds);
    const res = offlineDb.bulkAssignFollowUp(ids, {
      dueDate: bulkFollowUpDate,
      reason: bulkFollowUpReason.trim(),
      assignedStaff: bulkFollowUpStaff,
      groupName: bulkGroupName.trim() || undefined,
      note: bulkFollowUpNote.trim() || undefined,
    });
    setSelectedPatientIds(new Set());
    setShowBulkFollowUpModal(false);
    onDataMutated();
    setNotification(
      `Bulk assignment complete: Assigned ${res.createdCount} patients to follow-up cohort "${
        bulkGroupName.trim() || 'Outreach Campaign'
      }" (Due: ${bulkFollowUpDate}).`
    );
    setTimeout(() => {
      setNotification(null);
    }, 4500);
  };

  const applyCampaignPreset = (name: string, reason: string, daysAhead: number = 7) => {
    setBulkGroupName(name);
    setBulkFollowUpReason(reason);
    const d = new Date();
    d.setDate(d.getDate() + daysAhead);
    setBulkFollowUpDate(d.toISOString().split('T')[0]);
  };

  // Unique villages for filter
  const uniqueVillages = useMemo(() => {
    const villages = new Set<string>();
    patients.forEach((p) => {
      if (p.village) villages.add(p.village);
    });
    return Array.from(villages).sort();
  }, [patients]);

  // Unique chronic conditions for filter
  const uniqueConditions = useMemo(() => {
    const conds = new Set<string>();
    patients.forEach((p) => {
      p.chronicConditions?.forEach((c) => conds.add(c));
    });
    return Array.from(conds).sort();
  }, [patients]);

  // Clinical Risk & Overdue Alert Detection Engine
  const getPatientClinicalAlerts = useMemo(() => {
    return (patient: Patient) => {
      const alerts: Array<{
        id: string;
        category: 'vitals-severe-htn' | 'vitals-fever' | 'vitals-tachycardia' | 'vitals-spo2' | 'vitals-glucose' | 'followup-overdue' | 'followup-due-today';
        type: 'vitals' | 'followup';
        title: string;
        detail: string;
        severity: 'critical' | 'warning';


      }> = [];
      const todayStr = todayIso();

      // 1. Vitals check (from the active triage queue or the latest recorded vitals)
      const queuedPreconsult = preconsultQueue.find((q) => q.patientId === patient.id);
      const vitalsRecord = queuedPreconsult?.vitals;
      const historical = offlineDb.getPatientHistoricalVitals(patient.id);
      const latestHistorical = historical && historical.length > 0 ? historical[historical.length - 1] : undefined;
      const currentVitals = vitalsRecord || latestHistorical;

      if (currentVitals) {
        // Severe HTN: SBP >= 160 or DBP >= 100
        if (
          (currentVitals.systolicBp && currentVitals.systolicBp >= 160) ||
          (currentVitals.diastolicBp && currentVitals.diastolicBp >= 100)
        ) {
          alerts.push({
            id: `alt-htn-${patient.id}`,
            category: 'vitals-severe-htn',
            type: 'vitals',
            title: t.alertSevereHtn,
            detail: `${currentVitals.systolicBp}/${currentVitals.diastolicBp} mmHg`,
            severity: 'critical',


          });
        } else if (
          (currentVitals.systolicBp && currentVitals.systolicBp >= 140) ||
          (currentVitals.diastolicBp && currentVitals.diastolicBp >= 90)
        ) {
          alerts.push({
            id: `alt-htn-mod-${patient.id}`,
            category: 'vitals-severe-htn',
            type: 'vitals',
            title: L('Elevated BP', 'TA élevée'),
            detail: `${currentVitals.systolicBp}/${currentVitals.diastolicBp} mmHg`,
            severity: 'warning',


          });
        }

        // High Fever: Temp >= 38.5°C
        if (currentVitals.temperatureC && currentVitals.temperatureC >= 38.5) {
          alerts.push({
            id: `alt-fever-${patient.id}`,
            category: 'vitals-fever',
            type: 'vitals',
            title: t.alertHighFever,
            detail: `${currentVitals.temperatureC}°C`,
            severity: 'critical',


          });
        }

        // Tachycardia: HR >= 120 bpm
        if (currentVitals.heartRate && currentVitals.heartRate >= 120) {
          alerts.push({
            id: `alt-hr-${patient.id}`,
            category: 'vitals-tachycardia',
            type: 'vitals',
            title: t.alertTachycardia,
            detail: `${currentVitals.heartRate} bpm`,
            severity: 'critical',


          });
        }

        // Hypoxia: SpO2 < 94%
        if (currentVitals.spO2Percent && currentVitals.spO2Percent < 94) {
          alerts.push({
            id: `alt-spo2-${patient.id}`,
            category: 'vitals-spo2',
            type: 'vitals',
            title: t.alertHypoxia,
            detail: `${currentVitals.spO2Percent}%`,
            severity: 'critical',


          });
        }

        // Hyperglycemia: Glucose >= 200 mg/dL
        if (currentVitals.bloodGlucoseMgDl && currentVitals.bloodGlucoseMgDl >= 200) {
          alerts.push({
            id: `alt-glucose-${patient.id}`,
            category: 'vitals-glucose',
            type: 'vitals',
            title: t.alertHighGlucose,
            detail: `${currentVitals.bloodGlucoseMgDl} mg/dL`,
            severity: 'warning',


          });
        }
      }

      // 2. Overdue Follow-up Checks
      const patientFollowUps = followups.filter((f) => f.patientId === patient.id && f.status === 'pending');
      for (const fu of patientFollowUps) {
        if (fu.dueDate < todayStr) {
          const ms = new Date(todayStr).getTime() - new Date(fu.dueDate).getTime();
          const days = Math.max(1, Math.round(ms / (1000 * 60 * 60 * 24)));
          alerts.push({
            id: `alt-fu-od-${fu.id}`,
            category: 'followup-overdue',
            type: 'followup',
            title: t.alertOverdue,
            detail: t.alertOverdueBadge.replace('{days}', String(days)),
            severity: 'critical',


          });
        } else if (fu.dueDate === todayStr) {
          alerts.push({
            id: `alt-fu-td-${fu.id}`,
            category: 'followup-due-today',
            type: 'followup',
            title: t.alertDueToday,
            detail: L('Due today', "Aujourd'hui"),
            severity: 'warning',


          });
        }
      }

      return alerts;
    };
  }, [preconsultQueue, followups, t]);

  // Overall Alert Summary Statistics
  const alertStats = useMemo(() => {
    let totalPatientsWithAlerts = 0;
    let criticalVitalsCount = 0;
    let overdueCount = 0;

    patients.forEach((p) => {
      const pAlerts = getPatientClinicalAlerts(p);
      if (pAlerts.length > 0) totalPatientsWithAlerts++;
      if (pAlerts.some((a) => a.type === 'vitals')) criticalVitalsCount++;
      if (pAlerts.some((a) => a.type === 'followup')) overdueCount++;
    });

    return { totalPatientsWithAlerts, criticalVitalsCount, overdueCount };
  }, [patients, getPatientClinicalAlerts]);

  // Age bracket counts
  const ageBracketStats = useMemo(() => {
    return offlineDb.getAgeBracketStats();
  }, [patients]);

  // Filtered & sorted patients
  const filteredPatients = useMemo(() => {
    let result = patients.filter((p) => {
      // Query filter
      if (debouncedSearch.trim()) {
        const q = debouncedSearch.toLowerCase().trim();
        const matchesName = p.fullName.toLowerCase().includes(q);
        const matchesNumber = p.clinicNumber.toLowerCase().includes(q);
        const matchesIns = p.nationalHealthId ? p.nationalHealthId.toLowerCase().includes(q) : false;
        const matchesId = p.id.toLowerCase().includes(q);
        const matchesPhone = p.phone.toLowerCase().includes(q);
        const matchesVillage = p.village.toLowerCase().includes(q);
        const matchesDistrict = p.healthDistrict ? p.healthDistrict.toLowerCase().includes(q) : false;
        if (!matchesName && !matchesNumber && !matchesIns && !matchesId && !matchesPhone && !matchesVillage && !matchesDistrict) {
          return false;
        }
      }

      // Age Bracket filter (Pediatric: <15, Adult: 15-64, Geriatric: >=65)
      if (selectedAgeBracket === 'pediatric' && p.age >= 15) return false;
      if (selectedAgeBracket === 'adult' && (p.age < 15 || p.age >= 65)) return false;
      if (selectedAgeBracket === 'geriatric' && p.age < 65) return false;

      // Village filter
      if (selectedVillage !== 'all' && p.village !== selectedVillage) {
        return false;
      }

      // Gender filter
      if (selectedGender !== 'all' && p.gender !== selectedGender) {
        return false;
      }

      // Condition filter
      if (selectedCondition !== 'all') {
        if (!p.chronicConditions || !p.chronicConditions.includes(selectedCondition)) {
          return false;
        }
      }

      // Alerts Filter
      if (alertsFilter !== 'all') {
        const pAlerts = getPatientClinicalAlerts(p);
        if (alertsFilter === 'flagged' && pAlerts.length === 0) return false;
        if (alertsFilter === 'vitals' && !pAlerts.some((a) => a.type === 'vitals')) return false;
        if (alertsFilter === 'overdue' && !pAlerts.some((a) => a.type === 'followup')) return false;
      }

      return true;
    });

    // Sorting
    return result.sort((a, b) => {
      if (sortBy === 'name') return a.fullName.localeCompare(b.fullName);
      if (sortBy === 'clinicNumber') return a.clinicNumber.localeCompare(b.clinicNumber);
      if (sortBy === 'age') return a.age - b.age;
      if (sortBy === 'recent') return new Date(b.registeredAt).getTime() - new Date(a.registeredAt).getTime();
      return 0;
    });
  }, [patients, debouncedSearch, selectedVillage, selectedGender, selectedCondition, sortBy, alertsFilter, selectedAgeBracket, getPatientClinicalAlerts]);

  // One page of the directory at a time; any search / filter / sort change returns to page 1.
  const patientsPg = usePagination(filteredPatients, {
    pageSize: 20,
    resetKey: [debouncedSearch, selectedVillage, selectedGender, selectedCondition, sortBy, alertsFilter, selectedAgeBracket].join('|'),
  });

  // Encounter history modal: search + pagination over the open patient's encounters.
  const [historySearch, setHistorySearch] = useState('');
  const debouncedHistorySearch = useDebouncedValue(historySearch);
  const historyPatientId = historyModalPatient?.id ?? null;
  const historyEncounters = historyPatientId ? encountersOf(historyPatientId) : [];
  const historyQ = debouncedHistorySearch.toLowerCase().trim();
  const filteredHistoryEncounters = historyQ
    ? historyEncounters.filter((e) =>
        [e.primaryDiagnosis, e.secondaryDiagnosis, e.date, e.clinicianName, e.chiefComplaint]
          .some((v) => (v ? String(v).toLowerCase().includes(historyQ) : false)))
    : historyEncounters;
  const historyPg = usePagination(filteredHistoryEncounters, {
    pageSize: 10,
    resetKey: `${historyPatientId}|${debouncedHistorySearch}`,
  });
  React.useEffect(() => { setHistorySearch(''); }, [historyPatientId]);
  // Server mode: read the open patient's encounters (history or printable summary) from the server.
  const chartPatientId = historyPatientId ?? pdfModalPatient?.id ?? null;
  React.useEffect(() => { if (chartPatientId) loadServerEncounters(chartPatientId); }, [chartPatientId, loadServerEncounters]);

  // Bulk modals: the selected cohort, one page at a time (the action still applies to every selected patient).
  const selectedPg = usePagination(selectedPatientsList, {
    pageSize: 10,
    resetKey: `${showBulkFollowUpModal}|${showBulkDeleteModal}`,
  });


  const allFilteredSelected =
    filteredPatients.length > 0 && filteredPatients.every((p) => selectedPatientIds.has(p.id));
  const someFilteredSelected =
    filteredPatients.some((p) => selectedPatientIds.has(p.id)) && !allFilteredSelected;

  const handleToggleSelectAll = () => {
    if (allFilteredSelected) {
      setSelectedPatientIds((prev) => {
        const next = new Set(prev);
        filteredPatients.forEach((p) => next.delete(p.id));
        return next;
      });
    } else {
      setSelectedPatientIds((prev) => {
        const next = new Set(prev);
        filteredPatients.forEach((p) => next.add(p.id));
        return next;
      });
    }
  };

  const handleRegisterNewPatient = (e: React.FormEvent) => {
    e.preventDefault();
    if (regSubmit.busy) return;
    const age = Number(newAge);
    if (!regFe.validate({
      newName: newName.trim() ? null : requiredMsg(language),
      newAge: Number.isInteger(age) && age >= 0 && age <= 125 ? null : (language === 'fr' ? 'Âge entre 0 et 125 ans.' : 'Age must be 0 to 125 years.'),
      newVillage: newVillage.trim() ? null : requiredMsg(language),
    })) return;

    if (dataSource.mode === 'api') {
      // API mode: the server assigns the clinic number. A failure is shown and NEVER falls back to the offline engine.
      setApiWriteError(null);
      const form = {
          fullName: newName.trim(),
          age: Number(newAge) || 30,
          gender: newGender,
          phone: newPhone.trim(),
          village: newVillage.trim(),
          emergencyContact: newEmergencyContact.trim() || undefined,
          knownAllergies: newAllergies.split(',').map((s) => s.trim()).filter(Boolean),
          chronicConditions: newConditions.split(',').map((s) => s.trim()).filter(Boolean),
      };
      regSubmit.run(form, () => dataSource.register(form))
        .then((created) => {
          if (!created) return;
          setShowNewPatientModal(false);
          resetRegistration();
          setNotification(`Patient registered: ${created.fullName} (${created.clinicNumber})`);
          setTimeout(() => setNotification(null), 3500);
        })
        .catch((err) => setApiWriteError(toProblemInfo(err).message));
      return;
    }

    const allergiesArr = newAllergies
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    const conditionsArr = newConditions
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    const created = offlineDb.createPatient({
      fullName: newName.trim(),
      age: Number(newAge) || 30,
      gender: newGender,
      phone: newPhone.trim(),
      village: newVillage.trim(),
      emergencyContact: newEmergencyContact.trim() || undefined,
      knownAllergies: allergiesArr,
      chronicConditions: conditionsArr,
    });

    onDataMutated();
    setShowNewPatientModal(false);
    resetRegistration();
    setNotification(`Patient registered: ${created.fullName} (${created.clinicNumber})`);

    setTimeout(() => {
      setNotification(null);
    }, 3500);
  };

  const handleCreateFollowUp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!scheduleFollowUpPatient || followUpBusy) return;
    const patient = scheduleFollowUpPatient;
    const reason = followUpReason.trim();
    const staff = followUpStaff.trim();
    setFollowUpError(null);
    if (!reason || !followUpDate) { setFollowUpError(L('Due date and reason are required.', 'La date prévue et le motif sont requis.')); return; }
    if (!staff) { setFollowUpError(L('Choose who the follow-up is assigned to.', 'Choisissez la personne responsable du suivi.')); return; }

    if (outpatientApi) {
      // Server mode: the server creates the follow-up (POST /follow-ups/bulk with one patient); no encounter id is invented.
      setFollowUpBusy(true);
      try {
        const res = await outpatientApi.bulkAssignFollowUps({ patientIds: [patient.id], dueDate: followUpDate, reason, assignedStaff: staff, groupName: null, note: null });
        if (res.items.length === 0) { setFollowUpError(L('The server did not create the follow-up (patient not found in your facility).', "Le serveur n'a pas créé le suivi (patient introuvable dans votre établissement).")); return; }
      } catch (err) {
        setFollowUpError(`${L('Follow-up was not saved', "Le suivi n'a pas été enregistré")}: ${toProblemInfo(err).message}`);
        return;
      } finally {
        setFollowUpBusy(false);
      }
      followUpSource.reload();
    } else if (dataSource.mode === 'api') {
      setFollowUpError(L('Follow-ups are not enabled on the server for your clinic. Nothing was saved.', "Les suivis ne sont pas activés sur le serveur pour votre clinique. Rien n'a été enregistré."));
      return;
    } else {
      // Device mode: a stand-alone follow-up (not linked to a visit, so encounterId stays empty).
      const newFollowUp: FollowUpRecord = {
        id: `fu-${Date.now()}`,
        patientId: patient.id,
        patientName: patient.fullName,
        patientPhone: patient.phone,
        encounterId: '',
        dueDate: followUpDate,
        reason,
        assignedStaff: staff,
        status: 'pending',
        contactNotes: [`Scheduled from Patient Directory on ${todayIso()}`],
      };
      offlineDb.getFollowUps().unshift(newFollowUp);
      offlineDb.logChange(
        'follow_up_records',
        newFollowUp.id,
        'INSERT',
        `Follow-up booked for ${newFollowUp.patientName} (Due: ${newFollowUp.dueDate})`,
        newFollowUp,
        `INSERT INTO follow_up_records (id, patient_id, encounter_id, due_date, reason, assigned_staff, status, contact_notes) VALUES (?, ?, NULL, ?, ?, ?, 'pending', ?);`
      );
    }

    onDataMutated();
    setScheduleFollowUpPatient(null);
    setFollowUpReason('');
    setNotification(L(`Follow-up scheduled for ${patient.fullName} on ${followUpDate}`, `Suivi programmé pour ${patient.fullName} le ${followUpDate}`));

    setTimeout(() => {
      setNotification(null);
    }, 3500);
  };

  if (selectedOverviewPatient) {
    return (
      <PatientOverview
        patient={selectedOverviewPatient}
        language={language}
        onClose={() => setSelectedOverviewPatient(null)}
        onSelectEncounter={(encounter) => {
           // We could potentially open the encounter slip here if we wanted
           onOpenEncounterSlip(encounter);
        }}
      />
    );
  }

  const filtersActive =
    !!searchQuery || selectedVillage !== 'all' || selectedCondition !== 'all' || selectedGender !== 'all' ||
    alertsFilter !== 'all' || selectedAgeBracket !== 'all';
  const clearFilters = () => {
    setSearchQuery('');
    setSelectedVillage('all');
    setSelectedCondition('all');
    setSelectedGender('all');
    setAlertsFilter('all');
    setSelectedAgeBracket('all');
  };
  const genderLabel = (g: string) =>
    g === 'female' ? L('Female', 'Femme') : g === 'male' ? L('Male', 'Homme') : L('Other', 'Autre');
  const pendingFollowUpCount = followups.filter((f) => f.status === 'pending').length;
  const scannedPatient = scannedHighlightedId ? patients.find((pt) => pt.id === scannedHighlightedId) : undefined;
  const closeLabel = L('Close', 'Fermer');
  const cancelLabel = L('Cancel', 'Annuler');
  const staffOptions = (
    <>
      <option value="">{L('Choose…', 'Choisir…')}</option>
      {assignableStaff.map((n) => <option key={n} value={n}>{n}</option>)}
    </>
  );
  /** Runs one of the secondary row actions from the "More" dialog. */
  const runRowAction = (action: (p: Patient) => void) => {
    const p = actionsPatient;
    setActionsPatient(null);
    if (p) action(p);
  };

  return (
    <Page>
      {/* D220: api.patient_access ON only (renders nothing when OFF) */}
      <PatientDuplicatesPanel language={language} />

      <PageHeader
        title={L('Patient directory', 'Répertoire des patients')}
        actions={
          <>
            <Button tone="plain" onClick={() => setShowCameraScanner(true)}>
              <ScanLine className="w-4 h-4" aria-hidden="true" />
              {L('Scan card', 'Scanner la carte')}
            </Button>
            <Button onClick={() => { setApiWriteError(null); setShowNewPatientModal(true); }}>
              <UserPlus className="w-4 h-4" aria-hidden="true" />
              {L('Register patient', 'Enregistrer un patient')}
            </Button>
          </>
        }
      />

      {notification && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 text-emerald-800 px-4 py-3 text-sm">
          {notification}
        </div>
      )}

      {apiWriteError && !showNewPatientModal && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 text-red-800 px-4 py-3 text-sm flex flex-wrap items-center justify-between gap-3">
          <span className="min-w-0">{apiWriteError}</span>
          <Button tone="plain" size="sm" onClick={() => setApiWriteError(null)}>{L('Dismiss', 'Fermer')}</Button>
        </div>
      )}
      {dataSource.mode === 'api' && dataSource.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 text-amber-800 px-4 py-3 text-sm">
          {L(
            `Could not load patients from the server (${dataSource.loadError}). Showing the copy saved on this device.`,
            `Impossible de charger les patients depuis le serveur (${dataSource.loadError}). Affichage de la copie enregistrée sur cet appareil.`,
          )}
        </div>
      )}
      {outpatientApi && followUpSource.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 text-amber-800 px-4 py-3 text-sm">
          {L(
            `Could not load follow-ups from the server (${followUpSource.loadError}). Follow-up alerts are not shown.`,
            `Impossible de charger les suivis depuis le serveur (${followUpSource.loadError}). Les alertes de suivi ne sont pas affichées.`,
          )}
        </div>
      )}
      {dataSource.mode === 'api' && dataSource.api && isAdmin && (
        <ClinicNumberSettings api={dataSource.api} />
      )}

      <StatGrid>
        <StatTile label={L('Registered patients', 'Patients enregistrés')} value={patients.length} icon={Users} />
        {!outpatientApi && <StatTile label={L('Visits recorded', 'Visites enregistrées')} value={encounters.length} icon={History} />}
        <StatTile
          label={L('Waiting in triage', 'En attente au triage')}
          value={preconsultQueue.length}
          icon={Clock}
          tone={preconsultQueue.length > 0 ? 'warn' : 'neutral'}
        />
        <StatTile label={L('Follow-ups pending', 'Suivis en attente')} value={pendingFollowUpCount} icon={CalendarPlus} />
        <StatTile
          label={L('Patients with alerts', 'Patients avec alertes')}
          value={alertStats.totalPatientsWithAlerts}
          hint={L(
            `${alertStats.criticalVitalsCount} vitals · ${alertStats.overdueCount} follow-up`,
            `${alertStats.criticalVitalsCount} constantes · ${alertStats.overdueCount} suivi`,
          )}
          icon={AlertTriangle}
          tone={alertStats.totalPatientsWithAlerts > 0 ? 'danger' : 'neutral'}
          onClick={() => setAlertsFilter(alertsFilter === 'flagged' ? 'all' : 'flagged')}
        />
      </StatGrid>

      <Panel>
        <Toolbar>
          <SearchInput
            value={searchQuery}
            onChange={setSearchQuery}
            label={L('Search patients', 'Rechercher un patient')}
            placeholder={L('Name, clinic number, phone or village', 'Nom, n° de dossier, téléphone ou village')}
          />
          <Button
            tone="ghost"
            onClick={() => setShowCameraScanner(true)}
            aria-label={L('Scan a patient card into the search', 'Scanner une carte patient dans la recherche')}
            title={L('Scan card', 'Scanner la carte')}
          >
            <ScanLine className="w-4 h-4" aria-hidden="true" />
          </Button>
          <select
            value={alertsFilter}
            onChange={(e) => setAlertsFilter(e.target.value as typeof alertsFilter)}
            aria-label={L('Alerts', 'Alertes')}
            className={selectCls}
          >
            <option value="all">{L(`All patients (${patients.length})`, `Tous les patients (${patients.length})`)}</option>
            <option value="flagged">{L(`With alerts (${alertStats.totalPatientsWithAlerts})`, `Avec alertes (${alertStats.totalPatientsWithAlerts})`)}</option>
            <option value="vitals">{L(`Abnormal vitals (${alertStats.criticalVitalsCount})`, `Constantes anormales (${alertStats.criticalVitalsCount})`)}</option>
            <option value="overdue">{L(`Follow-up due (${alertStats.overdueCount})`, `Suivi à faire (${alertStats.overdueCount})`)}</option>
          </select>
          <select
            value={selectedAgeBracket}
            onChange={(e) => setSelectedAgeBracket(e.target.value as AgeBracket)}
            aria-label={L('Age group', "Tranche d'âge")}
            className={selectCls}
          >
            <option value="all">{L(`All ages (${ageBracketStats.total})`, `Tous les âges (${ageBracketStats.total})`)}</option>
            <option value="pediatric">{L(`Under 15 (${ageBracketStats.pediatric})`, `Moins de 15 ans (${ageBracketStats.pediatric})`)}</option>
            <option value="adult">{L(`15 to 64 (${ageBracketStats.adult})`, `15 à 64 ans (${ageBracketStats.adult})`)}</option>
            <option value="geriatric">{L(`65 and over (${ageBracketStats.geriatric})`, `65 ans et plus (${ageBracketStats.geriatric})`)}</option>
          </select>
          <select
            value={selectedVillage}
            onChange={(e) => setSelectedVillage(e.target.value)}
            aria-label={L('Community', 'Communauté')}
            className={selectCls}
          >
            <option value="all">{L('All communities', 'Toutes les communautés')}</option>
            {uniqueVillages.map((v) => (
              <option key={v} value={v}>{v}</option>
            ))}
          </select>
          <select
            value={selectedCondition}
            onChange={(e) => setSelectedCondition(e.target.value)}
            aria-label={L('Condition', 'Pathologie')}
            className={selectCls}
          >
            <option value="all">{L('All conditions', 'Toutes les pathologies')}</option>
            {uniqueConditions.map((c) => (
              <option key={c} value={c}>{c}</option>
            ))}
          </select>
          <select
            value={selectedGender}
            onChange={(e) => setSelectedGender(e.target.value)}
            aria-label={L('Gender', 'Genre')}
            className={selectCls}
          >
            <option value="all">{L('All genders', 'Tous les genres')}</option>
            <option value="female">{genderLabel('female')}</option>
            <option value="male">{genderLabel('male')}</option>
            <option value="other">{genderLabel('other')}</option>
          </select>
          <select
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            aria-label={L('Sort by', 'Trier par')}
            className={selectCls}
          >
            <option value="name">{L('Sort: name', 'Tri : nom')}</option>
            <option value="clinicNumber">{L('Sort: clinic number', 'Tri : n° de dossier')}</option>
            <option value="age">{L('Sort: age', 'Tri : âge')}</option>
            <option value="recent">{L('Sort: newest first', 'Tri : plus récents')}</option>
          </select>
          {filtersActive && (
            <Button tone="ghost" onClick={clearFilters}>{L('Clear filters', 'Effacer les filtres')}</Button>
          )}
        </Toolbar>

        {scannedHighlightedId && (
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200/70 bg-white/60 px-3 py-2">
            <span className="text-sm text-slate-800 min-w-0">
              {L('Card scanned', 'Carte scannée')}
              {scannedPatient ? `: ${scannedPatient.fullName} (${scannedPatient.clinicNumber})` : ''}
            </span>
            <div className="flex flex-wrap items-center gap-2">
              <Button size="sm" onClick={() => onSelectPatientForConsult(scannedHighlightedId)}>{L('Consult', 'Consulter')}</Button>
              <Button
                size="sm"
                tone="plain"
                onClick={() => {
                  const p = patients.find((pt) => pt.id === scannedHighlightedId);
                  if (p) setHistoryModalPatient(p);
                }}
              >
                {L('Visit history', 'Historique')}
              </Button>
              <Button size="sm" tone="ghost" onClick={() => setScannedHighlightedId(null)}>{L('Dismiss', 'Fermer')}</Button>
            </div>
          </div>
        )}

        <div className="mb-3 flex flex-wrap items-center justify-between gap-x-4 gap-y-2 min-h-10">
          {selectedCount > 0 ? (
            <>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
                <span className="font-medium text-slate-900">
                  {t.bulkSelectedCount.replace('{count}', String(selectedCount))}
                </span>
                <button type="button" onClick={handleToggleSelectAll} className="text-slate-700 underline cursor-pointer">
                  {allFilteredSelected ? L('Deselect all', 'Tout désélectionner') : L('Select all', 'Tout sélectionner')}
                </button>
                <button type="button" onClick={handleClearSelection} className="text-slate-700 underline cursor-pointer">
                  {L('Clear selection', 'Effacer la sélection')}
                </button>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button onClick={() => setShowBulkFollowUpModal(true)}>{L('Assign follow-up', 'Programmer un suivi')}</Button>
                <Button tone="danger" title="Bulk delete selected patients" onClick={() => setShowBulkDeleteModal(true)}>
                  {L('Delete selected', 'Supprimer la sélection')}
                </Button>
              </div>
            </>
          ) : (
            <span className="text-sm text-slate-600 tabular-nums">
              {L(
                `${filteredPatients.length} of ${patients.length} patients`,
                `${filteredPatients.length} sur ${patients.length} patients`,
              )}
            </span>
          )}
        </div>

        {filteredPatients.length === 0 ? (
          <EmptyState
            title={L('No patients match this search.', 'Aucun patient ne correspond à cette recherche.')}
            action={filtersActive ? <Button tone="plain" onClick={clearFilters}>{L('Clear filters', 'Effacer les filtres')}</Button> : undefined}
          />
        ) : (
          <Table label={L('Patients', 'Patients')} className="min-w-[60rem] [&_td]:py-2.5 [&_td]:align-top">
            <thead>
              <tr>
                <th className="w-10">
                  <input
                    type="checkbox"
                    checked={allFilteredSelected}
                    ref={(el) => {
                      if (el) el.indeterminate = someFilteredSelected;
                    }}
                    onChange={handleToggleSelectAll}
                    className="w-4 h-4 accent-teal-700 cursor-pointer align-middle"
                    aria-label="Select all patients"
                  />
                </th>
                <th>{L('Patient', 'Patient')}</th>
                <th>{L('Age and gender', 'Âge et genre')}</th>
                <th>{L('Community', 'Communauté')}</th>
                <th>{L('Conditions', 'Pathologies')}</th>
                <th>{L('Status', 'Statut')}</th>
                <th>{L('Visits', 'Visites')}</th>
                <th className="text-right">{L('Actions', 'Actions')}</th>
              </tr>
            </thead>
            <tbody>
              {patientsPg.pageItems.map((patient) => {
                const patientEncounters = encountersOf(patient.id);
                const patientFollowUps = followups.filter((f) => f.patientId === patient.id);
                const queued = preconsultQueue.find((q) => q.patientId === patient.id);
                const pendingFollowUp = patientFollowUps.find((f) => f.status === 'pending');
                const isSelected = selectedPatientIds.has(patient.id);
                const pAlerts = getPatientClinicalAlerts(patient);
                const hasConditions = !!patient.chronicConditions && patient.chronicConditions.length > 0;
                const hasAllergies = !!patient.knownAllergies && patient.knownAllergies.length > 0;
                const visitsLine = pendingFollowUp && !queued
                  ? `${L('Follow-up', 'Suivi')} ${pendingFollowUp.dueDate}`
                  : patientEncounters.length > 0
                  ? `${L('Last', 'Dernière')} ${patientEncounters[0].date}`
                  : '';

                const isScannedHighlight = patient.id === scannedHighlightedId;
                const hasCriticalAlert = pAlerts.some((a) => a.severity === 'critical');
                const hasWarningAlert = pAlerts.some((a) => a.severity === 'warning');
                const rowCls = isSelected
                  ? 'bg-teal-50/70'
                  : isScannedHighlight
                  ? 'bg-teal-50 outline outline-2 -outline-offset-2 outline-teal-500'
                  : hasCriticalAlert
                  ? 'shadow-[inset_3px_0_0_0_theme(colors.red.500)]'
                  : hasWarningAlert
                  ? 'shadow-[inset_3px_0_0_0_theme(colors.amber.500)]'
                  : '';

                return (
                  <tr key={patient.id} className={rowCls} aria-current={isScannedHighlight ? 'true' : undefined}>
                    <td>
                      <input
                        type="checkbox"
                        checked={isSelected}
                        onChange={() => handleToggleSelectPatient(patient.id)}
                        className="w-4 h-4 accent-teal-700 cursor-pointer align-middle"
                        aria-label={`Select ${patient.fullName}`}
                      />
                    </td>

                    <td>
                      <button
                        type="button"
                        onClick={() => setSelectedOverviewPatient(patient)}
                        className="text-left font-medium text-slate-900 hover:underline cursor-pointer"
                      >
                        {patient.fullName}
                      </button>
                      <div className="text-xs text-slate-500 tabular-nums">
                        {patient.clinicNumber}
                        {patient.nationalHealthId ? ` · INS ${patient.nationalHealthId}` : ''}
                      </div>
                    </td>

                    <td className="whitespace-nowrap text-slate-700 tabular-nums">
                      <div>{patient.age} {L('y', 'ans')} · {genderLabel(patient.gender)}</div>
                      <div className="text-xs text-slate-500">
                        {patient.age < 15 ? L('Child (<15)', 'Enfant (<15)') : patient.age >= 65 ? L('Older adult (65+)', 'Senior (65+)') : L('Adult (15–64)', 'Adulte (15–64)')}
                      </div>
                    </td>

                    <td className="text-slate-700">
                      <div>{patient.village}</div>
                      <div className="text-xs text-slate-500 tabular-nums whitespace-nowrap">{patient.phone}</div>
                    </td>

                    <td className="max-w-xs text-slate-700">
                      <div>{hasConditions ? patient.chronicConditions!.join(', ') : <span className="text-slate-400">—</span>}</div>
                      {hasAllergies && (
                        <div className="text-xs text-red-700">
                          {L('Allergy', 'Allergie')}: {patient.knownAllergies!.join(', ')}
                        </div>
                      )}
                    </td>

                    <td>
                      {pAlerts.length === 0 && !queued ? (
                        <span className="text-slate-400">—</span>
                      ) : (
                        <div className="flex flex-wrap gap-1">
                          {queued && (
                            <Badge tone={queued.triageAcuity === 'emergency' ? 'danger' : queued.triageAcuity === 'urgent' ? 'warn' : 'info'}>
                              {L('In triage', 'Au triage')}
                            </Badge>
                          )}
                          {pAlerts.map((alt) => (
                            <Badge key={alt.id} tone={alt.severity === 'critical' ? 'danger' : 'warn'}>
                              {alt.type === 'vitals' ? `${alt.title} ${alt.detail}` : alt.category === 'followup-overdue' ? alt.detail : alt.title}
                            </Badge>
                          ))}
                        </div>
                      )}
                    </td>

                    <td className="whitespace-nowrap text-slate-700 tabular-nums">
                      <div>
                        {patientEncounters.length}{' '}
                        {patientEncounters.length === 1 ? L('visit', 'visite') : L('visits', 'visites')}
                      </div>
                      {visitsLine && <div className="text-xs text-slate-500">{visitsLine}</div>}
                    </td>

                    <td>
                      <div className="flex items-center justify-end gap-2 whitespace-nowrap">
                        <Button size="sm" onClick={() => onSelectPatientForConsult(patient.id)}>
                          {L('Consult', 'Consulter')}
                        </Button>
                        <Button
                          size="sm"
                          tone="plain"
                          onClick={() => setActionsPatient(patient)}
                          aria-label={L(`More actions for ${patient.fullName}`, `Plus d'actions pour ${patient.fullName}`)}
                        >
                          {L('More', 'Plus')}
                        </Button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </Table>
        )}
        {filteredPatients.length > 0 && <Pagination {...patientsPg.bar} language={language} />}
      </Panel>

      {/* Row detail: the secondary actions of one patient */}
      {actionsPatient && (
        <Dialog
          title={actionsPatient.fullName}
          subtitle={`${actionsPatient.clinicNumber} · ${actionsPatient.village}`}
          onClose={() => setActionsPatient(null)}
          closeLabel={closeLabel}
          size="sm"
        >
          <div className="flex flex-col gap-2">
            <Button tone="plain" className="justify-start" onClick={() => runRowAction(setSelectedOverviewPatient)}>
              {L('Open patient record', 'Ouvrir le dossier du patient')}
            </Button>
            <Button tone="plain" className="justify-start" onClick={() => runRowAction(setHistoryModalPatient)}>
              {L('Visit history', 'Historique des visites')}
            </Button>
            <Button tone="plain" className="justify-start" onClick={() => runRowAction(setPdfModalPatient)}>
              {L('Print visit history', "Imprimer l'historique")}
            </Button>
            <Button tone="plain" className="justify-start" onClick={() => runRowAction(setScheduleFollowUpPatient)}>
              {L('Schedule follow-up', 'Programmer un suivi')}
            </Button>
            <Button tone="plain" className="justify-start" onClick={() => runRowAction(setQrModalPatient)}>
              {L('Patient card (QR code)', 'Carte du patient (code QR)')}
            </Button>
            {onNavigateToTemplates && (
              <Button tone="plain" className="justify-start" onClick={() => runRowAction((p) => onNavigateToTemplates(p.id))}>
                {L('Issue certificate or lab slip', 'Délivrer un certificat ou un bon de laboratoire')}
              </Button>
            )}
          </div>
          <DialogActions>
            <Button tone="plain" onClick={() => setActionsPatient(null)}>{closeLabel}</Button>
          </DialogActions>
        </Dialog>
      )}

      {/* Visit history */}
      {historyModalPatient && (
        <Dialog
          title={L('Visit history', 'Historique des visites')}
          subtitle={`${historyModalPatient.fullName} · ${historyModalPatient.clinicNumber}`}
          onClose={() => setHistoryModalPatient(null)}
          closeLabel={closeLabel}
          size="lg"
        >
          {outpatientApi && serverEncounters?.patientId === historyModalPatient.id && serverEncounters.error && (
            <div role="alert" className="mb-3 rounded-xl border border-red-200 bg-red-50 text-red-800 px-4 py-3 text-sm">
              {L('Could not load visits from the server', 'Impossible de charger les visites depuis le serveur')}: {serverEncounters.error}
            </div>
          )}
          {outpatientApi && (serverEncounters?.patientId !== historyModalPatient.id || serverEncounters.items === null) ? (
            <p role="status" className="py-6 text-center text-sm text-slate-600">{L('Loading visits…', 'Chargement des visites…')}</p>
          ) : historyEncounters.length === 0 ? (
            <p className="py-6 text-center text-sm text-slate-600">
              {L('No visits recorded for this patient yet.', 'Aucune visite enregistrée pour ce patient.')}
            </p>
          ) : (
            <>
              <SearchInput
                value={historySearch}
                onChange={setHistorySearch}
                label={language === 'fr' ? 'Rechercher dans les consultations' : 'Search encounters'}
                placeholder={language === 'fr' ? 'Diagnostic, date, clinicien…' : 'Diagnosis, date, clinician…'}
              />
              {filteredHistoryEncounters.length === 0 && (
                <p className="py-6 text-center text-sm text-slate-600">
                  {language === 'fr' ? 'Aucune consultation ne correspond à cette recherche.' : 'No encounters match this search.'}
                </p>
              )}
              <ul className="mt-2 divide-y divide-slate-200/70">
                {historyPg.pageItems.map((enc) => {
                  const v = enc.vitals;
                  const vitalsLine = v
                    ? [
                        v.systolicBp && v.diastolicBp ? `${L('BP', 'TA')} ${v.systolicBp}/${v.diastolicBp} mmHg` : '',
                        v.heartRate ? `${L('HR', 'FC')} ${v.heartRate} bpm` : '',
                        v.temperatureC ? `${L('Temp', 'Temp.')} ${v.temperatureC}°C` : '',
                        v.bloodGlucoseMgDl ? `${L('Glucose', 'Glycémie')} ${v.bloodGlucoseMgDl} mg/dL` : '',
                        v.weightKg ? `${L('Weight', 'Poids')} ${v.weightKg} kg` : '',
                      ].filter(Boolean).join(' · ')
                    : '';
                  return (
                    <li key={enc.id} className="py-4 space-y-2">
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div className="min-w-0">
                          <div className="text-sm font-semibold text-slate-900">
                            {enc.primaryDiagnosis}
                            {enc.secondaryDiagnosis && (
                              <span className="font-normal text-slate-600"> ({enc.secondaryDiagnosis})</span>
                            )}
                          </div>
                          <div className="text-xs text-slate-500">
                            {enc.date} · {enc.clinicianName} ({enc.clinicianRole})
                          </div>
                        </div>
                        <Button size="sm" tone="plain" onClick={() => onOpenEncounterSlip(enc)}>
                          {L('Print slip', 'Imprimer la fiche')}
                        </Button>
                      </div>
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-sm text-slate-800">
                        <div>
                          <span className="block text-xs text-slate-500">{L('Complaint', 'Motif')}</span>
                          {enc.chiefComplaint}
                        </div>
                        <div>
                          <span className="block text-xs text-slate-500">{L('Examination', 'Examen')}</span>
                          {enc.examinationNotes}
                        </div>
                      </div>
                      {vitalsLine && <div className="text-xs text-slate-600 tabular-nums">{vitalsLine}</div>}
                      {enc.prescriptions && enc.prescriptions.length > 0 && (
                        <div className="text-sm text-slate-800">
                          <span className="block text-xs text-slate-500">
                            {L('Prescriptions', 'Prescriptions')} ({enc.prescriptions.length})
                          </span>
                          {enc.prescriptions.map((rx, idx) => (
                            <div key={idx}>
                              {rx.medicationName} ({rx.dosage}, {rx.frequency}), {L('qty', 'qté')} {rx.quantityDispensed}
                            </div>
                          ))}
                        </div>
                      )}
                      {enc.labTests && enc.labTests.length > 0 && (
                        <div className="text-sm text-slate-800">
                          <span className="block text-xs text-slate-500">
                            {L('Lab tests', 'Analyses')} ({enc.labTests.length})
                          </span>
                          {enc.labTests.map((lt) => (
                            <div key={lt.id}>
                              {lt.testName}: <span className="font-medium">{lt.result}</span>
                            </div>
                          ))}
                        </div>
                      )}
                    </li>
                  );
                })}
              </ul>
              <Pagination {...historyPg.bar} language={language} />
            </>
          )}
          <DialogActions>
            <Button tone="plain" onClick={() => setHistoryModalPatient(null)}>{closeLabel}</Button>
            <Button tone="plain" onClick={() => setPdfModalPatient(historyModalPatient)}>
              <Printer className="w-4 h-4" aria-hidden="true" />
              {L('Print history', "Imprimer l'historique")}
            </Button>
            <Button
              onClick={() => {
                const pId = historyModalPatient.id;
                setHistoryModalPatient(null);
                onSelectPatientForConsult(pId);
              }}
            >
              {L('Consult', 'Consulter')}
            </Button>
          </DialogActions>
        </Dialog>
      )}

      {/* Schedule follow-up */}
      {scheduleFollowUpPatient && (
        <Dialog
          title={L('Schedule follow-up', 'Programmer un suivi')}
          subtitle={`${scheduleFollowUpPatient.fullName} · ${scheduleFollowUpPatient.clinicNumber}`}
          onClose={() => setScheduleFollowUpPatient(null)}
          closeLabel={closeLabel}
          size="sm"
        >
          <form onSubmit={handleCreateFollowUp} className="space-y-4">
            {followUpError && (
              <div role="alert" className="rounded-xl border border-red-200 bg-red-50 text-red-800 px-4 py-3 text-sm">{followUpError}</div>
            )}
            <Field label={`${L('Due date', 'Date prévue')} *`}>
              <input
                type="date"
                required
                value={followUpDate}
                onChange={(e) => setFollowUpDate(e.target.value)}
                className={inputCls}
              />
            </Field>
            <Field label={`${L('Reason', 'Motif')} *`}>
              <textarea
                rows={3}
                required
                value={followUpReason}
                onChange={(e) => setFollowUpReason(e.target.value)}
                placeholder={L('e.g. Check blood pressure, review medication', 'ex. Contrôler la tension, revoir le traitement')}
                className={textareaCls}
              />
            </Field>
            <Field label={`${L('Assigned to', 'Assigné à')} *`}>
              <select required value={followUpStaff} onChange={(e) => setFollowUpStaff(e.target.value)} className={inputCls}>
                {staffOptions}
              </select>
            </Field>
            {staffDir.loadError && <p className="text-xs text-amber-800">{L('The staff list could not be loaded', "La liste du personnel n'a pas pu être chargée")}: {staffDir.loadError}</p>}
            <DialogActions>
              <Button tone="plain" onClick={() => { setFollowUpError(null); setScheduleFollowUpPatient(null); }}>{cancelLabel}</Button>
              <Button type="submit" busy={followUpBusy} disabled={followUpBusy}>{L('Save follow-up', 'Enregistrer le suivi')}</Button>
            </DialogActions>
          </form>
        </Dialog>
      )}

      {/* New patient */}
      {showNewPatientModal && (
        <Dialog title={L('New patient', 'Nouveau patient')} onClose={closeRegistration} closeLabel={closeLabel} size="md">
          {apiWriteError && (
            <div role="alert" className="mb-4 rounded-xl border border-red-200 bg-red-50 text-red-800 px-4 py-3 text-sm">
              {apiWriteError}
            </div>
          )}

          <form noValidate onSubmit={handleRegisterNewPatient} className="space-y-4">
            <Field label={`${L('Full name', 'Nom complet')} *`} error={<regFe.ErrorFor name="newName" />}>
              <input
                type="text"
                required
                aria-label={L('Full name', 'Nom complet')}
                {...regFe.fieldProps('newName')}
                value={newName}
                onChange={(e) => { setNewName(e.target.value); regFe.clearField('newName'); }}
                placeholder="e.g. Fatima Diallo"
                className={inputCls}
              />
            </Field>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Field label={`${L('Age (years)', 'Âge (ans)')} *`} error={<regFe.ErrorFor name="newAge" />}>
                <input
                  type="number"
                  min="0"
                  max="125"
                  required
                  aria-label={L('Age (years)', 'Âge (ans)')}
                  {...regFe.fieldProps('newAge')}
                  value={Number.isNaN(newAge) ? '' : newAge}
                  onChange={(e) => setNewAge(parseInt(e.target.value, 10))}
                  className={inputCls}
                />
              </Field>
              <Field label={`${L('Gender', 'Genre')} *`}>
                <select value={newGender} onChange={(e) => setNewGender(e.target.value as any)} className={inputCls}>
                  <option value="female">{genderLabel('female')}</option>
                  <option value="male">{genderLabel('male')}</option>
                  <option value="other">{genderLabel('other')}</option>
                </select>
              </Field>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Field label={L('Phone number', 'Téléphone')}>
                <input
                  type="text"
                  value={newPhone}
                  onChange={(e) => setNewPhone(e.target.value)}
                  placeholder="+1 555-..."
                  className={inputCls}
                />
              </Field>
              <Field label={`${L('Village or community', 'Village ou communauté')} *`} error={<regFe.ErrorFor name="newVillage" />}>
                <input
                  type="text"
                  required
                  aria-label={L('Village or community', 'Village ou communauté')}
                  {...regFe.fieldProps('newVillage')}
                  value={newVillage}
                  onChange={(e) => { setNewVillage(e.target.value); regFe.clearField('newVillage'); }}
                  placeholder="e.g. Riverside Village"
                  className={inputCls}
                />
              </Field>
            </div>

            <Field label={L('Emergency contact', "Contact d'urgence")}>
              <input
                type="text"
                value={newEmergencyContact}
                onChange={(e) => setNewEmergencyContact(e.target.value)}
                placeholder={L('Name and phone', 'Nom et téléphone')}
                className={inputCls}
              />
            </Field>

            <Field label={L('Chronic conditions', 'Pathologies chroniques')}>
              <input
                type="text"
                value={newConditions}
                onChange={(e) => setNewConditions(e.target.value)}
                placeholder={L('Separate with commas', 'Séparer par des virgules')}
                className={inputCls}
              />
            </Field>

            <Field label={L('Drug allergies', 'Allergies médicamenteuses')}>
              <input
                type="text"
                value={newAllergies}
                onChange={(e) => setNewAllergies(e.target.value)}
                placeholder={L('Separate with commas', 'Séparer par des virgules')}
                className={inputCls}
              />
            </Field>

            <DialogActions>
              <Button tone="plain" onClick={closeRegistration}>{cancelLabel}</Button>
              <Button type="submit" busy={regSubmit.busy}>
                {regSubmit.busy ? savingLabel(language) : L('Save patient', 'Enregistrer le patient')}
              </Button>
            </DialogActions>
          </form>
        </Dialog>
      )}

      {/* Patient card (QR) */}
      {qrModalPatient && (
        <PatientQRCodeModal
          patient={qrModalPatient}
          language={language}
          onClose={() => setQrModalPatient(null)}
        />
      )}

      {/* Card scanner */}
      {showCameraScanner && (
        <CameraBarcodeScannerModal
          language={language}
          onPatientDetected={handlePatientDetectedFromBarcode}
          onClose={() => setShowCameraScanner(false)}
        />
      )}

      {/* Group follow-up */}
      {showBulkFollowUpModal && (
        <Dialog
          title={L('Assign follow-up', 'Programmer un suivi')}
          subtitle={t.bulkSelectedCount.replace('{count}', String(selectedCount))}
          onClose={() => setShowBulkFollowUpModal(false)}
          closeLabel={closeLabel}
          size="md"
        >
          <p className="text-sm text-slate-700">
            {selectedPg.pageItems.map((p) => `${p.fullName} (${p.clinicNumber})`).join(', ')}
          </p>
          <Pagination {...selectedPg.bar} language={language} />

          <form onSubmit={handleExecuteBulkFollowUp} className="mt-4 space-y-4">
            <Field label={L('Template', 'Modèle')}>
              <select
                value=""
                onChange={(e) => {
                  const preset = CAMPAIGN_PRESETS[Number(e.target.value)];
                  if (preset) applyCampaignPreset(preset.name, preset.reason, preset.days);
                }}
                className={inputCls}
              >
                <option value="">{L('Choose a template', 'Choisir un modèle')}</option>
                {CAMPAIGN_PRESETS.map((preset, idx) => (
                  <option key={preset.label} value={idx}>{preset.label}</option>
                ))}
              </select>
            </Field>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Field label={L('Group name', 'Nom du groupe')}>
                <input
                  type="text"
                  value={bulkGroupName}
                  onChange={(e) => setBulkGroupName(e.target.value)}
                  placeholder={t.bulkGroupNamePlaceholder}
                  className={inputCls}
                />
              </Field>
              <Field label={`${L('Due date', 'Date prévue')} *`}>
                <input
                  type="date"
                  required
                  value={bulkFollowUpDate}
                  onChange={(e) => setBulkFollowUpDate(e.target.value)}
                  className={inputCls}
                />
              </Field>
            </div>

            <Field label={`${L('Reason', 'Motif')} *`}>
              <textarea
                rows={2}
                required
                value={bulkFollowUpReason}
                onChange={(e) => setBulkFollowUpReason(e.target.value)}
                className={textareaCls}
              />
            </Field>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Field label={L('Assigned to', 'Assigné à')}>
                <select value={bulkFollowUpStaff} onChange={(e) => setBulkFollowUpStaff(e.target.value)} className={inputCls}>
                  {staffOptions}
                </select>
              </Field>
              <Field label={L('Note', 'Note')}>
                <input
                  type="text"
                  value={bulkFollowUpNote}
                  onChange={(e) => setBulkFollowUpNote(e.target.value)}
                  className={inputCls}
                />
              </Field>
            </div>

            <DialogActions>
              <Button tone="plain" onClick={() => setShowBulkFollowUpModal(false)}>{cancelLabel}</Button>
              <Button type="submit">
                {selectedCount === 1
                  ? L('Assign to 1 patient', 'Assigner à 1 patient')
                  : L(`Assign to ${selectedCount} patients`, `Assigner à ${selectedCount} patients`)}
              </Button>
            </DialogActions>
          </form>
        </Dialog>
      )}

      {/* Delete selected patients */}
      {showBulkDeleteModal && (
        <Dialog
          title={L('Delete patients', 'Supprimer des patients')}
          onClose={() => setShowBulkDeleteModal(false)}
          closeLabel={closeLabel}
          size="md"
        >
          <p className="text-sm text-slate-700">
            {selectedCount === 1
              ? L('1 patient record will be permanently deleted. This cannot be undone.', '1 dossier patient sera définitivement supprimé. Cette action est irréversible.')
              : L(
                  `${selectedCount} patient records will be permanently deleted. This cannot be undone.`,
                  `${selectedCount} dossiers patients seront définitivement supprimés. Cette action est irréversible.`,
                )}
          </p>
          <ul className="mt-3 divide-y divide-slate-200/70">
            {selectedPg.pageItems.map((p) => (
              <li key={p.id} className="py-2 flex flex-wrap items-center justify-between gap-x-3 text-sm">
                <span className="text-slate-900">{p.fullName}</span>
                <span className="text-xs text-slate-500">{p.clinicNumber} · {p.village}</span>
              </li>
            ))}
          </ul>
          <Pagination {...selectedPg.bar} language={language} />
          <DialogActions>
            <Button tone="plain" onClick={() => setShowBulkDeleteModal(false)}>{cancelLabel}</Button>
            <Button tone="danger" onClick={handleExecuteBulkDelete}>
              {selectedCount === 1
                ? L('Delete 1 patient', 'Supprimer 1 patient')
                : L(`Delete ${selectedCount} patients`, `Supprimer ${selectedCount} patients`)}
            </Button>
          </DialogActions>
        </Dialog>
      )}

      {/* Printable visit history */}
      {pdfModalPatient && (
        <PatientHistoryPdfModal
          patient={pdfModalPatient}
          encounters={encountersOf(pdfModalPatient.id)}
          followUps={followups}
          language={language}
          onClose={() => setPdfModalPatient(null)}
        />
      )}
    </Page>
  );
};

const selectCls = 'max-w-full border border-slate-300 bg-white text-slate-800 cursor-pointer';
const inputCls = 'w-full min-w-0 h-10 px-3 rounded-lg border border-slate-300 bg-white text-sm text-slate-900';
const textareaCls = 'w-full min-w-0 px-3 py-2 rounded-lg border border-slate-300 bg-white text-sm text-slate-900';

/** Templates that pre-fill the group follow-up form. */
const CAMPAIGN_PRESETS: ReadonlyArray<{ label: string; name: string; reason: string; days: number }> = [
  {
    label: 'Hypertension recheck',
    name: 'Hypertension Cohort Recheck',
    reason: 'Check blood pressure stability, review medication tolerance, and re-assess lifestyle changes.',
    days: 7,
  },
  {
    label: 'Pediatric follow-up',
    name: 'Pediatric Fever & Malnutrition',
    reason: 'Review fever resolution, weight progression, and finish oral antibiotic/antimalarial course.',
    days: 5,
  },
  {
    label: 'Diabetes monitoring',
    name: 'Diabetes Glucose Monitoring',
    reason: 'Fasting blood glucose verification, test foot sensation, and dispense next monthly refill batch.',
    days: 14,
  },
  {
    label: 'Malaria recovery',
    name: 'Post-Malaria Resolution',
    reason: 'Verify full recovery, test hemoglobin, and assess potential household mosquito net coverage.',
    days: 7,
  },
];
