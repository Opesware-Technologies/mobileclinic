/* /news and /fr/actualites: filter sidebar. Without JavaScript every item stays listed.
   Facets come from data-* attributes on each card; the query string mirrors the filters (shareable, back button works). */
(function () {
  var form = document.querySelector('[data-filter-form]');
  if (!form) return;
  var me = document.currentScript;
  var labels = {};
  try { labels = JSON.parse(me.getAttribute('data-labels') || '{}'); } catch (err) { labels = {}; }
  var cards = Array.prototype.slice.call(document.querySelectorAll('.lcard'));
  var groups = ['type', 'aud', 'topic', 'country', 'read'];
  var multi = { type: 1, aud: 1, topic: 1, read: 1 };
  var details = document.querySelector('[data-filters]');
  var countEl = document.querySelector('[data-result-count]');
  var emptyEl = document.querySelector('[data-empty]');
  var activeEl = document.querySelector('[data-active-count]');
  var mq = window.matchMedia('(max-width: 900px)');
  if (mq.matches && details) details.removeAttribute('open');

  cards.forEach(function (c) {
    c._text = (c.textContent || '').toLowerCase();
    c._f = {};
    groups.forEach(function (g) { c._f[g] = (c.getAttribute('data-' + g) || '').split(/\s+/).filter(Boolean); });
  });

  function state() {
    var s = { q: (form.elements.q.value || '').trim().toLowerCase() };
    groups.forEach(function (g) {
      s[g] = Array.prototype.slice.call(form.querySelectorAll('input[name="' + g + '"]:checked'))
        .map(function (i) { return i.value; }).filter(Boolean);
    });
    return s;
  }
  function matches(c, s, skip) {
    if (s.q && c._text.indexOf(s.q) < 0) return false;
    for (var i = 0; i < groups.length; i++) {
      var g = groups[i];
      if (g === skip || !s[g].length) continue;
      var ok = false;
      for (var j = 0; j < s[g].length; j++) if (c._f[g].indexOf(s[g][j]) >= 0) { ok = true; break; }
      if (!ok) return false;
    }
    return true;
  }
  function apply(push) {
    var s = state(), shown = 0;
    cards.forEach(function (c) { var m = matches(c, s); c.hidden = !m; if (m) shown++; });
    form.querySelectorAll('[data-cnt]').forEach(function (el) {
      var p = el.getAttribute('data-cnt').split(':'), g = p[0], v = p[1], n = 0;
      cards.forEach(function (c) { if (c._f[g].indexOf(v) >= 0 && matches(c, s, g)) n++; });
      el.textContent = String(n);
      el.parentNode.classList.toggle('dim', n === 0);
    });
    if (countEl) countEl.textContent = (labels.results || '{n} / {t}').replace('{n}', shown).replace('{t}', cards.length);
    if (emptyEl) emptyEl.hidden = shown !== 0;
    var active = groups.reduce(function (a, g) { return a + s[g].length; }, 0) + (s.q ? 1 : 0);
    if (activeEl) activeEl.textContent = active ? String(active) : '';
    if (push !== false) {
      var qs = new URLSearchParams();
      if (s.q) qs.set('q', form.elements.q.value.trim());
      groups.forEach(function (g) { if (s[g].length) qs.set(g, s[g].join(',')); });
      var url = location.pathname + (qs.toString() ? '?' + qs.toString() : '');
      if (url !== location.pathname + location.search) history[push === 'replace' ? 'replaceState' : 'pushState'](null, '', url);
    }
  }
  function fromUrl() {
    var qs = new URLSearchParams(location.search);
    form.elements.q.value = qs.get('q') || '';
    groups.forEach(function (g) {
      var vals = (qs.get(g) || '').split(',').filter(Boolean);
      form.querySelectorAll('input[name="' + g + '"]').forEach(function (i) {
        i.checked = multi[g] ? vals.indexOf(i.value) >= 0 : (vals.length ? i.value === vals[0] : i.value === '');
      });
    });
    apply(false);
  }
  var timer;
  form.addEventListener('change', function () { apply(); });
  form.elements.q.addEventListener('input', function () { clearTimeout(timer); timer = setTimeout(function () { apply('replace'); }, 200); });
  form.querySelector('[data-clear]').addEventListener('click', function () {
    form.elements.q.value = '';
    form.querySelectorAll('input[type=checkbox]').forEach(function (i) { i.checked = false; });
    form.querySelectorAll('input[type=radio][value=""]').forEach(function (i) { i.checked = true; });
    apply();
  });
  var close = form.querySelector('[data-close]');
  if (close) close.addEventListener('click', function () {
    if (details) details.removeAttribute('open');
    var r = document.getElementById('results'); if (r) r.scrollIntoView({ behavior: 'smooth', block: 'start' });
  });
  window.addEventListener('popstate', fromUrl);
  fromUrl();
})();
