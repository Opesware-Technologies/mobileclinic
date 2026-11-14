/**
 * Generates the screenshots used by docs/CLINIC_TRAINING*.md into docs/img/ (D282). Synthetic data only, mock API in-process.
 * Run: node e2e-browser/doc-screenshots.mjs
 */
import { mkdirSync } from 'node:fs';
import { startServer, stopServer, mockApi, openApp, nav } from './harness.mjs';

const OUT = 'docs/img';
mkdirSync(OUT, { recursive: true });
const shot = (page, name) => page.screenshot({ path: `${OUT}/${name}.png`, fullPage: false });
const patient = (id, n, name) => ({ id, clinicNumber: n, fullName: name, registeredAt: '2026-11-01T10:00:00Z', version: 1, facilityId: null, age: 40, gender: 'female', phone: '+237 600 000 000', village: 'Synthetic Village', knownAllergies: [], chronicConditions: [] });

async function run(name, flags, routes, who, steps) {
  const { context, page } = await openApp(mockApi(flags, routes), who);
  await page.setViewportSize({ width: 1280, height: 800 });
  try { await steps(page); await shot(page, name); } finally { await context.close(); }
}

await startServer();
try {
  await run('signed-out-banner', { patient_access: true }, { 'GET /api/v1/patient-access/patients': () => ({ status: 401, body: { title: 'Unauthorized', status: 401 } }) }, 'admin', async (page) => {
    await nav(page, 'Patient Registry (MPI)');
    await page.getByTestId('api-auth-banner').waitFor();
    await page.evaluate(() => window.scrollTo(0, 0));
  });
  await run('go-live-status', { patient_access: true, outpatient_clinical: true }, {}, 'saas', async (page) => {
    await nav(page, 'Go-live Status');
    await page.getByTestId('golive-flags').waitFor();
  });
  await run('data-import-dry-run', { patient_access: true }, {
    'POST /api/v1/patient-access/migrations': (r) => ({ status: 200, body: { runId: 'dry-1', dryRun: r.body.dryRun, facilityId: 'fac-1', reconciled: true, entities: [{ entity: 'patients', source: 3, imported: 2, skippedExisting: 0, rejected: 1, rejections: [{ id: 'p-bad', reason: 'missing date of birth' }], sourceChecksum: 'abcdef1234567890', targetChecksum: 'abcdef1234567890', checksumMatch: true }] } }),
  }, 'saas', async (page) => {
    await nav(page, 'Legacy Data Import');
    await page.getByTestId('flag-states').getByText('api.patient_access: ON').waitFor();
    await page.getByLabel('Facility ID').fill('fac-1');
    await page.getByLabel('Export JSON').fill('{"patients":[]}');
    await page.getByRole('button', { name: 'Dry run' }).click();
    await page.getByText('missing date of birth').waitFor();
  });
  await run('patient-directory-server', { patient_access: true }, {
    'GET /api/v1/patient-access/patients': () => ({ status: 200, body: { items: [patient('s1', 'MC-0900', 'Synthetic Patient One'), patient('s2', 'MC-0901', 'Synthetic Patient Two')], nextCursor: null } }),
  }, 'admin', async (page) => {
    await nav(page, 'Patient Registry (MPI)');
    await page.getByText('Synthetic Patient Two').first().waitFor();
  });
} finally {
  await stopServer();
}
console.log('screenshots written to docs/img');
