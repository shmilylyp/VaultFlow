<script setup lang="ts">
import { computed, ref } from 'vue';
import { getApiBaseUrl } from '../apiBase';

/** 多端配对向导骨架：桌面生成短码，移动端扫码/手输填入；不改动同步协议与凭据存储 */
const emit = defineEmits<{ notify: [message: string] }>();

const PAIR_KEY = 'vaultflow.pairing.code.v1';
const code = ref('');
const expiresAt = ref<number>(0);
const copied = ref(false);
const manualInput = ref('');

const safeHost = computed(() => {
  try {
    const url = new URL(getApiBaseUrl());
    return `${url.protocol}//${url.host}`;
  } catch { return '本机服务'; }
});
const remaining = computed(() => Math.max(0, Math.ceil((expiresAt.value - Date.now()) / 60000)));
const valid = computed(() => Boolean(code.value) && remaining.value > 0);

// 由配对码派生的确定性点阵，仅作扫码区占位；正式二维码在配对服务上线后替换
const codeMatrix = computed(() => {
  let seed = 2166136261;
  for (const ch of code.value || 'VAULTFLOW') seed = Math.imul(seed ^ ch.charCodeAt(0), 16777619);
  const cells: { x: number; y: number }[] = [];
  for (let y = 0; y < 13; y += 1) {
    for (let x = 0; x < 13; x += 1) {
      const corner = (x < 3 && y < 3) || (x > 9 && y < 3) || (x < 3 && y > 9);
      const bit = ((seed >>> ((x * 7 + y * 13) % 30)) & 1) === 1;
      if (corner || bit) cells.push({ x, y });
    }
  }
  return cells;
});

function generate(): void {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  const bytes = new Uint8Array(6);
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) crypto.getRandomValues(bytes);
  else for (let i = 0; i < bytes.length; i += 1) bytes[i] = Math.floor(Math.random() * 256);
  code.value = Array.from(bytes, (b) => alphabet[b % alphabet.length]).join('');
  expiresAt.value = Date.now() + 10 * 60 * 1000;
  copied.value = false;
  try { localStorage.setItem(PAIR_KEY, JSON.stringify({ code: code.value, expiresAt: expiresAt.value })); } catch { /* 忽略 */ }
  emit('notify', '配对码已生成，10 分钟内有效');
}

async function copyCode(): Promise<void> {
  if (!valid.value) return;
  try {
    await navigator.clipboard.writeText(code.value);
    copied.value = true;
    emit('notify', '配对码已复制，在手机端「连接电脑」粘贴即可');
  } catch { emit('notify', '复制失败，请手动记下配对码'); }
}

function confirmManual(): void {
  const value = manualInput.value.trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(value)) { emit('notify', '请输入 6 位配对码'); return; }
  emit('notify', '已填入配对码；配对服务上线后即可自动完成设备连接');
  manualInput.value = '';
}
</script>

<template>
  <div class="pair-wrap">
    <div class="pane-head">
      <div>
        <h3>连接手机与电脑</h3>
        <p>在电脑上生成一次性配对码，手机扫码或输入配对码即可关联，无需手动填写服务地址与令牌。</p>
      </div>
      <span class="pane-badge">配对向导</span>
    </div>

    <div class="pair-grid">
      <section class="pair-card">
        <span class="pair-step">STEP 01</span>
        <h4>电脑端生成配对码</h4>
        <p class="pair-hint">当前服务：{{ safeHost }}（凭据已隐藏）</p>
        <div v-if="valid" class="pair-qr" aria-label="配对二维码占位">
          <svg viewBox="0 0 130 130" width="130" height="130" aria-hidden="true">
            <rect width="130" height="130" rx="10" style="fill: var(--sky-1)" />
            <rect v-for="c in codeMatrix" :key="`${c.x}-${c.y}`" :x="6 + c.x * 9" :y="6 + c.y * 9" width="7" height="7" rx="1.4" style="fill: var(--sea)" />
          </svg>
        </div>
        <div v-else class="pair-qr empty">
          <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16M8 8h8v8H8z" />
          </svg>
          <span>尚未生成配对码</span>
        </div>
        <div class="pair-code" :class="{ placeholder: !valid }">{{ valid ? code : '—— —— ——' }}</div>
        <p v-if="valid" class="pair-hint pair-expire">{{ remaining }} 分钟后失效 · 手机端「连接电脑」扫码或输入</p>
        <div class="s-actions">
          <button class="s-primary" @click="generate">{{ valid ? '重新生成' : '生成配对码' }}</button>
          <button class="s-secondary" :disabled="!valid" @click="copyCode">{{ copied ? '已复制' : '复制配对码' }}</button>
        </div>
      </section>

      <section class="pair-card">
        <span class="pair-step">STEP 02</span>
        <h4>手机端填入配对码</h4>
        <p class="pair-hint">打开手机端「连接电脑」，扫上方二维码或直接输入 6 位配对码。</p>
        <label class="s-field">
          <span>手动输入配对码</span>
          <input v-model="manualInput" maxlength="6" placeholder="如 A7K2M9" @keyup.enter="confirmManual" />
        </label>
        <div class="s-actions"><button class="s-primary" @click="confirmManual">填入并校验</button></div>
        <p class="pair-hint small">配对码仅用于建立设备关联，不包含笔记正文或 AI 密钥；当前为交互骨架，正式配对服务上线后自动完成绑定。</p>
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
  border: 1px dashed var(--line-strong); border-radius: 12px; background: var(--sheet-soft);
}
.pair-qr.empty { gap: 8px; align-content: center; color: var(--ink-4); font-size: 11.5px; }
.pair-code {
  align-self: center; padding: 7px 16px; border: 1px solid #cbe6eb; border-radius: 9px;
  background: var(--sea-soft); font-family: var(--font-mono); font-size: 20px; font-weight: 600;
  letter-spacing: 5px; color: var(--sea-deep);
}
.pair-code.placeholder { border-color: var(--line); background: var(--sky-2); color: var(--ink-4); }
.pair-card > .s-actions { margin-top: auto; }
</style>
