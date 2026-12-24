<script setup lang="ts">
import { onUnmounted, ref } from 'vue';
import { useSessionStore } from '../../stores/session';
import { isCloudBackend } from '../../api/client';

const {
  account, username, password, verificationCode, busy, error, loggedIn,
  login, register, sendVerificationCode, logout,
} = useSessionStore();
const mode = ref<'login' | 'register'>('login');
const nickname = ref('');
const confirmPassword = ref('');
const showPassword = ref(false);
const countdown = ref(0);
let timer: ReturnType<typeof setInterval> | null = null;
const localError = ref('');

onUnmounted(() => { if (timer) clearInterval(timer); });

function switchMode(next: 'login' | 'register'): void {
  mode.value = next;
  localError.value = '';
  error.value = '';
  confirmPassword.value = '';
}

async function handleSubmit(): Promise<void> {
  localError.value = '';
  error.value = '';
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
    if (!code || !/^\d{6}$/.test(code)) {
      localError.value = '请输入 6 位邮箱验证码';
      return;
    }
    if (!isCloudBackend) {
      if (password.value.length < 6) {
        localError.value = '密码至少需要 6 位';
        return;
      }
      if (password.value !== confirmPassword.value) {
        localError.value = '两次输入的密码不一致';
        return;
      }
    }
  } else if (!code && !password.value) {
    localError.value = '请输入密码或邮箱验证码';
    return;
  }

  const ok = mode.value === 'login' ? await login() : await register(nickname.value);
  if (ok) {
    uni.showToast({ title: mode.value === 'login' ? '登录成功' : '注册成功', icon: 'success' });
    setTimeout(() => {
      if (getCurrentPages().length > 1) uni.navigateBack();
      else uni.reLaunch({ url: '/pages/notes/index' });
    }, 600);
  }
}

async function requestCode(): Promise<void> {
  localError.value = '';
  error.value = '';
  if (await sendVerificationCode()) {
    countdown.value = 60;
    if (timer) clearInterval(timer);
    timer = setInterval(() => {
      countdown.value -= 1;
      if (countdown.value <= 0 && timer) { clearInterval(timer); timer = null; }
    }, 1000);
  }
}
</script>

<template>
  <view class="page">
    <view class="brand">
      <view class="brand-name">VaultFlow · 墨流</view>
      <view class="brand-sub">本地优先的 AI 知识与发布工作台</view>
    </view>

    <view v-if="loggedIn" class="card">
      <text class="hint">已登录为 {{ username }}</text>
      <button class="ghost" @click="logout">退出登录</button>
    </view>

    <view v-else class="card">
      <view class="tabs">
        <text :class="{ active: mode === 'login' }" @click="switchMode('login')">邮箱登录</text>
        <text :class="{ active: mode === 'register' }" @click="switchMode('register')">邮箱注册</text>
      </view>
      <view class="title">{{ mode === 'login' ? '欢迎回来' : '创建账号' }}</view>
      <view class="desc">
        {{ mode === 'login' ? '使用注册邮箱登录，继续同步你的笔记。' : '用邮箱注册，多端同步与 AI 能力即刻可用。' }}
      </view>

      <input v-model="account" class="field" type="email" placeholder="邮箱地址" />
      <view class="code-row">
        <input
          v-model="verificationCode"
          class="field code-field"
          type="number"
          maxlength="6"
          placeholder="6 位邮箱验证码"
        />
        <button class="code-btn" :disabled="busy || countdown > 0" @click="requestCode">
          {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
        </button>
      </view>
      <input v-if="mode === 'register'" v-model="nickname" class="field" placeholder="昵称（可选）" />
      <view v-if="!isCloudBackend || mode === 'login'" class="password-row">
        <input
          v-model="password"
          class="field password-field"
          :password="!showPassword"
          :placeholder="mode === 'register' ? '密码（至少 6 位）' : '密码（填验证码时可留空）'"
        />
        <text class="eye" @click="showPassword = !showPassword">{{ showPassword ? '隐藏' : '显示' }}</text>
      </view>
      <input
        v-if="mode === 'register' && !isCloudBackend"
        v-model="confirmPassword"
        class="field"
        :password="!showPassword"
        placeholder="确认密码"
      />

      <view v-if="localError || error" class="error">{{ localError || error }}</view>

      <button class="primary" :disabled="busy" @click="handleSubmit">
        {{ busy ? '提交中…' : mode === 'login' ? '登录同步' : '注册并开始使用' }}
      </button>
      <text class="tip">注册后即可在桌面端与小程序共用同一账号；笔记默认仍保存在本地。</text>
    </view>
  </view>
</template>

<style scoped>
.page {
  padding: 48px 24px; min-height: 100vh; box-sizing: border-box;
  background: linear-gradient(180deg, #d6edfa 0%, #e6f4fc 30%, #f1f9fd 62%, #f7fbfd 100%);
}
.brand { text-align: center; margin-bottom: 28px; }
.brand-name { font-size: 20px; font-weight: 700; color: var(--vf-primary-deep); letter-spacing: .04em; }
.brand-sub { margin-top: 6px; font-size: 12px; color: var(--vf-muted); }
.card {
  padding: 22px; background: var(--vf-sheet); border: 1px solid var(--vf-line);
  border-top: 3px solid var(--vf-sky); border-radius: 14px; box-shadow: var(--vf-shadow-lg);
}
.tabs { display: flex; gap: 24px; margin-bottom: 20px; font-size: 15px; color: var(--vf-muted); }
.tabs .active { color: var(--vf-primary-deep); font-weight: 600; border-bottom: 2px solid var(--vf-primary); padding-bottom: 6px; }
.title { font-size: 18px; font-weight: 700; color: var(--vf-text); }
.desc { margin: 6px 0 18px; font-size: 12px; color: var(--vf-muted); }
.field { height: 44px; padding: 0 12px; margin-bottom: 14px; background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; }
.code-row { position: relative; }
.code-field { padding-right: 112px; }
.code-btn {
  position: absolute; right: 1px; top: 0; height: 44px; margin: 0; padding: 0 12px;
  border: 0; border-radius: 10px; background: var(--vf-sea-soft); color: var(--vf-primary-deep); font-size: 12px; line-height: 44px;
}
.code-btn[disabled] { color: var(--vf-muted); background: var(--vf-soft); }
.password-row { position: relative; }
.password-field { padding-right: 64px; }
.eye { position: absolute; right: 12px; top: 12px; font-size: 12px; color: var(--vf-primary); z-index: 2; }
.error { color: var(--vf-danger); background: var(--vf-danger-soft); padding: 8px 10px; border-radius: 8px; font-size: 12px; margin-bottom: 10px; }
.primary { background: var(--vf-primary-grad); color: #fff; border-radius: 10px; font-size: 14px; box-shadow: 0 3px 10px rgba(43, 144, 163, .22); }
.ghost { margin-top: 12px; background: transparent; color: var(--vf-muted); font-size: 14px; }
.hint { display: block; margin-bottom: 12px; font-size: 14px; color: var(--vf-text); }
.tip { display: block; margin-top: 14px; font-size: 12px; color: var(--vf-muted); line-height: 1.6; }
</style>
