#!/usr/bin/env node
/**
 * UI audit for the practitioner and patient screens. Builds nothing itself: run `EXPO_PUBLIC_DEMO=1 npx expo export --platform web --output-dir dist-audit`
 * first (or use `npm run audit:ui`). Serves that export, opens every practitioner screen for every role at phone/landscape/iPad sizes in
 * Playwright Chromium (synthetic demo data), and fails on:
 *  - horizontal overflow (page wider than the viewport, or text running past the right edge outside a horizontal scroller)
 *  - visible text smaller than 13 px
 *  - glow: any box-shadow that is coloured, or has a blur radius > 4 px
 *  - an icon (Ionicons glyph) whose nearest painted ancestor (parent or grandparent) is not white
 *  - overlapping text: two text elements in the same parent whose boxes intersect, or text clipped by its own box
 *    (rendered height/width larger than the element that holds it, e.g. a squeezed segmented label)
 * Usage: node scripts/ui-audit.mjs [exportDir]   (Playwright is resolved from the project, NODE_PATH or the global install)
 */
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { existsSync, readFileSync, statSync } from 'node:fs';
import { extname, join, resolve } from 'node:path';

const require = createRequire(import.meta.url);
function loadPlaywright() {
  for (const p of ['playwright', '/opt/node-tools/node_modules/playwright', ...(process.env.NODE_PATH ?? '').split(':').filter(Boolean).map((d) => join(d, 'playwright'))]) {
    try { return require(p); } catch { /* next */ }
  }
  throw new Error('Playwright not found: npm i -D playwright (or set NODE_PATH)');
}
const { chromium } = loadPlaywright();

const root = resolve(process.argv[2] ?? 'dist-audit');
if (!existsSync(join(root, 'index.html'))) { console.error(`No web export in ${root}`); process.exit(2); }

const TYPES = { '.js': 'application/javascript', '.html': 'text/html', '.png': 'image/png', '.ttf': 'font/ttf', '.ico': 'image/x-icon', '.json': 'application/json', '.css': 'text/css' };
const server = createServer((req, res) => {
  let p = join(root, decodeURIComponent(req.url.split('?')[0]));
  if (!existsSync(p) || statSync(p).isDirectory()) p = join(root, 'index.html');
  res.writeHead(200, { 'Content-Type': TYPES[extname(p)] ?? 'application/octet-stream' });
  res.end(readFileSync(p));
});
await new Promise((r) => server.listen(0, r));
const base = `http://localhost:${server.address().port}`;

const SCREENS = [
  ['triage_nurse', '/'], ['triage_nurse', '/queue'], ['triage_nurse', '/triage?patientId=p1&label=A12%20Amina%20Test'], ['triage_nurse', '/emar'],
  ['triage_nurse', '/tasks'], ['triage_nurse', '/patients'], ['triage_nurse', '/patient/p2'], ['triage_nurse', '/scan'], ['triage_nurse', '/inbox'],
  ['clinician', '/'], ['clinician', '/patients'], ['clinician', '/patient/p1'], ['clinician', '/encounter/e1'], ['clinician', '/register'],
  ['clinician', '/inbox'], ['clinician', '/lab'], ['clinician', '/more'], ['clinician', '/worklist/doctor'], ['clinician', '/ready'], ['clinician', '/worklist/mine'], ['pharmacist', '/worklist/mine'],
  ['lab_technician', '/'], ['lab_technician', '/lab'], ['pharmacist', '/'], ['pharmacist', '/pharmacy'], ['cashier', '/'], ['radiographer', '/worklist/imaging'],
  ['patient', '/'], ['patient', '/appointments'], ['patient', '/records'], ['patient', '/bills'], ['patient', '/profile'],
  ['patient', '/appointment/a1'], ['patient', '/appointment/request'], ['patient', '/bill/v1'], ['patient', '/document/d1'], ['patient', '/result/r1'],
  ['patient', '/messages'], ['patient', '/compose'], ['patient', '/preferences'], ['patient', '/receipt/pay1'], ['patient', '/message/m1'],
  ['admin', '/'], ['triage_nurse', '/settings'], ['triage_nurse', '/about'], ['triage_nurse', '/sync'], ['triage_nurse', '/verify'], ['pharmacist', '/emar'],
  // mobile wave 1 routes: results loop (W4), pharmacy (W5), app shell (W8), flows + handover (W10)
  ['clinician', '/result/l2'], ['pharmacist', '/pharmacy/w1'], ['pharmacist', '/pharmacy/scan'],
  ['triage_nurse', '/onboarding'], ['triage_nurse', '/facility'], ['triage_nurse', '/consent'], ['patient', '/consent/rights'], ['triage_nurse', '/help'], ['triage_nurse', '/help/licences'],
  ['triage_nurse', '/help/report'], ['triage_nurse', '/maintenance'], ['triage_nurse', '/update'], ['triage_nurse', '/session-expired'],
  ['triage_nurse', '/handovers'], ['triage_nurse', '/handover/h1'], ['triage_nurse', '/handover/new?patientId=p2'], ['clinician', '/progress-note?patientId=p2'],
  ['clinician', '/messages'], ['triage_nurse', '/conversation/cv1'], ['clinician', '/conversation/new'], ['cashier', '/quoted-item?message=cm1&position=0'],
  ['triage_nurse', '/achievements'], ['clinician', '/achievements'],
  ['clinician', '/notification/n1'], ['clinician', '/inbox-task/i1'], ['admin', '/notifications'], ['triage_nurse', '/sync-item/q1'],
  // continue on another device
  ['clinician', '/pair'], ['clinician', '/linked-devices'], ['clinician', '/progress-note?noteId=pn1'], ['clinician', '/encounter/e1'],
  // OTA + native sign-in: signed-out login (form, OTP, 2FA enrolment), What's new, update banner
  ['signedout', '/login'], ['signedout', '/login?demoLogin=otp'], ['signedout', '/login?demoLogin=enroll'],
  ['triage_nurse', '/whats-new'], ['triage_nurse', '/whats-new?all=1'], ['triage_nurse', '/?demoUpdate=ready'], ['patient', '/?demoUpdate=ready'],
];
const VIEWPORTS = [[320, 640], [360, 760], [390, 844], [430, 932], [844, 390], [768, 1024], [1024, 1366], [1366, 1024]];
const langs = (process.env.AUDIT_LANGS ?? 'en,fr').split(',');
const only = process.env.AUDIT_FILTER; // e.g. "/patient/p2" to audit matching paths only
const widths = process.env.AUDIT_WIDTHS?.split(',').map(Number);

function audit() {
  const vw = document.documentElement.clientWidth;
  const out = [];
  const visible = (el) => { const r = el.getBoundingClientRect(); const s = getComputedStyle(el); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none' && Number(s.opacity) > 0; };
  const label = (el) => (el.innerText || el.getAttribute('aria-label') || el.tagName).trim().slice(0, 40);
  const inHScroller = (el) => { for (let a = el.parentElement; a; a = a.parentElement) { const o = getComputedStyle(a).overflowX; if (o === 'auto' || o === 'scroll' || o === 'hidden') return true; } return false; };
  const rgba = (c) => { const m = c.match(/rgba?\(([^)]+)\)/); if (!m) return null; const [r, g, b, a = '1'] = m[1].split(',').map((x) => x.trim()); return [+r, +g, +b, +a]; };
  if (document.documentElement.scrollWidth > vw + 1) out.push(`overflow: page scrollWidth ${document.documentElement.scrollWidth} > ${vw}`);
  for (const el of document.querySelectorAll('body *')) {
    if (!visible(el)) continue;
    const s = getComputedStyle(el);
    const isIcon = /ionicons/i.test(s.fontFamily);
    const hasText = [...el.childNodes].some((n) => n.nodeType === 3 && n.textContent.trim());
    if (hasText && !isIcon) {
      // the share-card preview is a scaled picture of a 1080-unit image (one accessible label for the whole card), not reading text
      if (parseFloat(s.fontSize) < 13 && !el.closest('[data-testid="achievement-card"]')) out.push(`small text ${s.fontSize}: "${label(el)}"`);
      const r = el.getBoundingClientRect();
      if (r.right > vw + 1 && !inHScroller(el)) out.push(`overflow: "${label(el)}" right=${Math.round(r.right)} > ${vw}`);
    }
    if (s.boxShadow && s.boxShadow !== 'none') {
      for (const part of s.boxShadow.split(/,(?![^(]*\))/)) {
        const c = rgba(part);
        const px = (part.replace(/rgba?\([^)]*\)/, '').match(/-?[\d.]+px/g) ?? []).map(parseFloat);
        const blur = px[2] ?? 0;
        if ((c && c[3] > 0 && Math.max(c[0], c[1], c[2]) - Math.min(c[0], c[1], c[2]) > 8) || blur > 4) out.push(`glow/coloured shadow "${part.trim()}" on "${label(el)}"`);
      }
    }
    if (isIcon && hasText) {
      let a = el.parentElement;
      for (let i = 0; i < 2 && a; i++, a = a.parentElement) {
        const c = rgba(getComputedStyle(a).backgroundColor);
        if (!c || c[3] === 0) continue;
        if (!(c[0] === 255 && c[1] === 255 && c[2] === 255)) out.push(`icon on coloured background ${getComputedStyle(a).backgroundColor} near "${label(a)}"`);
        break;
      }
    }
  }
  // overlapping text: text-bearing leaves whose boxes intersect (more than 2 px each way) within the same container
  const texts = [...document.querySelectorAll('body *')].filter((el) => visible(el) && !/ionicons/i.test(getComputedStyle(el).fontFamily)
    && [...el.childNodes].some((n) => n.nodeType === 3 && n.textContent.trim()));
  const boxOf = (el) => { const rg = document.createRange(); rg.selectNodeContents(el); return rg.getBoundingClientRect(); };
  const byParent = new Map();
  for (const el of texts) {
    const key = el.parentElement?.parentElement ?? el.parentElement;
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key).push(el);
  }
  for (const group of byParent.values()) {
    for (let i = 0; i < group.length; i++) {
      for (let j = i + 1; j < group.length; j++) {
        const a = boxOf(group[i]); const b = boxOf(group[j]);
        if (group[i].contains(group[j]) || group[j].contains(group[i])) continue;
        const ox = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        const oy = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        if (ox > 2 && oy > 2) out.push(`overlapping text: "${label(group[i])}" / "${label(group[j])}"`);
      }
    }
  }
  // clipped text: content taller/wider than its box while the box hides overflow
  for (const el of texts) {
    const s = getComputedStyle(el);
    if (s.overflow === 'visible' && s.overflowX === 'visible' && s.overflowY === 'visible') continue;
    if (s.textOverflow === 'ellipsis' || s.webkitLineClamp !== 'none' && s.webkitLineClamp) continue; // deliberate truncation with an ellipsis
    if (el.scrollHeight > el.clientHeight + 2 || el.scrollWidth > el.clientWidth + 2) out.push(`clipped text: "${label(el)}"`);
  }
  // text pushed outside its parent's box (squeezed flex children)
  for (const el of texts) {
    const p = el.parentElement; if (!p) continue;
    const ps = getComputedStyle(p);
    if (ps.overflow === 'visible') continue;
    const a = boxOf(el); const b = p.getBoundingClientRect();
    if (a.right > b.right + 2 || a.left < b.left - 2) { if (!inHScroller(el)) out.push(`text outside its box: "${label(el)}"`); }
  }
  return [...new Set(out)];
}

const browser = await chromium.launch();
let failures = 0;
let checks = 0;
for (const lang of langs) {
  for (const [w, h] of VIEWPORTS) {
    const ctx = await browser.newContext({ viewport: { width: w, height: h }, locale: lang === 'fr' ? 'fr-FR' : 'en-US' });
    if (widths && !widths.includes(w)) { await ctx.close(); continue; }
    for (const [role, path] of SCREENS.filter(([, p]) => !only || p.includes(only))) {
      const page = await ctx.newPage();
      const url = `${base}${path}${path.includes('?') ? '&' : '?'}demoRole=${role}`;
      await page.goto(url, { waitUntil: 'networkidle' });
      await page.waitForTimeout(400);
      const problems = await page.evaluate(audit);
      checks++;
      if (problems.length) {
        failures += problems.length;
        console.log(`✖ [${lang} ${w}x${h}] ${role} ${path}`);
        problems.slice(0, 8).forEach((p) => console.log(`    ${p}`));
      }
      await page.close();
    }
    await ctx.close();
  }
}
await browser.close();
server.close();
console.log(`${checks} screen checks, ${failures} problems`);
process.exit(failures ? 1 : 0);
