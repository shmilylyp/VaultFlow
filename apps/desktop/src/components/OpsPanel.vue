<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { OpsAlertItem, OpsLicenseEvent, OpsOverview, OpsUserView, OpsUsageRank } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{ notify: [message: string] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const tab = ref<'overview' | 'users' | 'events'>('overview');
const overview = ref<OpsOverview | null>(null);
const users = ref<OpsUserView[]>([]);
const ranks = ref<OpsUsageRank[]>([]);
const alerts = ref<OpsAlertItem[]>([]);
const events = ref<OpsLicenseEvent[]>([]);
const keyword = ref('');
const error = ref('');
const busy = ref(false);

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
    } else {
      events.value = await api.opsLicenseEvents();
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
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

onMounted(load);
</script>

<template>
  <div class="ops-wrap">
    <div class="pane-head">
      <div>
        <h3>管理后台 · Ops Dashboard</h3>
        <p>仅管理员可见（APP_ADMIN_EMAILS）。用户、设备、License、AI 消耗与异常告警一屏掌握。</p>
      </div>
      <span class="pane-badge">OPS</span>
    </div>
    <div class="preset-row">
      <button class="s-chip" :class="{ on: tab === 'overview' }" @click="tab = 'overview'; load()">总览与告警</button>
      <button class="s-chip" :class="{ on: tab === 'users' }" @click="tab = 'users'; load()">用户与封禁</button>
      <button class="s-chip" :class="{ on: tab === 'events' }" @click="tab = 'events'; load()">License 事件</button>
    </div>

    <template v-if="tab === 'overview'">
      <div v-if="overview" class="ops-kpis">
        <div><span>用户总数</span><strong>{{ overview.totalUsers }}</strong></div>
        <div><span>活跃设备</span><strong>{{ overview.activeDevices }}</strong></div>
        <div><span>已激活 License</span><strong>{{ overview.activatedLicenses }}</strong></div>
        <div><span>未使用兑换码</span><strong>{{ overview.unusedLicenses }}</strong></div>
        <div><span>今日 AI 调用</span><strong>{{ overview.aiCallsToday }}</strong></div>
        <div><span>今日 Token</span><strong>{{ overview.aiTokensToday }}</strong></div>
        <div><span>24h 调用失败</span><strong>{{ overview.aiFailures24h }}</strong></div>
        <div><span>24h 诊断告警</span><strong>{{ overview.diagnosticAlerts24h }}</strong></div>
      </div>
      <div class="pane-divider"><span>AI 消耗排行（本月）</span></div>
      <table class="s-table">
        <thead><tr><th>用户</th><th>套餐</th><th>Token</th><th>OCR 页</th><th>ASR 秒</th></tr></thead>
        <tbody>
          <tr v-for="r in ranks" :key="r.userId"><td>{{ r.username }}</td><td>{{ r.planType }}</td><td>{{ r.tokens }}</td><td>{{ r.ocrPages }}</td><td>{{ r.asrSeconds }}</td></tr>
          <tr v-if="!ranks.length"><td colspan="5" class="s-empty">暂无消耗记录</td></tr>
        </tbody>
      </table>
      <div class="pane-divider"><span>异常接口告警</span></div>
      <div class="ops-alerts">
        <div v-for="(a, i) in alerts" :key="i" class="ops-alert"><strong>{{ a.type }} · {{ a.source }}</strong><span>{{ a.message }}（{{ a.count }} 次）</span></div>
        <p v-if="!alerts.length" class="s-empty">近 24 小时无异常</p>
      </div>
    </template>

    <template v-else-if="tab === 'users'">
      <div class="s-actions"><input v-model="keyword" class="ops-search" placeholder="搜索用户名 / 邮箱 / ID" @keyup.enter="load" /><button class="s-secondary" :disabled="busy" @click="load">搜索</button></div>
      <table class="s-table">
        <thead><tr><th>用户</th><th>邮箱</th><th>套餐</th><th>设备</th><th>本月 Token</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="u in users" :key="u.id">
            <td>{{ u.username }}</td><td>{{ u.email }}</td><td>{{ u.planType }}</td><td>{{ u.devices }}</td><td>{{ u.tokens30d }}</td>
            <td>{{ u.banned ? '已封禁' : '正常' }}</td>
            <td><button class="s-link danger" :disabled="busy" @click="toggleBan(u)">{{ u.banned ? '解封' : '一键封禁' }}</button></td>
          </tr>
          <tr v-if="!users.length"><td colspan="7" class="s-empty">暂无用户</td></tr>
        </tbody>
      </table>
    </template>

    <template v-else>
      <table class="s-table">
        <thead><tr><th>类型</th><th>兑换码 / 设备</th><th>用户</th><th>套餐</th><th>时间</th></tr></thead>
        <tbody>
          <tr v-for="(e, i) in events" :key="i"><td>{{ e.type }}</td><td>{{ e.codeHint || e.deviceName || e.deviceFingerprint }}</td><td>{{ e.userId }}</td><td>{{ e.planType }}</td><td>{{ e.at }}</td></tr>
          <tr v-if="!events.length"><td colspan="5" class="s-empty">暂无 License 记录</td></tr>
        </tbody>
      </table>
    </template>
    <p v-if="error" class="s-status err">{{ error }}</p>
  </div>
</template>

<style scoped>
.ops-kpis { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; margin: 12px 0; }
.ops-kpis > div { padding: 9px 11px; background: var(--sky-1); border: 1px solid var(--line); border-radius: 10px; display: flex; flex-direction: column; gap: 3px; }
.ops-kpis span { font-size: 10px; color: var(--ink-3); }
.ops-kpis strong { font-family: var(--font-mono); font-size: 15px; color: var(--sea-deep); }
.ops-alerts { display: flex; flex-direction: column; gap: 6px; }
.ops-alert { padding: 8px 10px; background: #fff8f5; border: 1px solid #f2dcd4; border-radius: 9px; display: flex; flex-direction: column; gap: 3px; font-size: 10.5px; }
.ops-alert strong { color: #b65445; }
.ops-alert span { color: var(--ink-3); }
.ops-search { flex: 1; height: 32px; padding: 0 10px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-size: 11.5px; }
</style>
