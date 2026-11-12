/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server API Security, RBAC, Server-Side De-identification, Hybrid NER & FHIR R4 Tests
 * Opes Health Systems
 */
// @vitest-environment node
import { describe, it, expect, beforeAll, afterAll } from 'vitest';
import http from 'node:http';
import { AddressInfo } from 'node:net';
import { createApp } from '../../server.ts';

describe('Express Server API (/api/exports/*, /api/fhir/ingest, /api/admin/rotate-study-salt)', () => {
  let server: http.Server;
  let baseUrl: string;

  const adminHeaders = {
    'Content-Type': 'application/json',
    'x-opes-actor-email': 'superadmin@opeshealth.com',
    'x-opes-actor-role': 'saas_admin',
    'x-opes-actor-name': 'Prof. Diane Ngono',
  };

  const clinicianHeaders = {
    'Content-Type': 'application/json',
    'x-opes-actor-email': 'clinician@opeshealth.com',
    'x-opes-actor-role': 'clinician',
    'x-opes-actor-name': 'Dr. Samuel Njoya',
  };

  beforeAll(async () => {
    const app = createApp();
    await new Promise<void>((resolve) => {
      server = app.listen(0, '127.0.0.1', () => {
        const addr = server.address() as AddressInfo;
        baseUrl = `http://127.0.0.1:${addr.port}`;
        resolve();
      });
    });
  });

  afterAll(async () => {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  });

  it('responds healthy on GET /api/health', async () => {
    const res = await fetch(`${baseUrl}/api/health`);
    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json.status).toBe('ok');
    expect(json.service).toBe('opes-mobileemr-data-engine');
  });

  it('rejects unauthenticated requests to /api/exports/generate with 401', async () => {
    const res = await fetch(`${baseUrl}/api/exports/generate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ exportCategory: 'clinical_medicine_research', format: 'csv' }),
    });
    expect(res.status).toBe(401);
  });

  it('blocks clinician from raw Identified PHI export (403) and salt rotation (403)', async () => {
    const idRes = await fetch(`${baseUrl}/api/exports/generate`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({ mode: 'identified', format: 'json' }),
    });
    expect(idRes.status).toBe(403);
    const idJson = await idRes.json();
    expect(idJson.error).toMatch(/CLINICAL_PHI_EXPORT/i);

    const rotRes = await fetch(`${baseUrl}/api/admin/rotate-study-salt`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({ protocolId: 'IRB-2026-MINSANTE-084' }),
    });
    expect(rotRes.status).toBe(403);
    const rotJson = await rotRes.json();
    expect(rotJson.error).toMatch(/ROTATE_STUDY_SALT/i);
  });

  it('runs server-side de-identified export with HMAC-SHA256 salt, k-anonymity verification, and actor binding', async () => {
    const res = await fetch(`${baseUrl}/api/exports/generate`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({
        mode: 'deidentified',
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        irbProtocol: 'IRB-SERVER-TEST-01',
      }),
    });
    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json.actorName).toBe('Dr. Samuel Njoya');
    expect(json.validation.isValid).toBe(true);
    expect(json.validation.zeroPhiLeakageVerified).toBe(true);
    expect(json.validation.kAnonymityReport.kAnonymitySatisfied).toBe(true);
    expect(json.data).not.toContain('+237');
  });

  it('allows saas_admin to rotate study salt via POST /api/admin/rotate-study-salt', async () => {
    const res = await fetch(`${baseUrl}/api/admin/rotate-study-salt`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({ protocolId: 'IRB-SERVER-TEST-01' }),
    });
    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json.success).toBe(true);
    expect(json.saltRecord.keyVersion).toBeGreaterThanOrEqual(2);
    expect(json.saltRecord.rotatedBy).toBe('Prof. Diane Ngono');
  });

  it('scrubs unstructured clinical notes via POST /api/exports/scrub-notes-ner with graceful fallback', async () => {
    const res = await fetch(`${baseUrl}/api/exports/scrub-notes-ner`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({
        rawText: 'Patient Mbarga Jean-Luc, tel +237 677 88 99 00, presented on 10/11/2026 in Quartier Bastos.',
        patientNameHint: 'Mbarga Jean-Luc',
      }),
    });
    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json.scrubbedText).not.toContain('Mbarga Jean-Luc');
    expect(json.scrubbedText).not.toContain('+237 677 88 99 00');
    expect(json.totalRedactionCount).toBeGreaterThanOrEqual(3);
    expect(['hybrid_regex_gemini', 'regex_fallback']).toContain(json.engineMode);
  });

  it('ingests partner HL7 FHIR R4 Bundle via POST /api/fhir/ingest and exports anonymized FHIR R4 Bundle', async () => {
    const ingestRes = await fetch(`${baseUrl}/api/fhir/ingest`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({
        resourceType: 'Bundle',
        type: 'collection',
        entry: [
          {
            resource: {
              resourceType: 'Patient',
              id: 'pat-srv-01',
              name: [{ text: 'Paul Biya Ngu' }],
              birthDate: '1981-04-02',
              gender: 'male',
              address: [{ state: 'Centre' }],
            },
          },
          {
            resource: {
              resourceType: 'Condition',
              code: { coding: [{ code: 'B50.9', display: 'Malaria' }] },
            },
          },
          {
            resource: {
              resourceType: 'MedicationDispense',
              medicationCodeableConcept: {
                coding: [{ code: 'P01BF01', display: 'Artemether + Lumefantrine' }],
                text: 'Artemether + Lumefantrine 20/120mg',
              },
              quantity: { value: 24, unit: 'tablets' },
              whenHandedOver: '2026-11-12T11:00:00Z',
            },
          },
        ],
      }),
    });
    expect(ingestRes.status).toBe(201);
    const ingestJson = await ingestRes.json();
    expect(ingestJson.resourceType).toBe('OperationOutcome');
    expect(ingestJson.ingestedCount).toBe(1);

    const bundleExportRes = await fetch(`${baseUrl}/api/exports/fhir-bundle`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({ irbProtocol: 'IRB-FHIR-SERVER-01' }),
    });
    expect(bundleExportRes.status).toBe(200);
    const bundleJson = await bundleExportRes.json();
    expect(bundleJson.format).toBe('fhir_json');
    expect(bundleJson.validation.isValid).toBe(true);
    const parsedBundle = JSON.parse(bundleJson.data);
    expect(parsedBundle.resourceType).toBe('Bundle');
    expect(parsedBundle.entry.some((e: any) => e.resource.resourceType === 'MedicationDispense')).toBe(true);
  });
});
