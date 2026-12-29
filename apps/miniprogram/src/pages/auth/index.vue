<script setup lang="ts">
import { onUnmounted, ref } from 'vue';
import { useSessionStore } from '../../stores/session';
import { isCloudBackend, requiresExplicitServer, configuredServer, configureMobileServer } from '../../api/client';

const {
  account, username, password, verificationCode, busy, error, loggedIn,
  login, register, sendVerificationCode, logout,
} = useSessionStore();
const mode = ref<'login' | 'register'>('login');
const showServerSetup = ref(requiresExplicitServer && !configuredServer);
const serverUrl = ref(configuredServer);
const connecting = ref(false);
const serverError = ref('');
async function connectServer(): Promise<void> {
  connecting.value = true;
  serverError.value = '';
  try {
    await configureMobileServer(serverUrl.value);
  } catch (error) {
    serverError.value = error instanceof Error ? error.message : '连接失败';
  } finally {
    connecting.value = false;
  }
}
const nickname = ref('');
const confirmPassword = ref('');
const showPassword = ref(false);
const countdown = ref(0);
let timer: ReturnType<typeof setInterval> | null = null;
const localError = ref('');
const agreed = ref(false);
const legalDoc = ref<'privacy' | 'terms' | null>(null);
const legalText = {
  privacy: 'VaultFlow 隐私政策（摘要）：本地笔记仅保存在你的设备；云端账号仅存储提供同步与 AI 所必需的笔记、附件、同步配置（凭据加密）、用量与订单数据。不出售数据、不做广告画像。AI 输入/输出与公开内容经内容安全审核。可在桌面端「设置 → 账号与隐私」随时注销账号并彻底删除全部云端数据与同步源绑定。完整政策见 VaultFlow 官网 /legal/privacy。',
  terms: 'VaultFlow 用户服务协议（摘要）：你需对账号内容负责，不得传播违法违规内容；免费版与 Pro 版权益按订单生效，自定义 AI 账号费用由第三方服务商收取；你对自己的笔记保留全部权利。违规账号可被封禁，可随时注销终止服务。完整条款见 VaultFlow 官网 /legal/terms。',
};

onUnmounted(() => { if (timer) clearInterval(timer); });

function goHome(): void {
  const loc = (globalThis as unknown as { location?: { href: string } }).location;
  if (loc) loc.href = import.meta.env.BASE_URL.replace(/[^/]+\/$/, '') || '/';
}

function enterWorkspace(): void {
  if (getCurrentPages().length > 1) uni.navigateBack();
  else uni.reLaunch({ url: '/pages/notes/index' });
}

function switchMode(next: 'login' | 'register'): void {
  mode.value = next;
  localError.value = '';
  error.value = '';
  confirmPassword.value = '';
}

async function handleSubmit(): Promise<void> {
  localError.value = '';
  error.value = '';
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
    <view class="intro">
      <view class="intro-inner">
        <view class="intro-brand">
          <view class="intro-logo">墨</view>
          <view class="intro-brand-text">
            <view class="intro-name">VaultFlow · 墨流</view>
            <view class="intro-tagline">Sea &amp; Sky 笔记工作台</view>
          </view>
        </view>
        <view class="intro-hero">
          <view class="intro-eyebrow">CLOUD ACCOUNT</view>
          <view class="intro-title">一个账号，<text class="intro-accent">笔记随处可用</text></view>
          <view class="intro-desc">登录墨流云端账号，在电脑、手机与网页之间同步笔记；写作仍可离线进行，数据始终由你掌握。</view>
        </view>
        <view class="intro-points">
          <view class="point">
            <view class="point-num">01</view>
            <view class="point-text">
              <view class="point-title">邮箱验证码登录</view>
              <view class="point-sub">无需记密码，验证即可进入</view>
            </view>
          </view>
          <view class="point">
            <view class="point-num">02</view>
            <view class="point-text">
              <view class="point-title">多端同步</view>
              <view class="point-sub">电脑与手机共用同一账号</view>
            </view>
          </view>
          <view class="point">
            <view class="point-num">03</view>
            <view class="point-text">
              <view class="point-title">本地优先体验</view>
              <view class="point-sub">不登录也能写，笔记仍在本机</view>
            </view>
          </view>
        </view>
      </view>
      <view class="intro-foot" @click="goHome">← 返回官网了解 VaultFlow</view>
    </view>

    <view class="main">
      <view class="brand">
        <view class="brand-mark">墨</view>
        <view class="brand-name">VaultFlow · 墨流</view>
        <view class="brand-sub">登录云端账号，多端同步你的笔记</view>
      </view>

      <view v-if="showServerSetup" class="card">
        <view class="title">连接墨流服务端</view>
        <view class="desc">移动端需要可访问的墨流 HTTPS 服务端。仅连接你信任的服务地址。</view>
        <view class="field">
          <text class="field-label">服务端地址</text>
          <input id="mobile-server-url" v-model="serverUrl" class="control" placeholder="https://你的服务域名" />
        </view>
        <view v-if="serverError" class="error">{{ serverError }}</view>
        <button class="primary" :disabled="connecting" @click="connectServer">{{ connecting ? '验证中…' : '验证并连接' }}</button>
        <button v-if="configuredServer" class="ghost" @click="showServerSetup = false">返回登录</button>
      </view>

      <view v-else-if="loggedIn" class="card">
        <view class="title">已登录</view>
        <view class="desc">当前账号：{{ username }}</view>
        <button class="primary" @click="enterWorkspace">进入云端笔记</button>
        <button class="ghost" @click="logout">退出登录，切换账号</button>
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

        <view class="field">
          <text class="field-label">邮箱地址</text>
          <input id="mobile-account" v-model="account" class="control" type="email" placeholder="you@example.com" />
        </view>
        <view class="field">
          <text class="field-label">邮箱验证码</text>
          <view class="code-row">
            <input
              v-model="verificationCode"
              class="control code-field"
              type="number"
              maxlength="6"
              placeholder="6 位数字验证码"
            />
            <button class="code-btn" :disabled="busy || countdown > 0" @click="requestCode">
              {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
            </button>
          </view>
        </view>
        <view v-if="mode === 'register'" class="field">
          <text class="field-label">昵称 <text class="label-hint">（可选）</text></text>
          <input v-model="nickname" class="control" placeholder="怎么称呼你" />
        </view>
        <view v-if="!isCloudBackend || mode === 'login'" class="field">
          <text class="field-label">
            密码
            <text v-if="mode === 'login'" class="label-hint">（使用验证码登录时可留空）</text>
          </text>
          <view class="password-row">
            <input
              id="mobile-password"
              v-model="password"
              class="control password-field"
              :password="!showPassword"
              :placeholder="mode === 'register' ? '至少 6 位' : '输入密码或使用邮箱验证码'"
            />
            <text class="eye" @click="showPassword = !showPassword">{{ showPassword ? '隐藏' : '显示' }}</text>
          </view>
        </view>
        <view v-if="mode === 'register' && !isCloudBackend" class="field">
          <text class="field-label">确认密码</text>
          <input
            v-model="confirmPassword"
            class="control"
            :password="!showPassword"
            placeholder="再次输入密码"
          />
        </view>

        <view v-if="localError || error" class="error">{{ localError || error }}</view>

        <view id="mobile-accept-terms" class="agree-row" @click="agreed = !agreed">
          <view :class="['agree-box', { checked: agreed }]">{{ agreed ? '✓' : '' }}</view>
          <text class="agree-text">我已阅读并同意</text>
          <text class="legal-link" @click.stop="legalDoc = 'terms'">《用户服务协议》</text>
          <text class="agree-text">与</text>
          <text class="legal-link" @click.stop="legalDoc = 'privacy'">《隐私政策》</text>
        </view>

        <button class="primary" :disabled="busy" @click="handleSubmit">
          {{ busy ? '提交中…' : mode === 'login' ? '登录并同步' : '注册并开始使用' }}
        </button>
        <text class="tip">{{ requiresExplicitServer ? '当前移动端连接你选择的墨流服务端，笔记由该服务端保存。' : '注册后即可在桌面端与小程序共用同一账号；笔记默认仍保存在本地。' }}</text>
      </view>

      <button v-if="requiresExplicitServer && !showServerSetup" class="ghost" @click="showServerSetup = true">更换服务端</button>
    </view>

    <view v-if="legalDoc" class="legal-mask" @click="legalDoc = null">
      <view class="legal-card" @click.stop>
        <view class="legal-title">{{ legalDoc === 'privacy' ? '隐私政策' : '用户服务协议' }}</view>
        <scroll-view scroll-y class="legal-body"><text>{{ legalText[legalDoc] }}</text></scroll-view>
        <button class="primary" @click="legalDoc = null">我已阅读</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page {
  min-height: 100vh; box-sizing: border-box; padding: 30px 18px 42px;
  display: flex; flex-direction: column; align-items: center;
  background: linear-gradient(180deg, #d9eefb 0%, #eaf5fc 34%, #f7fbfd 100%);
}
/* 宽屏品牌介绍栏：仅桌面浏览器显示，手机端隐藏 */
.intro { display: none; }
.main { width: 100%; max-width: 440px; }
.brand { text-align: center; margin-bottom: 22px; }
.brand-mark {
  display: inline-flex; align-items: center; justify-content: center;
  width: 42px; height: 42px; margin-bottom: 12px; border-radius: 12px;
  background: linear-gradient(135deg, #5bbad4, #2b90a3); color: #fff;
  font-size: 20px; font-weight: 700; box-shadow: 0 6px 16px rgba(43, 144, 163, .26);
}
.brand-name { font-size: 20px; font-weight: 700; color: var(--vf-primary-deep); letter-spacing: .04em; }
.brand-sub { margin-top: 6px; font-size: 12px; color: var(--vf-muted); }
.card {
  padding: 26px 24px 24px; background: var(--vf-sheet); border: 1px solid var(--vf-line);
  border-radius: 16px; box-shadow: 0 10px 30px rgba(43, 144, 163, .10), 0 2px 6px rgba(30, 58, 70, .03);
}
.tabs { display: flex; gap: 28px; border-bottom: 1px solid var(--vf-line-soft); margin-bottom: 22px; font-size: 14px; color: var(--vf-muted); }
.tabs text { padding-bottom: 10px; }
.tabs .active { color: var(--vf-primary-deep); font-weight: 700; border-bottom: 2px solid var(--vf-primary); }
.title { font-size: 22px; font-weight: 700; color: var(--vf-text); }
.desc { margin: 7px 0 22px; font-size: 12px; color: var(--vf-muted); line-height: 1.7; }
.field { margin-bottom: 16px; }
.field-label { display: block; margin-bottom: 7px; font-size: 12px; font-weight: 600; color: var(--vf-text); }
.label-hint { font-weight: 400; color: var(--vf-muted); }
.control {
  width: 100%; height: 44px; padding: 0 13px; box-sizing: border-box;
  background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px;
  font-size: 14px; color: var(--vf-text);
}
.code-row, .password-row { position: relative; }
.code-field { padding-right: 120px; }
.code-btn {
  position: absolute; right: 5px; top: 5px; height: 34px; margin: 0; padding: 0 11px;
  border: 1px solid #cbe6eb; border-radius: 7px; background: var(--vf-sea-soft);
  color: var(--vf-primary-deep); font-size: 12px; line-height: 32px;
}
.code-btn[disabled] { color: var(--vf-muted); background: var(--vf-soft); border-color: var(--vf-line); }
.password-field { padding-right: 64px; }
.eye { position: absolute; right: 12px; top: 13px; font-size: 12px; color: var(--vf-primary); z-index: 2; }
.error { color: var(--vf-danger); background: var(--vf-danger-soft); padding: 9px 11px; border-radius: 9px; font-size: 12px; line-height: 1.5; margin-bottom: 12px; }
.primary {
  height: 46px; line-height: 46px; margin-top: 4px;
  background: var(--vf-primary-grad); color: #fff; border-radius: 10px;
  font-size: 14px; font-weight: 600; letter-spacing: .04em;
  box-shadow: 0 5px 14px rgba(43, 144, 163, .24);
}
.ghost { margin-top: 12px; background: transparent; color: var(--vf-muted); font-size: 14px; }
.tip { display: block; margin-top: 15px; font-size: 11.5px; color: var(--vf-muted); line-height: 1.7; text-align: center; }
.agree-row { display: flex; flex-wrap: wrap; align-items: center; gap: 2px; margin: 4px 0 16px; font-size: 12px; }
.agree-box {
  width: 16px; height: 16px; margin-right: 5px; border: 1px solid #b6d2da; border-radius: 4px;
  background: #fff; color: #fff; line-height: 15px; text-align: center; font-size: 11px;
}
.agree-box.checked { border-color: var(--vf-primary); background: var(--vf-primary); }
.agree-text { color: var(--vf-muted); }
.legal-link { color: var(--vf-primary-deep); }
.legal-mask {
  position: fixed; top: 0; right: 0; bottom: 0; left: 0; z-index: 999;
  background: rgba(20, 45, 58, .42); display: flex; align-items: center; justify-content: center; padding: 24px;
}
.legal-card { width: 100%; max-width: 520px; padding: 22px; background: var(--vf-sheet); border-radius: 14px; box-shadow: var(--vf-shadow-lg); }
.legal-title { font-size: 16px; font-weight: 700; color: var(--vf-primary-deep); margin-bottom: 10px; }
.legal-body { max-height: 50vh; font-size: 12px; line-height: 1.8; color: var(--vf-text); }

@media (min-width: 900px) {
  .page { flex-direction: row; align-items: stretch; min-height: calc(100vh - 44px); padding: 0; }
  .intro {
    position: relative; display: flex; flex: 1 1 52%; flex-direction: column; justify-content: space-between;
    padding: 56px 68px 56px; overflow: hidden;
    background:
      radial-gradient(circle at 84% 14%, rgba(255, 255, 255, .32) 0 180px, transparent 181px),
      radial-gradient(circle at 10% 88%, rgba(255, 255, 255, .22) 0 120px, transparent 121px),
      linear-gradient(168deg, #cbe9f9 0%, #9ed5ea 40%, #72c0cd 76%, #63b59c 100%);
  }
  .intro-inner { position: relative; z-index: 1; max-width: 500px; }
  .intro-brand { display: flex; align-items: center; gap: 13px; }
  .intro-logo {
    display: flex; align-items: center; justify-content: center; width: 42px; height: 42px;
    border-radius: 12px; background: rgba(255, 255, 255, .85); color: var(--vf-primary-deep);
    font-size: 21px; font-weight: 700; box-shadow: 0 5px 14px rgba(28, 111, 130, .14);
  }
  .intro-name { font-size: 19px; font-weight: 700; color: #144658; letter-spacing: .05em; }
  .intro-tagline { margin-top: 2px; font-size: 11px; color: #3c7385; letter-spacing: .06em; }
  .intro-hero { margin-top: 74px; }
  .intro-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .2em; color: #2f7e8f; }
  .intro-title { margin-top: 14px; font-size: 38px; font-weight: 700; line-height: 1.4; color: #144658; }
  .intro-accent { color: #0e6276; }
  .intro-desc { max-width: 430px; margin-top: 18px; font-size: 14px; line-height: 1.9; color: #2f697c; }
  .intro-points { margin-top: 46px; }
  .point { display: flex; align-items: center; gap: 14px; padding: 14px 0; border-bottom: 1px solid rgba(255, 255, 255, .55); }
  .point-num { width: 26px; font-size: 12px; font-weight: 700; color: #2b8a9c; }
  .point-title { font-size: 14px; font-weight: 600; color: #1b5567; }
  .point-sub { margin-top: 3px; font-size: 12px; color: #3c7385; }
  .intro-foot { position: relative; z-index: 1; font-size: 12px; color: #2d7685; cursor: pointer; }
  .intro-foot:hover { text-decoration: underline; }
  .main {
    flex: 0 0 48%; max-width: 560px; padding: 40px 32px; box-sizing: border-box;
    display: flex; flex-direction: column; align-items: center; justify-content: center;
    background: #f7fbfd;
  }
  .brand { display: none; }
  .main .card { max-width: 420px; }
}
</style>
