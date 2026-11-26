/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * StatGrid — Dedicated clinical & operational KPI grid built on the blue-and-glass StatTile primitive.
 * Supports both declarative `items` mapping (encounters, triage, bed occupancy, critical labs, revenue)
 * and composable `<StatTile />` children so every role dashboard shares identical visual rhythm.
 */
import React from 'react';
import type { LucideIcon } from 'lucide-react';
import { StatTile, type StatTone } from './page';

export interface StatGridItem {
  id: string;
  label: string;
  value: React.ReactNode;
  hint?: string;
  icon?: LucideIcon;
  tone?: StatTone;
  onClick?: () => void;
  testId?: string;
}

export interface StatGridProps {
  /** Declarative list of clinical or operational KPIs mapped directly onto StatTile cards. */
  items?: ReadonlyArray<StatGridItem>;
  /** Optional custom StatTile children (backwards-compatible with existing screens). */
  children?: React.ReactNode;
  /** Responsive desktop column count (defaults to auto-fit 4 or 5 based on item count). */
  columns?: 2 | 3 | 4 | 5;
  /** Accessible landmark label for screen readers. */
  ariaLabel?: string;
  className?: string;
  testId?: string;
}

const COL_CLASSES: Record<2 | 3 | 4 | 5, string> = {
  2: 'grid-cols-1 sm:grid-cols-2',
  3: 'grid-cols-1 sm:grid-cols-2 lg:grid-cols-3',
  4: 'grid-cols-2 md:grid-cols-2 xl:grid-cols-4',
  5: 'grid-cols-2 md:grid-cols-3 xl:grid-cols-5',
};

export const StatGrid: React.FC<StatGridProps> = ({
  items,
  children,
  columns,
  ariaLabel,
  className,
  testId,
}) => {
  const resolvedCols: 2 | 3 | 4 | 5 =
    columns ?? (items ? (items.length <= 2 ? 2 : items.length === 3 ? 3 : items.length === 4 ? 4 : 5) : 5);

  const classes = ['grid gap-3 sm:gap-4', COL_CLASSES[resolvedCols], className].filter(Boolean).join(' ');

  return (
    <div
      data-testid={testId ?? 'stat-grid'}
      role={ariaLabel ? 'region' : undefined}
      aria-label={ariaLabel}
      className={classes}
    >
      {items
        ? items.map((item) => (
            <StatTile
              key={item.id}
              testId={item.testId ?? item.id}
              label={item.label}
              value={item.value}
              hint={item.hint}
              icon={item.icon}
              tone={item.tone}
              onClick={item.onClick}
            />
          ))
        : children}
    </div>
  );
};

export { StatTile };
export type { StatTone };
