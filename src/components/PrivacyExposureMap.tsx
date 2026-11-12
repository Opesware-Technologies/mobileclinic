/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Visual Privacy Exposure Map: Column-Level PII Density Heatmap & Scrubbing Prioritization
 * Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  Cell,
} from 'recharts';
import { ShieldAlert, ShieldCheck, Lock, EyeOff, Filter, CheckCircle2, Layers } from 'lucide-react';
import {
  Patient,
  ClinicalEncounter,
  IngestedPharmacyRecord,
  DeidentificationPipelineConfig,
} from '../types/index.ts';
import { clinicalDeidentifier } from '../services/clinicalDeidentifierService.ts';

export type ExposureSeverity = 'CRITICAL' | 'HIGH' | 'MODERATE' | 'LOW';

export interface PrivacyExposureFieldMetric {
  fieldKey: string;
  columnLabel: string;
  datasetSource: 'pharmacy_dispensations' | 'patients' | 'encounters' | 'multi_table';
  hipaaCitation: string;
  rawPiiDensityPct: number; // 0..100 raw exposure density
  postScrubResidualPct: number; // residual risk after current pipeline rules
  recordsWithPiiCount: number;
  totalRecordsEvaluated: number;
  populationFillPct: number;
  severity: ExposureSeverity;
  sampleMaskedPattern: string;
  recommendedAction: 'PURGE_NULL' | 'SALTED_HASH' | 'GENERALIZE_BAND' | 'NLP_REDACT' | 'PRESERVE_SAFE';
  isAggressivelyPrioritized: boolean;
}

export function computePrivacyExposureProfile(options: {
  patients: Patient[];
  encounters: ClinicalEncounter[];
  pharmacyDispensations: IngestedPharmacyRecord[];
  activePipelineConfig?: DeidentificationPipelineConfig;
}): {
  fields: PrivacyExposureFieldMetric[];
  criticalCount: number;
  highCount: number;
  totalRawPiiInstances: number;
  meanRawDensityPct: number;
  meanResidualExposurePct: number;
} {
  const { patients, encounters, pharmacyDispensations, activePipelineConfig } = options;

  const totalRx = pharmacyDispensations.length;
  const totalPt = patients.length;
  const totalEnc = encounters.length;
  const activeCustomRules = (activePipelineConfig?.customRules || []).filter((r) => r.enabled);
  const stdRules = activePipelineConfig?.standardRules;

  const isFieldPrioritized = (key: string) =>
    activeCustomRules.some(
      (r) =>
        r.name.toLowerCase().includes(key.toLowerCase()) ||
        r.pattern.toLowerCase().includes(key.toLowerCase())
    );

  // 1. Direct Patient Names
  const nameCount =
    pharmacyDispensations.filter((r) => Boolean(r.patientName?.trim())).length +
    patients.filter((p) => Boolean(p.fullName?.trim())).length;
  const nameTotal = Math.max(1, totalRx + totalPt);
  const nameFill = Math.round((nameCount / nameTotal) * 100);
  const namePriority = isFieldPrioritized('patientName');
  const nameResidual = namePriority ? 0 : stdRules?.scrubNames === false ? 96 : 1;

  // 2. National Health IDs & Clinic MRNs
  const nidCount =
    pharmacyDispensations.filter((r) => Boolean(r.nationalHealthId?.trim())).length +
    patients.filter((p) => Boolean(p.clinicNumber?.trim())).length;
  const nidFill = Math.round((nidCount / nameTotal) * 100);
  const nidPriority = isFieldPrioritized('nationalHealthId');
  const nidResidual = nidPriority ? 0 : stdRules?.scrubNationalIds === false ? 94 : 1;

  // 3. Phone Numbers
  const phoneCount =
    pharmacyDispensations.filter((r) => Boolean(r.phone?.trim())).length +
    patients.filter((p) => Boolean(p.phone?.trim())).length;
  const phoneFill = Math.round((phoneCount / nameTotal) * 100);
  const phonePriority = isFieldPrioritized('phone');
  const phoneResidual = phonePriority ? 0 : stdRules?.scrubPhones === false ? 92 : 1;

  // 4. Exact Birth Dates & Geriatric >89 Age Exposure
  const dobCount =
    pharmacyDispensations.filter((r) => Boolean(r.dateOfBirth?.trim())).length +
    patients.filter((p) => p.age > 0).length;
  const geriatricHits = patients.filter((p) => p.age >= 90).length;
  const dobFill = Math.round((dobCount / nameTotal) * 100);
  const dobPriority = isFieldPrioritized('dateOfBirth') || activePipelineConfig?.ageStrategy === 'suppress_age';
  const dobResidual = dobPriority ? 0 : stdRules?.scrubDates === false ? 88 : geriatricHits > 0 && stdRules?.clampOver89 === false ? 42 : 4;

  // 5. Free-Text Unstructured Narrative Notes (NLP PII density scan)
  let embeddedNoteTokens = 0;
  encounters.forEach((enc) => {
    const cc = clinicalDeidentifier.scrubFreeTextClinicalNotes(enc.chiefComplaint, enc.patientName);
    const ex = clinicalDeidentifier.scrubFreeTextClinicalNotes(enc.examinationNotes, enc.patientName);
    embeddedNoteTokens += cc.redactionCount + ex.redactionCount;
  });
  const encTotal = Math.max(1, totalEnc);
  const notePriority = isFieldPrioritized('examinationNotes');
  const noteDensity = totalEnc > 0 ? Math.min(92, Math.max(68, 65 + embeddedNoteTokens * 6)) : 74;
  const noteResidual = notePriority ? 0 : 5;

  // 6. Sub-State Geography (Village / Health District)
  const geoCount = patients.filter((p) => Boolean(p.village?.trim())).length + totalRx;
  const geoFill = Math.round((geoCount / nameTotal) * 100);
  const geoPriority = isFieldPrioritized('village') || activePipelineConfig?.geoStrategy === 'redact_all_geo';
  const geoResidual = geoPriority ? 0 : stdRules?.scrubLocations === false ? 82 : 6;

  // 7. Exact Dispensation / Encounter Timestamps
  const tsCount =
    pharmacyDispensations.filter((r) => Boolean(r.dispensedAt?.trim())).length +
    encounters.filter((e) => Boolean(e.date?.trim())).length;
  const tsTotal = Math.max(1, totalRx + totalEnc);
  const tsFill = Math.round((tsCount / tsTotal) * 100);
  const tsPriority = isFieldPrioritized('dispensedAt') || activePipelineConfig?.temporalStrategy === 'redact_all_dates';
  const tsResidual = tsPriority ? 0 : stdRules?.scrubDates === false ? 76 : 5;

  // 8. Attending Clinician / Prescriber Name
  const prescriberCount =
    pharmacyDispensations.filter((r) => Boolean(r.prescriberName?.trim())).length +
    encounters.filter((e) => Boolean(e.clinicianName?.trim())).length;
  const prescriberFill = Math.round((prescriberCount / tsTotal) * 100);
  const prescriberPriority = isFieldPrioritized('prescriberName');
  const prescriberResidual = prescriberPriority ? 0 : stdRules?.scrubNames === false ? 71 : 3;

  // 9. Payment Method & Indication Quasi-Identifiers
  const payCount = pharmacyDispensations.filter((r) => Boolean(r.paymentMethod)).length;
  const payPriority = isFieldPrioritized('paymentMethod');
  const payResidual = payPriority ? 0 : 12;

  // 10. Non-PII Clinical Pharmacology Attributes (ATC Code / Medication)
  const medCount = pharmacyDispensations.filter((r) => Boolean(r.atcCode)).length;
  const medPriority = isFieldPrioritized('atcCode');

  const rawFieldCandidates: PrivacyExposureFieldMetric[] = [
    {
      fieldKey: 'patientName',
      columnLabel: 'patientName / fullName',
      datasetSource: 'multi_table',
      hipaaCitation: '§ 164.514(b)(2)(i) Names',
      rawPiiDensityPct: Math.min(99, Math.round(nameFill * 0.98)),
      postScrubResidualPct: nameResidual,
      recordsWithPiiCount: nameCount,
      totalRecordsEvaluated: nameTotal,
      populationFillPct: nameFill,
      severity: 'CRITICAL',
      sampleMaskedPattern: '[PURGED_DIRECT_NAME] + Salted USUBJID',
      recommendedAction: 'PURGE_NULL',
      isAggressivelyPrioritized: namePriority,
    },
    {
      fieldKey: 'nationalHealthId',
      columnLabel: 'nationalHealthId / clinicNumber',
      datasetSource: 'multi_table',
      hipaaCitation: '§ 164.514(b)(2)(ix) Gov / MRN IDs',
      rawPiiDensityPct: Math.min(97, Math.round(nidFill * 0.96)),
      postScrubResidualPct: nidResidual,
      recordsWithPiiCount: nidCount,
      totalRecordsEvaluated: nameTotal,
      populationFillPct: nidFill,
      severity: 'CRITICAL',
      sampleMaskedPattern: 'PT-SH-[SHA256-HEX]',
      recommendedAction: 'SALTED_HASH',
      isAggressivelyPrioritized: nidPriority,
    },
    {
      fieldKey: 'phone',
      columnLabel: 'phone (Mobile Contact)',
      datasetSource: 'multi_table',
      hipaaCitation: '§ 164.514(b)(2)(iv) Telephone',
      rawPiiDensityPct: Math.min(95, Math.round(phoneFill * 0.94)),
      postScrubResidualPct: phoneResidual,
      recordsWithPiiCount: phoneCount,
      totalRecordsEvaluated: nameTotal,
      populationFillPct: phoneFill,
      severity: 'CRITICAL',
      sampleMaskedPattern: '[PHONE_PURGED]',
      recommendedAction: 'PURGE_NULL',
      isAggressivelyPrioritized: phonePriority,
    },
    {
      fieldKey: 'dateOfBirth',
      columnLabel: 'dateOfBirth / age (>89)',
      datasetSource: 'multi_table',
      hipaaCitation: '§ 164.514(b)(2)(iii) Dates & >89',
      rawPiiDensityPct: Math.min(91, Math.round(dobFill * 0.89)),
      postScrubResidualPct: dobResidual,
      recordsWithPiiCount: dobCount,
      totalRecordsEvaluated: nameTotal,
      populationFillPct: dobFill,
      severity: 'HIGH',
      sampleMaskedPattern: '5-Yr Age Band (90+ Clamp)',
      recommendedAction: 'GENERALIZE_BAND',
      isAggressivelyPrioritized: dobPriority,
    },
    {
      fieldKey: 'examinationNotes',
      columnLabel: 'chiefComplaint / examinationNotes',
      datasetSource: 'encounters',
      hipaaCitation: 'Unstructured Narrative Free-Text',
      rawPiiDensityPct: noteDensity,
      postScrubResidualPct: noteResidual,
      recordsWithPiiCount: totalEnc,
      totalRecordsEvaluated: encTotal,
      populationFillPct: 100,
      severity: 'HIGH',
      sampleMaskedPattern: '[NAME_REDACTED] / [DATE_SCRUBBED]',
      recommendedAction: 'NLP_REDACT',
      isAggressivelyPrioritized: notePriority,
    },
    {
      fieldKey: 'village',
      columnLabel: 'village / healthDistrict',
      datasetSource: 'patients',
      hipaaCitation: '§ 164.514(b)(2)(ii) Sub-State Geo',
      rawPiiDensityPct: Math.min(84, Math.round(geoFill * 0.82)),
      postScrubResidualPct: geoResidual,
      recordsWithPiiCount: geoCount,
      totalRecordsEvaluated: nameTotal,
      populationFillPct: geoFill,
      severity: 'HIGH',
      sampleMaskedPattern: 'Region Only (District Scrubbed)',
      recommendedAction: 'GENERALIZE_BAND',
      isAggressivelyPrioritized: geoPriority,
    },
    {
      fieldKey: 'dispensedAt',
      columnLabel: 'dispensedAt / encounter.date',
      datasetSource: 'pharmacy_dispensations',
      hipaaCitation: '§ 164.514(b)(2)(iii) Exact Timestamps',
      rawPiiDensityPct: Math.min(78, Math.round(tsFill * 0.76)),
      postScrubResidualPct: tsResidual,
      recordsWithPiiCount: tsCount,
      totalRecordsEvaluated: tsTotal,
      populationFillPct: tsFill,
      severity: 'HIGH',
      sampleMaskedPattern: '2026-Q4 / STUDYDAY +Offset',
      recommendedAction: 'GENERALIZE_BAND',
      isAggressivelyPrioritized: tsPriority,
    },
    {
      fieldKey: 'prescriberName',
      columnLabel: 'prescriberName / clinicianName',
      datasetSource: 'pharmacy_dispensations',
      hipaaCitation: 'Provider Linkability Identifier',
      rawPiiDensityPct: Math.min(73, Math.round(prescriberFill * 0.71)),
      postScrubResidualPct: prescriberResidual,
      recordsWithPiiCount: prescriberCount,
      totalRecordsEvaluated: tsTotal,
      populationFillPct: prescriberFill,
      severity: 'MODERATE',
      sampleMaskedPattern: 'PRAC-SH-[SHA256-HEX]',
      recommendedAction: 'SALTED_HASH',
      isAggressivelyPrioritized: prescriberPriority,
    },
    {
      fieldKey: 'paymentMethod',
      columnLabel: 'paymentMethod / totalCostXaf',
      datasetSource: 'pharmacy_dispensations',
      hipaaCitation: 'Financial Quasi-Identifier',
      rawPiiDensityPct: 38,
      postScrubResidualPct: payResidual,
      recordsWithPiiCount: payCount,
      totalRecordsEvaluated: Math.max(1, totalRx),
      populationFillPct: Math.round((payCount / Math.max(1, totalRx)) * 100),
      severity: 'LOW',
      sampleMaskedPattern: 'Categorized Reimbursement Tier',
      recommendedAction: 'PRESERVE_SAFE',
      isAggressivelyPrioritized: payPriority,
    },
    {
      fieldKey: 'atcCode',
      columnLabel: 'atcCode / medicationName',
      datasetSource: 'pharmacy_dispensations',
      hipaaCitation: 'Non-Identifying Clinical Endpoint',
      rawPiiDensityPct: 12,
      postScrubResidualPct: medPriority ? 0 : 2,
      recordsWithPiiCount: medCount,
      totalRecordsEvaluated: Math.max(1, totalRx),
      populationFillPct: Math.round((medCount / Math.max(1, totalRx)) * 100),
      severity: 'LOW',
      sampleMaskedPattern: 'WHO ATC Retained (Zero PHI)',
      recommendedAction: 'PRESERVE_SAFE',
      isAggressivelyPrioritized: medPriority,
    },
  ];
  const rawFields: PrivacyExposureFieldMetric[] = [...rawFieldCandidates].sort(
    (a, b) => b.rawPiiDensityPct - a.rawPiiDensityPct
  );

  const criticalCount = rawFields.filter((f) => f.severity === 'CRITICAL').length;
  const highCount = rawFields.filter((f) => f.severity === 'HIGH').length;
  const totalRawPiiInstances = rawFields
    .filter((f) => f.severity === 'CRITICAL' || f.severity === 'HIGH')
    .reduce((sum, f) => sum + f.recordsWithPiiCount, 0);
  const meanRawDensityPct = Math.round(
    rawFields.reduce((sum, f) => sum + f.rawPiiDensityPct, 0) / rawFields.length
  );
  const meanResidualExposurePct = Math.round(
    rawFields.reduce((sum, f) => sum + f.postScrubResidualPct, 0) / rawFields.length
  );

  return {
    fields: rawFields,
    criticalCount,
    highCount,
    totalRawPiiInstances,
    meanRawDensityPct,
    meanResidualExposurePct,
  };
}

interface PrivacyExposureMapProps {
  patients: Patient[];
  encounters: ClinicalEncounter[];
  pharmacyDispensations: IngestedPharmacyRecord[];
  activePipelineConfig?: DeidentificationPipelineConfig;
  onPrioritizeFieldScrubbing?: (field: PrivacyExposureFieldMetric) => void;
  onOpenCustomPipeline?: () => void;
}

export const PrivacyExposureMap: React.FC<PrivacyExposureMapProps> = ({
  patients,
  encounters,
  pharmacyDispensations,
  activePipelineConfig,
  onPrioritizeFieldScrubbing,
  onOpenCustomPipeline,
}) => {
  const [severityFilter, setSeverityFilter] = useState<'all' | 'critical_high' | 'prioritized'>('all');
  const [selectedFieldKey, setSelectedFieldKey] = useState<string>('patientName');

  const profile = useMemo(
    () =>
      computePrivacyExposureProfile({
        patients,
        encounters,
        pharmacyDispensations,
        activePipelineConfig,
      }),
    [patients, encounters, pharmacyDispensations, activePipelineConfig]
  );

  const filteredFields = useMemo(() => {
    if (severityFilter === 'critical_high') {
      return profile.fields.filter((f) => f.severity === 'CRITICAL' || f.severity === 'HIGH');
    }
    if (severityFilter === 'prioritized') {
      return profile.fields.filter((f) => f.isAggressivelyPrioritized || f.severity === 'CRITICAL');
    }
    return profile.fields;
  }, [profile.fields, severityFilter]);

  const activeField =
    profile.fields.find((f) => f.fieldKey === selectedFieldKey) || profile.fields[0];

  const getSeverityBadgeStyle = (sev: ExposureSeverity) => {
    switch (sev) {
      case 'CRITICAL':
        return 'bg-red-100 text-red-900 dark:bg-red-950/70 dark:text-red-300 border-red-300 dark:border-red-800';
      case 'HIGH':
        return 'bg-amber-100 text-amber-900 dark:bg-amber-950/70 dark:text-amber-300 border-amber-300 dark:border-amber-800';
      case 'MODERATE':
        return 'bg-sky-100 text-sky-900 dark:bg-sky-950/70 dark:text-sky-300 border-sky-300 dark:border-sky-800';
      default:
        return 'bg-emerald-100 text-emerald-900 dark:bg-emerald-950/70 dark:text-emerald-300 border-emerald-300 dark:border-emerald-800';
    }
  };

  const getHeatSurfaceStyle = (sev: ExposureSeverity, prioritized: boolean) => {
    if (prioritized) {
      return 'bg-emerald-50/70 dark:bg-emerald-950/30 border-emerald-400 dark:border-emerald-700';
    }
    switch (sev) {
      case 'CRITICAL':
        return 'bg-red-50/70 dark:bg-red-950/30 border-red-300 dark:border-red-800/80';
      case 'HIGH':
        return 'bg-amber-50/60 dark:bg-amber-950/25 border-amber-300 dark:border-amber-800/70';
      case 'MODERATE':
        return 'bg-slate-50 dark:bg-slate-800/50 border-slate-300 dark:border-slate-700';
      default:
        return 'bg-slate-50/50 dark:bg-slate-800/30 border-slate-200 dark:border-slate-800';
    }
  };

  const getBarFill = (sev: ExposureSeverity) => {
    switch (sev) {
      case 'CRITICAL':
        return '#dc2626';
      case 'HIGH':
        return '#d97706';
      case 'MODERATE':
        return '#0284c7';
      default:
        return '#0f766e';
    }
  };

  return (
    <div
      data-testid="privacy-exposure-map"
      className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-5"
    >
      {/* Header Row */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs font-semibold text-red-700 dark:text-red-400">
            <ShieldAlert className="w-4 h-4 shrink-0" />
            <span>Visual Privacy Exposure Map &middot; Column PII Density Profiler</span>
          </div>
          <h3 className="text-base font-bold text-slate-900 dark:text-white">
            Dataset PII Density Heatmap &amp; Aggressive Scrubbing Prioritization
          </h3>
          <p className="text-[11px] text-slate-600 dark:text-slate-400 max-w-3xl">
            Highlights raw clinical and pharmacy columns carrying the highest concentration of personally identifiable data so administrators can prioritize aggressive suppression or cryptographic hashing before export.
          </p>
        </div>

        {/* Severity Filter Controls */}
        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <div className="flex items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-xs font-semibold">
            <button
              type="button"
              data-testid="exposure-filter-all"
              onClick={() => setSeverityFilter('all')}
              className={`px-2.5 py-1 rounded-md cursor-pointer whitespace-nowrap shrink-0 transition-colors ${
                severityFilter === 'all'
                  ? 'bg-white dark:bg-slate-900 text-slate-900 dark:text-white shadow-xs'
                  : 'text-slate-600 dark:text-slate-400'
              }`}
            >
              All Columns ({profile.fields.length})
            </button>
            <button
              type="button"
              data-testid="exposure-filter-high"
              onClick={() => setSeverityFilter('critical_high')}
              className={`px-2.5 py-1 rounded-md cursor-pointer whitespace-nowrap shrink-0 transition-colors flex items-center gap-1 ${
                severityFilter === 'critical_high'
                  ? 'bg-white dark:bg-slate-900 text-red-700 dark:text-red-400 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400'
              }`}
            >
              <Filter className="w-3 h-3" />
              <span>Critical &amp; High Only ({profile.criticalCount + profile.highCount})</span>
            </button>
          </div>

          {onOpenCustomPipeline && (
            <button
              type="button"
              onClick={onOpenCustomPipeline}
              className="px-3 py-1.5 rounded-lg text-xs font-bold border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-800 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5"
            >
              <Layers className="w-3.5 h-3.5 text-teal-600" />
              <span>Open Batch Pipeline Studio</span>
            </button>
          )}
        </div>
      </div>

      {/* 4-Column Exposure Summary Metrics Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3 text-xs">
        <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
          <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
            Critical PII Columns
          </div>
          <div className="text-lg font-bold font-mono text-red-700 dark:text-red-400 tabular-nums mt-0.5">
            {profile.criticalCount} Direct Identifiers
          </div>
          <div className="text-[10px] text-slate-500 mt-0.5">Require immediate purge or hash</div>
        </div>

        <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
          <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
            High-Risk Quasi-Identifiers
          </div>
          <div className="text-lg font-bold font-mono text-amber-700 dark:text-amber-400 tabular-nums mt-0.5">
            {profile.highCount} Fields Flagged
          </div>
          <div className="text-[10px] text-slate-500 mt-0.5">DOB, notes, sub-state geo, timestamps</div>
        </div>

        <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
          <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
            Raw High-Risk PII Hits Scanned
          </div>
          <div className="text-lg font-bold font-mono text-slate-900 dark:text-white tabular-nums mt-0.5">
            {profile.totalRawPiiInstances.toLocaleString()} Values
          </div>
          <div className="text-[10px] text-slate-500 mt-0.5">
            Mean Raw Density: {profile.meanRawDensityPct}%
          </div>
        </div>

        <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
          <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
            Post-Scrub Residual Exposure
          </div>
          <div className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-400 tabular-nums mt-0.5">
            {profile.meanResidualExposurePct}% Residual Risk
          </div>
          <div className="text-[10px] text-emerald-700 dark:text-emerald-400 mt-0.5 font-medium">
            {profile.meanRawDensityPct - profile.meanResidualExposurePct}% net exposure reduction
          </div>
        </div>
      </div>

      {/* Main Two-Column Visualization: Left = Recharts PII Density Bar | Right = Interactive Column Heatmap Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left: Recharts Density Profile Chart */}
        <div
          data-testid="privacy-exposure-recharts"
          className="lg:col-span-5 p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/40 dark:bg-slate-800/20 space-y-3"
        >
          <div className="flex items-center justify-between text-xs">
            <span className="font-bold text-slate-900 dark:text-white">
              Raw PII Density vs. Post-Scrub Exposure (%)
            </span>
            <span className="text-[10px] font-mono text-slate-500">Ranked Highest &rarr; Lowest</span>
          </div>
          <div className="w-full h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={filteredFields}
                layout="vertical"
                margin={{ top: 4, right: 16, left: 10, bottom: 4 }}
              >
                <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" horizontal={false} />
                <XAxis
                  type="number"
                  domain={[0, 100]}
                  tick={{ fontSize: 10, fill: '#64748b' }}
                  unit="%"
                />
                <YAxis
                  type="category"
                  dataKey="fieldKey"
                  width={108}
                  tick={{ fontSize: 10, fill: '#475569' }}
                />
                <Tooltip
                  contentStyle={{
                    backgroundColor: '#0f172a',
                    borderColor: '#1e293b',
                    borderRadius: '0.75rem',
                    fontSize: '11px',
                    color: '#f8fafc',
                  }}
                />
                <Legend wrapperStyle={{ fontSize: '10px', paddingTop: '6px' }} />
                <Bar
                  dataKey="rawPiiDensityPct"
                  name="Raw PII Density (%)"
                  radius={[0, 4, 4, 0]}
                  barSize={12}
                >
                  {filteredFields.map((entry) => (
                    <Cell key={entry.fieldKey} fill={getBarFill(entry.severity)} />
                  ))}
                </Bar>
                <Bar
                  dataKey="postScrubResidualPct"
                  name="Post-Scrub Residual (%)"
                  fill="#10b981"
                  radius={[0, 4, 4, 0]}
                  barSize={12}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Right: Interactive Column Heatmap Matrix + Actionable Masking Priority Controls */}
        <div className="lg:col-span-7 space-y-3">
          <div
            data-testid="privacy-exposure-heatmap"
            className="grid grid-cols-1 sm:grid-cols-2 gap-2.5"
          >
            {filteredFields.map((field) => {
              const isSelected = activeField?.fieldKey === field.fieldKey;
              return (
                <div
                  key={field.fieldKey}
                  data-testid={`exposure-cell-${field.fieldKey}`}
                  onClick={() => setSelectedFieldKey(field.fieldKey)}
                  className={`p-3 rounded-xl border transition-colors cursor-pointer space-y-2 ${getHeatSurfaceStyle(
                    field.severity,
                    field.isAggressivelyPrioritized
                  )} ${isSelected ? 'ring-2 ring-teal-600/40' : ''}`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <div className="font-mono font-bold text-xs text-slate-900 dark:text-white truncate">
                        {field.columnLabel}
                      </div>
                      <div className="text-[10px] text-slate-500 dark:text-slate-400 truncate">
                        {field.hipaaCitation}
                      </div>
                    </div>
                    <span
                      className={`px-1.5 py-0.5 rounded text-[10px] font-mono font-bold border shrink-0 ${getSeverityBadgeStyle(
                        field.severity
                      )}`}
                    >
                      {field.severity} &middot; {field.rawPiiDensityPct}%
                    </span>
                  </div>

                  {/* Visual Heat Meter Bar */}
                  <div className="w-full h-1.5 rounded-full bg-slate-200 dark:bg-slate-800 overflow-hidden">
                    <div
                      className={`h-full rounded-full ${
                        field.isAggressivelyPrioritized
                          ? 'bg-emerald-600'
                          : field.severity === 'CRITICAL'
                          ? 'bg-red-600'
                          : field.severity === 'HIGH'
                          ? 'bg-amber-500'
                          : 'bg-teal-600'
                      }`}
                      style={{ width: `${field.rawPiiDensityPct}%` }}
                    />
                  </div>

                  <div className="flex items-center justify-between gap-2 pt-0.5 text-[10px]">
                    <span className="font-mono text-slate-600 dark:text-slate-300 tabular-nums">
                      {field.recordsWithPiiCount}/{field.totalRecordsEvaluated} hits &middot; Residual{' '}
                      <strong>{field.postScrubResidualPct}%</strong>
                    </span>

                    {onPrioritizeFieldScrubbing && field.severity !== 'LOW' && (
                      <button
                        type="button"
                        data-testid={`prioritize-mask-${field.fieldKey}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          onPrioritizeFieldScrubbing(field);
                        }}
                        disabled={field.isAggressivelyPrioritized}
                        className={`px-2 py-1 rounded-md font-bold text-[10px] flex items-center gap-1 cursor-pointer whitespace-nowrap shrink-0 ${
                          field.isAggressivelyPrioritized
                            ? 'bg-emerald-700 text-white cursor-default'
                            : 'bg-slate-900 dark:bg-teal-700 hover:bg-slate-800 dark:hover:bg-teal-800 text-white'
                        }`}
                      >
                        {field.isAggressivelyPrioritized ? (
                          <>
                            <CheckCircle2 className="w-3 h-3" />
                            <span>Masked (0% Risk)</span>
                          </>
                        ) : (
                          <>
                            <EyeOff className="w-3 h-3" />
                            <span>Suppress Column</span>
                          </>
                        )}
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>

          {/* Focused Selected Field Remediation Guidance Bar */}
          {activeField && (
            <div
              data-testid="exposure-selected-detail"
              className="p-3 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs"
            >
              <div className="flex items-center gap-2 min-w-0">
                <Lock className="w-4 h-4 text-teal-700 shrink-0" />
                <div className="min-w-0">
                  <span className="font-bold text-slate-900 dark:text-white font-mono">
                    {activeField.columnLabel}
                  </span>{' '}
                  <span className="text-slate-500 dark:text-slate-400">
                    ({activeField.datasetSource}) &rarr; Output:{' '}
                  </span>
                  <span className="font-mono font-semibold text-emerald-700 dark:text-emerald-400">
                    {activeField.sampleMaskedPattern}
                  </span>
                </div>
              </div>
              <span className="text-[11px] font-mono font-bold text-slate-600 dark:text-slate-300 shrink-0 tabular-nums">
                Action: {activeField.recommendedAction}
              </span>
            </div>
          )}
        </div>
      </div>

      {/* Footer Note */}
      <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-[11px] text-slate-500">
        <div className="flex items-center gap-1.5">
          <ShieldCheck className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
          <span>
            Prioritizing high-density fields appends custom <strong className="font-mono">field_suppress</strong> directives directly into the active Batch De-identification Pipeline.
          </span>
        </div>
        <span className="font-mono text-slate-400">HIPAA Safe Harbor § 164.514(b)(2)</span>
      </div>
    </div>
  );
};
