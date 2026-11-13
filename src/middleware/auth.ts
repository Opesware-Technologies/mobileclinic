/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server-Side Auth, Strict Token Enforcement & Step-Up MFA Verification Middleware
 * Opes Health Systems
 */
import crypto from 'node:crypto';
import { Request, Response, NextFunction } from 'express';
import { adminAuth, adminDb } from '../lib/firebase-admin.ts';

export interface AuthenticatedActor {
  uid: string;
  email: string;
  fullName: string;
  role: 'clinician' | 'admin' | 'patient' | 'saas_admin' | 'fhir_partner';
  permissions: string[];
  authMethod: 'firebase_jwt' | 'fhir_webhook_token' | 'institutional_session';
}

export interface AuthRequest extends Request {
  actor?: AuthenticatedActor;
}

const STEP_UP_MFA_SECRET =
  process.env.EXPORT_HMAC_MASTER_SECRET || 'OPES-SERVER-KMS-SECRET-2026';

const ROLE_DEFAULT_PERMISSIONS: Record<string, string[]> = {
  saas_admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'ROTATE_STUDY_SALT', 'FHIR_INGEST'],
  admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'FHIR_INGEST'],
  clinician: ['RESEARCH_DEID_EXPORT'],
  patient: [],
  fhir_partner: ['FHIR_INGEST'],
};

/**
 * In production (or when STRICT_FIREBASE_AUTH=true), unverified header fallbacks
 * (x-opes-actor-*) are rejected. ALLOW_HEADER_AUTH=true only applies outside production (demo/training).
 */
export function isHeaderAuthAllowed(): boolean {
  if (process.env.STRICT_FIREBASE_AUTH === 'true') return false;
  // Production never accepts unverified headers, even if ALLOW_HEADER_AUTH is set.
  if (process.env.NODE_ENV === 'production') return false;
  if (process.env.ALLOW_HEADER_AUTH === 'true') return true;
  return true;
}

export function issueStepUpMfaToken(
  actor: AuthenticatedActor,
  ttlSeconds: number = 900
): { token: string; verifiedAt: string; expiresAt: string } {
  const nowSec = Math.floor(Date.now() / 1000);
  const expSec = nowSec + ttlSeconds;
  const payload = {
    uid: actor.uid,
    email: actor.email,
    role: actor.role,
    scope: 'CLINICAL_PHI_EXPORT',
    iat: nowSec,
    exp: expSec,
  };
  const encoded = Buffer.from(JSON.stringify(payload)).toString('base64url');
  const sig = crypto
    .createHmac('sha256', STEP_UP_MFA_SECRET)
    .update(encoded)
    .digest('base64url');
  return {
    token: `${encoded}.${sig}`,
    verifiedAt: new Date(nowSec * 1000).toISOString(),
    expiresAt: new Date(expSec * 1000).toISOString(),
  };
}

export function verifyStepUpMfaToken(
  token: string | undefined,
  actor: AuthenticatedActor
): { valid: boolean; reason?: string } {
  if (!token || !token.includes('.')) {
    return { valid: false, reason: 'Missing step-up MFA token.' };
  }
  const [encoded, providedSig] = token.split('.', 2);
  if (!encoded || !providedSig) {
    return { valid: false, reason: 'Malformed step-up MFA token.' };
  }

  const expectedSig = crypto
    .createHmac('sha256', STEP_UP_MFA_SECRET)
    .update(encoded)
    .digest('base64url');

  const a = Buffer.from(providedSig);
  const b = Buffer.from(expectedSig);
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
    return { valid: false, reason: 'Invalid step-up MFA signature.' };
  }

  try {
    const parsed = JSON.parse(Buffer.from(encoded, 'base64url').toString('utf8')) as {
      uid: string;
      email: string;
      scope: string;
      exp: number;
    };
    const nowSec = Math.floor(Date.now() / 1000);
    if (parsed.exp < nowSec) {
      return { valid: false, reason: 'Step-up MFA token expired. Re-authentication required.' };
    }
    if (parsed.scope !== 'CLINICAL_PHI_EXPORT') {
      return { valid: false, reason: 'Insufficient MFA scope.' };
    }
    if (parsed.email && actor.email && parsed.email !== actor.email) {
      return { valid: false, reason: 'Step-up MFA token bound to a different user.' };
    }
    return { valid: true };
  } catch {
    return { valid: false, reason: 'Unreadable step-up MFA payload.' };
  }
}

export const requireAuth = async (
  req: AuthRequest,
  res: Response,
  next: NextFunction
): Promise<void> => {
  const authHeader = req.headers.authorization;

  if (authHeader && authHeader.startsWith('Bearer ')) {
    const token = authHeader.slice('Bearer '.length).trim();
    try {
      const decoded = await adminAuth.verifyIdToken(token);
      let resolvedRole: AuthenticatedActor['role'] = 'clinician';
      let fullName = decoded.name || decoded.email || 'Authenticated User';

      try {
        const userSnap = await adminDb.collection('users').doc(decoded.uid).get();
        if (userSnap.exists) {
          const data = userSnap.data();
          if (data?.role) resolvedRole = data.role;
          if (data?.fullName) fullName = data.fullName;
        } else {
          const adminSnap = await adminDb.collection('admins').doc(decoded.uid).get();
          if (adminSnap.exists) {
            resolvedRole = 'saas_admin';
          }
        }
      } catch {
        // Transient lookup failure falls back cleanly to default clinician role
      }

      req.actor = {
        uid: decoded.uid,
        email: decoded.email || '',
        fullName,
        role: resolvedRole,
        permissions: ROLE_DEFAULT_PERMISSIONS[resolvedRole] || ['RESEARCH_DEID_EXPORT'],
        authMethod: 'firebase_jwt',
      };
      next();
      return;
    } catch {
      res.status(401).json({ error: 'Unauthorized: Invalid or expired Firebase ID token.' });
      return;
    }
  }

  // Strict server-only auth gate: disable header fallback in production / STRICT_FIREBASE_AUTH=true
  if (!isHeaderAuthAllowed()) {
    res.status(401).json({
      error:
        'Unauthorized: Strict server authentication enabled. Verified Firebase Bearer JWT is required.',
    });
    return;
  }

  const sessionEmail = req.header('x-opes-actor-email');
  const sessionRole = req.header('x-opes-actor-role');
  const sessionName = req.header('x-opes-actor-name');

  if (sessionEmail && sessionRole && ROLE_DEFAULT_PERMISSIONS[sessionRole]) {
    if (sessionRole === 'patient') {
      res.status(403).json({ error: 'Forbidden: Patient accounts cannot invoke clinical data exports.' });
      return;
    }
    req.actor = {
      uid: `inst-${sessionEmail.replace(/[^a-zA-Z0-9]/g, '-')}`,
      email: sessionEmail,
      fullName: sessionName || sessionEmail,
      role: sessionRole as AuthenticatedActor['role'],
      permissions: ROLE_DEFAULT_PERMISSIONS[sessionRole],
      authMethod: 'institutional_session',
    };
    next();
    return;
  }

  res.status(401).json({
    error: 'Unauthorized: Missing Bearer Firebase ID token or verified institutional session.',
  });
};

export const requirePermission = (permissionCode: string) => {
  return (req: AuthRequest, res: Response, next: NextFunction): void => {
    if (!req.actor) {
      res.status(401).json({ error: 'Unauthorized: Actor context missing.' });
      return;
    }
    if (!req.actor.permissions.includes(permissionCode)) {
      res.status(403).json({
        error: `Forbidden: Role '${req.actor.role}' lacks '${permissionCode}' authorization.`,
      });
      return;
    }
    next();
  };
};

export const requireStepUpMfa = (
  req: AuthRequest,
  res: Response,
  next: NextFunction
): void => {
  if (!req.actor) {
    res.status(401).json({ error: 'Unauthorized: Actor context missing.' });
    return;
  }
  const token = req.header('x-opes-stepup-token');
  const check = verifyStepUpMfaToken(token, req.actor);
  if (!check.valid) {
    res.status(403).json({
      code: 'STEP_UP_MFA_REQUIRED',
      error: `Step-up MFA verification required for Identified PHI access: ${check.reason}`,
    });
    return;
  }
  next();
};

export const requireFhirWebhookAuth = async (
  req: AuthRequest,
  res: Response,
  next: NextFunction
): Promise<void> => {
  const configuredToken = process.env.FHIR_INGEST_WEBHOOK_TOKEN;
  const webhookHeader = req.header('x-fhir-ingest-token');

  if (configuredToken && webhookHeader && webhookHeader === configuredToken) {
    req.actor = {
      uid: 'fhir-webhook-service',
      email: 'fhir-gateway@opeshealth.org',
      fullName: 'Partner Pharmacy FHIR R4 Gateway',
      role: 'fhir_partner',
      permissions: ['FHIR_INGEST'],
      authMethod: 'fhir_webhook_token',
    };
    next();
    return;
  }

  await requireAuth(req, res, () => {
    if (!req.actor?.permissions.includes('FHIR_INGEST')) {
      res.status(403).json({ error: 'Forbidden: Missing FHIR_INGEST permission.' });
      return;
    }
    next();
  });
};
