/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Thin adapter for printed finance documents (payslip, refund note, report print-outs). Area E owns the shared DocumentHeader/DocumentFooter
 * (src/components/documents/**); until those are on main this adapter renders an equivalent neutral header/footer. SWAP: replace the two
 * components below with re-exports from '../documents' once that folder lands; callers do not change.
 */
import React from 'react';

export const DocumentHeader: React.FC<{ title: string; subtitle?: string; facilityName?: string; language?: string }> = ({ title, subtitle, facilityName }) => (
  <header className="border-b border-slate-300 pb-2 mb-3">
    <p className="text-sm font-semibold text-slate-700">{facilityName || 'Medicabria'}</p>
    <h2 className="text-lg font-bold text-slate-900">{title}</h2>
    {subtitle && <p className="text-sm text-slate-700">{subtitle}</p>}
  </header>
);

export const DocumentFooter: React.FC<{ language?: string }> = ({ language }) => (
  <footer className="border-t border-slate-300 pt-2 mt-3 text-xs text-slate-600">
    {language === 'fr' ? 'Imprimé le' : 'Printed'} {new Date().toISOString().slice(0, 10)} · medicabria.com · Developed by Opes Health Systems
  </footer>
);

/** Opens the browser print dialog for one document node only (the rest of the page is hidden by the print stylesheet below). */
export function printNode(id: string) {
  const el = document.getElementById(id);
  if (!el || typeof window.print !== 'function') return;
  el.setAttribute('data-print-target', 'true');
  try { window.print(); } finally { el.removeAttribute('data-print-target'); }
}

export const PrintStyle: React.FC = () => (
  <style>{'@media print { body * { visibility: hidden; } [data-print-target="true"], [data-print-target="true"] * { visibility: visible; } [data-print-target="true"] { position: absolute; left: 0; top: 0; width: 100%; } }'}</style>
);
