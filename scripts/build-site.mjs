#!/usr/bin/env node
/**
 * 生成 VaultFlow 独立官网与文档站（纯静态，无外部依赖）。
 * 用法：node scripts/build-site.mjs
 * 输入：docs/*.md、README.md
 * 输出：site/index.html、site/docs/index.html、site/docs/<slug>.html、site/assets/*
 */
import { readFileSync, writeFileSync, mkdirSync, readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';

const ROOT = resolve(process.cwd());
const SITE = join(ROOT, 'site');
const DOCS = join(ROOT, 'docs');
const VERSION = JSON.parse(readFileSync(join(ROOT, 'package.json'), 'utf8')).version;
const DISCUSSIONS_URL = 'https://github.com/shmilylyp/VaultFlow/discussions';
const TARGET = process.env.VAULTFLOW_SITE_TARGET || 'standalone';
if (!['standalone', 'pages'].includes(TARGET)) throw new Error('未知的官网部署目标：' + TARGET);
// 桌面端与移动端独立发行，以已公开且验收的安装包版本生成链接。
const DESKTOP_VERSION = '1.4.0';
const APK_VERSION = '1.4.1';
const RELEASE_ASSETS = `https://github.com/shmilylyp/VaultFlow/releases/download/v${DESKTOP_VERSION}`;
const CLOUD_URL = TARGET === 'pages' ? '/VaultFlow/mobile/#/pages/auth/index' : '/app/#/pages/auth/index';
const APK_URL = `https://github.com/shmilylyp/VaultFlow/releases/download/v${APK_VERSION}/VaultFlow_${APK_VERSION}_android.apk`;
const SERVER_NOTICE = TARGET === 'pages' ? '<p>使用 GitHub Pages 手机版须先连接自己的 HTTPS 墨流服务端，再登录或读取笔记。</p>' : '';

const GROUPS = [
  { title: '快速上手', slugs: ['USER_GUIDE', 'APK_GUIDE', 'SYSTEM_OVERVIEW', 'REMOTE_AND_FEATURES', 'RELEASE_NOTES'] },
  { title: 'AI 与 MCP', slugs: ['BYOK', 'MCP', 'EXTERNAL_AI', 'BILLING_AND_WORKFLOW'] },
  { title: '部署与运维', slugs: ['DEPLOYMENT', 'ENTITLEMENT_AND_OPERATIONS', 'CODE_SIGNING', 'POST_RELEASE'] },
  { title: '开发与合规', slugs: ['DEVELOPER', 'API', 'PRIVACY', 'TERMS', 'COMPLIANCE_AND_ECOSYSTEM', 'LAUNCH_KIT'] },
];

const TITLES = {
  USER_GUIDE: '使用指南', APK_GUIDE: 'APK 安装与注册教程', SYSTEM_OVERVIEW: '系统总览', REMOTE_AND_FEATURES: '远程同步与功能',
  RELEASE_NOTES: '版本说明', BYOK: '自定义 AI 账号', MCP: 'MCP 接入', DEVELOPER: '开发者文档',
  EXTERNAL_AI: '外部 AI 接入', BILLING_AND_WORKFLOW: '计费与工作流',
  DEPLOYMENT: '部署指南', ENTITLEMENT_AND_OPERATIONS: '权益与运维',
  CODE_SIGNING: '代码签名', POST_RELEASE: '发布后清单', API: 'API 参考',
  PRIVACY: '隐私政策', TERMS: '用户服务协议',
  COMPLIANCE_AND_ECOSYSTEM: '合规、剪藏与官网说明', LAUNCH_KIT: '免费放量首发素材',
};

function escapeHtml(s) {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function inline(text) {
  return escapeHtml(text)
    .replace(/`([^`]+)`/g, '<code>$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/\[([^\]]+)\]\(([^)]+)\)/g, (_, label, href) => {
      const target = href.endsWith('.md')
        ? `./${href.replace(/\.md$/, '.html')}`
        : href.startsWith('http') ? href : href;
      return `<a href="${escapeHtml(target)}">${label}</a>`;
    });
}

function renderMarkdown(md) {
  const lines = md.split(/\r?\n/);
  const out = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    if (line.trim().startsWith('```')) {
      const lang = line.trim().slice(3).trim();
      const code = [];
      i += 1;
      while (i < lines.length && !lines[i].trim().startsWith('```')) code.push(lines[i++]);
      i += 1;
      out.push(`<div class="code-wrap"><div class="code-bar"><span>${escapeHtml(lang || 'text')}</span><button type="button" onclick="copyCode(this)">复制</button></div><pre><code>${escapeHtml(code.join('\n'))}</code></pre></div>`);
      continue;
    }
    if (/^\s*\|/.test(line) && i + 1 < lines.length && /^\s*\|[\s:|-]+\|?\s*$/.test(lines[i + 1])) {
      const cells = (l) => l.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((c) => c.trim());
      const head = cells(line);
      i += 2;
      const rows = [];
      while (i < lines.length && /^\s*\|/.test(lines[i])) rows.push(cells(lines[i++]));
      out.push('<div class="table-wrap"><table><thead><tr>' + head.map((c) => `<th>${inline(c)}</th>`).join('') +
        '</tr></thead><tbody>' + rows.map((r) => '<tr>' + r.map((c) => `<td>${inline(c)}</td>`).join('') + '</tr>').join('') +
        '</tbody></table></div>');
      continue;
    }
    const h = line.match(/^(#{1,4})\s+(.*)$/);
    if (h) {
      const level = h[1].length;
      const id = 's-' + h[2].replace(/[^\w\u4e00-\u9fa5]+/g, '-').toLowerCase();
      out.push(`<h${level} id="${id}">${inline(h[2])}</h${level}>`);
      i += 1;
      continue;
    }
    if (/^\s*---+\s*$/.test(line)) { out.push('<hr>'); i += 1; continue; }
    if (/^\s*>\s?/.test(line)) {
      const quote = [];
      while (i < lines.length && /^\s*>\s?/.test(lines[i])) quote.push(lines[i++].replace(/^\s*>\s?/, ''));
      out.push(`<blockquote>${quote.map((q) => `<p>${inline(q)}</p>`).join('')}</blockquote>`);
      continue;
    }
    if (/^\s*[-*]\s+/.test(line)) {
      const items = [];
      while (i < lines.length && /^\s*[-*]\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*[-*]\s+/, ''));
      out.push('<ul>' + items.map((it) => `<li>${inline(it)}</li>`).join('') + '</ul>');
      continue;
    }
    if (/^\s*\d+\.\s+/.test(line)) {
      const items = [];
      while (i < lines.length && /^\s*\d+\.\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*\d+\.\s+/, ''));
      out.push('<ol>' + items.map((it) => `<li>${inline(it)}</li>`).join('') + '</ol>');
      continue;
    }
    if (!line.trim()) { i += 1; continue; }
    const para = [];
    while (i < lines.length && lines[i].trim() && !/^(#{1,4}\s|\s*[-*]\s|\s*\d+\.\s|\s*>|\s*```|\s*---+\s*$|\s*\|)/.test(lines[i])) {
      para.push(lines[i++]);
    }
    out.push(`<p>${inline(para.join(' '))}</p>`);
  }
  return out.join('\n');
}

const CSS = `:root{--sky-0:#e6f4fc;--sky-1:#f1f9fd;--sky-2:#f8fcfe;--sea:#2b90a3;--sea-deep:#1d6d7e;--sea-soft:#e2f3f7;--sky:#5aa8d8;--leaf:#4b9d72;--leaf-deep:#2f7a57;--ink:#1e3a46;--ink-2:#3d5c69;--ink-3:#6b8b99;--ink-4:#93aeb8;--line:#d7eaf2;--line-strong:#c2dfe9;--sheet:#ffffff;--mist:#eaf5fa;--font-display:'Noto Serif SC','Songti SC',Georgia,serif;--font-mono:ui-monospace,SFMono-Regular,Consolas,monospace}
*{box-sizing:border-box}html{scroll-behavior:smooth}body{margin:0;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif;color:var(--ink);background:var(--sky-1);line-height:1.75;-webkit-font-smoothing:antialiased}
a{color:var(--sea);text-decoration:none}a:hover{text-decoration:underline}
.topbar{position:sticky;top:0;z-index:20;background:rgba(255,255,255,.86);backdrop-filter:blur(12px);border-bottom:1px solid var(--line)}
.topbar-in{max-width:1140px;margin:0 auto;padding:12px 24px;display:flex;align-items:center;gap:12px}
.brand{display:flex;align-items:center;gap:10px;font-weight:700;color:var(--ink);font-size:16px}
.brand img{width:30px;height:30px;border-radius:8px}
.brand small{display:block;font-weight:400;font-size:10px;color:var(--ink-4);letter-spacing:.08em}
.nav{display:flex;gap:18px;margin-left:auto;font-size:13px;color:var(--ink-2)}
.nav a{color:var(--ink-2)}.nav a:hover{color:var(--sea)}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:6px;padding:10px 18px;border-radius:10px;font-size:13px;font-weight:600;border:1px solid transparent;cursor:pointer;transition:.16s}
.topbar-in .btn{white-space:nowrap;flex:none}
.btn.primary{background:linear-gradient(135deg,#3aa6b8,#2b90a3);color:#fff;box-shadow:0 4px 14px rgba(43,144,163,.22)}
.btn.primary:hover{transform:translateY(-1px);box-shadow:0 6px 18px rgba(43,144,163,.3);text-decoration:none}
.btn.ghost{background:var(--sheet);border-color:var(--line-strong);color:var(--ink-2)}
.btn.ghost:hover{border-color:var(--sea);color:var(--sea-deep);text-decoration:none}
.btn.cloud{background:var(--sea-deep);color:#fff;border-color:var(--sea-deep)}
.btn.cloud:hover{background:var(--sea);border-color:var(--sea);color:#fff;text-decoration:none}
.choose-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:20px}
.choose-card{display:flex;flex-direction:column;align-items:flex-start;gap:12px;padding:28px}
.choose-card .eyebrow{margin-bottom:2px}
.choose-card h3{margin:0;font-family:var(--font-display);font-size:22px}
.choose-card .btn{margin-top:auto}
.choose-card ul{margin:4px 0 0;padding-left:18px;font-size:13px;color:var(--ink-2);line-height:1.9}
@media(max-width:860px){.choose-grid{grid-template-columns:1fr}}
.wrap{max-width:1140px;margin:0 auto;padding:0 24px}
.hero{padding:72px 0 48px;background:linear-gradient(160deg,#d6edfa 0%,#e6f4fc 38%,#f1f9fd 72%,#eef8f2 100%);overflow:hidden}
.hero-grid{display:grid;grid-template-columns:1.05fr .95fr;gap:36px;align-items:center}
.eyebrow{display:inline-block;padding:4px 12px;border:1px solid var(--line-strong);border-radius:20px;background:rgba(255,255,255,.7);color:var(--sea-deep);font-family:var(--font-mono);font-size:11px;letter-spacing:.1em}
.hero h1{font-family:var(--font-display);font-size:clamp(30px,4vw,44px);line-height:1.35;margin:18px 0 12px;color:var(--ink)}
.hero h1 em{font-style:normal;color:var(--sea)}
.hero p{font-size:15px;color:var(--ink-2);max-width:540px;margin:0 0 24px}
.cta{display:flex;flex-wrap:wrap;gap:10px}
.badges{display:flex;flex-wrap:wrap;gap:8px;margin-top:24px}
.badge{padding:5px 11px;border-radius:20px;background:rgba(255,255,255,.8);border:1px solid var(--line);font-size:11px;color:var(--ink-3)}
.demo-card{background:var(--sheet);border:1px solid var(--line);border-radius:18px;padding:16px;box-shadow:0 18px 46px rgba(43,144,163,.14)}
.demo-card img{width:100%;display:block;border-radius:12px}
.demo-cap{display:flex;justify-content:space-between;align-items:center;margin-top:10px;font-size:11px;color:var(--ink-3)}
section.block{padding:64px 0}
section.alt{background:var(--sky-2);border-top:1px solid var(--line);border-bottom:1px solid var(--line)}
.sec-head{text-align:center;margin-bottom:36px}
.sec-head .eyebrow{margin-bottom:10px}
.sec-head h2{font-family:var(--font-display);font-size:28px;margin:0 0 8px;color:var(--ink)}
.sec-head p{margin:0;color:var(--ink-3);font-size:13px}
.cards{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:18px}
.card{background:var(--sheet);border:1px solid var(--line);border-radius:14px;padding:22px;box-shadow:0 6px 20px rgba(43,144,163,.06)}
.card .icon{width:36px;height:36px;border-radius:10px;background:var(--sea-soft);color:var(--sea-deep);display:flex;align-items:center;justify-content:center;font-weight:700;margin-bottom:12px}
.card h3{margin:0 0 6px;font-size:16px}
.card p{margin:0;font-size:12.5px;color:var(--ink-3)}
.download-cards .card{display:flex;flex-direction:column;align-items:flex-start;gap:12px}
.download-cards .btn{margin-top:auto;white-space:normal}
.pricing{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:18px;align-items:stretch}
.plan{background:var(--sheet);border:1px solid var(--line);border-radius:16px;padding:26px;display:flex;flex-direction:column}
.plan.featured{border:2px solid var(--sea);box-shadow:0 14px 36px rgba(43,144,163,.14);position:relative}
.plan.featured::after{content:'最受欢迎';position:absolute;top:-12px;right:20px;padding:3px 11px;border-radius:20px;background:var(--sea);color:#fff;font-size:10px}
.plan h3{margin:0 0 4px;font-size:18px}
.plan .desc{font-size:12px;color:var(--ink-3);margin:0 0 16px}
.price{font-family:var(--font-display);font-size:34px;color:var(--ink);margin-bottom:14px}
.price small{font-size:12px;color:var(--ink-4);font-family:inherit}
.plan ul{list-style:none;padding:0;margin:0 0 22px;flex:1}
.plan li{font-size:12.5px;color:var(--ink-2);padding:6px 0 6px 22px;position:relative}
.plan li::before{content:'✓';position:absolute;left:0;color:var(--leaf-deep);font-weight:700}
.faq{max-width:820px;margin:0 auto}
details{background:var(--sheet);border:1px solid var(--line);border-radius:12px;padding:14px 18px;margin-bottom:10px}
summary{cursor:pointer;font-weight:600;font-size:14px}
details p{margin:10px 0 0;font-size:12.5px;color:var(--ink-3)}
.community{display:grid;grid-template-columns:1fr 300px;gap:24px;align-items:center;background:linear-gradient(135deg,#e4f4fa,#eef8f2);border:1px solid var(--line);border-radius:18px;padding:30px}
.community h3{margin:0 0 8px;font-size:20px}
.community p{margin:0 0 14px;font-size:13px;color:var(--ink-2)}
.qr-placeholder{background:var(--sheet);border:1px dashed var(--line-strong);border-radius:14px;min-height:180px;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;padding:20px;color:var(--ink-4);font-size:12px}
footer{border-top:1px solid var(--line);padding:28px 0;color:var(--ink-4);font-size:12px}
.foot-in{display:flex;flex-wrap:wrap;gap:14px;justify-content:space-between}
/* docs */
.doc-layout{display:grid;grid-template-columns:250px minmax(0,1fr);max-width:1140px;margin:0 auto;padding:28px 24px 60px;gap:32px}
.sidebar{position:sticky;top:70px;align-self:start;max-height:calc(100vh - 90px);overflow-y:auto;background:var(--sheet);border:1px solid var(--line);border-radius:14px;padding:16px}
.sidebar input{width:100%;padding:8px 10px;border:1px solid var(--line-strong);border-radius:8px;margin-bottom:12px;font:inherit;font-size:12px}
.sidebar h4{margin:14px 0 6px;font-family:var(--font-mono);font-size:10px;letter-spacing:.12em;color:var(--ink-4)}
.sidebar a{display:block;padding:6px 9px;border-radius:8px;font-size:12.5px;color:var(--ink-2)}
.sidebar a:hover,.sidebar a.active{background:var(--sea-soft);color:var(--sea-deep);text-decoration:none;font-weight:600}
.doc-body{background:var(--sheet);border:1px solid var(--line);border-radius:16px;padding:32px 38px;min-width:0}
.doc-body h1{font-family:var(--font-display);margin-top:0;color:var(--ink);font-size:27px}
.doc-body h2{margin-top:32px;padding-bottom:6px;border-bottom:1px solid var(--line);font-size:19px;color:var(--sea-deep)}
.doc-body h3{font-size:15px;margin-top:22px}
.doc-body p,.doc-body li{font-size:13.5px;color:var(--ink-2)}
.doc-body code{font-family:var(--font-mono);font-size:12px;background:var(--mist);padding:2px 5px;border-radius:5px;color:var(--sea-deep)}
.code-wrap{border:1px solid var(--line);border-radius:10px;overflow:hidden;margin:14px 0}
.code-bar{display:flex;justify-content:space-between;align-items:center;background:var(--mist);padding:6px 12px;font-family:var(--font-mono);font-size:10px;color:var(--ink-3)}
.code-bar button{border:0;background:transparent;color:var(--sea);cursor:pointer;font-size:11px}
.code-wrap pre{margin:0;padding:14px;overflow-x:auto;background:#f8fcfd}
.code-wrap pre code{background:transparent;padding:0;color:var(--ink)}
.table-wrap{overflow-x:auto;margin:14px 0}
table{border-collapse:collapse;width:100%;font-size:12.5px}
th,td{border:1px solid var(--line);padding:8px 10px;text-align:left}
th{background:var(--mist);color:var(--ink-2)}
blockquote{margin:14px 0;padding:10px 16px;border-left:3px solid var(--sky);background:var(--sky-2);color:var(--ink-2);font-size:13px}
blockquote p{margin:4px 0}
.doc-index{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:14px}
.download-primary{max-width:920px;margin:0 auto}
.auto-card{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:14px;padding:22px 26px;border-color:#bfe3e8;background:linear-gradient(120deg,#e9f7fa,#f3fbf6)}
.auto-card h3{margin:0 0 6px}
.auto-card p{margin:0}
.install-help,.more-versions{margin-top:12px;padding:12px 16px;border:1px solid var(--line);border-radius:10px;background:var(--sheet)}
.install-help summary,.more-versions summary{cursor:pointer;font-size:12.5px;color:var(--sea-deep);font-weight:600}
.install-help p{margin:8px 0;font-size:12px;color:var(--ink-2)}
.install-help p.small{color:var(--ink-3);font-size:11px}
@media(max-width:1080px){.brand small{display:none}.nav{gap:12px}}
@media(max-width:860px){.hero-grid,.pricing,.community,.doc-layout,.app-grid{grid-template-columns:1fr}.sidebar{position:static}.doc-body{padding:22px}.nav,.top-cloud{display:none}.topbar-in{padding:10px 14px;gap:8px}.topbar-in .btn{padding:8px 12px;font-size:12px}.brand small{display:none}.brand{font-size:14px}}
.app-grid{display:grid;grid-template-columns:1.25fr .75fr;gap:18px}
.app-card{padding:26px;display:flex;flex-direction:column;align-items:flex-start;gap:10px}
.app-card h3{margin:0;font-family:var(--font-display);font-size:21px}
.app-card ul{margin:2px 0 0;padding-left:18px;font-size:13px;color:var(--ink-2);line-height:1.9}
.app-card .btn{margin-top:auto}
.app-meta{font-size:11px;color:var(--ink-4);font-family:var(--font-mono)}
`;

function layout(title, content, extraScript = '', depth = 0) {
  const p = depth === 0 ? '' : '../';
  return `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${escapeHtml(title)} · VaultFlow</title>
<link rel="icon" href="${p}assets/icon.png">
<link rel="stylesheet" href="${p}assets/site.css"></head><body>
<header class="topbar"><div class="topbar-in">
<a class="brand" href="${p}index.html"><img src="${p}assets/icon.png" alt="VaultFlow"><span>VaultFlow<small>墨流 · 离线可用 · 存在本机的笔记工作台</small></span></a>
<nav class="nav"><a href="${p}index.html">首页</a><a href="${p}index.html#start">使用方式</a><a href="${p}index.html#app">手机 App</a><a href="${p}docs/USER_GUIDE.html">使用说明</a><a href="${p}docs/index.html">全部文档</a><a href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">讨论区</a></nav>
<a class="btn cloud top-cloud" href="${CLOUD_URL}">云端使用</a><a class="btn ghost" href="${p}index.html#downloads">下载电脑版</a><a class="btn primary" id="topAppBtn" href="${p}index.html#app">下载 App</a>
</div></header>
${content}
<footer><div class="wrap foot-in"><span>VaultFlow · 墨流 v${VERSION} · 离线可用 · 存在本机</span><span><a href="${p}docs/PRIVACY.html">隐私政策</a> · <a href="${p}docs/TERMS.html">用户协议</a> · <a href="${p}docs/DEVELOPER.html">开发者文档</a> · <a href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">讨论区</a> · <a href="https://github.com/shmilylyp/VaultFlow">开源仓库</a></span></div></footer>
<script>function copyCode(btn){const t=btn.closest('.code-wrap').querySelector('code').innerText;navigator.clipboard.writeText(t).then(()=>{btn.textContent='已复制';setTimeout(()=>btn.textContent='复制',1500)})}${extraScript}</script>
</body></html>`;
}

function sidebarHtml(activeSlug, prefix = './') {
  const filter = `<input id="docSearch" placeholder="筛选文档…" oninput="filterDocs(this.value)">`;
  const groups = GROUPS.map((g) => {
    const links = g.slugs.filter((s) => readdirSync(DOCS).includes(s + '.md'))
      .map((s) => `<a href="${prefix}${s}.html" data-name="${escapeHtml((TITLES[s] || s) + ' ' + s).toLowerCase()}" class="${s === activeSlug ? 'active' : ''}">${escapeHtml(TITLES[s] || s)}</a>`)
      .join('');
    return `<h4>${g.title}</h4>${links}`;
  }).join('');
  return `<aside class="sidebar">${filter}${groups}</aside>`;
}

const DOC_FILTER_JS = `function filterDocs(q){q=q.trim().toLowerCase();document.querySelectorAll('.sidebar a[data-name]').forEach(a=>{a.style.display=!q||a.dataset.name.includes(q)?'':'none'});document.querySelectorAll('.sidebar h4').forEach(h=>{let n=h.nextElementSibling,c=0;while(n&&n.tagName==='A'){if(n.style.display!=='none')c++;n=n.nextElementSibling}h.style.display=c?'':'none'})}`;

// 1. 官网首页（极简：自动识别下载 + 四块价值说明）
const landing = `<section class="hero"><div class="wrap hero-grid">
<div>
<span class="eyebrow">VAULTFLOW · v${VERSION} · 打开就能写</span>
<h1>让散落的灵感，<br><em>汇成可复用的知识流</em></h1>
<p>打开就能写，断网也不丢。笔记先存在自己的电脑上，需要时再备份或同步到手机；想让 AI 帮忙整理、把文章排好版发出去，也都在同一个地方。</p>
<div class="cta"><a class="btn primary" href="#start">选择使用方式</a><a class="btn cloud" href="${CLOUD_URL}">云端使用 · 注册登录</a><a class="btn ghost" href="#app">下载手机 App</a></div>
<div class="badges"><span class="badge">免登录直接写</span><span class="badge">离线可用 · 存在本机</span><span class="badge">一键备份</span><span class="badge">三档全免费</span></div>
</div>
<div class="demo-card">
<img src="assets/workflow-demo.svg" alt="30 秒核心工作流演示动图">
<div class="demo-cap"><span>30 秒核心工作流演示 · 自动循环</span><span>记下来 → AI 整理 → 排版发布</span></div>
</div>
</div></section>

<section class="block" id="start"><div class="wrap">
<div class="sec-head"><span class="eyebrow">HOW TO START</span><h2>选择适合你的使用方式</h2><p>电脑本地免登录直接写，云端注册登录后随处可用</p></div>
<div class="choose-grid">
<div class="card choose-card">
<span class="eyebrow">本地电脑版 · 免登录</span>
<h3>下载到电脑上使用</h3>
<p>打开就能写，断网也不丢。笔记先存在自己的电脑上，一键备份或按需连接手机同步。</p>
<ul><li>无需注册，安装即用</li><li>Windows / macOS 安装包，自动识别系统</li><li>完整写作、AI 整理、排版发布能力</li></ul>
<a class="btn primary" href="#downloads">下载电脑版（v${DESKTOP_VERSION}）</a>
</div>
<div class="card choose-card">
<span class="eyebrow">云端网页版 · 需注册登录</span>
<h3>在浏览器里直接使用</h3>
<p>注册账号后在浏览器打开云端笔记，手机与电脑都能访问；Android 提供 APK 安装包，鸿蒙手机可「添加到桌面」像 APP 一样全屏使用。</p>
<ul><li>邮箱验证码注册 / 登录，笔记多端同步</li><li>Android 直接下载 APK 安装，无需注册开发者账号</li><li>鸿蒙 / iPhone 可添加到桌面全屏使用</li><li>随手速记、拍照识图、录音转文字</li></ul>
<a class="btn cloud" href="${CLOUD_URL}">注册登录 · 开始云端使用</a>
</div>
</div></div></section>

<section class="block alt" id="app"><div class="wrap">
<div class="sec-head"><span class="eyebrow">MOBILE APP</span><h2>手机 App 下载</h2><p>Android 直接下载 APK 安装；鸿蒙与 iPhone 可添加到桌面全屏使用，无需注册开发者账号</p></div>
<div class="app-grid">
<div class="card app-card">
<span class="eyebrow">Android · APK 安装包</span>
<h3>把墨流装到手机里</h3>
<p>下载后直接安装，打开用邮箱验证码注册登录，笔记与电脑端自动同步；支持随手速记、拍照识图、录音转文字。</p>
<ul><li>Android 7.0 及以上 · v${APK_VERSION} 自签名正式包</li><li>包名 com.vaultflow.mobile · 图标与电脑版统一</li><li>无需注册任何开发者账号或签名证书</li></ul>
<a class="btn primary" id="appApkBtn" href="${APK_URL}">下载 Android APK (v${APK_VERSION})</a>
<p class="app-meta">若提示「未知来源应用」，允许安装即可 · <a href="docs/APK_GUIDE.html">查看安装与注册教程 →</a></p>
</div>
<div class="card app-card">
<span class="eyebrow">鸿蒙 / iPhone · 添加到桌面</span>
<h3>像 App 一样全屏使用</h3>
<p>HarmonyOS NEXT（鸿蒙 5+）不支持 APK，iPhone 也不安装 APK；打开云端版后在浏览器菜单选「添加到桌面 / 主屏幕」即可。</p>
<ul><li>HarmonyOS 4 及以下可直接安装左侧 APK</li><li>邮箱验证码注册登录，笔记保存在云端账号</li><li>无需下载 HAP、无需额外证书</li></ul>
<a class="btn cloud" href="${CLOUD_URL}">打开云端版 · 注册登录</a>
${SERVER_NOTICE}
</div>
</div></div></section>

<section class="block" id="downloads"><div class="wrap">
<div class="sec-head"><h2>电脑版下载与安装</h2><p>自动识别你的设备，点一个按钮即可下载（v${DESKTOP_VERSION}）</p></div>
<div class="download-primary">
<div class="card auto-card">
<h3 id="autoTitle">正在识别你的设备…</h3>
<p id="autoDesc">若未自动识别，可在下方「更多版本与校验」手动选择。</p>
<a class="btn primary" id="autoDownloadBtn" href="#moreDownloads">查看全部版本</a>
</div>
<details class="install-help" id="installHelp" hidden>
<summary>系统提示「无法打开 / 已保护你的电脑」？点开看放行步骤</summary>
<div id="installHelpWin" hidden>
<p>Windows：双击安装包后若出现蓝色提示，点「更多信息」→「仍要运行」，按向导完成安装即可。</p>
</div>
<div id="installHelpMac" hidden>
<p>macOS：打开 .dmg 后若提示「来自身份不明的开发者」，到「系统设置 → 隐私与安全性」点「仍要打开」；也可按住 Control 键点按安装包选择「打开」。</p>
</div>
<div id="installHelpHarmony" hidden>
<p>鸿蒙手机：点「打开鸿蒙版 · 注册登录」后，在浏览器菜单选「添加到桌面」，确认后从桌面图标全屏启动；首次使用需邮箱验证码注册登录，笔记保存在云端账号。</p>
</div>
<div id="installHelpAndroid" hidden>
<p>Android：下载 APK 后点开安装，若提示「禁止安装未知来源应用」，在弹窗中进入设置并允许该浏览器/文件管理器安装未知应用，再返回安装即可。安装后首次打开用邮箱验证码注册登录。</p>
</div>
<p class="small">安装使用 APK <strong>无需注册任何开发者账号</strong>；电脑版接入正式代码签名后，系统放行提示会自动消失。<a href="docs/APK_GUIDE.html">APK 安装、打包与注册教程 →</a></p>
</details>
<details class="more-versions" id="moreDownloads">
<summary>更多版本与校验（其他架构、Android APK、鸿蒙 / 手机版、浏览器扩展、校验信息）</summary>
<div class="cards download-cards" style="margin-top:16px">
<div class="card"><h3>Windows 电脑版</h3><p>Intel / AMD 64 位电脑</p><a class="btn ghost" href="${RELEASE_ASSETS}/VaultFlow_${DESKTOP_VERSION}_x64-setup.exe">下载安装包 (.exe)</a></div>
<div class="card"><h3>macOS · M 系列芯片</h3><p>Apple Silicon Mac</p><a class="btn ghost" href="${RELEASE_ASSETS}/VaultFlow_${DESKTOP_VERSION}_aarch64.dmg">下载安装包 (.dmg)</a></div>
<div class="card"><h3>macOS · Intel 芯片</h3><p>Intel Mac</p><a class="btn ghost" href="${RELEASE_ASSETS}/VaultFlow_${DESKTOP_VERSION}_x64.dmg">下载安装包 (.dmg)</a></div>
<div class="card"><h3>Android 手机版 · APK 安装包</h3><p>Android 7.0 及以上直接安装，图标与电脑版统一；首次打开用邮箱验证码注册登录，笔记保存在云端账号，支持拍照识图与录音转文字。无需注册开发者账号。</p><a class="btn primary" href="${APK_URL}">下载 APK (v${APK_VERSION})</a><p><a href="docs/APK_GUIDE.html">查看安装与注册教程 →</a></p></div>
<div class="card"><h3>鸿蒙手机 · 可安装网页版</h3><p>HarmonyOS NEXT 不支持 APK，浏览器打开后「添加到桌面」即像 APP 一样全屏启动；HarmonyOS 4 及以下可直接安装上方 Android APK。</p><a class="btn cloud" href="${CLOUD_URL}">打开鸿蒙版 · 注册登录</a><p>步骤：打开页面 → 浏览器菜单「添加到桌面」→ 从桌面图标进入，邮箱验证码登录即可同步笔记。</p></div>
<div class="card"><h3>iPhone / iPad · 云端网页版</h3><p>注册登录后在 Safari 直接使用，笔记保存在云端账号；Safari 分享 → 添加到主屏幕即可全屏启动。</p><a class="btn cloud" href="${CLOUD_URL}">注册登录 · 打开云端版</a></div>
<div class="card"><h3>Chrome / Edge 剪藏扩展</h3><p>下载解压后在浏览器扩展管理页启用「开发者模式」，加载已解压目录。</p><a class="btn ghost" href="downloads/VaultFlow_${VERSION}_web-clipper.zip">下载扩展 ZIP</a></div>
<div class="card"><h3>其他系统与校验</h3><p>Linux 与其他电脑架构的安装包正在验收；文件校验信息随签名正式版在发布页提供。</p><a class="btn ghost" href="https://github.com/shmilylyp/VaultFlow/releases">查看正式发布页</a></div>
</div>
</details>
</div></div></section>

<section class="block"><div class="wrap"><div class="sec-head"><span class="eyebrow">WHY VAULTFLOW</span><h2>四件最常做的事，都变简单了</h2><p>不用配置，打开就能开始</p></div><div class="cards">
<div class="card"><div class="icon">01</div><h3>离线可写</h3><p>打开就能记，断网照常写。内容先存在这台电脑上，随时导出带走，不把笔记交给别人。</p></div>
<div class="card"><div class="icon">02</div><h3>手机电脑同步</h3><p>电脑写完手机接着看，出门用手机速记、拍照识图、录音转文字，多端自动保持一致。</p></div>
<div class="card"><div class="icon">03</div><h3>AI 帮整理</h3><p>总结、扩写、润色、翻译，还能直接问「我的笔记里关于 XX 写了什么」，回答标出出处可跳回原文。</p></div>
<div class="card"><div class="icon">04</div><h3>一键导出</h3><p>整本打包成 ZIP 或 Markdown 备份；也能排好公众号 / 知乎 / 掘金 / CSDN 的版式，复制即发。</p></div>
</div></div></section>

<section class="block alt"><div class="wrap"><div class="sec-head"><span class="eyebrow">FREE TIERS</span><h2>三档免费体验</h2><p>暂不收费，填一份 5 题以内问卷即可限时领码；零额外采购，自带模型 Key 即可跑通</p></div><div class="pricing">
<div class="plan"><h3>FREE_BASE · 本地基础</h3><p class="desc">零配置离线起步</p><div class="price">¥0<small> / 永久免费</small></div><ul>
<li>离线写作、目录与标签、本地文件</li><li>Obsidian / flomo 导入与全量导出</li><li>多平台排版预览与复制</li><li>自定义 AI 账号与基础笔记检索</li><li>桌面端一键更新</li></ul><a class="btn ghost" href="https://github.com/shmilylyp/VaultFlow/releases/tag/v${DESKTOP_VERSION}">免费下载使用</a></div>
<div class="plan featured"><h3>CLAUDE_TRIAL · 连接外部 AI</h3><p class="desc">让常用 AI 工具直接读写你的笔记</p><div class="price">¥0<small> / 限时领码</small></div><ul>
<li>包含 FREE_BASE 全部能力</li><li>完整笔记读写与知识库问答能力</li><li>外部 AI 工具授权与接入指引</li><li>接入自己的 AI 账号（费用自理）</li><li>浏览器剪藏与 AI 总结</li></ul><a class="btn primary" href="#community">免费体验 / 限时领码</a></div>
<div class="plan"><h3>FREE_PRO · 多端同步试用</h3><p class="desc">手机电脑保持同一批笔记</p><div class="price">¥0<small> / 限时试用</small></div><ul>
<li>包含 CLAUDE_TRIAL 全部能力</li><li>多种云同步方式限时试用（代码仓库 / 网盘 / 对象存储）</li><li>冲突双栏对比三选一，绝不静默覆盖</li><li>多设备远程连接与自动同步</li><li>设备绑定上限 3 台，可自助解绑</li></ul><a class="btn ghost" href="#community">免费体验 / 限时领码</a></div>
</div>
<p style="max-width:860px;margin:20px auto 0;text-align:center;font-size:12px;color:var(--ink-3)">领码问卷仅收集邮箱/昵称与使用场景标签；遥测仅上报枚举事件、耗时与错误码，<strong>绝不采集笔记正文、附件内容或 AI 密钥</strong>。详见 <a href="docs/PRIVACY.html#s-3-脱敏遥测与领码问卷">隐私政策 · 脱敏遥测</a> 与 <a href="docs/PRIVACY.html#s-5-账号注销与彻底删除">注销与撤回入口</a>。</p>
</div></section>

<section class="block"><div class="wrap"><div class="sec-head"><span class="eyebrow">FAQ</span><h2>常见问题</h2></div><div class="faq">
<details open><summary>不联网能用吗？数据存在哪里？</summary><p>能。笔记先写在自己的电脑上，离线照常用；只有主动开启云同步后才会另有远端副本。随时可以「一键备份」带走 Markdown 与附件。</p></details>
<details><summary>云端网页版怎么登录？和电脑版是同一批笔记吗？</summary><p>点首页「云端使用」进入浏览器版，用邮箱验证码注册或登录即可，笔记保存在你的云端账号。桌面端登录同一账号并在「云同步与备份」开启同步后，即可与云端/手机端保持一致；也可以只使用电脑本地版，完全不注册。</p></details>
<details open><summary>下载安装 Android APK 需要注册什么？</summary><p><strong>不需要注册任何开发者账号，也不需要证书</strong>。下载 APK 直接安装，首次打开用邮箱验证码注册/登录云端笔记账号即可（不想注册可继续使用免登录的电脑本地版）。只有自己用 DCloud 打原生包或上架应用市场时，才需要 DCloud 账号、软著与 App 备案等资质。完整步骤见 <a href="docs/APK_GUIDE.html">APK 安装、打包与注册教程</a>。</p></details>
<details><summary>鸿蒙手机能装 APK 吗？</summary><p>HarmonyOS 4 / EMUI 及更早版本兼容 Android APK，可直接安装上方 APK；HarmonyOS NEXT（鸿蒙 5 及以上）不再兼容 APK，请用鸿蒙自带浏览器打开云端版并「添加到桌面」，即可从桌面图标全屏启动，无需 HAP 或额外证书。首次打开均用邮箱验证码注册登录，笔记保存在云端账号。</p></details>
<details><summary>用自己的 AI 账号和官方额度有什么区别？</summary><p>接入自己的 AI 账号：在设置里选服务商、粘贴密钥、测试连接即可，密钥加密保存；官方额度：提供有限免费体验，用完可继续用自己的账号。第三方模型费用都由服务商直接结算。</p></details>
<details><summary>如何免费领取 CLAUDE_TRIAL / FREE_PRO 体验码？</summary><p>在桌面端「设置 → 权益与许可」或下方交流群填写 5 题以内问卷（使用场景、主客户端、批次码等标签），系统按批次幂等下发 <code>FREE-BASE</code> / <code>CLAUDE-TRIAL</code> / <code>FREE-PRO</code> 兑换码；激活后绑定设备指纹（默认上限 3 台），过期自动降级为 <code>FREE_BASE</code>，不收取任何费用。</p></details>
<details><summary>会收集哪些数据？可以关闭或删除吗？</summary><p>默认仅上报 6 类枚举事件（<code>app_start</code>、<code>license_activated</code>、<code>sync_result</code>、<code>clip_result</code>、<code>publish_result</code>、<code>mcp_call</code>）、耗时与错误码，保留 90 天后自动清理，不含笔记正文、附件与密钥。可在「设置 → 账号与隐私」关闭遥测并一键复制脱敏诊断日志；账号注销入口见 <a href="docs/PRIVACY.html#s-5-账号注销与彻底删除">隐私政策 · 账号注销与彻底删除</a>。</p></details>
<details><summary>公众号排版能直接发布吗？</summary><p>VaultFlow 生成各平台内联样式 HTML 并保存草稿，粘贴到对应平台后台即可发布；我们不代持平台账号凭据，避免账号安全风险。发布前会跑长度/图片/外链/内容安全检查。</p></details>
<details><summary>支持哪些内容平台与剪藏来源？</summary><p>排版与草稿覆盖微信公众号、知乎、掘金、CSDN；剪藏插件支持网页文章、微信公众号、X/即刻帖子。</p></details>
<details><summary>如何满足小程序审核与隐私合规？</summary><p>服务端提供本地敏感词库与微信 msg_sec_check v2 双模式，登录/AI/分享/评论/发布均需同意协议并经内容安全审核；支持密码 + DELETE 二次确认彻底注销账号。</p></details>
<details><summary>macOS 和 Windows 安装被系统拦截怎么办？</summary><p>在上方下载区点开「系统提示无法打开？点开看放行步骤」，按 Windows 或 macOS 的两步临时放行即可正常安装；接入正式签名后提示会自动消失。</p></details>
</div></div></section>

<section class="block alt" id="community"><div class="wrap"><div class="community">
<div><span class="eyebrow">COMMUNITY · 限时领码</span><h3>墨流用户讨论区</h3><p>在讨论区提出使用问题、功能建议、查看版本公告并分享写作经验。交流剪藏与发布工作流、领取 <code>FREE_BASE</code> / <code>CLAUDE_TRIAL</code> / <code>FREE_PRO</code> 免费体验码，并反馈使用感受。</p>
<div class="cta"><a class="btn primary" href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">进入讨论区 / 领码交流</a><a class="btn ghost" href="https://github.com/shmilylyp/VaultFlow/issues/new" target="_blank" rel="noopener">提交问题 / 需求 ↗</a><a class="btn ghost" href="docs/PRIVACY.html#s-3-脱敏遥测与领码问卷">遥测与隐私说明</a></div>
<p style="margin-top:12px;font-size:11px;color:var(--ink-4)">微信群二维码由运营者在 <code>site/assets/community-qr.png</code> 放置后自动展示；未放置时显示此处占位。</p></div>
<div class="qr-placeholder" id="communityQr"><strong>用户交流群</strong><span>将群二维码放到<br>site/assets/community-qr.png</span></div>
</div></div></section>`;

// 2. 30 秒核心工作流演示动图（纯 SVG 动画，30s 循环，无外链依赖）
const demoSvg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 720 420" width="720" height="420" role="img" aria-label="VaultFlow 30 秒核心工作流演示">
<defs>
<linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#e4f4fb"/><stop offset="0.6" stop-color="#f1f9fd"/><stop offset="1" stop-color="#eaf7f0"/></linearGradient>
<linearGradient id="sea" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#5aa8d8"/><stop offset="1" stop-color="#2b90a3"/></linearGradient>
<filter id="sh" x="-20%" y="-20%" width="140%" height="140%"><feDropShadow dx="0" dy="6" stdDeviation="8" flood-color="#2b90a3" flood-opacity="0.14"/></filter>
<style>
  .t{font-family:'PingFang SC','Microsoft YaHei',sans-serif;fill:#1e3a46}
  .m{font-family:'PingFang SC','Microsoft YaHei',sans-serif;fill:#6b8b99;font-size:11px}
  .code{font-family:Consolas,monospace;fill:#2b90a3;font-size:10px}
  .scene{opacity:0;animation:cycle 30s linear infinite}
  .s1{animation-delay:0s}.s2{animation-delay:7.5s}.s3{animation-delay:15s}.s4{animation-delay:22.5s}
  @keyframes cycle{0%,2%{opacity:0}4%,22%{opacity:1}24%,100%{opacity:0}}
  .bar{transform-origin:40px 396px;animation:grow 30s linear infinite}
  @keyframes grow{from{transform:scaleX(0)}to{transform:scaleX(1)}}
  .flow{stroke-dasharray:6 6;animation:dash 1.2s linear infinite}
  @keyframes dash{to{stroke-dashoffset:-12}}
  .pulse{animation:pulse 2.2s ease-in-out infinite}
  @keyframes pulse{0%,100%{opacity:.35}50%{opacity:1}}
</style>
</defs>
<rect width="720" height="420" rx="18" fill="url(#bg)"/>
<text x="40" y="42" class="t" font-size="17" font-weight="700">VaultFlow · 30 秒核心工作流</text>
<text x="40" y="62" class="m">本地优先 · AI 总结 · 剪藏与 MCP · 多平台发布</text>
<g fill="none" stroke="#c2dfe9" stroke-width="1.5"><path class="flow" d="M170 240 H230 M390 240 H450"/></g>
<!-- Scene 1 -->
<g class="scene s1">
<rect x="40" y="92" width="640" height="270" rx="14" fill="#fff" filter="url(#sh)"/>
<rect x="40" y="92" width="640" height="38" rx="14" fill="#eaf5fa"/><text x="60" y="116" class="t" font-size="13" font-weight="600">01 · 本地 Markdown 工作台（离线可用）</text>
<rect x="62" y="148" width="150" height="188" rx="10" fill="#f1f9fd" stroke="#d7eaf2"/><text x="76" y="170" class="m">笔记本 / 标签</text><rect x="76" y="184" width="110" height="8" rx="4" fill="#b9dce9"/><rect x="76" y="204" width="90" height="8" rx="4" fill="#cfe6ef"/><rect x="76" y="224" width="120" height="8" rx="4" fill="#cfe6ef"/><rect x="76" y="244" width="100" height="8" rx="4" fill="#cfe6ef"/>
<rect x="226" y="148" width="260" height="188" rx="10" fill="#fff" stroke="#d7eaf2"/><text x="244" y="178" class="t" font-size="15" font-weight="700">从一次灵感开始</text><rect x="244" y="196" width="220" height="6" rx="3" fill="#d7eaf2"/><rect x="244" y="214" width="196" height="6" rx="3" fill="#d7eaf2"/><rect x="244" y="232" width="212" height="6" rx="3" fill="#d7eaf2"/><rect x="244" y="250" width="168" height="6" rx="3" fill="#d7eaf2"/><rect x="244" y="276" width="120" height="22" rx="10" fill="url(#sea)"/><text x="262" y="291" fill="#fff" font-size="10">自动保存到本机</text>
<rect x="500" y="148" width="158" height="188" rx="10" fill="#f7fbfd" stroke="#d7eaf2"/><text x="514" y="170" class="m">大纲 / 关联</text><rect x="514" y="186" width="120" height="7" rx="3" fill="#cfe6ef"/><rect x="514" y="206" width="96" height="7" rx="3" fill="#cfe6ef"/><rect x="514" y="226" width="128" height="7" rx="3" fill="#cfe6ef"/>
</g>
<!-- Scene 2 -->
<g class="scene s2">
<rect x="40" y="92" width="640" height="270" rx="14" fill="#fff" filter="url(#sh)"/>
<rect x="40" y="92" width="640" height="38" rx="14" fill="#eaf5fa"/><text x="60" y="116" class="t" font-size="13" font-weight="600">02 · AI 总结与知识库问答（BYOK / 托管双轨）</text>
<rect x="62" y="148" width="250" height="188" rx="10" fill="#f1f9fd" stroke="#d7eaf2"/><text x="78" y="174" class="m">提问</text><text x="78" y="204" class="t" font-size="12">「帮我总结这周的要点」</text><rect x="78" y="226" width="210" height="6" rx="3" fill="#d7eaf2"/><rect x="78" y="244" width="180" height="6" rx="3" fill="#d7eaf2"/>
<circle cx="352" cy="242" r="24" fill="url(#sea)" class="pulse"/><text x="340" y="248" fill="#fff" font-size="18">✦</text>
<rect x="396" y="148" width="262" height="188" rx="10" fill="#fff" stroke="#d7eaf2"/><text x="412" y="174" class="t" font-size="12" font-weight="600">带来源引用的回答</text><rect x="412" y="192" width="228" height="6" rx="3" fill="#b9dce9"/><rect x="412" y="210" width="206" height="6" rx="3" fill="#b9dce9"/><rect x="412" y="228" width="218" height="6" rx="3" fill="#b9dce9"/><text x="412" y="264" class="code">来源 [1] 笔记标题 · [2] 剪藏</text><rect x="412" y="284" width="104" height="24" rx="10" fill="#e2f3f7"/><text x="426" y="300" class="code">内容安全已审</text>
</g>
<!-- Scene 3 -->
<g class="scene s3">
<rect x="40" y="92" width="640" height="270" rx="14" fill="#fff" filter="url(#sh)"/>
<rect x="40" y="92" width="640" height="38" rx="14" fill="#eaf5fa"/><text x="60" y="116" class="t" font-size="13" font-weight="600">03 · 浏览器剪藏 + MCP 工作流</text>
<rect x="62" y="148" width="180" height="188" rx="10" fill="#f1f9fd" stroke="#d7eaf2"/><text x="78" y="174" class="m">剪藏来源</text><text x="78" y="204" class="t" font-size="11">微信公众号文章</text><text x="78" y="232" class="t" font-size="11">X / 即刻帖子</text><text x="78" y="260" class="t" font-size="11">任意网页</text>
<rect x="266" y="148" width="190" height="188" rx="10" fill="#fff" stroke="#d7eaf2"/><text x="282" y="174" class="m">Web Clipper</text><rect x="282" y="192" width="156" height="6" rx="3" fill="#b9dce9"/><rect x="282" y="210" width="140" height="6" rx="3" fill="#b9dce9"/><rect x="282" y="228" width="150" height="6" rx="3" fill="#b9dce9"/><rect x="282" y="256" width="120" height="24" rx="10" fill="url(#sea)"/><text x="298" y="272" fill="#fff" font-size="10">AI 生成 Markdown 摘要</text>
<rect x="480" y="148" width="178" height="188" rx="10" fill="#f7fbfd" stroke="#d7eaf2"/><text x="496" y="174" class="m">MCP / PAT</text><text x="496" y="202" class="code">create_note</text><text x="496" y="224" class="code">summarize_content</text><text x="496" y="246" class="code">knowledge_ask</text><text x="496" y="284" class="m">WorkBuddy · Cursor</text>
</g>
<!-- Scene 4 -->
<g class="scene s4">
<rect x="40" y="92" width="640" height="270" rx="14" fill="#fff" filter="url(#sh)"/>
<rect x="40" y="92" width="640" height="38" rx="14" fill="#eaf5fa"/><text x="60" y="116" class="t" font-size="13" font-weight="600">04 · 四平台一键排版与草稿推送</text>
<g>
<rect x="62" y="152" width="132" height="162" rx="11" fill="#f1f9fd" stroke="#c2dfe9"/><text x="82" y="186" class="t" font-size="13" font-weight="600">微信公众号</text><text x="82" y="212" class="m">内联样式</text><rect x="82" y="232" width="90" height="7" rx="3" fill="#b9dce9"/><rect x="82" y="250" width="74" height="7" rx="3" fill="#cfe6ef"/><rect x="82" y="276" width="70" height="22" rx="10" fill="#e2f3f7"/><text x="93" y="291" class="code">草稿 ✓</text>
<rect x="208" y="152" width="132" height="162" rx="11" fill="#f1f9fd" stroke="#c2dfe9"/><text x="228" y="186" class="t" font-size="13" font-weight="600">知乎</text><text x="228" y="212" class="m">外链检测</text><rect x="228" y="232" width="90" height="7" rx="3" fill="#b9dce9"/><rect x="228" y="250" width="74" height="7" rx="3" fill="#cfe6ef"/><rect x="228" y="276" width="70" height="22" rx="10" fill="#e2f3f7"/><text x="239" y="291" class="code">草稿 ✓</text>
<rect x="354" y="152" width="132" height="162" rx="11" fill="#f1f9fd" stroke="#c2dfe9"/><text x="374" y="186" class="t" font-size="13" font-weight="600">掘金</text><text x="374" y="212" class="m">代码块适配</text><rect x="374" y="232" width="90" height="7" rx="3" fill="#b9dce9"/><rect x="374" y="250" width="74" height="7" rx="3" fill="#cfe6ef"/><rect x="374" y="276" width="70" height="22" rx="10" fill="#e2f3f7"/><text x="385" y="291" class="code">草稿 ✓</text>
<rect x="500" y="152" width="158" height="162" rx="11" fill="#f1f9fd" stroke="#c2dfe9"/><text x="520" y="186" class="t" font-size="13" font-weight="600">CSDN</text><text x="520" y="212" class="m">标题长度校验</text><rect x="520" y="232" width="110" height="7" rx="3" fill="#b9dce9"/><rect x="520" y="250" width="90" height="7" rx="3" fill="#cfe6ef"/><rect x="520" y="276" width="70" height="22" rx="10" fill="#e2f3f7"/><text x="531" y="291" class="code">草稿 ✓</text>
</g>
</g>
<rect x="40" y="386" width="640" height="6" rx="3" fill="#d7eaf2"/><rect x="40" y="386" width="640" height="6" rx="3" fill="url(#sea)" class="bar"/>
<text x="40" y="408" class="m">00s</text><text x="340" y="408" class="m">15s</text><text x="656" y="408" class="m">30s</text>
</svg>`;

function buildDocs() {
  const files = readdirSync(DOCS).filter((f) => f.endsWith('.md')).sort();
  const indexCards = files.map((f) => {
    const slug = f.replace(/\.md$/, '');
    const raw = readFileSync(join(DOCS, f), 'utf8');
    const desc = raw.split(/\r?\n/).find((l) => l.trim() && !l.startsWith('#'))?.replace(/[>*`]/g, '').slice(0, 90) || '';
    return `<a class="card" href="./${slug}.html"><h3>${escapeHtml(TITLES[slug] || slug)}</h3><p>${escapeHtml(desc)}</p></a>`;
  }).join('');
  writeFileSync(join(SITE, 'docs/index.html'), layout('文档中心', `<div class="doc-layout">${sidebarHtml('', './')}<main class="doc-body"><h1>VaultFlow 文档中心</h1><p>从 3 步上手、备份与同步、自定义 AI 账号到自部署说明，一页查全。</p><div class="doc-index">${indexCards}</div></main></div>`, DOC_FILTER_JS, 1));
  for (const f of files) {
    const slug = f.replace(/\.md$/, '');
    const md = readFileSync(join(DOCS, f), 'utf8');
    const body = renderMarkdown(md);
    const html = layout(TITLES[slug] || slug,
      `<div class="doc-layout">${sidebarHtml(slug, './')}<main class="doc-body">${body}</main></div>`, DOC_FILTER_JS, 1);
    writeFileSync(join(SITE, `docs/${slug}.html`), html);
  }
}

mkdirSync(join(SITE, 'docs'), { recursive: true });
mkdirSync(join(SITE, 'assets'), { recursive: true });
writeFileSync(join(SITE, 'assets/site.css'), CSS);
writeFileSync(join(SITE, 'assets/workflow-demo.svg'), demoSvg);
writeFileSync(join(SITE, 'assets/icon.png'), readFileSync(join(ROOT, 'apps/web-clipper/icon.png')));
const DETECT_JS = `(function(){
var ua=navigator.userAgent||'',plat=navigator.platform||'';
var win=/Win/i.test(ua)||/Win/i.test(plat);
var mac=/Mac/i.test(ua)||/Mac/i.test(plat);
var harmony=/HarmonyOS|OpenHarmony|ArkWeb/i.test(ua);
var android=/Android/i.test(ua)&&!harmony;
var mobile=/Android|iPhone|iPad|iPod/i.test(ua);
var t=document.getElementById('autoTitle'),d=document.getElementById('autoDesc'),b=document.getElementById('autoDownloadBtn'),h=document.getElementById('installHelp'),top=document.getElementById('topAppBtn');
function set(title,desc,href,label,os){if(!t||!d||!b)return;t.textContent=title;d.textContent=desc;b.href=href;b.textContent=label;if(h){h.hidden=!os;var w=document.getElementById('installHelpWin'),m=document.getElementById('installHelpMac'),p=document.getElementById('installHelpHarmony'),a=document.getElementById('installHelpAndroid');if(w)w.hidden=os!=='win';if(m)m.hidden=os!=='mac';if(p)p.hidden=os!=='harmony';if(a)a.hidden=os!=='android';}}
function topApp(href,label){if(top){top.href=href;top.textContent=label;}}
if(harmony){set('鸿蒙手机版 · 添加到桌面','浏览器菜单选「添加到桌面」，即可像 APP 一样全屏使用；HarmonyOS 4 及以下也可安装 APK','${CLOUD_URL}','打开鸿蒙版 · 注册登录','harmony');topApp('${CLOUD_URL}','打开鸿蒙版');}
else if(android){set('Android 手机版 · APK 安装包','下载 APK 直接安装，首次打开用邮箱验证码注册登录，无需注册开发者账号','${APK_URL}','下载 Android APK (.apk)','android');topApp('${APK_URL}','下载 APK');}
else if(mobile){set('iPhone / iPad · 云端网页版','邮箱注册登录后在浏览器使用，也可添加到主屏幕','${CLOUD_URL}','注册登录 · 打开云端版','');topApp('${CLOUD_URL}','打开手机版');}
else if(win){set('Windows 电脑版','已识别为 Windows，下载后双击安装即可','${RELEASE_ASSETS}/VaultFlow_${DESKTOP_VERSION}_x64-setup.exe','下载 Windows 安装包','win');}
else if(mac){set('macOS 电脑版','已识别为 Mac（M 系列默认；Intel 芯片请在「更多版本与校验」选择）','${RELEASE_ASSETS}/VaultFlow_${DESKTOP_VERSION}_aarch64.dmg','下载 macOS 安装包','mac');}
else {set('选择适合你的版本','当前系统未匹配自动下载，可在下方选择电脑版或网页版','#moreDownloads','查看更多版本','');}
})();`;

writeFileSync(join(SITE, 'index.html'), layout('首页', landing, DETECT_JS));
buildDocs();
console.log(`site built: ${readdirSync(join(SITE, 'docs')).length} docs, version ${VERSION}`);
