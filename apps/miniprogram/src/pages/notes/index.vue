<script setup lang="ts">
import { computed, ref } from 'vue';
import { onLoad, onPullDownRefresh } from '@dcloudio/uni-app';
import type { Note } from '@vaultflow/shared-types';
import { api } from '../../api/client';
import { useSessionStore } from '../../stores/session';

const { loggedIn } = useSessionStore();

const notes = ref<Note[]>([]);
const query = ref('');
const loading = ref(false);
const error = ref('');
const quickText = ref('');
const quickOpen = ref(false);

const filtered = computed<Note[]>(() => {
  const q = query.value.trim().toLowerCase();
  return q
    ? notes.value.filter((note) =>
        note.title.toLowerCase().includes(q) || note.contentMd.toLowerCase().includes(q))
    : notes.value;
});

async function load(): Promise<void> {
  if (!loggedIn.value) return;
  loading.value = true;
  error.value = '';
  try {
    const result = await api.listNotes(1, 100);
    notes.value = result.records.filter((note) => !note.isDeleted);
  } catch (e) {
    error.value = `加载失败：${String(e)}`;
  } finally {
    loading.value = false;
  }
}

function openDetail(id: string): void {
  uni.navigateTo({ url: `/pages/notes/detail?id=${encodeURIComponent(id)}` });
}

function openAuth(): void {
  uni.navigateTo({ url: '/pages/auth/index' });
}

function openCapture(kind: 'photo' | 'voice'): void {
  uni.navigateTo({ url: `/pages/capture/${kind}` });
}

function openAi(): void {
  uni.navigateTo({ url: '/pages/ai/index' });
}

/** 速记：Append 追加写入当天 Inbox 笔记，不覆盖已有内容（第 5 周）。 */
async function appendQuickNote(): Promise<void> {
  const text = quickText.value.trim();
  if (!text) return;
  loading.value = true;
  error.value = '';
  try {
    const today = new Date().toISOString().slice(0, 10);
    const title = `速记 ${today}`;
    const result = await api.listNotes(1, 100);
    const existing = result.records.find((note) => note.title === title && !note.isDeleted);
    if (existing) {
      const stamp = new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' });
      await api.updateNote(existing.id, {
        title: existing.title,
        contentMd: `${existing.contentMd}\n\n- ${stamp} ${text}`,
        folderId: existing.folderId,
        tags: existing.tags,
      });
    } else {
      await api.createNote({
        title,
        contentMd: `- ${new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })} ${text}`,
        folderId: 'inbox',
        tags: ['速记'],
      });
    }
    quickText.value = '';
    quickOpen.value = false;
    uni.showToast({ title: '已存入 Inbox', icon: 'success' });
    await load();
  } catch (e) {
    error.value = `速记失败：${String(e)}`;
  } finally {
    loading.value = false;
  }
}

onLoad(() => { void load(); });
onPullDownRefresh(async () => {
  await load();
  uni.stopPullDownRefresh?.();
});
</script>

<template>
  <view class="page">
    <view v-if="!loggedIn" class="gate">
      <text class="gate-title">VaultFlow · 墨流</text>
      <text class="gate-desc">登录后浏览、检索 PC 端同步的笔记</text>
      <button class="primary" @click="openAuth">登录同步</button>
    </view>

    <view v-else>
      <view class="capture-bar">
        <button class="capture-btn" @click="openCapture('photo')">📷 拍照识别</button>
        <button class="capture-btn" @click="openCapture('voice')">🎙 语音转写</button>
        <button class="capture-btn" @click="openAi">✨ AI 助手</button>
      </view>

      <view class="search-bar">
        <input
          v-model="query"
          class="search-input"
          placeholder="搜索标题或正文"
          confirm-type="search"
        />
        <text class="count">{{ filtered.length }} 篇</text>
      </view>

      <view v-if="error" class="error-tip">{{ error }}</view>

      <view v-if="loading && notes.length === 0" class="empty">加载中…</view>
      <view v-else-if="filtered.length === 0" class="empty">没有匹配的笔记</view>

      <view v-else class="note-list">
        <view
          v-for="note in filtered"
          :key="note.id"
          class="note-card"
          hover-class="note-card-hover"
          @click="openDetail(note.id)"
        >
          <text class="note-title">{{ note.title }}</text>
          <text class="note-excerpt">{{ note.contentMd.slice(0, 80) || '（空笔记）' }}</text>
          <view class="note-meta">
            <text v-for="tag in note.tags" :key="tag" class="tag">#{{ tag }}</text>
            <text class="note-time">{{ note.updatedAt.slice(0, 10) }}</text>
          </view>
        </view>
      </view>

      <view v-if="quickOpen" class="quick-panel">
        <textarea
          v-model="quickText"
          class="quick-input"
          placeholder="快速记录一句话，自动追加到当天 Inbox…"
          :auto-height="true"
        />
        <button class="primary" :disabled="loading || !quickText.trim()" @click="appendQuickNote">
          存入 Inbox
        </button>
        <button class="ghost" @click="quickOpen = false">取消</button>
      </view>
      <view v-else class="quick-fab" @click="quickOpen = true">＋ 速记</view>
    </view>
  </view>
</template>

<style scoped>
.page { padding: 16px; min-height: 100vh; box-sizing: border-box; }
.gate { display: flex; flex-direction: column; align-items: center; gap: 12px; padding-top: 120px; }
.gate-title { font-size: 20px; font-weight: 700; }
.gate-desc { font-size: 13px; color: var(--vf-muted); }
.capture-bar { display: flex; gap: 10px; margin-bottom: 12px; }
.capture-btn { flex: 1; background: #fff; color: var(--vf-primary); border-radius: 8px; font-size: 13px; padding: 0 8px; }
.search-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; }
.search-input { flex: 1; height: 38px; padding: 0 12px; background: #fff; border-radius: 8px; font-size: 14px; }
.count { font-size: 12px; color: var(--vf-muted); }
.error-tip { padding: 10px; margin-bottom: 10px; color: #dc2626; background: #fef2f2; border-radius: 8px; font-size: 12px; }
.empty { padding: 60px 0; text-align: center; color: var(--vf-muted); }
.note-list { display: flex; flex-direction: column; gap: 10px; }
.note-card { padding: 14px; background: #fff; border-radius: 10px; box-shadow: 0 1px 3px rgba(0,0,0,.05); }
.note-card-hover { background: #f3f4f6; }
.note-title { display: block; font-size: 15px; font-weight: 600; margin-bottom: 6px; }
.note-excerpt { display: block; font-size: 12px; color: var(--vf-muted); line-height: 1.5; }
.note-meta { display: flex; align-items: center; gap: 6px; margin-top: 8px; }
.tag { font-size: 11px; color: var(--vf-primary); }
.note-time { margin-left: auto; font-size: 11px; color: var(--vf-muted); }
.quick-fab { position: fixed; right: 20px; bottom: 30px; padding: 12px 20px; background: var(--vf-primary); color: #fff; border-radius: 24px; font-size: 14px; box-shadow: 0 4px 12px rgba(37,99,235,.3); }
.quick-panel { position: fixed; left: 16px; right: 16px; bottom: 20px; padding: 14px; background: #fff; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,.12); }
.quick-input { width: 100%; min-height: 80px; padding: 10px; box-sizing: border-box; background: var(--vf-bg); border-radius: 8px; font-size: 14px; }
.primary { background: var(--vf-primary); color: #fff; border-radius: 8px; font-size: 14px; }
.ghost { background: transparent; color: var(--vf-muted); font-size: 13px; }
button { margin-top: 8px; }
</style>
