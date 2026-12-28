<script setup lang="ts">
import { computed, ref } from 'vue';

/** 多端配对骨架：扫码或输入电脑端 6 位配对码，仅存本机、不含密钥 */
const PAIR_KEY = 'vaultflow.pairing.code.v1';
const code = ref('');
const notice = ref('');

const saved = computed(() => {
  try {
    const raw = localStorage.getItem(PAIR_KEY);
    return raw ? (JSON.parse(raw) as { code: string; expiresAt: number }) : null;
  } catch { return null; }
});

function submitCode(value: string): void {
  const v = value.trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(v)) {
    notice.value = '请输入 6 位配对码（字母或数字），可在电脑端「设置 → 连接手机」生成';
    return;
  }
  try {
    localStorage.setItem(PAIR_KEY, JSON.stringify({ code: v, expiresAt: Date.now() + 10 * 60 * 1000 }));
    code.value = v;
    notice.value = '配对码已填入；正式配对服务上线后将自动关联这台设备';
  } catch {
    notice.value = '本机存储不可用，请重试';
  }
}

function scanCode(): void {
  // #ifdef APP-PLUS || MP-WEIXIN
  const scanApi = (uni as unknown as {
    scanCode?: (opts: { success: (res: { result?: string }) => void; fail: () => void }) => void;
  }).scanCode;
  if (!scanApi) { notice.value = '请手动输入电脑端 6 位配对码'; return; }
  scanApi({
    success: (res: { result?: string }) => submitCode((res.result || '').slice(0, 6)),
    fail: () => { notice.value = '未识别到二维码，也可手动输入 6 位配对码'; },
  });
  return;
  // #endif
  // #ifdef H5
  const Detector = (window as unknown as { BarcodeDetector?: new (opts: unknown) => { detect: (img: unknown) => Promise<{ rawValue: string }[]> } }).BarcodeDetector;
  if (!Detector) {
    notice.value = '当前浏览器暂不支持直接扫码，请手动输入电脑端 6 位配对码';
    return;
  }
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = 'image/*';
  input.onchange = async () => {
    const file = input.files?.[0];
    if (!file || !Detector) return;
    try {
      const detector = new Detector({ formats: ['qr_code'] });
      const results = await detector.detect(file);
      submitCode((results[0]?.rawValue || '').slice(0, 6));
    } catch {
      notice.value = '未识别到二维码，请手动输入 6 位配对码';
    }
  };
  input.click();
  // #endif
  // #ifndef APP-PLUS || MP-WEIXIN || H5
  notice.value = '请手动输入电脑端 6 位配对码';
  // #endif
}
</script>

<template>
  <view class="page">
    <view class="card">
      <text class="title">连接电脑</text>
      <text class="desc">在电脑端「设置 → 连接手机」生成一次性配对码，扫码或输入即可关联，无需填写服务地址与令牌。</text>

      <button class="primary" @click="scanCode">扫码填入</button>

      <view class="field">
        <text class="label">手动输入 6 位配对码</text>
        <input v-model="code" class="input" maxlength="6" placeholder="如 A7K2M9" />
        <button class="ghost" @click="submitCode(code)">填入并校验</button>
      </view>

      <text v-if="notice" class="notice">{{ notice }}</text>
      <view v-if="saved && !notice" class="saved">
        <text>已保存配对码：{{ saved.code }}</text>
        <text class="hint">配对码仅用于设备关联，不包含笔记正文或 AI 密钥。</text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.card {
  display: flex; flex-direction: column; gap: 14px; padding: 20px;
  background: var(--vf-sheet); border: 1px solid var(--vf-line);
  border-radius: 14px; box-shadow: var(--vf-shadow);
}
.title { font-size: 18px; font-weight: 700; color: var(--vf-primary-deep); }
.desc { font-size: 13px; line-height: 1.6; color: var(--vf-muted); }
.field { display: flex; flex-direction: column; gap: 8px; }
.label { font-size: 12px; color: var(--vf-primary-deep); }
.input {
  height: 40px; padding: 0 12px; background: var(--vf-sheet);
  border: 1px solid var(--vf-line); border-radius: 10px; font-size: 15px; letter-spacing: 4px;
}
.notice { font-size: 12px; line-height: 1.6; color: var(--vf-primary-deep); }
.saved { display: flex; flex-direction: column; gap: 6px; font-size: 13px; color: var(--vf-primary-deep); }
.hint { font-size: 11px; color: var(--vf-muted); }
</style>
