// Builds the NeuroSim documentation explorer: docs/src/*.md -> docs/*.html
// Usage: cd docs && npm install && npm run build
// Output is plain static HTML + assets/, viewable from disk (file://) or any static host.
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { marked } from 'marked';
import katex from 'katex';

const ROOT = dirname(fileURLToPath(import.meta.url));
const src = f => readFileSync(join(ROOT, 'src', f), 'utf8');

const DOCS = [
  { file: 'product-demo-guide.md', out: 'product-demo-guide.html', short: 'Product Demo Guide', kind: 'Product' },
  { file: 'technical-deep-dive.md', out: 'technical-deep-dive.html', short: 'Technical Deep Dive', kind: 'Technical' },
];
const DIAGRAMS = { architecture: src('architecture.svg') };

const esc = s => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const stripTags = s => s.replace(/<[^>]+>/g, '');
const decode = s => s.replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'");
const slug = s => decode(stripTags(s)).toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

function frontMatter(text) {
  const m = text.match(/^---\n([\s\S]*?)\n---\n/);
  const meta = {};
  if (m) for (const line of m[1].split('\n')) { const i = line.indexOf(':'); if (i > 0) meta[line.slice(0, i).trim()] = line.slice(i + 1).trim(); }
  return { meta, body: m ? text.slice(m[0].length) : text };
}

const toSeconds = t => { const [m, s] = t.replace('+', '').split(':').map(Number); return m * 60 + s; };

function render(doc) {
  const { meta, body } = frontMatter(src(doc.file));

  // 1. formulas -> native MathML (no fonts, works offline)
  const math = [];
  let md = body.replace(/```latex\n([\s\S]*?)```/g, (_, tex) => {
    math.push(katex.renderToString(tex.trim(), { displayMode: true, output: 'mathml', throwOnError: false }));
    return `\n@@MATH${math.length - 1}@@\n`;
  });

  let html = marked.parse(md, { gfm: true });

  // 2. math + diagrams
  html = html.replace(/<p>@@MATH(\d+)@@<\/p>/g, (_, i) => `<div class="formula">${math[+i]}</div>`);
  html = html.replace(/<!-- diagram:(\w+) -->/g, (_, name) =>
    `<figure class="diagram">${DIAGRAMS[name]}<figcaption>NeuroSim architecture · 2 tiers, 3 model levels, local models</figcaption></figure>`);

  // 3. headings with ids, timing badges, and the table of contents
  const toc = [];
  const seen = new Map();
  html = html.replace(/<h([23])>([\s\S]*?)<\/h\1>/g, (_, level, inner) => {
    const t = inner.match(/\((\d{1,2}:\d{2})–(\d{1,2}:\d{2}\+?)\)\s*$/);
    let id = slug(t ? inner.slice(0, t.index) : inner);   // anchors from the title, not the timing
    const n = (seen.get(id) || 0) + 1; seen.set(id, n); if (n > 1) id += '-' + n;
    let label = inner, attrs = '';
    if (t) {
      label = inner.slice(0, t.index).trim();
      attrs = ` data-start="${toSeconds(t[1])}" data-end="${toSeconds(t[2])}"`;
      inner = `${label} <span class="time">${t[1]}–${t[2]}</span>`;
    }
    toc.push({ level: +level, id, label: decode(stripTags(label)), time: t ? `${t[1]}–${t[2]}` : '' });
    return `<h${level} id="${id}"${attrs}><a class="anchor" href="#${id}" aria-label="Link to this section">#</a>${inner}</h${level}>`;
  });

  // 4. code blocks with language label + copy button
  html = html.replace(/<pre><code(?: class="language-(\w+)")?>([\s\S]*?)<\/code><\/pre>/g, (_, lang, code) =>
    `<div class="code"><div class="code-bar"><span>${lang || 'text'}</span><button class="copy" type="button">Copy</button></div><pre><code>${code}</code></pre></div>`);

  // 5. tables scroll horizontally on narrow screens
  html = html.replace(/<table>/g, '<div class="table-wrap"><table>').replace(/<\/table>/g, '</table></div>');

  // 6. interactive, remembered checklists
  let task = 0;
  html = html.replace(/<li><input (?:checked="" )?disabled="" type="checkbox">/g, () =>
    `<li class="task"><input type="checkbox" data-task="${doc.out}:${task++}">`);

  // 7. presenter cues (Do / Say / Show / Point at / Then)
  html = html.replace(/<p><strong>(Do|Say|Show|Point at|Then):<\/strong>/g, (_, cue) =>
    `<p class="cue cue-${cue.toLowerCase().replace(' ', '-')}"><strong>${cue}:</strong>`);

  const words = decode(stripTags(html)).split(/\s+/).filter(Boolean).length;
  return { meta, html, toc, words };
}

function tocHtml(toc) {
  let out = '<ul class="toc-list">';
  for (let i = 0; i < toc.length; i++) {
    const h = toc[i];
    if (h.level !== 2) continue;
    const kids = [];
    for (let j = i + 1; j < toc.length && toc[j].level === 3; j++) kids.push(toc[j]);
    out += `<li class="toc-item${kids.length ? ' has-kids open' : ''}" data-id="${h.id}">`;
    out += kids.length ? '<button class="caret" type="button" aria-label="Toggle subsections"></button>' : '<span class="caret-space"></span>';
    out += `<a href="#${h.id}">${esc(h.label)}</a>`;
    if (kids.length) {
      out += '<ul>';
      for (const k of kids) out += `<li class="toc-item" data-id="${k.id}"><a href="#${k.id}">${esc(k.label)}${k.time ? `<span class="toc-time">${k.time}</span>` : ''}</a></li>`;
      out += '</ul>';
    }
    out += '</li>';
  }
  return out + '</ul>';
}

function topbar(active) {
  const links = DOCS.map(d => `<a href="${d.out}"${d.out === active ? ' aria-current="page"' : ''}>${d.short}</a>`).join('');
  return `<header class="topbar">
  <button class="menu" type="button" aria-label="Open navigation">☰</button>
  <a class="brand" href="index.html"><span class="logo">◉</span> NeuroSim <span>Docs</span></a>
  <nav class="docnav">${links}</nav>
  ${active ? `<div class="search"><input id="search" type="search" placeholder="Search this guide" autocomplete="off" aria-label="Search this guide"><kbd>/</kbd><span id="search-count"></span></div>` : '<div class="search-spacer"></div>'}
  <button class="theme" type="button" aria-label="Toggle light and dark theme" title="Toggle theme">◐</button>
</header>`;
}

const head = title => `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title>
<link rel="stylesheet" href="assets/explorer.css">
<script>document.documentElement.dataset.theme = localStorage.getItem('neurosim-docs-theme') || 'auto';</script>
<script src="assets/explorer.js" defer></script>
</head>`;

const built = DOCS.map(d => ({ ...d, ...render(d) }));

for (const [i, d] of built.entries()) {
  const prev = built[i - 1], next = built[i + 1];
  const h2 = d.toc.filter(t => t.level === 2).length;
  const scenes = d.toc.filter(t => t.time).length;
  const page = `${head(d.meta.title)}
<body class="doc-page">
${topbar(d.out)}
<div class="layout">
  <aside class="sidebar" aria-label="Sections">
    <div class="side-head"><div class="side-kind">${d.kind}</div><div class="side-title">${esc(d.short)}</div></div>
    <nav class="toc">${tocHtml(d.toc)}</nav>
    <div class="side-foot">Source: <code>docs/src/${d.file}</code></div>
  </aside>
  <div class="scrim"></div>
  <main class="content">
    <article>
      <header class="doc-head">
        <div class="eyebrow">${d.kind} documentation</div>
        <h1>${esc(d.meta.title)}</h1>
        <p class="summary">${esc(d.meta.summary || '')}</p>
        <div class="chips">
          <span class="chip"><b>Audience</b> ${esc(d.meta.audience || '')}</span>
          <span class="chip"><b>Sections</b> ${h2}</span>
          ${scenes ? `<span class="chip"><b>Script</b> ${scenes} timed segments</span>` : ''}
          <span class="chip"><b>Reading time</b> ~${Math.max(1, Math.round(d.words / 200))} min</span>
          <span class="chip"><b>Updated</b> ${esc(d.meta.updated || '')}</span>
        </div>
      </header>
      ${d.html}
    </article>
    <nav class="pager">
      ${prev ? `<a class="prev" href="${prev.out}"><span>Previous</span>${prev.short}</a>` : '<a class="prev" href="index.html"><span>Back to</span>Docs home</a>'}
      ${next ? `<a class="next" href="${next.out}"><span>Next</span>${next.short}</a>` : '<a class="next" href="index.html"><span>Back to</span>Docs home</a>'}
    </nav>
  </main>
</div>
${scenes ? `<div class="presenter" id="presenter" hidden>
  <div class="p-row"><span class="p-label">Presenter timer</span><button class="p-close" type="button" aria-label="Close presenter timer">×</button></div>
  <div class="p-clock" id="p-clock">0:00</div>
  <div class="p-scene" id="p-scene">Press start when you begin</div>
  <div class="p-next" id="p-next"></div>
  <div class="p-bar"><div id="p-progress"></div></div>
  <div class="p-row"><button id="p-start" type="button">Start</button><button id="p-reset" type="button">Reset</button><label><input id="p-follow" type="checkbox" checked> follow</label></div>
</div>
<button class="presenter-toggle" type="button" id="presenter-toggle">◷ Presenter timer</button>` : ''}
</body>
</html>
`;
  writeFileSync(join(ROOT, d.out), page);
  console.log(`built ${d.out}: ${h2} sections, ${scenes} timed segments, ${d.words} words`);
}

// Landing page
const cards = built.map(d => `
  <a class="card" href="${d.out}">
    <div class="eyebrow">${d.kind}</div>
    <h2>${esc(d.short)}</h2>
    <p>${esc(d.meta.summary || '')}</p>
    <div class="card-meta"><span><b>For</b> ${esc(d.meta.audience || '')}</span><span>~${Math.max(1, Math.round(d.words / 200))} min read</span></div>
    <ol>${d.toc.filter(t => t.level === 2).map(t => `<li>${esc(t.label)}</li>`).join('')}</ol>
    <span class="open">Open guide →</span>
  </a>`).join('');

writeFileSync(join(ROOT, 'index.html'), `${head('NeuroSim Docs')}
<body class="home-page">
${topbar(null)}
<main class="home">
  <section class="hero">
    <div class="eyebrow">NeuroSim documentation</div>
    <h1>Demo and understand the brain-emulation lab</h1>
    <p>NeuroSim emulates a brain at three linked levels (spiking neurons, a 15-region whole-brain model and a thought stream) coupled through brain chemistry, with a local AI that explains each run. Pick the guide for your audience.</p>
  </section>
  <section class="cards">${cards}</section>
  <section class="home-foot">
    <p>These pages are generated from <code>docs/src/*.md</code>. To rebuild after editing: <code>cd docs &amp;&amp; npm install &amp;&amp; npm run build</code>. The product itself: <code>README.md</code> and <code>BLUEPRINT.md</code> at the repository root.</p>
  </section>
</main>
</body>
</html>
`);
console.log('built index.html');
