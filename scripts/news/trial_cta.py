"""Owner rule: every article and post carries a clear "start the 90-day free trial" call to action."""
import re

TRIAL = {
    'en': {
        'h': 'Start your 90-day free trial',
        'p': '0 FCFA today, unlimited staff accounts, no credit card. Set up your facility in minutes and keep your data if you continue.',
        'btn': 'Start free trial',
        'alt': 'or talk to us on WhatsApp',
    },
    'fr': {
        'h': 'Démarrez votre essai gratuit de 90 jours',
        'p': '0 FCFA aujourd’hui, comptes utilisateurs illimités, sans carte bancaire. Configurez votre établissement en quelques minutes et gardez vos données si vous continuez.',
        'btn': 'Démarrer l’essai gratuit',
        'alt': 'ou écrivez-nous sur WhatsApp',
    },
}
WA = 'https://wa.me/237670416238'


def trial_box(lang='en', where='bottom'):
    t = TRIAL[lang]
    return (f'<aside class="trial-cta no-print" data-cta="{where}" aria-label="{t["h"]}">'
            f'<div><b>{t["h"]}</b><span>{t["p"]}</span></div>'
            f'<div class="trial-actions"><a class="btn trial-btn" href="/signup">{t["btn"]}</a>'
            f'<a class="trial-alt" href="{WA}" target="_blank" rel="noopener">{t["alt"]}</a></div></aside>')


def inject(html, lang='en'):
    """Idempotently add the trial box after the first share bar and before the contact section, add a trial button
    to every share bar, and make the cover trial button the primary one."""
    t = TRIAL[lang]
    html = re.sub(r'<aside class="trial-cta[^>]*>.*?</aside>', '', html, flags=re.S)
    html = re.sub(r'<a class="share-trial"[^>]*>.*?</a>', '', html, flags=re.S)
    # trial button inside every share bar (right after the "Share" label)
    html = re.sub(r'(<div class="share no-print"[^>]*>\s*<span>[^<]*</span>)',
                  lambda m: m.group(1) + f'\n    <a class="share-trial" href="/signup">{t["btn"]}</a>', html)
    # box after the first share bar inside <main>
    m = re.search(r'<main class="paper">\s*<div class="share no-print".*?</div>', html, flags=re.S)
    if m:
        html = html[:m.end()] + '\n  ' + trial_box(lang, 'top') + html[m.end():]
    # box before the contact section (or before the feedback section if there is no contact section)
    anchor = '<section id="contact">' if '<section id="contact">' in html else '<section id="feedback"'
    i = html.find(anchor)
    if i != -1:
        html = html[:i] + trial_box(lang, 'bottom') + '\n  ' + html[i:]
    # cover: the trial button becomes primary
    html = html.replace('<a class="btn ghost" href="/signup">', '<a class="btn btn-trial" href="/signup">')
    return html
