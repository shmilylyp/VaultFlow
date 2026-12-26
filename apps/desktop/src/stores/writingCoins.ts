import { computed, ref } from 'vue';

const SETTINGS_KEY = 'vaultflow.writing-coins.settings.v1';
const BALANCES_KEY = 'vaultflow.writing-coins.balances.v1';
const DEFAULT_THRESHOLD = 100;

type CoinSettings = { threshold: number; sound: boolean; visible: boolean };
type Balances = Record<string, number>;

function read<T>(key: string, fallback: T): T {
  try {
    const value = localStorage.getItem(key);
    return value ? JSON.parse(value) as T : fallback;
  } catch {
    return fallback;
  }
}

function persist(key: string, value: unknown): void {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* 本地存储受限时维持内存态 */ }
}

function validThreshold(value: unknown): value is number {
  return typeof value === 'number' && Number.isInteger(value) && value >= 1 && value <= 10000;
}

function initialSettings(): CoinSettings {
  const saved = read<Partial<CoinSettings>>(SETTINGS_KEY, {}) ?? {};
  return {
    threshold: validThreshold(saved.threshold) ? saved.threshold : DEFAULT_THRESHOLD,
    sound: saved.sound !== false,
    visible: saved.visible !== false,
  };
}

function initialBalances(): Balances {
  const saved = read<Balances>(BALANCES_KEY, {}) ?? {};
  return Object.fromEntries(Object.entries(saved).filter(([, value]) => Number.isSafeInteger(value) && value > 0));
}

export function countWritingCharacters(markdown: string): number {
  const text = markdown
    .replace(/^\s*\[[^\]\n]+\]:[^\n]*$/gm, '')
    .replace(/!\[[^\]\n]*\](?:\([^\n]*?\)|\[[^\]\n]*\])/g, '')
    .replace(/\[([^\]\n]*)\](?:\([^\n]*?\)|\[[^\]\n]*\])/g, '$1')
    .replace(/https?:\/\/[^\s<>]+/g, '');
  return (text.match(/[\p{L}\p{N}]/gu) ?? []).length;
}

const settings = ref(initialSettings());
const balances = ref(initialBalances());
const total = computed(() => Object.values(balances.value).reduce((sum, value) => sum + value, 0));
const progress = computed(() => total.value % settings.value.threshold);
const milestone = ref<{ serial: number; balance: number; crossed: number } | null>(null);

function updateSettings(patch: Partial<CoinSettings>): void {
  if (patch.threshold !== undefined && !validThreshold(patch.threshold)) return;
  settings.value = { ...settings.value, ...patch };
  persist(SETTINGS_KEY, settings.value);
}

function updateBalance(noteId: string, value: number): void {
  if (value === (balances.value[noteId] ?? 0)) return;
  const next = { ...balances.value };
  if (value > 0) next[noteId] = value;
  else delete next[noteId];
  balances.value = next;
  persist(BALANCES_KEY, next);
}

function recordEdit(noteId: string, before: string, after: string): void {
  if (before === after) return;
  const count = countWritingCharacters(after);
  const change = count - countWritingCharacters(before);
  const previousTotal = total.value;
  const earned = Math.max(0, Math.min(count, (balances.value[noteId] ?? 0) + change));
  updateBalance(noteId, earned);
  const crossed = Math.floor(total.value / settings.value.threshold) - Math.floor(previousTotal / settings.value.threshold);
  if (crossed > 0) milestone.value = { serial: (milestone.value?.serial ?? 0) + 1, balance: total.value, crossed };
}

function removeNote(noteId: string): void {
  updateBalance(noteId, 0);
}

function reconcileRemoteNote(noteId: string, markdown: string): void {
  const earned = balances.value[noteId];
  if (earned !== undefined) updateBalance(noteId, Math.min(earned, countWritingCharacters(markdown)));
}

export function useWritingCoins() {
  return { settings, total, progress, milestone, updateSettings, recordEdit, removeNote, reconcileRemoteNote };
}
