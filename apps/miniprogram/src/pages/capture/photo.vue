<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { api } from '../../api/client';
import { useCaptureStore } from '../../stores/capture';
import { useSessionStore } from '../../stores/session';

const { loggedIn } = useSessionStore();
const { folderOptions, loadFolders, saveCapture, folderIdAt } = useCaptureStore();

const imagePath = ref('');
const resultText = ref('');
const title = ref('');
const folderIndex = ref(0);
const recognizing = ref(false);
const saving = ref(false);
const error = ref('');

const canSave = computed(() => Boolean(resultText.value.trim()) && !saving.value);
const folderLabel = computed(() => folderOptions.value[folderIndex.value] ?? 'Inbox 收件箱');

onLoad(() => { void loadFolders(); });

/** 拍照或从相册选图，立即走 OCR。 */
function openAuth(): void {
  uni.navigateTo({ url: '/pages/auth/index' });
}

function chooseImage(): void {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    sourceType: ['camera', 'album'],
    success: (res) => {
      const path = res.tempFilePaths?.[0];
      if (!path) return;
      imagePath.value = path;
      void recognize(path);
    },
    fail: () => { error.value = '未选择图片'; },
  });
}

async function recognize(path: string): Promise<void> {
  recognizing.value = true;
  error.value = '';
  resultText.value = '';
  uni.showLoading({ title: '识别中…' });
  try {
    const result = await api.aiRecognize('ocr', path, 'capture.jpg');
    resultText.value = result.markdown || result.text || '';
    if (!title.value) title.value = `图片识别 ${new Date().toISOString().slice(0, 10)}`;
    if (!resultText.value) error.value = '未识别到文字，请重试或手动输入';
  } catch (e) {
    error.value = `识别失败：${String(e)}`;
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
      tags: ['拍照识别'],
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
      <view class="section">
        <button class="primary" :disabled="recognizing" @click="chooseImage">
          {{ imagePath ? '重新拍照/选图' : '拍照 / 选择图片' }}
        </button>
        <image v-if="imagePath" :src="imagePath" class="preview" mode="widthFix" />
      </view>

      <view v-if="error" class="error-tip">{{ error }}</view>

      <view v-if="resultText" class="section">
        <text class="label">标题</text>
        <input v-model="title" class="input" placeholder="识别记录标题" />
        <text class="label">识别结果（可编辑）</text>
        <textarea v-model="resultText" class="result-input" :auto-height="true" placeholder="OCR 结果…" />
        <text class="label">存入目录</text>
        <picker mode="selector" :range="folderOptions" :value="folderIndex" @change="onFolderChange">
          <view class="picker">{{ folderLabel }}</view>
        </picker>
        <button class="primary" :disabled="!canSave" @click="save">存入笔记</button>
      </view>

      <view v-else-if="!recognizing" class="hint">
        拍照或选择图片后自动 OCR 识别，结果可编辑后存入 Inbox 或指定目录。PC 端同步后即可看到。
      </view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.gate { display: flex; flex-direction: column; align-items: center; gap: 12px; padding-top: 120px; }
.gate-title { font-size: 16px; color: var(--vf-muted); }
.section {
  display: flex; flex-direction: column; gap: 10px; margin-bottom: 16px; padding: 14px;
  background: var(--vf-sheet); border: 1px solid var(--vf-line-soft);
  border-radius: 12px; box-shadow: var(--vf-shadow);
}
.preview { width: 100%; border-radius: 10px; margin-top: 8px; }
.label { font-size: 13px; color: var(--vf-muted); }
.input, .picker { height: 40px; padding: 0 12px; background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; line-height: 40px; }
.result-input { width: 100%; min-height: 160px; padding: 10px; box-sizing: border-box; background: var(--vf-soft); border: 1px solid var(--vf-line); border-radius: 10px; font-size: 14px; }
.error-tip { padding: 10px; margin-bottom: 12px; color: var(--vf-danger); background: var(--vf-danger-soft); border-radius: 10px; font-size: 12px; }
.hint { padding: 30px 10px; text-align: center; color: var(--vf-muted); font-size: 13px; line-height: 1.7; }
.primary { background: var(--vf-primary-grad); color: #fff; border-radius: 10px; font-size: 14px; box-shadow: 0 3px 10px rgba(43, 144, 163, .2); }
</style>
