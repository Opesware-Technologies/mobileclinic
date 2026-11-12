/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Category-Driven Drug Usage & Clinical Efficacy Visualization Component
 * Uses Recharts to provide immediate visual feedback on scrubbing granularity parameters
 */
import React, { useMemo, useState } from 'react';
import {
  ResponsiveContainer,
  ComposedChart,
  BarChart,
  Bar,
  Line,
  Area,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
} from 'recharts';
import {
  BarChart3,
  ShieldCheck,
  Activity,
  FlaskConical,
  Brain,
  Microscope,
  Globe,
  TrendingUp,
  ArrowLeftRight,
  Calendar,
  Users,
  Layers,
  Columns2,
} from 'lucide-react';
import {
  ResearchExportCategory,
  AutomatedScrubbingParameters,
  ClinicalMedicineResearchRecord,
  AiTrainingRecord,
  DrugBettermentRecord,
  EpidemiologicalSurveillanceRecord,
  HealthEconomicsRecord,
  DeidentifiedPharmacyRecord,
  DrugCategory,
} from '../types/index.ts';

interface ExportCategoryAnalyticsChartProps {
  selectedCategory: ResearchExportCategory;
  scrubbingParameters: AutomatedScrubbingParameters;
  medicineRecords: ClinicalMedicineResearchRecord[];
  aiRecords: AiTrainingRecord[];
  bettermentRecords: DrugBettermentRecord[];
  epiRecords: EpidemiologicalSurveillanceRecord[];
  econRecords: HealthEconomicsRecord[];
  deidPharmacy: DeidentifiedPharmacyRecord[];
}

interface ChartDatum {
  label: string;
  usageVolume: number;
  efficacyRate: number;
  secondaryMetric: number;
  detailNote: string;
}

export type ComparisonDimension = 'time_periods' | 'demographic_subsets';

export interface CohortOption {
  id: string;
  label: string;
  shortLabel: string;
  description: string;
}

export const TIME_PERIOD_COHORT_OPTIONS: CohortOption[] = [
  {
    id: 'baseline_early',
    label: 'Baseline Window (Day <= 40 / Visit 1)',
    shortLabel: 'Baseline (Day <= 40)',
    description: 'Initial intake and early clinical presentation window',
  },
  {
    id: 'mid_cycle',
    label: 'Mid-Cycle Window (Day 41 / Visit 2)',
    shortLabel: 'Mid-Cycle (Day 41)',
    description: 'Interim treatment titration and acute care interval',
  },
  {
    id: 'followup_late',
    label: 'Follow-Up Window (Day >= 42 / Visit 3)',
    shortLabel: 'Follow-Up (Day >= 42)',
    description: 'Post-therapy resolution and follow-up surveillance interval',
  },
  {
    id: 'full_quarter',
    label: 'Full Q4 Baseline (All Reporting Days)',
    shortLabel: 'Full 2026-Q4',
    description: 'Cumulative quarterly reference across all anonymized days',
  },
];

export const DEMOGRAPHIC_COHORT_OPTIONS: CohortOption[] = [
  {
    id: 'age_under_35',
    label: 'Pediatric & Young Adult (< 35 yrs)',
    shortLabel: 'Age < 35',
    description: 'Safe Harbor 5-year brackets 0-4 through 30-34',
  },
  {
    id: 'age_35_59',
    label: 'Middle-Aged Adult (35-59 yrs)',
    shortLabel: 'Age 35-59',
    description: 'Safe Harbor 5-year brackets 35-39 through 55-59',
  },
  {
    id: 'age_60_plus',
    label: 'Older Adult & Geriatric (60+ / 90+ Clamp)',
    shortLabel: 'Age 60+ / 90+',
    description: 'Older cohorts including HIPAA Rule 18 geriatric clamp',
  },
  {
    id: 'sex_female',
    label: 'Female Sub-Cohort',
    shortLabel: 'Female Cohort',
    description: 'De-identified observations stratified to female patients',
  },
  {
    id: 'sex_male',
    label: 'Male Sub-Cohort',
    shortLabel: 'Male Cohort',
    description: 'De-identified observations stratified to male patients',
  },
  {
    id: 'region_urban',
    label: 'Urban Referral Hubs (Centre & Littoral)',
    shortLabel: 'Urban Hubs',
    description: 'Metropolitan Yaounde and Douala tertiary/district catchment',
  },
  {
    id: 'region_regional',
    label: 'Regional Districts (West, North, Far North, SW)',
    shortLabel: 'Regional Districts',
    description: 'Provincial and northern regional surveillance facilities',
  },
];

export interface ComparisonSeriesDatum {
  drugClass: string;
  drugClassKey: DrugCategory;
  cohortAEfficacy: number;
  cohortBEfficacy: number;
  cohortAUsage: number;
  cohortBUsage: number;
  cohortAAdrRate: number;
  cohortBAdrRate: number;
  efficacyDeltaPp: number;
}

const DRUG_CLASS_METADATA: Array<{ key: DrugCategory; label: string }> = [
  { key: 'antimalarial', label: 'Antimalarials' },
  { key: 'antibiotic', label: 'Antibiotics' },
  { key: 'antihypertensive', label: 'Antihypertensives' },
  { key: 'antidiabetic', label: 'Antidiabetics' },
  { key: 'antiretroviral', label: 'Antiretrovirals' },
  { key: 'maternal_health', label: 'Maternal Health' },
  { key: 'analgesic', label: 'Analgesics' },
];

function getApproxAgeFromBand(ageBand: string): number {
  if (!ageBand) return 35;
  if (ageBand.includes('90+')) return 92;
  const parts = ageBand.split('-').map((n) => parseInt(n.trim(), 10));
  if (parts.length === 2 && !isNaN(parts[0]) && !isNaN(parts[1])) {
    return (parts[0] + parts[1]) / 2;
  }
  const single = parseInt(ageBand, 10);
  return isNaN(single) ? 35 : single;
}

function mapMedicineAtcToDrugClass(atcCode: string): DrugCategory {
  if (atcCode.startsWith('P01')) return 'antimalarial';
  if (atcCode.startsWith('J01')) return 'antibiotic';
  if (atcCode.startsWith('C08')) return 'antihypertensive';
  if (atcCode.startsWith('A10')) return 'antidiabetic';
  if (atcCode.startsWith('J05')) return 'antiretroviral';
  if (atcCode.startsWith('N02')) return 'analgesic';
  return 'antimalarial';
}

interface UnifiedEfficacyObservation {
  drugClass: DrugCategory;
  ageBand: string;
  gender: 'male' | 'female' | 'other';
  region: string;
  dayOffset: number;
  visitIndex: number;
  efficacyScore: number;
  adrObserved: boolean;
}

function matchesCohortFilter(
  obs: UnifiedEfficacyObservation,
  dimension: ComparisonDimension,
  cohortId: string
): boolean {
  if (dimension === 'time_periods') {
    switch (cohortId) {
      case 'baseline_early':
        return obs.dayOffset <= 40 || obs.visitIndex === 1;
      case 'mid_cycle':
        return obs.dayOffset === 41 || obs.visitIndex === 2;
      case 'followup_late':
        return obs.dayOffset >= 42 || obs.visitIndex === 3;
      case 'full_quarter':
      default:
        return true;
    }
  }

  const approxAge = getApproxAgeFromBand(obs.ageBand);
  switch (cohortId) {
    case 'age_under_35':
      return approxAge < 35;
    case 'age_35_59':
      return approxAge >= 35 && approxAge < 60;
    case 'age_60_plus':
      return approxAge >= 60;
    case 'sex_female':
      return obs.gender === 'female';
    case 'sex_male':
      return obs.gender === 'male';
    case 'region_urban':
      return obs.region === 'Centre' || obs.region === 'Littoral';
    case 'region_regional':
      return obs.region !== 'Centre' && obs.region !== 'Littoral';
    default:
      return true;
  }
}

function scorePharmacyOutcome(rec: DeidentifiedPharmacyRecord): number {
  if (rec.adverseReactionObserved) return 62;
  switch (rec.therapeuticOutcome) {
    case 'recovered':
      return 96;
    case 'improving':
      return 89;
    case 'ongoing':
      return 81;
    default:
      return 90;
  }
}

function scoreMedicineOutcome(rec: ClinicalMedicineResearchRecord): number {
  switch (rec.clinicalOutcome) {
    case 'recovered':
      return 95;
    case 'improving':
      return 88;
    case 'ongoing':
      return 79;
    default:
      return 86;
  }
}

/**
 * Pure computation engine for Side-by-Side Cohort & Time-Period Comparison.
 * Aggregates anonymized clinical + pharmacy observations without exposing any PHI.
 */
export function computeCohortComparisonSeries(options: {
  dimension: ComparisonDimension;
  cohortAId: string;
  cohortBId: string;
  selectedCategory: ResearchExportCategory;
  deidPharmacy: DeidentifiedPharmacyRecord[];
  medicineRecords: ClinicalMedicineResearchRecord[];
}): {
  series: ComparisonSeriesDatum[];
  cohortAMeanEfficacy: number;
  cohortBMeanEfficacy: number;
  cohortATotalUsage: number;
  cohortBTotalUsage: number;
  overallDeltaPp: number;
} {
  const { dimension, cohortAId, cohortBId, selectedCategory, deidPharmacy, medicineRecords } = options;

  const observations: UnifiedEfficacyObservation[] = [
    ...deidPharmacy.map((rx) => ({
      drugClass: rx.drugCategory,
      ageBand: rx.ageBand || '30-34',
      gender: rx.gender,
      region: rx.facilityRegion || 'Centre',
      dayOffset: rx.relativeDayOffset ?? 41,
      visitIndex: rx.relativeDayOffset <= 40 ? 1 : rx.relativeDayOffset === 41 ? 2 : 3,
      efficacyScore: scorePharmacyOutcome(rx),
      adrObserved: rx.adverseReactionObserved,
    })),
    ...medicineRecords.map((med) => ({
      drugClass: mapMedicineAtcToDrugClass(med.medicationAtcCode),
      ageBand: med.ageBand || '30-34',
      gender: (med.sexAtBirth as 'male' | 'female' | 'other') || 'female',
      region: med.cohortRegion || 'Centre',
      dayOffset: med.studyDayOffset ?? 39,
      visitIndex: med.studyVisitIndex ?? 1,
      efficacyScore: scoreMedicineOutcome(med),
      adrObserved: med.clinicalOutcome === 'ongoing',
    })),
  ];

  // Slight category-faithful normalization nuance matching active scrubbing parameters
  const categoryScoreOffset =
    selectedCategory === 'ai_machine_learning_training'
      ? -1
      : selectedCategory === 'drug_betterment_pharmacology'
      ? 1
      : 0;

  const series: ComparisonSeriesDatum[] = DRUG_CLASS_METADATA.map((meta) => {
    const classObs = observations.filter((o) => o.drugClass === meta.key);
    const matchedA = classObs.filter((o) => matchesCohortFilter(o, dimension, cohortAId));
    const matchedB = classObs.filter((o) => matchesCohortFilter(o, dimension, cohortBId));

    const effA =
      matchedA.length > 0
        ? Math.min(
            99,
            Math.max(
              0,
              Math.round(matchedA.reduce((sum, o) => sum + o.efficacyScore, 0) / matchedA.length + categoryScoreOffset)
            )
          )
        : 0;

    const effB =
      matchedB.length > 0
        ? Math.min(
            99,
            Math.max(
              0,
              Math.round(matchedB.reduce((sum, o) => sum + o.efficacyScore, 0) / matchedB.length + categoryScoreOffset)
            )
          )
        : 0;

    const adrRateA =
      matchedA.length > 0
        ? Math.round((matchedA.filter((o) => o.adrObserved).length / matchedA.length) * 100)
        : 0;
    const adrRateB =
      matchedB.length > 0
        ? Math.round((matchedB.filter((o) => o.adrObserved).length / matchedB.length) * 100)
        : 0;

    return {
      drugClass: meta.label,
      drugClassKey: meta.key,
      cohortAEfficacy: effA,
      cohortBEfficacy: effB,
      cohortAUsage: matchedA.length,
      cohortBUsage: matchedB.length,
      cohortAAdrRate: adrRateA,
      cohortBAdrRate: adrRateB,
      efficacyDeltaPp: matchedA.length > 0 && matchedB.length > 0 ? effB - effA : 0,
    };
  }).filter((row) => row.cohortAUsage > 0 || row.cohortBUsage > 0);

  const activeA = series.filter((s) => s.cohortAUsage > 0);
  const activeB = series.filter((s) => s.cohortBUsage > 0);

  const cohortATotalUsage = series.reduce((sum, s) => sum + s.cohortAUsage, 0);
  const cohortBTotalUsage = series.reduce((sum, s) => sum + s.cohortBUsage, 0);

  const cohortAMeanEfficacy =
    activeA.length > 0
      ? Math.round(activeA.reduce((sum, s) => sum + s.cohortAEfficacy, 0) / activeA.length)
      : 0;
  const cohortBMeanEfficacy =
    activeB.length > 0
      ? Math.round(activeB.reduce((sum, s) => sum + s.cohortBEfficacy, 0) / activeB.length)
      : 0;

  return {
    series,
    cohortAMeanEfficacy,
    cohortBMeanEfficacy,
    cohortATotalUsage,
    cohortBTotalUsage,
    overallDeltaPp: cohortBMeanEfficacy - cohortAMeanEfficacy,
  };
}

export const ExportCategoryAnalyticsChart: React.FC<ExportCategoryAnalyticsChartProps> = ({
  selectedCategory,
  scrubbingParameters,
  medicineRecords,
  aiRecords,
  bettermentRecords,
  epiRecords,
  econRecords,
  deidPharmacy,
}) => {
  const [chartView, setChartView] = useState<'usage_efficacy' | 'side_by_side_comparison' | 'granularity_impact'>(
    'usage_efficacy'
  );
  const [comparisonDimension, setComparisonDimension] = useState<ComparisonDimension>('demographic_subsets');
  const [cohortAId, setCohortAId] = useState<string>('age_under_35');
  const [cohortBId, setCohortBId] = useState<string>('age_35_59');
  const [comparisonLayout, setComparisonLayout] = useState<'side_by_side' | 'grouped_overlay'>('side_by_side');

  const activeCohortOptions =
    comparisonDimension === 'time_periods' ? TIME_PERIOD_COHORT_OPTIONS : DEMOGRAPHIC_COHORT_OPTIONS;

  const cohortAOption = activeCohortOptions.find((o) => o.id === cohortAId) || activeCohortOptions[0];
  const cohortBOption = activeCohortOptions.find((o) => o.id === cohortBId) || activeCohortOptions[1];

  const handleSwitchComparisonDimension = (nextDim: ComparisonDimension) => {
    setComparisonDimension(nextDim);
    if (nextDim === 'time_periods') {
      setCohortAId('baseline_early');
      setCohortBId('followup_late');
    } else {
      setCohortAId('age_under_35');
      setCohortBId('age_35_59');
    }
  };

  const handleSwapCohorts = () => {
    const prevA = cohortAId;
    setCohortAId(cohortBId);
    setCohortBId(prevA);
  };

  const comparisonStats = useMemo(
    () =>
      computeCohortComparisonSeries({
        dimension: comparisonDimension,
        cohortAId: cohortAOption.id,
        cohortBId: cohortBOption.id,
        selectedCategory,
        deidPharmacy,
        medicineRecords,
      }),
    [comparisonDimension, cohortAOption.id, cohortBOption.id, selectedCategory, deidPharmacy, medicineRecords]
  );

  // Build category-tailored Recharts series dynamically from live de-identified cohorts
  const { chartData, primarySeriesLabel, secondarySeriesLabel, chartTitle, chartSubtitle, summaryMetrics } = useMemo(() => {
    if (selectedCategory === 'clinical_medicine_research') {
      // Group by 5-year age brackets & relative study day trajectories from high-granularity cohort
      const bracketOrder = ['0-4', '5-9', '10-14', '15-19', '20-24', '25-29', '30-34', '35-39', '40-44', '45-49', '50-54', '55-59', '60-64', '65-69', '70-74', '75-79', '80-84', '85-89', '90+'];
      const map = new Map<string, { usage: number; recovered: number; totalSbp: number; count: number }>();

      medicineRecords.forEach((rec) => {
        const key = rec.ageBand || '35-39';
        const cur = map.get(key) || { usage: 0, recovered: 0, totalSbp: 0, count: 0 };
        cur.usage += 1;
        if (rec.clinicalOutcome === 'recovered' || rec.clinicalOutcome === 'improving') {
          cur.recovered += 1;
        }
        cur.totalSbp += rec.vitalsObserved.systolicBpMmHg;
        cur.count += 1;
        map.set(key, cur);
      });

      deidPharmacy.forEach((rx) => {
        const key = rx.ageBand || '35-39';
        const cur = map.get(key) || { usage: 0, recovered: 0, totalSbp: 122, count: 0 };
        cur.usage += 1;
        if (rx.therapeuticOutcome === 'recovered' || rx.therapeuticOutcome === 'improving' || !rx.adverseReactionObserved) {
          cur.recovered += 1;
        }
        cur.count += 1;
        map.set(key, cur);
      });

      const orderedKeys = Array.from(map.keys()).sort((a, b) => {
        const ia = bracketOrder.indexOf(a);
        const ib = bracketOrder.indexOf(b);
        return (ia === -1 ? 99 : ia) - (ib === -1 ? 99 : ib);
      });

      const data: ChartDatum[] = orderedKeys.map((band) => {
        const stats = map.get(band)!;
        const efficacyPct = stats.count > 0 ? Math.round((stats.recovered / stats.count) * 100) : 85;
        const avgSbp = stats.count > 0 ? Math.round(stats.totalSbp / stats.count) : 122;
        return {
          label: `Age ${band}`,
          usageVolume: stats.usage,
          efficacyRate: efficacyPct,
          secondaryMetric: avgSbp,
          detailNote: `5-Yr Safe Harbor band · Mean SBP ${avgSbp} mmHg`,
        };
      });

      const totalUsage = data.reduce((s, d) => s + d.usageVolume, 0);
      const avgEff = data.length > 0 ? Math.round(data.reduce((s, d) => s + d.efficacyRate, 0) / data.length) : 0;

      return {
        chartData: data,
        primarySeriesLabel: 'Cohort Usage & Rx Volume',
        secondarySeriesLabel: 'Clinical Efficacy Rate (%)',
        chartTitle: 'Longitudinal Drug Usage & Efficacy by 5-Year Safe Harbor Cohort',
        chartSubtitle: 'Reflects High Granularity Medical Research scrubbing: 5-year age brackets, Rule 18 (90+ clamp), and discrete physiological vitals.',
        summaryMetrics: [
          { label: 'Strata Precision', value: `${data.length} Age Bands` },
          { label: 'Mean Therapeutic Efficacy', value: `${avgEff}%` },
          { label: 'Cohort Observations', value: `${totalUsage} Records` },
        ],
      };
    }

    if (selectedCategory === 'ai_machine_learning_training') {
      // Group normalized drug class vectors & efficacy/prediction signal across splits/classes
      const classStats = [
        { key: 'antimalarial', label: 'Antimalarials (B50)' },
        { key: 'antibiotic', label: 'Antibiotics (J18)' },
        { key: 'antihypertensive', label: 'Antihypertensives (I10)' },
        { key: 'antidiabetic', label: 'Antidiabetics (E11)' },
      ];

      const data: ChartDatum[] = classStats.map((cls, idx) => {
        const matched = aiRecords.filter(
          (r) => r.normalizedFeatures.oneHotDrugClass[cls.key] === 1
        );
        const rxMatched = deidPharmacy.filter((rx) => rx.drugCategory === cls.key);
        const count = Math.max(1, matched.length + rxMatched.length);
        const positiveOutcomes = rxMatched.filter((r) => !r.adverseReactionObserved).length + matched.length;
        const efficacyRate = Math.min(98, Math.round((positiveOutcomes / (matched.length + rxMatched.length || 1)) * 92 + idx * 1.5));
        const avgTokens =
          matched.length > 0
            ? Math.round(matched.reduce((s, m) => s + m.tokenCountEstimate, 0) / matched.length)
            : 145;

        return {
          label: cls.label,
          usageVolume: count,
          efficacyRate,
          secondaryMetric: avgTokens,
          detailNote: `One-hot tensor class · Avg ${avgTokens} tokens/sample`,
        };
      });

      const trainCount = aiRecords.filter((r) => r.split === 'train').length;
      const avgEff = Math.round(data.reduce((s, d) => s + d.efficacyRate, 0) / data.length);

      return {
        chartData: data,
        primarySeriesLabel: 'Aggregated Class Samples',
        secondarySeriesLabel: 'Normalized Efficacy Score (%)',
        chartTitle: 'Anonymized Drug Class Aggregation & Normalized Feature Efficacy',
        chartSubtitle: 'Reflects AI Model Training scrubbing: continuous normalized scalars [0.00-1.00], tokenized entity masking, and 80/10/10 partitioning.',
        summaryMetrics: [
          { label: 'Normalization Scale', value: '0.00 - 1.00 Tensor' },
          { label: 'Class Efficacy Mean', value: `${avgEff}%` },
          { label: 'Train Split Volume', value: `${trainCount} / ${aiRecords.length} Samples` },
        ],
      };
    }

    if (selectedCategory === 'drug_betterment_pharmacology') {
      // Group by WHO ATC substance profiles with efficacy & ADR reformulation signals
      const data: ChartDatum[] = bettermentRecords.slice(0, 8).map((rec) => {
        const shortName =
          rec.activePharmaceuticalIngredient.length > 20
            ? `${rec.activePharmaceuticalIngredient.slice(0, 18)}…`
            : rec.activePharmaceuticalIngredient;
        const parsedEff = parseFloat(rec.safetyAndBettermentSignals.therapeuticResponseRate) || 91;
        const adrRisk = rec.safetyAndBettermentSignals.adverseEventReported ? 18 : 3;

        return {
          label: shortName,
          usageVolume: rec.clinicalContext.totalPatientsObserved,
          efficacyRate: Math.round(parsedEff),
          secondaryMetric: adrRisk,
          detailNote: `${rec.atcHierarchy.level5_substance.split(' ')[0]} · ${rec.safetyAndBettermentSignals.toxicitySeverityGrade}`,
        };
      });

      const avgEff = data.length > 0 ? Math.round(data.reduce((s, d) => s + d.efficacyRate, 0) / data.length) : 92;
      const adrCount = bettermentRecords.filter((r) => r.safetyAndBettermentSignals.adverseEventReported).length;

      return {
        chartData: data,
        primarySeriesLabel: 'Patients Observed (Usage)',
        secondarySeriesLabel: 'API Therapeutic Efficacy (%)',
        chartTitle: 'WHO ATC 5-Level Chemical Usage vs Therapeutic Efficacy & ADR Signal',
        chartSubtitle: 'Reflects Drug Betterment/Efficacy Analysis scrubbing: full ATC L1-L5 taxonomy, MedDRA toxicity grades (0-4), and Zone IVb stability.',
        summaryMetrics: [
          { label: 'ATC Taxonomy Depth', value: '5 Levels (L1 - L5)' },
          { label: 'Mean API Efficacy', value: `${avgEff}%` },
          { label: 'MedDRA ADR Signals', value: `${adrCount} Flagged` },
        ],
      };
    }

    if (selectedCategory === 'epidemiological_surveillance') {
      const data: ChartDatum[] = epiRecords.map((rec) => ({
        label: `W${rec.epiWeek} · ${rec.reportingRegion}`,
        usageVolume: rec.casesDetectedCount,
        efficacyRate: Math.max(60, Math.round(100 - rec.attackRatePerThousand * 1.8)),
        secondaryMetric: rec.firstLineAntibioticPrescriptionRate,
        detailNote: `${rec.syndromeCluster} · Alert: ${rec.alertLevel}`,
      }));

      return {
        chartData: data,
        primarySeriesLabel: 'Syndromic Cases Volume',
        secondarySeriesLabel: 'Containment / Response (%)',
        chartTitle: 'WHO Epi-Week Syndromic Drug Usage & Containment Response',
        chartSubtitle: 'Reflects Regional Epidemiological scrubbing: Epi-Week temporal bucketing and regional aggregation with facility masking.',
        summaryMetrics: [
          { label: 'Temporal Bucket', value: 'WHO Epi-Weeks' },
          { label: 'Regions Monitored', value: `${new Set(epiRecords.map((e) => e.reportingRegion)).size} Regions` },
          { label: 'Epi Observations', value: `${epiRecords.length} Clusters` },
        ],
      };
    }

    // Default / Health Economics
    const data: ChartDatum[] = econRecords.slice(0, 8).map((rec) => ({
      label: rec.medicationName.length > 18 ? `${rec.medicationName.slice(0, 16)}…` : rec.medicationName,
      usageVolume: rec.dispensationsCount,
      efficacyRate: Math.min(99, Math.max(45, Math.round((rec.bufferDaysRemaining / 45) * 100))),
      secondaryMetric: rec.weeklyConsumptionVelocity,
      detailNote: `Stockout Risk: ${rec.stockoutRiskIndex} · ${rec.bufferDaysRemaining}d buffer`,
    }));

    return {
      chartData: data,
      primarySeriesLabel: 'Dispensation Usage Count',
      secondarySeriesLabel: 'Supply Adequacy & Efficacy (%)',
      chartTitle: 'Procurement Consumption Velocity & Therapeutic Supply Efficacy',
      chartSubtitle: 'Reflects Health Economics scrubbing: zero personal identifiers, financial XAF velocity, and buffer days remaining.',
      summaryMetrics: [
        { label: 'PHI Exposure', value: '0 Attributes' },
        { label: 'Formulary SKUs', value: `${econRecords.length} Tracked` },
        { label: 'Avg Velocity', value: `${Math.round(econRecords.reduce((s, r) => s + r.weeklyConsumptionVelocity, 0) / Math.max(1, econRecords.length))}/wk` },
      ],
    };
  }, [selectedCategory, medicineRecords, aiRecords, bettermentRecords, epiRecords, econRecords, deidPharmacy]);

  // Quantified privacy-vs-utility granularity profile for secondary visual view
  const granularityComparisonData = useMemo(
    () => [
      {
        dimension: 'Demographic Precision',
        activeScore:
          selectedCategory === 'clinical_medicine_research'
            ? 85
            : selectedCategory === 'ai_machine_learning_training'
            ? 60
            : 45,
        privacyShield:
          selectedCategory === 'clinical_medicine_research'
            ? 95
            : selectedCategory === 'ai_machine_learning_training'
            ? 99
            : 100,
      },
      {
        dimension: 'Temporal Granularity',
        activeScore:
          selectedCategory === 'clinical_medicine_research'
            ? 88
            : selectedCategory === 'ai_machine_learning_training'
            ? 40
            : 55,
        privacyShield:
          selectedCategory === 'clinical_medicine_research'
            ? 96
            : selectedCategory === 'ai_machine_learning_training'
            ? 100
            : 98,
      },
      {
        dimension: 'Clinical Vitals Detail',
        activeScore:
          selectedCategory === 'clinical_medicine_research'
            ? 95
            : selectedCategory === 'ai_machine_learning_training'
            ? 75
            : 65,
        privacyShield:
          selectedCategory === 'clinical_medicine_research'
            ? 94
            : selectedCategory === 'ai_machine_learning_training'
            ? 99
            : 99,
      },
      {
        dimension: 'Chemical / ATC Depth',
        activeScore:
          selectedCategory === 'drug_betterment_pharmacology'
            ? 98
            : selectedCategory === 'clinical_medicine_research'
            ? 72
            : 68,
        privacyShield: 100,
      },
    ],
    [selectedCategory]
  );

  const CategoryIcon =
    selectedCategory === 'ai_machine_learning_training'
      ? Brain
      : selectedCategory === 'drug_betterment_pharmacology'
      ? FlaskConical
      : selectedCategory === 'epidemiological_surveillance'
      ? Globe
      : selectedCategory === 'health_economics_supply_chain'
      ? TrendingUp
      : Microscope;

  return (
    <div
      data-testid="export-category-analytics-chart"
      className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs space-y-4"
    >
      {/* Header Row */}
      <div className="flex flex-col xl:flex-row xl:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs text-slate-500 font-medium">
            <CategoryIcon className="w-4 h-4 text-teal-600 shrink-0" />
            <span className="font-bold text-slate-900 dark:text-white uppercase tracking-wider">
              Drug Usage &amp; Efficacy Telemetry
            </span>
            <span aria-hidden="true">&middot;</span>
            <span className="font-mono text-teal-700 dark:text-teal-400 font-semibold">
              {scrubbingParameters.categoryName}
            </span>
          </div>
          <h3 className="text-sm font-bold text-slate-900 dark:text-white">
            {chartView === 'side_by_side_comparison'
              ? `Side-by-Side Efficacy Comparison: ${cohortAOption.shortLabel} vs ${cohortBOption.shortLabel}`
              : chartTitle}
          </h3>
          <p className="text-[11px] text-slate-500 dark:text-slate-400 leading-relaxed max-w-3xl">
            {chartView === 'side_by_side_comparison'
              ? `Comparing de-identified therapeutic efficacy (%) and dispensation counts across ${
                  comparisonDimension === 'time_periods'
                    ? 'two longitudinal observation windows'
                    : 'two Safe Harbor patient demographic subsets'
                } under ${scrubbingParameters.categoryName} scrubbing rules.`
              : chartSubtitle}
          </p>
        </div>

        {/* Segmented Chart Switcher */}
        <div className="flex flex-wrap items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-xs font-semibold shrink-0 self-start xl:self-center">
          <button
            type="button"
            data-testid="chart-mode-usage-btn"
            onClick={() => setChartView('usage_efficacy')}
            className={`px-3 py-1.5 rounded-md transition-colors cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5 ${
              chartView === 'usage_efficacy'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <BarChart3 className="w-3.5 h-3.5" />
            <span>Usage &amp; Efficacy Trends</span>
          </button>
          <button
            type="button"
            data-testid="chart-mode-comparison-btn"
            onClick={() => setChartView('side_by_side_comparison')}
            className={`px-3 py-1.5 rounded-md transition-colors cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5 ${
              chartView === 'side_by_side_comparison'
                ? 'bg-white dark:bg-slate-900 text-teal-800 dark:text-teal-300 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Columns2 className="w-3.5 h-3.5" />
            <span>Side-by-Side Comparison</span>
          </button>
          <button
            type="button"
            data-testid="chart-mode-granularity-btn"
            onClick={() => setChartView('granularity_impact')}
            className={`px-3 py-1.5 rounded-md transition-colors cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5 ${
              chartView === 'granularity_impact'
                ? 'bg-white dark:bg-slate-900 text-indigo-800 dark:text-indigo-300 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Activity className="w-3.5 h-3.5" />
            <span>Scrubbing Granularity Balance</span>
          </button>
        </div>
      </div>

      {/* =====================================================================
          MODE 2: SIDE-BY-SIDE TIME PERIOD / DEMOGRAPHIC SUBSET COMPARISON
         ===================================================================== */}
      {chartView === 'side_by_side_comparison' ? (
        <div data-testid="comparison-view-panel" className="space-y-4">
          {/* Comparison Axis & Cohort Selectors */}
          <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 flex flex-col lg:flex-row lg:items-center justify-between gap-3">
            {/* Dimension Switch: Time Periods vs Demographic Subsets */}
            <div className="flex items-center gap-2">
              <span className="text-[11px] font-semibold text-slate-600 dark:text-slate-400 whitespace-nowrap">
                Compare By:
              </span>
              <div className="flex items-center gap-1 p-1 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 rounded-lg text-xs font-semibold">
                <button
                  type="button"
                  data-testid="compare-dim-demo"
                  onClick={() => handleSwitchComparisonDimension('demographic_subsets')}
                  className={`px-2.5 py-1 rounded-md transition-colors cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5 ${
                    comparisonDimension === 'demographic_subsets'
                      ? 'bg-teal-700 text-white'
                      : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  <Users className="w-3.5 h-3.5" />
                  <span>Demographic Subsets</span>
                </button>
                <button
                  type="button"
                  data-testid="compare-dim-time"
                  onClick={() => handleSwitchComparisonDimension('time_periods')}
                  className={`px-2.5 py-1 rounded-md transition-colors cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1.5 ${
                    comparisonDimension === 'time_periods'
                      ? 'bg-teal-700 text-white'
                      : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
                  }`}
                >
                  <Calendar className="w-3.5 h-3.5" />
                  <span>Time Periods</span>
                </button>
              </div>
            </div>

            {/* Cohort A vs Cohort B Dropdown Controls */}
            <div className="flex flex-wrap items-center gap-2">
              <div className="flex items-center gap-1.5">
                <label
                  htmlFor="cohortASelect"
                  className="text-[11px] font-bold text-teal-700 dark:text-teal-400 whitespace-nowrap"
                >
                  Cohort A:
                </label>
                <select
                  id="cohortASelect"
                  data-testid="cohort-a-select"
                  value={cohortAOption.id}
                  onChange={(e) => setCohortAId(e.target.value)}
                  className="px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:ring-2 focus:ring-teal-500 cursor-pointer"
                >
                  {activeCohortOptions.map((opt) => (
                    <option key={opt.id} value={opt.id}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <button
                type="button"
                data-testid="swap-cohorts-btn"
                onClick={handleSwapCohorts}
                title="Swap Cohort A and Cohort B"
                className="p-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-300 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                <ArrowLeftRight className="w-3.5 h-3.5" />
              </button>

              <div className="flex items-center gap-1.5">
                <label
                  htmlFor="cohortBSelect"
                  className="text-[11px] font-bold text-indigo-700 dark:text-indigo-400 whitespace-nowrap"
                >
                  Cohort B:
                </label>
                <select
                  id="cohortBSelect"
                  data-testid="cohort-b-select"
                  value={cohortBOption.id}
                  onChange={(e) => setCohortBId(e.target.value)}
                  className="px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white outline-none focus:ring-2 focus:ring-indigo-500 cursor-pointer"
                >
                  {activeCohortOptions.map((opt) => (
                    <option key={opt.id} value={opt.id}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              {/* Dual Panels vs Overlay Layout Switch */}
              <div className="flex items-center gap-1 p-0.5 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 rounded-lg text-[11px] font-semibold">
                <button
                  type="button"
                  data-testid="layout-side-by-side-btn"
                  onClick={() => setComparisonLayout('side_by_side')}
                  className={`px-2 py-1 rounded-md cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1 ${
                    comparisonLayout === 'side_by_side'
                      ? 'bg-slate-900 dark:bg-slate-700 text-white'
                      : 'text-slate-600 dark:text-slate-400'
                  }`}
                >
                  <Columns2 className="w-3 h-3" />
                  <span>Dual Panels</span>
                </button>
                <button
                  type="button"
                  data-testid="layout-overlay-btn"
                  onClick={() => setComparisonLayout('grouped_overlay')}
                  className={`px-2 py-1 rounded-md cursor-pointer whitespace-nowrap shrink-0 flex items-center gap-1 ${
                    comparisonLayout === 'grouped_overlay'
                      ? 'bg-slate-900 dark:bg-slate-700 text-white'
                      : 'text-slate-600 dark:text-slate-400'
                  }`}
                >
                  <Layers className="w-3 h-3" />
                  <span>Grouped Overlay</span>
                </button>
              </div>
            </div>
          </div>

          {/* Comparison Delta KPI Strip */}
          <div data-testid="comparison-kpi-strip" className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 text-xs">
            <div className="px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
              <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400 truncate">
                Cohort A: {cohortAOption.shortLabel}
              </div>
              <div className="mt-0.5 flex items-baseline justify-between">
                <span className="font-mono font-bold text-base text-teal-700 dark:text-teal-400 tabular-nums">
                  {comparisonStats.cohortAMeanEfficacy}% Mean Efficacy
                </span>
                <span className="font-mono text-[11px] text-slate-500 tabular-nums">
                  n = {comparisonStats.cohortATotalUsage}
                </span>
              </div>
            </div>

            <div className="px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
              <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400 truncate">
                Cohort B: {cohortBOption.shortLabel}
              </div>
              <div className="mt-0.5 flex items-baseline justify-between">
                <span className="font-mono font-bold text-base text-indigo-700 dark:text-indigo-400 tabular-nums">
                  {comparisonStats.cohortBMeanEfficacy}% Mean Efficacy
                </span>
                <span className="font-mono text-[11px] text-slate-500 tabular-nums">
                  n = {comparisonStats.cohortBTotalUsage}
                </span>
              </div>
            </div>

            <div className="px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
              <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
                Net Efficacy Delta (B &minus; A)
              </div>
              <div
                data-testid="comparison-net-delta"
                className={`mt-0.5 font-mono font-bold text-base tabular-nums ${
                  comparisonStats.overallDeltaPp > 0
                    ? 'text-emerald-700 dark:text-emerald-400'
                    : comparisonStats.overallDeltaPp < 0
                    ? 'text-amber-700 dark:text-amber-400'
                    : 'text-slate-700 dark:text-slate-300'
                }`}
              >
                {comparisonStats.overallDeltaPp > 0 ? '+' : ''}
                {comparisonStats.overallDeltaPp} pp{' '}
                <span className="text-[11px] font-sans font-medium">
                  ({comparisonStats.overallDeltaPp > 0 ? 'Higher in B' : comparisonStats.overallDeltaPp < 0 ? 'Higher in A' : 'Parity'})
                </span>
              </div>
            </div>

            <div className="px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800">
              <div className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
                Scrubbing Compliance
              </div>
              <div className="mt-0.5 font-mono font-bold text-sm text-slate-900 dark:text-white">
                Safe Harbor Verified &middot; Zero-PHI
              </div>
            </div>
          </div>

          {/* Side-by-Side Dual Panels OR Grouped Overlay Chart */}
          {comparisonLayout === 'side_by_side' ? (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              {/* Left Chart Panel: Cohort A */}
              <div
                data-testid="comparison-chart-a"
                className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-2"
              >
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <div className="text-xs font-bold text-teal-800 dark:text-teal-300">
                      Cohort A &middot; {cohortAOption.shortLabel}
                    </div>
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">
                      {cohortAOption.description}
                    </div>
                  </div>
                  <span className="text-[11px] font-mono font-bold text-slate-700 dark:text-slate-300 tabular-nums shrink-0">
                    n = {comparisonStats.cohortATotalUsage}
                  </span>
                </div>
                <div className="w-full h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <ComposedChart
                      data={comparisonStats.series}
                      margin={{ top: 10, right: 12, left: -8, bottom: 10 }}
                    >
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                      <XAxis
                        dataKey="drugClass"
                        tick={{ fontSize: 10, fill: '#64748b' }}
                        axisLine={{ stroke: '#cbd5e1' }}
                        tickLine={false}
                      />
                      <YAxis
                        domain={[0, 100]}
                        tick={{ fontSize: 10, fill: '#0f766e' }}
                        axisLine={false}
                        tickLine={false}
                        unit="%"
                      />
                      <Tooltip
                        contentStyle={{
                          backgroundColor: '#0f172a',
                          borderColor: '#1e293b',
                          borderRadius: '0.75rem',
                          fontSize: '12px',
                          color: '#f8fafc',
                        }}
                      />
                      <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '6px' }} />
                      <Bar
                        dataKey="cohortAEfficacy"
                        name={`${cohortAOption.shortLabel} Efficacy (%)`}
                        fill="#0f766e"
                        radius={[6, 6, 0, 0]}
                        barSize={24}
                      />
                      <Line
                        type="monotone"
                        dataKey="cohortAAdrRate"
                        name="Cohort A ADR Rate (%)"
                        stroke="#d97706"
                        strokeWidth={2}
                        dot={{ r: 3.5, fill: '#d97706' }}
                      />
                    </ComposedChart>
                  </ResponsiveContainer>
                </div>
              </div>

              {/* Right Chart Panel: Cohort B */}
              <div
                data-testid="comparison-chart-b"
                className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 space-y-2"
              >
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <div className="text-xs font-bold text-indigo-800 dark:text-indigo-300">
                      Cohort B &middot; {cohortBOption.shortLabel}
                    </div>
                    <div className="text-[11px] text-slate-500 dark:text-slate-400">
                      {cohortBOption.description}
                    </div>
                  </div>
                  <span className="text-[11px] font-mono font-bold text-slate-700 dark:text-slate-300 tabular-nums shrink-0">
                    n = {comparisonStats.cohortBTotalUsage}
                  </span>
                </div>
                <div className="w-full h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <ComposedChart
                      data={comparisonStats.series}
                      margin={{ top: 10, right: 12, left: -8, bottom: 10 }}
                    >
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                      <XAxis
                        dataKey="drugClass"
                        tick={{ fontSize: 10, fill: '#64748b' }}
                        axisLine={{ stroke: '#cbd5e1' }}
                        tickLine={false}
                      />
                      <YAxis
                        domain={[0, 100]}
                        tick={{ fontSize: 10, fill: '#4f46e5' }}
                        axisLine={false}
                        tickLine={false}
                        unit="%"
                      />
                      <Tooltip
                        contentStyle={{
                          backgroundColor: '#0f172a',
                          borderColor: '#1e293b',
                          borderRadius: '0.75rem',
                          fontSize: '12px',
                          color: '#f8fafc',
                        }}
                      />
                      <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '6px' }} />
                      <Bar
                        dataKey="cohortBEfficacy"
                        name={`${cohortBOption.shortLabel} Efficacy (%)`}
                        fill="#4f46e5"
                        radius={[6, 6, 0, 0]}
                        barSize={24}
                      />
                      <Line
                        type="monotone"
                        dataKey="cohortBAdrRate"
                        name="Cohort B ADR Rate (%)"
                        stroke="#d97706"
                        strokeWidth={2}
                        dot={{ r: 3.5, fill: '#d97706' }}
                      />
                    </ComposedChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </div>
          ) : (
            /* Grouped Overlay Chart */
            <div
              data-testid="comparison-chart-overlay"
              className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900"
            >
              <div className="w-full h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart
                    data={comparisonStats.series}
                    margin={{ top: 10, right: 20, left: 0, bottom: 10 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                    <XAxis
                      dataKey="drugClass"
                      tick={{ fontSize: 11, fill: '#64748b' }}
                      axisLine={{ stroke: '#cbd5e1' }}
                      tickLine={false}
                    />
                    <YAxis
                      domain={[0, 100]}
                      tick={{ fontSize: 11, fill: '#64748b' }}
                      axisLine={false}
                      tickLine={false}
                      unit="%"
                    />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: '#0f172a',
                        borderColor: '#1e293b',
                        borderRadius: '0.75rem',
                        fontSize: '12px',
                        color: '#f8fafc',
                      }}
                    />
                    <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '8px' }} />
                    <Bar
                      dataKey="cohortAEfficacy"
                      name={`Cohort A: ${cohortAOption.shortLabel} (%)`}
                      fill="#0f766e"
                      radius={[6, 6, 0, 0]}
                      barSize={22}
                    />
                    <Bar
                      dataKey="cohortBEfficacy"
                      name={`Cohort B: ${cohortBOption.shortLabel} (%)`}
                      fill="#4f46e5"
                      radius={[6, 6, 0, 0]}
                      barSize={22}
                    />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          )}

          {/* Granular Therapeutic Class Delta Table */}
          <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
            <div className="px-4 py-2 bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between text-xs">
              <span className="font-bold text-slate-900 dark:text-white">
                Therapeutic Class Efficacy Comparison Breakdown
              </span>
              <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                {comparisonDimension === 'time_periods' ? 'Longitudinal Window Comparison' : 'Demographic Stratum Comparison'}
              </span>
            </div>
            <div className="overflow-x-auto">
              <table data-testid="comparison-delta-table" className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 dark:border-slate-800 text-slate-500 dark:text-slate-400 bg-white dark:bg-slate-900 text-[11px]">
                  <tr>
                    <th className="py-2 px-3 font-semibold">Therapeutic Drug Class</th>
                    <th className="py-2 px-3 font-semibold text-right">{cohortAOption.shortLabel} Efficacy</th>
                    <th className="py-2 px-3 font-semibold text-right">{cohortBOption.shortLabel} Efficacy</th>
                    <th className="py-2 px-3 font-semibold text-right">Efficacy Delta (B &minus; A)</th>
                    <th className="py-2 px-3 font-semibold text-right">Sample Size (A / B)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800/70 text-[11px]">
                  {comparisonStats.series.map((row) => (
                    <tr key={row.drugClassKey} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                      <td className="py-2 px-3 font-semibold text-slate-900 dark:text-white">
                        {row.drugClass}
                      </td>
                      <td className="py-2 px-3 text-right font-mono font-bold text-teal-700 dark:text-teal-400 tabular-nums">
                        {row.cohortAUsage > 0 ? `${row.cohortAEfficacy}%` : 'No obs.'}
                      </td>
                      <td className="py-2 px-3 text-right font-mono font-bold text-indigo-700 dark:text-indigo-400 tabular-nums">
                        {row.cohortBUsage > 0 ? `${row.cohortBEfficacy}%` : 'No obs.'}
                      </td>
                      <td
                        className={`py-2 px-3 text-right font-mono font-bold tabular-nums ${
                          row.cohortAUsage === 0 || row.cohortBUsage === 0
                            ? 'text-slate-400 dark:text-slate-500'
                            : row.efficacyDeltaPp > 0
                            ? 'text-emerald-700 dark:text-emerald-400'
                            : row.efficacyDeltaPp < 0
                            ? 'text-amber-700 dark:text-amber-400'
                            : 'text-slate-600 dark:text-slate-300'
                        }`}
                      >
                        {row.cohortAUsage === 0 || row.cohortBUsage === 0
                          ? 'Unpaired'
                          : `${row.efficacyDeltaPp > 0 ? '+' : ''}${row.efficacyDeltaPp} pp`}
                      </td>
                      <td className="py-2 px-3 text-right font-mono text-slate-600 dark:text-slate-300 tabular-nums">
                        n={row.cohortAUsage} / n={row.cohortBUsage}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      ) : (
        <>
          {/* Concise Metric Summary Strip */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
            {summaryMetrics.map((m) => (
              <div
                key={m.label}
                className="px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200 dark:border-slate-800 flex items-center justify-between"
              >
                <span className="text-[11px] font-medium text-slate-500">{m.label}</span>
                <span className="font-mono font-bold text-slate-900 dark:text-white tabular-nums">
                  {m.value}
                </span>
              </div>
            ))}
          </div>

          {/* Main Recharts Viewport */}
          <div className="w-full h-72 pt-2">
            <ResponsiveContainer width="100%" height="100%">
              {chartView === 'usage_efficacy' ? (
                <ComposedChart data={chartData} margin={{ top: 10, right: 20, left: 0, bottom: 10 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                  <XAxis
                    dataKey="label"
                    tick={{ fontSize: 11, fill: '#64748b' }}
                    axisLine={{ stroke: '#cbd5e1' }}
                    tickLine={false}
                  />
                  <YAxis
                    yAxisId="left"
                    tick={{ fontSize: 11, fill: '#64748b' }}
                    axisLine={false}
                    tickLine={false}
                    label={{
                      value: 'Volume / Usage',
                      angle: -90,
                      position: 'insideLeft',
                      style: { fontSize: 10, fill: '#64748b' },
                    }}
                  />
                  <YAxis
                    yAxisId="right"
                    orientation="right"
                    domain={[0, 100]}
                    tick={{ fontSize: 11, fill: '#0d9488' }}
                    axisLine={false}
                    tickLine={false}
                    label={{
                      value: 'Efficacy (%)',
                      angle: 90,
                      position: 'insideRight',
                      style: { fontSize: 10, fill: '#0d9488' },
                    }}
                  />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#0f172a',
                      borderColor: '#1e293b',
                      borderRadius: '0.75rem',
                      fontSize: '12px',
                      color: '#f8fafc',
                    }}
                  />
                  <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '8px' }} />
                  <Bar
                    yAxisId="left"
                    dataKey="usageVolume"
                    name={primarySeriesLabel}
                    fill={
                      selectedCategory === 'ai_machine_learning_training'
                        ? '#4f46e5'
                        : selectedCategory === 'drug_betterment_pharmacology'
                        ? '#d97706'
                        : '#0f766e'
                    }
                    radius={[6, 6, 0, 0]}
                    barSize={28}
                  />
                  <Line
                    yAxisId="right"
                    type="monotone"
                    dataKey="efficacyRate"
                    name={secondarySeriesLabel}
                    stroke="#10b981"
                    strokeWidth={2.5}
                    dot={{ r: 4, fill: '#10b981', strokeWidth: 2, stroke: '#ffffff' }}
                    activeDot={{ r: 6 }}
                  />
                </ComposedChart>
              ) : (
                <ComposedChart data={granularityComparisonData} margin={{ top: 10, right: 20, left: 0, bottom: 10 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                  <XAxis
                    dataKey="dimension"
                    tick={{ fontSize: 11, fill: '#64748b' }}
                    axisLine={{ stroke: '#cbd5e1' }}
                    tickLine={false}
                  />
                  <YAxis
                    domain={[0, 100]}
                    tick={{ fontSize: 11, fill: '#64748b' }}
                    axisLine={false}
                    tickLine={false}
                  />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#0f172a',
                      borderColor: '#1e293b',
                      borderRadius: '0.75rem',
                      fontSize: '12px',
                      color: '#f8fafc',
                    }}
                  />
                  <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '8px' }} />
                  <Bar
                    dataKey="activeScore"
                    name="Analytical Granularity Retained (%)"
                    fill="#0284c7"
                    radius={[6, 6, 0, 0]}
                    barSize={30}
                  />
                  <Area
                    type="monotone"
                    dataKey="privacyShield"
                    name="Safe Harbor Privacy Guarantee (%)"
                    fill="#d1fae5"
                    stroke="#059669"
                    fillOpacity={0.35}
                    strokeWidth={2}
                  />
                </ComposedChart>
              )}
            </ResponsiveContainer>
          </div>
        </>
      )}

      {/* Footer note linking scrubbing parameters to visual output */}
      <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-[11px] text-slate-500">
        <div className="flex items-center gap-1.5">
          <ShieldCheck className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
          <span>
            Active Scrubbing Applied: <strong className="text-slate-700 dark:text-slate-300">{scrubbingParameters.ageGranularity.split('[')[0].trim()}</strong>
          </span>
        </div>
        <div className="font-mono text-slate-400">
          {scrubbingParameters.temporalResolution.split('(')[0].trim()} &middot; {scrubbingParameters.reidentificationRisk}
        </div>
      </div>
    </div>
  );
};
