<script setup lang="ts">
import { ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { api } from '../../api/client';
import { useSessionStore } from '../../stores/session';

/**
 * 多端配对（第 17 周，真实服务）：输入或扫码电脑端 6 位配对码，
 * 领取一次性令牌后免验证码登录同一账号，并自动跳回笔记页。
 */
const session = useSessionStore();
const code = ref('');
const notice = ref('');
const busy = ref(false);
const done = ref(false);

/** 桌面端二维码直接带 ?code= 进入，自动完成配对。 */
onLoad((options) => {
  const fromQr = (options && typeof options.code === 'string' ? options.code : '').toUpperCase();
  if (/^[A-Z0-9]{6}$/.test(fromQr)) {
    code.value = fromQr;
    void pair();
  }
});

function validate(value: string): string | null {
  const v = value.trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(v)) {
    return '请输入 6 位配对码（字母或数字），可在电脑端「设置 → 连接手机」生成';
  }
  return null;
}

async function pair(): Promise<void> {
  const error = validate(code.value);
  if (error) { notice.value = error; return; }
  const normalized = code.value.trim().toUpperCase();
  busy.value = true;
  notice.value = '';
  try {
    const claim = await api.claimPairing(normalized);
    const login = await api.exchangePairing(claim.pairingToken);
    session.applySession(login, login.user?.email || login.user?.username || '');
    done.value = true;
    notice.value = `配对成功！已登录 ${login.user?.email || '当前账号'}，正在进入笔记…`;
    setTimeout(() => {
      uni.reLaunch({ url: '/pages/notes/index' });
    }, 1200);
  } catch (e) {
    notice.value = `配对失败：${e instanceof Error ? e.message : String(e)}`;
  } finally {
    busy.value = false;
  }
}

function scanCode(): void {
  // #ifdef APP-PLUS || MP-WEIXIN
  const scanApi = (uni as unknown as {
    scanCode?: (opts: { success: (res: { result?: string }) => void; fail: () => void }) => void;
  }).scanCode;
  if (!scanApi) { notice.value = '请手动输入电脑端 6 位配对码'; return; }
  scanApi({
    success: (res: { result?: string }) => {
      const raw = res.result || '';
      // 二维码内容是配对页链接，从中截取 6 位码；纯码也可直接使用
      const matched = raw.match(/code=([A-Za-z0-9]{6})/);
      const value = (matched ? matched[1] : raw).slice(0, 6).toUpperCase();
      if (/^[A-Z0-9]{6}$/.test(value)) { code.value = value; void pair(); }
      else notice.value = '二维码不是 VaultFlow 配对码，请手动输入';
    },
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
      const raw = results[0]?.rawValue || '';
      const matched = raw.match(/code=([A-Za-z0-9]{6})/);
      const value = (matched ? matched[1] : raw).slice(0, 6).toUpperCase();
      if (/^[A-Z0-9]{6}$/.test(value)) { code.value = value; void pair(); }
      else notice.value = '二维码不是 VaultFlow 配对码，请手动输入';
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
      <text class="desc">在电脑端「设置 → 连接手机」生成一次性配对码，扫码或输入即可登录同一账号，无需邮箱验证码。</text>

      <button class="primary" :disabled="busy" @click="scanCode">扫码填入</button>

      <view class="field">
        <text class="label">手动输入 6 位配对码</text>
        <input v-model="code" class="input" maxlength="6" placeholder="如 A7K2M9" :disabled="busy || done" @confirm="pair" />
        <button class="ghost" :disabled="busy || done" @click="pair">{{ done ? '配对完成' : busy ? '配对中…' : '配对并登录' }}</button>
      </view>

      <text v-if="notice" class="notice" :class="{ ok: done }">{{ notice }}</text>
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
.notice.ok { color: var(--vf-leaf, #4b9d72); font-weight: 600; }
</style>
