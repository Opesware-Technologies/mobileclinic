/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Unit Tests for SaaS Platform Admin & Multi-Tenant Architecture
 * Developed by Opes Health Systems
 */

import { describe, it, expect, beforeEach, vi } from 'vitest';
import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { SaasPlatformAdmin } from '../SaasPlatformAdmin.tsx';

describe('SaaS Multi-Tenant Platform Engine & Admin', () => {
  beforeEach(() => {
    offlineDb.resetTenantHospitals();
  });

  it('initializes with 10 real demo tenant hospitals across Cameroon', () => {
    const tenants = offlineDb.getTenantHospitals();
    expect(tenants).toHaveLength(10);
    expect(tenants.some((t) => t.code === 'MIN-HGY-001')).toBe(true);
    expect(tenants.some((t) => t.code === 'MIN-HLD-002')).toBe(true);
    expect(tenants.some((t) => t.name.includes('Bonassama'))).toBe(true);
    expect(tenants.some((t) => t.name.includes('Garoua'))).toBe(true);
  });

  it('calculates platform-wide aggregate metrics accurately', () => {
    const metrics = offlineDb.getPlatformMetrics();
    expect(metrics.totalHospitals).toBe(10);
    expect(metrics.totalBeds).toBeGreaterThan(1500);
    expect(metrics.totalStaff).toBeGreaterThan(1000);
    expect(metrics.totalMonthlyPatients).toBeGreaterThan(30000);
    expect(metrics.totalMrrXaf).toBeGreaterThan(3000000);
    expect(metrics.slaUptime).toBe('99.98%');
  });

  it('allows dynamic creation and persistence of a new tenant hospital', () => {
    const newHospital = offlineDb.createTenantHospital({
      name: 'Hôpital de District de Sangmélima',
      legalEntity: 'Établissement Public de Santé du Dja-et-Lobo',
      code: 'MIN-HDS-011',
      category: 'District Hospital',
      region: 'South',
      district: 'Sangmélima',
      address: 'Centre Ville, Sangmélima',
      directorName: 'Dr. Joseph Ndongo',
      directorEmail: 'direction@sangmelima-hd.cm',
      directorPhone: '+237 677 999 111',
      bedCapacity: 110,
      activeStaff: 68,
      monthlyPatients: 2400,
      subscriptionPlan: 'District Hospital Tier',
      subscriptionStatus: 'active',
      monthlyFeeXaf: 450000,
      currency: 'XAF',
      billingCycle: 'monthly',
      lastSyncTimestamp: new Date().toISOString(),
      lastLoginTime: '2025-05-14T09:15:00Z',
      syncHealth: 'healthy',
      edgeStorageMb: 210,
      activeModules: ['Pharmacy Store', 'Inpatient Wards (IPD)', 'DHIS2 Export'],
    });

    expect(newHospital.id).toBeDefined();
    expect(offlineDb.getTenantHospitals()).toHaveLength(11);
    expect(offlineDb.getTenantHospital(newHospital.id)?.name).toBe('Hôpital de District de Sangmélima');
  });

  it('allows editing tenant hospital parameters in real-time', () => {
    const tenants = offlineDb.getTenantHospitals();
    const first = tenants[0];
    const updated = offlineDb.updateTenantHospital(first.id, {
      bedCapacity: 500,
      monthlyFeeXaf: 1050000,
      syncHealth: 'healthy',
    });

    expect(updated).toBe(true);
    const refreshed = offlineDb.getTenantHospital(first.id);
    expect(refreshed?.bedCapacity).toBe(500);
    expect(refreshed?.monthlyFeeXaf).toBe(1050000);
  });

  it('allows deleting and de-provisioning tenant hospitals from real data', () => {
    const tenants = offlineDb.getTenantHospitals();
    const target = tenants[0];
    const initialCount = tenants.length;

    const deleted = offlineDb.deleteTenantHospital(target.id);
    expect(deleted).toBe(true);

    const remaining = offlineDb.getTenantHospitals();
    expect(remaining).toHaveLength(initialCount - 1);
    expect(remaining.find((t) => t.id === target.id)).toBeUndefined();
  });

  it('allows resetting to the 10 demonstration hospitals at any time', () => {
    // Delete multiple
    const tenants = offlineDb.getTenantHospitals();
    offlineDb.deleteTenantHospital(tenants[0].id);
    offlineDb.deleteTenantHospital(tenants[1].id);
    expect(offlineDb.getTenantHospitals()).toHaveLength(8);

    // Reset
    const restored = offlineDb.resetTenantHospitals();
    expect(restored).toHaveLength(10);
    expect(offlineDb.getTenantHospitals()).toHaveLength(10);
  });

  it('impersonates tenant by updating active facility account parameters', () => {
    const tenants = offlineDb.getTenantHospitals();
    const target = tenants.find((t) => t.code === 'MIN-HRB-004')!;

    const impersonated = offlineDb.impersonateTenant(target.id);
    expect(impersonated).toBe(true);

    const currentFacility = offlineDb.getFacilityAccount();
    expect(currentFacility.facilityName).toBe(target.name);
    expect(currentFacility.minSanteCode).toBe(target.code);
    expect(currentFacility.region).toBe('West');
  });

  it('renders the Hospitals page with the hospital list and the Add hospital action', () => {
    render(<SaasPlatformAdmin language="en" view="registry" onSelectTab={() => {}} onDataMutated={() => {}} />);

    expect(screen.getByRole('heading', { level: 1, name: 'Hospitals' })).toBeInTheDocument();
    expect(screen.getAllByText(/Hôpital Général de Yaoundé/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Hôpital Laquintinie de Douala/i).length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Add hospital' })).toBeInTheDocument();
    expect(screen.queryByRole('tablist')).toBeNull();
  });

  it('overview (default view): stat tiles computed from the hospital list, revenue by plan, recent hospitals and activity', () => {
    render(<SaasPlatformAdmin language="en" onSelectTab={() => {}} onDataMutated={() => {}} />);

    expect(screen.getByRole('heading', { level: 1, name: 'Overview' })).toBeInTheDocument();
    const tenants = offlineDb.getTenantHospitals();
    const active = tenants.filter((t) => t.subscriptionStatus === 'active');
    const mrr = active.reduce((sum, t) => sum + t.monthlyFeeXaf, 0);
    for (const label of ['Monthly revenue', 'Annual run rate', 'On trial', 'Past due']) expect(screen.getAllByText(label).length).toBeGreaterThan(0);
    expect(screen.getByText(mrr.toLocaleString())).toBeInTheDocument();
    expect(screen.getByText((mrr * 12).toLocaleString())).toBeInTheDocument();
    expect(screen.getByTestId('stat-hospitals')).toHaveTextContent(String(tenants.length));
    expect(screen.getByTestId('stat-hospitals')).toHaveTextContent(`${active.length} active`);
    expect(screen.getByTestId('revenue-by-plan').querySelectorAll('li')).toHaveLength(new Set(active.map((t) => t.subscriptionPlan)).size);
    for (const title of ['Revenue by plan', 'Needs attention', 'Recently added hospitals', 'Recent activity']) {
      expect(screen.getByRole('heading', { level: 2, name: title })).toBeInTheDocument();
    }
    expect(screen.getByRole('button', { name: 'Add hospital' })).toBeInTheDocument();
    // The removed views are gone: no clinical records, no data licensing.
    expect(screen.queryByText(/Clinical records/i)).toBeNull();
    expect(screen.queryByText(/Data licensing/i)).toBeNull();
  });

  it('overview: "Needs attention" rows and the panel links open the matching page through onSelectTab', () => {
    const tenants = offlineDb.getTenantHospitals();
    offlineDb.updateTenantHospital(tenants[0].id, { subscriptionStatus: 'suspended' });
    offlineDb.updateTenantHospital(tenants[1].id, { subscriptionStatus: 'past_due' });
    const onSelectTab = vi.fn();
    render(<SaasPlatformAdmin language="en" onSelectTab={onSelectTab} onDataMutated={() => {}} />);

    fireEvent.click(screen.getByRole('button', { name: /Suspended hospitals/ }));
    expect(onSelectTab).toHaveBeenLastCalledWith('platform-hospitals');
    fireEvent.click(screen.getByRole('button', { name: /Hospitals past due/ }));
    expect(onSelectTab).toHaveBeenLastCalledWith('platform-subscriptions');
    fireEvent.click(screen.getByRole('button', { name: 'View all hospitals' }));
    expect(onSelectTab).toHaveBeenLastCalledWith('platform-hospitals');
    fireEvent.click(screen.getByRole('button', { name: 'View audit log' }));
    expect(onSelectTab).toHaveBeenLastCalledWith('platform-audit');
  });

  it('Features page without the server: explains instead of an empty page', () => {
    render(<SaasPlatformAdmin language="en" view="flags" onSelectTab={() => {}} onDataMutated={() => {}} />);
    expect(screen.getByRole('heading', { level: 1, name: 'Features' })).toBeInTheDocument();
    expect(screen.getByText(/signed in to the server/)).toBeInTheDocument();
  });

  it('provisions new facility with database schema, admin credentials, and audit log', () => {
    const initialLogsCount = offlineDb.getGlobalAuditLogs().length;
    const provisionResult = offlineDb.provisionNewFacilityWithSchemaAndAdmin({
      name: 'Polyclinique Sainte-Anne de Bafoussam',
      legalEntity: 'Société Civile Médicale Sainte-Anne',
      code: 'MIN-PSA-099',
      category: 'Regional Hospital',
      region: 'West',
      district: 'Bafoussam Urbain',
      address: 'Route de Foumban, Bafoussam',
      directorName: 'Dr. Anne-Marie Tchuente',
      directorEmail: 'dr.anne@sainte-anne.cm',
      directorPhone: '+237 677 888 222',
      adminName: 'M. Jean Talla',
      adminEmail: 'jtalla@sainte-anne.cm',
      bedCapacity: 95,
      activeStaff: 54,
      monthlyPatients: 1900,
      subscriptionPlan: 'District Hospital Tier',
      monthlyFeeXaf: 450000,
      initialModules: ['Clinical Encounters & EMR', 'Pharmacy Store', 'Inpatient Wards (IPD)'],
    });

    expect(provisionResult.tenant.id).toBeDefined();
    expect(provisionResult.tenant.code).toBe('MIN-PSA-099');
    expect(provisionResult.tenant.subscriptionStatus).toBe('active');
    expect(provisionResult.tenant.schemaVersion).toBe('v3.4-minsante-acid');
    expect(provisionResult.tenant.encryptionKeyId).toMatch(/^kms-cm-/);
    expect(provisionResult.adminUser.email).toBe('jtalla@sainte-anne.cm');
    expect(provisionResult.adminUser.role).toBe('admin');

    // Verify audit trail logged
    const updatedLogs = offlineDb.getGlobalAuditLogs();
    expect(updatedLogs.length).toBe(initialLogsCount + 1);
    expect(updatedLogs[0].actionType).toBe('FACILITY_PROVISIONED');
    expect(updatedLogs[0].securityHash).toBeDefined();
  });

  it('toggles facility status between active and suspended with audit trail', () => {
    const tenants = offlineDb.getTenantHospitals();
    const target = tenants[0];
    const prevStatus = target.subscriptionStatus;
    const newStatus = prevStatus === 'active' ? 'suspended' : 'active';

    const success = offlineDb.toggleFacilityStatus(target.id, newStatus);
    expect(success).toBe(true);

    const refreshed = offlineDb.getTenantHospitals().find((t) => t.id === target.id);
    expect(refreshed?.subscriptionStatus).toBe(newStatus);

    const latestLog = offlineDb.getGlobalAuditLogs()[0];
    expect(latestLog.actionType).toBe('STATUS_TOGGLED');
    expect(latestLog.facilityId).toBe(target.id);
  });

  it('retrieves omniscient cross-facility master records across all clinical domains', () => {
    const masterData = offlineDb.getOmniscientMasterRecords();

    expect(masterData.encounters.length).toBeGreaterThan(0);
    expect(masterData.patients.length).toBeGreaterThan(0);
    expect(masterData.prescriptions.length).toBeGreaterThan(0);
    expect(masterData.preconsults.length).toBeGreaterThan(0);
    expect(masterData.labOrders.length).toBeGreaterThan(0);
    expect(masterData.admissions.length).toBeGreaterThan(0);

    // Verify facility attribution metadata exists on cross-facility items
    const sampleEncounter = masterData.encounters[0];
    expect(sampleEncounter.facilityName).toBeDefined();
    expect(sampleEncounter.facilityCode).toBeDefined();
  });
});
