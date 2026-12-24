import { createWorkBuddyCloud } from '@tencent-ai/workbuddy-cloud-sdk';
import type { AiChatScene, KnowledgeAskResult, LoginRequest, LoginResponse, Note } from '@vaultflow/shared-types';

/**
 * publicConfig 来自 workbuddy_cloud_service 激活返回（应用：VaultFlow 墨流移动端）。
 * 应用与云服务同域部署，服务端按 Origin 校验 publishableKey。
 */
const publicConfig = {
  endpoint: 'https://vaultflow-mobile.app.workbuddy.host',
  oauthRelayBaseUrl: 'https://www.workbuddy.cn/v2/as/genie-baas/oauth',
  publishableKey: 'wbpk_F0jQRM8I9uWdQ7tUTjVVJC_rOgljHC1hMZCsL5xEt7wGZFiGQSWgOfO',
};

type VaultFlowDatabase = {
  public: {
    Tables: {
      notes: {
        Row: CloudNoteRow;
        Insert: Omit<CloudNoteRow, 'owner_id' | 'created_at' | 'updated_at'> & {
          owner_id?: string;
          created_at?: string;
          updated_at?: string;
        };
        Update: Partial<CloudNoteRow>;
        Relationships: [];
      };
    };
    Views: Record<string, never>;
    Functions: Record<string, never>;
  };
};

export const cloud = createWorkBuddyCloud<VaultFlowDatabase>({
  endpoint: publicConfig.endpoint,
  oauthRelayBaseUrl: publicConfig.oauthRelayBaseUrl,
  publishableKey: publicConfig.publishableKey,
});

/** 云端会话由 WorkBuddy Auth 管理；本地 token 仅作登录态标记。 */
export const CLOUD_SESSION_TOKEN = 'vaultflow.cloud.session';

type CloudNoteRow = {
  id: string;
  owner_id: string;
  title: string;
  content_md: string;
  folder_id: string | null;
  tags: string[] | string | null;
  version: number;
  content_hash: string;
  is_deleted: boolean;
  created_at: string;
  updated_at: string;
};

type PendingOtp = {
  email: string;
  verificationId: string;
  isExistingUser: boolean;
};

let pendingOtp: PendingOtp | null = null;

function unwrap<T>(result: { data: T | null; error?: unknown }): T {
  if (result.error) {
    const err = result.error as { message?: string };
    throw new Error(err?.message || '云端服务请求失败');
  }
  if (result.data === null || result.data === undefined) throw new Error('云端服务返回空结果');
  return result.data;
}

function toNote(row: CloudNoteRow): Note {
  let tags: string[] = [];
  if (Array.isArray(row.tags)) tags = row.tags;
  else if (typeof row.tags === 'string') {
    try { tags = JSON.parse(row.tags) as string[]; } catch { tags = []; }
  }
  return {
    id: row.id,
    userId: row.owner_id,
    title: row.title,
    contentMd: row.content_md,
    folderId: row.folder_id,
    tags,
    version: row.version,
    contentHash: row.content_hash || '',
    isDeleted: Boolean(row.is_deleted),
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function newId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  return `n-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export async function restoreCloudSession(): Promise<{
  token: string;
  account: string;
  username: string;
} | null> {
  const result = await cloud.auth.getSession();
  const session = result.data;
  if (result.error || !session) return null;
  const user = session.user as { name?: string; email?: string } | undefined;
  const account = user?.email || user?.name || '云端用户';
  return { token: CLOUD_SESSION_TOKEN, account, username: user?.name || account };
}

export async function cloudLogout(): Promise<void> {
  pendingOtp = null;
  await cloud.auth.signOut();
}

export async function sendCode(email: string): Promise<void> {
  const sent = unwrap(await cloud.auth.sendOtp({ email }));
  pendingOtp = {
    email,
    verificationId: sent.verificationId,
    isExistingUser: Boolean(sent.isExistingUser),
  };
}

function sessionResult(session: unknown, account: string): LoginResponse {
  const user = (session as { user?: { id?: string; name?: string; email?: string } } | null)?.user;
  const display = user?.name || user?.email || account;
  return {
    token: CLOUD_SESSION_TOKEN,
    tokenType: 'Bearer',
    expiresIn: 3600,
    user: {
      id: user?.id || account,
      username: display,
      email: user?.email || account,
      plan: 'FREE',
      quotaUsed: 0,
      quotaTotal: 0,
      createdAt: new Date().toISOString(),
    },
  };
}

export async function login(input: LoginRequest): Promise<LoginResponse> {
  const email = (input.account || input.username || '').trim();
  if (input.code) {
    const pending = pendingOtp;
    if (!pending || pending.email !== email) throw new Error('请先获取当前邮箱的验证码');
    const session = unwrap(await cloud.auth.verifyOtp({
      email,
      verificationId: pending.verificationId,
      isExistingUser: pending.isExistingUser,
      token: input.code.trim(),
    }));
    pendingOtp = null;
    return sessionResult(session, email);
  }
  if (input.password) {
    const session = unwrap(await cloud.auth.signInWithPassword({ email, password: input.password }));
    return sessionResult(session, email);
  }
  throw new Error('请输入验证码或密码');
}

export async function register(input: {
  email: string;
  password?: string;
  username?: string;
  code?: string;
}): Promise<LoginResponse> {
  const email = input.email.trim();
  const pending = pendingOtp;
  if (!pending || pending.email !== email) throw new Error('请先获取当前邮箱的验证码');
  if (pending.isExistingUser) throw new Error('该邮箱已注册，请直接登录');
  const session = unwrap(await cloud.auth.verifyOtp({
    email,
    verificationId: pending.verificationId,
    isExistingUser: false,
    token: (input.code || '').trim(),
  }));
  pendingOtp = null;
  return sessionResult(session, input.username || email);
}

export async function listNotes(page = 1, size = 50): Promise<{ records: Note[]; total: number }> {
  const from = Math.max(0, (page - 1) * size);
  const to = from + Math.max(0, size - 1);
  const { data, error } = await cloud.database
    .from('notes')
    .select('*')
    .eq('is_deleted', false)
    .order('updated_at', { ascending: false })
    .range(from, to);
  if (error) throw new Error((error as { message?: string }).message || '读取云端笔记失败');
  const records = ((data ?? []) as CloudNoteRow[]).map(toNote);
  return { records, total: records.length };
}

export async function getNote(id: string): Promise<Note> {
  const { data, error } = await cloud.database.from('notes').select('*').eq('id', id).maybeSingle();
  if (error) throw new Error((error as { message?: string }).message || '读取笔记失败');
  if (!data) throw new Error('笔记不存在或不属于当前账号');
  return toNote(data as CloudNoteRow);
}

export async function createNote(dto: Partial<Note>): Promise<Note> {
  const now = new Date().toISOString();
  const row = {
    id: newId(),
    title: dto.title || '未命名笔记',
    content_md: dto.contentMd || '',
    folder_id: dto.folderId ?? null,
    tags: dto.tags ?? [],
    version: 1,
    content_hash: dto.contentHash || '',
    is_deleted: false,
    created_at: now,
    updated_at: now,
  };
  const { data, error } = await cloud.database.from('notes').insert(row).select().single();
  if (error) throw new Error((error as { message?: string }).message || '创建云端笔记失败');
  return toNote(data as CloudNoteRow);
}

export async function updateNote(id: string, dto: Partial<Note>): Promise<Note> {
  const current = await getNote(id);
  const patch: Partial<CloudNoteRow> = {
    title: dto.title ?? current.title,
    content_md: dto.contentMd ?? current.contentMd,
    folder_id: dto.folderId !== undefined ? dto.folderId : current.folderId,
    tags: dto.tags ?? current.tags,
    version: current.version + 1,
    updated_at: new Date().toISOString(),
  };
  if (dto.isDeleted !== undefined) patch.is_deleted = dto.isDeleted;
  const { data, error } = await cloud.database.from('notes').update(patch).eq('id', id).select();
  if (error) throw new Error((error as { message?: string }).message || '更新云端笔记失败');
  const rows = (data ?? []) as CloudNoteRow[];
  if (rows.length === 0) throw new Error('笔记不存在或无权修改');
  return toNote(rows[0]);
}

const SCENE_PROMPTS: Record<AiChatScene, string> = {
  GENERAL: '你是 VaultFlow 墨流的写作助手，回答简洁清晰，尊重用户原文的语气。',
  SUMMARY: '你是摘要助手。请用中文提炼要点，保留关键信息与结构。',
  EXPAND: '你是写作扩写助手。请在保留原意的基础上补充细节与论证，不编造事实。',
  POLISH: '你是文字润色助手。请改善表达与节奏，尽量不改变原意。',
  TRANSLATE: '你是翻译助手。请根据原文语种自动互译中英，保留 Markdown 格式。',
};

async function resolveModel(): Promise<string> {
  const models = await cloud.llm.models.list();
  const picked = models.find((m) => m.disabled !== true);
  if (!picked) throw new Error('当前没有可用的云端模型');
  return picked.id;
}

export async function aiChatStream(
  req: { prompt: string; scene?: AiChatScene },
  onDelta: (text: string) => void,
): Promise<string> {
  const model = await resolveModel();
  const scene: AiChatScene = req.scene || 'GENERAL';
  let full = '';
  for await (const chunk of cloud.llm.chat.completions.create({
    model,
    messages: [
      { role: 'system', content: SCENE_PROMPTS[scene] },
      { role: 'user', content: req.prompt },
    ],
    stream: true,
  })) {
    const delta = chunk.choices[0]?.delta?.content;
    if (delta) {
      full += delta;
      onDelta(delta);
    }
  }
  return full;
}

export async function askKnowledge(question: string, topK = 5): Promise<KnowledgeAskResult> {
  const { records } = await listNotes(1, 100);
  const terms = question.toLowerCase().split(/\s+/).filter((t) => t.length > 1);
  const scored = records
    .map((note) => {
      const hay = `${note.title}\n${note.contentMd}`.toLowerCase();
      let score = terms.reduce((sum, term) => sum + (hay.includes(term) ? 1 : 0), 0);
      if (note.title.toLowerCase().includes(question.toLowerCase())) score += 2;
      return { note, score };
    })
    .filter((item) => item.score > 0)
    .sort((a, b) => b.score - a.score)
    .slice(0, topK);

  const sources = scored.map((item) => ({
    noteId: item.note.id,
    title: item.note.title,
    excerpt: item.note.contentMd.slice(0, 180),
    score: item.score,
  }));
  if (sources.length === 0) {
    return { answer: '云端笔记库中未检索到相关内容，请先同步或新建笔记。', sources: [] };
  }

  const context = scored
    .map((item, idx) => `[${idx + 1}] ${item.note.title}\n${item.note.contentMd.slice(0, 1200)}`)
    .join('\n\n');
  const model = await resolveModel();
  let answer = '';
  for await (const chunk of cloud.llm.chat.completions.create({
    model,
    messages: [
      { role: 'system', content: '你是知识库问答助手。仅依据参考资料回答，引用处标注 [n]，不要编造资料外的内容。' },
      { role: 'user', content: `问题：${question}\n\n参考资料：\n${context}` },
    ],
    stream: true,
  })) {
    const delta = chunk.choices[0]?.delta?.content;
    if (delta) answer += delta;
  }
  return { answer, sources };
}

export async function listAiProviders(): Promise<Array<{
  id: string;
  capability: 'LLM' | 'OCR' | 'ASR';
  baseUrl: string;
  encryptedApiKey: string;
  modelName: string;
  isDefault: boolean;
}>> {
  return [{
    id: 'cloud-default',
    capability: 'LLM',
    baseUrl: '',
    encryptedApiKey: '',
    modelName: '云端免密钥模型',
    isDefault: true,
  }];
}
