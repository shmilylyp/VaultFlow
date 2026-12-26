<script setup lang="ts">
import { ref } from 'vue';
import coinSound from '../assets/coin-drop.wav';
import { useWritingCoins } from '../stores/writingCoins';

const { settings, updateSettings } = useWritingCoins();
const audio = ref<HTMLAudioElement | null>(null);
const threshold = ref(settings.value.threshold);
const error = ref('');

function saveThreshold(): void {
  const value = Number(threshold.value);
  if (!Number.isInteger(value) || value < 1 || value > 10000) {
    error.value = '请输入 1 至 10000 之间的整数。';
    return;
  }
  updateSettings({ threshold: value });
  error.value = '';
}

function previewSound(): void {
  if (!audio.value) return;
  audio.value.currentTime = 0;
  void audio.value.play().catch(() => { error.value = '当前设备无法播放音效。'; });
}
</script>

<template>
  <div class="coin-settings-panel">
    <audio ref="audio" :src="coinSound" preload="auto" />
    <p>每新增一个正文文字累计 1 枚金币，删除已累计的文字同步扣减。空白、标点、图片数据和链接地址不计。金币仅保存在本机。</p>
    <label><span>显示写作金币与里程碑反馈</span><input type="checkbox" :checked="settings.visible" @change="updateSettings({ visible: ($event.target as HTMLInputElement).checked })" /></label>
    <label><span>金币掉落音效</span><input type="checkbox" :checked="settings.sound" @change="updateSettings({ sound: ($event.target as HTMLInputElement).checked })" /></label>
    <label><span>每累计多少字播放一次音效</span><input v-model.number="threshold" aria-label="金币音效字数" type="number" min="1" max="10000" step="1" @change="saveThreshold" /></label>
    <div class="settings-actions"><button type="button" @click="saveThreshold">保存字数</button><button type="button" @click="previewSound">试听音效</button></div>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.coin-settings-panel { display: grid; gap: 10px; font-size: 13px; }
.coin-settings-panel p { margin: 0; line-height: 1.6; opacity: .78; }
.coin-settings-panel label { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.coin-settings-panel input[type="number"] { width: 92px; padding: 5px; font: inherit; }
.settings-actions { display: flex; gap: 8px; }
.settings-actions button { cursor: pointer; font: inherit; padding: 5px 10px; color: inherit; background: transparent; border: 1px solid #ad925e; border-radius: 5px; }
</style>
