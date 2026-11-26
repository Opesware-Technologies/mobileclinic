"""SEO content library: 20 bilingual articles and 6 CEMAC country landing pages as static pages, plus the /news indexes.

Source (owner-provided, read-only): medicabria_master_seo_content_bundle_bilingual.json (path in SOURCE or argv[1]).
Accuracy edits are applied from scripts/news/seo_overrides.py (the source JSON is never edited) and listed in
docs/content/SEO_CONTENT_REVIEW.md, which this script regenerates.

Outputs
  public/news/<slug_en>/index.html                 English article
  public/fr/actualites/<slug_fr>/index.html        French article
  public/markets/<slug_en>/index.html              English country page
  public/fr/marches/<slug_fr>/index.html           French country page
  public/news/index.html, public/fr/actualites/index.html   indexes with a filter sidebar
  public/sitemap.xml, public/llms.txt              (library sections replaced between markers)
  scripts/news/og/seo/*.html                       OG cards; `--og` renders them with headless Edge to public/news/img/*.jpg
  scripts/news/seo_slugs.json                      slug map

Usage: python scripts/news/seo_library.py [--og] [--source PATH]
Articles and country pages have no PDF (owner decision); the white paper and the four audience posts keep theirs.
"""
import argparse
import sys as _sys
_sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parent))
from trial_cta import inject as inject_trial
import html
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.parse
from html.parser import HTMLParser

import markdown

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from seo_overrides import OVERRIDES  # noqa: E402

ROOT = HERE.parents[1]
PUB = ROOT / 'public'
IMG = PUB / 'news' / 'img'
OG_DIR = HERE / 'og' / 'seo'
SOURCE = pathlib.Path(r'E:\medicabria\upgrade\medicabria_master_seo_content_bundle_bilingual.json')
SITE = 'https://medicabria.com'
EMAIL = 'medicabria@opeshealthsystems.com'
PHONE = '+237 670 416 238'
WA = 'https://wa.me/237670416238'
LOGO = '/assets/aistudio/Medicabria_Transparent_Healthcare_Logo_d3671e32.webp'
DATE_ISO = '2026-11-26T16:00:00Z'
DATE = {'en': '26 November 2026', 'fr': '26 novembre 2026'}
EDGE = r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
LUCIDE = ROOT / 'node_modules' / 'lucide-react' / 'dist' / 'esm' / 'icons'
e = html.escape

# ----------------------------------------------------------------------------------------------------------------------
# Labels
# ----------------------------------------------------------------------------------------------------------------------
L = {
    'en': dict(features='Features', pricing='Pricing', news='News', signin='Sign in', share='Share', copy='Copy link',
               print='Print', contents='Contents', contact_h='Talk to us', email='Email', phone='Phone and WhatsApp',
               web='Web', publisher='Publisher', published='Published', read='Reading time', category='Topic',
               language='Language', other_lang='Lire en français', other_lang_short='FR', lang_name='English',
               wa_btn='WhatsApp us', trial='Start 90-day trial', contact='Contact', terms='Terms', privacy='Privacy',
               ratings='Ratings and comments', rate='Rate this article:', leave='Leave a comment', name='Name',
               email_opt='Email (optional, never published)', comment='Comment', post='Post comment',
               reviewed='Comments are reviewed before they appear.', none_yet='No comments yet. Be the first.',
               no_ratings='No ratings yet', website='Website', related='Related reading',
               wp_note='Read the full <a href="/news/medicabria-launch">Medicabria IHIS White Paper</a> for every capability, interoperability and licensing model.',
               developed='Developed by Opes Health Systems', min='min read', home='Medicabria home',
               market_kicker='Medicabria in {c}', why='Why Medicabria in {c}', payers='Payers, regulators and market context',
               payers_note='Named as market context only. Unless stated otherwise, Medicabria has no partnership with, endorsement from or live integration with these organisations; payer conventions and co-payments are configured per facility, and electronic payer connections or mobile money are integration projects in the multi-site and custom editions.',
               cities='Built for facilities in', plans='Plans and prices (FCFA)', plan='Plan', price='Per month',
               plans_note='Cloud SaaS with unlimited staff accounts, a 90-day free trial and two months free with annual billing. Current prices at medicabria.com/pricing.',
               adopt='Three ways to adopt', currency='Currency', countries='Country pages', allmarkets='All CEMAC markets',
               demo_msg='Hello Medicabria, I would like a demo.', other_markets='Other CEMAC markets'),
    'fr': dict(features='Fonctionnalités', pricing='Tarifs', news='Actualités', signin='Connexion', share='Partager',
               copy='Copier le lien', print='Imprimer', contents='Sommaire', contact_h='Contactez-nous', email='E-mail',
               phone='Téléphone et WhatsApp', web='Web', publisher='Éditeur', published='Publié le', read='Temps de lecture',
               category='Thème', language='Langue', other_lang='Read in English', other_lang_short='EN',
               lang_name='Français', wa_btn='Écrivez-nous sur WhatsApp', trial='Essai gratuit de 90 jours',
               contact='Contact', terms='Conditions', privacy='Confidentialité', ratings='Notes et commentaires',
               rate='Notez cet article :', leave='Laisser un commentaire', name='Nom',
               email_opt='E-mail (facultatif, jamais publié)', comment='Commentaire', post='Publier le commentaire',
               reviewed='Les commentaires sont relus avant publication.', none_yet='Aucun commentaire pour le moment. Soyez le premier.',
               no_ratings='Aucune note pour le moment', website='Site web', related='À lire aussi',
               wp_note='Lisez le <a href="/news/medicabria-launch">livre blanc Medicabria IHIS</a> (en anglais) pour l’ensemble des fonctionnalités, de l’interopérabilité et des modèles de licence.',
               developed='Développé par Opes Health Systems', min='min de lecture', home='Accueil Medicabria',
               market_kicker='Medicabria au {c}', why='Pourquoi Medicabria au {c}', payers='Payeurs, régulateurs et contexte du marché',
               payers_note='Cités à titre de contexte du marché uniquement. Sauf mention contraire, Medicabria n’a ni partenariat, ni agrément, ni intégration active avec ces organismes ; les conventions et tickets modérateurs sont paramétrés par établissement, et les connexions électroniques aux payeurs ou au Mobile Money sont des projets d’intégration des éditions multi-sites et sur mesure.',
               cities='Conçu pour les établissements de', plans='Formules et tarifs (FCFA)', plan='Formule', price='Par mois',
               plans_note='SaaS cloud avec comptes utilisateurs illimités, essai gratuit de 90 jours et deux mois offerts en facturation annuelle. Tarifs en vigueur sur medicabria.com/pricing.',
               adopt='Trois façons d’adopter Medicabria', currency='Devise', countries='Pages pays', allmarkets='Tous les marchés CEMAC',
               demo_msg='Bonjour Medicabria, je souhaite une démonstration.', other_markets='Autres marchés CEMAC'),
}
PLANS = {'en': [('Health centre', '5 000'), ('Pharmacy', '7 500'), ('Laboratory', '10 000'), ('Imaging centre', '15 000'), ('Clinic', '20 000'), ('Hospital', '50 000')],
         'fr': [('Centre de santé', '5 000'), ('Pharmacie', '7 500'), ('Laboratoire', '10 000'), ('Centre d’imagerie', '15 000'), ('Clinique', '20 000'), ('Hôpital', '50 000')]}
ADOPT = {
    'en': [('Cloud SaaS:', 'no capital outlay, managed servers and encrypted backups, 90-day free trial.'),
           ('On-premise perpetual licence:', 'runs on certified HPE ProLiant Gen11 servers in your own server room, with no internet dependency for daily care.'),
           ('Custom build with source code and IP transfer:', 'from 30 000 000 FCFA for a single hospital; multi-site networks from 55 000 000 FCFA.')],
    'fr': [('SaaS cloud :', 'aucun investissement initial, serveurs gérés et sauvegardes chiffrées, essai gratuit de 90 jours.'),
           ('Licence perpétuelle sur site :', 'fonctionne sur des serveurs certifiés HPE ProLiant Gen11 dans votre salle serveur, sans dépendance internet pour les soins quotidiens.'),
           ('Développement sur mesure avec code source et transfert de propriété intellectuelle :', 'à partir de 30 000 000 FCFA pour un hôpital ; réseaux multi-sites à partir de 55 000 000 FCFA.')],
}
COUNTRY_FR = {'Cameroon': 'Cameroun', 'Gabon': 'Gabon', 'Republic of Congo': 'Congo', 'Chad': 'Tchad',
              'Central African Republic': 'Centrafrique', 'Equatorial Guinea': 'Guinée équatoriale'}
COUNTRY_FR_IN = {'Cameroon': 'au Cameroun', 'Gabon': 'au Gabon', 'Republic of Congo': 'au Congo', 'Chad': 'au Tchad',
                 'Central African Republic': 'en Centrafrique', 'Equatorial Guinea': 'en Guinée équatoriale'}
COUNTRY_EN_IN = {'Cameroon': 'Cameroon', 'Gabon': 'Gabon', 'Republic of Congo': 'the Republic of Congo', 'Chad': 'Chad',
                 'Central African Republic': 'the Central African Republic', 'Equatorial Guinea': 'Equatorial Guinea'}
COUNTRY_KEY = {'Cameroon': 'cameroon', 'Gabon': 'gabon', 'Republic of Congo': 'congo', 'Chad': 'chad',
               'Central African Republic': 'car', 'Equatorial Guinea': 'equatorial-guinea'}
COUNTRY_MATCH = {'cameroon': r'Cameroon|Cameroun|Douala|Yaound', 'gabon': r'Gabon|Libreville', 'congo': r'Congo|Brazzaville|Pointe-Noire',
                 'chad': r'Chad|Tchad|N\'Djamena', 'car': r'Central African|Centrafri|Bangui', 'equatorial-guinea': r'Equatorial Guinea|Guinée Équatoriale|Malabo'}

# Per-article presentation: icon, background icons, short OG topic (EN, FR), audience facets, FR category
ART = {
    'med-001': ('hospital', ['hospital', 'building-2', 'globe', 'stethoscope', 'clipboard-list', 'shield-check'], ('Buyer’s guide 2026', 'Guide d’achat 2026'), 'hospitals clinics networks', 'Systèmes de gestion hospitalière et stratégie régionale'),
    'med-002': ('smartphone', ['smartphone', 'stethoscope', 'heart-pulse', 'network', 'message-square', 'bed-double'], ('Doctor mobile app', 'Application mobile médecin'), 'hospitals clinics', 'Soins connectés et mobilité médicale'),
    'med-003': ('network', ['network', 'globe', 'database', 'file-text', 'shield-check', 'server'], ('Interoperability', 'Interopérabilité'), 'hospitals clinics networks', 'Interopérabilité et normes nationales'),
    'med-004': ('trending-up', ['trending-up', 'wallet', 'receipt', 'banknote', 'pill', 'clipboard-list'], ('Revenue leakage', 'Fuites de recettes'), 'hospitals clinics', 'Finance hospitalière et cycle de revenus'),
    'med-005': ('chart-column', ['chart-column', 'database', 'lock', 'server', 'shield-check', 'globe'], ('Data sovereignty', 'Souveraineté des données'), 'hospitals networks', 'Souveraineté des données de santé et pilotage'),
    'med-006': ('graduation-cap', ['graduation-cap', 'users', 'clipboard-list', 'smartphone', 'award', 'calendar-clock'], ('Change management', 'Conduite du changement'), 'hospitals clinics health-centres', 'Déploiement, formation et conduite du changement'),
    'med-007': ('siren', ['siren', 'ambulance', 'bed-double', 'heart-pulse', 'route', 'network'], ('Emergency referrals', 'Transferts d’urgence'), 'hospitals health-centres networks', 'Renforcement du système de santé et coordination des urgences'),
    'med-008': ('badge-check', ['badge-check', 'receipt', 'shield-check', 'file-text', 'wallet', 'users'], ('CSU claims', 'Remboursements CSU'), 'hospitals clinics health-centres', 'Couverture santé universelle (CSU) et cycle de revenus'),
    'med-009': ('flask-conical', ['flask-conical', 'microscope', 'activity', 'scan-line', 'file-text', 'receipt'], ('Laboratory', 'Laboratoire'), 'laboratories hospitals', 'Automatisation du laboratoire et du diagnostic'),
    'med-010': ('pill', ['pill', 'syringe', 'thermometer-snowflake', 'receipt', 'clipboard-list', 'scan-line'], ('Pharmacy', 'Pharmacie'), 'pharmacies hospitals', 'Pharmacie et chaîne d’approvisionnement'),
    'med-011': ('baby', ['baby', 'heart-pulse', 'syringe', 'calendar-clock', 'stethoscope', 'thermometer-snowflake'], ('Maternal & paediatric care', 'Mère et enfant'), 'hospitals clinics health-centres', 'Soins maternels, néonatals et pédiatriques'),
    'med-012': ('building-2', ['building-2', 'network', 'hospital', 'chart-column', 'pill', 'globe'], ('Multi-site networks', 'Réseaux multi-sites'), 'networks hospitals', 'Groupes hospitaliers multi-sites et réseaux de santé'),
    'med-013': ('scissors', ['scissors', 'activity', 'bed-double', 'heart-pulse', 'clipboard-list', 'syringe'], ('Operating theatre', 'Bloc opératoire'), 'hospitals', 'Bloc opératoire, anesthésie et hospitalisation'),
    'med-014': ('scan-line', ['scan-line', 'bone', 'file-text', 'stethoscope', 'calendar-clock', 'receipt'], ('Radiology & imaging', 'Radiologie et imagerie'), 'imaging hospitals', 'Radiologie et imagerie médicale (RIS / PACS)'),
    'med-015': ('heart-handshake', ['heart-handshake', 'calendar-clock', 'smartphone', 'message-circle', 'file-text', 'smile'], ('Patient experience', 'Expérience patient'), 'clinics hospitals', 'Expérience patient et engagement numérique'),
    'med-016': ('wrench', ['wrench', 'activity', 'clipboard-list', 'calendar-clock', 'scan-line', 'thermometer-snowflake'], ('Biomedical maintenance', 'Maintenance biomédicale'), 'hospitals', 'Gestion des équipements biomédicaux et maintenance'),
    'med-017': ('banknote', ['banknote', 'users-round', 'calendar-clock', 'wallet', 'clipboard-list', 'stethoscope'], ('HR & payroll', 'RH et paie'), 'hospitals clinics', 'Ressources humaines, plannings de garde et honoraires'),
    'med-018': ('shield-alert', ['shield-alert', 'lock', 'key-round', 'server', 'database', 'shield-check'], ('Cybersecurity', 'Cybersécurité'), 'hospitals clinics laboratories pharmacies', 'Cybersécurité, secret médical et continuité d’activité'),
    'med-019': ('video', ['video', 'globe', 'smartphone', 'message-circle', 'stethoscope', 'heart-pulse'], ('Telemedicine', 'Télémédecine'), 'clinics hospitals', 'Télémédecine, diaspora et soins transfrontaliers'),
    'med-020': ('calculator', ['calculator', 'landmark', 'receipt', 'scale', 'wallet', 'file-text'], ('OHADA accounting', 'Comptabilité OHADA'), 'hospitals clinics pharmacies laboratories', 'Comptabilité hospitalière OHADA, fiscalité et audits'),
}
AUD = [('hospitals', 'Hospitals', 'Hôpitaux'), ('clinics', 'Clinics', 'Cliniques'), ('health-centres', 'Health centres', 'Centres de santé'),
       ('laboratories', 'Laboratories', 'Laboratoires'), ('imaging', 'Imaging centres', 'Centres d’imagerie'),
       ('pharmacies', 'Pharmacies', 'Pharmacies'), ('networks', 'Networks / programmes', 'Réseaux / programmes')]
TYPES = [('whitepaper', 'White paper', 'Livre blanc'), ('guide', 'Audience guides', 'Guides par établissement'),
         ('article', 'Articles', 'Articles'), ('country', 'Country pages', 'Pages pays')]
COUNTRIES = [('cameroon', 'Cameroon', 'Cameroun'), ('gabon', 'Gabon', 'Gabon'), ('congo', 'Republic of Congo', 'Congo'),
             ('chad', 'Chad', 'Tchad'), ('car', 'Central African Republic', 'Centrafrique'), ('equatorial-guinea', 'Equatorial Guinea', 'Guinée équatoriale')]
READ = [('lt5', 'Under 5 min', 'Moins de 5 min'), ('5to10', '5–10 min', '5 à 10 min'), ('gt10', 'Over 10 min', 'Plus de 10 min')]
BAD_KEYWORD = re.compile(r'2026-2030|2026–2030|accredit|accrédit|#1|OPES Maintenance', re.I)


def slugify(s):
    s = s.strip().strip('/').lower()
    s = re.sub(r'[^a-z0-9-]+', '-', s)
    return re.sub(r'-{2,}', '-', s).strip('-')


# ----------------------------------------------------------------------------------------------------------------------
# Icons: scripts/news/icons.svg plus Lucide symbols (ISC licence) converted from lucide-react's ESM icon nodes
# ----------------------------------------------------------------------------------------------------------------------
EXTRA_ICONS = ['siren', 'wrench', 'video', 'calculator', 'shield-alert', 'map-pin', 'smile', 'heart-handshake', 'landmark',
               'graduation-cap', 'trending-up', 'chart-column', 'route', 'message-circle', 'badge-check', 'banknote',
               'users-round', 'scissors', 'bone', 'search', 'filter', 'x', 'languages', 'flag']
ICON_FILE = HERE / 'icons.svg'


def ensure_icons():
    text = ICON_FILE.read_text(encoding='utf-8')
    missing = [n for n in EXTRA_ICONS if f'id="i-{n}"' not in text]
    if not missing:
        return text
    if not LUCIDE.exists():
        alt = pathlib.Path(r'E:\medicabria\mobileclinic-fresh\node_modules\lucide-react\dist\esm\icons')
        src_dir = alt if alt.exists() else None
    else:
        src_dir = LUCIDE
    if src_dir is None:
        raise SystemExit(f'Lucide icons missing ({missing}); install node_modules')
    add = []
    for n in missing:
        js = (src_dir / f'{n}.js').read_text(encoding='utf-8')
        alias = re.search(r"export \{ default \} from '\./([\w-]+)\.js'", js)
        if alias:  # renamed icons re-export their new name (e.g. filter -> funnel)
            js = (src_dir / f'{alias.group(1)}.js').read_text(encoding='utf-8')
        node = js.split('const __iconNode = ', 1)[1].split('];\nconst', 1)[0]
        parts = []
        for tag, attrs in re.findall(r'\[\s*"(\w+)",\s*\{([^}]*)\}\s*\]', node):
            kv = [(k, v) for k, v in re.findall(r'(\w+): "([^"]*)"', attrs) if k != 'key']
            parts.append(f'<{tag} ' + ' '.join(f'{k}="{v}"' for k, v in kv) + '/>')
        add.append(f'<symbol id="i-{n}" viewBox="0 0 24 24">{"".join(parts)}</symbol>')
    if '<!-- Lucide' not in text:
        text = text.rstrip('\n') + '\n<!-- Lucide icons (https://lucide.dev), ISC licence -->\n'
    text = text.rstrip('\n') + '\n' + '\n'.join(add) + '\n'
    ICON_FILE.write_text(text, encoding='utf-8')
    return text


def icon(name, cls='ic'):
    return f'<svg class="{cls}" aria-hidden="true"><use href="#i-{name}"/></svg>'


# ----------------------------------------------------------------------------------------------------------------------
# Overrides
# ----------------------------------------------------------------------------------------------------------------------
FIELD = {'body': 'body_markdown', 'meta': 'meta_description'}


def apply_overrides(data):
    arts = {a['id']: a for a in data['articles']}
    countries = {'country-' + slugify(c['slug_en']): c for c in data['country_landing_pages']}
    applied = []
    for item, lang, field, old, new, why in OVERRIDES:
        if item in arts:
            obj, key = arts[item][lang], FIELD.get(field, field)
            text = obj[key]
            if text.count(old) != 1:
                raise SystemExit(f'Override not found exactly once: {item} {lang} {field}: {old[:80]!r}')
            obj[key] = text.replace(old, new)
        elif item in countries:
            c = countries[item]
            if field.startswith('payers:'):
                lst, idx = c['payers_and_regulations'], int(field.split(':')[1])
                if old not in lst[idx]:
                    raise SystemExit(f'Override not found: {item} {field}')
                lst[idx] = lst[idx].replace(old, new)
            elif field.startswith('pillar:'):
                _, idx, sub = field.split(':')
                p = c[lang]['value_pillars'][int(idx)]
                if p[sub].count(old) != 1:
                    raise SystemExit(f'Override not found: {item} {lang} {field}: {old[:80]!r}')
                p[sub] = p[sub].replace(old, new)
            else:
                key = FIELD.get(field, field)
                if c[lang][key].count(old) != 1:
                    raise SystemExit(f'Override not found: {item} {lang} {field}: {old[:80]!r}')
                c[lang][key] = c[lang][key].replace(old, new)
        else:
            raise SystemExit(f'Unknown override item {item}')
        applied.append((item, lang, field, old, new, why))
    return applied


# ----------------------------------------------------------------------------------------------------------------------
# Markdown -> safe HTML
# ----------------------------------------------------------------------------------------------------------------------
ALLOWED = {'h2', 'h3', 'h4', 'p', 'ul', 'ol', 'li', 'strong', 'em', 'b', 'i', 'a', 'table', 'thead', 'tbody', 'tr', 'th',
           'td', 'blockquote', 'hr', 'code', 'br', 'sup', 'sub'}
VOID = {'hr', 'br'}


def safe_href(h):
    h = (h or '').strip()
    if re.match(r'^(https?://|mailto:)', h, re.I) or (h.startswith('/') and not h.startswith('//')) or h.startswith('#'):
        return h
    return None


class Sanitizer(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.out = []
        self.stack = []

    def handle_starttag(self, tag, attrs):
        if tag not in ALLOWED:
            return
        a = ''
        if tag == 'a':
            href = safe_href(dict(attrs).get('href'))
            if href is None:
                self.stack.append('a-skip')
                return
            ext = href.startswith('http') and not href.startswith(SITE)
            a = f' href="{e(href)}"' + (' rel="noopener" target="_blank"' if ext else '')
        if tag in ('th', 'td'):
            al = dict(attrs).get('align') or ''
            m = re.search(r'text-align:\s*(left|right|center)', dict(attrs).get('style') or '')
            al = al or (m.group(1) if m else '')
            if al in ('left', 'right', 'center'):
                a = f' class="al-{al}"'
        self.out.append(f'<{tag}{a}>')
        if tag not in VOID:
            self.stack.append(tag)

    def handle_endtag(self, tag):
        if tag == 'a' and self.stack and self.stack[-1] == 'a-skip':
            self.stack.pop()
            return
        if tag in ALLOWED and tag not in VOID and tag in self.stack:
            while self.stack:
                t = self.stack.pop()
                self.out.append(f'</{t}>' if t != 'a-skip' else '')
                if t == tag:
                    break

    def handle_data(self, data):
        self.out.append(e(data, quote=False))


def md_to_html(src):
    # Raw HTML in the source is never passed through: escape angle brackets before conversion, then sanitise.
    src = src.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
    src = re.sub(r'^(\s*)&gt;', r'\1>', src, flags=re.M)  # keep markdown blockquotes
    # The source writes lists and tables straight after a paragraph line (CommonMark style); Python-Markdown needs a
    # blank line first, and four-space indentation for nested list items.
    lines, prev = [], ''
    item = re.compile(r'^\s*([*+-]|\d+[.)])\s+')
    for ln in src.split('\n'):
        m = re.match(r'^( {1,3})([*+-]|\d+[.)])\s', ln)
        if m and prev.strip() and item.match(prev):
            ln = '    ' + ln.lstrip()
        starts_block = item.match(ln) or ln.lstrip().startswith('|')
        prev_block = item.match(prev) or prev.lstrip().startswith('|') or prev.startswith('    ')
        if starts_block and prev.strip() and not prev_block:
            lines.append('')
        lines.append(ln)
        prev = ln
    src = '\n'.join(lines)
    raw = markdown.markdown(src, extensions=['tables', 'sane_lists'], output_format='html')
    s = Sanitizer()
    s.feed(raw)
    s.close()
    out = ''.join(s.out)
    while s.stack:
        t = s.stack.pop()
        if t != 'a-skip':
            out += f'</{t}>'
    return out


def split_sections(body_md):
    """Drop the leading H1 (shown on the cover), shift heading levels so the top level is h2, and cut into sections."""
    lines = body_md.replace('\r\n', '\n').split('\n')
    if lines and re.match(r'^#\s', lines[0]):
        lines = lines[1:]
    levels = [len(m.group(1)) for ln in lines for m in [re.match(r'^(#{1,6})\s', ln)] if m]
    top = min(levels) if levels else 2
    out = []
    for ln in lines:
        m = re.match(r'^(#{1,6})\s+(.*)$', ln)
        if m:
            lvl = min(4, len(m.group(1)) - top + 2)
            out.append('#' * lvl + ' ' + m.group(2))
        else:
            out.append(ln)
    text = '\n'.join(out).strip()
    text = re.sub(r'(?m)^\s*(---|\*\*\*|___)\s*$', '', text)  # section boxes replace horizontal rules
    chunks = re.split(r'(?m)^(?=## )', text)
    sections = []
    for ch in chunks:
        ch = ch.strip()
        if not ch:
            continue
        m = re.match(r'^## (.*)\n?', ch)
        if m:
            sections.append((m.group(1).strip(), ch[m.end():]))
        else:
            sections.append((None, ch))
    return sections


def plain(md_inline):
    t = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', md_inline)
    return re.sub(r'[*_`]', '', t).strip()


def anchor(text, used):
    base = slugify(re.sub(r'[^\w\s-]', ' ', plain(text).lower().encode('ascii', 'ignore').decode())) or 'section'
    base = re.sub(r'^\d+-?', '', base) or 'section'
    a, n = base[:60].strip('-'), 2
    while a in used:
        a = f'{base[:56]}-{n}'
        n += 1
    used.add(a)
    return a


# ----------------------------------------------------------------------------------------------------------------------
# Shared page parts
# ----------------------------------------------------------------------------------------------------------------------
def head(lang, title, desc, url, alt_url, og_img, og_alt, ld, kind='article', print_title=''):
    t = L[lang]
    en_url, fr_url = (url, alt_url) if lang == 'en' else (alt_url, url)
    loc, alt_loc = ('en_GB', 'fr_FR') if lang == 'en' else ('fr_FR', 'en_GB')
    pt = print_title.replace('\\', '').replace('"', '\\"')
    return f'''<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{e(title)}</title>
<meta name="description" content="{e(desc)}">
<link rel="canonical" href="{url}">
<link rel="alternate" hreflang="en" href="{en_url}">
<link rel="alternate" hreflang="fr" href="{fr_url}">
<link rel="alternate" hreflang="x-default" href="{en_url}">
<meta property="og:type" content="{kind}">
<meta property="og:site_name" content="Medicabria">
<meta property="og:title" content="{e(title)}">
<meta property="og:description" content="{e(desc)}">
<meta property="og:url" content="{url}">
<meta property="og:image" content="{og_img}">
<meta property="og:image:secure_url" content="{og_img}">
<meta property="og:image:type" content="image/jpeg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="{e(og_alt)}">
<meta property="og:locale" content="{loc}">
<meta property="og:locale:alternate" content="{alt_loc}">
{'<meta property="article:published_time" content="' + DATE_ISO + '">' + chr(10) + '<meta property="article:author" content="Opes Health Systems">' if kind == 'article' else ''}
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:title" content="{e(title)}">
<meta name="twitter:description" content="{e(desc)}">
<meta name="twitter:image" content="{og_img}">
<meta name="twitter:image:alt" content="{e(og_alt)}">
<link rel="icon" type="image/svg+xml" href="/favicon.svg">
<link rel="stylesheet" href="/news/news.css?v=2">
<link rel="stylesheet" href="/news/whitepaper.css?v=4">
<link rel="stylesheet" href="/news/whitepaper-print.css?v=4">
<link rel="stylesheet" href="/news/library.css?v=1">
<style media="print">@page {{ @top-left {{ content: "{pt}"; }} }}</style>
<script type="application/ld+json">{json.dumps(ld, ensure_ascii=False).replace('</', '<\\/')}</script>
</head>
'''


def topbar(lang, alt_url_path):
    t = L[lang]
    news = '/news' if lang == 'en' else '/fr/actualites'
    return f'''<header class="top no-print"><div class="in">
  <a href="/" aria-label="{t['home']}"><img class="brand" src="{LOGO}" alt="Medicabria IHIS"></a>
  <nav><a href="/features">{t['features']}</a><a href="/pricing">{t['pricing']}</a><a href="{news}">{t['news']}</a><a class="lang" href="{alt_url_path}" hreflang="{'fr' if lang == 'en' else 'en'}" lang="{'fr' if lang == 'en' else 'en'}">{t['other_lang_short']}</a><a class="cta" href="/login">{t['signin']}</a></nav>
</div></header>
'''


def share(lang, url, title):
    t = L[lang]
    q = url.replace(':', '%3A').replace('/', '%2F')
    tt = urllib.parse.quote(title, safe='')
    return f'''<div class="share no-print" aria-label="{t['share']}">
    <span>{t['share']}</span>
    <a class="li" target="_blank" rel="noopener" href="https://www.linkedin.com/sharing/share-offsite/?url={q}">LinkedIn</a>
    <a class="fb" target="_blank" rel="noopener" href="https://www.facebook.com/sharer/sharer.php?u={q}">Facebook</a>
    <a class="wa" target="_blank" rel="noopener" href="https://wa.me/?text={e(tt)}%20{q}">WhatsApp</a>
    <a class="x" target="_blank" rel="noopener" href="https://twitter.com/intent/tweet?url={q}&amp;text={e(tt)}">X</a>
    <button type="button" data-copy="{e(url)}">{t['copy']}</button>
    <button type="button" data-print>{t['print']}</button>
  </div>'''


def contact_block(lang):
    t = L[lang]
    return f'''<section id="contact">
    <div class="contact-card">
      <h3>{t['contact_h']}</h3>
      <p><b>{t['email']} :</b> <a href="mailto:{EMAIL}">{EMAIL}</a><br><b>{t['phone']} :</b> <a href="{WA}">{PHONE}</a><br><b>{t['web']} :</b> <a href="https://medicabria.com">medicabria.com</a></p>
    </div>
    <p class="note">{t['wp_note']}</p>
  </section>'''.replace(' :</b>', ':</b>' if lang == 'en' else '&nbsp;:</b>')


def feedback_block(lang):
    t = L[lang]
    return f'''<section id="feedback" class="no-print">
    <h2>{icon('message-square')}{t['ratings']}</h2>
    <div class="rating-box">
      <div class="rating-summary"><span class="avg" data-avg>–</span><span class="stars-static" data-stars-static aria-hidden="true">☆☆☆☆☆</span><span class="count" data-count>{t['no_ratings']}</span></div>
      <div class="rate" role="group" aria-label="{t['rate']}"><span>{t['rate']}</span>
        <button type="button" data-star="1" aria-label="1">★</button><button type="button" data-star="2" aria-label="2">★</button><button type="button" data-star="3" aria-label="3">★</button><button type="button" data-star="4" aria-label="4">★</button><button type="button" data-star="5" aria-label="5">★</button>
        <span class="msg" data-rate-msg role="status"></span></div>
    </div>
    <form class="comment-form" data-comment-form novalidate>
      <h3>{t['leave']}</h3>
      <div class="row"><label>{t['name']}<input name="name" required maxlength="80" autocomplete="name"></label><label>{t['email_opt']}<input name="email" type="email" maxlength="200" autocomplete="email"></label></div>
      <label class="hp" aria-hidden="true">{t['website']}<input name="website" tabindex="-1" autocomplete="off"></label>
      <label>{t['comment']}<textarea name="body" required minlength="2" maxlength="2000" rows="5"></textarea></label>
      <button type="submit" class="btn">{t['post']}</button>
      <p class="msg" data-comment-msg role="status">{t['reviewed']}</p>
    </form>
    <div class="comments" data-comments><p class="muted">{t['none_yet']}</p></div>
  </section>'''


def footer(lang, slug):
    t = L[lang]
    return f'''<footer class="site-foot"><div class="in">
  <div class="foot-brand"><img class="brand" src="{LOGO}" alt="Medicabria IHIS"><img class="foot-seal" src="/news/img/emblem-navy.webp" alt="Medicabria IHIS emblem"></div>
  <span>© 2026 Medicabria · {t['developed']}<br><a href="mailto:{EMAIL}">{EMAIL}</a> · <a href="{WA}">WhatsApp {PHONE}</a> · medicabria.com</span>
  <span class="no-print"><a href="/terms">{t['terms']}</a> · <a href="/privacy">{t['privacy']}</a> · <a href="/contact">{t['contact']}</a></span>
</div></footer>
<script src="/news/article.js?v=2" data-slug="{slug}" data-lang="{lang}"></script>
</body>
</html>
'''


def wa_link(msg):
    return f'{WA}?text=' + urllib.parse.quote(msg, safe='')


# ----------------------------------------------------------------------------------------------------------------------
# Articles
# ----------------------------------------------------------------------------------------------------------------------
def art_urls(a):
    return f'/news/{a["en_slug"]}', f'/fr/actualites/{a["fr_slug"]}'


def og_name(kind, lang, slug):
    if kind == 'article':
        return f'{slug}-og.jpg' if lang == 'en' else f'fr-{slug}-og.jpg'
    return f'market-{slug}-og.jpg' if lang == 'en' else f'fr-marche-{slug}-og.jpg'


def read_minutes(s):
    m = re.search(r'\d+', s or '')
    return int(m.group()) if m else 7


def article_page(a, lang, related, icons):
    t = L[lang]
    x = a[lang]
    en_p, fr_p = art_urls(a)
    path, alt_path = (en_p, fr_p) if lang == 'en' else (fr_p, en_p)
    url, alt_url = SITE + path, SITE + alt_path
    slug = a['en_slug'] if lang == 'en' else a['fr_slug']
    og = f'{SITE}/news/img/{og_name("article", lang, slug)}'
    meta = ART[a['id']]
    cat = a['category'] if lang == 'en' else meta[4]
    mins = read_minutes(a['estimated_read_time'])
    sections = split_sections(x['body_markdown'])
    used, toc, body = set(), [], ''
    n = 0
    for title, md in sections:
        inner = md_to_html(md)
        # h3/h4 ids for deep links
        if title is None:
            body += f'<section class="md intro">{inner}</section>\n'
            continue
        n += 1
        sid = anchor(title, used)
        toc.append((sid, plain(title)))
        body += f'<section class="md" id="{sid}"><h2><span class="num">{n}</span>{md_to_html(title)[3:-4]}</h2>{inner}</section>\n'
    toc_html = ''.join(f'<li><a href="#{s}">{e(tx)}</a></li>' for s, tx in toc)
    kws = [k for k in (a['target_keywords_' + lang] or []) if not BAD_KEYWORD.search(k)]
    words = len(re.sub(r'<[^>]+>', ' ', body).split())
    ld = {'@context': 'https://schema.org', '@type': 'Article', 'headline': x['title'][:110], 'description': x['meta_description'],
          'image': [og], 'datePublished': DATE_ISO, 'dateModified': DATE_ISO, 'inLanguage': 'en-GB' if lang == 'en' else 'fr-FR',
          'articleSection': cat, 'keywords': ', '.join(kws), 'wordCount': words, 'timeRequired': f'PT{mins}M',
          'author': {'@type': 'Organization', 'name': 'Opes Health Systems', 'url': SITE},
          'publisher': {'@type': 'Organization', 'name': 'Opes Health Systems', 'logo': {'@type': 'ImageObject', 'url': SITE + LOGO}},
          'mainEntityOfPage': url, 'url': url,
          'translationOfWork' if lang == 'fr' else 'workTranslation': {'@type': 'Article', 'url': alt_url, 'inLanguage': 'fr-FR' if lang == 'en' else 'en-GB'}}
    rel = ''.join(f'<li><a href="{p}">{e(tt)}</a> <span class="muted">· {m} {t["min"]}</span></li>' for p, tt, m in related)
    bg = ''.join(icon(i, 'bgic') for i in meta[1])
    top = meta[2][0 if lang == 'en' else 1]
    return head(lang, x['seo_title'], x['meta_description'], url, alt_url, og, f'{top}: {x["title"]}', ld,
                print_title=f'Medicabria · {top}') + f'''<body class="wp lib">
<div class="print-watermark" aria-hidden="true"><img src="/news/img/emblem-navy.webp" alt=""></div>
<svg width="0" height="0" style="position:absolute" aria-hidden="true">
{icons}
</svg>
{topbar(lang, alt_path)}
<section class="cover audience">
  <div class="cover-bg no-print" aria-hidden="true">{bg}</div>
  <div class="cover-in">
    <div class="cover-brand">
      <img class="cover-logo" src="{LOGO}" alt="Medicabria IHIS">
      <div class="aud-badge">{icon(meta[0], 'ic aud')}<span>{e(top)}</span></div>
    </div>
    <div class="kicker">{e(cat)}</div>
    <h1>{e(x['title'])}</h1>
    <p class="dek">{e(x['excerpt'])}</p>
    <p class="cover-contact"><b>{t['contact']}{'' if lang == 'en' else '&nbsp;'}:</b> <a href="mailto:{EMAIL}">{EMAIL}</a> · <a href="{WA}">WhatsApp {PHONE}</a> · <a href="https://medicabria.com">medicabria.com</a></p>
    <dl class="docmeta">
      <div><dt>{t['publisher']}</dt><dd>Opes Health Systems</dd></div>
      <div><dt>{t['published']}</dt><dd>{DATE[lang]}</dd></div>
      <div><dt>{t['read']}</dt><dd>{mins} min</dd></div>
      <div><dt>{t['language']}</dt><dd>{t['lang_name']} · <a class="langlink" href="{alt_path}" hreflang="{'fr' if lang == 'en' else 'en'}">{t['other_lang']}</a></dd></div>
    </dl>
    <div class="cover-actions no-print">
      <a class="btn" href="{wa_link(t['demo_msg'])}" target="_blank" rel="noopener">{icon('message-circle')}{t['wa_btn']}</a>
      <a class="btn ghost" href="/signup">{t['trial']}</a>
      <a class="btn ghost" href="{alt_path}" hreflang="{'fr' if lang == 'en' else 'en'}">{icon('languages')}{t['other_lang']}</a>
    </div>
  </div>
</section>

<div class="wp-body">
<aside class="toc" aria-label="{t['contents']}"><h2>{t['contents']}</h2><ol>{toc_html}</ol></aside>
<main class="paper">
  {share(lang, url, x['title'])}
  {body}
  <section class="related no-print"><h2>{icon('file-text')}{t['related']}</h2><ul>{rel}</ul></section>
  {contact_block(lang)}
  {feedback_block(lang)}
  {share(lang, url, x['title'])}
</main>
</div>
{footer(lang, slug)}'''


# ----------------------------------------------------------------------------------------------------------------------
# Country pages
# ----------------------------------------------------------------------------------------------------------------------
PILLAR_ICONS = ['shield-check', 'languages', 'receipt', 'smartphone']


def pillar_icon(title):
    tl = title.lower()
    for k, v in [('mobile', 'smartphone'), ('bilingu', 'languages'), ('fr/en', 'languages'), ('billing', 'receipt'), ('factur', 'receipt'),
                 ('money', 'wallet'), ('caisse', 'wallet'), ('treasury', 'wallet'), ('pharm', 'pill'), ('offline', 'wifi-off'),
                 ('hors-ligne', 'wifi-off'), ('local', 'server'), ('dhis2', 'chart-column'), ('snis', 'chart-column'),
                 ('cross-border', 'globe'), ('transfront', 'globe'), ('lab', 'flask-conical'), ('staff', 'graduation-cap'),
                 ('formation', 'graduation-cap'), ('ergonom', 'graduation-cap'), ('interface', 'graduation-cap'),
                 ('security', 'lock'), ('sécurité', 'lock'), ('standards', 'shield-check'), ('normes', 'shield-check'),
                 ('tariff', 'receipt'), ('convention', 'receipt'), ('inseso', 'receipt'), ('cnamgs', 'receipt')]:
        if k in tl:
            return v
    return 'shield-check'


def country_urls(c):
    return f'/markets/{c["en_slug"]}', f'/fr/marches/{c["fr_slug"]}'


def country_page(c, lang, arts_for, all_countries, icons):
    t = L[lang]
    x = c[lang]
    en_p, fr_p = country_urls(c)
    path, alt_path = (en_p, fr_p) if lang == 'en' else (fr_p, en_p)
    url, alt_url = SITE + path, SITE + alt_path
    name = c['country'] if lang == 'en' else COUNTRY_FR[c['country']]
    name_in = COUNTRY_EN_IN[c['country']] if lang == 'en' else COUNTRY_FR_IN[c['country']].split(' ', 1)[1]
    slug = c['en_slug'] if lang == 'en' else c['fr_slug']
    og = f'{SITE}/news/img/{og_name("country", lang, slug)}'
    kicker = (f'Medicabria in {COUNTRY_EN_IN[c["country"]]}' if lang == 'en' else f'Medicabria {COUNTRY_FR_IN[c["country"]]}')
    why = (f'Why Medicabria in {COUNTRY_EN_IN[c["country"]]}' if lang == 'en' else f'Pourquoi Medicabria {COUNTRY_FR_IN[c["country"]]}')
    pillars = ''.join(f'<div class="card">{icon(pillar_icon(p["title"]))}<b>{e(p["title"])}</b>{e(p["description"])}</div>' for p in x['value_pillars'])
    payers = ''.join(f'<li>{e(p)}</li>' for p in c['payers_and_regulations'])
    cities = ', '.join(c['key_cities'])
    plans = ''.join(f'<tr><td>{e(p)}</td><td>{v} FCFA</td></tr>' for p, v in PLANS[lang])
    adopt = ''.join(f'<li><b>{e(k)}</b> {e(v)}</li>' for k, v in ADOPT[lang])
    rel = ''.join(f'<li><a href="{p}">{e(tt)}</a> <span class="muted">· {m} {t["min"]}</span></li>' for p, tt, m in arts_for)
    others = ''.join(f'<li><a href="{(country_urls(o)[0] if lang == "en" else country_urls(o)[1])}">{e(o["country"] if lang == "en" else COUNTRY_FR[o["country"]])}</a></li>' for o in all_countries if o is not c)
    secs = [('why', why, f'<div class="grid2">{pillars}</div>'),
            ('cities', f'{t["cities"]} {name_in}' if lang == 'en' else f'{t["cities"]} {name_in}', f'<p>{e(cities)}. {t["currency"]}: {e(c["currency"])}.</p>'),
            ('payers', t['payers'], f'<ul class="ticks">{payers}</ul><p class="note">{e(t["payers_note"])}</p>'),
            ('plans', t['plans'], f'<table class="tbl compact"><thead><tr><th>{t["plan"]}</th><th>{t["price"]}</th></tr></thead><tbody>{plans}</tbody></table><p class="note">{e(t["plans_note"])}</p>'),
            ('adopt', t['adopt'], f'<ul class="ticks">{adopt}</ul>')]
    if rel:
        secs.append(('reading', t['related'], f'<ul>{rel}</ul>'))
    secs.append(('markets', t['other_markets'], f'<ul class="inline-list">{others}</ul>'))
    toc = ''.join(f'<li><a href="#{s}">{e(h)}</a></li>' for s, h, _ in secs)
    body = ''.join(f'<section id="{s}"><h2><span class="num">{i}</span>{e(h)}</h2>{b}</section>\n' for i, (s, h, b) in enumerate(secs, 1))
    ld = {'@context': 'https://schema.org', '@type': 'WebPage', 'name': x['seo_title'], 'description': x['meta_description'], 'url': url,
          'inLanguage': 'en-GB' if lang == 'en' else 'fr-FR', 'image': og,
          'about': {'@type': 'SoftwareApplication', 'name': 'Medicabria IHIS', 'applicationCategory': 'BusinessApplication',
                    'operatingSystem': 'Web, iOS, Android',
                    'offers': {'@type': 'AggregateOffer', 'priceCurrency': 'XAF', 'lowPrice': '5000', 'highPrice': '50000'}},
          'spatialCoverage': {'@type': 'Country', 'name': c['country']},
          'publisher': {'@type': 'Organization', 'name': 'Opes Health Systems', 'logo': {'@type': 'ImageObject', 'url': SITE + LOGO}}}
    bg = ''.join(icon(i, 'bgic') for i in ['map-pin', 'hospital', 'stethoscope', 'pill', 'flask-conical', 'globe'])
    return head(lang, x['seo_title'], x['meta_description'], url, alt_url, og, f'{kicker}: {x["h1"]}', ld, kind='website',
                print_title=kicker) + f'''<body class="wp lib">
<div class="print-watermark" aria-hidden="true"><img src="/news/img/emblem-navy.webp" alt=""></div>
<svg width="0" height="0" style="position:absolute" aria-hidden="true">
{icons}
</svg>
{topbar(lang, alt_path)}
<section class="cover audience">
  <div class="cover-bg no-print" aria-hidden="true">{bg}</div>
  <div class="cover-in">
    <div class="cover-brand">
      <img class="cover-logo" src="{LOGO}" alt="Medicabria IHIS">
      <div class="aud-badge">{icon('map-pin', 'ic aud')}<span>{e(name)}</span></div>
    </div>
    <div class="kicker">{e(kicker)}</div>
    <h1>{e(x['h1'])}</h1>
    <p class="dek">{e(x['subheadline'])}</p>
    <p class="cover-contact"><b>{t['contact']}{'' if lang == 'en' else '&nbsp;'}:</b> <a href="mailto:{EMAIL}">{EMAIL}</a> · <a href="{WA}">WhatsApp {PHONE}</a> · <a href="https://medicabria.com">medicabria.com</a></p>
    <div class="cover-actions no-print">
      <a class="btn" href="{wa_link(t['demo_msg'])}" target="_blank" rel="noopener">{icon('message-circle')}{e(x['cta'])}</a>
      <a class="btn ghost" href="/signup">{t['trial']}</a>
      <a class="btn ghost" href="{alt_path}" hreflang="{'fr' if lang == 'en' else 'en'}">{icon('languages')}{t['other_lang']}</a>
    </div>
  </div>
</section>
<div class="wp-body">
<aside class="toc" aria-label="{t['contents']}"><h2>{t['contents']}</h2><ol>{toc}</ol></aside>
<main class="paper">
  {share(lang, url, x['h1'])}
  {body}
  {contact_block(lang)}
  {share(lang, url, x['h1'])}
</main>
</div>
{footer(lang, 'market-' + slug)}'''


# ----------------------------------------------------------------------------------------------------------------------
# OG cards
# ----------------------------------------------------------------------------------------------------------------------
def og_card(icons, hero, bg_icons, kicker, title, sub, pill):
    n = len(title)
    size = 62 if n <= 34 else 54 if n <= 50 else 46 if n <= 70 else 38 if n <= 95 else 35
    bg = ''.join(f'<svg class="b"><use href="#i-{i}"/></svg>' for i in bg_icons)
    logo = (PUB / LOGO.lstrip('/')).as_posix()
    return f'''<!doctype html><html><head><meta charset="utf-8"><style>
*{{margin:0;box-sizing:border-box}}body{{width:1200px;height:630px;overflow:hidden;font-family:"Segoe UI",Inter,Arial,sans-serif;
background:linear-gradient(115deg,#0B2545 0%,#10345F 55%,#006955 100%);color:#fff;position:relative}}
.bg{{position:absolute;right:-30px;top:-10px;width:620px;display:grid;grid-template-columns:repeat(3,1fr);gap:26px;padding:40px;opacity:.14}}
.b{{width:170px;height:170px;stroke:#fff;fill:none;stroke-width:1.3;stroke-linecap:round;stroke-linejoin:round}}
.hero{{position:absolute;right:110px;top:150px;width:320px;height:320px;border-radius:50%;background:rgba(255,255,255,.12);border:3px solid rgba(94,234,212,.7);display:flex;align-items:center;justify-content:center}}
.hero svg{{width:180px;height:180px;stroke:#5EEAD4;fill:none;stroke-width:1.6;stroke-linecap:round;stroke-linejoin:round}}
.logo{{position:absolute;left:70px;top:56px;background:#fff;border-radius:18px;padding:16px 26px}}.logo img{{height:72px;display:block}}
.k{{position:absolute;left:70px;top:214px;color:#5EEAD4;font-weight:700;font-size:25px;letter-spacing:2px;text-transform:uppercase;width:660px}}
h1{{position:absolute;left:70px;top:254px;font-size:{size}px;line-height:1.08;font-weight:800;width:660px}}
.s{{position:absolute;left:70px;bottom:118px;font-size:25px;color:#E2F0F6;width:660px;line-height:1.35}}
.pill{{position:absolute;left:70px;bottom:46px;background:#008A6E;border-radius:30px;padding:11px 26px;font-size:24px;font-weight:700}}
.c{{position:absolute;right:70px;bottom:54px;font-size:22px;color:#BACDDC}}
</style></head><body>
<svg width="0" height="0" style="position:absolute">{icons}</svg>
<div class="bg">{bg}</div>
<div class="hero"><svg><use href="#i-{hero}"/></svg></div>
<div class="logo"><img src="file:///{logo}"></div>
<div class="k">{e(kicker)}</div>
<h1>{e(title)}</h1>
<div class="s">{e(sub)}</div>
<div class="pill">{e(pill)}</div>
<div class="c">WhatsApp {PHONE}</div>
</body></html>'''


def short_title(t):
    t = re.sub(r'\s*\|\s*Medicabria.*$', '', t)
    head_ = t.split(':')[0].strip() if ':' in t else t
    if len(head_) < 22 and ':' in t:
        head_ = t
    return head_ if len(head_) <= 125 else head_[:120].rsplit(' ', 1)[0] + '…'


def render_og(cards):
    from PIL import Image
    IMG.mkdir(parents=True, exist_ok=True)
    for html_path, jpg_name in cards:
        tmp = pathlib.Path(tempfile.mkdtemp(prefix='edge-og-'))
        png = tmp / 'shot.png'
        args = [EDGE, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1',
                f'--user-data-dir={tmp / "profile"}', '--allow-file-access-from-files', '--window-size=1200,630',
                '--virtual-time-budget=4000', f'--screenshot={png}', html_path.resolve().as_uri()]
        subprocess.run(args, check=False, timeout=120, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if not png.exists():
            raise SystemExit(f'Edge did not render {html_path}')
        im = Image.open(png).convert('RGB')
        if im.size != (1200, 630):
            im = im.resize((1200, 630))
        im.save(IMG / jpg_name, 'JPEG', quality=86, optimize=True, progressive=True)
        shutil.rmtree(tmp, ignore_errors=True)
        print('og', jpg_name)


# ----------------------------------------------------------------------------------------------------------------------
# Index pages
# ----------------------------------------------------------------------------------------------------------------------
GUIDES = [
    ('medicabria-for-pharmacies', 'pharmacies', 'Medicabria for Pharmacies: safer dispensing, controlled stock and clear cash',
     'Verified prescriptions, FEFO dispensing, stock and expiry control, cold chain, point of sale and cashier reconciliation.',
     'Medicabria pour les pharmacies (en anglais) : dispensation plus sûre, stock maîtrisé, caisse claire',
     'Ordonnances validées, dispensation FEFO, maîtrise des stocks et péremptions, chaîne du froid, point de vente et rapprochement de caisse.'),
    ('medicabria-for-laboratories', 'laboratories', 'Medicabria for Laboratories: from request to validated result',
     'Requests, specimen labels, bench worklists, validation, critical-value escalation, test catalogue and billing.',
     'Medicabria pour les laboratoires (en anglais) : de la demande au résultat validé',
     'Demandes, étiquettes d’échantillons, listes de paillasse, validation, escalade des valeurs critiques, catalogue et facturation.'),
    ('medicabria-for-clinics', 'clinics', 'Medicabria for Clinics: every patient visit connected',
     'Appointments, triage, signed consultations, lab and pharmacy, short stays, insurance and billing, mobile apps.',
     'Medicabria pour les cliniques (en anglais) : chaque visite patient connectée',
     'Rendez-vous, triage, consultations signées, laboratoire et pharmacie, courts séjours, assurances et facturation, applications mobiles.'),
    ('medicabria-for-hospitals', 'hospitals', 'Medicabria for Hospitals: the whole hospital on one platform',
     'Emergency board, wards and eMAR, theatre with WHO checklists, diagnostics, pharmacy, finance, payroll and assets.',
     'Medicabria pour les hôpitaux (en anglais) : tout l’hôpital sur une seule plateforme',
     'Tableau des urgences, services et eMAR, bloc avec check-lists OMS, diagnostic, pharmacie, finances, paie et équipements.'),
]
WP = ('Medicabria IHIS White Paper: one secure platform for hospitals, clinics, laboratories and pharmacies',
      'Who it is for, every capability, interoperability, security, and cloud, on-premise or custom-build adoption.',
      'Livre blanc Medicabria IHIS (en anglais) : une plateforme sécurisée pour hôpitaux, cliniques, laboratoires et pharmacies',
      'Pour qui, toutes les fonctionnalités, l’interopérabilité, la sécurité, et l’adoption en cloud, sur site ou sur mesure.')


def words_minutes(p):
    try:
        t = p.read_text(encoding='utf-8')
        t = t.split('<main', 1)[1].split('id="feedback"')[0]
        return max(1, round(len(re.sub(r'<[^>]+>', ' ', t).split()) / 200))
    except Exception:
        return 8


def read_bucket(m):
    return 'lt5' if m < 5 else ('5to10' if m <= 10 else 'gt10')


def index_page(lang, items, topics):
    t = L[lang]
    other = '/fr/actualites' if lang == 'en' else '/news'
    url = SITE + ('/news' if lang == 'en' else '/fr/actualites')
    alt = SITE + other
    title = 'News, guides and articles | Medicabria' if lang == 'en' else 'Actualités, guides et articles | Medicabria'
    desc = ('White paper, facility guides, articles on hospital management in Cameroon and CEMAC, and country pages from Medicabria IHIS and Opes Health Systems.'
            if lang == 'en' else 'Livre blanc, guides par établissement, articles sur la gestion hospitalière au Cameroun et en zone CEMAC, et pages pays de Medicabria IHIS et Opes Health Systems.')
    U = {'en': dict(h1='News, guides and articles', kicker='Medicabria', filters='Filters', search='Search', search_ph='Search titles and summaries',
                    type='Type', aud='Audience / facility type', topic='Topic', country='Country', all='All', lang='Language', read='Reading time',
                    clear='Clear filters', results='{n} of {t} items', none='No item matches these filters.', show='Show results',
                    other='Français'),
         'fr': dict(h1='Actualités, guides et articles', kicker='Medicabria', filters='Filtres', search='Rechercher', search_ph='Rechercher dans les titres et résumés',
                    type='Type', aud='Public / type d’établissement', topic='Thème', country='Pays', all='Tous', lang='Langue', read='Temps de lecture',
                    clear='Effacer les filtres', results='{n} sur {t} éléments', none='Aucun élément ne correspond à ces filtres.', show='Voir les résultats',
                    other='English')}[lang]

    def group(gid, label, opts):
        rows = ''.join(f'<label class="opt"><input type="checkbox" name="{gid}" value="{v}"><span>{e(n)}</span><span class="cnt" data-cnt="{gid}:{v}"></span></label>' for v, n in opts)
        return f'<fieldset class="fgroup"><legend>{e(label)}</legend>{rows}</fieldset>'

    side = f'''<aside class="filters-wrap" aria-label="{U['filters']}">
<details class="filters" open data-filters>
<summary>{icon('filter')}{U['filters']}<span class="fcount" data-active-count></span></summary>
<form class="fform" data-filter-form role="search" onsubmit="return false">
  <label class="search">{icon('search')}<span class="sr">{U['search']}</span><input type="search" name="q" placeholder="{e(U['search_ph'])}" autocomplete="off"></label>
  {group('type', U['type'], [(v, n1 if lang == 'en' else n2) for v, n1, n2 in TYPES])}
  {group('aud', U['aud'], [(v, n1 if lang == 'en' else n2) for v, n1, n2 in AUD])}
  {group('topic', U['topic'], [(k, v) for k, v in topics])}
  <fieldset class="fgroup"><legend>{U['country']}</legend><label class="opt"><input type="radio" name="country" value="" checked><span>{U['all']}</span></label>{''.join(f'<label class="opt"><input type="radio" name="country" value="{v}"><span>{e(n1 if lang == "en" else n2)}</span><span class="cnt" data-cnt="country:{v}"></span></label>' for v, n1, n2 in COUNTRIES)}</fieldset>
  {group('read', U['read'], [(v, n1 if lang == 'en' else n2) for v, n1, n2 in READ])}
  <fieldset class="fgroup"><legend>{U['lang']}</legend><a class="opt langopt" aria-current="page" href="{'/news' if lang == 'en' else '/fr/actualites'}">{'English' if lang == 'en' else 'Français'}</a><a class="opt langopt" href="{other}" hreflang="{'fr' if lang == 'en' else 'en'}">{U['other']}</a></fieldset>
  <div class="factions"><button type="button" class="btn ghostdark" data-clear>{icon('x')}{U['clear']}</button><button type="button" class="btn mobile-only" data-close>{U['show']}</button></div>
</form>
</details>
</aside>'''
    cards = ''
    for it in items:
        cards += f'''<a class="post lcard" href="{it['href']}" data-type="{it['type']}" data-aud="{' '.join(it['aud'])}" data-topic="{it['topic']}" data-country="{' '.join(it['country'])}" data-read="{read_bucket(it['mins'])}">
    <img src="{it['img']}" alt="" loading="lazy" width="1200" height="630">
    <div><div class="kicker">{e(it['kicker'])}</div><h2>{e(it['title'])}</h2><p>{e(it['excerpt'])}</p><p class="meta-line">{it['mins']} {t['min']}{(' · ' + e(it['note'])) if it.get('note') else ''}</p></div>
  </a>
'''
    ld = {'@context': 'https://schema.org', '@type': 'CollectionPage', 'name': U['h1'], 'url': url, 'inLanguage': 'en-GB' if lang == 'en' else 'fr-FR',
          'hasPart': [{'@type': 'Article' if i['type'] != 'country' else 'WebPage', 'headline': i['title'][:110], 'url': SITE + i['href']} for i in items]}
    labels = json.dumps({'results': U['results']}, ensure_ascii=False)
    return f'''<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{e(title)}</title>
<meta name="description" content="{e(desc)}">
<link rel="canonical" href="{url}">
<link rel="alternate" hreflang="en" href="{SITE}/news">
<link rel="alternate" hreflang="fr" href="{SITE}/fr/actualites">
<link rel="alternate" hreflang="x-default" href="{SITE}/news">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Medicabria">
<meta property="og:title" content="{e(title)}">
<meta property="og:description" content="{e(desc)}">
<meta property="og:url" content="{url}">
<meta property="og:image" content="{SITE}/news/img/medicabria-launch-og.jpg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:locale" content="{'en_GB' if lang == 'en' else 'fr_FR'}">
<meta property="og:locale:alternate" content="{'fr_FR' if lang == 'en' else 'en_GB'}">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" type="image/svg+xml" href="/favicon.svg">
<link rel="stylesheet" href="/news/news.css?v=2">
<link rel="stylesheet" href="/news/whitepaper.css?v=4">
<link rel="stylesheet" href="/news/library.css?v=1">
<script>document.documentElement.classList.add('js')</script>
<script type="application/ld+json">{json.dumps(ld, ensure_ascii=False).replace('</', '<\\/')}</script>
</head>
<body class="newsindex">
<svg width="0" height="0" style="position:absolute" aria-hidden="true">
<symbol id="i-filter" viewBox="0 0 24 24">{SYM['filter']}</symbol><symbol id="i-search" viewBox="0 0 24 24">{SYM['search']}</symbol><symbol id="i-x" viewBox="0 0 24 24">{SYM['x']}</symbol>
</svg>
{topbar(lang, other)}
<section class="hero"><div class="in"><div class="kicker">{U['kicker']}</div><h1>{U['h1']}</h1><p class="dek">{e(desc)}</p></div></section>
<div class="lib-index">
{side}
<main class="lib-results" id="results">
  <p class="rcount" role="status" aria-live="polite" data-result-count>{len(items)}</p>
  <div class="lib-list">
  {cards}  </div>
  <p class="empty" data-empty hidden>{U['none']}</p>
</main>
</div>
<footer><div class="in"><span>© 2026 Medicabria · {t['developed']}</span><span><a href="/terms">{t['terms']}</a> · <a href="/privacy">{t['privacy']}</a> · <a href="/contact">{t['contact']}</a></span></div></footer>
<script src="/news/news-index.js?v=1" data-labels='{e(labels, quote=True)}'></script>
</body>
</html>
'''


SYM = {}


# ----------------------------------------------------------------------------------------------------------------------
# Sitemap, llms.txt, review doc
# ----------------------------------------------------------------------------------------------------------------------
SM_START, SM_END = '<!-- seo-library:start -->', '<!-- seo-library:end -->'


def update_sitemap(pairs):
    p = PUB / 'sitemap.xml'
    t = p.read_text(encoding='utf-8')
    if 'xmlns:xhtml' not in t:
        t = t.replace('xmlns:image="http://www.google.com/schemas/sitemap-image/1.1"',
                      'xmlns:image="http://www.google.com/schemas/sitemap-image/1.1"\n        xmlns:xhtml="http://www.w3.org/1999/xhtml"')
    t = re.sub(re.escape(SM_START) + r'.*?' + re.escape(SM_END) + r'\n?', '', t, flags=re.S)
    t = re.sub(r'[ \t]*<url><loc>https://medicabria\.com/news</loc>[^\n]*</url>\n', '', t)  # re-added with alternates
    rows = []
    for en, fr, en_img, fr_img in pairs:
        alts = (f'<xhtml:link rel="alternate" hreflang="en" href="{SITE}{en}"/><xhtml:link rel="alternate" hreflang="fr" href="{SITE}{fr}"/>'
                f'<xhtml:link rel="alternate" hreflang="x-default" href="{SITE}{en}"/>')
        for u, img in ((en, en_img), (fr, fr_img)):
            im = f'<image:image><image:loc>{SITE}{img}</image:loc></image:image>' if img else ''
            rows.append(f'  <url><loc>{SITE}{u}</loc><lastmod>2026-11-26</lastmod><changefreq>monthly</changefreq><priority>0.7</priority>{alts}{im}</url>')
    block = SM_START + '\n' + '\n'.join(rows) + '\n  ' + SM_END + '\n'
    t = t.replace('</urlset>', '  ' + block + '</urlset>')
    p.write_text(t, encoding='utf-8')


LL_START, LL_END = '<!-- seo-library:start -->', '<!-- seo-library:end -->'


def update_llms(articles, countries):
    p = PUB / 'llms.txt'
    t = p.read_text(encoding='utf-8')
    t = re.sub(r'\n?' + re.escape(LL_START) + r'.*?' + re.escape(LL_END) + r'\n?', '\n', t, flags=re.S)
    t = t.replace('- [News](https://medicabria.com/news): announcements',
                  '- [News](https://medicabria.com/news): every white paper, guide, article and country page, with filters (French: https://medicabria.com/fr/actualites)')
    lines = [LL_START, '## Articles (English, each with a French version under /fr/actualites/)']
    for a in articles:
        en, fr = art_urls(a)
        lines.append(f'- [{a["en"]["title"]}]({SITE}{en}): {a["en"]["meta_description"]} French: {SITE}{fr}')
    lines += ['', '## Country pages (CEMAC)']
    for c in countries:
        en, fr = country_urls(c)
        lines.append(f'- [{c["en"]["h1"]}]({SITE}{en}): {c["en"]["meta_description"]} French: {SITE}{fr}')
    lines.append(LL_END)
    block = '\n'.join(lines) + '\n'
    marker = '\n## Company and contact'
    t = t.replace(marker, '\n' + block + marker, 1) if marker in t else t.rstrip('\n') + '\n\n' + block
    t = re.sub(r'\n{3,}', '\n\n', t)
    p.write_text(t, encoding='utf-8')


def review_doc(applied, data):
    names = {a['id']: a['en']['title'] for a in data['articles']}
    names.update({'country-' + slugify(c['slug_en']): f'Country page: {c["country"]}' for c in data['country_landing_pages']})
    order = [a['id'] for a in data['articles']] + ['country-' + slugify(c['slug_en']) for c in data['country_landing_pages']]
    by = {}
    for row in applied:
        by.setdefault(row[0], []).append(row)
    out = ['# SEO content library: content-accuracy review', '',
           'Source: `medicabria_master_seo_content_bundle_bilingual.json` (owner-provided, 20 bilingual articles, 6 CEMAC country pages).',
           'The source file is not edited. Every change below is an override in `scripts/news/seo_review/*.py`, applied by',
           '`scripts/news/seo_library.py` when the pages are generated. This file is regenerated by that script.', '',
           'Ground truth used: the white paper (`public/news/medicabria-launch/index.html`), `public/llms.txt`, the public pages',
           '(`src/components/public/*Page.tsx`), `docs/HEALTH_NETWORK.md`, and, where an article named a specific module, the code in `src/main`.', '',
           '## Review rules', '',
           '- Capabilities are only stated as shipped when the platform has them. Mobile money, insurer and social-fund APIs, laboratory analyser (HL7/ASTM) interfaces, PACS/DICOM and national DHIS2 integration are described as integration projects in the multi-site and custom editions.',
           '- The Opes Health Network connection is described as built in and switched on per facility as the network rolls out; consent-based exchange is not claimed as live.',
           '- No invented statistics, customers, testimonials, certifications, partnerships or government endorsements. Insurers and regulators are named only as market context (country pages carry an explicit note).',
           '- Unverifiable regulatory references (a dated MINSANTE plan, tax rates, e-invoicing specifics) are softened to neutral wording.',
           '- Prices and licensing match the published price list.',
           '- Author structure and tone are kept; edits are the smallest passage that fixes the problem, applied in both languages.', '',
           'Also applied in the generator (not per passage): target keywords containing "2026-2030", "accredit(ation)", "#1" or "OPES Maintenance" are not emitted in the page metadata; country pages add a fixed "market context" disclaimer under the payers list, the published price list and the three adoption models; no PDF is generated for articles or country pages (owner decision).', '',
           '## Summary', '', '| Item | Title | EN edits | FR edits | Language-neutral |', '|---|---|---|---|---|']
    for k in order:
        rows = by.get(k, [])
        out.append(f'| {k} | {names[k]} | {sum(1 for r in rows if r[1] == "en")} | {sum(1 for r in rows if r[1] == "fr")} | {sum(1 for r in rows if r[1] == "all")} |')
    out += ['', f'Total: {len(applied)} edits.', '', '## Changes', '']

    def q(s):
        return '\n'.join('> ' + ln if ln else '>' for ln in s.split('\n'))
    for k in order:
        rows = by.get(k, [])
        if not rows:
            continue
        out += [f'### {k}: {names[k]}', '']
        for i, (item, lang, field, old, new, why) in enumerate(rows, 1):
            out += [f'**{i}. {lang.upper()} · {field}** — {why}', '', 'Original:', '', q(old), '', 'Replacement:', '', q(new), '']
    d = ROOT / 'docs' / 'content'
    d.mkdir(parents=True, exist_ok=True)
    (d / 'SEO_CONTENT_REVIEW.md').write_text('\n'.join(out), encoding='utf-8')


# ----------------------------------------------------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--og', action='store_true', help='render OG images with headless Edge')
    ap.add_argument('--source', default=str(SOURCE))
    args = ap.parse_args()
    data = json.loads(pathlib.Path(args.source).read_text(encoding='utf-8'))
    icons = ensure_icons()
    for n in ('filter', 'search', 'x'):
        SYM[n] = re.search(rf'<symbol id="i-{n}" viewBox="0 0 24 24">(.*?)</symbol>', icons, re.S).group(1)
    applied = apply_overrides(data)
    arts, countries = data['articles'], data['country_landing_pages']
    slugmap = {'articles': {}, 'countries': {}}
    for a in arts:
        a['en_slug'], a['fr_slug'] = slugify(a['slug_en']), slugify(a['slug_fr'])
        slugmap['articles'][a['id']] = {'en': f'/news/{a["en_slug"]}', 'fr': f'/fr/actualites/{a["fr_slug"]}', 'source_en': a['slug_en'], 'source_fr': a['slug_fr']}
    for c in countries:
        c['en_slug'], c['fr_slug'] = slugify(c['slug_en']), slugify(c['slug_fr'])
        slugmap['countries'][c['country']] = {'en': f'/markets/{c["en_slug"]}', 'fr': f'/fr/marches/{c["fr_slug"]}', 'source_en': c['slug_en'], 'source_fr': c['slug_fr']}
    all_slugs = [s for a in arts for s in (a['en_slug'], a['fr_slug'])] + [s for c in countries for s in (c['en_slug'], c['fr_slug'])]
    assert all(re.fullmatch(r'[a-z0-9-]+', s) for s in all_slugs) and len(set(a['en_slug'] for a in arts)) == len(arts)
    (HERE / 'seo_slugs.json').write_text(json.dumps(slugmap, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')

    # countries mentioned per article
    for a in arts:
        txt = a['en']['body_markdown'] + a['en']['title'] + a['fr']['body_markdown']
        a['countries'] = [k for k, rx in COUNTRY_MATCH.items() if re.search(rx, txt)]
    cards = []
    for a in arts:
        meta = ART[a['id']]
        for lang in ('en', 'fr'):
            same = [b for b in arts if b is not a and set(ART[b['id']][3].split()) & set(meta[3].split())][:4]
            related = [(art_urls(b)[0 if lang == 'en' else 1], b[lang]['title'], read_minutes(b['estimated_read_time'])) for b in same]
            path = art_urls(a)[0 if lang == 'en' else 1]
            out = PUB / path.lstrip('/') / 'index.html'
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_text(inject_trial(article_page(a, lang, related, icons), lang), encoding='utf-8')
            slug = a['en_slug'] if lang == 'en' else a['fr_slug']
            OG_DIR.mkdir(parents=True, exist_ok=True)
            card = OG_DIR / f'{og_name("article", lang, slug)[:-4]}.html'
            sub = ('Hospital management software · Cameroon & CEMAC' if lang == 'en' else 'Logiciel de gestion hospitalière · Cameroun et CEMAC')
            card.write_text(og_card(icons, meta[0], meta[1], meta[2][0 if lang == 'en' else 1], short_title(a[lang]['title']), sub,
                                    'medicabria.com · ' + ('Article' if lang == 'en' else 'Article en français')), encoding='utf-8')
            cards.append((card, og_name('article', lang, slug)))
    for c in countries:
        for lang in ('en', 'fr'):
            rel_arts = [b for b in arts if COUNTRY_KEY[c['country']] in b['countries']][:6]
            if len(rel_arts) < 3:
                rel_arts = (rel_arts + [b for b in arts if b['id'] in ('med-001', 'med-012', 'med-007')])[:4]
            related = [(art_urls(b)[0 if lang == 'en' else 1], b[lang]['title'], read_minutes(b['estimated_read_time'])) for b in rel_arts]
            path = country_urls(c)[0 if lang == 'en' else 1]
            out = PUB / path.lstrip('/') / 'index.html'
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_text(inject_trial(country_page(c, lang, related, countries, icons), lang), encoding='utf-8')
            slug = c['en_slug'] if lang == 'en' else c['fr_slug']
            name = c['country'] if lang == 'en' else COUNTRY_FR[c['country']]
            card = OG_DIR / f'{og_name("country", lang, slug)[:-4]}.html'
            kick = 'Hospital management software' if lang == 'en' else 'Logiciel de gestion hospitalière'
            card.write_text(og_card(icons, 'map-pin', ['map-pin', 'hospital', 'stethoscope', 'pill', 'flask-conical', 'globe'], kick,
                                    f'Medicabria · {name}',
                                    ' · '.join(c['key_cities'][:4]), 'medicabria.com · ' + ('from 5 000 FCFA/month' if lang == 'en' else 'dès 5 000 FCFA/mois')),
                            encoding='utf-8')
            cards.append((card, og_name('country', lang, slug)))

    # indexes
    topics_en = [(slugify(a['category']), a['category']) for a in arts]
    topics_fr = [(slugify(a['category']), ART[a['id']][4]) for a in arts]
    extra_topics = {'en': [('platform', 'Platform overview'), ('facility-guides', 'Facility guides'), ('markets', 'CEMAC markets')],
                    'fr': [('platform', 'Présentation de la plateforme'), ('facility-guides', 'Guides par établissement'), ('markets', 'Marchés CEMAC')]}
    for lang in ('en', 'fr'):
        items = [{'href': '/news/medicabria-launch', 'type': 'whitepaper', 'aud': [v for v, _, _ in AUD], 'topic': 'platform', 'country': [k for k, _, _ in COUNTRIES],
                  'mins': words_minutes(PUB / 'news/medicabria-launch/index.html'), 'img': '/news/img/medicabria-launch-og.jpg',
                  'kicker': ('White paper · 26 November 2026' if lang == 'en' else 'Livre blanc · 26 novembre 2026'),
                  'title': WP[0] if lang == 'en' else WP[2], 'excerpt': WP[1] if lang == 'en' else WP[3]}]
        for slug, aud, t_en, x_en, t_fr, x_fr in GUIDES:
            items.append({'href': f'/news/{slug}', 'type': 'guide', 'aud': [aud], 'topic': 'facility-guides', 'country': [k for k, _, _ in COUNTRIES],
                          'mins': words_minutes(PUB / f'news/{slug}/index.html'), 'img': f'/news/img/{slug}-og.jpg',
                          'kicker': ('Audience guide · 26 November 2026' if lang == 'en' else 'Guide par établissement · 26 novembre 2026'),
                          'title': t_en if lang == 'en' else t_fr, 'excerpt': x_en if lang == 'en' else x_fr})
        for a in arts:
            slug = a['en_slug'] if lang == 'en' else a['fr_slug']
            items.append({'href': art_urls(a)[0 if lang == 'en' else 1], 'type': 'article', 'aud': ART[a['id']][3].split(), 'topic': slugify(a['category']),
                          'country': a['countries'], 'mins': read_minutes(a['estimated_read_time']), 'img': f'/news/img/{og_name("article", lang, slug)}',
                          'kicker': a['category'] if lang == 'en' else ART[a['id']][4], 'title': a[lang]['title'], 'excerpt': a[lang]['excerpt']})
        for c in countries:
            slug = c['en_slug'] if lang == 'en' else c['fr_slug']
            items.append({'href': country_urls(c)[0 if lang == 'en' else 1], 'type': 'country', 'aud': ['hospitals', 'clinics', 'laboratories', 'pharmacies'],
                          'topic': 'markets', 'country': [COUNTRY_KEY[c['country']]], 'mins': 3, 'img': f'/news/img/{og_name("country", lang, slug)}',
                          'kicker': (f'Country page · {c["country"]}' if lang == 'en' else f'Page pays · {COUNTRY_FR[c["country"]]}'),
                          'title': c[lang]['h1'], 'excerpt': c[lang]['subheadline']})
        topics = extra_topics[lang][:2] + (topics_en if lang == 'en' else topics_fr) + extra_topics[lang][2:]
        out = PUB / ('news' if lang == 'en' else 'fr/actualites') / 'index.html'
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(index_page(lang, items, topics), encoding='utf-8')

    pairs = [(art_urls(a)[0], art_urls(a)[1], f'/news/img/{og_name("article", "en", a["en_slug"])}', f'/news/img/{og_name("article", "fr", a["fr_slug"])}') for a in arts]
    pairs += [(country_urls(c)[0], country_urls(c)[1], f'/news/img/{og_name("country", "en", c["en_slug"])}', f'/news/img/{og_name("country", "fr", c["fr_slug"])}') for c in countries]
    pairs.insert(0, ('/news', '/fr/actualites', None, None))
    update_sitemap(pairs)
    update_llms(arts, countries)
    review_doc(applied, data)
    print(f'articles {len(arts)} x2, countries {len(countries)} x2, overrides {len(applied)}')
    if args.og:
        render_og(cards)


if __name__ == '__main__':
    main()
