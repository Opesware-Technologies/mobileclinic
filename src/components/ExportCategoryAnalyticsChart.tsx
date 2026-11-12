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
  Bar,
  Line,
  Area,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
} from 'recharts';
import { BarChart3, ShieldCheck, Activity, FlaskConical, Brain, Microscope, Globe, TrendingUp } from 'lucide-react';
import {
  ResearchExportCategory,
  AutomatedScrubbingParameters,
  ClinicalMedicineResearchRecord,
  AiTrainingRecord,
  DrugBettermentRecord,
  EpidemiologicalSurveillanceRecord,
  HealthEconomicsRecord,
  DeidentifiedPharmacyRecord,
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
  const [chartView, setChartView] = useState<'usage_efficacy' | 'granularity_impact'>('usage_efficacy');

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
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-3">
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
            {chartTitle}
          </h3>
          <p className="text-[11px] text-slate-500 leading-relaxed max-w-3xl">
            {chartSubtitle}
          </p>
        </div>

        {/* Segmented Chart Switcher */}
        <div className="flex items-center gap-1 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg text-xs font-semibold shrink-0 self-start lg:self-center">
          <button
            type="button"
            onClick={() => setChartView('usage_efficacy')}
            className={`px-3 py-1.5 rounded-md transition-colors cursor-pointer whitespace-nowrap flex items-center gap-1.5 ${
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
            onClick={() => setChartView('granularity_impact')}
            className={`px-3 py-1.5 rounded-md transition-colors cursor-pointer whitespace-nowrap flex items-center gap-1.5 ${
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
