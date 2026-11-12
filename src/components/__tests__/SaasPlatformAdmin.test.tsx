/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Unit Tests for SaaS Platform Admin & Multi-Tenant Architecture
 * Developed by Opes Health Systems
 */

import { describe, it, expect, beforeEach } from 'vitest';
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

  it('renders SaasPlatformAdmin UI and displays tenant cards', () => {
    render(
      <SaasPlatformAdmin
        language="en"
        onSelectTab={() => {}}
        onDataMutated={() => {}}
      />
    );

    expect(screen.getByText(/SaaS Platform Multi-Tenant Master Operations/i)).toBeInTheDocument();
    expect(screen.getAllByText(/Hôpital Général de Yaoundé/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Hôpital Laquintinie de Douala/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Onboarding Wizard/i).length).toBeGreaterThan(0);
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

  it('renders the Data Licensing Hub tab in SaasPlatformAdmin and switches views', () => {
    render(
      <SaasPlatformAdmin
        language="en"
        onSelectTab={() => {}}
        onDataMutated={() => {}}
      />
    );

    const licensingTabButton = screen.getByRole('button', { name: /Data Licensing Hub/i });
    expect(licensingTabButton).toBeInTheDocument();

    fireEvent.click(licensingTabButton);

    expect(screen.getByText(/Hospital Data Licensing & Value Exchange Hub/i)).toBeInTheDocument();
    expect(screen.getByText(/1. Toggle HIPAA Data License Type/i)).toBeInTheDocument();
    expect(screen.getByText(/2. Define Preferred Compensation & Value Return Method/i)).toBeInTheDocument();
    expect(screen.getByText(/3. Review HIPAA-Compliant Data Sharing Agreement & Ratification/i)).toBeInTheDocument();
    expect(screen.getByText(/4. In-Kind Deliveries & Physical Supply Tracking Ledger/i)).toBeInTheDocument();
  });

  it('allows hospital owners to toggle between license types (research, public health, commercial)', () => {
    render(
      <SaasPlatformAdmin
        language="en"
        onSelectTab={() => {}}
        onDataMutated={() => {}}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: /Data Licensing Hub/i }));

    // Toggle to Commercial License
    const selectCommercialBtn = screen.getByRole('button', { name: /Select Commercial/i });
    fireEvent.click(selectCommercialBtn);

    // Verify persistence in offlineDb
    const tenants = offlineDb.getTenantHospitals();
    const agreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(agreement.licenseType).toContain('Commercial');
    expect(agreement.purposesAllowed).toContain('commercial_ai_training');

    // Toggle to Public Health License
    const selectPublicHealthBtn = screen.getByRole('button', { name: /Select Public Health/i });
    fireEvent.click(selectPublicHealthBtn);

    const refreshedAgreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(refreshedAgreement.licenseType).toContain('Public Health');
    expect(refreshedAgreement.purposesAllowed).toContain('epidemiological_surveillance');
  });

  it('allows hospital owners to define their preferred compensation method (cash, medical supplies, equipment)', () => {
    render(
      <SaasPlatformAdmin
        language="en"
        onSelectTab={() => {}}
        onDataMutated={() => {}}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: /Data Licensing Hub/i }));

    // Choose Medical Supplies
    const chooseSuppliesBtn = screen.getByRole('button', { name: /Choose Supplies/i });
    fireEvent.click(chooseSuppliesBtn);

    const tenants = offlineDb.getTenantHospitals();
    let agreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(agreement.compensationModel).toBe('medication_shipment');
    expect(agreement.preferredInKindCategory).toBe('Medications');

    // Choose Equipment
    const chooseEquipmentBtn = screen.getByRole('button', { name: /Choose Equipment/i });
    fireEvent.click(chooseEquipmentBtn);

    agreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(agreement.compensationModel).toBe('hospital_beds');
    expect(agreement.preferredInKindCategory).toBe('Beds & Furniture');

    // Choose Cash
    const chooseCashBtn = screen.getByRole('button', { name: /Choose Cash/i });
    fireEvent.click(chooseCashBtn);

    agreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(agreement.compensationModel).toBe('cash_xaf');
  });

  it('allows hospital director to review and digitally sign the HIPAA-compliant data sharing agreement', () => {
    render(
      <SaasPlatformAdmin
        language="en"
        onSelectTab={() => {}}
        onDataMutated={() => {}}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: /Data Licensing Hub/i }));

    // Find the agreement checkbox and sign button
    const checkbox = screen.getByRole('checkbox', { name: /I, as the authorized representative/i });
    fireEvent.click(checkbox);
    expect(checkbox).toBeChecked();

    const signButton = screen.getByRole('button', { name: /(Sign & Ratify Agreement Now|Update & Re-ratify Covenants)/i });
    expect(signButton).not.toBeDisabled();
    fireEvent.click(signButton);

    const tenants = offlineDb.getTenantHospitals();
    const agreement = offlineDb.getFacilityLicensingAgreement(tenants[0].id);
    expect(agreement.status).toBe('active');
    expect(agreement.legalContractHash).toMatch(/^SHA256:/);
  });
});
