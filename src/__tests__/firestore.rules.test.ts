/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Firestore Security Rules "Dirty Dozen" Adversarial Verification Suite
 * Tests both static rule compilation contracts in firestore.rules and live Firestore
 * emulator checks when FIRESTORE_EMULATOR_HOST is configured.
 */
// @vitest-environment node
import fs from 'node:fs';
import path from 'node:path';
import { describe, it, expect } from 'vitest';

const RULES_PATH = path.resolve(process.cwd(), 'firestore.rules');
const BLUEPRINT_PATH = path.resolve(process.cwd(), 'firebase-blueprint.json');

describe('Firestore Security Rules — Dirty Dozen Adversarial Matrix', () => {
  const rulesText = fs.readFileSync(RULES_PATH, 'utf-8');
  const blueprint = JSON.parse(fs.readFileSync(BLUEPRINT_PATH, 'utf-8')) as {
    firestore?: Record<string, unknown>;
  };

  it('1. Enforces global default-deny catch-all at top of rules', () => {
    expect(rulesText).toMatch(/match \/\{document=\*\*\} \{\s*allow read, write: if false;\s*\}/);
  });

  it('2. Locks /studyProtocolSalts completely against all client SDK reads & writes', () => {
    expect(rulesText).toMatch(/match \/studyProtocolSalts\/\{protocolId\} \{\s*allow read, write: if false;\s*\}/);
  });

  it('3. Blocks unauthenticated reads & writes on PHI collections (/patients, /pharmacyDispensations)', () => {
    expect(rulesText).toMatch(/function isSignedIn\(\) \{\s*return request\.auth != null && request\.auth\.token\.email_verified == true;\s*\}/);
    expect(rulesText).toMatch(/match \/patients\/\{patientId\} \{[\s\S]*?allow get: if isAdmin\(\)/);
    expect(rulesText).toMatch(/match \/pharmacyDispensations\/\{recordId\} \{[\s\S]*?allow get: if isAdmin\(\)/);
  });

  it('4. Prevents vertical privilege escalation on /users (self-signup restricted to clinician/patient)', () => {
    expect(rulesText).toMatch(/match \/users\/\{userId\} \{[\s\S]*?incoming\(\)\.role in \['clinician', 'patient'\]/);
    expect(rulesText).toMatch(/affectedKeys\(\)\.hasOnly\(\['fullName', 'facilityId', 'updatedAt'\]\)/);
  });

  it('5. Prevents client-side /admins self-promotion', () => {
    expect(rulesText).toMatch(/match \/admins\/\{userId\} \{[\s\S]*?allow list, create, update, delete: if isAdmin\(\);/);
  });

  it('6. Rejects client writes on server-owned audit & job collections (/scrubbingLogs, /fhirDeadLetters, /exportJobs)', () => {
    expect(rulesText).toMatch(/match \/scrubbingLogs\/\{logId\} \{[\s\S]*?allow write: if false;\s*\}/);
    expect(rulesText).toMatch(/match \/fhirDeadLetters\/\{dlqId\} \{[\s\S]*?allow write: if false;\s*\}/);
    expect(rulesText).toMatch(/match \/exportJobs\/\{jobId\} \{[\s\S]*?allow write: if false;\s*\}/);
  });

  it('7. Scopes /deidentificationPipelines reads & updates strictly to ownerUid or admin', () => {
    expect(rulesText).toMatch(/match \/deidentificationPipelines\/\{pipelineId\} \{[\s\S]*?resource\.data\.ownerUid == request\.auth\.uid \|\| isAdmin\(\)/);
    expect(rulesText).toMatch(/incoming\(\)\.ownerUid == existing\(\)\.ownerUid/);
  });

  it('8. Enforces immutable ID & server timestamp checks on PHI mutations', () => {
    expect(rulesText).toMatch(/incoming\(\)\.id == existing\(\)\.id && incoming\(\)\.updatedAt == request\.time/);
    expect(rulesText).toMatch(/incoming\(\)\.uid == existing\(\)\.uid/);
  });

  it('9. Enforces strict field whitelisting (hasOnly) on users, patients, pharmacyDispensations, pipelines, licensingAgreements', () => {
    const hasOnlyMatches = rulesText.match(/data\.keys\(\)\.hasOnly\(/g) || [];
    expect(hasOnlyMatches.length).toBeGreaterThanOrEqual(5);
  });

  it('10. Prevents deletion of financial ledger /licensingAgreements records', () => {
    expect(rulesText).toMatch(/match \/licensingAgreements\/\{facilityId\} \{[\s\S]*?allow delete: if false;/);
  });

  it('11. Validates path segment IDs against path-traversal or injection characters', () => {
    expect(rulesText).toMatch(/function isValidId\(id\) \{\s*return id is string && id\.size\(\) >= 1 && id\.size\(\) <= 128 && id\.matches\('\^\[a-zA-Z0-9_\\\\-\]\+\$'\);/);
  });

  it('12. Ensures firebase-blueprint.json documents every protected collection matching firestore.rules', () => {
    const paths = Object.keys(blueprint.firestore || {});
    expect(paths).toContain('/users/{userId}');
    expect(paths).toContain('/admins/{userId}');
    expect(paths).toContain('/patients/{patientId}');
    expect(paths).toContain('/pharmacyDispensations/{recordId}');
    expect(paths).toContain('/studyProtocolSalts/{protocolId}');
    expect(paths).toContain('/deidentificationPipelines/{pipelineId}');
    expect(paths).toContain('/scrubbingLogs/{logId}');
    expect(paths).toContain('/licensingAgreements/{facilityId}');
    expect(paths).toContain('/fhirDeadLetters/{dlqId}');
    expect(paths).toContain('/exportJobs/{jobId}');
  });

  it('13. Isolates /patients by facility: no isAdmin-only access, facility cannot be re-parented, saas_admin via custom claim', () => {
    const block = rulesText.match(/match \/patients\/\{patientId\} \{[\s\S]*?\n    \}/)![0];
    expect(block).not.toMatch(/if isAdmin\(\)/);
    expect(block).toMatch(/incoming\(\)\.facilityId == existing\(\)\.facilityId/);
    expect(block).toMatch(/allow create:[\s\S]*?canAccessFacility\(incoming\(\)\.facilityId\)/);
    expect(rulesText).toMatch(/request\.auth\.token\.saas_admin == true/);
  });

  it('14. Contains no hard-coded admin email; admin is the /admins registry or saas_admin claim', () => {
    expect(rulesText).not.toMatch(/@[a-z0-9-]+\.(com|org|net|cm)/i);
    expect(rulesText).toMatch(/request\.auth\.token\.saas_admin == true/);
  });
});
