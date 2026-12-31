<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import QRCode from 'qrcode';
import { ApiClient } from '@vaultflow/api-sdk';
import { getApiBaseUrl } from '../apiBase';

/**
 * 多端配对（第 17 周，真实服务）：桌面端登录后向服务端登记 6 位短码，
 * 二维码内容为手机配对页链接（扫码直达）；每 3 秒轮询领取状态，手机完成即提示。
 */
const emit = defineEmits<{ notify: [message: string] }>();

const TOKEN_KEY = 'workbench.token.v1';
const POLL_INTERVAL = 3000;

const pairingApi = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem(TOKEN_KEY),
});

const code = ref('');
const expiresAt = ref<number>(0);
const claimed = ref(false);
const copied = ref(false);
const busy = ref(false);
const qrDataUrl = ref('');

const safeHost = computed(() => {
  try {
    const url = new URL(getApiBaseUrl());
    return `${url.protocol}//${url.host}`;
  } catch { return '本机服务'; }
});
const remaining = computed(() => Math.max(0, Math.ceil((expiresAt.value - Date.now()) / 60000)));
const valid = computed(() => Boolean(code.value) && remaining.value > 0 && !claimed.value);

let pollTimer: ReturnType<typeof setInterval> | null = null;

/** 手机配对页地址：官方 / 自托管部署均由静态服务在 /app/ 提供 H5。 */
const pairUrl = computed(() => {
  try {
    const url = new URL(getApiBaseUrl());
    return `${url.protocol}//${url.host}/app/#/pages/pair/index?code=${code.value}`;
  } catch { return ''; }
});

async function generate(): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  try {
    const data = await pairingApi.createPairingCode();
    code.value = data.code;
    expiresAt.value = data.expiresAt;
    claimed.value = false;
    copied.value = false;
    qrDataUrl.value = await QRCode.toDataURL(pairUrl.value, {
      width: 148, margin: 1, color: { dark: '#1e3a46', light: '#f1f9fd' },
    });
    localStorage.setItem('vaultflow.pairing.code.v1', JSON.stringify({ code: code.value, expiresAt: expiresAt.value }));
    emit('notify', '配对码已生成，10 分钟内有效；手机扫码或输入即可登录同一账号');
    startPolling();
  } catch (e) {
    const message = e instanceof Error ? e.message : '生成配对码失败';
    emit('notify', message.includes('401') || message.includes('登录') ? '请先登录，再使用「连接手机」' : message);
  } finally {
    busy.value = false;
  }
}

function startPolling(): void {
  stopPolling();
  pollTimer = setInterval(async () => {
    if (!code.value) { stopPolling(); return; }
    if (Date.now() > expiresAt.value) { stopPolling(); return; }
    try {
      const data = await pairingApi.pairingStatus(code.value);
      if (data.claimed) {
        claimed.value = true;
        stopPolling();
        emit('notify', '手机已连接！同一账号已在手机端登录');
      }
    } catch { /* 轮询失败静默，下轮重试 */ }
  }, POLL_INTERVAL);
}

function stopPolling(): void {
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
}

onBeforeUnmount(stopPolling);

async function copyCode(): Promise<void> {
  if (!code.value) return;
  try {
    await navigator.clipboard.writeText(code.value);
    copied.value = true;
    emit('notify', '配对码已复制，在手机端「连接电脑」粘贴即可');
  } catch { emit('notify', '复制失败，请手动记下配对码'); }
}
</script>

<template>
  <div class="pair-wrap">
    <div class="pane-head">
      <div>
        <h3>连接手机与电脑</h3>
        <p>在电脑上生成一次性配对码，手机扫码或输入配对码即可登录同一账号，无需邮箱验证码。</p>
      </div>
      <span class="pane-badge">配对向导</span>
    </div>

    <div class="pair-grid">
      <section class="pair-card">
        <span class="pair-step">STEP 01</span>
        <h4>电脑端生成配对码</h4>
        <p class="pair-hint">当前服务：{{ safeHost }}（凭据已隐藏）</p>
        <div v-if="valid && qrDataUrl" class="pair-qr">
          <img :src="qrDataUrl" alt="手机配对二维码" width="132" height="132" />
        </div>
        <div v-else-if="claimed" class="pair-qr done">
          <svg viewBox="0 0 24 24" width="30" height="30" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M20 6 9 17l-5-5" />
          </svg>
          <span>手机已连接</span>
        </div>
        <div v-else class="pair-qr empty">
          <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16M8 8h8v8H8z" />
          </svg>
          <span>尚未生成配对码</span>
        </div>
        <div class="pair-code" :class="{ placeholder: !valid, done: claimed }">
          {{ claimed ? '已连接' : valid ? code : '—— —— ——' }}
        </div>
        <p v-if="valid" class="pair-hint pair-expire">{{ remaining }} 分钟后失效 · 手机扫码或输入即登录同一账号</p>
        <div class="s-actions">
          <button class="s-primary" :disabled="busy" @click="generate">{{ valid ? '重新生成' : '生成配对码' }}</button>
          <button class="s-secondary" :disabled="!valid || claimed" @click="copyCode">{{ copied ? '已复制' : '复制配对码' }}</button>
        </div>
      </section>

      <section class="pair-card">
        <span class="pair-step">STEP 02</span>
        <h4>手机端完成配对</h4>
        <p class="pair-hint">打开手机端「连接电脑」，扫描左侧二维码或直接输入 6 位配对码：</p>
        <ol class="pair-list">
          <li>用手机相机或扫码 App 扫码，会直接打开手机配对页并自动填入配对码；</li>
          <li>也可以在手机端手动输入左侧 6 位配对码；</li>
          <li>手机确认后自动以当前账号登录，本面板会实时显示「手机已连接」。</li>
        </ol>
        <p class="pair-hint small">配对码一次性且 10 分钟失效，只用于建立账号关联，不包含笔记正文或 AI 密钥；服务端最多允许 5 次领取尝试。</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
.pair-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 16px; }
.pair-card {
  display: flex; flex-direction: column; padding: 18px 20px;
  border: 1px solid var(--line); border-radius: var(--radius-lg);
  background: var(--sheet); box-shadow: var(--shadow-1);
}
.pair-step {
  align-self: flex-start; margin-bottom: 8px; padding: 2px 9px;
  border: 1px solid #cbe6eb; border-radius: 20px; background: var(--sea-soft);
  color: var(--sea-deep); font-family: var(--font-mono); font-size: 9px; font-weight: 700; letter-spacing: .1em;
}
.pair-card h4 { margin: 0 0 6px; font-family: var(--font-display); font-size: 15px; color: var(--ink); }
.pair-hint { margin: 0 0 14px; font-size: 11.5px; color: var(--ink-3); line-height: 1.6; }
.pair-hint.small { font-size: 10.5px; margin: 12px 0 0; }
.pair-hint.pair-expire { text-align: center; margin: 10px 0 0; color: var(--leaf-deep); }
.pair-qr {
  display: grid; place-items: center; width: 152px; height: 152px; margin: 4px auto 12px;
  border: 1px solid var(--line-strong); border-radius: 12px; background: var(--sheet-soft);
}
.pair-qr img { display: block; border-radius: 8px; }
.pair-qr.empty { gap: 8px; align-content: center; color: var(--ink-4); font-size: 11.5px; border-style: dashed; }
.pair-qr.done { gap: 8px; align-content: center; color: var(--leaf-deep); font-size: 12px; font-weight: 600; }
.pair-code {
  align-self: center; padding: 7px 16px; border: 1px solid #cbe6eb; border-radius: 9px;
  background: var(--sea-soft); font-family: var(--font-mono); font-size: 20px; font-weight: 600;
  letter-spacing: 5px; color: var(--sea-deep);
}
.pair-code.placeholder { border-color: var(--line); background: var(--sky-2); color: var(--ink-4); }
.pair-code.done { border-color: #bfdccd; background: #eaf6ef; color: var(--leaf-deep); letter-spacing: 2px; }
.pair-list { margin: 0 0 6px; padding-left: 18px; font-size: 11.5px; color: var(--ink-2); line-height: 1.9; }
.pair-card > .s-actions { margin-top: auto; }
.s-actions button:disabled { opacity: .55; cursor: not-allowed; }
</style>
