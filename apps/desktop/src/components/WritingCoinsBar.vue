<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import coinSound from '../assets/coin-drop.wav';
import { useWritingCoins } from '../stores/writingCoins';

const emit = defineEmits<{ settings: [] }>();
const { settings, total, progress, milestone } = useWritingCoins();
const audio = ref<HTMLAudioElement | null>(null);
const celebrating = ref(false);
const celebrationId = ref(0);
const encouragement = ref('');
let timer: ReturnType<typeof setTimeout> | undefined;
const messages = ['每个字都值得记录。', '又完成了一段有价值的记录。', '坚持写下去，想法会越来越清晰。', '写过的文字正在慢慢积累。'];
const remaining = computed(() => settings.value.threshold - progress.value);

watch(milestone, (value) => {
  if (!value || !settings.value.visible) return;
  celebrationId.value = value.serial;
  encouragement.value = messages[(value.serial - 1) % messages.length];
  celebrating.value = true;
  if (timer !== undefined) clearTimeout(timer);
  timer = setTimeout(() => { celebrating.value = false; }, 2400);
  if (settings.value.sound && audio.value) {
    audio.value.currentTime = 0;
    void audio.value.play().catch(() => {});
  }
});

onBeforeUnmount(() => {
  if (timer !== undefined) clearTimeout(timer);
});
</script>

<template>
  <div v-if="settings.visible" class="writing-coins" data-testid="writing-coins">
    <audio ref="audio" :src="coinSound" preload="auto" />
    <div class="coin-total" title="本机写作金币，删除已累计的字数会扣减">
      <span class="coin-symbol" aria-hidden="true">✦</span>
      <strong data-testid="coin-balance">{{ total.toLocaleString('zh-CN') }}</strong>
      <span>金币</span>
    </div>
    <div class="coin-progress">
      <progress :value="progress" :max="settings.threshold" aria-label="下一次金币里程碑" />
      <span data-testid="coin-remaining">再写 {{ remaining }} 字</span>
    </div>
    <span v-if="celebrating" class="coin-encouragement" role="status">{{ encouragement }}</span>
    <span v-if="celebrating" :key="celebrationId" class="coin-shower" aria-hidden="true">
      <i v-for="i in 7" :key="i" :style="{ '--i': i }">✦</i>
    </span>
    <button class="coin-settings" title="设置写作反馈" @click="emit('settings')">写作反馈</button>
  </div>
</template>

<style scoped>
.writing-coins { position: relative; display: flex; align-items: center; flex-wrap: wrap; gap: 8px 14px; padding: 7px 17px; background: var(--sheet); border-top: 1px solid color-mix(in srgb, #a88746 22%, transparent); color: #94743b; font-size: 12px; }
.coin-total, .coin-progress { display: inline-flex; align-items: center; gap: 6px; white-space: nowrap; }
.coin-total strong { font-size: 14px; font-variant-numeric: tabular-nums; }
.coin-symbol, .coin-shower i { display: inline-grid; place-items: center; border-radius: 50%; background: #f5d270; border: 1px solid #b98931; color: #89591c; }
.coin-symbol { width: 18px; height: 18px; }
.coin-progress progress { width: 76px; height: 5px; accent-color: #c39746; }
.coin-encouragement { color: #94743b; }
.coin-settings { margin-left: auto; background: none; border: 0; color: inherit; font: inherit; cursor: pointer; padding: 2px 0; }
.coin-shower { position: absolute; left: 30px; top: 0; pointer-events: none; z-index: 1; }
.coin-shower i { position: absolute; width: 17px; height: 17px; font-style: normal; opacity: 0; animation: coin-fall .85s ease-out both; animation-delay: calc(var(--i) * 35ms); --x: calc((var(--i) - 4) * 18px); }
@keyframes coin-fall { 0% { transform: translate(0,-4px) scale(.7); opacity: 1; } 38% { transform: translate(var(--x),-42px) rotate(110deg); opacity: 1; } 100% { transform: translate(calc(var(--x) * 1.25), 5px) rotate(250deg); opacity: 0; } }
@media (prefers-reduced-motion: reduce) { .coin-shower { display: none; } }
</style>
