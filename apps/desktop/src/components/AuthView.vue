<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useSyncStore } from '../stores/sync';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{ back: [] }>();
const {
  account, password, verificationCode, currentUser, loggedIn, message,
  mailEnabled, loadMailStatus,
  login, register, sendVerificationCode, enterLocalMode,
} = useSyncStore();

onMounted(() => { void loadMailStatus(); });

const appVersion = __VAULTFLOW_VERSION__;
const mode = ref<'login' | 'register'>('login');
const nickname = ref('');
const confirmPassword = ref('');
const showPassword = ref(false);
const busy = ref(false);
const sendingCode = ref(false);
const countdown = ref(0);
let timer: ReturnType<typeof setInterval> | null = null;
const localError = ref('');
const agreed = ref(false);

function openLegal(doc: 'privacy' | 'terms'): void {
  window.open(`${getApiBaseUrl().replace(/\/+$/, '')}/legal/${doc}`, '_blank', 'noopener');
}

const error = computed(() => localError.value || message.value);

onUnmounted(() => { if (timer) clearInterval(timer); });

watch([mode, account, password], () => {
  localError.value = '';
  message.value = '';
});

function switchMode(next: 'login' | 'register'): void {
  mode.value = next;
  localError.value = '';
  message.value = '';
  confirmPassword.value = '';
}

async function submit(): Promise<void> {
  localError.value = '';
  message.value = '';
  if (!agreed.value) {
    localError.value = '请先阅读并同意《用户服务协议》与《隐私政策》';
    return;
  }
  const email = account.value.trim();
  if (!email) {
    localError.value = '请输入邮箱地址';
    return;
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    localError.value = '邮箱格式不正确';
    return;
  }
  const code = verificationCode.value.trim();
  if (mode.value === 'register') {
    if (code && !/^\d{6}$/.test(code)) {
      localError.value = '验证码为 6 位数字';
      return;
    }
    if (!code && mailEnabled.value !== false) {
      localError.value = '请输入邮箱验证码';
      return;
    }
    if (password.value.length < 6) {
      localError.value = '密码至少需要 6 位';
      return;
    }
    if (password.value !== confirmPassword.value) {
      localError.value = '两次输入的密码不一致';
      return;
    }
  } else if (!code && !password.value) {
    localError.value = '请输入密码或邮箱验证码';
    return;
  }
  busy.value = true;
  try {
    if (mode.value === 'login') await login();
    else await register(nickname.value);
  } finally {
    busy.value = false;
  }
}

async function requestCode(): Promise<void> {
  localError.value = '';
  message.value = '';
  const email = account.value.trim();
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    localError.value = '请先输入有效的邮箱地址';
    return;
  }
  sendingCode.value = true;
  try {
    if (await sendVerificationCode()) {
      countdown.value = 60;
      if (timer) clearInterval(timer);
      timer = setInterval(() => {
        countdown.value -= 1;
        if (countdown.value <= 0 && timer) { clearInterval(timer); timer = null; }
      }, 1000);
    }
  } finally {
    sendingCode.value = false;
  }
}

function handleLocalMode(): void {
  message.value = '';
  enterLocalMode();
}
</script>

<template>
  <div class="auth-page">
    <section class="auth-intro">
      <div class="intro-brand">
        <span class="logo">◈</span>
        <div>
          <div class="name">VaultFlow</div>
          <div class="subtitle">墨流 · 本地优先的 AI 知识与发布工作台</div>
        </div>
      </div>
      <h1>把零散灵感，<br />沉淀成可发布的资产。</h1>
      <p class="intro-desc">笔记默认保存在本机，登录后即可跨端同步、AI 检索问答与多平台排版发布。</p>
      <ul class="features">
        <li><span>01</span> 本地优先 Markdown 工作台，离线照常写作</li>
        <li><span>02</span> 邮箱一键注册，多端同步与知识库问答</li>
        <li><span>03</span> 本地文件一键保存，直达所在目录</li>
      </ul>
      <div class="intro-foot">v{{ appVersion }} · 本地优先 · 数据归你所有</div>
      <svg class="sea-scene" viewBox="0 0 800 220" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 92 C 150 42, 300 138, 480 96 S 690 48, 800 88 L800 220 L0 220Z" fill="rgba(255,255,255,.14)" />
        <path d="M0 126 C 180 78, 350 172, 530 126 S 720 96, 800 126 L800 220 L0 220Z" fill="rgba(255,255,255,.22)" />
        <path d="M0 168 Q 130 122, 260 162 T 540 152 T 800 166 L800 220 L0 220Z" fill="rgba(75, 157, 114, .32)" />
      </svg>
    </section>

    <section class="auth-form-wrap">
      <div class="auth-card">
        <button type="button" class="back-link" @click="emit('back')">← 返回使用方式选择</button>
        <template v-if="loggedIn">
          <div class="card-title">已登录</div>
          <p class="card-desc">当前账号：{{ currentUser?.email || account }}</p>
          <button class="primary-btn full" @click="enterLocalMode">进入工作台</button>
        </template>
        <template v-else>
          <div class="tabs">
            <button :class="{ active: mode === 'login' }" @click="switchMode('login')">邮箱登录</button>
            <button :class="{ active: mode === 'register' }" @click="switchMode('register')">邮箱注册</button>
          </div>
          <div class="card-title">{{ mode === 'login' ? '欢迎回来' : '创建你的账号' }}</div>
          <p class="card-desc">
            {{ mode === 'login' ? '使用注册邮箱登录，继续同步你的笔记。' : '用邮箱注册，即可开启跨端同步与 AI 能力。' }}
          </p>

          <form class="form" @submit.prevent="submit">
            <label class="field">
              <span>邮箱地址</span>
              <input
                v-model="account"
                type="email"
                autocomplete="email"
                placeholder="you@example.com"
                :disabled="busy"
              />
            </label>
            <label v-if="mailEnabled !== false || mode === 'login'" class="field">
              <span>邮箱验证码 <em v-if="mode === 'login'">（选填，填了可免密码登录）</em></span>
              <div class="code-wrap">
                <input
                  v-model="verificationCode"
                  type="text"
                  inputmode="numeric"
                  maxlength="6"
                  autocomplete="one-time-code"
                  placeholder="6 位数字验证码"
                  :disabled="busy"
                />
                <button type="button" class="code-btn" :disabled="busy || sendingCode || countdown > 0 || mailEnabled === false" @click="requestCode">
                  {{ mailEnabled === false ? '邮件未启用' : sendingCode ? '发送中…' : countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
                </button>
              </div>
            </label>
            <p v-if="mailEnabled === false && mode === 'register'" class="form-note">当前服务端未开启邮件验证码，注册无需验证码，直接填写邮箱与密码即可。</p>
            <label v-if="mode === 'register'" class="field">
              <span>昵称 <em>（可选）</em></span>
              <input v-model="nickname" type="text" autocomplete="nickname" placeholder="怎么称呼你" :disabled="busy" />
            </label>
            <label class="field">
              <span>密码 <em v-if="mode === 'login'">（使用验证码登录时可留空）</em></span>
              <div class="password-wrap">
                <input
                  v-model="password"
                  :type="showPassword ? 'text' : 'password'"
                  :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
                  placeholder="至少 6 位"
                  :disabled="busy"
                />
                <button type="button" class="eye-btn" @click="showPassword = !showPassword">
                  {{ showPassword ? '隐藏' : '显示' }}
                </button>
              </div>
            </label>
            <label v-if="mode === 'register'" class="field">
              <span>确认密码</span>
              <input
                v-model="confirmPassword"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="new-password"
                placeholder="再次输入密码"
                :disabled="busy"
              />
            </label>

            <div v-if="error" class="error">{{ error }}</div>

            <label class="agree-row">
              <input v-model="agreed" type="checkbox" />
              <span>我已阅读并同意
                <button type="button" class="legal-link" @click="openLegal('terms')">《用户服务协议》</button>
                与
                <button type="button" class="legal-link" @click="openLegal('privacy')">《隐私政策》</button>
              </span>
            </label>

            <button type="submit" class="primary-btn full" :disabled="busy">
              {{ busy ? '请稍候…' : mode === 'login' ? '登录' : '注册并登录' }}
            </button>
          </form>

          <div class="divider"><span>或者</span></div>
          <button class="ghost-btn full" :disabled="busy" @click="handleLocalMode">以本地模式继续（不登录）</button>
          <p class="hint">未登录时笔记仍保存在本机；同步、AI 与发布需在服务启动后登录使用。</p>
        </template>
      </div>
    </section>
  </div>
</template>

<style scoped>
.auth-page {
  display: grid;
  grid-template-columns: minmax(360px, 1.05fr) minmax(400px, 0.95fr);
  height: 100vh;
  background: linear-gradient(165deg, var(--sky-0) 0%, var(--sky-1) 45%, var(--leaf-mist) 100%);
}
.auth-intro {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 56px 64px 72px;
  color: #17485a;
  background:
    radial-gradient(ellipse 55% 32% at 78% 16%, rgba(255, 255, 255, .65), transparent 72%),
    radial-gradient(ellipse 45% 26% at 18% 38%, rgba(255, 255, 255, .35), transparent 70%),
    linear-gradient(172deg, #cbe9f9 0%, #9ed5ea 38%, #72c0cd 70%, #63b59c 100%);
  overflow: hidden;
  animation: vf-fade .4s ease;
}
.auth-intro::before {
  content: ''; position: absolute; inset: 0; pointer-events: none;
  background: radial-gradient(circle at 86% 12%, rgba(255, 255, 255, .55) 0 42px, transparent 43px),
              radial-gradient(circle at 76% 16%, rgba(255, 255, 255, .45) 0 58px, transparent 59px);
}
.sea-scene {
  position: absolute; left: 0; right: 0; bottom: 0; width: 100%; height: 220px;
  pointer-events: none; z-index: 0;
}
.intro-brand { display: flex; align-items: center; gap: 14px; position: relative; z-index: 1; animation: vf-rise .45s ease both; }
.logo {
  display: grid; place-items: center; width: 42px; height: 42px;
  border-radius: 12px; background: linear-gradient(135deg, #5bbad4, #2b90a3); color: #fff;
  font-family: var(--font-display); font-size: 23px; font-weight: 600;
  box-shadow: 0 5px 14px rgba(43, 144, 163, .28);
}
.name { font-family: var(--font-display); font-size: 21px; font-weight: 600; letter-spacing: .12em; }
.subtitle { margin-top: 2px; font-size: 11px; letter-spacing: .08em; color: #3c7385; }
.auth-intro h1 {
  position: relative; z-index: 1;
  margin: 76px 0 20px; font-family: var(--font-display); font-size: 40px;
  line-height: 1.36; font-weight: 600; letter-spacing: .03em; color: #144658;
  animation: vf-rise .5s ease .08s both;
}
.intro-desc { position: relative; z-index: 1; max-width: 420px; margin: 0; font-size: 13.5px; line-height: 1.9; color: #2f697c; animation: vf-rise .5s ease .14s both; }
.features { position: relative; z-index: 1; list-style: none; margin: 50px 0 0; padding: 0; display: grid; gap: 16px; animation: vf-rise .5s ease .2s both; }
.features li { display: flex; align-items: center; gap: 14px; font-size: 12.5px; color: #1d5568; padding-bottom: 13px; border-bottom: 1px solid rgba(255, 255, 255, .5); }
.features span { font-family: var(--font-mono); font-size: 11px; color: #2b8a9c; font-weight: 700; }
.intro-foot { position: relative; z-index: 1; margin-top: auto; font-family: var(--font-mono); font-size: 10px; letter-spacing: .12em; color: #2d7685; }
.auth-form-wrap { display: grid; place-items: center; padding: 32px; }
.auth-card {
  width: 100%; max-width: 400px; padding: 34px 36px;
  background: rgba(255, 255, 255, .94); border: 1px solid var(--line); border-top: 3px solid var(--sea);
  border-radius: 18px; box-shadow: var(--shadow-2); backdrop-filter: blur(12px);
  animation: vf-rise .45s ease .1s both;
}
.tabs { display: flex; gap: 24px; border-bottom: 1px solid var(--line); margin-bottom: 24px; }
.tabs button {
  padding: 0 2px 10px; border: 0; border-bottom: 2px solid transparent; background: transparent;
  color: var(--ink-3); font-size: 13px; cursor: pointer; transition: color .16s ease, border-color .16s ease;
}
.tabs button.active { color: var(--sea-deep); border-bottom-color: var(--sea); font-weight: 600; }
.card-title { font-family: var(--font-display); font-size: 24px; font-weight: 600; color: var(--ink); }
.card-desc { margin: 8px 0 24px; font-size: 12px; color: var(--ink-3); line-height: 1.7; }
.form { display: grid; gap: 16px; }
.field { display: grid; gap: 6px; }
.field > span { font-size: 11.5px; font-weight: 600; color: var(--ink-2); letter-spacing: .02em; }
.field em { font-style: normal; font-weight: 400; color: var(--ink-4); }
.field input {
  width: 100%; height: 42px; padding: 0 13px; border: 1px solid var(--line);
  border-radius: 10px; font-size: 13px; color: var(--ink); outline: none; background: var(--sheet-soft);
}
.field input:focus { border-color: var(--sea); background: var(--sheet); box-shadow: 0 0 0 3px rgba(43, 144, 163, .12); }
.code-wrap { position: relative; }
.code-wrap input { padding-right: 118px; }
.code-btn {
  position: absolute; right: 6px; top: 7px; height: 28px; padding: 0 11px;
  border: 1px solid #cbe6eb; border-radius: 7px; background: var(--sea-soft);
  color: var(--sea-deep); font-size: 11px; cursor: pointer;
}
.code-btn:disabled { color: var(--ink-4); background: var(--sheet-soft); border-color: var(--line); cursor: default; }
.password-wrap { position: relative; }
.password-wrap input { padding-right: 58px; }
.eye-btn {
  position: absolute; right: 6px; top: 7px; height: 28px; padding: 0 8px;
  border: 0; border-radius: 7px; background: transparent; color: var(--ink-3); font-size: 11px; cursor: pointer;
}
.eye-btn:hover { color: var(--sea); }
.error { padding: 8px 10px; border-radius: 9px; background: #fff4f2; border: 1px solid #f2d5d0; color: #b65445; font-size: 12px; line-height: 1.5; }
.form-note { margin: -2px 0 0; padding: 8px 10px; border-radius: 9px; background: #eef8fc; border: 1px solid #cfe6ee; color: var(--sea-deep); font-size: 12px; line-height: 1.5; }
.primary-btn {
  height: 42px; border: 0; border-radius: 10px;
  background: linear-gradient(135deg, #3aa6b8 0%, #2b90a3 100%); color: #fff;
  font-size: 13.5px; font-weight: 600; letter-spacing: .06em; cursor: pointer;
  box-shadow: 0 4px 12px rgba(43, 144, 163, .24);
  transition: transform .16s ease, box-shadow .16s ease;
}
.primary-btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 6px 16px rgba(43, 144, 163, .3); }
.primary-btn:disabled, .ghost-btn:disabled { opacity: .55; cursor: default; }
.full { width: 100%; }
.divider { display: flex; align-items: center; gap: 12px; margin: 20px 0; color: var(--ink-4); font-size: 10.5px; letter-spacing: .1em; }
.divider::before, .divider::after { content: ''; flex: 1; height: 1px; background: var(--line); }
.ghost-btn {
  height: 39px; border: 1px solid var(--line-strong); border-radius: 10px;
  background: var(--sheet-soft); color: var(--ink-2); font-size: 12.5px; cursor: pointer; transition: all .16s ease;
}
.ghost-btn:hover:not(:disabled) { border-color: var(--sea); color: var(--sea-deep); background: var(--sea-soft); }
.hint { margin: 16px 0 0; font-size: 11px; line-height: 1.7; color: var(--ink-4); text-align: center; }
.back-link { display: block; align-self: flex-start; margin: 0 0 16px; padding: 0; border: 0; background: transparent; color: var(--sea-deep); font-size: 12px; cursor: pointer; }
.back-link:hover { text-decoration: underline; }
.agree-row { display: flex; align-items: flex-start; gap: 7px; margin: 12px 0 4px; font-size: 11px; line-height: 1.6; color: var(--ink-3); cursor: pointer; }
.agree-row input { margin-top: 2px; accent-color: var(--sea); }
.legal-link { padding: 0; border: 0; background: transparent; color: var(--sea); font-size: 11px; cursor: pointer; }
.legal-link:hover { text-decoration: underline; }
@media (max-width: 860px) {
  .auth-page { grid-template-columns: 1fr; }
  .auth-intro { display: none; }
}
</style>
