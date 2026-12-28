<script setup lang="ts">
import { computed, ref } from 'vue';
import type { Folder, Note } from '@vaultflow/shared-types';

const props = defineProps<{
  notes: Note[];
  folders: Folder[];
  tagCounts: { name: string; count: number }[];
  folderPaths: Record<string, string>;
  displayName: string;
  loggedIn: boolean;
  statusLabel: string;
  lastSyncAt: string | null;
  localVersion: string;
  syncing: boolean;
  uiMode: 'simple' | 'advanced';
}>();

const emit = defineEmits<{
  'create-note': [];
  'open-note': [id: string];
  'select-tag': [name: string];
  'select-folder': [id: string];
  goto: [key: 'notes' | 'ai' | 'publish' | 'sync' | 'shares' | 'export' | 'help'];
  'sync-now': [];
  'login-entry': [];
  'open-settings': [];
}>();

const activeNotes = computed(() => props.notes.filter((note) => !note.isDeleted));

// 轻量待办清单：仅存在本机，不涉及同步协议与后端契约
type TodoItem = { id: string; text: string; done: boolean };
const TODO_KEY = 'vaultflow.todos.v1';
function loadTodos(): TodoItem[] {
  try {
    const raw = localStorage.getItem(TODO_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch { return []; }
}
const todos = ref<TodoItem[]>(loadTodos());
const todoInput = ref('');
function saveTodos(): void {
  try { localStorage.setItem(TODO_KEY, JSON.stringify(todos.value)); } catch { /* 忽略 */ }
}
function addTodo(): void {
  const text = todoInput.value.trim();
  if (!text) return;
  todos.value.push({ id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`, text, done: false });
  todoInput.value = '';
  saveTodos();
}
function toggleTodo(id: string): void {
  const item = todos.value.find((t) => t.id === id);
  if (item) { item.done = !item.done; saveTodos(); }
}
function removeTodo(id: string): void {
  todos.value = todos.value.filter((t) => t.id !== id);
  saveTodos();
}

function dayKey(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

const today = new Date();
const greeting = computed(() => {
  const hour = today.getHours();
  if (hour < 11) return '早安';
  if (hour < 18) return '午安';
  return '晚安';
});
const dateLabel = computed(() => today.toLocaleDateString('zh-CN', {
  year: 'numeric', month: 'long', day: 'numeric', weekday: 'long',
}));

const totalChars = computed(() => activeNotes.value.reduce(
  (sum, note) => sum + note.contentMd.replace(/\s/g, '').length, 0,
));

const recentNotes = computed(() => [...activeNotes.value]
  .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))
  .slice(0, 6));

const last7Days = computed(() => {
  const days: { key: string; label: string; count: number }[] = [];
  const counts = new Map<string, number>();
  for (const note of activeNotes.value) {
    const key = dayKey(new Date(note.updatedAt));
    counts.set(key, (counts.get(key) ?? 0) + 1);
  }
  for (let offset = 6; offset >= 0; offset -= 1) {
    const date = new Date(today.getFullYear(), today.getMonth(), today.getDate() - offset);
    const key = dayKey(date);
    days.push({
      key,
      label: `${date.getMonth() + 1}/${date.getDate()}`,
      count: counts.get(key) ?? 0,
    });
  }
  return days;
});

const weekUpdates = computed(() => last7Days.value.reduce((sum, day) => sum + day.count, 0));
const maxDayCount = computed(() => Math.max(1, ...last7Days.value.map((day) => day.count)));

const folderStats = computed(() => {
  const counts = new Map<string, number>();
  for (const note of activeNotes.value) {
    const key = note.folderId ?? '';
    counts.set(key, (counts.get(key) ?? 0) + 1);
  }
  return [...counts.entries()]
    .map(([id, count]) => ({
      id: id || null,
      name: id ? (props.folderPaths[id] ?? '未知目录') : '未分类',
      count,
      percent: activeNotes.value.length ? Math.round((count / activeNotes.value.length) * 100) : 0,
    }))
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name, 'zh-CN'))
    .slice(0, 5);
});

const topTags = computed(() => props.tagCounts.slice(0, 10));
const syncTimeLabel = computed(() => props.lastSyncAt
  ? new Date(props.lastSyncAt).toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
  : '尚未同步');

function excerpt(markdown: string): string {
  const clean = markdown
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/!?\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/^\s*#{1,6}\s+/gm, '')
    .replace(/[*_>`~\-|]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  return clean.slice(0, 88) || '（空白笔记）';
}

function relativeTime(iso: string): string {
  const diff = Date.now() - new Date(iso).getTime();
  if (diff < 60_000) return '刚刚';
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`;
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)} 小时前`;
  if (diff < 7 * 86_400_000) return `${Math.floor(diff / 86_400_000)} 天前`;
  return new Date(iso).toLocaleDateString('zh-CN', { month: 'numeric', day: 'numeric' });
}

const quickEntries = [
  { key: 'ai' as const, label: 'AI 助手', desc: '对话、改写与知识问答', icon: 'M10 2.5l1.6 4.9L16.5 9l-4.9 1.6L10 15.5l-1.6-4.9L3.5 9l4.9-1.6zM15.5 14l.6 1.9 1.9.6-1.9.6-.6 1.9-.6-1.9-1.9-.6 1.9-.6z' },
  { key: 'publish' as const, label: '多平台发布', desc: '公众号 / 知乎排版', icon: 'M4 12.5l8-8 3.5 3.5-8 8L4 17l1-4.5zM11 5.5l3.5 3.5M4 17h12' },
  { key: 'shares' as const, label: '分享管理', desc: '只读链接与密码', icon: 'M8.5 11.5a3.5 3.5 0 0 0 5 0l2-2a3.5 3.5 0 0 0-5-5l-1 1M11.5 8.5a3.5 3.5 0 0 0-5 0l-2 2a3.5 3.5 0 0 0 5 5l1-1' },
  { key: 'sync' as const, label: '同步与本地', desc: '同步源与本地目录', icon: 'M16.5 7A6.5 6.5 0 0 0 5.2 5.3L3.5 7M3.5 13A6.5 6.5 0 0 0 14.8 14.7l1.7-1.7M3.5 3.5V7H7M16.5 16.5V13H13' },
  { key: 'export' as const, label: '多格式导出', desc: '单篇 / 批量 ZIP / 落盘', icon: 'M10 3v9m0 0l-3.5-3.5M10 12l3.5-3.5M4 14v2.5A1.5 1.5 0 0 0 5.5 18h9a1.5 1.5 0 0 0 1.5-1.5V14' },
  { key: 'help' as const, label: '使用与系统说明', desc: '远程配置 / 架构速查', icon: 'M4 5.5A1.5 1.5 0 0 1 5.5 4h9A1.5 1.5 0 0 1 16 5.5v9A1.5 1.5 0 0 1 14.5 16H8l-4 3zM7 8h6M7 11h4' },
];
</script>

<template>
  <div class="dashboard">
    <!-- 天光海面欢迎区 -->
    <section class="dash-hero">
      <svg class="hero-deco" viewBox="0 0 800 220" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 150 C 150 95, 310 180, 480 130 S 680 85, 800 130 L800 220 L0 220Z" fill="rgba(255,255,255,.22)" />
        <path d="M0 178 Q 160 142, 320 176 T 640 168 T 800 178 L800 220 L0 220Z" fill="rgba(75,157,114,.22)" />
      </svg>
      <div class="hero-copy">
        <span class="eyebrow">{{ props.uiMode === 'simple' ? 'TODAY · 待办与看板' : 'OVERVIEW · 首页看板' }}</span>
        <h1>{{ greeting }}，{{ displayName }}</h1>
        <p>{{ dateLabel }} · {{ loggedIn ? '已连接云同步，多端保持一致。' : '离线可用 · 存在本机，随时可一键备份。' }}</p>
      </div>
      <div class="hero-actions">
        <button class="hero-primary" @click="emit('create-note')">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" aria-hidden="true">
            <path d="M10 4v12M4 10h12" />
          </svg>
          新建笔记
        </button>
        <button v-if="props.uiMode === 'advanced'" class="hero-ghost" :disabled="syncing" @click="loggedIn ? emit('sync-now') : emit('login-entry')">
          {{ loggedIn ? (syncing ? '同步中…' : '立即同步') : '登录 / 注册' }}
        </button>
        <button class="hero-ghost" @click="emit('open-settings')">{{ props.uiMode === 'simple' ? '设置' : '系统设置' }}</button>
      </div>
    </section>

    <!-- 关键指标 -->
    <section class="kpi-grid">
      <div class="kpi-card">
        <span class="kpi-label">笔记总数</span>
        <strong class="kpi-value">{{ activeNotes.length }}</strong>
        <span class="kpi-foot">本周更新 {{ weekUpdates }} 次</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">文字沉淀</span>
        <strong class="kpi-value">{{ totalChars.toLocaleString('zh-CN') }}</strong>
        <span class="kpi-foot">字 · 去空白统计</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">目录</span>
        <strong class="kpi-value">{{ folders.length }}</strong>
        <span class="kpi-foot">已建立分类目录</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">标签</span>
        <strong class="kpi-value">{{ tagCounts.length }}</strong>
        <span class="kpi-foot">跨笔记主题索引</span>
      </div>
      <div class="kpi-card kpi-status">
        <span class="kpi-label">同步状态</span>
        <strong class="kpi-value kpi-word">{{ props.uiMode === 'simple' && statusLabel === '同步未配置' ? '尚未开启云同步' : statusLabel }}</strong>
        <span class="kpi-foot">{{ syncTimeLabel }}</span>
      </div>
    </section>

    <!-- 极简模式：今日待办 -->
    <section v-if="props.uiMode === 'simple'" class="dash-card todo-card">
      <header class="card-head">
        <div><h3>今日待办</h3><span>存在本机，勾选即保存</span></div>
        <span class="todo-count">{{ todos.filter((t) => !t.done).length }} 项待完成</span>
      </header>
      <div class="todo-add">
        <input v-model="todoInput" placeholder="写下一件要做的事，回车添加" @keyup.enter="addTodo" />
        <button class="hero-primary" @click="addTodo">添加</button>
      </div>
      <ul v-if="todos.length" class="todo-list">
        <li v-for="item in todos" :key="item.id" :class="{ done: item.done }">
          <label><input type="checkbox" :checked="item.done" @change="toggleTodo(item.id)" /><span>{{ item.text }}</span></label>
          <button class="todo-del" title="删除" @click="removeTodo(item.id)">×</button>
        </li>
      </ul>
      <p v-else class="todo-empty">还没有待办，写一条试试。</p>
    </section>

    <div class="dash-grid">
      <!-- 近期编辑 -->
      <section class="dash-card recent-card">
        <header class="card-head">
          <div>
            <span class="card-en">RECENT</span>
            <h2>近期编辑</h2>
          </div>
          <button class="card-link" @click="emit('goto', 'notes')">全部笔记 →</button>
        </header>
        <ul v-if="recentNotes.length" class="recent-list">
          <li v-for="note in recentNotes" :key="note.id" @click="emit('open-note', note.id)">
            <div class="recent-main">
              <strong>{{ note.title }}</strong>
              <p>{{ excerpt(note.contentMd) }}</p>
            </div>
            <div class="recent-meta">
              <span>{{ relativeTime(note.updatedAt) }}</span>
              <em v-if="note.folderId && folderPaths[note.folderId]">{{ folderPaths[note.folderId] }}</em>
              <em v-else>未分类</em>
            </div>
          </li>
        </ul>
        <div v-else class="card-empty">还没有笔记，点击上方「新建笔记」开始。</div>
      </section>

      <!-- 近 7 天活跃 -->
      <section class="dash-card activity-card">
        <header class="card-head">
          <div>
            <span class="card-en">RHYTHM</span>
            <h2>近 7 天写作</h2>
          </div>
          <span class="card-note">{{ weekUpdates }} 次更新</span>
        </header>
        <div class="bars">
          <div v-for="day in last7Days" :key="day.key" class="bar-col" :title="`${day.key}：${day.count} 次更新`">
            <span class="bar-num">{{ day.count || '' }}</span>
            <div class="bar-track">
              <div class="bar-fill" :style="{ height: `${Math.max(day.count ? 12 : 0, (day.count / maxDayCount) * 100)}%` }" />
            </div>
            <span class="bar-label">{{ day.label }}</span>
          </div>
        </div>
        <p class="card-foot">按笔记最后修改时间统计，记录每天的知识节奏。</p>
      </section>

      <!-- 目录分布 -->
      <section class="dash-card folder-card">
        <header class="card-head">
          <div>
            <span class="card-en">FOLDERS</span>
            <h2>目录分布</h2>
          </div>
        </header>
        <ul v-if="folderStats.length" class="stat-list">
          <li v-for="item in folderStats" :key="item.id ?? '__none'" @click="item.id ? emit('select-folder', item.id) : emit('goto', 'notes')">
            <div class="stat-row">
              <span>{{ item.name }}</span>
              <strong>{{ item.count }} 篇 · {{ item.percent }}%</strong>
            </div>
            <div class="stat-track"><div class="stat-fill" :style="{ width: `${item.percent}%` }" /></div>
          </li>
        </ul>
        <div v-else class="card-empty">暂无目录统计</div>
      </section>

      <!-- 常用标签 -->
      <section class="dash-card tag-card">
        <header class="card-head">
          <div>
            <span class="card-en">TAGS</span>
            <h2>常用标签</h2>
          </div>
        </header>
        <div v-if="topTags.length" class="tag-cloud">
          <button v-for="tag in topTags" :key="tag.name" class="tag-pill" @click="emit('select-tag', tag.name)">
            <span>#{{ tag.name }}</span>
            <em>{{ tag.count }}</em>
          </button>
        </div>
        <div v-else class="card-empty">暂无标签，写作时可为笔记添加主题标签。</div>
      </section>

      <!-- 快捷入口 -->
      <section class="dash-card entry-card">
        <header class="card-head">
          <div>
            <span class="card-en">SHORTCUTS</span>
            <h2>快捷入口</h2>
          </div>
          <span class="card-note">v{{ localVersion }}</span>
        </header>
        <div class="entry-list">
          <button v-for="entry in quickEntries" :key="entry.key" class="entry-item" @click="emit('goto', entry.key)">
            <span class="entry-icon">
              <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path :d="entry.icon" />
              </svg>
            </span>
            <span class="entry-text"><strong>{{ entry.label }}</strong><em>{{ entry.desc }}</em></span>
            <span class="entry-arrow">→</span>
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.dashboard {
  flex: 1; min-height: 0; overflow-y: auto;
  padding: 28px 38px 46px; animation: vf-rise .28s ease;
}
.eyebrow, .card-en {
  font-family: var(--font-mono); font-size: 9px; letter-spacing: .18em;
  text-transform: uppercase; color: var(--ink-3);
}
.dash-hero {
  position: relative; overflow: hidden; display: flex; align-items: flex-end;
  justify-content: space-between; gap: 24px; flex-wrap: wrap;
  min-height: 172px; padding: 30px 34px 34px; margin-bottom: 22px;
  border: 1px solid #c7e3ef; border-radius: var(--radius-lg);
  background: linear-gradient(125deg, #dff1fb 0%, #eaf7f8 52%, #e6f5ec 100%);
  box-shadow: var(--shadow-1);
}
.hero-deco { position: absolute; inset: 0; width: 100%; height: 100%; pointer-events: none; }
.hero-copy, .hero-actions { position: relative; z-index: 1; }
.hero-copy h1 {
  margin: 10px 0 6px; font-family: var(--font-display); font-size: 28px;
  font-weight: 600; letter-spacing: .03em; color: var(--ink);
}
.hero-copy p { margin: 0; font-size: 12px; color: var(--ink-2); }
.hero-actions { display: flex; gap: 9px; flex-wrap: wrap; }
.hero-primary, .hero-ghost {
  display: inline-flex; align-items: center; gap: 6px; height: 36px; padding: 0 16px;
  border-radius: 9px; font-size: 12px; cursor: pointer;
  transition: transform .16s ease, box-shadow .16s ease, background .16s ease;
}
.hero-primary {
  border: 0; color: #fff; background: linear-gradient(135deg, #3aa6b8, #2b90a3);
  box-shadow: 0 4px 14px rgba(43, 144, 163, .24);
}
.hero-primary svg { width: 14px; height: 14px; }
.hero-primary:hover { transform: translateY(-1px); box-shadow: 0 6px 18px rgba(43, 144, 163, .3); }
.hero-ghost {
  border: 1px solid rgba(43, 144, 163, .24); background: rgba(255, 255, 255, .78); color: var(--sea-deep);
}
.hero-ghost:hover:not(:disabled) { background: #fff; border-color: var(--sea); }
.hero-ghost:disabled { opacity: .55; cursor: default; }

.kpi-grid {
  display: grid; grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px; margin-bottom: 20px;
}
.kpi-card {
  display: flex; flex-direction: column; gap: 4px; padding: 16px 18px;
  border: 1px solid var(--line); border-top: 2px solid var(--sky);
  border-radius: var(--radius-lg); background: var(--sheet); box-shadow: var(--shadow-1);
}
.kpi-card:nth-child(3) { border-top-color: var(--sea); }
.kpi-card:nth-child(4) { border-top-color: var(--leaf); }
.kpi-card:nth-child(5) { border-top-color: var(--sun); }
.kpi-label { font-size: 11px; color: var(--ink-3); letter-spacing: .04em; }
.kpi-value {
  font-family: var(--font-display); font-size: 26px; line-height: 1.2;
  font-weight: 600; color: var(--ink);
}
.kpi-word { font-size: 16px; padding-top: 6px; color: var(--sea-deep); }
.kpi-foot { font-size: 10px; color: var(--ink-3); font-family: var(--font-mono); }

.dash-grid {
  display: grid; grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: 18px; max-width: 1400px;
}
.dash-card {
  min-width: 0; padding: 20px 22px;
  border: 1px solid var(--line); border-radius: var(--radius-lg);
  background: var(--sheet); box-shadow: var(--shadow-1);
}
.recent-card { grid-column: span 7; }
.activity-card { grid-column: span 5; }
.folder-card { grid-column: span 4; }
.tag-card { grid-column: span 4; }
.entry-card { grid-column: span 4; }
.card-head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; margin-bottom: 14px; }
.card-head h2 { margin: 2px 0 0; font-family: var(--font-display); font-size: 16px; font-weight: 600; color: var(--ink); }
.card-link, .card-note { border: 0; background: transparent; font-size: 11px; color: var(--sea-deep); cursor: pointer; }
.card-note { color: var(--ink-3); font-family: var(--font-mono); cursor: default; }
.card-link:hover { text-decoration: underline; }
.card-foot { margin: 14px 0 0; font-size: 10px; color: var(--ink-3); }
.card-empty { padding: 26px 8px; text-align: center; font-size: 12px; color: var(--ink-3); }

.recent-list { list-style: none; margin: 0; padding: 0; }
.recent-list li {
  display: flex; align-items: flex-start; justify-content: space-between; gap: 16px;
  padding: 11px 10px; border-radius: 9px; cursor: pointer;
  border-bottom: 1px solid var(--line-soft); transition: background .16s ease;
}
.recent-list li:last-child { border-bottom: 0; }
.recent-list li:hover { background: var(--sky-1); }
.recent-main { min-width: 0; flex: 1; }
.recent-main strong { display: block; font-size: 13px; color: var(--ink); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.recent-main p { margin: 3px 0 0; font-size: 11px; color: var(--ink-3); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.recent-meta { flex: none; display: flex; flex-direction: column; align-items: flex-end; gap: 3px; font-size: 10px; color: var(--ink-3); }
.recent-meta em { font-style: normal; color: var(--leaf-deep); }

.bars { display: flex; align-items: flex-end; gap: 8px; height: 150px; padding-top: 12px; }
.bar-col { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 6px; height: 100%; }
.bar-num { font-family: var(--font-mono); font-size: 10px; color: var(--sea-deep); height: 14px; }
.bar-track { flex: 1; width: 100%; display: flex; align-items: flex-end; justify-content: center; }
.bar-fill {
  width: min(30px, 70%); border-radius: 6px 6px 2px 2px;
  background: linear-gradient(180deg, #5bb8d4, #2b90a3);
  transition: height .3s ease;
}
.bar-col:last-child .bar-fill { background: linear-gradient(180deg, #6cc295, #4b9d72); }
.bar-label { font-family: var(--font-mono); font-size: 9px; color: var(--ink-3); }

.stat-list { list-style: none; margin: 0; padding: 0; }
.stat-list li { padding: 8px 2px; cursor: pointer; border-radius: 7px; transition: background .16s ease; }
.stat-list li:hover { background: var(--sky-1); }
.stat-row { display: flex; justify-content: space-between; gap: 8px; font-size: 11.5px; color: var(--ink-2); }
.stat-row strong { font-family: var(--font-mono); font-size: 10px; font-weight: 500; color: var(--ink-3); }
.stat-track { height: 5px; margin-top: 6px; border-radius: 4px; background: var(--line-soft); overflow: hidden; }
.stat-fill { height: 100%; border-radius: 4px; background: linear-gradient(90deg, #5aa8d8, #2b90a3); }

.tag-cloud { display: flex; flex-wrap: wrap; gap: 8px; }
.tag-pill {
  display: inline-flex; align-items: center; gap: 6px; padding: 5px 11px;
  border: 1px solid #cfe8ee; border-radius: 20px; background: var(--sea-soft);
  color: var(--sea-deep); font-size: 11.5px; cursor: pointer;
  transition: background .16s ease, border-color .16s ease;
}
.tag-pill:hover { background: #d2ecf1; border-color: var(--sea); }
.tag-pill em { font-style: normal; font-family: var(--font-mono); font-size: 10px; color: var(--ink-3); }

.entry-list { display: flex; flex-direction: column; gap: 6px; }
.entry-item {
  display: flex; align-items: center; gap: 10px; width: 100%; padding: 8px 9px;
  border: 1px solid transparent; border-radius: 9px; background: var(--sheet-soft);
  color: var(--ink-2); text-align: left; cursor: pointer;
  transition: background .16s ease, border-color .16s ease;
}
.entry-item:hover { background: var(--sky-1); border-color: var(--line); }
.entry-icon {
  flex: none; display: grid; place-items: center; width: 30px; height: 30px;
  border-radius: 8px; background: var(--sea-soft); color: var(--sea-deep);
}
.entry-icon svg { width: 16px; height: 16px; }
.entry-text { display: flex; flex-direction: column; min-width: 0; line-height: 1.3; }
.entry-text strong { font-size: 12px; font-weight: 500; color: var(--ink); }
.entry-text em { font-style: normal; font-size: 10px; color: var(--ink-3); }
.entry-arrow { margin-left: auto; color: var(--ink-4); font-size: 13px; }

.todo-card { margin-bottom: 16px; }
.todo-count { font-size: 11px; color: var(--sea-deep); background: var(--sea-soft); padding: 3px 9px; border-radius: 20px; }
.todo-add { display: flex; gap: 8px; margin-bottom: 10px; }
.todo-add input {
  flex: 1; height: 34px; padding: 0 12px; border: 1px solid var(--line);
  border-radius: 8px; background: var(--sheet); font-size: 12px; color: var(--ink);
}
.todo-add input:focus { outline: none; border-color: var(--sea); }
.todo-add .hero-primary { height: 34px; padding: 0 16px; font-size: 12px; }
.todo-list { list-style: none; margin: 0; padding: 0; display: grid; gap: 6px; }
.todo-list li { display: flex; align-items: center; gap: 8px; padding: 6px 10px; border-radius: 8px; background: var(--sky-1); }
.todo-list label { display: flex; align-items: center; gap: 8px; flex: 1; min-width: 0; font-size: 12px; color: var(--ink); cursor: pointer; }
.todo-list li.done span { text-decoration: line-through; color: var(--ink-3); }
.todo-del { border: 0; background: transparent; color: var(--ink-3); cursor: pointer; font-size: 15px; }
.todo-empty { margin: 0; font-size: 12px; color: var(--ink-3); }

@media (max-width: 1180px) {
  .kpi-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .recent-card, .activity-card { grid-column: span 12; }
  .folder-card, .tag-card, .entry-card { grid-column: span 6; }
}
@media (max-width: 760px) {
  .dashboard { padding: 20px 18px 36px; }
  .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .folder-card, .tag-card, .entry-card { grid-column: span 12; }
}
</style>
