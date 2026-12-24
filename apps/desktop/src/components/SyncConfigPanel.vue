<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import type { SyncConfigSaveRequest, SyncConfigView } from '@vaultflow/shared-types';
import { useSyncStore } from '../stores/sync';

const props = defineProps<{ loggedIn: boolean }>();
const emit = defineEmits<{ notify: [message: string]; changed: [] }>();
const { getSyncConfig, saveSyncConfig, resetSyncConfig, testSyncProvider } = useSyncStore();

type ProviderKey = 'GITEE' | 'GITHUB' | 'GITLAB' | 'S3' | 'WEBDAV';
const tabs: { key: ProviderKey; label: string }[] = [
  { key: 'GITEE', label: 'Gitee' },
  { key: 'GITHUB', label: 'GitHub' },
  { key: 'GITLAB', label: 'GitLab' },
  { key: 'S3', label: 'S3' },
  { key: 'WEBDAV', label: 'WebDAV' },
];

const config = ref<SyncConfigView | null>(null);
const active = ref<ProviderKey>('GITEE');
const busy = ref(false);
const status = ref('');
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

async function loadConfig(): Promise<void> {
  if (!props.loggedIn) return;
  try {
    fillForm(await getSyncConfig());
  } catch (e) {
    error.value = `读取同步配置失败：${e instanceof Error ? e.message : String(e)}`;
  }
}

watch(() => props.loggedIn, () => { void loadConfig(); });
onMounted(() => { void loadConfig(); });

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
  busy.value = true;
  error.value = '';
  status.value = '';
  try {
    const updated = await saveSyncConfig(buildPayload());
    fillForm(updated);
    emit('changed');
    if (!silent) {
      status.value = `${active.value} 配置已保存并设为当前同步源`;
      emit('notify', status.value);
    }
    return true;
  } catch (e) {
    error.value = `保存失败：${e instanceof Error ? e.message : String(e)}`;
    return false;
  } finally {
    busy.value = false;
  }
}

async function test(): Promise<void> {
  if (!(await save(true))) return;
  busy.value = true;
  try {
    const ok = await testSyncProvider(active.value);
    status.value = ok ? `${active.value} 连通性测试通过` : `${active.value} 远端连接失败，请检查令牌与仓库`;
    emit('notify', status.value);
    emit('changed');
  } catch (e) {
    error.value = `测试失败：${e instanceof Error ? e.message : String(e)}`;
  } finally {
    busy.value = false;
  }
}

async function reset(): Promise<void> {
  busy.value = true;
  error.value = '';
  status.value = '';
  try {
    await resetSyncConfig();
    await loadConfig();
    emit('changed');
    status.value = '已恢复服务端环境变量默认配置';
    emit('notify', status.value);
  } catch (e) {
    error.value = `重置失败：${e instanceof Error ? e.message : String(e)}`;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <div class="sync-config-panel">
    <div class="panel-head">
      <div>
        <h3>远程同步配置</h3>
        <p>填写 Gitee / GitHub / GitLab 仓库与访问令牌，凭据加密存于服务端，按用户隔离且不会回传明文。</p>
      </div>
      <span class="badge">REMOTE</span>
    </div>

    <div v-if="!loggedIn" class="login-tip">请先登录后再配置远程同步源。</div>

    <template v-else>
      <div class="source-line">
        <span>当前生效：<strong>{{ config?.provider ?? 'NONE' }}</strong></span>
        <span class="dot">·</span>
        <span>{{ sourceLabel }}</span>
      </div>

      <div class="tabs">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="tab"
          :class="{ selected: active === tab.key }"
          :disabled="busy"
          @click="active = tab.key; status = ''; error = ''"
        >{{ tab.label }}</button>
      </div>

      <div class="fields">
        <!-- Gitee -->
        <template v-if="active === 'GITEE'">
          <label class="field"><span>仓库（owner/repo）</span><input v-model="form.gitee.repo" placeholder="例如 shmilylyp/VaultFlow" :disabled="busy" /></label>
          <div class="field-row">
            <label class="field"><span>分支</span><input v-model="form.gitee.branch" placeholder="master" :disabled="busy" /></label>
            <label class="field"><span>API 地址</span><input v-model="form.gitee.apiRoot" placeholder="https://gitee.com/api/v5" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>私人令牌 <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.gitee.token" type="password" autocomplete="off" placeholder="gitee.com/profile/personal_access_tokens" :disabled="busy" />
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
            <label class="field"><span>API 地址</span><input v-model="form.gitlab.apiRoot" placeholder="https://gitlab.com/api/v4" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>Access Token <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.gitlab.token" type="password" autocomplete="off" placeholder="需 api 权限" :disabled="busy" />
          </label>
        </template>

        <!-- S3 -->
        <template v-else-if="active === 'S3'">
          <div class="field-row">
            <label class="field"><span>Endpoint</span><input v-model="form.s3.endpoint" placeholder="https://s3.amazonaws.com" :disabled="busy" /></label>
            <label class="field"><span>Region</span><input v-model="form.s3.region" placeholder="us-east-1" :disabled="busy" /></label>
          </div>
          <div class="field-row">
            <label class="field"><span>Bucket</span><input v-model="form.s3.bucket" placeholder="vaultflow-sync" :disabled="busy" /></label>
            <label class="field"><span>Access Key</span><input v-model="form.s3.accessKey" :disabled="busy" /></label>
          </div>
          <label class="field">
            <span>Secret Key <em v-if="hasToken">（已保存 {{ tokenHint }}，留空保留）</em></span>
            <input v-model="form.s3.secretKey" type="password" autocomplete="off" :disabled="busy" />
          </label>
        </template>

        <!-- WebDAV -->
        <template v-else>
          <label class="field"><span>WebDAV URL</span><input v-model="form.webdav.url" placeholder="https://dav.example.com/notes" :disabled="busy" /></label>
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
        <button class="secondary-btn" :disabled="busy" @click="test">测试连接</button>
        <button class="secondary-btn" :disabled="busy" @click="reset">恢复环境变量默认</button>
      </div>

      <div v-if="error" class="status error">{{ error }}</div>
      <div v-else-if="status" class="status">{{ status }}</div>
    </template>
  </div>
</template>

<style scoped>
.sync-config-panel { padding: 24px 28px 28px; max-width: 820px; }
.panel-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; padding-bottom: 14px; border-bottom: 1px solid var(--line); }
.panel-head h3 { margin: 0; font-family: var(--font-display); font-size: 18px; font-weight: 600; color: var(--ink); }
.panel-head p { margin: 6px 0 0; font-size: 11.5px; color: var(--ink-3); line-height: 1.6; }
.badge { padding: 3px 9px; border: 1px solid #cbe6eb; border-radius: 20px; background: var(--sea-soft); color: var(--sea-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; letter-spacing: .14em; }
.login-tip { margin-bottom: 16px; padding: 10px 12px; border-radius: 10px; background: var(--sky-soft); border: 1px solid #d2e8f6; color: #2c6f93; font-size: 12px; }
.source-line { display: flex; align-items: center; gap: 8px; margin-bottom: 14px; font-size: 11.5px; color: var(--ink-3); }
.source-line strong { font-family: var(--font-mono); color: var(--sea-deep); }
.dot { color: var(--line-strong); }
.tabs { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 18px; }
.tab {
  height: 33px; padding: 0 15px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet-soft); color: var(--ink-2); font-size: 12px; cursor: pointer;
  transition: all .15s ease;
}
.tab:hover:not(.selected) { border-color: var(--sea); color: var(--sea-deep); }
.tab.selected { border-color: transparent; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 2px 8px rgba(43, 144, 163, .22); }
.tab:disabled { opacity: .5; }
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
.primary-btn, .secondary-btn {
  height: 36px; padding: 0 16px; border-radius: 9px; font-size: 12px; cursor: pointer;
  transition: all .15s ease;
}
.primary-btn { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43, 144, 163, .22); }
.primary-btn:hover:not(:disabled) { box-shadow: 0 5px 14px rgba(43, 144, 163, .28); }
.secondary-btn { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.secondary-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.primary-btn:disabled, .secondary-btn:disabled { opacity: .45; }
.status { margin-top: 12px; font-size: 12px; color: var(--leaf-deep); word-break: break-all; }
.status.error { color: #c96a5b; }
@media (max-width: 640px) { .field-row { grid-template-columns: 1fr; } }
</style>
