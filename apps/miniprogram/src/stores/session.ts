import { computed, ref } from 'vue';
import { api, isCloudBackend, TOKEN_KEY } from '../api/client';
// #ifdef H5
import { cloudLogout, restoreCloudSession } from '../api/cloudClient';
// #endif

/** 小程序登录态：Token 存本地，和桌面端共用后端 JWT（邮箱注册/登录 + 邮箱验证码）。 */
const token = ref<string>(uni.getStorageSync<string>(TOKEN_KEY) || '');
const account = ref<string>(uni.getStorageSync<string>('vaultflow.account.v1') || '');
const username = ref<string>(uni.getStorageSync<string>('vaultflow.username.v1') || '');
const password = ref('');
const verificationCode = ref('');
const busy = ref(false);
const error = ref('');

const loggedIn = computed(() => Boolean(token.value));

function applySession(result: { token: string; user?: { username?: string; email?: string } }, display: string): void {
  token.value = result.token;
  account.value = display;
  username.value = result.user?.username || display;
  uni.setStorageSync(TOKEN_KEY, result.token);
  uni.setStorageSync('vaultflow.account.v1', display);
  uni.setStorageSync('vaultflow.username.v1', username.value);
  password.value = '';
  verificationCode.value = '';
}

async function sendVerificationCode(): Promise<boolean> {
  const email = account.value.trim();
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    error.value = '请输入有效的邮箱地址';
    return false;
  }
  busy.value = true;
  error.value = '';
  try {
    await api.sendCode(email);
    return true;
  } catch (e) {
    error.value = `验证码发送失败：${e instanceof Error ? e.message : String(e)}`;
    return false;
  } finally {
    busy.value = false;
  }
}

async function login(): Promise<boolean> {
  const email = account.value.trim();
  const code = verificationCode.value.trim();
  if (!email || (!code && !password.value)) {
    error.value = '请输入邮箱与密码，或填写邮箱验证码';
    return false;
  }
  busy.value = true;
  error.value = '';
  try {
    const result = await api.login({
      account: email,
      password: password.value || undefined,
      code: code || undefined,
    });
    applySession(result, email);
    return true;
  } catch (e) {
    error.value = `登录失败：${e instanceof Error ? e.message : String(e)}`;
    return false;
  } finally {
    busy.value = false;
  }
}

async function register(nickname = ''): Promise<boolean> {
  const email = account.value.trim();
  const code = verificationCode.value.trim();
  if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    error.value = '请输入有效的邮箱地址';
    return false;
  }
  if (!code || !/^\d{6}$/.test(code)) {
    error.value = '请输入 6 位邮箱验证码';
    return false;
  }
  if (!isCloudBackend && password.value.length < 6) {
    error.value = '密码至少需要 6 位';
    return false;
  }
  busy.value = true;
  error.value = '';
  try {
    const result = await api.register({
      email,
      password: password.value,
      username: nickname.trim() || undefined,
      code,
    });
    applySession(result, email);
    return true;
  } catch (e) {
    error.value = `注册失败：${e instanceof Error ? e.message : String(e)}`;
    return false;
  } finally {
    busy.value = false;
  }
}

async function logout(): Promise<void> {
  token.value = '';
  uni.removeStorageSync(TOKEN_KEY);
  // #ifdef H5
  if (isCloudBackend) await cloudLogout().catch(() => undefined);
  // #endif
}

/** 云端模式下从 WorkBuddy Auth 恢复登录态；失败则保持未登录。 */
async function restoreSession(): Promise<void> {
  // #ifdef H5
  if (!isCloudBackend) return;
  try {
    const restored = await restoreCloudSession();
    if (restored) applySession({ token: restored.token }, restored.username);
  } catch { /* 未登录时忽略 */ }
  // #endif
}

export function useSessionStore() {
  return {
    token, account, username, password, verificationCode, busy, error, loggedIn,
    login, register, sendVerificationCode, logout, restoreSession, applySession,
  };
}
