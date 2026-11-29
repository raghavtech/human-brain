// NeuroSim documentation explorer — navigation, search, checklists, presenter timer.
(() => {
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const root = document.documentElement;

  // ---------- theme ----------
  const isDark = () => root.dataset.theme === 'dark' ||
    (root.dataset.theme === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  $('.theme')?.addEventListener('click', () => {
    root.dataset.theme = isDark() ? 'light' : 'dark';
    localStorage.setItem('neurosim-docs-theme', root.dataset.theme);
  });

  const article = $('article');
  if (!article) return;               // landing page: nothing else to wire

  // ---------- mobile navigation ----------
  $('.menu')?.addEventListener('click', () => document.body.classList.toggle('nav-open'));
  $('.scrim')?.addEventListener('click', () => document.body.classList.remove('nav-open'));
  $$('.toc a').forEach(a => a.addEventListener('click', () => document.body.classList.remove('nav-open')));

  // ---------- collapsible tree ----------
  $$('.toc .caret').forEach(c => c.addEventListener('click', () => c.parentElement.classList.toggle('open')));

  // ---------- scroll spy ----------
  const headings = $$('h2[id], h3[id]', article);
  const tocItem = id => $(`.toc-item[data-id="${CSS.escape(id)}"]`);
  let activeId = null;
  const setActive = id => {
    if (id === activeId) return;
    activeId = id;
    $$('.toc-item.active').forEach(el => el.classList.remove('active'));
    const item = tocItem(id);
    if (!item) return;
    item.classList.add('active');
    item.closest('.has-kids')?.classList.add('open');
    const box = $('.sidebar'), r = item.getBoundingClientRect(), b = box.getBoundingClientRect();
    if (r.top < b.top + 60 || r.bottom > b.bottom - 40) item.scrollIntoView({ block: 'center' });
  };
  const spy = () => {
    let current = headings[0]?.id;
    for (const h of headings) { if (h.getBoundingClientRect().top < 120) current = h.id; else break; }
    if (current) setActive(current);
  };
  addEventListener('scroll', spy, { passive: true });
  spy();

  // ---------- copy buttons ----------
  $$('.copy').forEach(btn => btn.addEventListener('click', async () => {
    const code = btn.closest('.code').querySelector('code').innerText;
    try { await navigator.clipboard.writeText(code); } catch {
      const t = document.createElement('textarea'); t.value = code; document.body.append(t); t.select(); document.execCommand('copy'); t.remove();
    }
    btn.textContent = 'Copied'; btn.classList.add('done');
    setTimeout(() => { btn.textContent = 'Copy'; btn.classList.remove('done'); }, 1400);
  }));

  // ---------- checklists remembered per browser ----------
  $$('input[data-task]').forEach(box => {
    const key = 'neurosim-docs-task:' + box.dataset.task;
    box.checked = localStorage.getItem(key) === '1';
    box.closest('li').classList.toggle('checked', box.checked);
    box.addEventListener('change', () => {
      localStorage.setItem(key, box.checked ? '1' : '0');
      box.closest('li').classList.toggle('checked', box.checked);
    });
  });

  // ---------- search ----------
  const input = $('#search'), count = $('#search-count');
  const sections = headings.map((h, i) => {
    let text = h.textContent;
    for (let n = h.nextElementSibling; n && !(n.matches('h2') || (h.tagName === 'H3' && n.matches('h3'))); n = n.nextElementSibling) text += ' ' + n.textContent;
    return { id: h.id, level: h.tagName === 'H2' ? 2 : 3, text: text.toLowerCase(), index: i };
  });
  let marks = [], markIdx = -1;

  const clearMarks = () => {
    $$('mark.hit', article).forEach(m => m.replaceWith(document.createTextNode(m.textContent)));
    article.normalize();
    marks = []; markIdx = -1;
  };
  const highlight = q => {
    const walker = document.createTreeWalker(article, NodeFilter.SHOW_TEXT, {
      acceptNode: n => n.parentElement.closest('svg, math, .anchor, .code-bar, script') || !n.nodeValue.toLowerCase().includes(q)
        ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT,
    });
    const nodes = []; while (walker.nextNode()) nodes.push(walker.currentNode);
    for (const node of nodes) {
      const text = node.nodeValue, lower = text.toLowerCase(), frag = document.createDocumentFragment();
      let pos = 0, i;
      while ((i = lower.indexOf(q, pos)) !== -1) {
        frag.append(text.slice(pos, i));
        const m = document.createElement('mark'); m.className = 'hit'; m.textContent = text.slice(i, i + q.length);
        frag.append(m); marks.push(m); pos = i + q.length;
      }
      frag.append(text.slice(pos)); node.replaceWith(frag);
    }
  };
  const filterToc = q => {
    const hit = new Set(sections.filter(s => !q || s.text.includes(q)).map(s => s.id));
    $$('.toc-item').forEach(li => {
      const own = hit.has(li.dataset.id), child = $$('.toc-item', li).some(c => hit.has(c.dataset.id));
      li.classList.toggle('dim', !!q && !own && !child);
      if (q && child) li.classList.add('open');
    });
  };
  const goTo = i => {
    if (!marks.length) return;
    marks[markIdx]?.classList.remove('current');
    markIdx = (i + marks.length) % marks.length;
    marks[markIdx].classList.add('current');
    marks[markIdx].scrollIntoView({ block: 'center' });
    count.textContent = `${markIdx + 1} of ${marks.length}`;
  };
  let timer;
  input?.addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(() => {
      const q = input.value.trim().toLowerCase();
      clearMarks(); filterToc(q);
      if (q.length < 2) { count.textContent = ''; return; }
      highlight(q);
      count.textContent = marks.length ? `${marks.length} match${marks.length > 1 ? 'es' : ''}` : 'no matches';
    }, 120);
  });
  input?.addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); goTo(markIdx + (e.shiftKey ? -1 : 1)); }
    if (e.key === 'Escape') { input.value = ''; input.dispatchEvent(new Event('input')); input.blur(); }
  });
  addEventListener('keydown', e => {
    if (e.key === '/' && document.activeElement !== input && !e.metaKey && !e.ctrlKey) { e.preventDefault(); input?.focus(); }
  });

  // ---------- presenter timer (pages with timed script segments) ----------
  const scenes = $$('h3[data-start]', article).map(h => ({ el: h, start: +h.dataset.start, end: +h.dataset.end,
    title: h.childNodes[1]?.textContent.trim() || h.textContent }));
  const panel = $('#presenter'), toggle = $('#presenter-toggle');
  if (!scenes.length || !panel) return;

  const fmt = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`;
  const total = scenes.at(-1).end;
  let running = false, elapsed = 0, startedAt = 0, tick = null, lastScene = -1;

  const update = () => {
    const now = running ? elapsed + (Date.now() - startedAt) / 1000 : elapsed;
    const idx = scenes.findIndex(s => now >= s.start && now < s.end);
    const cur = idx === -1 ? (now >= total ? scenes.length - 1 : 0) : idx;
    $('#p-clock').textContent = fmt(now);
    $('#p-clock').classList.toggle('over', now > total);
    $('#p-scene').textContent = now > total ? `Over time by ${fmt(now - total)}` : scenes[cur].title;
    const next = scenes[cur + 1];
    $('#p-next').textContent = next && now <= total ? `Next at ${fmt(next.start)}: ${next.title}` : '';
    $('#p-progress').style.width = `${Math.min(100, (now / total) * 100)}%`;
    if (cur !== lastScene && (running || now > 0)) {
      scenes.forEach(s => s.el.classList.remove('now'));
      scenes[cur].el.classList.add('now');
      if ($('#p-follow').checked && running) scenes[cur].el.scrollIntoView({ behavior: 'smooth', block: 'start' });
      lastScene = cur;
    }
  };
  $('#p-start').addEventListener('click', () => {
    if (running) { elapsed += (Date.now() - startedAt) / 1000; running = false; clearInterval(tick); $('#p-start').textContent = 'Resume'; }
    else { startedAt = Date.now(); running = true; tick = setInterval(update, 250); $('#p-start').textContent = 'Pause'; }
    update();
  });
  $('#p-reset').addEventListener('click', () => {
    running = false; clearInterval(tick); elapsed = 0; lastScene = -1;
    scenes.forEach(s => s.el.classList.remove('now'));
    $('#p-start').textContent = 'Start'; $('#p-scene').textContent = 'Press start when you begin'; update();
  });
  toggle.addEventListener('click', () => { panel.hidden = false; toggle.hidden = true; });
  $('.p-close').addEventListener('click', () => { panel.hidden = true; toggle.hidden = false; });
})();
