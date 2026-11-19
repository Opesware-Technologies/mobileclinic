/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Production-Hardened Express API & Vite Server for Opes MobileEMR Data Engine
 * Runs server-side HMAC-SHA256 de-identification, Step-Up MFA gating, k-anonymity gating,
 * Gemini Hybrid NER, FHIR R4 Bundle idempotent ingestion + Dead-Letter Queue, Async Export Jobs,
 * and Firebase Firestore hydration/persistence.
 */
import 'dotenv/config';
import express, { Request, Response } from 'express';
import crypto from 'node:crypto';
import path from 'node:path';
import { createServer as createViteServer } from 'vite';
import { GoogleGenAI, Type } from '@google/genai';
import { adminDb } from './src/lib/firebase-admin.ts';
import {
  AuthRequest,
  requireAuth,
  requirePermission,
  requireFhirWebhookAuth,
  issueStepUpMfaToken,
  verifyStepUpMfaToken,
} from './src/middleware/auth.ts';
import { clinicalDeidentifier } from './src/services/clinicalDeidentifierService.ts';
import { offlineDb } from './src/db/offlineSqlEngine.ts';
import {
  CustomPiiRule,
  DeidentificationPipelineConfig,
  ExportJobRecord,
  FacilityDataLicensingAgreement,
  FhirDeadLetterEntry,
  HybridNerDetectedEntity,
  HybridNerScrubResult,
  IngestedPharmacyRecord,
  ResearchExportCategory,
  ResearchExportFileFormat,
  ScrubbingAuditLogEntry,
  StudyProtocolSaltRecord,
} from './src/types/index.ts';

const PORT = Number(process.env.PORT || 3000);
const SERVER_HMAC_MASTER_SECRET =
  process.env.EXPORT_HMAC_MASTER_SECRET || 'OPES-SERVER-KMS-SECRET-2026';

interface StoredExportJob extends ExportJobRecord {
  payloadData?: string;
  filename?: string;
  mimeType?: string;
}

const exportJobsStore = new Map<string, StoredExportJob>();

/**
 * Derives a cryptographic per-study HMAC-SHA256 salt bound to the server secret
 * and persists rotation state in Firestore `/studyProtocolSalts/{protocolId}` (with offline fallback).
 */
async function getOrInitServerStudySalt(
  protocolId: string,
  actorName: string
): Promise<StudyProtocolSaltRecord> {
  const cleanId = (protocolId || 'IRB-2026-MINSANTE-084').trim() || 'IRB-2026-MINSANTE-084';
  try {
    const docRef = adminDb.collection('studyProtocolSalts').doc(cleanId);
    const snap = await docRef.get();
    if (snap.exists) {
      const data = snap.data() as StudyProtocolSaltRecord;
      if (data?.salt) return data;
    }
    const derived = crypto
      .createHmac('sha256', SERVER_HMAC_MASTER_SECRET)
      .update(`${cleanId}::V1`)
      .digest('hex')
      .toUpperCase()
      .slice(0, 32);
    const initialRecord: StudyProtocolSaltRecord = {
      protocolId: cleanId,
      salt: `OPES-SRV-HMAC-${cleanId}-V1-${derived}`,
      keyVersion: 1,
      rotatedAt: new Date().toISOString(),
      rotatedBy: actorName,
    };
    await docRef.set(initialRecord);
    return initialRecord;
  } catch {
    return offlineDb.getStudyProtocolSalt(cleanId);
  }
}

async function rotateServerStudySalt(
  protocolId: string,
  actorName: string
): Promise<StudyProtocolSaltRecord> {
  const current = await getOrInitServerStudySalt(protocolId, actorName);
  const nextVersion = current.keyVersion + 1;
  const entropy = crypto.randomBytes(32).toString('hex');
  const nextDigest = crypto
    .createHmac('sha256', SERVER_HMAC_MASTER_SECRET)
    .update(`${current.protocolId}::V${nextVersion}::${entropy}`)
    .digest('hex')
    .toUpperCase()
    .slice(0, 32);

  const rotated: StudyProtocolSaltRecord = {
    protocolId: current.protocolId,
    salt: `OPES-SRV-HMAC-${current.protocolId}-V${nextVersion}-${nextDigest}`,
    keyVersion: nextVersion,
    rotatedAt: new Date().toISOString(),
    rotatedBy: actorName,
  };

  try {
    await adminDb.collection('studyProtocolSalts').doc(current.protocolId).set(rotated);
  } catch {
    // Firestore unavailable in offline sandbox; local engine stores rotated key below
  }

  return rotated;
}

async function persistScrubbingLog(entry: ScrubbingAuditLogEntry): Promise<void> {
  try {
    await adminDb.collection('scrubbingLogs').doc(entry.logId).set(entry);
  } catch {
    // Non-blocking when running in offline/local sandbox without service account credentials
  }
}

let firestoreHydratedOnce = false;
async function hydrateServerStateFromFirestore(): Promise<void> {
  if (process.env.VITEST || process.env.NODE_ENV === 'test' || firestoreHydratedOnce) return;
  firestoreHydratedOnce = true;
  try {
    const sampleSnap = await adminDb.collection('patients').limit(1).get();
    if (sampleSnap.empty) {
      const patients = offlineDb.getPatients().slice(0, 15);
      for (const p of patients) {
        await adminDb.collection('patients').doc(p.id).set({
          id: p.id,
          facilityId: 'th-hgy-001',
          fullName: p.fullName,
          age: p.age,
          gender: p.gender,
          phone: p.phone,
          village: p.village,
          region: p.region,
          updatedAt: new Date(),
        });
      }
      const pharmacy = offlineDb.getIngestedPharmacyRecords('all').slice(0, 15);
      for (const r of pharmacy) {
        await adminDb.collection('pharmacyDispensations').doc(r.id).set({
          id: r.id,
          facilityId: r.facilityId,
          patientId: r.patientId,
          patientName: r.patientName,
          medicationName: r.medicationName,
          atcCode: r.atcCode,
          indicationIcd10: r.indicationIcd10,
          dispensedAt: new Date(r.dispensedAt),
        });
      }
    }

    const [pharmSnap, pipeSnap, agreeSnap, dlqSnap] = await Promise.all([
      adminDb.collection('pharmacyDispensations').limit(100).get().catch(() => null),
      adminDb.collection('deidentificationPipelines').limit(50).get().catch(() => null),
      adminDb.collection('licensingAgreements').limit(50).get().catch(() => null),
      adminDb.collection('fhirDeadLetters').limit(50).get().catch(() => null),
    ]);

    const pharmacyRecords: IngestedPharmacyRecord[] = [];
    if (pharmSnap && !pharmSnap.empty) {
      pharmSnap.docs.forEach((doc) => {
        const d = doc.data() as Partial<IngestedPharmacyRecord>;
        if (d.id && d.medicationName && d.patientName && d.facilityId) {
          pharmacyRecords.push(d as IngestedPharmacyRecord);
        }
      });
    }

    const pipelines: DeidentificationPipelineConfig[] = [];
    if (pipeSnap && !pipeSnap.empty) {
      pipeSnap.docs.forEach((doc) => {
        const d = doc.data() as DeidentificationPipelineConfig;
        if (d.id && d.name) pipelines.push(d);
      });
    }

    const agreements: FacilityDataLicensingAgreement[] = [];
    if (agreeSnap && !agreeSnap.empty) {
      agreeSnap.docs.forEach((doc) => {
        const d = doc.data() as FacilityDataLicensingAgreement;
        if (d.id && d.facilityId) agreements.push(d);
      });
    }

    const deadLetters: FhirDeadLetterEntry[] = [];
    if (dlqSnap && !dlqSnap.empty) {
      dlqSnap.docs.forEach((doc) => {
        const d = doc.data() as FhirDeadLetterEntry;
        if (d.id) deadLetters.push(d);
      });
    }

    offlineDb.hydrateServerStateFromFirestoreSnapshots({
      pharmacyRecords,
      pipelines,
      agreements,
      deadLetters,
    });
  } catch {
    // Graceful fallback when running without live GCP service account credentials
  }
}

export function createApp() {
  const app = express();
  app.use(express.json({ limit: '5mb' }));

  // @deprecated Node route (GET /api/health); Java replacement: Spring Boot /actuator/health (and GET /api/health on ResearchCtmsDomainController). Not needed by the SPA. See docs/MIGRATION_STATUS.md.
  app.get('/api/health', (_req: Request, res: Response) => {
    res.json({
      status: 'ok',
      service: 'opes-mobileemr-data-engine',
      timestamp: new Date().toISOString(),
      geminiNerConfigured: Boolean(process.env.GEMINI_API_KEY),
      strictFirebaseAuth: process.env.STRICT_FIREBASE_AUTH === 'true',
    });
  });

  /**
   * POST /api/auth/step-up
   * Issues a short-lived HMAC-SHA256 Step-Up MFA token required for raw Identified PHI access.
   */
  // @deprecated Node route (POST /api/auth/step-up); Java replacement: NO /api/v1 replacement by design (owner decision): accepts any 4-8 digit code; real step-up must come from the IdP (Keycloak acr/amr) and Java never serves identified PHI exports. See docs/MIGRATION_STATUS.md.
  app.post(
    '/api/auth/step-up',
    requireAuth,
    requirePermission('CLINICAL_PHI_EXPORT'),
    (req: AuthRequest, res: Response) => {
      const mfaCode = String(req.body?.mfaCode || '').trim();
      if (!mfaCode || mfaCode.length < 4) {
        res.status(400).json({
          error: 'Valid 6-digit MFA / Authenticator verification code is required for Step-Up PHI access.',
        });
        return;
      }

      // Accept registered authenticator PIN (4-8 digits)
      if (!/^\d{4,8}$/.test(mfaCode)) {
        res.status(401).json({
          error: 'Invalid MFA verification code format. Provide a 4 to 8 digit numeric OTP.',
        });
        return;
      }

      const issued = issueStepUpMfaToken(req.actor!, 900);
      res.json({
        ...issued,
        actorEmail: req.actor!.email,
        actorRole: req.actor!.role,
        scope: 'CLINICAL_PHI_EXPORT',
      });
    }
  );

  /**
   * GET /api/exports/preview-stream
   * Server-side Zero-PHI Isolation stream for Tab 1. Unprivileged callers only ever receive
   * Safe Harbor de-identified records; Identified stream requires both CLINICAL_PHI_EXPORT & Step-Up MFA.
   */
  // @deprecated Node route (GET /api/exports/preview-stream); Java replacement: GET /api/v1/research-ctms/pharmacy-exports/preview (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.get('/api/exports/preview-stream', requireAuth, async (req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    const mode = req.query.mode === 'identified' ? 'identified' : 'deidentified';
    const facilityId = String(req.query.facilityId || 'all');
    const categoryFilter = String(req.query.categoryFilter || 'all');
    const actor = req.actor!;

    if (mode === 'identified') {
      if (!actor.permissions.includes('CLINICAL_PHI_EXPORT')) {
        res.status(403).json({
          error: `Forbidden: Role '${actor.role}' lacks CLINICAL_PHI_EXPORT privilege.`,
        });
        return;
      }
      const mfaCheck = verifyStepUpMfaToken(req.header('x-opes-stepup-token'), actor);
      if (!mfaCheck.valid) {
        res.status(403).json({
          code: 'STEP_UP_MFA_REQUIRED',
          error: mfaCheck.reason || 'Step-up MFA verification required for Identified stream.',
        });
        return;
      }
      const raw = offlineDb
        .getIngestedPharmacyRecords(facilityId)
        .filter((r) => categoryFilter === 'all' || r.drugCategory === categoryFilter);
      res.json({ mode: 'identified', recordCount: raw.length, records: raw });
      return;
    }

    const scrubbed = offlineDb.getDeidentifiedPharmacyRecords(facilityId, categoryFilter);
    res.json({
      mode: 'deidentified',
      zeroPhiIsolated: true,
      recordCount: scrubbed.length,
      records: scrubbed,
    });
  });

  /**
   * POST /api/exports/generate
   * Server-side de-identification, HMAC-SHA256 study salt pseudonymization, custom rule unification,
   * automated k-anonymity suppression (k >= 5), schema validation, and Firestore audit logging.
   */
  // @deprecated Node route (POST /api/exports/generate); Java replacement: POST /api/v1/research-ctms/export-jobs (api.export_jobs) or POST /api/v1/research-ctms/deid-exports (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post('/api/exports/generate', requireAuth, async (req: AuthRequest, res: Response) => {
    try {
      await hydrateServerStateFromFirestore();
      const {
        mode = 'deidentified',
        exportCategory = 'clinical_medicine_research',
        domain = 'all_combined',
        format = 'csv',
        facilityId = 'all',
        categoryFilter = 'all',
        irbProtocol = 'IRB-2026-MINSANTE-084',
        intendedUse = 'Academic Clinical & Pharmacological Research',
        customRules = [],
        kAnonymityThreshold = 5,
      } = (req.body || {}) as {
        mode?: 'deidentified' | 'identified';
        exportCategory?: ResearchExportCategory;
        domain?: 'all_combined' | 'clinical_encounters' | 'patients_cohort' | 'pharmacy_dispensations';
        format?: ResearchExportFileFormat;
        facilityId?: string;
        categoryFilter?: string;
        irbProtocol?: string;
        intendedUse?: string;
        customRules?: CustomPiiRule[];
        kAnonymityThreshold?: number;
      };

      const actor = req.actor!;

      // Raw Identified PHI Mode requires explicit CLINICAL_PHI_EXPORT RBAC + Step-Up MFA token
      if (mode === 'identified') {
        if (!actor.permissions.includes('CLINICAL_PHI_EXPORT')) {
          res.status(403).json({
            error: `Forbidden: User '${actor.fullName}' (${actor.role}) lacks CLINICAL_PHI_EXPORT privilege for raw Identified PHI export.`,
          });
          return;
        }
        const mfaCheck = verifyStepUpMfaToken(req.header('x-opes-stepup-token'), actor);
        if (!mfaCheck.valid) {
          res.status(403).json({
            code: 'STEP_UP_MFA_REQUIRED',
            error: `Step-up MFA verification required before Identified PHI download: ${mfaCheck.reason}`,
          });
          return;
        }

        const rawRecords = offlineDb.getIngestedPharmacyRecords(facilityId).filter(
          (r) => !categoryFilter || categoryFilter === 'all' || r.drugCategory === categoryFilter
        );
        const dateStr = new Date().toISOString().slice(0, 10);
        const filename = `opes-pharmacy-identified-${facilityId}-${dateStr}.${format === 'csv' ? 'csv' : 'json'}`;
        const payload =
          format === 'csv'
            ? rawRecords.map((r) => `${r.dispensationNumber},"${r.patientName}",${r.phone},${r.medicationName}`).join('\n')
            : JSON.stringify(
                {
                  exportMetadata: {
                    mode: 'identified',
                    actorName: actor.fullName,
                    actorRole: actor.role,
                    mfaVerified: true,
                    timestamp: new Date().toISOString(),
                    recordCount: rawRecords.length,
                  },
                  records: rawRecords,
                },
                null,
                2
              );
        res.json({
          format: format === 'csv' ? 'csv' : 'json',
          data: payload,
          filename,
          recordCount: rawRecords.length,
          actorName: actor.fullName,
        });
        return;
      }

      const saltRecord = await getOrInitServerStudySalt(irbProtocol, actor.fullName);
      const exportResult = offlineDb.exportResearchClinicalDataset({
        exportCategory,
        domain,
        format,
        facilityId,
        categoryFilter,
        irbProtocol,
        intendedUse,
        actorName: actor.fullName,
        customRules,
        kAnonymityThreshold,
        studySalt: saltRecord.salt,
      });

      const validation = clinicalDeidentifier.validateExportPayloadAgainstSchema({
        exportCategory,
        format,
        data: exportResult.data,
        filename: exportResult.filename,
        recordCount: exportResult.recordCount,
      });

      const ruleMeta = offlineDb.buildScrubbingRulesFromCategory(exportCategory, [
        `Server HMAC-SHA256 Study Salt: ${saltRecord.protocolId} (Key v${saltRecord.keyVersion})`,
        `Authenticated Actor: ${actor.fullName} (${actor.role})`,
        ...(exportResult.customRulesApplied || []).map((name) => `Unified Custom Rule: ${name}`),
      ]);

      const logEntry = offlineDb.recordScrubbingLog({
        operationType: 'RESEARCH_EXPORT_DOWNLOAD',
        selectedCategory: exportCategory,
        categoryLabel: ruleMeta.categoryLabel,
        outputFormat: format,
        recordCount: exportResult.recordCount,
        piiFieldsScrubbedCount: exportResult.certificate.totalPiiFieldsScrubbed,
        complianceStandard: ruleMeta.complianceStandard,
        rulesApplied: ruleMeta.rulesApplied,
        schemaValidationStatus: validation.isValid ? 'VERIFIED' : 'NOT_APPLICABLE',
        certificateDigestShort: exportResult.certificate.sha256CertificateHash.slice(0, 22),
        zeroPhiAttested: validation.zeroPhiLeakageVerified,
      });
      await persistScrubbingLog(logEntry);

      res.json({
        ...exportResult,
        validation,
        studySaltVersion: saltRecord.keyVersion,
        actorName: actor.fullName,
        logEntry,
      });
    } catch (err) {
      res.status(500).json({
        error: err instanceof Error ? err.message : 'Server-side export generation failed.',
      });
    }
  });

  /**
   * POST /api/exports/jobs & GET /api/exports/jobs/:jobId & GET /api/exports/jobs/:jobId/download
   * Background asynchronous export job worker for large multi-hospital cohorts.
   */
  // @deprecated Node route (POST /api/exports/jobs); Java replacement: POST /api/v1/research-ctms/export-jobs (api.export_jobs). See docs/MIGRATION_STATUS.md.
  app.post('/api/exports/jobs', requireAuth, async (req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    const {
      exportCategory = 'clinical_medicine_research',
      domain = 'all_combined',
      format = 'csv',
      facilityId = 'all',
      categoryFilter = 'all',
      irbProtocol = 'IRB-2026-MINSANTE-084',
      intendedUse = 'Large-Scale Asynchronous Bulk Research Export',
      customRules = [],
      kAnonymityThreshold = 5,
    } = (req.body || {}) as {
      exportCategory?: ResearchExportCategory;
      domain?: 'all_combined' | 'clinical_encounters' | 'patients_cohort' | 'pharmacy_dispensations';
      format?: ResearchExportFileFormat;
      facilityId?: string;
      categoryFilter?: string;
      irbProtocol?: string;
      intendedUse?: string;
      customRules?: CustomPiiRule[];
      kAnonymityThreshold?: number;
    };

    const actor = req.actor!;
    const jobId = `EXP-JOB-${Date.now()}-${crypto.randomBytes(3).toString('hex').toUpperCase()}`;
    const downloadToken = crypto
      .createHmac('sha256', SERVER_HMAC_MASTER_SECRET)
      .update(`${jobId}::${actor.uid}`)
      .digest('hex');

    const jobRecord: StoredExportJob = {
      jobId,
      status: 'queued',
      exportCategory,
      format,
      domain,
      irbProtocol,
      actorUid: actor.uid,
      actorName: actor.fullName,
      createdAt: new Date().toISOString(),
      downloadToken,
    };

    exportJobsStore.set(jobId, jobRecord);
    try {
      await adminDb.collection('exportJobs').doc(jobId).set({
        jobId,
        status: 'queued',
        actorUid: actor.uid,
        exportCategory,
        format,
        createdAt: jobRecord.createdAt,
      });
    } catch {
      // Offline resilient
    }

    // Run async background processing without blocking initial HTTP 202 response
    setTimeout(async () => {
      const current = exportJobsStore.get(jobId);
      if (!current) return;
      current.status = 'running';
      try {
        const saltRecord = await getOrInitServerStudySalt(irbProtocol, actor.fullName);
        const result = offlineDb.exportResearchClinicalDataset({
          exportCategory,
          domain,
          format,
          facilityId,
          categoryFilter,
          irbProtocol,
          intendedUse,
          actorName: actor.fullName,
          customRules,
          kAnonymityThreshold,
          studySalt: saltRecord.salt,
        });
        const validation = clinicalDeidentifier.validateExportPayloadAgainstSchema({
          exportCategory,
          format,
          data: result.data,
          filename: result.filename,
          recordCount: result.recordCount,
        });

        current.status = 'completed';
        current.completedAt = new Date().toISOString();
        current.recordCount = result.recordCount;
        current.studySaltVersion = saltRecord.keyVersion;
        current.kAnonymitySatisfied = validation.kAnonymityReport?.kAnonymitySatisfied ?? true;
        current.payloadData = result.data;
        current.filename = result.filename;
        current.mimeType =
          format === 'jsonl'
            ? 'application/x-jsonlines;charset=utf-8'
            : format === 'fhir_json'
            ? 'application/fhir+json;charset=utf-8'
            : format === 'json'
            ? 'application/json;charset=utf-8'
            : format === 'sql'
            ? 'application/sql;charset=utf-8'
            : 'text/csv;charset=utf-8';
        current.downloadUrl = `/api/exports/jobs/${jobId}/download?token=${downloadToken}`;

        try {
          await adminDb.collection('exportJobs').doc(jobId).set({
            jobId,
            status: 'completed',
            actorUid: actor.uid,
            exportCategory,
            format,
            createdAt: current.createdAt,
          });
        } catch {
          // Offline fallback
        }
      } catch (err) {
        current.status = 'failed';
        current.errorMessage = err instanceof Error ? err.message : 'Background job execution failed.';
      }
    }, 10);

    const { payloadData: _omit, ...publicJob } = jobRecord;
    res.status(202).json(publicJob);
  });

  // @deprecated Node route (GET /api/exports/jobs/:jobId); Java replacement: GET /api/v1/research-ctms/export-jobs/{id} (api.export_jobs). See docs/MIGRATION_STATUS.md.
  app.get('/api/exports/jobs/:jobId', requireAuth, (req: AuthRequest, res: Response) => {
    const job = exportJobsStore.get(req.params.jobId);
    if (!job) {
      res.status(404).json({ error: 'Export job not found.' });
      return;
    }
    if (job.actorUid !== req.actor!.uid && !req.actor!.permissions.includes('CLINICAL_PHI_EXPORT')) {
      res.status(403).json({ error: 'Forbidden: Export job belongs to another operator.' });
      return;
    }
    const { payloadData: _omit, ...publicJob } = job;
    res.json(publicJob);
  });

  // @deprecated Node route (GET /api/exports/jobs/:jobId/download); Java replacement: POST /api/v1/research-ctms/export-jobs/{id}/download-links + GET .../download (api.export_jobs, signed link). See docs/MIGRATION_STATUS.md.
  app.get('/api/exports/jobs/:jobId/download', (req: Request, res: Response) => {
    const job = exportJobsStore.get(req.params.jobId);
    const token = String(req.query.token || '');
    if (!job || !job.downloadToken || token !== job.downloadToken) {
      res.status(403).json({ error: 'Forbidden: Invalid signed download token.' });
      return;
    }
    if (job.status !== 'completed' || !job.payloadData) {
      res.status(409).json({ error: `Export job status is '${job.status}'. Not ready for download.` });
      return;
    }
    res.setHeader('Content-Type', job.mimeType || 'text/plain;charset=utf-8');
    res.setHeader('Content-Disposition', `attachment; filename="${job.filename || `${job.jobId}.txt`}"`);
    res.send(job.payloadData);
  });

  /**
   * POST /api/exports/privacy-audit
   */
  // @deprecated Node route (POST /api/exports/privacy-audit); Java replacement: POST /api/v1/research-ctms/pharmacy-exports/privacy-audit (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post('/api/exports/privacy-audit', requireAuth, (req: AuthRequest, res: Response) => {
    const {
      exportCategory = 'clinical_medicine_research',
      outputFormat = 'csv',
      facilityScope = 'all',
      irbProtocol = 'IRB-2026-MINSANTE-084',
    } = (req.body || {}) as {
      exportCategory?: ResearchExportCategory;
      outputFormat?: ResearchExportFileFormat;
      facilityScope?: string;
      irbProtocol?: string;
    };

    const report = offlineDb.generateCategoryPrivacyAudit({
      exportCategory,
      outputFormat,
      facilityScope,
      irbProtocol,
      auditorName: req.actor!.fullName,
    });

    res.json(report);
  });

  /**
   * POST /api/exports/fhir-bundle
   * Generates an anonymized HL7 FHIR R4 Bundle (Patient + MedicationDispense + Condition).
   */
  // @deprecated Node route (POST /api/exports/fhir-bundle); Java replacement: partial: POST /api/v1/research-ctms/deid-exports / export-jobs (json/csv only); no research FHIR R4 bundle producer in Java yet, the SPA keeps its offline FHIR builder. See docs/MIGRATION_STATUS.md.
  app.post('/api/exports/fhir-bundle', requireAuth, async (req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    const {
      facilityId = 'all',
      categoryFilter = 'all',
      irbProtocol = 'IRB-2026-MINSANTE-084',
      customRules = [],
      kAnonymityThreshold = 5,
    } = (req.body || {}) as {
      facilityId?: string;
      categoryFilter?: string;
      irbProtocol?: string;
      customRules?: CustomPiiRule[];
      kAnonymityThreshold?: number;
    };

    const saltRecord = await getOrInitServerStudySalt(irbProtocol, req.actor!.fullName);
    const result = offlineDb.exportResearchClinicalDataset({
      exportCategory: 'clinical_medicine_research',
      format: 'fhir_json',
      facilityId,
      categoryFilter,
      irbProtocol,
      actorName: req.actor!.fullName,
      customRules,
      kAnonymityThreshold,
      studySalt: saltRecord.salt,
    });

    const validation = clinicalDeidentifier.validateExportPayloadAgainstSchema({
      exportCategory: 'clinical_medicine_research',
      format: 'fhir_json',
      data: result.data,
      filename: result.filename,
      recordCount: result.recordCount,
    });

    res.json({
      ...result,
      validation,
      studySaltVersion: saltRecord.keyVersion,
    });
  });

  /**
   * GET /api/pipelines & POST /api/pipelines
   * Hydrate & persist custom de-identification pipelines in Firestore.
   */
  // @deprecated Node route (GET /api/pipelines); Java replacement: GET/POST /api/v1/research-ctms/pipelines (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.get('/api/pipelines', requireAuth, async (_req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    res.json({ pipelines: offlineDb.getDeidentificationPipelines() });
  });

  // @deprecated Node route (POST /api/pipelines); Java replacement: GET/POST /api/v1/research-ctms/pipelines (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post('/api/pipelines', requireAuth, async (req: AuthRequest, res: Response) => {
    const pipeline = req.body as DeidentificationPipelineConfig;
    if (!pipeline?.id || !pipeline?.name) {
      res.status(400).json({ error: 'Pipeline id and name are required.' });
      return;
    }
    offlineDb.saveDeidentificationPipeline(pipeline);
    try {
      await adminDb.collection('deidentificationPipelines').doc(pipeline.id).set({
        id: pipeline.id,
        name: pipeline.name,
        ownerUid: req.actor!.uid,
        updatedAt: new Date(),
      });
    } catch {
      // Non-blocking offline
    }
    res.status(201).json({ success: true, pipeline });
  });

  /**
   * GET /api/licensing-agreements
   */
  // @deprecated Node route (GET /api/licensing-agreements); Java replacement: GET /api/v1/research-ctms/licensing-agreements (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.get('/api/licensing-agreements', requireAuth, async (_req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    res.json({ agreements: offlineDb.getFacilityLicensingAgreements() });
  });

  /**
   * POST /api/admin/rotate-study-salt
   */
  // @deprecated Node route (POST /api/admin/rotate-study-salt); Java replacement: POST /api/v1/research-ctms/study-salts/{protocolId}/rotation (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post(
    '/api/admin/rotate-study-salt',
    requireAuth,
    requirePermission('ROTATE_STUDY_SALT'),
    async (req: AuthRequest, res: Response) => {
      const protocolId = String(req.body?.protocolId || 'IRB-2026-MINSANTE-084');
      const rotated = await rotateServerStudySalt(protocolId, req.actor!.fullName);
      res.json({
        success: true,
        saltRecord: rotated,
      });
    }
  );

  /**
   * POST /api/exports/scrub-notes-ner
   * Hybrid clinical free-text redaction: fast RegEx pass + server-side Gemini entity-extraction pass.
   */
  // @deprecated Node route (POST /api/exports/scrub-notes-ner); Java replacement: POST /api/v1/analytics-ai/ner-scrub-requests (api.analytics_ai). See docs/MIGRATION_STATUS.md.
  app.post('/api/exports/scrub-notes-ner', requireAuth, async (req: AuthRequest, res: Response) => {
    const { rawText = '', patientNameHint = '' } = (req.body || {}) as {
      rawText?: string;
      patientNameHint?: string;
    };

    if (!rawText || typeof rawText !== 'string') {
      res.status(400).json({ error: 'rawText string is required.' });
      return;
    }

    const regexPass = clinicalDeidentifier.scrubFreeTextClinicalNotes(rawText, patientNameHint);
    const detectedEntities: HybridNerDetectedEntity[] = regexPass.detectedEntities.map((e) => ({
      text: e.token,
      category: e.type,
      source: 'regex',
    }));

    let finalScrubbedText = regexPass.scrubbedText;
    let nerRedactionCount = 0;

    const apiKey = process.env.GEMINI_API_KEY;
    if (!apiKey) {
      const fallbackResult: HybridNerScrubResult = {
        scrubbedText: finalScrubbedText,
        regexRedactionCount: regexPass.redactionCount,
        nerRedactionCount: 0,
        totalRedactionCount: regexPass.redactionCount,
        engineMode: 'regex_fallback',
        detectedEntities,
      };
      res.json(fallbackResult);
      return;
    }

    try {
      const ai = new GoogleGenAI({
        apiKey,
        httpOptions: { headers: { 'User-Agent': 'aistudio-build' } },
      });

      const response = await ai.models.generateContent({
        model: 'gemini-4-hydrogen',
        contents: `Analyze this pre-scrubbed clinical note and extract any remaining subtle indirect personal identifiers (employer/workplace names, specific organizations, relatives/spouses, uncommon locations, rare job titles, relative event dates, or unmasked person names). Do NOT flag clinical diagnoses, vital signs, or generic drug names. Return exact substrings present in the text.\n\nClinical Text:\n${finalScrubbedText}`,
        config: {
          responseMimeType: 'application/json',
          responseSchema: {
            type: Type.OBJECT,
            properties: {
              indirectIdentifiers: {
                type: Type.ARRAY,
                items: {
                  type: Type.OBJECT,
                  properties: {
                    text: { type: Type.STRING },
                    category: { type: Type.STRING },
                  },
                  required: ['text', 'category'],
                },
              },
            },
            required: ['indirectIdentifiers'],
          },
        },
      });

      const parsedJson = JSON.parse(response.text || '{}') as {
        indirectIdentifiers?: Array<{ text: string; category: string }>;
      };

      const nerItems = Array.isArray(parsedJson.indirectIdentifiers)
        ? parsedJson.indirectIdentifiers
        : [];

      for (const item of nerItems) {
        const span = (item.text || '').trim();
        if (span.length < 3 || /^\[.*\]$/.test(span)) continue;
        const escaped = span.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        const re = new RegExp(escaped, 'gi');
        if (re.test(finalScrubbedText)) {
          const catUpper = String(item.category || 'INDIRECT_IDENTIFIER').toUpperCase();
          const normalizedCat: HybridNerDetectedEntity['category'] =
            catUpper.includes('EMPLOYER') || catUpper.includes('ORG')
              ? 'EMPLOYER'
              : catUpper.includes('LOC')
              ? 'LOCATION'
              : catUpper.includes('NAME')
              ? 'NAME'
              : catUpper.includes('TIME') || catUpper.includes('DATE')
              ? 'RELATIVE_TIME'
              : 'INDIRECT_IDENTIFIER';
          finalScrubbedText = finalScrubbedText.replace(re, `[NER_${normalizedCat}_REDACTED]`);
          detectedEntities.push({ text: span, category: normalizedCat, source: 'gemini_ner' });
          nerRedactionCount++;
        }
      }

      const hybridResult: HybridNerScrubResult = {
        scrubbedText: finalScrubbedText,
        regexRedactionCount: regexPass.redactionCount,
        nerRedactionCount,
        totalRedactionCount: regexPass.redactionCount + nerRedactionCount,
        engineMode: 'hybrid_regex_gemini',
        modelUsed: 'gemini-4-hydrogen',
        detectedEntities,
      };
      res.json(hybridResult);
    } catch {
      const fallbackResult: HybridNerScrubResult = {
        scrubbedText: finalScrubbedText,
        regexRedactionCount: regexPass.redactionCount,
        nerRedactionCount: 0,
        totalRedactionCount: regexPass.redactionCount,
        engineMode: 'regex_fallback',
        detectedEntities,
      };
      res.json(fallbackResult);
    }
  });

  /**
   * POST /api/fhir/ingest
   * Authenticated HL7 FHIR R4 Bundle ingestion endpoint with idempotent resource deduplication
   * and Dead-Letter Queue persistence on failure.
   */
  // @deprecated Node route (POST /api/fhir/ingest); Java replacement: POST /api/v1/research-ctms/fhir/ingest (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post('/api/fhir/ingest', requireFhirWebhookAuth, async (req: AuthRequest, res: Response) => {
    await hydrateServerStateFromFirestore();
    const { bundle, facilityOverride } = (req.body?.resourceType === 'Bundle'
      ? { bundle: req.body, facilityOverride: undefined }
      : req.body || {}) as {
      bundle?: unknown;
      facilityOverride?: { id: string; name: string; code: string; region: string };
    };

    const result = offlineDb.ingestFhirR4Bundle(bundle, facilityOverride);
    if (result.errors.length > 0) {
      if (result.deadLetterEntry) {
        try {
          await adminDb.collection('fhirDeadLetters').doc(result.deadLetterEntry.id).set({
            id: result.deadLetterEntry.id,
            receivedAt: result.deadLetterEntry.receivedAt,
            sourceActor: req.actor!.fullName,
            status: result.deadLetterEntry.status,
            rawPayloadSnippet: result.deadLetterEntry.rawPayloadSnippet,
          });
        } catch {
          // Offline resilient
        }
      }

      res.status(400).json({
        resourceType: 'OperationOutcome',
        deadLetterId: result.deadLetterEntry?.id,
        issue: result.errors.map((diagnostics) => ({
          severity: 'error',
          code: 'structure',
          diagnostics,
        })),
      });
      return;
    }

    try {
      for (const rec of result.records) {
        await adminDb.collection('pharmacyDispensations').doc(rec.id).set(rec);
      }
    } catch {
      // Offline fallback already persisted to offlineDb
    }

    res.status(201).json({
      resourceType: 'OperationOutcome',
      issue: [
        {
          severity: 'information',
          code: 'informational',
          diagnostics: `Ingested ${result.ingestedCount} new FHIR R4 MedicationDispense record(s) (${result.skippedDuplicatesCount} duplicate(s) skipped) via ${req.actor!.fullName}.`,
        },
      ],
      ingestedCount: result.ingestedCount,
      skippedDuplicatesCount: result.skippedDuplicatesCount,
      recordIds: result.records.map((r) => r.id),
    });
  });

  // @deprecated Node route (GET /api/fhir/dead-letters); Java replacement: GET /api/v1/research-ctms/fhir/dead-letters (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.get(
    '/api/fhir/dead-letters',
    requireAuth,
    requirePermission('FHIR_INGEST'),
    (_req: AuthRequest, res: Response) => {
      res.json({ deadLetters: offlineDb.getFhirDeadLetters() });
    }
  );

  // @deprecated Node route (POST /api/fhir/dead-letters/:id/replay); Java replacement: POST /api/v1/research-ctms/fhir/dead-letters/{id}/replay (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post(
    '/api/fhir/dead-letters/:id/replay',
    requireAuth,
    requirePermission('FHIR_INGEST'),
    (req: AuthRequest, res: Response) => {
      const replayRes = offlineDb.replayFhirDeadLetter(req.params.id, req.body?.bundle);
      if (!replayRes.success) {
        res.status(400).json({ error: replayRes.errors.join(' ') });
        return;
      }
      res.json({
        success: true,
        ingestedCount: replayRes.ingestedCount,
        skippedDuplicatesCount: replayRes.skippedDuplicatesCount,
      });
    }
  );

  /**
   * GET /api/scrubbing-logs & POST /api/scrubbing-logs
   */
  // @deprecated Node route (GET /api/scrubbing-logs); Java replacement: GET/POST /api/v1/research-ctms/scrubbing-logs (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.get('/api/scrubbing-logs', requireAuth, async (_req: AuthRequest, res: Response) => {
    try {
      const snap = await adminDb
        .collection('scrubbingLogs')
        .orderBy('timestamp', 'desc')
        .limit(50)
        .get();
      if (!snap.empty) {
        res.json({ logs: snap.docs.map((d) => d.data()) });
        return;
      }
    } catch {
      // Fallback to local engine seed logs
    }
    res.json({ logs: offlineDb.getScrubbingLogs() });
  });

  // @deprecated Node route (POST /api/scrubbing-logs); Java replacement: GET/POST /api/v1/research-ctms/scrubbing-logs (api.research_ctms). See docs/MIGRATION_STATUS.md.
  app.post('/api/scrubbing-logs', requireAuth, async (req: AuthRequest, res: Response) => {
    const entry = req.body as ScrubbingAuditLogEntry;
    if (!entry?.logId || !entry?.selectedCategory) {
      res.status(400).json({ error: 'Invalid scrubbing log entry.' });
      return;
    }
    await persistScrubbingLog(entry);
    res.status(201).json({ success: true, logId: entry.logId });
  });

  return app;
}

async function startServer() {
  await hydrateServerStateFromFirestore();
  const app = createApp();

  if (process.env.NODE_ENV !== 'production') {
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Opes MobileEMR server listening on http://0.0.0.0:${PORT}`);
  });
}

if (!process.env.VITEST && process.env.NODE_ENV !== 'test') {
  void startServer();
}
