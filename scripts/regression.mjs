/** VaultFlow 全链路回归：构建 + 静态契约 + 共享包行为冒烟。 */
import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const ts = require('typescript');
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const pnpm = process.platform === 'win32' ? 'pnpm.cmd' : 'pnpm';
const failures = [];

function ok(label, detail = '') {
  console.log(`  ✓ ${label}${detail ? ` — ${detail}` : ''}`);
}
function fail(label, detail) {
  failures.push(`${label}: ${detail}`);
  console.error(`  ✗ ${label}: ${detail}`);
}
async function check(label, fn) {
  try {
    const detail = await fn();
    ok(label, typeof detail === 'string' ? detail : '');
  } catch (error) {
    fail(label, error instanceof Error ? error.message : String(error));
  }
}
function assert(condition, message) {
  if (!condition) throw new Error(message);
}
function run(label, args) {
  console.log(`\n▶ ${label}`);
  const result = spawnSync(pnpm, args, { cwd: root, stdio: 'inherit', shell: true });
  if (result.status !== 0) fail(label, `exit ${result.status ?? 'unknown'}`);
  else ok(label);
}
function trackedFiles() {
  const tracked = spawnSync('git', ['ls-files', '-z'], { cwd: root, encoding: 'utf8' });
  const untracked = spawnSync('git', ['ls-files', '--others', '--exclude-standard', '-z'], { cwd: root, encoding: 'utf8' });
  assert(tracked.status === 0 && untracked.status === 0, 'git ls-files 失败');
  const all = `${tracked.stdout}\0${untracked.stdout}`.split('\0').filter(Boolean);
  return [...new Set(all)].filter((f) => !f.startsWith('../'));
}
function read(relPath) {
  return readFileSync(join(root, relPath), 'utf8');
}
function loadTsModule(relPath) {
  const fileName = join(root, relPath);
  const source = readFileSync(fileName, 'utf8');
  const output = ts.transpileModule(source, {
    fileName: relPath,
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2022,
      esModuleInterop: true,
    },
  }).outputText;
  const mod = { exports: {} };
  const localRequire = (id) => (id.startsWith('@vaultflow/') ? {} : require(id));
  const fn = new Function('exports', 'require', 'module', '__filename', '__dirname', output);
  fn(mod.exports, localRequire, mod, fileName, dirname(fileName));
  return mod.exports;
}
function normalizeEndpoint(path) {
  return path
    .split('?')[0]
    .replace(/\$\{[^}]*\}/g, '*')
    .replace(/\{[^}]*\}/g, '*')
    .replace(/\/+/g, '/');
}
function collectJavaEndpoints(files) {
  const endpoints = new Set();
  for (const file of files.filter((f) => f.endsWith('.java'))) {
    const text = read(file);
    const classMatch = text.match(/@RequestMapping\(\s*"([^"]+)"/);
    const classPath = classMatch ? classMatch[1] : '';
    const methodRe = /@(Get|Post|Put|Delete)Mapping(?:\(([^)]*)\))?/g;
    for (const match of text.matchAll(methodRe)) {
      const arg = match[2] || '';
      const pathMatch = arg.match(/"([^"]+)"/);
      const methodPath = pathMatch ? pathMatch[1] : '';
      endpoints.add(normalizeEndpoint(`${classPath}${methodPath}`));
    }
  }
  return endpoints;
}
function endpointMatches(endpoint, sdkPath) {
  const a = endpoint.split('/').filter(Boolean).map((s) => (s === '**' ? '*' : s));
  const b = sdkPath.split('/').filter(Boolean).map((s) => (s === '**' ? '*' : s));
  return a.length === b.length && a.every((seg, i) => seg === '*' || b[i] === '*' || seg === b[i]);
}

console.log('VaultFlow v1.0 全链路回归');
console.log(`仓库: ${root}`);

run('TypeScript 全仓类型检查', ['typecheck']);
run('桌面端生产构建', ['--filter', '@vaultflow/desktop', 'build']);
run('小程序 H5 生产构建', ['--filter', '@vaultflow/miniprogram', 'build:h5']);
run('微信小程序生产构建', ['--filter', '@vaultflow/miniprogram', 'build:mp-weixin']);
run('独立官网与文档站生成', ['exec', 'node', 'scripts/build-site.mjs']);

const files = trackedFiles();

await check('构建产物完整性', () => {
  const required = [
    'apps/desktop/dist/index.html',
    'apps/desktop/dist/vditor/dist/js/lute/lute.min.js',
    'apps/desktop/dist/vditor/dist/js/i18n/zh_CN.js',
    'apps/miniprogram/dist/build/h5/index.html',
    'apps/miniprogram/dist/build/mp-weixin/app.json',
  ];
  const missing = required.filter((f) => !existsSync(join(root, f)));
  assert(missing.length === 0, `缺失: ${missing.join(', ')}`);
  return `${required.length} 个关键产物`;
});

await check('markdown-core 解析与四平台排版', () => {
  const md = loadTsModule('packages/markdown-core/src/index.ts');
  assert(md.escapeHtml('<script>&"') === '&lt;script&gt;&amp;&quot;', 'escapeHtml 输出异常');
  const basic = md.renderBasic('# 标题\n\n- A\n- B\n\n> 引用\n\n`code`');
  assert(basic.includes('<h1>标题</h1>'), '基础标题渲染失败');
  assert(basic.includes('<li>A</li>') && basic.includes('<blockquote>引用</blockquote>'), '列表/引用渲染失败');
  for (const platform of ['wechat', 'zhihu', 'juejin', 'csdn']) {
    const html = md.renderForPlatform('## 小节\n\n**粗体** 与 `code`\n\n![图](https://x.test/a.png)', { platform });
    assert(html.startsWith(`<section class="vf-article vf-${platform}" style="`), `${platform} wrapper 缺失`);
    assert(html.includes('<code style='), `${platform} 行内代码样式缺失`);
    assert(html.includes('<img src="https://x.test/a.png"') && html.includes('style="max-width:100%'), `${platform} 图片样式缺失`);
  }
  const plain = md.toPlainText('**粗体** [链接](https://example.test) ![图](a.png) `code`', 80);
  assert(plain.includes('粗体') && plain.includes('链接') && plain.includes('code') && !plain.includes('example.test'), 'toPlainText 输出异常');
  return '转义 / 基础解析 / 4 平台 / 摘要';
});

await check('api-sdk 注入请求与 SSE 解析', async () => {
  const { ApiClient, ApiError } = loadTsModule('packages/api-sdk/src/index.ts');
  const calls = [];
  const client = new ApiClient({
    baseUrl: 'http://local.test',
    fetcher: async (url, init) => {
      calls.push({ url, init });
      let data = {};
      if (url.includes('/api/auth/login')) data = { token: 'jwt' };
      else if (url.includes('/api/notes?page=')) data = { records: [{ id: 'n1', title: 't', tags: 'a,b', folderId: null }], total: 1 };
      else if (url.includes('/api/sync/pull')) data = { revision: 1, changes: [] };
      else if (url.endsWith('/api/notes')) data = { id: 'n2', tags: 'x,y', folderId: null };
      return { status: 200, json: async () => ({ code: 0, data }) };
    },
  });

  assert((await client.login({ username: 'u', password: 'p' })).token === 'jwt', 'login 返回异常');
  const listed = await client.listNotes();
  assert(listed.records[0].tags.join(',') === 'a,b' && listed.records[0].folderId === null, 'tags/folderId 归一化失败');
  await client.createNote({ title: 't', tags: ['x', 'y'] });
  const createCall = calls.find((c) => c.url.endsWith('/api/notes') && c.init.method === 'POST');
  assert(JSON.parse(createCall.init.body).tags === 'x,y', 'tags 写回格式错误');
  await client.pullNotes('a/b');
  assert(calls.at(-1).url.endsWith('cursor=a%2Fb'), 'cursor 未正确编码');

  const deltas = [];
  const stream = new ApiClient({
    baseUrl: 'http://local.test',
    streamFetcher: async (path) => {
      assert(path === '/api/ai/chat/stream', 'SSE 路径错误');
      return { status: 200, body: 'event: delta\ndata: 你\n\nevent: delta\ndata: 好\n\nevent: done\ndata: 你好\n\n' };
    },
  });
  const text = await stream.aiChatStream({ prompt: 'hi', scene: 'SUMMARY' }, (chunk) => deltas.push(chunk));
  assert(text === '你好' && deltas.join('') === '你好', 'SSE delta 累积异常');

  const unauthorized = new ApiClient({
    baseUrl: 'http://local.test',
    fetcher: async () => ({ status: 401, json: async () => ({}) }),
    onUnauthorized: () => {},
  });
  let raised = false;
  try { await unauthorized.syncStatus(); } catch (error) { raised = error instanceof ApiError && error.code === 401; }
  assert(raised, '401 未转换为 ApiError');

  const extCalls = [];
  const extClient = new ApiClient({
    baseUrl: 'http://local.test',
    fetcher: async (url, init) => {
      extCalls.push({ url, init });
      let data = [];
      if (url.endsWith('/api/tokens') && init.method === 'POST') data = { id: 't1', token: 'vf_pat_demo', prefix: 'vf_pat_demo', scopes: ['read'] };
      else if (url.endsWith('/api/tokens')) data = [{ id: 't1', prefix: 'vf_pat_demo' }];
      else if (url.includes('/api/tools/call')) data = { content: [{ type: 'text', text: 'ok' }], isError: false };
      return { status: 200, json: async () => ({ code: 0, data }) };
    },
  });
  assert((await extClient.createToken({ name: '豆包', client: 'doubao', scopes: ['read'] })).token === 'vf_pat_demo', 'createToken 返回异常');
  assert((await extClient.listTokens()).length === 1, 'listTokens 返回异常');
  await extClient.revokeToken('t1');
  assert(extCalls.some((c) => c.url.endsWith('/api/tokens/t1') && c.init.method === 'DELETE'), 'revokeToken 路径错误');
  assert((await extClient.callTool('search_notes', { query: '周报' })).isError === false, 'callTool 返回异常');
  assert(JSON.parse(extCalls.find((c) => c.url.endsWith('/api/tools/call')).init.body).name === 'search_notes', 'callTool 参数错误');
  return `${calls.length} 次请求 + SSE + 401 + ${extCalls.length} 次外部工具请求`;
});

await check('外部 AI 工具接入契约', () => {
  const controller = read('apps/server/src/main/java/com/vaultflow/controller/McpController.java');
  for (const token of ['Mcp-Session-Id', 'notifications/', 'resources/list', 'prompts/list', 'tools/list', 'tools/call']) {
    assert(controller.includes(token), `McpController 缺少 ${token}`);
  }
  const filter = read('apps/server/src/main/java/com/vaultflow/security/JwtFilter.java');
  assert(filter.includes('AccessTokenService.PREFIX') && filter.includes('isToolPath'), 'JwtFilter 未限制 PAT 路径');
  const service = read('apps/server/src/main/java/com/vaultflow/token/AccessTokenService.java');
  assert(service.includes('MessageDigest.getInstance("SHA-256")'), 'PAT 未使用 SHA-256 摘要');
  const schema = read('apps/server/src/main/resources/db/schema.sql');
  assert(schema.includes('CREATE TABLE IF NOT EXISTS t_access_token'), '缺少 t_access_token 建表');
  const doc = read('docs/EXTERNAL_AI.md');
  for (const keyword of ['WorkBuddy', '豆包', '千问', '/mcp', '/api/tools/call']) {
    assert(doc.includes(keyword), `接入文档缺少 ${keyword}`);
  }
  return 'PAT / MCP 协议 / HTTP 插件 / 文档';
});

await check('授权权益、License 与数据保障契约', () => {
  const schema = read('apps/server/src/main/resources/db/schema.sql');
  for (const table of ['t_license_key', 't_license_device', 't_diagnostic_log']) {
    assert(schema.includes(`CREATE TABLE IF NOT EXISTS ${table}`), `缺少 ${table} 建表`);
  }
  for (const column of ['plan_type', 'expire_at', 'quota']) {
    assert(schema.includes(`  ${column} `), `t_user 缺少 ${column}`);
  }
  for (const ddl of ['postgresql-schema.sql', 'mysql-schema.sql']) {
    const text = read(`apps/server/src/main/resources/db/${ddl}`);
    assert(text.includes('t_license_key') && text.includes('t_diagnostic_log'), `${ddl} 与基准 schema 漂移`);
  }
  const interceptor = read('apps/server/src/main/java/com/vaultflow/entitlement/EntitlementInterceptor.java');
  assert(interceptor.includes('/api/sync/provider/') && interceptor.includes('/api/sync/config'), '权益拦截未覆盖多源同步');
  const mcp = read('apps/server/src/main/java/com/vaultflow/mcp/McpService.java');
  assert(mcp.includes('entitlementService.requireAdvancedTool'), 'MCP 高级工具未做权益校验');
  const signing = read('apps/server/src/main/java/com/vaultflow/license/LicenseSigningService.java');
  assert(signing.includes('SHA256withRSA') && signing.includes('publicKeyPem'), '激活凭证缺少 RSA 签名/公钥');
  const storage = read('apps/server/src/main/java/com/vaultflow/storage/ObjectStorageService.java');
  assert(storage.includes('S3Client') && storage.includes('s3://'), 'S3 对象存储未接入');
  const conf = JSON.parse(read('apps/desktop/src-tauri/tauri.conf.json'));
  assert(conf.plugins?.updater?.active === true && conf.plugins.updater.pubkey.length > 40, 'Tauri updater 未启用');
  assert(conf.bundle?.createUpdaterArtifacts === true, 'Tauri 未生成 updater 签名产物');
  assert(!JSON.stringify(conf.app.windows).includes('--no-sandbox') && !JSON.stringify(conf.app.windows).includes('msSmartScreenProtection'), 'WebView2 安全隔离不得默认关闭');
  const caps = JSON.parse(read('apps/desktop/src-tauri/capabilities/default.json'));
  assert(caps.permissions?.includes('updater:default'), 'Tauri capabilities 缺少 updater:default 权限');
  const onboarding = read('apps/desktop/src/components/OnboardingView.vue');
  for (const keyword of ['纯本地使用', '我有 License', '登录官方云端']) {
    assert(onboarding.includes(keyword), `首次启动引导缺少「${keyword}」`);
  }
  const doc = read('docs/ENTITLEMENT_AND_OPERATIONS.md');
  for (const keyword of ['APP_ADMIN_EMAILS', 'TAURI_SIGNING_PRIVATE_KEY', 'APP_STORAGE_PROVIDER', '一键全量导出']) {
    assert(doc.includes(keyword), `运维文档缺少 ${keyword}`);
  }
  return '权益 / License / 离线凭证 / S3 / 三套 DDL / Updater / 引导 / 文档';
});

await check('v1.2.0 计量、冲突与运维契约', () => {
  const schema = read('apps/server/src/main/resources/db/schema.sql');
  for (const table of ['t_ai_usage_daily', 't_ai_topup_order', 't_sync_conflict']) {
    assert(schema.includes(`CREATE TABLE IF NOT EXISTS ${table}`), `缺少 ${table} 建表`);
  }
  for (const ddl of ['postgresql-schema.sql', 'mysql-schema.sql']) {
    const text = read(`apps/server/src/main/resources/db/${ddl}`);
    for (const table of ['t_ai_usage_daily', 't_ai_topup_order', 't_sync_conflict']) {
      assert(text.includes(table), `${ddl} 缺少 ${table}`);
    }
  }
  const metering = read('apps/server/src/main/java/com/vaultflow/ai/metering/AiMeteringInterceptor.java');
  const aiService = read('apps/server/src/main/java/com/vaultflow/ai/AiService.java');
  assert(metering.includes('UsageMeterService') && aiService.includes('metering.before'), 'AI 计量拦截器未接入 AI 服务');
  const billing = read('apps/server/src/main/java/com/vaultflow/billing/PaymentService.java');
  assert(billing.includes('HmacSHA256') && billing.includes('billing.setQuota') && billing.includes('order.setStatus("PAID")'),
          '支付回调缺少 HMAC 验签或充值入账');
  const conflict = read('apps/server/src/main/java/com/vaultflow/sync/SyncConflictService.java');
  for (const choice of ['KEEP_LOCAL', 'KEEP_REMOTE', 'SAVE_COPY']) {
    assert(conflict.includes(choice), `冲突处理缺少 ${choice}`);
  }
  const imports = read('apps/server/src/main/java/com/vaultflow/imports/ImportService.java');
  assert(imports.includes('Obsidian') && imports.includes('flomo'), '导入服务未覆盖 Obsidian/flomo');
  const ops = read('apps/server/src/main/java/com/vaultflow/ops/OpsService.java');
  assert(ops.includes('isAdmin') && ops.includes('setBan'), '运维后台缺少管理员校验或封禁');
  const desktop = read('apps/desktop/src/components/SettingsModal.vue');
  for (const panel of ['TopupPanel', 'ImportPanel']) {
    assert(desktop.includes(panel), `设置页未挂载 ${panel}`);
  }
  const admin = read('apps/desktop/src/components/AdminPanel.vue');
  for (const fn of ['opsOverview', 'opsUsers', 'opsBan', 'generateLicenseKeys', 'importLicenseKeys', 'revokeLicenseKey']) {
    assert(admin.includes(fn), `管理员中心缺少 ${fn}`);
  }
  return '计量 / 加油包 / 冲突三选一 / 导入 / Ops / 三套 DDL';
});

await check('v1.3.0 合规、剪藏与官网契约', () => {
  const moderation = read('apps/server/src/main/java/com/vaultflow/moderation/ModerationService.java');
  assert(moderation.includes('msg_sec_check') && moderation.includes('sensitive-words.txt'),
          '内容安全审核缺少微信接口或本地词库');
  const aiService = read('apps/server/src/main/java/com/vaultflow/ai/AiService.java');
  assert(aiService.includes('moderation.require(prompt') && aiService.includes('GuardedDelta'),
          'AI 输入/流式输出未接入内容安全');
  const account = read('apps/server/src/main/java/com/vaultflow/account/AccountDeletionService.java');
  assert(account.includes('syncConfigService.reset') && account.includes('t_user'),
          '账号注销未解绑同步源或删除用户');
  const legal = read('apps/server/src/main/resources/legal/privacy.md');
  assert(legal.includes('账号注销与彻底删除'), '隐私政策缺少注销条款');
  const ci = read('.github/workflows/desktop-release.yml');
  assert(ci.includes('APPLE_SIGNING_IDENTITY') && ci.includes('WINDOWS_CERTIFICATE'),
          'CI 未预留 Apple/Windows 代码签名 Secrets');
  const sign = read('scripts/windows-sign.mjs');
  assert(sign.includes('signtool') && sign.includes('sha256'), 'Windows 签名脚本不完整');
  const clipper = JSON.parse(read('apps/web-clipper/manifest.json'));
  assert(clipper.manifest_version === 3 && clipper.permissions.includes('activeTab'), 'Web Clipper 清单不合法');
  const mcp = read('apps/server/src/main/java/com/vaultflow/mcp/McpService.java');
  assert(mcp.includes('summarize_content') && mcp.includes('create_note'), 'MCP 缺少剪藏所需工具');
  const publish = read('apps/server/src/main/java/com/vaultflow/publish/PublishWorkflowService.java');
  for (const p of ['wechat', 'zhihu', 'juejin', 'csdn']) assert(publish.includes(p), `发布工作流缺少 ${p}`);
  const site = read('scripts/build-site.mjs');
  assert(site.includes('workflow-demo.svg') && site.includes('三档免费体验') && site.includes('FAQ'),
          '官网生成脚本缺少演示动图/免费三档/FAQ');
  for (const doc of ['BYOK.html', 'MCP.html', 'EXTERNAL_AI.html']) {
    assert(existsSync(join(root, 'site/docs', doc)), `文档站缺少 ${doc}`);
  }
  return '内容安全 / 账号注销 / 协议 / 代码签名 / Web Clipper / 发布工作流 / 官网与文档站';
});

await check('v1.3.2 引导回退与启动在线更新契约', () => {
  const app = read('apps/desktop/src/App.vue');
  const auth = read('apps/desktop/src/components/AuthView.vue');
  const onboarding = read('apps/desktop/src/components/OnboardingView.vue');
  const updater = read('apps/desktop/src/updater.ts');
  const conf = JSON.parse(read('apps/desktop/src-tauri/tauri.conf.json'));
  assert(auth.includes('emit(\'back\')') && onboarding.includes('step = \'choose\''), '缺少返回使用方式选择入口');
  assert(auth.indexOf('class="back-link"') < auth.indexOf('class="tabs"'), 'AuthView 返回按钮未置于卡片顶部');
  assert(onboarding.indexOf('class="back-link"') < onboarding.indexOf('LICENSE · 激活或自部署'), 'OnboardingView 返回按钮未置于顶部');
  assert(conf.plugins?.updater?.dialog === false && conf.plugins?.updater?.active === true, '更新器应关闭原生弹窗并启用应用内更新');
  assert(app.includes('setTimeout(() => { void checkUpdate(); }, 1200)') && app.includes('setInterval(() => { void checkUpdate(); }'), '启动时未自动检查更新');
  assert(!updater.includes('!import.meta.env.VITE_UPDATE_MANIFEST_URL'), '默认公开更新源被构建变量条件禁用');
  assert(conf.plugins.updater.endpoints.includes('https://github.com/shmilylyp/VaultFlow/releases/latest/download/latest.json'), '默认公开更新源缺失');
  assert(updater.includes('downloadAndInstall') && app.includes('installTauriUpdate'), '缺少在线下载安装更新流程');
  return '统一返回按钮 / 启动自动检查 / 应用内一键在线更新';
});

await check('免费三档放量与脱敏遥测契约', () => {
  const schema = read('apps/server/src/main/resources/db/schema.sql');
  for (const table of ['t_license_claim', 't_telemetry_event']) {
    assert(schema.includes(`CREATE TABLE IF NOT EXISTS ${table}`), `缺少 ${table} 建表`);
    for (const ddl of ['postgresql-schema.sql', 'mysql-schema.sql']) {
      assert(read(`apps/server/src/main/resources/db/${ddl}`).includes(table), `${ddl} 缺少 ${table}`);
    }
  }
  const claim = read('apps/server/src/main/java/com/vaultflow/license/FreeLicenseClaimService.java');
  for (const batch of ['FREE-BASE', 'CLAUDE-TRIAL', 'FREE-PRO']) {
    assert(claim.includes(batch), `领码服务缺少批次 ${batch}`);
  }
  assert(claim.includes('crypto.encrypt(code)') && claim.includes('emailHash'), '领码未加密存储或邮箱未摘要');
  const telemetry = read('apps/server/src/main/java/com/vaultflow/telemetry/TelemetryService.java');
  for (const event of ['app_start', 'license_activated', 'sync_result', 'clip_result', 'publish_result', 'mcp_call']) {
    assert(telemetry.includes(event), `遥测白名单缺少事件 ${event}`);
  }
  assert(telemetry.includes('SENSITIVE_FIELD_REJECTED') && telemetry.includes('minusDays(90)'),
          '遥测未拒绝敏感字段或未设置 90 天保留');
  const entitlement = read('apps/server/src/main/java/com/vaultflow/entitlement/EntitlementService.java');
  assert(entitlement.includes('requireSyncAdapter') && entitlement.includes('PLAN_SYNC_REQUIRED')
          && entitlement.includes('PLAN_MCP_REQUIRED'), '权益未按 planCode / expireAt 统一拦截');
  const siteSrc = read('scripts/build-site.mjs');
  for (const keyword of ['三档免费体验', 'FREE_BASE', 'CLAUDE_TRIAL', 'FREE_PRO', '免费体验 / 限时领码']) {
    assert(siteSrc.includes(keyword), `官网生成脚本缺少 ${keyword}`);
  }
  for (const paid of ['立即付款', '¥29', '¥99', '联系开通']) {
    assert(!siteSrc.includes(paid), `官网残留付费文案 ${paid}`);
  }
  const privacy = read('docs/PRIVACY.md');
  assert(privacy.includes('脱敏遥测与领码问卷') && privacy.includes('90 天')
          && privacy.includes('账号注销与彻底删除'), '隐私政策未披露遥测字段/保留期/撤回入口');
  assert(read('apps/server/src/main/resources/legal/privacy.md') === privacy, '服务端 legal 隐私政策与 docs 不同步');
  const panel = read('apps/desktop/src/components/LicensePanel.vue');
  for (const keyword of ['claimLicense', '免费领取体验码', 'allowTelemetry', '一键全量导出', 'copyDiagnostics']) {
    assert(panel.includes(keyword), `桌面权益面板缺少 ${keyword}`);
  }
  const desktopTelemetry = read('apps/desktop/src/telemetry.ts');
  assert(desktopTelemetry.includes('sendTelemetry') && desktopTelemetry.includes('telemetryEnabled'),
          '桌面端遥测网关或关闭开关缺失');
  const clipper = read('apps/web-clipper/clipper.js');
  assert(clipper.includes('trackTelemetry') && clipper.includes('clip_result'),
          'Web Clipper 未接入白名单遥测');
  assert(read('apps/web-clipper/clipper.html').includes('telemetryEnabled'), 'Web Clipper 缺少遥测开关');
  const launch = read('docs/LAUNCH_KIT.md');
  assert(launch.includes('首发帖') && launch.includes('领码问卷草案'), '缺少首发素材与问卷草案');
  const ci = read('.github/workflows/desktop-release.yml');
  assert(ci.includes('--notes-file scripts/desktop-release-notes.md') && read('scripts/desktop-release-notes.md').includes('正式分发前应完成平台签名和公证') && !ci.includes('Unblock-File'),
          'Release 说明应保留系统安装保护');
  const compose = read('docker-compose.yml');
  assert(compose.includes('8090}:8090') && compose.includes('vaultflow-data:/data/vaultflow'),
          'Compose 8090 或数据卷挂载变更');
  return '领码 / 激活 / 遥测 / 三档免费文案 / 开关 / 首发素材 / 发布门禁';
});

function collectSdkPaths(source) {
  const sf = ts.createSourceFile('api-sdk.ts', source, ts.ScriptTarget.ES2022, true);
  const paths = new Set();
  function templatePath(node) {
    let path = node.head.text;
    for (const span of node.templateSpans) {
      const expr = source.slice(span.expression.getStart(sf), span.expression.getEnd());
      const tail = span.literal.text.split('?')[0];
      // 查询参数插值（而不是路径变量）到此为止
      if (span.literal.text.startsWith('?')
              || (!tail && (expr.includes('?') || !path.endsWith('/')))) break;
      path += '*' + tail;
    }
    return normalizeEndpoint(path.split('?')[0]);
  }
  function visit(node) {
    if (ts.isStringLiteral(node) || ts.isNoSubstitutionTemplateLiteral(node)) {
      if (node.text.startsWith('/api/')) paths.add(normalizeEndpoint(node.text.split('?')[0]));
    } else if (ts.isTemplateExpression(node) && node.head.text.startsWith('/api/')) {
      paths.add(templatePath(node));
    }
    ts.forEachChild(node, visit);
  }
  visit(sf);
  return [...paths];
}

await check('前后端 API 路径契约', () => {
  const endpoints = collectJavaEndpoints(files);
  const sdkPaths = collectSdkPaths(read('packages/api-sdk/src/index.ts'));
  const missing = sdkPaths.filter((p) => ![...endpoints].some((e) => endpointMatches(e, p)));
  assert(missing.length === 0, `SDK 路径无后端映射: ${missing.join(', ')}`);
  return `${sdkPaths.length} 个 SDK 路径 / ${endpoints.size} 个后端端点`;
});

await check('后端 Mapper 与表结构一致性', () => {
  const javaFiles = files.filter((f) => f.endsWith('.java'));
  const mappers = javaFiles.filter((f) => f.endsWith('Mapper.java'));
  for (const mapper of mappers) {
    assert(/@Mapper\b/.test(read(mapper)), `${mapper} 缺少 @Mapper`);
  }
  const schema = read('apps/server/src/main/resources/db/schema.sql');
  const tables = new Set();
  for (const file of javaFiles) {
    for (const match of read(file).matchAll(/@TableName\("([^"]+)"\)/g)) tables.add(match[1]);
  }
  for (const table of tables) {
    const re = new RegExp(`CREATE\\s+TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+${table}\\b`, 'i');
    assert(re.test(schema), `${table} 未在 schema.sql 建表`);
  }
  return `${mappers.length} 个 Mapper / ${tables.size} 张表`;
});

await check('workspace 版本一致', () => {
  const version = JSON.parse(read('package.json')).version;
  const manifests = files.filter((f) => f === 'package.json' || f.endsWith('/package.json'));
  for (const manifest of manifests) {
    assert(JSON.parse(read(manifest)).version === version, `${manifest} 版本不一致`);
  }
  const pom = read('apps/server/pom.xml');
  const pomVersion = pom.match(/<artifactId>vaultflow-server<\/artifactId>\s*<version>([^<]+)<\/version>/)?.[1];
  assert(pomVersion === version, `pom.xml 版本 ${pomVersion} != ${version}`);
  assert(JSON.parse(read('apps/desktop/src-tauri/tauri.conf.json')).version === version, 'Tauri 版本不一致');
  assert(read('apps/desktop/src-tauri/Cargo.toml').includes(`version = "${version}"`), 'Rust 版本不一致');
  assert(JSON.parse(read('apps/miniprogram/src/manifest.json')).versionName === version, '小程序版本不一致');
  return `v${version} × ${manifests.length + 4}`;
});

await check('密钥硬编码扫描', () => {
  const pattern = new RegExp(String.raw`(api[_-]?key|secret|password|token)\s*[:=]\s*["'][A-Za-z0-9_-]{16,}["']|AKIA[0-9A-Z]{16}|ghp_[A-Za-z0-9]{36}|-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----`, 'i');
  const scanFiles = files.filter((f) => /\.(ts|vue|js|mjs|json|java|yml|yaml|md|sql|xml|html|env|example)$/i.test(f));
  const hits = scanFiles.filter((f) => {
    const text = read(f);
    pattern.lastIndex = 0;
    return pattern.test(text);
  });
  assert(hits.length === 0, `疑似硬编码: ${hits.join(', ')}`);
  return `${scanFiles.length} 个文本文件`;
});

await check('YAML 顶层键无重复', () => {
  const targets = ['apps/server/src/main/resources/application.yml', 'docker-compose.yml'];
  for (const target of targets) {
    const keys = read(target)
      .split(/\r?\n/)
      .map((line) => line.match(/^([A-Za-z][\w-]*):/)?.[1])
      .filter(Boolean);
    assert(new Set(keys).size === keys.length, `${target} 顶层键重复: ${keys.join(', ')}`);
  }
  return `${targets.length} 个 YAML`;
});

console.log('');
if (failures.length) {
  console.error(`回归失败 ${failures.length} 项:`);
  for (const failure of failures) console.error(`  - ${failure}`);
  process.exit(1);
}
console.log('回归通过：构建、契约、共享包行为、安全与静态一致性全部 OK。');
console.log('后端 Java 21 编译请用 JDK 21 单独执行 mvn clean package。');
