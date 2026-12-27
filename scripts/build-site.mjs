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
const RELEASE_ASSETS = `https://github.com/shmilylyp/VaultFlow/releases/download/v${VERSION}`;

const GROUPS = [
  { title: '快速上手', slugs: ['USER_GUIDE', 'SYSTEM_OVERVIEW', 'REMOTE_AND_FEATURES', 'RELEASE_NOTES'] },
  { title: 'AI 与 MCP', slugs: ['BYOK', 'MCP', 'EXTERNAL_AI', 'BILLING_AND_WORKFLOW'] },
  { title: '部署与运维', slugs: ['DEPLOYMENT', 'ENTITLEMENT_AND_OPERATIONS', 'CODE_SIGNING', 'POST_RELEASE'] },
  { title: '开发与合规', slugs: ['API', 'PRIVACY', 'TERMS', 'COMPLIANCE_AND_ECOSYSTEM', 'LAUNCH_KIT'] },
];

const TITLES = {
  USER_GUIDE: '使用指南', SYSTEM_OVERVIEW: '系统总览', REMOTE_AND_FEATURES: '远程同步与功能',
  RELEASE_NOTES: '版本说明', BYOK: 'BYOK AI 配置', MCP: 'MCP 接入',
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
.topbar-in{max-width:1140px;margin:0 auto;padding:12px 24px;display:flex;align-items:center;gap:18px}
.brand{display:flex;align-items:center;gap:10px;font-weight:700;color:var(--ink);font-size:16px}
.brand img{width:30px;height:30px;border-radius:8px}
.brand small{display:block;font-weight:400;font-size:10px;color:var(--ink-4);letter-spacing:.08em}
.nav{display:flex;gap:18px;margin-left:auto;font-size:13px;color:var(--ink-2)}
.nav a{color:var(--ink-2)}.nav a:hover{color:var(--sea)}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:6px;padding:10px 18px;border-radius:10px;font-size:13px;font-weight:600;border:1px solid transparent;cursor:pointer;transition:.16s}
.btn.primary{background:linear-gradient(135deg,#3aa6b8,#2b90a3);color:#fff;box-shadow:0 4px 14px rgba(43,144,163,.22)}
.btn.primary:hover{transform:translateY(-1px);box-shadow:0 6px 18px rgba(43,144,163,.3);text-decoration:none}
.btn.ghost{background:var(--sheet);border-color:var(--line-strong);color:var(--ink-2)}
.btn.ghost:hover{border-color:var(--sea);color:var(--sea-deep);text-decoration:none}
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
@media(max-width:860px){.hero-grid,.pricing,.community,.doc-layout{grid-template-columns:1fr}.sidebar{position:static}.doc-body{padding:22px}.nav{display:none}}
`;

function layout(title, content, extraScript = '', depth = 0) {
  const p = depth === 0 ? '' : '../';
  return `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${escapeHtml(title)} · VaultFlow</title>
<link rel="icon" href="${p}assets/icon.png">
<link rel="stylesheet" href="${p}assets/site.css"></head><body>
<header class="topbar"><div class="topbar-in">
<a class="brand" href="${p}index.html"><img src="${p}assets/icon.png" alt="VaultFlow"><span>VaultFlow<small>墨流 · 本地优先的知识工作台</small></span></a>
<nav class="nav"><a href="${p}index.html">首页</a><a href="${p}docs/index.html">文档</a><a href="${p}docs/BYOK.html">BYOK</a><a href="${p}docs/MCP.html">MCP</a><a href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">讨论区</a><a href="https://github.com/shmilylyp/VaultFlow" target="_blank" rel="noopener">GitHub ↗</a></nav>
<a class="btn primary" href="${p}index.html#downloads">下载 v${VERSION}</a>
</div></header>
${content}
<footer><div class="wrap foot-in"><span>VaultFlow · 墨流 v${VERSION} · 本地优先，数据归你所有</span><span><a href="${p}docs/PRIVACY.html">隐私政策</a> · <a href="${p}docs/TERMS.html">用户协议</a> · <a href="${p}docs/API.html">API</a> · <a href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">讨论区</a> · <a href="https://github.com/shmilylyp/VaultFlow">开源仓库</a></span></div></footer>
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

// 1. 官网首页
const landing = `<section class="hero"><div class="wrap hero-grid">
<div>
<span class="eyebrow">VAULTFLOW · v${VERSION} · LOCAL-FIRST</span>
<h1>让散落的灵感，<br><em>汇成可复用的知识流</em></h1>
<p>本地优先的 AI 知识与发布工作台。离线写笔记、自带模型做总结与问答、浏览器一键剪藏、MCP 接入外部 Agent，最后把文章一键排版推送到四大内容平台。</p>
<div class="cta"><a class="btn primary" href="#downloads">下载与安装</a><a class="btn ghost" href="#community">限时领码</a><a class="btn ghost" href="docs/">浏览文档</a><a class="btn ghost" href="${DISCUSSIONS_URL}" target="_blank" rel="noopener">进入讨论区</a></div>
<div class="badges"><span class="badge">三档全免费</span><span class="badge">离线可用</span><span class="badge">BYOK 密钥加密</span><span class="badge">MCP / PAT</span><span class="badge">内容安全审核</span><span class="badge">一键账号注销</span></div>
</div>
<div class="demo-card">
<img src="assets/workflow-demo.svg" alt="30 秒核心工作流演示动图">
<div class="demo-cap"><span>30 秒核心工作流演示 · 自动循环</span><span>本地笔记 → AI → 剪藏 → 发布</span></div>
</div>
</div></section>

<section class="block alt" id="downloads"><div class="wrap">
<div class="sec-head"><h2>软件下载</h2><p>桌面正式版 v${VERSION} · 根据设备架构选择安装包</p></div>
<div class="cards download-cards">
<div class="card"><h3>Windows x64</h3><p>Intel / AMD 64 位电脑</p><a class="btn primary" href="${RELEASE_ASSETS}/VaultFlow_${VERSION}_x64-setup.exe">下载安装包 (.exe)</a></div>
<div class="card"><h3>macOS Apple Silicon</h3><p>M 系列芯片 Mac</p><a class="btn primary" href="${RELEASE_ASSETS}/VaultFlow_${VERSION}_aarch64.dmg">下载安装包 (.dmg)</a></div>
<div class="card"><h3>macOS Intel</h3><p>Intel 芯片 Mac</p><a class="btn primary" href="${RELEASE_ASSETS}/VaultFlow_${VERSION}_x64.dmg">下载安装包 (.dmg)</a></div>
<div class="card"><h3>Android / iPhone / iPad</h3><p>移动网页应用，可添加到主屏幕；同步和 AI 功能需连接自己的墨流 HTTPS 服务端。</p><a class="btn primary" href="mobile/">打开移动端（PWA）</a><p>Android Chrome：安装应用。iOS Safari：分享 → 添加到主屏幕。</p></div>
<div class="card"><h3>Chrome / Edge 剪藏扩展</h3><p>下载并解压，打开浏览器扩展管理，启用开发者模式，加载已解压的扩展目录。</p><a class="btn primary" href="downloads/VaultFlow_${VERSION}_web-clipper.zip">下载扩展 ZIP</a></div>
<div class="card"><h3>Linux / Windows ARM64</h3><p>正在进行原生安装包验收。正式发布后将在此提供对应架构下载。</p><a class="btn ghost" href="https://github.com/shmilylyp/VaultFlow/releases">查看正式版本</a></div>
</div></div></section>

<section class="block"><div class="wrap"><div class="sec-head"><span class="eyebrow">WORKFLOW</span><h2>一条完整的内容流水线</h2><p>从记录到分发，不用来回切换工具</p></div><div class="cards">
<div class="card"><div class="icon">01</div><h3>本地优先的记录</h3><p>Markdown + Vditor 三栏工作台，草稿先落在你的设备上；桌面端可完全离线运行，支持 Obsidian / flomo 一键导入。</p></div>
<div class="card"><div class="icon">02</div><h3>AI 总结与知识问答</h3><p>BYOK 自带任意 OpenAI 兼容模型，或按量使用官方托管；带 [编号] 来源引用的知识库问答，不让 AI 凭空编造。</p></div>
<div class="card"><div class="icon">03</div><h3>浏览器剪藏 + MCP</h3><p>Web Clipper 抓取公众号、X、即刻与网页文章并 AI 总结；内置 MCP Server 与细粒度 PAT，让 WorkBuddy / Cursor 直接读写笔记。</p></div>
<div class="card"><div class="icon">04</div><h3>多平台一键排版</h3><p>针对公众号、知乎、掘金、CSDN 的内联样式渲染，发布前自动做长度、图片、外链与内容安全检查，四平台草稿一键推送。</p></div>
<div class="card"><div class="icon">05</div><h3>同步与数据主权</h3><p>五种同步源（S3 / GitHub / Gitee / GitLab / WebDAV），冲突双栏三选一绝不静默覆盖；全量导出 Markdown + 附件 ZIP。</p></div>
<div class="card"><div class="icon">06</div><h3>合规与权益</h3><p>敏感词 / 微信内容安全双模式、协议勾选、自助彻底注销账号与解绑同步源、兑换码与三设备授权。</p></div>
</div></div></section>

<section class="block alt"><div class="wrap"><div class="sec-head"><span class="eyebrow">FREE TIERS</span><h2>三档免费体验</h2><p>暂不收费，填一份 5 题以内问卷即可限时领码；零额外采购，自带模型 Key 即可跑通</p></div><div class="pricing">
<div class="plan"><h3>FREE_BASE · 本地基础</h3><p class="desc">零配置离线起步</p><div class="price">¥0<small> / 永久免费</small></div><ul>
<li>Markdown 三栏编辑与本地文件</li><li>Obsidian / flomo 导入与全量导出</li><li>多平台排版预览与复制</li><li>基础只读 MCP 检索与 BYOK</li><li>桌面端一键更新</li></ul><a class="btn ghost" href="https://github.com/shmilylyp/VaultFlow/releases/latest">免费下载使用</a></div>
<div class="plan featured"><h3>CLAUDE_TRIAL · MCP 全量体验</h3><p class="desc">Claude / WorkBuddy / Cursor 等外部 Agent 接入</p><div class="price">¥0<small> / 限时领码</small></div><ul>
<li>包含 FREE_BASE 全部能力</li><li>全量 MCP 工具（含写工具与知识库问答）</li><li>外部 AI 接入指引与 PAT 细粒度授权</li><li>自带模型 Key（BYOK，服务端不代付）</li><li>Web Clipper 剪藏与 AI 总结</li></ul><a class="btn primary" href="#community">免费体验 / 限时领码</a></div>
<div class="plan"><h3>FREE_PRO · 五源同步试用</h3><p class="desc">多端同步与冲突三选一</p><div class="price">¥0<small> / 限时试用</small></div><ul>
<li>包含 CLAUDE_TRIAL 全部能力</li><li>S3 / GitHub / Gitee / GitLab / WebDAV 五源同步适配器限时试用</li><li>冲突双栏对比三选一，绝不静默覆盖</li><li>云端 MCP SSE 免穿透代理</li><li>设备绑定上限 3 台，可自助解绑</li></ul><a class="btn ghost" href="#community">免费体验 / 限时领码</a></div>
</div>
<p style="max-width:860px;margin:20px auto 0;text-align:center;font-size:12px;color:var(--ink-3)">领码问卷仅收集邮箱/昵称与使用场景标签；遥测仅上报枚举事件、耗时与错误码，<strong>绝不采集笔记正文、附件内容或 BYOK 明文密钥</strong>。详见 <a href="docs/PRIVACY.html#s-3-脱敏遥测与领码问卷">隐私政策 · 脱敏遥测</a> 与 <a href="docs/PRIVACY.html#s-5-账号注销与彻底删除">注销与撤回入口</a>。</p>
</div></section>

<section class="block"><div class="wrap"><div class="sec-head"><span class="eyebrow">FAQ</span><h2>常见问题</h2></div><div class="faq">
<details open><summary>不联网能用吗？数据存在哪里？</summary><p>能。桌面端默认本地优先，笔记先写在本机；只有主动配置同步源或登录 Cloud 版后才会上传。随时可以「全量导出」带走 Markdown 与附件。</p></details>
<details><summary>BYOK 和官方托管 AI 有什么区别？</summary><p>BYOK 使用你自己的模型 API Key（AES-GCM 加密落库，仅统计用量不额外拦截额度）；官方托管轨道提供有限免费额度，服务端不代付第三方模型费用，超额可切回 BYOK 或自部署。</p></details>
<details><summary>如何免费领取 CLAUDE_TRIAL / FREE_PRO 体验码？</summary><p>在桌面端「设置 → 权益与许可」或下方交流群填写 5 题以内问卷（使用场景、主客户端、批次码等标签），系统按批次幂等下发 <code>FREE-BASE</code> / <code>CLAUDE-TRIAL</code> / <code>FREE-PRO</code> 兑换码；激活后绑定设备指纹（默认上限 3 台），过期自动降级为 <code>FREE_BASE</code>，不收取任何费用。</p></details>
<details><summary>会收集哪些数据？可以关闭或删除吗？</summary><p>默认仅上报 6 类枚举事件（<code>app_start</code>、<code>license_activated</code>、<code>sync_result</code>、<code>clip_result</code>、<code>publish_result</code>、<code>mcp_call</code>）、耗时与错误码，保留 90 天后自动清理，不含笔记正文、附件与密钥。可在「设置 → 账号与隐私」关闭遥测并一键复制脱敏诊断日志；账号注销入口见 <a href="docs/PRIVACY.html#s-5-账号注销与彻底删除">隐私政策 · 账号注销与彻底删除</a>。</p></details>
<details><summary>公众号排版能直接发布吗？</summary><p>VaultFlow 生成各平台内联样式 HTML 并保存草稿，粘贴到对应平台后台即可发布；我们不代持平台账号凭据，避免账号安全风险。发布前会跑长度/图片/外链/内容安全检查。</p></details>
<details><summary>支持哪些内容平台与剪藏来源？</summary><p>排版与草稿覆盖微信公众号、知乎、掘金、CSDN；剪藏插件支持网页文章、微信公众号、X/即刻帖子。</p></details>
<details><summary>如何满足小程序审核与隐私合规？</summary><p>服务端提供本地敏感词库与微信 msg_sec_check v2 双模式，登录/AI/分享/评论/发布均需同意协议并经内容安全审核；支持密码 + DELETE 二次确认彻底注销账号。</p></details>
<details><summary>macOS 和 Windows 安装被系统拦截怎么办？</summary><p>当前 CI 已启用 updater 签名；Apple Developer 与 Windows 代码签名证书的配置步骤见 <a href="docs/CODE_SIGNING.html">代码签名指南</a>。配置 Secrets 后重新发版即可消除「未知开发者」提示。</p></details>
</div></div></section>

<section class="block alt" id="community"><div class="wrap"><div class="community">
<div><span class="eyebrow">COMMUNITY · 限时领码</span><h3>墨流用户讨论区</h3><p>在讨论区提出使用问题、功能建议、查看版本公告并分享写作经验。分享剪藏/发布工作流、交换 MCP 配置模板、领取 <code>FREE_BASE</code> / <code>CLAUDE_TRIAL</code> / <code>FREE_PRO</code> 免费体验码，并反馈首波使用数据。</p>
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
  writeFileSync(join(SITE, 'docs/index.html'), layout('文档中心', `<div class="doc-layout">${sidebarHtml('', './')}<main class="doc-body"><h1>VaultFlow 文档中心</h1><p>从 BYOK 模型配置、MCP 接入到部署与合规，一页查全。</p><div class="doc-index">${indexCards}</div></main></div>`, DOC_FILTER_JS, 1));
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
writeFileSync(join(SITE, 'index.html'), layout('首页', landing));
buildDocs();
console.log(`site built: ${readdirSync(join(SITE, 'docs')).length} docs, version ${VERSION}`);
