'use strict';
// Makes the PDFs in this folder from the Markdown docs, so they can be read without GitHub:
//   node docs/make-pdfs.js
// Each .md becomes a GitHub-looking HTML page, which Microsoft Edge (or Chrome) prints to PDF.
// No packages needed: the small Markdown reader below knows what these docs use (headings, paragraphs, lists,
// tables, code, links, bold/italic, rules, and the README's fold-out <details> sections, which print opened).
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFileSync } = require('child_process');

const ROOT = path.join(__dirname, '..');
const REPO = 'https://github.com/Mitsumashi/Nevatch';
const VERSION = fs.readFileSync(path.join(ROOT, 'VERSION'), 'utf8').trim();
const DOCS = [
  { md: 'README.md', pdf: 'Nevatch - README.pdf', title: 'Nevatch - README' },
  { md: 'CHANGELOG.md', pdf: 'Nevatch - Changelog.pdf', title: 'Nevatch - Changelog' },
  { md: 'docker/README-DOCKER.md', pdf: 'Nevatch Server - Docker.pdf', title: 'Nevatch Server - Docker' },
  { md: 'android/README.md', pdf: 'Nevatch for Android.pdf', title: 'Nevatch for Android' },
];

// ---------- Markdown ----------

const esc = s => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

// Links that work in a PDF: repo paths go to GitHub, "#section" stays in the page.
function href(target, mdFile) {
  if (/^(https?:|mailto:)/.test(target) || target.startsWith('#')) return target;
  const resolved = path.posix.normalize(path.posix.join(path.posix.dirname(mdFile), target));
  if (resolved.startsWith('../')) return REPO + '/' + resolved.replace(/^(\.\.\/)+/, ''); // ../../releases/latest
  return `${REPO}/blob/main/${resolved}`;
}

function inline(text, mdFile) {
  const codes = [];
  let s = text.replace(/`([^`]+)`/g, (_, c) => `\u0000${codes.push(c) - 1}\u0000`);
  s = esc(s);
  s = s.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (_, label, target) => `<a href="${esc(href(target, mdFile))}">${label}</a>`);
  s = s.replace(/(^|[\s(])(https?:\/\/[^\s)<]+)/g, '$1<a href="$2">$2</a>');
  s = s.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  s = s.replace(/(^|[^*\w])\*([^*\s][^*]*?)\*(?=[^*\w]|$)/g, '$1<em>$2</em>');
  s = s.replace(/\u0000(\d+)\u0000/g, (_, i) => `<code>${esc(codes[+i])}</code>`);
  return s;
}

const slug = t => t.toLowerCase().replace(/<[^>]+>/g, '').replace(/[^\w\s-]/g, '').trim().replace(/\s+/g, '-');

function render(md, mdFile) {
  const lines = md.replace(/\r\n/g, '\n').replace(/__VERSION__/g, VERSION).split('\n');
  const out = [];
  let i = 0;
  const isBlockStart = l => /^(#{1,6} |```|\s*([-*]|\d+\.) |\||---\s*$|<\/?details>|<summary>)/.test(l);

  // A list (and its nested lists), starting at line i with the given indent.
  function list(indent) {
    const ordered = /^\s*\d+\. /.test(lines[i]);
    const items = [];
    while (i < lines.length) {
      const m = /^(\s*)([-*]|\d+\.) (.*)$/.exec(lines[i]);
      if (!m || m[1].length < indent) break;
      if (m[1].length > indent) { items[items.length - 1].children.push(list(m[1].length)); continue; }
      const item = { text: [m[3]], children: [] };
      items.push(item);
      i++;
      // Continuation lines (indented text, not a new item).
      while (i < lines.length && lines[i].trim() && !/^\s*([-*]|\d+\.) /.test(lines[i]) && /^\s+/.test(lines[i])) {
        if (/^\s*```/.test(lines[i])) { item.children.push(code()); continue; }
        item.text.push(lines[i].trim());
        i++;
      }
      while (i < lines.length && !lines[i].trim() && /^\s+([-*]|\d+\.) /.test(lines[i + 1] || '')) i++;
    }
    const tag = ordered ? 'ol' : 'ul';
    return `<${tag}>` + items.map(it => `<li>${inline(it.text.join(' '), mdFile)}${it.children.join('')}</li>`).join('') + `</${tag}>`;
  }

  function code() {
    const indent = /^(\s*)/.exec(lines[i])[1].length;
    i++;
    const body = [];
    while (i < lines.length && !/^\s*```/.test(lines[i])) body.push(lines[i++].slice(indent));
    i++;
    return `<pre><code>${esc(body.join('\n'))}</code></pre>`;
  }

  while (i < lines.length) {
    const l = lines[i];
    let m;
    if (!l.trim() || l.trim() === '<details>' || l.trim() === '</details>') { i++; continue; }
    if ((m = /^<summary>(?:<b>)?(.*?)(?:<\/b>)?<\/summary>$/.exec(l.trim()))) {
      out.push(`<h3 id="${slug(m[1])}">${inline(m[1], mdFile)}</h3>`);
      i++;
    } else if ((m = /^(#{1,6}) (.*)$/.exec(l))) {
      const n = m[1].length;
      out.push(`<h${n} id="${slug(m[2])}">${inline(m[2], mdFile)}</h${n}>`);
      i++;
    } else if (/^\s*```/.test(l)) {
      out.push(code());
    } else if (/^---\s*$/.test(l)) {
      out.push('<hr>');
      i++;
    } else if (/^\|/.test(l)) {
      const rows = [];
      while (i < lines.length && /^\|/.test(lines[i])) rows.push(lines[i++]);
      const cells = r => r.trim().replace(/^\||\|$/g, '').split('|').map(c => c.trim());
      const head = cells(rows[0]), body = rows.slice(2).map(cells);
      out.push('<table><thead><tr>' + head.map(c => `<th>${inline(c, mdFile)}</th>`).join('') + '</tr></thead><tbody>' +
        body.map(r => '<tr>' + r.map(c => `<td>${inline(c, mdFile)}</td>`).join('') + '</tr>').join('') + '</tbody></table>');
    } else if (/^\s*([-*]|\d+\.) /.test(l)) {
      out.push(list(/^(\s*)/.exec(l)[1].length));
    } else {
      const para = [];
      while (i < lines.length && lines[i].trim() && !isBlockStart(lines[i])) para.push(lines[i++].trim());
      out.push(`<p>${inline(para.join(' '), mdFile)}</p>`);
    }
  }
  return out.join('\n');
}

// ---------- page and PDF ----------

const CSS = `
@page { size: A4; margin: 18mm 16mm; }
body { font-family: "Segoe UI", -apple-system, Helvetica, Arial, sans-serif; font-size: 10.5pt; line-height: 1.55; color: #1f2328; }
h1 { font-size: 20pt; margin: 0 0 14px; padding-bottom: 6px; border-bottom: 2px solid #4b6cd8; }
h2 { font-size: 14pt; margin: 26px 0 10px; padding-bottom: 4px; border-bottom: 1px solid #d0d7de; }
h3 { font-size: 12pt; margin: 20px 0 8px; }
h1, h2, h3 { page-break-after: avoid; }
p { margin: 0 0 10px; }
a { color: #0969da; text-decoration: none; }
strong { font-weight: 600; }
code { font-family: Consolas, "Cascadia Mono", monospace; font-size: 9pt; background: #eff1f3; padding: 1px 5px; border-radius: 4px; }
pre { background: #f6f8fa; border-radius: 6px; padding: 10px 12px; white-space: pre-wrap; word-break: break-all; page-break-inside: avoid; }
pre code { background: none; padding: 0; }
ul, ol { margin: 0 0 10px; padding-left: 26px; }
li { margin: 2px 0; }
li > ul, li > ol, li > pre { margin-top: 4px; }
table { border-collapse: collapse; margin: 4px 0 14px; page-break-inside: avoid; }
th, td { border: 1px solid #d0d7de; padding: 5px 10px; text-align: left; vertical-align: top; }
th { background: #f6f8fa; font-weight: 600; }
hr { border: 0; border-top: 1px solid #d0d7de; margin: 22px 0; }
`;

function findBrowser() {
  const candidates = [
    path.join(process.env['ProgramFiles(x86)'] || '', 'Microsoft/Edge/Application/msedge.exe'),
    path.join(process.env.ProgramFiles || '', 'Microsoft/Edge/Application/msedge.exe'),
    path.join(process.env.ProgramFiles || '', 'Google/Chrome/Application/chrome.exe'),
    path.join(process.env.LOCALAPPDATA || '', 'Google/Chrome/Application/chrome.exe'),
    '/usr/bin/microsoft-edge', '/usr/bin/google-chrome', '/usr/bin/chromium',
  ];
  const found = candidates.find(p => p && fs.existsSync(p));
  if (!found) throw new Error('Microsoft Edge or Google Chrome is needed to print the PDFs.');
  return found;
}

const browser = findBrowser();
const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'nevatch-docs-'));
try {
  for (const doc of DOCS) {
    const md = fs.readFileSync(path.join(ROOT, doc.md), 'utf8');
    const html = `<!doctype html><html><head><meta charset="utf-8"><title>${esc(doc.title)}</title><style>${CSS}</style></head>` +
      `<body>${render(md, doc.md)}</body></html>`;
    const page = path.join(temp, doc.pdf.replace(/\.pdf$/, '.html'));
    fs.writeFileSync(page, html);
    const pdf = path.join(__dirname, doc.pdf);
    execFileSync(browser, ['--headless', '--disable-gpu', '--no-pdf-header-footer', `--user-data-dir=${path.join(temp, 'profile')}`,
      `--print-to-pdf=${pdf}`, 'file:///' + page.replace(/\\/g, '/')], { stdio: 'ignore', timeout: 120000 });
    console.log(`✓ docs/${doc.pdf} (${Math.round(fs.statSync(pdf).size / 1024)} KB)`);
  }
} finally {
  fs.rmSync(temp, { recursive: true, force: true });
}
