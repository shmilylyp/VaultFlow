<script setup lang="ts">
import { useSessionStore } from '../../stores/session';

const { username, password, busy, error, loggedIn, login, logout } = useSessionStore();

async function handleLogin(): Promise<void> {
  const ok = await login();
  if (ok) {
    uni.showToast({ title: '登录成功', icon: 'success' });
    setTimeout(() => uni.navigateBack(), 600);
  }
}
</script>

<template>
  <view class="page">
    <view class="brand">VaultFlow · 墨流</view>
    <view v-if="loggedIn" class="card">
      <text class="hint">已登录为 {{ username }}</text>
      <button class="ghost" @click="logout">退出登录</button>
    </view>
    <view v-else class="card">
      <input v-model="username" class="field" placeholder="用户名" />
      <input v-model="password" class="field" password placeholder="密码" />
      <view v-if="error" class="error">{{ error }}</view>
      <button class="primary" :disabled="busy" @click="handleLogin">
        {{ busy ? '登录中…' : '登录同步' }}
      </button>
      <text class="tip">使用与桌面端相同的账号，登录后即可浏览同步的笔记。</text>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 40px 24px; min-height: 100vh; box-sizing: border-box; }
.brand { text-align: center; font-size: 18px; font-weight: 700; margin-bottom: 30px; }
.card { padding: 20px; background: #fff; border-radius: 12px; box-shadow: 0 1px 3px rgba(0,0,0,.05); }
.field { height: 44px; padding: 0 12px; margin-bottom: 14px; background: var(--vf-bg); border-radius: 8px; font-size: 14px; }
.error { color: #dc2626; font-size: 12px; margin-bottom: 10px; }
.primary { background: var(--vf-primary); color: #fff; border-radius: 8px; font-size: 14px; }
.ghost { margin-top: 12px; background: transparent; color: var(--vf-muted); font-size: 14px; }
.hint { display: block; margin-bottom: 12px; font-size: 14px; }
.tip { display: block; margin-top: 14px; font-size: 12px; color: var(--vf-muted); line-height: 1.6; }
</style>
