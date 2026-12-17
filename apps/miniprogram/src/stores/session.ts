import { computed, ref } from 'vue';
import { api, TOKEN_KEY } from '../api/client';

/** 小程序登录态：Token 存本地，和桌面端共用后端 JWT。 */
const token = ref<string>(uni.getStorageSync<string>(TOKEN_KEY) || '');
const username = ref<string>(uni.getStorageSync<string>('vaultflow.username.v1') || '');
const password = ref('');
const busy = ref(false);
const error = ref('');

const loggedIn = computed(() => Boolean(token.value));

async function login(): Promise<boolean> {
  if (!username.value.trim() || !password.value) {
    error.value = '请输入用户名与密码';
    return false;
  }
  busy.value = true;
  error.value = '';
  try {
    const result = await api.login({ username: username.value.trim(), password: password.value });
    token.value = result.token;
    uni.setStorageSync(TOKEN_KEY, result.token);
    uni.setStorageSync('vaultflow.username.v1', username.value.trim());
    password.value = '';
    return true;
  } catch (e) {
    error.value = `登录失败：${String(e)}`;
    return false;
  } finally {
    busy.value = false;
  }
}

function logout(): void {
  token.value = '';
  uni.removeStorageSync(TOKEN_KEY);
}

export function useSessionStore() {
  return { token, username, password, busy, error, loggedIn, login, logout };
}
