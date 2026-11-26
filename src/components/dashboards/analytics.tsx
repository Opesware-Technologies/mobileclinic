/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Dashboard Analytics & Quick-Action Kit
 * Clinical-blue frosted-glass radial gauges, Recharts 7-day trend visualizations,
 * horizontal distribution bars, and role-aware 1-click Quick-Action launchers.
 */
import React from 'react';
import type { LucideIcon } from 'lucide-react';
import {
  ResponsiveContainer,
  AreaChart,
  Area,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
} from 'recharts';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab, isKnownTab } from '../../navigation/permissions';
import type { AppRole } from '../../types/index';

export type GaugeTone = 'blue' | 'ok' | 'warn' | 'danger';

const GAUGE_STROKE: Record<GaugeTone, string> = {
  blue: '#1d4f91',
  ok: '#047857',
  warn: '#b45309',
  danger: '#b91c1c',
};

const GAUGE_TEXT: Record<GaugeTone, string> = {
  blue: 'text-[#1d4f91]',
  ok: 'text-emerald-700',
  warn: 'text-amber-700',
  danger: 'text-red-700',
};

/** Precision circular SVG radial gauge styled for frosted-glass clinical dashboards. */
export const RadialGaugeCard: React.FC<{
  title: string;
  subtitle?: string;
  valuePct: number;
  centerLabel?: string;
  caption?: string;
  tone?: GaugeTone;
  icon?: LucideIcon;
  language?: string;
  onClick?: () => void;
}> = ({ title, subtitle, valuePct, centerLabel, caption, tone = 'blue', icon: Icon, language, onClick }) => {
  const fr = language === 'fr';
  const clamped = Math.max(0, Math.min(100, Math.round(valuePct)));
  const radius = 44;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = circumference - (clamped / 100) * circumference;

  const content = (
    <div className="flex flex-col h-full justify-between gap-3">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <h3 className="text-sm font-semibold text-slate-900 truncate">{title}</h3>
          {subtitle && <p className="text-xs text-slate-500 mt-0.5 truncate">{subtitle}</p>}
        </div>
        {Icon && (
          <span
            aria-hidden="true"
            className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center shrink-0"
          >
            <Icon className="w-4 h-4" strokeWidth={1.75} />
          </span>
        )}
      </div>

      <div className="flex items-center gap-4 my-1">
        <div className="relative w-24 h-24 shrink-0">
          <svg viewBox="0 0 108 108" className="w-24 h-24 -rotate-90" aria-hidden="true">
            <circle
              cx="54"
              cy="54"
              r={radius}
              fill="none"
              stroke="rgba(148, 163, 184, 0.22)"
              strokeWidth="9"
            />
            <circle
              cx="54"
              cy="54"
              r={radius}
              fill="none"
              stroke={GAUGE_STROKE[tone]}
              strokeWidth="9"
              strokeLinecap="round"
              strokeDasharray={circumference}
              strokeDashoffset={dashOffset}
              style={{ transition: 'stroke-dashoffset 450ms ease' }}
            />
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center">
            <span className={`text-xl font-semibold tracking-tight tabular-nums ${GAUGE_TEXT[tone]}`}>
              {centerLabel ?? `${clamped}%`}
            </span>
          </div>
        </div>
        <div className="min-w-0 space-y-1">
          {caption && <p className="text-sm font-medium text-slate-800 leading-snug">{caption}</p>}
          <p className="text-xs text-slate-500">
            {tone === 'danger'
              ? (fr ? 'Seuil critique' : 'Critical threshold')
              : tone === 'warn'
                ? (fr ? 'Attention requise' : 'Attention needed')
                : (fr ? 'Dans la cible' : 'Within target range')}
          </p>
        </div>
      </div>
    </div>
  );

  if (onClick) {
    return (
      <button
        type="button"
        onClick={onClick}
        className="glass rounded-2xl p-5 text-left w-full hover:border-[#1d4f91]/50 transition-colors cursor-pointer"
      >
        {content}
      </button>
    );
  }
  return <section className="glass rounded-2xl p-5 min-w-0">{content}</section>;
};

export interface TrendPoint {
  label: string;
  primary: number;
  secondary?: number;
}

/** Frosted-glass Recharts Area / Bar trend panel in clinical blue. */
export const TrendChartCard: React.FC<{
  title: string;
  subtitle?: string;
  data: TrendPoint[];
  variant?: 'area' | 'bar';
  primaryName: string;
  secondaryName?: string;
  valueSuffix?: string;
  icon?: LucideIcon;
}> = ({ title, subtitle, data, variant = 'area', primaryName, secondaryName, valueSuffix = '', icon: Icon }) => {
  // jsdom has zero layout dimensions; guard Recharts ResponsiveContainer cleanly while rendering full responsive SVG in browsers
  const isJsdom = typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent);

  return (
    <section className="glass rounded-2xl p-5 min-w-0 flex flex-col gap-3">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h3 className="text-sm font-semibold text-slate-900 truncate">{title}</h3>
          {subtitle && <p className="text-xs text-slate-500 mt-0.5">{subtitle}</p>}
        </div>
        <div className="flex items-center gap-3 shrink-0">
          <span className="inline-flex items-center gap-1.5 text-xs text-slate-600">
            <span className="w-2.5 h-2.5 rounded-sm bg-[#1d4f91]" aria-hidden="true" />
            {primaryName}
          </span>
          {secondaryName && (
            <span className="inline-flex items-center gap-1.5 text-xs text-slate-500">
              <span className="w-2.5 h-2.5 rounded-sm bg-sky-400" aria-hidden="true" />
              {secondaryName}
            </span>
          )}
          {Icon && (
            <span
              aria-hidden="true"
              className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center"
            >
              <Icon className="w-4 h-4" strokeWidth={1.75} />
            </span>
          )}
        </div>
      </div>

      <div className="w-full h-[185px] min-w-0">
        {isJsdom ? (
          <div className="h-full flex items-end gap-2 pt-4">
            {data.map((pt) => (
              <div key={pt.label} className="flex-1 flex flex-col items-center gap-1">
                <span className="text-xs font-medium text-slate-700 tabular-nums">
                  {pt.primary}
                  {valueSuffix}
                </span>
                <div className="w-full h-16 rounded-t-md bg-[#1d4f91]/15" />
                <span className="text-xs text-slate-500">{pt.label}</span>
              </div>
            ))}
          </div>
        ) : (
          <ResponsiveContainer width="100%" height="100%">
            {variant === 'bar' ? (
              <BarChart data={data} margin={{ top: 8, right: 6, left: -18, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="rgba(148,163,184,0.22)" />
                <XAxis dataKey="label" tick={{ fontSize: 12, fill: '#64748b' }} axisLine={false} tickLine={false} />
                <YAxis tick={{ fontSize: 12, fill: '#64748b' }} axisLine={false} tickLine={false} allowDecimals={false} />
                <Tooltip
                  cursor={{ fill: 'rgba(29, 79, 145, 0.06)' }}
                  contentStyle={{
                    borderRadius: '12px',
                    border: '1px solid rgba(203, 213, 225, 0.9)',
                    backgroundColor: 'rgba(255, 255, 255, 0.96)',
                    fontSize: '12px',
                  }}
                  formatter={(val: unknown) => [`${val}${valueSuffix}`, primaryName]}
                />
                <Bar dataKey="primary" name={primaryName} fill="#1d4f91" radius={[6, 6, 0, 0]} maxBarSize={32} />
                {secondaryName && (
                  <Bar dataKey="secondary" name={secondaryName} fill="#38bdf8" radius={[6, 6, 0, 0]} maxBarSize={32} />
                )}
              </BarChart>
            ) : (
              <AreaChart data={data} margin={{ top: 8, right: 6, left: -18, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="rgba(148,163,184,0.22)" />
                <XAxis dataKey="label" tick={{ fontSize: 12, fill: '#64748b' }} axisLine={false} tickLine={false} />
                <YAxis tick={{ fontSize: 12, fill: '#64748b' }} axisLine={false} tickLine={false} allowDecimals={false} />
                <Tooltip
                  contentStyle={{
                    borderRadius: '12px',
                    border: '1px solid rgba(203, 213, 225, 0.9)',
                    backgroundColor: 'rgba(255, 255, 255, 0.96)',
                    fontSize: '12px',
                  }}
                />
                <Area
                  type="monotone"
                  dataKey="primary"
                  name={primaryName}
                  stroke="#1d4f91"
                  strokeWidth={2.25}
                  fill="#1d4f91"
                  fillOpacity={0.12}
                  activeDot={{ r: 4, fill: '#1d4f91' }}
                />
                {secondaryName && (
                  <Area
                    type="monotone"
                    dataKey="secondary"
                    name={secondaryName}
                    stroke="#0ea5e9"
                    strokeWidth={2}
                    fill="#0ea5e9"
                    fillOpacity={0.08}
                  />
                )}
              </AreaChart>
            )}
          </ResponsiveContainer>
        )}
      </div>
    </section>
  );
};

export interface DistributionSegment {
  label: string;
  count: number;
  tone: GaugeTone;
}

const SEG_BAR: Record<GaugeTone, string> = {
  blue: 'bg-[#1d4f91]',
  ok: 'bg-emerald-600',
  warn: 'bg-amber-500',
  danger: 'bg-red-600',
};

/** Compact horizontal bar distribution card (e.g., ED ESI acuity mix, Stock health, Shift mix). */
export const DistributionBarCard: React.FC<{
  title: string;
  subtitle?: string;
  segments: DistributionSegment[];
  icon?: LucideIcon;
}> = ({ title, subtitle, segments, icon: Icon }) => {
  const total = segments.reduce((acc, s) => acc + s.count, 0);
  return (
    <section className="glass rounded-2xl p-5 min-w-0 flex flex-col justify-between gap-3">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <h3 className="text-sm font-semibold text-slate-900 truncate">{title}</h3>
          {subtitle && <p className="text-xs text-slate-500 mt-0.5 truncate">{subtitle}</p>}
        </div>
        {Icon && (
          <span
            aria-hidden="true"
            className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center shrink-0"
          >
            <Icon className="w-4 h-4" strokeWidth={1.75} />
          </span>
        )}
      </div>

      <div className="space-y-2.5">
        {segments.map((seg) => {
          const pct = total > 0 ? Math.round((seg.count / total) * 100) : 0;
          return (
            <div key={seg.label} className="space-y-1">
              <div className="flex items-center justify-between text-xs gap-2">
                <span className="text-slate-700 font-medium truncate">{seg.label}</span>
                <span className="text-slate-600 tabular-nums shrink-0">
                  {seg.count} <span className="text-slate-400">({pct}%)</span>
                </span>
              </div>
              <div className="h-2 rounded-full bg-slate-200/70 overflow-hidden">
                <div
                  className={`h-full rounded-full ${SEG_BAR[seg.tone]}`}
                  style={{ width: `${Math.max(seg.count > 0 ? 4 : 0, pct)}%` }}
                />
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
};

export interface QuickActionItem {
  id: string;
  label: string;
  tab?: string;
  onClick?: () => void;
  icon: LucideIcon;
  primary?: boolean;
}

/** Single-line frosted-glass Quick-Action bar above dashboard metrics; hides unauthorized routes automatically. */
export const QuickActionStrip: React.FC<{
  actions: QuickActionItem[];
  onNavigate?: (tab: string) => void;
}> = ({ actions, onNavigate }) => {
  if (!onNavigate && !actions.some((a) => a.onClick)) return null;
  let roles: readonly AppRole[] | null = null;
  try {
    roles = useAuth().roles;
  } catch {
    roles = null;
  }
  const visible = actions.filter((a) => {
    if (a.onClick && !a.tab) return true;
    return !!a.tab && isKnownTab(a.tab) && (!roles || canSeeTab(roles, a.tab));
  });
  if (!visible.length) return null;

  return (
    <div className="flex flex-wrap items-center gap-2" role="toolbar" aria-label="Quick actions">
      {visible.map((a) => {
        const Icon = a.icon;
        return (
          <button
            key={a.id}
            type="button"
            onClick={() => {
              if (a.onClick) a.onClick();
              else if (a.tab && onNavigate) onNavigate(a.tab);
            }}
            className={`inline-flex items-center gap-2 min-h-10 px-3.5 rounded-xl text-sm font-medium whitespace-nowrap transition-colors cursor-pointer ${
              a.primary
                ? 'bg-[#1d4f91] text-white border border-[#1d4f91] hover:bg-[#173f75]'
                : 'glass text-slate-800 hover:border-[#1d4f91]/50 hover:text-[#1d4f91]'
            }`}
          >
            <Icon className="w-4 h-4 shrink-0" strokeWidth={1.75} />
            <span>{a.label}</span>
          </button>
        );
      })}
    </div>
  );
};
