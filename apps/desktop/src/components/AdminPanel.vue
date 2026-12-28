<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type {
  LicenseKeyView, OpsAlertItem, OpsLicenseEvent, OpsOverview, OpsUserView, OpsUsageRank,
} from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{ notify: [message: string] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

type Tab = 'overview' | 'users' | 'keys' | 'events';
const tab = ref<Tab>('overview');
const overview = ref<OpsOverview | null>(null);
const users = ref<OpsUserView[]>([]);
const selectedUser = ref<OpsUserView | null>(null);
const ranks = ref<OpsUsageRank[]>([]);
const alerts = ref<OpsAlertItem[]>([]);
const events = ref<OpsLicenseEvent[]>([]);
const keyword = ref('');
const error = ref('');
const busy = ref(false);

const adminKeys = ref<LicenseKeyView[]>([]);
const generatedCodes = ref<string[]>([]);
const importText = ref('');
const batchForm = ref({ count: 10, planType: 'PRO' as 'PRO' | 'CLOUD', durationDays: 365, quota: 3, batch: '' });

function dateText(value: string | null): string {
  return value ? value.slice(0, 10) : '—';
}
function timeText(value: string | null): string {
  return value ? value.slice(0, 16).replace('T', ' ') : '—';
}

async function load(): Promise<void> {
  busy.value = true;
  error.value = '';
  try {
    if (tab.value === 'overview') {
      const [o, r, a] = await Promise.all([api.opsOverview(), api.opsTopAi(), api.opsAlerts()]);
      overview.value = o;
      ranks.value = r;
      alerts.value = a;
    } else if (tab.value === 'users') {
      users.value = await api.opsUsers(keyword.value.trim() || undefined);
      if (selectedUser.value) {
        selectedUser.value = users.value.find((u) => u.id === selectedUser.value?.id) ?? null;
      }
    } else if (tab.value === 'keys') {
      adminKeys.value = await api.listLicenseKeys();
    } else {
      const [e, a] = await Promise.all([api.opsLicenseEvents(), api.opsAlerts()]);
      events.value = e;
      alerts.value = a;
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

function switchTab(next: Tab): void {
  tab.value = next;
  error.value = '';
  void load();
}

async function toggleBan(user: OpsUserView): Promise<void> {
  busy.value = true;
  try {
    await api.opsBan(user.id, !user.banned);
    emit('notify', user.banned ? `已解封 ${user.username}` : `已封禁 ${user.username}`);
    await load();
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function generateBatch(): Promise<void> {
  busy.value = true;
  error.value = '';
  try {
    const resp = await api.generateLicenseKeys({ ...batchForm.value });
    generatedCodes.value = resp.codes;
    emit('notify', `已生成 ${resp.codes.length} 个兑换码（明文仅显示一次）`);
    await load();
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function importCodes(): Promise<void> {
  const codes = importText.value.split(/\r?\n|,|\s+/).map((s) => s.trim()).filter(Boolean);
  if (!codes.length) { error.value = '请粘贴兑换码（每行一个，或用逗号分隔）'; return; }
  busy.value = true;
  error.value = '';
  try {
    const resp = await api.importLicenseKeys({ codes, ...batchForm.value });
    generatedCodes.value = resp.codes;
    importText.value = '';
    emit('notify', `已导入 ${resp.codes.length} 个兑换码`);
    await load();
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function revokeKey(id: string): Promise<void> {
  try {
    await api.revokeLicenseKey(id);
    emit('notify', '兑换码已撤销');
    await load();
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  }
}

onMounted(load);
</script>

<template>
  <div class="admin-wrap">
    <div class="admin-head">
      <div>
        <span class="admin-eyebrow">VAULTFLOW · ADMIN CONSOLE</span>
        <h3>管理员中心</h3>
        <p>仅 <code>APP_ADMIN_EMAILS</code> 中的邮箱可见。用户与权益、发码、AI 消耗与异常告警集中管理；兑换码仅存 SHA-256 摘要。</p>
      </div>
      <span class="admin-badge">ADMIN</span>
    </div>

    <div class="admin-tabs">
      <button class="ad-tab" :class="{ on: tab === 'overview' }" @click="switchTab('overview')">总览</button>
      <button class="ad-tab" :class="{ on: tab === 'users' }" @click="switchTab('users')">用户与权益</button>
      <button class="ad-tab" :class="{ on: tab === 'keys' }" @click="switchTab('keys')">发码管理</button>
      <button class="ad-tab" :class="{ on: tab === 'events' }" @click="switchTab('events')">事件与告警</button>
      <button class="ad-refresh" :disabled="busy" @click="load">刷新</button>
    </div>

    <template v-if="tab === 'overview'">
      <div v-if="overview" class="ad-kpis">
        <div><span>用户总数</span><strong>{{ overview.totalUsers }}</strong></div>
        <div><span>已封禁</span><strong>{{ overview.bannedUsers }}</strong></div>
        <div><span>活跃设备</span><strong>{{ overview.activeDevices }}</strong></div>
        <div><span>已激活 License</span><strong>{{ overview.activatedLicenses }}</strong></div>
        <div><span>未使用兑换码</span><strong>{{ overview.unusedLicenses }}</strong></div>
        <div><span>今日 AI 调用</span><strong>{{ overview.aiCallsToday }}</strong></div>
        <div><span>今日 Token</span><strong>{{ overview.aiTokensToday }}</strong></div>
        <div><span>24h 调用失败</span><strong>{{ overview.aiFailures24h }}</strong></div>
        <div><span>24h 诊断告警</span><strong>{{ overview.diagnosticAlerts24h }}</strong></div>
        <div><span>付费订单</span><strong>{{ overview.paidOrders }}</strong></div>
      </div>
      <div class="ad-section">AI 消耗排行（本月）</div>
      <table class="ad-table">
        <thead><tr><th>用户</th><th>邮箱</th><th>套餐</th><th>Token</th><th>OCR 页</th><th>ASR 秒</th></tr></thead>
        <tbody>
          <tr v-for="r in ranks" :key="r.userId">
            <td>{{ r.username }}</td><td>{{ r.email || '—' }}</td><td>{{ r.planType || '—' }}</td>
            <td>{{ r.tokens }}</td><td>{{ r.ocrPages }}</td><td>{{ r.asrSeconds }}</td>
          </tr>
          <tr v-if="!ranks.length"><td colspan="6" class="ad-empty">暂无消耗记录</td></tr>
        </tbody>
      </table>
      <div class="ad-section">异常告警</div>
      <div class="ad-alerts">
        <div v-for="(a, i) in alerts" :key="i" class="ad-alert">
          <strong>{{ a.type }} · {{ a.source }}</strong>
          <span>{{ a.message }}（{{ a.count }} 次）</span>
        </div>
        <p v-if="!alerts.length" class="ad-empty">近 24 小时无异常</p>
      </div>
    </template>

    <template v-else-if="tab === 'users'">
      <div class="ad-actions">
        <input v-model="keyword" class="ad-search" placeholder="搜索用户名 / 邮箱 / ID" @keyup.enter="load" />
        <button class="ad-btn" :disabled="busy" @click="load">搜索</button>
      </div>
      <div v-if="selectedUser" class="ad-detail">
        <div class="ad-detail-head">
          <strong>用户详情 · {{ selectedUser.username }}</strong>
          <button class="ad-mini" @click="selectedUser = null">收起</button>
        </div>
        <div class="ad-detail-grid">
          <div><span>用户 ID</span><code>{{ selectedUser.id }}</code></div>
          <div><span>邮箱</span><strong>{{ selectedUser.email || '—' }}</strong></div>
          <div><span>注册时间</span><strong>{{ timeText(selectedUser.createdAt) }}</strong></div>
          <div><span>套餐 / 到期</span><strong>{{ selectedUser.planType || 'FREE' }} · {{ dateText(selectedUser.expireAt) }}</strong></div>
          <div><span>设备绑定</span><strong>{{ selectedUser.devices }} 台（上限 {{ selectedUser.quota ?? 3 }}）</strong></div>
          <div><span>AI 额度已用 / 总量</span><strong>{{ selectedUser.quotaUsed ?? 0 }} / {{ selectedUser.quotaTotal ?? '不限' }}</strong></div>
          <div><span>本月 Token</span><strong>{{ selectedUser.tokens30d }}</strong></div>
          <div><span>账号状态</span><strong>{{ selectedUser.banned ? '已封禁' : '正常' }}</strong></div>
        </div>
      </div>
      <table class="ad-table">
        <thead><tr><th>用户</th><th>邮箱</th><th>套餐</th><th>到期</th><th>设备</th><th>额度用量</th><th>本月 Token</th><th>注册</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="u in users" :key="u.id" :class="{ 'ad-selected': selectedUser?.id === u.id }" @click="selectedUser = u">
            <td>{{ u.username }}</td>
            <td>{{ u.email || '—' }}</td>
            <td>{{ u.planType || 'FREE' }}</td>
            <td>{{ dateText(u.expireAt) }}</td>
            <td>{{ u.devices }}</td>
            <td>{{ u.quotaUsed ?? 0 }} / {{ u.quotaTotal ?? '不限' }}</td>
            <td>{{ u.tokens30d }}</td>
            <td>{{ dateText(u.createdAt) }}</td>
            <td>{{ u.banned ? '已封禁' : '正常' }}</td>
            <td @click.stop><button class="ad-mini" :class="{ danger: !u.banned }" :disabled="busy" @click="toggleBan(u)">{{ u.banned ? '解封' : '封禁' }}</button></td>
          </tr>
          <tr v-if="!users.length"><td colspan="10" class="ad-empty">暂无用户</td></tr>
        </tbody>
      </table>
      <p class="ad-tip">点击任一用户行查看完整资料与额度；封禁后立即阻止其登录与接口访问。</p>
    </template>

    <template v-else-if="tab === 'keys'">
      <div class="ad-card">
        <h4>批量生成兑换码</h4>
        <p>兑换码明文只在生成 / 导入时显示一次，数据库仅保存 SHA-256 摘要。</p>
        <div class="ad-form">
          <label>数量<input v-model.number="batchForm.count" type="number" min="1" max="500" /></label>
          <label>方案<select v-model="batchForm.planType"><option value="PRO">PRO</option><option value="CLOUD">CLOUD</option></select></label>
          <label>天数<input v-model.number="batchForm.durationDays" type="number" min="1" max="3650" /></label>
          <label>设备上限<input v-model.number="batchForm.quota" type="number" min="1" max="10" /></label>
          <label>批次<input v-model="batchForm.batch" placeholder="如 面包多-2026" /></label>
        </div>
        <div class="ad-actions"><button class="ad-btn" :disabled="busy" @click="generateBatch">批量生成</button></div>
        <textarea v-model="importText" rows="3" placeholder="粘贴外部平台兑换码，每行一个（自动去重）" class="ad-area"></textarea>
        <div class="ad-actions"><button class="ad-btn ghost" :disabled="busy" @click="importCodes">导入兑换码</button></div>
        <textarea v-if="generatedCodes.length" :value="generatedCodes.join('\n')" readonly rows="5" class="ad-area codes"></textarea>
      </div>
      <div class="ad-section">兑换码列表（最近 100 条）</div>
      <table class="ad-table">
        <thead><tr><th>兑换码</th><th>方案</th><th>天数</th><th>设备上限</th><th>批次</th><th>状态</th><th>到期</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="k in adminKeys.slice(0, 100)" :key="k.id">
            <td><code>{{ k.codeHint }}</code></td>
            <td>{{ k.planType }}</td><td>{{ k.durationDays }}</td><td>{{ k.quota }}</td>
            <td>{{ k.batch || '—' }}</td><td>{{ k.status }}</td><td>{{ dateText(k.expiresAt) }}</td>
            <td><button v-if="k.status === 'UNUSED'" class="ad-mini danger" @click="revokeKey(k.id)">撤销</button><span v-else>—</span></td>
          </tr>
          <tr v-if="!adminKeys.length"><td colspan="8" class="ad-empty">暂无兑换码</td></tr>
        </tbody>
      </table>
    </template>

    <template v-else>
      <div class="ad-section">License 与设备事件（最近 100 条）</div>
      <table class="ad-table">
        <thead><tr><th>类型</th><th>兑换码 / 设备</th><th>用户</th><th>套餐</th><th>时间</th></tr></thead>
        <tbody>
          <tr v-for="(e, i) in events" :key="i">
            <td>{{ e.type }}</td><td>{{ e.codeHint || e.deviceName || e.deviceFingerprint }}</td>
            <td>{{ e.userId || '—' }}</td><td>{{ e.planType || '—' }}</td><td>{{ timeText(e.at) }}</td>
          </tr>
          <tr v-if="!events.length"><td colspan="5" class="ad-empty">暂无 License 记录</td></tr>
        </tbody>
      </table>
      <div class="ad-section">异常告警</div>
      <div class="ad-alerts">
        <div v-for="(a, i) in alerts" :key="i" class="ad-alert">
          <strong>{{ a.type }} · {{ a.source }}</strong>
          <span>{{ a.message }}（{{ a.count }} 次）</span>
        </div>
        <p v-if="!alerts.length" class="ad-empty">近 24 小时无异常</p>
      </div>
    </template>

    <p v-if="error" class="ad-error">{{ error }}</p>
  </div>
</template>

<style scoped>
.admin-wrap { display: flex; flex-direction: column; gap: 14px; max-width: 1120px; }
.admin-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; padding: 18px 20px; border: 1px solid #cfe6ee; border-radius: 13px; background: linear-gradient(120deg, var(--sky-1), #e9f7f4); }
.admin-eyebrow { font-family: var(--font-mono); font-size: 9.5px; letter-spacing: .14em; color: var(--sea); }
.admin-head h3 { margin: 5px 0 4px; font-family: var(--font-display); font-size: 19px; color: var(--ink); }
.admin-head p { margin: 0; font-size: 11.5px; line-height: 1.7; color: var(--ink-3); }
.admin-head code { font-family: var(--font-mono); color: var(--sea-deep); }
.admin-badge { padding: 5px 12px; border-radius: 20px; background: var(--leaf-soft); color: var(--leaf-deep); font-family: var(--font-mono); font-size: 10px; font-weight: 700; }
.admin-tabs { display: flex; flex-wrap: wrap; gap: 7px; align-items: center; border-bottom: 1px solid var(--line); padding-bottom: 10px; }
.ad-tab, .ad-refresh, .ad-btn, .ad-mini { font: inherit; cursor: pointer; transition: background .16s ease, border-color .16s ease, color .16s ease; }
.ad-tab { padding: 6px 14px; border: 1px solid var(--line); border-radius: 20px; background: var(--sheet); color: var(--ink-2); font-size: 11.5px; }
.ad-tab:hover, .ad-tab.on { border-color: var(--sea); background: var(--sea-soft); color: var(--sea-deep); }
.ad-refresh { margin-left: auto; padding: 6px 13px; border: 1px solid var(--line-strong); border-radius: 8px; background: var(--sheet); color: var(--ink-3); font-size: 11px; }
.ad-refresh:hover { border-color: var(--sea); color: var(--sea-deep); }
.ad-kpis { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 9px; }
.ad-kpis > div { display: flex; flex-direction: column; gap: 4px; padding: 10px 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--sky-1); }
.ad-kpis span { font-size: 10px; color: var(--ink-3); }
.ad-kpis strong { font-family: var(--font-mono); font-size: 16px; color: var(--sea-deep); }
.ad-section { margin: 4px 0 -4px; font-size: 12px; font-weight: 600; color: var(--ink); }
.ad-table { width: 100%; border-collapse: collapse; font-size: 11.5px; background: var(--sheet-soft); border: 1px solid var(--line); border-radius: 10px; overflow: hidden; }
.ad-table th { text-align: left; padding: 9px 10px; border-bottom: 1px solid var(--line); background: rgba(233, 246, 246, .7); color: var(--ink-3); font-size: 10.5px; font-weight: 600; }
.ad-table td { padding: 9px 10px; border-bottom: 1px solid var(--line-soft); color: var(--ink-2); }
.ad-table tbody tr:last-child td { border-bottom: 0; }
.ad-table code { font-family: var(--font-mono); font-size: 10.5px; color: var(--sea-deep); }
.ad-table tbody tr:not(.ad-empty-row) { cursor: pointer; }
.ad-table tbody tr:hover { background: rgba(255, 255, 255, .85); }
.ad-table tr.ad-selected { background: var(--sea-soft); }
.ad-empty { text-align: center; color: var(--ink-4); padding: 18px 10px !important; }
.ad-empty-row { cursor: default; }
.ad-actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.ad-search { flex: 1; min-width: 200px; height: 35px; padding: 0 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-size: 12px; }
.ad-btn { height: 35px; padding: 0 15px; border: 0; border-radius: 9px; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-size: 12px; }
.ad-btn.ghost { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.ad-btn:disabled, .ad-mini:disabled { opacity: .5; cursor: default; }
.ad-mini { padding: 3px 10px; border: 1px solid var(--line-strong); border-radius: 7px; background: var(--sheet); color: var(--ink-3); font-size: 10.5px; }
.ad-mini:hover { border-color: var(--sea); color: var(--sea-deep); }
.ad-mini.danger:hover { border-color: #d98b8b; color: #b65445; }
.ad-detail { padding: 14px 16px; border: 1px solid #cfe6ee; border-radius: 11px; background: var(--sky-1); }
.ad-detail-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; font-size: 12.5px; color: var(--ink); }
.ad-detail-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 10px 14px; }
.ad-detail-grid > div { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.ad-detail-grid span { font-size: 10px; color: var(--ink-4); }
.ad-detail-grid strong, .ad-detail-grid code { font-size: 11.5px; color: var(--ink-2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ad-detail-grid code { font-family: var(--font-mono); font-size: 10.5px; }
.ad-card { padding: 16px 18px; border: 1px solid var(--line); border-radius: 12px; background: var(--sheet-soft); }
.ad-card h4 { margin: 0 0 5px; font-size: 13px; color: var(--ink); }
.ad-card p { margin: 0 0 12px; font-size: 11px; color: var(--ink-3); }
.ad-form { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px 14px; margin-bottom: 12px; }
.ad-form label { display: grid; gap: 5px; font-size: 11px; color: var(--ink-2); }
.ad-form input, .ad-form select { width: 100%; height: 36px; padding: 0 10px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-size: 12px; }
.ad-area { width: 100%; margin-top: 10px; padding: 9px 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-family: var(--font-mono); font-size: 11px; color: var(--ink); resize: vertical; }
.ad-area.codes { margin-top: 8px; color: var(--leaf-deep); }
.ad-alerts { display: flex; flex-direction: column; gap: 6px; }
.ad-alert { display: flex; flex-direction: column; gap: 3px; padding: 9px 11px; border: 1px solid #f2dcd4; border-radius: 9px; background: #fff8f5; font-size: 11px; }
.ad-alert strong { color: #b65445; }
.ad-alert span { color: var(--ink-3); }
.ad-tip { margin: 0; font-size: 10.5px; color: var(--ink-4); }
.ad-error { margin: 0; padding: 9px 12px; border: 1px solid #f2dcd4; border-radius: 9px; background: #fff8f5; color: #b65445; font-size: 11.5px; }
@media (max-width: 1080px) {
  .ad-kpis { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .ad-detail-grid, .ad-form { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
