/**
 * Browser smoke-test harness (D270-D272). Boots the Vite dev server with VITE_OPES_API_BASE_URL pointing at a fake origin,
 * and answers that origin IN-PROCESS through Playwright request routing (no real network, synthetic data only).
 * Every other non-localhost request is aborted, so nothing ever leaves the machine.
 */
import { createRequire } from 'node:module';
import { spawn } from 'node:child_process';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');

export const API = 'http://mock-api.test';
export const PORT = Number(process.env.E2E_PORT || 5179);
export const APP = `http://localhost:${PORT}`;
const ARTIFACTS = path.resolve('e2e-browser/artifacts');

let server;
let browser;

export async function startServer() {
  server = spawn('npx', ['vite', '--port', String(PORT), '--strictPort'], {
    // NO_COLOR: picocolors enables ANSI colours when CI and GITHUB_ACTIONS are set, even on a pipe; Vite then prints the port in bold and the
    // ready line no longer contains the plain text `localhost:<port>` (the 'vite did not start within 60 s' failure seen only in GitHub Actions).
    env: { ...process.env, VITE_OPES_API_BASE_URL: API, VITE_DEMO_SEED: 'true', DISABLE_HMR: 'true', NO_COLOR: '1', FORCE_COLOR: '0' },
    stdio: ['ignore', 'pipe', 'pipe'],
    detached: true, // own process group so stopServer can stop npx AND vite
  });
  await new Promise((resolve, reject) => {
    let seen = '';
    const timer = setTimeout(() => reject(new Error(`vite did not start within 60 s; output so far:\n${seen.slice(-2000)}`)), 60_000);
    // match on the text with ANSI escape sequences removed, so a coloured ready line is recognised as well
    const onData = (d) => {
      seen += String(d).replace(/\x1b\[[0-9;]*m/g, '');
      if (seen.includes(`localhost:${PORT}`)) { clearTimeout(timer); resolve(); }
    };
    server.stdout.on('data', onData);
    server.stderr.on('data', onData);
    server.once('exit', (code) => reject(new Error(`vite exited (${code})`)));
  });
  browser = await chromium.launch();
}

export async function stopServer() {
  await browser?.close();
  if (server?.pid) { try { process.kill(-server.pid, 'SIGTERM'); } catch { /* already gone */ } }
}

/**
 * Typed-API mock. `flags` are the api.<module> flags returned by /platform/api-flags; `routes` maps
 * "METHOD /path" (exact) or "METHOD /prefix*" to a handler (req) => { status, body }. Unmatched API paths answer an empty page.
 */
export function mockApi(flags, routes = {}) {
  const requests = [];
  const cors = {
    'access-control-allow-origin': APP,
    'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
    'access-control-allow-headers': 'authorization,content-type,idempotency-key,if-match',
  };
  const handle = async (route) => {
    const req = route.request();
    if (req.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
    const url = new URL(req.url());
    const p = url.pathname;
    let body;
    try { body = req.postDataJSON(); } catch { body = undefined; }
    const r = { method: req.method(), path: p, query: url.searchParams, headers: req.headers(), body };
    requests.push(r);
    if (p === '/api/v1/platform/api-flags') return route.fulfill({ headers: cors, json: { flags } });
    const key = `${r.method} ${p}`;
    // Contract-valid defaults for reads that are not lists (synthetic values).
    if (r.method === 'GET' && p.startsWith('/api/v1/patient-access/numbering/') && !routes[key]) {
      return route.fulfill({ headers: cors, json: { prefix: 'MC', start: 1 } });
    }
    const h = routes[key] ?? Object.entries(routes).find(([k]) => k.endsWith('*') && key.startsWith(k.slice(0, -1)))?.[1];
    const out = h ? h(r) : { status: 200, body: { items: [], nextCursor: null } };
    return route.fulfill({ status: out.status, headers: cors, json: out.body ?? {} });
  };
  return { requests, handle };
}

const DEMO_ROLE = { admin: 'admin', clinician: 'clinician', saas: 'saas_admin' };
/** Roles with no demo login profile yet: sign in through the real login screen, then hold only that role (as a Keycloak account would). */
const ROLE_ONLY = new Set(['pharmacist', 'cashier', 'lab_technician', 'radiographer', 'triage_nurse', 'accountant', 'hr_payroll']);

/** New isolated context + page, routed to the mock, logged in through the real login screen. */
export async function openApp(api, who = 'admin') {
  const context = await browser.newContext();
  const page = await context.newPage();
  await page.route(`${API}/**`, api.handle);
  await page.route((url) => url.hostname !== 'localhost' && !url.href.startsWith(API), (r) => r.abort());
  // The platform operator signs in on its own page; hospital roles on the main page.
  await page.goto(who === 'saas' ? `${APP}/platform` : `${APP}/login`);
  // One-click demo entry on the login screen (seeded offline profile for that role).
  await page.getByTestId(`demo-role-${DEMO_ROLE[ROLE_ONLY.has(who) ? 'admin' : who]}`).click();
  // The login view stores the remembered session; the app picks it up on load.
  await page.waitForFunction(() => localStorage.getItem('mobileemr_auth_session') !== null);
  if (ROLE_ONLY.has(who)) {
    await page.evaluate((r) => {
      const as = (u) => ({ ...u, role: r, roles: [r] });
      localStorage.setItem('mobileemr_auth_session', JSON.stringify(as(JSON.parse(localStorage.getItem('mobileemr_auth_session')))));
      // The offline engine also persists the signed-in user inside its saved state.
      for (let i = 0; i < localStorage.length; i++) {
        const k = localStorage.key(i);
        try {
          const v = JSON.parse(localStorage.getItem(k));
          if (v && typeof v === 'object' && v.currentUser) localStorage.setItem(k, JSON.stringify({ ...v, currentUser: as(v.currentUser) }));
        } catch { /* not JSON */ }
      }
    }, who);
  }
  // A role-only account opens the app root, so it lands on its own dashboard (not the admin landing screen it was signed in on).
  if (ROLE_ONLY.has(who)) await page.goto(`${APP}/`);
  else await page.reload();
  await page.getByRole('button', { name: 'Logout' }).first().waitFor();
  return { context, page };
}

/** Runs a scenario; on failure saves a screenshot to e2e-browser/artifacts/<name>.png, then rethrows. */
export async function scenario(name, api, who, fn) {
  const { context, page } = await openApp(api, who);
  try {
    await fn(page);
  } catch (e) {
    mkdirSync(ARTIFACTS, { recursive: true });
    await page.screenshot({ path: path.join(ARTIFACTS, `${name.replace(/[^a-z0-9]+/gi, '_')}.png`), fullPage: true }).catch(() => {});
    throw e;
  } finally {
    await context.close();
  }
}

export async function nav(page, label) {
  // Optional-module groups in the sidebar are collapsed by default: open them so every entry is clickable.
  for (const t of await page.locator('[data-nav-toggle][aria-expanded="false"]').all()) if (await t.isVisible()) await t.click();
  await page.getByRole('button', { name: label, exact: false }).first().click();
}

/** Opens a screen by its URL hash (#/<screen>), as a deep link would. */
export async function openTab(page, tab) {
  await page.evaluate((t) => { window.location.hash = `#/${t}`; }, tab);
}
