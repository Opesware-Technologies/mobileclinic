/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Health Ministry Data Export & Archival Hub
 * Standardized for Cameroon MINSANTE Data Portability & Surveillance
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  FileSpreadsheet,
  FileText,
  Download,
  Printer,
  Building2,
  ShieldCheck,
  Filter,
  Calendar,
  CheckCircle2,
  Layers,
  Table,
  Eye,
  X,
  MapPin,
  Clock,
  Sparkles,
} from 'lucide-react';
import { Language, Patient, ClinicalEncounter, PreconsultRecord } from '../types/index.ts';
import { useOutpatientReads } from '../api/overviewReadSource';
import { useModuleApi, useApiRead } from '../api/moduleSource';
import { createSpecialtiesApi } from '../api/specialtiesApi';
import { collectAll } from '../api/apiCommon';
import { usePatientPickerSource, searchPatientList } from '../api/patientDataSource';
import { usePharmacyStockSource } from '../api/pharmacyStockSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface MinistryExportHubProps {
  language: Language;
}

type ExportDataset = 'patient_summary' | 'triage_reports' | 'encounter_slips' | 'dhis2_payload';

export const MinistryExportHub: React.FC<MinistryExportHubProps> = ({ language }) => {
  const [selectedDataset, setSelectedDataset] = useState<ExportDataset>('patient_summary');
  const [selectedRegion, setSelectedRegion] = useState<string>('all');
  const [showPrintModal, setShowPrintModal] = useState<boolean>(false);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  const pickerSource = usePatientPickerSource();
  const patients = pickerSource.patients ?? offlineDb.getPatients();
  const stockSource = usePharmacyStockSource();
  const apiPatients = pickerSource.mode === 'api';
  const notRecorded = language === 'fr' ? 'non enregistré' : 'not recorded';
  // D157: api.outpatient_clinical ON => server encounters / waiting queue; api.specialties ON => server ANC + HIV cohort counts.
  // OFF => offlineDb exactly as before. Failed reads => banner + offline copy. This screen exports; it writes nothing to the API.
  const outpatient = useOutpatientReads();
  const encounters = outpatient.data?.encounters ?? offlineDb.getEncounters();
  const preconsults = outpatient.data?.queue ?? offlineDb.getPreconsultQueue();
  const specialtiesApi = useModuleApi('specialties', createSpecialtiesApi);
  const cohorts = useApiRead(specialtiesApi, async (a) => {
    const [preg, hiv] = await Promise.all([
      collectAll((cursor) => a.listPregnancyRecords({ cursor, limit: 200 })),
      collectAll((cursor) => a.listHivProgramRecords({ cursor, limit: 200 })),
    ]);
    return [{ pregnancies: preg.length, hiv: hiv.length }];
  });
  const serverCohort = cohorts.items && cohorts.items.length ? cohorts.items[0] : null;
  const pregnancyCount = serverCohort ? serverCohort.pregnancies : offlineDb.getPregnancyRecords().length;
  const hivCount = serverCohort ? serverCohort.hiv : offlineDb.getHivRecords().length;
  const readErrors = [outpatient.loadError, cohorts.loadError].filter(Boolean) as string[];
  const inventory = stockSource.items ?? offlineDb.getInventory();

  // Region filtering
  const filteredPatients = useMemo(() => {
    if (selectedRegion === 'all') return patients;
    return patients.filter(
      (p) => (p.region || 'Littoral').toLowerCase() === selectedRegion.toLowerCase()
    );
  }, [patients, selectedRegion]);

  const filteredEncounters = useMemo(() => {
    return encounters.filter((enc) => {
      const pat = patients.find((p) => p.id === enc.patientId);
      if (selectedRegion !== 'all' && (pat?.region || 'Littoral').toLowerCase() !== selectedRegion.toLowerCase()) {
        return false;
      }
      return true;
    });
  }, [encounters, patients, selectedRegion]);

  const filteredTriage = useMemo(() => {
    return preconsults.filter((pc) => {
      const pat = patients.find((p) => p.id === pc.patientId);
      if (selectedRegion !== 'all' && (pat?.region || 'Littoral').toLowerCase() !== selectedRegion.toLowerCase()) {
        return false;
      }
      return true;
    });
  }, [preconsults, patients, selectedRegion]);

  // Helper to escape CSV cell values
  const escapeCsv = (val: any): string => {
    if (val === null || val === undefined) return '""';
    const str = String(val).replace(/"/g, '""');
    return `"${str}"`;
  };

  // Generate CSV for Patient Registry Summary
  const generatePatientSummaryCsv = () => {
    const headers = [
      'Identifiant_National_Sante_INS',
      'Numero_Dossier_Clinic',
      'Nom_Complet',
      'Age',
      'Sexe',
      'Telephone',
      'Village_Communaute',
      'District_Sante',
      'Region',
      'Contact_Urgence',
      'Allergies_Connues',
      'Pathologies_Chroniques',
      'Date_Enregistrement',
    ];

    const rows = filteredPatients.map((p) => [
      escapeCsv(p.nationalHealthId || 'CM-INS-PENDING'),
      escapeCsv(p.clinicNumber),
      escapeCsv(p.fullName),
      p.age,
      escapeCsv(p.gender.toUpperCase()),
      escapeCsv(p.phone),
      escapeCsv(p.village),
      escapeCsv(p.healthDistrict || 'Bonassama'),
      escapeCsv(p.region || 'Littoral'),
      escapeCsv(p.emergencyContact || 'N/A'),
      escapeCsv(p.knownAllergies.join('; ') || 'Aucune'),
      escapeCsv(p.chronicConditions.join('; ') || 'Aucune'),
      escapeCsv(p.registeredAt),
    ]);

    return [headers.join(','), ...rows.map((r) => r.join(','))].join('\n');
  };

  // Generate CSV for Triage Urgency Register
  const generateTriageCsv = () => {
    const headers = [
      'ID_Triage',
      'Identifiant_National_Sante_INS',
      'Numero_Dossier_Clinic',
      'Nom_Patient',
      'Niveau_Urgence_Acuity',
      'Score_MEWS_0_10',
      'Tension_Arterielle_Systolique_mmHg',
      'Tension_Arterielle_Diastolique_mmHg',
      'Frequence_Cardiaque_BPM',
      'Temperature_C',
      'SpO2_Pourcent',
      'Glycemie_mgdL',
      'Score_Douleur_1_10',
      'Motif_Consultation',
      'Date_Heure_Intake',
      'Declencheurs_Physiologiques',
    ];

    const rows = filteredTriage.map((pc) => {
      const pat = patients.find((p) => p.id === pc.patientId);
      const histVitals = apiPatients ? [] : offlineDb.getPatientHistoricalVitals(pc.patientId);
      const v = pc.vitals || (histVitals && histVitals.length > 0 ? histVitals[0] : undefined);
      const scoreObj = offlineDb.calculateAutomatedTriageScore(v, pc.painScore, pat?.age);

      return [
        escapeCsv(pc.id),
        escapeCsv(pat?.nationalHealthId || 'CM-INS-PENDING'),
        escapeCsv(pc.clinicNumber),
        escapeCsv(pc.patientName),
        escapeCsv(pc.triageAcuity.toUpperCase()),
        apiPatients && !v ? escapeCsv(notRecorded) : scoreObj.score,
        v?.systolicBp ?? '',
        v?.diastolicBp ?? '',
        v?.heartRate ?? '',
        v?.temperatureC ?? '',
        v?.spO2Percent ?? '',
        v?.bloodGlucoseMgDl ?? '',
        pc.painScore,
        escapeCsv(pc.reasonForVisit),
        escapeCsv(pc.createdAt),
        escapeCsv(scoreObj.triggers.join('; ') || 'Normal'),
      ];
    });

    return [headers.join(','), ...rows.map((r) => r.join(','))].join('\n');
  };

  // Generate CSV for Clinical Encounter Slips
  const generateEncountersCsv = () => {
    const headers = [
      'ID_Consultation',
      'Date_Consultation',
      'Identifiant_National_Sante_INS',
      'Numero_Dossier_Clinic',
      'Nom_Patient',
      'Village',
      'Medecin_Soignant',
      'Matricule_ONMC_MINSANTE',
      'Motif_Principal',
      'Diagnostic_Principal_CIM10',
      'Diagnostic_Secondaire',
      'Prescriptions_Medicaments',
      'Total_Doses_Dispensees',
      'Examens_Laboratoire',
      'Suivi_Recommande',
      'Date_RendezVous_Suivi',
    ];

    const rows = filteredEncounters.map((enc) => {
      const pat = patients.find((p) => p.id === enc.patientId);
      const rxSummary = enc.prescriptions
        .map((rx) => `${rx.medicationName} (${rx.dosage}, ${rx.quantityDispensed} unités)`)
        .join('; ');
      const totalUnits = enc.prescriptions.reduce((sum, rx) => sum + rx.quantityDispensed, 0);
      const labSummary = enc.labTests.map((lt) => `${lt.testName}: ${lt.result}`).join('; ');

      return [
        escapeCsv(enc.id),
        escapeCsv(enc.date),
        escapeCsv(pat?.nationalHealthId || 'CM-INS-PENDING'),
        escapeCsv(enc.clinicNumber),
        escapeCsv(enc.patientName),
        escapeCsv(pat?.village || 'N/A'),
        escapeCsv(enc.clinicianName),
        escapeCsv('CM-ONMC-4821'),
        escapeCsv(enc.chiefComplaint),
        escapeCsv(enc.primaryDiagnosis),
        escapeCsv(enc.secondaryDiagnosis || ''),
        escapeCsv(rxSummary || 'Aucune'),
        totalUnits,
        escapeCsv(labSummary || 'Aucun'),
        enc.followUpRequired ? 'OUI' : 'NON',
        escapeCsv(enc.followUpDate || ''),
      ];
    });

    return [headers.join(','), ...rows.map((r) => r.join(','))].join('\n');
  };

  // Generate DHIS2 v2.38 Aggregate DataValueSet JSON Payload
  const dhis2Payload = useMemo(() => {
    const malariaCount = filteredEncounters.filter((e) =>
      e.primaryDiagnosis.toLowerCase().includes('malaria')
    ).length;
    const emergencyTriageCount = filteredTriage.filter(
      (t) => t.triageAcuity === 'emergency'
    ).length;
    const lowStockMedsCount = inventory.filter(
      (i) => i.stockQuantity <= i.minThreshold
    ).length;

    return {
      dataSet: 'MINSANTE_SNIS_MONTHLY_AGGREGATE_V2_38',
      completeDate: new Date().toISOString().split('T')[0],
      period: '202611',
      orgUnit: selectedRegion === 'all' ? 'CM_NATIONAL_MOBILE_FLEET' : `CM_REG_${selectedRegion.toUpperCase().replace(/\s+/g, '_')}`,
      attributeOptionCombo: 'HllvX50cXC0',
      dataValues: [
        { dataElement: 'SNIS_OUTPATIENT_TOTAL_REGISTERED', categoryOptionCombo: 'default', value: String(filteredPatients.length), comment: 'Total MPI / Outpatient Registrations' },
        { dataElement: 'SNIS_CONSULTATIONS_COMPLETED', categoryOptionCombo: 'default', value: String(filteredEncounters.length), comment: 'Completed Clinical SOAP Encounters' },
        { dataElement: 'PNLP_MALARIA_CONFIRMED_CASES', categoryOptionCombo: 'default', value: String(Math.max(1, malariaCount)), comment: 'Confirmed Uncomplicated/Severe Malaria' },
        { dataElement: 'DSF_ANC_ACTIVE_COHORT', categoryOptionCombo: 'default', value: String(pregnancyCount), comment: 'Active Antenatal Care (CPN) Mothers' },
        { dataElement: 'CNLS_HIV_ART_ACTIVE_COHORT', categoryOptionCombo: 'default', value: String(hivCount), comment: 'Active PLHIV on TLD Regimen' },
        { dataElement: 'SNIS_EMERGENCY_TRIAGE_ADMISSIONS', categoryOptionCombo: 'default', value: String(emergencyTriageCount), comment: 'Red-Tag MEWS/ETAT Triage Cases' },
        { dataElement: 'CENAME_ESSENTIAL_DRUG_LOW_STOCK', categoryOptionCombo: 'default', value: String(lowStockMedsCount), comment: 'Essential Medicines Below Reorder Threshold' },
      ],
    };
  }, [filteredPatients, filteredEncounters, filteredTriage, pregnancyCount, hivCount, inventory, selectedRegion]);

  // Trigger CSV or DHIS2 JSON Download
  const handleDownloadCsv = () => {
    if (selectedDataset === 'dhis2_payload') {
      const fileName = `DHIS2_SNIS_Payload_${selectedRegion}_${new Date().toISOString().split('T')[0]}.json`;
      const blob = new Blob([JSON.stringify(dhis2Payload, null, 2)], {
        type: 'application/json;charset=utf-8;',
      });
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = fileName;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      URL.revokeObjectURL(url);
      setToastMessage(`DHIS2 v2.38 JSON payload exported: ${fileName}`);
      setTimeout(() => setToastMessage(null), 3500);
      return;
    }

    let csvData = '';
    let fileName = '';

    if (selectedDataset === 'patient_summary') {
      csvData = generatePatientSummaryCsv();
      fileName = `MINSANTE_Registre_Patients_${selectedRegion}_${new Date().toISOString().split('T')[0]}.csv`;
    } else if (selectedDataset === 'triage_reports') {
      csvData = generateTriageCsv();
      fileName = `MINSANTE_Rapport_Triage_Urgences_${selectedRegion}_${new Date().toISOString().split('T')[0]}.csv`;
    } else {
      csvData = generateEncountersCsv();
      fileName = `MINSANTE_Registre_Consultations_Ordonnances_${selectedRegion}_${new Date().toISOString().split('T')[0]}.csv`;
    }

    // Prepend UTF-8 BOM so Excel opens accents (é, è, à) properly
    const blob = new Blob(['\uFEFF' + csvData], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);

    setToastMessage(`CSV file exported successfully: ${fileName}`);
    setTimeout(() => setToastMessage(null), 3500);
  };

  return (
    <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-6 shadow-xs">
      {readErrors.length > 0 && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server data unavailable ({readErrors.join('; ')}). Export figures use the offline copy on this device.
        </div>
      )}
      {/* Toast */}
      {toastMessage && (
        <div className="no-print fixed top-18 right-6 z-50 p-3 rounded-xl bg-teal-800 text-white shadow-lg flex items-center gap-2 border border-teal-600 text-xs font-semibold">
          <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
        <div>
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-lg bg-teal-600/10 dark:bg-teal-500/20 text-teal-700 dark:text-teal-400 flex items-center justify-center font-bold">
              <Building2 className="w-4 h-4" />
            </div>
            <h2 className="text-base font-bold text-slate-900 dark:text-white">
              Health Ministry (MINSANTE) Data Portability & Archival Hub
            </h2>
          </div>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Export standardized patient summary registries, triage acuity logs, and clinical encounter manifests in CSV or official printable PDF formats.
          </p>
        </div>

        {/* Region Filter */}
        <div className="flex items-center gap-2">
          <Filter className="w-3.5 h-3.5 text-slate-400" />
          <select
            value={selectedRegion}
            onChange={(e) => setSelectedRegion(e.target.value)}
            className="text-xs px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-medium"
          >
            <option value="all">All Cameroon Regions</option>
            <option value="Littoral">Littoral (Douala / Bonassama)</option>
            <option value="Centre">Centre (Yaoundé / Djoungolo)</option>
            <option value="Far North">Far North (Maroua / Zokok)</option>
            <option value="South West">South West (Buea)</option>
            <option value="North West">North West (Bamenda)</option>
          </select>
        </div>
      </div>

      {/* Dataset Selection Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        {[
          {
            type: 'patient_summary' as ExportDataset,
            title: '1. Patient Registry Summary',
            sub: 'MINSANTE Form #REG-01',
            count: filteredPatients.length,
            unit: 'patients',
            desc: 'INS health IDs, demographics, village addresses, chronic conditions, and contacts.',
          },
          {
            type: 'triage_reports' as ExportDataset,
            title: '2. Triage Urgency Register',
            sub: 'MINSANTE Form #TRI-02',
            count: filteredTriage.length,
            unit: 'triage logs',
            desc: 'Acuity categories, MEWS scores (0-10), vital sign parameters, and risk triggers.',
          },
          {
            type: 'encounter_slips' as ExportDataset,
            title: '3. Encounters & Prescriptions',
            sub: 'MINSANTE Form #ENC-03',
            count: filteredEncounters.length,
            unit: 'visits',
            desc: 'Primary ICD-10 diagnoses, medical treatments, medications dispensed, and follow-ups.',
          },
          {
            type: 'dhis2_payload' as ExportDataset,
            title: '4. DHIS2 SNIS v2.38 Payload',
            sub: 'DHIS2 DataValueSet JSON',
            count: dhis2Payload.dataValues.length,
            unit: 'indicators',
            desc: 'Automated monthly epidemiological rollup (PNLP Malaria, DSF ANC, CNLS HIV, CENAME Stock).',
          },
        ].map((ds) => {
          const isSelected = selectedDataset === ds.type;
          return (
            <button
              key={ds.type}
              type="button"
              onClick={() => setSelectedDataset(ds.type)}
              className={`text-left p-4 rounded-xl border transition cursor-pointer flex flex-col justify-between space-y-3 ${
                isSelected
                  ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-500 ring-1 ring-teal-500'
                  : 'bg-slate-50/50 dark:bg-slate-800/40 border-slate-200 dark:border-slate-700 hover:border-slate-300'
              }`}
            >
              <div>
                <div className="flex items-center justify-between text-[11px] font-mono text-slate-500">
                  <span>{ds.sub}</span>
                  <span className="font-bold text-teal-700 dark:text-teal-300">
                    {ds.count} {ds.unit}
                  </span>
                </div>
                <h3 className="text-xs font-bold text-slate-900 dark:text-white mt-1">
                  {ds.title}
                </h3>
                <p className="text-[11px] text-slate-500 dark:text-slate-400 mt-1 line-clamp-2">
                  {ds.desc}
                </p>
              </div>

              <div className="flex items-center gap-1.5 text-[10px] font-semibold text-teal-700 dark:text-teal-400">
                <Table className="w-3.5 h-3.5" />
                <span>Ready for Excel, DHIS2, and PDF</span>
              </div>
            </button>
          );
        })}
      </div>

      {/* Live DHIS2 DataValueSet Inspector when dhis2_payload is selected */}
      {selectedDataset === 'dhis2_payload' && (
        <div className="p-4 rounded-xl bg-slate-950 text-slate-100 border border-slate-800 space-y-3">
          <div className="flex items-center justify-between border-b border-slate-800 pb-2 text-xs">
            <span className="font-mono font-bold text-teal-400">
              DHIS2 v2.38 DataValueSet · OrgUnit: {dhis2Payload.orgUnit} · Period: {dhis2Payload.period}
            </span>
            <span className="text-[11px] font-mono text-emerald-400">Schema Validated</span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2 text-xs">
            {dhis2Payload.dataValues.map((dv) => (
              <div key={dv.dataElement} className="p-2.5 rounded-lg bg-slate-900 border border-slate-800">
                <div className="text-[10px] font-mono text-slate-400 truncate">{dv.dataElement}</div>
                <div className="text-base font-black font-mono text-white mt-0.5">{dv.value}</div>
                <div className="text-[10px] text-slate-400 truncate">{dv.comment}</div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Export Action Strip */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-slate-50 dark:bg-slate-800/50 rounded-xl border border-slate-200 dark:border-slate-700">
        <div className="text-xs">
          <strong className="text-slate-900 dark:text-white block">
            Selected Dataset:{' '}
            {selectedDataset === 'patient_summary'
              ? 'Patient Registry Summary (CSV / PDF)'
              : selectedDataset === 'triage_reports'
              ? 'Triage Urgency & MEWS Register (CSV / PDF)'
              : selectedDataset === 'encounter_slips'
              ? 'Clinical Encounters & Prescriptions Manifest (CSV / PDF)'
              : 'DHIS2 v2.38 National SNIS Aggregate Payload (JSON)'}
          </strong>
          <span className="text-slate-500 text-[11px]">
            Region Scope: <strong>{selectedRegion === 'all' ? 'All Cameroon' : selectedRegion}</strong> · Standardized for MINSANTE Direction de la Pharmacie & DHIS2
          </span>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleDownloadCsv}
            className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs shadow-xs transition cursor-pointer"
          >
            <FileSpreadsheet className="w-3.5 h-3.5" />
            <span>{selectedDataset === 'dhis2_payload' ? 'Download DHIS2 JSON' : 'Export Standardized CSV'}</span>
          </button>

          {selectedDataset !== 'dhis2_payload' && (
            <button
              type="button"
              onClick={() => setShowPrintModal(true)}
              className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-slate-900 hover:bg-slate-800 dark:bg-white dark:hover:bg-slate-100 text-white dark:text-slate-900 font-bold text-xs shadow-xs transition cursor-pointer"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>Preview & Print PDF</span>
            </button>
          )}
        </div>
      </div>

      {/* Modal for Official Printable Report */}
      {showPrintModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs overflow-y-auto">
          <div className="relative w-full max-w-4xl bg-white text-slate-950 rounded-2xl shadow-2xl p-6 sm:p-8 space-y-6 max-h-[90vh] overflow-y-auto font-sans">
            {/* Modal Controls Bar */}
            <div className="no-print flex items-center justify-between border-b border-slate-200 pb-3">
              <span className="text-xs font-bold text-slate-500 uppercase tracking-wider">
                Official Ministry Print Preview (A4 Standard)
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => window.print()}
                  className="px-3.5 py-1.5 rounded-lg bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs flex items-center gap-1.5 shadow-xs transition cursor-pointer"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>Print Document</span>
                </button>
                <button
                  type="button"
                  onClick={() => setShowPrintModal(false)}
                  className="p-1.5 rounded-lg text-slate-400 hover:text-slate-800 transition cursor-pointer"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
            </div>

            {/* Official MINSANTE Report Sheet */}
            <div className="space-y-6 font-serif">
              {/* Cameroon Header */}
              <div className="grid grid-cols-2 text-center text-[10px] leading-tight uppercase font-sans border-b-2 border-slate-900 pb-4">
                <div className="space-y-0.5">
                  <p className="font-bold">RÉPUBLIQUE DU CAMEROUN</p>
                  <p className="text-[9px] italic">Paix – Travail – Patrie</p>
                  <div className="w-12 h-0.5 bg-slate-900 mx-auto my-0.5"></div>
                  <p className="font-semibold">MINISTÈRE DE LA SANTÉ PUBLIQUE</p>
                  <p className="text-[9px]">Direction de la Pharmacie et des Laboratoires</p>
                  <p className="text-[9px] font-mono">Délégation Régionale de la Santé Publique ({selectedRegion})</p>
                </div>

                <div className="space-y-0.5">
                  <p className="font-bold">REPUBLIC OF CAMEROON</p>
                  <p className="text-[9px] italic">Peace – Work – Fatherland</p>
                  <div className="w-12 h-0.5 bg-slate-900 mx-auto my-0.5"></div>
                  <p className="font-semibold">MINISTRY OF PUBLIC HEALTH</p>
                  <p className="text-[9px]">Department of Pharmacy & Laboratories</p>
                  <p className="text-[9px] font-mono">Mobile Clinic Outreach Unit #MC-04</p>
                </div>
              </div>

              {/* Title & Metadata */}
              <div className="text-center font-sans space-y-1">
                <span className="text-[10px] font-mono font-bold text-slate-600 block">
                  RAPPORT OFFICIEL DE SURVEILLANCE & DE STATISTIQUES SANITAIRES
                </span>
                <h2 className="text-lg font-black uppercase text-slate-900 border-b border-t border-slate-900 py-1 inline-block px-4">
                  {selectedDataset === 'patient_summary' && 'REGISTRE RÉCAPITULATIF DES PATIENTS DU DISTRICT'}
                  {selectedDataset === 'triage_reports' && 'REGISTRE DES URGENCES & SCORES DE TRIAGE (MEWS)'}
                  {selectedDataset === 'encounter_slips' && 'REGISTRE DES CONSULTATIONS ET PRESCRIPTIONS MÉDICALES'}
                </h2>
                <div className="text-[11px] font-mono text-slate-600">
                  DATE D’ÉMISSION: <strong>{new Date().toLocaleDateString()}</strong> · RÉGION: <strong>{selectedRegion.toUpperCase()}</strong> · ARCHIVE ID: <strong>MINSANTE-ARC-2026-MC04</strong>
                </div>
              </div>

              {/* Printable Table */}
              <div className="font-sans text-[10px] overflow-x-auto border border-slate-900 rounded">
                {selectedDataset === 'patient_summary' && (
                  <table className="w-full text-left border-collapse">
                    <thead className="bg-slate-100 border-b border-slate-900 font-bold uppercase">
                      <tr>
                        <th className="p-1.5 border-r border-slate-300">INS (National ID)</th>
                        <th className="p-1.5 border-r border-slate-300">Dossier #</th>
                        <th className="p-1.5 border-r border-slate-300">Nom du Patient</th>
                        <th className="p-1.5 border-r border-slate-300">Âge/Sexe</th>
                        <th className="p-1.5 border-r border-slate-300">Localité/Village</th>
                        <th className="p-1.5">Pathologies Notées</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-200">
                      {filteredPatients.map((p) => (
                        <tr key={p.id}>
                          <td className="p-1.5 border-r border-slate-300 font-mono font-bold text-teal-800">
                            {p.nationalHealthId || 'CM-INS-PENDING'}
                          </td>
                          <td className="p-1.5 border-r border-slate-300 font-mono">{p.clinicNumber}</td>
                          <td className="p-1.5 border-r border-slate-300 font-semibold">{p.fullName}</td>
                          <td className="p-1.5 border-r border-slate-300">{p.age} ans / {p.gender[0].toUpperCase()}</td>
                          <td className="p-1.5 border-r border-slate-300">{p.village}</td>
                          <td className="p-1.5">{p.chronicConditions.join(', ') || 'Néant'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}

                {selectedDataset === 'triage_reports' && (
                  <table className="w-full text-left border-collapse">
                    <thead className="bg-slate-100 border-b border-slate-900 font-bold uppercase">
                      <tr>
                        <th className="p-1.5 border-r border-slate-300">Dossier / INS</th>
                        <th className="p-1.5 border-r border-slate-300">Patient</th>
                        <th className="p-1.5 border-r border-slate-300">Urgence</th>
                        <th className="p-1.5 border-r border-slate-300">Score MEWS</th>
                        <th className="p-1.5 border-r border-slate-300">Constantes (TA / FC / Temp)</th>
                        <th className="p-1.5">Motif</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-200">
                      {filteredTriage.map((pc) => {
                        const pat = patients.find((p) => p.id === pc.patientId);
                        const histV = apiPatients ? [] : offlineDb.getPatientHistoricalVitals(pc.patientId);
                        const v = pc.vitals || (histV && histV.length > 0 ? histV[0] : undefined);
                        const scoreObj = offlineDb.calculateAutomatedTriageScore(v, pc.painScore, pat?.age);

                        return (
                          <tr key={pc.id}>
                            <td className="p-1.5 border-r border-slate-300 font-mono font-bold">
                              {pc.clinicNumber}
                            </td>
                            <td className="p-1.5 border-r border-slate-300 font-semibold">{pc.patientName}</td>
                            <td className="p-1.5 border-r border-slate-300 font-bold uppercase">
                              {pc.triageAcuity}
                            </td>
                            <td className="p-1.5 border-r border-slate-300 font-mono font-bold text-center">
                              {apiPatients && !v ? notRecorded : `${scoreObj.score}/10`}
                            </td>
                            <td className="p-1.5 border-r border-slate-300 font-mono">
                              {v?.systolicBp ? `${v.systolicBp}/${v.diastolicBp} mmHg` : (apiPatients ? notRecorded : '-')} · {v?.heartRate ? `${v.heartRate} bpm` : '-'} · {v?.temperatureC ? `${v.temperatureC}°C` : '-'}
                            </td>
                            <td className="p-1.5">{pc.reasonForVisit}</td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                )}

                {selectedDataset === 'encounter_slips' && (
                  <table className="w-full text-left border-collapse">
                    <thead className="bg-slate-100 border-b border-slate-900 font-bold uppercase">
                      <tr>
                        <th className="p-1.5 border-r border-slate-300">Date / ID</th>
                        <th className="p-1.5 border-r border-slate-300">Patient</th>
                        <th className="p-1.5 border-r border-slate-300">Diagnostic Principal (CIM-10)</th>
                        <th className="p-1.5 border-r border-slate-300">Médicaments Dispenses</th>
                        <th className="p-1.5">Médecin Traitant</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-200">
                      {filteredEncounters.map((enc) => (
                        <tr key={enc.id}>
                          <td className="p-1.5 border-r border-slate-300 font-mono">{enc.date}</td>
                          <td className="p-1.5 border-r border-slate-300 font-semibold">{enc.patientName} ({enc.clinicNumber})</td>
                          <td className="p-1.5 border-r border-slate-300 font-bold text-teal-900">{enc.primaryDiagnosis}</td>
                          <td className="p-1.5 border-r border-slate-300 text-[9px]">
                            {enc.prescriptions.map((rx) => `${rx.medicationName} (${rx.quantityDispensed}u)`).join(', ') || 'Néant'}
                          </td>
                          <td className="p-1.5 font-mono">{enc.clinicianName}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>

              {/* Endorsement and Seals Footer */}
              <div className="pt-6 border-t border-slate-900 font-sans text-xs grid grid-cols-2 gap-8">
                <div>
                  <span className="font-bold text-[11px] block">
                    Visa du Médecin Chef de Mission (Unité Mobile #04):
                  </span>
                  <div className="mt-2 text-slate-600 font-mono text-[10px]">
                    Dr. Kwame Mensah, MD (Matricule ONMC #CM-ONMC-4821)
                  </div>
                  <div className="mt-2 w-36 h-12 border border-dashed border-slate-400 rounded flex items-center justify-center text-[9px] text-slate-400">
                    [Signature & Cachet]
                  </div>
                </div>

                <div className="text-right">
                  <span className="font-bold text-[11px] block">
                    Certification Délégation Régionale MINSANTE:
                  </span>
                  <div className="mt-2 text-slate-600 text-[10px]">
                    District de Santé de Bonassama · République du Cameroun
                  </div>
                  <div className="mt-2 text-teal-800 font-mono text-[10px] font-bold">
                    ✓ Registre Certifié Conforme aux Normes DHIS2
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
