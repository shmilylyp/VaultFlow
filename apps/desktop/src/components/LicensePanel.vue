<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import type { LicenseKeyView, LicenseStatusView } from '@vaultflow/shared-types';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import { getApiBaseUrl } from '../apiBase';
import {
  cacheCredential,
  getDeviceFingerprint,
  getDeviceName,
  OFFLINE_GRACE_DAYS,
  readOfflineEntitlement,
  verifyCredential,
} from '../license';
import { copyDiagnosticsText, diagnosticsUploadEnabled, setDiagnosticsUploadEnabled } from '../diagnostics';
import { setActivePlanCode, setTelemetryEnabled, telemetryEnabled, track } from '../telemetry';

const props = defineProps<{ active: boolean; loggedIn: boolean }>();
const emit = defineEmits<{ notify: [message: string]; changed: []; 'open-full-backup': [] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const status = ref<LicenseStatusView | null>(null);
const offline = ref<{ planType: string; validUntil: number } | null>(null);
const signedValid = ref(false);
const fingerprint = ref('');
const keyInput = ref('');
const busy = ref(false);
const error = ref('');
const allowUpload = ref(diagnosticsUploadEnabled());
const allowTelemetry = ref(telemetryEnabled());
const claimForm = ref({
  email: '',
  nickname: '',
  scene: '写作与知识整理',
  primaryClient: 'VaultFlow 桌面端',
  batchCode: 'CLAUDE-TRIAL' as 'FREE-BASE' | 'CLAUDE-TRIAL' | 'FREE-PRO',
});
const claimedKey = ref('');
const claimBusy = ref(false);
const adminKeys = ref<LicenseKeyView[]>([]);
const batchForm = ref({ count: 10, planType: 'PRO' as 'PRO' | 'CLOUD', durationDays: 365, quota: 3, batch: '' });
const importText = ref('');
const generatedCodes = ref<string[]>([]);
const adminBusy = ref(false);

const FREE_PLAN_LABELS: Record<string, string> = {
  FREE_BASE: 'FREE_BASE · 本地基础',
  CLAUDE_TRIAL: 'CLAUDE_TRIAL · MCP 全量体验',
  FREE_PRO: 'FREE_PRO · 五源同步试用',
};
const planLabel = computed(() => {
  const code = status.value?.planCode;
  if (code && FREE_PLAN_LABELS[code]) return FREE_PLAN_LABELS[code];
  const plan = status.value?.planType || offline.value?.planType || 'FREE';
  return plan === 'CLOUD' ? '官方云端 · CLOUD' : plan === 'PRO' ? '专业版 · PRO' : '免费版 · FREE';
});
const deviceCount = computed(() => status.value?.devices.length ?? 0);
const quota = computed(() => status.value?.quota ?? 3);
const isAdmin = computed(() => Boolean(status.value?.admin));

async function loadStatus(): Promise<void> {
  if (!props.loggedIn) return;
  fingerprint.value = await getDeviceFingerprint();
  try {
    const view = await api.licenseStatus(fingerprint.value);
    status.value = view;
    setActivePlanCode(view.planCode || 'FREE_BASE');
    const pem = await api.licensePublicKey();
    await cacheCredential(view.credential, pem);
    signedValid.value = view.credential ? Boolean(await verifyCredential(view.credential, pem)) : false;
    offline.value = null;
    if (isAdmin.value) await loadKeys();
  } catch {
    const userId = localStorage.getItem('vaultflow.user.v1');
    let id: string | null = null;
    try { id = userId ? (JSON.parse(userId) as { id?: string }).id ?? null : null; } catch { /* 忽略 */ }
    offline.value = await readOfflineEntitlement(id);
    error.value = offline.value
      ? `当前离线，已使用本地签名凭证（宽限至 ${new Date(offline.value.validUntil * 1000).toLocaleDateString('zh-CN')}）`
      : '无法连接授权服务，本地无有效离线凭证';
  }
}

async function loadKeys(): Promise<void> {
  try { adminKeys.value = await api.listLicenseKeys(); } catch { adminKeys.value = []; }
}

async function activate(): Promise<void> {
  error.value = '';
  generatedCodes.value = [];
  if (!keyInput.value.trim()) { error.value = '请输入 License Key'; return; }
  busy.value = true;
  try {
    const view = await api.activateLicense({
      key: keyInput.value.trim(),
      deviceFingerprint: await getDeviceFingerprint(),
      deviceName: getDeviceName(),
    });
    const pem = await api.licensePublicKey();
    await cacheCredential(view.credential, pem);
    status.value = view;
    keyInput.value = '';
    signedValid.value = Boolean(view.credential && await verifyCredential(view.credential, pem));
    setActivePlanCode(view.planCode || 'FREE_BASE');
    track('license_activated');
    emit('notify', `已激活 ${view.planCode || view.planType}，有效期至 ${view.expireAt?.slice(0, 10) || '长期'}`);
    emit('changed');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function unbind(deviceId: string): Promise<void> {
  error.value = '';
  try {
    status.value = await api.unbindLicenseDevice(deviceId, fingerprint.value);
    const pem = await api.licensePublicKey();
    await cacheCredential(status.value.credential, pem);
    emit('notify', '设备已解绑');
    emit('changed');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  }
}

async function copyDiagnostics(): Promise<void> {
  await copyDiagnosticsText();
  emit('notify', '脱敏诊断信息已复制（不含 API Key 与笔记正文）');
}

function toggleUpload(): void {
  setDiagnosticsUploadEnabled(allowUpload.value);
  emit('notify', allowUpload.value ? '已开启匿名崩溃上报' : '已关闭匿名崩溃上报');
}

function toggleTelemetry(): void {
  setTelemetryEnabled(allowTelemetry.value);
  emit('notify', allowTelemetry.value ? '已开启脱敏遥测（仅枚举事件/耗时/错误码）' : '已关闭脱敏遥测');
}

async function claimFreeKey(): Promise<void> {
  error.value = '';
  const form = claimForm.value;
  if (!form.email.trim()) { error.value = '请填写邮箱（仅存 SHA-256 摘要，用于幂等发码）'; return; }
  claimBusy.value = true;
  try {
    const resp = await api.claimLicense({
      email: form.email.trim(),
      nickname: form.nickname.trim() || undefined,
      scene: form.scene.trim(),
      primaryClient: form.primaryClient.trim(),
      batchCode: form.batchCode,
    });
    claimedKey.value = resp.key;
    keyInput.value = resp.key;
    emit('notify', resp.idempotent
      ? `已领取过 ${resp.planCode} 体验码，已为你回填`
      : `已免费领取 ${resp.planCode} 体验码（有效期至 ${resp.expiresAt?.slice(0, 10) || '长期'}）`);
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    claimBusy.value = false;
  }
}

async function generateBatch(): Promise<void> {
  if (!isAdmin.value) return;
  adminBusy.value = true;
  error.value = '';
  try {
    const resp = await api.generateLicenseKeys({ ...batchForm.value });
    generatedCodes.value = resp.codes;
    await loadKeys();
    emit('notify', `已生成 ${resp.codes.length} 个兑换码（明文仅显示一次）`);
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    adminBusy.value = false;
  }
}

async function importCodes(): Promise<void> {
  if (!isAdmin.value) return;
  const codes = importText.value.split(/\r?\n|,|\s+/).map((s) => s.trim()).filter(Boolean);
  if (!codes.length) { error.value = '请粘贴兑换码（每行一个，或用逗号分隔）'; return; }
  adminBusy.value = true;
  error.value = '';
  try {
    const resp = await api.importLicenseKeys({ codes, ...batchForm.value });
    generatedCodes.value = resp.codes;
    importText.value = '';
    await loadKeys();
    emit('notify', `已导入 ${resp.codes.length} 个兑换码`);
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    adminBusy.value = false;
  }
}

async function revokeKey(id: string): Promise<void> {
  try {
    await api.revokeLicenseKey(id);
    await loadKeys();
    emit('notify', '兑换码已撤销');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  }
}

watch(() => props.active, (active) => { if (active) void loadStatus(); });
onMounted(() => { void loadStatus(); });
</script>

<template>
  <div class="lic-wrap">
    <div class="lic-plan">
      <div>
        <span class="lic-eyebrow">ENTITLEMENT · 当前权益</span>
        <h3>{{ planLabel }}</h3>
        <p v-if="status?.expireAt">有效期至 {{ status.expireAt.slice(0, 10) }} · 已绑定 {{ deviceCount }} / {{ quota }} 台设备</p>
        <p v-else-if="offline">离线凭证有效至 {{ new Date(offline.validUntil * 1000).toLocaleDateString('zh-CN') }}（{{ OFFLINE_GRACE_DAYS }} 天宽限）</p>
        <p v-else>免费版：本地写作、单源同步、全量导出与基础 MCP 工具永久免费。</p>
      </div>
      <span class="lic-badge" :class="{ paid: status?.active || offline }">{{ status?.active || offline ? 'PRO' : 'FREE' }}</span>
    </div>

    <div v-if="error" class="lic-msg">{{ error }}</div>

    <div class="lic-block">
      <h4>免费领取体验码（限时放量）</h4>
      <p class="lic-hint">5 题以内问卷，按邮箱哈希 + 批次幂等下发，不采集笔记正文与密钥。三档全免费：<code>FREE_BASE</code> 本地基础 / <code>CLAUDE_TRIAL</code> 全量 MCP + 自带 Key / <code>FREE_PRO</code> 五源同步限时试用。</p>
      <div class="lic-grid">
        <label>邮箱 *<input v-model="claimForm.email" type="email" placeholder="仅存 SHA-256 摘要" /></label>
        <label>昵称<input v-model="claimForm.nickname" placeholder="选填" /></label>
        <label>使用场景<input v-model="claimForm.scene" /></label>
        <label>主客户端<input v-model="claimForm.primaryClient" /></label>
        <label>体验档位<select v-model="claimForm.batchCode">
          <option value="FREE-BASE">FREE-BASE · 本地基础</option>
          <option value="CLAUDE-TRIAL">CLAUDE-TRIAL · MCP 全量体验</option>
          <option value="FREE-PRO">FREE-PRO · 五源同步试用</option>
        </select></label>
      </div>
      <div class="lic-row">
        <button class="lic-btn" :disabled="claimBusy" @click="claimFreeKey">{{ claimBusy ? '领取中…' : '免费领码' }}</button>
        <span v-if="claimedKey" class="lic-fp">已下发：<code>{{ claimedKey }}</code>（可点击下方直接激活）</span>
      </div>
    </div>

    <div class="lic-block">
      <h4>激活 License Key</h4>
      <p class="lic-hint">输入领码或管理员兑换码即可激活。绑定当前设备指纹，默认最多 3 台桌面端；权益过期自动降级为 FREE_BASE。</p>
      <div class="lic-row">
        <input v-model="keyInput" placeholder="VF-PRO-XXXX-XXXX-XXXX" :disabled="!loggedIn || busy" />
        <button class="lic-btn" :disabled="!loggedIn || busy" @click="activate">{{ busy ? '激活中…' : '激活' }}</button>
      </div>
      <div v-if="fingerprint" class="lic-fp">当前设备指纹：<code>{{ fingerprint.slice(0, 16) }}…</code> · 离线凭证：{{ signedValid || offline ? 'RSA 验签通过' : '未激活' }}</div>
    </div>

    <div v-if="status?.devices.length" class="lic-block">
      <h4>已绑定设备（{{ status.devices.length }} / {{ quota }}）</h4>
      <table class="lic-table">
        <thead><tr><th>设备</th><th>指纹</th><th>最近在线</th><th></th></tr></thead>
        <tbody>
          <tr v-for="d in status.devices" :key="d.id">
            <td>{{ d.deviceName || '桌面端' }}<em v-if="d.current"> 本机</em></td>
            <td><code>{{ d.deviceFingerprint.slice(0, 12) }}…</code></td>
            <td>{{ d.lastSeenAt?.slice(0, 16).replace('T', ' ') || '—' }}</td>
            <td><button class="lic-mini" @click="unbind(d.id)">解绑</button></td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="lic-block">
      <h4>数据保障与诊断</h4>
      <div class="lic-row">
        <button class="lic-btn ghost" @click="emit('open-full-backup')">一键全量导出（笔记 + 附件 ZIP）</button>
        <button class="lic-btn ghost" @click="copyDiagnostics">一键复制诊断信息</button>
      </div>
      <label class="lic-check"><input v-model="allowUpload" type="checkbox" @change="toggleUpload" /> 允许匿名崩溃上报（仅错误类型与脱敏摘要，默认关闭）</label>
      <label class="lic-check"><input v-model="allowTelemetry" type="checkbox" @change="toggleTelemetry" /> 允许脱敏遥测（6 类枚举事件、耗时与错误码，保留 90 天；不含笔记正文/附件/密钥，可随时关闭）</label>
    </div>

    <div v-if="isAdmin" class="lic-block admin">
      <h4>后台发码管理</h4>
      <p class="lic-hint">仅 APP_ADMIN_EMAILS 中的邮箱可见。兑换码 SHA-256 摘要落库，明文只在生成/导入时返回一次。</p>
      <div class="lic-grid">
        <label>数量<input v-model.number="batchForm.count" type="number" min="1" max="500" /></label>
        <label>方案<select v-model="batchForm.planType"><option value="PRO">PRO</option><option value="CLOUD">CLOUD</option></select></label>
        <label>天数<input v-model.number="batchForm.durationDays" type="number" min="1" max="3650" /></label>
        <label>设备上限<input v-model.number="batchForm.quota" type="number" min="1" max="10" /></label>
        <label>批次<input v-model="batchForm.batch" placeholder="如 面包多-2026" /></label>
      </div>
      <div class="lic-row">
        <button class="lic-btn" :disabled="adminBusy" @click="generateBatch">批量生成</button>
      </div>
      <textarea v-model="importText" rows="3" placeholder="粘贴外部平台兑换码，每行一个（自动去重）" class="lic-area"></textarea>
      <div class="lic-row"><button class="lic-btn ghost" :disabled="adminBusy" @click="importCodes">导入兑换码</button></div>
      <textarea v-if="generatedCodes.length" :value="generatedCodes.join('\n')" readonly rows="5" class="lic-area codes"></textarea>
      <table v-if="adminKeys.length" class="lic-table">
        <thead><tr><th>兑换码</th><th>批次</th><th>状态</th><th></th></tr></thead>
        <tbody>
          <tr v-for="k in adminKeys.slice(0, 20)" :key="k.id">
            <td><code>{{ k.codeHint }}</code></td>
            <td>{{ k.batch }}</td>
            <td>{{ k.status }}</td>
            <td><button v-if="k.status === 'UNUSED'" class="lic-mini" @click="revokeKey(k.id)">撤销</button></td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.lic-wrap { display: grid; gap: 18px; max-width: 780px; }
.lic-plan { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; padding: 18px 20px; border: 1px solid #cfe6ee; border-radius: 13px; background: linear-gradient(120deg, #f1f9fd, #e9f7f4); }
.lic-eyebrow { font-family: var(--font-mono); font-size: 9.5px; letter-spacing: .14em; color: var(--sea); }
.lic-plan h3 { margin: 5px 0 4px; font-family: var(--font-display); font-size: 18px; color: var(--ink); }
.lic-plan p { margin: 0; font-size: 11.5px; color: var(--ink-3); }
.lic-badge { padding: 4px 10px; border-radius: 20px; background: #e7eff2; color: var(--ink-3); font-family: var(--font-mono); font-size: 10px; font-weight: 700; }
.lic-badge.paid { background: var(--leaf-soft); color: var(--leaf-deep); }
.lic-msg { padding: 9px 12px; border: 1px solid #cfe6ee; border-radius: 9px; background: #eef8fc; font-size: 11.5px; color: var(--sea-deep); }
.lic-block { padding: 16px 18px; border: 1px solid var(--line); border-radius: 12px; background: var(--sheet-soft); }
.lic-block.admin { border-color: #bfe0cf; background: #f4fbf7; }
.lic-block h4 { margin: 0 0 8px; font-size: 13px; color: var(--ink); }
.lic-hint { margin: 0 0 10px; font-size: 11.5px; line-height: 1.7; color: var(--ink-3); }
.lic-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.lic-row input[type=text], .lic-row input:not([type]), .lic-btn { height: 35px; }
.lic-row input { flex: 1; min-width: 220px; padding: 0 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-size: 12px; color: var(--ink); }
.lic-btn { padding: 0 14px; border: 0; border-radius: 9px; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-size: 12px; cursor: pointer; }
.lic-btn.ghost { border: 1px solid var(--line-strong); background: var(--sheet); color: var(--ink-2); }
.lic-btn:disabled { opacity: .5; cursor: default; }
.lic-fp { margin-top: 9px; font-size: 10.5px; color: var(--ink-4); }
.lic-fp code, .lic-table code { font-family: var(--font-mono); color: var(--sea-deep); }
.lic-check { display: flex; align-items: center; gap: 7px; margin-top: 10px; font-size: 11.5px; color: var(--ink-2); cursor: pointer; }
.lic-table { width: 100%; border-collapse: collapse; margin-top: 8px; font-size: 11.5px; }
.lic-table th, .lic-table td { padding: 7px 8px; border-bottom: 1px solid var(--line); text-align: left; color: var(--ink-2); }
.lic-table th { font-size: 10.5px; color: var(--ink-4); }
.lic-table em { font-style: normal; color: var(--leaf-deep); }
.lic-mini { padding: 2px 8px; border: 1px solid var(--line-strong); border-radius: 6px; background: var(--sheet); color: var(--ink-3); font-size: 10.5px; cursor: pointer; }
.lic-mini:hover { border-color: #d98b8b; color: #b65445; }
.lic-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 9px; margin-bottom: 10px; }
.lic-grid label { display: grid; gap: 4px; font-size: 11px; color: var(--ink-2); }
.lic-grid input, .lic-grid select { height: 33px; padding: 0 9px; border: 1px solid var(--line); border-radius: 8px; background: var(--sheet); font-size: 12px; }
.lic-area { width: 100%; margin-top: 10px; padding: 9px 11px; border: 1px solid var(--line); border-radius: 9px; background: var(--sheet); font-family: var(--font-mono); font-size: 11px; color: var(--ink); }
.lic-area.codes { color: var(--leaf-deep); }
</style>
