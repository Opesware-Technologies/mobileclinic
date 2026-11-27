/* Shared behaviour for Medicabria news articles: print, copy link, ratings and comments.
   The article slug comes from this script tag's data-slug attribute. User content is always inserted as text. */
(function () {
  var me = document.currentScript;
  var SLUG = (me && me.getAttribute('data-slug')) || '';
  var LANG = (me && me.getAttribute('data-lang')) || 'en';
  var FR = {"Link copied": "Lien copié", "Copy this link": "Copiez ce lien", "No ratings yet": "Aucune note pour le moment", "Comments and ratings open shortly.": "Les commentaires et les notes ouvrent bientôt.", "Ratings open shortly.": "Les notes ouvrent bientôt.", "Thank you for rating.": "Merci pour votre note.", "Please try again later.": "Veuillez réessayer plus tard.", "Could not save your rating.": "Votre note n’a pas pu être enregistrée.", "Comments open shortly.": "Les commentaires ouvrent bientôt.", "Please enter your name and a comment.": "Veuillez saisir votre nom et un commentaire.", "Thank you. Your comment will appear once it has been reviewed.": "Merci. Votre commentaire apparaîtra après relecture.", "Could not post your comment.": "Votre commentaire n’a pas pu être publié.", " rating": " note", " ratings": " notes", "No comments yet. Be the first.": "Aucun commentaire pour le moment. Soyez le premier."};
  function T(s) { return LANG === 'fr' && FR[s] ? FR[s] : s; }
  var URL_ = 'https://medicabria.com/news/' + SLUG;
  var API = '/api/v1/public/articles/' + SLUG;
  var feedbackOn = false;

  document.querySelectorAll('[data-print]').forEach(function (b) { b.addEventListener('click', function () { window.print(); }); });
  document.querySelectorAll('[data-copy]').forEach(function (b) {
    b.addEventListener('click', function () {
      var u = b.getAttribute('data-copy') || URL_;
      (navigator.clipboard ? navigator.clipboard.writeText(u) : Promise.reject()).then(
        function () { b.textContent = T('Link copied'); }, function () { window.prompt(T('Copy this link'), u); });
    });
  });

  function q(sel) { return document.querySelector(sel); }
  function esc(s) { var d = document.createElement('div'); d.textContent = String(s == null ? '' : s); return d.innerHTML; }
  function stars(avg) { var n = Math.round(avg || 0), s = ''; for (var i = 1; i <= 5; i++) s += i <= n ? '★' : '☆'; return s; }
  function render(f) {
    var r = f.rating || {}, c = f.comments || [];
    if (q('[data-avg]')) q('[data-avg]').textContent = r.count ? Number(r.average).toFixed(1) : '–';
    if (q('[data-stars-static]')) q('[data-stars-static]').textContent = stars(r.average);
    if (q('[data-count]')) q('[data-count]').textContent = r.count ? r.count + (r.count === 1 ? T(' rating') : T(' ratings')) : T('No ratings yet');
    var box = q('[data-comments]');
    if (box) box.innerHTML = c.length ? c.map(function (x) {
      return '<article class="comment"><header><b>' + esc(x.name) + '</b><time>' + esc(new Date(x.createdAt).toLocaleDateString()) + '</time></header><p>' + esc(x.body) + '</p></article>';
    }).join('') : '<p class="muted">No comments yet. Be the first.</p>';
  }
  function load() {
    if (!SLUG || !q('#feedback')) return;
    fetch(API + '/feedback', { headers: { Accept: 'application/json' } }).then(function (r) {
      if (!r.ok) throw new Error(String(r.status)); return r.json();
    }).then(function (f) { feedbackOn = true; render(f); }).catch(function () {
      feedbackOn = false;
      var m = q('[data-comment-msg]'); if (m) m.textContent = T('Comments and ratings open shortly.');
    });
  }
  document.querySelectorAll('[data-star]').forEach(function (b) {
    b.addEventListener('mouseenter', function () {
      var v = +b.getAttribute('data-star');
      document.querySelectorAll('[data-star]').forEach(function (o) { o.classList.toggle('on', +o.getAttribute('data-star') <= v); });
    });
    b.addEventListener('click', function () {
      var msg = q('[data-rate-msg]');
      if (!feedbackOn) { msg.textContent = T('Ratings open shortly.'); return; }
      fetch(API + '/ratings', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ stars: +b.getAttribute('data-star') }) })
        .then(function (r) { msg.textContent = r.ok ? T('Thank you for rating.') : (r.status === 429 ? T('Please try again later.') : T('Could not save your rating.')); if (r.ok) load(); })
        .catch(function () { msg.textContent = T('Could not save your rating.'); });
    });
  });
  var form = q('[data-comment-form]');
  if (form) form.addEventListener('submit', function (e) {
    e.preventDefault();
    var msg = q('[data-comment-msg]'), d = new FormData(form);
    if (!feedbackOn) { msg.textContent = T('Comments open shortly.'); return; }
    var body = { name: String(d.get('name') || '').trim(), email: String(d.get('email') || '').trim() || null, body: String(d.get('body') || '').trim(), website: String(d.get('website') || '') };
    if (!body.name || body.body.length < 2) { msg.textContent = T('Please enter your name and a comment.'); return; }
    fetch(API + '/comments', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
      .then(function (r) { if (r.ok) { form.reset(); msg.textContent = T('Thank you. Your comment will appear once it has been reviewed.'); } else msg.textContent = r.status === 429 ? T('Please try again later.') : T('Could not post your comment.'); })
      .catch(function () { msg.textContent = T('Could not post your comment.'); });
  });
  load();
})();
