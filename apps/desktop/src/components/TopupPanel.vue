<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { ApiClient, ApiError } from '@vaultflow/api-sdk';
import type { AiQuotaView, TopupOrderView, TopupPack } from '@vaultflow/shared-types';
import { getApiBaseUrl } from '../apiBase';

const emit = defineEmits<{ notify: [message: string]; changed: [] }>();

const api = new ApiClient({
  baseUrl: () => getApiBaseUrl(),
  getToken: () => localStorage.getItem('workbench.token.v1'),
});

const quota = ref<AiQuotaView | null>(null);
const packs = ref<TopupPack[]>([]);
const orders = ref<TopupOrderView[]>([]);
const busy = ref(false);
const error = ref('');

async function load(): Promise<void> {
  try {
    const [q, p, o] = await Promise.all([api.aiQuota(), api.topupPacks(), api.topupOrders()]);
    quota.value = q;
    packs.value = p;
    orders.value = o;
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  }
}

async function buy(pack: TopupPack): Promise<void> {
  busy.value = true;
  error.value = '';
  try {
    const order = await api.createTopupOrder('MOCK', pack.code);
    if (order.payUrl) {
      await api.mockPayOrder(order.id);
      emit('notify', `已通过本地模拟支付完成「${pack.name}」，额度已自动到账`);
    } else {
      emit('notify', `订单 ${order.id} 已创建，请前往商户收银台支付`);
    }
    await load();
    emit('changed');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

async function switchByok(): Promise<void> {
  busy.value = true;
  try {
    await api.setBillingMode('BYOK');
    emit('notify', '已切换为 BYOK 轨道；请在「AI 模型与密钥」填写自己的 Key，调用不再扣官方额度');
    await load();
    emit('changed');
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="tp-wrap">
    <div class="pane-head">
      <div>
        <h3>AI 额度与加油包</h3>
        <p>按日 / 月统计 LLM Token、OCR 页数与 ASR 时长；额度用尽可购买加油包或一键切回 BYOK。</p>
      </div>
      <span class="pane-badge">METERING</span>
    </div>
    <div v-if="quota" class="tp-kpis">
      <div><span>今日 Token</span><strong>{{ quota.dailyTokens }} / {{ quota.dailyTokenLimit }}</strong></div>
      <div><span>本月 Token</span><strong>{{ quota.monthlyTokens }} / {{ quota.monthlyTokenLimit }}</strong></div>
      <div><span>今日 OCR / ASR</span><strong>{{ quota.ocrPages }} 页 · {{ quota.asrSeconds }} 秒</strong></div>
      <div><span>加油包余额</span><strong>{{ quota.packQuotaRemaining }} / {{ quota.packQuotaTotal }}</strong></div>
    </div>
    <div class="s-actions">
      <button class="s-secondary" :disabled="busy" @click="switchByok">一键切换 BYOK Key</button>
      <button class="s-fade" :disabled="busy" @click="load">刷新</button>
    </div>
    <div class="pane-divider"><span>加油包与订阅</span></div>
    <div class="tp-packs">
      <div v-for="p in packs" :key="p.code" class="tp-pack">
        <div><strong>{{ p.name }}</strong><span>¥{{ (p.amountCents / 100).toFixed(0) }}</span></div>
        <p>{{ p.description }}</p>
        <button class="s-primary" :disabled="busy" @click="buy(p)">下单并支付</button>
      </div>
    </div>
    <div class="pane-divider"><span>订单记录</span></div>
    <table class="s-table">
      <thead><tr><th>套餐</th><th>金额</th><th>渠道</th><th>状态</th><th>时间</th></tr></thead>
      <tbody>
        <tr v-for="o in orders" :key="o.id">
          <td>{{ o.packName }}</td>
          <td>¥{{ (o.amountCents / 100).toFixed(0) }}</td>
          <td>{{ o.provider }}</td>
          <td>{{ o.status }}</td>
          <td>{{ o.createdAt }}</td>
        </tr>
        <tr v-if="!orders.length"><td colspan="5" class="s-empty">暂无订单</td></tr>
      </tbody>
    </table>
    <p v-if="error" class="s-status err">{{ error }}</p>
  </div>
</template>

<style scoped>
.tp-kpis { display: grid; grid-template-columns: repeat(2, 1fr); gap: 9px; margin-bottom: 12px; }
.tp-kpis > div { padding: 10px 12px; background: var(--sky-1); border: 1px solid var(--line); border-radius: 10px; display: flex; flex-direction: column; gap: 4px; }
.tp-kpis span { font-size: 10.5px; color: var(--ink-3); }
.tp-kpis strong { font-family: var(--font-mono); font-size: 13px; color: var(--sea-deep); }
.tp-packs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 9px; }
.tp-pack { padding: 11px 12px; background: var(--sheet); border: 1px solid var(--line); border-radius: 10px; display: flex; flex-direction: column; gap: 7px; }
.tp-pack > div { display: flex; justify-content: space-between; align-items: baseline; }
.tp-pack strong { font-size: 12px; color: var(--ink); }
.tp-pack > div span { font-family: var(--font-mono); font-size: 14px; color: var(--sea-deep); font-weight: 700; }
.tp-pack p { margin: 0; flex: 1; font-size: 10.5px; line-height: 1.5; color: var(--ink-3); }
.tp-pack button { height: 30px; }
</style>
