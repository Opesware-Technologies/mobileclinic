/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server API Security, RBAC, Server-Side De-identification, Hybrid NER & FHIR R4 Tests
 * Opes Health Systems
 */
// @vitest-environment node
import { describe, it, expect, beforeAll, afterAll, vi } from 'vitest';
import http from 'node:http';
import { AddressInfo } from 'node:net';

vi.mock('../lib/firebase-admin.ts', () => {
  const rejectedCollection = () => ({
    doc: () => ({
      get: () => Promise.reject(new Error('Firestore offline in unit test')),
      set: () => Promise.reject(new Error('Firestore offline in unit test')),
    }),
    limit: () => ({
      get: () => Promise.reject(new Error('Firestore offline in unit test')),
    }),
  });
  return {
    adminAuth: {
      verifyIdToken: () => Promise.reject(new Error('Invalid test token')),
    },
    adminDb: {
      collection: rejectedCollection,
    },
  };
});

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

  it('enforces Step-Up MFA for Identified PHI export and Zero-PHI Isolation on GET /api/exports/preview-stream', async () => {
    // Identified export without Step-Up token must return 403 STEP_UP_MFA_REQUIRED
    const blockedRes = await fetch(`${baseUrl}/api/exports/generate`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({ mode: 'identified', format: 'json' }),
    });
    expect(blockedRes.status).toBe(403);
    const blockedJson = await blockedRes.json();
    expect(blockedJson.code).toBe('STEP_UP_MFA_REQUIRED');

    // Acquire Step-Up MFA token
    const mfaRes = await fetch(`${baseUrl}/api/auth/step-up`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({ mfaCode: '482910' }),
    });
    expect(mfaRes.status).toBe(200);
    const mfaJson = await mfaRes.json();
    expect(mfaJson.token).toBeTruthy();

    // Retry Identified export with Step-Up token
    const allowedRes = await fetch(`${baseUrl}/api/exports/generate`, {
      method: 'POST',
      headers: {
        ...adminHeaders,
        'x-opes-stepup-token': mfaJson.token,
      },
      body: JSON.stringify({ mode: 'identified', format: 'json' }),
    });
    expect(allowedRes.status).toBe(200);
    const allowedJson = await allowedRes.json();
    expect(allowedJson.recordCount).toBeGreaterThan(0);

    // Zero-PHI preview-stream returns scrubbed tokens for clinician
    const previewRes = await fetch(`${baseUrl}/api/exports/preview-stream?mode=deidentified`, {
      headers: clinicianHeaders,
    });
    expect(previewRes.status).toBe(200);
    const previewJson = await previewRes.json();
    expect(previewJson.zeroPhiIsolated).toBe(true);
    expect(previewJson.records[0].pseudonymPatientToken).toMatch(/^PT-SH-/);
    expect(previewJson.records[0].patientName).toBeUndefined();
  });

  it('rejects unverified header fallback with 401 when STRICT_FIREBASE_AUTH=true', async () => {
    const prevStrict = process.env.STRICT_FIREBASE_AUTH;
    const prevAllowHeader = process.env.ALLOW_HEADER_AUTH;
    process.env.STRICT_FIREBASE_AUTH = 'true';
    process.env.ALLOW_HEADER_AUTH = 'false';

    try {
      const spoofRes = await fetch(`${baseUrl}/api/exports/generate`, {
        method: 'POST',
        headers: adminHeaders,
        body: JSON.stringify({ mode: 'deidentified', format: 'csv' }),
      });
      expect(spoofRes.status).toBe(401);
      const errJson = await spoofRes.json();
      expect(errJson.error).toMatch(/Strict server authentication/i);
    } finally {
      if (prevStrict === undefined) delete process.env.STRICT_FIREBASE_AUTH;
      else process.env.STRICT_FIREBASE_AUTH = prevStrict;
      if (prevAllowHeader === undefined) delete process.env.ALLOW_HEADER_AUTH;
      else process.env.ALLOW_HEADER_AUTH = prevAllowHeader;
    }
  });

  it('deduplicates repeated FHIR R4 bundles and captures/replays failed payloads in Dead-Letter Queue', async () => {
    const dedupBundle = {
      resourceType: 'Bundle',
      type: 'collection',
      entry: [
        {
          resource: {
            resourceType: 'Patient',
            id: 'pat-dedup-1',
            name: [{ text: 'Atangana Luc' }],
            birthDate: '1975-06-15',
            gender: 'male',
          },
        },
        {
          resource: {
            resourceType: 'MedicationDispense',
            id: 'disp-idempotent-991',
            medicationCodeableConcept: {
              coding: [{ code: 'J01CA04', display: 'Amoxicillin 500mg' }],
              text: 'Amoxicillin 500mg',
            },
            quantity: { value: 21, unit: 'capsules' },
            whenHandedOver: '2026-11-12T08:00:00Z',
          },
        },
      ],
    };

    const first = await fetch(`${baseUrl}/api/fhir/ingest`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify(dedupBundle),
    });
    expect(first.status).toBe(201);
    const firstJson = await first.json();
    expect(firstJson.ingestedCount).toBe(1);

    const second = await fetch(`${baseUrl}/api/fhir/ingest`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify(dedupBundle),
    });
    expect(second.status).toBe(201);
    const secondJson = await second.json();
    expect(secondJson.ingestedCount).toBe(0);
    expect(secondJson.skippedDuplicatesCount).toBe(1);

    // Send malformed FHIR payload -> captured in DLQ
    const badRes = await fetch(`${baseUrl}/api/fhir/ingest`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({ resourceType: 'InvalidType', entry: [] }),
    });
    expect(badRes.status).toBe(400);
    const badJson = await badRes.json();
    expect(badJson.deadLetterId).toMatch(/^FHIR-DLQ-/);

    const dlqListRes = await fetch(`${baseUrl}/api/fhir/dead-letters`, { headers: adminHeaders });
    expect(dlqListRes.status).toBe(200);
    const dlqList = await dlqListRes.json();
    expect(dlqList.deadLetters.some((d: any) => d.id === badJson.deadLetterId)).toBe(true);

    // Replay DLQ entry with repaired bundle
    const replayRes = await fetch(`${baseUrl}/api/fhir/dead-letters/${badJson.deadLetterId}/replay`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({
        bundle: {
          ...dedupBundle,
          entry: [
            dedupBundle.entry[0],
            {
              resource: {
                ...(dedupBundle.entry[1].resource as Record<string, unknown>),
                id: 'disp-replayed-992',
              },
            },
          ],
        },
      }),
    });
    expect(replayRes.status).toBe(200);
    const replayJson = await replayRes.json();
    expect(replayJson.success).toBe(true);
    expect(replayJson.ingestedCount).toBe(1);
  });

  it('queues background async bulk export jobs and enforces signed download tokens', async () => {
    const createJobRes = await fetch(`${baseUrl}/api/exports/jobs`, {
      method: 'POST',
      headers: clinicianHeaders,
      body: JSON.stringify({
        exportCategory: 'clinical_medicine_research',
        format: 'csv',
        irbProtocol: 'IRB-ASYNC-TEST-01',
      }),
    });
    expect(createJobRes.status).toBe(202);
    const job = await createJobRes.json();
    expect(job.jobId).toMatch(/^EXP-JOB-/);

    let completedJob: any = null;
    for (let i = 0; i < 15; i++) {
      await new Promise((r) => setTimeout(r, 25));
      const pollRes = await fetch(`${baseUrl}/api/exports/jobs/${job.jobId}`, {
        headers: clinicianHeaders,
      });
      expect(pollRes.status).toBe(200);
      completedJob = await pollRes.json();
      if (completedJob.status === 'completed') break;
    }

    expect(completedJob?.status).toBe('completed');
    expect(completedJob?.recordCount).toBeGreaterThan(0);
    expect(completedJob?.downloadUrl).toContain('?token=');

    // Invalid token must be blocked (403)
    const badDownload = await fetch(`${baseUrl}/api/exports/jobs/${job.jobId}/download?token=invalid`);
    expect(badDownload.status).toBe(403);

    // Valid signed download URL returns payload
    const goodDownload = await fetch(`${baseUrl}${completedJob.downloadUrl}`);
    expect(goodDownload.status).toBe(200);
    const csvText = await goodDownload.text();
    expect(csvText).toContain('SUBJ');
    expect(csvText).not.toContain('+237');
  });

  it('reads and persists custom de-identification pipelines via /api/pipelines', async () => {
    const saveRes = await fetch(`${baseUrl}/api/pipelines`, {
      method: 'POST',
      headers: adminHeaders,
      body: JSON.stringify({
        id: 'pipe-srv-test-1',
        name: 'Server Persisted Pipeline',
        description: 'Test pipeline',
        presetOrigin: 'custom',
        pseudonymSalt: 'OPES-TEST',
        pseudonymPrefix: 'TEST-SH',
        ageStrategy: 'safe_harbor_5yr_90plus',
        temporalStrategy: 'year_quarter_offset',
        geoStrategy: 'region_only',
        standardRules: {
          scrubNames: true,
          scrubPhones: true,
          scrubEmails: true,
          scrubDates: true,
          scrubNationalIds: true,
          scrubLocations: true,
          clampOver89: true,
        },
        customRules: [],
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      }),
    });
    expect(saveRes.status).toBe(201);

    const listRes = await fetch(`${baseUrl}/api/pipelines`, { headers: adminHeaders });
    expect(listRes.status).toBe(200);
    const listJson = await listRes.json();
    expect(listJson.pipelines.some((p: any) => p.id === 'pipe-srv-test-1')).toBe(true);
  });
});
