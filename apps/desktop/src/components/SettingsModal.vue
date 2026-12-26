<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AgentConfig, AiProviderView, Note, SyncProviderInfo } from '@vaultflow/shared-types';
import SyncConfigPanel from './SyncConfigPanel.vue';
import LocalFilePanel from './LocalFilePanel.vue';
import LicensePanel from './LicensePanel.vue';
import ImportPanel from './ImportPanel.vue';
import TopupPanel from './TopupPanel.vue';
import OpsPanel from './OpsPanel.vue';
import WritingCoinsSettings from './WritingCoinsSettings.vue';
import { useSyncStore } from '../stores/sync';
import { useAiStore } from '../stores/ai';
import { EXTERNAL_TOOLS, useExternalTools } from '../stores/externalTools';
import { DEFAULT_BASE_URL, detectApiBaseUrl, getApiBaseUrl, hasExplicitApiBase, setApiBaseUrl } from '../apiBase';

export type SettingsSection =
  | 'profile' | 'privacy' | 'license' | 'sync' | 'ai' | 'agent' | 'billing' | 'external' | 'import' | 'local' | 'ops' | 'appearance' | 'writing-coins';

export type SettingsLayout = {
  railCollapsed: boolean;
  sidebarCollapsed: boolean;
  notesCollapsed: boolean;
  directoryCollapsed: boolean;
  tagsCollapsed: boolean;
};

const props = defineProps<{
  open: boolean;
  initialSection?: SettingsSection;
  loggedIn: boolean;
  layout: SettingsLayout;
  version: string;
  note: Note | null;
  notes: Note[];
  folderPaths: Record<string, string>;
  syncing: boolean;
  statusLabel: string;
  providers: SyncProviderInfo[];
  startView: 'dashboard' | 'notes';
}>();

const emit = defineEmits<{
  close: [];
  notify: [message: string];
  changed: [];
  'update:layout': [patch: Partial<SettingsLayout>];
  'update:startView': [view: 'dashboard' | 'notes'];
  'open-export': [];
  'open-full-backup': [];
  'reopen-onboarding': [];
  'check-update': [];
  'open-help': [tab: 'remote' | 'system'];
}>();

type SettingsGroupKey = 'account' | 'data' | 'intelligence' | 'system';
type SettingsNavItem = { key: SettingsSection; label: string; en: string; icon: string; group: SettingsGroupKey };

const groups: { key: SettingsGroupKey; label: string; en: string }[] = [
  { key: 'account', label: '账号与权益', en: 'ACCOUNT' },
  { key: 'data', label: '数据与同步', en: 'DATA' },
  { key: 'intelligence', label: '智能与开放', en: 'INTELLIGENCE' },
  { key: 'system', label: '系统与管理', en: 'SYSTEM' },
];

const sections: SettingsNavItem[] = [
  { key: 'profile', label: '个人信息', en: 'PROFILE', group: 'account', icon: 'M10 10a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM3.5 16.5a6.5 6.5 0 0 1 13 0' },
  { key: 'privacy', label: '账号与隐私', en: 'PRIVACY', group: 'account', icon: 'M10 2.5l6 2.5v5c0 3.6-2.4 6.4-6 7.5-3.6-1.1-6-3.9-6-7.5V5zM7.5 10l1.8 1.8 3.4-3.6' },
  { key: 'license', label: '权益与许可', en: 'LICENSE', group: 'account', icon: 'M10 2.5l6 2.5v5c0 3.6-2.4 6.4-6 7.5-3.6-1.1-6-3.9-6-7.5V5zM7.5 10l1.8 1.8 3.4-3.6' },
  { key: 'sync', label: '远程同步', en: 'SYNC', group: 'data', icon: 'M16.5 7A6.5 6.5 0 0 0 5.2 5.3L3.5 7M3.5 13A6.5 6.5 0 0 0 14.8 14.7l1.7-1.7M3.5 3.5V7H7M16.5 16.5V13H13' },
  { key: 'local', label: '本地文件', en: 'LOCAL', group: 'data', icon: 'M4 5.5A1.5 1.5 0 0 1 5.5 4h9A1.5 1.5 0 0 1 16 5.5v9A1.5 1.5 0 0 1 14.5 16h-9A1.5 1.5 0 0 1 4 14.5zM4 12.5h12' },
  { key: 'import', label: '一键导入', en: 'IMPORT', group: 'data', icon: 'M10 3v9M6.5 8.5L10 12l3.5-3.5M4 14.5v1A1.5 1.5 0 0 0 5.5 17h9a1.5 1.5 0 0 0 1.5-1.5v-1' },
  { key: 'ai', label: 'AI 模型与密钥', en: 'MODELS', group: 'intelligence', icon: 'M10 2.5l1.6 4.9L16.5 9l-4.9 1.6L10 15.5l-1.6-4.9L3.5 9l4.9-1.6z' },
  { key: 'agent', label: 'Agent 与计费', en: 'AGENT', group: 'intelligence', icon: 'M4 4.5h12v11H4zM7 8h6M7 11h4M7 14h5' },
  { key: 'billing', label: '额度与加油包', en: 'QUOTA', group: 'intelligence', icon: 'M10 2.5l6.5 3.5v5c0 3.7-2.6 6.4-6.5 7.5-3.9-1.1-6.5-3.8-6.5-7.5V6zM7.5 10h5M10 7.5v5' },
  { key: 'external', label: '外部 AI 接入', en: 'CONNECT', group: 'intelligence', icon: 'M8.5 11.5a3.5 3.5 0 0 0 5 0l2-2a3.5 3.5 0 0 0-5-5l-1 1M11.5 8.5a3.5 3.5 0 0 0-5 0l-2 2a3.5 3.5 0 0 0 5 5l1-1' },
  { key: 'writing-coins', label: '写作反馈', en: 'WRITING', group: 'system', icon: 'M10 2.5a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15zM10 6v8M7 8h6M7 12h6' },
  { key: 'appearance', label: '界面与服务', en: 'SYSTEM', group: 'system', icon: 'M10 6.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7zM10 2.5v2M10 15.5v2M2.5 10h2M15.5 10h2M4.7 4.7l1.4 1.4M13.9 13.9l1.4 1.4M15.3 4.7l-1.4 1.4M6.1 13.9l-1.4 1.4' },
  { key: 'ops', label: '管理后台', en: 'OPS', group: 'system', icon: 'M3.5 16.5h13M5 13l3-3 2.5 2 4-5' },
];

const active = ref<SettingsSection>('profile');
const navQuery = ref('');
const openGroups = ref<SettingsGroupKey[]>(['account']);

function groupOf(section: SettingsSection): SettingsGroupKey {
  return sections.find((s) => s.key === section)?.group ?? 'account';
}
function expandGroup(section: SettingsSection): void {
  const group = groupOf(section);
  if (!openGroups.value.includes(group)) openGroups.value = [...openGroups.value, group];
}
function toggleGroup(key: SettingsGroupKey): void {
  openGroups.value = openGroups.value.includes(key)
    ? openGroups.value.filter((g) => g !== key)
    : [...openGroups.value, key];
}
function isGroupOpen(key: SettingsGroupKey): boolean {
  return Boolean(navQuery.value.trim()) || openGroups.value.includes(key);
}
function activeItemIn(group: SettingsGroupKey): SettingsNavItem | undefined {
  return sections.find((s) => s.group === group && s.key === active.value);
}
const groupedNav = computed(() => {
  const q = navQuery.value.trim().toLowerCase();
  return groups.map((group) => ({
    ...group,
    items: q
      ? sections.filter((s) => s.group === group.key
          && (s.label.toLowerCase().includes(q) || s.en.toLowerCase().includes(q) || group.label.toLowerCase().includes(q)))
      : sections.filter((s) => s.group === group.key),
  })).filter((g) => g.items.length > 0);
});
const {
  account, currentUser, profile, loadProfile, saveProfile, logout,
  loadProviders: loadSyncStoreProviders, switchProvider, syncNow, remoteConfigured,
  providers: syncProviders,
} = useSyncStore();
const syncPanelRef = ref<InstanceType<typeof SyncConfigPanel> | null>(null);

async function diagnoseSync(type: string): Promise<void> {
  if (syncPanelRef.value) await syncPanelRef.value.diagnoseProvider(type);
  else emit('notify', `请先在远程同步配置中选择 ${type}`);
}

async function enableSync(type: string): Promise<void> {
  await switchProvider(type);
  emit('changed');
  emit('notify', `已切换同步源为 ${type}，建议点击「测试连接」确认可用`);
}
const {
  selectedProviderId, agents, billing, callLogs, agentBusy,
  loadProviders: refreshAiStoreProviders, loadAgents, loadBilling, loadCallLogs,
  saveAgent, deleteAgent, changeBillingMode,
} = useAiStore();
const {
  tokens: extTokens, client: extClient, tokenName: extTokenName, writable: extWritable,
  allowKnowledgeAsk: extAllowKnowledge, expiresInDays: extExpiresDays, folderScope: extFolderScope,
  createdToken: extCreatedToken, notice: extNotice, busy: extBusy, endpoint: extEndpoint, useCloud: extUseCloud,
  loadTokens: loadExtTokens, loadEndpoint: loadExtEndpoint, createToken: createExtToken, revokeToken: revokeExtToken,
  copyText: copyExtText, mcpConfig: extMcpConfig, deepLink: extDeepLink, httpSnippet: extHttpSnippet, apiBase: extApiBase,
} = useExternalTools();
const currentTool = () => EXTERNAL_TOOLS.find((t) => t.id === extClient.value) ?? EXTERNAL_TOOLS[0];

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

// ---- 个人信息 ----
const profileForm = reactive({ username: '', currentPassword: '', newPassword: '', confirmPassword: '' });
const profileBusy = ref(false);
const profileError = ref('');
const profileSaved = ref('');
const displayName = computed(() => profile.value?.username || currentUser.value?.username || account.value || '本地用户');
const avatarLetter = computed(() => displayName.value.trim().charAt(0).toUpperCase() || 'V');

function syncProfileForm(): void {
  profileForm.username = displayName.value;
  profileForm.currentPassword = '';
  profileForm.newPassword = '';
  profileForm.confirmPassword = '';
  profileError.value = '';
  profileSaved.value = '';
}

async function submitProfile(): Promise<void> {
  profileError.value = '';
  profileSaved.value = '';
  const name = profileForm.username.trim();
  const newPwd = profileForm.newPassword;
  if (!name && !newPwd) {
    profileError.value = '请填写昵称或新密码';
    return;
  }
  if (newPwd) {
    if (newPwd.length < 6) {
      profileError.value = '新密码至少 6 位';
      return;
    }
    if (newPwd !== profileForm.confirmPassword) {
      profileError.value = '两次输入的新密码不一致';
      return;
    }
    if (!profileForm.currentPassword) {
      profileError.value = '修改密码需要填写当前密码';
      return;
    }
  }
  profileBusy.value = true;
  try {
    await saveProfile({
      username: name || undefined,
      currentPassword: newPwd ? profileForm.currentPassword : undefined,
      newPassword: newPwd || undefined,
    });
    syncProfileForm();
    profileSaved.value = '个人信息已保存';
    emit('notify', '个人信息已更新');
  } catch (e) {
    profileError.value = `保存失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    profileBusy.value = false;
  }
}

// ---- AI 模型 / BYOK ----
const aiProviders = ref<AiProviderView[]>([]);
const aiBusy = ref(false);
const aiError = ref('');
const aiForm = reactive({
  capability: 'LLM' as 'LLM' | 'OCR' | 'ASR',
  baseUrl: 'https://api.openai.com/v1',
  apiKey: '',
  modelName: 'gpt-4o-mini',
  isDefault: true,
});
const presets: { label: string; baseUrl: string; model: string }[] = [
  { label: 'OpenAI', baseUrl: 'https://api.openai.com/v1', model: 'gpt-4o-mini' },
  { label: 'DeepSeek', baseUrl: 'https://api.deepseek.com/v1', model: 'deepseek-chat' },
  { label: '通义千问', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', model: 'qwen-plus' },
  { label: '自定义兼容接口', baseUrl: '', model: '' },
];

async function loadAiProviders(): Promise<void> {
  if (!props.loggedIn) return;
  try {
    aiProviders.value = await api.listAiProviders();
  } catch (e) {
    aiError.value = `读取模型配置失败：${e instanceof ApiError ? e.message : String(e)}`;
  }
}

function applyPreset(preset: (typeof presets)[number]): void {
  if (preset.baseUrl) aiForm.baseUrl = preset.baseUrl;
  if (preset.model) aiForm.modelName = preset.model;
}

async function saveAiProvider(): Promise<void> {
  aiError.value = '';
  if (!aiForm.baseUrl.trim() || !aiForm.modelName.trim() || !aiForm.apiKey.trim()) {
    aiError.value = '请填写接口地址、模型名称与 API Key';
    return;
  }
  aiBusy.value = true;
  try {
    await api.saveAiProvider({
      capability: aiForm.capability,
      baseUrl: aiForm.baseUrl.trim(),
      apiKey: aiForm.apiKey.trim(),
      modelName: aiForm.modelName.trim(),
      isDefault: aiForm.isDefault,
    });
    aiForm.apiKey = '';
    await loadAiProviders();
    await refreshAiStoreProviders();
    emit('notify', 'AI 模型配置已保存（密钥加密存储）');
  } catch (e) {
    aiError.value = `保存失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    aiBusy.value = false;
  }
}

async function removeAiProvider(id: string): Promise<void> {
  aiBusy.value = true;
  try {
    await api.deleteAiProvider(id);
    await loadAiProviders();
    await refreshAiStoreProviders();
    emit('notify', '已删除该模型配置');
  } catch (e) {
    aiError.value = `删除失败：${e instanceof ApiError ? e.message : String(e)}`;
  } finally {
    aiBusy.value = false;
  }
}

// ---- Agent 与计费 ----
const agentDraft = ref<AgentConfig>({
  name: '', systemPrompt: '', scene: 'GENERAL', autoTag: false, weeklyReport: false,
  weeklyCron: '0 0 9 * * MON', enabled: true,
});
const billingModes: Array<'AUTO' | 'BYOK' | 'HOSTED'> = ['AUTO', 'BYOK', 'HOSTED'];

function editAgent(config: AgentConfig): void {
  agentDraft.value = { ...config };
}

async function submitAgent(): Promise<void> {
  if (!agentDraft.value.name?.trim()) return;
  await saveAgent({ ...agentDraft.value });
  agentDraft.value = {
    name: '', systemPrompt: '', scene: 'GENERAL', autoTag: false, weeklyReport: false,
    weeklyCron: '0 0 9 * * MON', enabled: true,
  };
  emit('notify', 'Agent 配置已保存');
}

// ---- 界面与服务 ----
const apiBaseDraft = ref(getApiBaseUrl());
const apiBaseSaved = ref('');
const layoutToggles: { key: keyof SettingsLayout; label: string; hint: string }[] = [
  { key: 'railCollapsed', label: '折叠左侧导航', hint: '收为 56px 图标条' },
  { key: 'sidebarCollapsed', label: '折叠目录与标签', hint: '收为 36px 竖条' },
  { key: 'notesCollapsed', label: '折叠笔记列表', hint: '给编辑器更多空间' },
  { key: 'directoryCollapsed', label: '折叠目录树内容', hint: '仅保留目录面板标题' },
  { key: 'tagsCollapsed', label: '折叠标签内容', hint: '仅保留标签面板标题' },
];

function saveApiBase(): void {
  const url = apiBaseDraft.value.trim().replace(/\/$/, '');
  if (url && !/^https?:\/\//i.test(url)) {
    apiBaseSaved.value = '请输入以 http:// 或 https:// 开头的地址';
    return;
  }
  setApiBaseUrl(url);
  apiBaseSaved.value = url ? `已设为 ${url}，立即生效` : `已恢复自动检测（当前 ${getApiBaseUrl()}），立即生效`;
  apiBaseDraft.value = getApiBaseUrl();
  emit('notify', apiBaseSaved.value);
}

async function detectBackend(): Promise<void> {
  setApiBaseUrl('');
  const found = await detectApiBaseUrl(true);
  apiBaseDraft.value = found;
  apiBaseSaved.value = `检测到后端：${found}（已设为自动检测，立即生效）`;
  emit('notify', apiBaseSaved.value);
}

function resetApiBase(): void {
  setApiBaseUrl('');
  apiBaseDraft.value = getApiBaseUrl();
  apiBaseSaved.value = `已恢复自动检测（当前 ${getApiBaseUrl()}），立即生效`;
}

function toggleLayout(key: keyof SettingsLayout): void {
  emit('update:layout', { [key]: !props.layout[key] });
}

// ---- 弹窗生命周期 ----
function onKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && props.open) emit('close');
}

watch(() => props.open, (isOpen) => {
  if (isOpen) {
    active.value = props.initialSection ?? 'profile';
    openGroups.value = [groupOf(active.value)];
    navQuery.value = '';
    profileError.value = '';
    profileSaved.value = '';
    aiError.value = '';
    apiBaseDraft.value = getApiBaseUrl();
    apiBaseSaved.value = '';
    syncProfileForm();
    window.addEventListener('keydown', onKeydown);
    void loadSection(active.value);
  } else {
    window.removeEventListener('keydown', onKeydown);
  }
});
watch(() => props.initialSection, (section) => {
  if (props.open && section) {
    active.value = section;
    expandGroup(section);
    void loadSection(section);
  }
});

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown));

const privacyApi = new ApiClient({ baseUrl: () => getApiBaseUrl(), getToken: () => useSyncStore().token.value });
const moderation = ref<{ provider: string; enabled: boolean } | null>(null);
const deletePassword = ref('');
const deleteConfirm = ref('');
const deleteBusy = ref(false);
const deleteError = ref('');

async function loadModeration(): Promise<void> {
  try {
    moderation.value = await privacyApi.moderationStatus();
  } catch {
    moderation.value = null;
  }
}

function openLegal(doc: 'privacy' | 'terms'): void {
  const base = getApiBaseUrl().replace(/\/+$/, '');
  window.open(`${base}/legal/${doc}`, '_blank', 'noopener');
}

async function handleDeleteAccount(): Promise<void> {
  deleteError.value = '';
  if (deleteConfirm.value !== 'DELETE') {
    deleteError.value = '请输入 DELETE 确认不可恢复的注销操作';
    return;
  }
  if (!deletePassword.value) {
    deleteError.value = '请输入当前登录密码';
    return;
  }
  deleteBusy.value = true;
  try {
    await privacyApi.deleteAccount(deletePassword.value);
    deletePassword.value = '';
    deleteConfirm.value = '';
    logout();
    emit('close');
    emit('changed');
    emit('notify', '账号与全部云端数据已彻底删除，本地笔记仍保留在本机');
  } catch (e) {
    deleteError.value = e instanceof Error ? e.message : String(e);
  } finally {
    deleteBusy.value = false;
  }
}

async function loadSection(section: SettingsSection): Promise<void> {
  if (section === 'privacy') {
    await loadModeration();
  } else if (section === 'profile') {
    if (props.loggedIn) await loadProfile();
    syncProfileForm();
  } else if (section === 'sync') {
    await loadSyncStoreProviders();
  } else if (section === 'ai') {
    await loadAiProviders();
  } else if (section === 'agent') {
    await loadAgents();
    await loadBilling();
    await loadCallLogs();
  } else if (section === 'external') {
    await loadExtTokens();
    await loadExtEndpoint();
  }
}

function selectSection(section: SettingsSection): void {
  active.value = section;
  expandGroup(section);
  void loadSection(section);
}

function handleLogout(): void {
  logout();
  emit('close');
  emit('notify', '已退出登录，笔记仍保存在本地');
}

function closeForLogin(): void {
  emit('close');
  emit('notify', '请点击顶栏「登录 / 注册」进入账号');
}

function reloadPage(): void {
  window.location.reload();
}

function onSyncChanged(): void {
  emit('changed');
  void loadSyncStoreProviders();
}
</script>

<template>
  <div v-if="open" class="settings-mask" @click.self="emit('close')">
    <section class="settings-dialog" role="dialog" aria-modal="true" aria-label="系统设置">
      <header class="settings-top">
        <div class="settings-brand">
          <span class="settings-eyebrow">VAULTFLOW · PREFERENCES</span>
          <h2>系统设置</h2>
          <p>按使用场景分组，快速找到需要调整的配置</p>
        </div>
        <button class="settings-close" title="关闭（Esc）" @click="emit('close')">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" aria-hidden="true">
            <path d="M5 5l10 10M15 5L5 15" />
          </svg>
        </button>
      </header>

      <div class="settings-body">
        <nav class="settings-nav" aria-label="设置分类">
          <label class="settings-nav-search">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" aria-hidden="true">
              <circle cx="9" cy="9" r="5.5" /><path d="M13.2 13.2l3.3 3.3" />
            </svg>
            <input v-model="navQuery" type="search" placeholder="搜索设置项" aria-label="搜索设置项" />
          </label>
          <div v-for="group in groupedNav" :key="group.key" class="settings-group">
            <button
              class="settings-group-head"
              :class="{ open: isGroupOpen(group.key) }"
              :aria-expanded="isGroupOpen(group.key)"
              @click="toggleGroup(group.key)"
            >
              <span class="settings-group-text">
                <strong>{{ group.label }}</strong>
                <em>{{ group.en }}</em>
              </span>
              <span class="settings-group-right">
                <small>{{ (!isGroupOpen(group.key) && activeItemIn(group.key)?.label) || group.items.length }}</small>
                <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M4 6l4 4 4-4" />
                </svg>
              </span>
            </button>
            <div v-if="isGroupOpen(group.key)" class="settings-group-items">
              <button
                v-for="item in group.items"
                :key="item.key"
                class="settings-nav-item"
                :class="{ active: active === item.key }"
                @click="selectSection(item.key)"
              >
                <svg class="settings-nav-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path :d="item.icon" />
                </svg>
                <span class="settings-nav-text">
                  <strong>{{ item.label }}</strong>
                  <em>{{ item.en }}</em>
                </span>
              </button>
            </div>
          </div>
          <div v-if="!groupedNav.length" class="settings-nav-empty">无匹配设置项</div>
          <div class="settings-nav-foot">v{{ version }}</div>
        </nav>

        <div class="settings-content">
          <!-- 个人信息 -->
          <div v-if="active === 'profile'" class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>个人信息</h3>
                <p>修改昵称与登录密码；修改成功后将自动刷新当前登录态。</p>
              </div>
              <span class="pane-badge">ACCOUNT</span>
            </div>

            <div v-if="!loggedIn" class="settings-empty">
              <p>当前处于本地模式，笔记仅保存在本机。登录后可同步账号信息与云端配置。</p>
              <button class="s-primary" @click="closeForLogin">前往登录</button>
            </div>

            <template v-else>
              <div class="identity-card">
                <div class="identity-avatar">{{ avatarLetter }}</div>
                <div class="identity-meta">
                  <strong>{{ displayName }}</strong>
                  <span>{{ profile?.email || currentUser?.email || account }}</span>
                </div>
                <div class="identity-plan">
                  <span class="plan-tag">{{ profile?.plan || currentUser?.plan || 'FREE' }}</span>
                  <em v-if="profile">额度 {{ profile.quotaUsed }} / {{ profile.quotaTotal }} tokens</em>
                </div>
              </div>

              <div class="form-grid">
                <label class="s-field">
                  <span>昵称</span>
                  <input v-model="profileForm.username" maxlength="64" placeholder="希望展示的昵称" :disabled="profileBusy" />
                </label>
                <label class="s-field">
                  <span>邮箱（登录账号，不可修改）</span>
                  <input :value="profile?.email || currentUser?.email || account" disabled />
                </label>
              </div>

              <div class="pane-divider"><span>修改密码（留空则不修改）</span></div>
              <div class="form-grid three">
                <label class="s-field">
                  <span>当前密码</span>
                  <input v-model="profileForm.currentPassword" type="password" autocomplete="current-password" placeholder="修改密码时必填" :disabled="profileBusy" />
                </label>
                <label class="s-field">
                  <span>新密码</span>
                  <input v-model="profileForm.newPassword" type="password" autocomplete="new-password" placeholder="至少 6 位" :disabled="profileBusy" />
                </label>
                <label class="s-field">
                  <span>确认新密码</span>
                  <input v-model="profileForm.confirmPassword" type="password" autocomplete="new-password" placeholder="再次输入新密码" :disabled="profileBusy" />
                </label>
              </div>

              <div class="s-actions">
                <button class="s-primary" :disabled="profileBusy" @click="submitProfile">{{ profileBusy ? '保存中…' : '保存个人信息' }}</button>
                <button class="s-secondary" @click="syncProfileForm">重置表单</button>
                <button class="s-danger" @click="handleLogout">退出登录</button>
              </div>
              <p v-if="profileError" class="s-status error">{{ profileError }}</p>
              <p v-else-if="profileSaved" class="s-status ok">{{ profileSaved }}</p>
            </template>

            <div class="pane-divider"><span>启动方式与更新</span></div>
            <div class="s-actions">
              <button class="s-primary" @click="emit('close'); emit('check-update')">检查更新</button>
              <button class="s-secondary" @click="emit('reopen-onboarding')">重新选择使用方式</button>
            </div>
          </div>

          <!-- 账号与隐私 / 合规 -->
          <div v-else-if="active === 'privacy'" class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>账号与隐私</h3>
                <p>内容安全审核、协议查阅与账号注销。你的本地笔记始终只属于你。</p>
              </div>
              <span class="pane-badge">PRIVACY</span>
            </div>

            <div class="info-strip vertical">
              <strong>内容安全审核</strong>
              <span>当前模式：<code>{{ moderation?.provider || '未连接云端' }}</code>
                <template v-if="moderation?.enabled"> · 已对 AI 输入/输出、公开分享、评论与发布草稿启用审核</template>
              </span>
              <span>本地私有笔记不做内容审查；切换微信 msg_sec_check 需在服务端配置 AppID/Secret。</span>
            </div>

            <div class="pane-divider"><span>协议与数据权利</span></div>
            <div class="s-actions">
              <button class="s-secondary" @click="openLegal('privacy')">查看隐私政策</button>
              <button class="s-secondary" @click="openLegal('terms')">查看用户服务协议</button>
              <button class="s-secondary" @click="emit('open-full-backup')">先全量导出备份</button>
            </div>

            <div class="pane-divider"><span>注销账号（不可逆）</span></div>
            <p class="settings-hint" style="margin: 0 0 10px;">
              将彻底删除云端全部笔记、附件、同步源绑定与凭据、分享/评论、PAT/License 设备绑定、AI 用量与订单记录，并解除兑换码个人绑定。本地笔记不受影响；请务必先导出备份。
            </p>
            <div v-if="!loggedIn" class="settings-empty">当前为本地模式，无云端账号可注销。</div>
            <template v-else>
              <div class="form-grid two">
                <label class="s-field">
                  <span>当前登录密码</span>
                  <input v-model="deletePassword" type="password" autocomplete="current-password" placeholder="验证身份" />
                </label>
                <label class="s-field">
                  <span>输入 DELETE 确认</span>
                  <input v-model="deleteConfirm" placeholder="DELETE" />
                </label>
              </div>
              <div class="s-actions">
                <button class="s-danger" :disabled="deleteBusy" @click="handleDeleteAccount">
                  {{ deleteBusy ? '注销中…' : '彻底注销账号并删除云端数据' }}
                </button>
              </div>
              <p v-if="deleteError" class="s-status error">{{ deleteError }}</p>
            </template>
          </div>

          <!-- 权益与许可 / 数据保障 -->
          <div v-else-if="active === 'license'" class="settings-pane">
            <LicensePanel
              :active="active === 'license'"
              :logged-in="loggedIn"
              @notify="emit('notify', $event)"
              @changed="emit('changed')"
              @open-full-backup="emit('open-full-backup'); emit('close')"
            />
          </div>

          <!-- 远程同步（唯一配置入口） -->
          <div v-else-if="active === 'sync'" class="settings-pane">
            <SyncConfigPanel
              ref="syncPanelRef"
              :logged-in="loggedIn"
              @notify="emit('notify', $event)"
              @changed="onSyncChanged"
            />
            <div class="pane-divider"><span>已配置同步源</span></div>
            <table class="s-table">
              <thead><tr><th>类型</th><th>状态与连通诊断</th><th>操作</th></tr></thead>
              <tbody>
                <tr v-for="p in (syncProviders.length ? syncProviders : providers)" :key="p.type">
                  <td><code>{{ p.type }}</code></td>
                  <td>{{ p.active ? '当前生效' : (p.configured ? '已配置' : '未配置') }} · {{ p.message || (p.connected ? '连通' : '未连通') }}</td>
                  <td>
                    <button class="s-link" :disabled="!loggedIn || !p.configured || p.active" @click="enableSync(p.type)">启用</button>
                    <button class="s-link" :disabled="!loggedIn" @click="diagnoseSync(p.type)">诊断</button>
                  </td>
                </tr>
                <tr v-if="!(syncProviders.length || providers.length)"><td colspan="3" class="s-empty">暂无同步源信息</td></tr>
              </tbody>
            </table>
            <div class="s-actions">
              <button class="s-primary" :disabled="syncing || !loggedIn || !remoteConfigured" @click="syncNow; emit('notify', '同步已完成')">立即同步</button>
              <span class="s-inline-hint">状态：{{ statusLabel }}</span>
            </div>
          </div>

          <!-- AI 模型与密钥 -->
          <div v-else-if="active === 'ai'" class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>AI 模型与 BYOK 密钥</h3>
                <p>按能力配置 OpenAI 兼容接口；密钥在服务端加密存储，不会回传明文。</p>
              </div>
              <span class="pane-badge">BYOK</span>
            </div>
            <div v-if="!loggedIn" class="settings-empty">请先登录后配置个人 AI 模型。</div>
            <template v-else>
              <div class="preset-row">
                <span>快速填充：</span>
                <button v-for="preset in presets" :key="preset.label" class="s-chip" @click="applyPreset(preset)">{{ preset.label }}</button>
              </div>
              <div class="form-grid two">
                <label class="s-field">
                  <span>能力类型</span>
                  <select v-model="aiForm.capability">
                    <option value="LLM">LLM 对话</option>
                    <option value="OCR">OCR 图片识别</option>
                    <option value="ASR">ASR 语音转写</option>
                  </select>
                </label>
                <label class="s-field">
                  <span>模型名称</span>
                  <input v-model="aiForm.modelName" placeholder="gpt-4o-mini" />
                </label>
              </div>
              <label class="s-field"><span>接口地址（OpenAI 兼容 Base URL）</span><input v-model="aiForm.baseUrl" placeholder="https://api.openai.com/v1" /></label>
              <label class="s-field"><span>API Key</span><input v-model="aiForm.apiKey" type="password" autocomplete="off" placeholder="仅此一次明文传输" /></label>
              <label class="s-check"><input v-model="aiForm.isDefault" type="checkbox" />设为该能力的默认模型</label>
              <div class="s-actions">
                <button class="s-primary" :disabled="aiBusy" @click="saveAiProvider">保存模型配置</button>
              </div>
              <div class="pane-divider"><span>已配置模型</span></div>
              <table class="s-table">
                <thead><tr><th>能力</th><th>模型</th><th>接口地址</th><th>默认</th><th>操作</th></tr></thead>
                <tbody>
                  <tr v-for="p in aiProviders" :key="p.id">
                    <td><code>{{ p.capability }}</code></td>
                    <td>{{ p.modelName }}</td>
                    <td class="s-url">{{ p.baseUrl }}</td>
                    <td>{{ p.isDefault ? '是' : '否' }}</td>
                    <td>
                      <button v-if="p.capability === 'LLM'" class="s-link" @click="selectedProviderId = p.id; emit('notify', `对话模型已选为 ${p.modelName}`)">用于对话</button>
                      <button class="s-link danger" :disabled="aiBusy" @click="removeAiProvider(p.id)">删除</button>
                    </td>
                  </tr>
                  <tr v-if="!aiProviders.length"><td colspan="5" class="s-empty">尚未配置 BYOK 模型</td></tr>
                </tbody>
              </table>
              <p v-if="aiError" class="s-status error">{{ aiError }}</p>
            </template>
          </div>

          <!-- Agent 与计费 -->
          <div v-else-if="active === 'agent'" class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>Agent 工作流与计费</h3>
                <p>AUTO 按是否有 BYOK 自动选轨；HOSTED 按 tokens 扣减官方托管额度。</p>
              </div>
              <span class="pane-badge">AGENT</span>
            </div>
            <div v-if="!loggedIn" class="settings-empty">请先登录后配置 Agent 与计费模式。</div>
            <template v-else>
              <div class="info-strip">
                <label class="inline-field">
                  <span>计费模式</span>
                  <select :value="billing?.mode || 'AUTO'" @change="changeBillingMode(($event.target as HTMLSelectElement).value as 'AUTO' | 'BYOK' | 'HOSTED'); emit('notify', '计费模式已更新')">
                    <option v-for="m in billingModes" :key="m" :value="m">{{ m }}</option>
                  </select>
                </label>
                <span>实际轨道：<strong>{{ billing?.effectiveMode || '-' }}</strong></span>
                <span>额度：<strong>{{ billing?.quotaUsed ?? 0 }} / {{ billing?.quotaTotal ?? 0 }}</strong> tokens</span>
                <span>官方托管：{{ billing?.hostedEnabled ? '已启用' : '未启用' }}</span>
              </div>
              <div class="pane-divider"><span>自定义 Agent</span></div>
              <div class="agent-rows">
                <div v-for="a in agents" :key="a.id || a.name" class="agent-row" @click="editAgent(a)">
                  <strong>{{ a.name }}</strong>
                  <span>{{ a.autoTag ? '自动标签 ' : '' }}{{ a.weeklyReport ? '定时周报' : '' }}</span>
                  <button class="s-link danger" @click.stop="deleteAgent(a.id!); emit('notify', 'Agent 已删除')">删除</button>
                </div>
                <div v-if="!agents.length" class="s-empty">暂无自定义 Agent</div>
              </div>
              <div class="form-grid two">
                <label class="s-field"><span>Agent 名称</span><input v-model="agentDraft.name" placeholder="例如 周报助手" /></label>
                <label class="s-field"><span>场景</span><select v-model="agentDraft.scene"><option value="GENERAL">通用</option><option value="SUMMARY">总结</option><option value="POLISH">润色</option></select></label>
              </div>
              <label class="s-field"><span>System Prompt</span><textarea v-model="agentDraft.systemPrompt" rows="3" placeholder="输入自定义 Agent 指令…" /></label>
              <div class="check-row">
                <label class="s-check"><input v-model="agentDraft.autoTag" type="checkbox" />自动打标签</label>
                <label class="s-check"><input v-model="agentDraft.weeklyReport" type="checkbox" />定时周报</label>
                <label class="s-field compact"><span>周报 Cron</span><input v-model="agentDraft.weeklyCron" placeholder="0 0 9 * * MON" /></label>
              </div>
              <div class="s-actions">
                <button class="s-primary" :disabled="agentBusy || !agentDraft.name?.trim()" @click="submitAgent">保存 Agent</button>
              </div>
              <div class="pane-divider"><span>最近调用</span></div>
              <table class="s-table">
                <thead><tr><th>能力</th><th>模式</th><th>模型</th><th>Tokens</th><th>耗时</th><th>结果</th></tr></thead>
                <tbody>
                  <tr v-for="log in callLogs" :key="log.id">
                    <td>{{ log.capability }}</td>
                    <td>{{ log.billingMode }}</td>
                    <td class="s-url">{{ log.model }}</td>
                    <td>{{ log.tokensIn + log.tokensOut }}</td>
                    <td>{{ log.latencyMs }}ms</td>
                    <td :class="log.success ? 's-ok' : 's-fail'">{{ log.success ? '成功' : '失败' }}</td>
                  </tr>
                  <tr v-if="!callLogs.length"><td colspan="6" class="s-empty">暂无调用记录</td></tr>
                </tbody>
              </table>
            </template>
          </div>

          <!-- 外部 AI 接入 -->
          <div v-else-if="active === 'external'" class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>外部 AI 工具接入</h3>
                <p>创建个人访问令牌（PAT），让外部工具通过 MCP / HTTP 调用 VaultFlow 笔记能力。</p>
              </div>
              <span class="pane-badge">MCP</span>
            </div>
            <div v-if="!loggedIn" class="settings-empty">请先登录后管理访问令牌。</div>
            <template v-else>
              <div class="preset-row">
                <button v-for="t in EXTERNAL_TOOLS" :key="t.id" class="s-chip" :class="{ on: extClient === t.id }" @click="extClient = t.id">{{ t.label }}</button>
              </div>
              <div class="info-strip vertical">
                <strong>{{ currentTool().label }} · {{ currentTool().hint }}</strong>
                <span>配置位置：{{ currentTool().configPath }}</span>
                <span>{{ currentTool().steps }}</span>
                <span>服务地址：{{ extApiBase }}</span>
              </div>
              <div v-if="extEndpoint?.enabled" class="info-strip vertical">
                <strong>免穿透云端 MCP 代理已就绪</strong>
                <span>SSE：{{ extEndpoint.sseUrl }} · HTTP：{{ extEndpoint.httpUrl }}</span>
                <label class="s-check"><input v-model="extUseCloud" type="checkbox" />配置生成器使用云端地址（手机端 / 云端 AI 直连，无需内网穿透）</label>
              </div>
              <div class="form-grid two">
                <label class="s-field"><span>令牌名称</span><input v-model="extTokenName" placeholder="例如 我的豆包" /></label>
                <label class="s-field"><span>有效期（天，0 为永不过期）</span><input v-model.number="extExpiresDays" type="number" min="0" max="3650" /></label>
                <label class="s-field"><span>仅限笔记本 folderId（留空不限）</span><input v-model="extFolderScope" placeholder="例如 inbox / work" /></label>
                <div class="s-check align-end">
                  <label class="s-check"><input v-model="extWritable" type="checkbox" />允许写入</label>
                  <label class="s-check"><input v-model="extAllowKnowledge" type="checkbox" />允许知识库问答</label>
                </div>
              </div>
              <div class="s-actions"><button class="s-primary" :disabled="extBusy" @click="createExtToken">创建访问令牌</button></div>
              <div v-if="extCreatedToken" class="token-reveal">
                <strong>新令牌（仅显示一次）</strong>
                <code>{{ extCreatedToken }}</code>
                <button class="s-secondary" @click="copyExtText(extCreatedToken, '令牌已复制到剪贴板')">复制令牌</button>
              </div>
              <div class="pane-divider"><span>配置片段</span></div>
              <div class="snippet-row">
                <div>
                  <strong>MCP 配置</strong>
                  <span>
                    <button v-if="extDeepLink()" class="s-link" @click="copyExtText(extDeepLink(), '一键安装 DeepLink 已复制，粘贴到浏览器地址栏打开')">一键安装链接</button>
                    <button class="s-link" @click="copyExtText(extMcpConfig(), 'MCP 配置已复制')">复制</button>
                  </span>
                </div>
                <pre>{{ extMcpConfig() }}</pre>
              </div>
              <div class="snippet-row">
                <div><strong>HTTP 插件模板</strong><button class="s-link" @click="copyExtText(extHttpSnippet(), 'HTTP 模板已复制')">复制</button></div>
                <pre>{{ extHttpSnippet() }}</pre>
              </div>
              <div class="pane-divider"><span>已有令牌</span></div>
              <table class="s-table">
                <thead><tr><th>名称</th><th>客户端</th><th>前缀</th><th>权限 / 范围</th><th>过期</th><th>操作</th></tr></thead>
                <tbody>
                  <tr v-for="t in extTokens" :key="t.id">
                    <td>{{ t.name }}</td>
                    <td>{{ t.client }}</td>
                    <td><code>{{ t.prefix }}…</code></td>
                    <td>{{ t.scopes.join(', ') }}<em v-if="t.folderScope"> · {{ t.folderScope }}</em></td>
                    <td>{{ t.expiresAt ? String(t.expiresAt).slice(0, 10) : '永久' }}</td>
                    <td><button class="s-link danger" :disabled="extBusy" @click="revokeExtToken(t.id)">撤销</button></td>
                  </tr>
                  <tr v-if="!extTokens.length"><td colspan="6" class="s-empty">尚未创建令牌</td></tr>
                </tbody>
              </table>
              <p v-if="extNotice" class="s-status ok">{{ extNotice }}</p>
            </template>
          </div>

          <!-- AI 额度与加油包 -->
          <div v-else-if="active === 'billing'" class="settings-pane">
            <TopupPanel :key="active" @notify="(m) => emit('notify', m)" @changed="emit('changed')" />
          </div>

          <!-- 多平台一键导入 -->
          <div v-else-if="active === 'import'" class="settings-pane">
            <ImportPanel :key="active" @notify="(m) => emit('notify', m)" @imported="emit('changed')" />
          </div>

          <!-- 管理后台 -->
          <div v-else-if="active === 'ops'" class="settings-pane">
            <OpsPanel :key="active" @notify="(m) => emit('notify', m)" />
          </div>

          <!-- 本地文件 -->
          <div v-else-if="active === 'local'" class="settings-pane">
            <LocalFilePanel
              :note="note"
              :notes="notes"
              :folder-paths="folderPaths"
              :logged-in="loggedIn"
              @notify="emit('notify', $event)"
              @export-request="emit('open-export')"
            />
          </div>

          <div v-else-if="active === 'writing-coins'" class="settings-pane">
            <div class="pane-head"><div><h3>写作反馈</h3><p>按自己的节奏记录，选择适合的反馈方式。</p></div></div>
            <WritingCoinsSettings />
          </div>

          <!-- 界面与服务 -->
          <div v-else class="settings-pane">
            <div class="pane-head">
              <div>
                <h3>界面与服务</h3>
                <p>布局显隐与后端服务地址保存在本机，不影响其他设备。</p>
              </div>
              <span class="pane-badge">SYSTEM</span>
            </div>
            <div class="pane-divider"><span>启动视图</span></div>
            <p class="settings-hint" style="margin: 0 0 10px;">打开应用时默认进入的页面，可随时在左侧导航切换。</p>
            <div class="start-view-row">
              <button class="sv-btn" :class="{ active: startView === 'dashboard' }" @click="emit('update:startView', 'dashboard')">首页看板</button>
              <button class="sv-btn" :class="{ active: startView === 'notes' }" @click="emit('update:startView', 'notes')">笔记工作台</button>
            </div>
            <div class="pane-divider"><span>面板显隐</span></div>
            <div class="toggle-list">
              <label v-for="item in layoutToggles" :key="item.key" class="toggle-row">
                <span><strong>{{ item.label }}</strong><em>{{ item.hint }}</em></span>
                <input type="checkbox" :checked="layout[item.key]" @change="toggleLayout(item.key)" />
              </label>
            </div>
            <div class="pane-divider"><span>后端服务地址</span></div>
            <label class="s-field">
              <span>后端地址（留空自动检测本机服务，当前 {{ getApiBaseUrl() }}{{ hasExplicitApiBase() ? ' · 手动指定' : ' · 自动检测' }}）</span>
              <input v-model="apiBaseDraft" :placeholder="`自动检测（默认尝试 ${DEFAULT_BASE_URL}）`" />
            </label>
            <div class="s-actions">
              <button class="s-primary" @click="saveApiBase">保存地址</button>
              <button class="s-secondary" @click="detectBackend">重新检测</button>
              <button class="s-secondary" @click="resetApiBase">恢复自动检测</button>
            </div>
            <p v-if="apiBaseSaved" class="s-status ok">{{ apiBaseSaved }}</p>
            <div class="pane-divider"><span>关于</span></div>
            <div class="about-row">
              <span>VaultFlow · 墨流</span>
              <span>当前版本 v{{ version }}</span>
              <span>本地优先 · 数据归你所有</span>
            </div>
            <div class="s-actions" style="margin-top: 12px">
              <button class="s-secondary" @click="emit('open-help', 'remote')">新手使用说明</button>
              <button class="s-secondary" @click="emit('open-help', 'system')">系统说明（数据与隐私）</button>
            </div>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.settings-mask {
  position: fixed; inset: 0; z-index: 1000;
  display: flex; align-items: center; justify-content: center;
  padding: 24px; background: rgba(22, 52, 62, .34);
  backdrop-filter: blur(5px);
  animation: vf-fade .16s ease;
}
.settings-dialog {
  width: min(980px, 100%); height: min(760px, 90vh);
  display: flex; flex-direction: column; overflow: hidden;
  border: 1px solid var(--line); border-radius: var(--radius-lg);
  background: var(--sheet); box-shadow: 0 24px 70px rgba(22, 62, 78, .22);
  animation: vf-rise .2s ease;
}
.settings-top {
  display: flex; align-items: center; justify-content: space-between;
  padding: 18px 24px; border-bottom: 1px solid var(--line);
  background: linear-gradient(120deg, var(--sky-1), var(--sheet) 62%, var(--leaf-mist));
}
.settings-eyebrow { font-family: var(--font-mono); font-size: 9px; letter-spacing: .16em; color: var(--sea); font-weight: 700; }
.settings-brand h2 { margin: 2px 0 0; font-family: var(--font-display); font-size: 20px; color: var(--ink); }
.settings-brand p { margin: 2px 0 0; font-size: 11px; color: var(--ink-3); }
.settings-close {
  width: 32px; height: 32px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet); color: var(--ink-3); display: grid; place-items: center;
}
.settings-close:hover { border-color: var(--sea); color: var(--sea-deep); }
.settings-close svg { width: 16px; height: 16px; }
.settings-body { flex: 1; display: flex; min-height: 0; }
.settings-nav {
  width: 212px; min-width: 212px; padding: 12px 10px;
  border-right: 1px solid var(--line); background: var(--sheet-soft);
  display: flex; flex-direction: column; gap: 8px; overflow-y: auto;
}
.settings-nav-search {
  display: flex; align-items: center; gap: 7px; height: 32px; padding: 0 9px;
  border: 1px solid var(--line); border-radius: 9px; background: var(--sheet);
  color: var(--ink-4);
}
.settings-nav-search:focus-within { border-color: var(--sea); }
.settings-nav-search svg { width: 14px; height: 14px; flex: none; }
.settings-nav-search input {
  flex: 1; min-width: 0; border: 0; outline: 0; background: transparent;
  font-size: 11.5px; color: var(--ink);
}
.settings-nav-search input::placeholder { color: var(--ink-4); }
.settings-group { display: flex; flex-direction: column; gap: 2px; }
.settings-group-head {
  display: flex; align-items: center; justify-content: space-between; gap: 6px;
  width: 100%; padding: 6px 8px; border: 0; border-radius: 8px;
  background: transparent; color: var(--ink-3); text-align: left; cursor: pointer;
}
.settings-group-head:hover { background: var(--sea-soft); color: var(--sea-deep); }
.settings-group-text { display: flex; flex-direction: column; line-height: 1.3; }
.settings-group-text strong { font-size: 10.5px; font-weight: 700; letter-spacing: .06em; }
.settings-group-text em { font-family: var(--font-mono); font-size: 8px; font-style: normal; letter-spacing: .12em; color: var(--ink-4); }
.settings-group-right { display: flex; align-items: center; gap: 5px; color: var(--ink-4); }
.settings-group-right small { font-family: var(--font-mono); font-size: 9px; }
.settings-group-right svg { width: 13px; height: 13px; transition: transform .15s ease; }
.settings-group-head.open .settings-group-right svg { transform: rotate(180deg); }
.settings-group-items {
  display: flex; flex-direction: column; gap: 2px;
  margin-left: 7px; padding-left: 7px; border-left: 1px solid var(--line-soft);
}
.settings-nav-item {
  display: flex; align-items: center; gap: 9px; width: 100%;
  padding: 7px 9px; border: 1px solid transparent; border-radius: 8px;
  background: transparent; text-align: left; color: var(--ink-2);
  transition: background .15s ease, border-color .15s ease;
}
.settings-nav-item:hover { background: var(--sea-soft); }
.settings-nav-item.active {
  border-color: #cbe7eb; background: linear-gradient(120deg, var(--sea-soft), var(--sky-1));
  color: var(--sea-deep);
}
.settings-nav-icon { width: 16px; height: 16px; flex: none; }
.settings-nav-text { display: flex; flex-direction: column; line-height: 1.3; }
.settings-nav-text strong { font-size: 11.5px; font-weight: 600; }
.settings-nav-text em { font-family: var(--font-mono); font-size: 8px; font-style: normal; letter-spacing: .1em; color: var(--ink-4); }
.settings-nav-item.active .settings-nav-text em { color: var(--sea); }
.settings-nav-empty { padding: 12px 8px; text-align: center; font-size: 11px; color: var(--ink-4); }
.settings-nav-foot { margin-top: auto; padding: 8px 10px 2px; font-family: var(--font-mono); font-size: 9px; color: var(--ink-4); }
.settings-content { flex: 1; overflow-y: auto; padding: 22px 26px 28px; }
.settings-pane { max-width: 720px; }
.pane-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 18px; padding-bottom: 13px; border-bottom: 1px solid var(--line); }
.pane-head h3 { margin: 0; font-family: var(--font-display); font-size: 17px; color: var(--ink); }
.pane-head p { margin: 5px 0 0; font-size: 11px; color: var(--ink-3); }
.pane-badge { padding: 3px 9px; border: 1px solid #cbe6eb; border-radius: 20px; background: var(--sea-soft); color: var(--sea-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; letter-spacing: .12em; }
.pane-divider { display: flex; align-items: center; gap: 10px; margin: 20px 0 14px; font-size: 10.5px; font-weight: 600; color: var(--ink-3); }
.pane-divider::after { content: ''; flex: 1; height: 1px; background: var(--line-soft); }
.identity-card {
  display: flex; align-items: center; gap: 14px; padding: 14px 16px; margin-bottom: 18px;
  border: 1px solid #d3e9ee; border-radius: 12px;
  background: linear-gradient(120deg, var(--sky-1), var(--sheet) 60%, var(--leaf-mist));
}
.identity-avatar {
  width: 44px; height: 44px; flex: none; display: grid; place-items: center;
  border-radius: 50%; background: linear-gradient(135deg, #45aebd, #2b90a3);
  color: #fff; font-family: var(--font-display); font-size: 19px;
  box-shadow: 0 4px 12px rgba(43, 144, 163, .24);
}
.identity-meta { display: flex; flex-direction: column; min-width: 0; }
.identity-meta strong { font-size: 14px; color: var(--ink); }
.identity-meta span { font-size: 11px; color: var(--ink-3); word-break: break-all; }
.identity-plan { margin-left: auto; display: flex; flex-direction: column; align-items: flex-end; gap: 4px; }
.plan-tag { padding: 2px 9px; border-radius: 20px; background: var(--leaf-soft); color: var(--leaf-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; }
.identity-plan em { font-style: normal; font-size: 10px; color: var(--ink-3); }
.form-grid { display: grid; gap: 14px; margin-bottom: 14px; }
.form-grid.two { grid-template-columns: 1fr 1fr; }
.form-grid.three { grid-template-columns: repeat(3, 1fr); }
.s-field { display: flex; flex-direction: column; gap: 5px; }
.s-field > span { font-size: 11px; font-weight: 600; color: var(--ink-2); }
.s-field input, .s-field select, .s-field textarea {
  width: 100%; padding: 8px 11px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet-soft); font-size: 12px; color: var(--ink);
}
.s-field input:focus, .s-field select:focus, .s-field textarea:focus { background: var(--sheet); border-color: var(--sea); }
.s-field input:disabled { background: var(--mist); color: var(--ink-3); }
.s-field.compact { flex-direction: row; align-items: center; gap: 8px; }
.s-field.compact input { width: 150px; height: 32px; padding: 4px 9px; }
.s-check { display: inline-flex; align-items: center; gap: 7px; font-size: 11.5px; color: var(--ink-2); }
.s-check.align-end { align-self: end; height: 36px; }
.check-row { display: flex; flex-wrap: wrap; align-items: center; gap: 18px; margin-bottom: 6px; }
.s-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 9px; margin-top: 16px; padding-top: 14px; border-top: 1px dashed var(--line); }
.s-primary, .s-secondary, .s-danger {
  height: 34px; padding: 0 15px; border-radius: 9px; font-size: 12px; cursor: pointer;
}
.s-primary { border: 0; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
.s-primary:hover:not(:disabled) { box-shadow: 0 5px 14px rgba(43, 144, 163, .28); }
.s-secondary { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.s-secondary:hover { border-color: var(--sea); color: var(--sea-deep); }
.s-danger { border: 1px solid #f0d5d2; background: var(--sheet); color: #c96a5b; margin-left: auto; }
.s-danger:hover { background: #fff5f3; }
.s-primary:disabled, .s-secondary:disabled, .s-danger:disabled { opacity: .45; }
.s-status { margin: 10px 0 0; font-size: 11.5px; }
.s-status.ok { color: var(--leaf-deep); }
.s-status.error { color: #c96a5b; }
.settings-empty { padding: 26px; border: 1px dashed var(--line-strong); border-radius: 12px; background: var(--sky-2); color: var(--ink-3); font-size: 12px; }
.preset-row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-bottom: 14px; font-size: 11px; color: var(--ink-3); }
.s-chip { padding: 5px 11px; border: 1px solid var(--line); border-radius: 20px; background: var(--sheet); color: var(--ink-2); font-size: 11px; }
.s-chip:hover, .s-chip.on { border-color: var(--sea); background: var(--sea-soft); color: var(--sea-deep); }
.info-strip { display: flex; flex-wrap: wrap; align-items: center; gap: 16px; padding: 11px 14px; border: 1px solid var(--line); border-radius: 11px; background: var(--sheet-soft); font-size: 11px; color: var(--ink-2); }
.info-strip.vertical { flex-direction: column; align-items: flex-start; gap: 4px; }
.info-strip strong { color: var(--sea-deep); font-size: 12px; }
.inline-field { display: inline-flex; align-items: center; gap: 8px; font-size: 11px; color: var(--ink-2); }
.inline-field select { height: 30px; padding: 0 8px; border: 1px solid var(--line); border-radius: 8px; background: var(--sheet); }
.s-table { width: 100%; border-collapse: collapse; font-size: 11px; }
.s-table th { text-align: left; padding: 7px 8px; border-bottom: 1px solid var(--line); color: var(--ink-3); font-weight: 600; font-size: 10px; letter-spacing: .04em; }
.s-table td { padding: 8px; border-bottom: 1px solid var(--line-soft); color: var(--ink-2); vertical-align: middle; }
.s-table code { font-family: var(--font-mono); font-size: 10px; color: var(--sea-deep); }
.s-table .s-url { max-width: 210px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-family: var(--font-mono); font-size: 10px; }
.s-empty { color: var(--ink-4); text-align: center; padding: 14px 8px !important; }
.s-link { border: 0; background: transparent; color: var(--sea); font-size: 11px; padding: 2px 6px; cursor: pointer; }
.s-link:hover { text-decoration: underline; }
.s-link.danger { color: #c96a5b; }
.s-link:disabled { opacity: .4; }
.s-inline-hint { font-size: 11px; color: var(--ink-3); }
.s-ok { color: var(--leaf-deep); }
.s-fail { color: #c96a5b; }
.agent-rows { display: flex; flex-direction: column; gap: 5px; margin-bottom: 14px; }
.agent-row { display: flex; align-items: center; gap: 10px; padding: 8px 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet-soft); font-size: 11.5px; cursor: pointer; }
.agent-row:hover { border-color: var(--sea); }
.agent-row strong { color: var(--ink); }
.agent-row span { flex: 1; color: var(--ink-3); font-size: 10px; }
.token-reveal { display: flex; flex-direction: column; align-items: flex-start; gap: 7px; margin-top: 12px; padding: 11px 13px; border: 1px solid var(--sea); border-radius: 10px; background: var(--sea-soft); font-size: 11px; }
.token-reveal strong { color: var(--sea-deep); }
.token-reveal code { font-family: var(--font-mono); font-size: 10px; word-break: break-all; }
.snippet-row { margin-bottom: 12px; }
.snippet-row > div { display: flex; align-items: center; justify-content: space-between; font-size: 11px; color: var(--ink-2); }
.snippet-row pre { margin: 6px 0 0; padding: 9px 11px; border-radius: 9px; background: var(--mist); color: var(--ink-2); font-family: var(--font-mono); font-size: 10px; white-space: pre-wrap; word-break: break-all; max-height: 130px; overflow-y: auto; }
.toggle-list { display: flex; flex-direction: column; gap: 6px; }
.toggle-row { display: flex; align-items: center; justify-content: space-between; padding: 9px 12px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet-soft); cursor: pointer; }
.toggle-row > span { display: flex; flex-direction: column; }
.toggle-row strong { font-size: 12px; color: var(--ink); }
.toggle-row em { font-style: normal; font-size: 10px; color: var(--ink-3); }
.about-row { display: flex; flex-wrap: wrap; gap: 18px; font-size: 11px; color: var(--ink-3); }
.start-view-row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; margin-bottom: 16px; }
.sv-btn {
  padding: 10px 12px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet-soft); color: var(--ink-2); font-size: 12px; cursor: pointer;
  transition: border-color .16s ease, background .16s ease, color .16s ease;
}
.sv-btn:hover { border-color: var(--sea); color: var(--sea-deep); }
.sv-btn.active {
  border-color: transparent; color: #fff; font-weight: 600;
  background: linear-gradient(135deg, #3aa6b8, #2b90a3);
  box-shadow: 0 3px 10px rgba(43, 144, 163, .2);
}
@media (max-width: 760px) {
  .settings-mask { padding: 0; }
  .settings-dialog { height: 100%; border-radius: 0; }
  .settings-nav { width: 62px; min-width: 62px; padding: 10px 6px; gap: 6px; }
  .settings-nav-search, .settings-group-text, .settings-group-right, .settings-nav-foot, .settings-nav-empty { display: none; }
  .settings-group-head { height: 1px; padding: 0; margin: 3px 4px; overflow: hidden; background: var(--line); }
  .settings-group-items { margin-left: 0; padding-left: 0; border-left: 0; }
  .settings-nav-text { display: none; }
  .settings-nav-item { justify-content: center; padding: 10px 0; }
  .form-grid.two, .form-grid.three { grid-template-columns: 1fr; }
}
</style>
