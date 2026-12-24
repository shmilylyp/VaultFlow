<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { api } from '../../api/client';
import { useCaptureStore } from '../../stores/capture';
import { useSessionStore } from '../../stores/session';

const { loggedIn } = useSessionStore();
const { folderOptions, loadFolders, saveCapture, folderIdAt } = useCaptureStore();

const recorder = uni.getRecorderManager();
const recording = ref(false);
const seconds = ref(0);
const audioPath = ref('');
const resultText = ref('');
const title = ref('');
const folderIndex = ref(0);
const recognizing = ref(false);
const saving = ref(false);
const error = ref('');
let ticker: ReturnType<typeof setInterval> | null = null;

const canSave = computed(() => Boolean(resultText.value.trim()) && !saving.value);
const folderLabel = computed(() => folderOptions.value[folderIndex.value] ?? 'Inbox 收件箱');
const durationLabel = computed(() => `${String(Math.floor(seconds.value / 60)).padStart(2, '0')}:${String(seconds.value % 60).padStart(2, '0')}`);

onLoad(() => {
  void loadFolders();
  recorder.onStart(() => {
    recording.value = true;
    seconds.value = 0;
    ticker = setInterval(() => { seconds.value += 1; }, 1000);
  });
  recorder.onStop((res) => {
    recording.value = false;
    if (ticker) { clearInterval(ticker); ticker = null; }
    if (res.tempFilePath) {
      audioPath.value = res.tempFilePath;
      void recognize(res.tempFilePath);
    }
  });
  recorder.onError(() => {
    recording.value = false;
    if (ticker) { clearInterval(ticker); ticker = null; }
    error.value = '录音失败，请检查麦克风权限';
  });
});

onUnmounted(() => { if (ticker) clearInterval(ticker); });

function openAuth(): void {
  uni.navigateTo({ url: '/pages/auth/index' });
}

/** 点击开始录音 / 再次点击停止并转写。单段最长 10 分钟。 */
function toggleRecord(): void {
  error.value = '';
  if (recording.value) {
    recorder.stop();
    return;
  }
  resultText.value = '';
  audioPath.value = '';
  recorder.start({ format: 'mp3', duration: 600000 });
}

async function recognize(path: string): Promise<void> {
  recognizing.value = true;
  uni.showLoading({ title: '转写中…' });
  try {
    const result = await api.aiRecognize('asr', path, 'voice.mp3');
    resultText.value = result.text || result.markdown || '';
    if (!title.value) title.value = `语音转写 ${new Date().toISOString().slice(0, 10)}`;
    if (!resultText.value) error.value = '未识别到语音内容，请重试或手动输入';
  } catch (e) {
    error.value = `转写失败：${String(e)}`;
  } finally {
    uni.hideLoading();
    recognizing.value = false;
  }
}

function onFolderChange(event: { detail: { value: number | string } }): void {
  folderIndex.value = Number(event.detail.value) || 0;
}

async function save(): Promise<void> {
  if (!canSave.value) return;
  saving.value = true;
  error.value = '';
  try {
    await saveCapture({
      title: title.value,
      contentMd: resultText.value,
      folderId: folderIdAt(folderIndex.value),
      tags: ['语音转写'],
    });
    uni.showToast({ title: '已存入笔记', icon: 'success' });
    setTimeout(() => uni.navigateBack(), 600);
  } catch (e) {
    error.value = `保存失败：${String(e)}`;
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="page">
    <view v-if="!loggedIn" class="gate">
      <text class="gate-title">请先登录同步账号</text>
      <button class="primary" @click="openAuth">去登录</button>
    </view>

    <view v-else>
      <view class="record-panel">
        <button
          class="record-btn"
          :class="{ active: recording }"
          :disabled="recognizing"
          @click="toggleRecord"
        >
          {{ recording ? '停止并转写' : '开始录音' }}
        </button>
        <text v-if="recording || audioPath" class="duration">{{ recording ? '录音中 ' : '时长 ' }}{{ durationLabel }}</text>
        <text v-else class="hint-text">点击开始录音，再次点击结束（最长 10 分钟）</text>
      </view>

      <view v-if="error" class="error-tip">{{ error }}</view>

      <view v-if="resultText" class="section">
        <text class="label">标题</text>
        <input v-model="title" class="input" placeholder="转写记录标题" />
        <text class="label">转写结果（可编辑）</text>
        <textarea v-model="resultText" class="result-input" :auto-height="true" placeholder="转写文字…" />
        <text class="label">存入目录</text>
        <picker mode="selector" :range="folderOptions" :value="folderIndex" @change="onFolderChange">
          <view class="picker">{{ folderLabel }}</view>
        </picker>
        <button class="primary" :disabled="!canSave" @click="save">存入笔记</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.gate { display: flex; flex-direction: column; align-items: center; gap: 12px; padding-top: 120px; }
.gate-title { font-size: 16px; color: var(--vf-muted); }
.record-panel {
  display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 22px; margin-bottom: 16px;
  background: var(--vf-sheet); border: 1px solid var(--vf-line-soft);
  border-top: 3px solid var(--vf-sky); border-radius: 14px; box-shadow: var(--vf-shadow);
}
.record-btn { width: 200px; background: var(--vf-primary-grad); color: #fff; border-radius: 24px; font-size: 15px; box-shadow: 0 4px 14px rgba(43, 144, 163, .24); }
.record-btn.active { background: linear-gradient(135deg, #d98373, #c96a5b); box-shadow: 0 4px 14px rgba(201, 106, 91, .24); }
.duration { font-size: 20px; font-weight: 700; font-variant-numeric: tabular-nums; color: var(--vf-primary-deep); }
.hint-text { font-size: 12px; color: var(--vf-muted); }
.section {
  display: flex; flex-direction: column; gap: 10px; margin-bottom: 16px; padding: 14px;
  background: var(--vf-sheet); border: 1px solid var(--vf-line-soft);
  border-radius: 12px; box-shadow: var(--vf-shadow);
}
.label { font-size: 13px; color: var(--vf-muted); }
.input, .picker { height: 40px; padding: 0 12px; background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; line-height: 40px; }
.result-input { width: 100%; min-height: 160px; padding: 10px; box-sizing: border-box; background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; }
.error-tip { padding: 10px; margin-bottom: 12px; color: var(--vf-danger); background: var(--vf-danger-soft); border-radius: 10px; font-size: 12px; }
.primary { background: var(--vf-primary-grad); color: #fff; border-radius: 10px; font-size: 14px; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
</style>
