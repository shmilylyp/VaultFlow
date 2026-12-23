<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue';
import { useSyncStore } from '../stores/sync';

const {
  account, password, verificationCode, currentUser, loggedIn, message,
  login, register, sendVerificationCode, enterLocalMode,
} = useSyncStore();

const mode = ref<'login' | 'register'>('login');
const nickname = ref('');
const confirmPassword = ref('');
const showPassword = ref(false);
const busy = ref(false);
const sendingCode = ref(false);
const countdown = ref(0);
let timer: ReturnType<typeof setInterval> | null = null;
const localError = ref('');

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
    if (!code) {
      localError.value = '请输入邮箱验证码';
      return;
    }
    if (!/^\d{6}$/.test(code)) {
      localError.value = '验证码为 6 位数字';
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
      <div class="intro-foot">v1.0.0 · 本地优先 · 数据归你所有</div>
    </section>

    <section class="auth-form-wrap">
      <div class="auth-card">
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
            <label class="field">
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
                <button type="button" class="code-btn" :disabled="busy || sendingCode || countdown > 0" @click="requestCode">
                  {{ sendingCode ? '发送中…' : countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
                </button>
              </div>
            </label>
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
  background: #f8fafc;
}
.auth-intro {
  display: flex;
  flex-direction: column;
  padding: 56px 64px;
  color: #f8fafc;
  background: linear-gradient(155deg, #0f172a 0%, #172554 55%, #1e3a8a 100%);
}
.intro-brand { display: flex; align-items: center; gap: 14px; }
.logo {
  display: grid; place-items: center; width: 40px; height: 40px;
  border-radius: 11px; background: #38bdf8; color: #0f172a; font-size: 22px; font-weight: 700;
}
.name { font-size: 20px; font-weight: 700; letter-spacing: .02em; }
.subtitle { margin-top: 2px; font-size: 12px; color: #94a3b8; }
.auth-intro h1 { margin: 74px 0 18px; font-size: 38px; line-height: 1.32; font-weight: 700; }
.intro-desc { max-width: 420px; margin: 0; font-size: 14px; line-height: 1.8; color: #cbd5e1; }
.features { list-style: none; margin: 48px 0 0; padding: 0; display: grid; gap: 16px; }
.features li { display: flex; align-items: center; gap: 12px; font-size: 13px; color: #e2e8f0; }
.features span { font-size: 11px; color: #38bdf8; font-weight: 700; }
.intro-foot { margin-top: auto; font-size: 11px; color: #64748b; }
.auth-form-wrap { display: grid; place-items: center; padding: 32px; }
.auth-card { width: 100%; max-width: 390px; padding: 32px; background: #fff; border: 1px solid #e5e7eb; border-radius: 14px; box-shadow: 0 8px 30px rgba(15,23,42,.05); }
.tabs { display: flex; gap: 20px; border-bottom: 1px solid #e5e7eb; margin-bottom: 24px; }
.tabs button {
  padding: 0 2px 10px; border: 0; border-bottom: 2px solid transparent; background: transparent;
  color: #6b7280; font-size: 14px; cursor: pointer;
}
.tabs button.active { color: #2563eb; border-bottom-color: #2563eb; font-weight: 600; }
.card-title { font-size: 22px; font-weight: 700; color: #111827; }
.card-desc { margin: 8px 0 24px; font-size: 13px; color: #6b7280; line-height: 1.6; }
.form { display: grid; gap: 16px; }
.field { display: grid; gap: 6px; }
.field > span { font-size: 12px; font-weight: 600; color: #374151; }
.field em { font-style: normal; font-weight: 400; color: #9ca3af; }
.field input {
  width: 100%; height: 40px; padding: 0 12px; border: 1px solid #d1d5db; border-radius: 8px;
  font-size: 13px; color: #111827; outline: none; background: #fff;
}
.field input:focus { border-color: #2563eb; box-shadow: 0 0 0 3px #dbeafe; }
.code-wrap { position: relative; }
.code-wrap input { padding-right: 118px; }
.code-btn {
  position: absolute; right: 6px; top: 6px; height: 28px; padding: 0 10px;
  border: 0; border-radius: 5px; background: #eff6ff; color: #2563eb; font-size: 11px; cursor: pointer;
}
.code-btn:disabled { color: #9ca3af; background: #f3f4f6; cursor: default; }
.password-wrap { position: relative; }
.password-wrap input { padding-right: 58px; }
.eye-btn {
  position: absolute; right: 6px; top: 6px; height: 28px; padding: 0 8px;
  border: 0; border-radius: 5px; background: transparent; color: #6b7280; font-size: 11px; cursor: pointer;
}
.error { padding: 8px 10px; border-radius: 6px; background: #fef2f2; color: #b91c1c; font-size: 12px; line-height: 1.5; }
.primary-btn {
  height: 40px; border: 0; border-radius: 8px; background: #2563eb; color: #fff;
  font-size: 14px; font-weight: 600; cursor: pointer;
}
.primary-btn:hover { background: #1d4ed8; }
.primary-btn:disabled, .ghost-btn:disabled { opacity: .6; cursor: default; }
.full { width: 100%; }
.divider { display: flex; align-items: center; gap: 12px; margin: 20px 0; color: #9ca3af; font-size: 11px; }
.divider::before, .divider::after { content: ''; flex: 1; height: 1px; background: #e5e7eb; }
.ghost-btn {
  height: 38px; border: 1px solid #d1d5db; border-radius: 8px; background: #fff;
  color: #374151; font-size: 13px; cursor: pointer;
}
.ghost-btn:hover { background: #f9fafb; }
.hint { margin: 16px 0 0; font-size: 11px; line-height: 1.6; color: #9ca3af; }
@media (max-width: 860px) {
  .auth-page { grid-template-columns: 1fr; }
  .auth-intro { display: none; }
}
</style>
