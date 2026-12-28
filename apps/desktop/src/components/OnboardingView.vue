<script setup lang="ts">
import { ref } from 'vue';
import { ApiClient } from '@vaultflow/api-sdk';
import { useSyncStore } from '../stores/sync';
import { detectApiBaseUrl, getApiBaseUrl, setApiBaseUrl } from '../apiBase';
import { cacheCredential, getDeviceFingerprint, getDeviceName } from '../license';

const emit = defineEmits<{ done: [mode: string]; notify: [message: string] }>();
const { account, password, message, loggedIn, enterLocalMode, login } = useSyncStore();

const step = ref<'choose' | 'license'>('choose');
const busy = ref(false);
const error = ref('');
const apiBase = ref(getApiBaseUrl());
const email = ref('');
const pwd = ref('');
const licenseKey = ref('');

const options = [
  {
    key: 'local',
    tag: 'FREE · 零配置',
    title: '纯本地使用',
    desc: '笔记只存本机，离线照常写作与导出，不需要账号、不需要联网。',
    action: '直接开始',
  },
  {
    key: 'license',
    tag: 'PRO · 授权 / 自部署',
    title: '我有 License / 自部署',
    desc: '输入兑换码激活 Pro（最多 3 台设备），或连接自己的服务端地址。',
    action: '激活或连接',
  },
  {
    key: 'cloud',
    tag: 'CLOUD · 开箱即用',
    title: '登录官方云端',
    desc: '邮箱注册即可同步、AI 问答与多平台发布，无需手动配置环境。',
    action: '登录 / 注册',
  },
];

function choose(key: string): void {
  error.value = '';
  if (key === 'local') {
    enterLocalMode();
    emit('done', 'local');
  } else if (key === 'cloud') {
    emit('done', 'cloud');
  } else {
    step.value = 'license';
  }
}

async function activate(): Promise<void> {
  error.value = '';
  busy.value = true;
  try {
    const target = apiBase.value.trim().replace(/\/$/, '');
    if (target && target !== getApiBaseUrl()) {
      setApiBaseUrl(target);
      await detectApiBaseUrl(true);
    }
    if (!email.value.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.value.trim())) {
      error.value = '请输入有效的邮箱地址';
      return;
    }
    if (!pwd.value) {
      error.value = '请输入密码以登录账号';
      return;
    }
    if (!licenseKey.value.trim()) {
      error.value = '请输入 License Key';
      return;
    }
    account.value = email.value.trim();
    password.value = pwd.value;
    await login();
    if (!loggedIn.value) {
      error.value = message.value || '登录失败，请检查邮箱与密码';
      return;
    }
    const api = new ApiClient({
      baseUrl: () => getApiBaseUrl(),
      getToken: () => localStorage.getItem('workbench.token.v1'),
    });
    const status = await api.activateLicense({
      key: licenseKey.value.trim(),
      deviceFingerprint: await getDeviceFingerprint(),
      deviceName: getDeviceName(),
    });
    const pem = await api.licensePublicKey();
    await cacheCredential(status.credential, pem);
    emit('notify', `Pro 权益已激活（${status.planType}，有效期至 ${status.expireAt?.slice(0, 10) || '长期'}）`);
    emit('done', 'license');
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

function skipLicense(): void {
  enterLocalMode();
  emit('done', 'selfhosted');
}
</script>

<template>
  <div class="onb-page">
    <section class="onb-hero">
      <div class="onb-brand"><span class="onb-logo">◈</span><div><b>VaultFlow</b><small>墨流 · 离线可用 · 存在本机的 AI 笔记工作台</small></div></div>
      <h1>三步之内，<br />把知识库安顿好。</h1>
      <p>首次启动只需选一种用法。所有笔记默认保存在你的设备上，随时可以一键全量导出。</p>
      <svg class="onb-sea" viewBox="0 0 800 220" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 92 C150 42, 300 138, 480 96 S690 48, 800 88 L800 220 L0 220Z" fill="rgba(255,255,255,.14)" />
        <path d="M0 126 C180 78, 350 172, 530 126 S720 96, 800 126 L800 220 L0 220Z" fill="rgba(255,255,255,.22)" />
        <path d="M0 168 Q130 122, 260 162 T540 152 T800 166 L800 220 L0 220Z" fill="rgba(75,157,114,.32)" />
      </svg>
    </section>

    <section class="onb-main">
      <template v-if="step === 'choose'">
        <div class="onb-eyebrow">FIRST RUN · 选择使用方式</div>
        <h2>你想怎么开始？</h2>
        <p class="onb-sub">之后随时可在「左下角头像 → 权益与许可」或「左侧菜单 → 系统与管理 → 界面与服务」切换。</p>
        <div class="onb-options">
          <button v-for="item in options" :key="item.key" class="onb-card" @click="choose(item.key)">
            <span class="onb-tag">{{ item.tag }}</span>
            <strong>{{ item.title }}</strong>
            <span class="onb-desc">{{ item.desc }}</span>
            <span class="onb-action">{{ item.action }} →</span>
          </button>
        </div>
      </template>

      <template v-else>
        <button class="back-link" @click="step = 'choose'; error = ''">← 返回使用方式选择</button>
        <div class="onb-eyebrow">LICENSE · 激活或自部署</div>
        <h2>激活 Pro 权益</h2>
        <p class="onb-sub">绑定当前设备指纹（Pro 最多 3 台）。激活凭证经 RSA 签名保存在本机，断网 30 天内仍可使用。</p>
        <form class="onb-form" @submit.prevent="activate">
          <label><span>后端地址</span><input v-model="apiBase" placeholder="http://localhost:8090 或自部署地址" /></label>
          <label><span>邮箱</span><input v-model="email" type="email" autocomplete="email" placeholder="you@example.com" /></label>
          <label><span>密码</span><input v-model="pwd" type="password" autocomplete="current-password" placeholder="账号密码" /></label>
          <label><span>License Key</span><input v-model="licenseKey" placeholder="VF-PRO-XXXX-XXXX-XXXX" /></label>
          <div v-if="error" class="onb-error">{{ error }}</div>
          <button class="onb-primary" :disabled="busy" type="submit">{{ busy ? '激活中…' : '登录并激活' }}</button>
        </form>
        <button class="onb-skip" :disabled="busy" @click="skipLicense">暂不激活，先本地使用</button>
      </template>
    </section>
  </div>
</template>

<style scoped>
.onb-page { display: grid; grid-template-columns: minmax(340px, 1fr) minmax(420px, 1.05fr); height: 100vh; background: linear-gradient(165deg, var(--sky-0), var(--sky-1) 50%, var(--leaf-mist)); }
.onb-hero { position: relative; padding: 56px 60px; color: #144658; background: linear-gradient(172deg, #cbe9f9 0%, #9ed5ea 38%, #72c0cd 70%, #63b59c 100%); overflow: hidden; }
.onb-brand { display: flex; align-items: center; gap: 13px; }
.onb-logo { display: grid; place-items: center; width: 42px; height: 42px; border-radius: 12px; background: linear-gradient(135deg, #5bbad4, #2b90a3); color: #fff; font-size: 23px; box-shadow: 0 5px 14px rgba(43,144,163,.28); }
.onb-brand b { display: block; font-family: var(--font-display); font-size: 21px; letter-spacing: .12em; }
.onb-brand small { font-size: 11px; color: #3c7385; }
.onb-hero h1 { margin: 72px 0 18px; font-family: var(--font-display); font-size: 40px; line-height: 1.36; color: #144658; }
.onb-hero p { max-width: 400px; margin: 0; font-size: 13.5px; line-height: 1.9; color: #2f697c; }
.onb-sea { position: absolute; left: 0; right: 0; bottom: 0; width: 100%; height: 220px; pointer-events: none; }
.onb-main { display: flex; flex-direction: column; justify-content: center; padding: 44px 56px; }
.onb-eyebrow { font-family: var(--font-mono); font-size: 10px; letter-spacing: .16em; color: var(--sea); }
.onb-main h2 { margin: 8px 0 6px; font-family: var(--font-display); font-size: 26px; color: var(--ink); }
.onb-sub { margin: 0 0 26px; font-size: 12px; line-height: 1.8; color: var(--ink-3); }
.onb-options { display: grid; gap: 12px; }
.onb-card { display: grid; gap: 6px; padding: 17px 20px; border: 1px solid var(--line); border-left: 3px solid var(--sea); border-radius: 13px; background: rgba(255,255,255,.92); text-align: left; cursor: pointer; box-shadow: 0 5px 16px rgba(43,144,163,.08); transition: transform .15s, box-shadow .15s, border-color .15s; }
.onb-card:hover { transform: translateY(-2px); border-color: var(--sea); box-shadow: 0 10px 24px rgba(43,144,163,.16); }
.onb-tag { font-family: var(--font-mono); font-size: 10px; letter-spacing: .08em; color: var(--sea); }
.onb-card strong { font-family: var(--font-display); font-size: 16px; color: var(--ink); }
.onb-desc { font-size: 11.5px; line-height: 1.6; color: var(--ink-3); }
.onb-action { margin-top: 2px; font-size: 11.5px; font-weight: 600; color: var(--leaf-deep); }
.back-link { display: block; align-self: flex-start; margin: 0 0 16px; padding: 0; border: 0; background: transparent; color: var(--sea-deep); font-size: 12px; cursor: pointer; }
.back-link:hover { text-decoration: underline; }
.onb-form { display: grid; gap: 14px; max-width: 420px; }
.onb-form label { display: grid; gap: 6px; font-size: 11.5px; font-weight: 600; color: var(--ink-2); }
.onb-form input { height: 41px; padding: 0 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--sheet); font-size: 13px; color: var(--ink); }
.onb-form input:focus { outline: none; border-color: var(--sea); box-shadow: 0 0 0 3px rgba(43,144,163,.12); }
.onb-error { padding: 8px 10px; border-radius: 9px; background: #fff4f2; border: 1px solid #f2d5d0; color: #b65445; font-size: 12px; }
.onb-primary { height: 42px; border: 0; border-radius: 10px; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-size: 13px; font-weight: 600; cursor: pointer; }
.onb-primary:disabled { opacity: .55; cursor: default; }
.onb-skip { justify-self: start; margin-top: 16px; border: 0; background: transparent; color: var(--ink-4); font-size: 12px; cursor: pointer; }
@media (max-width: 860px) { .onb-page { grid-template-columns: 1fr; } .onb-hero { display: none; } .onb-main { padding: 28px; } }
</style>
