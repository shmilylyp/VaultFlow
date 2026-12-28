<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import type { SyncConfigSaveRequest, SyncConfigView, SyncTestResult } from '@vaultflow/shared-types';
import { ApiError } from '@vaultflow/api-sdk';
import { useSyncStore } from '../stores/sync';

const props = defineProps<{ loggedIn: boolean; simple?: boolean }>();
const emit = defineEmits<{ notify: [message: string]; changed: [] }>();
const { getSyncConfig, saveSyncConfig, resetSyncConfig, diagnoseSyncProvider } = useSyncStore();

type ProviderKey = 'GITEE' | 'GITHUB' | 'GITLAB' | 'S3' | 'WEBDAV';
const tabs: { key: ProviderKey; label: string }[] = [
  { key: 'GITEE', label: 'Gitee（推荐）' },
  { key: 'GITHUB', label: 'GitHub 代码库备份' },
  { key: 'GITLAB', label: 'GitLab 代码库备份' },
  { key: 'S3', label: '对象存储（S3）' },
  { key: 'WEBDAV', label: '支持网盘（WebDAV）' },
];
const primaryTabs = computed(() => (props.simple ? tabs.filter((t) => t.key === 'GITEE') : tabs));
const advancedTabs = computed(() => tabs.filter((t) => t.key !== 'GITEE'));

/** 每种同步源的填写指引，字段含义与常见错误一目了然 */
const guides: Record<ProviderKey, { steps: string[]; pitfall: string }> = {
  GITEE: {
    steps: [
      '先在 Gitee 创建仓库，再用【该仓库所属账号】到 gitee.com/profile/personal_access_tokens 生成私人令牌，勾选 repo（仓库读写）权限。',
      '「仓库」填浏览器地址栏 gitee.com/空间地址/仓库名 中的「空间地址/仓库名」（如 gaoshuai0419/VaultFlow）；不要填页面左上角显示的昵称，昵称可能与空间地址不同。',
      '「API 根地址」固定填 https://gitee.com/api/v5，这是 REST 接口地址，不是仓库克隆地址。',
      '「分支」填仓库已存在的分支（新建仓库常为 main，旧仓库多为 master）。',
    ],
    pitfall: '常见错误：把 .git 克隆地址填进 API 地址；把页面左上角的昵称当仓库路径填（应填地址栏里的空间地址）；令牌用了另一个 Gitee 账号或未勾 repo 权限（私有仓库这类错误 Gitee 都报 404，看结果卡里的「当前令牌属于 Gitee 账号」核对）；分支不一致。',
  },
  GITHUB: {
    steps: [
      '在 GitHub Settings → Developer settings → Personal access tokens 创建 Token，勾选 Contents 读写权限。',
      '「仓库」填 owner/repo（不带 https:// 与 .git），且该账号对仓库有读写权限。',
      '「分支」填仓库实际存在的分支，默认 main。',
    ],
    pitfall: '常见错误：仓库填成克隆地址；Token 只勾了只读权限或已过期；私有仓库未授权给该 Token。',
  },
  GITLAB: {
    steps: [
      '创建 Access Token，勾选 api 权限。',
      '「项目」填 group/project 或数字项目 ID；「API 地址」填 https://gitlab.com/api/v4（自建实例换域名）。',
      '「分支」填仓库实际存在的分支。',
    ],
    pitfall: '常见错误：把项目克隆地址填入 API 地址；项目路径漏掉 group；Token 缺少 api 权限。',
  },
  S3: {
    steps: [
      '在对象存储控制台创建 Bucket 与 Access Key / Secret Key，并确保具备对象读写权限。',
      '「Endpoint」填服务地址（如 https://s3.amazonaws.com 或 MinIO 地址），「Region」填区域。',
    ],
    pitfall: '常见错误：Endpoint 漏写 https://；Bucket 未创建；密钥只有只读权限。',
  },
  WEBDAV: {
    steps: [
      '准备支持 WebDAV 的网盘或自建服务，确认目标目录可读写（如坚果云、Nextcloud）。',
      '「WebDAV URL」填完整目录地址，「用户名 / 密码」填应用专用密码（部分网盘需单独生成）。',
    ],
    pitfall: '常见错误：URL 只填域名未填目录；使用登录密码而非应用密码；服务端禁止第三方客户端访问。',
  },
};

const config = ref<SyncConfigView | null>(null);
const active = ref<ProviderKey>('GITEE');
const showAdvanced = ref(!props.simple);
watch(active, (key) => { if (key !== 'GITEE') showAdvanced.value = true; });
const busy = ref(false);
const banner = ref<{ kind: 'ok' | 'fail' | 'info'; title: string; detail: string; hint: string; endpoint: string } | null>(null);
const error = ref('');

const form = reactive({
  github: { repo: '', branch: 'main', token: '' },
  gitee: { repo: '', branch: 'master', apiRoot: 'https://gitee.com/api/v5', token: '' },
  gitlab: { project: '', branch: 'main', apiRoot: 'https://gitlab.com/api/v4', token: '' },
  s3: { endpoint: '', region: 'us-east-1', bucket: '', accessKey: '', secretKey: '' },
  webdav: { url: '', username: '', password: '' },
});

const activeView = computed(() => config.value?.[active.value.toLowerCase() as 'gitee' | 'github' | 'gitlab' | 's3' | 'webdav']);
const tokenHint = computed(() => activeView.value?.tokenHint || '');
const hasToken = computed(() => Boolean(activeView.value?.hasToken));
const sourceLabel = computed(() => (config.value?.source === 'DB' ? '已保存到当前账号' : '仅服务端环境变量默认值'));
const guide = computed(() => guides[active.value]);

function fillForm(view: SyncConfigView): void {
  config.value = view;
  const pick = (v: { repo?: string; project?: string; branch?: string; apiRoot?: string; endpoint?: string; region?: string; bucket?: string; accessKey?: string; url?: string; username?: string } | undefined) => v ?? {};
  const gitee = pick(view.gitee);
  const github = pick(view.github);
  const gitlab = pick(view.gitlab);
  const s3 = pick(view.s3);
  const webdav = pick(view.webdav);
  form.gitee = { repo: gitee.repo ?? '', branch: gitee.branch ?? 'master', apiRoot: gitee.apiRoot ?? 'https://gitee.com/api/v5', token: '' };
  form.github = { repo: github.repo ?? '', branch: github.branch ?? 'main', token: '' };
  form.gitlab = { project: gitlab.project ?? '', branch: gitlab.branch ?? 'main', apiRoot: gitlab.apiRoot ?? 'https://gitlab.com/api/v4', token: '' };
  form.s3 = { endpoint: s3.endpoint ?? '', region: s3.region ?? 'us-east-1', bucket: s3.bucket ?? '', accessKey: s3.accessKey ?? '', secretKey: '' };
  form.webdav = { url: webdav.url ?? '', username: webdav.username ?? '', password: '' };
  const provider = view.provider.toUpperCase() as ProviderKey;
  active.value = tabs.some(t => t.key === provider) ? provider : 'GITEE';
  error.value = '';
}

/** 区分鉴权失效与同步源配置错误，避免把登录问题误导成 Gitee 参数问题 */
function failureBanner(action: string, e: unknown, configHint: string): { kind: 'fail'; title: string; detail: string; hint: string; endpoint: string } {
  const detail = `${action}失败：${e instanceof Error ? e.message : String(e)}`;
  const isAuth = (e instanceof ApiError && (e.code === 401 || e.code === 403))
    || /登录已失效|登录已过期|账号已被封禁/.test(detail);
  return isAuth
    ? {
        kind: 'fail',
        title: '登录状态不可用',
        detail,
        hint: '这不是同步源配置问题：请点顶栏「登录 / 注册」重新登录后再试，本地笔记不受影响；若明确提示账号已被封禁，请联系管理员解封。',
        endpoint: '',
      }
    : { kind: 'fail', title: `${action}失败`, detail, hint: configHint, endpoint: '' };
}

async function loadConfig(): Promise<void> {
  if (!props.loggedIn) return;
  try {
    fillForm(await getSyncConfig());
  } catch (e) {
    error.value = `读取同步配置失败：${e instanceof Error ? e.message : String(e)}`;
    banner.value = failureBanner('读取同步配置', e, '请确认后端已启动，并在左侧菜单「系统与管理 → 界面与服务」点「重新检测」核对后端地址。');
  }
}

watch(() => props.loggedIn, () => { void loadConfig(); });
onMounted(() => { void loadConfig(); });

/** 保存前做明确的前端校验，避免把明显填错的地址送到后端。 */
function validate(): string {
  const p = active.value;
  const checkRepo = (value: string, label: string): string => {
    const v = value.trim();
    if (!v) return `请填写${label}`;
    if (v.includes('://') || v.endsWith('.git') || !/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(v)) {
      return `${label}应填 owner/repo（不含 https:// 与 .git），例如 gaoshuai0419/vault-flow`;
    }
    return '';
  };
  const checkApiRoot = (value: string, example: string): string => {
    const v = value.trim();
    if (!v) return `请填写 API 根地址（默认 ${example}）`;
    if (v.toLowerCase().includes('.git')) return `API 根地址不能填仓库克隆地址（.git），请填 ${example}`;
    if (!/^https?:\/\//i.test(v)) return `API 根地址需以 http:// 或 https:// 开头，例如 ${example}`;
    const segs = v.replace(/^https?:\/\/[^/]+/, '').split('/').filter(Boolean).length;
    if (segs > 2) return `API 根地址应为 REST 接口根路径，例如 ${example}，不要填仓库页面或克隆地址`;
    return '';
  };
  if (p === 'GITEE') {
    return checkRepo(form.gitee.repo, 'Gitee「仓库」')
      || checkApiRoot(form.gitee.apiRoot, 'https://gitee.com/api/v5')
      || (!form.gitee.token.trim() && !hasToken.value ? '请填写 Gitee 私人令牌（需 repo 权限）' : '');
  }
  if (p === 'GITHUB') {
    return checkRepo(form.github.repo, 'GitHub「仓库」')
      || (!form.github.token.trim() && !hasToken.value ? '请填写 GitHub Personal Access Token（需 Contents 读写）' : '');
  }
  if (p === 'GITLAB') {
    return checkRepo(form.gitlab.project, 'GitLab「项目」')
      || checkApiRoot(form.gitlab.apiRoot, 'https://gitlab.com/api/v4')
      || (!form.gitlab.token.trim() && !hasToken.value ? '请填写 GitLab Access Token（需 api 权限）' : '');
  }
  if (p === 'S3') {
    if (!form.s3.bucket.trim() || !form.s3.accessKey.trim()) return '请填写 Bucket 与 Access Key';
    if (!/^https?:\/\//i.test(form.s3.endpoint.trim())) return '对象存储服务地址需以 http:// 或 https:// 开头';
    return !form.s3.secretKey.trim() && !hasToken.value ? '请填写 Secret Key' : '';
  }
  if (!/^https?:\/\//i.test(form.webdav.url.trim())) return '网盘服务地址需以 http:// 或 https:// 开头';
  if (!form.webdav.username.trim()) return '请填写网盘用户名';
  return !form.webdav.password.trim() && !hasToken.value ? '请填写网盘密码（应用专用密码）' : '';
}

function buildPayload(): SyncConfigSaveRequest {
  return {
    provider: active.value,
    gitee: { ...form.gitee },
    github: { ...form.github },
    gitlab: { ...form.gitlab },
    s3: { ...form.s3 },
    webdav: { ...form.webdav },
  };
}

async function save(silent = false): Promise<boolean> {
  const invalid = validate();
  if (invalid) {
    banner.value = { kind: 'fail', title: '配置填写有误', detail: invalid, hint: guide.value.pitfall, endpoint: '' };
    return false;
  }
  busy.value = true;
  error.value = '';
  banner.value = null;
  try {
    const updated = await saveSyncConfig(buildPayload());
    fillForm(updated);
    emit('changed');
    if (!silent) {
      banner.value = {
        kind: 'ok',
        title: `${active.value} 配置已保存并启用`,
        detail: '凭据已加密保存到当前账号，令牌明文不会回传前端。',
        hint: '建议点击「测试连接」，确认令牌、仓库与分支均可访问后再同步。',
        endpoint: '',
      };
      emit('notify', banner.value.title);
    }
    return true;
  } catch (e) {
    error.value = `保存失败：${e instanceof Error ? e.message : String(e)}`;
    const netFail = error.value.includes('无法连接后端服务');
    banner.value = failureBanner('保存配置', e, netFail ? '这不是 Gitee 配置问题：前端没连上后端。请确认服务已启动，到左侧菜单「系统与管理 → 界面与服务」点「重新检测」核对后端地址后重试。' : guide.value.pitfall);
    return false;
  } finally {
    busy.value = false;
  }
}

async function test(): Promise<void> {
  if (!(await save(true))) return;
  busy.value = true;
  banner.value = { kind: 'info', title: `正在检测 ${active.value} 远端连接…`, detail: '校验令牌、仓库/存储与分支权限，请稍候。', hint: '', endpoint: '' };
  try {
    const result: SyncTestResult = await diagnoseSyncProvider(active.value);
    banner.value = {
      kind: result.ok ? 'ok' : 'fail',
      title: result.ok ? `${result.provider} · ${result.message}` : `${result.provider} · ${result.message}`,
      detail: result.detail,
      hint: result.hint,
      endpoint: result.endpoint,
    };
    emit('changed');
    emit('notify', banner.value.title);
  } catch (e) {
    error.value = `测试失败：${e instanceof Error ? e.message : String(e)}`;
    banner.value = failureBanner('连接诊断请求', e, '确认后端服务在线、登录有效，然后重试。');
  } finally {
    busy.value = false;
  }
}

async function reset(): Promise<void> {
  busy.value = true;
  error.value = '';
  banner.value = null;
  try {
    await resetSyncConfig();
    await loadConfig();
    emit('changed');
    banner.value = {
      kind: 'info',
      title: '已恢复服务端环境变量默认配置',
      detail: '账号级配置已删除；默认 SYNC_PROVIDER=NONE（关闭同步）。',
      hint: '如需再次启用远程同步，请重新填写并测试连接。',
      endpoint: '',
    };
    emit('notify', banner.value.title);
  } catch (e) {
    error.value = `重置失败：${e instanceof Error ? e.message : String(e)}`;
    banner.value = failureBanner('重置', e, '');
  } finally {
    busy.value = false;
  }
}

/** 供设置页同步源总览的「诊断」按钮调用 */
async function diagnoseProvider(type: string): Promise<void> {
  active.value = type as ProviderKey;
  banner.value = null;
  await test();
}

defineExpose({ diagnoseProvider });
</script>

<template>
  <div class="sync-config-panel">
    <div class="panel-head">
      <div>
        <h3>{{ props.simple ? '云同步与备份' : '远程同步配置' }}</h3>
        <p>{{ props.simple ? '推荐先用 Gitee 免费仓库做多端同步；也可直接备份到本地。只有测试通过后才启用同步。' : '远程同步是可选功能；只有在此保存并测试通过后才启用。凭据加密存于服务端，按用户隔离。' }}</p>
      </div>
      <span class="badge">{{ props.simple ? '推荐' : 'REMOTE' }}</span>
    </div>

    <div v-if="!loggedIn" class="login-tip">请先点顶栏「登录 / 注册」，再开启云同步；未配置时笔记仍离线可用 · 存在本机。</div>

    <template v-else>
      <div class="source-line">
        <span>当前生效：<strong>{{ config?.provider ?? 'NONE' }}</strong></span>
        <span class="dot">·</span>
        <span>{{ sourceLabel }}</span>
      </div>

      <div class="tabs">
        <button
          v-for="tab in primaryTabs"
          :key="tab.key"
          class="tab"
          :class="{ selected: active === tab.key }"
          :disabled="busy"
          @click="active = tab.key; banner = null; error = ''"
        >{{ tab.label }}</button>
        <details v-if="props.simple" class="adv-storage" :open="showAdvanced">
          <summary>高级存储与自定义同步（网盘 / 对象存储 / 代码库）</summary>
          <div class="tabs">
            <button
              v-for="tab in advancedTabs"
              :key="tab.key"
              class="tab"
              :class="{ selected: active === tab.key }"
              :disabled="busy"
              @click="active = tab.key; banner = null; error = ''; showAdvanced = true"
            >{{ tab.label }}</button>
          </div>
        </details>
      </div>

      <div class="guide-box">
        <strong>{{ active }} 填写步骤</strong>
        <ol>
          <li v-for="(step, i) in guide.steps" :key="i">{{ step }}</li>
        </ol>
        <p class="pitfall">{{ guide.pitfall }}</p>
      </div>

      <div class="fields">
        <!-- Gitee -->
        <template v-if="active === 'GITEE'">
          <label class="field"><span>仓库（owner/repo，不带 https 与 .git）</span><input v-model="form.gitee.repo" placeholder="例如 gaoshuai0419/vault-flow" :disabled="busy" /></label>
          <div class="field-row">
            <label class="field"><span>分支（需在仓库中已存在）</span><input v-model="form.gitee.branch" placeholder="master 或 main" :disabled="busy" /></label>
            <label class="field"><span>API 根地址（REST，非 .git 克隆地址）</span><input v-model="form.gitee.apiRoot" placeholder="https://gitee.com/api/v5" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>私人令牌 <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.gitee.token" type="password" autocomplete="off" placeholder="gitee.com/profile/personal_access_tokens，需 repo 权限" :disabled="busy" />
          </label>
        </template>

        <!-- GitHub -->
        <template v-else-if="active === 'GITHUB'">
          <label class="field"><span>仓库（owner/repo）</span><input v-model="form.github.repo" placeholder="例如 shmilylyp/VaultFlow" :disabled="busy" /></label>
          <label class="field"><span>分支</span><input v-model="form.github.branch" placeholder="main" :disabled="busy" /></label>
          <label class="field">
            <span>Personal Access Token <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.github.token" type="password" autocomplete="off" placeholder="需 Contents 读写权限" :disabled="busy" />
          </label>
        </template>

        <!-- GitLab -->
        <template v-else-if="active === 'GITLAB'">
          <label class="field"><span>项目（group/project 或数字 ID）</span><input v-model="form.gitlab.project" placeholder="例如 mygroup/vaultflow-notes" :disabled="busy" /></label>
          <div class="field-row">
            <label class="field"><span>分支</span><input v-model="form.gitlab.branch" placeholder="main" :disabled="busy" /></label>
            <label class="field"><span>API 根地址（REST，非 .git 克隆地址）</span><input v-model="form.gitlab.apiRoot" placeholder="https://gitlab.com/api/v4" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>Access Token <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.gitlab.token" type="password" autocomplete="off" placeholder="需 api 权限" :disabled="busy" />
          </label>
        </template>

        <!-- S3 -->
        <template v-else-if="active === 'S3'">
          <div class="field-row">
            <label class="field"><span>服务地址（Endpoint）</span><input v-model="form.s3.endpoint" placeholder="https://s3.amazonaws.com" :disabled="busy" /></label>
            <label class="field"><span>存储区域（Region）</span><input v-model="form.s3.region" placeholder="us-east-1" :disabled="busy" /></label>
          </div>
          <div class="field-row">
            <label class="field"><span>存储空间（Bucket）</span><input v-model="form.s3.bucket" placeholder="vaultflow-sync" :disabled="busy" /></label>
            <label class="field"><span>访问密钥（Access Key）</span><input v-model="form.s3.accessKey" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>秘密密钥（Secret Key）<em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.s3.secretKey" type="password" autocomplete="off" :disabled="busy" />
          </label>
        </template>

        <!-- WebDAV -->
        <template v-else>
          <label class="field"><span>网盘地址（完整目录，WebDAV）</span><input v-model="form.webdav.url" placeholder="https://dav.example.com/notes" :disabled="busy" /></label>
          <div class="field-row">
            <label class="field"><span>用户名</span><input v-model="form.webdav.username" :disabled="busy" /></label>
            <label class="field">
              <span>密码 <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
              <input v-model="form.webdav.password" type="password" autocomplete="off" :disabled="busy" />
            </label>
          </div>
        </template>
      </div>

      <p class="field-hint">笔记保存在远端仓库的 <code>notes/&lt;用户ID&gt;/</code> 目录，不同账号互不干扰；保存配置即切换为当前同步源。</p>

      <div class="actions">
        <button class="primary-btn" :disabled="busy" @click="save()">{{ busy ? '处理中…' : '保存配置并启用' }}</button>
        <button class="test-btn" :disabled="busy" @click="test">{{ busy ? '检测中…' : '测试连接' }}</button>
        <button class="secondary-btn" :disabled="busy" @click="reset">恢复环境变量默认</button>
      </div>

      <div v-if="banner" class="test-banner" :class="banner.kind" role="status">
        <div class="test-banner-head">
          <span class="test-icon" aria-hidden="true">{{ banner.kind === 'ok' ? '✓' : banner.kind === 'fail' ? '!' : '…' }}</span>
          <strong>{{ banner.title }}</strong>
        </div>
        <p v-if="banner.detail" class="test-detail">{{ banner.detail }}</p>
        <p v-if="banner.endpoint" class="test-endpoint">检测目标：{{ banner.endpoint }}</p>
        <p v-if="banner.hint" class="test-hint">{{ banner.hint }}</p>
      </div>
      <div v-if="error && !banner" class="status error">{{ error }}</div>
    </template>
  </div>
</template>

<style scoped>
.sync-config-panel { max-width: 820px; }
.panel-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; padding-bottom: 14px; border-bottom: 1px solid var(--line); }
.panel-head h3 { margin: 0; font-family: var(--font-display); font-size: 18px; font-weight: 600; color: var(--ink); }
.panel-head p { margin: 6px 0 0; font-size: 11.5px; color: var(--ink-3); line-height: 1.6; }
.badge { padding: 3px 9px; border: 1px solid #cbe6eb; border-radius: 20px; background: var(--sea-soft); color: var(--sea-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; letter-spacing: .14em; }
.login-tip { margin-bottom: 16px; padding: 10px 12px; border-radius: 10px; background: var(--sky-soft); border: 1px solid #d2e8f6; color: #2c6f93; font-size: 12px; }
.source-line { display: flex; align-items: center; gap: 8px; margin-bottom: 14px; font-size: 11.5px; color: var(--ink-3); }
.source-line strong { font-family: var(--font-mono); color: var(--sea-deep); }
.dot { color: var(--line-strong); }
.tabs { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 14px; }
.tab {
  height: 33px; padding: 0 15px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet-soft); color: var(--ink-2); font-size: 12px; cursor: pointer;
  transition: all .15s ease;
}
.tab:hover:not(.selected) { border-color: var(--sea); color: var(--sea-deep); }
.tab.selected { border-color: transparent; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 2px 8px rgba(43, 144, 163, .22); }
.tab:disabled { opacity: .5; }
.guide-box {
  margin-bottom: 16px; padding: 11px 14px; border: 1px solid #d2e8ef; border-left: 3px solid var(--sea);
  border-radius: 10px; background: var(--sky-1); font-size: 11px; color: var(--ink-2); line-height: 1.65;
}
.guide-box > strong { color: var(--sea-deep); font-size: 11.5px; }
.guide-box ol { margin: 6px 0 6px; padding-left: 18px; }
.guide-box li { margin: 2px 0; }
.guide-box .pitfall { margin: 6px 0 0; padding-top: 6px; border-top: 1px dashed #c9e2ea; color: #a8614f; }
.fields { display: grid; gap: 14px; }
.field-row { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.field { display: grid; gap: 6px; }
.field span { font-size: 11.5px; font-weight: 600; color: var(--ink-2); }
.field em { font-weight: 400; font-style: normal; color: var(--ink-4); }
.field input {
  height: 39px; padding: 0 12px; border: 1px solid var(--line); border-radius: 9px;
  font-size: 12.5px; color: var(--ink); outline: none; background: var(--sheet-soft);
}
.field input:focus { border-color: var(--sea); background: var(--sheet); }
.field-hint { margin: 14px 0 0; font-size: 11px; color: var(--ink-3); }
.field-hint code { font-family: var(--font-mono); color: var(--sea-deep); background: var(--sea-soft); padding: 1px 5px; border-radius: 4px; }
.actions { display: flex; flex-wrap: wrap; gap: 9px; margin-top: 20px; padding-top: 16px; border-top: 1px dashed var(--line); }
.primary-btn, .test-btn, .secondary-btn {
  height: 36px; padding: 0 16px; border-radius: 9px; font-size: 12px; cursor: pointer;
  transition: all .15s ease;
}
.primary-btn { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43, 144, 163, .22); }
.primary-btn:hover:not(:disabled) { box-shadow: 0 5px 14px rgba(43, 144, 163, .28); }
.test-btn { border: 1px solid var(--sea); background: var(--sea-soft); color: var(--sea-deep); font-weight: 600; }
.test-btn:hover:not(:disabled) { background: #d7eef2; }
.secondary-btn { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.secondary-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.primary-btn:disabled, .test-btn:disabled, .secondary-btn:disabled { opacity: .45; }
.test-banner {
  margin-top: 14px; padding: 13px 15px; border-radius: 11px; border: 1px solid var(--line);
  font-size: 11.5px; line-height: 1.6;
}
.test-banner.ok { background: #edf8f2; border-color: #b7dfc7; color: #246647; }
.test-banner.fail { background: #fdf2f0; border-color: #f0c9c2; color: #a54e41; }
.test-banner.info { background: var(--sky-1); border-color: #c7e2ee; color: var(--sea-deep); }
.test-banner-head { display: flex; align-items: center; gap: 8px; }
.test-banner-head strong { font-size: 13px; }
.test-icon {
  width: 20px; height: 20px; flex: none; display: grid; place-items: center;
  border-radius: 50%; background: currentColor; color: #fff; font-size: 11px; font-weight: 700;
}
.test-banner.ok .test-icon { background: #3a9a6c; }
.test-banner.fail .test-icon { background: #ce6a59; }
.test-banner.info .test-icon { background: var(--sea); }
.test-banner p { margin: 6px 0 0 28px; word-break: break-word; }
.test-endpoint { font-family: var(--font-mono); font-size: 10.5px; opacity: .85; }
.test-hint { opacity: .9; }
.status { margin-top: 12px; font-size: 12px; color: var(--leaf-deep); word-break: break-all; }
.status.error { color: #c96a5b; }
.adv-storage { margin-top: 8px; width: 100%; }
.adv-storage summary { cursor: pointer; font-size: 12px; color: var(--sea-deep); padding: 6px 2px; }
.adv-storage .tabs { margin-top: 8px; }
@media (max-width: 640px) { .field-row { grid-template-columns: 1fr; } }
</style>
