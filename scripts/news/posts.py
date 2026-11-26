"""Audience posts (pharmacies, hospitals, clinics, laboratories): content + page generator.

Each post is written to public/news/<slug>/index.html with Open Graph tags, an A4 print layout, share buttons and the
feedback block. OG cards are written to scripts/news/og/<slug>.html and rendered to public/news/img/<slug>-og.jpg with
headless Edge (scripts/news/render.ps1). Content must only describe features that exist in the platform.
"""
import html
import sys
sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parent))
from extra import EXTRA
from trial_cta import inject as inject_trial
import json
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2]
NEWS = ROOT / 'public' / 'news'
OG_DIR = pathlib.Path(__file__).resolve().parent / 'og'
EMAIL = 'medicabria@opeshealthsystems.com'
PHONE = '+237 670 416 238'
WA = 'https://wa.me/237670416238'

# ---------------------------------------------------------------------------------------------------------------------
# Content. Sections: (id, title, [blocks]); block = ('p', text) | ('ul', [(bold, text)]) | ('cards', [(icon, title, text)])
#   | ('table', [header...], [[cells]]) | ('h3', icon, text) | ('note', text) | ('steps', [(bold, text)])
# ---------------------------------------------------------------------------------------------------------------------
COMMON_SECURITY = ('security', 'Security, privacy and control', [
    ('ul', [
        ('Your data belongs to you:', 'it is isolated from every other organisation inside the database itself.'),
        ('Each person sees only their part:', 'role-based access checked by the server on every request.'),
        ('Two-person rules', 'for sensitive actions, and a complete audit trail of who did what and when.'),
        ('Secure sign-in', 'with encrypted sessions and two-step verification.'),
        ('Encrypted backups', 'with point-in-time recovery.'),
    ]),
])

POSTS = [
  {
    'slug': 'medicabria-for-pharmacies',
    'audience': 'Pharmacies',
    'icon': 'pill',
    'icons_bg': ['pill', 'syringe', 'thermometer-snowflake', 'receipt', 'clipboard-list', 'scan-line'],
    'kicker': 'Medicabria for pharmacies',
    'title': 'Medicabria for Pharmacies: safer dispensing, controlled stock and clear cash, in one system',
    'og_title': 'Medicabria for Pharmacies',
    'og_sub': 'Safer dispensing · controlled stock · cold chain · clear cash',
    'dek': 'Built for pharmacy and dispensary owners: verified prescriptions, first-expiry-first-out dispensing, stock and expiry control, cold-chain monitoring, point-of-sale receipts and a cashier who balances every day.',
    'description': 'Medicabria for pharmacies and dispensaries: prescription verification with safety alerts, FEFO dispensing with lot and expiry tracking, stock and reorder control, procurement, 2–8 °C cold chain, point-of-sale and cashier reconciliation, OHADA accounting. From 7 500 FCFA per month with a 90-day free trial.',
    'plan': ('Pharmacy plan', '7 500 FCFA / month'),
    'roles': [('pill', 'Pharmacist'), ('receipt', 'Cashier'), ('wallet', 'Accountant'), ('clipboard-list', 'Owner / administrator')],
    'sections': [
      ('problem', 'The challenges every pharmacy owner knows', [
        ('ul', [
          ('Medicines expire on the shelf', 'because no one sees which lot expires first.'),
          ('Stock runs out without warning', 'and reorders are made from memory.'),
          ('Cash does not match sales', 'at the end of the day, and nobody can say why.'),
          ('Dispensing errors', 'slip through when one person both checks and hands out a prescription.'),
          ('Vaccines and insulin', 'lose potency when a refrigerator drifts out of range overnight.'),
        ]),
        ('p', 'Medicabria for Pharmacies is a workspace designed only for pharmacies and dispensaries: it shows the screens a pharmacy needs, nothing else.'),
      ]),
      ('dispensing', 'Safe prescription verification and dispensing', [
        ('cards', [
          ('clipboard-list', 'Prescription queue', 'Prescriptions arrive in a queue, from the facility’s clinicians or entered at the counter, with the patient and every line visible.'),
          ('shield-check', 'Second-person verification', 'A prescription is verified before dispensing, and never by the person who prescribed it.'),
          ('activity', 'Medication safety alerts', 'Alerts from the pharmacy’s medication-safety reference data appear at verification; overriding one requires a documented reason.'),
          ('scan-line', 'Barcode lot scanning', 'On the mobile app, scan the box to confirm the right product and lot before it leaves the counter.'),
        ]),
      ]),
      ('stock', 'Stock, expiry and reordering under control', [
        ('cards', [
          ('pill', 'First-expiry-first-out', 'Dispensing deducts stock lot by lot, oldest expiry first, so stock does not expire on the shelf.'),
          ('calendar-clock', 'Expiry alerts', 'See which lots expire soon and act before they become losses.'),
          ('clipboard-list', 'Minimum levels and reorder suggestions', 'Items at or below their minimum are suggested for reorder automatically.'),
          ('receipt', 'Procurement', 'Purchase requests, approval, purchase orders and goods received, with your supplier list.'),
          ('database', 'Ready medicines catalogue', 'Start from a catalogue of essential medicines with search-as-you-type and spreadsheet import, so your price list is clean from day one.'),
        ]),
      ]),
      ('coldchain', 'Cold chain for vaccines and sensitive medicines', [
        ('p', 'Record refrigerator temperatures and see at once any reading outside +2 to +8 °C, which refrigerators are out of range now, and how many excursions happened in the last seven days.'),
      ]),
      ('cash', 'Point of sale, cashier and accounts', [
        ('cards', [
          ('receipt', 'Point-of-sale billing', 'Bills built from your own price list, with receipts on 80 mm thermal printers.'),
          ('wallet', 'Cashier sessions', 'Each cashier opens and closes a session; payments reconcile against what was billed.'),
          ('shield-check', 'Insurance and co-payment', 'Handle insured patients and co-payments without separate paperwork.'),
          ('scale', 'OHADA accounting', 'Sales flow into an OHADA-aligned general ledger; staff payroll with CNPS and DIPE.'),
        ]),
      ]),
      ('team', 'Workspaces for your team', [
        ('roles', None),
        ('p', 'The pharmacist, cashier and accountant each get a dashboard for their day. Staff accounts are unlimited on the cloud plan.'),
      ]),
      COMMON_SECURITY,
    ],
  },
  {
    'slug': 'medicabria-for-laboratories',
    'audience': 'Laboratories',
    'icon': 'flask-conical',
    'icons_bg': ['flask-conical', 'microscope', 'activity', 'scan-line', 'file-text', 'receipt'],
    'kicker': 'Medicabria for laboratories',
    'title': 'Medicabria for Laboratories: from request to validated result, traceable at every step',
    'og_title': 'Medicabria for Laboratories',
    'og_sub': 'Requests · specimens · worklists · validated results · billing',
    'dek': 'Built for medical laboratory owners and managers: test requests, specimen tracking, bench worklists, result entry and validation, critical-value escalation, a ready test catalogue, billing and cash control.',
    'description': 'Medicabria for laboratories: test requests from clinicians or walk-in patients, specimen tracking, bench worklists, result entry with reference ranges, validation and release, critical-result escalation, test catalogue and pricing, billing and cashier reconciliation. From 10 000 FCFA per month with a 90-day free trial.',
    'plan': ('Laboratory plan', '10 000 FCFA / month'),
    'roles': [('microscope', 'Laboratory scientist / technician'), ('receipt', 'Cashier'), ('wallet', 'Accountant'), ('clipboard-list', 'Laboratory manager / administrator')],
    'sections': [
      ('problem', 'The challenges every laboratory manager knows', [
        ('ul', [
          ('Paper request forms', 'are illegible, incomplete or lost between reception and the bench.'),
          ('Specimens get mixed up', 'when labels are hand-written.'),
          ('Critical results wait', 'on a desk instead of reaching the clinician.'),
          ('Tests are done but not billed', 'and price lists differ from one desk to another.'),
        ]),
        ('p', 'Medicabria for Laboratories is a workspace designed only for laboratories: reception, bench, validation and cash, nothing else.'),
      ]),
      ('requests', 'Requests and specimens', [
        ('cards', [
          ('file-text', 'Electronic requests', 'Requests arrive from clinicians on the platform, or are registered at reception for walk-in patients, with urgency and specimen type.'),
          ('scan-line', 'Specimen labels', 'Barcode labels for specimens with direct-thermal printers, so every tube is traceable to its request.'),
          ('users', 'Patient registration', 'Each patient is registered once and found again by search or NFC health ID card.'),
        ]),
      ]),
      ('bench', 'Bench worklists, results and validation', [
        ('cards', [
          ('microscope', 'Bench worklists', 'Each section sees its pending tests by urgency.'),
          ('activity', 'Result entry with reference ranges', 'Values are flagged against reference ranges as they are entered.'),
          ('shield-check', 'Validation and release', 'Results are validated before release to the requesting clinician or the patient.'),
          ('heart-pulse', 'Critical-value escalation', 'Critical results are escalated through a defined ladder until someone acknowledges them.'),
        ]),
      ]),
      ('catalogue', 'Test catalogue and pricing', [
        ('p', 'Start from a ready catalogue of laboratory tests used in the region, with search-as-you-type and spreadsheet import. Set your own prices once; every request is billed from the same list.'),
      ]),
      ('cash', 'Billing, cashier and accounts', [
        ('cards', [
          ('receipt', 'Billing from your price list', 'Every requested test is billed automatically.'),
          ('wallet', 'Cashier sessions and reconciliation', 'Payments reconcile against what was billed, cashier by cashier.'),
          ('shield-check', 'Insurance and co-payment', 'Insured patients and co-payments are handled in the same flow.'),
          ('scale', 'OHADA accounting', 'Revenue flows into an OHADA-aligned general ledger; staff payroll with CNPS and DIPE.'),
        ]),
      ]),
      ('integration', 'Connected to clinics, hospitals and analysers', [
        ('p', 'Medicabria exchanges data using HL7 FHIR R4 and is designed to work with the Opes Health Network, so referring clinics and hospitals can send requests and receive results. Connections to laboratory analysers (HL7 / ASTM) are delivered as integration projects in the multi-site and custom editions.'),
      ]),
      ('team', 'Workspaces for your team', [
        ('roles', None),
      ]),
      COMMON_SECURITY,
    ],
  },
  {
    'slug': 'medicabria-for-clinics',
    'audience': 'Clinics',
    'icon': 'stethoscope',
    'icons_bg': ['stethoscope', 'calendar-clock', 'heart-pulse', 'flask-conical', 'pill', 'receipt'],
    'kicker': 'Medicabria for clinics',
    'title': 'Medicabria for Clinics: every patient visit connected, from appointment to payment',
    'og_title': 'Medicabria for Clinics',
    'og_sub': 'Appointments · triage · consultation · lab · pharmacy · billing',
    'dek': 'Built for clinic and polyclinic owners and medical directors: appointments, registration, triage, signed consultation notes, laboratory and pharmacy, short stays, follow-up, insurance and billing, on one screen per role.',
    'description': 'Medicabria for clinics and polyclinics: appointments and follow-up, registration, ESI triage, signed consultation notes, laboratory and imaging orders, pharmacy with verification and FEFO stock, short-stay admissions, billing, insurance, OHADA accounting, payroll, doctor and nurse mobile apps. From 20 000 FCFA per month with a 90-day free trial.',
    'plan': ('Clinic plan', '20 000 FCFA / month'),
    'roles': [('heart-pulse', 'Triage nurse'), ('stethoscope', 'Clinician'), ('bed-double', 'Nurse'), ('flask-conical', 'Laboratory'), ('pill', 'Pharmacist'), ('receipt', 'Cashier'), ('wallet', 'Accountant'), ('clipboard-list', 'Medical director / administrator')],
    'sections': [
      ('problem', 'The challenges every clinic owner knows', [
        ('ul', [
          ('Long, disorganised waits', 'with no way to see who arrived first or who is sickest.'),
          ('Paper files', 'that are not there when the patient returns.'),
          ('Lab and pharmacy orders on slips', 'that are lost or misread.'),
          ('Services delivered but not billed', 'and insurance claims rejected for missing information.'),
        ]),
      ]),
      ('visit', 'The patient visit, connected', [
        ('cards', [
          ('calendar-clock', 'Appointments and follow-up', 'Book appointments, plan follow-up visits and track referrals so patients stay in care.'),
          ('users', 'Registration', 'Each patient registered once with a unique facility code, found again by search or NFC health ID card.'),
          ('heart-pulse', 'Triage', 'Vital signs and ESI 1–5 acuity place patients in a queue sorted by urgency; NEWS2 supports early warning.'),
          ('stethoscope', 'Consultation', 'Complaint, examination, diagnosis, orders and follow-up on one screen; every note is signed by the clinician.'),
          ('flask-conical', 'Laboratory and imaging', 'Orders go straight to the laboratory and imaging worklists; results return to the patient record.'),
          ('pill', 'Pharmacy', 'Prescriptions verified by a second person, dispensed first-expiry-first-out.'),
          ('bed-double', 'Short stays', 'Admissions, bedside medication records and a discharge summary on every discharge.'),
          ('smartphone', 'Telehealth', 'Remote follow-up consultations.'),
        ]),
      ]),
      ('cash', 'Billing, insurance and accounts', [
        ('cards', [
          ('receipt', 'Automatic billing', 'Services are billed from your own tariffs as they are delivered.'),
          ('shield-check', 'Insurance and co-payment', 'Insurer conventions and co-payments, so claims carry what payers require.'),
          ('wallet', 'Cashier and OHADA ledger', 'Cashier sessions and reconciliation; an OHADA-aligned general ledger.'),
          ('users', 'HR and payroll', 'Staff, shifts and payroll with CNPS and DIPE, approved by a second person.'),
        ]),
      ]),
      ('mobile', 'Doctor and nurse mobile apps', [
        ('p', 'Clinicians see their patient queue, results and critical alerts on their phone; nurses record vital signs with early-warning alerts, give medication with barcode checks and hand over between shifts. Patients can see appointments, results and bills in the patient app when the clinic enables it.'),
      ]),
      ('team', 'Workspaces for your team', [
        ('roles', None),
      ]),
      COMMON_SECURITY,
    ],
  },
  {
    'slug': 'medicabria-for-hospitals',
    'audience': 'Hospitals',
    'icon': 'hospital',
    'icons_bg': ['hospital', 'ambulance', 'bed-double', 'activity', 'stethoscope', 'flask-conical'],
    'kicker': 'Medicabria for hospitals',
    'title': 'Medicabria for Hospitals: the whole hospital on one secure platform, from emergency to discharge',
    'og_title': 'Medicabria for Hospitals',
    'og_sub': 'Emergency · wards · theatre · diagnostics · pharmacy · finance',
    'dek': 'Built for district and referral hospital directors: emergency department board, triage, consultations, wards and eMAR, operating theatre with WHO checklists, laboratory, imaging, pharmacy, procurement and biomedical equipment, billing, OHADA finance and payroll.',
    'description': 'Medicabria for district and referral hospitals: emergency department board, ESI triage and NEWS2, signed consultations, wards and eMAR, discharge summaries, operating theatre with WHO Surgical Safety Checklist, laboratory, imaging, pharmacy, procurement and biomedical equipment, cold chain, billing, insurance, OHADA ledger, payroll, revenue analytics, mobile apps. Cloud, on-premise perpetual licence or custom build.',
    'plan': ('Hospital plan', '50 000 FCFA / month'),
    'roles': [('heart-pulse', 'Triage and emergency nurse'), ('stethoscope', 'Clinician and specialist'), ('bed-double', 'Ward nurse'), ('activity', 'Theatre team'), ('pill', 'Pharmacist'), ('microscope', 'Laboratory scientist'), ('scan-line', 'Radiographer'), ('thermometer-snowflake', 'Cold-chain officer'), ('receipt', 'Cashier'), ('wallet', 'OHADA accountant'), ('users', 'HR and payroll'), ('clipboard-list', 'Medical director / administrator')],
    'sections': [
      ('problem', 'The challenges every hospital director knows', [
        ('ul', [
          ('Emergency patients wait', 'without anyone seeing who has waited too long for their acuity.'),
          ('Results and records do not follow the patient', 'from the emergency department to the ward.'),
          ('Medication errors and stock-outs', 'on the wards and in the pharmacy.'),
          ('Revenue leaks', 'between departments, and reporting is compiled by hand.'),
        ]),
      ]),
      ('acute', 'Emergency, wards and theatre', [
        ('cards', [
          ('ambulance', 'Emergency department board', 'Every ED patient with triage colour, time since arrival, location, clinician and stage; patients waiting beyond the target for their acuity are flagged.'),
          ('heart-pulse', 'Triage and early warning', 'ESI 1–5 acuity queues and NEWS2 early-warning scoring.'),
          ('bed-double', 'Wards and eMAR', 'Admissions, bed management, bedside medication records with due and overdue doses, nursing notes, shift handover, and a discharge summary on every discharge.'),
          ('activity', 'Operating theatre', 'Theatre lists by room with WHO Surgical Safety Checklist phases (sign in, time out, sign out), flagging any case that moves on with a phase unrecorded.'),
          ('stethoscope', 'Consultation', 'Signed consultation notes driving orders, prescriptions and follow-up.'),
          ('calendar-clock', 'Alerts and emergency codes', 'Critical results escalated until acknowledged; facility-wide emergency codes.'),
        ]),
      ]),
      ('diagnostics', 'Diagnostics and pharmacy', [
        ('cards', [
          ('flask-conical', 'Laboratory', 'Orders, bench worklists, validated results and critical-value escalation.'),
          ('scan-line', 'Imaging', 'Requests, radiographer worklist and reports.'),
          ('pill', 'Pharmacy', 'Second-person verification with safety alerts, FEFO dispensing, stock and expiry control.'),
          ('thermometer-snowflake', 'Cold chain', 'Refrigerator logs with +2 to +8 °C excursion alerts.'),
        ]),
      ]),
      ('operations', 'Finance, people and assets', [
        ('cards', [
          ('receipt', 'Billing and insurance', 'Automatic billing from tariffs, insurance conventions, guarantees and co-payments.'),
          ('wallet', 'OHADA ledger and revenue analytics', 'OHADA-aligned general ledger; billed versus collected, outstanding by age, revenue by service and payer.'),
          ('users', 'HR and payroll', 'Staff, shifts and payroll with CNPS and DIPE, maker-checker approved.'),
          ('clipboard-list', 'Procurement and biomedical equipment', 'Purchase requests to goods received; equipment register with maintenance, calibration and breakdown tickets.'),
        ]),
      ]),
      ('mobile', 'Doctor and nurse mobile apps', [
        ('p', 'Ward rounds, critical-result alerts, triage vitals, barcode medication administration, shift handover, emergency codes and secure team messaging on iOS and Android, connected to the cloud or to the hospital’s own server over Wi-Fi.'),
      ]),
      ('team', 'Workspaces for every department', [
        ('roles', None),
      ]),
      ('deploy', 'Cloud, on-premise or owned outright', [
        ('ul', [
          ('Cloud SaaS:', 'no capital outlay, managed servers and backups, 90-day free trial.'),
          ('On-premise perpetual licence:', 'runs on certified HPE ProLiant Gen11 servers in your server room, with no internet dependency for daily care; Tier 2 for 60–300+ beds with high availability.'),
          ('Custom build with source code and IP transfer:', 'from 30 000 000 FCFA for a single hospital; multi-site networks from 55 000 000 FCFA.'),
        ]),
      ]),
      COMMON_SECURITY,
    ],
  },
]

# ---------------------------------------------------------------------------------------------------------------------
ICONS = (ROOT / 'scripts' / 'news' / 'icons.svg').read_text(encoding='utf-8')
e = html.escape


def icon(name, cls='ic'):
    return f'<svg class="{cls}"><use href="#i-{name}"/></svg>'


def block(b, post):
    kind = b[0]
    if kind == 'p':
        return f'<p>{e(b[1])}</p>'
    if kind == 'note':
        return f'<p class="note">{e(b[1])}</p>'
    if kind == 'ul':
        return '<ul class="ticks">' + ''.join(f'<li><b>{e(k)}</b> {e(v)}</li>' for k, v in b[1]) + '</ul>'
    if kind == 'cards':
        return '<div class="grid2">' + ''.join(f'<div class="card">{icon(i)}<b>{e(t)}</b>{e(x)}</div>' for i, t, x in b[1]) + '</div>'
    if kind == 'steps':
        return '<ol class="steps">' + ''.join(f'<li><b>{e(k)}</b> {e(v)}</li>' for k, v in b[1]) + '</ol>'
    if kind == 'faq':
        return '<div class="faq">' + ''.join(f'<details open><summary>{e(qq)}</summary><p>{e(a)}</p></details>' for qq, a in b[1]) + '</div>'
    if kind == 'roles':
        return '<div class="roles">' + ''.join(f'<div>{icon(i)}{e(n)}</div>' for i, n in post['roles']) + '</div>'
    raise ValueError(kind)


def share(url, title):
    u = e(url)
    q = url.replace(':', '%3A').replace('/', '%2F')
    t = title.replace(' ', '%20')
    return f'''<div class="share no-print" aria-label="Share">
    <span>Share</span>
    <a class="li" target="_blank" rel="noopener" href="https://www.linkedin.com/sharing/share-offsite/?url={q}">LinkedIn</a>
    <a class="fb" target="_blank" rel="noopener" href="https://www.facebook.com/sharer/sharer.php?u={q}">Facebook</a>
    <a class="wa" target="_blank" rel="noopener" href="https://wa.me/?text={t}%20{q}">WhatsApp</a>
    <a class="x" target="_blank" rel="noopener" href="https://twitter.com/intent/tweet?url={q}&amp;text={t}">X</a>
    <button type="button" data-copy="{u}">Copy link</button>
    <a href="{{pdf}}" download>Download PDF</a>
    <button type="button" data-print>Print</button>
  </div>'''


SINGULAR = {'Pharmacies': 'pharmacy', 'Laboratories': 'laboratory', 'Clinics': 'clinic', 'Hospitals': 'hospital'}


def page(post):
    slug = post['slug']
    one = SINGULAR[post['audience']]
    url = f'https://medicabria.com/news/{slug}'
    pdf = f'/news/{slug}.pdf'
    og = f'https://medicabria.com/news/img/{slug}-og.jpg'
    extra = EXTRA.get(slug, [])
    faq = [x for x in extra if x[0] == 'faq']
    base = [x for x in post['sections'] if x[0] != 'security']
    sec = [x for x in post['sections'] if x[0] == 'security']
    sections = base[:1] + [x for x in extra if x[0] == 'day'] + base[1:] + [x for x in extra if x[0] in ('owner', 'mobile') and not any(b[0] == x[0] for b in base)] + sec + [
        ('plans', 'How to get started', [
            ('ul', [
                (f'{post["plan"][0]}:', f'{post["plan"][1]} on the managed cloud, unlimited staff accounts, encrypted backups included. 90-day free trial, and two months free with annual billing. Current prices at medicabria.com/pricing.'),
                ('On-premise perpetual licence:', 'install Medicabria on your own server, with no monthly rent and no internet dependency for daily work.'),
                ('Custom build with source code and IP transfer:', 'for groups and networks that want to own a branded platform outright.'),
            ]),
        ]),
    ] + faq
    toc = ''.join(f'<li><a href="#{sid}">{e(t)}</a></li>' for sid, t, _ in sections)
    body = ''
    for n, (sid, t, blocks) in enumerate(sections, 1):
        body += f'<section id="{sid}"><h2><span class="num">{n}</span>{e(t)}</h2>' + ''.join(block(b, post) for b in blocks) + '</section>\n'
    sh = share(url, post['og_title']).replace('{pdf}', pdf)
    ld = json.dumps({'@context': 'https://schema.org', '@type': 'Article', 'headline': post['title'], 'image': [og],
                     'datePublished': '2026-11-26T16:00:00Z', 'author': {'@type': 'Organization', 'name': 'Opes Health Systems'},
                     'publisher': {'@type': 'Organization', 'name': 'Opes Health Systems', 'logo': {'@type': 'ImageObject', 'url': 'https://medicabria.com/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp'}},
                     'mainEntityOfPage': url, 'audience': {'@type': 'BusinessAudience', 'name': post['audience']}})
    bg_icons = ''.join(icon(i, 'bgic') for i in post['icons_bg'])
    return f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{e(post['title'])} | Medicabria</title>
<meta name="description" content="{e(post['description'])}">
<link rel="canonical" href="{url}">
<meta property="og:type" content="article">
<meta property="og:site_name" content="Medicabria">
<meta property="og:title" content="{e(post['title'])}">
<meta property="og:description" content="{e(post['dek'])}">
<meta property="og:url" content="{url}">
<meta property="og:image" content="{og}">
<meta property="og:image:secure_url" content="{og}">
<meta property="og:image:type" content="image/jpeg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="{e(post['og_title'])}: {e(post['og_sub'])}">
<meta property="og:locale" content="en_GB">
<meta property="article:published_time" content="2026-11-26T16:00:00Z">
<meta property="article:author" content="Opes Health Systems">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:title" content="{e(post['title'])}">
<meta name="twitter:description" content="{e(post['dek'])}">
<meta name="twitter:image" content="{og}">
<link rel="icon" type="image/svg+xml" href="/favicon.svg">
<link rel="stylesheet" href="/news/news.css?v=2">
<link rel="stylesheet" href="/news/whitepaper.css?v=4">
<link rel="stylesheet" href="/news/whitepaper-print.css?v=5">
<style media="print">@page {{ @top-left {{ content: "Medicabria IHIS · {e(post['og_title'])}"; }} }}</style>
<script type="application/ld+json">{ld}</script>
</head>
<body class="wp">
<div class="print-watermark" aria-hidden="true"><img src="/news/img/emblem-navy.webp" alt=""></div>
<svg width="0" height="0" style="position:absolute" aria-hidden="true">
{ICONS}
</svg>
<header class="top no-print"><div class="in">
  <a href="/" aria-label="Medicabria home"><img class="brand" src="/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp" alt="Medicabria IHIS"></a>
  <nav><a href="/features">Features</a><a href="/pricing">Pricing</a><a href="/news">News</a><a class="cta" href="/login">Sign in</a></nav>
</div></header>

<section class="cover audience">
  <div class="cover-bg no-print" aria-hidden="true">{bg_icons}</div>
  <div class="cover-in">
    <div class="cover-brand">
      <img class="cover-logo" src="/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp" alt="Medicabria IHIS">
      <div class="aud-badge">{icon(post['icon'], 'ic aud')}<span>For {e(post['audience'].lower())}</span></div>
    </div>
    <div class="kicker">{e(post['kicker'])}</div>
    <h1>{e(post['title'])}</h1>
    <p class="dek">{e(post['dek'])}</p>
    <p class="cover-contact"><b>Contact:</b> <a href="mailto:{EMAIL}">{EMAIL}</a> · <a href="{WA}">WhatsApp {PHONE}</a> · <a href="https://medicabria.com">medicabria.com</a></p>
    <dl class="docmeta">
      <div><dt>Publisher</dt><dd>Opes Health Systems</dd></div>
      <div><dt>Published</dt><dd>26 November 2026</dd></div>
      <div><dt>For</dt><dd>{e(one.capitalize())} owners and managers</dd></div>
      <div><dt>Price</dt><dd>{e(post['plan'][1])} · 90-day free trial</dd></div>
    </dl>
    <div class="cover-actions no-print">
      <a class="btn" href="{pdf}" download>{icon('file-text')}Download PDF</a>
      <a class="btn ghost" href="{WA}?text={('Hello Medicabria, I run a ' + one + ' and would like a demo.').replace(' ', '%20')}" target="_blank" rel="noopener">WhatsApp us</a>
      <a class="btn ghost" href="/signup">Start 90-day trial</a>
    </div>
  </div>
</section>

<div class="wp-body">
<aside class="toc" aria-label="Contents"><h2>Contents</h2><ol>{toc}</ol></aside>
<main class="paper">
  {sh}
  {body}
  <section id="contact">
    <div class="contact-card">
      <h3>Talk to us</h3>
      <p><b>Email:</b> <a href="mailto:{EMAIL}">{EMAIL}</a><br><b>Phone and WhatsApp:</b> <a href="{WA}">{PHONE}</a><br><b>Web:</b> <a href="https://medicabria.com">medicabria.com</a></p>
    </div>
    <p class="note">Read the full <a href="/news/medicabria-launch">Medicabria IHIS White Paper</a> for every capability, interoperability and licensing model.</p>
  </section>
  <section id="feedback" class="no-print">
    <h2>{icon('message-square')}Ratings and comments</h2>
    <div class="rating-box">
      <div class="rating-summary"><span class="avg" data-avg>–</span><span class="stars-static" data-stars-static aria-hidden="true">☆☆☆☆☆</span><span class="count" data-count>No ratings yet</span></div>
      <div class="rate" role="group" aria-label="Rate this article"><span>Rate this article:</span>
        <button type="button" data-star="1" aria-label="1 star">★</button><button type="button" data-star="2" aria-label="2 stars">★</button><button type="button" data-star="3" aria-label="3 stars">★</button><button type="button" data-star="4" aria-label="4 stars">★</button><button type="button" data-star="5" aria-label="5 stars">★</button>
        <span class="msg" data-rate-msg role="status"></span></div>
    </div>
    <form class="comment-form" data-comment-form novalidate>
      <h3>Leave a comment</h3>
      <div class="row"><label>Name<input name="name" required maxlength="80" autocomplete="name"></label><label>Email (optional, never published)<input name="email" type="email" maxlength="200" autocomplete="email"></label></div>
      <label class="hp" aria-hidden="true">Website<input name="website" tabindex="-1" autocomplete="off"></label>
      <label>Comment<textarea name="body" required minlength="2" maxlength="2000" rows="5"></textarea></label>
      <button type="submit" class="btn">Post comment</button>
      <p class="msg" data-comment-msg role="status">Comments are reviewed before they appear.</p>
    </form>
    <div class="comments" data-comments><p class="muted">No comments yet. Be the first.</p></div>
  </section>
  {sh}
</main>
</div>
<footer class="site-foot"><div class="in">
  <div class="foot-brand"><img class="brand" src="/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp" alt="Medicabria IHIS"><img class="foot-seal" src="/news/img/emblem-navy.webp" alt="Medicabria IHIS emblem"></div>
  <span>© 2026 Medicabria · Developed by Opes Health Systems<br><a href="mailto:{EMAIL}">{EMAIL}</a> · <a href="{WA}">WhatsApp {PHONE}</a> · medicabria.com</span>
  <span class="no-print"><a href="/terms">Terms</a> · <a href="/privacy">Privacy</a> · <a href="/contact">Contact</a></span>
</div></footer>
<script src="/news/article.js?v=1" data-slug="{slug}"></script>
</body>
</html>
'''


def og_card(post):
    bg = ''.join(f'<svg class="b"><use href="#i-{i}"/></svg>' for i in post['icons_bg'])
    return f'''<!doctype html><html><head><meta charset="utf-8"><style>
*{{margin:0;box-sizing:border-box}}body{{width:1200px;height:630px;overflow:hidden;font-family:"Segoe UI",Inter,Arial,sans-serif;
background:linear-gradient(115deg,#0B2545 0%,#10345F 55%,#006955 100%);color:#fff;position:relative}}
.bg{{position:absolute;right:-30px;top:-10px;width:620px;display:grid;grid-template-columns:repeat(3,1fr);gap:26px;padding:40px;opacity:.16}}
.b{{width:170px;height:170px;stroke:#fff;fill:none;stroke-width:1.3;stroke-linecap:round;stroke-linejoin:round}}
.hero{{position:absolute;right:120px;top:155px;width:300px;height:300px;border-radius:50%;background:rgba(255,255,255,.12);border:3px solid rgba(94,234,212,.7);display:flex;align-items:center;justify-content:center}}
.hero svg{{width:170px;height:170px;stroke:#5EEAD4;fill:none;stroke-width:1.6;stroke-linecap:round;stroke-linejoin:round}}
.logo{{position:absolute;left:70px;top:60px;background:#fff;border-radius:18px;padding:16px 26px}}.logo img{{height:76px;display:block}}
.k{{position:absolute;left:70px;top:222px;color:#5EEAD4;font-weight:700;font-size:26px;letter-spacing:2px;text-transform:uppercase}}
h1{{position:absolute;left:70px;top:262px;font-size:64px;line-height:1.05;font-weight:800;width:640px}}
.s{{position:absolute;left:70px;top:418px;font-size:27px;color:#E2F0F6;width:640px;line-height:1.35}}
.pill{{position:absolute;left:70px;bottom:52px;background:#008A6E;border-radius:30px;padding:12px 26px;font-size:26px;font-weight:700}}
.c{{position:absolute;right:70px;bottom:58px;font-size:22px;color:#BACDDC}}
</style></head><body>
<svg width="0" height="0" style="position:absolute">{ICONS}</svg>
<div class="bg">{bg}</div>
<div class="hero"><svg><use href="#i-{post['icon']}"/></svg></div>
<div class="logo"><img src="file:///{(ROOT / 'public/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp').as_posix()}"></div>
<div class="k">{e(post['kicker'])}</div>
<h1>{e(post['og_title'])}</h1>
<div class="s">{e(post['og_sub'])}</div>
<div class="pill">medicabria.com · {e(post['plan'][1].split(' /')[0])}/mo</div>
<div class="c">WhatsApp {PHONE}</div>
</body></html>'''


if __name__ == '__main__':
    OG_DIR.mkdir(exist_ok=True)
    for post in POSTS:
        d = NEWS / post['slug']
        d.mkdir(parents=True, exist_ok=True)
        (d / 'index.html').write_text(inject_trial(page(post), 'en'), encoding='utf-8')
        (OG_DIR / f'{post["slug"]}.html').write_text(og_card(post), encoding='utf-8')
        words = len(re.sub(r'<[^>]+>', ' ', page(post).split('<main', 1)[1].split('id="feedback"')[0]).split())
        print(post['slug'], 'words', words)
