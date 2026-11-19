/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * PLACEHOLDER role dashboards so navigation can wire the dash-<role> screens. Area B replaces this file with the real components.
 * Developed by Opes Health Systems
 */
import React from 'react';

type DashProps = { language?: string };

function placeholder(en: string, fr: string): React.FC<DashProps> {
  const C: React.FC<DashProps> = ({ language }) =>
    React.createElement(
      'section',
      { className: 'max-w-6xl mx-auto p-4 md:p-6', 'data-testid': 'dashboard-placeholder' },
      React.createElement('h1', { className: 'text-xl font-bold text-slate-900' }, language === 'fr' ? fr : en),
      React.createElement('p', { className: 'text-sm text-slate-700 mt-2' }, language === 'fr' ? 'Utilisez le menu pour ouvrir vos écrans de travail.' : 'Use the menu to open your work screens.'),
    );
  C.displayName = en.replace(/\W/g, '');
  return C;
}

export const NurseDashboard = placeholder('Nurse dashboard', 'Tableau de bord infirmier');
export const PharmacistDashboard = placeholder('Pharmacy dashboard', 'Tableau de bord de la pharmacie');
export const LabDashboard = placeholder('Laboratory dashboard', 'Tableau de bord du laboratoire');
export const CashierDashboard = placeholder('Cashier dashboard', 'Tableau de bord de la caisse');
export const AccountantDashboard = placeholder('Finance dashboard', 'Tableau de bord financier');
export const HrDashboard = placeholder('HR dashboard', 'Tableau de bord RH');
export const ClinicianDashboard = placeholder('Doctor dashboard', 'Tableau de bord du médecin');
export const AdminDashboard = placeholder('Admin dashboard', 'Tableau de bord administrateur');
