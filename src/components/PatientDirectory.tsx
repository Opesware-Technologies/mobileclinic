/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Patient Directory & Registry
 * Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Users,
  Search,
  Filter,
  X,
  Stethoscope,
  CalendarPlus,
  History,
  QrCode,
  UserPlus,
  HeartPulse,
  AlertTriangle,
  Phone,
  MapPin,
  Calendar,
  CheckCircle,
  Clock,
  Printer,
  ChevronRight,
  Eye,
  ShieldAlert,
  ArrowUpDown,
  FileText,
  Pill,
  TestTube2,
  Camera,
  ScanLine,
  Trash2,
  CheckSquare,
  Square,
  Layers,
  Flame,
  Activity,
  BellRing,
} from 'lucide-react';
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
import { useOutpatientApi } from '../api/outpatientDataSource';
import { toProblemInfo } from '../api/apiCommon';
import { useUnsavedChanges, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg } from '../hooks';
import { ClinicNumberSettings } from './ClinicNumberSettings.tsx';
import { PatientDuplicatesPanel } from './PatientDuplicatesPanel.tsx';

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

  // Raw data from SQLite engine
  // DataSource switch: offline engine unless api.patient_access is ON for the tenant (default OFF).
  const dataSource = usePatientDirectorySource();
  const outpatientApi = useOutpatientApi();
  const patients = dataSource.patients ?? offlineDb.getPatients();
  const encounters = offlineDb.getEncounters();
  const followups = offlineDb.getFollowUps();
  const preconsultQueue = offlineDb.getPreconsultQueue();

  // Search & Filter state
  const [searchQuery, setSearchQuery] = useState('');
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
  const [followUpReason, setFollowUpReason] = useState('Routine outreach clinical check-up');
  const [followUpStaff, setFollowUpStaff] = useState('Dr. Michael Chen');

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
    setNotification(`Barcode scanned! Found record for ${patient.fullName} (${patient.clinicNumber})`);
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
  const [bulkFollowUpStaff, setBulkFollowUpStaff] = useState('Dr. Michael Chen');
  const [bulkFollowUpNote, setBulkFollowUpNote] = useState('Enrolled in field outreach follow-up cohort.');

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
      setApiWriteError('Deleting patients is not available while the server patient API is on. Records are archived with a reason instead (coming in a later release).');
      return;
    }
    const ids = Array.from(selectedPatientIds);
    const res = offlineDb.deletePatients(ids);
    setSelectedPatientIds(new Set());
    setShowBulkDeleteModal(false);
    onDataMutated();
    setNotification(
      `Bulk delete complete: Successfully removed ${res.deletedCount} patient records from local SQLite database.`
    );
    setTimeout(() => {
      setNotification(null);
    }, 4500);
  };

  const handleExecuteBulkFollowUp = async (e: React.FormEvent) => {
    e.preventDefault();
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
        setApiWriteError(`Follow-up campaign was not saved: ${toProblemInfo(err).message}`);
      }
      return;
    }
    if (dataSource.mode === 'api') {
      setShowBulkFollowUpModal(false);
      setApiWriteError('Follow-up campaigns are not yet connected to the server API; nothing was saved.');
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
        badgeStyle: string;
        iconType: 'pulse' | 'flame' | 'activity' | 'clock' | 'calendar' | 'warning';
      }> = [];
      const todayStr = '2026-11-10';

      // 1. Vitals Check (From active triage queue or recent SQLite records)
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
            badgeStyle:
              'bg-rose-100 dark:bg-rose-950/80 text-rose-800 dark:text-rose-200 border-rose-300 dark:border-rose-700',
            iconType: 'pulse',
          });
        } else if (
          (currentVitals.systolicBp && currentVitals.systolicBp >= 140) ||
          (currentVitals.diastolicBp && currentVitals.diastolicBp >= 90)
        ) {
          alerts.push({
            id: `alt-htn-mod-${patient.id}`,
            category: 'vitals-severe-htn',
            type: 'vitals',
            title: 'Elevated BP',
            detail: `${currentVitals.systolicBp}/${currentVitals.diastolicBp} mmHg`,
            severity: 'warning',
            badgeStyle:
              'bg-amber-100 dark:bg-amber-950/80 text-amber-800 dark:text-amber-200 border-amber-300 dark:border-amber-700',
            iconType: 'pulse',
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
            badgeStyle:
              'bg-rose-100 dark:bg-rose-950/80 text-rose-800 dark:text-rose-200 border-rose-300 dark:border-rose-700',
            iconType: 'flame',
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
            badgeStyle:
              'bg-rose-100 dark:bg-rose-950/80 text-rose-800 dark:text-rose-200 border-rose-300 dark:border-rose-700',
            iconType: 'activity',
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
            badgeStyle:
              'bg-rose-100 dark:bg-rose-950/80 text-rose-800 dark:text-rose-200 border-rose-300 dark:border-rose-700',
            iconType: 'warning',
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
            badgeStyle:
              'bg-amber-100 dark:bg-amber-950/80 text-amber-800 dark:text-amber-200 border-amber-300 dark:border-amber-700',
            iconType: 'warning',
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
            badgeStyle:
              'bg-rose-100 dark:bg-rose-950/80 text-rose-800 dark:text-rose-200 border-rose-300 dark:border-rose-700',
            iconType: 'clock',
          });
        } else if (fu.dueDate === todayStr) {
          alerts.push({
            id: `alt-fu-td-${fu.id}`,
            category: 'followup-due-today',
            type: 'followup',
            title: t.alertDueToday,
            detail: 'Due today',
            severity: 'warning',
            badgeStyle:
              'bg-amber-100 dark:bg-amber-950/80 text-amber-800 dark:text-amber-200 border-amber-300 dark:border-amber-700',
            iconType: 'calendar',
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

  // Age Bracket Segmentation Statistics from SQLite
  const ageBracketStats = useMemo(() => {
    return offlineDb.getAgeBracketStats();
  }, [patients]);

  // Filtered & sorted patients
  const filteredPatients = useMemo(() => {
    let result = patients.filter((p) => {
      // Query filter
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase().trim();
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
  }, [patients, searchQuery, selectedVillage, selectedGender, selectedCondition, sortBy, alertsFilter, getPatientClinicalAlerts]);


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

  const handleCreateFollowUp = (e: React.FormEvent) => {
    e.preventDefault();
    if (!scheduleFollowUpPatient) return;

    const newFollowUp: FollowUpRecord = {
      id: `fu-${Date.now()}`,
      patientId: scheduleFollowUpPatient.id,
      patientName: scheduleFollowUpPatient.fullName,
      patientPhone: scheduleFollowUpPatient.phone,
      encounterId: `enc-manual-${Date.now()}`,
      dueDate: followUpDate,
      reason: followUpReason.trim(),
      assignedStaff: followUpStaff,
      status: 'pending',
      contactNotes: [`Scheduled from Patient Directory on ${new Date().toLocaleDateString()}`],
    };

    // Save directly to offline database state
    offlineDb.getFollowUps().unshift(newFollowUp);
    offlineDb.logChange(
      'follow_up_records',
      newFollowUp.id,
      'INSERT',
      `Follow-up booked for ${newFollowUp.patientName} (Due: ${newFollowUp.dueDate})`,
      newFollowUp,
      `INSERT INTO follow_up_records (id, patient_id, encounter_id, due_date, reason, assigned_staff, status, contact_notes)\nVALUES ('${newFollowUp.id}', '${newFollowUp.patientId}', '${newFollowUp.encounterId}', '${newFollowUp.dueDate}', '${newFollowUp.reason}', '${newFollowUp.assignedStaff}', 'pending', '["Scheduled from Patient Directory"]');`
    );

    onDataMutated();
    setScheduleFollowUpPatient(null);
    setNotification(`Follow-up scheduled for ${scheduleFollowUpPatient.fullName} on ${followUpDate}`);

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

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* D220: api.patient_access ON only (renders nothing when OFF) */}
      <PatientDuplicatesPanel language={language} />
      {/* Header Banner */}
      <div className="border-b border-slate-200 dark:border-slate-800 pb-5 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-teal-600/10 dark:bg-teal-500/20 text-teal-600 dark:text-teal-400 flex items-center justify-center">
              <Users className="w-5 h-5" />
            </div>
            <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
              {t.directoryTitle}
            </h1>
          </div>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            {t.directorySubtitle}
          </p>
        </div>

        {/* Top Header Actions */}
        <div className="flex flex-wrap items-center gap-2.5">
          {selectedCount > 0 && (
            <div className="flex items-center gap-1.5 p-1 rounded-xl bg-teal-50 dark:bg-teal-950/80 border border-teal-300 dark:border-teal-700 animate-fade-in">
              <span className="text-xs font-bold text-teal-800 dark:text-teal-200 px-2 flex items-center gap-1">
                <Layers className="w-3.5 h-3.5 text-teal-600 dark:text-teal-400" />
                <span>{selectedCount} selected</span>
              </span>
              <button
                type="button"
                onClick={() => setShowBulkFollowUpModal(true)}
                className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
                title="Assign selected patients to a common follow-up campaign"
              >
                <CalendarPlus className="w-3.5 h-3.5" />
                <span className="hidden sm:inline">{t.bulkAssignFollowUp}</span>
              </button>
              <button
                type="button"
                onClick={() => setShowBulkDeleteModal(true)}
                className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
                title="Bulk delete selected patients"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span className="hidden sm:inline">{t.bulkDelete}</span>
              </button>
            </div>
          )}

          <button
            type="button"
            onClick={() => setShowCameraScanner(true)}
            className="flex items-center gap-2 px-3.5 py-2 rounded-xl bg-teal-50 dark:bg-teal-950/80 hover:bg-teal-100 dark:hover:bg-teal-900 border border-teal-300 dark:border-teal-700 text-teal-800 dark:text-teal-200 text-xs font-semibold shadow-xs transition-colors cursor-pointer"
            title="Scan patient barcode or QR pass using camera"
          >
            <Camera className="w-4 h-4 text-teal-600 dark:text-teal-400" />
            <span>{t.scanBarcodeWithCamera}</span>
          </button>

          <button
            type="button"
            onClick={() => { setApiWriteError(null); setShowNewPatientModal(true); }}
            className="flex items-center gap-2 px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors cursor-pointer"
          >
            <UserPlus className="w-4 h-4" />
            <span>{t.newPatientButton}</span>
          </button>
        </div>
      </div>

      {/* Notification Strip */}
      {notification && (
        <div className="p-3.5 rounded-xl bg-teal-50 dark:bg-teal-950/40 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-200 flex items-center gap-2 text-xs">
          <CheckCircle className="w-4 h-4 text-teal-600 shrink-0" />
          <span>{notification}</span>
        </div>
      )}

      {apiWriteError && !showNewPatientModal && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-800 text-xs flex items-start justify-between gap-3">
          <span>{apiWriteError}</span>
          <button type="button" onClick={() => setApiWriteError(null)} className="font-semibold underline">Dismiss</button>
        </div>
      )}
      {dataSource.mode === 'api' && dataSource.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-xs">
          Could not load patients from the server ({dataSource.loadError}). Showing the offline copy on this device.
        </div>
      )}
      {dataSource.mode === 'api' && dataSource.api && offlineDb.getCurrentUser().role === 'admin' && (
        <ClinicNumberSettings api={dataSource.api} />
      )}

      {/* Metrics Stat Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
        <div className="bg-white dark:bg-slate-900 rounded-xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
          <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400 uppercase tracking-wider block">
            {t.totalRegisteredPatients}
          </span>
          <div className="flex items-baseline gap-2 mt-1">
            <span className="text-2xl font-bold text-slate-900 dark:text-white font-mono">
              {patients.length}
            </span>
            <span className="text-xs text-teal-600 dark:text-teal-400 font-medium">in SQLite store</span>
          </div>
        </div>

        <div className="bg-white dark:bg-slate-900 rounded-xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
          <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400 uppercase tracking-wider block">
            Total Clinical Encounters
          </span>
          <div className="flex items-baseline gap-2 mt-1">
            <span className="text-2xl font-bold text-teal-700 dark:text-teal-300 font-mono">
              {encounters.length}
            </span>
            <span className="text-xs text-slate-500">recorded visits</span>
          </div>
        </div>

        <div className="bg-white dark:bg-slate-900 rounded-xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
          <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400 uppercase tracking-wider block">
            Active in Triage Queue
          </span>
          <div className="flex items-baseline gap-2 mt-1">
            <span className="text-2xl font-bold text-amber-600 dark:text-amber-400 font-mono">
              {preconsultQueue.length}
            </span>
            <span className="text-xs text-slate-500">waiting consultation</span>
          </div>
        </div>

        <div className="bg-white dark:bg-slate-900 rounded-xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
          <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400 uppercase tracking-wider block">
            Scheduled Follow-Ups
          </span>
          <div className="flex items-baseline gap-2 mt-1">
            <span className="text-2xl font-bold text-blue-600 dark:text-blue-400 font-mono">
              {followups.filter((f) => f.status === 'pending').length}
            </span>
            <span className="text-xs text-slate-500">pending contact</span>
          </div>
        </div>

        {/* 5. Alerts Summary Card */}
        <div
          onClick={() => setAlertsFilter(alertsFilter === 'flagged' ? 'all' : 'flagged')}
          className={`rounded-xl p-4 border shadow-xs cursor-pointer transition select-none ${
            alertsFilter !== 'all'
              ? 'bg-rose-50/90 dark:bg-rose-950/80 border-rose-300 dark:border-rose-700 ring-2 ring-rose-500/40'
              : 'bg-white dark:bg-slate-900 border-rose-200 dark:border-rose-900/60 hover:bg-rose-50/40 dark:hover:bg-rose-950/20'
          }`}
          title="Click to toggle filter for patients with active clinical risk or overdue revisits"
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-bold text-rose-600 dark:text-rose-400 uppercase tracking-wider block">
              {t.flaggedAlertsMetric}
            </span>
            <BellRing className="w-3.5 h-3.5 text-rose-500" />
          </div>
          <div className="flex items-baseline gap-2 mt-1">
            <span className="text-2xl font-bold text-rose-700 dark:text-rose-300 font-mono">
              {alertStats.totalPatientsWithAlerts}
            </span>
            <span className="text-xs text-rose-600 dark:text-rose-400 font-medium">flagged</span>
          </div>
          <div className="text-[10px] text-slate-500 dark:text-slate-400 mt-1 flex items-center gap-1 font-mono">
            <span>{alertStats.criticalVitalsCount} vitals</span>
            <span>·</span>
            <span>{alertStats.overdueCount} overdue</span>
          </div>
        </div>
      </div>

      {/* Search and Filters Bar */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs space-y-3">
        {/* Alerts System Quick Filter Strip */}
        <div className="flex flex-wrap items-center gap-1.5 pb-2 border-b border-slate-100 dark:border-slate-800">
          <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider mr-1 flex items-center gap-1">
            <BellRing className="w-3.5 h-3.5 text-rose-500 shrink-0" />
            <span>Alerts Filter:</span>
          </span>

          <button
            type="button"
            onClick={() => setAlertsFilter('all')}
            className={`px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer ${
              alertsFilter === 'all'
                ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900 shadow-xs'
                : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:bg-slate-200'
            }`}
          >
            All Patients ({patients.length})
          </button>

          <button
            type="button"
            onClick={() => setAlertsFilter(alertsFilter === 'flagged' ? 'all' : 'flagged')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              alertsFilter === 'flagged'
                ? 'bg-rose-600 text-white border-rose-600 shadow-xs'
                : 'bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border-rose-200 dark:border-rose-800 hover:bg-rose-100'
            }`}
          >
            <AlertTriangle className="w-3 h-3" />
            <span>All Flagged Alerts ({alertStats.totalPatientsWithAlerts})</span>
          </button>

          <button
            type="button"
            onClick={() => setAlertsFilter(alertsFilter === 'vitals' ? 'all' : 'vitals')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              alertsFilter === 'vitals'
                ? 'bg-rose-600 text-white border-rose-600 shadow-xs'
                : 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border-amber-200 dark:border-amber-800 hover:bg-amber-100'
            }`}
          >
            <HeartPulse className="w-3 h-3" />
            <span>Critical Vitals ({alertStats.criticalVitalsCount})</span>
          </button>

          <button
            type="button"
            onClick={() => setAlertsFilter(alertsFilter === 'overdue' ? 'all' : 'overdue')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              alertsFilter === 'overdue'
                ? 'bg-rose-600 text-white border-rose-600 shadow-xs'
                : 'bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 border-blue-200 dark:border-blue-800 hover:bg-blue-100'
            }`}
          >
            <Clock className="w-3 h-3" />
            <span>Overdue Follow-Ups ({alertStats.overdueCount})</span>
          </button>

          {alertsFilter !== 'all' && (
            <button
              type="button"
              onClick={() => setAlertsFilter('all')}
              className="text-xs text-rose-600 dark:text-rose-400 hover:underline font-medium ml-1 cursor-pointer"
            >
              Clear Alert Filter
            </button>
          )}
        </div>

        {/* Filterable Age Bracket View Strip */}
        <div className="flex flex-wrap items-center gap-1.5 pb-2 border-b border-slate-100 dark:border-slate-800">
          <span className="text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider mr-1 flex items-center gap-1">
            <Users className="w-3.5 h-3.5 text-teal-600 shrink-0" />
            <span>Age Bracket View:</span>
          </span>

          <button
            type="button"
            onClick={() => setSelectedAgeBracket('all')}
            className={`px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer ${
              selectedAgeBracket === 'all'
                ? 'bg-teal-700 text-white shadow-xs font-bold'
                : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:bg-slate-200'
            }`}
          >
            All Demographics ({ageBracketStats.total})
          </button>

          <button
            type="button"
            onClick={() => setSelectedAgeBracket('pediatric')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              selectedAgeBracket === 'pediatric'
                ? 'bg-purple-700 text-white border-purple-700 shadow-xs font-bold'
                : 'bg-purple-50 dark:bg-purple-950/50 text-purple-700 dark:text-purple-300 border-purple-200 dark:border-purple-800 hover:bg-purple-100'
            }`}
          >
            <span>Pediatric (&lt;15 yrs)</span>
            <span className="font-mono text-[11px] font-bold">({ageBracketStats.pediatric})</span>
          </button>

          <button
            type="button"
            onClick={() => setSelectedAgeBracket('adult')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              selectedAgeBracket === 'adult'
                ? 'bg-blue-700 text-white border-blue-700 shadow-xs font-bold'
                : 'bg-blue-50 dark:bg-blue-950/50 text-blue-700 dark:text-blue-300 border-blue-200 dark:border-blue-800 hover:bg-blue-100'
            }`}
          >
            <span>Adult (15–64 yrs)</span>
            <span className="font-mono text-[11px] font-bold">({ageBracketStats.adult})</span>
          </button>

          <button
            type="button"
            onClick={() => setSelectedAgeBracket('geriatric')}
            className={`flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold transition cursor-pointer border ${
              selectedAgeBracket === 'geriatric'
                ? 'bg-amber-700 text-white border-amber-700 shadow-xs font-bold'
                : 'bg-amber-50 dark:bg-amber-950/50 text-amber-800 dark:text-amber-300 border-amber-200 dark:border-amber-800 hover:bg-amber-100'
            }`}
          >
            <span>Geriatric (≥65 yrs)</span>
            <span className="font-mono text-[11px] font-bold">({ageBracketStats.geriatric})</span>
          </button>

          {selectedAgeBracket !== 'all' && (
            <button
              type="button"
              onClick={() => setSelectedAgeBracket('all')}
              className="text-xs text-teal-700 dark:text-teal-400 hover:underline font-medium ml-1 cursor-pointer"
            >
              Reset Age Filter
            </button>
          )}
        </div>

        <div className="flex flex-col md:flex-row gap-3">
          {/* Search Input */}
          <div className="relative flex-1 flex items-center">
            <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder={t.searchDirectoryPlaceholder}
              className="w-full pl-10 pr-24 py-2.5 text-xs sm:text-sm bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 rounded-xl text-slate-900 dark:text-white placeholder-slate-400 focus:outline-none focus:ring-2 focus:ring-teal-500"
            />
            <div className="absolute right-2 top-1/2 -translate-y-1/2 flex items-center gap-1">
              {searchQuery && (
                <button
                  type="button"
                  onClick={() => setSearchQuery('')}
                  className="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 p-1"
                  title="Clear search"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
              <button
                type="button"
                onClick={() => setShowCameraScanner(true)}
                className="flex items-center gap-1 px-2 py-1 rounded-lg bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 hover:bg-teal-100 text-[11px] font-semibold border border-teal-200 dark:border-teal-800 transition cursor-pointer"
                title="Open camera to scan barcode"
              >
                <ScanLine className="w-3 h-3 text-teal-600 dark:text-teal-400" />
                <span className="hidden sm:inline">{t.scanCameraShortcut}</span>
              </button>
            </div>
          </div>

          {/* Filter Dropdowns */}
          <div className="flex flex-wrap items-center gap-2">
            {/* Village Filter */}
            <select
              value={selectedVillage}
              onChange={(e) => setSelectedVillage(e.target.value)}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
            >
              <option value="all">{t.allCommunities}</option>
              {uniqueVillages.map((v) => (
                <option key={v} value={v}>
                  {v}
                </option>
              ))}
            </select>

            {/* Condition Filter */}
            <select
              value={selectedCondition}
              onChange={(e) => setSelectedCondition(e.target.value)}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
            >
              <option value="all">{t.allConditions}</option>
              {uniqueConditions.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>

            {/* Gender Filter */}
            <select
              value={selectedGender}
              onChange={(e) => setSelectedGender(e.target.value)}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
            >
              <option value="all">{t.allGenders}</option>
              <option value="female">Female</option>
              <option value="male">Male</option>
              <option value="other">Other</option>
            </select>

            {/* Sort Dropdown */}
            <select
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as any)}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 font-medium"
            >
              <option value="name">Sort: Full Name</option>
              <option value="clinicNumber">Sort: Clinic #</option>
              <option value="age">Sort: Age</option>
              <option value="recent">Sort: Recently Registered</option>
            </select>

            {/* Reset Filters */}
            {(searchQuery || selectedVillage !== 'all' || selectedCondition !== 'all' || selectedGender !== 'all') && (
              <button
                type="button"
                onClick={() => {
                  setSearchQuery('');
                  setSelectedVillage('all');
                  setSelectedCondition('all');
                  setSelectedGender('all');
                }}
                className="px-2.5 py-2 text-xs text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/40 rounded-xl transition cursor-pointer font-medium"
              >
                Reset Filters
              </button>
            )}
          </div>
        </div>

        {/* Filter Summary */}
        <div className="flex items-center justify-between text-xs text-slate-500 dark:text-slate-400 pt-1 border-t border-slate-100 dark:border-slate-800">
          <span>
            Showing <strong>{filteredPatients.length}</strong> of {patients.length} registered patients
          </span>
          <span className="font-mono text-[11px] text-teal-600 dark:text-teal-400">
            SQLite Table: patients
          </span>
        </div>
      </div>

      {/* Scanned Barcode Quick Action Card */}
      {scannedHighlightedId && (
        <div className="bg-teal-700 text-white rounded-2xl p-4 shadow-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-xl bg-white/20 flex items-center justify-center shrink-0">
              <ScanLine className="w-5 h-5 text-white" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="font-bold text-sm">
                  Barcode Scanned Successfully!
                </span>
                <span className="text-[10px] font-bold uppercase tracking-wider bg-white/20 px-2 py-0.5 rounded-lg">
                  Instant Match
                </span>
              </div>
              <p className="text-xs text-teal-100 mt-0.5">
                Matched patient record from camera scan. Ready for quick outreach actions:
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => onSelectPatientForConsult(scannedHighlightedId)}
              className="px-3.5 py-1.5 rounded-xl bg-white text-teal-800 font-bold text-xs shadow-xs hover:bg-teal-50 transition cursor-pointer"
            >
              Consult Patient
            </button>
            <button
              type="button"
              onClick={() => {
                const p = patients.find((pt) => pt.id === scannedHighlightedId);
                if (p) setHistoryModalPatient(p);
              }}
              className="px-3 py-1.5 rounded-xl bg-white/20 hover:bg-white/30 text-white font-semibold text-xs transition cursor-pointer"
            >
              View History
            </button>
            <button
              type="button"
              onClick={() => setScannedHighlightedId(null)}
              className="p-1 text-teal-200 hover:text-white cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* Patients Table / List */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
        {/* Bulk Actions In-Table Toolbar Strip */}
        {selectedCount > 0 && (
          <div className="bg-teal-50/90 dark:bg-teal-950/70 border-b border-teal-200 dark:border-teal-800/80 px-4 py-2.5 flex flex-wrap items-center justify-between gap-3 animate-fade-in">
            <div className="flex items-center gap-2.5">
              <span className="w-6 h-6 rounded-md bg-teal-600 text-white flex items-center justify-center text-xs font-bold font-mono">
                {selectedCount}
              </span>
              <span className="text-xs font-bold text-teal-900 dark:text-teal-100">
                {t.bulkSelectedCount.replace('{count}', String(selectedCount))}
              </span>
              <span className="text-xs text-teal-500">·</span>
              <button
                type="button"
                onClick={handleToggleSelectAll}
                className="text-xs text-teal-700 dark:text-teal-300 hover:underline font-semibold cursor-pointer"
              >
                {allFilteredSelected ? t.deselectAll : t.selectAll}
              </button>
              <button
                type="button"
                onClick={handleClearSelection}
                className="text-xs text-slate-500 hover:text-slate-700 dark:hover:text-slate-300 hover:underline cursor-pointer"
              >
                {t.bulkClearSelection}
              </button>
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setShowBulkFollowUpModal(true)}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
              >
                <CalendarPlus className="w-3.5 h-3.5" />
                <span>{t.bulkAssignFollowUp}</span>
              </button>

              <button
                type="button"
                onClick={() => setShowBulkDeleteModal(true)}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>{t.bulkDelete}</span>
              </button>
            </div>
          </div>
        )}

        {filteredPatients.length === 0 ? (
          <div className="p-12 text-center space-y-3">
            <Users className="w-10 h-10 text-slate-300 dark:text-slate-700 mx-auto" />
            <h3 className="text-sm font-semibold text-slate-800 dark:text-slate-200">
              {t.noPatientsFound}
            </h3>
            <p className="text-xs text-slate-500 max-w-sm mx-auto">
              Try adjusting your search query, clearing filters, or register a new patient using the button above.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-[11px] font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">
                  <th className="py-3.5 px-3 w-10 text-center">
                    <input
                      type="checkbox"
                      checked={allFilteredSelected}
                      ref={(el) => {
                        if (el) el.indeterminate = someFilteredSelected;
                      }}
                      onChange={handleToggleSelectAll}
                      title={allFilteredSelected ? t.deselectAll : t.selectAll}
                      className="w-4 h-4 rounded text-teal-600 focus:ring-teal-500 border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-800 cursor-pointer"
                      aria-label="Select all patients"
                    />
                  </th>
                  <th className="py-3.5 px-4">Patient & Clinic ID</th>
                  <th className="py-3.5 px-4">Age / Gender</th>
                  <th className="py-3.5 px-4">Community & Phone</th>
                  <th className="py-3.5 px-4">Clinical Profile</th>
                  <th className="py-3.5 px-4">Visits & Status</th>
                  <th className="py-3.5 px-4 text-right">Quick Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {filteredPatients.map((patient) => {
                  const patientEncounters = encounters.filter((e) => e.patientId === patient.id);
                  const patientFollowUps = followups.filter((f) => f.patientId === patient.id);
                  const queued = preconsultQueue.find((q) => q.patientId === patient.id);
                  const pendingFollowUp = patientFollowUps.find((f) => f.status === 'pending');
                  const isScannedHighlight = patient.id === scannedHighlightedId;
                  const isSelected = selectedPatientIds.has(patient.id);

                  // Evaluate Clinical Risk & Overdue Alerts for this patient
                  const pAlerts = getPatientClinicalAlerts(patient);
                  const hasCriticalAlert = pAlerts.some((a) => a.severity === 'critical');
                  const hasWarningAlert = pAlerts.some((a) => a.severity === 'warning');

                  // Initials
                  const initials = patient.fullName
                    .split(' ')
                    .map((n) => n[0])
                    .join('')
                    .slice(0, 2)
                    .toUpperCase();

                  return (
                    <tr
                      key={patient.id}
                      className={`hover:bg-slate-50/70 dark:hover:bg-slate-800/40 transition-colors ${
                        isSelected
                          ? 'bg-teal-50/70 dark:bg-teal-950/40 ring-1 ring-inset ring-teal-500/30'
                          : isScannedHighlight
                          ? 'bg-teal-50 dark:bg-teal-950/60 ring-2 ring-teal-500 font-medium'
                          : hasCriticalAlert
                          ? 'bg-rose-50/35 dark:bg-rose-950/20 border-l-4 border-l-rose-500'
                          : hasWarningAlert
                          ? 'bg-amber-50/35 dark:bg-amber-950/20 border-l-4 border-l-amber-500'
                          : ''
                      }`}
                    >
                      {/* 0. Row Checkbox */}
                      <td className="py-3.5 px-3 text-center" onClick={(e) => e.stopPropagation()}>
                        <input
                          type="checkbox"
                          checked={isSelected}
                          onChange={(e) => handleToggleSelectPatient(patient.id, e as any)}
                          className="w-4 h-4 rounded text-teal-600 focus:ring-teal-500 border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-800 cursor-pointer"
                          aria-label={`Select ${patient.fullName}`}
                        />
                      </td>

                      {/* 1. Patient & Clinic ID */}
                      <td className="py-3.5 px-4">
                        <div className="flex items-start gap-3">
                          <div className="w-9 h-9 rounded-full bg-teal-100 dark:bg-teal-950/80 text-teal-700 dark:text-teal-300 font-bold flex items-center justify-center shrink-0 text-xs shadow-xs mt-0.5">
                            {initials}
                          </div>
                          <div className="min-w-0">
                            <div className="font-bold text-slate-900 dark:text-white text-sm">
                              {patient.fullName}
                            </div>
                            <div className="flex flex-wrap items-center gap-1.5 mt-0.5">
                              <span className="font-mono text-[10px] font-semibold px-1.5 py-0.2 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                                {patient.clinicNumber}
                              </span>
                              {patient.nationalHealthId && (
                                <span className="font-mono text-[9.5px] px-1.5 py-0.2 rounded bg-teal-50 dark:bg-teal-950 text-teal-800 dark:text-teal-300 border border-teal-200 dark:border-teal-800 font-semibold" title="Identifiant National de Santé (INS)">
                                  INS: {patient.nationalHealthId}
                                </span>
                              )}
                              <span className="text-[10px] text-slate-400 font-mono">
                                {patient.id}
                              </span>
                            </div>

                            {/* Color-Coded Clinical & Overdue Alerts Badges */}
                            {pAlerts.length > 0 && (
                              <div className="flex flex-wrap items-center gap-1.5 mt-2">
                                {pAlerts.map((alt) => (
                                  <span
                                    key={alt.id}
                                    className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-bold border shadow-2xs ${alt.badgeStyle}`}
                                    title={`${alt.title}: ${alt.detail}`}
                                  >
                                    {alt.iconType === 'pulse' && <HeartPulse className="w-3 h-3 shrink-0" />}
                                    {alt.iconType === 'flame' && <Flame className="w-3 h-3 shrink-0" />}
                                    {alt.iconType === 'activity' && <Activity className="w-3 h-3 shrink-0" />}
                                    {alt.iconType === 'clock' && <Clock className="w-3 h-3 shrink-0" />}
                                    {alt.iconType === 'calendar' && <Calendar className="w-3 h-3 shrink-0" />}
                                    {alt.iconType === 'warning' && <AlertTriangle className="w-3 h-3 shrink-0" />}
                                    <span>{alt.title}</span>
                                    <span className="opacity-80 font-mono font-medium">({alt.detail})</span>
                                  </span>
                                ))}
                              </div>
                            )}
                          </div>
                        </div>
                      </td>

                      {/* 2. Age / Gender & Age Bracket Badge */}
                      <td className="py-3.5 px-4 whitespace-nowrap text-slate-700 dark:text-slate-300">
                        <div className="flex items-center gap-1">
                          <span className="font-bold text-slate-900 dark:text-white">{patient.age}y</span>
                          <span className="text-slate-400 mx-1">·</span>
                          <span className="capitalize">{patient.gender}</span>
                        </div>
                        <div className="mt-1">
                          <span className={`inline-block text-[10px] font-mono px-1.5 py-0.2 rounded font-semibold ${
                            patient.age < 15
                              ? 'bg-purple-100 dark:bg-purple-950 text-purple-800 dark:text-purple-300 border border-purple-200 dark:border-purple-800'
                              : patient.age >= 65
                              ? 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300 border border-amber-200 dark:border-amber-800'
                              : 'bg-blue-100 dark:bg-blue-950 text-blue-800 dark:text-blue-300 border border-blue-200 dark:border-blue-800'
                          }`}>
                            {patient.age < 15 ? 'Pediatric (<15)' : patient.age >= 65 ? 'Geriatric (≥65)' : 'Adult (15–64)'}
                          </span>
                        </div>
                      </td>

                      {/* 3. Community & Phone */}
                      <td className="py-3.5 px-4 text-slate-700 dark:text-slate-300">
                        <div className="flex items-center gap-1.5 font-medium">
                          <MapPin className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                          <span>{patient.village}</span>
                        </div>
                        <div className="flex items-center gap-1.5 text-[11px] text-slate-500 mt-0.5 font-mono">
                          <Phone className="w-3 h-3 text-slate-400 shrink-0" />
                          <span>{patient.phone}</span>
                        </div>
                      </td>

                      {/* 4. Clinical Profile (Allergies & Conditions) */}
                      <td className="py-3.5 px-4">
                        <div className="space-y-1 max-w-xs">
                          {patient.chronicConditions && patient.chronicConditions.length > 0 ? (
                            <div className="flex flex-wrap gap-1">
                              {patient.chronicConditions.map((cond) => (
                                <span
                                  key={cond}
                                  className="px-1.5 py-0.5 rounded text-[10px] font-semibold bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 border border-blue-200 dark:border-blue-800/60"
                                >
                                  {cond}
                                </span>
                              ))}
                            </div>
                          ) : (
                            <span className="text-[11px] text-slate-400 italic">No chronic illness</span>
                          )}

                          {patient.knownAllergies && patient.knownAllergies.length > 0 && (
                            <div className="flex items-center gap-1 text-[10px] text-rose-600 dark:text-rose-400 font-medium">
                              <ShieldAlert className="w-3 h-3 shrink-0" />
                              <span>Allergy: {patient.knownAllergies.join(', ')}</span>
                            </div>
                          )}
                        </div>
                      </td>

                      {/* 5. Visits & Status */}
                      <td className="py-3.5 px-4 whitespace-nowrap">
                        <div className="space-y-1">
                          <div className="flex items-center gap-1.5">
                            <span className="font-semibold text-slate-900 dark:text-white">
                              {patientEncounters.length}
                            </span>
                            <span className="text-slate-500">
                              {patientEncounters.length === 1 ? 'visit' : 'visits'}
                            </span>
                            {patientEncounters.length > 0 && (
                              <span className="text-[10px] text-slate-400">
                                ({patientEncounters[0].date})
                              </span>
                            )}
                          </div>

                          {/* Acuity / Triage Badge if queued */}
                          {queued && (
                            <div>
                              <span
                                className={`text-[9px] font-bold uppercase tracking-wider px-2 py-0.5 rounded-full ${
                                  queued.triageAcuity === 'emergency'
                                    ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                                    : queued.triageAcuity === 'urgent'
                                    ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                                    : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                                }`}
                              >
                                In Triage ({queued.triageAcuity})
                              </span>
                            </div>
                          )}

                          {/* Pending Follow-Up badge */}
                          {pendingFollowUp && !queued && (
                            <div className="text-[10px] text-blue-600 dark:text-blue-400 flex items-center gap-1 font-medium">
                              <Clock className="w-3 h-3" />
                              <span>Revisit: {pendingFollowUp.dueDate}</span>
                            </div>
                          )}
                        </div>
                      </td>

                      {/* 6. Quick Actions Column */}
                      <td className="py-3.5 px-4 text-right whitespace-nowrap">
                        <div className="flex items-center justify-end gap-1.5">
                          {/* Patient Overview Hub */}
                          <button
                            type="button"
                            onClick={() => setSelectedOverviewPatient(patient)}
                            title="Open Patient Overview & Medical History Hub"
                            className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 transition cursor-pointer"
                          >
                            <Eye className="w-3.5 h-3.5" />
                          </button>

                          {/* Consult Patient Button */}
                          <button
                            type="button"
                            onClick={() => onSelectPatientForConsult(patient.id)}
                            title="Open patient in Doctor Consultation workstation"
                            className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white font-semibold text-xs transition cursor-pointer shadow-xs"
                          >
                            <Stethoscope className="w-3.5 h-3.5" />
                            <span>{t.consultPatient}</span>
                          </button>

                          {/* View Encounter History */}
                          <button
                            type="button"
                            onClick={() => setHistoryModalPatient(patient)}
                            title="View patient's clinical encounter history and past notes"
                            className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 transition cursor-pointer"
                          >
                            <History className="w-3.5 h-3.5" />
                          </button>

                          {/* Print Full Encounter History PDF Summary */}
                          <button
                            type="button"
                            onClick={() => setPdfModalPatient(patient)}
                            title={t.pdfSummaryTooltip || 'Print formatted PDF summary of entire encounter history'}
                            className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:text-teal-600 dark:hover:text-teal-400 hover:border-teal-500 transition cursor-pointer"
                          >
                            <Printer className="w-3.5 h-3.5" />
                          </button>

                          {/* Issue Official MINSANTE Document Template */}
                          {onNavigateToTemplates && (
                            <button
                              type="button"
                              onClick={() => onNavigateToTemplates(patient.id)}
                              title="Issue Official MINSANTE Certificate / Lab Slip"
                              className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:text-teal-600 dark:hover:text-teal-400 hover:border-teal-500 transition cursor-pointer"
                            >
                              <FileText className="w-3.5 h-3.5" />
                            </button>
                          )}

                          {/* Schedule Follow-up */}
                          <button
                            type="button"
                            onClick={() => setScheduleFollowUpPatient(patient)}
                            title="Schedule follow-up phone check or field revisit"
                            className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 transition cursor-pointer"
                          >
                            <CalendarPlus className="w-3.5 h-3.5" />
                          </button>

                          {/* View QR Health Pass */}
                          <button
                            type="button"
                            onClick={() => setQrModalPatient(patient)}
                            title="View / Print Patient QR Health Card"
                            className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 transition cursor-pointer"
                          >
                            <QrCode className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* MODAL 1: Encounter History Modal */}
      {historyModalPatient && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-3xl w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 max-h-[90vh] flex flex-col">
            {/* Header */}
            <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2.5">
                <div className="w-8 h-8 rounded-lg bg-teal-50 dark:bg-teal-950 text-teal-600 dark:text-teal-400 flex items-center justify-center">
                  <History className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-slate-900 dark:text-white">
                    {t.encounterHistoryTitle} — {historyModalPatient.fullName}
                  </h3>
                  <div className="text-xs text-slate-500 font-mono mt-0.5">
                    {historyModalPatient.clinicNumber} · {historyModalPatient.village} · {historyModalPatient.phone}
                  </div>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setPdfModalPatient(historyModalPatient)}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
                  title={t.pdfSummaryTooltip || 'Print formatted PDF summary of entire encounter history'}
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>{t.printPdfSummary || 'Print History (PDF)'}</span>
                </button>
                <button
                  type="button"
                  onClick={() => setHistoryModalPatient(null)}
                  className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
            </div>

            {/* Content List */}
            <div className="flex-1 overflow-y-auto py-4 space-y-4">
              {encounters.filter((e) => e.patientId === historyModalPatient.id).length > 0 && (
                <div className="p-3 bg-teal-50 dark:bg-teal-950/40 rounded-xl border border-teal-200 dark:border-teal-900/60 flex items-center justify-between flex-wrap gap-2 text-xs">
                  <div className="flex items-center gap-2">
                    <FileText className="w-4 h-4 text-teal-600 dark:text-teal-400 shrink-0" />
                    <span className="text-teal-950 dark:text-teal-200 font-medium">
                      Complete longitudinal record with <strong>{encounters.filter((e) => e.patientId === historyModalPatient.id).length} encounter(s)</strong> available for printing or PDF export.
                    </span>
                  </div>
                  <button
                    type="button"
                    onClick={() => setPdfModalPatient(historyModalPatient)}
                    className="flex items-center gap-1.5 px-3 py-1 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold transition cursor-pointer shadow-2xs"
                  >
                    <Printer className="w-3.5 h-3.5" />
                    <span>Print PDF Summary</span>
                  </button>
                </div>
              )}

              {encounters.filter((e) => e.patientId === historyModalPatient.id).length === 0 ? (
                <div className="text-center py-10 space-y-3">
                  <FileText className="w-8 h-8 text-slate-300 dark:text-slate-700 mx-auto" />
                  <p className="text-xs text-slate-500">
                    {t.noEncountersYet}
                  </p>
                  <button
                    type="button"
                    onClick={() => {
                      setHistoryModalPatient(null);
                      onSelectPatientForConsult(historyModalPatient.id);
                    }}
                    className="px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold cursor-pointer"
                  >
                    Start First Clinical Encounter
                  </button>
                </div>
              ) : (
                encounters
                  .filter((e) => e.patientId === historyModalPatient.id)
                  .map((enc) => (
                    <div
                      key={enc.id}
                      className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 space-y-3"
                    >
                      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-slate-200 dark:border-slate-700/60 pb-2.5">
                        <div>
                          <div className="flex items-center gap-2">
                            <span className="font-bold text-sm text-slate-900 dark:text-white">
                              {enc.primaryDiagnosis}
                            </span>
                            {enc.secondaryDiagnosis && (
                              <span className="text-xs text-slate-500">
                                ({enc.secondaryDiagnosis})
                              </span>
                            )}
                          </div>
                          <div className="text-xs text-slate-500 mt-0.5">
                            <span>Date: {enc.date}</span>
                            <span className="mx-1.5">·</span>
                            <span>Clinician: {enc.clinicianName} ({enc.clinicianRole})</span>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={() => onOpenEncounterSlip(enc)}
                          className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-medium cursor-pointer transition"
                        >
                          <Printer className="w-3.5 h-3.5 text-teal-600" />
                          <span>{t.printDischargeSlip}</span>
                        </button>
                      </div>

                      {/* Chief Complaint & Exam Notes */}
                      <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
                        <div>
                          <span className="font-semibold text-slate-500 block mb-0.5">Chief Complaint:</span>
                          <span className="text-slate-800 dark:text-slate-200">{enc.chiefComplaint}</span>
                        </div>
                        <div>
                          <span className="font-semibold text-slate-500 block mb-0.5">Examination Findings:</span>
                          <span className="text-slate-800 dark:text-slate-200">{enc.examinationNotes}</span>
                        </div>
                      </div>

                      {/* Recorded Vitals Ribbon */}
                      {enc.vitals && (
                        <div className="pt-2 border-t border-slate-200 dark:border-slate-700/60 flex flex-wrap gap-3 text-xs font-mono text-slate-600 dark:text-slate-300">
                          {enc.vitals.systolicBp && enc.vitals.diastolicBp && (
                            <span className="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded">
                              BP: {enc.vitals.systolicBp}/{enc.vitals.diastolicBp} mmHg
                            </span>
                          )}
                          {enc.vitals.heartRate && (
                            <span className="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded">
                              HR: {enc.vitals.heartRate} bpm
                            </span>
                          )}
                          {enc.vitals.temperatureC && (
                            <span className="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded">
                              Temp: {enc.vitals.temperatureC}°C
                            </span>
                          )}
                          {enc.vitals.bloodGlucoseMgDl && (
                            <span className="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded">
                              Glucose: {enc.vitals.bloodGlucoseMgDl} mg/dL
                            </span>
                          )}
                          {enc.vitals.weightKg && (
                            <span className="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded">
                              Weight: {enc.vitals.weightKg} kg
                            </span>
                          )}
                        </div>
                      )}

                      {/* Prescriptions & Lab tests */}
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-1 text-xs">
                        {/* Prescriptions */}
                        {enc.prescriptions && enc.prescriptions.length > 0 && (
                          <div className="p-2.5 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 space-y-1">
                            <span className="font-semibold text-teal-700 dark:text-teal-400 flex items-center gap-1">
                              <Pill className="w-3.5 h-3.5" />
                              <span>Prescriptions Dispensed ({enc.prescriptions.length})</span>
                            </span>
                            {enc.prescriptions.map((rx, idx) => (
                              <div key={idx} className="text-[11px] text-slate-600 dark:text-slate-300">
                                • {rx.medicationName} ({rx.dosage}, {rx.frequency}) — Qty: {rx.quantityDispensed}
                              </div>
                            ))}
                          </div>
                        )}

                        {/* Lab Tests */}
                        {enc.labTests && enc.labTests.length > 0 && (
                          <div className="p-2.5 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 space-y-1">
                            <span className="font-semibold text-teal-700 dark:text-teal-400 flex items-center gap-1">
                              <TestTube2 className="w-3.5 h-3.5" />
                              <span>Lab Tests Conducted ({enc.labTests.length})</span>
                            </span>
                            {enc.labTests.map((lt) => (
                              <div key={lt.id} className="text-[11px] text-slate-600 dark:text-slate-300">
                                • {lt.testName}: <strong>{lt.result}</strong>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                    </div>
                  ))
              )}
            </div>

            {/* Footer */}
            <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex justify-between items-center">
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    const pId = historyModalPatient.id;
                    setHistoryModalPatient(null);
                    onSelectPatientForConsult(pId);
                  }}
                  className="px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold cursor-pointer"
                >
                  {t.consultPatient}
                </button>

                <button
                  type="button"
                  onClick={() => setPdfModalPatient(historyModalPatient)}
                  className="flex items-center gap-1.5 px-4 py-2 rounded-xl border border-teal-600 text-teal-600 dark:text-teal-400 hover:bg-teal-50 dark:hover:bg-teal-950 text-xs font-semibold cursor-pointer transition-colors"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>{t.printFullPdfSummary || 'Print Formatted PDF Summary'}</span>
                </button>
              </div>

              <button
                type="button"
                onClick={() => setHistoryModalPatient(null)}
                className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 text-xs font-semibold cursor-pointer"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL 2: Schedule Follow-Up Modal */}
      {scheduleFollowUpPatient && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-md w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <CalendarPlus className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Schedule Follow-Up Revisit
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setScheduleFollowUpPatient(null)}
                className="p-1 text-slate-400 hover:text-slate-600"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="text-xs text-slate-600 dark:text-slate-300 bg-slate-50 dark:bg-slate-800/50 p-3 rounded-xl border border-slate-200 dark:border-slate-700">
              <span className="font-semibold text-slate-900 dark:text-white block">
                {scheduleFollowUpPatient.fullName}
              </span>
              <span className="text-[11px] text-slate-500 font-mono">
                {scheduleFollowUpPatient.clinicNumber} · {scheduleFollowUpPatient.phone} · {scheduleFollowUpPatient.village}
              </span>
            </div>

            <form onSubmit={handleCreateFollowUp} className="space-y-4 text-xs">
              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Due Revisit Date *
                </label>
                <input
                  type="date"
                  required
                  value={followUpDate}
                  onChange={(e) => setFollowUpDate(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Reason for Follow-Up / Clinical Goals *
                </label>
                <textarea
                  rows={3}
                  required
                  value={followUpReason}
                  onChange={(e) => setFollowUpReason(e.target.value)}
                  placeholder="e.g. Check blood pressure stability, review medication tolerance, wound inspection..."
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Assigned Healthcare Worker
                </label>
                <select
                  value={followUpStaff}
                  onChange={(e) => setFollowUpStaff(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                >
                  <option value="Dr. Michael Chen">Dr. Michael Chen</option>
                  <option value="Nurse Beatrice">Nurse Beatrice</option>
                  <option value="Community Health Officer">Community Health Officer</option>
                </select>
              </div>

              <div className="pt-2 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setScheduleFollowUpPatient(null)}
                  className="px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 font-semibold"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white font-semibold shadow-xs"
                >
                  Save to Follow-Up Queue
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 3: Quick Patient Registration Modal */}
      {showNewPatientModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-4 max-h-[92vh] overflow-y-auto">
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <UserPlus className="w-5 h-5 text-teal-600" />
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  Register New Outreach Patient
                </h3>
              </div>
              <button
                type="button"
                onClick={closeRegistration}
                className="p-1 text-slate-400 hover:text-slate-600"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {apiWriteError && (
              <div role="alert" className="p-3 rounded-lg bg-rose-50 border border-rose-200 text-rose-800 text-xs">
                {apiWriteError}
              </div>
            )}

            <form noValidate onSubmit={handleRegisterNewPatient} className="space-y-4 text-xs">
              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Full Legal Name *
                </label>
                <input
                  type="text"
                  required
                  aria-label="Full Legal Name"
                  {...regFe.fieldProps('newName')}
                  value={newName}
                  onChange={(e) => { setNewName(e.target.value); regFe.clearField('newName'); }}
                  placeholder="e.g. Fatima Diallo"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
                <regFe.ErrorFor name="newName" />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Age (Years) *
                  </label>
                  <input
                    type="number"
                    min="0"
                    max="125"
                    required
                    aria-label="Age (Years)"
                    {...regFe.fieldProps('newAge')}
                    value={Number.isNaN(newAge) ? '' : newAge}
                    onChange={(e) => setNewAge(parseInt(e.target.value, 10))}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                  />
                  <regFe.ErrorFor name="newAge" />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Gender *
                  </label>
                  <select
                    value={newGender}
                    onChange={(e) => setNewGender(e.target.value as any)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                  >
                    <option value="female">Female</option>
                    <option value="male">Male</option>
                    <option value="other">Other</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Phone Number
                  </label>
                  <input
                    type="text"
                    value={newPhone}
                    onChange={(e) => setNewPhone(e.target.value)}
                    placeholder="+1 555-..."
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Village / Community *
                  </label>
                  <input
                    type="text"
                    required
                    aria-label="Village / Community"
                    {...regFe.fieldProps('newVillage')}
                    value={newVillage}
                    onChange={(e) => { setNewVillage(e.target.value); regFe.clearField('newVillage'); }}
                    placeholder="e.g. Riverside Village"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                  />
                  <regFe.ErrorFor name="newVillage" />
                </div>
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Emergency Contact (Name & Phone)
                </label>
                <input
                  type="text"
                  value={newEmergencyContact}
                  onChange={(e) => setNewEmergencyContact(e.target.value)}
                  placeholder="e.g. Brother: Ali Diallo (+1 555-987-6543)"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Chronic Conditions (comma separated)
                </label>
                <input
                  type="text"
                  value={newConditions}
                  onChange={(e) => setNewConditions(e.target.value)}
                  placeholder="e.g. Hypertension, Diabetes, Asthma"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Known Drug Allergies (comma separated)
                </label>
                <input
                  type="text"
                  value={newAllergies}
                  onChange={(e) => setNewAllergies(e.target.value)}
                  placeholder="e.g. Penicillin, Sulfa drugs"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div className="pt-2 flex justify-end gap-2 border-t border-slate-100 dark:border-slate-800">
                <button
                  type="button"
                  onClick={closeRegistration}
                  className="px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 font-semibold"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={regSubmit.busy}
                  aria-busy={regSubmit.busy}
                  className="px-4 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 disabled:opacity-60 text-white font-semibold shadow-xs"
                >
                  {regSubmit.busy ? savingLabel(language) : 'Save to SQLite Registry'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 4: QR Health Pass */}
      {qrModalPatient && (
        <PatientQRCodeModal
          patient={qrModalPatient}
          language={language}
          onClose={() => setQrModalPatient(null)}
        />
      )}

      {/* MODAL 5: Camera Barcode Scanner Modal */}
      {showCameraScanner && (
        <CameraBarcodeScannerModal
          language={language}
          onPatientDetected={handlePatientDetectedFromBarcode}
          onClose={() => setShowCameraScanner(false)}
        />
      )}

      {/* MODAL 6: Bulk Follow-Up Assignment Modal */}
      {showBulkFollowUpModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-xl w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-4 max-h-[92vh] overflow-y-auto">
            {/* Modal Header */}
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800">
              <div className="flex items-center gap-2.5">
                <div className="w-8 h-8 rounded-lg bg-teal-50 dark:bg-teal-950 text-teal-600 dark:text-teal-400 flex items-center justify-center">
                  <CalendarPlus className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-slate-900 dark:text-white">
                    {t.bulkFollowUpModalTitle}
                  </h3>
                  <p className="text-xs text-slate-500">
                    {t.bulkFollowUpModalSubtitle.replace('{count}', String(selectedCount))}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowBulkFollowUpModal(false)}
                className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Selected Patients Summary Chips */}
            <div className="p-3 bg-slate-50 dark:bg-slate-800/60 rounded-xl border border-slate-200 dark:border-slate-700/80 space-y-2">
              <div className="flex items-center justify-between text-[11px] font-semibold text-slate-600 dark:text-slate-300">
                <span>Selected Patient Cohort ({selectedPatientsList.length})</span>
                <span className="font-mono text-[10px] text-teal-600 dark:text-teal-400">SQLite Target: follow_up_records</span>
              </div>
              <div className="flex flex-wrap gap-1.5 max-h-24 overflow-y-auto pr-1">
                {selectedPatientsList.map((p) => (
                  <span
                    key={p.id}
                    className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-medium bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-200"
                  >
                    <span>{p.fullName}</span>
                    <span className="text-slate-400 font-mono">({p.clinicNumber})</span>
                  </span>
                ))}
              </div>
            </div>

            {/* Quick Campaign Presets */}
            <div className="space-y-1.5">
              <label className="block text-[11px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">
                Outreach Campaign Presets
              </label>
              <div className="flex flex-wrap gap-1.5">
                <button
                  type="button"
                  onClick={() =>
                    applyCampaignPreset(
                      'Hypertension Cohort Recheck',
                      'Check blood pressure stability, review medication tolerance, and re-assess lifestyle changes.',
                      7
                    )
                  }
                  className="px-2.5 py-1 rounded-lg text-xs bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950 text-slate-700 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-300 border border-slate-200 dark:border-slate-700 transition cursor-pointer"
                >
                  Hypertension Cohort
                </button>
                <button
                  type="button"
                  onClick={() =>
                    applyCampaignPreset(
                      'Pediatric Fever & Malnutrition',
                      'Review fever resolution, weight progression, and finish oral antibiotic/antimalarial course.',
                      5
                    )
                  }
                  className="px-2.5 py-1 rounded-lg text-xs bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950 text-slate-700 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-300 border border-slate-200 dark:border-slate-700 transition cursor-pointer"
                >
                  Pediatric Follow-Up
                </button>
                <button
                  type="button"
                  onClick={() =>
                    applyCampaignPreset(
                      'Diabetes Glucose Monitoring',
                      'Fasting blood glucose verification, test foot sensation, and dispense next monthly refill batch.',
                      14
                    )
                  }
                  className="px-2.5 py-1 rounded-lg text-xs bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950 text-slate-700 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-300 border border-slate-200 dark:border-slate-700 transition cursor-pointer"
                >
                  Diabetes Group
                </button>
                <button
                  type="button"
                  onClick={() =>
                    applyCampaignPreset(
                      'Post-Malaria Resolution',
                      'Verify full recovery, test hemoglobin, and assess potential household mosquito net coverage.',
                      7
                    )
                  }
                  className="px-2.5 py-1 rounded-lg text-xs bg-slate-100 dark:bg-slate-800 hover:bg-teal-50 dark:hover:bg-teal-950 text-slate-700 dark:text-slate-300 hover:text-teal-700 dark:hover:text-teal-300 border border-slate-200 dark:border-slate-700 transition cursor-pointer"
                >
                  Malaria Recovery
                </button>
              </div>
            </div>

            {/* Follow-Up Form */}
            <form onSubmit={handleExecuteBulkFollowUp} className="space-y-3.5 text-xs">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.bulkGroupNameLabel}
                  </label>
                  <input
                    type="text"
                    value={bulkGroupName}
                    onChange={(e) => setBulkGroupName(e.target.value)}
                    placeholder={t.bulkGroupNamePlaceholder}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.bulkDueDateLabel}
                  </label>
                  <input
                    type="date"
                    required
                    value={bulkFollowUpDate}
                    onChange={(e) => setBulkFollowUpDate(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                  />
                </div>
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  {t.bulkReasonLabel}
                </label>
                <textarea
                  rows={2}
                  required
                  value={bulkFollowUpReason}
                  onChange={(e) => setBulkFollowUpReason(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.bulkStaffLabel}
                  </label>
                  <select
                    value={bulkFollowUpStaff}
                    onChange={(e) => setBulkFollowUpStaff(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                  >
                    <option value="Dr. Michael Chen">Dr. Michael Chen</option>
                    <option value="Nurse Beatrice">Nurse Beatrice</option>
                    <option value="Community Health Officer">Community Health Officer</option>
                  </select>
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.bulkInitialNoteLabel}
                  </label>
                  <input
                    type="text"
                    value={bulkFollowUpNote}
                    onChange={(e) => setBulkFollowUpNote(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white"
                  />
                </div>
              </div>

              {/* Action Buttons */}
              <div className="pt-3 flex justify-end gap-2 border-t border-slate-100 dark:border-slate-800">
                <button
                  type="button"
                  onClick={() => setShowBulkFollowUpModal(false)}
                  className="px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 font-semibold cursor-pointer"
                >
                  {t.bulkCancel}
                </button>
                <button
                  type="submit"
                  className="flex items-center gap-1.5 px-4 py-2 rounded-lg bg-teal-600 hover:bg-teal-700 text-white font-semibold shadow-xs cursor-pointer"
                >
                  <CalendarPlus className="w-4 h-4" />
                  <span>{t.bulkConfirmFollowUpBtn.replace('{count}', String(selectedCount))}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL 7: Bulk Delete Confirmation Modal */}
      {showBulkDeleteModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full p-6 shadow-2xl border border-rose-200 dark:border-rose-900/60 space-y-4">
            {/* Modal Header */}
            <div className="flex items-center gap-3 pb-3 border-b border-rose-100 dark:border-rose-950">
              <div className="w-10 h-10 rounded-xl bg-rose-100 dark:bg-rose-950/80 text-rose-600 dark:text-rose-400 flex items-center justify-center shrink-0">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div className="flex-1">
                <h3 className="text-base font-bold text-slate-900 dark:text-white">
                  {t.bulkDeleteModalTitle}
                </h3>
                <span className="text-xs text-rose-600 dark:text-rose-400 font-semibold">
                  Irreversible Local SQLite Operation
                </span>
              </div>
              <button
                type="button"
                onClick={() => setShowBulkDeleteModal(false)}
                className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Warning Message */}
            <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
              {t.bulkDeleteWarning.replace('{count}', String(selectedCount))}
            </p>

            {/* List of Patients to be Deleted */}
            <div className="bg-rose-50/50 dark:bg-rose-950/20 border border-rose-200 dark:border-rose-900/40 rounded-xl p-3 max-h-36 overflow-y-auto space-y-1.5">
              <span className="text-[11px] font-bold text-rose-700 dark:text-rose-300 block mb-1">
                Patients to be deleted ({selectedPatientsList.length}):
              </span>
              {selectedPatientsList.map((p) => (
                <div key={p.id} className="flex items-center justify-between text-xs text-slate-800 dark:text-slate-200">
                  <span className="font-semibold">{p.fullName}</span>
                  <span className="font-mono text-[11px] text-slate-500">{p.clinicNumber} · {p.village}</span>
                </div>
              ))}
            </div>

            {/* Audit notice */}
            <div className="text-[11px] text-slate-500 bg-slate-50 dark:bg-slate-800/50 p-2.5 rounded-lg border border-slate-200 dark:border-slate-700/60 font-mono">
              PostgreSQL Sync Action: <span className="text-rose-600 dark:text-rose-400">DELETE FROM patients WHERE id IN (...)</span>
            </div>

            {/* Action Buttons */}
            <div className="pt-2 flex justify-end gap-2 border-t border-slate-100 dark:border-slate-800">
              <button
                type="button"
                onClick={() => setShowBulkDeleteModal(false)}
                className="px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 text-xs font-semibold cursor-pointer"
              >
                {t.bulkCancel}
              </button>
              <button
                type="button"
                onClick={handleExecuteBulkDelete}
                className="flex items-center gap-1.5 px-4 py-2 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold shadow-xs cursor-pointer"
              >
                <Trash2 className="w-4 h-4" />
                <span>{t.bulkDeleteConfirmBtn.replace('{count}', String(selectedCount))}</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Floating Sticky Bulk Actions Dock when records selected */}
      {selectedCount > 0 && (
        <div className="fixed bottom-6 left-1/2 -translate-x-1/2 z-40 bg-slate-900/95 dark:bg-slate-800/95 text-white backdrop-blur-md px-4 sm:px-5 py-3 rounded-2xl shadow-2xl border border-slate-700/80 flex items-center gap-3 sm:gap-4 max-w-xl w-[92%] sm:w-auto animate-fade-in">
          <div className="flex items-center gap-2 pr-2 border-r border-slate-700">
            <span className="w-6 h-6 rounded-md bg-teal-500 text-white flex items-center justify-center text-xs font-bold font-mono shrink-0">
              {selectedCount}
            </span>
            <span className="text-xs font-semibold whitespace-nowrap hidden sm:inline">
              {t.bulkSelectedCount.replace('{count}', String(selectedCount))}
            </span>
          </div>

          <div className="flex items-center gap-2 flex-1 sm:flex-initial justify-end">
            <button
              type="button"
              onClick={() => setShowBulkFollowUpModal(true)}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-teal-600 hover:bg-teal-500 text-white text-xs font-semibold shadow-xs transition cursor-pointer whitespace-nowrap"
            >
              <CalendarPlus className="w-3.5 h-3.5 shrink-0" />
              <span>{t.bulkAssignFollowUp}</span>
            </button>

            <button
              type="button"
              onClick={() => setShowBulkDeleteModal(true)}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-rose-600 hover:bg-rose-500 text-white text-xs font-semibold shadow-xs transition cursor-pointer whitespace-nowrap"
            >
              <Trash2 className="w-3.5 h-3.5 shrink-0" />
              <span>{t.bulkDelete}</span>
            </button>

            <button
              type="button"
              onClick={handleClearSelection}
              className="p-1.5 text-slate-400 hover:text-white rounded-lg hover:bg-slate-800 transition cursor-pointer shrink-0"
              title={t.bulkClearSelection}
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* MODAL 8: Patient History PDF Summary Modal */}
      {pdfModalPatient && (
        <PatientHistoryPdfModal
          patient={pdfModalPatient}
          encounters={encounters}
          followUps={followups}
          language={language}
          onClose={() => setPdfModalPatient(null)}
        />
      )}
    </div>
  );
};
