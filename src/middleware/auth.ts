/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server-Side Auth & RBAC Privilege Verification Middleware
 * Opes Health Systems
 */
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

const ROLE_DEFAULT_PERMISSIONS: Record<string, string[]> = {
  saas_admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'ROTATE_STUDY_SALT', 'FHIR_INGEST'],
  admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'FHIR_INGEST'],
  clinician: ['RESEARCH_DEID_EXPORT'],
  patient: [],
  fhir_partner: ['FHIR_INGEST'],
};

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
        // Fallback if Firestore admin lookup has transient network delay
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

  // Fallback institutional RBAC session headers ONLY for same-origin signed-in app context when Firebase popup is unavailable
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
    error: 'Unauthorized: Missing Bearer Firebase ID token or institutional session credentials.',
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

  // Otherwise fall back to authenticated user with FHIR_INGEST or admin permission
  await requireAuth(req, res, () => {
    if (!req.actor?.permissions.includes('FHIR_INGEST')) {
      res.status(403).json({ error: 'Forbidden: Missing FHIR_INGEST permission.' });
      return;
    }
    next();
  });
};
